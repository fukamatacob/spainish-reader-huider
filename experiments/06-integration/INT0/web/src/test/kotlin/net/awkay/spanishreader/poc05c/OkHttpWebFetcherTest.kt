package net.awkay.spanishreader.poc05c

import java.net.InetAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import net.awkay.spanishreader.poc05c.web.OkHttpWebFetcher
import net.awkay.spanishreader.poc05c.web.WebFetchLimits
import net.awkay.spanishreader.poc05c.web.WebFetchResult
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class OkHttpWebFetcherTest {
    private lateinit var server: MockWebServer
    private lateinit var fetcher: OkHttpWebFetcher
    private lateinit var client: OkHttpClient
    private var maxHtmlBytes = 64 * 1024

    @Before
    fun setUp() {
        val held = HeldCertificate.Builder()
            .addSubjectAlternativeName("article.test")
            .build()
        val serverCertificates = HandshakeCertificates.Builder()
            .heldCertificate(held)
            .build()
        val clientCertificates = HandshakeCertificates.Builder()
            .addTrustedCertificate(held.certificate)
            .build()
        server = MockWebServer()
        server.useHttps(serverCertificates.sslSocketFactory())
        server.start()
        client = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> =
                    listOf(InetAddress.getByName("127.0.0.1"))
            })
            .sslSocketFactory(clientCertificates.sslSocketFactory(), clientCertificates.trustManager)
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.SECONDS)
            .build()
        fetcher = OkHttpWebFetcher(
            client = client,
            limits = WebFetchLimits(maxHtmlBytes = maxHtmlBytes, maxRedirects = 3),
        )
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun articleUrl(path: String = "/articulo"): String =
        server.url(path).newBuilder().host("article.test").build().toString()

    @Test
    fun httpsHtmlIsFetchedWithHeadersAndNoCookies() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "text/html; charset=utf-8")
                .addHeader("Set-Cookie", "session=should-not-stick")
                .body("<html><body><article><h1>Hola</h1><p>Texto</p></article></body></html>")
                .build(),
        )
        val result = fetcher.fetch(articleUrl())
        assertTrue(result.toString(), result is WebFetchResult.Success)
        val success = result as WebFetchResult.Success
        assertEquals(200, success.status)
        assertTrue(success.html.contains("Hola"))
        assertTrue(success.redirects.isEmpty())
        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertTrue(request.headers["User-Agent"].orEmpty().contains("ReaderHuider"))
        assertEquals(null, request.headers["Cookie"])
    }

    @Test
    fun redirectsAreFollowedOnlyAfterRevalidation() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .code(302)
                .addHeader("Location", "/final")
                .build(),
        )
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "text/html; charset=utf-8")
                .body("<html><body><article><h1>Final</h1><p>Texto</p></article></body></html>")
                .build(),
        )
        val result = fetcher.fetch(articleUrl())
        assertTrue(result is WebFetchResult.Success)
        val success = result as WebFetchResult.Success
        assertTrue(success.finalUrl.endsWith("/final"))
        assertEquals(1, success.redirects.size)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun httpRedirectIsRejectedWithoutSecondRequest() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .code(302)
                .addHeader("Location", "http://article.test/plain")
                .build(),
        )
        val result = fetcher.fetch(articleUrl())
        assertTrue(result is WebFetchResult.Failure)
        assertEquals("HTTPS_REQUIRED", (result as WebFetchResult.Failure).error.code)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun redirectLoopIsBounded() = runBlocking {
        repeat(4) {
            server.enqueue(
                MockResponse.Builder()
                    .code(302)
                    .addHeader("Location", "/loop")
                    .build(),
            )
        }
        val result = fetcher.fetch(articleUrl())
        assertTrue(result is WebFetchResult.Failure)
        assertEquals("TOO_MANY_REDIRECTS", (result as WebFetchResult.Failure).error.code)
    }

    @Test
    fun blockedStatusIsNotRetried() = runBlocking {
        server.enqueue(MockResponse.Builder().code(403).body("blocked").build())
        val result = fetcher.fetch(articleUrl())
        assertTrue(result is WebFetchResult.Failure)
        assertEquals("ACCESS_BLOCKED", (result as WebFetchResult.Failure).error.code)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun proxyAuthStatusIsTypedAsBlocked() = runBlocking {
        server.enqueue(MockResponse.Builder().code(407).body("proxy auth").build())
        val result = fetcher.fetch(articleUrl())
        assertTrue(result.toString(), result is WebFetchResult.Failure)
        assertEquals("ACCESS_BLOCKED", (result as WebFetchResult.Failure).error.code)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun totalBudgetCoversAllRedirectHops() = runBlocking {
        repeat(4) {
            server.enqueue(
                MockResponse.Builder()
                    .code(302)
                    .addHeader("Location", "/loop")
                    .headersDelay(350, TimeUnit.MILLISECONDS)
                    .build(),
            )
        }
        val boundedFetcher = OkHttpWebFetcher(
            client = client,
            limits = WebFetchLimits(maxRedirects = 5, callTimeoutMillis = 900),
        )
        val result = boundedFetcher.fetch(articleUrl())
        assertTrue(result is WebFetchResult.Failure)
        assertEquals("TIMEOUT", (result as WebFetchResult.Failure).error.code)
    }

    @Test
    fun delayedBodyIsTypedAsTimeout() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "text/html; charset=utf-8")
                .body("<html><body><article><h1>Hola</h1><p>Texto</p></article></body></html>")
                .bodyDelay(650, TimeUnit.MILLISECONDS)
                .build(),
        )
        val slowClient = client.newBuilder()
            .readTimeout(200, TimeUnit.MILLISECONDS)
            .build()
        val slowFetcher = OkHttpWebFetcher(
            client = slowClient,
            limits = WebFetchLimits(callTimeoutMillis = 5_000),
        )
        val result = slowFetcher.fetch(articleUrl())
        assertTrue(result.toString(), result is WebFetchResult.Failure)
        assertEquals("TIMEOUT", (result as WebFetchResult.Failure).error.code)
    }

    @Test
    fun coroutineCancellationCancelsTheCall() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "text/html; charset=utf-8")
                .body("<html><body><article><h1>Hola</h1><p>Texto</p></article></body></html>")
                .headersDelay(2, TimeUnit.SECONDS)
                .build(),
        )
        val deferred = async { fetcher.fetch(articleUrl()) }
        delay(100)
        deferred.cancelAndJoin()
        assertTrue(deferred.isCancelled)
    }

    @Test
    fun slowDnsDoesNotExceedFetchBudget() = runBlocking {
        val slowClient = client.newBuilder()
            .dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> {
                    Thread.sleep(1_100)
                    return listOf(InetAddress.getByName("127.0.0.1"))
                }
            })
            .build()
        val bounded = OkHttpWebFetcher(
            client = slowClient,
            limits = WebFetchLimits(callTimeoutMillis = 350),
        )
        val started = System.nanoTime()
        val result = bounded.fetch(articleUrl())
        val elapsedMillis = (System.nanoTime() - started) / 1_000_000
        assertTrue(result.toString(), result is WebFetchResult.Failure)
        assertEquals("TIMEOUT", (result as WebFetchResult.Failure).error.code)
        assertTrue("elapsed=$elapsedMillis", elapsedMillis < 900)
    }

    @Test
    fun saturatedCallPoolReturnsTypedFailure() = runBlocking {
        val pool = ThreadPoolExecutor(
            1,
            1,
            0,
            TimeUnit.MILLISECONDS,
            SynchronousQueue(),
            ThreadPoolExecutor.AbortPolicy(),
        )
        val release = CountDownLatch(1)
        pool.execute { release.await() }
        try {
            val bounded = OkHttpWebFetcher(
                client = client,
                limits = WebFetchLimits(callTimeoutMillis = 2_000),
                callExecutor = pool,
            )
            val result = bounded.fetch(articleUrl())
            assertTrue(result.toString(), result is WebFetchResult.Failure)
            assertEquals("NETWORK_BUSY", (result as WebFetchResult.Failure).error.code)
        } finally {
            release.countDown()
            pool.shutdownNow()
        }
    }

    @Test
    fun nonHtmlContentIsRejected() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "application/json")
                .body("{}")
                .build(),
        )
        val result = fetcher.fetch(articleUrl())
        assertTrue(result is WebFetchResult.Failure)
        assertEquals("UNSUPPORTED_CONTENT_TYPE", (result as WebFetchResult.Failure).error.code)
    }

    @Test
    fun partialAndDeltaResponsesAreRejectedWithoutRetry() = runBlocking {
        for (status in listOf(206, 226)) {
            server.enqueue(MockResponse.Builder().code(status).addHeader("Content-Type", "text/html")
                .body("<article>Incomplete article.</article>").build())
            val result = fetcher.fetch(articleUrl()) as WebFetchResult.Failure
            assertEquals("INCOMPLETE_ARTICLE", result.error.code)
            assertEquals(status, result.error.httpStatus)
        }
        assertEquals(2, server.requestCount)
    }

    @Test
    fun bodyLimitUsesActualBytes() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "text/html; charset=utf-8")
                .body("<html><body>" + "x".repeat(maxHtmlBytes) + "</body></html>")
                .build(),
        )
        val result = fetcher.fetch(articleUrl())
        assertTrue(result is WebFetchResult.Failure)
        assertEquals("RESPONSE_TOO_LARGE", (result as WebFetchResult.Failure).error.code)
    }

    @Test
    fun windows1252CharsetIsDecodedAsDeclared() = runBlocking {
        val html = "<html><body><article><h1>Espa\u00f1a</h1><p>Ni\u00f1o</p></article></body></html>"
        val bytes = html.toByteArray(charset("windows-1252"))
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "text/html; charset=windows-1252")
                .body(Buffer().write(bytes))
                .build(),
        )
        val result = fetcher.fetch(articleUrl())
        assertTrue(result is WebFetchResult.Success)
        val success = result as WebFetchResult.Success
        assertTrue(success.html.contains("España"))
        assertTrue(success.html.contains("Niño"))
    }
}
