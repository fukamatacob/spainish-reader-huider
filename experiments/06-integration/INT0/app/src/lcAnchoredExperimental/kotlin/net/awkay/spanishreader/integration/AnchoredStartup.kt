package net.awkay.spanishreader.integration

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

/**
 * Experimental startup: registers the context-translation provider.
 *
 * <p>Called once by the experimental build's `IntegrationApplication` hook. The
 * ordinary build never installs it, so the seam stays empty there.
 */
object AnchoredStartup {

    fun install(application: Application) {
        if (ContextualTranslationSeam.provider != null) return
        ContextualTranslationSeam.install(AnchoredSeamProvider(application))
    }
}

/** The Reader-facing provider over the resident experimental runtime. */
private class AnchoredSeamProvider(private val application: Application) :
    ContextualTranslationSeam.Provider {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val runtime = EngineAnchoredRuntime(application)
    private val adapter = AnchoredLanguageCoreAdapter(runtime)

    @Volatile
    private var generation = 0

    override val actionLabel: String = "Context translation (experimental)"

    override fun isAvailable(tokenText: String): Boolean =
        tokenText.isNotBlank() && runtime.unavailableReason() == null

    override fun request(
        blockIndex: Int,
        tokenText: String,
        tokenStartUtf16: Int,
        tokenEndUtf16: Int,
        tapUtf16: Int?,
        displayVersion: Int,
        factory: LexicalLookupRequestFactory,
        paragraphId: String,
        paragraphText: String,
        publish: (ContextualTranslationSeam.View) -> Unit,
    ) {
        val next = ++generation
        publish(ContextualTranslationSeam.View(
            state = "LOADING",
            requestId = "anchored-$next",
            displayVersion = displayVersion,
        ))

        val token = net.awkay.spanishreader.integration.core.reader.ReaderToken(
            blockIndex = blockIndex,
            index = 0,
            startUtf16 = tokenStartUtf16,
            endUtf16 = tokenEndUtf16,
            text = tokenText,
            normalized = tokenText,
        )
        val request = factory.tapRequest(paragraphId, paragraphText, token, tapUtf16)
        if (request == null) {
            publish(ContextualTranslationSeam.View(
                state = "ERROR",
                detail = "The current selection has no valid context",
                requestId = "anchored-$next",
                displayVersion = displayVersion,
            ))
            return
        }

        scope.launch {
            val isCurrent = { generation == next }
            if (!isCurrent()) return@launch
            val result = try {
                adapter.analyze(request)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (isCurrent()) {
                    publish(ContextualTranslationSeam.View(
                        state = "ERROR",
                        detail = error.message ?: "Experimental analysis failed",
                        requestId = "anchored-$next",
                        displayVersion = displayVersion,
                    ))
                }
                return@launch
            }
            if (!isCurrent()) return@launch
            val evidence = adapter.lastEvidence
            val view = evidence?.toView("anchored-$next", displayVersion)
                ?: ContextualTranslationSeam.View(
                    state = "ERROR",
                    detail = "No experimental result was produced",
                    requestId = "anchored-$next",
                    displayVersion = displayVersion,
                )
            if (!isCurrent()) return@launch
            publish(view)
        }
    }

    override fun invalidate() {
        generation += 1
    }

    private fun AnchoredLanguageCoreAdapter.Evidence.toView(
        requestId: String,
        displayVersion: Int,
    ): ContextualTranslationSeam.View {
        val disposition = result.disposition
        val observation = observation as? AnchoredRuntime.Observation.Ready
        return when (disposition) {
            is net.awkay.spanishreader.integration.core.language.contract.LexicalDisposition.Error ->
                ContextualTranslationSeam.View(
                    state = if (disposition.issue.code ==
                        net.awkay.spanishreader.integration.core.language.contract
                            .LexicalIssueCode.RESOURCE_UNAVAILABLE) "UNAVAILABLE" else "ERROR",
                    detail = disposition.issue.detail ?: disposition.issue.code.name,
                    requestId = requestId,
                    displayVersion = displayVersion,
                )
            is net.awkay.spanishreader.integration.core.language.contract.LexicalDisposition.Abstain ->
                ContextualTranslationSeam.View(
                    state = "ABSTAIN",
                    detail = disposition.issue.detail ?: disposition.issue.code.name,
                    requestId = requestId,
                    displayVersion = displayVersion,
                )
            else -> {
                val presentation = AnchoredPresentationMapper.map(this)
                when (presentation) {
                    is AnchoredPresentationMapper.Presentation.Representable ->
                        ContextualTranslationSeam.View(
                            state = "OK",
                            text = presentation.translation,
                            detectedForm = presentation.detectedForm,
                            detail = buildString {
                                append(presentation.engineLabel)
                                append(" · baseline ")
                                append(observation?.outcome?.baselineStatus ?: "unknown")
                            },
                            spanExtended = presentation.extended,
                            requestId = requestId,
                            displayVersion = displayVersion,
                        )
                    is AnchoredPresentationMapper.Presentation.Abstained ->
                        ContextualTranslationSeam.View("ABSTAIN", detail = presentation.reason,
                            requestId = requestId, displayVersion = displayVersion)
                    is AnchoredPresentationMapper.Presentation.Unavailable ->
                        ContextualTranslationSeam.View("UNAVAILABLE", detail = presentation.message,
                            requestId = requestId, displayVersion = displayVersion)
                    is AnchoredPresentationMapper.Presentation.Failed ->
                        ContextualTranslationSeam.View("ERROR", detail = presentation.message,
                            requestId = requestId, displayVersion = displayVersion)
                    is AnchoredPresentationMapper.Presentation.Unrepresentable ->
                        ContextualTranslationSeam.View("ERROR", detail = presentation.reason,
                            requestId = requestId, displayVersion = displayVersion)
                }
            }
        }
    }
}
