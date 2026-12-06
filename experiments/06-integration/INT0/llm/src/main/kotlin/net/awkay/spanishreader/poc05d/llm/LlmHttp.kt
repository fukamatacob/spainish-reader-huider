package net.awkay.spanishreader.poc05d.llm

import java.io.IOException
import java.io.InterruptedIOException
import java.net.Proxy
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.Duration
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.MediaType.Companion.toMediaType
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Request passed to the mockable transport. [toString] never prints header values or the body. */
data class LlmHttpRequest(
    val url: String,
    val headers: Map<String, String>,
    val body: String,
    val timeoutMillis: Long,
    val maxResponseBytes: Int,
    val readTimeoutMillis: Long? = null,
) {
    override fun toString(): String =
        "LlmHttpRequest(url=$url, headerNames=${headers.keys.sorted()}, bodyChars=${body.length})"
}

data class LlmHttpResponse(
    val status: Int,
    val body: String,
    val contentType: String?,
    val retryAfter: String?,
    val requestId: String?,
) {
    override fun toString(): String =
        "LlmHttpResponse(status=$status, bodyChars=${body.length})"
}

class LlmTransportException(val error: LlmError) : Exception(error.message)

interface LlmTransport {
    suspend fun execute(request: LlmHttpRequest): LlmHttpResponse
}

/**
 * Real HTTP transport for the adapters. It is used only against a mock server in PoC 05D;
 * no vendor endpoint is contacted by tests.
 */
internal class OkHttpLlmTransport internal constructor(
    private val client: OkHttpClient,
) : LlmTransport {
    constructor() : this(defaultClient())

    override suspend fun execute(request: LlmHttpRequest): LlmHttpResponse {
        val httpRequest = try {
            Request.Builder()
                .url(request.url)
                .apply { request.headers.forEach { (name, value) -> header(name, value) } }
                .post(request.body.toRequestBody(JSON))
                .build()
        } catch (_: IllegalArgumentException) {
            throw LlmTransportException(LlmError.InvalidConfig("invalid HTTP request header or URL"))
        }
        val call = client.newBuilder()
            .addNetworkInterceptor(BlockTransportRetryInterceptor)
            .callTimeout(request.timeoutMillis, TimeUnit.MILLISECONDS)
            .apply {
                request.readTimeoutMillis?.let { readTimeout(it, TimeUnit.MILLISECONDS) }
            }
            .build()
            .newCall(httpRequest)
        return try {
            withTimeout(request.timeoutMillis) {
                await(call, request.maxResponseBytes)
            }
        } catch (error: TimeoutCancellationException) {
            call.cancel()
            if (!currentCoroutineContext().isActive) throw error
            throw LlmTransportException(LlmError.Timeout)
        } catch (error: LlmTransportException) {
            throw error
        } catch (error: IOException) {
            throw LlmTransportException(mapIoError(error))
        }
    }

    private suspend fun await(call: Call, maxResponseBytes: Int): LlmHttpResponse =
        suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (!continuation.isActive) return
                    if (e is BlockedTransportRetryException) {
                        continuation.resume(
                            LlmHttpResponse(
                                status = e.status,
                                body = "",
                                contentType = null,
                                retryAfter = e.retryAfter,
                                requestId = null,
                            )
                        )
                    } else {
                        continuation.resumeWithException(LlmTransportException(mapIoError(e)))
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    if (!continuation.isActive) {
                        response.close()
                        return
                    }
                    try {
                        val value = response.use {
                            val declaredLength = it.body.contentLength()
                            if (declaredLength > maxResponseBytes) {
                                throw LlmTransportException(LlmError.ResponseTooLarge(maxResponseBytes))
                            }
                            val bytes = readBounded(it.body.byteStream(), maxResponseBytes)
                            LlmHttpResponse(
                                status = it.code,
                                body = bytes.toString(Charsets.UTF_8),
                                contentType = it.header("Content-Type"),
                                retryAfter = it.header("Retry-After"),
                                requestId = it.header("x-request-id") ?: it.header("X-Request-Id"),
                            )
                        }
                        continuation.resume(value)
                    } catch (error: LlmTransportException) {
                        continuation.resumeWithException(error)
                    } catch (error: IOException) {
                        continuation.resumeWithException(LlmTransportException(mapIoError(error)))
                    } catch (error: Exception) {
                        continuation.resumeWithException(
                            LlmTransportException(LlmError.Network("response read failed"))
                        )
                    }
                }
            })
        }

    private fun mapIoError(error: IOException): LlmError = when (error) {
        is SocketTimeoutException -> LlmError.Timeout
        is InterruptedIOException -> LlmError.Timeout
        is UnknownHostException -> LlmError.Network("host resolution failed")
        is SSLException -> LlmError.Network("TLS failure")
        else -> LlmError.Network("connection failed")
    }

    companion object {
        internal fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .dns(LlmPublicDns())
            .cookieJar(CookieJar.NO_COOKIES)
            .proxy(Proxy.NO_PROXY)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()

        private val JSON = "application/json".toMediaType()
    }
}

/** Parses Retry-After as delta-seconds or an RFC 1123 HTTP date. */
internal fun parseRetryAfterMillis(value: String?, now: ZonedDateTime = ZonedDateTime.now()): Long? {
    val text = value?.trim().orEmpty()
    if (text.isEmpty()) return null
    text.toLongOrNull()?.let { seconds ->
        return (seconds.coerceIn(0, MAX_RETRY_AFTER_SECONDS) * 1_000L)
    }
    return try {
        Duration.between(now, ZonedDateTime.parse(text, DateTimeFormatter.RFC_1123_DATE_TIME))
            .toMillis()
            .coerceIn(0, MAX_RETRY_AFTER_MILLIS)
    } catch (_: Exception) {
        null
    }
}

private const val MAX_RETRY_AFTER_SECONDS = 30L
private const val MAX_RETRY_AFTER_MILLIS = 30_000L

internal class BlockedTransportRetryException(
    val status: Int,
    val retryAfter: String?,
) : IOException("transport retry blocked")

/**
 * OkHttp can transparently resend a POST after 503/Retry-After even with
 * retryOnConnectionFailure=false. Stop that response before the follow-up
 * interceptor sees it and let LlmClient own the bounded retry budget.
 */
internal object BlockTransportRetryInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())
        if (response.code == 503 || response.code == 429 || response.code == 421) {
            val status = response.code
            val retryAfter = response.header("Retry-After")
            response.close()
            throw BlockedTransportRetryException(status, retryAfter)
        }
        return response
    }
}

private class BodyTooLarge : IOException("body exceeds limit")

private fun readBounded(input: java.io.InputStream, maxBytes: Int): ByteArray {
    val output = java.io.ByteArrayOutputStream(minOf(maxBytes, 64 * 1024))
    val buffer = ByteArray(16 * 1024)
    var total = 0
    input.use { stream ->
        while (true) {
            val read = stream.read(buffer)
            if (read < 0) break
            total += read
            if (total > maxBytes) throw LlmTransportException(LlmError.ResponseTooLarge(maxBytes))
            output.write(buffer, 0, read)
        }
    }
    return output.toByteArray()
}
