package net.awkay.spanishreader.integration

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

@Composable
fun ReaderHuiderApp(viewModel: AppViewModel) {
    val application = LocalContext.current.applicationContext
    val injectedRegistry = (application as? IntegrationApplication)?.filePickerRegistryForTest
    val speech = (application as? IntegrationApplication)?.container?.pronunciation
    CompositionLocalProvider(LocalPronunciation provides speech) {
        PickerResultRegistryHost(injectedRegistry) {
            ReaderHuiderContent(viewModel)
        }
    }
}

/**
 * Hosts the one picker registration in an explicit registry.
 *
 * Production passes null and the real Activity registry from the composition local is
 * used. Instrumentation installs a registry that records the launch instead of opening
 * SAF, so the real registered callback can be driven through the framework's own
 * `dispatchResult` path rather than by calling the ViewModel directly.
 */
@Composable
private fun PickerResultRegistryHost(
    registry: ActivityResultRegistry?,
    content: @Composable () -> Unit,
) {
    if (registry == null) {
        content()
        return
    }
    CompositionLocalProvider(
        LocalActivityResultRegistryOwner provides remember(registry) {
            object : ActivityResultRegistryOwner {
                override val activityResultRegistry: ActivityResultRegistry = registry
            }
        },
        content = content,
    )
}

@Composable
private fun ReaderHuiderContent(viewModel: AppViewModel) {
    // The single registered OpenDocument launcher. The launch slot it fills belongs to
    // the retained ViewModel, so an Activity recreation with the picker outstanding
    // cannot lose ownership of the result: the re-registered launcher delivers the
    // restored callback to the same ViewModel slot.
    val fileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        // Every actual callback, including a null cancellation, is consumed by the
        // ViewModel exactly once before it decides whether to adopt or reject the result.
        viewModel.finishPickerResult(uri)
    }
    TerraBentoTheme {
        Surface(modifier = Modifier.fillMaxSize().background(ReaderColors.paper)) {
            Box(Modifier.fillMaxSize()) {
                when (val screen = viewModel.screen) {
                    Screen.Library -> if (viewModel.startupResolving) {
                        Box(Modifier.fillMaxSize().testTag("startup-route-loading"),
                            contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(24.dp), color = ReaderColors.burntOrange)
                        }
                    } else LibraryScreen(
                        viewModel = viewModel,
                        onOpen = viewModel::openDocument,
                        onPaste = viewModel::showPasteEditor,
                        onFile = {
                            // The picker is gated on the saved draft being readable and on
                            // no other owner of the import slot. The decision is made
                            // before the startup resume can open a Reader behind it, and
                            // the launcher only starts when the slot was actually admitted.
                            if (viewModel.beginPickerLaunch()) {
                                viewModel.consumeStartupResumeForExplicitAction()
                                try {
                                    fileLauncher.launch(arrayOf("text/plain", "text/markdown", "application/epub+zip",
                                        "application/x-fictionbook+xml", "application/xml", "text/xml", "application/octet-stream"))
                                } catch (error: Exception) {
                                    // A launcher that cannot start must not keep the slot:
                                    // otherwise every later Share would be refused forever.
                                    viewModel.cancelPickerLaunch()
                                }
                            }
                        },
                        onHistory = viewModel::showHistory,
                        onSettings = viewModel::showSettings,
                        onVocabulary = viewModel::showVocabulary,
                        onRename = viewModel::openRename,
                    )
                    Screen.TextStudio, Screen.Import -> if (screen == Screen.TextStudio && viewModel.studioMode != StudioMode.ADAPT) {
                        TextStudioScreen(viewModel)
                    } else ImportScreen(
                        draft = viewModel.importDraft,
                        preview = viewModel.importPreview,
                        preparing = viewModel.importPreparing,
                        saving = viewModel.importSaving,
                        persisting = viewModel.importDraftPersisting,
                        recovering = viewModel.importDraftRecovering,
                        recoveryError = viewModel.importDraftRecoveryError,
                        cleanupPending = viewModel.importDraftCleanupPending,
                        sourceNote = viewModel.importDraft?.let { importSourceNote(it) },
                        onBack = if (screen == Screen.TextStudio) viewModel::leaveTextStudio else viewModel::leaveImportEditor,
                        onRetryRecovery = viewModel::retryImportDraftRecovery,
                        onDiscardRecovery = viewModel::discardUnreadableImportDraft,
                        onRetryCleanup = viewModel::retryDraftCleanup,
                        onTitleChange = viewModel::setImportTitle,
                        onTextChange = viewModel::setImportText,
                        onUseSample = { viewModel.setImportText(sampleImportText()) },
                        onClear = viewModel::clearImportText,
                        onStartReading = viewModel::startReadingImport,
                        onSaveForLater = viewModel::saveImportForLater,
                        aiResult = viewModel.studioResultEditing,
                        hasOriginal = viewModel.studioHasOriginal,
                        studio = viewModel,
                        adapting = screen == Screen.TextStudio,
                        onImportSharedLink = viewModel.importDraft
                            ?.takeIf { it.sourceName == SHARED_SOURCE_NAME }
                            ?.text?.let(::optionalArticleLink)
                            ?.let { link -> { viewModel.openUrlImport(link) } },
                    )
                    Screen.History -> HistoryScreen(
                        items = viewModel.history,
                        onBack = viewModel::showLibrary,
                    )
                    Screen.Vocabulary -> VocabularyScreen(
                        state = viewModel.vocabulary?.let {
                            VocabularyProjection.list(it, viewModel.vocabularyQuery)
                        },
                        reading = viewModel.vocabularyReading,
                        error = viewModel.vocabularyError,
                        filter = viewModel.vocabularyQuery.filter,
                        search = viewModel.vocabularyQuery.search,
                        sort = viewModel.vocabularyQuery.sort,
                        listState = viewModel.vocabularyListState,
                        onFilter = viewModel::setVocabularyFilter,
                        onSearch = viewModel::setVocabularySearch,
                        onSort = viewModel::setVocabularySort,
                        onPractice = { viewModel.openTextStudio(StudioMode.PRACTICE) },
                        onOpen = viewModel::openVocabularyDetail,
                        onLibrary = viewModel::showLibraryFromVocabulary,
                        onHistory = viewModel::showHistory,
                        onSettings = viewModel::showSettings,
                    )
                    is Screen.VocabularyDetail -> VocabularyDetailScreen(
                        detail = viewModel.vocabularyDetail,
                        reading = viewModel.vocabularyDetailReading,
                        error = viewModel.vocabularyDetailError,
                        statusBusy = viewModel.vocabularyStatusActionsBlocked,
                        onPinned = { viewModel.setVocabularyStatus(pinned = it) },
                        onKnown = { viewModel.setVocabularyStatus(known = it) },
                        onOpenContext = viewModel::openVocabularyContext,
                        onBack = viewModel::backToVocabulary,
                    )
                    Screen.Settings -> SettingsScreen(
                        keyConfigured = viewModel.keyConfigured,
                        busy = viewModel.changingKey,
                        onBack = viewModel::leaveSettings,
                        onSave = viewModel::saveKey,
                        onDelete = viewModel::deleteKey,
                        testing = viewModel.testingConnection,
                        connectionStatus = viewModel.connectionStatus,
                        onTest = viewModel::testConnection,
                    )
                    is Screen.Reader -> {
                        val controller = viewModel.reader
                        if (controller == null) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("Document is not loaded")
                            }
                        } else {
                            ReaderScreen(
                                controller = controller,
                                onBack = viewModel::leaveReader,
                                externalOverlayVisible = viewModel.urlInput != null,
                                onSettings = viewModel::showSettings,
                                readingPreferences = viewModel.readingPreferences,
                                onReadingModeSelected = viewModel::setReadingMode,
                                onMarkingIntensitySelected = viewModel::setMarkingIntensity,
                            )
                        }
                    }
                }
                viewModel.urlInput?.let { url ->
                    AlertDialog(
                        onDismissRequest = viewModel::closeUrlImport,
                        title = { Text("Import URL") },
                        text = {
                            Column {
                                OutlinedTextField(
                                    value = url,
                                    onValueChange = viewModel::editUrlInput,
                                    enabled = !viewModel.urlLoading,
                                    label = { Text("HTTPS article URL") },
                                    modifier = Modifier.testTag("url-input"),
                                )
                                viewModel.urlError?.let { Text(it) }
                            }
                        },
                        confirmButton = {
                            TextButton(
                                enabled = url.isNotBlank() && !viewModel.urlLoading && viewModel.importDraftEntryAllowed(),
                                onClick = viewModel::fetchUrlArticle,
                            ) {
                                Text(when {
                                    viewModel.urlLoading -> "Fetching…"
                                    viewModel.draftHasTextForUrl -> "Fetch and replace draft"
                                    else -> "Fetch article"
                                })
                            }
                        },
                        dismissButton = { TextButton(onClick = viewModel::closeUrlImport) { Text("Cancel") } },
                    )
                }
                if (viewModel.confirmDiscardStudioResult) {
                    AlertDialog(
                        onDismissRequest = viewModel::dismissStudioDiscard,
                        title = { Text("Discard the AI result?") },
                        text = { Text("Edits to this result are kept only until you discard or save it.") },
                        confirmButton = {
                            TextButton(onClick = viewModel::discardStudioResult) { Text("Discard result") }
                        },
                        dismissButton = {
                            TextButton(onClick = viewModel::dismissStudioDiscard) { Text("Keep editing") }
                        },
                    )
                }
                if (viewModel.busy) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = ReaderColors.burntOrange)
                    }
                }
                viewModel.message?.let { message ->
                    AlertDialog(
                        onDismissRequest = viewModel::clearMessage,
                        title = { Text("Reader Huider") },
                        text = { Text(message) },
                        confirmButton = {
                            TextButton(onClick = viewModel::clearMessage) { Text("OK") }
                        },
                    )
                }

                // Rename is one dialog bound to a document ID, so a list refresh cannot
                // retarget it. The write itself happens in the ViewModel.
                viewModel.renameTarget?.let { target ->
                    RenameDialog(
                        draft = viewModel.renameDraft,
                        saving = viewModel.renameSaving,
                        onDraftChange = viewModel::updateRenameDraft,
                        onSave = viewModel::saveRename,
                        onDismiss = viewModel::dismissRename,
                    )
                }
                viewModel.deleteTarget?.let { target ->
                    AlertDialog(
                        onDismissRequest = viewModel::dismissLibraryDelete,
                        title = { Text("Delete “${target.title}”?") },
                        text = { Text("The full text will be permanently deleted. Learning history and saved excerpts will remain.") },
                        confirmButton = {
                            TextButton(
                                onClick = viewModel::confirmLibraryDelete,
                                enabled = !viewModel.libraryMutationSaving,
                                modifier = Modifier.testTag("library-delete-confirm"),
                            ) { Text("Delete permanently") }
                        },
                        dismissButton = {
                            TextButton(
                                onClick = viewModel::dismissLibraryDelete,
                                enabled = !viewModel.libraryMutationSaving,
                                modifier = Modifier.testTag("library-delete-cancel"),
                            ) { Text("Cancel") }
                        },
                    )
                }
                // A picked file never silently discards a draft the user already wrote.
                // Only a pick that survived the restore is a replacement decision. A pick
                // queued during the restore must not show this dialog.
                viewModel.pendingFileImport
                    ?.takeIf { viewModel.importDraftEntryAllowed() }
                    ?.let { _ ->
                    AlertDialog(
                        onDismissRequest = viewModel::cancelReplaceWithPendingFile,
                        title = { Text("Replace the current text?") },
                        text = {
                            Text(
                                "You already have unsaved text in this editor. Loading the selected file " +
                                    "replaces it, and the current draft will be lost.",
                            )
                        },
                        confirmButton = {
                            TextButton(
                                onClick = viewModel::confirmReplaceWithPendingFile,
                                modifier = Modifier.testTag("import-replace-confirm"),
                            ) { Text("Replace") }
                        },
                        dismissButton = {
                            TextButton(
                                onClick = viewModel::cancelReplaceWithPendingFile,
                                modifier = Modifier.testTag("import-replace-cancel"),
                            ) { Text("Cancel") }
                        },
                    )
                }

                if (viewModel.screen == Screen.Import) {
                    viewModel.pendingImportDuplicate?.let { pending ->
                        ImportDuplicateDialog(
                            pending = pending,
                            onConfirm = { reset -> viewModel.confirmImportDuplicate(pending, reset) },
                            onCancel = { viewModel.cancelImportDuplicate(pending) },
                        )
                    }
                }

                // A Share over an existing nonempty/title draft goes through the same
                // explicit replace decision; Cancel leaves the original draft untouched.
                viewModel.pendingShareReplace
                    ?.takeIf { viewModel.importDraftEntryAllowed() && viewModel.pendingFileImport == null }
                    ?.let { pending ->
                    AlertDialog(
                        onDismissRequest = viewModel::cancelShareReplace,
                        title = { Text("Replace the current text?") },
                        text = {
                            Text(
                                "Shared text is waiting, but this editor already has unsaved " +
                                    "text. Opening the shared text replaces the current draft.",
                            )
                        },
                        confirmButton = {
                            TextButton(
                                onClick = viewModel::confirmShareReplace,
                                modifier = Modifier.testTag("share-replace-confirm"),
                            ) { Text("Replace") }
                        },
                        dismissButton = {
                            TextButton(
                                onClick = viewModel::cancelShareReplace,
                                modifier = Modifier.testTag("share-replace-cancel"),
                            ) { Text("Cancel") }
                        },
                    )
                }

                // One visible pending Share. It is deliberately a non-blocking notice, not
                // a modal dialog: while a saved draft is unreadable the user must still be
                // able to reach the existing Retry/Discard notice, and an ordinary Back on
                // a Reader must not silently drop the request. Only explicit Cancel drops
                // it.
                viewModel.pendingShare
                    ?.takeIf {
                        viewModel.sharePromptVisible &&
                            viewModel.message == null &&
                            viewModel.pendingShareReplace == null &&
                            viewModel.pendingFileImport == null
                    }
                    ?.let { pending ->
                    val blockedByReader = viewModel.shareBlockedByReader
                    val canOpen = viewModel.sharePromptCanOpen
                    val blockedReason = viewModel.sharePromptBlockedReason
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 88.dp)
                            .fillMaxWidth()
                            .testTag("share-notice"),
                        color = ReaderColors.floating,
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                        shadowElevation = 3.dp,
                        border = androidx.compose.foundation.BorderStroke(1.dp, ReaderColors.outline),
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text("Shared text received", style = LibraryType.rowTitle)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                blockedReason ?: "\"${pending.title}\" is waiting. Open it in " +
                                    "the editor to read or save it; nothing is saved automatically.",
                                style = LibraryType.meta,
                                color = ReaderColors.inkMuted,
                                modifier = Modifier.testTag("share-notice-reason"),
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TextButton(
                                    onClick = viewModel::openPendingShare,
                                    enabled = canOpen,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("share-open"),
                                ) { Text(if (blockedByReader) "OK" else "Open") }
                                TextButton(
                                    onClick = viewModel::cancelPendingShare,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("share-cancel"),
                                ) { Text("Cancel") }
                            }
                        }
                    }
                }
            }
        }
    }
    // ReaderScreen owns its back handling so it can save the current anchor first.
    // The Vocabulary card must also use its own exit path: a system Back has to
    // invalidate the active detail request exactly like the in-card arrow does.
    // The Vocabulary ROOT returns to Library: without this, system Back on that
    // screen was silently ignored (regression noted in the #116 acceptance).
    when (val current = viewModel.screen) {
        is Screen.VocabularyDetail -> BackHandler { viewModel.backToVocabulary() }
        Screen.Vocabulary -> BackHandler { viewModel.showLibraryFromVocabulary() }
        Screen.Library, is Screen.Reader -> Unit
        // The editor owns its exit: system Back must cancel an in-flight read or
        // preview and keep the draft, not route around it into Library. The handler is
        // deliberately always enabled while the editor is open: during an admitted save
        // `leaveImportEditor` refuses, and Back must then be consumed rather than fall
        // through to the Activity default, which would finish the screen mid-commit.
        Screen.TextStudio -> BackHandler { viewModel.leaveTextStudio() }
        Screen.Import -> BackHandler { viewModel.leaveImportEditor() }
        Screen.History -> BackHandler { viewModel.showLibrary() }
        // Settings may belong to a context Reader: its own exit drains progress and
        // returns to the originating card instead of dropping the return route.
        Screen.Settings -> BackHandler { viewModel.leaveSettings() }
    }
}

/**
 * Rename dialog for one document.
 *
 * Validation mirrors the repository so Save cannot submit a title the writer would
 * reject. The dialog stays open on an invalid value and keeps the draft, and it cannot
 * be dismissed while an admitted save is in flight.
 */
@Composable
private fun ImportDuplicateDialog(
    pending: AppViewModel.PendingImportDuplicate,
    onConfirm: (resetPosition: Boolean) -> Unit,
    onCancel: () -> Unit,
) {
    val duplicate = pending.duplicate
    val sourceStatus = when {
        duplicate.deletedAt != null -> "Deleted"
        duplicate.archivedAt != null -> "Archived"
        else -> "Active"
    }
    val needsRestore = duplicate.archivedAt != null || duplicate.deletedAt != null
    val finished = duplicate.progressPermille == LibraryProjection.FINISHED_PERMILLE
    val status = when {
        finished -> "Finished"
        duplicate.progressPermille != null || duplicate.lastOpenedAt != null -> "Reading"
        else -> "Unread"
    }
    val keep = when {
        pending.openAfterCommit && finished -> "Open existing"
        pending.openAfterCommit -> "Continue"
        else -> "Keep saved position"
    }
    val reset = if (pending.openAfterCommit) "Start from beginning" else "Reset position"
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(duplicate.title) },
        text = { Text("$sourceStatus · $status") },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                TextButton(onClick = { onConfirm(false) }, modifier = Modifier.testTag("import-duplicate-keep")) {
                    Text(if (needsRestore) "Restore and ${keep.replaceFirstChar { it.lowercase() }}" else keep)
                }
                TextButton(onClick = { onConfirm(true) }, modifier = Modifier.testTag("import-duplicate-reset")) {
                    Text(if (needsRestore) "Restore and ${reset.replaceFirstChar { it.lowercase() }}" else reset)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel, modifier = Modifier.testTag("import-duplicate-cancel")) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun RenameDialog(
    draft: String,
    saving: Boolean,
    onDraftChange: (String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    val problem = renameTitleProblem(draft)
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("Rename document") },
        text = {
            Column {
                OutlinedTextField(
                    value = draft,
                    onValueChange = onDraftChange,
                    label = { Text("Title") },
                    singleLine = true,
                    enabled = !saving,
                    isError = problem != null,
                    modifier = Modifier.fillMaxWidth().testTag("rename-field"),
                )
                if (problem != null) {
                    Text(
                        problem,
                        modifier = Modifier.padding(top = 8.dp).testTag("rename-error"),
                        style = MaterialTheme.typography.labelMedium,
                        color = ReaderColors.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onSave,
                enabled = !saving && problem == null,
                modifier = Modifier.heightIn(min = 48.dp).testTag("rename-save"),
            ) { Text(if (saving) "Saving…" else "Save") }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !saving,
                modifier = Modifier.heightIn(min = 48.dp).testTag("rename-cancel"),
            ) { Text("Cancel") }
        },
    )
}
