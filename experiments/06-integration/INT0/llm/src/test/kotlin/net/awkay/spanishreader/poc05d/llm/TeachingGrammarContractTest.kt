package net.awkay.spanishreader.poc05d.llm

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class TeachingGrammarContractTest {
    private val request = TeachingGrammarRequest("Dímelo cuando hablábamos con las amigas blancas.", 14, 24)
    private fun segment(first: Int, last: Int, text: String) =
        """{"first":$first,"last":$last,"text":${JsonPrimitive(text)}}"""
    private fun part(role: String, vararg refs: String) =
        """{"role":"$role","segments":[${refs.joinToString()}]}"""
    private fun card(kind: String, vararg parts: String, fields: String = "") =
        """{"kind":"$kind","parts":[${parts.joinToString()}],"explanation":"A short explanation."$fields}"""
    private fun response(vararg cards: String, selected: TeachingGrammarRequest = request) =
        """{"version":"2.0","sentence":${JsonPrimitive(selected.sentence)},"focusStart":${selected.focusStart},
            "focusEnd":${selected.focusEnd},"explanation":"A concise explanation.","uncertainty":"CONFIDENT",
            "cards":[${cards.joinToString()}]}"""

    private val formation = card("WORD_FORMATION", part("STEM", segment(3, 3, "habl")),
        part("ENDING", segment(3, 3, "ábamos")), fields = ""","formation":"INFLECTION"""")

    @Test fun allSixRenderModelsKeepVerifiedSource() {
        val clitic = card("CLITIC_BREAKDOWN", part("VERB", segment(1, 1, "Dí")),
            part("INDIRECT", segment(1, 1, "me")), part("DIRECT", segment(1, 1, "lo")))
        val agreement = card("AGREEMENT", part("PARTICIPANT", segment(5, 5, "las")),
            part("PARTICIPANT", segment(6, 6, "amigas")), part("PARTICIPANT", segment(7, 7, "blancas")),
            fields = ""","features":["FEMININE","PLURAL"]""")
        val syntax = card("SYNTAX", part("VERB", segment(3, 3, "hablábamos")),
            part("ADJUNCT", segment(4, 7, "con las amigas blancas")),
            fields = ""","inferredSubject":"we"""")
        val tense = card("TENSE_TIMELINE", part("BACKGROUND", segment(3, 3, "hablábamos")),
            fields = ""","relation":"UNKNOWN"""")
        val expression = card("EXPRESSION", part("EXPRESSION", segment(1, 1, "Dímelo")),
            part("PART", segment(1, 1, "lo")), fields = ""","meaning":"Tell me it in context."""")
        val parsed = TeachingGrammarContract.parse(response(formation, clitic, agreement, syntax, tense, expression), request)
        assertEquals(GrammarKind.entries, parsed.cards.map { it.kind })
        assertEquals("hablábamos", parsed.focus)
        assertEquals(listOf("Dí", "me", "lo"), parsed.cards[1].parts.map { it.surface })
        assertEquals("con las amigas blancas", parsed.cards[3].parts.last().surface)
        assertEquals("we", parsed.cards[3].inferredSubject)
    }

    @Test fun invalidShapesFailClosedAndUncertaintySuppressesRelations() {
        val valid = response(formation)
        val invalid = listOf(
            "{", valid.replace("2.0", "9.0"), valid.replace("WORD_FORMATION", "UNKNOWN_LAYOUT"),
            response(formation, formation), valid.replace("\"first\":3", "\"first\":0"),
            valid.replace("ábamos\"", "amos\""), valid.replace("habl\"", "abl\""),
            valid.replace("A short explanation.", "<h1>markup</h1>"),
            valid.replace("14,", "13,"),
            response(card("TENSE_TIMELINE", part("EVENT", segment(1, 1, "Dímelo")),
                fields = ""","relation":"BEFORE"""")),
            response(card("AGREEMENT", part("PARTICIPANT", segment(5, 5, "las")),
                part("PARTICIPANT", segment(6, 6, "amigas")),
                fields = ""","features":["FEMININE","MASCULINE"]""")),
            valid + " ".repeat(48_001),
        )
        invalid.forEach { assertFailsWith<LlmParseException> { TeachingGrammarContract.parse(it, request) } }
        assertTrue(TeachingGrammarContract.parse(response(), request).cards.isEmpty())
        assertTrue(TeachingGrammarContract.parse(valid.replace("CONFIDENT", "UNCERTAIN"), request).cards.isEmpty())
        assertTrue(TeachingGrammarRequest("😀 Ahora", 1, 2).problems().isNotEmpty())
        assertTrue(TeachingGrammarRequest("a".repeat(2001), 0, 1).problems().isNotEmpty())
    }

    @Test fun rejectionDiagnosticsIdentifyExactSourceAndMissingCardFields() {
        fun reason(raw: String): String {
            val error = assertFailsWith<LlmParseException> { TeachingGrammarContract.parse(raw, request) }
            return assertIs<LlmError.MalformedResponse>(error.error).reason
        }
        assertEquals("GRAMMAR_JSON", reason("{"))
        assertEquals("GRAMMAR_IDENTITY", reason(response().replace("2.0", "9.0")))
        assertEquals("GRAMMAR_ALL_CARDS_REJECTED[WORD_FORMATION:GRAMMAR_ANCHOR_TEXT]",
            reason(response(formation.replace("habl\"", "Habl\""))))
        assertEquals("GRAMMAR_ALL_CARDS_REJECTED[WORD_FORMATION:GRAMMAR_FIELD_SHAPE]",
            reason(response(formation.replace("A short explanation.", ""))))
    }

    @Test fun invalidIndependentCardIsOmittedWithPartialNotice() {
        val invalidAgreement = card("AGREEMENT", part("PARTICIPANT", segment(3, 3, "hablábamos")),
            fields = ""","features":["FIRST","PLURAL"]""")
        val parsed = TeachingGrammarContract.parse(response(formation, invalidAgreement), request)
        assertTrue(parsed.partial)
        assertEquals(listOf(GrammarKind.WORD_FORMATION), parsed.cards.map { it.kind })
    }

    @Test fun explicitNullOmissionDoesNotRelaxRequiredFields() {
        val clitic = card("CLITIC_BREAKDOWN", part("VERB", segment(1, 1, "Dí")),
            part("INDIRECT", segment(1, 1, "me")), part("DIRECT", segment(1, 1, "lo")),
            fields = ""","formation":null,"rule":null""")
        assertEquals(GrammarKind.CLITIC_BREAKDOWN, TeachingGrammarContract.parse(response(clitic), request).cards.single().kind)
        assertFailsWith<LlmParseException> {
            TeachingGrammarContract.parse(response(formation.replace(JsonPrimitive("INFLECTION").toString(), "null")), request)
        }
    }

    @Test fun validatesRepeatedOccurrenceAndSeparatesV1AndV2Cache() = runBlocking {
        val first = TeachingGrammarRequest("Ana ve a Ana.", 0, 3)
        val second = first.copy(focusStart = 9, focusEnd = 12)
        val firstJson = response(selected = first)
        assertFailsWith<LlmParseException> { TeachingGrammarContract.parse(firstJson, second) }
        val payloads = mutableListOf<String>()
        val connection = LlmConnection("x", LlmProviderId.DEEPSEEK, "https://api.deepseek.com", "mock", maxRetries = 0)
        val transport = object : LlmTransport {
            override suspend fun execute(request: LlmHttpRequest): LlmHttpResponse {
                payloads.add(request.body)
                val content = when (payloads.size) {
                    1 -> firstJson
                    2 -> response(selected = second)
                    else -> """{"schemaVersion":"1.0","sentence":"Ana ve a Ana.","components":[
                        {"id":"a","type":"SUBJECT","startUtf16":0,"endUtf16":3,"label":"Subject","explanation":"Ana acts."}],
                        "uncertainty":"CONFIDENT"}"""
                }
                return LlmHttpResponse(200, """{"choices":[{"message":{"content":${JsonPrimitive(content)}}}]}""",
                    "application/json", null, null)
            }
        }
        val service = LlmService(LlmClient(mapOf("x" to connection), LlmCredentialProvider { "synthetic" }, transport))
        assertIs<LlmResult.Failure>(service.teachingGrammar("x", first, LlmInvocationOrigin.BACKGROUND))
        assertIs<LlmResult.Success<TeachingGrammarResponse>>(service.teachingGrammar("x", first))
        assertIs<LlmResult.Success<TeachingGrammarResponse>>(service.teachingGrammar("x", first))
        assertIs<LlmResult.Success<TeachingGrammarResponse>>(service.teachingGrammar("x", second))
        assertIs<LlmResult.Success<VisualGrammarResponse>>(service.visualGrammar("x", VisualGrammarRequest(first.sentence, "Ana")))
        assertEquals(3, payloads.size)
        assertTrue(payloads[1].contains("\\\"focusStart\\\":9"))
    }
}
