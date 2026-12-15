package net.awkay.spanishreader.integration

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import net.awkay.spanishreader.poc05a.document.SourceKind
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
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
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import net.awkay.spanishreader.poc05d.llm.CefrLevel

private const val SAMPLE_TEXT = """El niño comió una manzana en el mercado. El vino estaba frío.
Ayer fui al banco. La guagua llegó tarde.

La ventana estaba abierta y el café estaba caliente."""

private val PrepareShape = RoundedCornerShape(10.dp)
private val PrepareGutter = 16.dp

private object PrepareType {
    private fun ui(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, color: Color = ReaderColors.ink) =
        TextStyle(fontFamily = ReaderFonts.ui, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, color = color)

    val header = ui(27, 34, FontWeight.SemiBold)
    val label = ui(16, 22, FontWeight.SemiBold)
    val button = ui(15, 20, FontWeight.SemiBold)
    val group = ui(14, 18, FontWeight.Medium)
    val choice = ui(14, 20)
    val selected = ui(14, 20, FontWeight.SemiBold)
    val meta = ui(12, 16, color = ReaderColors.inkMuted)
    val title = TextStyle(fontFamily = ReaderFonts.book, fontSize = 19.sp, lineHeight = 25.sp, color = ReaderColors.ink)
    val body = title.copy(lineHeight = 27.sp)
}

@Composable
private fun PrepareAction(
    label: String, onClick: () -> Unit, enabled: Boolean, modifier: Modifier,
    filled: Boolean = false, icon: ImageVector? = null,
) {
    val accent = if (enabled) ReaderColors.burntOrange else ReaderColors.outline
    val ink = when {
        !enabled -> ReaderColors.inkMuted
        filled -> MaterialTheme.colorScheme.onPrimary
        else -> accent
    }
    Row(
        modifier.heightIn(min = 48.dp).clip(PrepareShape)
            .background(if (filled) accent else Color.Transparent)
            .then(if (filled) Modifier else Modifier.border(1.dp, accent, PrepareShape))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(20.dp), tint = ink)
            Spacer(Modifier.width(8.dp))
        }
        Text(label, style = PrepareType.button, color = ink, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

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
    val sourceKind = draft?.original?.sourceKind
    val book = sourceKind == SourceKind.EPUB || sourceKind == SourceKind.FB2
    var showFormatted by remember(sourceKind) { mutableStateOf(false) }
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

    BoxWithConstraints(
        Modifier.fillMaxSize().background(ReaderColors.paper)
            .safeDrawingPadding().testTag("prepare-safe-area"),
    ) {
        val density = LocalDensity.current
        val keyboardVisible = WindowInsets.ime.getBottom(density) > 0
        val editorViewport = with(density) { PrepareType.body.lineHeight.toDp() } * 3 + 32.dp
        val criticalHeight = maxHeight < editorViewport + 120.dp
        val compact = keyboardVisible || criticalHeight
        var titleFocused by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxSize()) {
            if (!criticalHeight) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = PrepareGutter - 12.dp).heightIn(min = 56.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack, enabled = !saving && (!persisting || adapting),
                        modifier = Modifier.testTag("import-back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                    Text(if (aiResult) "Review AI result" else "Prepare text",
                        Modifier.weight(1f), style = PrepareType.header)
                    Box {
                        IconButton(onClick = { overflow = true }, enabled = !saving && !persisting && !preparing) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = "More options")
                        }
                        DropdownMenu(expanded = overflow, onDismissRequest = { overflow = false }) {
                            if (text.isBlank() && !aiResult && !adapting) {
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
            }
            if (confirmClear) {
                AlertDialog(onDismissRequest = { confirmClear = false },
                    title = { Text("Clear this text?") },
                    confirmButton = { TextButton(onClick = { confirmClear = false; onClear() }) { Text("Clear") } },
                    dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } })
            }

            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val bodyPadding = if (criticalHeight) 0.dp else 8.dp
                val controlsGap = if (criticalHeight && !titleFocused) 0.dp else 12.dp
                val controlsHeight = (maxHeight - editorViewport - bodyPadding * 2 - controlsGap)
                    .coerceAtLeast(0.dp)
                Column(
                    Modifier.fillMaxSize().padding(horizontal = PrepareGutter, vertical = bodyPadding)
                        .testTag("import-editor"),
                    verticalArrangement = Arrangement.spacedBy(controlsGap),
                ) {
                    // Only the sibling controls scroll. The weighted editor is always
                    // measured with the remaining finite height.
                    Column(
                        Modifier.fillMaxWidth().heightIn(max = controlsHeight)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (!compact) {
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
                        }
                        if (!criticalHeight || titleFocused) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (!compact) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text("Title", Modifier.weight(1f), style = PrepareType.label)
                                    val source = when {
                                        aiResult && studio.adaptedLevel != null -> "AI adapted · ${studio.adaptedLevel}"
                                        aiResult -> "AI generated"
                                        draft?.sourceName?.startsWith("Web · ") == true -> "Web article"
                                        sourceKind == SourceKind.MARKDOWN -> "Markdown"
                                        sourceKind == SourceKind.EPUB -> "EPUB"
                                        sourceKind == SourceKind.FB2 -> "FB2"
                                        draft?.sourceKind == DocumentSourceKind.TXT -> "Text file"
                                        draft?.sourceName == SHARED_SOURCE_NAME -> "Shared text"
                                        else -> "Pasted text"
                                    }
                                    Row(Modifier.clip(RoundedCornerShape(20.dp)).background(ReaderColors.clay).padding(horizontal = 10.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        if (source == "Web article") Icon(Icons.Outlined.Link, null, Modifier.size(16.dp))
                                        Text(source, style = PrepareType.meta)
                                    }
                                }
                                BasicTextField(
                                    value = title, onValueChange = onTitleChange, singleLine = true,
                                    readOnly = persisting && adapting, enabled = !saving && !preparing && (!persisting || adapting),
                                    textStyle = PrepareType.title, cursorBrush = SolidColor(ReaderColors.burntOrange),
                                    modifier = Modifier.fillMaxWidth().onFocusChanged { titleFocused = it.hasFocus }
                                        .testTag("import-title")
                                        .semantics { contentDescription = "Title" },
                                    decorationBox = { input ->
                                        Box(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                            .border(1.dp, ReaderColors.outline, PrepareShape)
                                            .padding(horizontal = 12.dp, vertical = 8.dp), contentAlignment = Alignment.CenterStart) {
                                            input()
                                        }
                                    },
                                )
                            }
                        }
                        if (!compact) {
                            if (onImportSharedLink != null && !adapting) {
                                TextButton(onClick = onImportSharedLink, enabled = canSave) { Text("Import shared link") }
                            }
                            if (aiResult) {
                                Text("Edits to this AI result are kept for this session until saved.",
                                    style = MaterialTheme.typography.labelMedium, color = ReaderColors.inkMuted)
                                if (hasOriginal) TextButton(onClick = onBack, enabled = !frozen) { Text("Use original draft") }
                            } else if (!book) {
                                PrepareAdaptationCard(studio, expanded, { expanded = !expanded }, info, { info = !info },
                                    adapting, canSave, AdaptTextRequest.sourceSizeProblem(text))
                            }
                            Row(Modifier.fillMaxWidth().testTag("import-preview"), verticalAlignment = Alignment.CenterVertically) {
                                Text(if (aiResult) "Adapted text".takeIf { studio.adaptedLevel != null } ?: "Text" else "Text",
                                    Modifier.weight(1f), style = PrepareType.label)
                                when (preview) {
                                    is ImportPreview.Ready -> Text("${preview.wordCount} words",
                                        Modifier.testTag("import-word-count"), style = PrepareType.meta)
                                    ImportPreview.Checking -> Text("Checking…", style = PrepareType.meta)
                                    else -> Unit
                                }
                            }
                            if (sourceKind == SourceKind.MARKDOWN && ready != null) {
                                TextButton(onClick = { showFormatted = !showFormatted }) {
                                    Text(if (showFormatted) "Edit source" else "Formatted preview")
                                }
                            }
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
                    if ((book || showFormatted) && ready != null) {
                        val formatted = ready.document
                        val blocks = remember(formatted) { formatted.chapters.flatMap { it.blocks } }
                        LazyColumn(Modifier.fillMaxWidth()
                            .weight(1f)
                            .testTag("import-formatted")) {
                            if (book) {
                                item {
                                    Text(formatted.metadata.authors.joinToString(", "), style = PrepareType.meta)
                                    Text("${formatted.chapters.size} chapters", style = PrepareType.meta)
                                }
                                items(formatted.toc, key = null) { entry ->
                                    Text(entry.title, style = PrepareType.label, modifier = Modifier.padding(vertical = 4.dp))
                                }
                            }
                            items(blocks) { block ->
                                RichReaderBlock(block) {
                                    Text(richText(block), style = richBlockStyle(block, PrepareType.body),
                                        modifier = Modifier.padding(vertical = 5.dp))
                                }
                            }
                        }
                    } else {
                        var editorValue by remember { mutableStateOf(TextFieldValue(text)) }
                        LaunchedEffect(text) {
                            if (editorValue.text != text) {
                                val selection = editorValue.selection
                                editorValue = TextFieldValue(text, TextRange(
                                    selection.start.coerceAtMost(text.length), selection.end.coerceAtMost(text.length),
                                ))
                            }
                        }
                        OutlinedTextField(
                            value = editorValue,
                            onValueChange = { next ->
                                editorValue = next
                                if (next.text != text) onTextChange(next.text)
                            },
                            readOnly = persisting && adapting, enabled = !saving && !preparing && (!persisting || adapting),
                            textStyle = PrepareType.body,
                            shape = PrepareShape,
                            modifier = Modifier.fillMaxWidth()
                                .weight(1f)
                                .testTag("import-text").semantics { contentDescription = "Text" },
                        )
                    }
                }
            }
            if (!criticalHeight) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = PrepareGutter, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PrepareAction("Save for later", onSaveForLater, canSave,
                        Modifier.weight(1f).testTag("import-save-later"))
                    PrepareAction(if (saving) "Saving…" else "Start reading", onStartReading, canSave,
                        Modifier.weight(1f).testTag("import-start-reading"), filled = true,
                        icon = Icons.Outlined.MenuBook.takeIf { LocalDensity.current.fontScale <= 1.15f })
                }
            }
        }
    }
}

@Composable
private fun PrepareAdaptationCard(
    vm: AppViewModel,
    expanded: Boolean, toggleExpanded: () -> Unit,
    info: Boolean, toggleInfo: () -> Unit,
    adapting: Boolean, canSave: Boolean, sizeProblem: String?,
) {
    val settings = vm.studioSettings
    val pinned = vm.adaptPinnedPreview
    val pinsAvailable = !settings.adaptPinned || !pinned?.words.isNullOrEmpty()
    val editable = !adapting && !vm.importBusy
    val canAdapt = if (adapting) !vm.studioRunning && !vm.importBusy else canSave && sizeProblem == null && pinsAvailable
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(ReaderColors.clay).padding(10.dp)
            .testTag("prepare-adaptation"),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            PrepareAction(
                label = when {
                    vm.studioRunning && adapting -> "Adapting…"
                    adapting -> "Retry"
                    else -> "Adapt to ${settings.level.name} Spanish"
                },
                onClick = {
                    if (adapting) vm.requestStudioText()
                    else vm.openTextStudio(StudioMode.ADAPT, immediate = true)
                },
                enabled = canAdapt,
                modifier = Modifier.weight(1f).testTag(if (adapting) "studio-request" else "studio-adapt"),
                icon = Icons.Outlined.AutoAwesome,
            )
            Box(
                Modifier.size(48.dp).clip(PrepareShape)
                    .border(1.dp, if (editable) ReaderColors.burntOrange else ReaderColors.outline, PrepareShape)
                    .clickable(enabled = editable, role = Role.Button, onClick = toggleExpanded)
                    .semantics {
                        contentDescription = "Adaptation settings"
                        stateDescription = if (expanded) "Expanded" else "Collapsed"
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.Tune, null, Modifier.size(20.dp),
                    tint = if (editable) ReaderColors.burntOrange else ReaderColors.inkMuted)
            }
        }
        if (expanded) {
            Spacer(Modifier.height(8.dp))
            Text("Language level", style = PrepareType.group)
            Spacer(Modifier.height(4.dp))
            PrepareLevelSelector(settings.level, editable) { vm.editStudioSettings(settings.copy(level = it)) }
            Spacer(Modifier.height(8.dp))
            Text("Spanish variant", style = PrepareType.group)
            Spacer(Modifier.height(4.dp))
            Column(Modifier.selectableGroup()) {
                StudioVariant.entries.forEach { variant ->
                    val selected = variant == settings.variant
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                            selected = selected, enabled = editable, role = Role.RadioButton,
                            onClick = { vm.editStudioSettings(settings.copy(variant = variant)) }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.width(32.dp), contentAlignment = Alignment.Center) {
                            RadioButton(selected, onClick = null, enabled = editable,
                                modifier = Modifier.testTag("prepare-variant-mark-${variant.name}"))
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(if (variant == StudioVariant.LATIN_AMERICAN) "Latin American" else "European",
                            style = if (selected) PrepareType.selected else PrepareType.choice,
                            modifier = Modifier.testTag("prepare-variant-label-${variant.name}"))
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
                    value = settings.adaptPinned, enabled = editable, role = Role.Checkbox,
                    onValueChange = { vm.editStudioSettings(settings.copy(adaptPinned = it)) })
                    .testTag("prepare-pinned").padding(vertical = 4.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Box(Modifier.width(32.dp).height(with(LocalDensity.current) { PrepareType.choice.lineHeight.toDp() }),
                    contentAlignment = Alignment.Center) {
                    Checkbox(settings.adaptPinned, onCheckedChange = null, enabled = editable,
                        modifier = Modifier.testTag("prepare-pinned-mark"))
                }
                Spacer(Modifier.width(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Include pinned words", style = PrepareType.choice, modifier = Modifier.testTag("prepare-pinned-label"))
                    Text("Up to 20 words from your vocabulary", style = PrepareType.meta)
                }
            }
        }
        if (settings.adaptPinned) {
            Spacer(Modifier.height(4.dp))
            Text(when {
                vm.adaptPinnedError -> "Pinned words could not be loaded. Turn off pinned words or reopen the editor."
                pinned == null -> "Loading pinned words…"
                pinned.words.isEmpty() -> "Pin words in Vocabulary or turn off pinned words."
                else -> "${pinned.words.size} selected · ${pinned.excluded} excluded"
            }, style = PrepareType.meta)
            if ((expanded || info) && pinned != null && pinned.words.isNotEmpty()) {
                Text(pinned.words.joinToString(" · "), style = PrepareType.meta,
                    modifier = Modifier.testTag("studio-selected-words"))
            }
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Shorten text", Modifier.weight(1f), style = PrepareType.choice)
            Switch(checked = vm.shortenAdaptation, onCheckedChange = { vm.shortenAdaptation = it },
                enabled = editable, colors = SwitchDefaults.colors(
                    uncheckedTrackColor = ReaderColors.outline,
                    uncheckedThumbColor = ReaderColors.floating,
                    uncheckedBorderColor = ReaderColors.outline,
                ), modifier = Modifier.testTag("prepare-shorten").semantics { contentDescription = "Shorten text" })
        }
        HorizontalDivider(color = ReaderColors.outline)
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = toggleInfo),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.Info, contentDescription = null, Modifier.size(16.dp), tint = ReaderColors.inkMuted)
            Text("DeepSeek · Cloud request · Charges may apply", style = PrepareType.meta)
        }
        if (info) Text("Adapt sends the current text and any selected words shown here to DeepSeek. Shorten asks for about half the length.",
            style = PrepareType.meta)
        if (sizeProblem != null) Text(sizeProblem,
            style = PrepareType.meta, color = ReaderColors.error)
        if (adapting) {
            vm.studioError?.let { Text(it, color = ReaderColors.error, style = PrepareType.meta,
                modifier = Modifier.testTag("studio-error")) }
            TextButton(onClick = vm::leaveTextStudio) { Text("Cancel", style = PrepareType.button) }
        }
    }
}

@Composable
private fun PrepareLevelSelector(level: CefrLevel, enabled: Boolean, onLevel: (CefrLevel) -> Unit) {
    val trackShape = RoundedCornerShape(20.dp)
    Box(Modifier.fillMaxWidth().testTag("prepare-level-track")) {
        Box(Modifier.align(Alignment.Center).fillMaxWidth().height(36.dp)
            .background(ReaderColors.terracotta.copy(alpha = 0.30f), trackShape))
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            CefrLevel.entries.forEach { option ->
                val selected = option == level
                Box(
                    Modifier.weight(1f).heightIn(min = 48.dp).selectable(
                        selected, enabled = enabled, role = Role.RadioButton, onClick = { onLevel(option) })
                        .testTag("prepare-level-${option.name}"),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.fillMaxWidth().padding(horizontal = 2.dp).heightIn(min = 32.dp)
                        .background(if (selected) ReaderColors.floating else Color.Transparent, trackShape),
                        contentAlignment = Alignment.Center) {
                        Text(option.name, style = (if (selected) PrepareType.selected else PrepareType.choice)
                            .copy(color = if (selected) ReaderColors.ink else ReaderColors.inkMuted),
                            maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

fun sampleImportText(): String = SAMPLE_TEXT
