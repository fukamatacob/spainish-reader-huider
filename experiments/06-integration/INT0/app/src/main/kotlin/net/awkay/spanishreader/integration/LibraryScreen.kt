package net.awkay.spanishreader.integration

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Create
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import net.awkay.spanishreader.integration.core.userdb.LibraryItem

/**
 * Terra Bento Library.
 *
 * All sectioning happens in [LibraryProjection], a pure function. This screen only
 * renders what the projection decided and never writes to the User DB.
 */
@Composable
fun LibraryScreen(
    viewModel: AppViewModel,
    onOpen: (String) -> Unit,
    onPaste: () -> Unit,
    onFile: () -> Unit,
    onHistory: () -> Unit,
    onSettings: () -> Unit,
    onVocabulary: () -> Unit,
    onRename: (String, String) -> Unit,
) {
    val projection = remember(viewModel.library) { LibraryProjection.from(viewModel.library) }
    var readingExpanded by rememberSaveable { mutableStateOf(false) }
    var archiveExpanded by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ReaderColors.paper)
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Reader Huider",
                modifier = Modifier.weight(1f),
                style = LibraryType.screenTitle,
            )
            IconButton(
                onClick = viewModel::openLibrarySearch,
                enabled = !viewModel.librarySearchOpen,
                modifier = Modifier.size(48.dp).testTag("library-search-open"),
            ) {
                Icon(
                    Icons.Outlined.Search,
                    contentDescription = "Search library",
                    tint = if (viewModel.librarySearchOpen) {
                        ReaderColors.inkMuted
                    } else {
                        ReaderColors.ink
                    },
                )
            }
            IconButton(
                onClick = onHistory,
                modifier = Modifier.size(48.dp).testTag("library-history"),
            ) {
                Icon(
                    Icons.Outlined.History,
                    contentDescription = "Lookup history",
                    tint = ReaderColors.ink,
                )
            }
            IconButton(onClick = onSettings, modifier = Modifier.size(48.dp)) {
                Icon(
                    Icons.Outlined.Settings,
                    contentDescription = "Settings",
                    tint = ReaderColors.ink,
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .testTag("library-content"),
        ) {
            // Recovery and cleanup actions must be reachable without being forced into the
            // editor: a cold start on Library with an unreadable snapshot otherwise has no
            // route to Retry or Discard.
            LibraryDraftNotice(
                recoveryError = viewModel.importDraftRecoveryError,
                recovering = viewModel.importDraftRecovering,
                cleanupPending = viewModel.importDraftCleanupPending,
                persisting = viewModel.importDraftPersisting,
                onRetryRecovery = viewModel::retryImportDraftRecovery,
                onDiscardRecovery = viewModel::discardUnreadableImportDraft,
                onRetryCleanup = viewModel::retryDraftCleanup,
            )

            val searching = viewModel.librarySearchOpen
            // The search field stays visible in search mode, including for a blank
            // query. A blank query is not a search: the exact home sections render below
            // the field, as SPEC §10.1 requires.
            if (searching) {
                LibrarySearchField(
                    value = viewModel.librarySearchQuery,
                    onValueChange = viewModel::updateLibrarySearchQuery,
                    onClose = viewModel::closeLibrarySearch,
                )
                Spacer(Modifier.height(16.dp))
            }
            val search = viewModel.librarySearch
            if (searching && search.isSearching) {
                LibrarySearchResults(
                    search = search,
                    loading = viewModel.libraryLoading,
                    error = viewModel.libraryError,
                    onRetry = viewModel::refreshLibrary,
                    onOpen = onOpen,
                    onRename = onRename,
                    onArchive = viewModel::setLibraryDocumentArchived,
                    onDelete = viewModel::openLibraryDelete,
                )
            } else {
                LibraryHomeSections(
                    projection = projection,
                    readingExpanded = readingExpanded,
                    archiveExpanded = archiveExpanded,
                    onArchiveExpandedChange = { archiveExpanded = it },
                    onReadingExpandedChange = { readingExpanded = it },
                    loading = viewModel.libraryLoading,
                    error = viewModel.libraryError,
                    onRetry = viewModel::refreshLibrary,
                    onOpen = onOpen,
                    onPaste = onPaste,
                    onGenerate = { viewModel.openTextStudio(StudioMode.GENERATE) },
                    onUrl = { viewModel.openUrlImport() },
                    onFile = onFile,
                    onRename = onRename,
                    onArchive = viewModel::setLibraryDocumentArchived,
                    onDelete = viewModel::openLibraryDelete,
                )
            }
        }

        HorizontalDivider(color = ReaderColors.outline)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(72.dp),
        ) {
            NavigationTab(
                label = "Library",
                icon = Icons.AutoMirrored.Outlined.List,
                active = true,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("tab-library"),
                onClick = {},
            )
            NavigationTab(
                label = "Vocabulary",
                icon = Icons.Outlined.Search,
                active = false,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("tab-vocabulary"),
                onClick = onVocabulary,
            )
        }
    }
}

/**
 * Search results over document titles.
 *
 * Results are the authoritative library rows filtered by [LibrarySearch], so this
 * never re-sorts and never re-reads the database. A refresh error is shown as a
 * separate banner with a retry, never in place of the last good results: that is the
 * [LibraryLoader] contract this screen renders.
 */
@Composable
private fun LibrarySearchResults(
    search: LibrarySearch.State,
    loading: Boolean,
    error: String?,
    onRetry: () -> Unit,
    onOpen: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onArchive: (String, Boolean) -> Unit,
    onDelete: (String, String) -> Unit,
) {
    // Errors and loading are kept apart from the results so neither replaces the list
    // the user is currently looking at.
    if (error != null) {
        Column(
            modifier = Modifier.fillMaxWidth().testTag("library-search-error"),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("Could not refresh the library.", style = LibraryType.rowTitle, color = ReaderColors.ink)
            Text(error, style = LibraryType.meta)
            TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Try again", style = LibraryType.ui, color = ReaderColors.burntOrange)
            }
        }
        Spacer(Modifier.height(12.dp))
    }

    when {
        // Only genuinely empty results while a query is active show the empty message.
        search.results.isEmpty() && loading -> Row(
            modifier = Modifier.testTag("library-search-loading"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = ReaderColors.burntOrange,
            )
            Spacer(Modifier.width(10.dp))
            Text("Loading your library…", style = LibraryType.ui)
        }
        search.results.isEmpty() && error == null -> Text(
            "No documents match \"${search.query}\".",
            style = LibraryType.ui,
            color = ReaderColors.ink,
            modifier = Modifier.testTag("library-search-empty"),
        )
        search.results.isEmpty() -> Unit
        else -> search.results.forEach { item ->
            ReadingRow(
                item,
                onClick = { onOpen(item.document.id) },
                onRename = { onRename(item.document.id, item.document.title) },
                onArchive = { onArchive(item.document.id, true) },
                onDelete = { onDelete(item.document.id, item.document.title) },
            )
        }
    }
}

/**
 * Search entry with a 48 dp close target.
 *
 * The field region is 48 dp like the Vocabulary search, so it meets the design-system
 * minimum without introducing new typography or colours.
 */
@Composable
private fun LibrarySearchField(
    value: String,
    onValueChange: (String) -> Unit,
    onClose: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(ReaderColors.clay)
            .padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Outlined.Search,
            contentDescription = null,
            tint = ReaderColors.ink,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .semantics { contentDescription = "Search documents by title" },
            contentAlignment = Alignment.CenterStart,
        ) {
            if (value.isEmpty()) {
                Text(
                    "Search documents by title",
                    style = LibraryType.ui,
                    color = ReaderColors.ink.copy(alpha = 0.75f),
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("library-search-field"),
                singleLine = true,
                textStyle = LibraryType.ui.copy(color = ReaderColors.ink),
                cursorBrush = SolidColor(ReaderColors.burntOrange),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            )
        }
        TextButton(
            onClick = onClose,
            modifier = Modifier.heightIn(min = 48.dp).testTag("library-search-close"),
        ) {
            Text("Close", style = LibraryType.ui, color = ReaderColors.burntOrange)
        }
    }
}


/**
 * The unchanged home sections.
 *
 * Extracted verbatim so search mode can replace it wholesale without the two layouts
 * sharing indentation or state. Behaviour, order and test tags are exactly as before.
 */
@Composable
private fun LibraryHomeSections(
    projection: LibraryProjection,
    readingExpanded: Boolean,
    archiveExpanded: Boolean,
    onArchiveExpandedChange: (Boolean) -> Unit,
    onReadingExpandedChange: (Boolean) -> Unit,
    loading: Boolean,
    error: String?,
    onRetry: () -> Unit,
    onOpen: (String) -> Unit,
    onPaste: () -> Unit,
    onGenerate: () -> Unit,
    onUrl: () -> Unit,
    onFile: () -> Unit,
    onRename: (String, String) -> Unit,
    onArchive: (String, Boolean) -> Unit,
    onDelete: (String, String) -> Unit,
) {
    if (projection.continueReading != null) {
        ContinueCard(
            item = projection.continueReading,
            onClick = { onOpen(projection.continueReading.document.id) },
            onArchive = { onArchive(projection.continueReading.document.id, true) },
            onDelete = {
                onDelete(projection.continueReading.document.id, projection.continueReading.document.title)
            },
            onRename = {
                onRename(projection.continueReading.document.id, projection.continueReading.document.title)
            },
        )
        Spacer(Modifier.height(32.dp))
    }

    Text("Add something to read", style = LibraryType.sectionTitle)
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        BentoAction(
            title = "Paste text",
            subtitle = "From clipboard",
            icon = Icons.Outlined.ContentPaste,
            modifier = Modifier.weight(1f).testTag("bento-paste"),
            onClick = onPaste,
        )
        BentoAction(
            title = "Load TXT",
            subtitle = "From device",
            icon = Icons.Outlined.FolderOpen,
            modifier = Modifier.weight(1f).testTag("bento-file"),
            onClick = onFile,
        )
    }

    Spacer(Modifier.height(12.dp))
    BentoAction(
        title = "Generate text",
        subtitle = "With DeepSeek",
        icon = Icons.Outlined.Create,
        modifier = Modifier.fillMaxWidth().testTag("bento-generate"),
        onClick = onGenerate,
    )

    Spacer(Modifier.height(12.dp))
    BentoAction(
        title = "Import URL",
        subtitle = "Web article",
        icon = Icons.Outlined.FolderOpen,
        modifier = Modifier.fillMaxWidth().testTag("bento-url"),
        onClick = onUrl,
    )
    if (projection.readingNow.isNotEmpty()) {
        Spacer(Modifier.height(32.dp))
        SectionHeader("Reading now")
        val visible = if (readingExpanded) {
            projection.readingNow
        } else {
            projection.readingNow.take(READING_NOW_COLLAPSED)
        }
        visible.forEach { item ->
            ReadingRow(
                item,
                onClick = { onOpen(item.document.id) },
                onRename = { onRename(item.document.id, item.document.title) },
                onArchive = { onArchive(item.document.id, true) },
                onDelete = { onDelete(item.document.id, item.document.title) },
            )
        }
        if (projection.readingNow.size > READING_NOW_COLLAPSED) {
            ShowMoreLess(
                expanded = readingExpanded,
                hiddenCount = projection.readingNow.size - READING_NOW_COLLAPSED,
                onToggle = { onReadingExpandedChange(!readingExpanded) },
            )
        }
    }

    if (projection.wantToRead.isNotEmpty()) {
        Spacer(Modifier.height(32.dp))
        SectionHeader("Want to read")
        projection.wantToRead.forEach { item ->
            ReadingRow(
                item,
                onClick = { onOpen(item.document.id) },
                onRename = { onRename(item.document.id, item.document.title) },
                onArchive = { onArchive(item.document.id, true) },
                onDelete = { onDelete(item.document.id, item.document.title) },
            )
        }
    }

    if (projection.finished.isNotEmpty()) {
        Spacer(Modifier.height(32.dp))
        SectionHeader("Finished")
        projection.finished.forEach { item ->
            ReadingRow(
                item,
                onClick = { onOpen(item.document.id) },
                onRename = { onRename(item.document.id, item.document.title) },
                onArchive = { onArchive(item.document.id, true) },
                onDelete = { onDelete(item.document.id, item.document.title) },
            )
        }
    }

    if (projection.archived.isNotEmpty()) {
        Spacer(Modifier.height(32.dp))
        TextButton(
            onClick = { onArchiveExpandedChange(!archiveExpanded) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("library-archive-toggle"),
        ) {
            val action = if (archiveExpanded) "Hide" else "Show"
            Text("$action Archive (" + projection.archived.size + ")", style = LibraryType.ui)
        }
        if (archiveExpanded) {
            projection.archived.forEach { item ->
                ReadingRow(
                    item,
                    onClick = { onOpen(item.document.id) },
                    onRename = { onRename(item.document.id, item.document.title) },
                    onArchive = { onArchive(item.document.id, false) },
                    onDelete = { onDelete(item.document.id, item.document.title) },
                )
            }
        }
    }

    LibraryStateMessage(
        projection = projection,
        loading = loading,
        error = error,
        onRetry = onRetry,
    )
}


/**
 * The saved-draft notice shown on Library itself.
 *
 * It is compact and non-blocking: Library stays fully usable, and the user is not pushed
 * into the editor. Both the recovery choice and the post-commit cleanup retry live here
 * because that is where a cold start lands.
 */
@Composable
private fun LibraryDraftNotice(
    recoveryError: String?,
    recovering: Boolean,
    cleanupPending: Boolean,
    persisting: Boolean,
    onRetryRecovery: () -> Unit,
    onDiscardRecovery: () -> Unit,
    onRetryCleanup: () -> Unit,
) {
    if (recoveryError == null && !cleanupPending) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(ReaderColors.orangeTint)
            .padding(12.dp)
            .testTag("library-draft-notice"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (recoveryError != null) {
            Text(
                "A saved draft could not be restored.",
                style = LibraryType.rowTitle,
                color = ReaderColors.ink,
            )
            Text(recoveryError, style = LibraryType.meta, color = ReaderColors.inkMuted)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = onRetryRecovery,
                    enabled = !recovering && !persisting,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("library-recovery-retry"),
                ) { Text(if (recovering) "Retrying…" else "Retry") }
                TextButton(
                    onClick = onDiscardRecovery,
                    enabled = !recovering && !persisting,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("library-recovery-discard"),
                ) { Text("Discard") }
            }
        }
        if (cleanupPending) {
            Text(
                "A saved document left its draft copy behind.",
                style = LibraryType.rowTitle,
                color = ReaderColors.ink,
            )
            TextButton(
                onClick = onRetryCleanup,
                enabled = !persisting && !recovering,
                modifier = Modifier.heightIn(min = 48.dp).testTag("library-cleanup-retry"),
            ) { Text("Remove draft copy") }
        }
    }
}

private const val READING_NOW_COLLAPSED = 3
private const val EXPAND_ANIM_MS = 200

@Composable
private fun SectionHeader(text: String) {
    Text(text, style = LibraryType.sectionTitle)
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun ContinueCard(
    item: LibraryItem,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit,
) {
    val percent = item.progressPercent()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ReaderColors.continueSurface)
            .clickable(onClick = onClick)
            .padding(20.dp)
            .testTag("continue-card"),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Continue reading",
                modifier = Modifier.weight(1f),
                style = LibraryType.label,
                color = ReaderColors.ink,
            )
            DocumentOverflowAction(
                title = item.document.title,
                onRename = onRename,
                onArchive = onArchive,
                onDelete = onDelete,
                archived = item.document.archivedAt != null,
                tag = "library-overflow-continue",
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            item.document.title,
            style = LibraryType.bookTitle,
            // Two lines: long titles stay identifiable instead of being cut to a
            // meaningless fragment.
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(12.dp))
        LinearProgressIndicator(
            progress = { item.progressFraction() },
            modifier = Modifier.fillMaxWidth().height(4.dp),
            color = ReaderColors.burntOrange,
            trackColor = ReaderColors.progressTrack,
        )
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "${item.document.wordCount} words",
                style = LibraryType.meta,
                color = ReaderColors.ink,
                modifier = Modifier.weight(1f),
            )
            if (percent != null) {
                Text("$percent%", style = LibraryType.meta, color = ReaderColors.ink)
                Spacer(Modifier.width(12.dp))
            }
            Text(
                "Continue",
                style = LibraryType.rowTitle,
                color = ReaderColors.ink,
            )
        }
    }
}

@Composable
private fun BentoAction(
    title: String,
    subtitle: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(ReaderColors.clay)
            .clickable(onClick = onClick)
            .padding(16.dp)
            .heightIn(min = 96.dp),
    ) {
        Icon(icon, contentDescription = null, tint = ReaderColors.burntOrange)
        Spacer(Modifier.height(10.dp))
        Text(title, style = LibraryType.rowTitle, color = ReaderColors.ink)
        Spacer(Modifier.height(2.dp))
        Text(subtitle, style = LibraryType.meta, color = ReaderColors.ink)
    }
}

/**
 * Flat reading row: title, word count, percent and an orange progress bar.
 * Not a card, per the design system.
 */
@Composable
private fun ReadingRow(
    item: LibraryItem,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit,
) {
    val percent = item.progressPercent()
    val target = item.progressFraction()
    val animated by animateFloatAsState(
        targetValue = target,
        animationSpec = tween(EXPAND_ANIM_MS),
        label = "library-row-progress",
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp)
            .heightIn(min = 48.dp)
            .semantics { contentDescription = item.document.title },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                item.document.title,
                style = LibraryType.rowTitle,
                // Long titles wrap instead of losing their identity.
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (percent != null) {
                Spacer(Modifier.width(12.dp))
                Text("$percent%", style = LibraryType.meta, color = ReaderColors.ink)
            }
            Spacer(Modifier.width(4.dp))
            DocumentOverflowAction(
                title = item.document.title,
                onRename = onRename,
                onArchive = onArchive,
                onDelete = onDelete,
                archived = item.document.archivedAt != null,
                tag = "library-overflow-${item.document.id}",
            )
        }
        Spacer(Modifier.height(4.dp))
        Text("${item.document.wordCount} words", style = LibraryType.meta)
        if (percent != null) {
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { animated },
                modifier = Modifier.fillMaxWidth().height(4.dp),
                color = ReaderColors.burntOrange,
                trackColor = ReaderColors.progressTrack,
            )
        }
    }
    HorizontalDivider(color = ReaderColors.outline)
}

/**
 * The single overflow action for one document.
 *
 * The tag sits on the IconButton itself, which is the clickable node, so a test or an
 * accessibility tool addresses the action and never the surrounding row.
 */
@Composable
private fun DocumentOverflowAction(
    title: String,
    onRename: () -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit,
    archived: Boolean,
    tag: String,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier.size(48.dp).testTag(tag),
        ) {
            Icon(
                Icons.Default.MoreVert,
                contentDescription = "Actions for $title",
                tint = ReaderColors.ink,
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text("Rename", style = LibraryType.ui, color = ReaderColors.ink) },
                onClick = {
                    expanded = false
                    onRename()
                },
                modifier = Modifier.heightIn(min = 48.dp).testTag("library-rename-item"),
            )
            DropdownMenuItem(
                text = { Text(if (archived) "Restore" else "Archive", style = LibraryType.ui, color = ReaderColors.ink) },
                onClick = {
                    expanded = false
                    onArchive()
                },
                modifier = Modifier.heightIn(min = 48.dp)
                    .testTag(if (archived) "library-restore-item" else "library-archive-item"),
            )
            DropdownMenuItem(
                text = { Text("Delete", style = LibraryType.ui, color = ReaderColors.ink) },
                onClick = {
                    expanded = false
                    onDelete()
                },
                modifier = Modifier.heightIn(min = 48.dp).testTag("library-delete-item"),
            )
        }
    }
}

@Composable
private fun ShowMoreLess(expanded: Boolean, hiddenCount: Int, onToggle: () -> Unit) {
    TextButton(
        onClick = onToggle,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("reading-show-more"),
    ) {
        Text(
            if (expanded) "Show less" else "Show $hiddenCount more",
            style = LibraryType.ui,
            color = ReaderColors.burntOrange,
        )
    }
}

@Composable
private fun LibraryStateMessage(
    projection: LibraryProjection,
    loading: Boolean,
    error: String?,
    onRetry: () -> Unit,
) {
    when {
        // A read error is never presented as an empty collection.
        error != null -> Column(modifier = Modifier.padding(top = 32.dp).testTag("library-error")) {
            Text(
                "Library could not be loaded.",
                style = LibraryType.rowTitle,
                color = ReaderColors.ink,
            )
            Spacer(Modifier.height(4.dp))
            Text(error, style = LibraryType.meta)
            TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Try again", style = LibraryType.ui, color = ReaderColors.burntOrange)
            }
        }
        // First load with nothing yet on screen.
        loading && projection.isEmpty -> Row(
            modifier = Modifier.padding(top = 32.dp).testTag("library-loading"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = ReaderColors.burntOrange,
            )
            Spacer(Modifier.width(10.dp))
            Text("Loading your library…", style = LibraryType.ui)
        }
        // Confirmed empty: the read succeeded and returned nothing.
        projection.isEmpty -> Text(
            "Your library is empty. Paste a Spanish text or choose a TXT file; " +
                "everything stays on this device.",
            style = LibraryType.ui,
            color = ReaderColors.ink,
            modifier = Modifier.padding(top = 24.dp).testTag("library-empty"),
        )
    }
}
