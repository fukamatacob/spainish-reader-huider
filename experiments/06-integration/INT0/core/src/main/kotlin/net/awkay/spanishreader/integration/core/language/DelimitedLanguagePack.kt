package net.awkay.spanishreader.integration.core.language

/**
 * Prototype reader for the provisional tab-separated language pack. Production
 * lookup will use an indexed SQLite pack; this keeps the integration prototype
 * dependency-free and testable.
 */
class DelimitedLanguagePack(
    override val version: String,
    lines: Sequence<String>,
) : LanguagePack {
    private val byForm: Map<String, List<LexicalMeaning>> = run {
        val iterator = lines.iterator()
        if (!iterator.hasNext()) return@run emptyMap()
        val header = iterator.next().split('\t')
        val index = header.withIndex().associate { (i, name) -> name to i }
        val result = mutableMapOf<String, MutableList<LexicalMeaning>>()
        iterator.forEach { line ->
            if (line.isBlank()) return@forEach
            val fields = line.split('\t')
            fun value(name: String): String =
                index[name]?.let { fields.getOrNull(it) }.orEmpty()
            val form = value("form")
            val lemma = value("lemma")
            val pos = value("pos")
            val translation = value("translation").takeIf { it.isNotBlank() }
            val source = value("source_id")
            val sourceVersion = value("source_version")
            val license = value("license_id")
            if (form.isBlank() || lemma.isBlank() || pos.isBlank() || source.isBlank() ||
                sourceVersion.isBlank() || license.isBlank()
            ) {
                return@forEach
            }
            val meaning = LexicalMeaning(
                meaningId = value("meaning_id").ifBlank { "$source:$form:$lemma:$pos:$translation" },
                form = form,
                lemma = lemma,
                pos = pos,
                upos = value("upos").ifBlank { null },
                translation = translation,
                contextualTranslation = value("contextual_translation").ifBlank { null },
                senseLabel = value("sense_label").ifBlank { null },
                grammarLabel = value("grammar_label").ifBlank { null },
                region = value("region").ifBlank { null },
                register = value("register").ifBlank { null },
                tags = value("tags").split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet(),
                sourceId = source,
                sourceVersion = sourceVersion,
                licenseId = license,
                senseIndex = value("sense_index").toIntOrNull(),
                lexemeUid = value("lexeme_uid").ifBlank { null },
                frequencyLemma = value("frequency_lemma").ifBlank { null },
                frequencyPos = value("frequency_pos").ifBlank { null },
            )
            result.getOrPut(form.lowercase()) { mutableListOf() }.add(meaning)
        }
        result
    }

    private val byFoldedForm: Map<String, List<LexicalMeaning>> = buildMap {
        // Folded lookup is a convenience, not a silent tie-breaker. If two
        // exact forms fold to the same key, return no fallback at all; callers
        // then get Missing/Ambiguous instead of the first row in file order.
        val formsByFold = linkedMapOf<String, MutableSet<String>>()
        for (key in byForm.keys) {
            formsByFold.getOrPut(foldSpanishAccents(key)) { linkedSetOf() }.add(key)
        }
        for ((folded, forms) in formsByFold) {
            if (forms.size == 1) {
                val form = forms.single()
                byForm[form]?.let { put(folded, it) }
            }
        }
    }

    // Only needed after an exact-form miss; keep it lazy so normal startup
    // does not duplicate the whole meaning graph.
    private val byLemma: Map<String, List<LexicalMeaning>> by lazy {
        buildMap<String, MutableList<LexicalMeaning>> {
            for (meanings in byForm.values) {
                for (meaning in meanings) {
                    val key = meaning.lemma.lowercase()
                    getOrPut(key) { mutableListOf() }.add(meaning)
                }
            }
        }
    }

    override suspend fun candidates(target: WordTarget): List<LexicalMeaning> {
        val key = target.normalizedForm.lowercase()
        return byForm[key] ?: byFoldedForm[foldSpanishAccents(key)].orEmpty()
    }

    override suspend fun candidatesForLemma(lemma: String, pos: String?): List<LexicalMeaning> {
        val meanings = byLemma[lemma.lowercase()].orEmpty()
        if (pos.isNullOrBlank()) return meanings
        return meanings.filter {
            it.upos.equals(pos, ignoreCase = true) || it.pos.equals(pos, ignoreCase = true)
        }.ifEmpty { meanings }
    }
}
