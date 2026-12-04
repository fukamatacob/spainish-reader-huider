package net.awkay.spanishreader.integration.lcengine

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.util.Base64
import kotlinx.coroutines.runBlocking
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * Captures the intermediates of the one Reader request that actually extended.
 *
 * <p>The capture is taken from the request the Reader already ran: the engine
 * offers its own intermediates through a diagnostics sink, so no second
 * inference, tokenization or session run happens. The capture includes the
 * routing decisions and pairs needed for a same-intermediate JVM comparison.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class AnchoredSameIntermediateCaptureTest {

    private val application: android.app.Application
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun captureTheExtendedRequestIntermediates() = runBlocking {
        val inputs = readSemdevInputs() ?: run {
            record("CAPTURE", "INCOMPLETE: local SEMDEV-03 inputs are absent")
            return@runBlocking
        }
        val runtime = net.awkay.spanishreader.integration.AnchoredProcessRuntime.runtime {
            net.awkay.spanishreader.integration.EngineAnchoredRuntime(application)
        } ?: run {
            record("CAPTURE", "INCOMPLETE: the runtime is released")
            return@runBlocking
        }
        val adapterRuntime = runtime
        (adapterRuntime as? net.awkay.spanishreader.integration.EngineAnchoredRuntime)
            ?.prepare()

        val engine = AnchoredEngine.obtain(application)
        val captured = ArrayList<Pair<String, AnchoredEngine.Intermediates>>()
        engine.intermediateSink = { intermediates ->
            // The sink fires for every request; the caller pairs it with the case
            // it just submitted, in order.
            captured += currentCase to intermediates
        }
        try {
            for (case in inputs) {
                currentCase = case.id
                val adapter = net.awkay.spanishreader.integration.AnchoredLanguageCoreAdapter(
                    adapterRuntime)
                val request = requestFor(case) ?: run {
                    record("CAPTURE", "${case.id}: INCOMPLETE: request rejected by the factory")
                    continue
                }
                adapter.analyzeValidated(request)
            }
        } finally {
            engine.intermediateSink = null
        }

        for ((id, value) in captured) {
            if (!value.changedPrimary) {
                record("CAPTURE", "$id: not extended, no capture needed")
                continue
            }
            write(id, value)
            record("CAPTURE", "$id: extended, intermediates captured")
        }
    }

    @Volatile
    private var currentCase: String = ""

    private data class Input(
        val id: String,
        val sentence: String,
        val start: Int,
        val end: Int,
        val surface: String,
        val sha: String,
    )

    private fun readSemdevInputs(): List<Input>? {
        val file = File(application.filesDir, "semdev03-inputs.tsv")
        if (!file.isFile) return null
        val inputs = file.readLines().filter { it.isNotBlank() }.mapNotNull { line ->
            val parts = line.split('\t')
            if (parts.size < 6) return@mapNotNull null
            Input(parts[0], parts[1], parts[2].toInt(), parts[3].toInt(), parts[4], parts[5])
        }
        return inputs.ifEmpty { null }
    }

    private fun requestFor(
        input: Input,
    ): net.awkay.spanishreader.integration.core.language.contract.LexicalLookupRequest? {
        val factory = net.awkay.spanishreader.integration.LexicalLookupRequestFactory(
            net.awkay.spanishreader.integration.ReaderDocumentIdentity(
                "smoke",
                net.awkay.spanishreader.integration.core.model.CanonicalHash.block(input.sentence),
                "0.2",
                1,
            ))
        val token = net.awkay.spanishreader.integration.core.reader.ReaderToken(
            index = 0,
            blockIndex = 0,
            startUtf16 = input.start,
            endUtf16 = input.end,
            text = input.surface,
            normalized = input.surface,
        )
        return factory.tapRequest("block", input.sentence, token, input.start)
    }

    private fun write(id: String, value: AnchoredEngine.Intermediates) {
        val out = StringBuilder()
        fun scalar(name: String, text: String) = out.append("S\t").append(name)
            .append('\t').append(b64(text)).append('\n')
        fun number(name: String, value: Long) = out.append("N\t").append(name)
            .append('\t').append(value).append('\n')

        scalar("case_id", id)
        scalar("mt", value.mt)
        scalar("baseline_status", value.baseline.status)
        scalar("baseline_surface", value.baseline.surface ?: "")
        number("baseline_start", value.baseline.start.toLong())
        number("baseline_end", value.baseline.end.toLong())
        scalar("android_status", value.status)
        scalar("android_surface", value.surface ?: "")
        number("android_start", value.start.toLong())
        number("android_end", value.end.toLong())
        number("android_attempted", if (value.attempted) 1 else 0)
        number("android_changed_primary", if (value.changedPrimary) 1 else 0)
        scalar("android_reason", value.reason ?: "")

        value.selectedIndices.forEachIndexed { index, entry ->
            number("selected[$index]", entry.toLong())
        }
        value.sourceBpeToWord.forEachIndexed { index, entry ->
            number("source_map[$index]", entry.toLong())
        }
        value.targetBpeToWord.forEachIndexed { index, entry ->
            number("target_map[$index]", entry.toLong())
        }
        value.pairs.forEachIndexed { index, pair ->
            number("pair[$index][0]", pair[0].toLong())
            number("pair[$index][1]", pair[1].toLong())
        }
        value.proposed.forEachIndexed { index, pair ->
            number("proposed[$index][0]", pair[0].toLong())
            number("proposed[$index][1]", pair[1].toLong())
        }
        value.eligible.forEachIndexed { index, entry ->
            number("eligible[$index]", entry.toLong())
        }
        value.admitted.forEachIndexed { index, entry ->
            number("admitted[$index]", entry.toLong())
        }
        value.component.forEachIndexed { index, entry ->
            number("component[$index]", entry.toLong())
        }
        value.candidatePairs.forEachIndexed { index, pair ->
            number("candidate_pair[$index][0]", pair[0].toLong())
            number("candidate_pair[$index][1]", pair[1].toLong())
        }
        value.similarity.forEachIndexed { row, cells ->
            cells.forEachIndexed { column, cell ->
                number("sim[$row][$column]", java.lang.Double.doubleToRawLongBits(cell))
            }
        }
        value.sourceTokens.forEachIndexed { index, token ->
            number("source_token[$index].index", token.index.toLong())
            scalar("source_token[$index].surface", token.surface)
            number("source_token[$index].start", token.start.toLong())
            number("source_token[$index].end", token.end.toLong())
            number("source_token[$index].lexical", if (token.lexical) 1 else 0)
        }
        value.targetTokens.forEachIndexed { index, token ->
            number("target_token[$index].index", token.index.toLong())
            scalar("target_token[$index].surface", token.surface)
            number("target_token[$index].start", token.start.toLong())
            number("target_token[$index].end", token.end.toLong())
            number("target_token[$index].lexical", if (token.lexical) 1 else 0)
        }
        number("source_count", value.sourceTokens.size.toLong())
        number("target_count", value.targetTokens.size.toLong())
        number("source_map_count", value.sourceBpeToWord.size.toLong())
        number("target_map_count", value.targetBpeToWord.size.toLong())
        number("pair_count", value.pairs.size.toLong())
        number("proposed_count", value.proposed.size.toLong())
        number("eligible_count", value.eligible.size.toLong())
        number("admitted_count", value.admitted.size.toLong())
        number("component_count", value.component.size.toLong())
        number("candidate_pair_count", value.candidatePairs.size.toLong())
        number("similarity_rows", value.similarity.size.toLong())
        number("similarity_columns", value.similarity.firstOrNull()?.size?.toLong() ?: 0)

        File(application.filesDir, "anchored-same-intermediate-$id.txt")
            .writeText(out.toString())
    }

    private fun b64(text: String): String =
        Base64.getEncoder().encodeToString(text.toByteArray(Charsets.UTF_8))

    private fun record(section: String, detail: String) {
        File(application.filesDir, "anchored-capture.txt").appendText("$section\t$detail\n")
    }
}
