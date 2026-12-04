package net.awkay.spanishreader.integration

import android.app.Application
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
}

/**
 * The Reader-facing provider over the resident experimental runtime.
 *
 * <p>It owns exactly one [AnchoredLookupQueue] for the process, which serialises
 * analysis (one running, one waiting) and publishes on Main. Every request is
 * identified by the Reader session that submitted it, so a request from a
 * closed card, a changed word or a closed document can never publish.
 */
private class AnchoredSeamProvider(application: Application) :
    ContextualTranslationSeam.Provider {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val runtime = EngineAnchoredRuntime(application)
    private val adapter = AnchoredLanguageCoreAdapter(runtime)
    private val queue = AnchoredLookupQueue(
        analyze = { request, isStillWanted -> adapter.analyzeValidated(request, isStillWanted) },
        scope = scope,
        workDispatcher = Dispatchers.Default,
        publishDispatcher = Dispatchers.Main,
    )

    override val actionLabel: String = "Context translation (experimental)"

    override fun isAvailable(tokenText: String): Boolean =
        tokenText.isNotBlank() && runtime.unavailableReason() == null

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
        val id = "${sessionToken}#${queue.nextId()}"
        publish(ContextualTranslationSeam.View(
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
            publish(ContextualTranslationSeam.View(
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
            publish = publish,
        ))
    }

    override fun invalidate(sessionToken: String) {
        queue.invalidate(sessionToken)
    }
}
