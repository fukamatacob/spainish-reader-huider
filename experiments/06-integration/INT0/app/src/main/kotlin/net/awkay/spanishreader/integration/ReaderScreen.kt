package net.awkay.spanishreader.integration

import androidx.compose.material3.AlertDialog
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.sp
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import net.awkay.spanishreader.integration.core.reader.SentenceSegmenter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalWindowInfo
import net.awkay.spanishreader.integration.core.reader.ReaderToken
import net.awkay.spanishreader.integration.core.userdb.SavedWordStatus
import net.awkay.spanishreader.integration.core.userdb.HighlightOccurrence
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@OptIn(kotlinx.coroutines.FlowPreview::class)
@Composable
fun ReaderScreen(
    controller: ReaderController,
    onBack: () -> Unit,
    onSettings: () -> Unit,
    /**
     * The current global display preference. It is owned by [AppViewModel] and passed in
     * as state: the Reader keeps no competing copy, so switching documents or
     * recomposing cannot desynchronise it.
     */
    readingPreferences: ReadingPreferences = ReadingPreferences(),
    onReadingModeSelected: (ReadingMode) -> Unit = {},
    onMarkingIntensitySelected: (MarkingIntensity) -> Unit = {},
    externalOverlayVisible: Boolean = false,
) {
    val document = controller.readerDocument
    // Animations in this composition already scale with the system setting. An
    // explicit "remove animations" (scale 0) additionally skips the transitions so
    // nothing is delayed.
    val motionScope = rememberCoroutineScope()
    val motionScale = motionScope.coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
    val reducedMotion = motionScale == 0f
    if (document == null) {
        BackHandler(onBack = onBack)
        Box(
            Modifier.fillMaxSize().testTag("reader-loading"),
            contentAlignment = Alignment.Center,
        ) {
            if (controller.error != null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(controller.error!!)
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = onBack) { Text("Back to Library") }
                }
            } else {
                CircularProgressIndicator()
            }
        }
        return
    }
    val listState = rememberLazyListState()
    val layouts = remember { mutableStateMapOf<Int, TextLayoutResult>() }
    val origins = remember { mutableStateMapOf<Int, Offset>() }
    var layoutVersion by remember { mutableIntStateOf(0) }
    var settings by remember { mutableStateOf(ReaderSettings()) }
    var settingsExpanded by remember { mutableStateOf(false) }
    var contentsOpen by remember { mutableStateOf(false) }
    var readerViewport by remember { mutableStateOf(Rect.Zero) }
    var windowBounds by remember { mutableStateOf(Rect.Zero) }
    var hasReadingActivity by remember { mutableStateOf(false) }
    var windowOrigin by remember { mutableStateOf(Offset.Zero) }
    val selection = controller.selection
    val density = LocalDensity.current
    val view = LocalView.current
    // The popover admission runs in screen coordinates: the Reader window origin plus
    // the visible window region, both normalised once here.
    val windowScreenOrigin = windowOrigin
    val windowOnScreen = remember(windowBounds, windowScreenOrigin) {
        toScreen(windowBounds, windowScreenOrigin)
    }
    val readerViewportScreen = remember(readerViewport, windowOrigin) {
        readerViewport.translate(windowOrigin)
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    // The popup stays attached to the original tap when the selected highlight expands to an expression.
    val anchorRect = selection?.let { selectionAnchor(document, layouts, origins, it, readerViewport) }

    fun currentAnchor(): ReadingAnchor? {
        val visible = listState.layoutInfo.visibleItemsInfo
            .map { it.index - 1 }
            .filter { it in document.paragraphs.indices }
            .distinct()
            .map { document.paragraphs[it] }
            .filter { it.isReadingAnchor }
        if (visible.isEmpty()) {
            val first = document.readableParagraph(listState.firstVisibleItemIndex - 1) ?: return null
            return ReadingAnchor(first.index, first.blockId, 0)
        }
        val topOf = { index: Int -> origins[index]?.y?.minus(readerViewport.top) }
        val heightOf = { index: Int -> layouts[index]?.size?.height?.toFloat() }
        val target = paragraphTargetAtScroll(
            paragraphs = visible,
            topOf = topOf,
            heightOf = heightOf,
            scrollY = 0f,
        ) ?: return null
        val paragraph = document.paragraphs.firstOrNull { it.index == target.index } ?: return null
        val layout = layouts[target.index] ?: return null
        val top = topOf(target.index) ?: return null
        val line = when {
            target.within -> {
                val local = (-top).coerceIn(0f, (layout.size.height - 1f).coerceAtLeast(0f))
                layout.getLineForVerticalPosition(local)
            }
            target.atEnd -> (layout.lineCount - 1).coerceAtLeast(0)
            else -> 0
        }.coerceIn(0, (layout.lineCount - 1).coerceAtLeast(0))
        val offset = layout.getLineStart(line)
            .coerceIn(0, (layout.layoutInput.text.length - 1).coerceAtLeast(0))
        return ReadingAnchor(paragraph.index, paragraph.blockId, offset)
    }

    fun leave() {
        if (hasReadingActivity) {
            currentAnchor()?.let { controller.saveAnchor(it) }
        }
        onBack()
    }

    BackHandler {
        if (controller.selection != null) {
            controller.dismissSelection()
        } else {
            leave()
        }
    }

    // True while the list is being moved by the anchor restore rather than by the
    // reader. The frozen policy must ignore programmatic scrolling as reading activity
    // and must cancel in-flight visits when it happens.
    var restoring by remember { mutableStateOf(controller.pendingAnchor != null) }
    // Provenance of the scroll episode that is running right now. It is scoped to that
    // episode: a delta of user origin authorizes it, and the authorization dies with the
    // episode so a later programmatic move can never inherit it.
    val scrollProvenance = remember { ScrollEpisodeProvenance() }
    LaunchedEffect(controller.pendingAnchor) {
        if (controller.pendingAnchor != null) {
            restoring = true
            // An anchor restore is not reading activity and never inherits provenance.
            scrollProvenance.reset()
        }
    }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }
            .collect { scrolling ->
                if (scrolling) {
                    // An episode is reading activity only when the list really consumed a
                    // user-origin delta. The flag may arrive after this transition, so an
                    // unauthorized episode is deferred and announced later by
                    // onConsumedUserDelta.
                    if (restoring) {
                        controller.onEncounterScrollStarted(userDriven = false)
                    } else if (scrollProvenance.onScrollStarted()) {
                        hasReadingActivity = true
                        controller.onGenuineUserScroll()
                        controller.onEncounterScrollStarted(userDriven = true)
                    }
                } else {
                    // The gesture (and fling) ended. An episode that never earned user
                    // provenance is a programmatic move and must cancel, not qualify.
                    val wasProgrammatic = scrollProvenance.onScrollSettled()
                    if (wasProgrammatic) {
                        controller.onEncounterScrollStarted(userDriven = false)
                    }
                    // The Reader is stationary again, and only now may a continuous
                    // visibility dwell start.
                    controller.onEncounterScrollStopped()
                    controller.observeViewport(
                        layouts = layouts.toMap(),
                        origins = origins.toMap(),
                        viewport = readerViewport,
                        userScroll = false,
                    )
                    restoring = false
                }
            }
    }
    // A real geometry change (font size, serif switch) invalidates in-flight visits; a
    // paragraph being newly composed during scrolling must not, which is why this is
    // keyed on the settings and the text box width, not on every layout callback.
    val orientation = LocalConfiguration.current.orientation
    LaunchedEffect(settings, orientation) {
        controller.onReaderLayoutChanged()
    }
    // The reading-settings dropdown and the settings screen both cover the text.
    LaunchedEffect(settingsExpanded) {
        controller.onSettingsVisibilityChanged(settingsExpanded)
    }
    // The quick popover and the full card are covering surfaces for as long as they are
    // shown. This is a persistent predicate: while true the policy sees a modal overlay
    // on every observation, so no timer can restart underneath it.
    LaunchedEffect(externalOverlayVisible) {
        if (externalOverlayVisible && hasReadingActivity) currentAnchor()?.let(controller::saveAnchor)
    }
    val overlayVisible = selection != null || externalOverlayVisible
    LaunchedEffect(overlayVisible) {
        controller.onOverlayVisibilityChanged(overlayVisible)
    }
    // Qualification follows the actual viewport: every settled list position measures
    // the visible sentences in one batch, so a frame never runs a query per glyph.
    LaunchedEffect(
        listState.firstVisibleItemIndex,
        listState.firstVisibleItemScrollOffset,
        layoutVersion,
    ) {
        controller.observeViewport(
            layouts = layouts.toMap(),
            origins = origins.toMap(),
            viewport = readerViewport,
            userScroll = false,
        )
    }
    // Continuous visibility is a property of time, not of layout: a sentence can sit
    // inside the viewport with no scroll and no recomposition. This is the only source of
    // the 2000 ms threshold crossing. The loop wakes only while the Reader is actually
    // resumed and at least one confirmed sentence is on screen, and every wake is a
    // single batched measurement of the visible page — never a per-glyph query.
    LaunchedEffect(controller, controller.readerDocument) {
        while (true) {
            kotlinx.coroutines.delay(ENCOUNTER_TICK_MS)
            // A background moment must not kill the ticker: the Reader is expected to
            // resume with a fresh observer, and this loop has to still be running for it
            // to be sampled at all.
            if (!controller.encountersActive) continue
            controller.observeViewport(
                layouts = layouts.toMap(),
                origins = origins.toMap(),
                viewport = readerViewport,
                userScroll = false,
            )
        }
    }
    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .map {
                // Reserve the sequence at input time so a later debounced save cannot
                // outrank an explicit leave/pause save with a newer anchor.
                controller.reserveActivitySequence() to currentAnchor()
            }
            .debounce(600)
            .collect { (sequence, anchor) ->
                if (hasReadingActivity) anchor?.let { controller.saveAnchor(it, sequence) }
            }
    }
    LaunchedEffect(layoutVersion, controller.pendingAnchor, readerViewport.height) {
        val anchor = controller.pendingAnchor ?: return@LaunchedEffect
        if (readerViewport.height <= 0f) return@LaunchedEffect
        val target = document.readableParagraph(anchor.paragraphIndex)
        if (target == null) {
            controller.consumePendingAnchor()
            restoring = false
            return@LaunchedEffect
        }
        val targetItem = target.index + 1 // Item zero is the title.
        val layout = layouts[target.index]
        if (layout == null) {
            restoring = true
            listState.scrollToItem(targetItem)
            return@LaunchedEffect
        }
        val char = if (target.blockId == anchor.blockId) {
            anchor.offsetInBlockUtf16.coerceIn(0, layout.layoutInput.text.length - 1)
        } else 0
        val lineTop = layout.getLineTop(layout.getLineForOffset(char)).roundToInt().coerceAtLeast(0)
        restoring = true
        // Complete the move before consuming the anchor, so a layout update cannot
        // leave a cancelled move marked as restored.
        listState.scrollToItem(targetItem, lineTop)
        controller.consumePendingAnchor()
        restoring = false
    }
    if (contentsOpen) {
        AlertDialog(
            onDismissRequest = { contentsOpen = false },
            title = { Text("Contents") },
            text = {
                LazyColumn(Modifier.heightIn(max = 520.dp)) {
                    items(document.navigation) { entry ->
                        TextButton(onClick = {
                            contentsOpen = false
                            document.paragraphForBlock(entry.blockId)?.let(document::readableParagraph)?.let { target ->
                                scrollProvenance.reset()
                                motionScope.launch {
                                    listState.scrollToItem(target.index + 1)
                                    hasReadingActivity = true
                                    controller.saveAnchor(ReadingAnchor(target.index, target.blockId, 0))
                                }
                            }
                        }, modifier = Modifier.padding(start = (entry.depth.coerceIn(0, 5) * 12).dp)) {
                            Text(entry.title)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { contentsOpen = false }) { Text("Close") } },
        )
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> controller.onReaderResumed()
                Lifecycle.Event.ON_PAUSE -> {
                    controller.onReaderPaused()
                    if (hasReadingActivity) currentAnchor()?.let { controller.saveAnchor(it) }
                }
                Lifecycle.Event.ON_STOP -> controller.onReaderPaused()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            scrollProvenance.reset()
            controller.stopEncounters()
        }
    }
    // Window focus is a separate signal from lifecycle: a dialog or a system overlay
    // can take focus while the activity stays resumed.
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(windowFocused) { controller.onWindowFocusChanged(windowFocused) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ReaderColors.paper)
            .pointerInput(Unit) { detectTapGestures { controller.dismissSelection() } }
            .onGloballyPositioned { windowBounds = it.boundsInWindow() }
            .testTag("reader-root"),
    ) {
        Column(Modifier.fillMaxSize().navigationBarsPadding()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { leave() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = ReaderColors.ink)
                }
                Text(
                    document.title,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                )
                if (document.navigation.isNotEmpty()) {
                    TextButton(onClick = { controller.dismissSelection(); contentsOpen = true },
                        modifier = Modifier.testTag("reader-contents")) { Text("Contents") }
                }
                Box {
                    TextButton(
                        onClick = { settingsExpanded = true },
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                    ) { Text("Aa", color = ReaderColors.ink) }
                    DropdownMenu(
                        expanded = settingsExpanded,
                        onDismissRequest = { settingsExpanded = false },
                    ) {
                        Text("Reading settings", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 12.dp)) {
                            Text("Text size", modifier = Modifier.weight(1f))
                            TextButton(onClick = { settings = settings.copy(fontSizeSp = (settings.fontSizeSp - 1f).coerceAtLeast(16f)) }) { Text("A−") }
                            Text("${settings.fontSizeSp.roundToInt()}")
                            TextButton(onClick = { settings = settings.copy(fontSizeSp = (settings.fontSizeSp + 1f).coerceAtMost(28f)) }) { Text("A+") }
                        }
                        Row(modifier = Modifier.padding(horizontal = 8.dp)) {
                            TextButton(onClick = { settings = settings.copy(serif = true) }) { Text("Serif") }
                            TextButton(onClick = { settings = settings.copy(serif = false) }) { Text("Sans") }
                        }
                        HorizontalDivider(color = ReaderColors.outline)
                        // Reading mode: a display-only preference. Reading hides the
                        // persistent marking; the blue focus and history keep working.
                        Text(
                            "Marking",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(start = 12.dp, top = 8.dp),
                        )
                        Row(modifier = Modifier.padding(horizontal = 8.dp)) {
                            ReadingMode.entries.forEach { mode ->
                                SelectionButton(
                                    label = mode.label,
                                    selected = readingPreferences.mode == mode,
                                    onClick = { onReadingModeSelected(mode) },
                                )
                            }
                        }
                        // Intensity stays retained while Reading hides the result, so
                        // switching back to Learning restores the previous strength.
                        Row(modifier = Modifier.padding(horizontal = 8.dp)) {
                            MarkingIntensity.entries.forEach { intensity ->
                                SelectionButton(
                                    label = intensity.label,
                                    selected = readingPreferences.intensity == intensity,
                                    enabled = readingPreferences.mode == ReadingMode.LEARNING,
                                    onClick = { onMarkingIntensitySelected(intensity) },
                                )
                            }
                        }
                        HorizontalDivider(color = ReaderColors.outline)
                        TextButton(
                            onClick = {
                                settingsExpanded = false
                                if (hasReadingActivity) currentAnchor()?.let { controller.saveAnchor(it) }
                                onSettings()
                            },
                        ) {
                            Text("AI / DeepSeek settings")
                        }
                    }
                }
            }
            Box(
                Modifier
                    .weight(1f)
                    .onGloballyPositioned {
                        readerViewport = it.boundsInWindow()
                        val screen = IntArray(2)
                        val inWindow = IntArray(2)
                        view.getLocationOnScreen(screen)
                        view.getLocationInWindow(inWindow)
                        windowOrigin = Offset(
                            (screen[0] - inWindow[0]).toFloat(),
                            (screen[1] - inWindow[1]).toFloat(),
                        )
                    },
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("reader-list")
                        // Provenance of the movement: Compose reports the origin of the
                        // scroll on the nested-scroll path. Only a delta the list actually
                        // consumed from UserInput counts as a user gesture; a programmatic
                        // scroll never carries UserInput, so it cannot arm an encounter.
                        .nestedScroll(
                            remember {
                                object : NestedScrollConnection {
                                    override fun onPostScroll(
                                        consumed: Offset,
                                        available: Offset,
                                        source: NestedScrollSource,
                                    ): Offset {
                                        // Only a NON-ZERO CONSUMED delta of user origin
                                        // proves a user movement: `available` is the part
                                        // still up for grabs, not movement that happened.
                                        if (source == NestedScrollSource.UserInput) {
                                            val firstProof = scrollProvenance
                                                .onConsumedUserDelta(consumed.y)
                                            if (firstProof && !restoring) {
                                                hasReadingActivity = true
                                                controller.onGenuineUserScroll()
                                                controller.onEncounterScrollStarted(
                                                    userDriven = true,
                                                )
                                            }
                                        }
                                        return Offset.Zero
                                    }
                                }
                            },
                        ),
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
                ) {
                    item(key = "title") {
                        Text(
                            document.title,
                            style = readerTitleStyle(),
                            modifier = Modifier.padding(bottom = 20.dp).testTag("reader-title"),
                        )
                    }
                    items(document.paragraphs, key = { it.index }) { paragraph ->
                        RichReaderBlock(paragraph.rich) {
                            ReaderParagraphText(
                                paragraph = paragraph,
                                document = document,
                                controller = controller,
                                style = richBlockStyle(paragraph.rich, readerTextStyle(settings)),
                                readingPreferences = readingPreferences,
                                highlights = controller.highlights.filter { it.blockId == paragraph.blockId },
                                contextualSourceSpan = controller.contextualSourceSpan
                                    ?.takeIf { selection?.paragraphIndex == paragraph.index },
                                onLayout = { index, result -> layouts[index] = result; layoutVersion += 1 },
                                onPosition = { index, origin -> origins[index] = origin },
                                onForget = { index ->
                                    layouts.remove(index)
                                    origins.remove(index)
                                },
                            )
                        }
                        Spacer(Modifier.height(18.dp))
                    }
                    item(key = "footer") { Spacer(Modifier.height(96.dp)) }
                }
            }
            val visibleInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull()
            val itemFraction = visibleInfo?.let {
                (-it.offset).toFloat() / it.size.coerceAtLeast(1)
            }?.coerceIn(0f, 1f) ?: 0f
            val totalItems = listState.layoutInfo.totalItemsCount
            val progress = if (totalItems <= 1) {
                0f
            } else {
                ((listState.firstVisibleItemIndex + itemFraction) / (totalItems - 1))
                    .coerceIn(0f, 1f)
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(4.dp),
                color = ReaderColors.burntOrange,
                trackColor = ReaderColors.progressTrack,
            )
        }

        if (selection != null && !controller.cardVisible && anchorRect != null) {
            Popup(
                popupPositionProvider = WordPopupPositionProvider(
                    anchor = anchorRect,
                    gapPx = with(density) { 5.dp.toPx() },
                    safeTopPx = with(density) { 8.dp.toPx() },
                    safeBottomPx = with(density) { 8.dp.toPx() },
                ),
                properties = PopupProperties(focusable = false, dismissOnClickOutside = false),
                onDismissRequest = { controller.dismissSelection() },
            ) {
                PopoverMotion(reducedMotion = reducedMotion) {
                    QuickPopover(
                        controller = controller,
                        lookup = controller.lookup,
                        // The popover is its own window laid over the reader and may
                        // legitimately sit above the word, over the toolbar, when the
                        // font scale makes it tall. Acknowledgement therefore has to
                        // be judged against the visible window region, not against the
                        // scrolling text column; otherwise a valid, visible row never
                        // counts as displayed and no history is written. The rect is
                        // normalised to screen coordinates so it matches the popup's
                        // own coordinate system even when the window is offset.
                        viewport = windowOnScreen,
                        verticalBudget = with(density) {
                            max(anchorRect.top - readerViewport.top, readerViewport.bottom - anchorRect.bottom)
                                .minus(5.dp.toPx()).toDp().coerceAtLeast(48.dp)
                        },
                        onDetails = { controller.openCard() },
                    )
                }
            }
        }
        if (controller.cardVisible && selection != null) {
            CardMotion(reducedMotion = reducedMotion) {
                FullCard(
                    controller = controller,
                    viewport = readerViewport,
                    windowOrigin = windowOrigin,
                    onClose = { controller.dismissSelection() },
                    modifier = Modifier.fillMaxSize().zIndex(2f),
                )
            }
        }
        controller.error?.let { message ->
            Surface(
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 64.dp, start = 16.dp, end = 16.dp),
                color = ReaderColors.floating,
                shape = RoundedCornerShape(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        message,
                        modifier = Modifier.weight(1f, fill = false).padding(start = 12.dp, top = 12.dp, bottom = 12.dp),
                        color = ReaderColors.error,
                    )
                    TextButton(onClick = { controller.clearError() }) { Text("Dismiss") }
                }
            }
        }
    }
}


/**
 * Compact rounded-rectangle focus highlight for a token range, built purely from
 * the actual [TextLayoutResult].
 *
 * It never changes text, size, wrapping, word spacing or line height; it only
 * paints over glyph boxes. Geometry is taken from font metrics and the baseline
 * rather than the full line box, which is what previously produced a capsule as
 * tall as the line: at a 1.65 line ratio that left a wide empty band above and
 * below the glyphs and made neighbouring words look touched.
 *
 *  - horizontal padding ~2 dp so ascenders/serifs are not clipped;
 *  - vertical padding derived from ascent/descent, optically balanced;
 *  - corner radius ~3 dp, independent of the line height;
 *  - one rect per line, so a wrapped selection never covers the next line.
 */
private fun focusBubblePath(
    layout: TextLayoutResult,
    startUtf16: Int,
    endUtf16: Int,
    horizontalPaddingPx: Float,
    cornerRadiusPx: Float,
    verticalPaddingPx: Float,
): Path? {
    val length = layout.layoutInput.text.length
    val start = startUtf16.coerceIn(0, length)
    val end = endUtf16.coerceIn(start, length)
    if (end <= start) return null
    val firstLine = layout.getLineForOffset(start)
    val lastLine = layout.getLineForOffset((end - 1).coerceAtLeast(start))
    val path = Path()
    runCatching {
        for (line in firstLine..lastLine) {
            val lineStart = maxOf(start, layout.getLineStart(line))
            val lineEnd = minOf(end, layout.getLineEnd(line, visibleEnd = true))
            if (lineEnd <= lineStart) continue
            val left = layout.getHorizontalPosition(lineStart, usePrimaryDirection = true)
            val right = layout.getHorizontalPosition(lineEnd, usePrimaryDirection = true)
            val boxLeft = min(left, right) - horizontalPaddingPx
            val boxRight = max(left, right) + horizontalPaddingPx

            // Vertical extent from the real glyph boxes of this range, not from
            // the line box. That covers ascenders, serifs, diacritics and
            // descenders of exactly these characters and nothing else, which is
            // what a 1.65 line ratio previously over-padded into a capsule.
            var glyphTop = Float.MAX_VALUE
            var glyphBottom = -Float.MAX_VALUE
            for (offset in lineStart until lineEnd) {
                val box = runCatching { layout.getBoundingBox(offset) }.getOrNull() ?: continue
                if (box.height <= 0f) continue
                glyphTop = min(glyphTop, box.top)
                glyphBottom = max(glyphBottom, box.bottom)
            }
            if (glyphTop > glyphBottom) {
                // Nothing measurable (e.g. only whitespace): fall back to the line.
                glyphTop = layout.getLineTop(line)
                glyphBottom = layout.getLineBottom(line)
            }
            val top = glyphTop - verticalPaddingPx
            val bottom = glyphBottom + verticalPaddingPx

            // Never let one line's band bleed into a neighbouring line's glyphs.
            val lineTop = layout.getLineTop(line)
            val lineBottom = layout.getLineBottom(line)

            path.addRoundRect(
                RoundRect(
                    left = boxLeft,
                    top = max(top, lineTop),
                    right = boxRight,
                    bottom = min(bottom, lineBottom),
                    topLeftCornerRadius = CornerRadius(cornerRadiusPx, cornerRadiusPx),
                    topRightCornerRadius = CornerRadius(cornerRadiusPx, cornerRadiusPx),
                    bottomRightCornerRadius = CornerRadius(cornerRadiusPx, cornerRadiusPx),
                    bottomLeftCornerRadius = CornerRadius(cornerRadiusPx, cornerRadiusPx),
                ),
            )
        }
    }.getOrNull() ?: return null
    return path
}


/**
 * Sampling period of the continuous-visibility clock. It is well below the frozen
 * 2000 ms threshold, so the crossing is accurate to a few tens of milliseconds, and each
 * sample is one batched measurement of the visible page.
 */
private const val ENCOUNTER_TICK_MS = 200L


/** Terra Bento motion: popover 140 ms, full card 250 ms. */
private const val POPOVER_ANIM_MS = 140
private const val CARD_ANIM_MS = 250

/**
 * Short popover entrance.
 *
 * The content is composed on the very first frame, so a ready translation is never
 * delayed or hidden for the animation: only scale and alpha settle over 140 ms. With
 * system animations removed the content appears at rest immediately.
 */
@Composable
private fun PopoverMotion(reducedMotion: Boolean, content: @Composable () -> Unit) {
    if (reducedMotion) {
        content()
        return
    }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(POPOVER_ANIM_MS)) }
    Box(
        Modifier.graphicsLayer {
            val fraction = progress.value
            val scale = 0.96f + 0.04f * fraction
            scaleX = scale
            scaleY = scale
            alpha = 0.90f + 0.10f * fraction
        },
    ) {
        content()
    }
}

/**
 * Full-card transition. The card is composed immediately and only its entrance is
 * animated, so display acknowledgement still refers to the visible result.
 */
@Composable
private fun CardMotion(reducedMotion: Boolean, content: @Composable () -> Unit) {
    if (reducedMotion) {
        content()
        return
    }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(CARD_ANIM_MS)) }
    Box(
        Modifier.graphicsLayer {
            val fraction = progress.value
            alpha = 0.85f + 0.15f * fraction
            translationY = (1f - fraction) * 48f
        },
    ) {
        content()
    }
}

/**
 * A compact choice in the existing Aa menu.
 *
 * It keeps the Terra Bento surface and the 48 dp touch target, and it announces its
 * selected state through the standard `selected` semantics rather than appearing only
 * visually different.
 */
@Composable
private fun SelectionButton(
    label: String,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .semantics(mergeDescendants = false) { this.selected = selected },
        colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
            contentColor = if (selected) ReaderColors.burntOrange else ReaderColors.ink,
            disabledContentColor = ReaderColors.inkMuted,
        ),
    ) {
        Text(label, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
internal fun ReaderParagraphText(
    paragraph: ReaderParagraph,
    document: ReaderDocument,
    controller: ReaderController,
    style: androidx.compose.ui.text.TextStyle,
    readingPreferences: ReadingPreferences,
    highlights: List<HighlightOccurrence>,
    contextualSourceSpan: Pair<Int, Int>?,
    onLayout: (Int, TextLayoutResult) -> Unit,
    onPosition: (Int, Offset) -> Unit,
    onForget: (Int) -> Unit,
) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val viewConfiguration = LocalViewConfiguration.current
    val selection = controller.selection
    val selected = selection?.takeIf { it.paragraphIndex == paragraph.index }
    val tappedRange = selected?.let {
        document.tokens[it.firstToken].startUtf16 to document.tokens[it.lastToken].endUtf16
    }
    val focusRange = contextualSourceSpan ?: tappedRange
    val annotated = remember(paragraph.rich, paragraph.text) {
        paragraph.rich?.let(::richText) ?: AnnotatedString(paragraph.text)
    }
    val fonts = if (highlights.isNotEmpty()) markerFonts(annotated, style) else emptyList()
    DisposableEffect(paragraph.index) {
        onDispose { onForget(paragraph.index) }
    }
    Text(
        text = annotated,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("reader-paragraph-${paragraph.index}")
            .onGloballyPositioned { coordinates ->
                onPosition(paragraph.index, coordinates.localToWindow(Offset.Zero))
            }
            .learningMarker(layout, fonts, highlights, focusRange, readingPreferences)
            .drawBehind {
                val result = layout ?: return@drawBehind
                if (selected != null && controller.cardVisible && tappedRange != null) {
                    val sentence = SentenceSegmenter.boundsAt(paragraph.text, tappedRange.first, tappedRange.second)
                    val dash = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 3.dp.toPx()))
                    for (line in result.getLineForOffset(sentence.startUtf16)..result.getLineForOffset(sentence.endUtf16 - 1)) {
                        val start = max(sentence.startUtf16, result.getLineStart(line))
                        val end = min(sentence.endUtf16, result.getLineEnd(line, visibleEnd = true))
                        val intervals = (start until end).map { result.getBoundingBox(it) }
                            .filter { it.width > 0 }.sortedBy { it.left }
                        var left = Float.NaN
                        var right = Float.NaN
                        fun stroke() {
                            if (!left.isNaN()) {
                                val y = result.getLineBottom(line) - 0.75.dp.toPx()
                                drawLine(ReaderColors.burntOrange.copy(alpha = .55f), Offset(left, y),
                                    Offset(right, y), .75.dp.toPx(), pathEffect = dash)
                            }
                        }
                        intervals.forEach { bounds ->
                            if (left.isNaN() || bounds.left > right + 1f) {
                                stroke()
                                left = bounds.left
                                right = bounds.right
                            } else right = max(right, bounds.right)
                        }
                        stroke()
                    }
                }
                if (focusRange != null) {
                    val bubble = focusBubblePath(
                        layout = result,
                        startUtf16 = focusRange.first,
                        endUtf16 = focusRange.second,
                        horizontalPaddingPx = 2.dp.toPx(),
                        cornerRadiusPx = 3.dp.toPx(),
                        verticalPaddingPx = 1.dp.toPx(),
                    )
                    if (bubble != null) drawPath(bubble, ReaderColors.focus)
                }
            }
            .pointerInput(paragraph.index, style, layout) {
                detectTapGestures(
                    onTap = { position ->
                        val result = layout ?: return@detectTapGestures
                        val offset = result.getOffsetForPosition(position)
                        fun tokenAtGlyph(charOffset: Int): ReaderToken? {
                            if (charOffset < 0) return null
                            val candidate = document.tokenAt(paragraph.index, charOffset) ?: return null
                            val box = runCatching { result.getBoundingBox(charOffset) }.getOrNull()
                                ?: return null
                            return candidate.takeIf {
                                position.x in box.left..box.right &&
                                    position.y in box.top..box.bottom
                            }
                        }
                        // The caret offset may be the next boundary. Accept it only
                        // when the touch is actually inside that glyph; otherwise try
                        // offset - 1. This rejects both halves of interword whitespace.
                        val token = tokenAtGlyph(offset) ?: tokenAtGlyph(offset - 1)
                        token?.let {
                            // Keep the real caret coordinate when it is inside the
                            // tapped glyph; never fabricate a tap from the token start.
                            val tapOffset = offset.takeIf { caret ->
                                caret in it.startUtf16 until it.endUtf16
                            }
                            controller.onTokenTap(
                                it,
                                SystemClock.uptimeMillis(),
                                viewConfiguration.doubleTapTimeoutMillis,
                                tapOffset,
                            )
                        } ?: controller.dismissSelection()
                    },
                )
            },
        style = style,
        onTextLayout = { result -> layout = result; onLayout(paragraph.index, result) },
    )
}

@Composable
private fun ContextualTranslationBlock(
    controller: ReaderController,
    viewport: Rect,
    ancestor: Rect,
    coordinateOffset: Offset,
) {
    if (!controller.contextualUiEnabled) return
    val view = controller.contextualTranslation
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("full-card-context"),
    ) {
        Text("In context", style = AirType.label)
        Spacer(Modifier.height(4.dp))
        when {
            view == null || view.state == "LOADING" -> Row(
                modifier = Modifier
                    .heightIn(min = 28.dp)
                    .testTag("full-card-context-loading"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.width(14.dp).height(14.dp),
                    strokeWidth = 2.dp,
                    color = ReaderColors.burntOrange,
                )
                Spacer(Modifier.width(8.dp))
                Text("Translating in context…", style = AirType.body)
            }
            view.state == "OK" && !view.text.isNullOrBlank() -> {
                Text(
                    view.text,
                    style = AirType.contextual,
                    modifier = Modifier.testTag("full-card-context-translation").then(
                        candidateVisibilityModifier(viewport, ancestor, view, coordinateOffset) {
                            controller.acknowledgeContextDisplayed(view)
                        },
                    ),
                )
                // The exact source unit the validated result detected, shown
                // as-is. It is the only place the expression spelling appears, so
                // the header can keep showing the word the reader tapped.
                if (view.multiword && !view.detectedForm.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    val form = view.detectedForm
                    val selection = controller.selection
                    val target = SpeechTarget(SpeechOwner.EXPRESSION, form, selection?.key)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(form, Modifier.weight(1f, fill = false).testTag("full-card-context-source"),
                            style = AirType.body, color = ReaderColors.inkMuted)
                        if (form != selection?.text) SpeakButton(target, "Pronounce detected expression")
                    }
                    PronunciationNotice(target)
                }

            }
            else -> Text(
                "No contextual translation for this word.",
                style = AirType.body,
                color = ReaderColors.inkMuted,
                modifier = Modifier.testTag("full-card-context-unavailable"),
            )
        }
    }
}

@Composable
private fun QuickPopover(
    controller: ReaderController,
    lookup: LookupUi,
    viewport: Rect,
    verticalBudget: androidx.compose.ui.unit.Dp,
    onDetails: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    var popupOrigin by remember { mutableStateOf(Offset.Zero) }
    var popupBounds by remember { mutableStateOf(Rect.Zero) }
    val popupScreenBounds = remember(popupBounds, popupOrigin) {
        toScreen(popupBounds, popupOrigin)
    }
    val contextual = controller.contextualTranslation
    val pending = bubbleTranslationPending(
        dictionaryPending = lookup is LookupUi.Loading,
        contextualEnabled = controller.contextualUiEnabled,
        contextualState = contextual?.state,
    )
    val contextGloss = contextual?.text?.takeIf { !pending && contextual.state == "OK" && it.isNotBlank() }
    val resolved = lookup as? LookupUi.Success
    val candidates = when (lookup) {
        is LookupUi.Success -> lookup.entry.candidates
        is LookupUi.Multiple -> lookup.entry.candidates
        else -> emptyList()
    }
    val visibleCandidate = candidates.firstOrNull { it.gloss.isNotBlank() }
    val glosses = candidates.map { it.gloss }.ifEmpty {
        resolved?.entry?.let { listOf(it.primary) + it.alternatives }.orEmpty()
    }.filter(String::isNotBlank)
    val gloss = airGlosses(contextGloss, if (pending) emptyList() else glosses, controller.airSameDictionaryScope())
    val dictionary = gloss.dictionaryOnly
    val primary = gloss.primary ?: when {
        pending -> "Looking up…"
        lookup is LookupUi.Failure -> "Translation unavailable"
        else -> "No translation available"
    }
    val secondary = gloss.secondary
    val identity = lookup.sessionIdentity()
    val visible = when {
        pending -> Modifier
        contextGloss != null ->
            candidateVisibilityModifier(viewport, popupScreenBounds, contextual, popupOrigin) {
                controller.acknowledgeContextDisplayed(contextual)
            }
        dictionary && resolved != null && identity != null && visibleCandidate != null ->
            candidateVisibilityModifier(viewport, popupScreenBounds, identity, popupOrigin) {
                controller.acknowledgeDisplayed(identity.first, identity.second, visibleCandidate.candidateKey)
            }
        else -> Modifier
    }
    val maxWidth = with(LocalDensity.current) { (viewport.width * .78f).toDp() }.coerceIn(48.dp, 264.dp)
    Surface(
        modifier = modifier.widthIn(max = maxWidth).heightIn(max = verticalBudget).testTag("quick-popover").onGloballyPositioned {
            popupBounds = it.boundsInWindow()
            val screen = IntArray(2)
            val window = IntArray(2)
            view.getLocationOnScreen(screen)
            view.getLocationInWindow(window)
            popupOrigin = Offset((screen[0] - window[0]).toFloat(), (screen[1] - window[1]).toFloat())
        },
        shape = RoundedCornerShape(10.dp), color = ReaderColors.floating, shadowElevation = 2.dp,
    ) {
        Row(
            Modifier.clickable(onClickLabel = "Show full card", onClick = onDetails)
                .testTag("bubble-more").heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            if (dictionary) Icon(Icons.Outlined.MenuBook, "Dictionary translation",
                Modifier.size(16.dp), tint = ReaderColors.burntOrange)
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(primary, modifier = visible.testTag("bubble-translation"),
                    style = LibraryType.ui.copy(fontSize = 17.sp, lineHeight = 22.sp))
                if (secondary.isNotEmpty()) Text(secondary.joinToString("; "),
                    style = LibraryType.meta.copy(fontSize = 13.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!pending && lookup is LookupUi.Multiple && contextGloss == null) {
                    Text("Several meanings", style = LibraryType.meta)
                }
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(16.dp),
                tint = ReaderColors.burntOrange)
        }
    }
}

private enum class AirTab(val title: String) {
    TRANSLATION("Translation"), SENTENCE("Sentence"), GRAMMAR("Grammar"),
}

@Composable
private fun FullCard(
    controller: ReaderController,
    viewport: Rect,
    windowOrigin: Offset,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val selection = controller.selection ?: return
    var bodyBounds by remember { mutableStateOf(Rect.Zero) }
    // The card lives in the Reader window; both its own bounds and the viewport are
    // brought into screen coordinates so the admission comparison is consistent.
    val viewportOnScreen = remember(viewport, windowOrigin) { toScreen(viewport, windowOrigin) }
    val cardOnScreen = remember(bodyBounds, windowOrigin) { toScreen(bodyBounds, windowOrigin) }
    BoxWithConstraints(modifier = modifier) {
        // Terra Compact: the card is exactly as tall as its content. The viewport
        // is only a ceiling, never a target, so a single short meaning gives a
        // short card and a long list scrolls inside the same shell.
        val maxCardHeight = maxHeight * 0.90f
        val compactWidth = maxWidth < 380.dp
        val veryNarrow = maxWidth < 330.dp
        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onClose() } })
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .heightIn(max = maxCardHeight)
                .navigationBarsPadding()
                .fillMaxWidth()
                .pointerInput(Unit) { detectTapGestures { } }
                .testTag("full-card"),
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            color = ReaderColors.floating,
            // No tonal overlay: the approved floating surface must stay #FFFDF9.
            tonalElevation = 0.dp,
            shadowElevation = 2.dp,
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                var tab by remember(selection) { mutableStateOf(AirTab.TRANSLATION) }
                val translationScroll = rememberScrollState()
                val sentenceScroll = rememberScrollState()
                val grammarScroll = rememberScrollState()
                val large = LocalDensity.current.fontScale >= 1.25f || veryNarrow
                Column {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).border(1.dp, ReaderColors.outline, RoundedCornerShape(10.dp))
                        .background(ReaderColors.paper, RoundedCornerShape(10.dp))
                        .then(if (large) Modifier.horizontalScroll(rememberScrollState()) else Modifier)
                        .padding(2.dp),
                ) {
                    AirTab.entries.forEach { option ->
                        val active = option == tab
                        Box(
                            (if (large) Modifier else Modifier.weight(1f))
                                .clip(RoundedCornerShape(8.dp))
                                .then(if (active) Modifier.background(ReaderColors.orangeTint) else Modifier)
                                .semantics { selected = active }
                                .clickable(
                                    role = androidx.compose.ui.semantics.Role.Tab,
                                    onClickLabel = if (option == AirTab.TRANSLATION) null else "Open ${option.title}; DeepSeek charges may apply",
                                ) {
                                    tab = option
                                    val operation = when (option) {
                                        AirTab.TRANSLATION -> null
                                        AirTab.SENTENCE -> AirOperation.SENTENCE_EN
                                        AirTab.GRAMMAR -> AirOperation.GRAMMAR
                                    }
                                    if (operation != null && controller.airSlot(operation) == AirSlot()) {
                                        if (controller.airBusy) controller.cancelAir()
                                        controller.runAir(operation)
                                    }
                                }
                                .heightIn(min = 48.dp).padding(horizontal = 8.dp, vertical = 4.dp)
                                .testTag("air-tab-${option.name.lowercase()}"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                val icon = when (option) {
                                    AirTab.TRANSLATION -> Icons.Outlined.MenuBook
                                    AirTab.SENTENCE -> Icons.Outlined.Translate
                                    AirTab.GRAMMAR -> Icons.Outlined.AutoAwesome
                                }
                                if (!compactWidth) {
                                    Icon(icon, null, Modifier.size(16.dp), tint = ReaderColors.burntOrange)
                                }
                                Text(option.title, style = AirType.meta, color = ReaderColors.ink)
                            }
                        }
                    }
                }
                    IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.Close, "Close word card", Modifier.size(18.dp))
                    }
                }
                    Text("AI actions use DeepSeek · Charges may apply", style = AirType.meta,
                        modifier = Modifier.padding(vertical = 2.dp))
                }
                val scroll = when (tab) {
                    AirTab.TRANSLATION -> translationScroll
                    AirTab.SENTENCE -> sentenceScroll
                    AirTab.GRAMMAR -> grammarScroll
                }
                val source = controller.airSource()
                val english = controller.airSlot(AirOperation.SENTENCE_EN)
                val grammar = controller.airSlot(AirOperation.GRAMMAR)
                val grammarAnswer = grammar.answer as? AirAnswer.Grammar
                Column(
                    Modifier.fillMaxWidth().weight(1f, fill = false)
                        .onGloballyPositioned { bodyBounds = it.boundsInWindow() }
                        .verticalScroll(scroll).padding(vertical = 8.dp).testTag("full-card-body"),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (tab) {
                        AirTab.TRANSLATION -> {
                            val heading: @Composable (Modifier) -> Unit = { modifier ->
                                Column(modifier) {
                                    val target = SpeechTarget(SpeechOwner.WORD, selection.text, selection.key)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(selection.text, Modifier.weight(1f, fill = false), style = AirType.headword)
                                        SpeakButton(target, if (selection.isPhrase) "Pronounce selection" else "Pronounce word")
                                    }
                                    PronunciationNotice(target)
                                    val entry = (controller.lookup as? LookupUi.Success)?.entry
                                    val details = listOfNotNull(entry?.lemma?.takeUnless { it.equals(selection.text, true) },
                                        entry?.partOfSpeech?.takeIf(String::isNotBlank))
                                    if (details.isNotEmpty()) Text(details.joinToString(" · "), style = AirType.meta)
                                }
                            }
                            if (large || selection.text.length > 14) {
                                heading(Modifier.fillMaxWidth())
                                AirLearning(controller)
                            } else FlowRow(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                heading(Modifier)
                                AirLearning(controller)
                            }
                            ContextualTranslationBlock(controller, viewportOnScreen, cardOnScreen, windowOrigin)
                            val local = controller.contextualTranslation?.text
                                ?: (controller.lookup as? LookupUi.Success)?.entry?.primary
                            AirOperationContent(controller, AirOperation.CLARIFY, "AI clarification", local)
                            AirOperationContent(controller, AirOperation.WORD_RU, "Russian · AI")
                            HorizontalDivider(color = ReaderColors.outline)
                            Text("Dictionary", style = AirType.label, modifier = Modifier.testTag("full-card-dictionary-label"))
                            CardBody(controller, viewportOnScreen, cardOnScreen, windowOrigin)
                        }
                        AirTab.SENTENCE -> {
                            val original = source?.takeIf { english.request == null || it.sentence == english.request.sentence }
                                ?: english.request
                            AirOriginal(original, pronunciation = source?.takeIf { it.sentence == original?.sentence }
                                ?.let { SpeechTarget(SpeechOwner.SENTENCE, it.sentence, selection.key) })
                            AirOperationContent(controller, AirOperation.SENTENCE_EN, "English translation")
                            AirOperationContent(controller, AirOperation.SENTENCE_RU, "Russian · AI")
                        }
                        AirTab.GRAMMAR -> {
                            AirOriginal(grammar.request ?: source)
                            if (grammarAnswer != null) TeachingGrammarContent(grammarAnswer.analysis, showOriginal = false)
                            AirOperationContent(controller, AirOperation.GRAMMAR, "AI grammar explanation")
                        }
                    }
                }
                val actions = when (tab) {
                    AirTab.TRANSLATION -> listOf(AirOperation.WORD_RU, AirOperation.CLARIFY)
                    AirTab.SENTENCE -> when {
                        english.answer != null -> listOf(AirOperation.SENTENCE_RU)
                        english.request != null -> listOf(AirOperation.SENTENCE_EN)
                        else -> emptyList()
                    }
                    AirTab.GRAMMAR -> if (grammarAnswer == null && grammar.request != null) {
                        listOf(AirOperation.GRAMMAR)
                    } else emptyList()
                }
                val loading = controller.airLoadingOperation
                if (loading != null) {
                    HorizontalDivider(color = ReaderColors.outline)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (tab.owns(loading)) Spacer(Modifier.weight(1f))
                        else Text(loading.status, Modifier.weight(1f), style = AirType.meta)
                        TextButton(onClick = controller::cancelAir, modifier = Modifier.heightIn(min = 48.dp)
                            .testTag("air-cancel")) { Text("Cancel") }
                    }
                } else if (actions.isNotEmpty()) {
                    HorizontalDivider(color = ReaderColors.outline)
                    if (large) {
                        actions.forEach { AirCommand(controller, it, Modifier.fillMaxWidth()) }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            actions.forEach { AirCommand(controller, it, Modifier.weight(if (it == AirOperation.WORD_RU) 1.5f else 1f)) }
                        }
                    }
                }
            }
        }
    }
}

private fun AirTab.owns(operation: AirOperation): Boolean = when (this) {
    AirTab.TRANSLATION -> operation.isWord
    AirTab.SENTENCE -> operation == AirOperation.SENTENCE_EN || operation == AirOperation.SENTENCE_RU
    AirTab.GRAMMAR -> operation == AirOperation.GRAMMAR
}

@Composable
private fun AirOriginal(
    source: net.awkay.spanishreader.poc05d.llm.TeachingGrammarRequest?,
    pronunciation: SpeechTarget? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (pronunciation == null) {
            Text("Original · ES", style = AirType.meta)
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Original · ES", style = AirType.meta)
                    SpeakButton(pronunciation, "Pronounce original sentence")
                }
                PronunciationSpeed()
            }
            PronunciationNotice(pronunciation)
        }
        if (source == null) Text("Select a word or phrase in one sentence.", style = AirType.body)
        else Text(buildAnnotatedString {
            append(source.sentence.substring(0, source.focusStart))
            withStyle(SpanStyle(background = ReaderColors.focus)) {
                append(source.sentence.substring(source.focusStart, source.focusEnd))
            }
            append(source.sentence.substring(source.focusEnd))
        }, modifier = Modifier.testTag("air-original-sentence"), style = AirType.source)
    }
}

@Composable
private fun AirLearning(controller: ReaderController) {
    val dictionary = controller.airDictionaryScope
    val target = controller.airStatusTarget()
    val status = target?.status
    val enabled = target != null
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(Modifier.border(1.dp, ReaderColors.outline, RoundedCornerShape(9.dp)).clip(RoundedCornerShape(9.dp))) {
            listOf(false, true).forEach { learned ->
                val active = status == if (learned) SavedWordStatus.KNOWN else SavedWordStatus.PINNED
                val label = when {
                    learned -> "Learned"
                    active -> "Saved"
                    else -> "Save"
                }
                if (learned) Box(Modifier.width(1.dp).height(32.dp)
                    .align(Alignment.CenterVertically).background(ReaderColors.outline))
                Row(Modifier.background(if (active) {
                    if (learned) ReaderColors.clay else ReaderColors.orangeTint
                } else ReaderColors.floating).semantics { selected = active }
                    .clickable(enabled = enabled) {
                        if (target != null) controller.applyAirStatus(target, learned)
                    }.testTag(if (dictionary) {
                        if (learned) "full-card-known" else "full-card-pin"
                    } else {
                        if (learned) "full-card-context-known" else "full-card-context-pin"
                    }).heightIn(min = 48.dp).padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(if (learned) Icons.Default.Check else Icons.Outlined.BookmarkBorder, null,
                        Modifier.size(16.dp), tint = if (enabled) ReaderColors.burntOrange else ReaderColors.inkMuted)
                    Text(label, style = AirType.body, color = if (enabled) ReaderColors.ink else ReaderColors.inkMuted)
                }
            }
        }
        val scope = when {
            dictionary && controller.lookup is LookupUi.Multiple -> "Choose a meaning"
            dictionary && controller.airExplicitMeaning -> "Selected meaning"
            dictionary -> "This meaning"
            else -> "This occurrence"
        }
        Text(scope, style = AirType.meta)
    }
}

@Composable
private fun AirCommand(controller: ReaderController, operation: AirOperation, modifier: Modifier) {
    val filled = operation == AirOperation.CLARIFY
    val tonal = operation in setOf(AirOperation.CLARIFY, AirOperation.SENTENCE_EN, AirOperation.GRAMMAR)
    val shape = RoundedCornerShape(9.dp)
    val slot = controller.airSlot(operation)
    val retry = slot.request != null && (slot.error != null || slot.answer == null)
    TextButton(onClick = { controller.runAir(operation, retry) },
        enabled = !controller.airBusy && (slot.error == null || retry), shape = shape,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
        modifier = modifier.clip(shape).then(if (tonal) Modifier.background(if (filled) ReaderColors.burntOrange else ReaderColors.orangeTint)
            else Modifier.border(1.dp, ReaderColors.outline, shape)).heightIn(min = 48.dp).testTag(when (operation) {
            AirOperation.CLARIFY -> "full-card-ai-clarify"
            AirOperation.SENTENCE_EN -> "full-card-ai-translate"
            AirOperation.GRAMMAR -> "full-card-ai-grammar"
            else -> "air-action-${operation.name.lowercase()}"
        })) {
        Icon(if (operation.language == "ru") Icons.Outlined.Translate else Icons.Outlined.AutoAwesome,
            null, Modifier.size(16.dp), tint = if (filled) ReaderColors.floating else ReaderColors.burntOrange)
        Spacer(Modifier.width(6.dp))
        Text(if (retry) "Retry · ${operation.title}" else operation.title, style = AirType.body, color = if (filled) ReaderColors.floating else ReaderColors.ink, textAlign = TextAlign.Center)
    }
}

@Composable
private fun AirOperationContent(controller: ReaderController, operation: AirOperation, label: String, local: String? = null) {
    val slot = controller.airSlot(operation)
    val answer = slot.answer
    if (answer != null && answer !is AirAnswer.Grammar) {
        Column(Modifier.fillMaxWidth().drawBehind {
            drawLine(ReaderColors.burntOrange, Offset(.75.dp.toPx(), 0f),
                Offset(.75.dp.toPx(), size.height), 1.5.dp.toPx())
        }.padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = AirType.meta, color = ReaderColors.burntOrange)
            when (answer) {
                is AirAnswer.Text -> Text(answer.text, style = AirType.sentence)
                is AirAnswer.Word -> {
                    val response = answer.response
                    val values = (listOf(response.meaning) + response.alternatives)
                        .distinctBy(::exactAirGloss).filter { exactAirGloss(it) != local?.let(::exactAirGloss) }
                    if (values.isEmpty()) Text("AI returned the same translation.", style = AirType.meta)
                    else {
                        val primary = response.meaning.takeIf { it in values }
                        primary?.let { Text(it, style = AirType.meaning) }
                        val alternatives = values.filterNot { it == primary }
                        if (alternatives.isNotEmpty()) Text(alternatives.joinToString(" · "), style = AirType.body, color = ReaderColors.inkMuted)
                    }
                    if (response.uncertainty.name != "CONFIDENT") Text("AI is uncertain", style = AirType.meta)
                }
                is AirAnswer.Grammar -> Unit
            }
        }
    }
    if (controller.airLoadingOperation == operation) AirWritingStatus(operation)
    slot.error?.let { Text(it, style = AirType.body, color = ReaderColors.error) }
}

@Composable
private fun CardBody(
    controller: ReaderController,
    viewport: Rect,
    ancestor: Rect,
    windowOrigin: Offset,
) {
    when (val lookup = controller.lookup) {
        is LookupUi.Success -> {
            val entry = lookup.entry
            val identity = lookup.sessionIdentity()
            val groups = meaningGroups(
                candidates = entry.candidates,
                fallbackGlosses = listOf(entry.primary) + entry.alternatives,
                markPrimary = true,
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                groups.forEachIndexed { groupIndex, group ->
                    MeaningGroupBlock(
                        group = group,
                        onRowClick = null,
                        acknowledgeRow = { candidateKey ->
                            identity?.let { controller.acknowledgeDisplayed(it.first, it.second, candidateKey) }
                        },
                        viewport = viewport,
                        ancestor = ancestor,
                        identity = identity,
                        coordinateOffset = windowOrigin,
                        firstRowTestTag = if (groupIndex == 0) "full-card-translation" else null,
                        rowTagPrefix = "full-card-alternative",
                        // The primary row owns the translation tag, so alternative
                        // numbering starts at 0 with the first non-primary row.
                        rowTagIndexOffset = if (groupIndex == 0) -1 else indexOffsetFor(groupIndex, groups),
                        firstSense = indexOffsetFor(groupIndex, groups) + 1,
                    )
                }
            }
        }
        is LookupUi.Multiple -> {
            val entry = lookup.entry
            val identity = lookup.sessionIdentity()
            val groups = meaningGroups(
                candidates = entry.candidates,
                fallbackGlosses = emptyList(),
                markPrimary = false,
            )
            Column(
                modifier = Modifier
                    .semantics {
                        // Ambiguity must survive in accessibility even though the
                        // visual service heading is gone.
                        contentDescription = "Several possible meanings. Choose one."
                    }
                    .testTag("full-card-ambiguous"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                var rowIndex = 0
                groups.forEach { group ->
                    val rows = group.rows
                    MeaningGroupBlock(
                        group = group,
                        onRowClick = { candidate ->
                            identity?.let {
                                controller.selectCandidate(it.first, it.second, candidate.candidateKey)
                            }
                        },
                        acknowledgeRow = { candidateKey ->
                            identity?.let { controller.acknowledgeDisplayed(it.first, it.second, candidateKey) }
                        },
                        viewport = viewport,
                        ancestor = ancestor,
                        identity = identity,
                        coordinateOffset = windowOrigin,
                        firstRowTestTag = null,
                        rowTagPrefix = "full-card-candidate",
                        rowTagIndexOffset = rowIndex,
                        firstSense = rowIndex + 1,
                    )
                    rowIndex += rows.size
                }            }
        }
        is LookupUi.Loading -> Text("Looking up locally…", style = AirType.body)
        is LookupUi.Missing -> Column {
            Text("No local translation for this form.", style = AirType.meaning)
            Spacer(Modifier.height(4.dp))
            Text(
                "This form is not in the local English pack. DeepSeek can clarify it from the sentence.",
                style = AirType.body,
                color = ReaderColors.inkMuted,
            )
        }
        is LookupUi.Failure -> Text(lookup.message, style = AirType.body, color = ReaderColors.error)
        LookupUi.Idle -> Text("No local result.", style = AirType.body)
    }
}

/** Index of the first row of [groupIndex], used for stable alternative numbering. */
private fun indexOffsetFor(groupIndex: Int, groups: List<MeaningGroup>): Int =
    groups.take(groupIndex).sumOf { it.rows.size }

/** One visual POS block: grammar column on the left, meanings on one axis. */
private data class MeaningGroup(
    val partOfSpeech: String,
    val rows: List<MeaningRow>,
)

private data class MeaningRow(
    val gloss: String,
    val candidate: net.awkay.spanishreader.integration.core.dictionary.LocalDictionaryCandidate?,
    val isPrimary: Boolean,
)

/**
 * Groups candidate rows by part of speech without reordering them.
 *
 * Consecutive candidates that share a POS form one block. A POS that reappears
 * after a different one starts a new block in place, so the linguistic ranking
 * order is never rewritten for the sake of tidiness. When the UI carries only
 * gloss strings (a cache hit without candidate snapshots) every row falls back to
 * the entry's own part of speech and stays one block.
 *
 * The primary row is the first candidate of the result by identity and rank, never
 * a row that merely happens to share the primary gloss. Two senses can carry the
 * same gloss text; only the ranked first row is the result the reader was given, so
 * gloss equality is not used to decide emphasis.
 */
private fun meaningGroups(
    candidates: List<net.awkay.spanishreader.integration.core.dictionary.LocalDictionaryCandidate>,
    fallbackGlosses: List<String>,
    markPrimary: Boolean,
): List<MeaningGroup> {
    if (candidates.isNotEmpty()) {
        val primaryKey = if (markPrimary) candidates.first().candidateKey else null
        val groups = mutableListOf<MeaningGroup>()
        var currentPos: String? = null
        var rows = mutableListOf<MeaningRow>()
        fun flush() {
            if (rows.isNotEmpty()) {
                groups += MeaningGroup(currentPos.orEmpty(), rows)
                rows = mutableListOf()
            }
        }
        candidates.forEach { candidate ->
            val pos = candidate.upos.ifBlank { candidate.pos }
            if (currentPos != null && pos != currentPos) {
                flush()
            }
            currentPos = pos
            rows += MeaningRow(
                gloss = candidate.gloss,
                candidate = candidate,
                isPrimary = candidate.candidateKey == primaryKey,
            )
        }
        flush()
        return groups
    }
    // No candidate snapshots: present the glosses as one unlabelled block. The
    // first gloss is the ranked primary; the rest are alternatives.
    if (fallbackGlosses.isEmpty()) return emptyList()
    return listOf(
        MeaningGroup(
            partOfSpeech = "",
            rows = fallbackGlosses.mapIndexed { index, gloss ->
                MeaningRow(gloss = gloss, candidate = null, isPrimary = markPrimary && index == 0)
            },
        ),
    )
}

/**
 * Clay block with a fixed grammar column and the meanings on a shared vertical
 * axis. Thin dividers separate the values. A chevron appears only where tapping
 * really selects a candidate; a plain resolved meaning has no affordance.
 */
@Composable
private fun MeaningGroupBlock(
    group: MeaningGroup,
    onRowClick: ((net.awkay.spanishreader.integration.core.dictionary.LocalDictionaryCandidate) -> Unit)?,
    acknowledgeRow: (String) -> Unit,
    viewport: Rect,
    ancestor: Rect,
    identity: Any?,
    coordinateOffset: Offset,
    firstRowTestTag: String?,
    rowTagPrefix: String,
    rowTagIndexOffset: Int = 0,
    firstSense: Int,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .padding(vertical = 2.dp),
    ) {
        Box(Modifier.widthIn(min = 40.dp, max = 72.dp).padding(top = 8.dp, end = 8.dp)) {
            if (group.partOfSpeech.isNotBlank()) Text(group.partOfSpeech, style = AirType.meta, color = ReaderColors.burntOrange)
        }
        Column(Modifier.weight(1f)) {
            group.rows.forEachIndexed { index, row ->
                val visibility = row.candidate?.let { candidate ->
                    candidateVisibilityModifier(viewport, ancestor, identity to candidate.candidateKey, coordinateOffset) {
                        acknowledgeRow(candidate.candidateKey)
                    }
                } ?: Modifier
                if (index > 0) {
                    HorizontalDivider(color = ReaderColors.outline, thickness = 0.7.dp)
                }
                val clickable = row.candidate != null && onRowClick != null
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(visibility)
                        .then(
                            if (clickable) {
                                Modifier
                                    .clickable { onRowClick!!(row.candidate!!) }
                                    .heightIn(min = 48.dp)
                            } else {
                                Modifier
                            },
                        )
                        .padding(vertical = 8.dp)
                        .testTag(
                            // Exactly one tag per row: the acknowledged primary row
                            // keeps its historical tag, the rest are numbered.
                            if (index == 0 && firstRowTestTag != null) firstRowTestTag
                            else "$rowTagPrefix-${rowTagIndexOffset + index}",
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${firstSense + index}.", style = AirType.meta,
                        modifier = Modifier.widthIn(min = 19.dp).padding(end = 4.dp))
                    Text(
                        row.gloss,
                        style = AirType.meaning,
                        modifier = Modifier.weight(1f),
                    )
                    if (clickable) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = ReaderColors.inkMuted,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun candidateVisibilityModifier(
    viewport: Rect,
    ancestor: Rect,
    visibilityKey: Any?,
    coordinateOffset: Offset,
    onVisible: () -> Unit,
): Modifier {
    var bounds by remember(visibilityKey) { mutableStateOf(Rect.Zero) }
    var clipped by remember(visibilityKey) { mutableStateOf(Rect.Zero) }
    LaunchedEffect(bounds, clipped, viewport, ancestor, visibilityKey, coordinateOffset) {
        if (bounds == clipped && isAirDisplayAdmitted(toScreen(bounds, coordinateOffset), viewport, ancestor)) onVisible()
    }
    return Modifier.onGloballyPositioned {
        bounds = it.boundsInWindow(clipBounds = false)
        clipped = it.boundsInWindow()
    }
}


private fun LookupUi.sessionIdentity(): Pair<String, Int>? = when (this) {
    is LookupUi.Success -> sessionId to displayVersion
    is LookupUi.Multiple -> sessionId to displayVersion
    else -> null
}

/**
 * Places the popover next to the word: above it when the actual popup height fits,
 * otherwise below, and always inside the real window bounds. The popup itself is
 * already constrained by the caller to the available viewport.
 */
private class WordPopupPositionProvider(
    private val anchor: Rect,
    private val gapPx: Float,
    private val safeTopPx: Float,
    private val safeBottomPx: Float,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val margin = gapPx.toInt()
        val minX = margin
        val maxX = (windowSize.width - popupContentSize.width - margin).coerceAtLeast(minX)
        // Prefer left alignment with the word, then clamp to the screen edges.
        val x = (anchor.center.x - popupContentSize.width / 2f).toInt().coerceIn(minX, maxX)

        val topLimit = safeTopPx.toInt() + margin
        val bottomLimit = (windowSize.height - safeBottomPx.toInt() - margin)
            .coerceAtLeast(topLimit)

        val above = anchor.top.toInt() - popupContentSize.height - margin
        val below = anchor.bottom.toInt() + margin
        val fitsAbove = above >= topLimit
        val fitsBelow = below + popupContentSize.height <= bottomLimit
        val y = when {
            fitsAbove -> above
            fitsBelow -> below
            // Neither side has room: use the roomier side and let the clamped
            // position stay inside the window.
            anchor.top.toInt() >= windowSize.height - anchor.bottom.toInt() -> above
            else -> below
        }
        val maxY = (bottomLimit - popupContentSize.height).coerceAtLeast(topLimit)
        return IntOffset(x, y.coerceIn(topLimit, maxY))
    }
}

private fun selectionAnchor(
    document: ReaderDocument,
    layouts: Map<Int, TextLayoutResult>,
    origins: Map<Int, Offset>,
    selection: Selection,
    viewport: Rect,
): Rect? {
    val layout = layouts[selection.paragraphIndex] ?: return null
    val origin = origins[selection.paragraphIndex] ?: return null
    val first = document.tokens[selection.firstToken]
    val last = document.tokens[selection.lastToken]
    return runCatching {
        val boxes = (first.startUtf16 until last.endUtf16).map { layout.getBoundingBox(it).translate(origin) }
            .filter { it.width > 0 && (viewport.isEmpty || it.overlaps(viewport)) }
        if (boxes.isEmpty()) return null
        Rect(boxes.minOf { it.left }, boxes.minOf { it.top }, boxes.maxOf { it.right }, boxes.maxOf { it.bottom })
    }.getOrNull()
}
