package net.awkay.spanishreader.integration

import android.content.SharedPreferences
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import java.text.Normalizer
import java.util.Locale
import net.awkay.spanishreader.integration.core.userdb.LearningUnitRef
import net.awkay.spanishreader.integration.core.userdb.SavedWordStatus
import net.awkay.spanishreader.integration.core.userdb.VocabularyEntry
import net.awkay.spanishreader.poc05d.llm.CefrLevel
import net.awkay.spanishreader.poc05d.llm.LearningTextLength

enum class StudioMode(val label: String) {
    GENERATE("Generate text"), ADAPT("Adapt with AI"), PRACTICE("Practice vocabulary"),
}

enum class StudioVariant(val prompt: String) {
    LATIN_AMERICAN("Latin American Spanish"), EUROPEAN("European Spanish"),
}

data class StudioSettings(
    val level: CefrLevel = CefrLevel.A2,
    val variant: StudioVariant = StudioVariant.LATIN_AMERICAN,
    val length: LearningTextLength = LearningTextLength.MEDIUM,
    val shorter: Boolean = false,
    val adaptPinned: Boolean = false,
) {
    fun save(prefs: SharedPreferences) {
        prefs.edit()
            .putString("level", level.name)
            .putString("variant", variant.name)
            .putString("length", length.name)
            .putBoolean("shorter", shorter)
            .putBoolean("adaptPinned", adaptPinned)
            .apply()
    }

    companion object {
        fun load(prefs: SharedPreferences) = StudioSettings(
            level = CefrLevel.entries.find { it.name == prefs.getString("level", null) } ?: CefrLevel.A2,
            variant = StudioVariant.entries.find { it.name == prefs.getString("variant", null) }
                ?: StudioVariant.LATIN_AMERICAN,
            length = LearningTextLength.entries.find { it.name == prefs.getString("length", null) }
                ?: LearningTextLength.MEDIUM,
            shorter = prefs.getBoolean("shorter", false),
            adaptPinned = prefs.getBoolean("adaptPinned", false),
        )
    }
}

data class StudioPinned(val words: List<String>, val excluded: Int)

internal fun selectStudioPinned(entries: List<VocabularyEntry>): StudioPinned {
    val pins = entries.filter { it.status == SavedWordStatus.PINNED }
        .sortedWith(compareByDescending<VocabularyEntry> { it.lastEncounterAt }
            .thenBy { it.unit is LearningUnitRef.Provisional }.thenBy { it.unit.id })
    val seen = mutableSetOf<Pair<String, String>>()
    val words = pins.mapNotNull { entry ->
        val term = (if (entry.unit is LearningUnitRef.Provisional) entry.displayForm else entry.heading).trim()
        val gloss = entry.gloss.orEmpty().trim()
        if (term.isEmpty() || term.length > 80 || !seen.add(normalized(term) to normalized(gloss))) {
            null
        } else {
            "$term — $gloss".takeIf { gloss.isNotEmpty() && it.length <= 80 } ?: term
        }
    }.take(20)
    return StudioPinned(words, pins.size - words.size)
}

private fun normalized(value: String): String =
    Normalizer.normalize(value.replace(Regex("\\s+"), " "), Normalizer.Form.NFC).lowercase(Locale.ROOT)

@Composable
internal fun TextStudioScreen(vm: AppViewModel) {
    val mode = vm.studioMode
    val settings = vm.studioSettings
    val pinned = vm.studioPinned
    val ready = !vm.studioRunning &&
        (mode != StudioMode.GENERATE || vm.studioTopic.isNotBlank()) &&
        (!vm.studioUsePinned || !pinned?.words.isNullOrEmpty())
    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        TextButton(onClick = vm::leaveTextStudio) { Text(if (vm.studioRunning) "Cancel" else "Back") }
        Text(mode.label, style = LibraryType.screenTitle)
        Text(
            if (mode == StudioMode.ADAPT) {
                "Sends this source text and any selected words to DeepSeek. Requests may incur charges."
            } else {
                "Sends the topic and any selected words to DeepSeek. Requests may incur charges."
            },
        )
        if (mode != StudioMode.ADAPT) {
            OutlinedTextField(
                value = vm.studioTopic,
                onValueChange = { if (it.length <= 300) vm.editStudioTopic(it) },
                label = { Text(if (mode == StudioMode.PRACTICE) "Topic (optional)" else "Topic") },
                modifier = Modifier.fillMaxWidth().testTag("studio-topic"),
            )
        }
        StudioChoice("Level", settings.level, CefrLevel.entries, { it.name }) {
            vm.editStudioSettings(settings.copy(level = it))
        }
        StudioChoice("Spanish", settings.variant, StudioVariant.entries, { it.prompt }) {
            vm.editStudioSettings(settings.copy(variant = it))
        }
        if (mode == StudioMode.ADAPT) {
            StudioChoice("Length", settings.shorter, listOf(false, true),
                { if (it) "About half the source" else "About the source length" }) {
                vm.editStudioSettings(settings.copy(shorter = it))
            }
        } else {
            StudioChoice("Length", settings.length, LearningTextLength.entries, {
                when (it) {
                    LearningTextLength.SHORT -> "Short · 150–250 words"
                    LearningTextLength.MEDIUM -> "Medium · 300–500 words"
                    LearningTextLength.LONG -> "Long · 600–800 words"
                }
            }) { vm.editStudioSettings(settings.copy(length = it)) }
        }
        if (mode != StudioMode.PRACTICE) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Switch(checked = vm.studioUsePinned, onCheckedChange = vm::useStudioPinned)
                Text("Include pinned words")
            }
        }
        if (vm.studioUsePinned) {
            when {
                pinned == null -> Text("Waiting for pinned words.")
                pinned.words.isEmpty() -> Text(
                    if (mode == StudioMode.PRACTICE) "Pin words in Vocabulary to start practicing."
                    else "Pin words in Vocabulary or turn off pinned words.",
                )
                else -> Text(pinned.words.joinToString("\n"), modifier = Modifier.testTag("studio-selected-words"))
            }
            if (pinned != null) Text("${pinned.words.size} selected · ${pinned.excluded} excluded")
        }
        vm.studioError?.let { Text(it, modifier = Modifier.testTag("studio-error")) }
        Button(
            enabled = ready,
            onClick = vm::requestStudioText,
            modifier = Modifier.fillMaxWidth().testTag("studio-request"),
        ) {
            Text(when {
                vm.studioRunning -> "Preparing text…"
                vm.studioError != null -> "Retry"
                else -> mode.label
            })
        }
    }
}

@Composable
private fun <T> StudioChoice(label: String, current: T, options: List<T>, text: (T) -> String, choose: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        TextButton(onClick = { expanded = true }) { Text("$label · ${text(current)}") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(text(option)) }, onClick = {
                    expanded = false
                    choose(option)
                })
            }
        }
    }
}
