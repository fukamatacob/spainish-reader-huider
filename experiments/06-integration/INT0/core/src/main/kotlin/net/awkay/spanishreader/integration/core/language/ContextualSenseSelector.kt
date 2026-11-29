package net.awkay.spanishreader.integration.core.language

import java.util.Locale

/**
 * General grammatical/sense selector for the real English pack.
 *
 * It is deliberately not a per-word answer table:
 * - it first chooses a grammatical reading (noun/adjective vs finite verb) from
 *   neighbouring token candidates and closed-class context;
 * - it then chooses a lemma group using the source frequency lemma/POS only as a
 *   prior, never as proof;
 * - it demotes regional/technical/meta senses and only chooses a source sense
 *   when the context plus a weak source priority gives a clear margin.
 *
 * Unresolved cases return null and fall back to the conservative ranker.
 */
internal class ContextualSenseSelector(
    private val pack: LanguagePack?,
) {
    private data class Neighbor(
        val word: String,
        val start: Int,
        val end: Int,
        val pos: Set<String>,
        val lemmas: Set<String>,
    )

    private data class Scored(
        val meaning: LexicalMeaning,
        val score: Int,
        val strong: Boolean,
    )

    suspend fun rank(target: WordTarget, candidates: List<LexicalMeaning>): Ranking? {
        if (candidates.isEmpty()) return null
        // A multiword expression row attached to a single surface form is not a
        // word-sense alternative (e.g. the idiom row on "vino").
        val usable = candidates.filter { !it.lemma.contains(' ') && posFamily(it.pos) != "EXPR" }
        if (usable.isEmpty()) return null
        // Function-word homographs (sino, para, como, no, ...) are handled by
        // the explicit function rules; do not let a rare noun reading hijack them.
        if (usable.any { posFamily(it.pos) in FUNCTION_POS }) return null
        val nominal = usable.filter { posFamily(it.pos) in NOMINAL_POS }
        val verbs = usable.filter { posFamily(it.pos) == "VERB" }
        if (nominal.isEmpty()) return null

        val previous = neighborBefore(target)
        val next = neighborAfter(target)
        val determiner = determinerBefore(target)
        val possessive = determiner == "POSSESSIVE"
        val indefinite = determiner == "INDEFINITE"
        val nextAgentive = next?.lemmas?.any { it in HUMAN_ACTION_LEMMAS } == true
        val subjectRole = determiner != null && next?.pos?.contains("VERB") == true

        val kind = when {
            verbs.isEmpty() -> "NOMINAL"
            determiner != null -> "NOMINAL"
            previous?.pos?.any { it == "VERB" || it == "AUX" } == true -> "NOMINAL"
            next?.pos?.contains("ADJ") == true -> "NOMINAL"
            previous?.pos?.contains("ADV") == true && next != null -> "VERB"
            previous?.pos?.any { it in SUBJECT_POS } == true &&
                (next == null || next.pos.any { it == "ADV" || it == "ADP" || it == "PROPN" }) -> "VERB"
            next?.pos?.contains("PROPN") == true -> "VERB"
            else -> null
        } ?: return null

        val personSubject = subjectRole && nextAgentive &&
            nominal.map { it.lemma.lowercase(Locale.ROOT) }.distinct().size > 1
        val selected = if (kind == "VERB") {
            selectVerbGroup(verbs) ?: return null
        } else {
            selectNominalGroup(
                nominal = nominal,
                determiner = determiner,
                previous = previous,
                possessive = possessive,
                subjectRole = subjectRole,
                nextAgentive = nextAgentive,
            ) ?: return null
        }

        val chosen = if (kind == "VERB") {
            chosenVerb(selected)
        } else {
            chosenNominal(
                group = selected,
                target = target,
                sentence = target.sentence,
                determiner = determiner,
                possessive = possessive,
                indefinite = indefinite,
                subjectRole = subjectRole,
                nextAgentive = nextAgentive,
                personSubject = personSubject,
                previous = previous,
                next = next,
            )
        } ?: return null

        val alternatives = buildAlternatives(
            chosen = chosen,
            selectedGroup = selected,
            all = usable,
            kind = kind,
        )
        return Ranking(
            chosen = chosen,
            alternatives = alternatives,
            evidence = listOf(
                "contextual $kind selection",
                "chosen ${chosen.lemma}/${chosen.pos}",
                "alternatives ${alternatives.size}",
            ),
        )
    }

    private fun selectVerbGroup(verbs: List<LexicalMeaning>): List<LexicalMeaning>? {
        val groups = verbs.groupBy { it.lemma.lowercase(Locale.ROOT) }
        // Do not let the number of senses decide between different verb lemmas.
        if (groups.size != 1) return null
        return groups.values.single()
    }

    private fun chosenVerb(group: List<LexicalMeaning>): LexicalMeaning? {
        val unique = deduplicate(group)
        if (unique.isEmpty()) return null
        // Grammar already selected the verb reading; source sense order is only
        // the tie-breaker inside that one lemma. Prefer the canonical general
        // sense (lowest source index), not the largest sense collection.
        return unique.minWithOrNull(
            compareBy<LexicalMeaning> { it.senseIndex ?: Int.MAX_VALUE }
                .thenBy { normalizeGloss(it.translation) },
        )
    }

    private fun selectNominalGroup(
        nominal: List<LexicalMeaning>,
        determiner: String?,
        previous: Neighbor?,
        possessive: Boolean,
        subjectRole: Boolean,
        nextAgentive: Boolean,
    ): List<LexicalMeaning>? {
        val nouns = nominal.filter { posFamily(it.pos) == "NOUN" }
        val adjectives = nominal.filter { posFamily(it.pos) == "ADJ" }
        val pool = when {
            adjectives.isNotEmpty() && determiner == null &&
                previous?.word?.lowercase(Locale.ROOT) in ADJECTIVE_INTENSIFIERS -> adjectives
            adjectives.isNotEmpty() && nouns.isEmpty() -> adjectives
            nouns.isNotEmpty() -> nouns
            else -> nominal
        }
        val groups = pool.groupBy { it.lemma.lowercase(Locale.ROOT) }
        if (groups.size == 1) return groups.values.single()

        val personGroup = groups.values.firstOrNull { group ->
            group.any { isPersonGloss(it.translation) }
        }
        if (subjectRole && nextAgentive && personGroup != null) {
            return personGroup
        }

        val frequencyLemma = nominal.mapNotNull { it.frequencyLemma?.trim()?.takeIf(String::isNotEmpty) }
            .distinct()
            .singleOrNull()
        if (frequencyLemma != null) {
            groups[frequencyLemma.lowercase(Locale.ROOT)]?.let { return it }
        }

        // Multiple noun lemmas without a dominant analysis are not safe to merge.
        return if (possessive) groups.values.firstOrNull { group ->
            group.any { isRelationGloss(it.translation) }
        } else {
            null
        }
    }

    private suspend fun chosenNominal(
        group: List<LexicalMeaning>,
        target: WordTarget,
        sentence: String,
        determiner: String?,
        possessive: Boolean,
        indefinite: Boolean,
        subjectRole: Boolean,
        nextAgentive: Boolean,
        personSubject: Boolean,
        previous: Neighbor?,
        next: Neighbor?,
    ): LexicalMeaning? {
        val unique = deduplicate(group)
        if (unique.isEmpty()) return null
        if (unique.size == 1) return unique.single()

        // A regional sense that is neither technical nor relational is not a
        // safe main reading without an explicit region cue.
        if (unique.any { it.region.isNullOrBlank().not() && !isTechnicalGloss(it) && !isRelationGloss(it.translation) } &&
            !hasRegionCue(sentence, unique)
        ) {
            return null
        }
        // Broad regional coverage (e.g. foco light bulb, plata money) must not
        // be replaced by a confident Spain/general first sense.
        if (unique.any { isBroadRegion(it.region) } && !hasRegionCue(sentence, unique)) {
            return null
        }
        // A compound dependent that no source sense covers is not enough to
        // force a place/other sense (e.g. parque de artillería).
        if (next?.word == "de") {
            val following = neighborAfterRange(sentence, next.start, next.end)
            if (following != null && unique.none { meaningMentions(it, following.word) } &&
                unique.any { !it.region.isNullOrBlank() || isTechnicalGloss(it) }
            ) {
                return null
            }
        }

        val relationContrast = unique.any { isRelationGloss(it.translation) } &&
            unique.any { !isRelationGloss(it.translation) }
        val scored = unique.map { meaning ->
            var score = 0
            var strong = false
            if (meaning.senseIndex == 0) score += 2 // weak source priority
            if (isSimpleGloss(meaning.translation)) score += 1 else score -= 1
            if (possessive && isRelationGloss(meaning.translation)) {
                score += 5
                strong = true
            }
            if (relationContrast && indefinite && !isRelationGloss(meaning.translation)) {
                score += 1
                strong = true
            }
            if (relationContrast && determiner == "DEFINITE" && !isRelationGloss(meaning.translation)) {
                score += 1
                strong = true
            }
            if (personSubject && isPersonGloss(meaning.translation)) {
                score += 4
                strong = true
            }
            if (isUncountable(meaning) && determiner != "INDEFINITE") {
                score += 1
                strong = true
            }
            if ((next == null || next.pos.contains("ADP")) &&
                previous?.pos?.any { it == "VERB" || it == "NOUN" || it == "ADJ" } == true &&
                isAdverbLike(meaning.translation)
            ) {
                score += 1
                strong = true
            }
            if (!meaning.region.isNullOrBlank() && !isTechnicalGloss(meaning) && !isRelationGloss(meaning.translation)) {
                score -= 2
            }
            if (isTechnicalGloss(meaning)) score -= 3
            Scored(meaning, score, strong)
        }.sortedWith(
            compareByDescending<Scored> { it.score }
                .thenBy { it.meaning.senseIndex ?: Int.MAX_VALUE }
                .thenBy { normalizeGloss(it.meaning.translation) },
        )

        val top = scored.first()
        val second = scored.getOrNull(1)
        val margin = top.score - (second?.score ?: Int.MIN_VALUE)
        val requiredMargin = if (top.strong) 1 else 3
        if (top.score < 2 || margin < requiredMargin) return null
        return top.meaning
    }

    private fun buildAlternatives(
        chosen: LexicalMeaning,
        selectedGroup: List<LexicalMeaning>,
        all: List<LexicalMeaning>,
        kind: String,
    ): List<LexicalMeaning> {
        val ordered = linkedMapOf<String, LexicalMeaning>()
        // For a noun/verb homograph the other grammatical reading is relevant
        // (vino: wine next to venir), so it is listed before the secondary
        // verb senses. Same-POS different-lemma groups are not merged (música
        // must not bring músico into an ordinary music card).
        if (kind == "VERB") {
            for (meaning in deduplicate(all)) {
                if (posFamily(meaning.pos) in NOMINAL_POS && meaning.meaningId != chosen.meaningId) {
                    ordered.putIfAbsent(normalizeGloss(meaning.translation), meaning)
                }
            }
        }
        for (meaning in deduplicate(selectedGroup)) {
            if (meaning.meaningId == chosen.meaningId) continue
            ordered.putIfAbsent(normalizeGloss(meaning.translation), meaning)
        }
        if (kind == "VERB" || (kind == "NOMINAL" && all.any { posFamily(it.pos) == "VERB" })) {
            for (meaning in deduplicate(all)) {
                if (posFamily(meaning.pos) == "VERB" && meaning.meaningId != chosen.meaningId) {
                    ordered.putIfAbsent(normalizeGloss(meaning.translation), meaning)
                }
            }
        }
        return ordered.values.take(6)
    }

    private fun deduplicate(items: List<LexicalMeaning>): List<LexicalMeaning> =
        items.sortedBy { it.senseIndex ?: Int.MAX_VALUE }
            .distinctBy { normalizeGloss(it.translation) }

    private suspend fun neighborBefore(target: WordTarget): Neighbor? {
        val words = words(target.sentence)
        val match = words.lastOrNull { it.range.last < target.tokenStartUtf16 } ?: return null
        return neighbor(target.sentence, match)
    }

    private suspend fun neighborAfter(target: WordTarget): Neighbor? {
        val words = words(target.sentence)
        val match = words.firstOrNull { it.range.first >= target.tokenEndUtf16 } ?: return null
        return neighbor(target.sentence, match)
    }

    private suspend fun neighborAfterRange(sentence: String, start: Int, end: Int): Neighbor? {
        val match = words(sentence).firstOrNull { it.range.first >= end } ?: return null
        return neighbor(sentence, match)
    }

    private suspend fun neighbor(sentence: String, match: MatchResult): Neighbor {
        val word = match.value
        val starts = match.range.first
        val ends = match.range.last + 1
        val meanings = pack?.candidates(
            WordTarget(
                surfaceForm = word,
                normalizedForm = word.lowercase(Locale.ROOT),
                blockId = "context",
                tokenStartUtf16 = starts,
                tokenEndUtf16 = ends,
                sentence = sentence,
            ),
        ).orEmpty()
        val frequencyLemma = meanings.mapNotNull { it.frequencyLemma?.trim()?.takeIf(String::isNotEmpty) }
            .distinct()
            .singleOrNull()
        val frequencyPos = meanings.mapNotNull { it.frequencyPos?.trim()?.takeIf(String::isNotEmpty) }
            .distinct()
            .singleOrNull()
            ?.let(::posFamily)
        val dominant = if (frequencyLemma != null) {
            meanings.filter {
                it.lemma.equals(frequencyLemma, ignoreCase = true) &&
                    (frequencyPos == null || posFamily(it.pos) == frequencyPos)
            }.ifEmpty { meanings.filter { it.lemma.equals(frequencyLemma, ignoreCase = true) } }
                .ifEmpty { meanings }
        } else {
            meanings
        }
        val pos = dominant.map { posFamily(it.pos) }.toSet().ifEmpty { fallbackPos(word) }
        val lemmas = dominant.map { it.lemma.lowercase(Locale.ROOT) }.toSet()
        return Neighbor(word, starts, ends, pos, lemmas)
    }

    private fun words(sentence: String): List<MatchResult> =
        Regex("[\\p{L}\\p{M}]+").findAll(sentence).toList()

    private fun determinerBefore(target: WordTarget): String? {
        val before = target.sentence.substring(0, target.tokenStartUtf16.coerceIn(0, target.sentence.length))
        val word = Regex("[\\p{L}\\p{M}]+").findAll(before).lastOrNull()?.value?.lowercase(Locale.ROOT) ?: return null
        return when (word) {
            in POSSESSIVE_DETERMINERS -> "POSSESSIVE"
            in INDEFINITE_DETERMINERS -> "INDEFINITE"
            in DEFINITE_DETERMINERS -> "DEFINITE"
            else -> null
        }
    }

    private fun hasRegionCue(sentence: String, items: List<LexicalMeaning>): Boolean {
        val lower = sentence.lowercase(Locale.ROOT)
        return items.any { meaning ->
            meaning.region.orEmpty().split(',', ';')
                .map { it.trim().lowercase(Locale.ROOT) }
                .filter { it.length >= 4 && it !in BROAD_REGION_TOKENS }
                .any { lower.contains(it) }
        }
    }

    private fun meaningMentions(meaning: LexicalMeaning, word: String): Boolean {
        val normalized = foldSpanishAccents(word).lowercase(Locale.ROOT)
        if (normalized.length < 3) return false
        val haystack = (
            meaning.translation.orEmpty() + " " +
                meaning.tags.joinToString(" ") + " " +
                meaning.region.orEmpty()
            ).lowercase(Locale.ROOT)
        return haystack.contains(normalized)
    }

    private fun isBroadRegion(region: String?): Boolean {
        if (region.isNullOrBlank()) return false
        val parts = region.split(',', ';').map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }
        if (parts.size > 1) return true
        return parts.any { it in BROAD_REGION_TOKENS }
    }

    private fun isUncountable(meaning: LexicalMeaning): Boolean =
        meaning.tags.any { it.equals("uncountable", ignoreCase = true) }

    private fun isSimpleGloss(translation: String?): Boolean =
        normalizeGloss(translation).split(' ').count { it.isNotEmpty() } <= 1

    private fun isAdverbLike(translation: String?): Boolean {
        val gloss = normalizeGloss(translation)
        return gloss in ADVERB_GLOSSES || gloss.endsWith("ly")
    }

    private fun isPersonGloss(translation: String?): Boolean {
        val words = normalizeGloss(translation).split(' ').toSet()
        return words.any { it in PERSON_WORDS }
    }

    private fun isRelationGloss(translation: String?): Boolean {
        val words = normalizeGloss(translation).split(' ').toSet()
        return words.any { it in RELATION_WORDS }
    }

    private fun isTechnicalGloss(meaning: LexicalMeaning): Boolean {
        val words = (
            normalizeGloss(meaning.translation) + " " +
                meaning.tags.joinToString(" ") { it.lowercase(Locale.ROOT) }
            ).split(' ').toSet()
        return words.any { it in TECHNICAL_WORDS }
    }

    private fun normalizeGloss(value: String?): String =
        foldSpanishAccents(value.orEmpty())
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
            .lowercase(Locale.ROOT)

    private fun posFamily(value: String?): String = when (value?.trim()?.lowercase(Locale.ROOT)) {
        "n", "noun" -> "NOUN"
        "propn", "prop", "proper noun" -> "PROPN"
        "v", "verb", "aux", "auxiliary", "verbo" -> "VERB"
        "adj", "adjective" -> "ADJ"
        "adv", "adverb" -> "ADV"
        "pron", "pronoun", "personalpronoun", "indefinitepronoun",
        "interrogativepronoun", "possessivepronoun", "relativepronoun" -> "PRON"
        "det", "determiner", "article" -> "DET"
        "prep", "preposition", "adp" -> "ADP"
        "conj", "conjunction", "cconj", "sconj" -> "CONJ"
        "part", "particle" -> "PART"
        "intj", "interjection" -> "INTJ"
        "x", "other", "expression", "phrase", "proverb" -> "EXPR"
        else -> value.orEmpty().trim().uppercase(Locale.ROOT)
    }

    private fun fallbackPos(word: String): Set<String> {
        val lower = word.lowercase(Locale.ROOT)
        return when {
            lower in DETERMINERS -> setOf("DET")
            lower in PREPOSITIONS -> setOf("ADP")
            lower in CONJUNCTIONS -> setOf("CONJ")
            lower in ADVERBS -> setOf("ADV")
            lower.endsWith("aron") || lower.endsWith("ieron") || lower.endsWith("aba") ||
                lower.endsWith("ía") || lower.endsWith("ó") || lower.endsWith("é") ||
                lower.endsWith("mos") || lower.endsWith("ndo") || lower.endsWith("ado") ||
                lower.endsWith("ido") -> setOf("VERB")
            lower.endsWith("mente") -> setOf("ADV")
            word.firstOrNull()?.isUpperCase() == true -> setOf("PROPN")
            else -> emptySet()
        }
    }

    private companion object {
        val NOMINAL_POS = setOf("NOUN", "ADJ")
        val FUNCTION_POS = setOf("ADP", "CONJ", "PRON", "DET", "PART", "INTJ")
        val ADJECTIVE_INTENSIFIERS = setOf(
            "muy", "tan", "más", "mas", "menos", "bastante", "demasiado",
            "poco", "todo", "nada", "qué", "que",
        )
        val SUBJECT_POS = setOf("PROPN", "PRON", "NOUN")
        val DETERMINERS = setOf(
            "el", "la", "los", "las", "lo", "un", "una", "unos", "unas",
            "mi", "mis", "tu", "tus", "su", "sus", "este", "esta", "estos",
            "estas", "ese", "esa", "esos", "esas", "aquel", "aquella",
        )
        val PREPOSITIONS = setOf(
            "a", "al", "ante", "bajo", "con", "contra", "de", "del", "desde",
            "en", "entre", "hacia", "hasta", "para", "por", "según", "sin",
            "sobre", "tras", "durante", "mediante",
        )
        val CONJUNCTIONS = setOf(
            "y", "e", "o", "u", "pero", "sino", "que", "como", "porque",
            "aunque", "mientras", "si", "ni",
        )
        val ADVERBS = setOf(
            "ayer", "hoy", "mañana", "después", "despues", "antes", "tarde",
            "temprano", "siempre", "nunca", "ya", "todavía", "todavia",
            "también", "tambien", "tampoco", "muy", "más", "mas", "menos",
            "aquí", "aqui", "allí", "alli", "bien", "mal", "así", "asi",
        )
        val DEFINITE_DETERMINERS = setOf("el", "la", "los", "las", "lo")
        val INDEFINITE_DETERMINERS = setOf("un", "una", "unos", "unas")
        val POSSESSIVE_DETERMINERS = setOf(
            "mi", "mis", "tu", "tus", "su", "sus", "nuestro", "nuestra",
            "nuestros", "nuestras", "vuestro", "vuestra", "vuestros", "vuestras",
        )
        val BROAD_REGION_TOKENS = setOf(
            "latin-america", "latin america", "south-america", "south america",
            "central-america", "central america", "caribbean", "america",
        )
        val HUMAN_ACTION_LEMMAS = setOf(
            "escribir", "hablar", "leer", "decir", "trabajar", "cantar", "bailar",
            "llegar", "venir", "comer", "beber", "correr", "caminar", "pensar",
            "querer", "poder", "hacer", "mirar", "escuchar", "comprar", "vender",
            "abrir", "cerrar", "dormir", "vivir", "morir", "nacer", "jugar",
            "estudiar", "enseñar", "aprender", "conducir", "viajar", "volver",
            "salir", "entrar", "subir", "bajar", "empezar", "terminar",
            "continuar", "seguir", "encontrar", "buscar", "perder", "ganar",
            "pagar", "llamar", "responder", "preguntar", "contestar",
        )
        val PERSON_WORDS = setOf(
            "woman", "women", "man", "men", "wife", "husband", "musician",
            "child", "boy", "girl", "friend", "mother", "father", "son",
            "daughter", "brother", "sister", "person", "writer", "teacher",
            "student", "doctor", "driver", "worker", "singer", "actor",
            "artist", "author", "poet", "king", "queen", "president",
            "director", "employee", "boss", "neighbor", "relative", "parent",
            "cousin", "uncle", "aunt", "grandmother", "grandfather",
        )
        val RELATION_WORDS = setOf(
            "family", "relative", "relation", "wife", "husband", "mother",
            "father", "son", "daughter", "brother", "sister", "spouse",
            "partner", "parent", "child", "cousin", "uncle", "aunt",
            "grandmother", "grandfather",
        )
        val ADVERB_GLOSSES = setOf(
            "together", "apart", "alone", "again", "later", "early", "well",
            "badly", "quickly", "slowly", "immediately", "suddenly", "often",
            "always", "never", "sometimes", "already", "still", "yet",
        )
        val TECHNICAL_WORDS = setOf(
            "chemistry", "computing", "anatomy", "botany", "law", "linguistics",
            "sports", "military", "obsolete", "archaic", "heraldry", "nautical",
            "medicine", "religion", "biology", "geology", "physics",
            "mathematics", "grammar", "typography", "printing", "zoology",
            "astronomy", "politics", "economy", "finance", "ammo", "ammunition",
            "artillery", "weapon", "weapons",
        )
    }
}
