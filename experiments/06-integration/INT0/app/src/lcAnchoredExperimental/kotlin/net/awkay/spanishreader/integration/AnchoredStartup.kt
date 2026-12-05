package net.awkay.spanishreader.integration

import android.app.Application
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import net.awkay.spanishreader.integration.core.reader.ReaderToken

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

    /** True when the production provider is currently installed. */
    fun isInstalled(): Boolean = ContextualTranslationSeam.provider != null
}

/**
 * The Reader-facing provider over the resident experimental runtime.
 *
 * <p>It owns exactly one [AnchoredLookupQueue] for the process, which serialises
 * analysis (one running, one waiting) and publishes on Main. Every request is
 * identified by the Reader session that submitted it, so a request from a
 * closed card, a changed word or a closed document can never publish.
 */
private class AnchoredSeamProvider(private val application: Application) :
    ContextualTranslationSeam.Provider {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // The runtime is resolved from the process owner for every request, so the
    // provider never pins a stale instance: a new Reader keeps using the one
    // resident engine, and a card close never unloads it.
    private fun runtime(): AnchoredRuntime? = AnchoredProcessRuntime.runtime {
        EngineAnchoredRuntime(application)
    }

    private val queue = AnchoredLookupQueue(
        analyze = { request, isStillWanted ->
            AnchoredLanguageCoreAdapter(runtime() ?: ReleasedRuntime)
                .analyzeValidated(request, isStillWanted)
        },
        scope = scope,
        workDispatcher = Dispatchers.Default,
        publishDispatcher = Dispatchers.Main,
    )

    override val actionLabel: String = "Context translation (experimental)"

    override fun isAvailable(tokenText: String): Boolean =
        tokenText.isNotBlank() && runtime()?.unavailableReason() == null

    override fun request(
        sessionToken: String,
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
        // The technical detail stays available in logcat; the Reader surfaces
        // never render it as the translation or as an internal failure code.
        val logAndPublish: (ContextualTranslationSeam.View) -> Unit = { view ->
            Log.i(TAG, "state=${view.state} requestId=${view.requestId}" +
                " multiword=${view.multiword} extended=${view.spanExtended}" +
                " detail=${view.detail}")
            publish(view)
        }
        val id = "${sessionToken}#${queue.nextId()}"
        logAndPublish(ContextualTranslationSeam.View(
            state = "LOADING",
            requestId = id,
            displayVersion = displayVersion,
        ))

        val token = ReaderToken(
            blockIndex = blockIndex,
            index = 0,
            startUtf16 = tokenStartUtf16,
            endUtf16 = tokenEndUtf16,
            text = tokenText,
            normalized = tokenText,
        )
        val request = factory.tapRequest(paragraphId, paragraphText, token, tapUtf16)
        if (request == null) {
            logAndPublish(ContextualTranslationSeam.View(
                state = "ERROR",
                detail = "The current selection has no valid context",
                requestId = id,
                displayVersion = displayVersion,
            ))
            return
        }
        queue.submit(AnchoredLookupQueue.Entry(
            id = id,
            sessionToken = sessionToken,
            displayVersion = displayVersion,
            request = request,
            publish = logAndPublish,
        ))
    }

    override fun invalidate(sessionToken: String) {
        queue.invalidate(sessionToken)
    }

    private companion object {
        const val TAG = "AnchoredReader"
    }
}

/**
 * The runtime after a terminal release. It serves nothing and never starts an
 * inference; it exists so the provider can stay constructed without reviving a
 * closed runtime.
 */
private object ReleasedRuntime : AnchoredRuntime {
    override fun unavailableReason(): String = "experimental runtime released"

    override suspend fun analyze(
        contextText: String,
        tapStart: Int,
        tapEnd: Int,
        isStillWanted: () -> Boolean,
    ): AnchoredRuntime.Observation = AnchoredRuntime.Observation.Unavailable(
        "experimental runtime released")
}
