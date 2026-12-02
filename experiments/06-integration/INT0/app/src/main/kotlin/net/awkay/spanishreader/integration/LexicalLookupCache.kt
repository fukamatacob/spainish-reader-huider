package net.awkay.spanishreader.integration

import net.awkay.spanishreader.integration.core.language.contract.LexicalLookupPort
import net.awkay.spanishreader.integration.core.language.contract.LexicalLookupRequest

/**
 * Bounded LRU cache of representable lexical presentations.
 *
 * The key contains the full immutable request (document, revision, block,
 * context, coordinates, languages and kind), the identity of the fixed binding
 * and the public contract version. Only successful, representable selections are
 * ever inserted; rejections, missing results, abstentions and errors are never
 * stored by [LexicalLookupFlow].
 */
class LexicalLookupCache(val maxEntries: Int = DEFAULT_ENTRIES) {
    init {
        require(maxEntries > 0) { "cache must hold at least one entry" }
    }

    private data class Key(
        val bindingIdentity: String,
        val contractVersion: Int,
        val request: LexicalLookupRequest,
    )

    private val entries = object : LinkedHashMap<
        Key,
        LexicalPresentationMapper.LexicalPresentation.Representable,
        >(16, 0.75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<
                Key,
                LexicalPresentationMapper.LexicalPresentation.Representable,
                >,
        ): Boolean = size > maxEntries
    }

    @Synchronized
    fun get(
        bindingIdentity: String,
        request: LexicalLookupRequest,
    ): LexicalPresentationMapper.LexicalPresentation.Representable? =
        entries[Key(bindingIdentity, LexicalLookupPort.CONTRACT_VERSION, request)]

    @Synchronized
    fun put(
        bindingIdentity: String,
        request: LexicalLookupRequest,
        presentation: LexicalPresentationMapper.LexicalPresentation.Representable,
    ) {
        entries[Key(bindingIdentity, LexicalLookupPort.CONTRACT_VERSION, request)] = presentation
    }

    @Synchronized
    fun size(): Int = entries.size

    companion object {
        const val DEFAULT_ENTRIES = 128
    }
}
