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
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.ContentPaste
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.imePadding
import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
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
    var queueExpanded by rememberSaveable { mutableStateOf(false) }
    var archiveExpanded by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LibraryPalette.background)
            .statusBarsPadding()
            .imePadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Library",
                modifier = Modifier.weight(1f),
                style = LibraryEditorialType.screenTitle,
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
                        LibraryPalette.secondary
                    } else {
                        LibraryPalette.ink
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
                    tint = LibraryPalette.ink,
                )
            }
            IconButton(onClick = onSettings, modifier = Modifier.size(48.dp)) {
                Icon(
                    Icons.Outlined.Settings,
                    contentDescription = "Settings",
                    tint = LibraryPalette.ink,
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 16.dp)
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
                    queueExpanded = queueExpanded,
                    onQueueToggle = { queueExpanded = !queueExpanded },
                    onPractice = { viewModel.openTextStudio(StudioMode.PRACTICE) },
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

        HorizontalDivider(color = LibraryPalette.divider)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(LibraryPalette.paper)
                .navigationBarsPadding()
                .padding(vertical = 4.dp),
        ) {
            LibraryTab(
                label = "Library",
                icon = Icons.AutoMirrored.Outlined.MenuBook,
                active = true,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("tab-library"),
                onClick = {},
            )
            LibraryTab(
                label = "Vocabulary",
                icon = Icons.Outlined.Translate,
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
            Text("Could not refresh the library.", style = LibraryEditorialType.rowTitle, color = LibraryPalette.ink)
            Text(error, style = LibraryEditorialType.meta)
            TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Try again", style = LibraryEditorialType.ui, color = LibraryPalette.accent)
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
                color = LibraryPalette.accent,
            )
            Spacer(Modifier.width(10.dp))
            Text("Loading your library…", style = LibraryEditorialType.ui)
        }
        search.results.isEmpty() && error == null -> Text(
            "No documents match \"${search.query}\".",
            style = LibraryEditorialType.ui,
            color = LibraryPalette.ink,
            modifier = Modifier.testTag("library-search-empty"),
        )
        search.results.isEmpty() -> Unit
        else -> search.results.forEach { item ->
            ReadingRow(
                item,
                onClick = { onOpen(item.document.id) },
                onRename = { onRename(item.document.id, item.document.title) },
                onArchive = { onArchive(item.document.id, item.document.archivedAt == null) },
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
            .background(LibraryPalette.paper)
            .padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Outlined.Search,
            contentDescription = null,
            tint = LibraryPalette.ink,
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
                    style = LibraryEditorialType.ui,
                    color = LibraryPalette.ink.copy(alpha = 0.75f),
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
                textStyle = LibraryEditorialType.ui.copy(color = LibraryPalette.ink),
                cursorBrush = SolidColor(LibraryPalette.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            )
        }
        TextButton(
            onClick = onClose,
            modifier = Modifier.heightIn(min = 48.dp).testTag("library-search-close"),
        ) {
            Text("Close", style = LibraryEditorialType.ui, color = LibraryPalette.accent)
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
    queueExpanded: Boolean,
    onQueueToggle: () -> Unit,
    onPractice: () -> Unit,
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
        Spacer(Modifier.height(24.dp))
    }

    Text("Add a text", style = LibraryEditorialType.sectionTitle)
    Spacer(Modifier.height(12.dp))
    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BentoAction("Paste text", "From clipboard", Icons.Outlined.ContentPaste,
            Modifier.weight(1f).fillMaxHeight().testTag("bento-paste"), onPaste)
        BentoAction("Import file", "From your device", Icons.Outlined.UploadFile,
            Modifier.weight(1f).fillMaxHeight().testTag("bento-file"), onFile, LibraryPalette.ochre)
    }
    Spacer(Modifier.height(8.dp))
    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BentoAction("Import article", "Read a web article", Icons.Outlined.Link,
            Modifier.weight(1f).fillMaxHeight().testTag("bento-url"), onUrl, LibraryPalette.petrol)
        BentoAction("Generate text", "Choose a topic", Icons.Outlined.AutoAwesome,
            Modifier.weight(1f).fillMaxHeight().testTag("bento-generate"), onGenerate, LibraryPalette.olive)
    }
    Spacer(Modifier.height(12.dp))
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(LibraryPalette.tint).clickable(role = Role.Button, onClick = onPractice)
            .testTag("bento-practice").heightIn(min = 60.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.AutoMirrored.Outlined.MenuBook, null, Modifier.size(22.dp), tint = LibraryPalette.accent)
        Column(Modifier.weight(1f)) {
            Text("Practice my vocabulary", style = LibraryEditorialType.rowTitle, color = LibraryPalette.accentInk)
            Text("Generate a text using your words", style = LibraryEditorialType.meta)
        }
        Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, Modifier.size(18.dp), tint = LibraryPalette.accent)
    }

    LibrarySection("Reading", projection.readingNow, READING_NOW_COLLAPSED, readingExpanded,
        { onReadingExpandedChange(!readingExpanded) }, "reading-show-more", onOpen, onRename, onArchive, onDelete)
    LibrarySection("Want to read", projection.wantToRead, 2, queueExpanded,
        onQueueToggle, "queue-show-more", onOpen, onRename, onArchive, onDelete, showProgress = false)
    LibrarySection("Finished", projection.finished, projection.finished.size, true,
        {}, "", onOpen, onRename, onArchive, onDelete)
    LibrarySection("Archive", projection.archived, 0, archiveExpanded,
        { onArchiveExpandedChange(!archiveExpanded) }, "library-archive-toggle", onOpen, onRename, onArchive, onDelete)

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
            .background(LibraryPalette.tint)
            .padding(12.dp)
            .testTag("library-draft-notice"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (recoveryError != null) {
            Text(
                "A saved draft could not be restored.",
                style = LibraryEditorialType.rowTitle,
                color = LibraryPalette.ink,
            )
            Text(recoveryError, style = LibraryEditorialType.meta, color = LibraryPalette.secondary)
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
                style = LibraryEditorialType.rowTitle,
                color = LibraryPalette.ink,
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

private object LibraryPalette {
    val background = Color(0xFFF6F1E7)
    val paper = Color(0xFFFFFDFA)
    val accent = Color(0xFFA34B28)
    val accentInk = Color(0xFF883D21)
    val tint = Color(0xFFF2D8C1)
    val ochre = Color(0xFF886019)
    val petrol = Color(0xFF56737B)
    val olive = Color(0xFF596947)
    val ink = Color(0xFF342C26)
    val secondary = Color(0xFF6D6056)
    val divider = Color(0xFFE6DDD2)
    val track = Color(0xFFDCD1C3)
}

private object LibraryEditorialType {
    val screenTitle = LibraryType.screenTitle.copy(
        fontFamily = ReaderFonts.book, fontSize = 32.sp, lineHeight = 38.sp, color = LibraryPalette.ink,
    )
    val sectionTitle = screenTitle.copy(fontSize = 23.sp, lineHeight = 29.sp)
    val bookTitle = sectionTitle.copy(fontSize = 21.sp, lineHeight = 26.sp)
    val rowTitle = LibraryType.rowTitle.copy(
        fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold, color = LibraryPalette.ink,
    )
    val ui = LibraryType.ui.copy(color = LibraryPalette.ink)
    val meta = LibraryType.meta.copy(fontSize = 12.sp, lineHeight = 16.sp, color = LibraryPalette.secondary)
    val label = LibraryType.label.copy(color = LibraryPalette.secondary)
}

@Composable
private fun LibraryTab(label: String, icon: ImageVector, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val color = if (active) LibraryPalette.accentInk else LibraryPalette.secondary
    Column(
        modifier.semantics { selected = active }.clickable(role = Role.Tab, onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box(
            Modifier.clip(RoundedCornerShape(12.dp))
                .background(if (active) LibraryPalette.tint else Color.Transparent)
                .padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            Icon(icon, null, Modifier.size(20.dp), tint = color)
        }
        Text(label, style = LibraryEditorialType.label, color = color)
    }
}

@Composable
private fun LibrarySection(
    title: String, items: List<LibraryItem>, collapsedCount: Int, expanded: Boolean, onToggle: () -> Unit,
    toggleTag: String, onOpen: (String) -> Unit, onRename: (String, String) -> Unit,
    onArchive: (String, Boolean) -> Unit, onDelete: (String, String) -> Unit,
    showProgress: Boolean = true,
) {
    if (items.isEmpty()) return
    Spacer(Modifier.height(24.dp))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(title, Modifier.weight(1f, fill = false), style = LibraryEditorialType.sectionTitle)
            Text(
                items.size.toString(),
                Modifier.clip(RoundedCornerShape(8.dp)).background(LibraryPalette.divider)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                style = LibraryEditorialType.meta,
            )
        }
        if (items.size > collapsedCount) {
            TextButton(onClick = onToggle, modifier = Modifier.heightIn(min = 48.dp).testTag(toggleTag)) {
                Text(if (expanded) "Show less" else "See all", color = LibraryPalette.accent,
                    style = LibraryEditorialType.ui)
                if (!expanded) {
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, Modifier.size(16.dp),
                        tint = LibraryPalette.accent)
                }
            }
        }
    }
    val visible = if (expanded) items else items.take(collapsedCount)
    if (visible.isEmpty()) return
    Spacer(Modifier.height(8.dp))
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(LibraryPalette.paper)) {
        visible.forEachIndexed { index, item ->
            if (index > 0) HorizontalDivider(Modifier.padding(start = 46.dp, end = 12.dp), color = LibraryPalette.divider)
            ReadingRow(
                item,
                onClick = { onOpen(item.document.id) },
                onRename = { onRename(item.document.id, item.document.title) },
                onArchive = { onArchive(item.document.id, item.document.archivedAt == null) },
                onDelete = { onDelete(item.document.id, item.document.title) },
                showProgress = showProgress,
            )
        }
    }
}

@Composable
private fun ContinueCard(
    item: LibraryItem,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(LibraryPalette.paper)
            .clickable(role = Role.Button, onClick = onClick).testTag("continue-card")
            .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val percent = item.progressPercent()
        Box(Modifier.size(54.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(
                progress = { item.progressFraction() }, modifier = Modifier.fillMaxSize(),
                color = LibraryPalette.accent, trackColor = LibraryPalette.track, strokeWidth = 4.dp,
            )
            Text(percent?.let { "$it%" } ?: "—", style = LibraryEditorialType.meta, color = LibraryPalette.ink)
        }
        Column(Modifier.weight(1f)) {
            Text("Continue reading", style = LibraryEditorialType.label)
            Text(item.document.title, style = LibraryEditorialType.bookTitle)
            Row(
                Modifier.align(Alignment.End).heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier.clip(RoundedCornerShape(12.dp)).background(LibraryPalette.accent)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Continue", style = LibraryEditorialType.ui, color = LibraryPalette.paper)
                    Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, Modifier.size(16.dp), tint = LibraryPalette.paper)
                }
                DocumentOverflowAction(item.document.title, onRename, onArchive, onDelete,
                    item.document.archivedAt != null, "library-overflow-continue")
            }
        }
    }
}

@Composable
private fun BentoAction(
    title: String,
    subtitle: String,
    icon: ImageVector,
    modifier: Modifier,
    onClick: () -> Unit,
    tint: Color = LibraryPalette.secondary,
) {
    val surface = modifier.clip(RoundedCornerShape(14.dp)).background(LibraryPalette.paper)
        .clickable(role = Role.Button, onClick = onClick).heightIn(min = 64.dp)
        .padding(horizontal = 10.dp, vertical = 8.dp)
    val symbol: @Composable () -> Unit = { Icon(icon, null, Modifier.size(20.dp), tint = tint) }
    val labels: @Composable () -> Unit = {
        Text(title, style = LibraryEditorialType.rowTitle)
        Text(subtitle, style = LibraryEditorialType.meta)
    }
    if (LocalDensity.current.fontScale >= 1.3f) {
        Column(surface, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            symbol()
            Column { labels() }
        }
    } else {
        Row(surface, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            symbol()
            Column(Modifier.weight(1f)) { labels() }
        }
    }
}

private enum class LibrarySource(val label: String, val icon: ImageVector, val tint: Color) {
    TEXT("Text", Icons.Outlined.Description, LibraryPalette.secondary),
    ARTICLE("Web article", Icons.Outlined.Language, LibraryPalette.petrol),
    AI("AI text", Icons.Outlined.AutoAwesome, LibraryPalette.olive),
    FILE("Text file", Icons.Outlined.UploadFile, LibraryPalette.ochre),
}

@Composable
private fun ReadingRow(
    item: LibraryItem,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit,
    showProgress: Boolean = true,
) {
    val document = item.document
    val source = when {
        document.sourceKind == DocumentSourceKind.TXT -> LibrarySource.FILE
        document.sourceName?.startsWith("Web · ") == true -> LibrarySource.ARTICLE
        document.sourceName == "AI adaptation" || document.sourceName == "AI generated text" -> LibrarySource.AI
        else -> LibrarySource.TEXT
    }
    val percent = item.progressPercent().takeIf { showProgress }
    val words = java.text.NumberFormat.getIntegerInstance().format(document.wordCount)
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 64.dp)
            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp)
            .semantics { contentDescription = document.title },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(source.icon, null, Modifier.size(20.dp), tint = source.tint)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(document.title, style = LibraryEditorialType.rowTitle)
            Text("${source.label} · $words words", style = LibraryEditorialType.meta)
            if (percent != null) {
                val animated by animateFloatAsState(item.progressFraction(), tween(EXPAND_ANIM_MS),
                    label = "library-row-progress")
                Spacer(Modifier.height(5.dp))
                LinearProgressIndicator(
                    progress = { animated }, modifier = Modifier.fillMaxWidth().height(4.dp),
                    color = LibraryPalette.accent, trackColor = LibraryPalette.track,
                    gapSize = 0.dp, drawStopIndicator = {},
                )
            }
        }
        if (percent != null) {
            Spacer(Modifier.width(8.dp))
            Text("$percent%", Modifier.width(42.dp), style = LibraryEditorialType.meta,
                color = LibraryPalette.ink, textAlign = androidx.compose.ui.text.style.TextAlign.End)
        }
        DocumentOverflowAction(document.title, onRename, onArchive, onDelete, document.archivedAt != null,
            "library-overflow-${document.id}")
    }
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
                tint = LibraryPalette.ink,
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text("Rename", style = LibraryEditorialType.ui, color = LibraryPalette.ink) },
                onClick = {
                    expanded = false
                    onRename()
                },
                modifier = Modifier.heightIn(min = 48.dp).testTag("library-rename-item"),
            )
            DropdownMenuItem(
                text = { Text(if (archived) "Restore" else "Archive", style = LibraryEditorialType.ui, color = LibraryPalette.ink) },
                onClick = {
                    expanded = false
                    onArchive()
                },
                modifier = Modifier.heightIn(min = 48.dp)
                    .testTag(if (archived) "library-restore-item" else "library-archive-item"),
            )
            DropdownMenuItem(
                text = { Text("Delete", style = LibraryEditorialType.ui, color = LibraryPalette.ink) },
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
                style = LibraryEditorialType.rowTitle,
                color = LibraryPalette.ink,
            )
            Spacer(Modifier.height(4.dp))
            Text(error, style = LibraryEditorialType.meta)
            TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Try again", style = LibraryEditorialType.ui, color = LibraryPalette.accent)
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
                color = LibraryPalette.accent,
            )
            Spacer(Modifier.width(10.dp))
            Text("Loading your library…", style = LibraryEditorialType.ui)
        }
        // Confirmed empty: the read succeeded and returned nothing.
        projection.isEmpty -> Text(
            "Your library is empty. Paste a Spanish text or choose a TXT file; " +
                "everything stays on this device.",
            style = LibraryEditorialType.ui,
            color = LibraryPalette.ink,
            modifier = Modifier.padding(top = 24.dp).testTag("library-empty"),
        )
    }
}
