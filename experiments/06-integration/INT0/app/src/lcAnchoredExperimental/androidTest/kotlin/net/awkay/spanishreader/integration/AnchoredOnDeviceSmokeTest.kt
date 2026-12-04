package net.awkay.spanishreader.integration

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import kotlinx.coroutines.runBlocking
import net.awkay.spanishreader.integration.core.language.contract.LexicalDisposition
import net.awkay.spanishreader.integration.core.language.contract.LexicalPart
import net.awkay.spanishreader.integration.core.reader.ReaderToken
import net.awkay.spanishreader.integration.core.reader.ReaderTokenizer
import net.awkay.spanishreader.integration.lcengine.AnchoredEngine
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * On-device verification of the real anchored runtime on the accepted assets.
 *
 * <p>It exercises exactly what the Reader does — [LexicalLookupRequestFactory] →
 * [AnchoredLanguageCoreAdapter.analyzeValidated] → the resident
 * [AnchoredEngine] — so the four accepted #131 synthetic smoke cases, the two
 * SEMDEV-03 changed-primary inputs, NFD, supplementary characters and abstention
 * are recorded with real native/ONNX execution instead of tap-coordinate guesses.
 *
 * <p>The record is written to the app's own files directory and pulled by the
 * verification script; it is never committed.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class AnchoredOnDeviceSmokeTest {

    private lateinit var application: android.app.Application

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun a_coldInitAndTheFourAcceptedSyntheticCases() = runBlocking {
        val runtime = EngineAnchoredRuntime(application)
        val adapter = AnchoredLanguageCoreAdapter(runtime)

        val started = System.currentTimeMillis()
        val warm = runtime.prepare()
        val coldMs = System.currentTimeMillis() - started
        record("COLD", "loaded=${warm == null} coldInitMs=$coldMs")

        val cases = listOf(
            Case("SYN-001", "El niño come pan.", "niño"),
            Case("SYN-002", "La casa \uD83D\uDE00 azul.", "casa"),
            Case("SYN-003", "El nin\u0303o lee.", "nin\u0303o"),
            Case("SYN-004", "Mañana será otro día.", "Mañana"),
        )
        for (case in cases) {
            val request = request(case.sentence, case.tap)
            assertNotNull("the fixture token must exist: ${case.id}", request)
            val validated = adapter.analyzeValidated(request!!)
            val projection = (validated as? AnchoredLanguageCoreAdapter.Validated.Projection)
                ?: run {
                    record(case.id, "rejected")
                    return@runBlocking
                }
            val disposition = projection.projection.disposition
            val unit = (projection.projection.detectedUnit as? LexicalPart.Available)?.value
            val translation =
                (projection.projection.contextualTranslations as? LexicalPart.Available)?.value
                    ?.primary
            val outcome = projection.analysis.observation?.outcome
            record(
                case.id,
                "disposition=$disposition selection=${outcome?.selectionStatus}" +
                    " kind=${outcome?.detectedKind} form=${unit?.form?.let { quoted(it) }}" +
                    " sourceSpans=${unit?.sourceSegments?.map { "[${it.startUtf16},${it.endUtf16})" }}" +
                    " target=${translation?.text?.let { quoted(it) }}" +
                    " baseline=${outcome?.baselineStatus} changedPrimary=${outcome?.changedPrimary}" +
                    " extended=${outcome?.changedPrimary}",
            )
        }
        write()
    }

    @Test
    fun b_theTwoSemdev03ChangedPrimaryInputs() = runBlocking {
        // The SEMDEV-03 inputs are closed research data. They are read from a
        // local, git-ignored file that the verification script provisions, so
        // they are exercised on the device without being published. The file
        // contains only the input sentences and tap surfaces — no gold, verdicts
        // or expected outputs.
        val inputs = readLocalInputs() ?: run {
            record("SD03", "skipped: local input file is absent")
            return@runBlocking
        }
        val runtime = EngineAnchoredRuntime(application)
        val adapter = AnchoredLanguageCoreAdapter(runtime)
        for (case in inputs) {
            val request = request(case.sentence, case.tap)
            if (request == null) {
                record(case.id, "fixture token missing")
                continue
            }
            val validated = adapter.analyzeValidated(request)
            val projection = (validated as? AnchoredLanguageCoreAdapter.Validated.Projection)
                ?: run {
                    record(case.id, "rejected=$validated")
                    continue
                }
            val outcome = projection.analysis.observation?.outcome
            val translation =
                (projection.projection.contextualTranslations as? LexicalPart.Available)?.value
                    ?.primary
            record(
                case.id,
                "disposition=${projection.projection.disposition}" +
                    " selection=${outcome?.selectionStatus}" +
                    " baseline=${outcome?.baselineStatus} baselinePrimary=" +
                    outcome?.baselinePrimary?.let { quoted(it) } +
                    " primary=${translation?.text?.let { quoted(it) }}" +
                    " changedPrimary=${outcome?.changedPrimary}" +
                    " extended=${outcome?.changedPrimary}",
            )
        }
    }

    /**
     * Local SEMDEV-03 inputs, provisioned by the verification script:
     * {@code id<TAB>sentence<TAB>tapSurface} per line.
     */
    private fun readLocalInputs(): List<Case>? {
        val file = File(application.filesDir, "semdev03-inputs.tsv")
        if (!file.isFile) return null
        return file.readLines().filter { it.isNotBlank() }.mapNotNull { line ->
            val parts = line.split('\t')
            if (parts.size != 3) return@mapNotNull null
            Case(parts[0], parts[1], parts[2])
        }.ifEmpty { null }
    }

    @Test
    fun c_nonLexicalTapAndResidentRuntimeReuse() = runBlocking {
        val runtime = EngineAnchoredRuntime(application)
        val adapter = AnchoredLanguageCoreAdapter(runtime)

        // A punctuation-only tap is not a lexical source token. The accepted
        // sequence rejects it; it is recorded, never reported as a contextual
        // abstention or as NO_DIRECT_EQUIVALENT.
        val sentence = "Hola, mundo."
        val comma = sentence.indexOf(',')
        val factory = LexicalLookupRequestFactory(ReaderDocumentIdentity("smoke", "hash", "0.2", 1))
        val token = ReaderToken(0, 0, comma, comma + 1, ",", ",")
        val request = factory.tapRequest("block", sentence, token)
        val validated = request?.let { adapter.analyzeValidated(it) }
        val projection = validated as? AnchoredLanguageCoreAdapter.Validated.Projection
        record(
            "NON_LEXICAL",
            if (projection == null) {
                "validated=$validated"
            } else {
                "disposition=${projection.projection.disposition}" +
                    " contextual=${projection.projection.contextualTranslations}"
            },
        )
        val measurements = runtime.measurements()
        record(
            "MEASUREMENTS",
            "bergamotRequests=${measurements.bergamotRequests}" +
                " onnxRuns=${measurements.onnxSessionRuns}" +
                " coldInitMs=${measurements.coldInitMs}" +
                " bergamotMs=${measurements.bergamotMs}" +
                " simAlignMs=${measurements.simAlignMs}" +
                " anchoredMs=${measurements.anchoredMs}" +
                " memoryBeforeKb=${measurements.memoryBeforeLoadKb}" +
                " memoryAfterKb=${measurements.memoryAfterLoadKb}" +
                " assetsBytes=${measurements.assetsBytes}" +
                " inventorySequences=${measurements.inventorySequences}" +
                " generation=${runtime.generation}",
        )
    }

    private data class Case(val id: String, val sentence: String, val tap: String)

    private fun request(sentence: String, tap: String): net.awkay.spanishreader.integration.core
        .language.contract.LexicalLookupRequest? {
        val factory = LexicalLookupRequestFactory(ReaderDocumentIdentity("smoke", "hash", "0.2", 1))
        val token = ReaderTokenizer.tokenize(0, sentence).firstOrNull { it.text == tap } ?: return null
        return factory.tapRequest("block", sentence, token)
    }

    /** Appends one record so every test's observations are kept. */
    private fun record(id: String, detail: String) {
        File(application.filesDir, "anchored-smoke.txt")
            .appendText(id + "\t" + detail + "\n")
    }

    private fun write() = Unit

    /** Quoted only so the record shows the exact surface including spaces. */
    private fun quoted(text: String): String = "\"" + text + "\""
}
