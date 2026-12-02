package net.awkay.spanishreader.integration.core.language.contract

import net.awkay.spanishreader.integration.core.language.LanguageCore
import net.awkay.spanishreader.integration.core.language.LexicalMeaning
import net.awkay.spanishreader.integration.core.language.MissingReason
import net.awkay.spanishreader.integration.core.language.WordAnalysis
import net.awkay.spanishreader.integration.core.language.WordTarget
import net.awkay.spanishreader.integration.core.model.SpanishNormalizer
import net.awkay.spanishreader.integration.core.reader.ReaderTokenizer
import net.awkay.spanishreader.integration.core.reader.SentenceSegmenter

class LegacyLanguageCoreAdapter(private val core: LanguageCore) : LexicalLookupPort {
    override suspend fun analyze(request: LexicalLookupRequest): LexicalLookupResult {
        fun reject(code: LexicalIssueCode, detail: String? = null) =
            LexicalLookupResult(request, LexicalDisposition.Error(LexicalIssue(code, detail)))

        request.invalidReason()?.let { return reject(LexicalIssueCode.INVALID_REQUEST, it) }
        if (request.kind != LexicalRequestKind.LEXICAL_TAP) {
            return reject(LexicalIssueCode.UNSUPPORTED_KIND)
        }
        if (!request.sourceLanguageTag.equals("es", ignoreCase = true) ||
            !request.targetLanguageTag.equals("en", ignoreCase = true)
        ) return reject(LexicalIssueCode.UNSUPPORTED_LANGUAGE)

        val hint = request.tokenHint ?: return reject(LexicalIssueCode.TOKEN_HINT_REQUIRED)
        val isReaderToken = ReaderTokenizer.tokenize(0, request.blockText).any {
            it.startUtf16 == hint.startUtf16 && it.endUtf16 == hint.endUtf16
        }
        if (!isReaderToken) return reject(LexicalIssueCode.INVALID_REQUEST, "Hint is not a Reader token")

        val sentence = SentenceSegmenter.boundsAt(request.blockText, hint.startUtf16, hint.endUtf16)
        val relativeHint = LexicalSpan(
            hint.startUtf16 - sentence.startUtf16,
            hint.endUtf16 - sentence.startUtf16,
            hint.surface,
        )
        if (!relativeHint.matches(sentence.text)) {
            return reject(LexicalIssueCode.INVALID_REQUEST, "Token is outside the legacy sentence")
        }

        val target = WordTarget(
            surfaceForm = hint.surface,
            normalizedForm = SpanishNormalizer.normalize(hint.surface),
            blockId = request.blockId,
            tokenStartUtf16 = relativeHint.startUtf16,
            tokenEndUtf16 = relativeHint.endUtf16,
            sentence = sentence.text,
        )
        val analysis = core.analyze(target)
        if (analysis.target != target) {
            return reject(LexicalIssueCode.INVALID_RESULT, "Legacy analysis returned a different WordTarget")
        }

        val result = LexicalLookupResult(
            request = request,
            disposition = LexicalDisposition.Selected,
            engine = LexicalEngineInfo(
                implementation = IMPLEMENTATION,
                implementationVersion = VERSION,
                supportedKinds = setOf(LexicalRequestKind.LEXICAL_TAP),
                resourceGeneration = null,
                legacyVersion = core.version.ifBlank { null },
            ),
            detectedUnit = unavailable(LexicalRole.DETECTION),
            morphology = unavailable(LexicalRole.MORPHOLOGY),
            multiword = unavailable(LexicalRole.MULTIWORD),
        )
        return when (analysis) {
            is WordAnalysis.Resolved -> result.copy(
                dictionarySenses = senses(analysis.meaning, analysis.alternatives),
                contextualTranslations = contextualTranslations(analysis.meaning, analysis.alternatives),
                diagnostics = analysis.evidence.toList(),
            )
            is WordAnalysis.Ambiguous -> result.copy(
                disposition = LexicalDisposition.Ambiguous(analysis.reason),
                dictionarySenses = senses(null, analysis.alternatives),
                contextualTranslations = contextualTranslations(null, analysis.alternatives),
            )
            is WordAnalysis.Missing -> result.withMissingAnalysis(analysis)
            is WordAnalysis.Error -> result.copy(
                disposition = LexicalDisposition.Error(
                    LexicalIssue(LexicalIssueCode.ENGINE_ERROR, analysis.message, analysis.retryable),
                ),
                dictionarySenses = absent(LexicalRole.DICTIONARY, LexicalAbsence.ERROR),
                contextualTranslations = absent(LexicalRole.CONTEXTUAL_TRANSLATION, LexicalAbsence.ERROR),
            )
        }
    }

    private fun LexicalLookupResult.withMissingAnalysis(analysis: WordAnalysis.Missing): LexicalLookupResult {
        val (code, absence) = when (analysis.reason) {
            MissingReason.NO_FORM -> LexicalIssueCode.NO_FORM to LexicalAbsence.NO_MATCH
            MissingReason.NO_TRANSLATION -> LexicalIssueCode.NO_TRANSLATION to LexicalAbsence.MISSING
            MissingReason.NO_CANDIDATE -> LexicalIssueCode.NO_CANDIDATE to LexicalAbsence.NO_MATCH
            MissingReason.SOURCE_UNAVAILABLE -> LexicalIssueCode.RESOURCE_UNAVAILABLE to LexicalAbsence.UNAVAILABLE
            MissingReason.ANALYSIS_FAILED -> LexicalIssueCode.ANALYSIS_FAILED to LexicalAbsence.ERROR
        }
        return copy(
            disposition = LexicalDisposition.Abstain(LexicalIssue(code, analysis.detail)),
            dictionarySenses = absent(LexicalRole.DICTIONARY, absence),
            contextualTranslations = absent(LexicalRole.CONTEXTUAL_TRANSLATION, absence),
        )
    }

    private fun senses(primary: LexicalMeaning?, alternatives: List<LexicalMeaning>): LexicalPart<DictionarySenses> =
        LexicalPart.Available(
            DictionarySenses(primary?.toSense(), alternatives.map { it.toSense() }),
            provenance(LexicalRole.DICTIONARY),
        )

    private fun contextualTranslations(
        primary: LexicalMeaning?,
        alternatives: List<LexicalMeaning>,
    ): LexicalPart<ContextualTranslations> {
        val chosen = primary?.toContextualTranslation()
        val others = alternatives.mapNotNull { it.toContextualTranslation() }
        if (chosen == null && others.isEmpty()) {
            return absent(LexicalRole.CONTEXTUAL_TRANSLATION, LexicalAbsence.MISSING)
        }
        return LexicalPart.Available(
            ContextualTranslations(chosen, others),
            provenance(LexicalRole.CONTEXTUAL_TRANSLATION),
        )
    }

    private fun LexicalMeaning.toSense() = DictionarySense(
        sourceNamespace = sourceId,
        reference = senseReference(),
        lemma = lemma,
        pos = pos,
        gloss = translation,
        provenance = provenance(LexicalRole.DICTIONARY, LexicalResource(sourceId, sourceVersion)),
        sourceForm = form,
        upos = upos,
        senseLabel = senseLabel,
        grammarLabel = grammarLabel,
        region = region,
        register = register,
        tags = tags.toSet(),
        licenseId = licenseId,
        sourceSenseOrder = senseIndex,
        sourceLexemeId = lexemeUid,
        frequencyLemma = frequencyLemma,
        frequencyPos = frequencyPos,
    )

    private fun LexicalMeaning.toContextualTranslation() = contextualTranslation?.let {
        ContextualTranslation(
            text = it,
            provenance = provenance(LexicalRole.CONTEXTUAL_TRANSLATION, LexicalResource(sourceId, sourceVersion)),
            dictionarySenseRef = senseReference(),
            targetEvidence = unavailable(LexicalRole.ALIGNMENT),
        )
    }

    private fun LexicalMeaning.senseReference() =
        DictionarySenseRef(sourceId, meaningId, sourceVersion, SenseReferenceKind.LEGACY_MEANING_ID)

    private fun provenance(role: LexicalRole, resource: LexicalResource? = null) =
        LexicalProvenance(role, IMPLEMENTATION, VERSION, resource)

    private fun absent(role: LexicalRole, reason: LexicalAbsence) =
        LexicalPart.Absent(reason, provenance(role))

    private fun unavailable(role: LexicalRole) = absent(role, LexicalAbsence.UNAVAILABLE)

    private companion object {
        const val IMPLEMENTATION = "legacy-language-core-adapter"
        const val VERSION = "1"
    }
}
