package net.awkay.spanishreader.integration

import net.awkay.spanishreader.integration.core.language.contract.LexicalLookupRequest
import net.awkay.spanishreader.integration.core.userdb.HistoryDisplay

/**
 * Optional Reader integration point for the experimental Language Core.
 *
 * <p>Part of the ordinary product sources, with no dependency on the experimental
 * engine, ONNX Runtime, JNI or heavy assets. The ordinary build registers nothing,
 * so [ContextualTranslationSeam.provider] is null and no experimental action
 * exists. The experimental source set registers the implementation at startup.
 *
 * <p>Everything crossing this interface is a plain type. The provider owns the
 * experimental queue and runtime; the Reader owns the accepted request factory
 * and the displayed paragraph, and supplies them for the one request a tap
 * starts.
 */
object ContextualTranslationSeam {

    /** Plain description of one experimental state, for the card to render. */
    data class View(
        /** LOADING, OK, ABSTAIN, UNAVAILABLE or ERROR. */
        val state: String,
        /** The contextual translation when the state is OK. */
        val text: String? = null,
        /** The exact detected source form, when the engine reported one. */
        val detectedForm: String? = null,
        /** True when U-LONGEST selected a multiword source unit. */
        val multiword: Boolean = false,
        /**
         * Block-local UTF-16 half-open range of the validated continuous source
         * unit, when the engine selected a multiword one. The Reader highlights
         * exactly this range and never searches the text again for it.
         */
        val sourceStartUtf16: Int? = null,
        val sourceEndUtf16: Int? = null,
        /** An exact reason or message; never a substituted conclusion. */
        val detail: String? = null,
        /** True when the anchored span differs from the accepted baseline span. */
        val spanExtended: Boolean = false,
        /** Identity of the request this view belongs to. */
        val requestId: String? = null,
        val displayVersion: Int? = null,
        val history: Evidence? = null,
    )

    data class Evidence(val request: LexicalLookupRequest, val row: HistoryDisplay)

    interface Provider {
        /** Descriptive label for diagnostics; never a user-facing action. */
        val actionLabel: String

        /** True when the provider could serve this selection at all. */
        fun isAvailable(tokenText: String): Boolean

        /**
         * Submit one request for a tap.
         *
         * @param sessionToken identity of the Reader session the request belongs
         *   to; a request from an older session is never published.
         * @param publish receives every state, including LOADING.
         */
        fun request(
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
            publish: (View) -> Unit,
        )

        /**
         * Invalidate every request of this Reader session. The waiting request is
         * dropped; a running native call is allowed to finish, but its result is
         * never published.
         */
        fun invalidate(sessionToken: String)

        /** True while a load/inference for the session is actually running. */
        fun isBusy(sessionToken: String): Boolean = false
    }

    @Volatile
    private var registered: Provider? = null

    val provider: Provider?
        get() = registered

    /** Called once by the experimental entry point; never by the ordinary app. */
    fun install(provider: Provider?) {
        registered = provider
    }
}
