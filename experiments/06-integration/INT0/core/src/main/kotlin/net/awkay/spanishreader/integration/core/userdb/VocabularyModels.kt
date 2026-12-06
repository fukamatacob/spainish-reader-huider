package net.awkay.spanishreader.integration.core.userdb

import net.awkay.spanishreader.integration.core.language.contract.LexicalSpan

sealed interface LearningUnitRef {
    val id: String

    data class Dictionary(override val id: String) : LearningUnitRef
    data class Provisional(override val id: String) : LearningUnitRef
}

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
    val lemma: String?,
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
    val unit: LearningUnitRef = LearningUnitRef.Dictionary(lexicalUnitId),
) {
    val heading: String get() = lemma ?: displayForm
}

data class VocabularyContext(
    val eventId: String,
    val surfaceForm: String,
    val sentence: String,
    val documentId: String,
    val documentTitle: String,
    val occurredAt: Long,
    val sourceAvailable: Boolean = true,
    val snapshotKey: String? = null,
)

/**
 * One *distinct* saved context of a vocabulary unit (SPEC §11.2).
 *
 * Distinctness is a typed sentence identity, not text equality: the same sentence
 * occurrence reached through several events, forms or repeats is one context, while
 * identical sentence text at a different position or in another document is a
 * separate one. [eventId] and the other representative fields come from the newest
 * event of the group, so the card can still address an exact stored occurrence.
 */
data class VocabularyContextGroup(
    /**
     * The typed sentence identity of this group. Always present for a group that came
     * from [VocabularyDetail.distinctContexts]: a row without a verified key is counted
     * as unavailable and never grouped.
     */
    val identity: SentenceIdentity?,
    /** Newest event of the group: the representative, used for addressing. */
    val representative: VocabularyContext,
    /** How many committed resolved events this one distinct context carries. */
    val eventCount: Int,
)

/**
 * The typed key of one sentence occurrence.
 *
 * Built from the stored block and the event's token offsets via the existing
 * [net.awkay.spanishreader.integration.core.reader.SentenceSegmenter]. It deliberately
 * does not use the clipped `context_sentence` snapshot or the token span alone: equal
 * text can appear at several places, and one word can be looked up twice in the same
 * sentence.
 */
data class SentenceIdentity(
    val documentId: String,
    val blockId: String,
    val blockTextHash: String,
    val sentenceStartUtf16: Int,
    val sentenceEndUtf16: Int,
)

/**
 * Explicit request to open one *verified* Vocabulary context in the Reader.
 *
 * It carries the exact unit, the representative event of the card group and that
 * group's typed sentence identity. The Reader must resolve this event again and
 * compare it with its own loaded block before it may publish anything; a search by
 * text or lemma is deliberately not part of this contract.
 */
data class VocabularyContextRequest(
    val lexicalUnitId: String,
    val eventId: String,
    val identity: SentenceIdentity,
    val unit: LearningUnitRef = LearningUnitRef.Dictionary(lexicalUnitId),
    val snapshotKey: String? = null,
)

/**
 * Stored coordinates of the exact committed RESOLVED event behind a card row.
 *
 * [tokenStartUtf16]/[tokenEndUtf16] are the stored event offsets, not a reconstructed
 * token span. The caller still has to validate them against the loaded Reader block.
 */
data class CommittedVocabularyContext(
    val documentId: String,
    val blockId: String,
    val blockTextHash: String,
    val tokenStartUtf16: Int,
    val tokenEndUtf16: Int,
    val surfaceForm: String,
    val provisionalSource: ProvisionalContextSource? = null,
)

data class ProvisionalContextSource(
    val contentHash: String,
    val documentModelVersion: String,
    val blocksRevision: Int,
    val context: LexicalSpan,
    val segments: List<LexicalSpan>,
)

data class VocabularyDisplayEvidence(
    val eventId: String,
    val snapshotKey: String,
    val sourceSegments: List<LexicalSpan>,
    val context: String,
    val gloss: String,
    val admittedAt: Long,
) {
    val sourceForm: String get() = historySourceForm(sourceSegments)
}

/** Result of resolving a [VocabularyContextRequest] against committed history. */
sealed interface VocabularyContextLookup {
    data class Found(val occurrence: CommittedVocabularyContext) : VocabularyContextLookup

    /** A deleted/missing/mismatched source is refused instead of being guessed. */
    data class Unavailable(val message: String) : VocabularyContextLookup
}

data class VocabularyDetail(
    val entry: VocabularyEntry,
    val contexts: List<VocabularyContext>,
    /**
     * Total *distinct* stored contexts for this unit. It can exceed `contexts.size`
     * because the card shows at most `VOCABULARY_CONTEXT_LIMIT` most recent ones.
     */
    val totalContextCount: Int = contexts.size,
    /**
     * Distinct contexts in display order, deduplicated before the cap. This is the
     * list the card renders; [contexts] is kept for the older flat shape.
     */
    val distinctContexts: List<VocabularyContextGroup> = emptyList(),
    /**
     * Lookup *events*, not contexts, whose stored sentence could not be verified
     * against the source (missing block, stale hash, out-of-range offsets, malformed
     * bounds). The counter increments per event, so it must never be described as a
     * number of distinct contexts, and these events are never merged into the distinct
     * count by text.
     */
    val unverifiedLookupEventCount: Int = 0,
    val unavailableSnapshots: List<VocabularyContext> = emptyList(),
    val contextualEvidence: List<VocabularyDisplayEvidence> = emptyList(),
)
