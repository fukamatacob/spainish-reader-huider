package net.awkay.spanishreader.integration

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.awkay.spanishreader.integration.core.language.contract.LexicalDisposition
import net.awkay.spanishreader.integration.core.language.contract.LexicalIssue
import net.awkay.spanishreader.integration.core.language.contract.LexicalIssueCode
import net.awkay.spanishreader.integration.core.language.contract.LexicalLookupRequest
import net.awkay.spanishreader.integration.core.language.contract.ReadOnlyLexicalLookup

/**
 * The single Reader-facing lexical lookup path.
 *
 * Every call goes through [ReadOnlyLexicalLookup], so request identity, claim
 * validity and result shape are validated before anything can reach the UI,
 * the cache or a lookup event.
 *
 * Only the analysis itself runs on [Dispatchers.IO]. Cache reads, the
 * current-session check that guards the cache write, and the write itself stay on
 * the caller's thread (the Reader main thread), so a late result of a superseded
 * focus can never populate the cache.
 */
class LexicalLookupFlow(
    val binding: LexicalLookupBinding,
    private val cache: LexicalLookupCache = LexicalLookupCache(),
    private val mapper: LexicalPresentationMapper = LexicalPresentationMapper(),
) {
    sealed interface Outcome {
        data class Presented(
            val presentation: LexicalPresentationMapper.LexicalPresentation.Representable,
            val fromCache: Boolean,
        ) : Outcome

        /** The result arrived after the focus session had already changed. */
        data object Stale : Outcome

        data class Missing(val issue: LexicalIssue) : Outcome

        data class Failure(val message: String) : Outcome
    }

    suspend fun lookup(request: LexicalLookupRequest, isStillCurrent: () -> Boolean): Outcome {
        val cached = cache.get(binding.identity, request)
        if (cached != null) {
            return if (isStillCurrent()) Outcome.Presented(cached, fromCache = true) else Outcome.Stale
        }

        val projection = when (
            val result = withContext(Dispatchers.IO) { binding.lookup.lookup(request) }
        ) {
            is ReadOnlyLexicalLookup.Rejected -> return failure(result.issue)
            is ReadOnlyLexicalLookup.Projection -> result
        }
        when (val disposition = projection.disposition) {
            is LexicalDisposition.Abstain -> return failure(disposition.issue)
            is LexicalDisposition.Error -> return failure(disposition.issue)
            LexicalDisposition.Selected, is LexicalDisposition.Ambiguous -> Unit
        }
        val presentation = when (val mapped = mapper.map(projection)) {
            is LexicalPresentationMapper.LexicalPresentation.Representable -> mapped
            is LexicalPresentationMapper.LexicalPresentation.Unrepresentable ->
                return Outcome.Failure(mapped.reason)
        }
        // Checked on the calling (main) thread right before the cache write.
        if (!isStillCurrent()) return Outcome.Stale
        cache.put(binding.identity, request, presentation)
        return Outcome.Presented(presentation, fromCache = false)
    }

    /** Number of cached representable projections; used by bounded-cache checks. */
    fun cacheSize(): Int = cache.size()

    private fun failure(issue: LexicalIssue): Outcome = when (issue.code) {
        LexicalIssueCode.NO_FORM,
        LexicalIssueCode.NO_TRANSLATION,
        LexicalIssueCode.NO_CANDIDATE,
        LexicalIssueCode.NO_MATCH,
        LexicalIssueCode.NO_DIRECT_EQUIVALENT,
        -> Outcome.Missing(issue)
        LexicalIssueCode.RESOURCE_UNAVAILABLE ->
            Outcome.Failure(issue.detail?.takeIf { it.isNotBlank() } ?: UNAVAILABLE_MESSAGE)
        else -> Outcome.Failure(issue.detail?.takeIf { it.isNotBlank() } ?: FAILURE_MESSAGE)
    }

    companion object {
        const val UNAVAILABLE_MESSAGE = "English language pack unavailable"
        const val FAILURE_MESSAGE = "Local lexical analysis failed"
    }
}
