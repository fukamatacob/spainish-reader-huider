package net.awkay.spanishreader.integration

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import net.awkay.spanishreader.integration.core.reader.ReaderToken
import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import net.awkay.spanishreader.integration.core.userdb.UserDatabase
import net.awkay.spanishreader.integration.core.userdb.UserRepository
import net.awkay.spanishreader.poc05a.document.ImportResult
import net.awkay.spanishreader.poc05a.document.TxtImporter
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The real production composition path: [AppContainer] builds the single lazy
 * [net.awkay.spanishreader.integration.core.language.LanguageCore] and exposes it
 * only through [net.awkay.spanishreader.integration.core.language.contract.LexicalLookupPort].
 * These tests must run with the untracked English assets present.
 */
@RunWith(AndroidJUnit4::class)
class RealPackReaderPathTest {
    private lateinit var context: Context
    private lateinit var database: UserDatabase
    private lateinit var repository: UserRepository
    private lateinit var scope: CoroutineScope
    private val container: AppContainer
        get() = (context.applicationContext as IntegrationApplication).container

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(DB)
        database = UserDatabase(context, DB)
        repository = UserRepository(context, database)
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    }

    @After
    fun tearDown() {
        scope.cancel()
        repository.close()
        context.deleteDatabase(DB)
    }

    @Test
    fun realCoreReachesCardDtoForBothVinoContextsAndMujer() = runBlocking {
        val binding = requireBinding()
        val id = importText(
            "Bebimos vino tinto.\n\nMateo vino después de desayunar.\n\n" +
                "Una mujer habló.\n\nSu mujer llegó temprano.",
        )
        val llm = LlmCoordinator(context)
        val controller = ReaderController(id, repository, llm, scope, binding)
        try {
            controller.load()
            val tokens = controller.readerDocument!!.tokens.filter { it.normalized == "vino" }
            assertEquals(2, tokens.size)

            val wine = tapAndRead(controller, tokens[0], 1_000L)
            assertEquals("wine", wine.entry.primary)
            assertEquals("vino", wine.entry.lemma)

            val verb = tapAndRead(controller, tokens[1], 1_500L)
            assertEquals("to come", verb.entry.primary)
            assertEquals("venir", verb.entry.lemma)
            assertTrue(
                "the other vino reading must remain available through More",
                verb.entry.alternatives.any { it.contains("wine", ignoreCase = true) },
            )

            val mujer = controller.readerDocument!!.tokens.filter { it.normalized == "mujer" }
            assertEquals(2, mujer.size)
            val woman = tapAndRead(controller, mujer[0], 2_000L)
            assertEquals("woman", woman.entry.primary)
            val wife = tapAndRead(controller, mujer[1], 2_500L)
            assertEquals("wife", wife.entry.primary)
        } finally {
            controller.close()
            llm.close()
        }
    }

    @Test
    fun approvedSentencesReachTheCardDto() = runBlocking {
        val binding = requireBinding()
        val id = importText(
            "El tiempo y la familia.\n\nEn el parque había niños.\n\n" +
                "Escuchamos música en el coche.\n\nLa música escribió una partitura.\n\n" +
                "Decidieron continuar el paseo juntos.",
        )
        val llm = LlmCoordinator(context)
        val controller = ReaderController(id, repository, llm, scope, binding)
        try {
            controller.load()
            val tokens = controller.readerDocument!!.tokens
            val family = tapAndRead(controller, tokens.first { it.normalized == "familia" }, 1_000L)
            assertEquals("family", family.entry.primary)
            val park = tapAndRead(controller, tokens.first { it.normalized == "parque" }, 2_000L)
            assertEquals("park", park.entry.primary)
            val music = tapAndRead(controller, tokens.first { it.normalized == "música" }, 3_000L)
            assertEquals("music", music.entry.primary)
            assertTrue(music.entry.alternatives.any { it.contains("song", true) })
            val musician = tapAndRead(
                controller,
                tokens.filter { it.normalized == "música" }[1],
                4_000L,
            )
            assertTrue(musician.entry.primary.contains("musician", true))
            val together = tapAndRead(controller, tokens.first { it.normalized == "juntos" }, 5_000L)
            assertEquals("together", together.entry.primary)
        } finally {
            controller.close()
            llm.close()
        }
    }

    @Test
    fun offlineClarifyFailsBeforeLoadingAndWithoutARequest() = runBlocking {
        val binding = requireBinding()
        val id = importText("La ventana está abierta.")
        val offlineLlm = LlmCoordinator(context) { false }
        offlineLlm.saveKey("sk-test-offline-only")
        val controller = ReaderController(id, repository, offlineLlm, scope, binding)
        try {
            controller.load()
            val ventana = controller.readerDocument!!.tokens.first { it.normalized == "ventana" }
            controller.onTokenTap(ventana, 1_000L, 500L)
            waitFor { controller.lookup is LookupUi.Success }
            controller.openCard()
            controller.clarify()
            assertTrue("offline preflight must not enter Loading", controller.ai !is AiUi.Loading)
            waitFor { controller.ai is AiUi.Error }
            val error = controller.ai as AiUi.Error
            assertTrue(
                "expected an explicit offline error, got: ${error.message}",
                error.message.contains("internet", ignoreCase = true),
            )
        } finally {
            offlineLlm.deleteKey()
            controller.close()
            offlineLlm.close()
        }
    }

    @Test
    fun videosUsesTheSourceBackedFormIndexInTheCardPath() = runBlocking {
        val binding = requireBinding()
        val id = importText("Miramos los videos en casa.")
        val llm = LlmCoordinator(context)
        val controller = ReaderController(id, repository, llm, scope, binding)
        try {
            controller.load()
            val videos = controller.readerDocument!!.tokens.first { it.normalized == "videos" }
            controller.onTokenTap(videos, 1_000L, 500L)
            waitFor { controller.lookup !is LookupUi.Loading }
            val lookup = controller.lookup
            assertTrue("videos must not be Missing: $lookup", lookup is LookupUi.Success || lookup is LookupUi.Multiple)
            val entry = when (lookup) {
                is LookupUi.Success -> lookup.entry
                is LookupUi.Multiple -> lookup.entry
                else -> error("unexpected lookup: $lookup")
            }
            assertTrue(
                "expected a video candidate, got ${entry.candidates.map { it.gloss }}",
                entry.candidates.any { it.gloss.contains("video", true) },
            )
        } finally {
            controller.close()
            llm.close()
        }
    }

    /**
     * Production readiness is an explicit assumption, never a silent fixture
     * substitution: without the untracked English pack the binding is absent and a
     * Reader shows the explicit unavailable state (covered separately).
     */
    private fun requireBinding(): LexicalLookupBinding {
        val binding = container.lexicalLookupBinding
        Assume.assumeTrue("English pack is missing from the test APK", binding != null)
        return requireNotNull(binding)
    }

    private fun importText(text: String): String {
        val document = (TxtImporter.importText(text, "real-pack.txt") as ImportResult.Success).document
        return repository.importDocument(document, DocumentSourceKind.PASTE, now = 1000)
    }

    private suspend fun tapAndRead(
        controller: ReaderController,
        token: ReaderToken,
        nowMillis: Long,
    ): LookupUi.Success {
        controller.onTokenTap(token, nowMillis, 500L)
        waitFor { controller.lookup !is LookupUi.Loading }
        return controller.lookup as LookupUi.Success
    }

    private suspend fun waitFor(timeoutMillis: Long = 15_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (!condition()) {
            if (System.currentTimeMillis() > deadline) error("condition not met in ${timeoutMillis}ms")
            delay(20)
        }
    }

    private companion object {
        const val DB = "real-pack-controller-test.db"
    }
}
