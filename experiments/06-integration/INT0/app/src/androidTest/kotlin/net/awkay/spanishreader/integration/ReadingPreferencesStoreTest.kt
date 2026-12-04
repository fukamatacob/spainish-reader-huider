package net.awkay.spanishreader.integration

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Round-trip and fallback behaviour of the app-private display preference store.
 *
 * It runs on a device because `SharedPreferences` is an Android facility; the values
 * themselves are two plain enums.
 */
@RunWith(AndroidJUnit4::class)
class ReadingPreferencesStoreTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        clear()
    }

    @After
    fun tearDown() {
        clear()
    }

    private fun clear() {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun raw() = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    @Test
    fun missingValuesFallBackToLearningNormal() {
        val store = ReadingPreferencesStore(context)
        assertEquals(
            ReadingPreferences(ReadingMode.LEARNING, MarkingIntensity.NORMAL),
            store.load(),
        )
    }

    @Test
    fun aSavedPreferenceRoundTripsAcrossStoreInstances() {
        ReadingPreferencesStore(context).save(
            ReadingPreferences(ReadingMode.READING, MarkingIntensity.SUBTLE),
        )
        // A new instance models a fresh process reading the same app-private file.
        val restored = ReadingPreferencesStore(context).load()
        assertEquals(ReadingMode.READING, restored.mode)
        assertEquals(MarkingIntensity.SUBTLE, restored.intensity)
    }

    @Test
    fun bothValuesAreRetainedIndependently() {
        val store = ReadingPreferencesStore(context)
        store.save(ReadingPreferences(ReadingMode.READING, MarkingIntensity.OFF))
        assertEquals(MarkingIntensity.OFF, store.load().intensity)
        store.save(ReadingPreferences(ReadingMode.LEARNING, MarkingIntensity.OFF))
        assertEquals(ReadingMode.LEARNING, store.load().mode)
        assertEquals("the intensity must survive a mode change", MarkingIntensity.OFF, store.load().intensity)
    }

    @Test
    fun anUnrecognisedOrCorruptedValueFallsBackWithoutThrowing() {
        raw().edit()
            .putString("reading-mode", "SOME_OLD_MODE")
            .putString("marking-intensity", "not-an-int")
            .commit()
        val loaded = ReadingPreferencesStore(context).load()
        assertEquals(ReadingPreferences().mode, loaded.mode)
        assertEquals(ReadingPreferences().intensity, loaded.intensity)
    }

    @Test
    fun aPartiallyCorruptedFileKeepsTheValidHalf() {
        raw().edit()
            .putString("reading-mode", "READING")
            .putString("marking-intensity", "BROKEN")
            .commit()
        val loaded = ReadingPreferencesStore(context).load()
        assertEquals("the valid value is kept", ReadingMode.READING, loaded.mode)
        assertEquals("only the broken value falls back", MarkingIntensity.NORMAL, loaded.intensity)
    }

    /**
     * R01: a key holding a value of the WRONG TYPE, not merely a malformed string.
     *
     * `getString` throws `ClassCastException` in this case, which would abort
     * `AppViewModel` initialization instead of falling back. The other, well-typed value
     * must still be read.
     */
    @Test
    fun aWrongTypeEntryFallsBackWithoutDiscardingTheValidValue() {
        raw().edit()
            .putInt("reading-mode", 7)
            .putString("marking-intensity", "SUBTLE")
            .commit()
        val loaded = ReadingPreferencesStore(context).load()
        assertEquals("a non-string mode falls back", ReadingMode.LEARNING, loaded.mode)
        assertEquals("the correctly typed value is still read", MarkingIntensity.SUBTLE, loaded.intensity)

        // The mirror case: the wrong type on the other key must not discard the mode.
        raw().edit()
            .putString("reading-mode", "READING")
            .putBoolean("marking-intensity", true)
            .commit()
        val mirrored = ReadingPreferencesStore(context).load()
        assertEquals("the correctly typed mode is still read", ReadingMode.READING, mirrored.mode)
        assertEquals("a non-string intensity falls back", MarkingIntensity.NORMAL, mirrored.intensity)
    }

    private companion object {
        const val FILE = "reader-display-preferences"
    }
}
