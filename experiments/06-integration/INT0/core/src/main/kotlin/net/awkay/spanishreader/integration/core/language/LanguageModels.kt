package net.awkay.spanishreader.integration.core.language

import java.util.Locale

/**
 * Lookup key folding used by the imported pack. The source keeps "ñ" but often
 * stores accented vowels without the accent, so lookup must accept both.
 */
internal fun foldSpanishAccents(value: String): String = buildString(value.length) {
    for (character in value.lowercase(Locale.ROOT)) {
        append(
            when (character) {
                'á', 'à', 'ä', 'â', 'ã' -> 'a'
                'é', 'è', 'ë', 'ê' -> 'e'
                'í', 'ì', 'ï', 'î' -> 'i'
                'ó', 'ò', 'ö', 'ô', 'õ' -> 'o'
                'ú', 'ù', 'ü', 'û' -> 'u'
                'ý', 'ÿ' -> 'y'
                'ç' -> 'c'
                else -> character
            },
        )
    }
}

/**
 * A token from the Reader, with the smallest context needed for local analysis.
 * Offsets are sentence-relative UTF-16 positions in [sentence].
 */
data class WordTarget(
    val surfaceForm: String,
    val normalizedForm: String,
    val blockId: String,
    val tokenStartUtf16: Int,
    val tokenEndUtf16: Int,
    val sentence: String,
)

/**
 * One lexical meaning from a versioned source in the target language. A
 * contextual form is optional and must be source-backed; it is never generated.
 */
data class LexicalMeaning(
    val meaningId: String,
    val form: String,
    val lemma: String,
    val pos: String,
    val upos: String? = null,
    val translation: String?,
    /** Source-backed contextual form; null means do not generate one. */
    val contextualTranslation: String? = null,
    val senseLabel: String? = null,
    val grammarLabel: String? = null,
    val region: String? = null,
    val register: String? = null,
    val tags: Set<String> = emptySet(),
    val sourceId: String,
    val sourceVersion: String,
    val licenseId: String,
    /** Source sense order inside one lexeme; 0 is the source's primary sense. */
    val senseIndex: Int? = null,
    /** Real source lexeme identity, useful when homographs share lemma/POS. */
    val lexemeUid: String? = null,
    /** Real form-frequency analysis for this surface form, if available. */
    val frequencyLemma: String? = null,
    val frequencyPos: String? = null,
) {
    init {
        require(meaningId.isNotBlank()) { "meaningId is required" }
        require(lemma.isNotBlank()) { "lemma is required" }
        require(pos.isNotBlank()) { "pos is required" }
        require(sourceId.isNotBlank()) { "sourceId is required" }
        require(sourceVersion.isNotBlank()) { "sourceVersion is required" }
        require(licenseId.isNotBlank()) { "licenseId is required" }
    }
}

enum class MissingReason {
    NO_FORM,
    NO_TRANSLATION,
    NO_CANDIDATE,
    SOURCE_UNAVAILABLE,
    ANALYSIS_FAILED,
}

sealed interface WordAnalysis {
    val target: WordTarget

    data class Resolved(
        override val target: WordTarget,
        val meaning: LexicalMeaning,
        val evidence: List<String> = emptyList(),
        /** Relevant secondary senses; the first [meaning] remains the main value. */
        val alternatives: List<LexicalMeaning> = emptyList(),
    ) : WordAnalysis

    data class Ambiguous(
        override val target: WordTarget,
        val alternatives: List<LexicalMeaning>,
        val reason: String? = null,
    ) : WordAnalysis {
        init {
            require(alternatives.size >= 2) { "ambiguous analysis needs at least two candidates" }
        }
    }

    data class Missing(
        override val target: WordTarget,
        val reason: MissingReason,
        val detail: String? = null,
    ) : WordAnalysis

    data class Error(
        override val target: WordTarget,
        val message: String,
        val retryable: Boolean = false,
    ) : WordAnalysis
}

interface LanguageCore {
    val version: String
    suspend fun analyze(target: WordTarget): WordAnalysis
}

interface LanguagePack {
    val version: String

    /** All meanings whose indexed form matches the target. No network access. */
    suspend fun candidates(target: WordTarget): List<LexicalMeaning>

    /** Source-backed lemma candidates used only after an exact form miss. */
    suspend fun candidatesForLemma(lemma: String, pos: String?): List<LexicalMeaning> = emptyList()
}

data class Ranking(
    val chosen: LexicalMeaning?,
    val alternatives: List<LexicalMeaning>,
    val evidence: List<String> = emptyList(),
)

interface ContextRanker {
    suspend fun rank(target: WordTarget, candidates: List<LexicalMeaning>): Ranking
}
