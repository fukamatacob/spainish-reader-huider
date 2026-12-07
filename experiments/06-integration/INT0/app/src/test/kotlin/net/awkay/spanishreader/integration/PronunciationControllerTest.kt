package net.awkay.spanishreader.integration

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PronunciationControllerTest {
    private val word = SpeechTarget(SpeechOwner.WORD, "comió")
    private val phrase = SpeechTarget(SpeechOwner.EXPRESSION, "se dio cuenta de")
    private val sentence = SpeechTarget(SpeechOwner.SENTENCE, "Si no quieres hacerlo, también está bien.")
    private val saved = SpeechTarget(SpeechOwner.VOCABULARY, "hablar")
    private val sample = SpeechTarget(SpeechOwner.SETTINGS, "Hola. Me gusta leer en español.")

    @Test fun lazyInitializationNeverSpeaksWhenCancelledOrClosed() = runTest {
        val rig = rig()
        assertFalse(rig.engine.initialized)
        rig.controller.toggle(word)
        assertEquals(SpeechPhase.PREPARING, rig.controller.state.phase)
        rig.controller.toggle(word)
        rig.engine.ready(true)
        assertTrue(rig.engine.spoken.isEmpty())

        rig.controller.toggle(word)
        assertEquals(listOf(word.text), rig.engine.spoken.map { it.first })
        rig.controller.release()
        assertEquals(1, rig.engine.shutdowns)
        assertEquals(PronunciationState(), rig.controller.state)
        rig.controller.toggle(phrase)
        rig.controller.close()
        rig.engine.ready(true)
        assertEquals(listOf(word.text), rig.engine.spoken.map { it.first })
        assertEquals(2, rig.engine.shutdowns)
    }

    @Test fun exactTargetsAndBothSpeedsWithOneOwnerAndLateCallbacks() = runTest {
        val r = rig()
        r.controller.prepare()
        r.engine.ready(true)
        assertTrue(r.engine.spoken.isEmpty())
        val targets = listOf(word, phrase, sentence, saved, sample)
        for ((i, target) in targets.withIndex()) {
            if (i == 2) r.controller.changeRate(SpeechRate.SLOW)
            r.controller.toggle(target)
            val (text, id) = r.engine.spoken.last()
            assertEquals(target.text, text)
            assertEquals(if (i < 2) SpeechRate.NORMAL else SpeechRate.SLOW, r.engine.configured.last().second)
            r.engine.event(id, SpeechEvent.START)
            assertEquals(SpeechPhase.SPEAKING, r.controller.state.phase)
            r.engine.spoken.dropLast(1).lastOrNull()?.let { (_, stale) ->
                r.engine.event(stale, SpeechEvent.ERROR)
                r.engine.event(stale, SpeechEvent.DONE)
                r.engine.event(stale, SpeechEvent.STOP)
                assertEquals(target, r.controller.state.target)
            }
        }
        assertEquals(targets.map { it.text }, r.engine.spoken.map { it.first })
        assertEquals(4, r.engine.stops)
        r.controller.stop(word)
        assertEquals(sample, r.controller.state.target)
        r.engine.event(r.engine.spoken.last().second, SpeechEvent.DONE)
        assertEquals(PronunciationState(), r.controller.state)
    }

    @Test fun onlyInstalledOfflineSpanishAndExplicitUnavailablePreference() = runTest {
        val r = rig()
        r.engine.voices = listOf(voice("es-ES"), voice("es-US"), voice("es-419"), voice("es-MX"),
            voice("es-AR", network = true), voice("es-CO", missing = true), voice("en-US"))
        r.controller.prepare()
        r.engine.ready(true)
        assertEquals(listOf("es-MX", "es-419", "es-US", "es-ES"), r.controller.voices.map { it.locale })
        assertEquals("es-MX", r.controller.selectedVoice?.locale)
        r.controller.choose(r.engine.voices.first())
        assertEquals(VoiceChoice("fake.engine", "es-ES"), r.prefs.voice)
        r.controller.toggle(word)
        assertEquals("es-ES", r.engine.configured.last().first.locale)

        r.engine.voices = r.engine.voices.drop(1)
        r.controller.toggle(phrase)
        assertEquals(1, r.engine.spoken.size)
        assertTrue(r.controller.state.message.orEmpty().contains("saved voice"))
        r.controller.choose(null)
        r.controller.toggle(phrase)
        assertEquals("es-MX", r.engine.configured.last().first.locale)
    }

    @Test fun savedChoiceOverridesLocalePriorityAfterRecreationAndEngineMismatchDoesNotFallBack() = runTest {
        val r = rig()
        r.prefs.voice = VoiceChoice("fake.engine", "es-ES")
        r.prefs.rate = SpeechRate.SLOW
        val restored = PronunciationController(backgroundScope, r.prefs) { r.engine }
        r.engine.voices = listOf(voice("es-MX"), voice("es-ES"))
        restored.toggle(word)
        r.engine.ready(true)
        assertEquals("es-ES", r.engine.configured.single().first.id)
        assertEquals(SpeechRate.SLOW, r.engine.configured.single().second)
        restored.stop()
        r.prefs.voice = VoiceChoice("another.engine", "es-ES")
        restored.toggle(word)
        assertNull(restored.selectedVoice)
        assertEquals(1, r.engine.spoken.size)
    }

    @Test fun noPackConfigAndSynchronousOrAsynchronousFailuresNeverFallBack() = runTest {
        val r = rig()
        r.engine.voices = listOf(voice("es-US", network = true), voice("es-MX", missing = true), voice("en-US"))
        r.controller.toggle(word)
        r.engine.ready(true)
        assertTrue(r.controller.state.message.orEmpty().contains("offline Spanish"))
        assertTrue(r.engine.configured.isEmpty())
        r.engine.voices = listOf(voice("es-US"))
        r.engine.configurationSucceeds = false
        r.controller.toggle(word)
        assertEquals(0, r.engine.spoken.size)
        r.engine.configurationSucceeds = true
        r.engine.speakSucceeds = false
        r.controller.toggle(word)
        assertNull(r.controller.state.phase)
        assertNotNull(r.controller.state.message)
        r.engine.speakSucceeds = true
        r.controller.toggle(word)
        r.engine.event(r.engine.spoken.last().second, SpeechEvent.ERROR)
        assertNotNull(r.controller.state.message)
        r.controller.toggle(word)
        r.engine.event(r.engine.spoken.last().second, SpeechEvent.STOP)
        assertEquals(PronunciationState(), r.controller.state)
    }

    @Test fun boundsInitAndInputWithoutTruncatingSource() = runTest {
        val r = rig()
        r.controller.toggle(word)
        r.engine.ready(false)
        assertTrue(r.controller.state.message.orEmpty().contains("start"))
        r.controller.toggle(word)
        advanceTimeBy(8_001)
        runCurrent()
        assertEquals(2, r.engine.shutdowns)
        val readyAfterTimeout = r.engine.ready
        readyAfterTimeout(true)
        assertTrue(r.engine.spoken.isEmpty())
        r.controller.toggle(SpeechTarget(SpeechOwner.WORD, " "))
        assertTrue(r.controller.state.message.orEmpty().contains("no Spanish text"))
        r.controller.toggle(SpeechTarget(SpeechOwner.SENTENCE, "a".repeat(4001)))
        r.engine.ready(true)
        assertTrue(r.controller.state.message.orEmpty().contains("too long"))
        assertTrue(r.engine.spoken.isEmpty())
    }

    private fun TestScope.rig(): Rig {
        val prefs = object : PronunciationPreferences {
            override var voice: VoiceChoice? = null
            override var rate = SpeechRate.NORMAL
        }
        val engine = FakeEngine()
        return Rig(PronunciationController(backgroundScope, prefs) { engine }, engine, prefs)
    }

    private data class Rig(val controller: PronunciationController, val engine: FakeEngine, val prefs: PronunciationPreferences)

    private class FakeEngine : SpeechEngine {
        override val name = "fake.engine"
        override val label = "Fake"
        override var voices = listOf(voice("es-MX"))
        override val maxInputLength = 4000
        var initialized = false
        var shutdowns = 0
        var stops = 0
        var configurationSucceeds = true
        var speakSucceeds = true
        lateinit var ready: (Boolean) -> Unit
        lateinit var event: (String, SpeechEvent) -> Unit
        val spoken = mutableListOf<Pair<String, String>>()
        val configured = mutableListOf<Pair<SpeechVoice, SpeechRate>>()

        override fun initialize(ready: (Boolean) -> Unit, event: (String, SpeechEvent) -> Unit) {
            initialized = true
            this.ready = ready
            this.event = event
        }

        override fun configure(voice: SpeechVoice, rate: SpeechRate): Boolean {
            configured += voice to rate
            return configurationSucceeds
        }

        override fun speak(text: String, id: String): Boolean {
            spoken += text to id
            return speakSucceeds
        }

        override fun stop() { stops++ }
        override fun shutdown() { shutdowns++ }
    }

    private companion object {
        fun voice(locale: String, network: Boolean = false, missing: Boolean = false) =
            SpeechVoice(locale, locale, locale, network, missing)
    }
}
