package net.awkay.spanishreader.integration.core.language.contract

import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import net.awkay.spanishreader.integration.core.language.LanguageCore
import net.awkay.spanishreader.integration.core.language.LexicalMeaning
import net.awkay.spanishreader.integration.core.language.MissingReason
import net.awkay.spanishreader.integration.core.language.WordAnalysis
import net.awkay.spanishreader.integration.core.language.WordTarget
import net.awkay.spanishreader.integration.core.model.CanonicalHash
import net.awkay.spanishreader.integration.core.model.SpanishNormalizer
import net.awkay.spanishreader.integration.core.reader.ReaderTokenizer
import net.awkay.spanishreader.integration.core.reader.SentenceSegmenter
import org.junit.Test

class LanguageCoreSeamTest {
    @Test
    fun legacyReconstructsTheExactLaterSentenceWithoutInventingATap() = runBlocking {
        val rawForm = "CAFE\u0301"
        val block = "Antes.  🙂 ¡$rawForm ahora!"
        val token = ReaderTokenizer.tokenize(0, block).single { it.text == rawForm }
        val sentence = SentenceSegmenter.boundsAt(block, token.startUtf16, token.endUtf16)
        val request = tapRequest(block).copy(
            contextText = rawForm,
            contextStartInBlock = token.startUtf16,
            originalTapUtf16 = null,
            tokenHint = LexicalSpan(token.startUtf16, token.endUtf16, token.text),
        )
        val oldPort = LegacyStub { WordAnalysis.Resolved(it, meaning("cafe:0", gloss = "coffee")) }
        val view = projection(ReadOnlyLexicalLookup(LegacyLanguageCoreAdapter(oldPort)).lookup(request))

        assertEquals(8, sentence.startUtf16)
        assertEquals("🙂 ¡$rawForm ahora!", sentence.text)
        assertEquals(
            WordTarget(
                surfaceForm = rawForm,
                normalizedForm = SpanishNormalizer.normalize(rawForm),
                blockId = request.blockId,
                tokenStartUtf16 = token.startUtf16 - sentence.startUtf16,
                tokenEndUtf16 = token.endUtf16 - sentence.startUtf16,
                sentence = sentence.text,
            ),
            oldPort.targets.single(),
        )
        val target = oldPort.targets.single()
        assertEquals(4, target.tokenStartUtf16)
        assertEquals(9, target.tokenEndUtf16)
        assertEquals("café", target.normalizedForm)
        assertEquals(rawForm, target.sentence.substring(target.tokenStartUtf16, target.tokenEndUtf16))
        assertEquals(request, view.request)
        assertNull(view.request.originalTapUtf16)
        assertEquals("full-document-identity", view.request.contentHash)
    }

    @Test
    fun legacyKeepsOriginalTapOutsideTheNearestHint() = runBlocking {
        val request = tapRequest().copy(originalTapUtf16 = 10)
        val nearest = ReaderTokenizer.tokenAt(0, request.blockText, 10)
        assertEquals("dio", nearest?.text)
        assertFalse(10 in requireNotNull(request.tokenHint))
        val oldPort = LegacyStub { WordAnalysis.Missing(it, MissingReason.NO_FORM) }
        val view = projection(ReadOnlyLexicalLookup(LegacyLanguageCoreAdapter(oldPort)).lookup(request))

        assertEquals(10, view.request.originalTapUtf16)
        assertEquals(7, oldPort.targets.single().tokenStartUtf16)
        assertEquals("dio", oldPort.targets.single().surfaceForm)
    }

    @Test
    fun tapVectorProjectsDiscontinuousSourceAndMtOnlyEvidence() = runBlocking {
        val request = tapRequest()
        val fake = FakePort(::vectorResult)
        val view = projection(ReadOnlyLexicalLookup(fake).lookup(request))
        val unit = available(view.detectedUnit)
        val translation = requireNotNull(available(view.contextualTranslations).primary)
        val target = available(translation.targetEvidence)

        assertEquals(listOf(request), fake.requests)
        assertEquals(8, view.request.originalTapUtf16)
        assertEquals(LexicalSpan(7, 10, "dio"), view.request.tokenHint)
        assertNull(view.request.selectedSpan)
        assertEquals(LexicalDisposition.Selected, view.disposition)
        assertEquals(listOf(LexicalSpan(4, 10, "Se dio"), LexicalSpan(21, 27, "cuenta")), unit.sourceSegments)
        val expectedMembers = (4 until 10).toSet() + (21 until 27).toSet()
        assertEquals(expectedMembers, request.blockText.indices.filter { it in unit }.toSet())
        assertFalse(request.blockText.indexOf("por fin") in unit)
        assertEquals("Se dio cuenta", unit.form)
        assertEquals(DetectedUnitKind.MULTIWORD, unit.kind)
        assertEquals(unit.sourceSegments, available(view.multiword).sourceSegments)
        assertEquals("realized", translation.text)
        assertNull(translation.dictionarySenseRef)
        assertEquals("She realized it.", target.targetText)
        assertEquals(CanonicalHash.block(target.targetText), target.targetTextHash)
        assertEquals(listOf(LexicalSpan(4, 12, "realized")), target.segments)
        assertEquals(LexicalRole.ALIGNMENT, assertIs<LexicalPart.Available<TargetSpanEvidence>>(translation.targetEvidence).provenance.role)
        assertEquals(LexicalAbsence.NOT_REQUESTED, absence(view.dictionarySenses))
        assertEquals(LexicalAbsence.UNAVAILABLE, absence(view.morphology))
        assertEquals(1, LexicalLookupPort.CONTRACT_VERSION)
        assertEquals("test-generation", view.engine?.resourceGeneration)
    }

    @Test
    fun explicitSelectionAndTapUseSeparateFields() = runBlocking {
        val selection = tapRequest().copy(
            kind = LexicalRequestKind.LEXICAL_SELECTION,
            selectedSpan = LexicalSpan(4, 10, "Se dio"),
        )
        val fake = FakePort(::vectorResult)
        val view = projection(ReadOnlyLexicalLookup(fake).lookup(selection))

        assertEquals(LexicalRequestKind.LEXICAL_SELECTION, view.request.kind)
        assertEquals(8, view.request.originalTapUtf16)
        assertEquals(LexicalSpan(7, 10, "dio"), view.request.tokenHint)
        assertEquals(LexicalSpan(4, 10, "Se dio"), view.request.selectedSpan)
        assertEquals(listOf(selection), fake.requests)
        assertEquals(2, available(view.detectedUnit).sourceSegments.size)
    }

    @Test
    fun invalidRequestsAreRejectedBeforeAnyEngineInvocation() = runBlocking {
        val good = tapRequest()
        val malformedText = "\uD800x"
        val invalid = mapOf(
            "document ID" to good.copy(documentId = " "),
            "document hash" to good.copy(contentHash = ""),
            "document model version" to good.copy(documentModelVersion = ""),
            "document revision" to good.copy(blocksRevision = 0),
            "block ID" to good.copy(blockId = ""),
            "block hash" to good.copy(blockTextHash = CanonicalHash.block(good.blockText + " ")),
            "block invalid UTF-16" to good.copy(blockText = malformedText, blockTextHash = CanonicalHash.block(malformedText)),
            "language tag" to good.copy(sourceLanguageTag = ""),
            "malformed language tag" to good.copy(targetLanguageTag = "en_US"),
            "context text" to good.copy(contextText = "Pep"),
            "context empty" to good.copy(contextText = ""),
            "context outside" to good.copy(contextText = "?", contextStartInBlock = Int.MAX_VALUE),
            "context surrogate" to good.copy(contextText = good.blockText.substring(1), contextStartInBlock = 1),
            "tap surrogate" to good.copy(originalTapUtf16 = 1),
            "tap negative" to good.copy(originalTapUtf16 = -1),
            "tap at end" to good.copy(originalTapUtf16 = good.blockText.length),
            "tap and hint missing" to good.copy(originalTapUtf16 = null, tokenHint = null),
            "hint surface" to good.copy(tokenHint = LexicalSpan(7, 10, "Dio")),
            "hint empty" to good.copy(tokenHint = LexicalSpan(7, 7, "")),
            "hint surrogate end" to good.copy(tokenHint = LexicalSpan(0, 1, good.blockText.substring(0, 1))),
            "hint outside" to good.copy(tokenHint = LexicalSpan(7, Int.MAX_VALUE, "dio")),
            "given span on tap" to good.copy(selectedSpan = LexicalSpan(4, 10, "Se dio")),
            "selection missing" to good.copy(kind = LexicalRequestKind.LEXICAL_SELECTION),
            "selection reversed" to good.copy(
                kind = LexicalRequestKind.LEXICAL_SELECTION,
                selectedSpan = LexicalSpan(10, 4, "Se dio"),
            ),
        )
        val fake = FakePort { error("Invalid input reached the port") }
        val oldPort = LegacyStub { error("Invalid input reached LanguageCore") }
        val adapter = LegacyLanguageCoreAdapter(oldPort)
        val consumer = ReadOnlyLexicalLookup(fake)
        for ((label, request) in invalid) {
            assertEquals(LexicalIssueCode.INVALID_REQUEST, rejection(consumer.lookup(request)).code, label)
            assertEquals(LexicalIssueCode.INVALID_REQUEST, errorIssue(adapter.analyze(request).disposition).code, label)
        }
        assertTrue(fake.requests.isEmpty())
        assertTrue(oldPort.targets.isEmpty())
    }

    @Test
    fun legacyRejectsUnsupportedSelectionLanguageAndUnusableHint() = runBlocking {
        val oldPort = LegacyStub { error("Unsupported input reached LanguageCore") }
        val consumer = ReadOnlyLexicalLookup(LegacyLanguageCoreAdapter(oldPort))
        val request = tapRequest()
        val unsupported = listOf(
            request.copy(kind = LexicalRequestKind.LEXICAL_SELECTION, selectedSpan = LexicalSpan(4, 10, "Se dio")) to
                LexicalIssueCode.UNSUPPORTED_KIND,
            request.copy(sourceLanguageTag = "fr") to LexicalIssueCode.UNSUPPORTED_LANGUAGE,
            request.copy(sourceLanguageTag = "es-MX") to LexicalIssueCode.UNSUPPORTED_LANGUAGE,
            request.copy(targetLanguageTag = "ru") to LexicalIssueCode.UNSUPPORTED_LANGUAGE,
            request.copy(tokenHint = null) to LexicalIssueCode.TOKEN_HINT_REQUIRED,
            request.copy(tokenHint = LexicalSpan(4, 10, "Se dio")) to LexicalIssueCode.INVALID_REQUEST,
            request.copy(tokenHint = LexicalSpan(8, 10, "io")) to LexicalIssueCode.INVALID_REQUEST,
        )
        for ((input, code) in unsupported) {
            val view = projection(consumer.lookup(input))
            assertEquals(input, view.request)
            assertEquals(code, errorIssue(view.disposition).code)
        }
        assertTrue(oldPort.targets.isEmpty())
    }

    @Test
    fun legacyResolvedKeepsDesignatedPrimaryOrderedAlternativesAndDistinctTranslationParts() = runBlocking {
        val primary = meaning("99:opaque", gloss = "to give", contextual = "gave").copy(
            upos = "VERB",
            sourceId = "source-a",
            sourceVersion = "a2",
            lexemeUid = "lex-4",
            senseIndex = 5,
            grammarLabel = "grammar",
            senseLabel = "sense",
            region = "ES",
            register = "formal",
            tags = setOf("tag"),
            frequencyLemma = "dar",
            frequencyPos = "v",
        )
        val other = meaning("02", gloss = "to give")
        val third = meaning("01", gloss = "to let", contextual = "let")
        val oldPort = LegacyStub {
            WordAnalysis.Resolved(it, primary, listOf("source trace"), listOf(other, third))
        }
        val view = projection(ReadOnlyLexicalLookup(LegacyLanguageCoreAdapter(oldPort)).lookup(tapRequest()))
        val senses = available(view.dictionarySenses)
        val contextual = available(view.contextualTranslations)
        val sense = requireNotNull(senses.primary)
        val translation = requireNotNull(contextual.primary)

        assertEquals(LexicalDisposition.Selected, view.disposition)
        assertEquals(
            DictionarySenseRef("source-a", "99:opaque", "a2", SenseReferenceKind.LEGACY_MEANING_ID),
            sense.reference,
        )
        assertEquals("dar", sense.lemma)
        assertEquals("verb", sense.pos)
        assertEquals("dio", sense.sourceForm)
        assertEquals("to give", sense.gloss)
        assertEquals("VERB", sense.upos)
        assertEquals("lex-4", sense.sourceLexemeId)
        assertEquals(5, sense.sourceSenseOrder)
        assertEquals("grammar", sense.grammarLabel)
        assertEquals("sense", sense.senseLabel)
        assertEquals("ES", sense.region)
        assertEquals("formal", sense.register)
        assertEquals(setOf("tag"), sense.tags)
        assertEquals("dar", sense.frequencyLemma)
        assertEquals("v", sense.frequencyPos)
        assertEquals("test-license", sense.licenseId)
        assertEquals(LexicalResource("source-a", "a2"), sense.provenance.resource)
        assertEquals(listOf("02", "01"), senses.alternatives.map { it.reference?.opaqueId })
        assertEquals(listOf("to give", "to let"), senses.alternatives.map { it.gloss })
        assertEquals("gave", translation.text)
        assertEquals(sense.reference, translation.dictionarySenseRef)
        assertEquals(LexicalResource("source-a", "a2"), translation.provenance.resource)
        assertEquals(LexicalAbsence.UNAVAILABLE, absence(translation.targetEvidence))
        assertEquals(listOf("let"), contextual.alternatives.map { it.text })
        assertEquals(listOf("01"), contextual.alternatives.map { it.dictionarySenseRef?.opaqueId })
        assertEquals(listOf("source trace"), view.diagnostics)
        assertEquals(LexicalAbsence.UNAVAILABLE, absence(view.detectedUnit))
        assertEquals(LexicalAbsence.UNAVAILABLE, absence(view.morphology))
        assertEquals(LexicalAbsence.UNAVAILABLE, absence(view.multiword))
        val engine = requireNotNull(view.engine)
        assertEquals("legacy-stub-v7", engine.legacyVersion)
        assertEquals("1", engine.implementationVersion)
        assertNull(engine.resourceGeneration)
        assertEquals(setOf(LexicalRequestKind.LEXICAL_TAP), engine.supportedKinds)
    }

    @Test
    fun legacyAmbiguityRetainsSameGlossSensesAndNeverAssignsPrimary() = runBlocking {
        val oldPort = LegacyStub {
            WordAnalysis.Ambiguous(it, listOf(meaning("B", "to give"), meaning("A", "to give")), "same gloss")
        }
        val view = projection(ReadOnlyLexicalLookup(LegacyLanguageCoreAdapter(oldPort)).lookup(tapRequest()))
        val senses = available(view.dictionarySenses)

        assertEquals(LexicalDisposition.Ambiguous("same gloss"), view.disposition)
        assertNull(senses.primary)
        assertEquals(listOf("B", "A"), senses.alternatives.map { it.reference?.opaqueId })
        assertEquals(listOf("to give", "to give"), senses.alternatives.map { it.gloss })
        assertEquals(LexicalAbsence.MISSING, absence(view.contextualTranslations))
    }

    @Test
    fun legacyDictionaryOnlyAndContextualOnlySensesPreserveMissingFields() = runBlocking {
        val dictionaryPort = LegacyStub { WordAnalysis.Resolved(it, meaning("d", "to give")) }
        val dictionary = projection(ReadOnlyLexicalLookup(LegacyLanguageCoreAdapter(dictionaryPort)).lookup(tapRequest()))
        assertEquals("to give", available(dictionary.dictionarySenses).primary?.gloss)
        assertEquals(LexicalAbsence.MISSING, absence(dictionary.contextualTranslations))

        val contextPort = LegacyStub { WordAnalysis.Resolved(it, meaning("c", null, "gave")) }
        val contextual = projection(ReadOnlyLexicalLookup(LegacyLanguageCoreAdapter(contextPort)).lookup(tapRequest()))
        assertNull(available(contextual.dictionarySenses).primary?.gloss)
        assertEquals("gave", available(contextual.contextualTranslations).primary?.text)
    }

    @Test
    fun legacyMissingReasonsAndErrorRetryabilityRemainDistinct() = runBlocking {
        val reasons = listOf(
            Triple(MissingReason.NO_FORM, LexicalIssueCode.NO_FORM, LexicalAbsence.NO_MATCH),
            Triple(MissingReason.NO_CANDIDATE, LexicalIssueCode.NO_CANDIDATE, LexicalAbsence.NO_MATCH),
            Triple(MissingReason.NO_TRANSLATION, LexicalIssueCode.NO_TRANSLATION, LexicalAbsence.MISSING),
            Triple(MissingReason.SOURCE_UNAVAILABLE, LexicalIssueCode.RESOURCE_UNAVAILABLE, LexicalAbsence.UNAVAILABLE),
            Triple(MissingReason.ANALYSIS_FAILED, LexicalIssueCode.ANALYSIS_FAILED, LexicalAbsence.ERROR),
        )
        for ((legacyReason, code, partReason) in reasons) {
            val core = LegacyStub { WordAnalysis.Missing(it, legacyReason, "legacy detail") }
            val view = projection(ReadOnlyLexicalLookup(LegacyLanguageCoreAdapter(core)).lookup(tapRequest()))
            assertEquals(LexicalIssue(code, "legacy detail"), assertIs<LexicalDisposition.Abstain>(view.disposition).issue)
            assertEquals(partReason, absence(view.dictionarySenses))
            assertEquals(partReason, absence(view.contextualTranslations))
        }
        for (retryable in listOf(false, true)) {
            val core = LegacyStub { WordAnalysis.Error(it, "legacy error", retryable) }
            val view = projection(ReadOnlyLexicalLookup(LegacyLanguageCoreAdapter(core)).lookup(tapRequest()))
            assertEquals(LexicalIssue(LexicalIssueCode.ENGINE_ERROR, "legacy error", retryable), errorIssue(view.disposition))
            assertEquals(LexicalAbsence.ERROR, absence(view.dictionarySenses))
        }
    }

    @Test
    fun fakeSeparatesNoMatchNoDirectEquivalentAbstentionAndResourceError() = runBlocking {
        val noMatch = LexicalIssue(LexicalIssueCode.NO_MATCH)
        val noEquivalent = LexicalIssue(LexicalIssueCode.NO_DIRECT_EQUIVALENT)
        val abstained = LexicalIssue(LexicalIssueCode.ABSTAINED)
        val resourceError = LexicalIssue(LexicalIssueCode.RESOURCE_UNAVAILABLE, retryable = true)
        val sense = DictionarySense("synthetic", null, null, null, "test gloss", provenance(LexicalRole.DICTIONARY))
        val dictionary = LexicalPart.Available(DictionarySenses(sense, emptyList()), sense.provenance)
        val outcomes = listOf(
            LexicalDisposition.Abstain(noMatch) to LexicalAbsence.NO_MATCH,
            LexicalDisposition.Abstain(noEquivalent) to LexicalAbsence.NO_DIRECT_EQUIVALENT,
            LexicalDisposition.Abstain(abstained) to LexicalAbsence.ABSTAINED,
            LexicalDisposition.Error(resourceError) to LexicalAbsence.ERROR,
        )
        for ((disposition, reason) in outcomes) {
            val fake = FakePort {
                LexicalLookupResult(
                    request = it,
                    disposition = disposition,
                    contextualTranslations = LexicalPart.Absent(reason, provenance(LexicalRole.CONTEXTUAL_TRANSLATION)),
                    dictionarySenses = if (reason == LexicalAbsence.NO_DIRECT_EQUIVALENT) dictionary else LexicalPart.Absent(reason),
                )
            }
            val view = projection(ReadOnlyLexicalLookup(fake).lookup(tapRequest()))
            assertEquals(disposition, view.disposition)
            assertEquals(reason, absence(view.contextualTranslations))
            if (reason == LexicalAbsence.NO_DIRECT_EQUIVALENT) {
                val retained = requireNotNull(available(view.dictionarySenses).primary)
                assertEquals("test gloss", retained.gloss)
                assertNull(retained.reference)
                assertNull(retained.lemma)
            }
        }
    }

    @Test
    fun legacyResolvedWithoutEitherTranslationIsRejected() = runBlocking {
        val oldPort = LegacyStub { WordAnalysis.Resolved(it, meaning("missing-text", gloss = null)) }
        val lookup = ReadOnlyLexicalLookup(LegacyLanguageCoreAdapter(oldPort))

        assertEquals(LexicalIssueCode.INVALID_RESULT, rejection(lookup.lookup(tapRequest())).code)
    }

    @Test
    fun selectedRequiresUsableDesignatedTextEvenWithAUsableAlternative() = runBlocking {
        val dictionary = provenance(LexicalRole.DICTIONARY)
        val alternative = DictionarySense("synthetic", null, null, null, "to give", dictionary)
        val unusableGlosses = mapOf("missing" to null, "blank" to " \t", "malformed UTF-16" to "\uD800")
        for ((label, gloss) in unusableGlosses) {
            val lookup = ReadOnlyLexicalLookup(FakePort {
                LexicalLookupResult(
                    request = it,
                    disposition = LexicalDisposition.Selected,
                    dictionarySenses = LexicalPart.Available(
                        DictionarySenses(alternative.copy(gloss = gloss), listOf(alternative)),
                        dictionary,
                    ),
                )
            })
            assertEquals(LexicalIssueCode.INVALID_RESULT, rejection(lookup.lookup(tapRequest())).code, label)
        }
    }

    @Test
    fun ambiguousRequiresTwoDistinctAlternativesInAnUnselectedPart() = runBlocking {
        val request = tapRequest()
        val ambiguous = LexicalLookupResult(request, LexicalDisposition.Ambiguous())
        val translation = ContextualTranslation("gave", provenance(LexicalRole.CONTEXTUAL_TRANSLATION))
        val dictionary = provenance(LexicalRole.DICTIONARY)
        val first = DictionarySense("synthetic", DictionarySenseRef("synthetic", "A", null), null, null, "to give", dictionary)
        val second = first.copy(reference = first.reference?.copy(opaqueId = "B"))
        val primaryOnly = ambiguous.copy(
            contextualTranslations = LexicalPart.Available(ContextualTranslations(translation), translation.provenance),
        )
        val invalid = mapOf(
            "no lexical parts" to ambiguous,
            "lone primary" to primaryOnly,
            "single alternative" to ambiguous.copy(
                dictionarySenses = LexicalPart.Available(DictionarySenses(null, listOf(first)), dictionary),
            ),
            "duplicate dictionary records" to ambiguous.copy(
                dictionarySenses = LexicalPart.Available(DictionarySenses(null, listOf(first, first)), dictionary),
            ),
            "duplicate contextual records" to ambiguous.copy(
                contextualTranslations = LexicalPart.Available(
                    ContextualTranslations(null, listOf(translation, translation)),
                    translation.provenance,
                ),
            ),
            "alternatives alongside a primary in the same part" to ambiguous.copy(
                dictionarySenses = LexicalPart.Available(DictionarySenses(first, listOf(first, second)), dictionary),
            ),
            "one alternative in each part" to ambiguous.copy(
                contextualTranslations = LexicalPart.Available(
                    ContextualTranslations(null, listOf(translation)),
                    translation.provenance,
                ),
                dictionarySenses = LexicalPart.Available(DictionarySenses(null, listOf(first)), dictionary),
            ),
        )
        for ((label, result) in invalid) {
            val lookup = ReadOnlyLexicalLookup(FakePort { result })
            val rejected = assertIs<ReadOnlyLexicalLookup.Rejected>(lookup.lookup(request), label)
            assertEquals(LexicalIssueCode.INVALID_RESULT, rejected.issue.code, label)
        }
    }

    @Test
    fun ambiguousPartKeepsItsAlternativesAlongsideAnIndependentPrimary() = runBlocking {
        val translation = ContextualTranslation("gave", provenance(LexicalRole.CONTEXTUAL_TRANSLATION))
        val dictionary = provenance(LexicalRole.DICTIONARY)
        val first = DictionarySense("synthetic", DictionarySenseRef("synthetic", "B", null), null, null, "to give", dictionary)
        val second = first.copy(reference = first.reference?.copy(opaqueId = "A"))
        val contextualPrimary = LexicalPart.Available(ContextualTranslations(translation), translation.provenance)
        val sameGlossAlternatives = LexicalPart.Available(DictionarySenses(null, listOf(first, second)), dictionary)
        val contextualAlternatives = LexicalPart.Available(
            ContextualTranslations(null, listOf(translation, translation.copy(text = "handed over"))),
            translation.provenance,
        )
        val dictionaryPrimary = LexicalPart.Available(DictionarySenses(first, emptyList()), dictionary)
        val disposition = LexicalDisposition.Ambiguous("multiple readings")

        for ((contextual, senses) in listOf(
            contextualPrimary to sameGlossAlternatives,
            contextualAlternatives to dictionaryPrimary,
        )) {
            val lookup = ReadOnlyLexicalLookup(FakePort {
                LexicalLookupResult(it, disposition, contextualTranslations = contextual, dictionarySenses = senses)
            })
            val view = projection(lookup.lookup(tapRequest()))
            assertEquals(disposition, view.disposition)
            assertEquals(contextual, view.contextualTranslations)
            assertEquals(senses, view.dictionarySenses)
        }
    }

    @Test
    fun noDirectEquivalentRequiresMeaningfulContextualProvenance() = runBlocking {
        val request = tapRequest()
        val valid = provenance(LexicalRole.CONTEXTUAL_TRANSLATION)
        val invalid = mapOf(
            "missing" to null,
            "wrong role" to valid.copy(role = LexicalRole.DICTIONARY),
            "blank implementation" to valid.copy(implementation = " "),
            "blank implementation version" to valid.copy(implementationVersion = ""),
            "blank resource ID" to valid.copy(resource = LexicalResource(" ", null)),
            "blank resource version" to valid.copy(resource = LexicalResource("synthetic", "")),
        )
        for ((label, evidence) in invalid) {
            val lookup = ReadOnlyLexicalLookup(FakePort {
                LexicalLookupResult(
                    request = it,
                    disposition = LexicalDisposition.Abstain(LexicalIssue(LexicalIssueCode.NO_DIRECT_EQUIVALENT)),
                    contextualTranslations = LexicalPart.Absent(LexicalAbsence.NO_DIRECT_EQUIVALENT, evidence),
                )
            })
            val rejected = assertIs<ReadOnlyLexicalLookup.Rejected>(lookup.lookup(request), label)
            assertEquals(LexicalIssueCode.INVALID_RESULT, rejected.issue.code, label)
        }
    }

    @Test
    fun noDirectEquivalentAbstentionRequiresMatchingContextualAbsence() = runBlocking {
        val request = tapRequest()
        val translation = ContextualTranslation("gave", provenance(LexicalRole.CONTEXTUAL_TRANSLATION))
        val invalid = listOf(
            LexicalPart.Absent(LexicalAbsence.NO_MATCH, translation.provenance),
            LexicalPart.Available(ContextualTranslations(translation), translation.provenance),
        )
        for (contextual in invalid) {
            val lookup = ReadOnlyLexicalLookup(FakePort {
                LexicalLookupResult(
                    request = it,
                    disposition = LexicalDisposition.Abstain(LexicalIssue(LexicalIssueCode.NO_DIRECT_EQUIVALENT)),
                    contextualTranslations = contextual,
                )
            })
            assertEquals(LexicalIssueCode.INVALID_RESULT, rejection(lookup.lookup(request)).code)
        }
    }

    @Test
    fun dictionaryOnlySelectionPreservesSupportedContextualAbsenceAndOptionalParts() = runBlocking {
        val request = tapRequest()
        val dictionary = provenance(LexicalRole.DICTIONARY)
        val sense = DictionarySense("synthetic", null, null, null, "to give", dictionary)
        val senses = LexicalPart.Available(DictionarySenses(sense, emptyList()), dictionary)
        val missingMorphology = LexicalPart.Absent(LexicalAbsence.UNAVAILABLE)
        val evidence = LexicalProvenance(LexicalRole.CONTEXTUAL_TRANSLATION, "fake-port", null)
        val contextVariants = listOf(
            evidence,
            evidence.copy(resource = LexicalResource("synthetic", null)),
        )
        for (contextEvidence in contextVariants) {
            val contextual = LexicalPart.Absent(LexicalAbsence.NO_DIRECT_EQUIVALENT, contextEvidence)
            val lookup = ReadOnlyLexicalLookup(FakePort {
                LexicalLookupResult(
                    request = it,
                    disposition = LexicalDisposition.Selected,
                    contextualTranslations = contextual,
                    dictionarySenses = senses,
                    morphology = missingMorphology,
                )
            })
            val view = projection(lookup.lookup(request))
            assertEquals(LexicalDisposition.Selected, view.disposition)
            assertEquals(contextual, view.contextualTranslations)
            assertEquals(senses, view.dictionarySenses)
            assertEquals(missingMorphology, view.morphology)
        }
    }

    @Test
    fun selectedDictionaryDoesNotExcuseAnUnsupportedContextualAbsence() = runBlocking {
        val request = tapRequest()
        val dictionary = provenance(LexicalRole.DICTIONARY)
        val sense = DictionarySense("synthetic", null, null, null, "to give", dictionary)
        val lookup = ReadOnlyLexicalLookup(FakePort {
            LexicalLookupResult(
                request = it,
                disposition = LexicalDisposition.Selected,
                contextualTranslations = LexicalPart.Absent(LexicalAbsence.NO_DIRECT_EQUIVALENT),
                dictionarySenses = LexicalPart.Available(DictionarySenses(sense, emptyList()), dictionary),
            )
        })

        assertEquals(LexicalIssueCode.INVALID_RESULT, rejection(lookup.lookup(request)).code)
    }

    @Test
    fun consumerRejectsStaleIdentityAndInvalidSourceOrTargetEvidence() = runBlocking {
        val request = tapRequest()
        val valid = vectorResult(request)
        val unit = available(valid.detectedUnit)
        val translation = requireNotNull(available(valid.contextualTranslations).primary)
        val target = available(translation.targetEvidence)

        fun withSegments(segments: List<LexicalSpan>) = valid.copy(
            detectedUnit = LexicalPart.Available(unit.copy(sourceSegments = segments), provenance(LexicalRole.DETECTION)),
        )
        fun withTarget(evidence: TargetSpanEvidence): LexicalLookupResult {
            val changed = translation.copy(targetEvidence = LexicalPart.Available(evidence, provenance(LexicalRole.ALIGNMENT)))
            return valid.copy(contextualTranslations = LexicalPart.Available(ContextualTranslations(changed), changed.provenance))
        }

        val invalid = mapOf(
            "contract version" to valid.copy(contractVersion = 2),
            "selected without primary" to LexicalLookupResult(request, LexicalDisposition.Selected),
            "document identity" to valid.copy(request = request.copy(contentHash = "different document")),
            "revision" to valid.copy(request = request.copy(blocksRevision = request.blocksRevision + 1)),
            "tap identity" to valid.copy(request = request.copy(originalTapUtf16 = 9)),
            "empty source" to withSegments(emptyList()),
            "reordered source" to withSegments(unit.sourceSegments.reversed()),
            "overlapping source" to withSegments(listOf(LexicalSpan(4, 10, "Se dio"), LexicalSpan(7, 10, "dio"))),
            "source mismatch" to withSegments(listOf(LexicalSpan(7, 10, "DIO"))),
            "split source" to withSegments(listOf(LexicalSpan(1, 3, request.blockText.substring(1, 3)))),
            "target hash" to withTarget(target.copy(targetTextHash = CanonicalHash.block("other"))),
            "target outside" to withTarget(target.copy(segments = listOf(LexicalSpan(4, 99, "realized")))),
            "target mismatch" to withTarget(target.copy(segments = listOf(LexicalSpan(4, 12, "Realized")))),
            "split target" to withTarget(
                TargetSpanEvidence("🙂", CanonicalHash.block("🙂"), listOf(LexicalSpan(0, 1, "🙂".take(1)))),
            ),
            "morphology source" to valid.copy(
                morphology = LexicalPart.Available(
                    listOf(MorphologicalAnalysis("dar", "VERB", sourceSpan = LexicalSpan(7, 10, "dar"))),
                    provenance(LexicalRole.MORPHOLOGY),
                ),
            ),
            "multiword source" to valid.copy(
                multiword = LexicalPart.Available(
                    MultiwordInfo("darse cuenta", unit.sourceSegments.reversed()),
                    provenance(LexicalRole.MULTIWORD),
                ),
            ),
        )
        for ((label, result) in invalid) {
            val lookup = ReadOnlyLexicalLookup(FakePort { result })
            assertEquals(LexicalIssueCode.INVALID_RESULT, rejection(lookup.lookup(request)).code, label)
        }
    }

    @Test
    fun legacyRejectsAnAnalysisOfADifferentWordTarget() = runBlocking {
        val oldPort = LegacyStub { WordAnalysis.Resolved(it.copy(blockId = "wrong-block"), meaning("id", "to give")) }
        val view = projection(ReadOnlyLexicalLookup(LegacyLanguageCoreAdapter(oldPort)).lookup(tapRequest()))

        assertEquals(LexicalIssueCode.INVALID_RESULT, errorIssue(view.disposition).code)
        assertEquals(LexicalAbsence.NOT_REQUESTED, absence(view.dictionarySenses))
        assertEquals(1, oldPort.targets.size)
    }

    @Test
    fun projectionKeepsItsOwnValidatedSourceTargetAndMorphologyData() = runBlocking {
        val request = tapRequest()
        val valid = vectorResult(request)
        val unit = available(valid.detectedUnit)
        val source = unit.sourceSegments.toMutableList()
        val translation = requireNotNull(available(valid.contextualTranslations).primary)
        val target = available(translation.targetEvidence)
        val targetSpans = target.segments.toMutableList()
        val features = mutableMapOf("Person" to "3")
        val contextual = translation.copy(
            targetEvidence = LexicalPart.Available(target.copy(segments = targetSpans), provenance(LexicalRole.ALIGNMENT)),
        )
        val fake = FakePort {
            valid.copy(
                detectedUnit = LexicalPart.Available(unit.copy(sourceSegments = source), provenance(LexicalRole.DETECTION)),
                contextualTranslations = LexicalPart.Available(ContextualTranslations(contextual), translation.provenance),
                morphology = LexicalPart.Available(
                    listOf(MorphologicalAnalysis("dar", "VERB", features, it.tokenHint)),
                    provenance(LexicalRole.MORPHOLOGY),
                ),
            )
        }
        val view = projection(ReadOnlyLexicalLookup(fake).lookup(request))
        source.clear()
        targetSpans.clear()
        features.clear()

        assertEquals(unit.sourceSegments, available(view.detectedUnit).sourceSegments)
        val projectedTranslation = requireNotNull(available(view.contextualTranslations).primary)
        assertEquals(target.segments, available(projectedTranslation.targetEvidence).segments)
        val morphology = available(view.morphology).single()
        assertEquals("dar", morphology.lemma)
        assertEquals(request.tokenHint, morphology.sourceSpan)
        assertEquals(mapOf("Person" to "3"), morphology.features)
    }

    @Test
    fun cancellationPropagatesFromBothPorts() = runBlocking {
        val cancelled = CancellationException("lookup cancelled")
        val legacy = LegacyLanguageCoreAdapter(LegacyStub { throw cancelled })
        val fake = FakePort { throw cancelled }
        for (port in listOf(legacy, fake)) {
            val failure = assertFailsWith<CancellationException> { ReadOnlyLexicalLookup(port).lookup(tapRequest()) }
            assertSame(cancelled, failure)
        }
    }

    private fun tapRequest(block: String = "🙂 ¿Se dio, por fin, cuenta del cambio?"): LexicalLookupRequest {
        val token = ReaderTokenizer.tokenAt(0, block, 8)
        return LexicalLookupRequest(
            documentId = "document",
            contentHash = "full-document-identity",
            documentModelVersion = "document-model-v1",
            blocksRevision = 3,
            blockId = "block-two",
            blockTextHash = CanonicalHash.block(block),
            blockText = block,
            contextText = block,
            contextStartInBlock = 0,
            sourceLanguageTag = "es",
            targetLanguageTag = "en",
            kind = LexicalRequestKind.LEXICAL_TAP,
            originalTapUtf16 = 8,
            tokenHint = token?.let { LexicalSpan(it.startUtf16, it.endUtf16, it.text) },
        )
    }

    private fun vectorResult(request: LexicalLookupRequest): LexicalLookupResult {
        val sourceSegments = listOf(LexicalSpan(4, 10, "Se dio"), LexicalSpan(21, 27, "cuenta"))
        val text = "She realized it."
        val target = TargetSpanEvidence(text, CanonicalHash.block(text), listOf(LexicalSpan(4, 12, "realized")))
        val translation = ContextualTranslation(
            text = "realized",
            provenance = provenance(LexicalRole.CONTEXTUAL_TRANSLATION),
            targetEvidence = LexicalPart.Available(target, provenance(LexicalRole.ALIGNMENT)),
        )
        return LexicalLookupResult(
            request = request,
            disposition = LexicalDisposition.Selected,
            engine = LexicalEngineInfo("fake-port", "test-v2", LexicalRequestKind.entries.toSet(), "test-generation"),
            detectedUnit = LexicalPart.Available(
                DetectedLexicalUnit("Se dio cuenta", DetectedUnitKind.MULTIWORD, sourceSegments),
                provenance(LexicalRole.DETECTION),
            ),
            contextualTranslations = LexicalPart.Available(ContextualTranslations(translation), translation.provenance),
            multiword = LexicalPart.Available(MultiwordInfo("darse cuenta", sourceSegments), provenance(LexicalRole.MULTIWORD)),
            morphology = LexicalPart.Absent(LexicalAbsence.UNAVAILABLE, provenance(LexicalRole.MORPHOLOGY)),
        )
    }

    private fun provenance(role: LexicalRole) =
        LexicalProvenance(role, "fake-port", "test-v2", LexicalResource("synthetic", "v1"))

    private fun meaning(id: String, gloss: String?, contextual: String? = null) = LexicalMeaning(
        meaningId = id,
        form = "dio",
        lemma = "dar",
        pos = "verb",
        translation = gloss,
        contextualTranslation = contextual,
        sourceId = "test-source",
        sourceVersion = "test-v1",
        licenseId = "test-license",
    )

    private fun projection(result: ReadOnlyLexicalLookup.Result) = assertIs<ReadOnlyLexicalLookup.Projection>(result)
    private fun rejection(result: ReadOnlyLexicalLookup.Result) = assertIs<ReadOnlyLexicalLookup.Rejected>(result).issue
    private fun errorIssue(disposition: LexicalDisposition) = assertIs<LexicalDisposition.Error>(disposition).issue
    private fun <T> available(part: LexicalPart<T>): T = assertIs<LexicalPart.Available<T>>(part).value
    private fun absence(part: LexicalPart<*>): LexicalAbsence = assertIs<LexicalPart.Absent>(part).reason

    private class FakePort(private val answer: suspend (LexicalLookupRequest) -> LexicalLookupResult) : LexicalLookupPort {
        val requests = mutableListOf<LexicalLookupRequest>()

        override suspend fun analyze(request: LexicalLookupRequest): LexicalLookupResult {
            requests += request
            return answer(request)
        }
    }

    private class LegacyStub(private val answer: suspend (WordTarget) -> WordAnalysis) : LanguageCore {
        override val version = "legacy-stub-v7"
        val targets = mutableListOf<WordTarget>()

        override suspend fun analyze(target: WordTarget): WordAnalysis {
            targets += target
            return answer(target)
        }
    }
}
