package net.awkay.spanishreader.integration

import net.awkay.spanishreader.poc05a.document.MarkdownImporter
import net.awkay.spanishreader.poc05a.document.SourceKind
import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import net.awkay.spanishreader.poc05a.document.Document
import net.awkay.spanishreader.poc05a.document.ImportResult
import net.awkay.spanishreader.poc05a.document.TxtImporter
import net.awkay.spanishreader.poc05a.document.storedWordCount

/**
 * The one in-memory preparation draft shared by Paste and TXT.
 *
 * It is deliberately not saveable, not in a Bundle and not in the User DB: the draft
 * lives exactly as long as [AppViewModel], which is what the TASK calls "within the same
 * ViewModel lifetime". Nothing here claims durability across process death.
 *
 * [original] is the decoded source file for a TXT draft and null for a paste. Keeping it
 * is what lets an untouched file be saved with its exact original contract (encoding,
 * BOM, ambiguity, warnings, source name) instead of being re-labelled by a re-parse.
 */
data class ImportDraft(
    val sourceKind: DocumentSourceKind,
    val sourceName: String,
    val title: String,
    val text: String,
    val original: Document? = null,
    /**
     * True while [title] is still automatically derived from the text, so it may follow
     * edits. A TXT draft starts false: the file title is the author's, not a suggestion.
     */
    val titleIsSuggested: Boolean = true,
)

/** What the editor shows for the current draft. */
sealed interface ImportPreview {
    /** No text yet; saving is not possible. */
    data object Empty : ImportPreview

    /** The draft is being parsed and validated off the main thread. */
    data object Checking : ImportPreview

    /** Exactly the document that will be committed, plus its stored word count. */
    data class Ready(val document: Document, val wordCount: Int) : ImportPreview

    /** The draft cannot be saved; the message is shown in the editor. */
    data class Invalid(val message: String) : ImportPreview
}

/** Result of preparing a draft for commit. */
sealed interface ImportPreparation {
    data class Ready(val document: Document) : ImportPreparation
    data class Invalid(val message: String) : ImportPreparation
}

const val PASTE_SOURCE_NAME: String = "pasted.txt"
private const val TITLE_LIMIT = 80

/** The title a TXT file already has, matching [TxtImporter] exactly. */
fun fileTitle(sourceName: String): String =
    sourceName.substringBeforeLast('.').ifBlank { "Untitled" }

/**
 * The TASK's paste suggestion: the first non-blank line, trimmed and bounded.
 * Returns an empty string when the text has no non-blank line yet.
 */
fun suggestedPasteTitle(text: String): String =
    text.lineSequence()
        .firstOrNull { it.isNotBlank() }
        ?.trim()
        ?.take(TITLE_LIMIT)
        ?.ifBlank { "" }
        ?: ""

/**
 * Builds the exact document that will be stored, so the preview and the commit cannot
 * disagree.
 *
 * An untouched TXT keeps its original [Document] contract. An edited TXT is re-parsed by
 * [TxtImporter], which rebuilds every block and source offset from the new text, and then
 * keeps the original file's provenance: the encoding, BOM flag, ambiguity and warnings
 * describe the file that was decoded, and the edited text did not go through decoding
 * again. A paste has no file provenance to preserve.
 */
fun prepareImport(draft: ImportDraft): ImportPreparation {
    if (draft.text.isBlank()) return ImportPreparation.Invalid("Text is empty")

    val explicitTitle = draft.title.takeIf { it.isNotBlank() }
    val suggestion = suggestedPasteTitle(draft.text).takeIf { it.isNotBlank() }
    val effectiveTitle = explicitTitle ?: suggestion

    val original = draft.original
    val document = if (original != null && draft.text == original.sourceText) {
        original.copy(title = effectiveTitle ?: original.title)
    } else {
        val parsed = when (original?.sourceKind) {
            SourceKind.MARKDOWN -> MarkdownImporter.importText(draft.text, draft.sourceName, effectiveTitle)
            SourceKind.EPUB, SourceKind.FB2 -> return ImportPreparation.Invalid("Book text cannot be edited in Prepare text.")
            else -> TxtImporter.importText(draft.text, draft.sourceName, effectiveTitle)
        }
        when (parsed) {
            is ImportResult.Failure -> return ImportPreparation.Invalid(parsed.error.message)
            is ImportResult.Success ->
                if (original == null) parsed.document else parsed.document.withSourceProvenanceOf(original)
        }
    }

    val problem = importProblem(document) ?: return finish(document)
    return ImportPreparation.Invalid(problem)
}

private fun finish(document: Document): ImportPreparation =
    ImportPreparation.Ready(document)

/** Keeps the original file's decode facts; only the text and its offsets are new. */
private fun Document.withSourceProvenanceOf(original: Document): Document = copy(
    source = original.source,
    encoding = original.encoding,
    hadBom = original.hadBom,
    ambiguousEncoding = original.ambiguousEncoding,
    warnings = original.warnings,
)

/**
 * Why a prepared document cannot be stored, or null when it can.
 *
 * This is the single validation entry point: the editor's disabled state and
 * [requireImportableDocument] both read it, so the preview cannot enable a Save that the
 * commit would then reject.
 */
fun importProblem(document: Document): String? {
    val blocks = document.chapters.flatMap { it.blocks }
    if (blocks.none { it.text.isNotBlank() }) return "Text contains no readable paragraph. Add some text before saving."
    if (document.sourceText.contains('\u0000') || blocks.any { it.text.contains('\u0000') }) {
        return "NUL is not supported in text documents. Remove it before saving."
    }
    if (blocks.any { !net.awkay.spanishreader.poc05a.document.RichDocumentPayload.hasValidSpans(it) }) {
        return "Text contains an invalid formatting range."
    }
    return ReaderSupport.problem(document)
}

/** Text shown in the editor for the TXT decode facts, or null for a paste. */
fun importSourceNote(draft: ImportDraft): String? {
    val original = draft.original ?: return null
    val base = "${draft.sourceName} · ${original.encoding.name}"
    if (!original.ambiguousEncoding) return base
    val warning = original.warnings.firstOrNull()?.message ?: "Encoding is ambiguous."
    return "$base · $warning"
}

/** True when replacing the draft would discard text the user has actually entered. */
fun ImportDraft?.hasUnsavedText(): Boolean = this != null && text.isNotBlank()
