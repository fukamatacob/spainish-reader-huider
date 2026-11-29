package net.awkay.spanishreader.integration.core.language

/** Read-only trace of the existing production retrieval/ranking pipeline. */
enum class RetrievalPath {
    EXPRESSION,
    EXACT_FORM,
    FORM_INDEX_FALLBACK,
    NONE,
}

enum class TraceStatus {
    COMPLETE,
    NO_FORM,
    NO_TRANSLATION,
    NO_CANDIDATE,
    ERROR,
}

enum class CandidateStage {
    EXPRESSION,
    EXACT_FORM,
    FORM_INDEX_FALLBACK,
}

/**
 * A pre-ranking candidate observed from the production pipeline. This is not a
 * second search: the core records the meanings it already retrieved.
 */
data class DiagnosticCandidate(
    val meaningId: String,
    val form: String,
    val lemma: String,
    val pos: String,
    val upos: String?,
    val gloss: String?,
    val sourceId: String,
    val sourceVersion: String,
    val licenseId: String,
    val lexemeUid: String?,
    val senseIndex: Int?,
    val stage: CandidateStage,
)

/**
 * result is exactly the WordAnalysis returned by analyze() for the same target
 * and core state. retrievedCandidates is the pre-ranking set, including entries
 * filtered out because they have no target-language gloss. rankingInputIds is
 * the filtered set actually passed to the ranker.
 */
data class DiagnosticAnalysis(
    val result: WordAnalysis,
    val retrievalPath: RetrievalPath,
    val retrievedCandidates: List<DiagnosticCandidate>,
    val rankingInputIds: List<String>,
    val selectedMeaningId: String?,
    val traceStatus: TraceStatus,
)

interface LanguageCoreDiagnostics {
    suspend fun analyzeWithTrace(target: WordTarget): DiagnosticAnalysis
}
