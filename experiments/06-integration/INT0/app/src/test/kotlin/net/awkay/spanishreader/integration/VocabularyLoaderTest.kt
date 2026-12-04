package net.awkay.spanishreader.integration

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import net.awkay.spanishreader.integration.core.userdb.SavedWordStatus
import net.awkay.spanishreader.integration.core.userdb.VocabularyContext
import net.awkay.spanishreader.integration.core.userdb.VocabularyDetail
import net.awkay.spanishreader.integration.core.userdb.VocabularyEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deterministic stale-result tests for the Vocabulary loader.
 *
 * Ordering is driven only by [CompletableDeferred] barriers and the test dispatcher.
 * No test waits on SQLite timing or sleeps; every interleaving is explicit.
 */
class VocabularyLoaderTest {
    @Test
    fun newerDetailWinsWhenTheOlderRequestFinishesLast() = runTest {
        // Scenario A: open A, go back, open B, B finishes, then A finishes late.
        val gateA = CompletableDeferred<Unit>()
        val gateB = CompletableDeferred<Unit>()
        val loader = loader { unitId ->
            when (unitId) {
                "unit-a" -> { gateA.await(); detail(unitId, "alpha") }
                else -> { gateB.await(); detail(unitId, "beta") }
            }
        }

        loader.openDetail("unit-a")
        advanceUntilIdle()
        loader.cancelDetail()
        loader.openDetail("unit-b")
        advanceUntilIdle()

        // B completes first and is shown.
        gateB.complete(Unit)
        advanceUntilIdle()
        assertEquals("beta", loader.detail.detail?.entry?.gloss)

        // A completes afterwards and must change nothing.
        gateA.complete(Unit)
        advanceUntilIdle()
        assertEquals("unit-b", loader.detail.requestedUnitId)
        assertEquals("beta", loader.detail.detail?.entry?.gloss)
        assertEquals(false, loader.detail.reading)
        assertNull(loader.detail.error)
    }

    @Test
    fun staleErrorDoesNotTouchTheCurrentCard() = runTest {
        // Scenario B: an older request fails after a newer card is already shown.
        val gateA = CompletableDeferred<Unit>()
        val loader = loader { unitId ->
            if (unitId == "unit-a") {
                gateA.await()
                throw IllegalStateException("stale read failed")
            }
            detail(unitId, "beta")
        }

        loader.openDetail("unit-a")
        advanceUntilIdle()
        loader.openDetail("unit-b")
        advanceUntilIdle()
        assertEquals("beta", loader.detail.detail?.entry?.gloss)
        assertNull(loader.detail.error)

        gateA.complete(Unit)
        advanceUntilIdle()

        assertEquals("unit-b", loader.detail.requestedUnitId)
        assertEquals("beta", loader.detail.detail?.entry?.gloss)
        assertNull("a stale failure must not surface as the current error", loader.detail.error)
        assertEquals(false, loader.detail.reading)
    }

    @Test
    fun leavingDetailDuringLoadingInvalidatesTheLateResult() = runTest {
        // Scenario C: back while the card is still reading.
        val gate = CompletableDeferred<Unit>()
        val loader = loader { unitId -> gate.await(); detail(unitId, "alpha") }

        loader.openDetail("unit-a")
        advanceUntilIdle()
        assertTrue(loader.detail.reading)

        loader.cancelDetail()
        advanceUntilIdle()
        assertNull(loader.detail.detail)
        assertEquals(false, loader.detail.reading)
        assertNull(loader.detail.requestedUnitId)

        gate.complete(Unit)
        advanceUntilIdle()

        assertNull("a late result must not resurrect a closed card", loader.detail.detail)
        assertNull(loader.detail.error)
        assertEquals(false, loader.detail.reading)
    }

    @Test
    fun repeatedListRefreshKeepsTheNewestResult() = runTest {
        // Scenario D: the earlier list read finishes after the newer one.
        val firstGate = CompletableDeferred<Unit>()
        var call = 0
        val loader = VocabularyLoader(
            this,
            object : VocabularySource {
                override suspend fun entries(): List<VocabularyEntry> {
                    call += 1
                    if (call == 1) {
                        firstGate.await()
                        return listOf(entry("old", "viejo"))
                    }
                    return listOf(entry("new", "nuevo"))
                }

                override suspend fun detail(lexicalUnitId: String) = detail(lexicalUnitId, "x")
            },
        )

        loader.refreshList()
        advanceUntilIdle()
        loader.refreshList()
        advanceUntilIdle()
        assertEquals(listOf("new"), loader.list.entries?.map { it.lexicalUnitId })

        firstGate.complete(Unit)
        advanceUntilIdle()
        assertEquals("an older refresh must not replace the newer collection", listOf("new"), loader.list.entries?.map { it.lexicalUnitId })
        assertEquals(false, loader.list.reading)
        assertNull(loader.list.error)
    }

    @Test
    fun aResultForAnotherUnitIsNotShownAsSuccess() = runTest {
        // Scenario E: the source returns a detail for a different lexical unit.
        val loader = loader { detail("unit-other", "wrong") }

        loader.openDetail("unit-a")
        advanceUntilIdle()

        assertNull(loader.detail.detail)
        assertEquals("unit-a", loader.detail.requestedUnitId)
        assertTrue(
            "a mismatched unit must produce an explicit error",
            loader.detail.error?.contains("different word") == true,
        )
        assertEquals(false, loader.detail.reading)
    }

    @Test
    fun staleDetailCannotEndTheNewCardsLoadingState() = runTest {
        val staleGate = CompletableDeferred<Unit>()
        val liveGate = CompletableDeferred<Unit>()
        val loader = loader { unitId ->
            if (unitId == "unit-a") {
                staleGate.await()
                detail("unit-a", "alpha")
            } else {
                liveGate.await()
                detail(unitId, "beta")
            }
        }

        loader.openDetail("unit-a")
        advanceUntilIdle()
        loader.openDetail("unit-b")
        advanceUntilIdle()

        // The stale request completes first: it must not stop B from loading.
        staleGate.complete(Unit)
        advanceUntilIdle()
        assertTrue("the newer card is still loading", loader.detail.reading)
        assertNull(loader.detail.detail)

        liveGate.complete(Unit)
        advanceUntilIdle()
        assertEquals("beta", loader.detail.detail?.entry?.gloss)
        assertEquals(false, loader.detail.reading)
    }

    @Test
    fun reloadDetailKeepsTheCardAuthoritativeAndDropsAnOlderInFlightRead() = runTest {
        // A status write must be followed by a controlled re-read that the loader
        // owns. An older in-flight read for the same unit and a list refresh that
        // finishes afterwards must not restore the pre-write status.
        val staleGate = CompletableDeferred<Unit>()
        var calls = 0
        val loader = VocabularyLoader(
            this,
            object : VocabularySource {
                override suspend fun entries() = listOf(entry("unit-a", "alpha"))

                override suspend fun detail(lexicalUnitId: String): VocabularyDetail? {
                    calls += 1
                    return if (calls == 1) {
                        staleGate.await()
                        detail(lexicalUnitId, "stale", SavedWordStatus.AUTO_TRACKED)
                    } else {
                        detail(lexicalUnitId, "fresh", SavedWordStatus.KNOWN)
                    }
                }
            },
        )

        loader.openDetail("unit-a")
        advanceUntilIdle()
        assertTrue("the first read is still in flight", loader.detail.reading)

        // The write succeeded; the loader re-reads the same unit.
        loader.reloadDetail("unit-a")
        advanceUntilIdle()
        assertEquals("unit-a", loader.detail.requestedUnitId)
        assertEquals(SavedWordStatus.KNOWN, loader.detail.detail?.entry?.status)

        // The older read now finishes: it belongs to an invalidated generation.
        staleGate.complete(Unit)
        advanceUntilIdle()
        assertEquals(
            "a stale read must not restore the pre-write status",
            SavedWordStatus.KNOWN,
            loader.detail.detail?.entry?.status,
        )

        // A later list refresh publishes the collection and leaves the card alone.
        loader.refreshList()
        advanceUntilIdle()
        assertEquals(SavedWordStatus.KNOWN, loader.detail.detail?.entry?.status)
    }

    @Test
    fun reloadDetailIgnoresACardThatIsNoLongerOpen() = runTest {
        val loader = loader { unitId -> detail(unitId, "gloss-$unitId") }
        loader.openDetail("unit-a")
        advanceUntilIdle()
        loader.openDetail("unit-b")
        advanceUntilIdle()
        assertEquals("gloss-unit-b", loader.detail.detail?.entry?.gloss)

        // A write that lands after the user moved to another unit must not resurrect
        // the old card: the loader only re-reads the card it still owns.
        loader.reloadDetail("unit-a")
        advanceUntilIdle()
        assertEquals("unit-b", loader.detail.requestedUnitId)
        assertEquals("gloss-unit-b", loader.detail.detail?.entry?.gloss)
    }

    // ---------------------------------------------------------------- helpers

    private fun TestScope.loader(
        load: suspend (String) -> VocabularyDetail?,
    ): VocabularyLoader = VocabularyLoader(
        this,
        object : VocabularySource {
            override suspend fun entries() = emptyList<VocabularyEntry>()
            override suspend fun detail(lexicalUnitId: String) = load(lexicalUnitId)
        },
    )

    private fun entry(id: String, lemma: String) = VocabularyEntry(
        lexicalUnitId = id,
        lemma = lemma,
        gloss = "gloss-$lemma",
        displayForm = lemma,
        pos = "noun",
        upos = "NOUN",
        status = SavedWordStatus.AUTO_TRACKED,
        encounterCount = 1,
        lastEncounterAt = 1_000,
        forms = listOf(lemma),
    )

    private fun detail(
        id: String,
        gloss: String,
        status: SavedWordStatus = SavedWordStatus.AUTO_TRACKED,
    ) = VocabularyDetail(
        entry = VocabularyEntry(
            lexicalUnitId = id,
            lemma = "lemma-$id",
            gloss = gloss,
            displayForm = "lemma-$id",
            pos = "noun",
            upos = "NOUN",
            status = status,
            encounterCount = 1,
            lastEncounterAt = 1_000,
            forms = listOf("lemma-$id"),
        ),
        contexts = listOf(
            VocabularyContext(
                eventId = "event-$id",
                surfaceForm = "lemma-$id",
                sentence = "Sentence for $id.",
                documentId = "doc",
                documentTitle = "Doc",
                occurredAt = 1_000,
            ),
        ),
    )
}
