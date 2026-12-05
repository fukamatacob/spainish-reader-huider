package net.awkay.spanishreader.integration

import net.awkay.spanishreader.integration.core.language.contract.DetectedLexicalUnit
import net.awkay.spanishreader.integration.core.language.contract.LexicalDisposition
import net.awkay.spanishreader.integration.core.language.contract.LexicalPart
import net.awkay.spanishreader.integration.core.language.contract.ReadOnlyLexicalLookup
import net.awkay.spanishreader.integration.core.language.contract.TargetSpanEvidence

/**
 * The experimental Word Card block.
 *
 * <p>It is deliberately separate from [LookupUi]: the legacy card, its
 * presentation mapper, its confirmation flow and every User DB write stay
 * exactly as they are. This block is read-only and never becomes vocabulary,
 * history, pin/known or an encounter.
 */
sealed interface AnchoredUi {
    data object Idle : AnchoredUi

    /** The explicit request is queued or running. */
    data class Loading(
        val requestId: String,
        val displayVersion: Int,
    ) : AnchoredUi

    /** Display version carried by every published state, for staleness checks. */
    val version: Int?
        get() = when (this) {
            is Loading -> displayVersion
            is Success -> displayVersion
            is Abstain -> displayVersion
            is Unavailable -> displayVersion
            is Error -> displayVersion
            Idle -> null
        }

    /** Identity carried by every published state. */
    val identity: String?
        get() = when (this) {
            is Loading -> requestId
            is Success -> requestId
            is Abstain -> requestId
            is Unavailable -> requestId
            is Error -> requestId
            Idle -> null
        }

    data class Success(
        /** The exact source form the engine detected, never a canonical rewrite. */
        val detectedForm: String,
        /** Whether U-LONGEST selected a multiword source unit. */
        val multiword: Boolean,
        /** The contextual English translation. */
        val translation: String,
        val engineImplementation: String,
        val engineGeneration: String?,
        val targetEvidence: TargetSpanEvidence?,
        /** True when the anchored span differs from the accepted baseline span. */
        val extended: Boolean,
        val baselineStatus: String,
        val selectionStatus: String,
        val requestId: String,
        val displayVersion: Int,
    ) : AnchoredUi

    data class Abstain(
        val reason: String?,
        val requestId: String,
        val displayVersion: Int,
    ) : AnchoredUi

    /** Resources are missing or the runtime could not run this request. */
    data class Unavailable(
        val message: String,
        val requestId: String,
        val displayVersion: Int,
    ) : AnchoredUi

    data class Error(
        val message: String,
        val code: net.awkay.spanishreader.integration.core.language.contract.LexicalIssueCode?,
        val requestId: String,
        val displayVersion: Int,
    ) : AnchoredUi
}

/**
 * Minimal read-only presentation of one validated experimental result.
 *
 * <p>The accepted [LexicalPresentationMapper] is intentionally not used: it is
 * built on legacy dictionary identities (sense ids, lexeme ids, meaning ids)
 * that this engine does not have. This mapper only presents what the validated
 * projection actually carries and never invents a dictionary reference.
 */
object AnchoredPresentationMapper {

    sealed interface Presentation {
        data class Representable(
            val detectedForm: String,
            val multiword: Boolean,
            val translation: String,
            val engineLabel: String,
            val targetSurface: String?,
            val spanExtended: Boolean,
            val selectionStatus: String,
            /** Block-local span of the validated continuous source unit. */
            val sourceStartUtf16: Int? = null,
            val sourceEndUtf16: Int? = null,
        ) : Presentation

        data class Unrepresentable(val reason: String) : Presentation

        data class Abstained(val reason: String?) : Presentation

        data class Unavailable(val message: String) : Presentation

        data class Failed(val message: String) : Presentation
    }

    /**
     * Map one validated projection, with the request-local observation supplied
     * separately.
     *
     * <p>The projection is the value the accepted gate approved; the observation
     * only adds diagnostics for that same request and never influences which
     * translation is shown.
     */
    fun map(
        projection: ReadOnlyLexicalLookup.Projection,
        observation: AnchoredRuntime.Observation.Ready? = null,
    ): Presentation {
        val result = projection
        when (val disposition = result.disposition) {
            is LexicalDisposition.Error -> return Presentation.Failed(
                disposition.issue.detail ?: disposition.issue.code.name)
            is LexicalDisposition.Abstain -> return Presentation.Abstained(disposition.issue.detail)
            LexicalDisposition.Selected, is LexicalDisposition.Ambiguous -> Unit
        }
        val translation = (result.contextualTranslations as? LexicalPart.Available)?.value?.primary
            ?: return Presentation.Unrepresentable("No contextual translation")
        if (translation.text.isBlank()) return Presentation.Unrepresentable("Empty contextual translation")
        if (translation.dictionarySenseRef != null) {
            // The experimental engine must never claim a dictionary identity.
            return Presentation.Unrepresentable("Anchored result carries a dictionary identity")
        }
        val unit = (result.detectedUnit as? LexicalPart.Available)?.value
            ?: return Presentation.Unrepresentable("No detected source unit")
        val target = (translation.targetEvidence as? LexicalPart.Available)?.value
        val engineLabel = buildString {
            append("Anchored experimental v")
            append(AnchoredLanguageCoreAdapter.VERSION)
            result.engine?.resourceGeneration?.let { append(" · ").append(it) }
        }
        val outcome = observation?.outcome
        val multiword = unit.kind == net.awkay.spanishreader.integration.core.language.contract
            .DetectedUnitKind.MULTIWORD
        // The adapter already proved these are exact block-local slices of the
        // displayed text; the highlight uses them as they are.
        val sourceSpan = unit.sourceSegments.singleOrNull()?.takeIf {
            multiword && it.endUtf16 > it.startUtf16
        }
        return Presentation.Representable(
            detectedForm = unit.form,
            multiword = multiword,
            translation = translation.text,
            engineLabel = engineLabel,
            targetSurface = target?.segments?.firstOrNull()?.surface,
            spanExtended = outcome?.changedPrimary == true,
            selectionStatus = outcome?.selectionStatus ?: "UNKNOWN",
            sourceStartUtf16 = sourceSpan?.startUtf16,
            sourceEndUtf16 = sourceSpan?.endUtf16,
        )
    }
}
