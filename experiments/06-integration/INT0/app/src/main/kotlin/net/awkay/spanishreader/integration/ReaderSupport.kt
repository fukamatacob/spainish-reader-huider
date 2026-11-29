package net.awkay.spanishreader.integration

import net.awkay.spanishreader.poc05a.document.Document

/**
 * INT0 safety envelope for the Reader.
 *
 * Paragraphs are laid out lazily, so a normal multi-paragraph book no longer
 * composes every paragraph at once. A single enormous text block still has to
 * be measured as one Text and is rejected explicitly instead of freezing the
 * main thread (measured with a 2M-character single-block TXT). The total cap
 * matches the importer's own limit; it also protects legacy stored documents.
 */
object ReaderSupport {
    const val MAX_BLOCK_UTF16 = 50_000
    const val MAX_TOTAL_UTF16 = 2_000_000

    fun problem(document: Document): String? {
        val blocks = document.chapters.flatMap { it.blocks }
        if (blocks.isEmpty()) return "Text contains no readable paragraph"
        if (document.sourceText.length > MAX_TOTAL_UTF16) {
            return "This TXT is too large for the current Reader " +
                "(${document.sourceText.length} UTF-16 units; limit is $MAX_TOTAL_UTF16). " +
                "Split it into smaller files; it was not saved."
        }
        val largest = blocks.maxOfOrNull { it.text.length } ?: 0
        if (largest > MAX_BLOCK_UTF16) {
            return "This TXT has a paragraph that is too large for the current Reader " +
                "($largest UTF-16 units; limit is $MAX_BLOCK_UTF16). " +
                "Add paragraph breaks or split the file; it was not saved."
        }
        return null
    }

    fun requireSupported(document: Document) {
        problem(document)?.let { throw IllegalArgumentException(it) }
    }
}
