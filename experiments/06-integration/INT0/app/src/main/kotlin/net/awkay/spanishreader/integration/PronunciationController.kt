package net.awkay.spanishreader.integration

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal enum class SpeechRate(val value: Float, val label: String) {
    NORMAL(1f, "Normal 1×"), SLOW(.75f, "Slow 0.75×"),
}

internal enum class SpeechOwner { WORD, EXPRESSION, SENTENCE, VOCABULARY, SETTINGS }

internal data class SpeechTarget(val owner: SpeechOwner, val text: String, val sourceKey: String? = null)

internal data class SpeechVoice(
    val id: String,
    val locale: String,
    val label: String,
    val requiresNetwork: Boolean,
    val notInstalled: Boolean,
) {
    val eligible: Boolean
        get() = locale.substringBefore('-').equals("es", ignoreCase = true) && !requiresNetwork && !notInstalled
}

internal data class VoiceChoice(val engine: String, val voice: String)

internal interface PronunciationPreferences {
    var voice: VoiceChoice?
    var rate: SpeechRate
}

internal interface SpeechEngine {
    val name: String
    val label: String
    val voices: List<SpeechVoice>
    val maxInputLength: Int
    fun initialize(ready: (Boolean) -> Unit, event: (String, SpeechEvent) -> Unit)
    fun configure(voice: SpeechVoice, rate: SpeechRate): Boolean
    fun speak(text: String, id: String): Boolean
    fun stop()
    fun shutdown()
}

internal enum class SpeechEvent { START, DONE, ERROR, STOP }
internal enum class SpeechPhase { PREPARING, SPEAKING }

internal data class PronunciationState(
    val target: SpeechTarget? = null,
    val phase: SpeechPhase? = null,
    val message: String? = null,
)

/** Main-thread owner of the only active or pending pronunciation. */
internal class PronunciationController(
    private val scope: CoroutineScope,
    private val preferences: PronunciationPreferences,
    private val createEngine: () -> SpeechEngine,
) {
    var state by mutableStateOf(PronunciationState())
        private set
    var rate by mutableStateOf(preferences.rate)
        private set
    var voices by mutableStateOf<List<SpeechVoice>>(emptyList())
        private set
    var engineLabel by mutableStateOf<String?>(null)
        private set
    var selectedVoice by mutableStateOf<SpeechVoice?>(null)
        private set
    var availability by mutableStateOf<String?>(null)
        private set
    var loadingVoices by mutableStateOf(false)
        private set

    private var engine: SpeechEngine? = null
    private var engineReady = false
    private var readiness: Job? = null
    private var speechTimeout: Job? = null
    private var utterance: String? = null
    private var nextId = 0L
    private var closed = false

    fun prepare() {
        if (closed) return
        val existing = engine
        if (existing != null) {
            if (engineReady) refreshVoices(existing)
            return
        }
        availability = null
        loadingVoices = true
        val adapter = createEngine()
        engine = adapter
        readiness = scope.launch {
            delay(8_000)
            if (engine === adapter && !engineReady) failInitialization(adapter)
        }
        adapter.initialize(ready = { successful ->
            if (engine === adapter) {
                readiness?.cancel()
                if (successful) {
                    engineReady = true
                    loadingVoices = false
                    refreshVoices(adapter)
                    startPending(adapter)
                } else failInitialization(adapter)
            }
        }, event = { id, event ->
            if (engine === adapter && utterance == id) {
                when (event) {
                    SpeechEvent.START -> state = state.copy(phase = SpeechPhase.SPEAKING)
                    SpeechEvent.DONE, SpeechEvent.STOP -> finish()
                    SpeechEvent.ERROR -> fail("Pronunciation failed. Try again.")
                }
            }
        })
    }

    fun toggle(target: SpeechTarget) {
        if (closed) return
        if (state.target == target && state.phase != null) {
            stop()
            return
        }
        stop()
        state = PronunciationState(target, SpeechPhase.PREPARING)
        if (target.text.isBlank()) {
            fail("There is no Spanish text to pronounce.")
            return
        }
        if (engineReady) {
            engine?.let {
                refreshVoices(it)
                startPending(it)
            }
        } else prepare()
    }

    fun stop(target: SpeechTarget? = null) {
        if (target != null && target != state.target) return
        val hadUtterance = utterance != null
        finish()
        if (hadUtterance) engine?.stop()
    }

    fun choose(voice: SpeechVoice?) {
        val adapter = engine?.takeIf { engineReady } ?: return
        if (voice != null && voice !in voices) return
        stop()
        preferences.voice = voice?.let { VoiceChoice(adapter.name, it.id) }
        refreshVoices(adapter)
    }

    fun changeRate(next: SpeechRate) {
        if (rate == next || closed) return
        stop()
        preferences.rate = next
        rate = next
    }

    fun close() {
        if (closed) return
        closed = true
        release()
    }

    fun release() {
        stop()
        readiness?.cancel()
        val adapter = engine
        engine = null
        engineReady = false
        loadingVoices = false
        selectedVoice = null
        voices = emptyList()
        engineLabel = null
        availability = null
        adapter?.shutdown()
    }

    private fun startPending(adapter: SpeechEngine) {
        val target = state.target ?: return
        if (state.phase != SpeechPhase.PREPARING || utterance != null) return
        val voice = selectedVoice
        when {
            target.text.length > adapter.maxInputLength -> fail("This text is too long to pronounce.")
            voice == null -> fail(availability ?: "No installed Spanish voice is available.")
            !adapter.configure(voice, rate) -> {
                refreshVoices(adapter)
                fail("The Spanish voice could not start. Check Pronunciation settings.")
            }
            else -> {
                val id = "pronunciation-${++nextId}"
                utterance = id
                if (!adapter.speak(target.text, id)) {
                    fail("Pronunciation failed. Try again.")
                } else if (utterance == id) {
                    speechTimeout = scope.launch {
                        delay(120_000)
                        if (utterance == id) {
                            fail("Pronunciation timed out. Try again.")
                            adapter.stop()
                        }
                    }
                }
            }
        }
    }

    private fun refreshVoices(adapter: SpeechEngine) {
        engineLabel = adapter.label
        voices = adapter.voices.filter(SpeechVoice::eligible)
            .sortedWith(compareBy({ voicePriority(it.locale) }, { it.locale }, { it.id }))
        val choice = preferences.voice
        selectedVoice = if (choice == null) voices.firstOrNull() else {
            voices.firstOrNull { choice.engine == adapter.name && choice.voice == it.id }
        }
        availability = when {
            choice != null && selectedVoice == null -> "The saved voice is unavailable. Choose another Spanish voice."
            voices.isEmpty() -> "No installed offline Spanish voice. Check system text-to-speech settings."
            else -> null
        }
    }

    private fun failInitialization(adapter: SpeechEngine) {
        engine = null
        engineReady = false
        loadingVoices = false
        adapter.shutdown()
        val message = "Could not start the text-to-speech engine. Check system settings or retry."
        availability = message
        if (state.target != null) fail(message)
    }

    private fun fail(message: String) {
        val target = state.target
        finish()
        state = PronunciationState(target = target, message = message)
    }

    private fun finish() {
        utterance = null
        speechTimeout?.cancel()
        speechTimeout = null
        state = PronunciationState()
    }
}

private fun voicePriority(locale: String): Int = when {
    locale.equals("es-MX", true) -> 0
    locale.equals("es-419", true) -> 1
    locale.equals("es-US", true) -> 2
    else -> 3
}
