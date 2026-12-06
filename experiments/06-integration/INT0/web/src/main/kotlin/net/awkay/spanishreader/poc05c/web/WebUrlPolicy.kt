package net.awkay.spanishreader.poc05c.web

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.UnknownHostException
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * URL policy for the web importer. Only HTTPS is accepted; credentials,
 * control characters and local/private IP literals are rejected. DNS is
 * validated separately by [PublicDns] before a connection is opened.
 */
class WebUrlPolicy(
    private val maxUrlLength: Int = 2048,
) {
    sealed interface Result {
        data class Accepted(val url: HttpUrl) : Result
        data class Rejected(val code: String, val message: String) : Result
    }

    fun parse(raw: String): Result {
        if (raw.isBlank()) return rejected("EMPTY_URL", "URL is empty")
        if (raw.length > maxUrlLength) {
            return rejected("URL_TOO_LONG", "URL exceeds $maxUrlLength characters")
        }
        if (raw.any { it.code < 0x20 || it.code == 0x7f }) {
            return rejected("INVALID_URL", "URL contains control characters")
        }
        val value = raw.trim()
        if (!value.startsWith("https://", ignoreCase = true)) {
            return rejected("HTTPS_REQUIRED", "Only absolute HTTPS URLs are supported")
        }
        val authority = value.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
        if (authority.isEmpty() || '@' in authority || value.any { it == '\\' || it.isWhitespace() }) {
            return rejected("INVALID_URL", "URL contains an ambiguous authority")
        }
        val url = value.toHttpUrlOrNull()
            ?: return rejected("INVALID_URL", "URL is not a valid HTTP URL")
        return validate(url)
    }

    fun resolveRedirect(base: HttpUrl, location: String): Result {
        if (location.any { it.code < 0x20 || it.code == 0x7f }) {
            return rejected("INVALID_REDIRECT", "Redirect target contains control characters")
        }
        val trimmed = location.trim()
        if ('\\' in trimmed || trimmed.any { it.isWhitespace() }) {
            return rejected("INVALID_REDIRECT", "Redirect contains ambiguous characters")
        }
        if (trimmed.isEmpty()) return rejected("INVALID_REDIRECT", "Redirect has no Location")
        if (trimmed.length > maxUrlLength) {
            return rejected("URL_TOO_LONG", "Redirect target exceeds $maxUrlLength characters")
        }
        val authority = when {
            trimmed.startsWith("//") -> trimmed.substring(2)
            "://" in trimmed -> trimmed.substringAfter("://")
            else -> ""
        }.substringBefore('/').substringBefore('?').substringBefore('#')
        if ('@' in authority) return rejected("URL_CREDENTIALS", "Redirect credentials are not supported")
        if ((trimmed.startsWith("//") || "://" in trimmed) && authority.isEmpty()) {
            return rejected("INVALID_REDIRECT", "Redirect target has an ambiguous authority")
        }
        val resolved = base.resolve(trimmed)
            ?: return rejected("INVALID_REDIRECT", "Redirect target is not a valid URL")
        return validate(resolved)
    }

    private fun validate(url: HttpUrl): Result {
        if (url.toString().length > maxUrlLength) {
            return rejected("URL_TOO_LONG", "URL exceeds $maxUrlLength characters")
        }
        if (url.scheme != "https") {
            return rejected("HTTPS_REQUIRED", "Only HTTPS URLs are supported")
        }
        if (url.username.isNotEmpty() || url.password.isNotEmpty()) {
            return rejected("URL_CREDENTIALS", "URLs with credentials are not supported")
        }
        if (url.host.isBlank()) return rejected("INVALID_URL", "URL has no host")
        if (url.port !in 1..65535) return rejected("INVALID_URL", "URL has an invalid port")
        val host = url.host
        if (host.equals("localhost", ignoreCase = true) ||
            host.endsWith(".localhost", ignoreCase = true)
        ) {
            return rejected("PRIVATE_HOST", "Localhost is not an allowed article host")
        }
        if (looksLikeIpLiteral(host)) {
            return rejected("IP_LITERAL", "Use a public website name instead of an IP address")
        }
        val labels = host.split('.')
        if (host.length > 253 || labels.size < 2 || !labels.last().any { it in 'a'..'z' } ||
            labels.any { it.length !in 1..63 || it.startsWith('-') || it.endsWith('-') ||
                it.any { char -> char !in 'a'..'z' && char !in '0'..'9' && char != '-' } }
        ) {
            return rejected("INVALID_URL", "Use an unambiguous public website name")
        }
        val forbiddenSuffixes = listOf(
            ".local",
            ".localhost",
            ".internal",
            ".home",
            ".lan",
            ".corp",
            ".arpa",
        )
        if (forbiddenSuffixes.any { host.endsWith(it, ignoreCase = true) }) {
            return rejected("PRIVATE_HOST", "Local host suffixes are not allowed")
        }
        return Result.Accepted(url)
    }

    private fun looksLikeIpLiteral(host: String): Boolean {
        if (host.contains(':')) return true
        if (!host.all { it.isDigit() || it == '.' }) return false
        return host.count { it == '.' } == 3
    }

    private fun rejected(code: String, message: String): Result = Result.Rejected(code, message)
}

/**
 * Resolves every address before the request and refuses the whole host if any
 * address is private, loopback, link-local, multicast or otherwise reserved.
 * Returning only validated addresses prevents a DNS answer from silently
 * switching to a private address after the policy check.
 */
class PublicDns(
    private val delegate: Dns = Dns.SYSTEM,
) : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        if (hostname.equals("localhost", ignoreCase = true) ||
            hostname.endsWith(".localhost", ignoreCase = true) ||
            hostname.endsWith(".local", ignoreCase = true) ||
            hostname.endsWith(".internal", ignoreCase = true) ||
            hostname.endsWith(".home", ignoreCase = true) ||
            hostname.endsWith(".lan", ignoreCase = true) ||
            hostname.endsWith(".corp", ignoreCase = true)
        ) {
            throw UnknownHostException("Blocked local host: $hostname")
        }
        val addresses = delegate.lookup(hostname)
        if (addresses.isEmpty()) throw UnknownHostException("No addresses for $hostname")
        val publicAddresses = addresses.filter { PublicAddress.isPublic(it) }
        if (publicAddresses.size != addresses.size || publicAddresses.isEmpty()) {
            throw UnknownHostException("Blocked non-public address for $hostname")
        }
        return publicAddresses
    }
}

internal object PublicAddress {
    fun isPublic(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress ||
            address.isLoopbackAddress ||
            address.isLinkLocalAddress ||
            address.isSiteLocalAddress ||
            address.isMulticastAddress
        ) {
            return false
        }
        return when (address) {
            is Inet4Address -> isPublicIpv4(address.address)
            is Inet6Address -> isPublicIpv6(address.address)
            else -> false
        }
    }

    private fun isPublicIpv4(bytes: ByteArray): Boolean {
        if (bytes.size != 4) return false
        val a = bytes[0].toInt() and 0xff
        val b = bytes[1].toInt() and 0xff
        val c = bytes[2].toInt() and 0xff
        val d = bytes[3].toInt() and 0xff
        if (a == 0 || a == 10 || a == 127) return false
        if (a == 100 && b in 64..127) return false
        if (a == 169 && b == 254) return false
        if (a == 172 && b in 16..31) return false
        if (a == 192 && b == 0 && c in 0..0) return false
        if (a == 192 && b == 0 && c == 2) return false
        // IANA special-purpose registry: deprecated 6to4 relay block, including 6a44.
        if (a == 192 && b == 88 && c == 99) return false
        if (a == 192 && b == 168) return false
        if (a == 198 && b in 18..19) return false
        if (a == 198 && b == 51 && c == 100) return false
        if (a == 203 && b == 0 && c == 113) return false
        if (a >= 224) return false
        if (a == 255 && b == 255 && c == 255 && d == 255) return false
        return true
    }

    private fun isPublicIpv6(bytes: ByteArray): Boolean {
        if (bytes.size != 16) return false
        val first = bytes[0].toInt() and 0xff
        val second = bytes[1].toInt() and 0xff
        val third = bytes[2].toInt() and 0xff
        val fourth = bytes[3].toInt() and 0xff

        // A mapped IPv6 entry is not itself globally reachable.
        if (isIpv4Mapped(bytes)) return false
        // Native IPv6 is public only inside the IANA global-unicast /3.
        // This rejects reserved, ULA, link-local, multicast and transition
        // space even when a prefix is missing from an explicit exception list.
        if (first !in 0x20..0x3f) return false
        // Conservative handling of transition/special prefixes.
        if (first == 0x20 && second == 0x01 && third <= 0x01) return false
        if (first == 0x20 && second == 0x02) return false
        if (first == 0x3f && second == 0xff) return false
        if (first == 0x00 && second == 0x64 && third == 0xff && fourth == 0x9b) return false
        if (first == 0x01 && second == 0x00 && bytes.drop(2).take(6).all { it.toInt() == 0 }) return false
        if (first == 0x01 && second == 0x00 &&
            bytes[2].toInt() == 0 && bytes[3].toInt() == 0 &&
            bytes[4].toInt() == 0 && bytes[5].toInt() == 0 &&
            bytes[6].toInt() == 0 && bytes[7].toInt() == 1
        ) {
            return false
        }
        if (first == 0x3f && second == 0xff) return false
        if (first == 0x5f) return false

        // Loopback, unspecified, link-local, unique-local and multicast.
        if (first == 0 && second == 0 &&
            bytes.drop(2).all { it.toInt() == 0 }
        ) {
            return false
        }
        if (first == 0 && second == 0 && bytes.drop(2).take(13).all { it.toInt() == 0 } &&
            bytes[15].toInt() == 1
        ) {
            return false
        }
        if ((first and 0xfe) == 0xfc) return false
        if (first == 0xfe && (second and 0xc0) == 0x80) return false
        if (first == 0xff) return false
        if (first == 0xfe && (second and 0xc0) == 0xc0) return false // deprecated site-local
        if (first == 0x20 && second == 0x01 && third == 0x0d && fourth == 0xb8) return false
        return true
    }

    private fun isIpv4Mapped(bytes: ByteArray): Boolean {
        if (bytes.size != 16) return false
        return bytes.take(10).all { it.toInt() == 0 } &&
            bytes[10].toInt() == 0xff &&
            bytes[11].toInt() == 0xff
    }
}
