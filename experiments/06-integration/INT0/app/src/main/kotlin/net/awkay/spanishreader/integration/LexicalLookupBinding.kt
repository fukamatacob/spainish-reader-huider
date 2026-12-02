package net.awkay.spanishreader.integration

import net.awkay.spanishreader.integration.core.language.contract.ReadOnlyLexicalLookup

/**
 * One fixed lexical lookup binding: the validated consumer entry point plus the
 * identity of the port and resource generation behind it. The identity takes part
 * in every cache key so two bindings can never share a cached projection.
 */
class LexicalLookupBinding(
    val identity: String,
    val lookup: ReadOnlyLexicalLookup,
) {
    init {
        require(identity.isNotBlank()) { "binding identity is required" }
    }
}
