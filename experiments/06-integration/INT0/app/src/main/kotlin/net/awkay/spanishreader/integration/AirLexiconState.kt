package net.awkay.spanishreader.integration

import java.text.Normalizer
import androidx.compose.ui.geometry.Rect
import net.awkay.spanishreader.poc05d.llm.ClarifyWordResponse
import net.awkay.spanishreader.poc05d.llm.TeachingGrammarRequest
import net.awkay.spanishreader.poc05d.llm.TeachingGrammarResponse

enum class AirOperation(val title: String, val language: String = "en", val isWord: Boolean = false) {
    CLARIFY("Clarify", isWord = true),
    WORD_RU("Translate to Russian", "ru", true),
    SENTENCE_EN("Translate sentence"),
    SENTENCE_RU("Translate to Russian", "ru"),
    GRAMMAR("Grammar breakdown"),
}

sealed interface AirAnswer {
    data class Word(val response: ClarifyWordResponse) : AirAnswer
    data class Text(val text: String) : AirAnswer
    data class Grammar(val analysis: TeachingGrammarResponse) : AirAnswer
}

data class AirSlot(
    val request: TeachingGrammarRequest? = null,
    val answer: AirAnswer? = null,
    val error: String? = null,
    val loading: Boolean = false,
)

internal fun exactAirGloss(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFC)
    .replace(Regex("[\\p{Z}\\s]+"), " ").trim()

internal data class AirGlosses(val primary: String?, val secondary: List<String>, val dictionaryOnly: Boolean)

internal fun airGlosses(context: String?, dictionary: List<String>, sameSpan: Boolean): AirGlosses {
    val glosses = dictionary.filter(String::isNotBlank)
    if (context.isNullOrBlank()) return AirGlosses(glosses.firstOrNull(), glosses.drop(1), glosses.isNotEmpty())
    val secondary = if (sameSpan) glosses.filter { exactAirGloss(it) != exactAirGloss(context) } else emptyList()
    return AirGlosses(context, secondary, false)
}

internal fun isAirDisplayAdmitted(display: Rect, viewport: Rect, body: Rect): Boolean =
    display.width > 0 && display.height > 0 &&
        display.left >= maxOf(viewport.left, body.left) && display.top >= maxOf(viewport.top, body.top) &&
        display.right <= minOf(viewport.right, body.right) && display.bottom <= minOf(viewport.bottom, body.bottom)

/** The visible candidate set is final only after both admitted local lookups settle. */
internal fun bubbleTranslationPending(
    dictionaryPending: Boolean,
    contextualEnabled: Boolean,
    contextualState: String?,
): Boolean = dictionaryPending || contextualEnabled && (contextualState == null || contextualState == "LOADING")
