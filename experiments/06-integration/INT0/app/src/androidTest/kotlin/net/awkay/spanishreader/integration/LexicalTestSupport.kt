package net.awkay.spanishreader.integration

import net.awkay.spanishreader.integration.core.language.LanguageCore
import net.awkay.spanishreader.integration.core.language.LexicalMeaning
import net.awkay.spanishreader.integration.core.language.MissingReason
import net.awkay.spanishreader.integration.core.language.WordAnalysis
import net.awkay.spanishreader.integration.core.language.WordTarget
import net.awkay.spanishreader.integration.core.language.contract.LegacyLanguageCoreAdapter
import net.awkay.spanishreader.integration.core.language.contract.ReadOnlyLexicalLookup

/**
 * Test-only lexical bindings. A stub [LanguageCore] is wrapped in the accepted
 * legacy adapter and the read-only consumer exactly like production, so the
 * controller tests exercise the real request/destination path without opening the
 * dictionary fixture or inventing a second lookup route.
 */
internal fun bindingFor(core: LanguageCore): LexicalLookupBinding =
    LexicalLookupBinding("test|${core.version}", ReadOnlyLexicalLookup(LegacyLanguageCoreAdapter(core)))

/**
 * Synthetic replacement for the old CC0 fixture that used to serve the default
 * controller tests. It mirrors the fixture's observable meanings: `vino` is
 * ambiguous between wine and to come, `comió` is a single resolved meaning,
 * `guagua` has no local form.
 */
internal fun fixtureBinding(): LexicalLookupBinding = bindingFor(fixtureCore())

internal fun fixtureCore(): LanguageCore = object : LanguageCore {
    override val version = "int0-dict-v1"

    override suspend fun analyze(target: WordTarget): WordAnalysis = when (target.normalizedForm) {
        "vino" -> WordAnalysis.Ambiguous(
            target,
            listOf(
                fixtureMeaning(
                    "sense-vino-wine", target.surfaceForm, "vino", "noun", "NOUN", "wine",
                ),
                fixtureMeaning(
                    "sense-vino-come", target.surfaceForm, "venir", "verb", "VERB", "came (preterite of venir)",
                ),
            ),
        )
        "comió" -> WordAnalysis.Resolved(
            target,
            fixtureMeaning(
                "sense-comer-eat", target.surfaceForm, "comer", "verb", "VERB", "ate (preterite of comer)",
            ),
        )
        else -> WordAnalysis.Missing(target, MissingReason.NO_FORM)
    }
}

internal fun fixtureMeaning(
    meaningId: String,
    form: String,
    lemma: String,
    pos: String,
    upos: String,
    gloss: String?,
    contextual: String? = null,
): LexicalMeaning = LexicalMeaning(
    meaningId = meaningId,
    form = form,
    lemma = lemma,
    pos = pos,
    upos = upos,
    translation = gloss,
    contextualTranslation = contextual,
    sourceId = "test",
    sourceVersion = "1",
    licenseId = "test-only",
)
