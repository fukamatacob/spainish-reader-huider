package net.awkay.spanishreader.integration.lcengine

import java.io.File
import java.util.Base64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Same-intermediate comparison against the capture taken by the real Reader
 * request.
 *
 * <p>The device test offers the intermediates the engine itself used for that
 * request; this test replays the routing on exactly those arrays and compares
 * the parts the TL named: proposed / eligible / admitted edges, candidate pairs,
 * status, target span, attempted and changedPrimary.
 */
class AnchoredSameIntermediateTest {

    // Gradle runs unit tests with the module directory as the working directory.
    private val captureDir = File("../artifacts/lc-reader-experimental-01")


    @Test
    fun theJvmDecidesTheSameOnTheRequestIntermediates() {
        val files = captureDir.listFiles()
            ?.filter { it.name.startsWith("anchored-same-intermediate-") && it.name.endsWith(".txt") }
            ?.sortedBy { it.name }
            ?: emptyList()
        assumeTrue("the device captures are not present", files.isNotEmpty())
        for (file in files) {
            compareOne(Capture(file.readLines()), file.name)
        }
    }

    private fun compareOne(capture: Capture, label: String) {

        val sourceCount = capture.int("source_count")
        val selected = IntArray(count(capture, "selected")) { capture.int("selected[$it]") }
        val sourceMap = IntArray(capture.int("source_map_count")) {
            capture.int("source_map[$it]")
        }
        val targetMap = IntArray(capture.int("target_map_count")) {
            capture.int("target_map[$it]")
        }
        val pairs = capture.pairs("pair_count", "pair")
        val similarity = Array(capture.int("similarity_rows")) { row ->
            DoubleArray(capture.int("similarity_columns")) { column ->
                java.lang.Double.longBitsToDouble(capture.long("sim[$row][$column]"))
            }
        }
        val sourceTokens = tokens(capture, "source_token", sourceCount)
        val targetTokens = tokens(capture, "target_token", capture.int("target_count"))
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

        // Status and target span.
        assertEquals("$label status", capture.string("android_status"), routed.status)
        assertEquals("$label surface", capture.string("android_surface").ifEmpty { null }, routed.surface)
        assertEquals("$label start", capture.int("android_start"), routed.start)
        assertEquals("$label end", capture.int("android_end"), routed.end)

        // Facts.
        assertEquals("$label attempted", capture.int("android_attempted") == 1, routed.attempted)
        assertEquals("$label changedPrimary",
            capture.int("android_changed_primary") == 1, routed.changedPrimary)
        assertTrue("$label must be an actually-extended case", routed.changedPrimary)

        // Edges and pairs.
        assertArrayEquals("$label proposed edges", capture.pairs("proposed_count", "proposed"),
            routed.proposed)
        assertArrayEquals("$label eligible edges", capture.ints("eligible_count", "eligible"),
            routed.eligible)
        assertArrayEquals("$label admitted edges", capture.ints("admitted_count", "admitted"),
            routed.admitted)
        assertArrayEquals("$label anchored component", capture.ints("component_count", "component"),
            routed.component)
        assertArrayEquals("$label candidate pairs",
            capture.pairs("candidate_pair_count", "candidate_pair"), routed.pairs)
    }

    private fun count(capture: Capture, prefix: String): Int {
        var index = 0
        while (capture.intOrNull("$prefix[$index]") != null) index++
        return index
    }

    private fun Capture.ints(countName: String, prefix: String): IntArray =
        IntArray(int(countName)) { int("$prefix[$it]") }

    private fun Capture.pairs(countName: String, prefix: String): Array<IntArray> =
        Array(int(countName)) { index ->
            intArrayOf(int("$prefix[$index][0]"), int("$prefix[$index][1]"))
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

    /** Minimal reader for the line-oriented {@code S\ttab name\ttab base64} format. */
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
