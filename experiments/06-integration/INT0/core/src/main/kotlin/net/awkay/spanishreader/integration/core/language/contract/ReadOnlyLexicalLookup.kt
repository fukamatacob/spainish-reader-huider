package net.awkay.spanishreader.integration.core.language.contract

import kotlin.coroutines.cancellation.CancellationException
import net.awkay.spanishreader.integration.core.model.CanonicalHash
import net.awkay.spanishreader.integration.core.model.SpanishNormalizer

class ReadOnlyLexicalLookup(private val port: LexicalLookupPort) {
    sealed interface Result

    data class Rejected(val issue: LexicalIssue) : Result

    data class Projection(
        val request: LexicalLookupRequest,
        val disposition: LexicalDisposition,
        val engine: LexicalEngineInfo?,
        val detectedUnit: LexicalPart<DetectedLexicalUnit>,
        val contextualTranslations: LexicalPart<ContextualTranslations>,
        val dictionarySenses: LexicalPart<DictionarySenses>,
        val morphology: LexicalPart<List<MorphologicalAnalysis>>,
        val multiword: LexicalPart<MultiwordInfo>,
        val diagnostics: List<String>,
    ) : Result

    suspend fun lookup(request: LexicalLookupRequest): Result {
        request.invalidReason()?.let { return Rejected(LexicalIssue(LexicalIssueCode.INVALID_REQUEST, it)) }
        val returned = try {
            port.analyze(request)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return Rejected(LexicalIssue(LexicalIssueCode.ENGINE_ERROR))
        }

        if (returned.contractVersion != LexicalLookupPort.CONTRACT_VERSION || returned.request != request) {
            return Rejected(LexicalIssue(LexicalIssueCode.INVALID_RESULT, "Contract version or request mismatch"))
        }
        val projection = returned.toProjection(request)
        projection.invalidReason()?.let { return Rejected(LexicalIssue(LexicalIssueCode.INVALID_RESULT, it)) }
        return projection
    }

    private fun LexicalLookupResult.toProjection(request: LexicalLookupRequest) = Projection(
        request = request,
        disposition = disposition,
        engine = engine?.let { it.copy(supportedKinds = it.supportedKinds.toSet()) },
        detectedUnit = detectedUnit.mapAvailable { it.copy(sourceSegments = it.sourceSegments.toList()) },
        contextualTranslations = contextualTranslations.mapAvailable {
            ContextualTranslations(
                primary = it.primary?.snapshot(),
                alternatives = it.alternatives.map { translation -> translation.snapshot() },
            )
        },
        dictionarySenses = dictionarySenses.mapAvailable {
            DictionarySenses(
                primary = it.primary?.snapshot(),
                alternatives = it.alternatives.map { sense -> sense.snapshot() },
            )
        },
        morphology = morphology.mapAvailable { analyses -> analyses.map { it.copy(features = it.features.toMap()) } },
        multiword = multiword.mapAvailable { it.copy(sourceSegments = it.sourceSegments.toList()) },
        diagnostics = diagnostics.toList(),
    )

    private fun Projection.invalidReason(): String? {
        val blockText = request.blockText
        val unit = detectedUnit.availableValue()
        if (unit != null && (unit.form.isBlank() || !unit.sourceSegments.matchesSegments(blockText))) {
            return "Invalid detected source unit"
        }
        val translations = contextualTranslations.availableValue()
        if (translations != null) {
            val entries = listOfNotNull(translations.primary) + translations.alternatives
            if (entries.isEmpty() || entries.any { !it.isValid() }) return "Invalid contextual translation or target evidence"
        }
        val senses = dictionarySenses.availableValue()
        if (senses != null) {
            val entries = listOfNotNull(senses.primary) + senses.alternatives
            if (entries.isEmpty() || entries.any { !it.isValid() }) return "Invalid dictionary senses"
        }
        val contextualAbsence = contextualTranslations as? LexicalPart.Absent
        val noDirectEquivalent = contextualAbsence?.reason == LexicalAbsence.NO_DIRECT_EQUIVALENT
        if (noDirectEquivalent && contextualAbsence.provenance?.supportsNoDirectEquivalent() != true) {
            return "No direct equivalent requires contextual translation provenance"
        }
        when (val outcome = disposition) {
            LexicalDisposition.Selected -> {
                if (translations?.primary == null && !senses?.primary?.gloss.isUsableLexicalText()) {
                    return "Selected disposition has no usable primary lexical text"
                }
            }
            is LexicalDisposition.Ambiguous -> {
                val ambiguousTranslations = translations != null && translations.primary == null &&
                    translations.alternatives.hasDistinctAlternatives()
                val ambiguousSenses = senses != null && senses.primary == null &&
                    senses.alternatives.hasDistinctAlternatives()
                if (!ambiguousTranslations && !ambiguousSenses) {
                    return "Ambiguous disposition requires distinct alternatives without a primary in a lexical part"
                }
            }
            is LexicalDisposition.Abstain -> {
                if (outcome.issue.code == LexicalIssueCode.NO_DIRECT_EQUIVALENT && !noDirectEquivalent) {
                    return "No direct equivalent abstention requires matching contextual absence"
                }
            }
            is LexicalDisposition.Error -> Unit
        }
        val analyses = morphology.availableValue()
        if (analyses != null &&
            (analyses.isEmpty() || analyses.any { it.sourceSpan?.matches(blockText) == false })
        ) return "Invalid morphology source span"
        val mwe = multiword.availableValue()
        if (mwe != null && !mwe.sourceSegments.matchesSegments(blockText)) return "Invalid multiword source segments"
        return null
    }

    private fun ContextualTranslation.isValid(): Boolean {
        if (!text.isUsableLexicalText() || dictionarySenseRef?.isValid() == false) return false
        val evidence = targetEvidence.availableValue() ?: return true
        return SpanishNormalizer.isWellFormedUtf16(evidence.targetText) &&
            CanonicalHash.block(evidence.targetText) == evidence.targetTextHash &&
            evidence.segments.matchesSegments(evidence.targetText)
    }

    private fun DictionarySense.isValid(): Boolean =
        sourceNamespace.isNotBlank() &&
            (reference == null || (reference.namespace == sourceNamespace && reference.isValid()))

    private fun DictionarySenseRef.isValid(): Boolean = namespace.isNotBlank() && opaqueId.isNotBlank()

    private fun String?.isUsableLexicalText(): Boolean =
        !isNullOrBlank() && SpanishNormalizer.isWellFormedUtf16(this)

    private fun <T> List<T>.hasDistinctAlternatives(): Boolean =
        size >= 2 && any { it != first() }

    private fun LexicalProvenance.supportsNoDirectEquivalent(): Boolean =
        role == LexicalRole.CONTEXTUAL_TRANSLATION && implementation.isNotBlank() &&
            implementationVersion?.isBlank() != true && resource?.id?.isBlank() != true &&
            resource?.version?.isBlank() != true

    private fun DictionarySense.snapshot() = copy(tags = tags.toSet())

    private fun ContextualTranslation.snapshot() =
        copy(targetEvidence = targetEvidence.mapAvailable { it.copy(segments = it.segments.toList()) })

    private fun <T> LexicalPart<T>.availableValue(): T? = (this as? LexicalPart.Available)?.value

    private fun <T, R> LexicalPart<T>.mapAvailable(transform: (T) -> R): LexicalPart<R> = when (this) {
        is LexicalPart.Available -> LexicalPart.Available(transform(value), provenance)
        is LexicalPart.Absent -> this
    }
}
