package net.awkay.spanishreader.integration.core.userdb

import net.awkay.spanishreader.integration.core.dictionary.LocalDictionaryCandidate
import net.awkay.spanishreader.integration.core.learning.LearningIntensity
import net.awkay.spanishreader.integration.core.model.CanonicalHash

/** User DB schema version. v4 retains positional metadata for deleted contexts. */
const val USER_DB_VERSION = 7
const val DOCUMENT_MODEL_VERSION = "0.2"
const val DOCUMENT_BLOCKS_REVISION = 1

enum class DocumentSourceKind { PASTE, TXT }
enum class LookupResolution { RESOLVED, AMBIGUOUS }
enum class LookupResolutionSource { DIRECT, USER_SELECTED }
enum class LookupResultSource { LOCAL_DICTIONARY, LOCAL_CACHE }
enum class LookupTrigger { SINGLE_TAP, DOUBLE_TAP }
enum class SavedWordStatus { AUTO_TRACKED, PINNED, KNOWN }

data class StoredDocument(
    val id: String,
    val title: String,
    val sourceKind: DocumentSourceKind,
    val sourceName: String?,
    /**
     * Null for metadata-only Library rows. Reader loads the source in bounded chunks.
     */
    val sourceText: String?,
    val contentHash: String,
    val documentModelVersion: String,
    val blocksRevision: Int,
    val encoding: String,
    val hadBom: Boolean,
    val ambiguousEncoding: Boolean,
    val wordCount: Int,
    val createdAt: Long,
    val updatedAt: Long,
    val lastOpenedAt: Long?,
    val deletedAt: Long?,
    val archivedAt: Long? = null,
    val richMetadata: String? = null,
)

sealed interface ImportAdmission {
    data class Committed(val documentId: String) : ImportAdmission

    data class Duplicate(
        val documentId: String,
        val title: String,
        val contentHash: String,
        val documentModelVersion: String,
        val blocksRevision: Int,
        val archivedAt: Long?,
        val progressPermille: Int?,
        val lastOpenedAt: Long?,
        val deletedAt: Long? = null,
    ) : ImportAdmission
}

data class StoredBlock(
    val documentId: String,
    val blockId: String,
    val ordinal: Int,
    val chapterIndex: Int,
    val blockType: String,
    val text: String,
    val blockTextHash: String,
    val sourceStartUtf16: Int,
    val sourceEndUtf16: Int,
    val documentStartUtf16: Int,
    val documentEndUtf16: Int,
) {
    val isReadingAnchor: Boolean get() = blockType != "THEMATIC_BREAK" && text.isNotBlank()
}

data class ReadingProgressRecord(
    val documentId: String,
    val anchorBlockId: String,
    val anchorOffsetUtf16: Int,
    val contentHash: String,
    val documentModelVersion: String,
    val blocksRevision: Int,
    val readerLifetimeOrdinal: Int,
    val activitySeq: Int,
    val progressPermille: Int,
    val anchorStatus: String,
    val updatedAt: Long,
)

sealed interface ProgressRestore {
    data class Valid(val progress: ReadingProgressRecord) : ProgressRestore
    data class Rebased(val blockId: String) : ProgressRestore
    data class Fallback(val blockId: String) : ProgressRestore
    data class SafePosition(val blockId: String) : ProgressRestore
    data object None : ProgressRestore
}

data class LibraryItem(
    val document: StoredDocument,
    val progress: ReadingProgressRecord?,
)

data class LookupCandidateSnapshot(
    val candidate: LocalDictionaryCandidate,
    val lexicalUnitId: String?,
)

data class LookupAcknowledgement(
    val sessionId: String,
    val documentId: String,
    val blockId: String,
    val blockTextHash: String,
    val tokenStartUtf16: Int,
    val tokenEndUtf16: Int,
    val surfaceForm: String,
    val normalizedForm: String,
    val contextSentence: String,
    val dictionaryVersion: String,
    val displayResolution: LookupResolution,
    val candidates: List<LookupCandidateSnapshot>,
    val resultSource: LookupResultSource,
    val trigger: LookupTrigger,
    val occurredAt: Long,
) {
    fun displayPayloadHash(): String = CanonicalHash.displayPayload(
        buildList {
            add(sessionId)
            add(documentId)
            add(blockId)
            add(blockTextHash)
            add(tokenStartUtf16.toString())
            add(tokenEndUtf16.toString())
            add(surfaceForm)
            add(normalizedForm)
            add(dictionaryVersion)
            add(displayResolution.name)
            add(candidates.size.toString())
            candidates.forEach { snapshot ->
                val c = snapshot.candidate
                add(c.candidateKey)
                add(c.rank.toString())
                add(c.lexemeUid)
                add(c.senseUid)
                add(c.formUid)
                add(snapshot.lexicalUnitId)
                add(c.lemma)
                add(c.pos)
                add(c.upos)
                add(c.gloss)
                add(c.dictionaryVersion)
            }
        },
    )
}

data class HighlightOccurrence(
    val blockId: String,
    val tokenStartUtf16: Int,
    val tokenEndUtf16: Int,
    /** Confirmed unit this occurrence belongs to; null for an ambiguous display. */
    val lexicalUnitId: String? = null,
    /** Displayed amber level. Ambiguous occurrences stay HIGH (no unit attribution). */
    val intensity: LearningIntensity = LearningIntensity.HIGH,
)

/**
 * One committed occurrence the encounter policy may qualify. Only a confirmed
 * RESOLVED identity is exposed as a unit; an ambiguous display keeps a null unit and
 * can never accumulate encounters.
 */
data class ConfirmedOccurrence(
    val blockId: String,
    val tokenStartUtf16: Int,
    val tokenEndUtf16: Int,
    val lexicalUnitId: String,
    /** Epoch that was current when this occurrence was indexed. */
    val expectedEpoch: Int,
    /** The single committed event that proves the identity of this occurrence. */
    val evidenceLookupEventId: String,
)

data class LookupEventRecord(
    val id: String,
    val documentId: String,
    val documentTitle: String,
    val surfaceForm: String,
    val lemma: String?,
    val gloss: String?,
    val resolution: LookupResolution,
    val occurredAt: Long,
    val displays: List<HistoryDisplayRecord> = emptyList(),
    val selectedCandidateGloss: String? = null,
    val originalDictionaryResolution: LookupResolution? = null,
    val headingSourceSegments: List<net.awkay.spanishreader.integration.core.language.contract.LexicalSpan> = emptyList(),
)
