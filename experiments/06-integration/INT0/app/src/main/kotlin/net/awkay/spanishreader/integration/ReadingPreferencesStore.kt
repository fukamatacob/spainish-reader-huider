package net.awkay.spanishreader.integration

import android.content.Context

/**
 * The two non-sensitive display preferences.
 *
 * Defaults are Learning + Normal, which is exactly the appearance before this change.
 * Immutable for Compose: the value is passed down as state, and an unstable parameter
 * whose default allocates a fresh instance would invalidate the reader paragraphs on
 * every recomposition.
 */
@androidx.compose.runtime.Immutable
data class ReadingPreferences(
    val mode: ReadingMode = ReadingMode.LEARNING,
    val intensity: MarkingIntensity = MarkingIntensity.NORMAL,
)

/**
 * App-private storage for [ReadingPreferences].
 *
 * This is deliberately a small `SharedPreferences` file: the values are two enums, they
 * are not user documents, and the User DB schema must not grow for a display setting.
 * Missing or unrecognised values fall back to the defaults instead of failing.
 */
class ReadingPreferencesStore(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun load(): ReadingPreferences = ReadingPreferences(
        mode = readEnum(MODE_KEY, ReadingMode.entries, ReadingPreferences().mode),
        intensity = readEnum(INTENSITY_KEY, MarkingIntensity.entries, ReadingPreferences().intensity),
    )

    fun save(preferences: ReadingPreferences) {
        this.preferences.edit()
            .putString(MODE_KEY, preferences.mode.name)
            .putString(INTENSITY_KEY, preferences.intensity.name)
            .apply()
    }

    /**
     * Reads one enum by its explicit name.
     *
     * An absent key, a value written by an older build, a corrupted entry, or a value
     * stored with a different type all resolve to [fallback] rather than throwing.
     * `getString` would itself throw a `ClassCastException` when the key holds a
     * non-string, so the entry is inspected through [android.content.SharedPreferences.getAll]
     * and typed with a safe cast.
     */
    private fun <T : Enum<T>> readEnum(key: String, values: List<T>, fallback: T): T {
        val stored = preferences.all[key] as? String ?: return fallback
        return values.firstOrNull { it.name == stored } ?: fallback
    }

    private companion object {
        const val FILE = "reader-display-preferences"
        const val MODE_KEY = "reading-mode"
        const val INTENSITY_KEY = "marking-intensity"
    }
}
