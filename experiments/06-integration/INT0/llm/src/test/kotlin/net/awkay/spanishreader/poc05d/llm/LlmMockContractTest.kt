package net.awkay.spanishreader.poc05d.llm

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LlmMockContractTest {
    private lateinit var server: LlmTestServer

    @Before
    fun setUp() { server = LlmTestServer() }

    @After
    fun tearDown() { server.close() }

    private fun client(key: String? = FAKE_KEY): LlmClient =
        LlmClient(
            connections = mapOf(server.connection().id to server.connection()),
            credentials = LlmTestServer.credentials(key),
            transport = OkHttpLlmTransport(server.client),
            sleep = { },
        )

    @Test
    fun clarifyIsExplicitAndSendsTheSelectedSentence() = runBlocking {
        server.enqueue(
            """{"meaning":"ate (preterite of comer)","lemma":"comer","partOfSpeech":"verb",
               "alternatives":["ate"],"uncertainty":"CONFIDENT"}""",
        )
        val result = client().clarifyWord(
            "test-connection",
            ClarifyWordRequest(
                form = "comió",
                sentence = "El niño comió una manzana.",
                targetLanguage = "en",
                explanationLanguage = "en",
            ),
        )
        assertTrue(result.toString(), result is LlmResult.Success)
        val request = server.server.takeRequest()
        assertEquals("/v1/chat/completions", request.url.encodedPath)
        assertEquals("Bearer ${FAKE_KEY}", request.headers["Authorization"])
        val body = Json.parseToJsonElement(request.body!!.utf8()).jsonObject
        val messages = body["messages"]!!.jsonArray
        assertTrue(messages[1].jsonObject["content"]!!.jsonPrimitive.content.contains("El niño comió"))
        assertTrue(messages[1].jsonObject["content"]!!.jsonPrimitive.content.contains("comió"))
    }

    @Test
    fun missingKeyReturnsNotConfiguredWithoutHttp() = runBlocking {
        val result = client(key = null).clarifyWord(
            "test-connection",
            ClarifyWordRequest("comió", "El niño comió una manzana."),
        )
        assertTrue(result is LlmResult.Failure)
        assertEquals(LlmError.NotConfigured, (result as LlmResult.Failure).error)
        assertEquals(0, server.server.requestCount)
    }

    @Test
    fun diagnosticRejectsCleartextAndUntrustedTls() = runBlocking {
        val connection = server.connection()
        val cleartext = connection.copy(baseUrl = connection.baseUrl.replace("https:", "http:"))
        val defaultTls = OkHttpLlmTransport(OkHttpLlmTransport.defaultClient().newBuilder()
            .dns { listOf(java.net.InetAddress.getLoopbackAddress()) }
            .build())
        fun service(profile: LlmConnection) = LlmService(LlmClient(
            connections = mapOf(profile.id to profile),
            credentials = LlmTestServer.credentials(),
            transport = defaultTls,
        ))
        val clearFailure = service(cleartext).testConnection(cleartext.id) as LlmResult.Failure
        assertTrue(clearFailure.error is LlmError.InvalidConfig)
        assertEquals(0, clearFailure.attempts)
        val tlsFailure = service(connection).testConnection(connection.id) as LlmResult.Failure
        assertEquals(LlmError.Network("TLS failure"), tlsFailure.error)
        assertEquals(1, tlsFailure.attempts)
        assertEquals(0, server.server.requestCount)
    }

    @Test
    fun sentenceTranslationIsASeparateExplicitOperation() = runBlocking {
        server.enqueue("The child ate an apple.")
        val result = client().translateSentence(
            "test-connection",
            TranslateSentenceRequest("El niño comió una manzana."),
        )
        assertTrue(result is LlmResult.Success)
        assertEquals("The child ate an apple.", (result as LlmResult.Success).value.translation)
        val body = Json.parseToJsonElement(server.server.takeRequest().body!!.utf8()).jsonObject
        assertTrue(body["messages"]!!.jsonArray[1].jsonObject["content"]!!.jsonPrimitive.content.contains("El niño comió"))
    }
}
