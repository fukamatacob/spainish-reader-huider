package net.awkay.spanishreader.integration

import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import net.awkay.spanishreader.integration.core.userdb.LibraryItem
import net.awkay.spanishreader.integration.core.userdb.ReadingProgressRecord
import net.awkay.spanishreader.integration.core.userdb.StoredDocument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.Normalizer

/**
 * JVM tests for the pure Library search projection.
 *
 * Search is a presentation filter, so every rule can be proven without a database,
 * an emulator or any write.
 */
class LibrarySearchTest {

    private fun doc(id: String, title: String, lastOpenedAt: Long? = null) = StoredDocument(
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
        wordCount = 100,
        createdAt = 0,
        updatedAt = 0,
        lastOpenedAt = lastOpenedAt,
        deletedAt = null,
    )

    private fun progress(item: StoredDocument, permille: Int) = LibraryItem(
        item,
        ReadingProgressRecord(
            documentId = item.id,
            anchorBlockId = "block",
            anchorOffsetUtf16 = 0,
            contentHash = item.contentHash,
            documentModelVersion = item.documentModelVersion,
            blocksRevision = item.blocksRevision,
            readerLifetimeOrdinal = 1,
            activitySeq = 1,
            progressPermille = permille,
            anchorStatus = "VALID",
            updatedAt = 0,
        ),
    )

    private fun unread(item: StoredDocument) = LibraryItem(item, null)

    /** A mixed library: started, unread and finished, as the projection orders it. */
    private fun mixedLibrary(): List<LibraryItem> = listOf(
        progress(doc("a", "La casa de los espíritus", lastOpenedAt = 500), 400),
        progress(doc("b", "Cien años de soledad", lastOpenedAt = 400), 100),
        unread(doc("c", "El amor en los tiempos del cólera")),
        unread(doc("d", "Rayuela")),
        progress(doc("e", "La ciudad y los perros", lastOpenedAt = 300), 1000),
    )

    @Test
    fun blankQueryIsNotASearchAndLeavesTheLibraryUnchanged() {
        val all = mixedLibrary()
        val state = LibrarySearch.filter(all, "   \n\t ")
        assertFalse(state.isSearching)
        assertEquals(all, state.results)
        assertEquals("", state.query)
    }

    @Test
    fun searchSpansStartedUnreadAndFinishedDocuments() {
        val all = mixedLibrary()
        val titles = LibrarySearch.filter(all, "a").results.map { it.document.title }
        // "a" appears in several titles across all three sections.
        assertTrue(titles.any { it == "La casa de los espíritus" })
        assertTrue(titles.any { it == "Rayuela" })
        assertTrue(titles.any { it == "La ciudad y los perros" })
    }

    @Test
    fun matchIsCaseInsensitive() {
        val all = mixedLibrary()
        assertEquals(
            LibrarySearch.filter(all, "rayuela").results.map { it.document.id },
            LibrarySearch.filter(all, "RAYUELA").results.map { it.document.id },
        )
        assertEquals(
            listOf("d"),
            LibrarySearch.filter(all, "rAyUeLa").results.map { it.document.id },
        )
    }

    @Test
    fun outerWhitespaceIsTrimmedBeforeMatching() {
        val all = mixedLibrary()
        assertEquals(
            listOf("d"),
            LibrarySearch.filter(all, "  rayuela \n").results.map { it.document.id },
        )
    }

    @Test
    fun accentsRemainSignificant() {
        val all = listOf(
            unread(doc("accented", "Canción de cuna")),
            unread(doc("plain", "Cancion de cuna")),
        )
        // An unaccented query must not match the accented title, and vice versa.
        assertEquals(listOf("plain"), LibrarySearch.filter(all, "Cancion").results.map { it.document.id })
        assertEquals(listOf("accented"), LibrarySearch.filter(all, "Canción").results.map { it.document.id })
        assertNotEquals(
            LibrarySearch.filter(all, "Cancion").results,
            LibrarySearch.filter(all, "Canción").results,
        )
    }

    @Test
    fun canonicallyEquivalentNfcAndNfdMatchEachOther() {
        val composed = Normalizer.normalize("Canción", Normalizer.Form.NFC)
        val decomposed = Normalizer.normalize("Canción", Normalizer.Form.NFD)
        assertNotEquals("fixture must use different byte sequences", composed, decomposed)

        val byComposed = listOf(unread(doc("nfc", composed)))
        val byDecomposed = listOf(unread(doc("nfd", decomposed)))

        assertEquals(listOf("nfc"), LibrarySearch.filter(byComposed, decomposed).results.map { it.document.id })
        assertEquals(listOf("nfd"), LibrarySearch.filter(byDecomposed, composed).results.map { it.document.id })
    }

    @Test
    fun duplicateTitlesStayDistinctRowsInIncomingOrder() {
        val all = listOf(
            unread(doc("first", "Diario")),
            unread(doc("second", "Diario")),
        )
        val results = LibrarySearch.filter(all, "diario").results
        assertEquals(listOf("first", "second"), results.map { it.document.id })
        assertEquals("a duplicate title must not collapse rows", 2, results.size)
        assertEquals(
            "each result must be the original row",
            all.toSet(),
            results.toSet(),
        )
    }

    @Test
    fun resultsPreserveTheAuthoritativeProjectionOrder() {
        val all = mixedLibrary()
        val expected = LibraryProjection.from(all).all
        val results = LibrarySearch.filter(all, "a").results
        // Filtering must not reorder: the result sequence is a subsequence of `all`.
        var cursor = 0
        results.forEach { item ->
            val index = expected.indexOfFirst { it.document.id == item.document.id && it === item }
            assertTrue("result must keep its authoritative position", index >= cursor)
            cursor = index
        }
    }

    @Test
    fun noMatchesProducesAnEmptyResultThatIsStillASearch() {
        val state = LibrarySearch.filter(mixedLibrary(), "zzzz-no-such-title")
        assertTrue("a nonblank query with no hits is still a search", state.isSearching)
        assertTrue("and it has no results", state.results.isEmpty())
    }

    @Test
    fun searchingNeverMutatesOrReordersTheInput() {
        val all = mixedLibrary()
        val snapshot = all.toList()
        LibrarySearch.filter(all, "a")
        LibrarySearch.filter(all, "")
        LibrarySearch.filter(all, "rayuela")
        assertEquals("the input list must be untouched", snapshot, all)
        assertEquals("and its order must be unchanged", snapshot.map { it.document.id }, all.map { it.document.id })
    }

    @Test
    fun theOriginalProjectionIsUnchangedBySearching() {
        val all = mixedLibrary()
        val before = LibraryProjection.from(all)
        LibrarySearch.filter(all, "casa")
        LibrarySearch.filter(all, "")
        val after = LibraryProjection.from(all)
        assertEquals(before, after)
        assertEquals(before.continueReading?.document?.id, after.continueReading?.document?.id)
        assertEquals(before.readingNow.map { it.document.id }, after.readingNow.map { it.document.id })
        assertEquals(before.wantToRead.map { it.document.id }, after.wantToRead.map { it.document.id })
        assertEquals(before.finished.map { it.document.id }, after.finished.map { it.document.id })
    }

    @Test
    fun substringMatchesAnywhereInTheTitle() {
        val all = mixedLibrary()
        assertEquals(listOf("d"), LibrarySearch.filter(all, "yuel").results.map { it.document.id })
        assertEquals(listOf("d"), LibrarySearch.filter(all, "uela").results.map { it.document.id })
    }

    @Test
    fun filterIsTheSameOrderAsTheProjectionAllForEveryHit() {
        val all = mixedLibrary()
        val projection = LibraryProjection.from(all)
        val results = LibrarySearch.filter(all, "o").results
        assertEquals(
            projection.all.filter { it in results }.map { it.document.id },
            results.map { it.document.id },
        )
    }
}
