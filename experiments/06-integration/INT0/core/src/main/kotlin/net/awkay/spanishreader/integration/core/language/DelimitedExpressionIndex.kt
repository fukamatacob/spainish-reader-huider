package net.awkay.spanishreader.integration.core.language

/**
 * Reads the real expression records exported from PoC 02: multiword forms with
 * senses plus the expressions table. It supports only the surface variants
 * present in the pack; it does not synthesize morphology or infer an
 * expression that is absent.
 */
class DelimitedExpressionIndex(lines: Sequence<String>) : ExpressionIndex {
    private val delegate: LongestMatchExpressionIndex

    init {
        val iterator = lines.iterator()
        if (!iterator.hasNext()) {
            delegate = LongestMatchExpressionIndex(emptyList())
        } else {
            val header = iterator.next().split('\t')
            val index = header.withIndex().associate { (i, name) -> name to i }
            val entries = buildList {
                iterator.forEach { line ->
                    if (line.isBlank()) return@forEach
                    val fields = line.split('\t')
                    fun value(name: String): String =
                        index[name]?.let { fields.getOrNull(it) }.orEmpty()
                    val expression = value("expression")
                    val meaning = value("meaning")
                    if (expression.isBlank() || meaning.isBlank()) return@forEach
                    val source = value("source_id")
                    val sourceVersion = value("source_version")
                    val license = value("license_id")
                    if (source.isBlank() || sourceVersion.isBlank() || license.isBlank()) return@forEach
                    val sourcePos = value("pos").ifBlank { null }
                    if (sourcePos.equals("PROPN", ignoreCase = true)) return@forEach
                    val semantic = LexicalMeaning(
                        meaningId = value("source_key").ifBlank {
                            "$source:$expression:$meaning"
                        },
                        form = expression,
                        lemma = value("lemma").ifBlank { expression },
                        pos = sourcePos?.uppercase() ?: "EXPR",
                        upos = sourcePos?.uppercase() ?: "EXPR",
                        translation = meaning,
                        sourceId = source,
                        sourceVersion = sourceVersion,
                        licenseId = license,
                        tags = setOf("expression"),
                    )
                    add(ExpressionEntry(expression, semantic, sourcePos))
                }
            }
            delegate = LongestMatchExpressionIndex(entries)
        }
    }

    override fun match(target: WordTarget): LexicalMeaning? = delegate.match(target)
}
