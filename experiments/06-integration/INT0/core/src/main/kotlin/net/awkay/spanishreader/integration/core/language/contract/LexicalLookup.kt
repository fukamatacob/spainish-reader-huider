package net.awkay.spanishreader.integration.core.language.contract

import java.util.IllformedLocaleException
import java.util.Locale
import net.awkay.spanishreader.integration.core.model.CanonicalHash
import net.awkay.spanishreader.integration.core.model.SpanishNormalizer

interface LexicalLookupPort {
    suspend fun analyze(request: LexicalLookupRequest): LexicalLookupResult

    companion object {
        const val CONTRACT_VERSION = 1
    }
}

enum class LexicalRequestKind { LEXICAL_TAP, LEXICAL_SELECTION }

/** Half-open UTF-16 range and exact slice in the associated text. Source ranges are block-local. */
data class LexicalSpan(val startUtf16: Int, val endUtf16: Int, val surface: String) {
    operator fun contains(offsetUtf16: Int): Boolean = offsetUtf16 in startUtf16 until endUtf16

    internal fun matches(text: String): Boolean =
        startUtf16 >= 0 && endUtf16 > startUtf16 && endUtf16 <= text.length &&
            text.isUtf16Boundary(startUtf16) && text.isUtf16Boundary(endUtf16) &&
            text.substring(startUtf16, endUtf16) == surface
}

/** The document hash identifies the entire document. The block hash covers the displayed text. */
data class LexicalLookupRequest(
    val documentId: String,
    val contentHash: String,
    val documentModelVersion: String,
    val blocksRevision: Int,
    val blockId: String,
    val blockTextHash: String,
    val blockText: String,
    val contextText: String,
    val contextStartInBlock: Int,
    val sourceLanguageTag: String,
    val targetLanguageTag: String,
    val kind: LexicalRequestKind,
    val originalTapUtf16: Int? = null,
    val tokenHint: LexicalSpan? = null,
    val selectedSpan: LexicalSpan? = null,
)

data class LexicalEngineInfo(
    val implementation: String,
    val implementationVersion: String?,
    val supportedKinds: Set<LexicalRequestKind>,
    /** Null denotes an unknown resource generation, independent of the implementation version. */
    val resourceGeneration: String?,
    /** Opaque v1 version, which may describe the pack rather than the implementation. */
    val legacyVersion: String? = null,
)

enum class LexicalRole {
    DETECTION, CONTEXTUAL_TRANSLATION, ALIGNMENT, DICTIONARY, MORPHOLOGY, MULTIWORD,
}

/** A known resource identity whose version may be unknown. */
data class LexicalResource(val id: String, val version: String?)

data class LexicalProvenance(
    val role: LexicalRole,
    val implementation: String,
    /** Null denotes an unknown implementation version. */
    val implementationVersion: String?,
    /** Null denotes an unknown resource identity. */
    val resource: LexicalResource? = null,
)

enum class LexicalAbsence {
    NOT_REQUESTED, MISSING, UNAVAILABLE, NO_MATCH, ABSTAINED, ERROR, NO_DIRECT_EQUIVALENT,
}

sealed interface LexicalPart<out T> {
    data class Available<T>(val value: T, val provenance: LexicalProvenance) : LexicalPart<T>

    data class Absent(
        val reason: LexicalAbsence,
        val provenance: LexicalProvenance? = null,
    ) : LexicalPart<Nothing>
}

enum class LexicalIssueCode {
    INVALID_REQUEST, UNSUPPORTED_KIND, UNSUPPORTED_LANGUAGE, TOKEN_HINT_REQUIRED, INVALID_RESULT,
    NO_FORM, NO_TRANSLATION, NO_CANDIDATE, RESOURCE_UNAVAILABLE, ANALYSIS_FAILED, ENGINE_ERROR,
    NO_MATCH, ABSTAINED, NO_DIRECT_EQUIVALENT,
}

data class LexicalIssue(
    val code: LexicalIssueCode,
    val detail: String? = null,
    val retryable: Boolean? = null,
)

sealed interface LexicalDisposition {
    data object Selected : LexicalDisposition
    data class Ambiguous(val reason: String? = null) : LexicalDisposition
    data class Abstain(val issue: LexicalIssue) : LexicalDisposition
    data class Error(val issue: LexicalIssue) : LexicalDisposition
}

enum class DetectedUnitKind { WORD, MULTIWORD }

data class DetectedLexicalUnit(
    val form: String,
    val kind: DetectedUnitKind,
    val sourceSegments: List<LexicalSpan>,
) {
    operator fun contains(offsetUtf16: Int): Boolean = sourceSegments.any { offsetUtf16 in it }
}

enum class SenseReferenceKind { SOURCE_SENSE_ID, LEGACY_MEANING_ID }

data class DictionarySenseRef(
    val namespace: String,
    val opaqueId: String,
    val resourceVersion: String?,
    /** V1 carries a meaning ID without distinguishing source-supplied and locally assigned IDs. */
    val kind: SenseReferenceKind = SenseReferenceKind.SOURCE_SENSE_ID,
)

data class DictionarySense(
    val sourceNamespace: String,
    val reference: DictionarySenseRef?,
    val lemma: String?,
    val pos: String?,
    val gloss: String?,
    val provenance: LexicalProvenance,
    val sourceForm: String? = null,
    val upos: String? = null,
    val senseLabel: String? = null,
    val grammarLabel: String? = null,
    val region: String? = null,
    val register: String? = null,
    val tags: Set<String> = emptySet(),
    val licenseId: String? = null,
    val sourceSenseOrder: Int? = null,
    val sourceLexemeId: String? = null,
    val frequencyLemma: String? = null,
    val frequencyPos: String? = null,
)

data class DictionarySenses(
    val primary: DictionarySense?,
    val alternatives: List<DictionarySense>,
)

/** Target offsets refer to [targetText], hashed with [CanonicalHash.block]. */
data class TargetSpanEvidence(
    val targetText: String,
    val targetTextHash: String,
    val segments: List<LexicalSpan>,
)

data class ContextualTranslation(
    val text: String,
    val provenance: LexicalProvenance,
    val dictionarySenseRef: DictionarySenseRef? = null,
    val targetEvidence: LexicalPart<TargetSpanEvidence> = LexicalPart.Absent(LexicalAbsence.NOT_REQUESTED),
)

data class ContextualTranslations(
    val primary: ContextualTranslation?,
    val alternatives: List<ContextualTranslation> = emptyList(),
)

data class MorphologicalAnalysis(
    val lemma: String?,
    val pos: String?,
    val features: Map<String, String> = emptyMap(),
    val sourceSpan: LexicalSpan? = null,
)

data class MultiwordInfo(
    val canonicalForm: String?,
    val sourceSegments: List<LexicalSpan>,
)

data class LexicalLookupResult(
    val request: LexicalLookupRequest,
    val disposition: LexicalDisposition,
    val engine: LexicalEngineInfo? = null,
    val detectedUnit: LexicalPart<DetectedLexicalUnit> = LexicalPart.Absent(LexicalAbsence.NOT_REQUESTED),
    val contextualTranslations: LexicalPart<ContextualTranslations> = LexicalPart.Absent(LexicalAbsence.NOT_REQUESTED),
    val dictionarySenses: LexicalPart<DictionarySenses> = LexicalPart.Absent(LexicalAbsence.NOT_REQUESTED),
    val morphology: LexicalPart<List<MorphologicalAnalysis>> = LexicalPart.Absent(LexicalAbsence.NOT_REQUESTED),
    val multiword: LexicalPart<MultiwordInfo> = LexicalPart.Absent(LexicalAbsence.NOT_REQUESTED),
    val diagnostics: List<String> = emptyList(),
    val contractVersion: Int = LexicalLookupPort.CONTRACT_VERSION,
)

internal fun LexicalLookupRequest.invalidReason(): String? {
    if (listOf(documentId, contentHash, documentModelVersion, blockId, blockTextHash).any { it.isBlank() } ||
        blocksRevision <= 0
    ) return "Missing document or block identity"
    if (!sourceLanguageTag.isLanguageTag() || !targetLanguageTag.isLanguageTag()) return "Invalid language tag"
    if (blockText.isEmpty() || !SpanishNormalizer.isWellFormedUtf16(blockText)) return "Invalid block text"
    if (CanonicalHash.block(blockText) != blockTextHash) return "Block text hash mismatch"
    if (contextStartInBlock !in 0..(blockText.length - contextText.length) ||
        !LexicalSpan(contextStartInBlock, contextStartInBlock + contextText.length, contextText).matches(blockText)
    ) return "Invalid block context"
    if (originalTapUtf16 != null &&
        (originalTapUtf16 !in blockText.indices || !blockText.isUtf16Boundary(originalTapUtf16))
    ) return "Invalid original tap"
    if (tokenHint != null && !tokenHint.matches(blockText)) return "Invalid token hint"
    if (selectedSpan != null && !selectedSpan.matches(blockText)) return "Invalid selected span"
    if ((kind == LexicalRequestKind.LEXICAL_SELECTION) != (selectedSpan != null)) {
        return "Selection does not match request kind"
    }
    if (kind == LexicalRequestKind.LEXICAL_TAP && originalTapUtf16 == null && tokenHint == null) {
        return "Tap request has no tap or token hint"
    }
    return null
}

private fun String.isUtf16Boundary(offset: Int): Boolean =
    offset == 0 || offset == length || !(this[offset - 1].isHighSurrogate() && this[offset].isLowSurrogate())

private fun String.isLanguageTag(): Boolean {
    if (isBlank()) return false
    return try {
        Locale.Builder().setLanguageTag(this)
        true
    } catch (_: IllformedLocaleException) {
        false
    }
}

internal fun List<LexicalSpan>.matchesSegments(text: String): Boolean {
    if (isEmpty()) return false
    var previousEnd = 0
    for (segment in this) {
        if (segment.startUtf16 < previousEnd || !segment.matches(text)) return false
        previousEnd = segment.endUtf16
    }
    return true
}
