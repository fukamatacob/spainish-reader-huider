package net.awkay.spanishreader.linguistic

import java.nio.file.Files
import java.nio.file.Path
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LinguisticBatchRunnerTest {
    @Test
    fun acceptsValidUtf16Offsets() {
        val cases = InputReader.parse(
            sequenceOf(
                """{"case_id":"c1","sentence":"El vino está frío.","target":"vino","token_start_utf16":3,"token_end_utf16":7}""",
            ),
        )
        assertEquals(1, cases.size)
        assertEquals("vino", cases.single().target)
        assertEquals(3, cases.single().startUtf16)
        assertEquals(7, cases.single().endUtf16)
    }

    @Test
    fun rejectsTargetSliceMismatch() {
        val error = runCatching {
            InputReader.parse(
                sequenceOf(
                    """{"case_id":"c1","sentence":"El vino está frío.","target":"vino","token_start_utf16":4,"token_end_utf16":8}""",
                ),
            )
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
        assertTrue(error!!.message!!.contains("does not match"))
    }

    @Test
    fun rejectsDuplicateCaseIds() {
        val error = runCatching {
            InputReader.parse(
                sequenceOf(
                    """{"case_id":"dup","sentence":"El vino.","target":"vino","token_start_utf16":3,"token_end_utf16":7}""",
                    """{"case_id":"dup","sentence":"Otro vino.","target":"vino","token_start_utf16":5,"token_end_utf16":9}""",
                ),
            )
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
        assertTrue(error!!.message!!.contains("duplicate case_id"))
    }

    @Test
    fun rejectsSurrogateSplit() {
        val error = runCatching {
            InputReader.parse(
                sequenceOf(
                    """{"case_id":"emoji","sentence":"😀 vino","target":"vino","token_start_utf16":1,"token_end_utf16":7}""",
                ),
            )
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
        assertTrue(error!!.message!!.contains("surrogate"))
    }

    @Test
    fun rejectsGoldFieldsInInput() {
        val error = runCatching {
            InputReader.parse(
                sequenceOf(
                    """{"case_id":"c1","sentence":"El vino.","target":"vino","token_start_utf16":3,"token_end_utf16":7,"expected_lemma_en":"wine"}""",
                ),
            )
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
        assertTrue(error!!.message!!.contains("gold fields"))
    }

    @Test
    fun runnerRejectsHeaderOnlyPack() {
        val dir = Files.createTempDirectory("linguistic-harness-empty-pack")
        try {
            val pack = write(dir.resolve("pack.tsv"), packHeader())
            val expressions = write(
                dir.resolve("expressions.tsv"),
                "expression	meaning	lemma	pos	source_id	source_version	license_id	source_key",
                "de repente	suddenly	repente	ADV	poc02	1	unresolved	expr1",
            )
            val forms = write(
                dir.resolve("forms.tsv"),
                "form	lemma	upos	pos	match	source_key",
                "vino	vino	NOUN	noun	exact	lex1",
            )
            val input = write(
                dir.resolve("input.jsonl"),
                """{"case_id":"c1","sentence":"Bebimos vino tinto.","target":"vino","token_start_utf16":8,"token_end_utf16":12}""",
            )
            val code = run(
                arrayOf(
                    "--pack", pack.toString(),
                    "--expressions", expressions.toString(),
                    "--forms", forms.toString(),
                    "--input", input.toString(),
                    "--output", dir.resolve("output.jsonl").toString(),
                    "--manifest", dir.resolve("manifest.json").toString(),
                ),
                java.io.PrintStream(java.io.ByteArrayOutputStream()),
                java.io.PrintStream(java.io.ByteArrayOutputStream()),
            )
            assertEquals(2, code)
            assertTrue(!Files.exists(dir.resolve("output.jsonl")))
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun runnerUsesProductionCoreAndWritesJsonl() {
        val dir = Files.createTempDirectory("linguistic-harness-test")
        try {
            val pack = write(
                dir.resolve("pack.tsv"),
                packHeader(),
                "m1\tvino\tvino\tNOUN\tNOUN\twine\t\t\t\t\t\tpoc02\t1\tunresolved",
            )
            val expressions = write(
                dir.resolve("expressions.tsv"),
                "expression\tmeaning\tlemma\tpos\tsource_id\tsource_version\tlicense_id\tsource_key",
                "de repente\tsuddenly\trepente\tADV\tpoc02\t1\tunresolved\texpr1",
            )
            val forms = write(
                dir.resolve("forms.tsv"),
                "form\tlemma\tupos\tpos\tmatch\tsource_key",
                "vino\tvino\tNOUN\tnoun\texact\tlex1",
            )
            val input = write(
                dir.resolve("input.jsonl"),
                """{"case_id":"c1","sentence":"Bebimos vino tinto.","target":"vino","token_start_utf16":8,"token_end_utf16":12,"dataset":"test"}""",
            )
            val output = dir.resolve("output.jsonl")
            val manifest = dir.resolve("manifest.json")
            val err = java.io.ByteArrayOutputStream()
            val code = run(
                arrayOf(
                    "--pack", pack.toString(),
                    "--expressions", expressions.toString(),
                    "--forms", forms.toString(),
                    "--input", input.toString(),
                    "--output", output.toString(),
                    "--manifest", manifest.toString(),
                    "--pack-version", "test-pack-1",
                    "--engine-commit", "test-commit",
                ),
                java.io.PrintStream(java.io.ByteArrayOutputStream()),
                java.io.PrintStream(err),
            )
            assertEquals(0, code)
            val line = Files.readString(output).trim()
            val json = Json.parseToJsonElement(line).jsonObject
            assertEquals("c1", json["case_id"]!!.jsonPrimitive.contentOrNull)
            assertEquals("RESOLVED", json["result"]!!.jsonPrimitive.contentOrNull)
            assertEquals("test-commit", json["engine"]!!.jsonObject["commit"]!!.jsonPrimitive.contentOrNull)
            assertEquals(
                "wine",
                json["selected"]!!.jsonObject["gloss"]!!.jsonPrimitive.contentOrNull,
            )
            val diagnostics = json["diagnostics"]!!.jsonObject
            assertEquals(
                "exact_form",
                diagnostics["retrieval_path"]!!.jsonPrimitive.contentOrNull,
            )
            assertEquals(
                "complete",
                diagnostics["trace_status"]!!.jsonPrimitive.contentOrNull,
            )
            assertEquals(
                "m1",
                diagnostics["selected_meaning_id"]!!.jsonPrimitive.contentOrNull,
            )
            val candidates = diagnostics["retrieved_candidates"] as JsonArray
            assertEquals(1, candidates.size)
            assertEquals(
                "m1",
                candidates.single().jsonObject["meaning_id"]!!.jsonPrimitive.contentOrNull,
            )
            assertEquals(
                "exact_form",
                candidates.single().jsonObject["stage"]!!.jsonPrimitive.contentOrNull,
            )
            assertEquals(
                "m1",
                (diagnostics["ranking_input_ids"] as JsonArray)
                    .single().jsonPrimitive.contentOrNull,
            )
            assertEquals(64, json["resources"]!!.jsonObject["pack"]!!.jsonObject["sha256"]!!.jsonPrimitive.contentOrNull!!.length)
            assertTrue(Files.exists(manifest))
            val manifestJson = Json.parseToJsonElement(Files.readString(manifest)).jsonObject
            assertTrue(Files.readString(manifest).contains("linguistic-harness-manifest-1"))
            val manifestCase = (manifestJson["input"]!!.jsonObject["cases"] as JsonArray)
                .single().jsonObject
            assertEquals(
                64,
                manifestCase["sentence_sha256"]!!.jsonPrimitive.contentOrNull!!.length,
            )
            assertTrue(err.toString().contains("cases=1"))
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun runnerFailsWhenFormIndexIsMissing() {
        val dir = Files.createTempDirectory("linguistic-harness-missing")
        try {
            val pack = write(
                dir.resolve("pack.tsv"),
                packHeader(),
                "m1\tvino\tvino\tNOUN\tNOUN\twine\t\t\t\t\t\tpoc02\t1\tunresolved",
            )
            val expressions = write(
                dir.resolve("expressions.tsv"),
                "expression\tmeaning\tlemma\tpos\tsource_id\tsource_version\tlicense_id\tsource_key",
                "de repente\tsuddenly\trepente\tADV\tpoc02\t1\tunresolved\texpr1",
            )
            val input = write(
                dir.resolve("input.jsonl"),
                """{"case_id":"c1","sentence":"Bebimos vino tinto.","target":"vino","token_start_utf16":8,"token_end_utf16":12}""",
            )
            val output = dir.resolve("output.jsonl")
            val code = run(
                arrayOf(
                    "--pack", pack.toString(),
                    "--expressions", expressions.toString(),
                    "--forms", dir.resolve("missing-forms.tsv").toString(),
                    "--input", input.toString(),
                    "--output", output.toString(),
                    "--manifest", dir.resolve("manifest.json").toString(),
                ),
                java.io.PrintStream(java.io.ByteArrayOutputStream()),
                java.io.PrintStream(java.io.ByteArrayOutputStream()),
            )
            assertEquals(2, code)
            assertTrue(!Files.exists(output))
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    private fun packHeader(): String =
        "meaning_id\tform\tlemma\tpos\tupos\ttranslation\tcontextual_translation\t" +
            "sense_label\tregion\tregister\ttags\tsource_id\tsource_version\tlicense_id"

    private fun write(path: Path, vararg lines: String): Path {
        Files.writeString(path, lines.joinToString("\n", postfix = "\n"))
        return path
    }
}
