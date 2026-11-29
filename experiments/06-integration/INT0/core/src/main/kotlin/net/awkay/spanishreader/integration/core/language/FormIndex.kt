package net.awkay.spanishreader.integration.core.language

import java.util.Locale

/**
 * A source-backed form -> lemma/POS relation. It exists only for forms whose
 * lexeme is already present in the current English pack; it never invents a
 * lemma and never rewrites the Reader token.
 *
 * [folded] marks a derived unaccented alias. Build emits such an alias only
 * when the folded key maps to exactly one lemma/POS and is not already an
 * exact form, so accentless input cannot silently pick a homograph.
 */
data class FormLink(
    val lemma: String,
    val upos: String?,
    val pos: String,
    val sourceKey: String,
    val folded: Boolean,
)

interface FormIndex {
    suspend fun lookup(form: String): List<FormLink>
}

/**
 * Reads the compact TSV produced from PoC 02:
 *
 * form, lemma, upos, pos, match, source_key
 *
 * Rows are sorted by form at build time. The runtime keeps one immutable
 * String array and parses a row only when it matches, keeping the index well
 * below the device heap limit. Falling back to a map of 130k objects was
 * measured to exhaust a 192 MB process heap.
 */
class DelimitedFormIndex(lines: Sequence<String>) : FormIndex {
    private val rows: Array<String>

    val formCount: Int
        get() = rows.size

    init {
        val loaded = ArrayList<String>(140_000)
        val iterator = lines.iterator()
        if (iterator.hasNext()) iterator.next() // header
        iterator.forEach { line ->
            if (line.isNotBlank()) loaded.add(line)
        }
        rows = loaded.toTypedArray()
    }

    override suspend fun lookup(form: String): List<FormLink> {
        val key = form.lowercase(Locale.ROOT)
        if (key.isBlank() || rows.isEmpty()) return emptyList()
        var low = 0
        var high = rows.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (rows[mid].substringBefore('\t') < key) low = mid + 1 else high = mid
        }
        if (low >= rows.size) return emptyList()
        val result = mutableListOf<FormLink>()
        var index = low
        while (index < rows.size) {
            val line = rows[index]
            val fields = line.split('\t')
            if (fields[0] != key) break
            if (fields.size >= 6) {
                result.add(
                    FormLink(
                        lemma = fields[1],
                        upos = fields[2].ifBlank { null },
                        pos = fields[3],
                        sourceKey = fields[5],
                        folded = fields[4] == "folded",
                    )
                )
            }
            index++
        }
        return result
    }
}
