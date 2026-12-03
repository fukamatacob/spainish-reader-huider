package net.awkay.spanishreader.integration

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import net.awkay.spanishreader.integration.core.userdb.LibraryItem
import net.awkay.spanishreader.integration.core.userdb.StoredDocument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deterministic stale-result tests for the Library reader.
 *
 * Interleaving is driven only by [CompletableDeferred] barriers and the test
 * dispatcher; there is no sleep and no real I/O.
 */
class LibraryLoaderTest {

    private fun item(id: String): LibraryItem = LibraryItem(
        document = StoredDocument(
            id = id,
            title = "title-$id",
            sourceKind = DocumentSourceKind.PASTE,
            sourceName = null,
            sourceText = null,
            contentHash = "hash-$id",
            documentModelVersion = "1",
            blocksRevision = 0,
            encoding = "UTF-8",
            hadBom = false,
            ambiguousEncoding = false,
            wordCount = 10,
            createdAt = 1,
            updatedAt = 1,
            lastOpenedAt = null,
            deletedAt = null,
        ),
        progress = null,
    )

    @Test
    fun olderSuccessfulReadCannotOverwriteTheNewerCollection() = runTest {
        // The reported scenario: read A starts, a document is imported, read B
        // runs and publishes, then A returns late with the pre-import list.
        val gateA = CompletableDeferred<Unit>()
        var call = 0
        val loader = LibraryLoader(this) {
            call += 1
            if (call == 1) {
                gateA.await()
                listOf(item("a"), item("b"), item("c"))
            } else {
                listOf(item("a"), item("b"), item("c"), item("imported"))
            }
        }

        loader.refresh()          // A
        advanceUntilIdle()
        loader.refresh()          // B
        advanceUntilIdle()

        assertEquals(
            "the newer read must be the published list",
            listOf("a", "b", "c", "imported"),
            loader.list.items.map { it.document.id },
        )

        gateA.complete(Unit)      // A finishes last
        advanceUntilIdle()

        assertEquals(
            "a late older read must not drop the imported document",
            listOf("a", "b", "c", "imported"),
            loader.list.items.map { it.document.id },
        )
        assertEquals(false, loader.list.reading)
        assertNull(loader.list.error)
    }

    @Test
    fun staleErrorDoesNotReplaceTheCurrentCollectionOrShowAnError() = runTest {
        // Read A fails after read B has already published successfully.
        val gateA = CompletableDeferred<Unit>()
        var call = 0
        val loader = LibraryLoader(this) {
            call += 1
            if (call == 1) {
                gateA.await()
                throw IllegalStateException("stale read failed")
            }
            listOf(item("fresh"))
        }

        loader.refresh()
        advanceUntilIdle()
        loader.refresh()
        advanceUntilIdle()
        assertEquals(listOf("fresh"), loader.list.items.map { it.document.id })

        gateA.complete(Unit)
        advanceUntilIdle()

        assertEquals(
            "a stale failure must not clear the current collection",
            listOf("fresh"),
            loader.list.items.map { it.document.id },
        )
        assertNull("a stale failure must not surface as the current error", loader.list.error)
        assertEquals(false, loader.list.reading)
    }

    @Test
    fun failedRefreshKeepsThePreviousCollection() = runTest {
        var call = 0
        val loader = LibraryLoader(this) {
            call += 1
            if (call == 1) listOf(item("kept")) else throw IllegalStateException("read failed")
        }

        loader.refresh()
        advanceUntilIdle()
        assertEquals(listOf("kept"), loader.list.items.map { it.document.id })

        loader.refresh()
        advanceUntilIdle()

        assertEquals(
            "a failed refresh must keep the previous collection",
            listOf("kept"),
            loader.list.items.map { it.document.id },
        )
        assertEquals("read failed", loader.list.error)
        assertEquals(false, loader.list.reading)
    }

    @Test
    fun loadingIsPublishedDuringTheFirstRead() = runTest {
        val gate = CompletableDeferred<Unit>()
        val loader = LibraryLoader(this) { gate.await(); listOf(item("x")) }

        assertTrue("initially there is no data and no read", loader.list.items.isEmpty())
        assertEquals(false, loader.list.reading)

        loader.refresh()
        advanceUntilIdle()

        assertTrue("the first read must report loading", loader.list.reading)
        assertTrue("nothing is published before the read completes", loader.list.items.isEmpty())
        assertNull(loader.list.error)

        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("x"), loader.list.items.map { it.document.id })
        assertEquals(false, loader.list.reading)
    }

    @Test
    fun staleSuccessDoesNotClearTheLoadingFlagOfTheNewerRead() = runTest {
        // A returns late while B is still in flight: A must not set reading=false.
        val gateA = CompletableDeferred<Unit>()
        val gateB = CompletableDeferred<Unit>()
        var call = 0
        val loader = LibraryLoader(this) {
            call += 1
            if (call == 1) { gateA.await(); listOf(item("a")) }
            else { gateB.await(); listOf(item("b")) }
        }

        loader.refresh()
        advanceUntilIdle()
        loader.refresh()
        advanceUntilIdle()
        assertTrue(loader.list.reading)

        gateA.complete(Unit)
        advanceUntilIdle()
        assertTrue(
            "the late older read must not report the newer read as finished",
            loader.list.reading,
        )

        gateB.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("b"), loader.list.items.map { it.document.id })
        assertEquals(false, loader.list.reading)
    }
}
