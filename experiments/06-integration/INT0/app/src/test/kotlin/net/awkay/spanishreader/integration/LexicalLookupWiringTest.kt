package net.awkay.spanishreader.integration

import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import net.awkay.spanishreader.integration.core.language.LanguageCore
import net.awkay.spanishreader.integration.core.language.LexicalMeaning
import net.awkay.spanishreader.integration.core.language.MissingReason
import net.awkay.spanishreader.integration.core.language.WordAnalysis
import net.awkay.spanishreader.integration.core.language.WordTarget
import net.awkay.spanishreader.integration.core.language.contract.ContextualTranslation
import net.awkay.spanishreader.integration.core.language.contract.ContextualTranslations
import net.awkay.spanishreader.integration.core.language.contract.DictionarySense
import net.awkay.spanishreader.integration.core.language.contract.DictionarySenseRef
import net.awkay.spanishreader.integration.core.language.contract.DictionarySenses
import net.awkay.spanishreader.integration.core.language.contract.LegacyLanguageCoreAdapter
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
import net.awkay.spanishreader.integration.core.language.contract.ReadOnlyLexicalLookup
import net.awkay.spanishreader.integration.core.language.contract.SenseReferenceKind
import net.awkay.spanishreader.integration.core.model.CanonicalHash
import net.awkay.spanishreader.integration.core.reader.ReaderToken
import net.awkay.spanishreader.integration.core.reader.ReaderTokenizer
import net.awkay.spanishreader.integration.core.reader.SentenceSegmenter
import net.awkay.spanishreader.integration.core.userdb.LookupResolution
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deterministic JVM checks for the production lexical wiring: request assembly,
 * projection mapping, legacy identity equivalence, cache behaviour and stale or
 * cancelled results. No Android API is touched here.
 */
class LexicalLookupWiringTest {
    // ---------------------------------------------------------------- requests

    @Test
    fun tapRequestUsesExactDocumentBlockAndTokenFields() {
        val identity = ReaderDocumentIdentity("doc-1", "hash-doc", "0.2", 1)
        val factory = LexicalLookupRequestFactory(identity)
        val block = "La ventana está abierta."
        val token = ReaderTokenizer.tokenize(0, block).single { it.text == "ventana" }

        val request = requireNotNull(factory.tapRequest("block-9", block, token))

        assertEquals("doc-1", request.documentId)
        assertEquals("hash-doc", request.contentHash)
        assertEquals("0.2", request.documentModelVersion)
        assertEquals(1, request.blocksRevision)
        assertEquals("block-9", request.blockId)
        assertEquals(block, request.blockText)
        assertEquals(CanonicalHash.block(block), request.blockTextHash)
        assertEquals(LexicalRequestKind.LEXICAL_TAP, request.kind)
        assertEquals("es", request.sourceLanguageTag)
        assertEquals("en", request.targetLanguageTag)
        assertEquals(token.startUtf16, request.tokenHint?.startUtf16)
        assertEquals(token.endUtf16, request.tokenHint?.endUtf16)
        assertEquals("ventana", request.tokenHint?.surface)
        assertNull("a token-only tap must not claim a character coordinate", request.originalTapUtf16)
        assertNull(request.selectedSpan)
    }

    @Test
    fun realGestureCoordinateIsPreservedAndNotSynthesized() {
        val factory = LexicalLookupRequestFactory(ReaderDocumentIdentity("doc-1", "hash-doc", "0.2", 1))
        val block = "La ventana está abierta."
        val token = ReaderTokenizer.tokenize(0, block).single { it.text == "ventana" }

        val inside = requireNotNull(factory.tapRequest("block-9", block, token, 5))
        assertEquals(5, inside.originalTapUtf16)
        assertEquals(3, inside.tokenHint?.startUtf16)
        assertEquals("ventana", inside.blockText.substring(3, 10))

        // A coordinate outside the block or inside a surrogate pair is dropped, not clamped.
        assertNull(factory.tapRequest("block-9", block, token, block.length)?.originalTapUtf16)
        val emojiBlock = "🙂 café."
        val emojiToken = ReaderTokenizer.tokenize(0, emojiBlock).single { it.text == "café" }
        assertNull(factory.tapRequest("b", emojiBlock, emojiToken, 1)?.originalTapUtf16)
    }

    @Test
    fun sentenceContextIsTheExistingSegmenterWindowWithItsBlockStart() {
        val factory = LexicalLookupRequestFactory(ReaderDocumentIdentity("d", "h", "0.2", 2))
        val block = "Primera frase. La ventana está abierta."
        val token = ReaderTokenizer.tokenize(0, block).single { it.text == "ventana" }

        val request = requireNotNull(factory.tapRequest("b", block, token))
        val sentenceStart = block.indexOf("La ventana")
        assertEquals("La ventana está abierta.", request.contextText)
        assertEquals(sentenceStart, request.contextStartInBlock)
        assertEquals(
            request.contextText,
            block.substring(request.contextStartInBlock, request.contextStartInBlock + request.contextText.length),
        )
    }

    @Test
    fun supplementaryCharacterBeforeTheTokenKeepsUtf16Bounds() {
        val factory = LexicalLookupRequestFactory(ReaderDocumentIdentity("d", "h", "0.2", 1))
        val block = "🙂 café abierto"
        val token = ReaderTokenizer.tokenize(0, block).single { it.text == "café" }

        val request = requireNotNull(factory.tapRequest("b", block, token))

        assertEquals(3, request.tokenHint?.startUtf16)
        assertEquals(7, request.tokenHint?.endUtf16)
        assertEquals("café", request.tokenHint?.surface)
        assertEquals("café", block.substring(3, 7))
    }

    @Test
    fun decomposedUnicodeKeepsTheOriginalSliceAndNormalizedForm() {
        val factory = LexicalLookupRequestFactory(ReaderDocumentIdentity("d", "h", "0.2", 1))
        val raw = "CAFE\u0301"
        val block = "🙂 $raw."
        val token = ReaderTokenizer.tokenize(0, block).single { it.text == raw }

        val request = requireNotNull(factory.tapRequest("b", block, token))

        assertEquals(raw, request.tokenHint?.surface)
        assertEquals(3, request.tokenHint?.startUtf16)
        assertEquals(8, request.tokenHint?.endUtf16)
        assertEquals(raw, block.substring(3, 8))
        assertEquals("café", token.normalized)
    }

    @Test
    fun repeatedWordsProduceDistinctRequestsAndDistinctCacheEntries() = runBlocking {
        val factory = LexicalLookupRequestFactory(ReaderDocumentIdentity("d", "h", "0.2", 1))
        val block = "El vino y el vino."
        val tokens = ReaderTokenizer.tokenize(0, block).filter { it.normalized == "vino" }
        assertEquals(2, tokens.size)
        val first = requireNotNull(factory.tapRequest("b", block, tokens[0]))
        val second = requireNotNull(factory.tapRequest("b", block, tokens[1]))
        assertFalse("different occurrences must not share a request", first == second)

        val port = FakePort { request -> selectedResult(request, primarySense(request)) }
        val flow = LexicalLookupFlow(binding(port))
        flow.lookup(first) { true }
        flow.lookup(second) { true }
        assertEquals(2, port.calls)
    }

    @Test
    fun tokenOutsideTheDisplayedBlockIsNotTurnedIntoARequest() {
        val factory = LexicalLookupRequestFactory(ReaderDocumentIdentity("d", "h", "0.2", 1))
        val block = "La ventana está abierta."
        val token = ReaderTokenizer.tokenize(0, block).single { it.text == "ventana" }
        val mismatched = token.copy(startUtf16 = 0, endUtf16 = token.text.length)
        assertNull(factory.tapRequest("b", block, mismatched))
    }

    // ---------------------------------------------------------------- mapping

    @Test
    fun selectedPrimaryAndAlternativesKeepOrderAndLegacyIdentity() = runBlocking {
        val request = validRequest()
        val primary = sense("s-eat", lemma = "comer", pos = "verb", upos = "VERB", gloss = "to eat")
        val alternative = sense("s-lunch", lemma = "comer", pos = "verb", upos = "VERB", gloss = "to have lunch")
        val port = FakePort {
            baseResult(
                it,
                LexicalDisposition.Selected,
                senses = DictionarySenses(primary, listOf(alternative)),
            )
        }
        val outcome = LexicalLookupFlow(binding(port)).lookup(request) { true }

        val presented = assertIsPresented(outcome)
        assertEquals(LookupResolution.RESOLVED, presented.presentation.resolution)
        assertEquals("to eat", presented.presentation.entry.primary)
        assertEquals(listOf("to have lunch"), presented.presentation.entry.alternatives)
        assertEquals(listOf("s-eat", "s-lunch"), presented.presentation.candidates.map { it.candidateKey })
        assertEquals(listOf(0, 1), presented.presentation.candidates.map { it.rank })

        val first = presented.presentation.candidates.first()
        assertEquals("s-eat", first.senseUid)
        assertEquals("engine-legacy-7", first.dictionaryVersion)
        assertEquals("legacy:comer", first.lexemeUid)
        assertEquals("legacy:comió", first.formUid)
        assertEquals("comer", first.lemma)
        assertEquals("verb", first.pos)
        assertEquals("VERB", first.upos)
    }

    @Test
    fun ambiguousProjectionNeverBecomesAResolvedPrimary() = runBlocking {
        val request = validRequest()
        val first = sense("s-wine", lemma = "vino", pos = "noun", upos = "NOUN", gloss = "wine")
        val second = sense("s-come", lemma = "venir", pos = "verb", upos = "VERB", gloss = "to come")
        val port = FakePort {
            baseResult(
                it,
                LexicalDisposition.Ambiguous("two readings"),
                senses = DictionarySenses(null, listOf(first, second)),
            )
        }
        val outcome = LexicalLookupFlow(binding(port)).lookup(request) { true }

        val presented = assertIsPresented(outcome)
        assertEquals(LookupResolution.AMBIGUOUS, presented.presentation.resolution)
        assertEquals(listOf("s-wine", "s-come"), presented.presentation.candidates.map { it.candidateKey })
        assertEquals(2, presented.presentation.candidates.size)
    }

    @Test
    fun contextualTranslationIsBoundByReferenceNotByListPosition() = runBlocking {
        val request = validRequest()
        val primary = sense("s-a", lemma = "dar", pos = "verb", upos = "VERB", gloss = "to give")
        val second = sense("s-b", lemma = "dar", pos = "verb", upos = "VERB", gloss = "to hand")
        val third = sense("s-c", lemma = "dar", pos = "verb", upos = "VERB", gloss = "to grant")
        val port = FakePort {
            baseResult(
                it,
                LexicalDisposition.Selected,
                senses = DictionarySenses(primary, listOf(second, third)),
                contextual = ContextualTranslations(
                    // Only the third sense has a contextual reading; the skipped
                    // first and second must not consume it by position.
                    primary = null,
                    alternatives = listOf(contextual("s-c", "to grant (contextual)")),
                ),
            )
        }
        val outcome = LexicalLookupFlow(binding(port)).lookup(request) { true }

        val candidates = assertIsPresented(outcome).presentation.candidates
        assertEquals(listOf("to give", "to hand", "to grant (contextual)"), candidates.map { it.gloss })
    }

    @Test
    fun contextualPrimaryWinsForExactlyItsOwnSense() = runBlocking {
        val request = validRequest()
        val primary = sense("s-a", lemma = "dar", pos = "verb", upos = "VERB", gloss = "to give")
        val alternative = sense("s-b", lemma = "dar", pos = "verb", upos = "VERB", gloss = "to hand")
        val port = FakePort {
            baseResult(
                it,
                LexicalDisposition.Selected,
                senses = DictionarySenses(primary, listOf(alternative)),
                contextual = ContextualTranslations(
                    primary = contextual("s-a", "gave (contextual)"),
                    alternatives = emptyList(),
                ),
            )
        }
        val outcome = LexicalLookupFlow(binding(port)).lookup(request) { true }

        val candidates = assertIsPresented(outcome).presentation.candidates
        assertEquals(listOf("gave (contextual)", "to hand"), candidates.map { it.gloss })
    }

    @Test
    fun senseWithoutLegacyReferenceIsUnrepresentableInsteadOfFabricated() = runBlocking {
        val request = validRequest()
        val noReference = sense("s-a", lemma = "dar", pos = "verb", upos = "VERB", gloss = "to give")
            .copy(reference = null)
        val port = FakePort {
            baseResult(
                it,
                LexicalDisposition.Selected,
                senses = DictionarySenses(noReference, emptyList()),
            )
        }
        val flow = LexicalLookupFlow(binding(port))
        val outcome = flow.lookup(request) { true }

        assertTrue("expected an explicit failure, got $outcome", outcome is LexicalLookupFlow.Outcome.Failure)
        assertEquals("a failed presentation must not be cached", 0, flow.cacheSize())
    }

    @Test
    fun foreignSenseReferenceKindIsNotTreatedAsALegacyIdentity() {
        val mapper = LexicalPresentationMapper()
        val projection = projectionOf(
            validRequest(),
            baseResult(
                validRequest(),
                LexicalDisposition.Selected,
                senses = DictionarySenses(
                    sense("source:1", lemma = "dar", pos = "verb", upos = "VERB", gloss = "to give")
                        .copy(
                            reference = DictionarySenseRef(
                                "legacy",
                                "source:1",
                                "1",
                                SenseReferenceKind.SOURCE_SENSE_ID,
                            ),
                        ),
                    emptyList(),
                ),
            ),
        )
        val mapped = mapper.map(projection)
        assertTrue(mapped is LexicalPresentationMapper.LexicalPresentation.Unrepresentable)
    }

    @Test
    fun displayDedupKeepsEachSurvivingLegacyIdentity() = runBlocking {
        val request = validRequest()
        val primary = sense("s-a", lemma = "dar", pos = "verb", upos = "VERB", gloss = "to give")
        val duplicate = sense("s-b", lemma = "dar", pos = "verb", upos = "VERB", gloss = "to give")
        val distinct = sense("s-c", lemma = "dar", pos = "verb", upos = "VERB", gloss = "to hand")
        val port = FakePort {
            baseResult(
                it,
                LexicalDisposition.Selected,
                senses = DictionarySenses(primary, listOf(duplicate, distinct)),
            )
        }
        val outcome = LexicalLookupFlow(binding(port)).lookup(request) { true }
        val candidates = assertIsPresented(outcome).presentation.candidates

        assertEquals(listOf("to give", "to hand"), candidates.map { it.gloss })
        assertEquals(listOf("s-a", "s-c"), candidates.map { it.candidateKey })
        assertEquals(listOf(0, 1), candidates.map { it.rank })
    }

    @Test
    fun ambiguousThatCollapsesToOneDisplayedMeaningIsNotPresentedAsSuccess() = runBlocking {
        val request = validRequest()
        val first = sense("s-a", lemma = "vino", pos = "noun", upos = "NOUN", gloss = "wine")
        val duplicate = sense("s-b", lemma = "vino", pos = "noun", upos = "NOUN", gloss = "wine")
        val port = FakePort {
            baseResult(
                it,
                LexicalDisposition.Ambiguous("two readings"),
                senses = DictionarySenses(null, listOf(first, duplicate)),
            )
        }
        val outcome = LexicalLookupFlow(binding(port)).lookup(request) { true }

        assertTrue(outcome is LexicalLookupFlow.Outcome.Failure)
    }

    // ----------------------------------------------- usable displayed text (P1-01)

    @Test
    fun selectedWithoutOwnGlossDoesNotBorrowAnotherSensesContextualTranslation() = runBlocking {
        val request = validRequest()
        // P1-01 scenario A: primary A has a valid legacy reference but no own text;
        // the contextual translation belongs to sense B.
        val primary = sense("s-a", lemma = "comer", pos = "verb", upos = "VERB", gloss = null)
        val port = FakePort {
            baseResult(
                it,
                LexicalDisposition.Selected,
                senses = DictionarySenses(primary, emptyList()),
                contextual = ContextualTranslations(
                    primary = contextual("s-b", "ate"),
                    alternatives = emptyList(),
                ),
            )
        }
        val flow = LexicalLookupFlow(binding(port))
        val outcome = flow.lookup(request) { true }

        assertTrue("expected an explicit failure, got $outcome", outcome is LexicalLookupFlow.Outcome.Failure)
        assertEquals("a failed presentation must not be cached", 0, flow.cacheSize())
    }

    @Test
    fun selectedWithoutOwnGlossButWithItsOwnContextualTranslationStaysSuccessful() = runBlocking {
        val request = validRequest()
        val primary = sense("s-a", lemma = "comer", pos = "verb", upos = "VERB", gloss = null)
        val port = FakePort {
            baseResult(
                it,
                LexicalDisposition.Selected,
                senses = DictionarySenses(primary, emptyList()),
                contextual = ContextualTranslations(
                    primary = contextual("s-a", "ate"),
                    alternatives = emptyList(),
                ),
            )
        }
        val outcome = LexicalLookupFlow(binding(port)).lookup(request) { true }

        val presented = assertIsPresented(outcome)
        assertEquals("ate", presented.presentation.entry.primary)
        assertEquals(listOf("ate"), presented.presentation.candidates.map { it.gloss })
        assertEquals(listOf("s-a"), presented.presentation.candidates.map { it.candidateKey })
    }

    @Test
    fun selectedWithOwnGlossIgnoresAnotherSensesContextualTranslation() = runBlocking {
        val request = validRequest()
        val primary = sense("s-a", lemma = "comer", pos = "verb", upos = "VERB", gloss = "to eat")
        val port = FakePort {
            baseResult(
                it,
                LexicalDisposition.Selected,
                senses = DictionarySenses(primary, emptyList()),
                contextual = ContextualTranslations(
                    primary = contextual("s-b", "ate (other sense)"),
                    alternatives = emptyList(),
                ),
            )
        }
        val outcome = LexicalLookupFlow(binding(port)).lookup(request) { true }

        val presented = assertIsPresented(outcome)
        assertEquals("to eat", presented.presentation.entry.primary)
        assertEquals(listOf("to eat"), presented.presentation.candidates.map { it.gloss })
    }

    @Test
    fun ambiguousWithAnUnrepresentableCandidateIsAFailure() = runBlocking {
        val request = validRequest()
        // P1-01 scenario B: sense A has a legacy reference but no usable text and no
        // own contextual translation; sense B is fully representable.
        val noText = sense("s-a", lemma = "vino", pos = "noun", upos = "NOUN", gloss = null)
        val representable = sense("s-b", lemma = "venir", pos = "verb", upos = "VERB", gloss = "to come")
        val port = FakePort {
            baseResult(
                it,
                LexicalDisposition.Ambiguous("two readings"),
                senses = DictionarySenses(null, listOf(noText, representable)),
                contextual = ContextualTranslations(
                    primary = null,
                    alternatives = listOf(contextual("s-b", "came")),
                ),
            )
        }
        val flow = LexicalLookupFlow(binding(port))
        val outcome = flow.lookup(request) { true }

        assertTrue("expected an explicit failure, got $outcome", outcome is LexicalLookupFlow.Outcome.Failure)
        assertEquals(0, flow.cacheSize())
    }

    @Test
    fun whitespaceOnlyGlossIsNotUsableText() = runBlocking {
        val request = validRequest()
        val blank = sense("s-a", lemma = "comer", pos = "verb", upos = "VERB", gloss = "   \t ")
        val port = FakePort {
            baseResult(it, LexicalDisposition.Selected, senses = DictionarySenses(blank, emptyList()))
        }
        val flow = LexicalLookupFlow(binding(port))
        val outcome = flow.lookup(request) { true }

        assertTrue(outcome is LexicalLookupFlow.Outcome.Failure)
        assertEquals(0, flow.cacheSize())
    }

    @Test
    fun whitespaceOnlyContextualTranslationDoesNotRescueAMissingGloss() = runBlocking {
        val request = validRequest()
        val primary = sense("s-a", lemma = "comer", pos = "verb", upos = "VERB", gloss = null)
        val port = FakePort {
            baseResult(
                it,
                LexicalDisposition.Selected,
                senses = DictionarySenses(primary, emptyList()),
                contextual = ContextualTranslations(
                    primary = contextual("s-a", "  "),
                    alternatives = emptyList(),
                ),
            )
        }
        val flow = LexicalLookupFlow(binding(port))
        val outcome = flow.lookup(request) { true }

        assertTrue(outcome is LexicalLookupFlow.Outcome.Failure)
        assertEquals(0, flow.cacheSize())
    }

    @Test
    fun malformedUtf16GlossIsNotUsableText() = runBlocking {
        val request = validRequest()
        val malformed = sense("s-a", lemma = "comer", pos = "verb", upos = "VERB", gloss = "\uD800x")
        val port = FakePort {
            baseResult(it, LexicalDisposition.Selected, senses = DictionarySenses(malformed, emptyList()))
        }
        val flow = LexicalLookupFlow(binding(port))
        val outcome = flow.lookup(request) { true }

        assertTrue(outcome is LexicalLookupFlow.Outcome.Failure)
        assertEquals(0, flow.cacheSize())
    }

    @Test
    fun unrepresentableSelectedAlternativeIsOmittedNotShown() = runBlocking {
        val request = validRequest()
        val primary = sense("s-a", lemma = "comer", pos = "verb", upos = "VERB", gloss = "to eat")
        val unusable = sense("s-b", lemma = "comer", pos = "verb", upos = "VERB", gloss = null)
        val usable = sense("s-c", lemma = "comer", pos = "verb", upos = "VERB", gloss = "to have lunch")
        val port = FakePort {
            baseResult(
                it,
                LexicalDisposition.Selected,
                senses = DictionarySenses(primary, listOf(unusable, usable)),
            )
        }
        val outcome = LexicalLookupFlow(binding(port)).lookup(request) { true }

        val presented = assertIsPresented(outcome)
        assertEquals(LookupResolution.RESOLVED, presented.presentation.resolution)
        assertEquals(listOf("to eat", "to have lunch"), presented.presentation.candidates.map { it.gloss })
        assertEquals(listOf("s-a", "s-c"), presented.presentation.candidates.map { it.candidateKey })
    }

    @Test
    fun everyUnusableTextFailureLeavesTheCacheEmpty() = runBlocking {
        val request = validRequest()
        val cases = listOf(
            sense("s-null", lemma = "comer", pos = "verb", upos = "VERB", gloss = null),
            sense("s-blank", lemma = "comer", pos = "verb", upos = "VERB", gloss = " "),
            sense("s-broken", lemma = "comer", pos = "verb", upos = "VERB", gloss = "\uDC00y"),
        )
        val cache = LexicalLookupCache()
        for (case in cases) {
            val flow = LexicalLookupFlow(
                binding(FakePort {
                    baseResult(it, LexicalDisposition.Selected, senses = DictionarySenses(case, emptyList()))
                }),
                cache,
            )
            assertTrue(flow.lookup(request) { true } is LexicalLookupFlow.Outcome.Failure)
            assertEquals(0, cache.size())
        }
    }

    // ------------------------------------------------- deterministic staleness

    @Test
    fun blockedLookupOfAChangedSelectionIsNotPresentedAndNotCached() = runBlocking {
        val request = validRequest()
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val port = object : LexicalLookupPort {
            val calls = java.util.concurrent.atomic.AtomicInteger()

            override suspend fun analyze(request: LexicalLookupRequest): LexicalLookupResult {
                calls.incrementAndGet()
                entered.complete(Unit)
                // Deterministic barrier: the test controls exactly when the old
                // request may finish; no sleep is used for ordering.
                release.await()
                return selectedResult(request, primarySense(request))
            }
        }
        val flow = LexicalLookupFlow(binding(port))
        var stillCurrent = true
        var result: LexicalLookupFlow.Outcome? = null

        val job = launch(Dispatchers.Default) {
            flow.lookup(request) { stillCurrent }.also { result = it }
        }
        entered.await()
        // The user moves to another word before the old analysis completes.
        stillCurrent = false
        release.complete(Unit)
        job.join()

        assertTrue("a superseded result must not be presented", result is LexicalLookupFlow.Outcome.Stale)
        assertEquals(0, flow.cacheSize())
        assertEquals(1, port.calls.get())
    }

    @Test
    fun completedLookupOfTheCurrentSelectionIsPresentedOnceAndCached() = runBlocking {
        val request = validRequest()
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val port = object : LexicalLookupPort {
            val calls = java.util.concurrent.atomic.AtomicInteger()

            override suspend fun analyze(request: LexicalLookupRequest): LexicalLookupResult {
                calls.incrementAndGet()
                entered.complete(Unit)
                release.await()
                return selectedResult(request, primarySense(request))
            }
        }
        val flow = LexicalLookupFlow(binding(port))
        var result: LexicalLookupFlow.Outcome? = null

        val job = launch(Dispatchers.Default) {
            flow.lookup(request) { true }.also { result = it }
        }
        entered.await()
        release.complete(Unit)
        job.join()

        val presented = assertIsPresented(requireNotNull(result))
        assertEquals(1, port.calls.get())
        assertEquals(1, flow.cacheSize())
        assertFalse(presented.fromCache)
    }

    // ---------------------------------------------------------- invalid results

    @Test
    fun missingAnalysisIsReportedAsMissingAndNeverCached() = runBlocking {
        val request = validRequest()
        val port = FakePort { it.let { r -> baseResult(r, LexicalDisposition.Abstain(issue(LexicalIssueCode.NO_FORM))) } }
        val flow = LexicalLookupFlow(binding(port))
        val outcome = flow.lookup(request) { true }

        assertEquals(LexicalIssueCode.NO_FORM, assertIsMissing(outcome).issue.code)
        assertEquals(0, flow.cacheSize())
    }

    @Test
    fun unavailableResourceStaysAnExplicitFailure() = runBlocking {
        val request = validRequest()
        val port = FakePort { r ->
            baseResult(r, LexicalDisposition.Abstain(issue(LexicalIssueCode.RESOURCE_UNAVAILABLE)))
        }
        val flow = LexicalLookupFlow(binding(port))
        val outcome = flow.lookup(request) { true }

        assertEquals(LexicalLookupFlow.UNAVAILABLE_MESSAGE, assertIsFailure(outcome).message)
        assertEquals(0, flow.cacheSize())
    }

    @Test
    fun engineErrorStaysAFailureWithoutCacheOrHistory() = runBlocking {
        val request = validRequest()
        val port = FakePort { r ->
            baseResult(r, LexicalDisposition.Error(issue(LexicalIssueCode.ENGINE_ERROR, "boom")))
        }
        val flow = LexicalLookupFlow(binding(port))
        val outcome = flow.lookup(request) { true }

        assertEquals("boom", assertIsFailure(outcome).message)
        assertEquals(0, flow.cacheSize())
    }

    @Test
    fun invalidRequestIsRejectedBeforeThePortIsCalled() = runBlocking {
        val request = validRequest().copy(blockTextHash = CanonicalHash.block("other"))
        val port = FakePort { error("invalid request reached the port") }
        val flow = LexicalLookupFlow(binding(port))
        val outcome = flow.lookup(request) { true }

        assertTrue(outcome is LexicalLookupFlow.Outcome.Failure)
        assertEquals(0, port.calls)
        assertEquals(0, flow.cacheSize())
    }

    @Test
    fun mismatchedResultIdentityIsRejected() = runBlocking {
        val request = validRequest()
        val port = FakePort { r ->
            selectedResult(r.copy(blocksRevision = r.blocksRevision + 1), primarySense(r))
        }
        val flow = LexicalLookupFlow(binding(port))
        val outcome = flow.lookup(request) { true }

        assertTrue(outcome is LexicalLookupFlow.Outcome.Failure)
        assertEquals(0, flow.cacheSize())
    }

    @Test
    fun mtOnlyResultWithoutDictionarySenseIsUnrepresentableNotASuccess() = runBlocking {
        val request = validRequest()
        val port = FakePort { r ->
            baseResult(
                r,
                LexicalDisposition.Selected,
                senses = null,
                contextual = ContextualTranslations(
                    primary = ContextualTranslation(
                        "realized",
                        provenance(LexicalRole.CONTEXTUAL_TRANSLATION),
                        dictionarySenseRef = null,
                    ),
                ),
            )
        }
        val outcome = LexicalLookupFlow(binding(port)).lookup(request) { true }

        assertTrue(outcome is LexicalLookupFlow.Outcome.Failure)
    }

    // ------------------------------------------------------------------- cache

    @Test
    fun secondIdenticalLookupIsACacheHitAndThePortIsNotCalledAgain() = runBlocking {
        val request = validRequest()
        val port = FakePort { selectedResult(it, primarySense(it)) }
        val flow = LexicalLookupFlow(binding(port))

        val first = assertIsPresented(flow.lookup(request) { true })
        val second = assertIsPresented(flow.lookup(request) { true })

        assertFalse(first.fromCache)
        assertTrue(second.fromCache)
        assertEquals(1, port.calls)
        assertEquals(1, flow.cacheSize())
    }

    @Test
    fun cacheIsBoundedAndEvictsTheLeastRecentlyUsedEntry() = runBlocking {
        val cache = LexicalLookupCache(maxEntries = 2)
        val port = FakePort { selectedResult(it, primarySense(it)) }
        val flow = LexicalLookupFlow(binding(port), cache)
        val requests = (0..2).map { validRequest().copy(blockId = "block-$it") }

        requests.forEach { flow.lookup(it) { true } }
        assertEquals(2, cache.size())

        // The first entry was evicted, so asking for it again must reach the port.
        val before = port.calls
        flow.lookup(requests[0]) { true }
        assertEquals(before + 1, port.calls)
    }

    @Test
    fun cacheSeparatesDocumentRevisionLanguageAndCoordinates() = runBlocking {
        val base = validRequest()
        val variants = listOf(
            base,
            base.copy(contentHash = "other-document"),
            base.copy(blocksRevision = base.blocksRevision + 1),
            base.copy(targetLanguageTag = "fr"),
            base.copy(blockId = "other-block"),
        )
        val port = FakePort { selectedResult(it, primarySense(it)) }
        val flow = LexicalLookupFlow(binding(port))
        variants.forEach { flow.lookup(it) { true } }
        assertEquals(variants.size, port.calls)
    }

    @Test
    fun differentBindingsNeverShareCachedProjections() = runBlocking {
        val request = validRequest()
        val first = FakePort { selectedResult(it, primarySense(it)) }
        val second = FakePort { selectedResult(it, primarySense(it)) }
        val cache = LexicalLookupCache()
        LexicalLookupFlow(binding(first, "binding-a"), cache).lookup(request) { true }
        val outcome = LexicalLookupFlow(binding(second, "binding-b"), cache).lookup(request) { true }

        assertFalse(assertIsPresented(outcome).fromCache)
        assertEquals(1, first.calls)
        assertEquals(1, second.calls)
    }

    // --------------------------------------------------------------- staleness

    @Test
    fun lateResultAfterSelectionChangeIsDroppedAndNotCached() = runBlocking {
        val request = validRequest()
        val port = FakePort { selectedResult(it, primarySense(it)) }
        val flow = LexicalLookupFlow(binding(port))

        val outcome = flow.lookup(request) { false }

        assertTrue(outcome is LexicalLookupFlow.Outcome.Stale)
        assertEquals(0, flow.cacheSize())
        assertEquals(1, port.calls)
    }

    @Test
    fun cachedResultForAStaleFocusIsNotPresented() = runBlocking {
        val request = validRequest()
        val port = FakePort { selectedResult(it, primarySense(it)) }
        val flow = LexicalLookupFlow(binding(port))
        flow.lookup(request) { true }

        assertTrue(flow.lookup(request) { false } is LexicalLookupFlow.Outcome.Stale)
    }

    @Test
    fun cancellationPropagatesAndDoesNotPopulateTheCache() = runBlocking {
        val cancelled = CancellationException("cancelled")
        val port = FakePort { throw cancelled }
        val flow = LexicalLookupFlow(binding(port))
        try {
            flow.lookup(validRequest()) { true }
            error("cancellation must not be swallowed")
        } catch (expected: CancellationException) {
            assertEquals(cancelled.message, expected.message)
        }
        assertEquals(0, flow.cacheSize())
    }

    // -------------------------------------------------- legacy target mapping

    @Test
    fun realAdapterReceivesTheSentenceRelativeWordTarget() = runBlocking {
        val identity = ReaderDocumentIdentity("doc", "hash", "0.2", 1)
        val factory = LexicalLookupRequestFactory(identity)
        val block = "Primera. 🙂 La ventana está abierta."
        val token = ReaderTokenizer.tokenize(0, block).single { it.text == "ventana" }
        val request = requireNotNull(factory.tapRequest("b", block, token))
        val core = StubCore { target ->
            WordAnalysis.Resolved(
                target,
                LexicalMeaning(
                    meaningId = "ventana:window",
                    form = "ventana",
                    lemma = "ventana",
                    pos = "noun",
                    upos = "NOUN",
                    translation = "window",
                    sourceId = "legacy",
                    sourceVersion = "v1",
                    licenseId = "test",
                ),
            )
        }
        val port = ReadOnlyLexicalLookup(LegacyLanguageCoreAdapter(core))
        val outcome = LexicalLookupFlow(
            LexicalLookupBinding("test", port),
        ).lookup(request) { true }

        val target = core.targets.single()
        val sentence = SentenceSegmenter.boundsAt(block, token.startUtf16, token.endUtf16)
        assertEquals("ventana", target.surfaceForm)
        assertEquals("ventana", target.normalizedForm)
        assertEquals("b", target.blockId)
        assertEquals(sentence.text, target.sentence)
        assertEquals(token.startUtf16 - sentence.startUtf16, target.tokenStartUtf16)
        assertEquals(token.endUtf16 - sentence.startUtf16, target.tokenEndUtf16)
        assertEquals("window", assertIsPresented(outcome).presentation.entry.primary)
    }

    // ---------------------------------------------------------------- helpers

    private fun validRequest(): LexicalLookupRequest {
        val factory = LexicalLookupRequestFactory(ReaderDocumentIdentity("doc", "doc-hash", "0.2", 1))
        val block = "El niño comió una manzana."
        val token = ReaderTokenizer.tokenize(0, block).single { it.text == "comió" }
        return requireNotNull(factory.tapRequest("block-1", block, token))
    }

    private fun binding(port: LexicalLookupPort, identity: String = "test-binding") =
        LexicalLookupBinding(identity, ReadOnlyLexicalLookup(port))

    private fun issue(code: LexicalIssueCode, detail: String? = null) = LexicalIssue(code, detail)

    private fun provenance(role: LexicalRole) =
        LexicalProvenance(role, "test-port", "1", LexicalResource("legacy", "v1"))

    private fun sense(
        id: String,
        lemma: String,
        pos: String,
        upos: String,
        gloss: String?,
        contextual: String? = null,
    ) = DictionarySense(
        sourceNamespace = "legacy",
        reference = DictionarySenseRef("legacy", id, "v1", SenseReferenceKind.LEGACY_MEANING_ID),
        lemma = lemma,
        pos = pos,
        gloss = gloss,
        provenance = provenance(LexicalRole.DICTIONARY),
        sourceForm = "comió",
        upos = upos,
        sourceSenseOrder = 0,
    )

    private fun contextual(id: String, text: String) = ContextualTranslation(
        text = text,
        provenance = provenance(LexicalRole.CONTEXTUAL_TRANSLATION),
        dictionarySenseRef = DictionarySenseRef("legacy", id, "v1", SenseReferenceKind.LEGACY_MEANING_ID),
    )

    private fun primarySense(request: LexicalLookupRequest): DictionarySenses =
        DictionarySenses(
            sense("sense-primary", lemma = "comer", pos = "verb", upos = "VERB", gloss = "to eat"),
            emptyList(),
        )

    private fun selectedResult(
        request: LexicalLookupRequest,
        senses: DictionarySenses,
    ): LexicalLookupResult = baseResult(request, LexicalDisposition.Selected, senses)

    private fun baseResult(
        request: LexicalLookupRequest,
        disposition: LexicalDisposition,
        senses: DictionarySenses? = null,
        contextual: ContextualTranslations? = null,
    ): LexicalLookupResult = LexicalLookupResult(
        request = request,
        disposition = disposition,
        engine = LexicalEngineInfo(
            implementation = "test-port",
            implementationVersion = "1",
            supportedKinds = setOf(LexicalRequestKind.LEXICAL_TAP),
            resourceGeneration = "test",
            legacyVersion = "engine-legacy-7",
        ),
        dictionarySenses = senses?.let { LexicalPart.Available(it, provenance(LexicalRole.DICTIONARY)) }
            ?: LexicalPart.Absent(LexicalAbsence.MISSING, provenance(LexicalRole.DICTIONARY)),
        contextualTranslations = contextual?.let {
            LexicalPart.Available(it, provenance(LexicalRole.CONTEXTUAL_TRANSLATION))
        } ?: LexicalPart.Absent(LexicalAbsence.NOT_REQUESTED),
    )

    private fun projectionOf(
        request: LexicalLookupRequest,
        result: LexicalLookupResult,
    ): ReadOnlyLexicalLookup.Projection {
        val outcome = runBlocking {
            ReadOnlyLexicalLookup(object : LexicalLookupPort {
                override suspend fun analyze(request: LexicalLookupRequest) = result
            }).lookup(request)
        }
        return outcome as ReadOnlyLexicalLookup.Projection
    }

    private fun assertIsPresented(
        outcome: LexicalLookupFlow.Outcome,
    ): LexicalLookupFlow.Outcome.Presented {
        assertTrue("expected a presented outcome, got $outcome", outcome is LexicalLookupFlow.Outcome.Presented)
        return outcome as LexicalLookupFlow.Outcome.Presented
    }

    private fun assertIsMissing(outcome: LexicalLookupFlow.Outcome): LexicalLookupFlow.Outcome.Missing {
        assertTrue("expected a missing outcome, got $outcome", outcome is LexicalLookupFlow.Outcome.Missing)
        return outcome as LexicalLookupFlow.Outcome.Missing
    }

    private fun assertIsFailure(outcome: LexicalLookupFlow.Outcome): LexicalLookupFlow.Outcome.Failure {
        assertTrue("expected a failure outcome, got $outcome", outcome is LexicalLookupFlow.Outcome.Failure)
        return outcome as LexicalLookupFlow.Outcome.Failure
    }

    private class FakePort(
        private val answer: suspend (LexicalLookupRequest) -> LexicalLookupResult,
    ) : LexicalLookupPort {
        val requests = mutableListOf<LexicalLookupRequest>()
        var calls = 0

        override suspend fun analyze(request: LexicalLookupRequest): LexicalLookupResult {
            calls += 1
            requests += request
            return answer(request)
        }
    }

    private class StubCore(private val answer: suspend (WordTarget) -> WordAnalysis) : LanguageCore {
        override val version = "stub"
        val targets = mutableListOf<WordTarget>()

        override suspend fun analyze(target: WordTarget): WordAnalysis {
            targets += target
            return answer(target)
        }
    }
}
