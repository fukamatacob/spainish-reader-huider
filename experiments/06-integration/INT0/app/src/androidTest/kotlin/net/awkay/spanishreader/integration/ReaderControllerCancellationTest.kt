package net.awkay.spanishreader.integration

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import net.awkay.spanishreader.integration.core.language.LanguageCore
import net.awkay.spanishreader.integration.core.language.LexicalMeaning
import net.awkay.spanishreader.integration.core.language.MissingReason
import net.awkay.spanishreader.integration.core.language.WordAnalysis
import net.awkay.spanishreader.integration.core.language.WordTarget
import net.awkay.spanishreader.integration.core.language.contract.LegacyLanguageCoreAdapter
import net.awkay.spanishreader.integration.core.language.contract.ReadOnlyLexicalLookup
import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import net.awkay.spanishreader.integration.core.userdb.UserDatabase
import net.awkay.spanishreader.integration.core.userdb.UserRepository
import net.awkay.spanishreader.poc05a.document.ImportResult
import net.awkay.spanishreader.poc05a.document.TxtImporter
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Android-level cancellation regression for the completed wiring.
 *
 * The flow's own cancellation semantics were accepted on JVM. This test covers the
 * remaining link: Android [ReaderController] with a request that is still blocked.
 * The port is held on a controllable [CompletableDeferred], the Reader is told to
 * dismiss or to move to another token, and only then is the request released.
 * No real dictionary timing and no sleep-based synchronisation.
 */
@RunWith(AndroidJUnit4::class)
class ReaderControllerCancellationTest {

    private lateinit var context: Context
    private lateinit var database: UserDatabase
    private lateinit var repository: UserRepository
    private lateinit var llm: LlmCoordinator
    private lateinit var scope: CoroutineScope

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(DB)
        database = UserDatabase(context, DB)
        repository = UserRepository(context, database)
        llm = LlmCoordinator(context)
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    }

    @After
    fun tearDown() {
        scope.cancel()
        repository.close()
        llm.close()
        context.deleteDatabase(DB)
    }

    /** A dismiss while the first lookup is blocked must drop the late result. */
    @Test
    fun dismissDuringBlockedLookupDropsTheLateResult() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val documentId = importSample()
        val controller = ReaderController(documentId, repository, llm, scope, gatedBinding(gate))
        try {
            controller.load()
            val comio = controller.readerDocument!!.tokens.first { it.normalized == "comió" }

            controller.onTokenTap(comio, 1L, 500L)
            waitFor { controller.lookup is LookupUi.Loading }

            controller.dismissSelection()
            assertEquals(LookupUi.Idle, controller.lookup)

            gate.complete(Unit)
            val deadline = System.currentTimeMillis() + 2_000
            while (System.currentTimeMillis() < deadline) {
                if (controller.lookup !is LookupUi.Idle) break
                delay(20)
            }

            assertTrue(
                "late result must not replace Idle after dismiss, was ${controller.lookup}",
                controller.lookup is LookupUi.Idle,
            )
            assertEquals(0, repository.history().size)
            assertEquals(0, repository.highlights(documentId).size)
        } finally {
            controller.close()
        }
    }

    /** A second tap while the first lookup is blocked must keep only the new one. */
    @Test
    fun secondTapDuringBlockedLookupKeepsOnlyTheNewResult() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val documentId = importSample()
        val controller = ReaderController(documentId, repository, llm, scope, gatedBinding(gate))
        try {
            controller.load()
            val document = controller.readerDocument!!
            val vino = document.tokens.first { it.normalized == "vino" }
            val comio = document.tokens.first { it.normalized == "comió" }

            controller.onTokenTap(vino, 1L, 500L)
            waitFor { controller.lookup is LookupUi.Loading }

            controller.onTokenTap(comio, 2L, 500L)
            waitFor { controller.lookup is LookupUi.Loading }

            gate.complete(Unit)
            waitFor { controller.lookup is LookupUi.Success }
            val current = controller.lookup as LookupUi.Success

            assertEquals("comió", controller.selection?.key)
            assertEquals("ate (preterite of comer)", current.entry.primary)
            assertEquals("comer", current.entry.lemma)

            // History is admitted only after the displayed result is acknowledged.
            controller.acknowledgeDisplayed(current.sessionId, current.displayVersion)
            waitFor { repository.history().size >= 1 }
            // The abandoned vino request must not add a second event.
            delay(150)
            assertEquals(1, repository.history().size)
            assertEquals("comió", repository.history().single().surfaceForm)
        } finally {
            controller.close()
        }
    }

    private fun gatedBinding(gate: CompletableDeferred<Unit>): LexicalLookupBinding {
        val core = object : LanguageCore {
            override val version = "test-gated"
            override suspend fun analyze(target: WordTarget): WordAnalysis {
                gate.await()
                return when (target.normalizedForm) {
                    "vino" -> WordAnalysis.Resolved(
                        target,
                        meaning("sense-vino-wine", target.surfaceForm, "vino", "noun", "NOUN", "wine"),
                    )
                    "comió" -> WordAnalysis.Resolved(
                        target,
                        meaning(
                            "sense-comer-eat", target.surfaceForm, "comer", "verb", "VERB",
                            "ate (preterite of comer)",
                        ),
                    )
                    else -> WordAnalysis.Missing(target, MissingReason.NO_FORM)
                }
            }
        }
        return LexicalLookupBinding(
            "test-gated|${core.version}",
            ReadOnlyLexicalLookup(LegacyLanguageCoreAdapter(core)),
        )
    }

    private fun meaning(
        id: String,
        form: String,
        lemma: String,
        pos: String,
        upos: String,
        gloss: String,
    ): LexicalMeaning = LexicalMeaning(
        meaningId = id,
        form = form,
        lemma = lemma,
        pos = pos,
        upos = upos,
        translation = gloss,
        contextualTranslation = null,
        sourceId = "test",
        sourceVersion = "1",
        licenseId = "test-only",
    )

    private suspend fun waitFor(timeoutMillis: Long = 5_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (!condition()) {
            if (System.currentTimeMillis() > deadline) error("condition not met in ${timeoutMillis}ms")
            delay(20)
        }
    }

    private fun importSample(): String {
        val text = "El niño comió una manzana en el mercado. El vino estaba frío.\n\n" +
            "Ayer fui al banco. La guagua llegó tarde."
        val document = (TxtImporter.importText(text, "sample.txt") as ImportResult.Success).document
        return repository.importDocument(document, DocumentSourceKind.PASTE, now = 1000)
    }

    companion object {
        private const val DB = "int0-cancellation-test.db"
    }
}
