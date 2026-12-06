package net.awkay.spanishreader.poc05c.web

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.net.Proxy
import java.net.ProtocolException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Future
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import javax.net.ssl.SSLException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import net.awkay.spanishreader.poc05a.document.EncodingKind
import net.awkay.spanishreader.poc05a.document.ImportWarning
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

data class WebFetchLimits(
    val maxHtmlBytes: Int = 2 * 1024 * 1024,
    val maxRedirects: Int = 5,
    val callTimeoutMillis: Long = 15_000,
    val connectTimeoutMillis: Long = 10_000,
    val readTimeoutMillis: Long = 10_000,
)

data class WebError(
    val code: String,
    val message: String,
    val url: String? = null,
    val httpStatus: Int? = null,
) {
    override fun toString(): String =
        "WebError(code=$code, message=${WebUrlRedactor.redactText(message)}, " +
            "url=${url?.let(WebUrlRedactor::redact)}, httpStatus=$httpStatus)"
}

sealed interface WebFetchResult {
    data class Success(
        val requestedUrl: String,
        val finalUrl: String,
        val status: Int,
        val contentType: String,
        val html: String,
        val encoding: EncodingKind,
        val hadBom: Boolean,
        val ambiguousEncoding: Boolean,
        val bytesRead: Int,
        val redirects: List<String>,
        val warnings: List<ImportWarning> = emptyList(),
    ) : WebFetchResult {
        override fun toString(): String =
            "Success(requestedUrl=${WebUrlRedactor.redact(requestedUrl)}, " +
                "finalUrl=${WebUrlRedactor.redact(finalUrl)}, status=$status, " +
                "contentType=${WebUrlRedactor.redactText(contentType)}, htmlChars=${html.length}, " +
                "bytesRead=$bytesRead, redirects=${redirects.size})"
    }

    data class Failure(val error: WebError) : WebFetchResult
}

fun interface WebFetcher {
    suspend fun fetch(url: String): WebFetchResult
}

/**
 * Conservative HTTPS-only fetcher for public article pages.
 *
 * Redirects are followed manually so every hop is revalidated. Response bodies
 * are bounded before decoding, and DNS answers are checked for private/reserved
 * addresses before a connection can be opened.
 */
@OptIn(InternalCoroutinesApi::class)
class OkHttpWebFetcher(
    private val limits: WebFetchLimits = WebFetchLimits(),
    private val client: OkHttpClient = defaultClient(limits),
    private val urlPolicy: WebUrlPolicy = WebUrlPolicy(),
    private val callExecutor: ExecutorService = defaultCallExecutor,
) : WebFetcher {
    override suspend fun fetch(url: String): WebFetchResult = withContext(Dispatchers.IO) {
        val initial = when (val parsed = urlPolicy.parse(url)) {
            is WebUrlPolicy.Result.Accepted -> parsed.url
            is WebUrlPolicy.Result.Rejected -> return@withContext WebFetchResult.Failure(
                WebError(parsed.code, parsed.message, url),
            )
        }
        var current: HttpUrl = initial
        val redirects = mutableListOf<String>()
        val deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(limits.callTimeoutMillis)
        repeat(limits.maxRedirects + 1) { hop ->
            currentCoroutineContext().ensureActive()
            val remainingMillis = TimeUnit.NANOSECONDS.toMillis(deadlineNanos - System.nanoTime())
            if (remainingMillis <= 0) {
                return@withContext failure("TIMEOUT", "Total fetch budget exceeded", current)
            }
            val request = Request.Builder()
                .url(current)
                .header("Accept", "text/html,application/xhtml+xml;q=0.9")
                .header("Accept-Language", "es, en;q=0.5")
                .header("User-Agent", "ReaderHuider-PoC/0.1 (web article importer)")
                .header("Cache-Control", "no-store")
                .get()
                .build()
            val call = client.newBuilder()
                .callTimeout(remainingMillis, TimeUnit.MILLISECONDS)
                .build()
                .newCall(request)
            val future = try {
                callExecutor.submit(Callable { call.execute() })
            } catch (_: RejectedExecutionException) {
                return@withContext failure("NETWORK_BUSY", "Fetch worker pool is saturated", current)
            }
            val cancellation = currentCoroutineContext()[Job]?.invokeOnCompletion(onCancelling = true) {
                cancel(future, call)
            }
            val response = try {
                future.get(remainingMillis, TimeUnit.MILLISECONDS)
            } catch (_: TimeoutException) {
                cancellation?.dispose()
                cancel(future, call)
                return@withContext failure("TIMEOUT", "Request exceeded the fetch budget", current)
            } catch (_: java.util.concurrent.CancellationException) {
                cancellation?.dispose()
                cancel(future, call)
                currentCoroutineContext().ensureActive()
                return@withContext failure("NETWORK_ERROR", "Request was cancelled", current)
            } catch (_: InterruptedException) {
                cancellation?.dispose()
                cancel(future, call)
                currentCoroutineContext().ensureActive()
                return@withContext failure("TIMEOUT", "Request was interrupted", current)
            } catch (error: ExecutionException) {
                cancellation?.dispose()
                currentCoroutineContext().ensureActive()
                return@withContext failureFrom(error.cause ?: error, current)
            }

            try {
                response.use { value ->
                    val location = value.header("Location")
                    if (value.code in REDIRECT_CODES) {
                        if (location.isNullOrBlank()) {
                            return@withContext failure("INVALID_REDIRECT", "Redirect has no Location", current, value.code)
                        }
                        if (hop >= limits.maxRedirects) {
                            return@withContext failure(
                                "TOO_MANY_REDIRECTS",
                                "More than ${limits.maxRedirects} redirects",
                                current,
                                value.code,
                            )
                        }
                        val next = when (val resolved = urlPolicy.resolveRedirect(current, location)) {
                            is WebUrlPolicy.Result.Accepted -> resolved.url
                            is WebUrlPolicy.Result.Rejected -> return@withContext failure(
                                resolved.code,
                                resolved.message,
                                current,
                                value.code,
                            )
                        }
                        redirects += next.toString()
                        current = next
                        return@use
                    }

                    if (value.code in ACCESS_BLOCKED_CODES) {
                        return@withContext failure(
                            "ACCESS_BLOCKED",
                            "Server refused public access with HTTP ${value.code}",
                            current,
                            value.code,
                        )
                    }
                    if (value.code == 404 || value.code == 410) {
                        return@withContext failure("NOT_FOUND", "HTTP ${value.code}", current, value.code)
                    }
                    if (value.code !in 200..299) {
                        val code = if (value.code in 400..499) "HTTP_CLIENT_ERROR" else "HTTP_SERVER_ERROR"
                        return@withContext failure(code, "HTTP ${value.code}", current, value.code)
                    }
                    if (value.code == 206 || value.code == 226) {
                        return@withContext failure("INCOMPLETE_ARTICLE", "HTTP ${value.code} is not a complete article", current, value.code)
                    }
                    if (value.code == 204) {
                        return@withContext failure("EMPTY_RESPONSE", "HTTP 204 has no article body", current, value.code)
                    }

                    val contentTypeHeader = value.header("Content-Type").orEmpty()
                    val mediaType = contentTypeHeader.substringBefore(';').trim().lowercase()
                    if (mediaType !in ALLOWED_MEDIA_TYPES) {
                        return@withContext failure(
                            "UNSUPPORTED_CONTENT_TYPE",
                            "Unsupported content type: ${mediaType.ifEmpty { "missing" }}",
                            current,
                            value.code,
                        )
                    }
                    val body = value.body
                    val declaredLength = body.contentLength()
                    if (declaredLength > limits.maxHtmlBytes) {
                        return@withContext failure(
                            "RESPONSE_TOO_LARGE",
                            "Declared body is $declaredLength bytes; max is ${limits.maxHtmlBytes}",
                            current,
                            value.code,
                        )
                    }
                    val bytes = try {
                        readBounded(body.byteStream(), limits.maxHtmlBytes)
                    } catch (_: BodyTooLarge) {
                        return@withContext failure(
                            "RESPONSE_TOO_LARGE",
                            "Body exceeds ${limits.maxHtmlBytes} bytes",
                            current,
                            value.code,
                        )
                    } catch (error: SocketTimeoutException) {
                        return@withContext failure("TIMEOUT", "Body read timed out: ${error.message}", current, value.code)
                    } catch (error: InterruptedIOException) {
                        currentCoroutineContext().ensureActive()
                        return@withContext failure("TIMEOUT", "Body read interrupted: ${error.message}", current, value.code)
                    } catch (error: IOException) {
                        currentCoroutineContext().ensureActive()
                        return@withContext failure("NETWORK_ERROR", error.message ?: "Body read failed", current, value.code)
                    }
                    val decoded = when (val result = WebHtmlDecoder.decode(bytes, contentTypeHeader)) {
                        is WebHtmlDecoder.Result.Success -> result.value
                        is WebHtmlDecoder.Result.Failure -> return@withContext failure(
                            result.code,
                            result.message,
                            current,
                            value.code,
                        )
                    }
                    return@withContext WebFetchResult.Success(
                        requestedUrl = url,
                        finalUrl = current.toString(),
                        status = value.code,
                        contentType = contentTypeHeader,
                        html = decoded.html,
                        encoding = decoded.encoding,
                        hadBom = decoded.hadBom,
                        ambiguousEncoding = decoded.ambiguous,
                        bytesRead = bytes.size,
                        redirects = redirects.toList(),
                        warnings = decoded.warnings,
                    )
                }
            } finally {
                cancellation?.dispose()
            }
        }
        failure("TOO_MANY_REDIRECTS", "More than ${limits.maxRedirects} redirects", current)
    }

    private fun cancel(future: Future<*>, call: okhttp3.Call) {
        future.cancel(true)
        call.cancel()
        (callExecutor as? ThreadPoolExecutor)?.purge()
    }

    private fun failureFrom(error: Throwable, url: HttpUrl): WebFetchResult.Failure = when (error) {
        is SocketTimeoutException -> failure("TIMEOUT", error.message ?: "Request timed out", url)
        is InterruptedIOException -> failure("TIMEOUT", error.message ?: "Request interrupted", url)
        is UnknownHostException -> {
            val blocked = error.message?.contains("Blocked", ignoreCase = true) == true
            failure(
                if (blocked) "DNS_BLOCKED" else "DNS_FAILED",
                error.message ?: "Host could not be resolved",
                url,
            )
        }
        is ProtocolException -> {
            if (error.message?.contains("407") == true ||
                error.message?.contains("HTTP_PROXY_AUTH", ignoreCase = true) == true
            ) {
                failure("ACCESS_BLOCKED", "Server refused access with HTTP 407", url, 407)
            } else {
                failure("NETWORK_ERROR", error.message ?: "Network protocol error", url)
            }
        }
        is SSLException -> failure("TLS_ERROR", error.message ?: "TLS handshake failed", url)
        is IOException -> failure("NETWORK_ERROR", error.message ?: "Network request failed", url)
        else -> failure("NETWORK_ERROR", error.message ?: "Network request failed", url)
    }

    private fun failure(
        code: String,
        message: String,
        url: HttpUrl,
        status: Int? = null,
    ): WebFetchResult.Failure =
        WebFetchResult.Failure(WebError(code, message, url.toString(), status))

    companion object {
        private val defaultCallExecutor = ThreadPoolExecutor(
            4,
            4,
            0,
            TimeUnit.MILLISECONDS,
            ArrayBlockingQueue(8),
            { runnable -> Thread(runnable, "poc05c-http").apply { isDaemon = true } },
            ThreadPoolExecutor.AbortPolicy(),
        )
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
        private val ACCESS_BLOCKED_CODES = setOf(401, 402, 403, 407, 429, 451)
        private val ALLOWED_MEDIA_TYPES = setOf("text/html", "application/xhtml+xml")

        fun defaultClient(limits: WebFetchLimits = WebFetchLimits()): OkHttpClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .cookieJar(CookieJar.NO_COOKIES)
            .proxy(Proxy.NO_PROXY)
            .dns(PublicDns())
            .connectTimeout(limits.connectTimeoutMillis, TimeUnit.MILLISECONDS)
            .readTimeout(limits.readTimeoutMillis, TimeUnit.MILLISECONDS)
            .callTimeout(limits.callTimeoutMillis, TimeUnit.MILLISECONDS)
            .build()
    }
}

private class BodyTooLarge : IOException("Body exceeds limit")

private fun readBounded(input: InputStream, maxBytes: Int): ByteArray {
    val output = ByteArrayOutputStream(minOf(maxBytes, 64 * 1024))
    val buffer = ByteArray(16 * 1024)
    var total = 0
    input.use { stream ->
        while (true) {
            val read = stream.read(buffer)
            if (read < 0) break
            total += read
            if (total > maxBytes) throw BodyTooLarge()
            output.write(buffer, 0, read)
        }
    }
    return output.toByteArray()
}
