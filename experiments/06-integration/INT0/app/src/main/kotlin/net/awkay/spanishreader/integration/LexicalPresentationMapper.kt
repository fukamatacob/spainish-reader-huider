package net.awkay.spanishreader.integration

import net.awkay.spanishreader.integration.core.userdb.HistoryDisplay
import net.awkay.spanishreader.integration.core.userdb.HistoryDisplayPart
import net.awkay.spanishreader.integration.core.userdb.historyPartSelection
import net.awkay.spanishreader.integration.core.userdb.historyRole
import net.awkay.spanishreader.integration.core.dictionary.LocalDictionaryCandidate
import net.awkay.spanishreader.integration.core.language.contract.ContextualTranslation
import net.awkay.spanishreader.integration.core.language.contract.ContextualTranslations
import net.awkay.spanishreader.integration.core.language.contract.DictionarySense
import net.awkay.spanishreader.integration.core.language.contract.DictionarySenseRef
import net.awkay.spanishreader.integration.core.language.contract.LexicalDisposition
import net.awkay.spanishreader.integration.core.language.contract.LexicalPart
import net.awkay.spanishreader.integration.core.language.contract.ReadOnlyLexicalLookup
import net.awkay.spanishreader.integration.core.language.contract.SenseReferenceKind
import net.awkay.spanishreader.integration.core.model.SpanishNormalizer
import net.awkay.spanishreader.integration.core.userdb.LookupResolution

/**
 * Presentation bridge from a validated lexical projection to the existing v1
 * Word Card read models.
 *
 * The v1 model stores legacy dictionary identities, so only results carrying a
 * legacy meaning reference can be represented. Anything else (for example an
 * MT-only translation without a dictionary reference) yields an explicit
 * [LexicalPresentation.Unrepresentable] state instead of fabricated identities
 * or a false success.
 */
class LexicalPresentationMapper {
    sealed interface LexicalPresentation {
        class Representable(
            val entry: TranslationEntry,
            val candidates: List<LocalDictionaryCandidate>,
            val resolution: LookupResolution,
            val dictionaryVersion: String,
            val history: Map<String, HistoryDisplay> = emptyMap(),
        ) : LexicalPresentation

        class Unrepresentable(val reason: String) : LexicalPresentation
    }

    fun map(projection: ReadOnlyLexicalLookup.Projection): LexicalPresentation {
        val part = projection.dictionarySenses as? LexicalPart.Available
            ?: return LexicalPresentation.Unrepresentable("No dictionary senses in the validated projection")
        val senses = part.value
        val version = projection.engine?.legacyVersion?.takeIf { it.isNotBlank() }
            ?: return LexicalPresentation.Unrepresentable("Legacy dictionary version is missing")
        val displayed = displayedTexts(projection.contextualTranslations)
        val gesture = projection.request.selectedSpan ?: projection.request.tokenHint
        val inContext = gesture?.takeIf {
            it.startUtf16 >= projection.request.contextStartInBlock &&
                it.endUtf16 <= projection.request.contextStartInBlock + projection.request.contextText.length
        }
        val translations = (projection.contextualTranslations as? LexicalPart.Available)?.value
        val ordered = listOfNotNull(senses.primary) + senses.alternatives
        fun history(candidates: List<LocalDictionaryCandidate>): Map<String, HistoryDisplay> {
            val anchor = inContext ?: return emptyMap()
            val rows = candidates.associateBy { it.candidateKey }
            return buildMap {
                ordered.forEachIndexed { slot, sense ->
                    val reference = sense.reference ?: return@forEachIndexed
                    val candidate = rows[reference.opaqueId] ?: return@forEachIndexed
                    val translation = (listOfNotNull(translations?.primary) + translations?.alternatives.orEmpty())
                        .firstOrNull { it.dictionarySenseRef == reference && it.text == candidate.gloss }
                    put(candidate.candidateKey, HistoryDisplay(
                        HistoryDisplayPart.DICTIONARY, slot, historyRole(slot, senses.primary != null),
                        historyPartSelection(senses.primary, senses.alternatives), projection.disposition,
                        listOf(anchor), candidate.gloss, translation?.provenance ?: sense.provenance,
                        part.provenance, projection.engine, dictionaryRef = reference,
                        targetEvidence = translation?.targetEvidence,
                    ))
                }
            }
        }

        return when (projection.disposition) {
            LexicalDisposition.Selected -> {
                val primary = senses.primary
                    ?: return LexicalPresentation.Unrepresentable("Selected disposition has no primary sense")
                // An unrepresentable primary cannot be shown at all; alternatives are
                // optional and are simply omitted when they have no usable own text.
                val first = primary.toCandidate(version, displayed)
                    ?: return LexicalPresentation.Unrepresentable(
                        "Primary sense has no usable lexical text",
                    )
                val alternatives = senses.alternatives.mapNotNull { it.toCandidate(version, displayed) }
                val candidates = (listOf(first) + alternatives).displayDedup()
                if (candidates.map { it.candidateKey }.toSet().size != candidates.size) {
                    return LexicalPresentation.Unrepresentable(
                        "Selected senses do not have distinct legacy identities",
                    )
                }
                LexicalPresentation.Representable(
                    entry = entry(candidates),
                    candidates = candidates,
                    resolution = LookupResolution.RESOLVED,
                    dictionaryVersion = version,
                    history = history(candidates),
                )
            }
            is LexicalDisposition.Ambiguous -> {
                if (senses.primary != null) {
                    return LexicalPresentation.Unrepresentable("Ambiguous disposition carries a primary sense")
                }
                val candidates = senses.alternatives.mapNotNull { it.toCandidate(version, displayed) }
                if (candidates.size < 2 || candidates.size != senses.alternatives.size) {
                    return LexicalPresentation.Unrepresentable(
                        "Ambiguous senses are not all representable with usable lexical text",
                    )
                }
                val ranked = candidates.displayDedup()
                // Presentation dedup must never turn an ambiguous result into a
                // single resolved-looking candidate.
                if (ranked.size < 2) {
                    return LexicalPresentation.Unrepresentable(
                        "Ambiguous senses collapse to one displayed meaning",
                    )
                }
                if (ranked.map { it.candidateKey }.toSet().size != ranked.size) {
                    return LexicalPresentation.Unrepresentable(
                        "Ambiguous senses do not have distinct legacy identities",
                    )
                }
                LexicalPresentation.Representable(
                    entry = entry(ranked),
                    candidates = ranked,
                    resolution = LookupResolution.AMBIGUOUS,
                    dictionaryVersion = version,
                    history = history(ranked),
                )
            }
            is LexicalDisposition.Abstain, is LexicalDisposition.Error ->
                LexicalPresentation.Unrepresentable(
                    "Disposition ${projection.disposition::class.simpleName} is not a lexical selection",
                )
        }
    }

    /**
     * Contextual translations are keyed by the dictionary sense reference they
     * explicitly point at. Position in the list is never used, so a missing
     * contextual alternative cannot shift another sense's translation, and a
     * translation belonging to another sense is never borrowed.
     */
    private fun displayedTexts(part: LexicalPart<ContextualTranslations>): Map<DictionarySenseRef, String> {
        val translations = (part as? LexicalPart.Available)?.value ?: return emptyMap()
        val entries = listOfNotNull(translations.primary) + translations.alternatives
        return buildMap {
            entries.forEach { translation ->
                translation.referenceKey()?.let { reference ->
                    translation.text.usableLexicalText()?.let { putIfAbsent(reference, it) }
                }
            }
        }
    }

    /**
     * The exact text the reader would see, or null when this sense has no usable
     * own text. A contextual translation that is explicitly bound to this sense
     * wins; otherwise the sense's own dictionary gloss is used. Neither empty,
     * whitespace-only nor malformed UTF-16 text is ever accepted, and no
     * replacement text is generated.
     */
    private fun String?.usableLexicalText(): String? =
        this?.takeIf {
            it.isNotEmpty() && it.isNotBlank() && SpanishNormalizer.isWellFormedUtf16(it)
        }

    private fun ContextualTranslation.referenceKey(): DictionarySenseRef? =
        dictionarySenseRef?.takeIf { it.kind == SenseReferenceKind.LEGACY_MEANING_ID }

    private fun DictionarySense.toCandidate(
        version: String,
        displayed: Map<DictionarySenseRef, String>,
    ): LocalDictionaryCandidate? {
        val reference = reference?.takeIf { it.kind == SenseReferenceKind.LEGACY_MEANING_ID } ?: return null
        if (reference.namespace != sourceNamespace || reference.opaqueId.isBlank()) return null
        val lemma = lemma?.takeIf { it.isNotBlank() } ?: return null
        val pos = pos?.takeIf { it.isNotBlank() } ?: return null
        val form = sourceForm?.takeIf { it.isNotBlank() } ?: return null
        // Own text only: a contextual translation is used solely when it is bound
        // to this exact sense reference.
        val text = displayed[reference] ?: gloss.usableLexicalText() ?: return null
        return LocalDictionaryCandidate(
            candidateKey = reference.opaqueId,
            lexemeUid = "$sourceNamespace:$lemma",
            senseUid = reference.opaqueId,
            formUid = "$sourceNamespace:$form",
            lemma = lemma,
            normalizedLemma = lemma.lowercase(),
            pos = pos,
            upos = upos ?: pos,
            gloss = text,
            dictionaryVersion = version,
            rank = 0,
        )
    }

    /**
     * Presentation-level dedup with the existing v1 rule (lemma, POS, gloss). It
     * removes only repeated displayed meanings; every surviving row keeps its own
     * legacy identity and rank, so internal identities and alternatives are not
     * merged.
     */
    private fun List<LocalDictionaryCandidate>.displayDedup(): List<LocalDictionaryCandidate> =
        distinctBy { listOf(it.lemma, it.pos, it.gloss) }
            .mapIndexed { index, candidate -> candidate.copy(rank = index) }

    private fun entry(candidates: List<LocalDictionaryCandidate>): TranslationEntry {
        val first = candidates.first()
        return TranslationEntry(
            lemma = first.lemma,
            partOfSpeech = first.upos,
            primary = first.gloss,
            alternatives = candidates.drop(1).map { it.gloss },
            candidates = candidates,
        )
    }
}
