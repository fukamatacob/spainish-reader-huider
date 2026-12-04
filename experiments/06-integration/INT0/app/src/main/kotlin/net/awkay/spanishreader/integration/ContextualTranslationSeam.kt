package net.awkay.spanishreader.integration

/**
 * Optional Reader integration point for the experimental Language Core.
 *
 * <p>Part of the ordinary product sources, with no dependency on the experimental
 * engine, ONNX Runtime, JNI or heavy assets. The ordinary build registers nothing,
 * so [ContextualTranslationSeam.provider] is null and no experimental action
 * exists. The experimental source set registers the implementation at startup.
 *
 * <p>Everything crossing this interface is a plain type. The provider owns the
 * experimental card; the Reader owns the accepted request factory and the
 * displayed paragraph, and supplies them for one explicit request only.
 */
object ContextualTranslationSeam {

    /** Plain description of one experimental state, for the card to render. */
    data class View(
        /** LOADING, OK, ABSTAIN, UNAVAILABLE or ERROR. */
        val state: String,
        /** The contextual translation when the state is OK. */
        val text: String? = null,
        /** The detected source form, when the engine reported one. */
        val detectedForm: String? = null,
        /** An exact reason or message; never a substituted conclusion. */
        val detail: String? = null,
        /** True when the anchored span differs from the accepted baseline span. */
        val spanExtended: Boolean = false,
        /** Identity of the request this view belongs to. */
        val requestId: String? = null,
        val displayVersion: Int? = null,
    )

    interface Provider {
        val actionLabel: String

        /** True when the action can be offered for this selection. */
        fun isAvailable(tokenText: String): Boolean

        /**
         * Run one explicit request.
         *
         * @param publish receives every state, including LOADING.
         * @param factory the accepted request factory for the open document.
         * @param paragraphId block id of the displayed paragraph.
         * @param paragraphText exact text of that paragraph.
         * @param invalidate a token the Reader can use to supersede the request.
         */
        fun request(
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

        fun invalidate()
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
