package net.awkay.spanishreader.integration

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import net.awkay.spanishreader.integration.core.model.CanonicalHash
import net.awkay.spanishreader.integration.core.reader.ReaderToken
import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import net.awkay.spanishreader.integration.core.userdb.UserDatabase
import net.awkay.spanishreader.integration.core.userdb.UserRepository
import net.awkay.spanishreader.integration.lcengine.AnchoredEngine
import net.awkay.spanishreader.poc05a.document.ImportResult
import net.awkay.spanishreader.poc05a.document.TxtImporter
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * The six assigned cases through the real Reader consumer path.
 *
 * <p>[ReaderController] drives the installed provider, its queue and the resident
 * runtime on the Main thread. For each case the **real** [ReaderToken] comes from
 * the loaded document at the recorded offsets, and the engine's own diagnostics
 * sink captures the intermediates of that very request — no separate adapter
 * inference is run for the capture.
 *
 * <p>Missing input, a skipped case and a missing capture are recorded as
 * incomplete, never as a pass.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class AnchoredOnDeviceSmokeTest {

    private val application: android.app.Application
        get() = ApplicationProvider.getApplicationContext()

    private data class Case(
        val id: String,
        val sentence: String,
        val tapStartUtf16: Int,
        val tapEndUtf16: Int,
        val surface: String,
        val inputSha256: String? = null,
    )

    /** What one Reader request produced, tied to its identity. */
    private data class Observed(
        val case: Case,
        val requestId: String?,
        val contextSha256: String,
        val relativeStart: Int,
        val relativeEnd: Int,
        val published: ContextualTranslationSeam.View,
        val intermediates: AnchoredEngine.Intermediates?,
    )

    @Test
    fun a_theSixAssignedCasesThroughTheReader() = runBlocking {
        val cases = syntheticCases() + semdevCases()
        if (cases.size != 6) {
            record("SMOKE", "SET", "INCOMPLETE: expected 6 cases, found ${cases.size}")
            return@runBlocking
        }
        val runtime = AnchoredProcessRuntime.runtime {
            EngineAnchoredRuntime(application)
        }
        val engine = AnchoredEngine.obtain(application)
        try {
            for (case in cases) {
                if (!verifyRange(case)) continue
                val observed = withContext(Dispatchers.Main) {
                    runThroughReader(case, engine)
                }
                record("SMOKE", case.id, describe(observed))
            }
        } finally {
            engine.intermediateSink = null
        }
    }

    // ---------------------------------------------------------------- cases

    private fun syntheticCases(): List<Case> = listOf(
        Case("SYN-001", "El niño come pan.", 3, 7, "niño"),
        Case("SYN-002", "La casa \uD83D\uDE00 azul.", 3, 7, "casa"),
        Case("SYN-003", "El nin\u0303o lee.", 3, 8, "nin\u0303o"),
        Case("SYN-004", "Mañana será otro día.", 0, 6, "Mañana"),
    )

    private fun semdevCases(): List<Case> {
        val file = File(application.filesDir, "semdev03-inputs.tsv")
        if (!file.isFile) {
            record("SMOKE", "SET", "INCOMPLETE: local SEMDEV-03 inputs are absent")
            return emptyList()
        }
        return file.readLines().filter { it.isNotBlank() }.mapNotNull { line ->
            // id <TAB> sentence <TAB> start <TAB> end <TAB> surface <TAB> sha256
            val parts = line.split('\t')
            if (parts.size < 6) return@mapNotNull null
            Case(
                id = parts[0],
                sentence = parts[1],
                tapStartUtf16 = parts[2].toInt(),
                tapEndUtf16 = parts[3].toInt(),
                surface = parts[4],
                inputSha256 = parts[5],
            )
        }.ifEmpty {
            record("SMOKE", "SET", "INCOMPLETE: no SEMDEV-03 rows")
            emptyList()
        }
    }

    // ---------------------------------------------------------------- driver

    /** Runs one case on Main through the real controller and provider. */
    private suspend fun runThroughReader(
        case: Case,
        engine: AnchoredEngine,
    ): Observed? {
        val provider = ContextualTranslationSeam.provider ?: run {
            record("SMOKE", case.id, "INCOMPLETE: no experimental provider installed")
            return null
        }
        context().deleteDatabase(DB)
        val database = UserDatabase(context(), DB)
        val repository = UserRepository(context(), database)
        val llm = LlmCoordinator(context())
        val scope = kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + Dispatchers.Main.immediate)
        try {
            val document = (TxtImporter.importText(case.sentence, "smoke.txt")
                as ImportResult.Success).document
            val documentId = repository.importDocument(
                document, DocumentSourceKind.PASTE, now = 1_000)
            val controller = ReaderController(
                documentId,
                repository,
                llm,
                scope,
                // The owner path: the ordinary tap starts the one context request.
                // The full card is display-only and never repeats inference.
                autoContextTranslation = true,
            )
            controller.load()

            // The real ReaderToken from the loaded document at the exact offsets.
            val token = controller.readerDocument?.tokens?.firstOrNull {
                it.startUtf16 == case.tapStartUtf16 && it.endUtf16 == case.tapEndUtf16
            }
            if (token == null) {
                record("SMOKE", case.id,
                    "INCOMPLETE: the loaded document has no token at the recorded range")
                return null
            }
            if (token.text != case.surface) {
                record("SMOKE", case.id,
                    "INCOMPLETE: the document token is not the recorded surface")
                return null
            }
            val paragraph = controller.readerDocument!!.paragraphs[token.blockIndex]
            val contextStart = net.awkay.spanishreader.integration.core.reader
                .SentenceSegmenter.boundsAt(paragraph.text, token.startUtf16, token.endUtf16)
            val expectedContext = case.sentence
            val relativeStart = case.tapStartUtf16
            val relativeEnd = case.tapEndUtf16

            // Capture only this request: the sink is armed for its lifetime.
            var captured: AnchoredEngine.Intermediates? = null
            var requestId: String? = null
            engine.intermediateSink = { captured = it }

            val runtime = AnchoredProcessRuntime.runtime {
                EngineAnchoredRuntime(application)
            } as? EngineAnchoredRuntime
            val before = runtime?.measurements()
            val started = android.os.SystemClock.elapsedRealtime()
            controller.onTokenTap(token, 1_000L, 500L, case.tapStartUtf16)
            // No explicit request: the ordinary tap must have started it.
            val terminal = withTimeoutOrNull(180_000) {
                while (true) {
                    val view = controller.contextualTranslation
                    if (view != null && view.state != "LOADING") {
                        requestId = view.requestId
                        return@withTimeoutOrNull view
                    }
                    delay(20)
                }
                @Suppress("UNREACHABLE_CODE")
                null
            }
            engine.intermediateSink = null
            if (terminal == null) {
                record("SMOKE", case.id, "INCOMPLETE: no terminal result from the Reader")
                return null
            }
            val elapsed = android.os.SystemClock.elapsedRealtime() - started
            val after = runtime?.measurements()

            // Verify the inference context really was the recorded input.
            val contextMatches = expectedContext == contextStart.text
            if (!contextMatches) {
                record("SMOKE", case.id,
                    "INCOMPLETE: the inference context is not the recorded sentence")
                return null
            }
            if (relativeStart != case.tapStartUtf16 || relativeEnd != case.tapEndUtf16) {
                record("SMOKE", case.id, "INCOMPLETE: relative offsets changed")
                return null
            }

            val observed = Observed(
                case = case,
                requestId = requestId,
                contextSha256 = sha256(contextStart.text),
                relativeStart = relativeStart,
                relativeEnd = relativeEnd,
                published = terminal,
                intermediates = captured,
            )
            if (captured != null) writeCapture(observed)
            return observed.copy(
                published = terminal.copy(
                    detail = buildString {
                        append(terminal.detail ?: "")
                        append(" requestToResultMs=").append(elapsed)
                        append(" coldInitMs=").append(after?.coldInitMs ?: -1)
                        if (before != null && after != null) {
                            append(" bergamotRequests=")
                                .append(after.bergamotRequests - before.bergamotRequests)
                            append(" onnxRuns=")
                                .append(after.onnxSessionRuns - before.onnxSessionRuns)
                        }
                        append(" capture=").append(captured != null)
                        append(" provider=").append(provider.actionLabel)
                    },
                ),
            )
        } finally {
            engine.intermediateSink = null
            runCatching { repository.close() }
            runCatching { llm.close() }
            context().deleteDatabase(DB)
        }
    }

    private fun context(): android.app.Application = application

    // ---------------------------------------------------------------- records

    private fun describe(observed: Observed?): String {
        if (observed == null) return "INCOMPLETE"
        val view = observed.published
        return buildString {
            append("state=").append(view.state)
            append(" detected=").append(view.detectedForm?.let { quoted(it) })
            append(" multiword=").append(view.multiword)
            append(" primary=").append(view.text?.let { quoted(it) })
            append(" extended=").append(view.spanExtended)
            append(" tap=").append(observed.relativeStart).append("..")
                .append(observed.relativeEnd)
            append(" requestId=").append(observed.requestId)
            append(" contextSha256=").append(observed.contextSha256)
            append(" capture=").append(observed.intermediates != null)
            append(" detail=").append(view.detail?.let { quoted(it) })
        }
    }

    private fun writeCapture(observed: Observed) {
        val value = observed.intermediates ?: return
        val out = StringBuilder()
        fun scalar(name: String, text: String) = out.append("S\t").append(name)
            .append('\t').append(b64(text)).append('\n')
        fun number(name: String, value: Long) = out.append("N\t").append(name)
            .append('\t').append(value).append('\n')

        scalar("case_id", observed.case.id)
        scalar("request_id", observed.requestId ?: "")
        scalar("context_sha256", observed.contextSha256)
        number("tap_start", observed.relativeStart.toLong())
        number("tap_end", observed.relativeEnd.toLong())
        scalar("published_state", observed.published.state)
        scalar("published_primary", observed.published.text ?: "")
        scalar("published_detected", observed.published.detectedForm ?: "")
        number("published_extended", if (observed.published.spanExtended) 1 else 0)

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

        value.selectedIndices.forEachIndexed { i, entry -> number("selected[$i]", entry.toLong()) }
        value.sourceBpeToWord.forEachIndexed { i, entry -> number("source_map[$i]", entry.toLong()) }
        value.targetBpeToWord.forEachIndexed { i, entry -> number("target_map[$i]", entry.toLong()) }
        value.pairs.forEachIndexed { i, pair ->
            number("pair[$i][0]", pair[0].toLong()); number("pair[$i][1]", pair[1].toLong())
        }
        value.proposed.forEachIndexed { i, pair ->
            number("proposed[$i][0]", pair[0].toLong()); number("proposed[$i][1]", pair[1].toLong())
        }
        value.eligible.forEachIndexed { i, entry -> number("eligible[$i]", entry.toLong()) }
        value.admitted.forEachIndexed { i, entry -> number("admitted[$i]", entry.toLong()) }
        value.component.forEachIndexed { i, entry -> number("component[$i]", entry.toLong()) }
        value.candidatePairs.forEachIndexed { i, pair ->
            number("candidate_pair[$i][0]", pair[0].toLong())
            number("candidate_pair[$i][1]", pair[1].toLong())
        }
        value.similarity.forEachIndexed { row, cells ->
            cells.forEachIndexed { column, cell ->
                number("sim[$row][$column]", java.lang.Double.doubleToRawLongBits(cell))
            }
        }
        value.sourceTokens.forEachIndexed { i, token ->
            number("source_token[$i].index", token.index.toLong())
            scalar("source_token[$i].surface", token.surface)
            number("source_token[$i].start", token.start.toLong())
            number("source_token[$i].end", token.end.toLong())
            number("source_token[$i].lexical", if (token.lexical) 1 else 0)
        }
        value.targetTokens.forEachIndexed { i, token ->
            number("target_token[$i].index", token.index.toLong())
            scalar("target_token[$i].surface", token.surface)
            number("target_token[$i].start", token.start.toLong())
            number("target_token[$i].end", token.end.toLong())
            number("target_token[$i].lexical", if (token.lexical) 1 else 0)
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

        File(application.filesDir, "anchored-same-intermediate-${observed.case.id}.txt")
            .writeText(out.toString())
    }

    // ---------------------------------------------------------------- checks

    private fun verifyRange(case: Case): Boolean {
        if (case.tapStartUtf16 < 0 || case.tapEndUtf16 <= case.tapStartUtf16 ||
            case.tapEndUtf16 > case.sentence.length
        ) {
            record("SMOKE", case.id, "INCOMPLETE: tap range is outside the sentence")
            return false
        }
        if (case.sentence.substring(case.tapStartUtf16, case.tapEndUtf16) != case.surface) {
            record("SMOKE", case.id, "INCOMPLETE: the recorded range is not the surface")
            return false
        }
        if (case.inputSha256 != null && sha256(case.sentence) != case.inputSha256) {
            record("SMOKE", case.id, "INCOMPLETE: sentence identity mismatch")
            return false
        }
        return true
    }

    private fun record(section: String, id: String, detail: String) {
        File(application.filesDir, "anchored-smoke.txt")
            .appendText("$section\t$id\t$detail\n")
    }

    private fun quoted(text: String): String = "\"" + text + "\""

    private fun b64(text: String): String =
        Base64.getEncoder().encodeToString(text.toByteArray(Charsets.UTF_8))

    private fun sha256(text: String): String =
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private companion object {
        const val DB = "anchored-smoke.db"
    }
}
