package net.awkay.spanishreader.integration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The dialog's Save must be disabled for exactly what the repository rejects.
 *
 * These are the UI-side half of the contract; the repository itself is proven by
 * DocumentRenameTest.
 */
class RenameTitleTest {
    @Test
    fun aNormalTitleIsAcceptable() {
        assertNull(renameTitleProblem("La casa de los espíritus"))
        assertNull(renameTitleProblem("  Con espacios exteriores  "))
        assertNull(renameTitleProblem("CANCIÓN"))
        assertNull(renameTitleProblem("T".repeat(300)))
    }

    @Test
    fun blankTitlesAreRejected() {
        assertEquals("Title cannot be empty", renameTitleProblem(""))
        assertEquals("Title cannot be empty", renameTitleProblem("   "))
        assertEquals("Title cannot be empty", renameTitleProblem("\n\t "))
    }

    @Test
    fun nulIsRejected() {
        assertEquals("Title cannot contain NUL", renameTitleProblem("a\u0000b"))
    }

    @Test
    fun lineBreaksAndControlCharactersAreRejected() {
        val expected = "Title cannot contain line breaks or control characters"
        assertEquals(expected, renameTitleProblem("a\nb"))
        assertEquals(expected, renameTitleProblem("a\rb"))
        assertEquals(expected, renameTitleProblem("a\tb"))
    }

    @Test
    fun interiorSpacingIsNotTreatedAsInvalid() {
        assertNull(renameTitleProblem("Dos  espacios   dentro"))
    }
}
