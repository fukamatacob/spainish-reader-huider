package net.awkay.spanishreader.integration.core.language

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalLanguageCoreTest {
    private val pack = InMemoryLanguagePack(
        listOf(
            meaning("vino", "venir", "VERB", "to come"),
            meaning("vino", "vino", "NOUN", "wine"),
            meaning("abuela", "abuela", "NOUN", "grandmother"),
            meaning("abuelo", "abuelo", "NOUN", "grandfather"),
            meaning("no", "no", "PART", "not"),
            meaning("no", "no", "NOUN", "number"),
            meaning("tranquilo", "tranquilo", "ADJ", "calm"),
            meaning("tranquila", "tranquilo", "ADJ", "calm"),
            meaning("tranquila", "tranquilar", "VERB", "to mark a commercial book"),
            meaning("banco", "banco", "NOUN", "bank", tags = setOf("bank")),
            meaning("banco", "banco", "NOUN", "bench", tags = setOf("bench")),
            meaning("guagua", "guagua", "NOUN", "bus", tags = setOf("bus", "regional")),
            meaning("guagua", "guagua", "NOUN", "baby", tags = setOf("baby")),
            meaning("ventana", "ventana", "NOUN", "window"),
            meaning("como", "comer", "VERB", "to eat"),
            meaning("como", "como", "CONJ", "as"),
            meaning("cómo", "cómo", "ADV", "how"),
            meaning("bajo", "bajo", "PREP", "under"),
            meaning("bajo", "bajo", "ADV", "quietly"),
            meaning("llama", "llama", "NOUN", "flame"),
            meaning("llama", "llamar", "VERB", "to call"),
            meaning("fui", "ir", "VERB", "to go"),
            meaning("fui", "ser", "VERB", "to be"),
            meaning("missing-translation", "missing-translation", "NOUN", null),
        ),
    )
    private val core = LocalLanguageCore(pack)

    @Test
    fun vinoVerbAndNounAreResolvedFromConstruction() = runBlocking {
        val verb = core.analyze(target("Ayer vino mi amigo.", "vino")) as WordAnalysis.Resolved
        assertEquals("to come", verb.meaning.translation)
        assertEquals("venir", verb.meaning.lemma)

        val noun = core.analyze(target("Bebimos vino tinto.", "vino")) as WordAnalysis.Resolved
        assertEquals("wine", noun.meaning.translation)
        assertEquals("vino", noun.meaning.lemma)
    }

    @Test
    fun feminineAbuelaDoesNotBecomeAbuelo() = runBlocking {
        val result = core.analyze(target("Mi abuela vive aquí.", "abuela")) as WordAnalysis.Resolved
        assertEquals("grandmother", result.meaning.translation)
        assertEquals("abuela", result.meaning.lemma)
    }

    @Test
    fun negationAndAdjectiveAreNotTop1Accidents() = runBlocking {
        val no = core.analyze(target("No tengo tiempo.", "no")) as WordAnalysis.Resolved
        assertEquals("not", no.meaning.translation)

        val tranquila = core.analyze(target("La niña está tranquila.", "tranquila")) as WordAnalysis.Resolved
        assertEquals("calm", tranquila.meaning.translation)
        assertEquals("tranquilo", tranquila.meaning.lemma)
    }

    @Test
    fun bancoIsResolvedOnlyWithContextAndOtherwiseAmbiguous() = runBlocking {
        val bench = core.analyze(target("Me senté en un banco del parque.", "banco")) as WordAnalysis.Resolved
        assertEquals("bench", bench.meaning.translation)

        val bank = core.analyze(target("Fui al banco a sacar dinero.", "banco")) as WordAnalysis.Resolved
        assertEquals("bank", bank.meaning.translation)

        val unresolved = core.analyze(target("El banco está cerrado.", "banco")) as WordAnalysis.Ambiguous
        assertEquals(setOf("bank", "bench"), unresolved.alternatives.map { it.translation }.toSet())
    }

    @Test
    fun guaguaUsesRegionalMeaningAndNeverFabricatesIt() = runBlocking {
        val resolved = core.analyze(target("En Cuba tomamos una guagua.", "guagua")) as WordAnalysis.Resolved
        assertEquals("bus", resolved.meaning.translation)

        // A pack without a target-language regional sense must not turn a
        // "baby" gloss into a regional bus result. The card gets Missing instead.
        val missingPack = InMemoryLanguagePack(
            listOf(meaning("guagua", "guagua", "NOUN", null)),
        )
        val missing = LocalLanguageCore(missingPack).analyze(target("En Cuba tomamos una guagua.", "guagua"))
        assertTrue(missing is WordAnalysis.Missing)
        assertEquals(MissingReason.NO_TRANSLATION, (missing as WordAnalysis.Missing).reason)
    }

    @Test
    fun conjunctionAndVerbComoUseDifferentContexts() = runBlocking {
        val interrogative = core.analyze(target("¿Cómo estás?", "cómo")) as WordAnalysis.Resolved
        assertEquals("how", interrogative.meaning.translation)

        val verb = core.analyze(target("Como pan todos los días.", "como")) as WordAnalysis.Resolved
        assertEquals("to eat", verb.meaning.translation)
        assertEquals("comer", verb.meaning.lemma)
    }

    @Test
    fun prepositionAndAdverbBajoUseDifferentContexts() = runBlocking {
        val preposition = core.analyze(target("El libro está bajo la mesa.", "bajo")) as WordAnalysis.Resolved
        assertEquals("under", preposition.meaning.translation)

        val adverb = core.analyze(target("Habla bajo, por favor.", "bajo")) as WordAnalysis.Resolved
        assertEquals("quietly", adverb.meaning.translation)
    }

    @Test
    fun nounAndVerbLlamaUseDifferentContexts() = runBlocking {
        val noun = core.analyze(target("La llama del fuego era alta.", "llama")) as WordAnalysis.Resolved
        assertEquals("flame", noun.meaning.translation)

        val verb = core.analyze(target("Ella llama a su madre.", "llama")) as WordAnalysis.Resolved
        assertEquals("to call", verb.meaning.translation)
    }

    @Test
    fun fuiIrAndSerUseDifferentContexts() = runBlocking {
        val ir = core.analyze(target("Fui a la escuela.", "fui")) as WordAnalysis.Resolved
        assertEquals("to go", ir.meaning.translation)

        val ser = core.analyze(target("Fui una persona tímida.", "fui")) as WordAnalysis.Resolved
        assertEquals("to be", ser.meaning.translation)
    }

    @Test
    fun longestExpressionMatchWinsOverTheComponentWord() = runBlocking {
        val expression = meaning(
            form = "di cuenta de",
            lemma = "darse cuenta de",
            pos = "EXPR",
            translation = "to realize",
        )
        val withExpressions = LocalLanguageCore(
            pack,
            expressions = LongestMatchExpressionIndex(listOf(ExpressionEntry("di cuenta de", expression))),
        )
        val hit = withExpressions.analyze(target("Me di cuenta de que era tarde.", "cuenta")) as WordAnalysis.Resolved
        assertEquals("to realize", hit.meaning.translation)

        val ordinary = core.analyze(target("La cuenta está en la mesa.", "cuenta"))
        assertTrue(ordinary !is WordAnalysis.Resolved || ordinary.meaning.translation != "to realize")
    }

    @Test
    fun expressionWithoutTranslationIsMissing() = runBlocking {
        val expression = meaning(
            form = "di cuenta de",
            lemma = "darse cuenta de",
            pos = "EXPR",
            translation = null,
        )
        val withExpressions = LocalLanguageCore(
            pack,
            expressions = LongestMatchExpressionIndex(listOf(ExpressionEntry("di cuenta de", expression))),
        )
        val result = withExpressions.analyze(target("Me di cuenta de que era tarde.", "cuenta"))
        assertTrue(result is WordAnalysis.Missing)
        assertEquals(MissingReason.NO_TRANSLATION, (result as WordAnalysis.Missing).reason)
    }

    @Test
    fun sourceSenseOrderAndFrequencyPriorResolveCommonVerbs() = runBlocking {
        val sourcePack = InMemoryLanguagePack(
            listOf(
                meaning(
                    "comió", "comer", "VERB", "to eat",
                    senseIndex = 0, frequencyLemma = "comer", frequencyPos = "v",
                ),
                meaning(
                    "comió", "comer", "VERB", "to have lunch",
                    senseIndex = 1, frequencyLemma = "comer", frequencyPos = "v",
                ),
                meaning(
                    "vive", "vivar", "VERB", "to applaud",
                    senseIndex = 0, frequencyLemma = "vivir", frequencyPos = "v",
                ),
                meaning(
                    "vive", "vivir", "VERB", "to live; to be alive",
                    senseIndex = 0, frequencyLemma = "vivir", frequencyPos = "v",
                ),
            ),
        )
        val sourceCore = LocalLanguageCore(sourcePack)
        val comio = sourceCore.analyze(target("El niño comió una manzana.", "comió")) as WordAnalysis.Resolved
        assertEquals("to eat", comio.meaning.translation)
        val vive = sourceCore.analyze(target("Mi abuela vive aquí.", "vive")) as WordAnalysis.Resolved
        assertEquals("to live; to be alive", vive.meaning.translation)
        assertEquals("vivir", vive.meaning.lemma)
    }

    @Test
    fun determinerPrefersNounReadingOverHomographicAdjective() = runBlocking {
        val sourcePack = InMemoryLanguagePack(
            listOf(
                meaning(
                    "celular", "celular", "ADJ", "cellular",
                    senseIndex = 0, frequencyLemma = "celular", frequencyPos = "adj",
                ),
                meaning(
                    "celular", "celular", "NOUN", "cell phone",
                    tags = setOf("Latin-America"), senseIndex = 0,
                    frequencyLemma = "celular", frequencyPos = "adj",
                ),
            ),
        )
        val result = LocalLanguageCore(sourcePack)
            .analyze(target("¿Dónde está mi celular?", "celular")) as WordAnalysis.Resolved
        assertEquals("cell phone", result.meaning.translation)
        assertEquals("NOUN", result.meaning.pos)
    }

    @Test
    fun expressionHeadDoesNotReplaceInterrogativeWord() = runBlocking {
        val expression = meaning("cómo estás", "cómo estás", "EXPR", "how are you?")
        val sourcePack = InMemoryLanguagePack(
            listOf(
                meaning("cómo", "cómo", "ADV", "how", senseIndex = 0),
                meaning("estás", "estar", "VERB", "to be", senseIndex = 0),
            ),
        )
        val withExpressions = LocalLanguageCore(
            sourcePack,
            expressions = LongestMatchExpressionIndex(
                listOf(ExpressionEntry("cómo estás", expression, sourcePos = "phrase")),
            ),
        )
        val how = withExpressions.analyze(target("¿Cómo estás?", "cómo")) as WordAnalysis.Resolved
        assertEquals("how", how.meaning.translation)
    }

    @Test
    fun verbalExpressionMatchesFirstContentHead() = runBlocking {
        val expression = meaning("echo de menos", "echar de menos", "VERB", "to miss")
        val sourcePack = InMemoryLanguagePack(listOf(meaning("echo", "echar", "VERB", "to throw")))
        val withExpressions = LocalLanguageCore(
            sourcePack,
            expressions = LongestMatchExpressionIndex(
                listOf(ExpressionEntry("echo de menos", expression, sourcePos = "verb")),
            ),
        )
        val result = withExpressions.analyze(
            target("Echo de menos a mi familia.", "echo"),
        ) as WordAnalysis.Resolved
        assertEquals("to miss", result.meaning.translation)
    }

    @Test
    fun regionalHomonymDoesNotBecomePrimaryNoun() = runBlocking {
        val sourcePack = InMemoryLanguagePack(
            listOf(
                meaning(
                    "foco", "foco", "NOUN", "spotlight",
                    senseIndex = 0, frequencyLemma = "foco", frequencyPos = "n",
                ),
                meaning(
                    "foco", "foco", "NOUN", "light bulb", region = "Latin-America",
                    senseIndex = 2, frequencyLemma = "foco", frequencyPos = "n",
                ),
            ),
        )
        val result = LocalLanguageCore(sourcePack)
            .analyze(target("El foco está roto.", "foco")) as WordAnalysis.Ambiguous
        assertEquals(setOf("spotlight", "light bulb"), result.alternatives.map { it.translation }.toSet())
    }

    @Test
    fun ambiguousAccentFoldingIsOrderIndependent() = runBlocking {
        val header = "meaning_id\tform\tlemma\tpos\tupos\ttranslation\tcontextual_translation\t" +
            "sense_label\tregion\tregister\ttags\tsource_id\tsource_version\tlicense_id"
        val first = "af1\tá\ta\tadj\tADJ\tfirst\t\t\t\t\t\tpoc02\t1\tunresolved"
        val second = "af2\tà\ta\tadj\tADJ\tsecond\t\t\t\t\t\tpoc02\t1\tunresolved"
        // Both exact forms fold to "a"; neither is an exact "a" form. The
        // fallback must not pick whichever row happened to be read first.
        val one = DelimitedLanguagePack("accent-order-1", sequenceOf(header, first, second))
        val two = DelimitedLanguagePack("accent-order-2", sequenceOf(header, second, first))
        assertTrue(one.candidates(target("a", "a")).isEmpty())
        assertTrue(two.candidates(target("a", "a")).isEmpty())

        // A single exact accented form still supports the convenience fallback.
        val single = DelimitedLanguagePack("accent-order-3", sequenceOf(header, first))
        assertEquals("first", single.candidates(target("a", "a")).single().translation)
    }

    @Test
    fun packLookupFoldsAccentsWhenTheSourceStoresThemWithout() = runBlocking {
        val accentedPack = DelimitedLanguagePack(
            "test-pack-1",
            sequenceOf(
                "meaning_id\tform\tlemma\tpos\tupos\ttranslation\tcontextual_translation\tsense_label\tregion\tregister\ttags\tsource_id\tsource_version\tlicense_id",
                "m1\tcomo\tcomo\tadv\tADV\thow\t\t\t\t\t\tpoc02\t1\tunresolved",
            ),
        )
        val candidates = accentedPack.candidates(target("¿Cómo estás?", "cómo"))
        assertEquals(1, candidates.size)
        assertEquals("how", candidates.single().translation)
    }

    @Test
    fun delimitedPackParsesContextAndProvenance() = runBlocking {
        val pack = DelimitedLanguagePack(
            "test-pack-1",
            sequenceOf(
                "meaning_id\tform\tlemma\tpos\tupos\ttranslation\tcontextual_translation\tsense_label\tregion\tregister\ttags\tsource_id\tsource_version\tlicense_id",
                "m1\tvino\tvenir\tverb\tVERB\tto come\tcame\t\t\t\t\tpoc02\t1\tunresolved",
                "m2\tvino\tvino\tnoun\tNOUN\twine\t\t\t\t\t\tpoc02\t1\tunresolved",
            ),
        )
        val candidates = pack.candidates(target("Ayer vino mi amigo.", "vino"))
        assertEquals(2, candidates.size)
        assertEquals("came", candidates.first().contextualTranslation)
        assertEquals("poc02", candidates.first().sourceId)
        assertEquals("unresolved", candidates.last().licenseId)
    }

    @Test
    fun missingTranslationNeverBecomesResolved() = runBlocking {
        val result = core.analyze(target("This is missing-translation.", "missing-translation"))
        assertTrue(result is WordAnalysis.Missing)
        assertEquals(MissingReason.NO_TRANSLATION, (result as WordAnalysis.Missing).reason)
    }

    @Test
    fun singleTranslationCandidateResolvesWithoutADictionaryLottery() = runBlocking {
        val result = core.analyze(target("La ventana está abierta.", "ventana")) as WordAnalysis.Resolved
        assertEquals("window", result.meaning.translation)
    }

    private fun target(sentence: String, surface: String): WordTarget {
        val start = sentence.indexOf(surface, ignoreCase = true)
        require(start >= 0) { "target missing from sentence" }
        return WordTarget(
            surfaceForm = surface,
            normalizedForm = surface.lowercase(),
            blockId = "block-test",
            tokenStartUtf16 = start,
            tokenEndUtf16 = start + surface.length,
            sentence = sentence,
        )
    }

    private fun meaning(
        form: String,
        lemma: String,
        pos: String,
        translation: String?,
        tags: Set<String> = emptySet(),
        senseIndex: Int? = null,
        frequencyLemma: String? = null,
        frequencyPos: String? = null,
        region: String? = null,
    ) = LexicalMeaning(
        meaningId = "${lemma}:${pos}:${translation ?: "missing"}",
        form = form,
        lemma = lemma,
        pos = pos,
        upos = pos,
        translation = translation,
        tags = tags,
        region = region,
        sourceId = "test",
        sourceVersion = "1",
        licenseId = "test-only",
        senseIndex = senseIndex,
        frequencyLemma = frequencyLemma,
        frequencyPos = frequencyPos,
    )

    private class InMemoryLanguagePack(
        private val entries: List<LexicalMeaning>,
    ) : LanguagePack {
        override val version: String = "test-pack-1"
        override suspend fun candidates(target: WordTarget): List<LexicalMeaning> =
            entries.filter { it.form.equals(target.normalizedForm, ignoreCase = true) }
    }
}
