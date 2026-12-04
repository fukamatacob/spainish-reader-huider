package net.awkay.spanishreader.integration.lcengine

import java.io.File
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Same-intermediate comparison for one case that actually extended on Android.
 *
 * <p>The device test writes the exact similarity matrix (raw IEEE-754 bits), both
 * BPE-to-word maps, the word pairs and the token lists it used. This JVM test
 * re-runs {@link AnchoredCandidateRouting} on precisely those inputs. If the
 * decision matches, the JVM and Android implementations decide identically on
 * identical intermediates, so any remaining difference is upstream numeric input
 * rather than the routing logic.
 *
 * <p>The capture is a local, text-bearing artifact; the test is skipped when it
 * is absent, as in a clean checkout.
 */
class AnchoredSameIntermediateTest {

    // Gradle runs unit tests with the module directory as the working directory.
    private val captureFile = File(
        "../artifacts/lc-reader-experimental-01/anchored-same-intermediate.txt")

    @Test
    fun theJvmDecidesTheSameOnTheAndroidIntermediates() {
        assumeTrue("the device capture is not present", captureFile.isFile)
        val capture = Capture(captureFile.readLines())

        val sourceCount = capture.int("source_count")
        val targetCount = capture.int("target_count")
        val rows = capture.int("similarity_rows")
        val columns = capture.int("similarity_columns")

        val selected = IntArray(numberCount(capture, "selected")) {
            capture.int("selected[$it]")
        }
        // A BPE map has one entry per subword piece, not per word.
        val sourceMap = IntArray(capture.int("source_map_count")) {
            capture.int("source_map[$it]")
        }
        val targetMap = IntArray(capture.int("target_map_count")) {
            capture.int("target_map[$it]")
        }
        val pairs = Array(capture.int("pair_count")) { index ->
            intArrayOf(capture.int("pair[$index][0]"), capture.int("pair[$index][1]"))
        }
        val similarity = Array(rows) { row ->
            DoubleArray(columns) { column ->
                java.lang.Double.longBitsToDouble(capture.long("sim[$row][$column]"))
            }
        }
        val sourceTokens = tokens(capture, "source_token", sourceCount)
        val targetTokens = tokens(capture, "target_token", targetCount)
        val targetWordTokens = targetTokens.map {
            Tokenizer.Token(it.index, it.surface, it.surface, it.start, it.end, it.lexical)
        }

        val mt = capture.string("mt")
        val baseline = SimAlign.extractTargetSpan(mt, targetWordTokens, pairs,
            sourceCount, selected)

        val routed = AnchoredCandidateRouting.compute(
            mt, sourceTokens, targetTokens,
            AnchoredCandidateRouting.Inputs(selected, sourceCount, pairs,
                baseline, similarity, sourceMap, targetMap),
            AnchoredCandidateRouting.RecordedCandidate(
                capture.string("baseline_status"),
                null,
                null,
                capture.string("baseline_surface").ifEmpty { null },
                capture.int("baseline_start"),
                capture.int("baseline_end"),
                pairs,
            ),
        )

        assertEquals("status must agree on identical intermediates",
            capture.string("android_status"), routed.status)
        assertEquals("the decided surface must agree",
            capture.string("android_surface").ifEmpty { null }, routed.surface)
        assertEquals("the decided start must agree",
            capture.int("android_start"), routed.start)
        assertEquals("the decided end must agree",
            capture.int("android_end"), routed.end)
        assertEquals("changedPrimary must agree",
            capture.int("android_changed_primary") == 1, routed.changedPrimary)
        assertTrue("this capture is an actually-extended case", routed.changedPrimary)
    }

    /** Counts scalar entries such as {@code selected[i]}. */
    private fun numberCount(capture: Capture, prefix: String): Int {
        var index = 0
        while (capture.intOrNull("$prefix[$index]") != null) index++
        return index
    }

    /** Pairs are stored as {@code pair[i][0]} / {@code pair[i][1]}. */
    private fun pairCount(capture: Capture): Int {
        var index = 0
        while (capture.intOrNull("pair[$index][0]") != null) index++
        return index
    }

    private fun tokens(capture: Capture, prefix: String, size: Int): List<AnchoredTargetSpan.Token> =
        (0 until size).map { index ->
            AnchoredTargetSpan.Token(
                capture.int("$prefix[$index].index"),
                capture.string("$prefix[$index].surface"),
                capture.int("$prefix[$index].start"),
                capture.int("$prefix[$index].end"),
                capture.int("$prefix[$index].lexical") == 1,
            )
        }

    /** Minimal reader for the line-oriented {@code S\\tname\\tbase64} format. */
    private class Capture(lines: List<String>) {
        private val scalars = HashMap<String, String>()
        private val numbers = HashMap<String, Long>()

        init {
            for (line in lines) {
                if (line.isEmpty()) continue
                val parts = line.split('\t')
                when (parts[0]) {
                    "S" -> scalars[parts[1]] = String(
                        Base64.getDecoder().decode(parts[2]), Charsets.UTF_8)
                    "N" -> numbers[parts[1]] = parts[2].toLong()
                }
            }
        }

        fun string(name: String): String = scalars[name] ?: ""
        fun stringOrNull(name: String): String? = scalars[name]
        fun int(name: String): Int = numbers[name]!!.toInt()
        fun intOrNull(name: String): Int? = numbers[name]?.toInt()
        fun long(name: String): Long = numbers[name]!!
    }
}
