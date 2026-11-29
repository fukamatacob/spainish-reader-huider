package net.awkay.spanishreader.integration

import android.content.Context
import android.util.Log
import net.awkay.spanishreader.integration.core.dictionary.DictionaryInstaller
import net.awkay.spanishreader.integration.core.dictionary.DictionaryLookup
import net.awkay.spanishreader.integration.core.language.DelimitedExpressionIndex
import net.awkay.spanishreader.integration.core.language.DelimitedFormIndex
import net.awkay.spanishreader.integration.core.language.DelimitedLanguagePack
import net.awkay.spanishreader.integration.core.language.LanguageCore
import net.awkay.spanishreader.integration.core.language.LocalLanguageCore
import net.awkay.spanishreader.integration.core.userdb.UserRepository
import java.io.Closeable

class AppContainer(context: Context) : Closeable {
    private val appContext = context.applicationContext
    val userRepository: UserRepository by lazy { UserRepository(appContext) }
    val dictionary: DictionaryLookup by lazy { DictionaryInstaller.open(appContext) }
    val llm: LlmCoordinator by lazy { LlmCoordinator(appContext) }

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

    override fun close() {
        runCatching { dictionary.close() }
        runCatching { userRepository.close() }
        runCatching { llm.close() }
    }
}
