package net.awkay.spanishreader.poc05d.llm

import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate

const val FAKE_KEY = "sk-poc05d-fake-key-not-a-real-secret"
const val MOCK_HOST = "mock.example"

class LlmTestServer : AutoCloseable {
    private val held = HeldCertificate.Builder()
        .addSubjectAlternativeName(MOCK_HOST)
        .build()
    private val serverCertificates = HandshakeCertificates.Builder()
        .heldCertificate(held)
        .build()
    private val clientCertificates = HandshakeCertificates.Builder()
        .addTrustedCertificate(held.certificate)
        .build()

    val server = MockWebServer().apply {
        useHttps(serverCertificates.sslSocketFactory())
        start()
    }

    val client: OkHttpClient = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .dns(object : Dns {
            override fun lookup(hostname: String) = listOf(java.net.InetAddress.getByName("127.0.0.1"))
        })
        .sslSocketFactory(clientCertificates.sslSocketFactory(), clientCertificates.trustManager)
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .build()

    fun clientTrusting(vararg others: LlmTestServer): OkHttpClient {
        val trust = HandshakeCertificates.Builder()
            .addTrustedCertificate(held.certificate)
        others.forEach { trust.addTrustedCertificate(it.held.certificate) }
        val certificates = trust.build()
        return client.newBuilder()
            .sslSocketFactory(certificates.sslSocketFactory(), certificates.trustManager)
            .build()
    }

    fun baseUrl(path: String = "/v1"): String =
        server.url(path).newBuilder().host(MOCK_HOST).build().toString()

    fun connection(
        provider: LlmProviderId = LlmProviderId.DEEPSEEK,
        model: String = "mock-model-1",
        baseUrl: String = baseUrl(),
        maxRetries: Int = 0,
        timeoutMillis: Long = 3_000,
        maxResponseBytes: Int = 256 * 1024,
        appTitle: String? = "Reader Huider",
        appReferer: String? = null,
    ): LlmConnection = LlmConnection(
        id = "test-connection",
        provider = provider,
        baseUrl = baseUrl,
        model = model,
        maxRetries = maxRetries,
        timeoutMillis = timeoutMillis,
        maxResponseBytes = maxResponseBytes,
        appTitle = appTitle,
        appReferer = appReferer,
    )

    fun enqueue(
        content: String,
        model: String = "mock-model-1",
        finishReason: String? = null,
        usage: JsonObject? = null,
        status: Int = 200,
    ) {
        server.enqueue(
            MockResponse.Builder()
                .code(status)
                .addHeader("Content-Type", "application/json")
                .body(chatBody(content, model, finishReason, usage))
                .build(),
        )
    }

    fun enqueueError(status: Int, message: String, retryAfter: String? = null) {
        server.enqueue(
            MockResponse.Builder()
                .code(status)
                .addHeader("Content-Type", "application/json")
                .apply { retryAfter?.let { addHeader("Retry-After", it) } }
                .body("""{"error":{"message":${JsonPrimitive(message)}}}""")
                .build(),
        )
    }

    fun enqueueRaw(status: Int, contentType: String, body: String) {
        server.enqueue(
            MockResponse.Builder()
                .code(status)
                .addHeader("Content-Type", contentType)
                .body(body)
                .build(),
        )
    }

    fun requestBody(): JsonObject =
        Json.parseToJsonElement(server.takeRequest().body!!.utf8()) as JsonObject

    override fun close() = server.close()

    companion object {
        fun chatBody(
            content: String,
            model: String = "mock-model-1",
            finishReason: String? = null,
            usage: JsonObject? = null,
        ): String = buildJsonObject {
            put("id", "resp-poc05d")
            put("model", model)
            put("choices", buildJsonArray {
                add(buildJsonObject {
                    put("finish_reason", finishReason)
                    put("message", buildJsonObject {
                        put("role", "assistant")
                        put("content", content)
                    })
                })
            })
            if (usage != null) put("usage", usage)
        }.toString()

        fun usage(prompt: Int? = 11, completion: Int? = 7, total: Int? = 18, cost: Double? = null): JsonObject =
            buildJsonObject {
                prompt?.let { put("prompt_tokens", it) }
                completion?.let { put("completion_tokens", it) }
                total?.let { put("total_tokens", it) }
                cost?.let { put("cost", it) }
            }

        fun credentials(key: String? = FAKE_KEY): LlmCredentialProvider =
            LlmCredentialProvider { key }
    }
}
