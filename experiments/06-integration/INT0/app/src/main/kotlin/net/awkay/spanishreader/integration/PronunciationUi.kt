package net.awkay.spanishreader.integration

import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect

internal val LocalPronunciation = staticCompositionLocalOf<PronunciationController?> { null }

@Composable
internal fun SpeakButton(target: SpeechTarget, label: String, modifier: Modifier = Modifier) {
    val speech = LocalPronunciation.current ?: return
    DisposableEffect(speech, target) {
        onDispose { speech.stop(target) }
    }
    val state = speech.state.takeIf { it.target == target }
    val active = state?.phase != null
    val description = if (active) "Stop pronunciation" else label
    IconButton(
        onClick = { speech.toggle(target) },
        modifier = modifier.size(48.dp).testTag("pronounce-${target.owner.name.lowercase()}")
            .semantics {
                contentDescription = description
                if (state?.phase == SpeechPhase.PREPARING) stateDescription = "Preparing pronunciation"
                if (state?.phase == SpeechPhase.SPEAKING) stateDescription = "Speaking"
            },
    ) {
        if (state?.phase == SpeechPhase.PREPARING) {
            CircularProgressIndicator(Modifier.size(18.dp), color = ReaderColors.burntOrange, strokeWidth = 2.dp)
        } else {
            Icon(
                if (active) Icons.Filled.Stop else Icons.AutoMirrored.Outlined.VolumeUp,
                contentDescription = null,
                tint = ReaderColors.burntOrange,
            )
        }
    }
}

@Composable
internal fun PronunciationNotice(vararg targets: SpeechTarget) {
    val state = LocalPronunciation.current?.state ?: return
    val message = state.message?.takeIf { state.target in targets } ?: return
    Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = AirType.body, color = ReaderColors.error)
}

@Composable
internal fun PronunciationSpeed() {
    val speech = LocalPronunciation.current ?: return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        SpeechRate.entries.forEach { speed ->
            val selected = speech.rate == speed
            TextButton(
                onClick = { speech.changeRate(speed) },
                modifier = Modifier.heightIn(min = 48.dp).testTag("pronounce-rate-${speed.name.lowercase()}")
                    .semantics { stateDescription = if (selected) "Selected" else "Not selected" },
            ) {
                Text(speed.label, style = if (selected) AirType.label else AirType.meta,
                    color = if (selected) ReaderColors.burntOrange else ReaderColors.inkMuted)
            }
        }
    }
}

@Composable
internal fun PronunciationSettings() {
    val speech = LocalPronunciation.current ?: return
    val context = LocalContext.current
    var manualVoice by remember { mutableStateOf(false) }
    var settingsUnavailable by remember { mutableStateOf(false) }
    val sample = SpeechTarget(SpeechOwner.SETTINGS, "Hola. Me gusta leer en español.")
    LifecycleResumeEffect(speech) {
        speech.prepare()
        onPauseOrDispose { speech.stop(sample) }
    }
    Column(
        Modifier.fillMaxWidth().testTag("pronunciation-settings"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HorizontalDivider(color = ReaderColors.outline)
        Text("Pronunciation", style = LibraryType.sectionTitle)
        speech.engineLabel?.let { Text(it, style = LibraryType.meta) }
        if (speech.loadingVoices) Text("Checking installed Spanish voices…", style = LibraryType.ui)
        speech.availability?.let { Text(it, style = LibraryType.ui) }
        speech.selectedVoice?.let { Text("${it.label} · ${it.id}", style = LibraryType.ui) }
        if (speech.voices.isNotEmpty()) {
            TextButton(onClick = { manualVoice = !manualVoice }, modifier = Modifier.testTag("pronounce-choose-voice")) {
                Text(if (manualVoice) "Hide voices" else "Choose voice")
            }
            if (manualVoice) {
                TextButton(onClick = { speech.choose(null); manualVoice = false }) { Text("Use automatic voice") }
                Column(Modifier.selectableGroup()) {
                    speech.voices.forEach { voice ->
                        val selected = speech.selectedVoice == voice
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .selectable(selected, role = Role.RadioButton, onClick = {
                                    speech.choose(voice)
                                    manualVoice = false
                                }),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            RadioButton(selected = selected, onClick = null)
                            Column {
                                Text(voice.label, style = LibraryType.ui)
                                Text(voice.id, style = LibraryType.meta)
                            }
                        }
                    }
                }
            }
        }
        PronunciationSpeed()
        Row(verticalAlignment = Alignment.CenterVertically) {
            SpeakButton(sample, "Play Spanish sample")
            Text("Listen to a sample", style = LibraryType.ui)
        }
        if (speech.state.message != speech.availability) PronunciationNotice(sample)
        if (speech.availability != null && !speech.loadingVoices) {
            TextButton(onClick = speech::prepare) { Text("Check voices again") }
        }
        TextButton(onClick = {
            val actions = listOf("com.android.settings.TTS_SETTINGS", TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)
            settingsUnavailable = actions.none { action ->
                try {
                    context.startActivity(Intent(action))
                    true
                } catch (_: ActivityNotFoundException) {
                    false
                } catch (_: SecurityException) {
                    false
                }
            }
        }) { Text("System text-to-speech settings") }
        if (settingsUnavailable) Text("Open text-to-speech settings from Android Settings.", style = LibraryType.ui)
    }
}
