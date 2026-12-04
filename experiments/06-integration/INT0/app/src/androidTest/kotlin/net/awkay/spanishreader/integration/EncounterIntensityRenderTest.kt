package net.awkay.spanishreader.integration

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import net.awkay.spanishreader.integration.core.language.LanguageCore
import net.awkay.spanishreader.integration.core.language.LexicalMeaning
import net.awkay.spanishreader.integration.core.language.MissingReason
import net.awkay.spanishreader.integration.core.language.WordAnalysis
import net.awkay.spanishreader.integration.core.language.WordTarget
import net.awkay.spanishreader.integration.core.language.contract.LegacyLanguageCoreAdapter
import net.awkay.spanishreader.integration.core.language.contract.ReadOnlyLexicalLookup
import net.awkay.spanishreader.integration.core.learning.LearningIntensity
import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import net.awkay.spanishreader.integration.core.userdb.UserDatabase
import net.awkay.spanishreader.integration.core.userdb.UserRepository
import net.awkay.spanishreader.poc05a.document.ImportResult
import net.awkay.spanishreader.poc05a.document.TxtImporter
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Produces one real Reader screenshot per amber intensity level.
 *
 * The scenario is the same synthetic document the acceptance test uses, driven until the
 * durable encounter count lands on each frozen band, then captured from the actual
 * composition. It is a rendering-capture test, not a second acceptance suite.
 */
@RunWith(AndroidJUnit4::class)
class EncounterIntensityRenderTest {
    @get:Rule
    val composeRule = createComposeRule()

    private class TestClock : net.awkay.spanishreader.integration.core.learning.MonotonicClock {
        var now: Long = 0
        override fun nowMs(): Long = now
    }

    private lateinit var context: Context
    private lateinit var repository: UserRepository
    private lateinit var scope: CoroutineScope
    private val clock = TestClock()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(DB)
        repository = UserRepository(context, UserDatabase(context, DB))
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    }

    @After
    fun tearDown() {
        scope.cancel()
        runCatching { repository.close() }
        context.deleteDatabase(DB)
    }

    private fun core(): LanguageCore = object : LanguageCore {
        override val version = "encounters-render-1"
        override suspend fun analyze(target: WordTarget): WordAnalysis =
            if (target.normalizedForm == "comió") {
                WordAnalysis.Resolved(
                    target,
                    LexicalMeaning(
                        meaningId = "sense-comer-eat",
                        form = target.surfaceForm,
                        lemma = "comer",
                        pos = "verb",
                        upos = "VERB",
                        translation = "ate",
                        contextualTranslation = null,
                        sourceId = "render-test",
                        sourceVersion = "1",
                        licenseId = "test-only",
                    ),
                )
            } else {
                WordAnalysis.Missing(target, MissingReason.NO_FORM)
            }
    }

    private fun text(): String = buildString {
        val sentences = listOf(
            "Primero comió pan en la cocina.",
            "Después comió sopa con su hermana.",
            "Luego comió fruta en el jardín.",
            "Más tarde comió queso en la mesa.",
            "Por la noche comió verdura.",
            "Al amanecer comió cereales.",
            "Antes del viaje comió tostadas.",
            "En el pueblo comió pescado.",
            "Con sus amigos comió arroz.",
            "Finalmente comió postre.",
            "Al volver comió fruta seca.",
            "En casa comió una sopa ligera.",
        )
        val filler = listOf(
            "La tarde era tranquila y sin prisa.",
            "Los vecinos charlaban en la plaza del pueblo.",
            "El aire olía a leña y a pan recién hecho.",
            "Las ventanas reflejaban la luz dorada del sol.",
            "Un perro dormía junto a la puerta de la casa.",
            "El reloj de la torre marcaba las seis y media.",
            "Las hojas caían despacio sobre el camino de tierra.",
            "Nadie recordaba una tarde tan apacible como aquella.",
        )
        sentences.forEachIndexed { index, sentence ->
            append(sentence).append("\n\n")
            if (index < sentences.lastIndex) {
                filler.forEach { append(it).append("\n\n") }
            }
        }
    }

    @Test
    fun captureEachAmberIntensity() = runBlocking<Unit> {
        val imported = TxtImporter.importText(text(), title = "Intensidades") as ImportResult.Success
        val id = repository.importDocument(imported.document, DocumentSourceKind.PASTE, now = 1)
        val controller = ReaderController(
            documentId = id,
            repository = repository,
            llm = LlmCoordinator(context),
            scope = scope,
            lexicalLookupBinding = LexicalLookupBinding(
                "render-test",
                ReadOnlyLexicalLookup(LegacyLanguageCoreAdapter(core())),
            ),
            monotonicClock = clock,
        )
        controller.load()
        composeRule.setContent {
            ReaderScreen(controller = controller, onBack = {}, onSettings = {})
        }
        composeRule.waitForIdle()

        val tokens = controller.readerDocument!!.tokens.filter { it.normalized == "comió" }
        tokens.forEachIndexed { index, token ->
            controller.onTokenTap(token, nowMillis = 10L + index, doubleTapWindow = 300L)
            repeat(100) {
                if (controller.lookup is LookupUi.Success) return@repeat
                composeRule.waitForIdle()
            }
            val lookup = controller.lookup as LookupUi.Success
            controller.acknowledgeDisplayed(lookup.sessionId, lookup.displayVersion)
            repeat(100) { composeRule.waitForIdle() }
            controller.dismissSelection()
        }
        controller.refreshEncounterCandidates()
        composeRule.waitForIdle()

        val unitId = repository.confirmedOccurrences(id).first().lexicalUnitId
        assertEquals(LearningIntensity.HIGH, repository.automaticLearningIntensity(unitId))
        capture("high")

        // Walk the frozen ladder and capture the frame where each band is displayed.
        val captured = mutableSetOf<LearningIntensity>(LearningIntensity.HIGH)
        // The same cadence the acceptance scenario uses: a stationary dwell past the
        // frozen threshold, then a real gesture that carries the prepared sentence out.
        repeat(56) { step ->
            clock.now += 2_100
            repeat(6) {
                composeRule.mainClock.advanceTimeBy(400)
                composeRule.waitForIdle()
            }
            val directionUp = (step / 4) % 2 == 0
            // Short real drags with a measurement pass between them, so each sentence is
            // measured on its way out of the viewport. A single huge fling would recycle
            // the paragraph first, and that encounter is skipped by design.
            repeat(6) {
                composeRule.onNodeWithTag("reader-list").performTouchInput {
                    if (directionUp) {
                        swipeUp(startY = 1_600f, endY = 1_300f)
                    } else {
                        swipeDown(startY = 1_300f, endY = 1_600f)
                    }
                }
                composeRule.mainClock.advanceTimeBy(200)
                composeRule.waitForIdle()
            }
            repeat(2) { composeRule.waitForIdle() }
            val level = repository.automaticLearningIntensity(unitId)!!
            if (level !in captured) {
                captured += level
                capture(level.name.lowercase())
            }
        }
        assertEquals(
            "all three amber bands and NONE are exercised",
            setOf(
                LearningIntensity.HIGH, LearningIntensity.MID,
                LearningIntensity.LOW, LearningIntensity.NONE,
            ),
            captured,
        )
    }

    private fun capture(name: String) {
        val dir = File(
            InstrumentationRegistry.getInstrumentation().targetContext.filesDir,
            "encounter-intensity",
        )
        dir.mkdirs()
        val file = File(dir, "$name.png")
        // Read the rendered frame on the test thread (Compose test APIs must not be
        // called from the main thread), then write it to the app's private files dir.
        val bitmap = composeRule.onNodeWithTag("reader-root").captureToImage().asAndroidBitmap()
        file.outputStream().use { out ->
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
        }
        android.util.Log.i("EncounterRender", "captured ${file.absolutePath} ${file.length()} bytes")
    }

    private companion object {
        const val DB = "encounters-render.db"
    }
}
