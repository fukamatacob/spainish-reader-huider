package net.awkay.spanishreader.poc05a.document

/**
 * The one word-count definition for a stored document.
 *
 * The import editor shows this number before saving, and
 * [net.awkay.spanishreader.integration.core.userdb.UserRepository.importDocument]
 * stores it, so both must be the same function rather than two look-alike
 * expressions that can drift.
 */
fun Document.storedWordCount(): Int =
    content.split(Regex("\\s+")).count { it.isNotBlank() }
