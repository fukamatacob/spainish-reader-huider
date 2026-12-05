package net.awkay.spanishreader.integration

/**
 * The separate experimental lexical binding.
 *
 * <p>LC-READER-EXPERIMENTAL-01 requires a binding with its own identity next to
 * the accepted [AppContainer.lexicalLookupBinding]. The legacy binding and its
 * path are untouched: this one is only reachable from the explicit
 * "Context translation (experimental)" action and never replaces the legacy
 * lookup, its cache keys or its User DB writes.
 */
class AnchoredLexicalBinding(
    /** Identity of the experimental runtime generation, never shared with legacy. */
    val identity: String,
    val adapter: AnchoredLanguageCoreAdapter,
) {
    init {
        require(identity.isNotBlank()) { "binding identity is required" }
    }
}

/** The runtime identity recorded in every experimental engine/provenance record. */
internal fun anchoredBindingIdentity(generation: String?): String =
    "anchored-adapter/${AnchoredLanguageCoreAdapter.VERSION}" +
        "|contract/${net.awkay.spanishreader.integration.core.language.contract.LexicalLookupPort.CONTRACT_VERSION}" +
        "|runtime/${generation ?: "unloaded"}"
