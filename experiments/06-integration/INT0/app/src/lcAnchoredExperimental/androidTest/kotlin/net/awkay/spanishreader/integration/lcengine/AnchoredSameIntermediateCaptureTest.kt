package net.awkay.spanishreader.integration.lcengine

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.util.Base64
import kotlinx.coroutines.runBlocking
import net.awkay.spanishreader.diagnostic.NativeBergamot
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Captures the exact intermediates of one actually-extended case on the device.
 *
 * <p>The capture uses a line-oriented Base64 format so the paired JVM test can
 * read it without the Android {@code org.json} stub, which returns defaults in
 * unit tests. It records the identical similarity matrix (raw IEEE-754 bits),
 * both BPE-to-word maps and word pairs, so the JVM re-runs
 * {@link AnchoredCandidateRouting} on exactly the device inputs.
 */
@RunWith(AndroidJUnit4::class)
class AnchoredSameIntermediateCaptureTest {

    @Test
    fun captureTheExtendedCaseIntermediates() = runBlocking {
        val application = ApplicationProvider.getApplicationContext<android.app.Application>()
        val engine = AnchoredEngine.obtain(application)
        check(engine.ensureLoaded() == null) { "runtime must load" }

        // SD03-0012 was the case that actually extended on this device. Its input
        // is closed research data, so it is read from the local provisioned file
        // rather than being committed.
        val input = File(application.filesDir, "semdev03-inputs.tsv").readLines()
            .map { it.split('\t') }
            .firstOrNull { it.size == 3 && it[0] == "SD03-0012" }
            ?: error("local SD03-0012 input is absent")
        val sentence = input[1]
        val tap = sentence.indexOf(input[2])
        val selection = SourceSelection.select(loadInventory(application), sentence, tap, tap + 3)
        val sourceTokens = selection.tokens
        val selected = selection.selected
        val selectedIndices = selection.sourceIndices

        val translated = JSONObject(NativeBergamot.nativeTranslate(sentence))
        val mt = translated.getString("translation")
        val targetTokens = Tokenizer.tokenize(mt)
        val sourceWords = sourceTokens.map { it.surface }
        val targetWords = targetTokens.map { it.surface }

        val simAlign = SimAlign(
            File(engineAssetDir(application), "compacted-8layer-int8.onnx"),
            File(engineAssetDir(application), "vocab.txt"),
            4,
            null,
        )
        val aligned = try {
            simAlign.align(sourceWords, targetWords)
        } finally {
            simAlign.close()
        }
        val baseline = SimAlign.extractTargetSpan(mt, targetTokens, aligned.pairs,
            sourceWords.size, selectedIndices)
        val anchorTokens = sourceTokens.map {
            AnchoredTargetSpan.Token(it.index, it.surface, it.start, it.end, it.lexical)
        }
        val targetAnchors = targetTokens.map {
            AnchoredTargetSpan.Token(it.index, it.surface, it.start, it.end, it.lexical)
        }
        val routed = AnchoredCandidateRouting.compute(
            mt, anchorTokens, targetAnchors,
            AnchoredCandidateRouting.Inputs(selectedIndices, sourceWords.size, aligned.pairs,
                baseline, aligned.similarity, aligned.sourceBpeToWord, aligned.targetBpeToWord),
            AnchoredCandidateRouting.RecordedCandidate(baseline.status, baseline.reason, null,
                baseline.surface, baseline.start, baseline.end, aligned.pairs),
        )

        val out = StringBuilder()
        fun scalar(name: String, value: String) = out.append("S\t").append(name)
            .append('\t').append(b64(value)).append('\n')
        fun number(name: String, value: Long) = out.append("N\t").append(name)
            .append('\t').append(value).append('\n')

        scalar("case_id", "SD03-0012")
        scalar("mt", mt)
        scalar("baseline_status", baseline.status)
        scalar("baseline_surface", baseline.surface ?: "")
        number("baseline_start", baseline.start.toLong())
        number("baseline_end", baseline.end.toLong())
        scalar("android_status", routed.status)
        scalar("android_surface", routed.surface ?: "")
        number("android_start", routed.start.toLong())
        number("android_end", routed.end.toLong())
        number("android_changed_primary", if (routed.changedPrimary) 1 else 0)
        scalar("selection_status", selected.status)
        scalar("selected_surface", selected.surface)

        selectedIndices.forEachIndexed { index, value ->
            number("selected[$index]", value.toLong())
        }
        sourceBpeToWord(aligned.sourceBpeToWord).forEachIndexed { index, value ->
            number("source_map[$index]", value.toLong())
        }
        aligned.targetBpeToWord.forEachIndexed { index, value ->
            number("target_map[$index]", value.toLong())
        }
        aligned.pairs.forEachIndexed { index, pair ->
            number("pair[$index][0]", pair[0].toLong())
            number("pair[$index][1]", pair[1].toLong())
        }
        aligned.similarity.forEachIndexed { row, cells ->
            cells.forEachIndexed { column, cell ->
                number("sim[$row][$column]", java.lang.Double.doubleToRawLongBits(cell))
            }
        }
        sourceTokens.forEachIndexed { index, token ->
            number("source_token[$index].index", token.index.toLong())
            scalar("source_token[$index].surface", token.surface)
            number("source_token[$index].start", token.start.toLong())
            number("source_token[$index].end", token.end.toLong())
            number("source_token[$index].lexical", if (token.lexical) 1 else 0)
        }
        targetTokens.forEachIndexed { index, token ->
            number("target_token[$index].index", token.index.toLong())
            scalar("target_token[$index].surface", token.surface)
            number("target_token[$index].start", token.start.toLong())
            number("target_token[$index].end", token.end.toLong())
            number("target_token[$index].lexical", if (token.lexical) 1 else 0)
        }
        number("source_count", sourceWords.size.toLong())
        number("source_map_count", aligned.sourceBpeToWord.size.toLong())
        number("target_map_count", aligned.targetBpeToWord.size.toLong())
        number("pair_count", aligned.pairs.size.toLong())
        number("target_count", targetWords.size.toLong())
        number("similarity_rows", aligned.similarity.size.toLong())
        number("similarity_columns", aligned.similarity.firstOrNull()?.size?.toLong() ?: 0)

        File(application.filesDir, "anchored-same-intermediate.txt").writeText(out.toString())
    }

    private fun sourceBpeToWord(value: IntArray): IntArray = value

    private fun b64(value: String): String =
        Base64.getEncoder().encodeToString(value.toByteArray(Charsets.UTF_8))

    private fun loadInventory(application: android.app.Application): UInventory {
        val inventory = UInventory()
        File(engineAssetDir(application), "u_inventory.txt").inputStream().use { inventory.load(it) }
        return inventory
    }

    private fun engineAssetDir(application: android.app.Application): File =
        File(application.filesDir, "lc-anchored-assets")
}
