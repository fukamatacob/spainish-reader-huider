package net.awkay.spanishreader.integration.core.language

import kotlinx.coroutines.CancellationException

/**
 * A deliberately small, explainable rule set for INT1. It uses grammar, nearby
 * words and source-backed frequency/sense order; it is not a trained WSD model
 * and it never invents meanings.
 */
class SimpleContextRanker(
    private val pack: LanguagePack? = null,
) : ContextRanker {
    private val contextual = ContextualSenseSelector(pack)
    override suspend fun rank(target: WordTarget, candidates: List<LexicalMeaning>): Ranking {
        val distinct = candidates.distinctBy { it.meaningId }
        if (distinct.size <= 1) {
            return Ranking(distinct.singleOrNull(), emptyList(), listOf("single-candidate"))
        }
        val sentence = target.sentence
        val normalized = target.normalizedForm.lowercase()
        val evidence = mutableListOf<String>()

        fun choose(
            meaning: LexicalMeaning?,
            why: String,
        ): Ranking? {
            if (meaning == null) return null
            evidence += why
            return Ranking(meaning, distinct.filter { it.meaningId != meaning.meaningId }, evidence)
        }

        fun byLemmaAndPos(lemma: String, vararg pos: String): LexicalMeaning? =
            distinct.firstOrNull {
                it.lemma.equals(lemma, ignoreCase = true) &&
                    pos.any { p -> it.pos.equals(p, ignoreCase = true) || it.upos.equals(p, ignoreCase = true) }
            }

        fun byTag(vararg tags: String): LexicalMeaning? =
            distinct.firstOrNull { meaning ->
                tags.any { tag -> meaning.tags.any { it.equals(tag, ignoreCase = true) } }
            }

        fun byGloss(vararg needles: String): LexicalMeaning? =
            distinct.firstOrNull { meaning ->
                needles.any { needle ->
                    Regex(
                        "(?iu)(?<![\\p{L}\\p{M}])${Regex.escape(needle.trim())}(?![\\p{L}\\p{M}])",
                    ).containsMatchIn(meaning.translation.orEmpty())
                }
            }

        when (normalized) {
            "banco" -> {
                val bench = hasAny(sentence, "parque", "senté", "sentar", "plaza", "madera", "banco del parque")
                val bank = hasAny(sentence, "dinero", "sacar", "cuenta", "oficina", "financiero", "ir al banco")
                choose(
                    when {
                        bench && !bank -> byTag("bench")
                        bank && !bench -> byTag("bank")
                        else -> null
                    },
                    "banco: " + if (bench) "bench context" else "bank context",
                )?.let { return it }
            }

            "como", "cómo" -> {
                if (normalized == "cómo") {
                    choose(byLemmaAndPos("cómo", "ADV"), "cómo: interrogative/adverb")
                        ?.let { return it }
                }
                val food = hasAny(sentence, "pan", "carne", "fruta", "desayuno", "comida", "cena", "arroz")
                choose(
                    if (food) byLemmaAndPos("comer", "VERB") else byLemmaAndPos("como", "CONJ", "ADV"),
                    if (food) "como: first-person verb + object" else "como: conjunction/adverb",
                )?.let { return it }
            }

            "bajo" -> {
                val preposition = hasAny(sentence, "mesa", "cama", "silla", "puente", "árbol", "debajo")
                val adverb = hasAny(sentence, "habla", "voz", "favor", "despacio")
                choose(
                    when {
                        preposition && !adverb -> byLemmaAndPos("bajo", "PREP", "ADP")
                        adverb && !preposition -> byGloss("quietly", "softly")
                        else -> null
                    },
                    "bajo: " + if (preposition) "preposition context" else "adverb context",
                )?.let { return it }
            }

            "llama" -> {
                val noun = hasAny(sentence, "fuego", "llama del", "alta", "baja")
                val verb = Regex("(?iu)\\bllama\\s+(a|por)\\b").containsMatchIn(sentence) ||
                    hasAny(sentence, "madre", "teléfono", "llamar")
                choose(
                    when {
                        noun && !verb -> byLemmaAndPos("llama", "NOUN")
                        verb && !noun -> byLemmaAndPos("llamar", "VERB")
                        else -> null
                    },
                    "llama: " + if (noun) "noun context" else "verb context",
                )?.let { return it }
            }

            "fui" -> {
                val ir = hasAny(sentence, "a la", "al ", "a las", "de viaje", "de compras", "a casa")
                val ser = hasAny(sentence, "una persona", "un niño", "muy", "tímid", "feliz", "el mejor")
                choose(
                    when {
                        ir && !ser -> byLemmaAndPos("ir", "VERB")
                        ser && !ir -> byLemmaAndPos("ser", "VERB")
                        else -> null
                    },
                    "fui: " + if (ir) "ir context" else "ser context",
                )?.let { return it }
            }

            "guagua" -> {
                choose(byTag("bus", "regional"), "guagua: regional bus")
                    ?.let { return it }
            }

            "no" -> {
                choose(
                    distinct.firstOrNull {
                        it.pos.equals("PART", true) || it.pos.equals("ADV", true)
                    },
                    "no: negation/particle",
                )?.let { return it }
            }

            "tranquilo", "tranquila", "tranquilos", "tranquilas" -> {
                choose(
                    distinct.firstOrNull {
                        it.pos.equals("ADJ", true) && !it.lemma.equals("tranquilar", true)
                    },
                    "tranquilo: adjective",
                )?.let { return it }
            }

            "ventana", "ventanas" -> {
                val openingContext = hasAny(
                    sentence,
                    "abierta", "abierto", "abiertas", "abiertos",
                    "cerrada", "cerrado", "cerradas", "cerrados",
                    "cristal", "calle", "vista",
                )
                if (openingContext) {
                    choose(byLemmaAndPos("ventana", "NOUN"), "ventana: opening context")?.let { return it }
                }
            }

            "abuela", "abuelas" -> {
                choose(
                    distinct.firstOrNull {
                        it.lemma.equals("abuela", true)
                    },
                    "abuela: feminine noun",
                )?.let { return it }
            }

            "quejas" -> {
                val noun = hasAny(sentence, "las quejas", "de los", "presentaron", "reclamaciones")
                choose(
                    if (noun) byLemmaAndPos("queja", "NOUN") else byLemmaAndPos("quejarse", "VERB"),
                    "quejas: context",
                )?.let { return it }
            }

            "sí" -> {
                choose(byTag("yes"), "sí: affirmation")?.let { return it }
            }

            "ya" -> {
                val completed = Regex(
                    "(?iu)(?<![\\p{L}\\p{M}])ya\\s+[\\p{L}\\p{M}]+(?:ó|é|aste|iste|aron|ieron)(?![\\p{L}\\p{M}])",
                ).containsMatchIn(sentence)
                if (completed) {
                    choose(byGloss("already"), "ya: completed action")?.let { return it }
                }
            }

            "por" -> {
                if (hasAny(sentence, "gracias por", "por favor", "por tu", "por su")) {
                    choose(byGloss("for"), "por: for/benefit context")?.let { return it }
                }
            }

            "muy" -> {
                choose(byGloss("very"), "muy: degree adverb")?.let { return it }
            }

            "hay" -> {
                choose(byGloss("there is", "there are", "there be"), "hay: existential")
                    ?.let { return it }
            }

            "nada" -> {
                if (hasAny(sentence, "no ")) {
                    choose(byLemmaAndPos("nada", "PRON"), "nada: negative concord")?.let { return it }
                }
            }

            "nadie" -> {
                choose(byLemmaAndPos("nadie", "PRON"), "nadie: pronoun")?.let { return it }
            }

            "ni" -> {
                if (Regex("(?iu)\\bni\\b.+\\bni\\b").containsMatchIn(sentence)) {
                    choose(byLemmaAndPos("ni", "CCONJ", "CONJ"), "ni: coordinating negation")
                        ?.let { return it }
                }
            }

            "mientras" -> {
                choose(byGloss("while"), "mientras: conjunction")?.let { return it }
            }

            "mucho", "mucha", "muchos", "muchas" -> {
                val next = wordAfter(target)
                if (next != null && next !in WORDS_AFTER_QUANTIFIER) {
                    choose(byLemmaAndPos("mucho", "DET"), "mucho: determiner before noun")
                        ?.let { return it }
                }
            }

            "a" -> {
                choose(byLemmaAndPos("a", "ADP", "PREP"), "a: preposition")?.let { return it }
            }
        }

        // General grammatical interpretation and sense selection. It is applied
        // after the explicit high-confidence rules above and before the old
        // conservative fallbacks.
        contextual.rank(target, distinct)?.let { return it }

        // A determiner/possessive immediately before the token makes a noun
        // reading much more likely than a homographic adjective ("mi celular",
        // "el colectivo"). If the noun senses still compete, keep Ambiguous.
        if (hasDeterminerBefore(target)) {
            val nouns = distinct.filter {
                posFamily(it.pos) == "NOUN" &&
                    !it.pos.equals("PROPN", ignoreCase = true) &&
                    !it.upos.equals("PROPN", ignoreCase = true)
            }
            if (nouns.isNotEmpty() && nouns.size < distinct.size) {
                val chosen = selectPrimary(nouns, "NOUN")
                if (chosen != null) {
                    return Ranking(
                        chosen = chosen,
                        alternatives = distinct.filter { it.meaningId != chosen.meaningId },
                        evidence = evidence + "noun context after determiner",
                    )
                }
                return Ranking(
                    chosen = null,
                    alternatives = nouns.distinctBy { it.meaningId },
                    evidence = evidence + "noun context but competing noun senses",
                )
            }
        }

        // The source frequency table gives one dominant lemma/POS for many
        // surface forms. When that analysis is present and unambiguous, prefer
        // its primary source sense instead of a shortest-gloss lottery.
        val dominant = dominantAnalysis(distinct)
        if (dominant != null) {
            selectPrimary(dominant.first, dominant.second)?.let { chosen ->
                return Ranking(
                    chosen = chosen,
                    alternatives = distinct.filter { it.meaningId != chosen.meaningId },
                    evidence = evidence + "dominant source analysis: ${dominant.second}/${dominant.first.first().lemma}",
                )
            }
        }

        // If all candidates share one lemma/POS, the remaining choice is a
        // source sense, not a lemma/POS ambiguity. Use the source's primary
        // sense only when it is a safe choice for that word class.
        val groups = distinct.groupBy { it.lemma.lowercase() to it.pos.lowercase() }
        if (groups.size == 1) {
            val group = groups.values.single()
            selectPrimary(group, group.first().pos)?.let { chosen ->
                return Ranking(
                    chosen = chosen,
                    alternatives = distinct.filter { it.meaningId != chosen.meaningId },
                    evidence = evidence + "primary source sense (${chosen.lemma}/${chosen.pos})",
                )
            }
        }

        return Ranking(
            chosen = null,
            alternatives = distinct,
            evidence = evidence + "no deterministic context rule; keep alternatives",
        )
    }

    private fun dominantAnalysis(candidates: List<LexicalMeaning>): Pair<List<LexicalMeaning>, String>? {
        val lemma = candidates.mapNotNull { it.frequencyLemma?.trim()?.takeIf(String::isNotEmpty) }
            .distinct()
            .singleOrNull()
            ?: return null
        val pos = candidates.mapNotNull { it.frequencyPos?.trim()?.takeIf(String::isNotEmpty) }
            .distinct()
            .singleOrNull()
        val byLemma = candidates.filter { it.lemma.equals(lemma, ignoreCase = true) }
        if (byLemma.isEmpty()) return null
        val family = pos?.let(::posFamily)
        val selected = if (family == null || family == "NONE") {
            byLemma
        } else {
            byLemma.filter { posFamily(it.pos) == family || posFamily(it.upos) == family }
                .ifEmpty { byLemma }
        }
        return selected to (pos ?: selected.first().pos)
    }

    private fun selectPrimary(candidates: List<LexicalMeaning>, pos: String?): LexicalMeaning? {
        val indexed = candidates.filter { it.senseIndex != null }
        if (indexed.isEmpty()) return null
        val min = indexed.minOf { it.senseIndex!! }
        if (min != 0) return null
        val primary = indexed.filter { it.senseIndex == 0 }
        if (primary.size != 1) return null
        val chosen = primary.single()
        val family = posFamily(pos ?: chosen.pos)
        if (family == "NOUN" || family == "ADJ") {
            // A first source sense is not enough for a homonym. "banco",
            // "foco", "plata" and similar nouns need context or a regional
            // preference, otherwise the card must stay Ambiguous.
            val translations = candidates.mapNotNull { it.translation?.trim()?.takeIf(String::isNotEmpty) }
                .distinct()
            if (translations.size > 1) return null
        }
        return chosen
    }

    private fun posFamily(value: String?): String = when (value?.trim()?.lowercase()) {
        "n", "noun", "propn", "prop", "proper noun" -> "NOUN"
        "v", "verb", "aux", "auxiliary", "verbo" -> "VERB"
        "adj", "adjective" -> "ADJ"
        "adv", "adverb" -> "ADV"
        "pron", "pn", "pronoun", "personalpronoun", "indefinitepronoun",
        "interrogativepronoun", "possessivepronoun", "relativepronoun" -> "PRON"
        "det", "determiner", "article" -> "DET"
        "prep", "preposition", "adp" -> "ADP"
        "conj", "conjunction", "cconj", "sconj", "sconjunction" -> "CONJ"
        "part", "particle" -> "PART"
        "num", "numeral" -> "NUM"
        "intj", "interjection" -> "INTJ"
        "x", "other", "none" -> "NONE"
        else -> value.orEmpty().trim().uppercase()
    }

    private val WORDS_AFTER_QUANTIFIER = setOf(
        "más", "mas", "menos", "mejor", "peor", "antes", "después", "despues",
        "tarde", "temprano", "pronto", "luego", "aquí", "aqui", "allí", "alli",
        "así", "asi", "bien", "mal", "poco", "tanto", "cuanto", "cuando",
        "como", "donde", "muy", "de", "del", "que", "en", "por", "para",
        "con", "sin", "a", "al",
    )

    private fun wordAfter(target: WordTarget): String? {
        val start = target.tokenEndUtf16.coerceIn(0, target.sentence.length)
        val match = Regex("(?iu)(?<![\\p{L}\\p{M}])([\\p{L}\\p{M}]+)")
            .find(target.sentence, start)
            ?: return null
        if (target.sentence.substring(start, match.range.first).any { !it.isWhitespace() }) return null
        return match.groupValues.getOrNull(1)?.let(::foldSpanishAccents)
    }

    private fun hasDeterminerBefore(target: WordTarget): Boolean {
        val start = target.tokenStartUtf16.coerceIn(0, target.sentence.length)
        val before = target.sentence.substring(0, start).trimEnd()
        return Regex(
            "(?iu)(?<![\\p{L}\\p{M}])" +
                "(el|la|los|las|un|una|unos|unas|mi|mis|tu|tus|su|sus|" +
                "este|esta|estos|estas|ese|esa|esos|esas|aquel|aquella|" +
                "alguno|alguna|ningún|ninguna)\\s*$",
        ).containsMatchIn(before)
    }

    private fun hasAny(sentence: String, vararg words: String): Boolean =
        words.any { word ->
            Regex(
                "(?iu)(?<![\\p{L}\\p{M}])${Regex.escape(word.trim())}(?![\\p{L}\\p{M}])",
            ).containsMatchIn(sentence)
        }
}

/**
 * Local-only facade. It filters out meanings without a target-language
 * translation, then asks the ranker. A missing translation can never become
 * Resolved.
 */
class LocalLanguageCore(
    private val pack: LanguagePack,
    contextRanker: ContextRanker? = null,
    private val expressions: ExpressionIndex? = null,
    private val formIndex: FormIndex? = null,
) : LanguageCore, LanguageCoreDiagnostics {
    private val ranker: ContextRanker = contextRanker ?: SimpleContextRanker(pack)
    override val version: String
        get() = pack.version

    private data class AnalysisOutcome(
        val result: WordAnalysis,
        val diagnostic: DiagnosticAnalysis?,
    )

    override suspend fun analyze(target: WordTarget): WordAnalysis =
        analyzeInternal(target, trace = false).result

    override suspend fun analyzeWithTrace(target: WordTarget): DiagnosticAnalysis =
        analyzeInternal(target, trace = true).diagnostic
            ?: error("diagnostic trace was not produced")

    private suspend fun analyzeInternal(target: WordTarget, trace: Boolean): AnalysisOutcome {
        fun diagnosticCandidate(meaning: LexicalMeaning, stage: CandidateStage): DiagnosticCandidate =
            DiagnosticCandidate(
                meaningId = meaning.meaningId,
                form = meaning.form,
                lemma = meaning.lemma,
                pos = meaning.pos,
                upos = meaning.upos,
                gloss = meaning.translation,
                sourceId = meaning.sourceId,
                sourceVersion = meaning.sourceVersion,
                licenseId = meaning.licenseId,
                lexemeUid = meaning.lexemeUid,
                senseIndex = meaning.senseIndex,
                stage = stage,
            )

        fun outcome(
            result: WordAnalysis,
            path: RetrievalPath,
            retrieved: List<LexicalMeaning>,
            rankingInputIds: List<String>,
            status: TraceStatus,
        ): AnalysisOutcome {
            val diagnostic = if (!trace) {
                null
            } else {
                DiagnosticAnalysis(
                    result = result,
                    retrievalPath = path,
                    retrievedCandidates = retrieved.map {
                        diagnosticCandidate(it, when (path) {
                            RetrievalPath.EXPRESSION -> CandidateStage.EXPRESSION
                            RetrievalPath.FORM_INDEX_FALLBACK -> CandidateStage.FORM_INDEX_FALLBACK
                            RetrievalPath.EXACT_FORM -> CandidateStage.EXACT_FORM
                            RetrievalPath.NONE -> CandidateStage.EXACT_FORM
                        })
                    },
                    rankingInputIds = rankingInputIds,
                    selectedMeaningId = (result as? WordAnalysis.Resolved)?.meaning?.meaningId,
                    traceStatus = status,
                )
            }
            return AnalysisOutcome(result, diagnostic)
        }

        fun failure(message: String): AnalysisOutcome = outcome(
            WordAnalysis.Error(target, message, retryable = true),
            RetrievalPath.NONE,
            emptyList(),
            emptyList(),
            TraceStatus.ERROR,
        )

        val expression = try {
            expressions?.match(target)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            return failure("Expression index unavailable")
        }
        if (expression != null) {
            val retrieved = listOf(expression)
            if (expression.translation.isNullOrBlank()) {
                return outcome(
                    WordAnalysis.Missing(
                        target,
                        MissingReason.NO_TRANSLATION,
                        detail = "Expression has no target-language meaning",
                    ),
                    RetrievalPath.EXPRESSION,
                    retrieved,
                    emptyList(),
                    TraceStatus.NO_TRANSLATION,
                )
            }
            return outcome(
                WordAnalysis.Resolved(
                    target,
                    expression,
                    listOf("longest expression match: ${expression.lemma}"),
                ),
                RetrievalPath.EXPRESSION,
                retrieved,
                emptyList(),
                TraceStatus.COMPLETE,
            )
        }

        val exactCandidates = try {
            pack.candidates(target)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            return failure("Language pack unavailable")
        }
        val formLinks = if (exactCandidates.isEmpty()) {
            try {
                formIndex?.lookup(target.normalizedForm).orEmpty()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                return failure("Form index unavailable")
            }
        } else {
            emptyList()
        }
        val candidates = if (exactCandidates.isNotEmpty()) {
            exactCandidates
        } else {
            try {
                formLinks.flatMap { link ->
                    pack.candidatesForLemma(link.lemma, link.upos ?: link.pos)
                }.distinctBy { it.meaningId }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                // Preserve the pre-diagnostics error message for this combined
                // form-index/language-pack fallback step.
                return failure("Form index unavailable")
            }
        }
        val path = when {
            exactCandidates.isNotEmpty() -> RetrievalPath.EXACT_FORM
            formLinks.isNotEmpty() -> RetrievalPath.FORM_INDEX_FALLBACK
            else -> RetrievalPath.NONE
        }

        if (candidates.isEmpty()) {
            return outcome(
                WordAnalysis.Missing(target, MissingReason.NO_FORM),
                path,
                emptyList(),
                emptyList(),
                TraceStatus.NO_FORM,
            )
        }

        val translated = candidates.filter { !it.translation.isNullOrBlank() }
            .distinctBy { it.meaningId }
        val rankingInputIds = translated.map { it.meaningId }
        if (translated.isEmpty()) {
            return outcome(
                WordAnalysis.Missing(
                    target,
                    MissingReason.NO_TRANSLATION,
                    detail = "No target-language meaning",
                ),
                path,
                candidates,
                emptyList(),
                TraceStatus.NO_TRANSLATION,
            )
        }
        if (translated.size == 1) {
            return outcome(
                WordAnalysis.Resolved(target, translated.single(), listOf("single translation candidate")),
                path,
                candidates,
                rankingInputIds,
                TraceStatus.COMPLETE,
            )
        }

        val ranking = ranker.rank(target, translated)
        val chosen = ranking.chosen
        if (chosen != null) {
            return outcome(
                WordAnalysis.Resolved(
                    target,
                    chosen,
                    ranking.evidence,
                    ranking.alternatives.filter { it.meaningId != chosen.meaningId },
                ),
                path,
                candidates,
                rankingInputIds,
                TraceStatus.COMPLETE,
            )
        }
        val alternatives = ranking.alternatives.distinctBy { it.meaningId }
        if (alternatives.size < 2) {
            return outcome(
                WordAnalysis.Missing(target, MissingReason.NO_CANDIDATE),
                path,
                candidates,
                rankingInputIds,
                TraceStatus.NO_CANDIDATE,
            )
        }
        return outcome(
            WordAnalysis.Ambiguous(target, alternatives, ranking.evidence.lastOrNull()),
            path,
            candidates,
            rankingInputIds,
            TraceStatus.COMPLETE,
        )
    }
}
