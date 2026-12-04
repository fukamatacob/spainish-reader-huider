package net.awkay.spanishreader.integration

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import kotlinx.coroutines.runBlocking
import net.awkay.spanishreader.integration.core.language.contract.LexicalLookupRequest
import net.awkay.spanishreader.integration.core.language.contract.LexicalPart
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import net.awkay.spanishreader.integration.core.reader.ReaderToken
import net.awkay.spanishreader.poc05a.document.ImportResult
import net.awkay.spanishreader.poc05a.document.TxtImporter
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * On-device verification through the real Reader consumer path.
 *
 * <p>It uses the real [LexicalLookupRequestFactory], the real provider wiring
 * ([AnchoredStartup]'s provider is installed by the application) and the real
 * resident runtime. Physical gestures are not automated; the controller is driven
 * exactly as the UI drives it.
 *
 * <p>Every case carries its original UTF-16 tap range. Missing inputs, skipped
 * cases and missing results are recorded as incomplete verification, never as a
 * pass.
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

    @Test
    fun a_theFourAcceptedSyntheticCases() = runBlocking {
        // Original UTF-16 tap ranges from the accepted #131 synthetic manifest.
        val cases = listOf(
            Case("SYN-001", "El niño come pan.", 3, 7, "niño"),
            Case("SYN-002", "La casa \uD83D\uDE00 azul.", 3, 7, "casa"),
            Case("SYN-003", "El nin\u0303o lee.", 3, 8, "nin\u0303o"),
            Case("SYN-004", "Mañana será otro día.", 0, 6, "Mañana"),
        )
        for (case in cases) {
            if (!verifyRange(case)) continue
            val outcome = runThroughReader(case)
            record("SMOKE", case.id, outcome)
        }
    }

    @Test
    fun b_theTwoSemdev03CasesWithOriginalOffsets() = runBlocking {
        // The SEMDEV-03 inputs are closed research data. They are provisioned from
        // the published technical records into a local, git-ignored file, and the
        // original UTF-16 offsets and sentence identity are checked before use.
        val cases = readSemdevInputs() ?: run {
            record("SMOKE", "SD03", "INCOMPLETE: local input file is absent")
            return@runBlocking
        }
        if (cases.size != 2) {
            record("SMOKE", "SD03", "INCOMPLETE: expected 2 cases, found ${cases.size}")
            return@runBlocking
        }
        for (case in cases) {
            if (!verifyRange(case)) continue
            val outcome = runThroughReader(case)
            record("SMOKE", case.id, outcome)
        }
    }

    @Test
    fun c_incompleteInputIsReportedAsIncomplete() {
        // A case whose recorded range does not reproduce its surface must be
        // reported as incomplete, never as a pass.
        val broken = Case("BROKEN", "La ventana está abierta.", 3, 12, "ventana")
        record(
            "SMOKE",
            "RANGE_CHECK",
            if (verifyRange(broken)) "FAIL: a wrong range was accepted"
            else "PASS: a wrong range is reported as incomplete",
        )
    }

    // ---------------------------------------------------------------- helpers

    /** True when the recorded range is a real slice of the recorded sentence. */
    private fun verifyRange(case: Case): Boolean {
        if (case.tapStartUtf16 < 0 || case.tapEndUtf16 <= case.tapStartUtf16 ||
            case.tapEndUtf16 > case.sentence.length
        ) {
            record("SMOKE", case.id, "INCOMPLETE: tap range is outside the sentence")
            return false
        }
        val slice = case.sentence.substring(case.tapStartUtf16, case.tapEndUtf16)
        if (slice != case.surface) {
            record("SMOKE", case.id,
                "INCOMPLETE: range ${case.tapStartUtf16}..${case.tapEndUtf16} is not the surface")
            return false
        }
        if (case.inputSha256 != null &&
            sha256(case.sentence) != case.inputSha256
        ) {
            record("SMOKE", case.id, "INCOMPLETE: sentence identity mismatch")
            return false
        }
        return true
    }

    /**
     * Drives the real consumer path: [ReaderController] with the installed
     * [ContextualTranslationSeam.Provider], the real queue and the real resident
     * runtime. The result is read from the same published state the card renders.
     */
    private suspend fun runThroughReader(case: Case): String {
        val provider = ContextualTranslationSeam.provider
            ?: return "INCOMPLETE: no experimental provider installed"
        val context = application
        context.deleteDatabase(DB)
        val database = net.awkay.spanishreader.integration.core.userdb.UserDatabase(context, DB)
        val repository = net.awkay.spanishreader.integration.core.userdb.UserRepository(
            context, database)
        val llm = LlmCoordinator(context)
        val scope = kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate)
        try {
            val document = (TxtImporter.importText(case.sentence, "smoke.txt")
                as ImportResult.Success).document
            val documentId = repository.importDocument(
                document,
                net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind.PASTE,
                now = 1_000)
            val controller = ReaderController(documentId, repository, llm, scope)
            controller.load()
            val token = ReaderToken(
                index = 0,
                blockIndex = 0,
                startUtf16 = case.tapStartUtf16,
                endUtf16 = case.tapEndUtf16,
                text = case.surface,
                normalized = case.surface,
            )
            val runtime = AnchoredProcessRuntime.runtime {
                EngineAnchoredRuntime(application)
            } as? EngineAnchoredRuntime
            val before = runtime?.measurements()
            val requestStarted = android.os.SystemClock.elapsedRealtime()
            controller.onTokenTap(token, 1_000L, 500L, case.tapStartUtf16)
            controller.requestContextualTranslation()
            val terminal = withTimeoutOrNull(180_000) {
                while (true) {
                    val state = controller.contextualTranslation?.state
                    if (state != null && state != "LOADING") break
                    delay(25)
                }
                controller.contextualTranslation
            }
            if (terminal == null) {
                return "INCOMPLETE: no terminal result from the Reader path"
            }
            val elapsed = android.os.SystemClock.elapsedRealtime() - requestStarted
            val after = runtime?.measurements()
            // Per-request counters and timing, taken from this request's own delta.
            val counters = if (before != null && after != null) {
                " bergamotRequests=${after.bergamotRequests - before.bergamotRequests}" +
                    " onnxRuns=${after.onnxSessionRuns - before.onnxSessionRuns}" +
                    " coldInitMs=${after.coldInitMs}" +
                    " bergamotMs=${after.bergamotMs}" +
                    " simAlignMs=${after.simAlignMs}" +
                    " anchoredMs=${after.anchoredMs}" +
                    " rssKb=${after.memoryAfterLoadKb}"
            } else {
                " counters=unavailable"
            }
            // Every field below is what the real provider published to the card;
            // the detail line carries the engine label, baseline status and the
            // span-extension flag from the same observation.
            return buildString {
                append("state=").append(terminal.state)
                append(" detected=").append(terminal.detectedForm?.let { quoted(it) })
                append(" multiword=").append(terminal.multiword)
                append(" primary=").append(terminal.text?.let { quoted(it) })
                append(" extended=").append(terminal.spanExtended)
                append(" tap=").append(case.tapStartUtf16).append("..")
                    .append(case.tapEndUtf16)
                append(" detail=").append(terminal.detail?.let { quoted(it) })
                append(" requestToResultMs=").append(elapsed)
                append(counters)
                append(" provider=").append(provider.actionLabel)
            }
        } finally {
            runCatching { repository.close() }
            runCatching { llm.close() }
            context.deleteDatabase(DB)
        }
    }

    /** Reads the locally provisioned SEMDEV-03 input file, if present. */
    private fun readSemdevInputs(): List<Case>? {
        val file = File(application.filesDir, "semdev03-inputs.tsv")
        if (!file.isFile) return null
        val cases = file.readLines().filter { it.isNotBlank() }.mapNotNull { line ->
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
        }
        return cases.ifEmpty { null }
    }

    private fun record(section: String, id: String, detail: String) {
        File(application.filesDir, "anchored-smoke.txt")
            .appendText("$section\t$id\t$detail\n")
    }

    private fun quoted(text: String): String = "\"" + text + "\""

    /** The published SEMDEV-03 identity: SHA-256 over the UTF-8 sentence. */
    private fun sha256(text: String): String =
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private companion object {
        const val DB = "anchored-smoke.db"
    }
}
