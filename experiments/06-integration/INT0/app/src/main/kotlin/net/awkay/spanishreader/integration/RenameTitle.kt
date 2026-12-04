package net.awkay.spanishreader.integration

/**
 * The UI-side validation for a rename draft.
 *
 * It mirrors [net.awkay.spanishreader.integration.core.userdb.UserRepository.renameDocument]
 * so Save is disabled for exactly the values the repository would reject. The repository
 * remains the authority: this cannot let an invalid title through, it only avoids a
 * pointless round trip and explains the problem next to the field.
 *
 * Only outer whitespace is trimmed; interior spacing, accents and length are kept, so a
 * stored title is always what the user saw.
 */
fun renameTitleProblem(draft: String): String? {
    val trimmed = draft.trim()
    if (trimmed.isEmpty()) return "Title cannot be empty"
    if (trimmed.contains('\u0000')) return "Title cannot contain NUL"
    if (trimmed.any { it == '\n' || it == '\r' || it.isISOControl() }) {
        return "Title cannot contain line breaks or control characters"
    }
    return null
}
