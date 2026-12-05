package net.awkay.spanishreader.integration

import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import net.awkay.spanishreader.integration.core.userdb.LibraryItem
import net.awkay.spanishreader.integration.core.userdb.ReadingProgressRecord
import net.awkay.spanishreader.integration.core.userdb.StoredDocument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM tests for the read-only Library projection.
 *
 * These deliberately construct plain DTOs: the projection is a pure function, so
 * every branch can be proven without a database, an emulator or any write.
 */
class LibraryProjectionTest {

    private fun doc(
        id: String,
        title: String = id,
        words: Int = 100,
        createdAt: Long = 0,
        lastOpenedAt: Long? = null,
    ) = StoredDocument(
        id = id,
        title = title,
        sourceKind = DocumentSourceKind.PASTE,
        sourceName = null,
        sourceText = null,
        contentHash = "hash-$id",
        documentModelVersion = "1",
        blocksRevision = 0,
        encoding = "UTF-8",
        hadBom = false,
        ambiguousEncoding = false,
        wordCount = words,
        createdAt = createdAt,
        updatedAt = createdAt,
        lastOpenedAt = lastOpenedAt,
        deletedAt = null,
    )

    private fun progress(id: String, permille: Int, updatedAt: Long = 0) = ReadingProgressRecord(
        documentId = id,
        anchorBlockId = "block-$id",
        anchorOffsetUtf16 = 0,
        contentHash = "hash-$id",
        documentModelVersion = "1",
        blocksRevision = 0,
        readerLifetimeOrdinal = 1,
        activitySeq = 1,
        progressPermille = permille,
        anchorStatus = "VALID",
        updatedAt = updatedAt,
    )

    private fun item(
        id: String,
        permille: Int? = null,
        lastOpenedAt: Long? = null,
        createdAt: Long = 0,
        title: String = id,
    ) = LibraryItem(
        document = doc(id, title = title, createdAt = createdAt, lastOpenedAt = lastOpenedAt),
        progress = permille?.let { progress(id, it) },
    )

    @Test
    fun archiveIsOrderedSeparatelyAndRestoreReclassifiesWithoutChangingProgress() {
        val newest = item("newest", permille = 320, lastOpenedAt = 900)
        val finished = item("a", permille = 1000)
        val unread = item("b")
        val archived = listOf(unread, newest, finished).map {
            it.copy(document = it.document.copy(archivedAt = if (it == newest) 20 else 10))
        }
        val active = item("active", permille = 100, lastOpenedAt = 10)
        val snapshot = archived + active
        val projected = LibraryProjection.from(snapshot)
        assertEquals(listOf("newest", "a", "b"), projected.archived.map { it.document.id })
        assertEquals(active, projected.continueReading)
        assertEquals(listOf(active), projected.all)
        assertTrue(LibrarySearch.searchLibrary(snapshot, "newest").results.isEmpty())
        val restored = LibraryProjection.from(listOf(newest, finished, unread, active))
        assertEquals(newest, restored.continueReading)
        assertEquals(listOf(finished), restored.finished)
        assertEquals(listOf(unread), restored.wantToRead)
        assertTrue(restored.archived.isEmpty())
    }

    @Test
    fun emptyLibraryHasNoSections() {
        val projection = LibraryProjection.from(emptyList())
        assertTrue(projection.isEmpty)
        assertNull(projection.continueReading)
        assertTrue(projection.readingNow.isEmpty())
        assertTrue(projection.wantToRead.isEmpty())
        assertTrue(projection.finished.isEmpty())
        assertTrue(projection.all.isEmpty())
    }

    @Test
    fun onlyUnreadDocumentsAllLandInWantToRead() {
        val items = listOf(item("a"), item("b"), item("c"))
        val projection = LibraryProjection.from(items)
        assertNull(projection.continueReading)
        assertTrue(projection.readingNow.isEmpty())
        assertEquals(listOf("a", "b", "c"), projection.wantToRead.map { it.document.id })
        assertTrue(projection.finished.isEmpty())
        assertEquals(3, projection.all.size)
    }

    @Test
    fun continueReadingUsesLastOpenedAtNotListPosition() {
        // The document created last is NOT the one opened last. Old behavior picked
        // library.first(), which the repository sorts by COALESCE(last_opened,created).
        val recentlyCreatedNeverOpened = item("newest", permille = null, createdAt = 900)
        val openedEarlier = item("earlier", permille = 400, lastOpenedAt = 100, createdAt = 100)
        val openedLatest = item("latest", permille = 200, lastOpenedAt = 500, createdAt = 50)

        val projection = LibraryProjection.from(
            listOf(recentlyCreatedNeverOpened, openedEarlier, openedLatest),
        )

        assertEquals("latest", projection.continueReading?.document?.id)
        assertEquals(listOf("earlier"), projection.readingNow.map { it.document.id })
        assertEquals(listOf("newest"), projection.wantToRead.map { it.document.id })
    }

    @Test
    fun finishedDocumentNeverBecomesContinueReading() {
        val finishedNewest = item("done", permille = 1000, lastOpenedAt = 999)
        val unfinishedOlder = item("reading", permille = 300, lastOpenedAt = 100)

        val projection = LibraryProjection.from(listOf(finishedNewest, unfinishedOlder))

        assertEquals("reading", projection.continueReading?.document?.id)
        assertTrue(projection.readingNow.isEmpty())
        assertEquals(listOf("done"), projection.finished.map { it.document.id })
    }

    @Test
    fun openedButUnscrolledDocumentIsEligibleForContinueReading() {
        // progress == 0 with a real lastOpenedAt is a legitimate Continue candidate.
        val justOpened = item("opened", permille = 0, lastOpenedAt = 500)
        val projection = LibraryProjection.from(listOf(justOpened))
        assertEquals("opened", projection.continueReading?.document?.id)
        assertTrue(projection.wantToRead.isEmpty())
    }

    @Test
    fun moreThanThreeCurrentTextsRemainReachable() {
        val items = (1..6).map { i ->
            item("d$i", permille = i * 10, lastOpenedAt = (1000 - i).toLong())
        }
        val projection = LibraryProjection.from(items)

        // The projection itself never truncates: the screen decides how many rows to
        // show, and Show more reveals the rest from this same list.
        assertEquals(5, projection.readingNow.size)
        assertEquals("d1", projection.continueReading?.document?.id)
        assertEquals(6, projection.all.size)
    }

    @Test
    fun noDocumentAppearsInTwoSections() {
        val items = listOf(
            item("finished", permille = 1000, lastOpenedAt = 900),
            item("cont", permille = 500, lastOpenedAt = 800),
            item("reading1", permille = 200, lastOpenedAt = 700),
            item("reading2", permille = 100, lastOpenedAt = 600),
            item("wanted1"),
            item("wanted2"),
        )
        val projection = LibraryProjection.from(items)

        val sections = buildList {
            projection.continueReading?.let { add(it.document.id) }
            addAll(projection.readingNow.map { it.document.id })
            addAll(projection.wantToRead.map { it.document.id })
            addAll(projection.finished.map { it.document.id })
        }
        assertEquals("no duplicates across sections", sections.size, sections.distinct().size)
        assertEquals("every document is placed once", items.size, sections.size)
        assertEquals(
            items.map { it.document.id }.toSet(),
            sections.toSet(),
        )
    }

    @Test
    fun everyDocumentIsReachable() {
        val items = (1..10).map { i ->
            when {
                i % 4 == 0 -> item("d$i", permille = 1000, lastOpenedAt = i.toLong())
                i % 3 == 0 -> item("d$i", permille = null)
                else -> item("d$i", permille = i * 10, lastOpenedAt = i.toLong())
            }
        }
        val projection = LibraryProjection.from(items)

        val reachable = buildSet {
            projection.continueReading?.let { add(it.document.id) }
            projection.readingNow.forEach { add(it.document.id) }
            projection.wantToRead.forEach { add(it.document.id) }
            projection.finished.forEach { add(it.document.id) }
        }
        assertEquals(items.map { it.document.id }.toSet(), reachable)
    }

    @Test
    fun allPreservesSectionOrderAndHasSameIdentity() {
        val cont = item("cont", permille = 500, lastOpenedAt = 900)
        val r1 = item("r1", permille = 300, lastOpenedAt = 800)
        val w1 = item("w1")
        val f1 = item("f1", permille = 1000, lastOpenedAt = 700)

        val projection = LibraryProjection.from(listOf(f1, w1, r1, cont))

        assertEquals(listOf("cont", "r1", "w1", "f1"), projection.all.map { it.document.id })
        assertSame(cont, projection.continueReading)
    }

    @Test
    fun tiesInLastOpenedAtKeepInputOrder() {
        val first = item("first", permille = 200, lastOpenedAt = 500)
        val second = item("second", permille = 300, lastOpenedAt = 500)

        val projection = LibraryProjection.from(listOf(first, second))

        assertEquals("first", projection.continueReading?.document?.id)
        assertEquals(listOf("second"), projection.readingNow.map { it.document.id })
    }

    @Test
    fun progressPercentConvertsPermilleAndClamps() {
        assertEquals(64, item("a", permille = 640).progressPercent())
        assertEquals(100, item("b", permille = 1000).progressPercent())
        assertEquals(0, item("c", permille = 0).progressPercent())
        assertNull(item("d").progressPercent())
        assertEquals(1f, item("e", permille = 1000).progressFraction())
        assertEquals(0.64f, item("f", permille = 640).progressFraction(), 0.001f)
        assertEquals(0f, item("g").progressFraction(), 0.0f)
    }

    @Test
    fun projectionIsReadOnlyAndDoesNotReorderInput() {
        val items = listOf(
            item("a", permille = 100, lastOpenedAt = 100),
            item("b", permille = 200, lastOpenedAt = 200),
        )
        val snapshot = items.map { it.document.id }
        LibraryProjection.from(items)
        assertEquals("input list must not be mutated", snapshot, items.map { it.document.id })
    }

    @Test
    fun finishedSectionIsFlatAndKeepsEveryFinishedDocument() {
        val finished = (1..4).map { item("f$it", permille = 1000, lastOpenedAt = it.toLong()) }
        val projection = LibraryProjection.from(finished)
        assertEquals(4, projection.finished.size)
        assertNull(projection.continueReading)
        assertFalse(projection.isEmpty)
    }
}
