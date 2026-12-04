package net.awkay.spanishreader.integration

import net.awkay.spanishreader.integration.core.language.contract.ContextualTranslation
import net.awkay.spanishreader.integration.core.language.contract.DetectedLexicalUnit
import net.awkay.spanishreader.integration.core.language.contract.LexicalDisposition
import net.awkay.spanishreader.integration.core.language.contract.LexicalIssueCode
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
        /** The contextual English translation. */
        val translation: String,
        val engineImplementation: String,
        val engineGeneration: String?,
        val targetEvidence: TargetSpanEvidence?,
        /** True when the anchored span differs from the accepted baseline span. */
        val extended: Boolean,
        val baselineStatus: String,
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
        val code: LexicalIssueCode?,
        val requestId: String,
        val displayVersion: Int,
    ) : AnchoredUi
}

/**
 * Minimal read-only presentation of an experimental result.
 *
 * <p>The accepted [LexicalPresentationMapper] is intentionally not used: it is
 * built on legacy dictionary identities (sense ids, lexeme ids, meaning ids)
 * that this engine does not have. This mapper only presents what the anchored
 * result actually carries and never invents a dictionary reference.
 */
object AnchoredPresentationMapper {

    sealed interface Presentation {
        data class Representable(
            val detectedForm: String,
            val translation: String,
            val engineLabel: String,
            val targetSurface: String?,
            val extended: Boolean,
        ) : Presentation

        data class Unrepresentable(val reason: String) : Presentation

        data class Abstained(val reason: String?) : Presentation

        data class Unavailable(val message: String) : Presentation

        data class Failed(val message: String) : Presentation
    }

    fun map(evidence: AnchoredLanguageCoreAdapter.Evidence): Presentation {
        val result = evidence.result
        when (val disposition = result.disposition) {
            is LexicalDisposition.Error -> return Presentation.Failed(
                disposition.issue.detail ?: disposition.issue.code.name)
            is LexicalDisposition.Abstain -> return Presentation.Abstained(disposition.issue.detail)
            LexicalDisposition.Selected, is LexicalDisposition.Ambiguous -> Unit
        }
        val translations = result.contextualTranslations
        val available = translations as? net.awkay.spanishreader.integration.core.language.contract
            .LexicalPart.Available
        val primary = available?.value?.primary
            ?: return Presentation.Unrepresentable("No contextual translation")
        if (primary.text.isBlank()) return Presentation.Unrepresentable("Empty contextual translation")
        if (primary.dictionarySenseRef != null) {
            // The experimental engine must never claim a dictionary identity.
            return Presentation.Unrepresentable("Anchored result carries a dictionary identity")
        }
        val detected = result.detectedUnit as?
            net.awkay.spanishreader.integration.core.language.contract.LexicalPart.Available
        val unit: DetectedLexicalUnit? = detected?.value
        val target = (primary.targetEvidence as?
            net.awkay.spanishreader.integration.core.language.contract.LexicalPart.Available)
            ?.value
        val engineLabel = buildString {
            append("Anchored experimental")
            result.engine?.resourceGeneration?.let { append(" · ").append(it) }
        }
        val observation = evidence.observation as? AnchoredRuntime.Observation.Ready
        val extended = observation?.outcome?.changedPrimary == true
        return Presentation.Representable(
            detectedForm = unit?.form ?: return Presentation.Unrepresentable("No detected source unit"),
            translation = primary.text,
            engineLabel = engineLabel,
            targetSurface = target?.segments?.firstOrNull()?.surface,
            extended = extended,
        )
    }
}
