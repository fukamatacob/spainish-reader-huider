package net.awkay.spanishreader.poc05d.llm

import java.net.InetAddress
import java.net.UnknownHostException
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Provider-specific wire details; domain code only chooses a connection id and model. */
internal interface LlmProviderAdapter {
    val provider: LlmProviderId
    fun endpoint(connection: LlmConnection): String
    fun headers(connection: LlmConnection, apiKey: String): Map<String, String>
}

internal abstract class OpenAiChatAdapter : LlmProviderAdapter {
    override fun endpoint(connection: LlmConnection): String {
        val base = connection.baseUrl.trimEnd('/')
        return if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
    }

    override fun headers(connection: LlmConnection, apiKey: String): Map<String, String> = buildMap {
        put("Authorization", "Bearer $apiKey")
        put("Content-Type", "application/json")
        put("Accept", "application/json")
        put("Cache-Control", "no-store")
        put("User-Agent", "ReaderHuider-PoC/0.1 (LLM provider abstraction)")
    }
}

internal object DeepSeekAdapter : OpenAiChatAdapter() {
    override val provider = LlmProviderId.DEEPSEEK
}

internal object OpenRouterAdapter : OpenAiChatAdapter() {
    override val provider = LlmProviderId.OPENROUTER

    override fun headers(connection: LlmConnection, apiKey: String): Map<String, String> =
        buildMap {
            putAll(super.headers(connection, apiKey))
            connection.appTitle?.trim()?.takeIf { it.isNotEmpty() }?.let { put("X-Title", it.take(120)) }
            connection.appReferer?.trim()?.takeIf { it.isNotEmpty() }?.let { put("HTTP-Referer", it.take(300)) }
        }
}

internal object LlmProviders {
    fun of(provider: LlmProviderId): LlmProviderAdapter = when (provider) {
        LlmProviderId.DEEPSEEK -> DeepSeekAdapter
        LlmProviderId.OPENROUTER -> OpenRouterAdapter
    }
}

/** Conservative URL policy for user-configured cloud connections. */
internal object LlmEndpointPolicy {
    fun problems(connection: LlmConnection): List<String> = buildList {
        val raw = connection.baseUrl.trim()
        if (!raw.startsWith("https://", ignoreCase = true)) {
            add("base URL must use HTTPS")
            return@buildList
        }
        val url = raw.toHttpUrlOrNull() ?: run {
            add("base URL is not a valid HTTP URL")
            return@buildList
        }
        if (url.username.isNotEmpty() || url.password.isNotEmpty()) add("base URL must not contain credentials")
        if (url.query != null || url.fragment != null) add("base URL must not contain query or fragment")
        if (url.host.isBlank()) add("base URL has no host")
        val host = url.host.lowercase()
        if (host == "localhost" || host.endsWith(".localhost") || host.endsWith(".local") ||
            host.endsWith(".internal") || host.endsWith(".home") || host.endsWith(".lan") ||
            host.endsWith(".corp") || host.endsWith(".arpa")
        ) {
            add("local host names are not allowed for cloud LLM connections")
        }
        if (looksLikeIpLiteral(host)) {
            add("IP literal hosts are not allowed for cloud LLM connections")
        }
        if (url.toString().length > 500) add("base URL is too long")
    }

    private fun looksLikeIpLiteral(host: String): Boolean = host.contains(':') || isNumericHost(host)

    /**
     * OkHttp may canonicalize numeric forms (decimal, octal-looking, 0x-prefixed, shortened) into an IPv4 route
     * without consulting Dns. Cloud connections must use a DNS name, so reject every numeric form here.
     */
    private fun isNumericHost(host: String): Boolean {
        val value = host.trimEnd('.')
        if (value.isEmpty()) return false
        if (value.all { it.isDigit() || it == '.' }) return true
        val parts = value.split('.')
        return parts.isNotEmpty() && parts.all { part ->
            part.length > 2 && part.startsWith("0x", ignoreCase = true) &&
                part.drop(2).all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' }
        }
    }

    internal fun isPrivateOrReserved(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress ||
            address.isSiteLocalAddress || address.isMulticastAddress
        ) {
            return true
        }
        val bytes = address.address ?: return true
        return when (bytes.size) {
            4 -> isPrivateIpv4(bytes)
            16 -> {
                if (isIpv4Mapped(bytes)) return isPrivateIpv4(bytes.copyOfRange(12, 16))
                val first = bytes[0].toInt() and 0xff
                val second = bytes[1].toInt() and 0xff
                if (first !in 0x20..0x3f) return true
                if (first == 0x20 && second == 0x01 && bytes[2].toInt() <= 0x01) return true
                if (first == 0x20 && second == 0x02) return true
                if (first == 0x3f && second == 0xff) return true
                if (first == 0x20 && second == 0x01 && bytes[2].toInt() == 0x0d && bytes[3].toInt() == 0xb8) return true
                false
            }
            else -> true
        }
    }

    private fun isPrivateIpv4(bytes: ByteArray): Boolean {
        val a = bytes[0].toInt() and 0xff
        val b = bytes[1].toInt() and 0xff
        val c = bytes[2].toInt() and 0xff
        return a == 0 || a == 10 || a == 127 ||
            (a == 100 && b in 64..127) ||
            (a == 169 && b == 254) ||
            (a == 172 && b in 16..31) ||
            (a == 192 && b == 0) ||
            (a == 192 && b == 31 && c == 196) ||
            (a == 192 && b == 52 && c == 193) ||
            (a == 192 && b == 88 && c == 99) ||
            (a == 192 && b == 168) ||
            (a == 192 && b == 175 && c == 48) ||
            (a == 198 && b in 18..19) ||
            (a == 198 && b == 51 && c == 100) ||
            (a == 203 && b == 0 && c == 113) ||
            a >= 224
    }

    private fun isIpv4Mapped(bytes: ByteArray): Boolean =
        bytes.size == 16 && bytes.take(10).all { it.toInt() == 0 } &&
            bytes[10].toInt() == 0xff && bytes[11].toInt() == 0xff
}

/** Resolves every address and refuses the host when any answer is private/reserved. */
internal class LlmPublicDns(
    private val delegate: Dns = Dns.SYSTEM,
) : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        val addresses = delegate.lookup(hostname)
        if (addresses.isEmpty() || addresses.any(LlmEndpointPolicy::isPrivateOrReserved)) {
            throw UnknownHostException("Blocked non-public LLM host: $hostname")
        }
        return addresses
    }
}
