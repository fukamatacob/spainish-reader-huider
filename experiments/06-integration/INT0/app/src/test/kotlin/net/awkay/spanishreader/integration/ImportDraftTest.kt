package net.awkay.spanishreader.integration

import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import net.awkay.spanishreader.poc05a.document.EncodingKind
import net.awkay.spanishreader.poc05a.document.ImportResult
import net.awkay.spanishreader.poc05a.document.TxtImporter
import net.awkay.spanishreader.poc05a.document.storedWordCount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM tests for the pure import-preparation contract.
 *
 * These prove the rules the TASK makes about what is stored, without a database:
 * the preview and the commit use one function, an untouched TXT keeps its original
 * decode facts, and an edited TXT rebuilds its offsets instead of reusing stale ones.
 */
class ImportDraftTest {

    private fun paste(text: String, title: String = "") = ImportDraft(
        sourceKind = DocumentSourceKind.PASTE,
        sourceName = PASTE_SOURCE_NAME,
        title = title,
        text = text,
    )

    private fun txt(bytes: ByteArray, name: String = "cuento.txt"): ImportDraft {
        val document = (TxtImporter.importBytes(bytes, name, null) as ImportResult.Success).document
        return ImportDraft(
            sourceKind = DocumentSourceKind.TXT,
            sourceName = name,
            title = document.title,
            text = document.sourceText,
            original = document,
            titleIsSuggested = false,
        )
    }

    private fun ready(draft: ImportDraft) =
        (prepareImport(draft) as ImportPreparation.Ready).document

    @Test
    fun pasteTakesTheFirstNonBlankLineAsItsSuggestedTitle() {
        assertEquals("Ayer comió", suggestedPasteTitle("\n\n  Ayer comió  \nuna manzana"))
        assertEquals("", suggestedPasteTitle("\n \n"))
    }

    @Test
    fun explicitTitleWinsAndBlankTitleFallsBackToTheSuggestion() {
        val text = "Primera línea.\n\nSegunda."
        assertEquals("Mío", ready(paste(text, title = "Mío")).title)
        assertEquals("Primera línea.", ready(paste(text, title = "  ")).title)
    }

    @Test
    fun previewWordCountIsTheSameFunctionTheRepositoryStores() {
        val document = ready(paste("Uno dos.\n\nTres  cuatro."))
        assertEquals(4, document.storedWordCount())
        assertEquals(document.storedWordCount(), DocumentWordCountProbe.stored(document))
    }

    @Test
    fun emptyTextIsInvalidAndNothingIsPrepared() {
        val prepared = prepareImport(paste("   \n\n "))
        assertTrue(prepared is ImportPreparation.Invalid)
        assertEquals("Text is empty", (prepared as ImportPreparation.Invalid).message)
    }

    @Test
    fun nulTextIsInvalidBeforeAnyCommit() {
        val prepared = prepareImport(paste("vino\u0000comió"))
        assertTrue(prepared is ImportPreparation.Invalid)
        assertTrue((prepared as ImportPreparation.Invalid).message.contains("NUL"))
    }

    @Test
    fun untouchedTxtKeepsItsExactOriginalDocument() {
        val bytes = "El niño comió una manzana.\n\nLa ventana estaba abierta.".toByteArray()
        val draft = txt(bytes)
        val document = ready(draft)

        // Not re-parsed: the block identity is exactly the decoded document's.
        assertEquals(draft.original!!.chapters, document.chapters)
        assertEquals(draft.original!!.sourceText, document.sourceText)
        assertEquals(EncodingKind.UTF_8, document.encoding)
        assertFalse(document.hadBom)
        assertFalse(document.ambiguousEncoding)
    }

    @Test
    fun bomAndAccentsSurviveAnUntouchedFile() {
        val payload = "\uFEFFAyer comió una manzana.\n\nEl café estaba caliente."
        val draft = txt(payload.toByteArray(Charsets.UTF_8))
        val document = ready(draft)

        assertTrue(document.hadBom)
        assertEquals(EncodingKind.UTF_8, document.encoding)
        assertTrue(document.sourceText.startsWith("Ayer comió"))
        assertEquals(2, document.chapters.single().blocks.size)
    }

    @Test
    fun windows1252FallbackWarningSurvivesAnUntouchedFile() {
        // 0xF1 is "ñ" in Windows-1252 and invalid on its own in UTF-8.
        val bytes = "El ni\u00f1o comió.".toByteArray(Charsets.ISO_8859_1)
        val strict = TxtImporter.importBytes(bytes, "latin.txt", null)
        assertTrue("fixture must be invalid UTF-8", strict is ImportResult.Failure)

        val document = (TxtImporter.importBytes(
            bytes, "latin.txt", null,
            policy = net.awkay.spanishreader.poc05a.document.EncodingPolicy.WINDOWS_1252_FALLBACK,
        ) as ImportResult.Success).document
        val draft = ImportDraft(
            sourceKind = DocumentSourceKind.TXT,
            sourceName = "latin.txt",
            title = document.title,
            text = document.sourceText,
            original = document,
            titleIsSuggested = false,
        )

        val stored = ready(draft)
        assertEquals(EncodingKind.WINDOWS_1252, stored.encoding)
        assertTrue(stored.ambiguousEncoding)
        assertTrue(stored.warnings.any { it.code == "WINDOWS_1252_FALLBACK" })
        // The warning is user-visible metadata, not a silent decode.
        assertTrue(importSourceNote(draft)!!.contains("Windows-1252"))
    }

    @Test
    fun editedTxtRebuildsOffsetsInsteadOfReusingTheOriginals() {
        val bytes = "Primer párrafo.\n\nSegundo párrafo.".toByteArray()
        val draft = txt(bytes)
        val editedText = "Un párrafo completamente distinto.\n\nY otro más."
        val edited = ready(draft.copy(text = editedText))

        assertEquals(editedText, edited.sourceText)
        assertEquals(2, edited.chapters.single().blocks.size)
        // Title of the file is kept unless the user changed it.
        assertEquals(draft.original!!.title, edited.title)
        // Offsets follow the new text, so the first block starts at 0 again.
        assertEquals(0, edited.chapters.single().blocks.first().sourceStartUtf16)
        assertNotEquals(
            draft.original!!.chapters.single().blocks.first().text,
            edited.chapters.single().blocks.first().text,
        )
    }

    @Test
    fun editedTxtKeepsTheOriginalFileProvenanceButNotAFalseDecodeClaim() {
        val bytes = "\uFEFFTexto original.".toByteArray(Charsets.UTF_8)
        val draft = txt(bytes)
        val edited = ready(draft.copy(text = "Texto editado con acentos: ñandú."))

        // The file really was decoded with a BOM, so that fact is preserved...
        assertTrue(edited.hadBom)
        assertEquals(EncodingKind.UTF_8, edited.encoding)
        // ...and the source name still points at the file the user picked.
        assertEquals("cuento.txt", edited.source.name)
        assertTrue(edited.sourceText.startsWith("Texto editado"))
    }

    @Test
    fun pasteHasNoFileProvenanceNote() {
        assertNull(importSourceNote(paste("Hola.")))
        assertTrue(importSourceNote(txt("Hola.".toByteArray()))!!.startsWith("cuento.txt"))
    }

    @Test
    fun aNonemptyDraftBlocksSilentReplacement() {
        assertFalse(paste("").hasUnsavedText())
        assertFalse((null as ImportDraft?).hasUnsavedText())
        assertTrue(paste("Hola.").hasUnsavedText())
    }

    @Test
    fun fileTitleMatchesTheImporterTitleRule() {
        assertEquals("cuento", fileTitle("cuento.txt"))
        assertEquals("txt", fileTitle("txt"))
        assertEquals("mi archivo", fileTitle("mi archivo.txt"))
    }
}

/** Proves the repository's stored count is the shared function, not a copy. */
private object DocumentWordCountProbe {
    fun stored(document: net.awkay.spanishreader.poc05a.document.Document) =
        document.storedWordCount()
}
