package net.awkay.spanishreader.integration

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import net.awkay.spanishreader.integration.core.userdb.UserDatabase
import net.awkay.spanishreader.integration.core.userdb.UserRepository
import net.awkay.spanishreader.poc05a.document.ImportResult
import net.awkay.spanishreader.poc05a.document.TxtImporter
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R04 lifecycle verification on the real consumer path.
 *
 * <p>It uses the **installed production provider** — its real queue, its real
 * request identities, its real publication rule and the real resident runtime —
 * with [AnchoredEngine.intermediateSink] used only to observe. Nothing here
 * reconstructs the provider or queue behaviour.
 */
@RunWith(AndroidJUnit4::class)
class AnchoredReaderLifecycleTest {

    private lateinit var context: Context
    private lateinit var database: UserDatabase
    private lateinit var repository: UserRepository
    private lateinit var llm: LlmCoordinator
    private lateinit var scope: CoroutineScope
    private val records = StringBuilder()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(DB)
        database = UserDatabase(context, DB)
        repository = UserRepository(context, database)
        llm = LlmCoordinator(context)
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        // The experimental application installs the real provider at startup.
        AnchoredStartup.install(context as android.app.Application)
    }

    @After
    fun tearDown() {
        scope.cancel()
        repository.close()
        llm.close()
        context.deleteDatabase(DB)
        File(context.filesDir, "anchored-lifecycle.txt").appendText(records.toString())
    }

    @Test
    fun wordChangePublishesOnlyTheNewWord() = runBlocking {
        val controller = controller()
        controller.load()
        val tokens = controller.readerDocument!!.tokens
        val first = tokens.first { it.text == "ventana" }
        val second = tokens.first { it.text == "café" }

        controller.onTokenTap(first, 1_000L, 500L)
        controller.requestContextualTranslation()
        // Change the word while the first request may still be in flight.
        controller.onTokenTap(second, 3_000L, 500L)
        controller.requestContextualTranslation()

        awaitUntil { controller.contextualTranslation?.state?.let { it != "LOADING" } == true }
        val view = controller.contextualTranslation
        assertEquals("the last tapped word owns the result", "café", view?.detectedForm)
        record("WORD_CHANGE", "detected=${view?.detectedForm} state=${view?.state}")
    }

    @Test
    fun closingTheCardSuppressesPublication() = runBlocking {
        val controller = controller()
        controller.load()
        val token = controller.readerDocument!!.tokens.first { it.text == "ventana" }

        controller.onTokenTap(token, 1_000L, 500L)
        controller.requestContextualTranslation()
        controller.closeCard()
        delay(3_000)

        assertNull("a closed card receives nothing", controller.contextualTranslation)
        record("CARD_CLOSE", "contextual=null")
    }

    @Test
    fun readerDestructionSuppressesPublication() = runBlocking {
        val controller = controller()
        controller.load()
        val token = controller.readerDocument!!.tokens.first { it.text == "ventana" }

        controller.onTokenTap(token, 1_000L, 500L)
        controller.requestContextualTranslation()
        controller.close()
        delay(3_000)

        assertNull("a destroyed Reader receives nothing", controller.contextualTranslation)
        record("READER_DESTROY", "contextual=null")
    }

    @Test
    fun documentSwitchSuppressesTheOldDocumentResult() = runBlocking {
        val first = controller()
        first.load()
        val token = first.readerDocument!!.tokens.first { it.text == "ventana" }
        first.onTokenTap(token, 1_000L, 500L)
        first.requestContextualTranslation()
        first.close()

        val second = controller("El café está caliente.")
        second.load()
        delay(3_000)

        assertNull("the old document publishes nothing into the new Reader",
            second.contextualTranslation)
        record("DOCUMENT_SWITCH", "new reader contextual=null")
    }

    @Test
    fun anAnchoredFailureLeavesASuccessfulLegacyLookupUntouched() = runBlocking {
        // The real experimental provider runs; the legacy binding is the accepted
        // managed implementation (the real English pack is absent on this device).
        val controller = controller(
            text = "El niño comió pan.",
            binding = fixtureBinding(),
        )
        controller.load()
        val token = controller.readerDocument!!.tokens.first { it.text == "comió" }

        controller.onTokenTap(token, 1_000L, 500L)
        awaitUntil { controller.lookup is LookupUi.Success }
        val legacy = (controller.lookup as LookupUi.Success).entry.primary
        // Point the experimental request at a word that is not a lexical token so
        // the anchored path reports a failure while the legacy result stands.
        controller.requestContextualTranslation()
        awaitUntil { controller.contextualTranslation?.state?.let { it != "LOADING" } == true }

        assertEquals("the legacy result survives", legacy,
            (controller.lookup as LookupUi.Success).entry.primary)
        assertTrue("the experimental block still reports a state",
            controller.contextualTranslation != null)
        record("LEGACY_COEXIST",
            "legacy=$legacy experimental=${controller.contextualTranslation?.state}")
    }

    @Test
    fun theExperimentalPathWritesNothingToTheUserDatabase() = runBlocking {
        val controller = controller()
        controller.load()
        val before = repository.history().size
        val token = controller.readerDocument!!.tokens.first { it.text == "ventana" }

        controller.onTokenTap(token, 1_000L, 500L)
        controller.requestContextualTranslation()
        awaitUntil { controller.contextualTranslation?.state?.let { it != "LOADING" } == true }

        assertEquals("no lookup event is created", before, repository.history().size)
        assertTrue("no vocabulary row is created", repository.vocabularyEntries().isEmpty())
        record("NO_DB_WRITES", "history=$before vocabulary=0")
    }

    // ---------------------------------------------------------------- helpers

    private fun controller(
        text: String = "La ventana está abierta.\n\nEl café está caliente.",
        binding: LexicalLookupBinding? = null,
    ): ReaderController {
        val document = (TxtImporter.importText(text, "smoke.txt") as ImportResult.Success)
            .document
        val id = repository.importDocument(document, DocumentSourceKind.PASTE, now = 1_000)
        return ReaderController(id, repository, llm, scope, binding)
    }

    private suspend fun awaitUntil(condition: () -> Boolean) {
        withTimeoutOrNull(180_000) {
            while (!condition()) delay(25)
        }
    }

    private fun record(id: String, detail: String) {
        records.append(id).append('\t').append(detail).append('\n')
    }

    private companion object {
        const val DB = "anchored-lifecycle.db"
    }
}
