package net.awkay.spanishreader.integration.core.language

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguageCoreDiagnosticsTest {
    @Test
    fun exactPathParityAndTrace() = runBlocking {
        val meaning = meaning("vino:1", "vino", "vino", "NOUN", "wine")
        val core = LocalLanguageCore(FakePack(listOf(meaning)))
        val target = target("vino")
        assertParity(core, target)
        val trace = core.analyzeWithTrace(target)
        assertEquals(RetrievalPath.EXACT_FORM, trace.retrievalPath)
        assertEquals(TraceStatus.COMPLETE, trace.traceStatus)
        assertEquals(listOf(meaning.meaningId), trace.retrievedCandidates.map { it.meaningId })
        assertEquals(listOf(meaning.meaningId), trace.rankingInputIds)
        assertEquals(meaning.meaningId, trace.selectedMeaningId)
        assertEquals(CandidateStage.EXACT_FORM, trace.retrievedCandidates.single().stage)
    }

    @Test
    fun formIndexPathUsesTheSamePipeline() = runBlocking {
        val meaning = meaning("vino:1", "vino", "vino", "NOUN", "wine")
        val core = LocalLanguageCore(
            FakePack(emptyList(), lemmaMeanings = mapOf("vino" to listOf(meaning))),
            formIndex = object : FormIndex {
                override suspend fun lookup(form: String): List<FormLink> =
                    listOf(FormLink("vino", "NOUN", "noun", "lex:vino", folded = true))
            },
        )
        val target = target("vinos")
        assertParity(core, target)
        val trace = core.analyzeWithTrace(target)
        assertEquals(RetrievalPath.FORM_INDEX_FALLBACK, trace.retrievalPath)
        assertEquals(TraceStatus.COMPLETE, trace.traceStatus)
        assertEquals(listOf(meaning.meaningId), trace.retrievedCandidates.map { it.meaningId })
        assertEquals(CandidateStage.FORM_INDEX_FALLBACK, trace.retrievedCandidates.single().stage)
    }

    @Test
    fun expressionPathParity() = runBlocking {
        val meaning = meaning("expr:1", "de repente", "repente", "ADV", "suddenly")
        val core = LocalLanguageCore(
            FakePack(emptyList()),
            expressions = object : ExpressionIndex {
                override fun match(target: WordTarget): LexicalMeaning? = meaning
            },
        )
        val target = target("repente")
        assertParity(core, target)
        val trace = core.analyzeWithTrace(target)
        assertEquals(RetrievalPath.EXPRESSION, trace.retrievalPath)
        assertEquals(TraceStatus.COMPLETE, trace.traceStatus)
        assertEquals(meaning.meaningId, trace.selectedMeaningId)
        assertTrue(trace.rankingInputIds.isEmpty())
        assertEquals(CandidateStage.EXPRESSION, trace.retrievedCandidates.single().stage)
    }

    @Test
    fun ambiguousPathKeepsPreRankingSetAndNullSelection() = runBlocking {
        val first = meaning("vino:1", "vino", "vino", "NOUN", "wine")
        val second = meaning("venir:2", "vino", "venir", "VERB", "to come")
        val core = LocalLanguageCore(
            FakePack(listOf(first, second)),
            contextRanker = object : ContextRanker {
                override suspend fun rank(target: WordTarget, candidates: List<LexicalMeaning>): Ranking =
                    Ranking(null, candidates)
            },
        )
        val target = target("vino")
        assertParity(core, target)
        val trace = core.analyzeWithTrace(target)
        assertEquals(RetrievalPath.EXACT_FORM, trace.retrievalPath)
        assertEquals(TraceStatus.COMPLETE, trace.traceStatus)
        assertEquals(listOf("vino:1", "venir:2"), trace.retrievedCandidates.map { it.meaningId })
        assertEquals(listOf("vino:1", "venir:2"), trace.rankingInputIds)
        assertEquals(2, trace.retrievedCandidates.size)
        assertEquals(null, trace.selectedMeaningId)
        assertTrue(trace.result is WordAnalysis.Ambiguous)
    }

    @Test
    fun traceDoesNotRepeatRetrieval() = runBlocking {
        var calls = 0
        val meaning = meaning("vino:1", "vino", "vino", "NOUN", "wine")
        val core = LocalLanguageCore(object : LanguagePack {
            override val version = "test"
            override suspend fun candidates(target: WordTarget): List<LexicalMeaning> {
                calls++
                return listOf(meaning)
            }
        })
        val trace = core.analyzeWithTrace(target("vino"))
        assertEquals(1, calls)
        assertEquals(RetrievalPath.EXACT_FORM, trace.retrievalPath)
        assertEquals(listOf(meaning), (trace.result as WordAnalysis.Resolved).let { listOf(it.meaning) })
    }

    @Test
    fun missingAndNoTranslationPathsParity() = runBlocking {
        val empty = LocalLanguageCore(FakePack(emptyList()))
        val noForm = target("nada")
        assertParity(empty, noForm)
        val noFormTrace = empty.analyzeWithTrace(noForm)
        assertEquals(RetrievalPath.NONE, noFormTrace.retrievalPath)
        assertEquals(TraceStatus.NO_FORM, noFormTrace.traceStatus)

        val untranslated = meaning("m:1", "vino", "vino", "NOUN", null)
        val noTranslation = LocalLanguageCore(FakePack(listOf(untranslated)))
        val noTranslationTarget = target("vino")
        assertParity(noTranslation, noTranslationTarget)
        val trace = noTranslation.analyzeWithTrace(noTranslationTarget)
        assertEquals(RetrievalPath.EXACT_FORM, trace.retrievalPath)
        assertEquals(TraceStatus.NO_TRANSLATION, trace.traceStatus)
        assertEquals(listOf(untranslated.meaningId), trace.retrievedCandidates.map { it.meaningId })
        assertTrue(trace.rankingInputIds.isEmpty())
    }

    @Test
    fun errorPathParity() = runBlocking {
        val core = LocalLanguageCore(object : LanguagePack {
            override val version = "test"
            override suspend fun candidates(target: WordTarget): List<LexicalMeaning> =
                throw IllegalStateException("pack failed")
        })
        val target = target("vino")
        assertParity(core, target)
        val trace = core.analyzeWithTrace(target)
        assertEquals(RetrievalPath.NONE, trace.retrievalPath)
        assertEquals(TraceStatus.ERROR, trace.traceStatus)
        assertTrue(trace.result is WordAnalysis.Error)
    }

    private suspend fun assertParity(core: LocalLanguageCore, target: WordTarget) {
        assertEquals(core.analyze(target), core.analyzeWithTrace(target).result)
    }

    private fun meaning(
        id: String,
        form: String,
        lemma: String,
        pos: String,
        translation: String?,
    ) = LexicalMeaning(
        meaningId = id,
        form = form,
        lemma = lemma,
        pos = pos,
        upos = pos,
        translation = translation,
        sourceId = "test",
        sourceVersion = "1",
        licenseId = "test-only",
    )

    private class FakePack(
        private val exact: List<LexicalMeaning>,
        private val lemmaMeanings: Map<String, List<LexicalMeaning>> = emptyMap(),
    ) : LanguagePack {
        override val version = "test-pack"
        override suspend fun candidates(target: WordTarget): List<LexicalMeaning> = exact
        override suspend fun candidatesForLemma(lemma: String, pos: String?): List<LexicalMeaning> =
            lemmaMeanings[lemma].orEmpty()
    }

    private fun target(surface: String) = WordTarget(
        surfaceForm = surface,
        normalizedForm = surface.lowercase(),
        blockId = "test",
        tokenStartUtf16 = 0,
        tokenEndUtf16 = surface.length,
        sentence = surface,
    )
}
