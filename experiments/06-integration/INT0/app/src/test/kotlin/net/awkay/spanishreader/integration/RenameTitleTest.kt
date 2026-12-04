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
    fun outerControlCharactersAreRejectedNotTrimmed() {
        val expected = "Title cannot contain line breaks or control characters"
        // An outer newline/tab/carriage return is a rejected title, not a trimmed one.
        assertEquals(expected, renameTitleProblem("\nTítulo"))
        assertEquals(expected, renameTitleProblem("Título\n"))
        assertEquals(expected, renameTitleProblem("\tTítulo"))
        assertEquals(expected, renameTitleProblem("Título\t"))
        assertEquals(expected, renameTitleProblem("\rTítulo"))
        assertEquals(expected, renameTitleProblem("Título\r"))
    }

    @Test
    fun unicodeLineAndParagraphSeparatorsAreRejected() {
        val expected = "Title cannot contain line breaks or control characters"
        // U+2028/U+2029 are not ISO control characters but still break a single line.
        assertEquals(expected, renameTitleProblem("Título\u2028continuación"))
        assertEquals(expected, renameTitleProblem("Título\u2029continuación"))
    }

    @Test
    fun theHelperIsTheSameContractTheWriterUses() {
        // Both entry points must agree, so Save can never submit what the writer rejects.
        val samples = listOf("", "   ", "Válido", "\nX", "X\t", "A\u2028B", "Con  espacios")
        samples.forEach { sample ->
            assertEquals(
                "UI and writer must agree for '${sample.replace("\n", "\\n")}'",
                net.awkay.spanishreader.integration.core.userdb.DocumentTitleRules.problem(sample),
                renameTitleProblem(sample),
            )
        }
    }

    @Test
    fun interiorSpacingIsNotTreatedAsInvalid() {
        assertNull(renameTitleProblem("Dos  espacios   dentro"))
    }
}
