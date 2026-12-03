package net.awkay.spanishreader.integration.core.userdb

/**
 * Read-only Vocabulary read models over the existing User DB v1 tables.
 *
 * The row identity is the existing `lexical_unit_id`; nothing here merges units
 * by lemma, POS, form or gloss. Composition comes from `saved_words`, so a
 * lexical unit that only exists as an unchosen ambiguous candidate is not part of
 * the collection.
 */
data class VocabularyEntry(
    val lexicalUnitId: String,
    val lemma: String,
    val gloss: String?,
    val displayForm: String,
    val pos: String?,
    val upos: String?,
    val status: SavedWordStatus,
    /** Committed, resolved lookup events attributed to this exact unit. */
    val encounterCount: Int,
    val lastEncounterAt: Long?,
    /** Surface forms actually encountered for this unit, most frequent first. */
    val forms: List<String>,
)

data class VocabularyContext(
    val eventId: String,
    val surfaceForm: String,
    val sentence: String,
    val documentId: String,
    val documentTitle: String,
    val occurredAt: Long,
)

data class VocabularyDetail(
    val entry: VocabularyEntry,
    val contexts: List<VocabularyContext>,
    /**
     * Total stored contexts for this unit. It can exceed `contexts.size` because the
     * card shows at most `VOCABULARY_CONTEXT_LIMIT` most recent ones.
     */
    val totalContextCount: Int = contexts.size,
)
