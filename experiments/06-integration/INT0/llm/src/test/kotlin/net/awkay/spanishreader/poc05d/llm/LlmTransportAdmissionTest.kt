package net.awkay.spanishreader.poc05d.llm

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class LlmTransportAdmissionTest {
    private val request = TranslateSentenceRequest("La niña tenía una ventana abierta.")
    private val connection = LlmConnection("test", LlmProviderId.DEEPSEEK,
        "https://api.deepseek.example", "synthetic-model", maxRetries = 0)
    private val offline = LlmError.Network("no internet connection")
    private var online = true
    private var now = 0L
    private var calls = 0
    private var checks = 0
    private var credential: String? = "synthetic-credential-a"
    private val good = LlmHttpResponse(200, LlmTestServer.chatBody("The window was open."), "application/json", null, null)

    private fun service(response: suspend () -> LlmHttpResponse): LlmService {
        val client = LlmClient(
            mapOf(connection.id to connection), LlmCredentialProvider { credential },
            object : LlmTransport {
                override suspend fun execute(request: LlmHttpRequest): LlmHttpResponse {
                    calls++
                    return response()
                }
            },
            beforeTransport = { checks++; if (online) null else offline },
        )
        return LlmService(client, clock = { now })
    }

    @Test
    fun diagnosticNeverReadsOrWritesReaderCache() = runBlocking {
        val content = """{"meaning":"bench","lemma":"banco","partOfSpeech":"noun","alternatives":[],"uncertainty":"CONFIDENT"}"""
        val endpoint = service {
            LlmHttpResponse(200, LlmTestServer.chatBody(content), "application/json", null, null)
        }
        val identical = ClarifyWordRequest("banco", "Me senté en un banco del parque.")
        assertTrue(endpoint.testConnection("test") is LlmResult.Success)
        assertTrue(endpoint.testConnection("test") is LlmResult.Success)
        assertEquals(2, calls)
        val reader = endpoint.clarifyWord("test", identical)
        assertTrue(reader is LlmResult.Success)
        assertEquals(3, calls)
        assertTrue(endpoint.testConnection("test") is LlmResult.Success)
        assertEquals(4, calls)
        assertSame(reader, endpoint.clarifyWord("test", identical))
        online = false
        assertEquals(offline, (endpoint.testConnection("test") as LlmResult.Failure).error)
        assertSame(reader, endpoint.clarifyWord("test", identical))
        assertEquals(4, calls)
    }

    @Test
    fun offlineWaiterAndCachedResultNeedNoNetworkCheckButExpiredAndDifferentRequestsDo() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val service = service { started.complete(Unit); finish.await(); good }
        val owner = async { service.translateSentence("test", request) }
        started.await()
        online = false
        val waiter = async(start = CoroutineStart.UNDISPATCHED) { service.translateSentence("test", request) }
        finish.complete(Unit)
        val success = owner.await()
        assertTrue(success is LlmResult.Success)
        assertSame(success, waiter.await())
        assertSame(success, service.translateSentence("test", request))
        assertEquals(1, checks)
        assertEquals(1, calls)

        assertEquals(offline, (service.translateSentence("test",
            TranslateSentenceRequest("Otra oración.")) as LlmResult.Failure).error)
        assertEquals(offline, (service.clarifyWord("test",
            ClarifyWordRequest("ventana", request.sentence)) as LlmResult.Failure).error)
        now = 300_001L
        assertEquals(offline, (service.translateSentence("test", request) as LlmResult.Failure).error)
        assertEquals(4, checks)
        assertEquals(1, calls)
    }

    @Test
    fun invocationValidationAndCurrentCredentialAreRequiredEvenForExistingCache() = runBlocking {
        val service = service { good }
        assertTrue(service.translateSentence("test", request, LlmInvocationOrigin.BACKGROUND).let {
            it is LlmResult.Failure && it.error is LlmError.PolicyBlocked
        })
        assertTrue(service.translateSentence("test", TranslateSentenceRequest(" ")).let {
            it is LlmResult.Failure && it.error is LlmError.InvalidRequest
        })
        assertEquals(0, checks)
        assertTrue(service.translateSentence("test", request) is LlmResult.Success)
        online = false
        credential = null
        assertEquals(LlmError.NotConfigured, (service.translateSentence("test", request) as LlmResult.Failure).error)
        assertEquals(1, checks)
        credential = "synthetic-credential-b"
        assertEquals(offline, (service.translateSentence("test", request) as LlmResult.Failure).error)
        assertEquals(1, calls)
    }

    @Test
    fun providerErrorsTimeoutAndInvalidEnvelopeAreNeverCachedAndRetrySucceeds() = runBlocking {
        val service = service {
            when (calls) {
                1 -> good.copy(status = 429)
                2 -> good.copy(status = 500)
                3 -> throw LlmTransportException(LlmError.Timeout)
                4 -> good.copy(body = "not valid JSON")
                else -> good
            }
        }
        val errors = (1..4).map { (service.translateSentence("test", request) as LlmResult.Failure).error }
        assertTrue(errors[0] is LlmError.RateLimited)
        assertEquals(500, (errors[1] as LlmError.Http).status)
        assertEquals(LlmError.Timeout, errors[2])
        val success = service.translateSentence("test", request)
        assertTrue(success is LlmResult.Success)
        online = false
        assertSame(success, service.translateSentence("test", request))
        assertEquals(5, calls)
        assertEquals(5, checks)
    }
}
