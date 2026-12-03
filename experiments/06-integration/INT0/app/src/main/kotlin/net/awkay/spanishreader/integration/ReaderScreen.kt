package net.awkay.spanishreader.integration

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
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
import net.awkay.spanishreader.integration.core.reader.ReaderToken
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
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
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
    var hasReadingActivity by remember { mutableStateOf(false) }
    var windowOrigin by remember { mutableStateOf(Offset.Zero) }
    val selection = controller.selection
    val density = LocalDensity.current
    val view = LocalView.current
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
        if (controller.selection != null) {
            controller.dismissSelection()
        } else {
            leave()
        }
    }

    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }
            .collect { scrolling ->
                // Do not treat the programmatic restore scroll as user reading activity.
                if (scrolling && controller.pendingAnchor == null) hasReadingActivity = true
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
            listState.scrollToItem(targetItem, lineTop)
        }
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE && hasReadingActivity) {
                currentAnchor()?.let { controller.saveAnchor(it) }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ReaderColors.paper)
            .pointerInput(Unit) { detectTapGestures { controller.dismissSelection() } }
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
                    modifier = Modifier.fillMaxSize(),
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
                            highlights = controller.highlights.filter { it.blockId == paragraph.blockId },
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
                        viewport = readerViewportScreen,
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
 * Rounded focus bubble for a token range, built purely from the actual
 * [TextLayoutResult]. It never changes text, size, wrapping, word spacing or line
 * height; it only paints over glyph boxes. Multi-line ranges get one rounded
 * segment per line so neighbouring lines are not overlapped.
 */
private fun focusBubblePath(
    layout: TextLayoutResult,
    startUtf16: Int,
    endUtf16: Int,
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
            val top = layout.getLineTop(line)
            val bottom = layout.getLineBottom(line)
            val boxLeft = min(left, right)
            val boxRight = max(left, right)
            // A single-word line has no trailing space to account for; a wrapped
            // line keeps its natural end so the bubble hugs the drawn glyphs.
            val radius = min((bottom - top) / 2f, (boxRight - boxLeft) / 2f).coerceAtLeast(0f)
            path.addRoundRect(
                RoundRect(
                    left = boxLeft,
                    top = top,
                    right = boxRight,
                    bottom = bottom,
                    topLeftCornerRadius = CornerRadius(radius, radius),
                    topRightCornerRadius = CornerRadius(radius, radius),
                    bottomRightCornerRadius = CornerRadius(radius, radius),
                    bottomLeftCornerRadius = CornerRadius(radius, radius),
                ),
            )
        }
    }.getOrNull() ?: return null
    return path
}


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

@Composable
private fun ReaderParagraphText(
    paragraph: ReaderParagraph,
    document: ReaderDocument,
    controller: ReaderController,
    style: androidx.compose.ui.text.TextStyle,
    highlights: List<HighlightOccurrence>,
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
                val focusRange = selected?.let {
                    document.tokens[it.firstToken].startUtf16 to
                        document.tokens[it.lastToken].endUtf16
                }
                // Learning markings are flat amber fills. The active focus replaces
                // the marking on the same range instead of blending over it.
                highlights.forEach { range ->
                    val coveredByFocus = focusRange != null &&
                        range.tokenStartUtf16 < focusRange.second &&
                        range.tokenEndUtf16 > focusRange.first
                    if (coveredByFocus) return@forEach
                    runCatching {
                        result.getPathForRange(
                            range.tokenStartUtf16.coerceIn(0, result.layoutInput.text.length),
                            range.tokenEndUtf16.coerceIn(0, result.layoutInput.text.length),
                        )
                    }.getOrNull()?.let { drawPath(it, ReaderColors.learningHigh) }
                }
                if (focusRange != null) {
                    val bubble = focusBubblePath(result, focusRange.first, focusRange.second)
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
        popupBounds.translate(popupOrigin)
    }
    val multiple = lookup as? LookupUi.Multiple
    val hiddenCount = multiple?.entry?.candidates?.size?.minus(3)?.coerceAtLeast(0) ?: 0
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
        when (lookup) {
            is LookupUi.Success -> ResolvedPopoverRow(
                lookup = lookup,
                viewport = viewport,
                ancestor = popupScreenBounds,
                coordinateOffset = popupOrigin,
                onVisible = { sessionId, version ->
                    controller.acknowledgeDisplayed(sessionId, version)
                },
                onDetails = onDetails,
                hiddenCount = 0,
            )
            is LookupUi.Multiple -> AmbiguousPopoverBody(
                lookup = lookup,
                viewport = viewport,
                ancestor = popupScreenBounds,
                coordinateOffset = popupOrigin,
                onVisible = { sessionId, version ->
                    controller.acknowledgeDisplayed(sessionId, version)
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
            else -> StatusPopoverRow(lookup = lookup, onDetails = onDetails, hiddenCount = 0)
        }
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
    onVisible: (String, Int) -> Unit,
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
                            onVisible(identity.first, identity.second)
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
 * Ambiguous result: its own explicit composition. It is deliberately not forced
 * into the single-line resolved model; the label and the candidate list stay
 * readable and no candidate is promoted to a primary meaning.
 */
@Composable
private fun AmbiguousPopoverBody(
    lookup: LookupUi.Multiple,
    viewport: Rect,
    ancestor: Rect,
    coordinateOffset: Offset,
    onVisible: (String, Int) -> Unit,
    onSelect: (net.awkay.spanishreader.integration.core.dictionary.LocalDictionaryCandidate) -> Unit,
    onDetails: () -> Unit,
    hiddenCount: Int,
) {
    val identity = lookup.sessionIdentity()
    Column(modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 6.dp)) {
        Column(
            modifier = Modifier
                .widthIn(max = 282.dp)
                .heightIn(max = 360.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                "Several possible meanings",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag("bubble-ambiguous-label"),
            )
            lookup.entry.candidates.take(3).forEachIndexed { index, candidate ->
                val visibility = if (index == 0 && identity != null) {
                    candidateVisibilityModifier(viewport, ancestor, identity, coordinateOffset) {
                        onVisible(identity.first, identity.second)
                    }
                } else {
                    Modifier
                }
                TextButton(
                    onClick = { onSelect(candidate) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(visibility)
                        .testTag("bubble-candidate-$index"),
                ) {
                    Text(
                        "${candidate.lemma} · ${candidate.upos}: ${candidate.gloss}",
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
        Row(modifier = Modifier.align(Alignment.End)) {
            ExpandButton(onClick = onDetails, hiddenCount = hiddenCount)
        }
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
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val selection = controller.selection ?: return
    var cardBounds by remember { mutableStateOf(Rect.Zero) }
    // SPEC §5.2 proposed an initial height around 60-70% of the screen. The card
    // keeps that ratio and only opens slightly taller at an increased system font
    // scale, so the same amount of type still fits before scrolling begins.
    val fontScale = LocalDensity.current.fontScale
    val heightFraction = if (fontScale >= 1.3f) 0.72f else 0.70f
    BoxWithConstraints(modifier = modifier) {
        val cardHeight = maxHeight * heightFraction
        val margin = 12.dp
        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onClose() } })
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(margin)
                .fillMaxWidth()
                .height((cardHeight - margin * 2).coerceAtLeast(280.dp))
                .pointerInput(Unit) { detectTapGestures { } }
                .testTag("full-card")
                .onGloballyPositioned { cardBounds = it.boundsInWindow() },
            shape = RoundedCornerShape(24.dp),
            color = ReaderColors.floating,
            // No tonal overlay: the approved floating surface must stay #FFFDF9.
            tonalElevation = 0.dp,
            shadowElevation = 8.dp,
        ) {
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Word card",
                        modifier = Modifier.weight(1f),
                        style = WordCardType.sectionLabel,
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
                // The selected surface form is the card's headline. Literata stays
                // here: this is the source word, not UI copy.
                Text(
                    selection.text,
                    style = WordCardType.wordHeadline,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(top = 2.dp, bottom = 12.dp)
                        .testTag("full-card-word"),
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .testTag("full-card-body"),
                ) {
                    CardBody(controller, viewport, cardBounds)
                    val ai = controller.ai
                    if (ai is AiUi.Success) {
                        Spacer(Modifier.height(16.dp))
                        AiSuccessContent(ai)
                    }
                }
                // Mandatory actions stay outside the scroll container, so long
                // content never hides the close action, the AI section or retry.
                Spacer(Modifier.height(10.dp))
                AiSection(controller, onClose)
            }
        }
    }
}

/**
 * One coherent functional section for everything that talks to DeepSeek.
 *
 * The existing actions and their loading/error/retry/success states are unchanged;
 * only their grouping is explicit, so the card has one AI block instead of buttons
 * scattered between the lexical content and the close row.
 */
@Composable
private fun AiSection(controller: ReaderController, onClose: () -> Unit) {
    Column(
        modifier = Modifier.testTag("full-card-footer"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("AI help", style = WordCardType.sectionLabel)
        when (val ai = controller.ai) {
            AiUi.Idle -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AiAction("Clarify with AI", "full-card-ai-clarify") { controller.clarify() }
                AiAction("Translate sentence", "full-card-ai-translate") { controller.translateSentence() }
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
                Text("Talking to DeepSeek…", style = LibraryType.ui)
            }
            is AiUi.Error -> Column(Modifier.testTag("full-card-ai-error")) {
                Text(ai.message, style = LibraryType.ui, color = ReaderColors.error)
                AiAction(
                    if (ai.action == AiAction.CLARIFY) "Retry clarify" else "Retry translation",
                    "full-card-ai-retry",
                ) {
                    if (ai.action == AiAction.CLARIFY) controller.clarify()
                    else controller.translateSentence()
                }
            }
            // A successful answer is rendered in the scrollable body above, where
            // long text can be read without squeezing the footer.
            is AiUi.Success -> Unit
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            AiAction("Close", "full-card-close") { onClose() }
        }
    }
}

@Composable
private fun AiAction(label: String, tag: String, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        modifier = Modifier.heightIn(min = 48.dp).testTag(tag),
    ) {
        Text(label, style = LibraryType.ui.copy(fontWeight = FontWeight.Medium), color = ReaderColors.burntOrange)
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
 * Lexical body of the full card.
 *
 * Order follows SPEC §5.2: the resolved translation is the main information, the
 * lemma and POS are secondary, and further meanings are readable rows rather than
 * one string joined by a separator. An ambiguous result keeps every candidate
 * selectable and never promotes one of them to a primary meaning.
 */
@Composable
private fun CardBody(controller: ReaderController, viewport: Rect, ancestor: Rect) {
    when (val lookup = controller.lookup) {
        is LookupUi.Success -> {
            val entry = lookup.entry
            val candidate = entry.candidates.firstOrNull()
            val identity = lookup.sessionIdentity()
            val onVisible: (() -> Unit)? = identity?.let {
                { controller.acknowledgeDisplayed(it.first, it.second) }
            }
            Text(
                entry.primary,
                style = WordCardType.translation,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("full-card-translation")
                    .then(
                        if (candidate != null && onVisible != null) {
                            candidateVisibilityModifier(viewport, ancestor, identity, Offset.Zero, onVisible)
                        } else {
                            Modifier
                        },
                    ),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "${entry.lemma} · ${entry.partOfSpeech}",
                style = LibraryType.meta,
                color = ReaderColors.inkMuted,
                modifier = Modifier.testTag("full-card-lemma"),
            )
            if (entry.alternatives.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text("Other meanings", style = WordCardType.sectionLabel)
                Spacer(Modifier.height(6.dp))
                entry.alternatives.forEachIndexed { index, alternative ->
                    Text(
                        alternative,
                        style = WordCardType.alternative,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .testTag("full-card-alternative-$index"),
                    )
                }
            }
        }
        is LookupUi.Multiple -> {
            val entry = lookup.entry
            val identity = lookup.sessionIdentity()
            Text("Several possible meanings", style = WordCardType.translation)
            Spacer(Modifier.height(4.dp))
            Text(
                "Choose the meaning that fits this sentence. No meaning is assumed.",
                style = LibraryType.meta,
                color = ReaderColors.inkMuted,
            )
            Spacer(Modifier.height(8.dp))
            entry.candidates.forEachIndexed { index, candidate ->
                val visibility = if (index == 0 && identity != null) {
                    candidateVisibilityModifier(viewport, ancestor, identity, Offset.Zero) {
                        controller.acknowledgeDisplayed(identity.first, identity.second)
                    }
                } else {
                    Modifier
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(visibility)
                        .padding(vertical = 4.dp),
                ) {
                    TextButton(
                        onClick = {
                            identity?.let {
                                controller.selectCandidate(it.first, it.second, candidate.candidateKey)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("full-card-candidate-$index"),
                    ) {
                        Column(Modifier.fillMaxWidth()) {
                            Text(candidate.gloss, style = WordCardType.alternative)
                            Text(
                                "${candidate.lemma} · ${candidate.upos}",
                                style = LibraryType.meta,
                                color = ReaderColors.inkMuted,
                            )
                        }
                    }
                }
            }
        }
        is LookupUi.Loading -> Text("Looking up locally…", style = LibraryType.ui)
        is LookupUi.Missing -> Column {
            Text("No local translation for this form.", style = WordCardType.translation)
            Spacer(Modifier.height(6.dp))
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

@Composable
private fun candidateVisibilityModifier(
    viewport: Rect,
    ancestor: Rect,
    visibilityKey: Any?,
    coordinateOffset: Offset,
    onVisible: () -> Unit,
): Modifier {
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val latestOnVisible by rememberUpdatedState(onVisible)
    LaunchedEffect(bounds, viewport, ancestor, visibilityKey, coordinateOffset) {
        if (hasPositiveJointIntersection(bounds, viewport, ancestor)) latestOnVisible()
    }
    return Modifier.onGloballyPositioned {
        bounds = it.boundsInWindow().translate(coordinateOffset)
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

