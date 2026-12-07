package net.awkay.spanishreader.integration

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice

internal class AndroidSpeechEngine(context: Context) : SpeechEngine {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var engine: TextToSpeech? = null

    override val name get() = engine?.defaultEngine.orEmpty()
    override val label get() = runCatching { engine?.engines?.firstOrNull { it.name == name }?.label }.getOrNull()
        ?: name.ifBlank { "System text-to-speech" }
    override val voices get() = runCatching { engine?.voices.orEmpty().map(Voice::asSpeechVoice) }.getOrDefault(emptyList())
    override val maxInputLength get() = TextToSpeech.getMaxSpeechInputLength()

    override fun initialize(ready: (Boolean) -> Unit, event: (String, SpeechEvent) -> Unit) {
        try {
            engine = TextToSpeech(app) { status ->
                main.post { if (engine != null) ready(status == TextToSpeech.SUCCESS) }
            }
            engine?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String) = send(id, SpeechEvent.START)
                override fun onDone(id: String) = send(id, SpeechEvent.DONE)
                @Deprecated("Deprecated in Android")
                override fun onError(id: String) = send(id, SpeechEvent.ERROR)
                override fun onError(id: String, errorCode: Int) = send(id, SpeechEvent.ERROR)
                override fun onStop(id: String, interrupted: Boolean) = send(id, SpeechEvent.STOP)

                private fun send(id: String, value: SpeechEvent) {
                    main.post { event(id, value) }
                }
            })
        } catch (_: RuntimeException) {
            main.post { ready(false) }
        }
    }

    override fun configure(voice: SpeechVoice, rate: SpeechRate): Boolean = runCatching {
        val tts = engine ?: return false
        val installed = tts.voices.orEmpty().firstOrNull {
            it.name == voice.id && it.asSpeechVoice().eligible && it.locale.toLanguageTag() == voice.locale
        } ?: return false
        if (tts.setVoice(installed) != TextToSpeech.SUCCESS) return false
        val configured = tts.voice?.asSpeechVoice()
        configured?.eligible == true && configured.id == voice.id && configured.locale == voice.locale &&
            tts.setSpeechRate(rate.value) == TextToSpeech.SUCCESS
    }.getOrDefault(false)

    override fun speak(text: String, id: String): Boolean = runCatching {
        engine?.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), id) == TextToSpeech.SUCCESS
    }.getOrDefault(false)

    override fun stop() { runCatching { engine?.stop() } }

    override fun shutdown() {
        val tts = engine
        engine = null
        runCatching { tts?.shutdown() }
    }
}

private fun Voice.asSpeechVoice() = SpeechVoice(
    name, locale.toLanguageTag(), locale.getDisplayName(java.util.Locale.ENGLISH),
    isNetworkConnectionRequired, TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED in features.orEmpty(),
)

internal class AndroidPronunciationPreferences(context: Context) : PronunciationPreferences {
    private val store = context.getSharedPreferences("pronunciation", Context.MODE_PRIVATE)

    override var voice: VoiceChoice?
        get() {
            val engine = store.getString("engine", null) ?: return null
            val voice = store.getString("voice", null) ?: return null
            return VoiceChoice(engine, voice)
        }
        set(value) {
            store.edit().putString("engine", value?.engine).putString("voice", value?.voice).apply()
        }

    override var rate: SpeechRate
        get() = SpeechRate.entries.firstOrNull { it.name == store.getString("rate", null) } ?: SpeechRate.NORMAL
        set(value) { store.edit().putString("rate", value.name).apply() }
}
