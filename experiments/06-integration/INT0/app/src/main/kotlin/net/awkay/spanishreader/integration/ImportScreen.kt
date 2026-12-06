package net.awkay.spanishreader.integration

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import net.awkay.spanishreader.poc05d.llm.AdaptTextRequest
import net.awkay.spanishreader.poc05d.llm.CefrLevel

private const val SAMPLE_TEXT = """El niño comió una manzana en el mercado. El vino estaba frío.
Ayer fui al banco. La guagua llegó tarde.

La ventana estaba abierta y el café estaba caliente."""

private val PrepareShape = RoundedCornerShape(10.dp)
private val PrepareOutline = BorderStroke(1.dp, ReaderColors.burntOrange)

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
    studio: AppViewModel,
    adapting: Boolean = false,
    onImportSharedLink: (() -> Unit)? = null,
) {
    val text = draft?.text.orEmpty()
    val title = draft?.title.orEmpty()
    val ready = preview as? ImportPreview.Ready
    val frozen = saving || persisting || adapting
    val canSave = ready != null && !frozen && !preparing && recoveryError == null
    val settings = studio.studioSettings
    var expanded by rememberSaveable { mutableStateOf(false) }
    var info by rememberSaveable { mutableStateOf(false) }
    var overflow by remember { mutableStateOf(false) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(settings.adaptPinned, adapting, aiResult) {
        if (settings.adaptPinned && !adapting && !aiResult) studio.loadAdaptPinnedPreview()
    }

    Column(
        Modifier.fillMaxSize().background(ReaderColors.paper)
            .safeDrawingPadding().imePadding().testTag("prepare-safe-area"),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, enabled = !saving && (!persisting || adapting),
                modifier = Modifier.testTag("import-back")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text(if (aiResult) "Review AI result" else "Prepare text",
                Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall.copy(fontFamily = ReaderFonts.ui, fontWeight = FontWeight.Bold))
            Box {
                IconButton(onClick = { overflow = true }, enabled = !frozen && !preparing) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = "More options")
                }
                DropdownMenu(expanded = overflow, onDismissRequest = { overflow = false }) {
                    if (text.isBlank() && !aiResult) {
                        DropdownMenuItem(text = { Text("Use sample text") }, onClick = {
                            overflow = false
                            onUseSample()
                        })
                    }
                    DropdownMenuItem(text = { Text("Clear") }, enabled = text.isNotEmpty(), onClick = {
                        overflow = false
                        confirmClear = true
                    })
                }
            }
        }
        if (confirmClear) {
            AlertDialog(onDismissRequest = { confirmClear = false },
                title = { Text("Clear this text?") },
                confirmButton = { TextButton(onClick = { confirmClear = false; onClear() }) { Text("Clear") } },
                dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } })
        }

        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val fontScale = LocalDensity.current.fontScale
            val scrollPage = maxHeight < (if (expanded) 530 else 330).dp ||
                fontScale > 1.3f || recoveryError != null || cleanupPending ||
                (expanded && settings.adaptPinned) || info || onImportSharedLink != null
            Column(
                Modifier.fillMaxSize()
                    .then(if (scrollPage) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .testTag("import-editor"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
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


                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Title", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    val source = when {
                        aiResult && studio.adaptedLevel != null -> "AI adapted · ${studio.adaptedLevel}"
                        aiResult -> "AI generated"
                        draft?.sourceName?.startsWith("Web · ") == true -> "Web article"
                        draft?.sourceKind == DocumentSourceKind.TXT -> "Text file"
                        draft?.sourceName == SHARED_SOURCE_NAME -> "Shared text"
                        else -> "Pasted text"
                    }
                    Row(Modifier.clip(PrepareShape).background(ReaderColors.clay).padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        if (source == "Web article") Icon(Icons.Outlined.Link, null, Modifier.size(16.dp))
                        Text(source, style = MaterialTheme.typography.labelMedium)
                    }
                }
                OutlinedTextField(
                    value = title, onValueChange = onTitleChange, singleLine = true,
                    readOnly = adapting, enabled = !saving && !persisting && !preparing || adapting,
                    shape = PrepareShape, textStyle = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.fillMaxWidth().testTag("import-title")
                        .semantics { contentDescription = "Title" },
                )
                if (onImportSharedLink != null && !adapting) {
                    TextButton(onClick = onImportSharedLink, enabled = canSave) { Text("Import shared link") }
                }
                if (aiResult) {
                    Text("Edits to this AI result are kept for this session until saved.",
                        style = MaterialTheme.typography.labelMedium, color = ReaderColors.inkMuted)
                    if (hasOriginal) TextButton(onClick = onBack, enabled = !frozen) { Text("Use original draft") }
                } else {
                    PrepareAdaptationCard(studio, expanded, { expanded = !expanded }, info, { info = !info },
                        adapting, canSave, text.length > AdaptTextRequest.MAX_SOURCE_LENGTH)
                }
                Row(Modifier.fillMaxWidth().testTag("import-preview"), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (aiResult) "Adapted text".takeIf { studio.adaptedLevel != null } ?: "Text" else "Text",
                        Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    when (preview) {
                        is ImportPreview.Ready -> Text("${preview.wordCount} words",
                            Modifier.testTag("import-word-count"), style = MaterialTheme.typography.labelLarge, color = ReaderColors.inkMuted)
                        ImportPreview.Checking -> Text("Checking…", color = ReaderColors.inkMuted)
                        else -> Unit
                    }
                }
                OutlinedTextField(
                    value = text, onValueChange = onTextChange,
                    readOnly = adapting, enabled = !saving && !persisting && !preparing || adapting,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = ReaderFonts.book, lineHeight = 24.sp),
                    shape = PrepareShape,
                    modifier = Modifier.fillMaxWidth()
                        .then(if (scrollPage) Modifier.height(180.dp) else Modifier.weight(1f))
                        .testTag("import-text").semantics { contentDescription = "Text" },
                )
                if (preparing) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("Reading file…", Modifier.padding(start = 8.dp).weight(1f))
                        TextButton(onClick = onBack) { Text("Cancel") }
                    }
                }
                (preview as? ImportPreview.Invalid)?.let {
                    Text(it.message, Modifier.testTag("import-error"), color = ReaderColors.error)
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(onClick = onSaveForLater, enabled = canSave, shape = PrepareShape,
                border = if (canSave) PrepareOutline else BorderStroke(1.dp, ReaderColors.outline),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("import-save-later"),
                contentPadding = PaddingValues(horizontal = 9.dp, vertical = 6.dp)) {
                Text("Save for later", color = if (canSave) ReaderColors.burntOrange else ReaderColors.inkMuted)
            }
            Button(onClick = onStartReading, enabled = canSave, shape = PrepareShape,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("import-start-reading"),
                contentPadding = PaddingValues(horizontal = 9.dp, vertical = 6.dp)) {
                if (LocalDensity.current.fontScale <= 1.15f) {
                    Icon(Icons.Outlined.MenuBook, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                }
                Text(if (saving) "Saving…" else "Start reading",
                    color = if (canSave) MaterialTheme.colorScheme.onPrimary else ReaderColors.inkMuted)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PrepareAdaptationCard(
    vm: AppViewModel,
    expanded: Boolean, toggleExpanded: () -> Unit,
    info: Boolean, toggleInfo: () -> Unit,
    adapting: Boolean, canSave: Boolean, tooLong: Boolean,
) {
    val settings = vm.studioSettings
    val pinned = vm.adaptPinnedPreview
    val pinsAvailable = !settings.adaptPinned || !pinned?.words.isNullOrEmpty()
    val editable = !adapting && !vm.importBusy
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(ReaderColors.clay).padding(10.dp)
            .testTag("prepare-adaptation"),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(
                onClick = { if (adapting) vm.requestStudioText() else vm.openTextStudio(StudioMode.ADAPT, immediate = true) },
                enabled = if (adapting) !vm.studioRunning && !vm.importBusy else canSave && !tooLong && pinsAvailable,
                shape = PrepareShape, border = PrepareOutline,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    .testTag(if (adapting) "studio-request" else "studio-adapt"),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
            ) {
                Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(19.dp), tint = ReaderColors.burntOrange)
                Spacer(Modifier.width(6.dp))
                Text(when {
                    vm.studioRunning && adapting -> "Adapting…"
                    adapting -> "Retry"
                    else -> "Adapt to ${settings.level.name} Spanish"
                }, color = if (canSave || adapting) ReaderColors.burntOrange else ReaderColors.inkMuted)
            }
            OutlinedIconButton(onClick = toggleExpanded, enabled = editable, shape = PrepareShape,
                border = PrepareOutline, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Outlined.Tune, contentDescription = "Adaptation settings", tint = ReaderColors.burntOrange)
            }
        }
        if (expanded) {
            Text("Language level", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                CefrLevel.entries.forEach { level ->
                    val selected = level == settings.level
                    TextButton(onClick = { vm.editStudioSettings(settings.copy(level = level)) }, enabled = editable,
                        modifier = Modifier.heightIn(min = 48.dp)
                            .clip(PrepareShape).background(if (selected) ReaderColors.paper else ReaderColors.clay),
                        contentPadding = PaddingValues(horizontal = 9.dp)) { Text(level.name) }
                }
            }
            Text("Spanish variant", style = MaterialTheme.typography.labelLarge)
            StudioVariant.entries.forEach { variant ->
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                    selected = variant == settings.variant, enabled = editable, role = Role.RadioButton,
                    onClick = { vm.editStudioSettings(settings.copy(variant = variant)) }),
                    verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(variant == settings.variant, onClick = null, enabled = editable, modifier = Modifier.size(36.dp))
                    Text(if (variant == StudioVariant.LATIN_AMERICAN) "Latin American" else "European",
                        style = MaterialTheme.typography.bodyMedium)
                }
            }
            Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(settings.adaptPinned, { vm.editStudioSettings(settings.copy(adaptPinned = it)) }, enabled = editable,
                    modifier = Modifier.testTag("prepare-pinned"))
                Column {
                    Text("Include pinned words", style = MaterialTheme.typography.bodyMedium)
                    Text("Up to 20 words from your vocabulary", style = MaterialTheme.typography.labelMedium,
                        color = ReaderColors.inkMuted)
                }
            }
            HorizontalDivider(color = ReaderColors.outline)
        }
        if (settings.adaptPinned) {
            Text(when {
                vm.adaptPinnedError -> "Pinned words could not be loaded. Turn off pinned words or reopen the editor."
                pinned == null -> "Loading pinned words…"
                pinned.words.isEmpty() -> "Pin words in Vocabulary or turn off pinned words."
                else -> "${pinned.words.size} selected · ${pinned.excluded} excluded"
            }, style = MaterialTheme.typography.labelMedium)
            if ((expanded || info) && pinned != null && pinned.words.isNotEmpty()) {
                Text(pinned.words.joinToString(" · "), style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.testTag("studio-selected-words"))
            }
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Shorten text", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Switch(checked = vm.shortenAdaptation, onCheckedChange = { vm.shortenAdaptation = it },
                enabled = editable, colors = SwitchDefaults.colors(
                    uncheckedTrackColor = ReaderColors.outline,
                    uncheckedThumbColor = ReaderColors.floating,
                    uncheckedBorderColor = ReaderColors.outline,
                ), modifier = Modifier.testTag("prepare-shorten").semantics { contentDescription = "Shorten text" })
        }
        HorizontalDivider(color = ReaderColors.outline)
        TextButton(onClick = toggleInfo, contentPadding = PaddingValues(horizontal = 2.dp),
            modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(Icons.Outlined.Info, contentDescription = null, Modifier.size(17.dp), tint = ReaderColors.inkMuted)
            Spacer(Modifier.width(5.dp))
            Text("DeepSeek · Cloud request · Charges may apply", color = ReaderColors.inkMuted,
                style = MaterialTheme.typography.labelMedium)
        }
        if (info) Text("Adapt sends the current text and any selected words shown here to DeepSeek. Shorten asks for about half the length.",
            style = MaterialTheme.typography.labelMedium)
        if (tooLong) Text("Choose a shorter passage (up to 8,000 characters).", color = ReaderColors.error)
        if (adapting) {
            vm.studioError?.let { Text(it, color = ReaderColors.error, modifier = Modifier.testTag("studio-error")) }
            TextButton(onClick = vm::leaveTextStudio) { Text("Cancel") }
        }
    }
}

fun sampleImportText(): String = SAMPLE_TEXT
