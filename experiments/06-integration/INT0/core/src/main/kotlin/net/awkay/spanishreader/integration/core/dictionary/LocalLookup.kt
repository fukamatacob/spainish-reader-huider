package net.awkay.spanishreader.integration.core.dictionary

import net.awkay.spanishreader.integration.core.model.CanonicalHash

const val INT0_DICTIONARY_VERSION = "int0-dict-v1"

data class LocalDictionaryCandidate(
    val candidateKey: String,
    val lexemeUid: String,
    val senseUid: String,
    val formUid: String,
    val lemma: String,
    val normalizedLemma: String,
    val pos: String,
    val upos: String,
    val gloss: String,
    val dictionaryVersion: String,
    val rank: Int,
)

data class LocalLookupResult(
    val query: String,
    val normalizedQuery: String,
    val dictionaryVersion: String,
    val candidates: List<LocalDictionaryCandidate>,
    val fromCache: Boolean = false,
    /** True when a contextual main was selected even if alternatives exist. */
    val resolvedPrimary: Boolean = false,
) {
    val isMissing: Boolean get() = candidates.isEmpty()
    val isAmbiguous: Boolean get() = !isMissing && !resolvedPrimary && candidates.size > 1
    val resolvedCandidate: LocalDictionaryCandidate?
        get() = if (resolvedPrimary || candidates.size == 1) candidates.firstOrNull() else null
}

object LexicalIdentity {
    fun unitId(candidate: LocalDictionaryCandidate): String =
        "lu-" + forCandidate(candidate).take(32)

    fun forCandidate(candidate: LocalDictionaryCandidate): String = CanonicalHash.hash(
        "int0-lexical-v1",
        listOf(
            candidate.dictionaryVersion,
            candidate.lexemeUid,
            candidate.senseUid,
            candidate.formUid,
        ),
    )

    fun forForm(formUid: String, dictionaryVersion: String): String = CanonicalHash.hash(
        "int0-lexical-form-v1",
        listOf(dictionaryVersion, formUid),
    )
}
