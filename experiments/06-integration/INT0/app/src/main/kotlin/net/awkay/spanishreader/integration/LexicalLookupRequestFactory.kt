package net.awkay.spanishreader.integration

import net.awkay.spanishreader.integration.core.language.contract.LexicalLookupRequest
import net.awkay.spanishreader.integration.core.language.contract.LexicalRequestKind
import net.awkay.spanishreader.integration.core.language.contract.LexicalSpan
import net.awkay.spanishreader.integration.core.model.CanonicalHash
import net.awkay.spanishreader.integration.core.reader.ReaderToken
import net.awkay.spanishreader.integration.core.reader.SentenceSegmenter

/**
 * Immutable document binding captured when the Reader opens. It is the only
 * source of the document identity fields in a lookup request, so a new revision
 * cannot be represented by stale metadata.
 */
data class ReaderDocumentIdentity(
    val documentId: String,
    val contentHash: String,
    val documentModelVersion: String,
    val blocksRevision: Int,
)

/**
 * Builds canonical tap requests from the exact displayed block text and the
 * Reader token that the gesture produced.
 *
 * Source coordinates are block-local UTF-16 half-open ranges. The sentence
 * context is the existing [SentenceSegmenter] window with its explicit start
 * offset. The original tap position stays null because the current gesture path
 * only yields a Reader token, never a character coordinate; the token start must
 * not be substituted for it.
 */
class LexicalLookupRequestFactory(private val document: ReaderDocumentIdentity) {
    fun tapRequest(
        blockId: String,
        blockText: String,
        token: ReaderToken,
        originalTapUtf16: Int? = null,
    ): LexicalLookupRequest? {
        if (blockId.isBlank() || token.blockIndex < 0) return null
        if (token.startUtf16 < 0 || token.endUtf16 <= token.startUtf16 || token.endUtf16 > blockText.length) {
            return null
        }
        if (blockText.substring(token.startUtf16, token.endUtf16) != token.text) return null
        // The gesture coordinate is used only as delivered. A coordinate that is
        // missing, outside the block or inside a surrogate pair is dropped to null
        // rather than replaced with the token start or a clamped guess.
        val tap = originalTapUtf16?.takeIf { it in blockText.indices && blockText.isUtf16Boundary(it) }
        val sentence = SentenceSegmenter.boundsAt(blockText, token.startUtf16, token.endUtf16)
        if (sentence.startUtf16 < 0 ||
            sentence.startUtf16 + sentence.text.length > blockText.length ||
            token.startUtf16 < sentence.startUtf16 ||
            token.endUtf16 > sentence.startUtf16 + sentence.text.length
        ) {
            return null
        }
        return LexicalLookupRequest(
            documentId = document.documentId,
            contentHash = document.contentHash,
            documentModelVersion = document.documentModelVersion,
            blocksRevision = document.blocksRevision,
            blockId = blockId,
            blockTextHash = CanonicalHash.block(blockText),
            blockText = blockText,
            contextText = sentence.text,
            contextStartInBlock = sentence.startUtf16,
            sourceLanguageTag = SOURCE_LANGUAGE,
            targetLanguageTag = TARGET_LANGUAGE,
            kind = LexicalRequestKind.LEXICAL_TAP,
            originalTapUtf16 = tap,
            tokenHint = LexicalSpan(token.startUtf16, token.endUtf16, token.text),
            selectedSpan = null,
        )
    }

    private fun String.isUtf16Boundary(offset: Int): Boolean {
        if (offset !in indices) return false
        return offset == 0 || !(this[offset - 1].isHighSurrogate() && this[offset].isLowSurrogate())
    }

    private companion object {
        const val SOURCE_LANGUAGE = "es"
        const val TARGET_LANGUAGE = "en"
    }
}
