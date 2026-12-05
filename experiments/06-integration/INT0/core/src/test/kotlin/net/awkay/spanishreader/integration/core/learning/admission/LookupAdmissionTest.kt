package net.awkay.spanishreader.integration.core.learning.admission

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import net.awkay.spanishreader.integration.core.language.contract.ContextualTranslation
import net.awkay.spanishreader.integration.core.language.contract.ContextualTranslations
import net.awkay.spanishreader.integration.core.language.contract.DetectedLexicalUnit
import net.awkay.spanishreader.integration.core.language.contract.DetectedUnitKind
import net.awkay.spanishreader.integration.core.language.contract.DictionarySense
import net.awkay.spanishreader.integration.core.language.contract.DictionarySenseRef
import net.awkay.spanishreader.integration.core.language.contract.DictionarySenses
import net.awkay.spanishreader.integration.core.language.contract.LexicalAbsence
import net.awkay.spanishreader.integration.core.language.contract.LexicalDisposition
import net.awkay.spanishreader.integration.core.language.contract.LexicalEngineInfo
import net.awkay.spanishreader.integration.core.language.contract.LexicalIssue
import net.awkay.spanishreader.integration.core.language.contract.LexicalIssueCode
import net.awkay.spanishreader.integration.core.language.contract.LexicalLookupPort
import net.awkay.spanishreader.integration.core.language.contract.LexicalLookupRequest
import net.awkay.spanishreader.integration.core.language.contract.LexicalLookupResult
import net.awkay.spanishreader.integration.core.language.contract.LexicalPart
import net.awkay.spanishreader.integration.core.language.contract.LexicalProvenance
import net.awkay.spanishreader.integration.core.language.contract.LexicalRequestKind
import net.awkay.spanishreader.integration.core.language.contract.LexicalResource
import net.awkay.spanishreader.integration.core.language.contract.LexicalRole
import net.awkay.spanishreader.integration.core.language.contract.LexicalSpan
import net.awkay.spanishreader.integration.core.language.contract.MorphologicalAnalysis
import net.awkay.spanishreader.integration.core.language.contract.TargetSpanEvidence
import net.awkay.spanishreader.integration.core.model.CanonicalHash
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class LookupAdmissionTest {
    @Test
    fun contextualReadyDoesNotWriteAndVisibleReplayKeepsOneEvent() = runTest {
        val rig = Rig()
        val focus = rig.begin()
        val prepared = rig.prepareContext(focus, "context")

        assertTrue(rig.model.history().isEmpty())
        val write = rig.accept(focus, prepared)
        assertTrue(rig.model.history().isEmpty())
        rig.commit(write)

        val event = rig.event(focus)
        val snapshot = event.firstDisplay
        val content = snapshot.content as DisplayContent.Contextual
        val translation = content.translations.value.single().translation
        assertEquals(LookupEventId("id-1"), event.id)
        assertEquals(focus.request, event.request)
        assertEquals(focus.generation, event.generation)
        assertEquals("context", snapshot.presentationId)
        assertEquals(101L, snapshot.admittedAt)
        assertEquals(ProvisionalUnitId("id-2"), snapshot.provisionalUnitId)
        assertEquals("bench", translation.text)
        assertEquals(CONTEXT, translation.provenance)
        assertEquals(CONTEXT, content.translations.provenance)
        assertEquals(ENGINE, content.engine)
        assertEquals(LexicalPart.Absent(LexicalAbsence.NOT_REQUESTED), content.detectedUnit)
        assertEquals(LexicalPart.Absent(LexicalAbsence.NOT_REQUESTED), translation.targetEvidence)
        assertNull(translation.dictionarySenseRef)
        assertEquals(listOf(TOKEN), content.sourceSegments)
        assertSame(write, (rig.visible(focus, prepared) as Admission.Replay).write)
        assertEquals(CommitResult.ALREADY_COMMITTED, rig.model.commit(write))
        assertEquals(listOf(event), rig.model.history())
    }

    @Test
    fun visibleFallbackThenDelayedContextAppendsWithoutChangingTheFirstDisplay() = runTest {
        val rig = Rig()
        val focus = rig.begin()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val context = async {
            rig.model.analyze(focus, fake {
                started.complete(Unit)
                release.await()
                contextual(it, "riverside")
            })
        }
        started.await()
        val fallback = sense("legacy-a", gloss = "river bank")
        rig.commit(rig.accept(focus, rig.prepareDictionary(focus, "fallback", fallback)))
        val first = rig.event(focus).firstDisplay

        release.complete(Unit)
        val prepared = rig.model.prepareContextual(context.await(), "context", listOf(0))
        assertEquals(listOf(first), rig.event(focus).snapshots)
        rig.commit(rig.accept(focus, prepared))

        val event = rig.event(focus)
        assertEquals(1, rig.model.history().size)
        assertEquals(listOf("fallback", "context"), event.snapshots.map { it.presentationId })
        assertSame(first, event.firstDisplay)
        assertEquals("river bank", (first.content as DisplayContent.Dictionary).candidates.single().sense.gloss)
        assertNull(first.provisionalUnitId)
        val second = event.snapshots[1]
        assertEquals("riverside", (second.content as DisplayContent.Contextual).translations.value.single().translation.text)
        assertNotNull(second.provisionalUnitId)
        assertEquals(listOf(101L, 102L), event.snapshots.map { it.admittedAt })
        assertNull(event.choice)
    }

    @Test
    fun contextThenDictionaryKeepsReferenceAsEvidenceAndHiddenSecondPartDoesNotWrite() = runTest {
        val rig = Rig()
        val focus = rig.begin()
        val reference = sense("legacy-b")
        val context = rig.prepareContext(focus, "context", reference = reference.reference)
        rig.commit(rig.accept(focus, context))
        val first = rig.event(focus).firstDisplay
        val card = rig.prepareDictionary(focus, "dictionary", reference)

        assertEquals(rejected(Admission.Reason.NOT_VISIBLE), rig.visible(focus, card, Visibility.CLIPPED_OUT))
        assertEquals(listOf(first), rig.event(focus).snapshots)
        rig.commit(rig.accept(focus, card))
        val event = rig.event(focus)

        assertEquals(1, rig.model.history().size)
        assertEquals(listOf("context", "dictionary"), event.snapshots.map { it.presentationId })
        assertSame(first, event.firstDisplay)
        assertNotNull(first.provisionalUnitId)
        assertNull(event.snapshots[1].provisionalUnitId)
        assertEquals(reference.reference, (event.snapshots[1].content as DisplayContent.Dictionary)
            .candidates.single().sense.reference)
        assertEquals(reference.reference, (first.content as DisplayContent.Contextual)
            .translations.value.single().translation.dictionarySenseRef)
        assertNull(event.choice)
    }

    @Test
    fun identicalDictionaryEvidenceOnTwoSurfacesReplaysAndReservesBothPresentationIds() = runTest {
        val rig = Rig()
        val focus = rig.begin()
        val original = sense("legacy-c")
        val write = rig.accept(focus, rig.prepareDictionary(focus, "popover", original))
        rig.commit(write)
        val full = rig.prepareDictionary(focus, "full-card", original)

        assertSame(write, (rig.visible(focus, full) as Admission.Replay).write)
        assertEquals(CommitResult.ALREADY_COMMITTED, rig.model.commit(write))
        val conflicting = rig.prepareDictionary(focus, "full-card", original.copy(gloss = "other"))
        assertEquals(rejected(Admission.Reason.CONFLICT), rig.visible(focus, conflicting))
        assertEquals(listOf("popover"), rig.event(focus).snapshots.map { it.presentationId })
    }

    @Test
    fun missingErrorAndAbstainHaveNoEventAndOffscreenCannotAdmitSuccess() = runTest {
        val rig = Rig()
        val focus = rig.begin()
        val outcomes = listOf(
            LexicalDisposition.Abstain(LexicalIssue(LexicalIssueCode.NO_MATCH)),
            LexicalDisposition.Abstain(LexicalIssue(LexicalIssueCode.ABSTAINED)),
            LexicalDisposition.Error(LexicalIssue(LexicalIssueCode.ENGINE_ERROR)),
        )
        for (outcome in outcomes) {
            val result = rig.model.analyze(focus, fake { LexicalLookupResult(it, outcome) })
            assertTrue(result is LookupAnalysis.Ready)
            assertNull(rig.model.prepareContextual(result, "no-context", listOf(0)))
            assertNull(rig.model.prepareDictionary(result, "no-dictionary", listOf(0)))
            assertEquals(rejected(Admission.Reason.INVALID_PRESENTATION), rig.visible(focus, null))
        }
        val prepared = rig.prepareContext(focus, "usable")
        for (visibility in listOf(Visibility.OFFSCREEN, Visibility.CLIPPED_OUT, Visibility.INELIGIBLE)) {
            assertEquals(rejected(Admission.Reason.NOT_VISIBLE), rig.visible(focus, prepared, visibility))
        }
        assertTrue(rig.model.history().isEmpty())
        rig.commit(rig.accept(focus, prepared))
        assertEquals("usable", rig.event(focus).firstDisplay.presentationId)
    }

    @Test
    fun independentlyValidFallbackSurvivesContextFailureWithoutBorrowingDetectedMwe() = runTest {
        val rig = Rig()
        val request = request(block = "se dio cuenta", token = LexicalSpan(3, 6, "dio"), tap = 4)
        val focus = rig.begin(request)
        val mwe = LexicalSpan(0, 13, "se dio cuenta")
        val visible = sense("legacy-word", gloss = "gave")
        val failed = rig.model.analyze(focus, fake {
            dictionary(it, visible).copy(
                disposition = LexicalDisposition.Error(LexicalIssue(LexicalIssueCode.ENGINE_ERROR)),
                detectedUnit = detected(mwe, DetectedUnitKind.MULTIWORD),
                contextualTranslations = LexicalPart.Absent(LexicalAbsence.ERROR, CONTEXT),
            )
        })
        assertNull(rig.model.prepareContextual(failed, "context", listOf(0)))

        val fallback = rig.model.prepareDictionary(failed, "dictionary", listOf(0))
        rig.commit(rig.accept(focus, fallback))
        val event = rig.event(focus)
        val stored = event.firstDisplay.content as DisplayContent.Dictionary
        assertEquals(listOf(request.tokenHint), stored.sourceSegments)
        assertEquals(visible, stored.candidates.single().sense)
        assertEquals(DICTIONARY, stored.provenance)
        assertEquals(PartSelection.PRIMARY_DESIGNATED, stored.partSelection)
        assertEquals(CandidateRole.PRIMARY, stored.candidates.single().role)
        assertEquals(LexicalDisposition.Error(LexicalIssue(LexicalIssueCode.ENGINE_ERROR)), stored.disposition)
        assertNull(event.firstDisplay.provisionalUnitId)
    }

    @Test
    fun invalidRequestsAndInvalidResultsCannotProduceAPresentation() = runTest {
        val rig = Rig()
        val malformedBlock = rig.begin(request().copy(blockTextHash = "mismatch"))
        val badRequest = rig.model.analyze(malformedBlock, fake { error("Gate must reject before calling the port") })
        assertEquals(LexicalIssueCode.INVALID_REQUEST, (badRequest as LookupAnalysis.Rejected).issue.code)

        val focus = rig.begin()
        val incorrectTarget = LexicalPart.Available(
            TargetSpanEvidence("A bench", "wrong hash", listOf(LexicalSpan(2, 7, "bench"))), ALIGNMENT,
        )
        val badBuilders: List<(LexicalLookupRequest) -> LexicalLookupResult> = listOf(
            { contextual(it, text = " ") },
            { contextual(it, evidence = incorrectTarget) },
            { contextual(it, detected = detected(LexicalSpan(0, 5, "other"))) },
            { contextual(it).copy(request = it.copy(documentId = "other-document")) },
            { contextual(it).copy(contractVersion = -1) },
        )
        for (build in badBuilders) {
            val result = rig.model.analyze(focus, fake(build))
            assertEquals(LexicalIssueCode.INVALID_RESULT, (result as LookupAnalysis.Rejected).issue.code)
            assertNull(rig.model.prepareContextual(result, "invalid", listOf(0)))
        }
        assertTrue(rig.model.history().isEmpty())
    }

    @Test
    fun sameOccurrenceReusesOnlyProvisionalIdAcrossIndependentInteractions() = runTest {
        val rig = Rig()
        val original = request()
        suspend fun record(req: LexicalLookupRequest, detected: LexicalPart<DetectedLexicalUnit> = absent()): LookupEvent {
            val focus = rig.begin(req)
            rig.commit(rig.accept(focus, rig.prepareContext(focus, "same-text", detected = detected)))
            return rig.event(focus)
        }

        val first = record(original)
        val same = record(original.copy(originalTapUtf16 = 2))
        val otherToken = record(request(token = LexicalSpan(8, 13, "banco"), tap = 9))
        val otherDocument = record(original.copy(documentId = "another"))
        val otherRevision = record(original.copy(blocksRevision = 2))
        val otherPair = record(original.copy(targetLanguageTag = "en-GB"))
        val expression = record(original, detected(LexicalSpan(0, 7, "banco y"), DetectedUnitKind.MULTIWORD))
        val events = listOf(first, same, otherToken, otherDocument, otherRevision, otherPair, expression)

        assertEquals(7, rig.model.history().size)
        assertEquals(7, events.map { it.id }.toSet().size)
        assertEquals(6, events.map { it.firstDisplay.provisionalUnitId }.toSet().size)
        assertEquals(first.firstDisplay.provisionalUnitId, same.firstDisplay.provisionalUnitId)
        assertEquals(listOf(TOKEN), (first.firstDisplay.content as DisplayContent.Contextual).sourceSegments)
        assertEquals(listOf(LexicalSpan(0, 7, "banco y")),
            (expression.firstDisplay.content as DisplayContent.Contextual).sourceSegments)
        assertNotEquals(first.firstDisplay.provisionalUnitId, expression.firstDisplay.provisionalUnitId)
    }

    @Test
    fun equalGlossKeepsDistinctVisibleChoicesAndRejectsAnUnshownCandidate() = runTest {
        val rig = Rig()
        val focus = rig.begin()
        val one = sense("first")
        val hidden = sense("hidden")
        val two = sense("second")
        val valid = rig.model.analyze(focus, fake { dictionary(it, one, hidden, two) })
        val prepared = rig.model.prepareDictionary(valid, "alternatives", listOf(2, 0))

        assertEquals(rejected(Admission.Reason.CANDIDATE_NOT_VISIBLE),
            rig.model.admitChoice(focus, focus.generation, "alternatives", 2))
        rig.commit(rig.accept(focus, prepared))
        val first = rig.event(focus).firstDisplay
        val content = first.content as DisplayContent.Dictionary
        assertEquals(listOf(2, 0), content.candidates.map { it.slot })
        assertEquals(listOf(two.reference, one.reference), content.candidates.map { it.sense.reference })
        assertEquals(listOf("bench", "bench"), content.candidates.map { it.sense.gloss })
        assertNull(rig.event(focus).choice)
        assertEquals(rejected(Admission.Reason.CANDIDATE_NOT_VISIBLE),
            rig.model.admitChoice(focus, focus.generation, "alternatives", 1))
        assertEquals(rejected(Admission.Reason.CANDIDATE_NOT_VISIBLE),
            rig.model.admitChoice(focus, focus.generation, "unknown", 0))

        val choose = rig.model.admitChoice(focus, focus.generation, "alternatives", 2) as Admission.Accepted
        assertNull(rig.event(focus).choice)
        rig.commit(choose.write)
        assertEquals(DictionaryChoice("alternatives", 2, 102L), rig.event(focus).choice)
        assertSame(first, rig.event(focus).firstDisplay)
        assertSame(choose.write,
            (rig.model.admitChoice(focus, focus.generation, "alternatives", 2) as Admission.Replay).write)
        assertEquals(CommitResult.ALREADY_COMMITTED, rig.model.commit(choose.write))
        assertEquals(rejected(Admission.Reason.CONFLICT),
            rig.model.admitChoice(focus, focus.generation, "alternatives", 0))
        rig.model.close(focus)
        assertEquals(rejected(Admission.Reason.STALE),
            rig.model.admitChoice(focus, focus.generation, "alternatives", 2))
    }

    @Test
    fun oneVisibleAmbiguousDictionaryCandidateDoesNotBecomeASelectedPrimary() = runTest {
        val rig = Rig()
        val focus = rig.begin()
        val candidate = sense("same-sense")
        val ambiguous = rig.model.analyze(focus, fake {
            dictionary(it, candidate, sense("hidden-sense", gloss = "unshown"))
        })
        val firstWrite = rig.accept(focus, rig.model.prepareDictionary(ambiguous, "ambiguous", listOf(0)))
        rig.commit(firstWrite)
        val first = rig.event(focus).firstDisplay

        val otherSurface = rig.model.prepareDictionary(ambiguous, "ambiguous-full-card", listOf(0))
        assertSame(firstWrite, (rig.visible(focus, otherSurface) as Admission.Replay).write)

        val selected = rig.prepareDictionary(focus, "selected", candidate)
        rig.commit(rig.accept(focus, selected))

        val event = rig.event(focus)
        val initialContent = first.content as DisplayContent.Dictionary
        val laterContent = event.snapshots[1].content as DisplayContent.Dictionary
        assertEquals(listOf("ambiguous", "selected"), event.snapshots.map { it.presentationId })
        assertSame(first, event.firstDisplay)
        assertEquals(PartSelection.AMBIGUOUS, initialContent.partSelection)
        assertEquals(PartSelection.PRIMARY_DESIGNATED, laterContent.partSelection)
        assertTrue(initialContent.disposition is LexicalDisposition.Ambiguous)
        assertEquals(LexicalDisposition.Selected, laterContent.disposition)
        assertEquals(
            VisibleDictionaryCandidate(0, CandidateRole.ALTERNATIVE, candidate), initialContent.candidates.single(),
        )
        assertEquals(
            VisibleDictionaryCandidate(0, CandidateRole.PRIMARY, candidate), laterContent.candidates.single(),
        )
        assertNull(event.choice)
        assertEquals(1, rig.model.history().size)
    }

    @Test
    fun contextualSubsetKeepsItsOwnPartSelectionAndOriginalCandidateRole() = runTest {
        val rig = Rig()
        val focus = rig.begin()
        val visible = ContextualTranslation("bench", CONTEXT)
        val hidden = ContextualTranslation("unshown", CONTEXT)
        // The global selection is supported by a dictionary primary. The
        // contextual part still has two alternatives and no designated primary.
        val ambiguousPart = rig.model.analyze(focus, fake {
            dictionary(it, sense("dictionary-primary")).copy(
                engine = ENGINE,
                contextualTranslations = LexicalPart.Available(
                    ContextualTranslations(null, listOf(visible, hidden)), CONTEXT,
                ),
            )
        })
        val firstWrite = rig.accept(focus, rig.model.prepareContextual(ambiguousPart, "ambiguous-part", listOf(0)))
        rig.commit(firstWrite)
        val first = rig.event(focus).firstDisplay
        rig.commit(rig.accept(focus, rig.prepareContext(focus, "contextual-primary")))

        val hiddenPrimary = rig.model.analyze(focus, fake {
            contextual(it).copy(
                contextualTranslations = LexicalPart.Available(
                    ContextualTranslations(hidden, listOf(visible)), CONTEXT,
                ),
            )
        })
        val alternative = rig.model.prepareContextual(hiddenPrimary, "hidden-primary", listOf(1))
        rig.commit(rig.accept(focus, alternative))

        val event = rig.event(focus)
        val parts = event.snapshots.map { it.content as DisplayContent.Contextual }
        assertSame(first, event.firstDisplay)
        assertEquals(listOf("ambiguous-part", "contextual-primary", "hidden-primary"),
            event.snapshots.map { it.presentationId })
        assertEquals(List(3) { LexicalDisposition.Selected }, parts.map { it.disposition })
        assertEquals(listOf(PartSelection.AMBIGUOUS, PartSelection.PRIMARY_DESIGNATED, PartSelection.PRIMARY_DESIGNATED),
            parts.map { it.partSelection })
        assertEquals(listOf(
            VisibleContextualTranslation(0, CandidateRole.ALTERNATIVE, visible),
            VisibleContextualTranslation(0, CandidateRole.PRIMARY, visible),
            VisibleContextualTranslation(1, CandidateRole.ALTERNATIVE, visible),
        ), parts.map { it.translations.value.single() })
        assertNull(event.choice)
        assertEquals(1, rig.model.history().size)
    }

    @Test
    fun dictionaryTapWithoutAGestureSpanCannotCreateASnapshot() = runTest {
        val rig = Rig()
        val focus = rig.begin(request().copy(tokenHint = null))
        val analysis = rig.model.analyze(focus, fake { dictionary(it, sense("dictionary-entry")) })

        assertTrue(analysis is LookupAnalysis.Ready)
        val prepared = rig.model.prepareDictionary(analysis, "missing-anchor", listOf(0))
        assertNull(prepared)
        assertEquals(rejected(Admission.Reason.INVALID_PRESENTATION), rig.visible(focus, prepared))
        assertTrue(rig.model.history().isEmpty())
    }

    @Test
    fun dictionaryHintOrSelectionOutsideContextCannotCreateASnapshot() = runTest {
        val rig = Rig()
        val clippedContext = request(contextStart = 8)
        val selection = clippedContext.copy(
            kind = LexicalRequestKind.LEXICAL_SELECTION, originalTapUtf16 = null, tokenHint = null, selectedSpan = TOKEN,
        )
        for (request in listOf(clippedContext, selection)) {
            val focus = rig.begin(request)
            val analysis = rig.model.analyze(focus, fake { dictionary(it, sense("dictionary-entry")) })

            assertTrue(analysis is LookupAnalysis.Ready)
            val prepared = rig.model.prepareDictionary(analysis, "out-of-context", listOf(0))
            assertNull(prepared)
            assertEquals(rejected(Admission.Reason.INVALID_PRESENTATION), rig.visible(focus, prepared))
        }
        assertTrue(rig.model.history().isEmpty())
    }

    @Test
    fun exactUtf16SourceAndTargetEvidenceSurvivesCallerListAndMapMutation() = runTest {
        val rig = Rig()
        val block = "🙂. Aquí se dio\u0301, sí, cuenta. Después dio\u0301."
        val token = LexicalSpan(12, 16, "dio\u0301")
        val request = request(block = block, token = token, tap = 14, contextStart = 4, contextEnd = 29)
        val focus = rig.begin(request)
        val exactSegments = listOf(LexicalSpan(9, 16, "se dio\u0301"), LexicalSpan(22, 28, "cuenta"))
        val source = exactSegments.toMutableList()
        val targetText = "🙂 She realized it."
        val target = mutableListOf(LexicalSpan(7, 15, "realized"))
        val hash = CanonicalHash.block(targetText)
        val features = mutableMapOf("Tense" to "Past")
        val analyses = mutableListOf(MorphologicalAnalysis("dar", "VERB", features, token))
        val contextualBits = mutableListOf(ContextualTranslation("unused", CONTEXT))
        val outcome = rig.model.analyze(focus, fake {
            contextual(
                it,
                text = "realized",
                detected = LexicalPart.Available(
                    DetectedLexicalUnit("se dio\u0301 cuenta", DetectedUnitKind.MULTIWORD, source), DETECTION,
                ),
            ).copy(
                contextualTranslations = LexicalPart.Available(
                    ContextualTranslations(
                        ContextualTranslation(
                            "realized", CONTEXT, targetEvidence = LexicalPart.Available(
                                TargetSpanEvidence(targetText, hash, target), ALIGNMENT,
                            ),
                        ),
                        contextualBits,
                    ), CONTEXT,
                ),
                morphology = LexicalPart.Available(analyses, MORPHOLOGY),
            )
        })
        source.clear()
        target.clear()
        features["Tense"] = "Present"
        analyses.clear()
        contextualBits.clear()

        val candidate = rig.model.prepareContextual(outcome, "exact", listOf(0))
        rig.commit(rig.accept(focus, candidate))
        val event = rig.event(focus)
        val stored = event.firstDisplay.content as DisplayContent.Contextual
        val translation = stored.translations.value.single().translation
        val targetEvidence = (translation.targetEvidence as LexicalPart.Available)
        val sourcePart = stored.detectedUnit as LexicalPart.Available
        val analysis = (stored.sourceMorphology as LexicalPart.Available).value.single()
        assertEquals(block, event.request.blockText)
        assertEquals("Aquí se dio\u0301, sí, cuenta.", event.request.contextText)
        assertEquals(4, event.request.contextStartInBlock)
        assertEquals(14, event.request.originalTapUtf16)
        assertEquals(token, event.request.tokenHint)
        assertEquals(exactSegments, stored.sourceSegments)
        assertEquals(exactSegments, sourcePart.value.sourceSegments)
        assertEquals(DETECTION, sourcePart.provenance)
        assertEquals("realized", translation.text)
        assertEquals(ALIGNMENT, targetEvidence.provenance)
        assertEquals(TargetSpanEvidence(targetText, hash, listOf(LexicalSpan(7, 15, "realized"))),
            targetEvidence.value)
        assertEquals(mapOf("Tense" to "Past"), analysis.features)
        assertThrows(UnsupportedOperationException::class.java) {
            (stored.sourceSegments as MutableList<LexicalSpan>).clear()
        }
        assertThrows(UnsupportedOperationException::class.java) {
            (analysis.features as MutableMap<String, String>).clear()
        }
        assertThrows(UnsupportedOperationException::class.java) {
            (event.snapshots as MutableList<DisplaySnapshot>).clear()
        }
        assertEquals(event, rig.event(focus))
    }

    @Test
    fun unrelatedRepeatedRangeAndSurrogateSplitAreRejectedWithoutSearchingTheText() = runTest {
        val rig = Rig()
        val focus = rig.begin()
        val wrongOccurrence = rig.model.analyze(focus, fake {
            contextual(it, detected = detected(LexicalSpan(8, 13, "banco")))
        })
        assertTrue(wrongOccurrence is LookupAnalysis.Ready)
        assertNull(rig.model.prepareContextual(wrongOccurrence, "wrong-repetition", listOf(0)))

        val unicode = request(block = "🙂 banco", token = LexicalSpan(3, 8, "banco"), tap = 4)
        val unicodeFocus = rig.begin(unicode)
        val split = rig.model.analyze(unicodeFocus, fake {
            contextual(it, detected = detected(LexicalSpan(1, 8, it.blockText.substring(1))))
        })
        assertEquals(LexicalIssueCode.INVALID_RESULT, (split as LookupAnalysis.Rejected).issue.code)
        val clippedContext = rig.begin(unicode.copy(contextText = "banco", contextStartInBlock = 3))
        val outsideContext = rig.model.analyze(clippedContext, fake {
            contextual(it, detected = detected(LexicalSpan(0, 8, "🙂 banco"), DetectedUnitKind.MULTIWORD))
        })
        assertNull(rig.model.prepareContextual(outsideContext, "outside-context", listOf(0)))
        assertTrue(rig.model.history().isEmpty())
    }

    @Test
    fun originalTapOutsideTheNearestHintIsPreservedWithItsOwnCoordinate() = runTest {
        val rig = Rig()
        val focus = rig.begin(request(block = "🙂 ¿Se dio, por fin?", token = LexicalSpan(7, 10, "dio"), tap = 10))
        val detected = detected(LexicalSpan(4, 10, "Se dio"), DetectedUnitKind.MULTIWORD)
        val context = rig.prepareContext(focus, "context", detected = detected)
        val fallback = rig.prepareDictionary(focus, "fallback", sense("legacy-dio"))
        rig.commit(rig.accept(focus, context))
        rig.commit(rig.accept(focus, fallback))

        val event = rig.event(focus)
        assertEquals(10, event.request.originalTapUtf16)
        assertEquals(LexicalSpan(7, 10, "dio"), event.request.tokenHint)
        assertTrue(10 !in checkNotNull(event.request.tokenHint))
        assertEquals(listOf(LexicalSpan(4, 10, "Se dio")), event.firstDisplay.content.sourceSegments)
        assertEquals(listOf(LexicalSpan(7, 10, "dio")), event.snapshots[1].content.sourceSegments)
    }

    @Test
    fun explicitSelectionSuppliesTheSourceWhenDetectionIsAbsent() = runTest {
        val rig = Rig()
        val selection = LexicalSpan(0, 7, "banco y")
        val request = request().copy(
            kind = LexicalRequestKind.LEXICAL_SELECTION, originalTapUtf16 = null, tokenHint = null, selectedSpan = selection,
        )
        val focus = rig.begin(request)
        rig.commit(rig.accept(focus, rig.prepareContext(focus, "selection")))
        val event = rig.event(focus)
        val stored = event.firstDisplay.content as DisplayContent.Contextual
        assertEquals(selection, event.request.selectedSpan)
        assertNull(event.request.originalTapUtf16)
        assertNull(event.request.tokenHint)
        assertEquals(LexicalPart.Absent(LexicalAbsence.NOT_REQUESTED), stored.detectedUnit)
        assertEquals(listOf(selection), stored.sourceSegments)
        assertNotNull(event.firstDisplay.provisionalUnitId)
    }

    @Test
    fun noncooperativeOldAnalysisCompletesAfterNewFocusAndCannotAdmit() = runTest {
        val rig = Rig()
        val old = rig.begin()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val oldResult = async {
            rig.model.analyze(old, fake { request ->
                withContext(NonCancellable) {
                    started.complete(Unit)
                    release.await()
                    contextual(request, "old")
                }
            })
        }
        started.await()
        val new = rig.begin(request(documentId = "new", revision = 2), DisplayGeneration(9, "resources-b"))
        val prepared = rig.prepareContext(new, "new", text = "new")
        rig.commit(rig.accept(new, prepared))
        release.complete(Unit)

        assertSame(LookupAnalysis.Stale, oldResult.await())
        assertEquals(rejected(Admission.Reason.STALE), rig.visible(old, prepared))
        assertEquals(listOf(new.eventId), rig.model.history().map { it.id })
        assertEquals("new", ((rig.event(new).firstDisplay.content as DisplayContent.Contextual)
            .translations.value.single().translation.text))
    }

    @Test
    fun resourceOnlyChangeRejectsOldDisplayAndKeepsTheExactOccurrenceIdentity() = runTest {
        val rig = Rig()
        val previous = rig.begin()
        val shown = rig.prepareContext(previous, "context")
        rig.commit(rig.accept(previous, shown))
        val pending = rig.prepareContext(previous, "next-display", text = "old generation")

        rig.model.close(previous)
        val current = rig.begin(previous.request, previous.generation.copy(resources = "resources-b"))
        val analysis = rig.model.analyze(current, fake {
            contextual(it, "new generation").copy(engine = ENGINE.copy(resourceGeneration = "resources-b"))
        })
        val currentDisplay = rig.model.prepareContextual(analysis, "context", listOf(0))
        assertEquals(rejected(Admission.Reason.STALE), rig.visible(previous, pending))
        assertEquals(rejected(Admission.Reason.STALE), rig.visible(current, pending))
        rig.commit(rig.accept(current, currentDisplay))

        val first = rig.event(previous)
        val second = rig.event(current)
        assertEquals(2, rig.model.history().size)
        assertNotEquals(first.id, second.id)
        assertEquals(first.firstDisplay.provisionalUnitId, second.firstDisplay.provisionalUnitId)
        assertEquals("resources-a", first.generation.resources)
        assertEquals("resources-b", second.generation.resources)
        assertEquals("resources-b", (second.firstDisplay.content as DisplayContent.Contextual).engine?.resourceGeneration)
    }

    @Test
    fun generationChangesAndCloseRejectOldCallbacksButPreserveAnAcceptedTicket() = runTest {
        val rig = Rig()
        val old = rig.begin()
        val oldDisplay = rig.prepareContext(old, "old")
        assertEquals(rejected(Admission.Reason.STALE),
            rig.model.admitDisplay(old, old.generation.copy(display = 2), oldDisplay, Visibility.VISIBLE))
        assertEquals(rejected(Admission.Reason.STALE),
            rig.model.admitDisplay(old, old.generation.copy(resources = "resources-b"), oldDisplay, Visibility.VISIBLE))
        val previouslyAdmitted = rig.accept(old, oldDisplay)

        rig.model.close(old)
        assertEquals(rejected(Admission.Reason.STALE), rig.visible(old, oldDisplay))
        val abandoned = rig.begin(request(revision = 2), DisplayGeneration(2, "resources-b"))
        val abandonedDisplay = rig.prepareContext(abandoned, "never-shown")
        rig.model.close(abandoned)
        assertEquals(rejected(Admission.Reason.STALE), rig.visible(abandoned, abandonedDisplay))

        val active = rig.begin(request(revision = 3), DisplayGeneration(3, "resources-c"))
        val activeDisplay = rig.prepareContext(active, "current")
        rig.model.close(old) // Stale dismissal must not close the active focus.
        assertEquals(rejected(Admission.Reason.STALE), rig.visible(active, oldDisplay))
        rig.commit(previouslyAdmitted)
        rig.commit(rig.accept(active, activeDisplay))

        assertEquals(listOf(old.eventId, active.eventId), rig.model.history().map { it.id })
        assertEquals(1, rig.event(old).request.blocksRevision)
        assertEquals(3, rig.event(active).request.blocksRevision)
        assertEquals(CommitResult.ALREADY_COMMITTED, rig.model.commit(previouslyAdmitted))
    }

    @Test
    fun samePresentationIdCannotOverwritePayloadWhilePendingOrCommitted() = runTest {
        val rig = Rig()
        val focus = rig.begin()
        val first = rig.prepareContext(focus, "stable-id", text = "first")
        val conflict = rig.prepareContext(focus, "stable-id", text = "second")
        val admitted = rig.accept(focus, first)

        assertEquals(rejected(Admission.Reason.CONFLICT), rig.visible(focus, conflict))
        rig.commit(admitted)
        assertEquals(rejected(Admission.Reason.CONFLICT), rig.visible(focus, conflict))
        val distinct = rig.prepareContext(focus, "actually-different", text = "second")
        rig.commit(rig.accept(focus, distinct))

        val event = rig.event(focus)
        assertEquals(listOf("first", "second"), event.snapshots.map {
            (it.content as DisplayContent.Contextual).translations.value.single().translation.text
        })
        assertEquals(1, event.snapshots.map { it.provisionalUnitId }.toSet().size)
        assertEquals(1, rig.model.history().size)
    }

    @Test
    fun failedCreationAndAppendLeaveNoPartialStateAndRetryInAdmissionOrderAfterClose() = runTest {
        val rig = Rig(WriteKind.CREATE_EVENT, WriteKind.APPEND_DISPLAY)
        val focus = rig.begin()
        val first = rig.prepareContext(focus, "first")
        val second = rig.prepareDictionary(focus, "second", sense("later"))
        val create = rig.accept(focus, first)
        assertEquals(CommitResult.FAILED, rig.model.commit(create))
        assertTrue(rig.model.history().isEmpty())
        val append = rig.accept(focus, second)
        assertEquals(CommitResult.WAITING_FOR_EARLIER_WRITE, rig.model.commit(append))
        assertTrue(rig.model.history().isEmpty())
        assertSame(create, (rig.visible(focus, first) as Admission.Replay).write)

        rig.model.close(focus)
        assertEquals(rejected(Admission.Reason.STALE), rig.visible(focus, second))
        rig.commit(create)
        val original = rig.event(focus).firstDisplay
        assertEquals(101L, original.admittedAt)
        assertEquals(ProvisionalUnitId("id-2"), original.provisionalUnitId)
        assertEquals(CommitResult.FAILED, rig.model.commit(append))
        assertEquals(listOf(original), rig.event(focus).snapshots)
        rig.commit(append)
        assertEquals(CommitResult.ALREADY_COMMITTED, rig.model.commit(create))
        assertEquals(CommitResult.ALREADY_COMMITTED, rig.model.commit(append))
        assertEquals(listOf("first", "second"), rig.event(focus).snapshots.map { it.presentationId })
        assertSame(original, rig.event(focus).firstDisplay)
        assertEquals(1, rig.model.history().size)
    }

    @Test
    fun failedChoiceCanBeRetriedWithoutEditingTheDisplayAndForeignTicketCannotWrite() = runTest {
        val rig = Rig(WriteKind.RECORD_CHOICE)
        val focus = rig.begin()
        val presentation = rig.prepareDictionary(focus, "choices", sense("a"), sense("b"))
        val display = rig.accept(focus, presentation)
        val foreign = Rig()
        assertEquals(CommitResult.FOREIGN_WRITE, foreign.model.commit(display))
        assertTrue(foreign.model.history().isEmpty())

        rig.commit(display)
        val original = rig.event(focus).firstDisplay
        val choice = rig.model.admitChoice(focus, focus.generation, "choices", 1) as Admission.Accepted
        assertEquals(CommitResult.FAILED, rig.model.commit(choice.write))
        assertNull(rig.event(focus).choice)
        assertSame(original, rig.event(focus).firstDisplay)
        rig.model.close(focus)
        rig.commit(choice.write)
        assertEquals(DictionaryChoice("choices", 1, 102L), rig.event(focus).choice)
        assertSame(original, rig.event(focus).firstDisplay)
        assertEquals(CommitResult.ALREADY_COMMITTED, rig.model.commit(choice.write))
    }

    private class Rig(vararg failures: WriteKind) {
        private var id = 0
        private var timestamp = 100L
        private val remainingFailures = failures.toMutableSet()

        val model = LookupAdmission(
            nextId = { "id-" + ++id },
            now = { ++timestamp },
            failBeforeCommit = { remainingFailures.remove(it) },
        )

        fun begin(request: LexicalLookupRequest = request(), generation: DisplayGeneration = GENERATION): LookupFocus =
            model.begin(request, generation)

        suspend fun prepareContext(
            focus: LookupFocus,
            id: String,
            text: String = "bench",
            reference: DictionarySenseRef? = null,
            detected: LexicalPart<DetectedLexicalUnit> = absent(),
        ): PreparedDisplay = checkNotNull(
            model.prepareContextual(model.analyze(focus, fake { contextual(it, text, reference, detected) }), id, listOf(0)),
        )

        suspend fun prepareDictionary(focus: LookupFocus, id: String, vararg senses: DictionarySense): PreparedDisplay =
            checkNotNull(model.prepareDictionary(
                model.analyze(focus, fake { dictionary(it, *senses) }), id, senses.indices.toList(),
            ))

        fun accept(focus: LookupFocus, prepared: PreparedDisplay?): AdmittedWrite {
            val admission = visible(focus, prepared)
            assertTrue(admission.toString(), admission is Admission.Accepted)
            return (admission as Admission.Accepted).write
        }

        fun visible(focus: LookupFocus, prepared: PreparedDisplay?, visibility: Visibility = Visibility.VISIBLE): Admission =
            model.admitDisplay(focus, focus.generation, prepared, visibility)

        fun commit(write: AdmittedWrite) = assertEquals(CommitResult.COMMITTED, model.commit(write))
        fun event(focus: LookupFocus): LookupEvent = model.history().single { it.id == focus.eventId }
    }

    private companion object {
        val TOKEN = LexicalSpan(0, 5, "banco")
        val GENERATION = DisplayGeneration(1, "resources-a")
        val ENGINE = LexicalEngineInfo("fake-engine", "1", setOf(LexicalRequestKind.LEXICAL_TAP), "resources-a")
        val CONTEXT = provenance(LexicalRole.CONTEXTUAL_TRANSLATION)
        val DETECTION = provenance(LexicalRole.DETECTION)
        val ALIGNMENT = provenance(LexicalRole.ALIGNMENT)
        val DICTIONARY = provenance(LexicalRole.DICTIONARY)
        val MORPHOLOGY = provenance(LexicalRole.MORPHOLOGY)

        fun provenance(role: LexicalRole) =
            LexicalProvenance(role, "fake", "1", LexicalResource("test-" + role.name, "1"))

        fun request(
            documentId: String = "doc",
            revision: Int = 1,
            block: String = "banco y banco",
            token: LexicalSpan = TOKEN,
            tap: Int = 1,
            contextStart: Int = 0,
            contextEnd: Int = block.length,
        ) = LexicalLookupRequest(
            documentId, "document-hash", "0.2", revision, "block", CanonicalHash.block(block),
            block, block.substring(contextStart, contextEnd), contextStart, "es", "en", LexicalRequestKind.LEXICAL_TAP,
            originalTapUtf16 = tap, tokenHint = token,
        )

        fun fake(analyze: suspend (LexicalLookupRequest) -> LexicalLookupResult) = object : LexicalLookupPort {
            override suspend fun analyze(request: LexicalLookupRequest): LexicalLookupResult = analyze.invoke(request)
        }

        fun contextual(
            request: LexicalLookupRequest,
            text: String = "bench",
            reference: DictionarySenseRef? = null,
            detected: LexicalPart<DetectedLexicalUnit> = absent(),
            evidence: LexicalPart<TargetSpanEvidence> = absent(),
        ) = LexicalLookupResult(
            request, LexicalDisposition.Selected, engine = ENGINE, detectedUnit = detected,
            contextualTranslations = LexicalPart.Available(
                ContextualTranslations(ContextualTranslation(text, CONTEXT, reference, evidence)), CONTEXT,
            ),
        )

        fun dictionary(request: LexicalLookupRequest, vararg senses: DictionarySense): LexicalLookupResult {
            val part = if (senses.size == 1) DictionarySenses(senses.single(), emptyList())
            else DictionarySenses(null, senses.toList())
            val disposition = if (senses.size == 1) LexicalDisposition.Selected else LexicalDisposition.Ambiguous()
            return LexicalLookupResult(request, disposition, dictionarySenses = LexicalPart.Available(part, DICTIONARY))
        }

        fun sense(id: String, gloss: String = "bench") = DictionarySense(
            sourceNamespace = "test-dictionary",
            reference = DictionarySenseRef("test-dictionary", id, "pack-1"),
            lemma = "banco",
            pos = "NOUN",
            gloss = gloss,
            provenance = DICTIONARY,
        )

        fun detected(span: LexicalSpan, kind: DetectedUnitKind = DetectedUnitKind.WORD) =
            LexicalPart.Available(DetectedLexicalUnit(span.surface, kind, listOf(span)), DETECTION)

        fun absent() = LexicalPart.Absent(LexicalAbsence.NOT_REQUESTED)
        fun rejected(reason: Admission.Reason) = Admission.Rejected(reason)
    }
}
