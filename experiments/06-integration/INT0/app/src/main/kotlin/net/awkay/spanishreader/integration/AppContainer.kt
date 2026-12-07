package net.awkay.spanishreader.integration

import android.content.Context
import android.util.Log
import net.awkay.spanishreader.integration.core.language.DelimitedExpressionIndex
import net.awkay.spanishreader.integration.core.language.DelimitedFormIndex
import net.awkay.spanishreader.integration.core.language.DelimitedLanguagePack
import net.awkay.spanishreader.integration.core.language.LanguageCore
import net.awkay.spanishreader.integration.core.language.LocalLanguageCore
import net.awkay.spanishreader.integration.core.language.contract.LegacyLanguageCoreAdapter
import net.awkay.spanishreader.integration.core.language.contract.ReadOnlyLexicalLookup
import net.awkay.spanishreader.integration.core.userdb.UserRepository
import java.io.Closeable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

class AppContainer(
    context: Context,
    /**
     * Test-only database name override. Production always uses the default file; the
     * override lets instrumentation isolate synthetic rows in their own DB file so
     * the immutable-snapshot protections never have to be weakened.
     */
    databaseName: String? = null,
    /**
     * Test-only draft snapshot name. Production always uses the fixed production file,
     * so instrumentation can never read or overwrite a real user draft.
     */
    draftFileName: String = ImportDraftStore.FILE_NAME,
    llmFactory: (Context) -> LlmCoordinator = { LlmCoordinator(it) },
    val articleImporter: net.awkay.spanishreader.poc05c.web.WebArticleImporter =
        net.awkay.spanishreader.poc05c.web.WebArticleImporter(),
) : Closeable {
    private val appContext = context.applicationContext
    private val pronunciationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    internal var speechFactoryForTest: (() -> SpeechEngine)? = null
    internal var speechPreferencesForTest: PronunciationPreferences? = null
    private val pronunciationDelegate = lazy {
        PronunciationController(pronunciationScope,
            speechPreferencesForTest ?: AndroidPronunciationPreferences(appContext)) {
            speechFactoryForTest?.invoke() ?: AndroidSpeechEngine(appContext)
        }
    }
    internal val pronunciation by pronunciationDelegate

    internal fun pausePronunciation() {
        if (pronunciationDelegate.isInitialized()) pronunciation.stop()
    }

    internal fun releasePronunciation() {
        if (pronunciationDelegate.isInitialized()) pronunciation.release()
    }
    val userRepository: UserRepository by lazy {
        if (databaseName == null) {
            UserRepository(appContext)
        } else {
            UserRepository(appContext, net.awkay.spanishreader.integration.core.userdb.UserDatabase(appContext, databaseName))
        }
    }
    val llm: LlmCoordinator by lazy { llmFactory(appContext) }

    /**
     * The saved import draft. It is outside the User DB on purpose: a draft is not a
     * document until the user commits it, and a >2M-char draft must not enter the schema.
     */
    val importDraftStore: ImportDraftStore by lazy {
        ImportDraftStore(appContext, draftFileName)
    }

    /**
     * App-private display preferences (reading mode and marking intensity). They are
     * deliberately outside the User DB: a display setting must not grow the user schema
     * or participate in its migration.
     */
    val readingPreferences: ReadingPreferencesStore by lazy {
        ReadingPreferencesStore(appContext)
    }

    private data class LanguageCoreState(val core: LanguageCore?, val error: String?)

    /**
     * Internal English pack derived from PoC 02. It is untracked and may be
     * absent in a clean checkout. The English build must not silently fall back
     * to the INT0 fixture: a load failure is exposed as an explicit state.
     */
    private val languageCoreState: LanguageCoreState by lazy {
        val started = System.nanoTime()
        try {
            // Parse while streaming so the 14.5 MB source text is not held a
            // second time next to the meaning graph.
            val pack = appContext.assets.open("int1-english-pack.tsv")
                .bufferedReader(Charsets.UTF_8)
                .useLines { lines -> DelimitedLanguagePack("poc02-en-v0", lines) }
            val expressions = runCatching {
                appContext.assets.open("int1-english-expressions.tsv")
                    .bufferedReader(Charsets.UTF_8)
                    .useLines { lines -> DelimitedExpressionIndex(lines) }
            }.getOrDefault(DelimitedExpressionIndex(emptySequence<String>()))
            val formIndex = runCatching {
                appContext.assets.open("int1-english-forms.tsv").bufferedReader(Charsets.UTF_8)
                    .useLines { lines -> DelimitedFormIndex(lines) }
            }.getOrNull()
            if (BuildConfig.DEBUG) {
                Log.i(
                    "INT1Timing",
                    "formIndex=${formIndex?.formCount ?: 0}",
                )
            }
            LanguageCoreState(
                LocalLanguageCore(pack, expressions = expressions, formIndex = formIndex),
                null,
            )
        } catch (error: Exception) {
            if (BuildConfig.DEBUG) {
                Log.w("INT1Timing", "English pack load failed: ${error::class.simpleName}")
            }
            LanguageCoreState(null, "English language pack unavailable")
        } finally {
            if (BuildConfig.DEBUG) {
                Log.i("INT1Timing", "languageCore load ms=${(System.nanoTime() - started) / 1_000_000}")
            }
        }
    }

    val languageCore: LanguageCore?
        get() = languageCoreState.core

    val languageCoreError: String?
        get() = languageCoreState.error

    /**
     * The one fixed lexical lookup binding for the process. It wraps the existing
     * lazy [LanguageCore] instance through the accepted legacy adapter and the
     * read-only consumer; a second engine or a duplicate resource set is never
     * created. When the required English pack is missing the binding is absent and
     * the Reader shows an explicit unavailable state rather than a fixture
     * fallback.
     */
    val lexicalLookupBinding: LexicalLookupBinding? by lazy {
        val state = languageCoreState
        val core = state.core
        val error = state.error
        if (core == null) {
            if (error != null && BuildConfig.DEBUG) {
                Log.w("INT1Timing", "lexical lookup binding unavailable: $error")
            }
            null
        } else {
            LexicalLookupBinding(
                identity = bindingIdentity(core),
                lookup = ReadOnlyLexicalLookup(LegacyLanguageCoreAdapter(core)),
            )
        }
    }

    /**
     * Identity of the fixed binding that participates in every cache key: the
     * public contract version, the adapter implementation and the pack version.
     */
    private fun bindingIdentity(core: LanguageCore): String =
        "legacy-adapter/1|contract/${net.awkay.spanishreader.integration.core.language.contract.LexicalLookupPort.CONTRACT_VERSION}|pack/${core.version}"

    override fun close() {
        if (pronunciationDelegate.isInitialized()) pronunciation.close()
        pronunciationScope.cancel()
        runCatching { userRepository.close() }
        runCatching { llm.close() }
    }
}
