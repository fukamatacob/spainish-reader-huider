package net.awkay.spanishreader.integration

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.provider.Settings
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PronunciationPlatformSmokeTest {
    @Test fun installedSpanishEngineInAirplaneMode() {
        val instrument = InstrumentationRegistry.getInstrumentation()
        val context = instrument.targetContext
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val airplane = Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0)
        val internet = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        assertEquals(1, airplane)
        assertFalse(internet)

        val engine = AndroidSpeechEngine(context)
        val ready = CountDownLatch(1)
        var initialized = false
        var terminal = CountDownLatch(1)
        val events = mutableListOf<SpeechEvent>()
        fun log(message: String) {
            instrument.sendStatus(0, Bundle().apply { putString("pronunciation", message) })
        }

        try {
            instrument.runOnMainSync {
                engine.initialize(ready = { initialized = it; ready.countDown() }, event = { _, event ->
                    events += event
                    if (event != SpeechEvent.START) terminal.countDown()
                })
            }
            if (!ready.await(10, TimeUnit.SECONDS) || !initialized) {
                log("LIMITATION: system engine unavailable; airplane=1, activeInternet=false")
                return
            }
            lateinit var eligible: List<SpeechVoice>
            instrument.runOnMainSync {
                val inventory = engine.voices.filter { it.locale.substringBefore('-') == "es" }
                eligible = inventory.filter(SpeechVoice::eligible)
                log("engine=${engine.name} label=${engine.label} airplane=1 activeInternet=false")
                log("Spanish metadata=" + inventory.joinToString { "${it.id}:${it.locale}:network=${it.requiresNetwork}:notInstalled=${it.notInstalled}" })
            }
            val voice = eligible.firstOrNull()
            if (voice == null) {
                log("LIMITATION: no installed offline Spanish voice; no utterance submitted")
                return
            }
            val examples = listOf("Hola. Me gusta leer en español.", "comió", "Si no quieres, no pasa nada.")
            examples.forEachIndexed { index, text ->
                terminal = CountDownLatch(1)
                instrument.runOnMainSync {
                    events.clear()
                    assertTrue(engine.configure(voice, if (index == 2) SpeechRate.SLOW else SpeechRate.NORMAL))
                    assertTrue(engine.speak(text, "offline-smoke-$index"))
                }
                assertTrue("No terminal callback for utterance $index", terminal.await(15, TimeUnit.SECONDS))
                log("voice=${voice.id} locale=${voice.locale} sample=$index callbacks=$events")
                assertEquals(listOf(SpeechEvent.START, SpeechEvent.DONE), events)
            }
        } finally {
            instrument.runOnMainSync { engine.stop(); engine.shutdown() }
        }
    }
}
