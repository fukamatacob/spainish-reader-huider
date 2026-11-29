package net.awkay.spanishreader.integration.core.language

/**
 * Minimal expression index. It finds a known expression whose span contains the
 * selected token and whose content head is that token. It is not a general
 * MWE/NLP runtime.
 */
data class ExpressionEntry(
    val expression: String,
    val meaning: LexicalMeaning,
    val sourcePos: String? = null,
    val headTokens: Set<String> = expressionHeads(expression, sourcePos),
)

interface ExpressionIndex {
    fun match(target: WordTarget): LexicalMeaning?
}

class LongestMatchExpressionIndex(
    entries: List<ExpressionEntry>,
) : ExpressionIndex {
    private val entries = entries
        .filter { it.expression.isNotBlank() && it.headTokens.isNotEmpty() }
        .sortedByDescending { it.expression.length }

    /**
     * Expressions are pre-indexed by their content head. Tapping a function
     * word or an auxiliary that only happens to be inside an expression does
     * not replace that word's own dictionary meaning.
     */
    private val byHead: Map<String, List<ExpressionEntry>> = buildMap<String, MutableList<ExpressionEntry>> {
        for (entry in entries) {
            for (head in entry.headTokens) {
                getOrPut(head) { mutableListOf() }.add(entry)
            }
        }
    }

    override fun match(target: WordTarget): LexicalMeaning? {
        val sentence = target.sentence
        val possible = byHead[foldSpanishAccents(target.normalizedForm)] ?: return null
        for (entry in possible) {
            val raw = entry.expression.trim()
            // Spanish de + el contracts to "del". Only a trailing "de" is
            // expanded; an internal "de" (e.g. "echar de menos") is not.
            val body = if (raw.endsWith(" de", ignoreCase = true)) {
                Regex.escape(raw.dropLast(3)) + "\\s+(?:de|del)"
            } else {
                Regex.escape(raw)
            }
            val pattern = Regex(
                "(?iu)(?<![\\p{L}\\p{M}])$body(?![\\p{L}\\p{M}])",
            )
            for (match in pattern.findAll(sentence)) {
                if (target.tokenStartUtf16 in match.range.first until match.range.last + 1) {
                    return entry.meaning
                }
            }
        }
        return null
    }
}

/**
 * Content heads are the tokens that can legitimately carry an expression's
 * meaning. The last non-function token is the head. Verbal expressions also
 * expose their first content token so forms such as "echo de menos" can resolve
 * when the user taps "echo"; phrase entries such as "puedes ayudarme" keep only
 * their final content head.
 */
internal fun expressionHeads(expression: String, sourcePos: String?): Set<String> {
    val tokens = Regex("[\\p{L}\\p{M}]+").findAll(expression.lowercase())
        .map { foldSpanishAccents(it.value) }
        .toList()
    if (tokens.isEmpty()) return emptySet()
    val content = tokens.filter { it !in EXPRESSION_FUNCTION_WORDS }
    if (content.isEmpty()) return emptySet()
    val heads = linkedSetOf<String>()
    heads += content.last()
    if (sourcePos?.lowercase()?.let { it in VERBAL_POS } == true) {
        heads += content.first()
    }
    return heads
}

private val VERBAL_POS = setOf("v", "verb", "verbo", "verbal")

private val EXPRESSION_FUNCTION_WORDS = setOf(
    "a", "al", "algo", "ante", "bajo", "con", "contra", "de", "del", "desde",
    "donde", "el", "la", "los", "las", "lo", "un", "una", "unos", "unas",
    "en", "entre", "hacia", "hasta", "para", "por", "según", "sin", "sobre",
    "tras", "y", "e", "o", "u", "ni", "que", "como", "si", "no",
    "me", "te", "se", "nos", "os", "le", "les", "mi", "tu", "su", "mis",
    "tus", "sus", "nuestro", "nuestra", "nuestros", "nuestras", "este",
    "esta", "estos", "estas", "ese", "esa", "esos", "esas", "aquel",
    "aquella", "aquellos", "aquellas", "yo", "tú", "él", "ella", "nosotros",
    "nosotras", "vosotros", "vosotras", "ellos", "ellas", "usted", "ustedes",
    "es", "son", "era", "eran", "fue", "fueron", "ha", "han", "había",
    "habían", "he", "has", "hemos", "habéis",
)
