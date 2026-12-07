package net.awkay.spanishreader.integration

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import net.awkay.spanishreader.integration.core.learning.LearningIntensity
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
    val anchorRect = selection?.let { selectionAnchor(document, layouts, origins, it) }

    fun currentAnchor(): ReadingAnchor? {
        val visible = listState.layoutInfo.visibleItemsInfo
            .map { it.index - 1 }
            .filter { it in document.paragraphs.indices }
            .distinct()
            .map { document.paragraphs[it] }
        if (visible.isEmpty()) {
            val first = document.paragraphs.firstOrNull() ?: return null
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
        if (controller.dismissGrammar()) return@BackHandler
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
    val overlayVisible = selection != null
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
    LaunchedEffect(
        layoutVersion,
        controller.pendingAnchor,
        listState.firstVisibleItemIndex,
        listState.firstVisibleItemScrollOffset,
    ) {
        val anchor = controller.pendingAnchor ?: return@LaunchedEffect
        if (readerViewport.height <= 0f) return@LaunchedEffect
        // Item 0 is the title; paragraph p is item p + 1.
        val targetItem = anchor.paragraphIndex + 1
        if (listState.firstVisibleItemIndex != targetItem) {
            // Bring the paragraph into composition first; its text layout is only
            // available after it has been laid out by the LazyColumn.
            restoring = true
            listState.scrollToItem(targetItem, 0)
            return@LaunchedEffect
        }
        val layout = layouts[anchor.paragraphIndex] ?: return@LaunchedEffect
        val char = anchor.offsetInBlockUtf16.coerceIn(0, (layout.layoutInput.text.length - 1).coerceAtLeast(0))
        val line = layout.getLineForOffset(char).coerceIn(0, (layout.lineCount - 1).coerceAtLeast(0))
        val lineTop = layout.getLineTop(line).roundToInt().coerceAtLeast(0)
        // Consume before scrolling: scrollToItem can trigger relayout and re-enter
        // this effect while the anchor is still pending.
        controller.consumePendingAnchor()
        if (listState.firstVisibleItemScrollOffset != lineTop) {
            restoring = true
            listState.scrollToItem(targetItem, lineTop)
        } else {
            restoring = false
        }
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
                        ReaderParagraphText(
                            paragraph = paragraph,
                            document = document,
                            controller = controller,
                            style = readerTextStyle(settings),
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
                    gapPx = with(density) { 8.dp.toPx() },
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
private fun ReaderParagraphText(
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
    DisposableEffect(paragraph.index) {
        onDispose { onForget(paragraph.index) }
    }
    Text(
        text = paragraph.text,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("reader-paragraph-${paragraph.index}")
            .onGloballyPositioned { coordinates ->
                onPosition(paragraph.index, coordinates.localToWindow(Offset.Zero))
            }
            .drawBehind {
                val result = layout ?: return@drawBehind
                val selected = selection?.takeIf { it.paragraphIndex == paragraph.index }
                val tappedRange = selected?.let {
                    document.tokens[it.firstToken].startUtf16 to
                        document.tokens[it.lastToken].endUtf16
                }
                // A validated continuous multiword unit replaces the single tapped
                // token with its exact block-local source span. Nothing is searched
                // in the text again, and a word change clears it before drawing.
                val focusRange = contextualSourceSpan ?: tappedRange
                // Learning markings are flat amber fills. The active focus replaces
                // the marking on the same range instead of blending over it.
                visibleLearningMarks(highlights, focusRange, readingPreferences).forEach { range ->
                    val effective = range.level
                    val color = when (effective) {
                        LearningIntensity.HIGH -> ReaderColors.learningHigh
                        LearningIntensity.MID -> ReaderColors.learningMid
                        LearningIntensity.LOW -> ReaderColors.learningLow
                        LearningIntensity.NONE -> return@forEach
                    }
                    runCatching {
                        result.getPathForRange(
                            range.start.coerceIn(0, result.layoutInput.text.length),
                            range.end.coerceIn(0, result.layoutInput.text.length),
                        )
                    }.getOrNull()?.let { drawPath(it, color) }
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
            .padding(vertical = 4.dp)
            .testTag("full-card-context"),
    ) {
        Text("In context", style = WordCardType.sectionLabel)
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
                Text("Translating in context…", style = LibraryType.ui)
            }
            view.state == "OK" && !view.text.isNullOrBlank() -> {
                Text(
                    view.text,
                    style = WordCardType.translation,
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
                    Spacer(Modifier.height(3.dp))
                    Text(
                        view.detectedForm,
                        style = LibraryType.ui,
                        color = ReaderColors.inkMuted,
                        modifier = Modifier.testTag("full-card-context-source"),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("This occurrence", style = LibraryType.meta, color = ReaderColors.inkMuted)
                    val status = controller.contextualStatus
                    val enabled = controller.contextualStatusTarget != null && !controller.wordStatusBusy
                    StatusAction(
                        active = status == SavedWordStatus.PINNED,
                        enabled = enabled,
                        icon = if (status == SavedWordStatus.PINNED) Icons.Filled.Add else Icons.Outlined.Add,
                        label = if (status == SavedWordStatus.PINNED) "Unpin this occurrence" else "Pin this occurrence",
                        tag = "full-card-context-pin",
                        onClick = { controller.setCurrentContextPinned(status != SavedWordStatus.PINNED) },
                    )
                    StatusAction(
                        active = status == SavedWordStatus.KNOWN,
                        enabled = enabled,
                        icon = Icons.Default.Check,
                        label = if (status == SavedWordStatus.KNOWN) "Unmark this occurrence" else "Mark this occurrence as known",
                        tag = "full-card-context-known",
                        onClick = { controller.setCurrentContextKnown(status != SavedWordStatus.KNOWN) },
                    )
                }
            }
            else -> Text(
                "No contextual translation for this word.",
                style = LibraryType.ui,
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
    onDetails: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    var popupOrigin by remember { mutableStateOf(Offset.Zero) }
    var popupBounds by remember { mutableStateOf(Rect.Zero) }
    val popupScreenBounds = remember(popupBounds, popupOrigin) {
        toScreen(popupBounds, popupOrigin)
    }
    val multiple = lookup as? LookupUi.Multiple
    val hiddenCount = multiple?.entry?.candidates?.size?.minus(3)?.coerceAtLeast(0) ?: 0
    val contextEnabled = controller.contextualUiEnabled
    val contextual = if (contextEnabled) controller.contextualTranslation else null
    val contextReady = contextEnabled && contextual?.state == "OK" && !contextual.text.isNullOrBlank()
    val contextLoading = contextEnabled &&
        (contextual == null || contextual.state == "LOADING")
    val contextEmpty = contextEnabled && !contextReady && !contextLoading
    val legacyResolved = lookup is LookupUi.Success || lookup is LookupUi.Multiple
    val legacyLoading = lookup is LookupUi.Loading || lookup is LookupUi.Idle
    // "Neither mechanism produced anything" means the dictionary genuinely has
    // no local form, not that the local lookup failed. A failure keeps its own
    // accepted message instead of being masked by a generic statement.
    val legacyEmpty = lookup is LookupUi.Missing || lookup is LookupUi.Idle
    val maxPopoverHeight = with(LocalDensity.current) {
        (LocalWindowInfo.current.containerSize.height * 0.55f).toDp().coerceIn(180.dp, 360.dp)
    }
    Surface(
        modifier = modifier
            .pointerInput(Unit) { detectTapGestures { } }
            .testTag("quick-popover")
            .onGloballyPositioned {
                popupBounds = it.boundsInWindow()
                val screen = IntArray(2)
                val inWindow = IntArray(2)
                view.getLocationOnScreen(screen)
                view.getLocationInWindow(inWindow)
                popupOrigin = Offset(
                    (screen[0] - inWindow[0]).toFloat(),
                    (screen[1] - inWindow[1]).toFloat(),
                )
            },
        shape = RoundedCornerShape(10.dp),
        color = ReaderColors.floating,
        // No tonal elevation: the approved floating surface must stay the exact
        // approved colour instead of being tinted by an overlay.
        tonalElevation = 0.dp,
        shadowElevation = 2.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, ReaderColors.outline),
    ) {
        // One surface, never a second card stacked on this one. In the
        // experimental build the contextual result is the first thing shown, and
        // the dictionary keeps its own row below a divider.
        Column(
            modifier = if (contextEnabled) {
                Modifier
                    .widthIn(max = 300.dp)
                    .heightIn(max = maxPopoverHeight)
                    .verticalScroll(rememberScrollState())
            } else {
                Modifier
            },
        ) {
            if (contextReady) {
                ContextualPopoverRow(
                    view = contextual,
                    onDetails = onDetails,
                    withExpand = !legacyResolved,
                    visibility = candidateVisibilityModifier(viewport, popupScreenBounds, contextual, popupOrigin) {
                        controller.acknowledgeContextDisplayed(contextual)
                    },
                )
                if (legacyResolved) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        color = ReaderColors.outline,
                    )
                    Text(
                        "Dictionary",
                        style = WordCardType.sectionLabel,
                        modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 5.dp),
                    )
                }
            }
            when {
                legacyResolved -> when (lookup) {
                    is LookupUi.Success -> ResolvedPopoverRow(
                        lookup = lookup,
                        viewport = viewport,
                        ancestor = popupScreenBounds,
                        coordinateOffset = popupOrigin,
                        onVisible = { sessionId, version, candidateKey ->
                            controller.acknowledgeDisplayed(sessionId, version, candidateKey)
                        },
                        onDetails = onDetails,
                        hiddenCount = 0,
                    )
                    is LookupUi.Multiple -> AmbiguousPopoverBody(
                        lookup = lookup,
                        viewport = viewport,
                        ancestor = popupScreenBounds,
                        coordinateOffset = popupOrigin,
                        onVisible = { sessionId, version, candidateKey ->
                            controller.acknowledgeDisplayed(sessionId, version, candidateKey)
                        },
                        onSelect = { candidate ->
                            lookup.sessionIdentity()?.let { identity ->
                                controller.selectCandidate(
                                    identity.first,
                                    identity.second,
                                    candidate.candidateKey,
                                )
                            }
                        },
                        onDetails = onDetails,
                        hiddenCount = hiddenCount,
                    )
                    else -> Unit
                }
                // A ready contextual result already carries the expand action.
                contextReady -> Unit
                legacyLoading -> StatusPopoverRow(
                    lookup = LookupUi.Loading(""),
                    onDetails = onDetails,
                    hiddenCount = 0,
                )
                contextLoading -> ContextualLoadingPopoverRow(
                    onDetails = onDetails,
                    withExpand = true,
                )
                contextEmpty && legacyEmpty -> NoTranslationPopoverRow(onDetails = onDetails)
                else -> StatusPopoverRow(
                    lookup = lookup,
                    onDetails = onDetails,
                    hiddenCount = 0,
                )
            }
            if (contextLoading && legacyResolved) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    color = ReaderColors.outline,
                )
                ContextualLoadingPopoverRow(onDetails = onDetails, withExpand = false)
            }
        }
    }
}

/** The validated contextual translation, labelled as a different origin. */
@Composable
private fun ContextualPopoverRow(
    view: ContextualTranslationSeam.View,
    onDetails: () -> Unit,
    withExpand: Boolean,
    visibility: Modifier,
) {
    Row(
        modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.widthIn(max = 234.dp)) {
            Text("In context", style = WordCardType.sectionLabel)
            Spacer(Modifier.height(2.dp))
            Text(
                view.text.orEmpty(),
                style = readerPopoverStyle(),
                maxLines = 8,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("bubble-context-translation").then(visibility),
            )
        }
        if (withExpand) ExpandButton(onClick = onDetails, hiddenCount = 0)
    }
}

/** Compact loading indicator; never blocks the dictionary row. */
@Composable
private fun ContextualLoadingPopoverRow(onDetails: () -> Unit, withExpand: Boolean) {
    Row(
        modifier = Modifier
            .padding(start = 14.dp, end = 4.dp, top = 5.dp, bottom = 5.dp)
            .heightIn(min = 28.dp)
            .testTag("bubble-context-loading"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.width(12.dp).height(12.dp),
            strokeWidth = 2.dp,
            color = ReaderColors.burntOrange,
        )
        Spacer(Modifier.width(8.dp))
        Text("In context…", style = LibraryType.meta)
        if (withExpand) {
            Spacer(Modifier.weight(1f))
            ExpandButton(onClick = onDetails, hiddenCount = 0)
        }
    }
}

/** Both mechanisms produced no translation: one clear statement, no codes. */
@Composable
private fun NoTranslationPopoverRow(onDetails: () -> Unit) {
    Row(
        modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "No translation available for this word.",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.widthIn(max = 234.dp).testTag("bubble-no-translation"),
        )
        ExpandButton(onClick = onDetails, hiddenCount = 0)
    }
}

/**
 * Resolved result: translation and the expand affordance side by side.
 *
 * The surface is sized by its content (no fillMaxWidth), so a short gloss gives a
 * compact popover instead of one stretched to the maximum width. Only a long
 * translation wraps, and then it is capped by the viewport and scrolls.
 */
@Composable
private fun ResolvedPopoverRow(
    lookup: LookupUi.Success,
    viewport: Rect,
    ancestor: Rect,
    coordinateOffset: Offset,
    onVisible: (String, Int, String) -> Unit,
    onDetails: () -> Unit,
    hiddenCount: Int,
) {
    val candidate = lookup.entry.candidates.firstOrNull()
    val identity = lookup.sessionIdentity()
    Row(
        modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (candidate != null && identity != null) {
            Text(
                candidate.gloss,
                style = readerPopoverStyle(),
                maxLines = 6,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .widthIn(max = 234.dp)
                    .heightIn(max = 132.dp)
                    .verticalScroll(rememberScrollState())
                    .testTag("bubble-translation")
                    .then(
                        candidateVisibilityModifier(viewport, ancestor, identity, coordinateOffset) {
                            onVisible(identity.first, identity.second, candidate.candidateKey)
                        },
                    ),
            )
        } else {
            Text(
                lookup.entry.primary,
                style = readerPopoverStyle(),
                maxLines = 6,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .widthIn(max = 234.dp)
                    .heightIn(max = 132.dp)
                    .verticalScroll(rememberScrollState())
                    .testTag("bubble-translation"),
            )
        }
        ExpandButton(onClick = onDetails, hiddenCount = hiddenCount)
    }
}

/**
 * Ambiguous result: same compact surface as the resolved popover, so the two
 * states are one component visually instead of two different-looking cards.
 *
 * Only the translations are shown, left-aligned, with no repeated lemma/POS and
 * no service heading. Each row is a real 48 dp selection target; the expand
 * action sits in the same row on the right. At most three meanings are offered
 * here and the rest stay reachable in the full card.
 *
 * No candidate is promoted: the order is the ranking order from the lookup, and
 * each displayed row has its own visibility acknowledgement.
 */
@Composable
private fun AmbiguousPopoverBody(
    lookup: LookupUi.Multiple,
    viewport: Rect,
    ancestor: Rect,
    coordinateOffset: Offset,
    onVisible: (String, Int, String) -> Unit,
    onSelect: (net.awkay.spanishreader.integration.core.dictionary.LocalDictionaryCandidate) -> Unit,
    onDetails: () -> Unit,
    hiddenCount: Int,
) {
    val identity = lookup.sessionIdentity()
    Row(
        modifier = Modifier.padding(start = 6.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        // Top alignment keeps the expand affordance level with the first meaning
        // instead of drifting to the middle of a tall candidate list.
        verticalAlignment = Alignment.Top,
    ) {
        Column(
            modifier = Modifier
                // Width follows the content, never the ceiling: the column wraps
                // to its widest meaning (each row is intrinsic), and only a gloss
                // longer than the cap wraps inside it.
                .widthIn(max = 234.dp),
        ) {
            lookup.entry.candidates.take(3).forEachIndexed { index, candidate ->
                val visibility = if (identity != null) {
                    candidateVisibilityModifier(viewport, ancestor, identity, coordinateOffset) {
                        onVisible(identity.first, identity.second, candidate.candidateKey)
                    }
                } else {
                    Modifier
                }
                Row(
                    modifier = Modifier
                        // No fillMaxWidth: the row hugs its own translation while
                        // still keeping a 48 dp selection target.
                        .then(visibility)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onSelect(candidate) }
                        .padding(horizontal = 8.dp)
                        .testTag("bubble-candidate-$index"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        candidate.gloss,
                        style = readerPopoverStyle(),
                        textAlign = TextAlign.Start,
                        modifier = Modifier.widthIn(max = 218.dp),
                    )
                }
            }
        }
        ExpandButton(onClick = onDetails, hiddenCount = hiddenCount)
    }
}

/** Loading / missing / failure status with the same compact expand affordance. */
@Composable
private fun StatusPopoverRow(lookup: LookupUi, onDetails: () -> Unit, hiddenCount: Int) {
    Row(
        modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (lookup) {
            LookupUi.Idle, is LookupUi.Loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.width(14.dp).height(14.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("Looking up…", style = MaterialTheme.typography.bodyMedium)
            }
            is LookupUi.Missing -> Text(
                "English translation not found.",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.widthIn(max = 234.dp),
            )
            is LookupUi.Failure -> Text(
                lookup.message,
                style = MaterialTheme.typography.bodyMedium,
                color = ReaderColors.error,
                modifier = Modifier.widthIn(max = 234.dp),
            )
            else -> Unit
        }
        ExpandButton(onClick = onDetails, hiddenCount = hiddenCount)
    }
}

/**
 * Compact expand action: a 20 dp glyph inside a 48 dp touch target. The
 * accessible name stays explicit and the `bubble-more` test tag is preserved.
 */
@Composable
private fun ExpandButton(onClick: () -> Unit, hiddenCount: Int) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .testTag("bubble-more"),
    ) {
        Icon(
            Icons.Default.ExpandMore,
            contentDescription = if (hiddenCount > 0) {
                "Show full card, $hiddenCount more meanings"
            } else {
                "Show full card"
            },
            tint = ReaderColors.burntOrange,
            modifier = Modifier.width(20.dp).height(20.dp),
        )
    }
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
    var cardBounds by remember { mutableStateOf(Rect.Zero) }
    // The card lives in the Reader window; both its own bounds and the viewport are
    // brought into screen coordinates so the admission comparison is consistent.
    val viewportOnScreen = remember(viewport, windowOrigin) { toScreen(viewport, windowOrigin) }
    val cardOnScreen = remember(cardBounds, windowOrigin) { toScreen(cardBounds, windowOrigin) }
    BoxWithConstraints(modifier = modifier) {
        // Terra Compact: the card is exactly as tall as its content. The viewport
        // is only a ceiling, never a target, so a single short meaning gives a
        // short card and a long list scrolls inside the same shell.
        val maxCardHeight = maxHeight * 0.86f
        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onClose() } })
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .fillMaxWidth()
                .heightIn(max = maxCardHeight)
                .pointerInput(Unit) { detectTapGestures { } }
                .testTag("full-card")
                .onGloballyPositioned { cardBounds = it.boundsInWindow() },
            shape = RoundedCornerShape(16.dp),
            color = ReaderColors.floating,
            // No tonal overlay: the approved floating surface must stay #FFFDF9.
            tonalElevation = 0.dp,
            shadowElevation = 8.dp,
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                val grammar = controller.ai as? AiUi.Grammar
                if (grammar != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Selected", style = LibraryType.meta)
                            Text(grammar.analysis.focus, style = WordCardType.compactHeadline)
                        }
                        IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Close word card")
                        }
                    }
                } else {
                    FullCardHeader(
                        selection = selection,
                        lemma = differingLemma(controller),
                        status = controller.wordStatus,
                        statusEnabled = controller.statusActionUnitId != null,
                        statusBusy = controller.wordStatusBusy,
                        onPin = { controller.setCurrentWordPinned(controller.wordStatus != SavedWordStatus.PINNED) },
                        onKnown = { controller.setCurrentWordKnown(controller.wordStatus != SavedWordStatus.KNOWN) },
                        onClose = onClose,
                    )
                }
                Spacer(Modifier.height(8.dp))
                // The body is the only scrollable region. It has no weight() so it
                // never stretches the card; when content exceeds the ceiling it
                // becomes the part that scrolls.
                val wordScroll = rememberScrollState()
                val grammarScroll = rememberScrollState()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(if (controller.ai is AiUi.Grammar) grammarScroll else wordScroll)
                        .testTag("full-card-body"),
                ) {
                    val ai = controller.ai
                    if (ai is AiUi.Grammar) {
                        TeachingGrammarContent(ai.analysis)
                    } else {
                        // The experimental section sits above the legacy body so it
                        // stays visible when the legacy lookup produced nothing. The
                        // dictionary keeps its own separately labelled block, but only
                        // when it actually has a resolved result to show.
                        val legacyResolved = controller.lookup is LookupUi.Success ||
                            controller.lookup is LookupUi.Multiple
                        if (controller.contextualUiEnabled) {
                            ContextualTranslationBlock(controller, viewportOnScreen, cardOnScreen, windowOrigin)
                            if (legacyResolved) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(vertical = 8.dp),
                                    color = ReaderColors.outline,
                                )
                                Text(
                                    "Dictionary",
                                    style = WordCardType.sectionLabel,
                                    modifier = Modifier
                                        .padding(bottom = 6.dp)
                                        .testTag("full-card-dictionary-label"),
                                )
                            }
                        }
                        CardBody(controller, viewportOnScreen, cardOnScreen, windowOrigin)
                        if (ai is AiUi.Success) {
                            Spacer(Modifier.height(8.dp))
                            AiSuccessContent(ai)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                AiSection(controller, onClose)
            }
        }
    }
}

/**
 * The lemma shown next to the surface form, only when it actually differs.
 * "comió" with lemma "comer" is useful; "vino" with lemma "vino" is noise.
 */
private fun differingLemma(controller: ReaderController): String? {
    val entry = (controller.lookup as? LookupUi.Success)?.entry ?: return null
    val surface = controller.selection?.text ?: return null
    return entry.lemma.takeIf { it.isNotBlank() && !it.equals(surface, ignoreCase = true) }
}

/**
 * One compact header row: the selected surface form in the book face and a
 * single close action. The old "Word card" eyebrow and the duplicate text Close
 * are gone; the cross is the one accessible way out.
 *
 * The lemma, when different, sits under the headline as secondary metadata. It is
 * deliberately not part of the closing control's row so it can wrap freely.
 */
/**
 * One compact header row: the selected surface form in the book face, the two
 * manual learning actions and a single close action.
 *
 * The pin and learned buttons sit before the cross, as required. They act only on
 * the exact stored unit the open card refers to, so they are shown disabled (and
 * dimmed to inkMuted) whenever no committed unit exists yet — for an ambiguous
 * result before promotion, for a missing word, or while a write is in flight. The
 * active state is primary tint on primaryContainer, which matches the chip
 * language used elsewhere in the app.
 *
 * At a large font scale the two actions drop onto their own row instead of
 * squeezing the word, so nothing overlaps and the headline keeps its width.
 */
@Composable
private fun FullCardHeader(
    selection: Selection,
    lemma: String?,
    status: SavedWordStatus?,
    statusEnabled: Boolean,
    statusBusy: Boolean,
    onPin: () -> Unit,
    onKnown: () -> Unit,
    onClose: () -> Unit,
) {
    Row(verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Text(
                selection.text,
                style = WordCardType.compactHeadline,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("full-card-word"),
            )
            if (lemma != null) {
                Text(
                    lemma,
                    style = LibraryType.meta,
                    color = ReaderColors.inkMuted,
                    modifier = Modifier.testTag("full-card-lemma"),
                )
            }
        }
        Row(verticalAlignment = Alignment.Top) {
            StatusAction(
                active = status == SavedWordStatus.PINNED,
                enabled = statusEnabled && !statusBusy,
                icon = if (status == SavedWordStatus.PINNED) Icons.Filled.Add else Icons.Outlined.Add,
                label = if (status == SavedWordStatus.PINNED) "Unpin" else "Pin",
                tag = "full-card-pin",
                onClick = onPin,
            )
            StatusAction(
                active = status == SavedWordStatus.KNOWN,
                enabled = statusEnabled && !statusBusy,
                icon = Icons.Default.Check,
                label = if (status == SavedWordStatus.KNOWN) "Unmark as known" else "Mark as known",
                tag = "full-card-known",
                onClick = onKnown,
            )
            IconButton(
                onClick = onClose,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Close card",
                    tint = ReaderColors.ink,
                )
            }
        }
    }
}

/**
 * 20 dp glyph in a 48 dp target. Active = primary on primaryContainer; inactive =
 * inkMuted; disabled keeps the glyph dimmed so it is visibly not actionable.
 */
@Composable
private fun StatusAction(
    active: Boolean,
    enabled: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tag: String,
    onClick: () -> Unit,
) {
    val tint = when {
        !enabled -> ReaderColors.inkMuted.copy(alpha = 0.38f)
        active -> ReaderColors.burntOrange
        else -> ReaderColors.inkMuted
    }
    Box(
        modifier = Modifier
            .size(48.dp)
            .then(if (active && enabled) Modifier.clip(RoundedCornerShape(8.dp)).background(ReaderColors.orangeTint) else Modifier)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .semantics { if (!enabled) disabled() }
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
    }
}

/**
 * One compact bottom row of the two functional AI actions.
 *
 * Clarify carries the shorter label so it leads; both buttons share the same
 * height and use the existing actions unchanged. Loading, error and retry keep
 * their previous behaviour. There is no section heading and no duplicate Close:
 * the header cross is the single exit.
 *
 * The row wraps to a column at large font scale instead of clipping text.
 */
@Composable
private fun AiSection(controller: ReaderController, onClose: () -> Unit) {
    Column(
        modifier = Modifier.testTag("full-card-footer"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        when (val ai = controller.ai) {
            AiUi.Idle -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                // Below ~300 dp of usable width two side-by-side labels stop
                // fitting; the same buttons then stack instead of truncating.
                    if (maxWidth < 300.dp) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            AiButton(
                                label = "Clarify",
                                icon = Icons.Outlined.AutoAwesome,
                                tint = ReaderColors.orangeTint,
                                tag = "full-card-ai-clarify",
                                modifier = Modifier.fillMaxWidth(),
                            ) { controller.clarify() }
                            AiButton(
                                label = "Translate sentence",
                                icon = Icons.Outlined.Translate,
                                tint = ReaderColors.clay,
                                tag = "full-card-ai-translate",
                                modifier = Modifier.fillMaxWidth(),
                            ) { controller.translateSentence() }
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            AiButton(
                                label = "Clarify",
                                icon = Icons.Outlined.AutoAwesome,
                                tint = ReaderColors.orangeTint,
                                tag = "full-card-ai-clarify",
                                modifier = Modifier.weight(0.62f),
                            ) { controller.clarify() }
                            AiButton(
                                label = "Translate sentence",
                                icon = Icons.Outlined.Translate,
                                tint = ReaderColors.clay,
                                tag = "full-card-ai-translate",
                                modifier = Modifier.weight(1f),
                            ) { controller.translateSentence() }
                        }
                    }
                }
                Text("Grammar uses DeepSeek cloud. Charges may apply.", style = LibraryType.meta)
                AiButton("Grammar breakdown", Icons.Outlined.AutoAwesome, ReaderColors.clay,
                    "full-card-ai-grammar", Modifier.fillMaxWidth()) { controller.grammar() }
            }
            AiUi.Loading -> Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.heightIn(min = 48.dp).testTag("full-card-ai-loading"),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.width(16.dp).height(16.dp),
                    strokeWidth = 2.dp,
                    color = ReaderColors.burntOrange,
                )
                Spacer(Modifier.width(10.dp))
                Text("Checking translation…", style = LibraryType.ui)
            }
            is AiUi.Error -> Column(Modifier.testTag("full-card-ai-error")) {
                Text(ai.message, style = LibraryType.ui, color = ReaderColors.error)
                if (ai.action != AiAction.GRAMMAR || controller.canRetryGrammar) {
                    TextButton(
                        onClick = {
                            when (ai.action) {
                                AiAction.CLARIFY -> controller.clarify()
                                AiAction.TRANSLATE -> controller.translateSentence()
                                AiAction.GRAMMAR -> controller.retryGrammar()
                            }
                        },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("full-card-ai-retry"),
                    ) {
                        Text(
                            when (ai.action) {
                                AiAction.CLARIFY -> "Retry clarify"
                                AiAction.TRANSLATE -> "Retry translation"
                                AiAction.GRAMMAR -> "Retry grammar"
                            },
                            style = LibraryType.ui.copy(fontWeight = FontWeight.Medium),
                            color = ReaderColors.burntOrange,
                        )
                    }
                }
                if (ai.action == AiAction.GRAMMAR) {
                    TextButton(onClick = { controller.dismissGrammar() }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("Back to word card")
                    }
                }
            }
            AiUi.GrammarLoading -> {
                Text("Analyzing grammar…", Modifier.testTag("grammar-loading"), style = LibraryType.ui)
                TextButton(onClick = { controller.dismissGrammar() }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Cancel grammar")
                }
            }
            is AiUi.Grammar -> TextButton(
                onClick = { controller.dismissGrammar() }, modifier = Modifier.heightIn(min = 48.dp),
            ) { Text("Back to word card") }
            // A successful answer is rendered in the scrollable body above, where
            // long text can be read without squeezing this row.
            is AiUi.Success -> TextButton(
                onClick = { controller.grammar() },
                modifier = Modifier.heightIn(min = 48.dp).testTag("full-card-ai-grammar"),
            ) { Text("Grammar breakdown · DeepSeek cloud · Charges may apply") }
        }
    }
}

/**
 * Compact tonal AI action: tonal background, ink label, primary-tinted icon, and
 * a real 48 dp touch target with no extra outer padding.
 */
@Composable
private fun AiButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: androidx.compose.ui.graphics.Color,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(tint)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = ReaderColors.burntOrange,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            label,
            style = LibraryType.ui.copy(fontWeight = FontWeight.Medium),
            color = ReaderColors.ink,
            maxLines = 2,
        )
    }
}

@Composable
private fun AiSuccessContent(ai: AiUi.Success) {
    Text(
        ai.clarification,
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.testTag("full-card-ai-answer"),
    )
    if (ai.alternatives.isNotEmpty()) {
        Spacer(Modifier.height(8.dp))
        Text("Alternatives", style = WordCardType.sectionLabel)
        Spacer(Modifier.height(4.dp))
        ai.alternatives.forEachIndexed { index, alternative ->
            Text(
                alternative,
                style = WordCardType.alternative,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("full-card-ai-alternative-$index"),
            )
            Spacer(Modifier.height(2.dp))
        }
    }
}

/**
 * Lexical body of the full card, in the Terra Compact composition.
 *
 * Meanings are grouped by part of speech into tonal blocks. Grouping is purely
 * visual: candidates keep their identity, count and ranking order, and a POS that
 * reappears later is not moved next to its earlier occurrence.
 *
 * For a resolved result the primary meaning of the first block carries the weight;
 * everything else is secondary. For an ambiguous result no meaning is promoted.
 */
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
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                verticalArrangement = Arrangement.spacedBy(6.dp),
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
                    )
                    rowIndex += rows.size
                }            }
        }
        is LookupUi.Loading -> Text("Looking up locally…", style = LibraryType.ui)
        is LookupUi.Missing -> Column {
            Text("No local translation for this form.", style = WordCardType.compactPrimary)
            Spacer(Modifier.height(4.dp))
            Text(
                "This form is not in the local English pack. DeepSeek can clarify it from the sentence.",
                style = LibraryType.ui,
                color = ReaderColors.inkMuted,
            )
        }
        is LookupUi.Failure -> Text(lookup.message, style = LibraryType.ui, color = ReaderColors.error)
        LookupUi.Idle -> Text("No local result.", style = LibraryType.ui)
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
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(ReaderColors.clay)
            .padding(horizontal = 10.dp, vertical = 2.dp),
    ) {
        if (group.partOfSpeech.isNotBlank()) {
            Text(
                group.partOfSpeech,
                style = WordCardType.grammarLabel,
                modifier = Modifier
                    .widthIn(min = 44.dp)
                    .padding(top = 10.dp, end = 8.dp),
            )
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
                    Text(
                        row.gloss,
                        style = if (row.isPrimary) WordCardType.compactPrimary else WordCardType.compactMeaning,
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
    LaunchedEffect(bounds, viewport, ancestor, visibilityKey, coordinateOffset) {
        // Every rectangle is normalised into screen coordinates before the check, so a
        // window that does not start at the screen origin cannot shift the comparison.
        val candidateOnScreen = toScreen(bounds, coordinateOffset)
        if (isCandidateAdmitted(candidateOnScreen, viewport, ancestor)) onVisible()
    }
    return Modifier.onGloballyPositioned {
        bounds = it.boundsInWindow()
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
        val x = anchor.left.toInt().coerceIn(minX, maxX)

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
): Rect? {
    val layout = layouts[selection.paragraphIndex] ?: return null
    val origin = origins[selection.paragraphIndex] ?: return null
    val first = document.tokens[selection.firstToken]
    val last = document.tokens[selection.lastToken]
    return runCatching {
        val firstBox = layout.getBoundingBox(first.startUtf16)
        val lastBox = layout.getBoundingBox(last.endUtf16 - 1)
        Rect(
            left = origin.x + firstBox.left,
            top = origin.y + min(firstBox.top, lastBox.top),
            right = origin.x + max(firstBox.right, lastBox.right),
            bottom = origin.y + max(firstBox.bottom, lastBox.bottom),
        )
    }.getOrNull()
}

