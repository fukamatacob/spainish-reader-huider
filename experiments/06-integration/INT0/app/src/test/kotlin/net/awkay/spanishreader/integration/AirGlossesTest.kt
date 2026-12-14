package net.awkay.spanishreader.integration

import org.junit.Assert.*
import org.junit.Test

class AirGlossesTest {
    @Test
    fun bubbleDoesNotExposeAProvisionalDictionaryResult() {
        org.junit.Assert.assertTrue(bubbleTranslationPending(false, true, null))
        org.junit.Assert.assertTrue(bubbleTranslationPending(false, true, "LOADING"))
        org.junit.Assert.assertTrue(bubbleTranslationPending(true, true, "OK"))
        listOf("OK", "ABSTAIN", "UNAVAILABLE", "ERROR").forEach {
            org.junit.Assert.assertFalse(bubbleTranslationPending(false, true, it))
        }
        org.junit.Assert.assertFalse(bubbleTranslationPending(false, false, null))
    }

    @Test fun exactDedupPreservesOpaqueGlossesAndDifferentForms() {
        assertEquals(emptyList<String>(), airGlosses("reduction", listOf(" reduction "), true).secondary)
        assertEquals(listOf("scheme", "the establishment"),
            airGlosses("system", listOf("system", "scheme", "the establishment"), true).secondary)
        assertEquals(listOf("system; scheme"), airGlosses("system", listOf("system; scheme"), true).secondary)
        assertEquals(listOf("manufacturer"), airGlosses("manufacturers", listOf("manufacturer"), true).secondary)
        assertEquals(listOf("fan, supporter; hobbyist; amateur"),
            airGlosses("fans", listOf("fan, supporter; hobbyist; amateur"), true).secondary)
        assertEquals(emptyList<String>(), airGlosses("along with", listOf("to combine"), false).secondary)
    }

    @Test fun fallbackAndNormalization() {
        assertEquals(AirGlosses("manufacturer", emptyList(), true), airGlosses(null, listOf("manufacturer"), true))
        assertEquals(AirGlosses("fans", emptyList(), false), airGlosses("fans", emptyList(), true))
        assertEquals(AirGlosses(null, emptyList(), false), airGlosses(null, emptyList(), true))
        assertEquals(exactAirGloss("a\u00A0reducio\u0301n"), "a redución")
        assertNotEquals(exactAirGloss("si"), exactAirGloss("sí"))
    }
    @Test fun onlyFullVisibleBoundsAreAdmitted() {
        val viewport = androidx.compose.ui.geometry.Rect(0f, 0f, 320f, 700f)
        val body = androidx.compose.ui.geometry.Rect(12f, 220f, 308f, 620f)
        assertTrue(isAirDisplayAdmitted(androidx.compose.ui.geometry.Rect(12f, 220f, 308f, 480f), viewport, body))
        assertFalse(isAirDisplayAdmitted(androidx.compose.ui.geometry.Rect(12f, 219f, 308f, 480f), viewport, body))
        assertFalse(isAirDisplayAdmitted(androidx.compose.ui.geometry.Rect(12f, 600f, 308f, 621f), viewport, body))
        assertFalse(isAirDisplayAdmitted(androidx.compose.ui.geometry.Rect.Zero, viewport, body))
    }
}
