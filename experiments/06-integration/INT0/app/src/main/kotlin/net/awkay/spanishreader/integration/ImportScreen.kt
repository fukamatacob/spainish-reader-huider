package net.awkay.spanishreader.integration

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val SAMPLE_TEXT = """El niño comió una manzana en el mercado. El vino estaba frío.
Ayer fui al banco. La guagua llegó tarde.

La ventana estaba abierta y el café estaba caliente."""

/** Paragraphs rendered in the preview; the rest is reported as a count. */
private const val PREVIEW_PARAGRAPH_LIMIT = 40

/** Characters rendered per preview paragraph, so one huge paragraph stays bounded. */
private const val PREVIEW_PARAGRAPH_CHARS = 400

/**
 * The shared preparation editor for Paste and TXT (SPEC §10.2.2).
 *
 * It only renders the draft and the preview it is given and reports edits back. No
 * import, no DB write and no navigation decision happens here: the ViewModel owns both,
 * which is what keeps Save for later from opening a Reader and keeps a failed commit
 * from losing the draft.
 */
@Composable
fun ImportScreen(
    draft: ImportDraft?,
    preview: ImportPreview,
    preparing: Boolean,
    saving: Boolean,
    persisting: Boolean,
    recovering: Boolean,
    recoveryError: String?,
    cleanupPending: Boolean,
    sourceNote: String?,
    onBack: () -> Unit,
    onRetryRecovery: () -> Unit,
    onDiscardRecovery: () -> Unit,
    onRetryCleanup: () -> Unit,
    onTitleChange: (String) -> Unit,
    onTextChange: (String) -> Unit,
    onUseSample: () -> Unit,
    onClear: () -> Unit,
    onStartReading: () -> Unit,
    onSaveForLater: () -> Unit,
    aiResult: Boolean = false,
    hasOriginal: Boolean = false,
    adaptLabel: String = "Adapt with AI · A2",
    onAdapt: (() -> Unit)? = null,
    onAdaptSettings: (() -> Unit)? = null,
    onImportSharedLink: (() -> Unit)? = null,
) {
    val text = draft?.text.orEmpty()
    val title = draft?.title.orEmpty()
    val ready = preview as? ImportPreview.Ready
    val invalid = preview as? ImportPreview.Invalid
    // Persistence freezes the whole editor, not just Back: a write in flight owns the
    // draft, so editing or committing now could let an older snapshot win.
    val frozen = saving || persisting
    val canSave = ready != null && !frozen && !preparing && recoveryError == null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ReaderColors.paper)
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
                // The toolbar arrow and system Back share one exit path, and neither
                // is available while an admitted commit is in flight.
                enabled = !frozen,
                modifier = Modifier.heightIn(min = 48.dp).testTag("import-back"),
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text(if (aiResult) "Review AI result" else "New text", style = LibraryType.screenTitle)
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .testTag("import-editor"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                if (aiResult) "Review and edit before saving. This AI result is kept for this session only." else
                    "Paste Spanish text or edit a file you loaded. Original accents and line breaks are kept.",
                style = MaterialTheme.typography.bodyMedium,
                color = ReaderColors.inkMuted,
            )
            // A saved draft that could not be read is surfaced with explicit choices.
            // Until the user discards it, the stored bytes are never overwritten.
            recoveryError?.let { reason ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ReaderColors.orangeTint)
                        .padding(12.dp)
                        .testTag("import-recovery-banner"),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        "A saved draft could not be restored.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ReaderColors.ink,
                    )
                    Text(
                        reason,
                        style = MaterialTheme.typography.labelMedium,
                        color = ReaderColors.inkMuted,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = onRetryRecovery,
                            enabled = !recovering && !persisting,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("import-recovery-retry"),
                        ) { Text(if (recovering) "Retrying…" else "Retry") }
                        TextButton(
                            onClick = onDiscardRecovery,
                            enabled = !recovering && !persisting,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("import-recovery-discard"),
                        ) { Text("Discard") }
                    }
                }
            }

            // A committed import whose snapshot cleanup failed is retryable on its own.
            if (cleanupPending) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ReaderColors.orangeTint)
                        .padding(12.dp)
                        .testTag("import-cleanup-banner"),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        "The document was saved, but its draft copy could not be removed.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ReaderColors.ink,
                    )
                    TextButton(
                        onClick = onRetryCleanup,
                        enabled = !persisting,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("import-cleanup-retry"),
                    ) { Text("Try again") }
                }
            }

            sourceNote?.let { note ->
                Text(
                    note,
                    modifier = Modifier.testTag("import-source-note"),
                    style = MaterialTheme.typography.labelMedium,
                    color = ReaderColors.inkMuted,
                )
            }

            OutlinedTextField(
                value = title,
                onValueChange = onTitleChange,
                label = { Text("Title") },
                singleLine = true,
                enabled = !frozen && !preparing,
                modifier = Modifier.fillMaxWidth().testTag("import-title"),
            )
            OutlinedTextField(
                value = text,
                onValueChange = onTextChange,
                label = { Text("Spanish text") },
                enabled = !frozen && !preparing,
                minLines = 12,
                // The field is laid out at its full text height. A draft past roughly
                // 1,600 rendered lines exceeds Compose's packed constraint limit
                // (2^18 - 1 px) and the measure pass throws, killing the process.
                // Capping the visible lines bounds the measured height while the whole
                // draft stays in `value`; the rest is reachable by scrolling the field.
                maxLines = 24,
                modifier = Modifier.fillMaxWidth().testTag("import-text"),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = onUseSample,
                    enabled = !frozen && !preparing,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("Use sample text") }
                TextButton(
                    onClick = onClear,
                    enabled = !frozen && !preparing && text.isNotEmpty(),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("Clear") }
            }

            if (aiResult && hasOriginal) {
                TextButton(onClick = onBack, enabled = !frozen) { Text("Use original draft") }
            }
            if (canSave && onImportSharedLink != null) {
                TextButton(onClick = onImportSharedLink) { Text("Import shared link") }
            }
            if (!aiResult && canSave && onAdapt != null && onAdaptSettings != null) {
                Text("Adapting sends this text and any enabled pinned words to DeepSeek. Requests may incur charges.")
                TextButton(onClick = onAdapt, modifier = Modifier.testTag("studio-adapt")) { Text(adaptLabel) }
                TextButton(onClick = onAdaptSettings) { Text("Adapt settings") }
            }
            ImportPreviewSection(
                preview = preview,
                preparing = preparing,
                hasText = text.isNotBlank(),
                onCancel = onBack,
            )
            Spacer(Modifier.height(8.dp))
        }

        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HorizontalDivider(color = ReaderColors.outline)
            Button(
                onClick = onStartReading,
                enabled = canSave,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("import-start-reading"),
            ) { Text(if (saving) "Saving…" else "Start reading") }
            OutlinedButton(
                onClick = onSaveForLater,
                enabled = canSave,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("import-save-later"),
            ) { Text("Save for later") }
            invalid?.let { state ->
                Text(
                    state.message,
                    modifier = Modifier.testTag("import-error"),
                    style = MaterialTheme.typography.labelMedium,
                    color = ReaderColors.error,
                )
            }
        }
    }
}

/**
 * The preview of exactly what will be stored.
 *
 * Paragraphs come from the already-parsed document, so nothing is re-derived here and
 * the preview cannot disagree with the commit. Rendering is bounded: long input shows
 * the first paragraphs plus a count instead of composing thousands of nodes.
 */
@Composable
private fun ImportPreviewSection(
    preview: ImportPreview,
    preparing: Boolean,
    hasText: Boolean,
    onCancel: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("import-preview"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Preview", style = LibraryType.sectionTitle, modifier = Modifier.weight(1f))
            when (preview) {
                is ImportPreview.Ready ->
                    Text(
                        "${preview.wordCount} words",
                        modifier = Modifier.testTag("import-word-count"),
                        style = MaterialTheme.typography.labelMedium,
                        color = ReaderColors.inkMuted,
                    )
                is ImportPreview.Checking ->
                    Text(
                        "Counting…",
                        style = MaterialTheme.typography.labelMedium,
                        color = ReaderColors.inkMuted,
                    )
                else -> Unit
            }
        }
        when {
            preparing -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(
                    modifier = Modifier.height(18.dp),
                    color = ReaderColors.burntOrange,
                    strokeWidth = 2.dp,
                )
                Text(
                    "Reading file…",
                    modifier = Modifier.padding(start = 8.dp).weight(1f),
                    style = MaterialTheme.typography.labelMedium,
                )
                // A slow provider must be escapable, and cancelling keeps the draft.
                TextButton(onClick = onCancel, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Cancel")
                }
            }
            !hasText -> Text(
                "Nothing to preview yet.",
                style = MaterialTheme.typography.labelMedium,
                color = ReaderColors.inkMuted,
            )
            preview is ImportPreview.Invalid -> Text(
                preview.message,
                modifier = Modifier.testTag("import-error"),
                style = MaterialTheme.typography.labelMedium,
                color = ReaderColors.error,
            )
            preview is ImportPreview.Ready -> {
                val blocks = preview.document.chapters.flatMap { it.blocks }
                val shown = blocks.take(PREVIEW_PARAGRAPH_LIMIT)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    shown.forEachIndexed { index, block ->
                        val clipped = block.text.length > PREVIEW_PARAGRAPH_CHARS
                        Text(
                            text = if (clipped) {
                                block.text.take(PREVIEW_PARAGRAPH_CHARS) + "…"
                            } else {
                                block.text
                            },
                            modifier = Modifier.testTag("import-preview-paragraph-$index"),
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                            color = ReaderColors.ink,
                            maxLines = 8,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (blocks.size > shown.size) {
                    Text(
                        "${blocks.size - shown.size} more paragraphs will be saved.",
                        style = MaterialTheme.typography.labelMedium,
                        color = ReaderColors.inkMuted,
                    )
                }
                val title = preview.document.title
                Text(
                    "Saved title: $title · source: ${sourceKindLabel(preview.document)}",
                    modifier = Modifier.testTag("import-saved-summary"),
                    style = MaterialTheme.typography.labelMedium,
                    color = ReaderColors.inkMuted,
                )
                Text(
                    "Paragraphs: ${blocks.size}. Text is stored exactly as written above; " +
                        "no cleaning, rewriting or normalization is applied.",
                    style = MaterialTheme.typography.labelMedium,
                    color = ReaderColors.inkMuted,
                )
            }
            else -> Text(
                "Counting…",
                style = MaterialTheme.typography.labelMedium,
                color = ReaderColors.inkMuted,
            )
        }
    }
}

private fun sourceKindLabel(document: net.awkay.spanishreader.poc05a.document.Document): String =
    document.source.kind.name.lowercase()

/** The sample action for Paste; kept beside the screen so Paste never needs a file. */
fun sampleImportText(): String = SAMPLE_TEXT
