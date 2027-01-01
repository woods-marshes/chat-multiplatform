package com.github.woodsmarshes.chat.feature.article.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuDropdownProvider
import androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuToolbarProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuDataProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuProvider
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.SelectionState
import androidx.compose.foundation.text.selection.rememberSelectionState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleAnnotation
import com.github.woodsmarshes.chat.core.contract.dto.article.TextSelection
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.ui.TiptapBlockContent
import com.github.woodsmarshes.chat.core.document.ui.TiptapDocumentLayout
import com.github.woodsmarshes.chat.core.document.ui.TiptapDocumentStyle
import com.github.woodsmarshes.chat.core.document.ui.TiptapInlineMarker
import com.github.woodsmarshes.chat.core.document.ui.TiptapTextAnchor
import com.github.woodsmarshes.chat.core.document.ui.TiptapTextAnchorAffinity
import com.github.woodsmarshes.chat.core.document.ui.TiptapTextAnchorRect
import com.github.woodsmarshes.chat.core.document.ui.rememberTiptapDocumentStyle
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant
import kotlin.time.TimeSource

private class ReaderViewport {
    var widthPx: Int = 0
    var heightPx: Int = 0
    var originX: Float = 0f
    var originY: Float = 0f
}

private class ReaderPointer {
    var x: Float = 0f
    var y: Float = 0f
    var timestampMs: Long = Long.MIN_VALUE

    fun record(position: Offset) {
        x = position.x
        y = position.y
        timestampMs = pointerClock.elapsedNow().inWholeMilliseconds
    }

    fun isRecent(nowMs: Long): Boolean = timestampMs != Long.MIN_VALUE && nowMs - timestampMs in 0..POINTER_ANCHOR_WINDOW_MS

    private companion object {
        const val POINTER_ANCHOR_WINDOW_MS: Long = 1_500L
    }
}

private val pointerClock = TimeSource.Monotonic.markNow()

private data class ReaderBlockBounds(
    val topPx: Float,
    val heightPx: Float,
)

private class SelectionSuppression {
    var pending: Boolean = false
}

private class AnchorQueryIds {
    private var nextId: Int = 0

    fun next(): Int = ++nextId
}

private data class SelectionToolDraft(
    val selection: TextSelection,
    val valid: Boolean,
    val startTag: String? = null,
    val endTag: String? = null,
    val fallbackAnchor: PassageAnchor? = null,
)

private data class SelectionProbe(
    val selection: TextSelection,
    val startTag: String,
    val endTag: String,
)

private data class PendingSelectionProbe(
    val probes: List<SelectionProbe>,
    val pointerRoot: Offset?,
)

@Composable
internal fun NativeTiptapArticleReader(
    document: TiptapDocument,
    title: String,
    author: String,
    date: String?,
    modifier: Modifier = Modifier,
    annotations: List<ArticleAnnotation> = emptyList(),
    interactive: Boolean = false,
    onBarVisible: ((Boolean) -> Unit)? = null,
    onTool: ((PassageTool?) -> Unit)? = null,
    onOpenComments: ((TextSelection) -> Unit)? = null,
    selectionState: SelectionState = rememberSelectionState(),
) {
    val style = rememberTiptapDocumentStyle()
    val projection = remember(document) { TiptapArticleProjection(document) }
    val scrollState = rememberScrollState()
    val viewport = remember { ReaderViewport() }
    val blockBounds = remember(document) { mutableMapOf<Int, ReaderBlockBounds>() }
    val selectionSuppression = remember { SelectionSuppression() }
    val pointer = remember { ReaderPointer() }
    val pointerPressed = remember { mutableStateOf(false) }
    val draftState = remember { mutableStateOf<SelectionToolDraft?>(null) }
    val pendingProbeState = remember { mutableStateOf<PendingSelectionProbe?>(null) }
    val anchorQueriesState = remember { mutableStateOf<List<TiptapTextAnchor>>(emptyList()) }
    val anchorRects = remember { mutableMapOf<String, Rect>() }
    val anchorRevision = remember { mutableStateOf(0) }
    val anchorQueryIds = remember { AnchorQueryIds() }
    val barSink = rememberUpdatedState(onBarVisible)
    val toolSink = rememberUpdatedState(onTool)

    fun clearSelectionTool() {
        pendingProbeState.value = null
        draftState.value = null
        anchorQueriesState.value = emptyList()
        anchorRects.clear()
    }

    val onTextAnchorRect: (TiptapTextAnchorRect) -> Unit =
        remember {
            { measured ->
                if (anchorQueriesState.value.any { it.tag == measured.tag }) {
                    anchorRects[measured.tag] = measured.rect
                    anchorRevision.value = anchorRevision.value + 1
                }
            }
        }

    val density = LocalDensity.current
    val lineHeightPx = with(density) { 28.dp.toPx() }

    val groups = remember(projection, annotations) { groupArticleAnnotations(projection, annotations) }
    val decorations =
        remember(projection, groups, style.colors.accent) {
            buildArticleAnnotationDecorations(
                projection = projection,
                groups = groups,
                background = style.colors.accent.copy(alpha = 0.18f),
            )
        }
    val annotationMarkers =
        remember(projection, groups) { buildArticleAnnotationMarkers(projection, groups) }
    val markersByBlock =
        remember(annotationMarkers) { annotationMarkers.markers.groupBy { it.blockIndex } }
    val markerContent: (@Composable (TiptapInlineMarker) -> Unit)? =
        if (interactive && onOpenComments != null) {
            val openComments = onOpenComments
            { marker ->
                val group = annotationMarkers.groupsByTag[marker.tag]
                if (group != null) {
                    ArticleCommentMarker(
                        count = group.comments,
                        color = style.colors.muted,
                        onClick = {
                            if (selectionState.selectedTexts.isNotEmpty()) {
                                selectionSuppression.pending = true
                                selectionState.clear()
                            }
                            clearSelectionTool()
                            toolSink.value?.invoke(null)
                            openComments(group.selection)
                        },
                    )
                }
            }
        } else {
            null
        }

    LaunchedEffect(interactive, selectionState, projection, scrollState, lineHeightPx) {
        if (!interactive) return@LaunchedEffect
        var pointerWasDown = false
        snapshotFlow { selectionState.selectedTexts to pointerPressed.value }.collect { (selected, pointerDown) ->
            if (pointerDown) {
                if (!pointerWasDown) {
                    clearSelectionTool()
                    toolSink.value?.invoke(null)
                }
                pointerWasDown = true
                return@collect
            }
            val releasedPointer = pointerWasDown
            pointerWasDown = false
            if (selected.isEmpty()) {
                clearSelectionTool()
                if (selectionSuppression.pending) {
                    selectionSuppression.pending = false
                    return@collect
                }
                if (!releasedPointer) toolSink.value?.invoke(null)
                return@collect
            }
            selectionSuppression.pending = false
            val selectable = selectionState.getSelectableTexts().map { it.text }
            val selectedTexts = selected.map { it.text }
            val candidates = projection.readSelectionCandidates(selectable, selectedTexts)
            val nowMs = pointerClock.elapsedNow().inWholeMilliseconds
            val pointerRecent = pointer.isRecent(nowMs)
            val pointerContentY = if (pointerRecent) pointer.y + scrollState.value else null
            val nearest = closestSelectionCandidates(candidates, blockBounds, pointerContentY)
            if (selectedTexts.size == 1 && nearest.size > 1 && pointerRecent) {
                // Repeated text inside one leaf cannot be disambiguated by block bounds; measure
                // every candidate endpoint and pick the occurrence nearest the released pointer.
                clearSelectionTool()
                val probeId = anchorQueryIds.next()
                val probes =
                    nearest.mapIndexed { index, candidate ->
                        SelectionProbe(
                            selection = candidate,
                            startTag = "selection:$probeId:$index:start",
                            endTag = "selection:$probeId:$index:end",
                        )
                    }
                pendingProbeState.value =
                    PendingSelectionProbe(
                        probes = probes,
                        pointerRoot =
                            if (viewport.widthPx > 0 && viewport.heightPx > 0) {
                                Offset(viewport.originX + pointer.x, viewport.originY + pointer.y)
                            } else {
                                null
                            },
                    )
                anchorQueriesState.value =
                    probes.flatMap { probe ->
                        val endBlock = probe.selection.endBlock ?: probe.selection.block
                        listOf(
                            TiptapTextAnchor(
                                blockIndex = probe.selection.block,
                                offset = probe.selection.start,
                                tag = probe.startTag,
                                affinity = TiptapTextAnchorAffinity.Leading,
                            ),
                            TiptapTextAnchor(
                                blockIndex = endBlock,
                                offset = probe.selection.end,
                                tag = probe.endTag,
                                affinity = TiptapTextAnchorAffinity.Trailing,
                            ),
                        )
                    }
                return@collect
            }
            val selection = nearest.firstOrNull()
            val rawQuote = selectedTexts.joinToString("\n")
            val toolSelection =
                when {
                    selection != null && selection.quote.isNotBlank() -> {
                        selection
                    }

                    selection == null && rawQuote.isNotBlank() -> {
                        TextSelection(block = -1, start = 0, end = 0, quote = rawQuote)
                    }

                    else -> {
                        null
                    }
                }
            clearSelectionTool()
            if (toolSelection == null) return@collect
            if (selection == null) {
                draftState.value =
                    SelectionToolDraft(
                        selection = toolSelection,
                        valid = false,
                        fallbackAnchor =
                            fallbackPointerAnchor(
                                pointer = pointer,
                                pointerRecent = pointerRecent,
                                viewport = viewport,
                                lineHeightPx = lineHeightPx,
                            ),
                    )
                return@collect
            }
            val queryId = anchorQueryIds.next()
            val startTag = "selection:$queryId:start"
            val endTag = "selection:$queryId:end"
            val endBlock = selection.endBlock ?: selection.block
            draftState.value =
                SelectionToolDraft(
                    selection = toolSelection,
                    valid = projection.isValidPassage(selection),
                    startTag = startTag,
                    endTag = endTag,
                )
            anchorQueriesState.value =
                listOf(
                    TiptapTextAnchor(
                        blockIndex = selection.block,
                        offset = selection.start,
                        tag = startTag,
                        affinity = TiptapTextAnchorAffinity.Leading,
                    ),
                    TiptapTextAnchor(
                        blockIndex = endBlock,
                        offset = selection.end,
                        tag = endTag,
                        affinity = TiptapTextAnchorAffinity.Trailing,
                    ),
                )
        }
    }

    LaunchedEffect(interactive, lineHeightPx) {
        if (!interactive) return@LaunchedEffect
        snapshotFlow { Triple(pendingProbeState.value, anchorRevision.value, pointerPressed.value) }
            .collect { (pending, _, pointerDown) ->
                if (pointerDown || pending == null) return@collect
                val rects = ArrayList<Pair<Rect, Rect>>(pending.probes.size)
                for (probe in pending.probes) {
                    val start = anchorRects[probe.startTag] ?: return@collect
                    val end = anchorRects[probe.endTag] ?: return@collect
                    rects += start to end
                }
                var chosenIndex = 0
                val pointerRoot = pending.pointerRoot
                if (pointerRoot != null) {
                    var bestScore = Float.MAX_VALUE
                    pending.probes.forEachIndexed { index, _ ->
                        val (start, end) = rects[index]
                        val score =
                            minOf(
                                squaredDistance(pointerRoot, start.center),
                                squaredDistance(pointerRoot, end.center),
                            )
                        if (score < bestScore) {
                            bestScore = score
                            chosenIndex = index
                        }
                    }
                }
                val chosen = pending.probes[chosenIndex]
                val selection = chosen.selection
                val endBlock = selection.endBlock ?: selection.block
                pendingProbeState.value = null
                anchorRects.keys.toList().forEach { tag ->
                    if (tag != chosen.startTag && tag != chosen.endTag) anchorRects.remove(tag)
                }
                draftState.value =
                    SelectionToolDraft(
                        selection = selection,
                        valid = projection.isValidPassage(selection),
                        startTag = chosen.startTag,
                        endTag = chosen.endTag,
                    )
                anchorQueriesState.value =
                    listOf(
                        TiptapTextAnchor(
                            blockIndex = selection.block,
                            offset = selection.start,
                            tag = chosen.startTag,
                            affinity = TiptapTextAnchorAffinity.Leading,
                        ),
                        TiptapTextAnchor(
                            blockIndex = endBlock,
                            offset = selection.end,
                            tag = chosen.endTag,
                            affinity = TiptapTextAnchorAffinity.Trailing,
                        ),
                    )
            }
    }

    LaunchedEffect(interactive, lineHeightPx) {
        if (!interactive) return@LaunchedEffect
        snapshotFlow { Triple(draftState.value, anchorRevision.value, pointerPressed.value) }
            .collect { (draft, _, pointerDown) ->
                if (pointerDown || draft == null) return@collect
                val startTag = draft.startTag
                val endTag = draft.endTag
                val startRect = if (startTag != null) anchorRects[startTag] else null
                val endRect = if (endTag != null) anchorRects[endTag] else null
                if ((startTag != null && startRect == null) || (endTag != null && endRect == null)) {
                    return@collect
                }
                val anchor =
                    if (startTag != null || endTag != null) {
                        val focusRect = chooseFocusRect(startRect, endRect, pointer, viewport)
                        val geometryAnchor = focusRect?.let { rectToPassageAnchor(it, viewport) }
                        geometryAnchor
                            ?: fallbackPointerAnchor(
                                pointer = pointer,
                                pointerRecent = pointer.isRecent(pointerClock.elapsedNow().inWholeMilliseconds),
                                viewport = viewport,
                                lineHeightPx = lineHeightPx,
                            )
                    } else {
                        draft.fallbackAnchor ?: PassageAnchor(0.5f, 0.4f, 0.45f)
                    }
                toolSink.value?.invoke(
                    PassageTool(
                        selection = draft.selection,
                        group = null,
                        existing = false,
                        valid = draft.valid,
                        anchor = anchor,
                    ),
                )
            }
    }

    LaunchedEffect(interactive, scrollState) {
        if (!interactive) return@LaunchedEffect
        var shown: Boolean? = null
        var lastY = scrollState.value
        snapshotFlow {
            Triple(scrollState.value, scrollState.maxValue, scrollState.viewportSize)
        }.collect { (y, maxValue) ->
            val atEnd = maxValue <= 0 || maxValue - y <= 4
            val next = readingBarVisible(shown, lastY, y, atEnd)
            lastY = y
            if (next != shown) {
                shown = next
                barSink.value?.invoke(next)
            }
        }
    }

    val onDecorationClick: ((String) -> Unit)? =
        remember(
            interactive,
            decorations,
            selectionState,
            viewport,
            selectionSuppression,
            pointer,
            toolSink,
            lineHeightPx,
        ) {
            if (interactive) {
                { tag ->
                    val selection = decorations.selectionsByTag[tag]
                    if (selection != null) {
                        if (selectionState.selectedTexts.isNotEmpty()) {
                            selectionSuppression.pending = true
                            selectionState.clear()
                        }
                        clearSelectionTool()
                        // Reset any dismissed-toolbar gate before presenting the clicked group's tool.
                        toolSink.value?.invoke(null)
                        val nowMs = pointerClock.elapsedNow().inWholeMilliseconds
                        val anchor =
                            if (pointer.isRecent(nowMs)) {
                                pointerPassageAnchor(pointer, viewport, lineHeightPx)
                            } else {
                                PassageAnchor(0.5f, 0.4f, 0.45f)
                            }
                        toolSink.value?.invoke(
                            PassageTool(
                                selection = selection,
                                group = selection,
                                existing = true,
                                valid = selection.endBlock == null && selection.quote.length <= 1000,
                                anchor = anchor,
                            ),
                        )
                    }
                }
            } else {
                null
            }
        }

    val anchorQueries = if (interactive) anchorQueriesState.value else emptyList()
    val anchorsByBlock = remember(anchorQueries) { anchorQueries.groupBy { it.blockIndex } }
    val toolbar = if (interactive) SuppressedReaderTextToolbar else LocalTextToolbar.current
    val contextMenuToolbar =
        if (interactive) SuppressedReaderContextMenuProvider else LocalTextContextMenuToolbarProvider.current
    val contextMenuDropdown =
        if (interactive) SuppressedReaderContextMenuProvider else LocalTextContextMenuDropdownProvider.current
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .onGloballyPositioned { coordinates ->
                    viewport.widthPx = coordinates.size.width
                    viewport.heightPx = coordinates.size.height
                    val origin = coordinates.positionInRoot()
                    viewport.originX = origin.x
                    viewport.originY = origin.y
                }.pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull() ?: continue
                            val pressed = event.changes.any { it.pressed }
                            if (pointerPressed.value != pressed) pointerPressed.value = pressed
                            if (change.pressed || change.previousPressed) {
                                pointer.record(change.position)
                            }
                        }
                    }
                }.onPreviewKeyEvent { event ->
                    if (
                        event.type == KeyEventType.KeyDown &&
                        event.key == Key.Escape &&
                        (selectionState.selectedTexts.isNotEmpty() || draftState.value != null)
                    ) {
                        selectionSuppression.pending = false
                        clearSelectionTool()
                        toolSink.value?.invoke(null)
                        selectionState.clear()
                        true
                    } else {
                        false
                    }
                },
    ) {
        CompositionLocalProvider(
            LocalTextToolbar provides toolbar,
            LocalTextContextMenuToolbarProvider provides contextMenuToolbar,
            LocalTextContextMenuDropdownProvider provides contextMenuDropdown,
        ) {
            SelectionContainer(
                state = selectionState,
                modifier = Modifier.fillMaxSize(),
            ) {
                Box(modifier = Modifier.fillMaxSize().verticalScroll(scrollState)) {
                    Column(
                        modifier =
                            Modifier
                                .align(Alignment.TopCenter)
                                .widthIn(max = TiptapDocumentLayout.ComfortableMaxWidth)
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(style.spacing.blockSpacing),
                    ) {
                        DisableSelection {
                            ArticleReadingHeader(
                                title = title,
                                author = author,
                                date = date,
                                style = style,
                            )
                        }
                        document.blocks.forEachIndexed { index, block ->
                            key(index) {
                                val blockModifier =
                                    remember(index, document) {
                                        Modifier.fillMaxWidth().onGloballyPositioned { coordinates ->
                                            blockBounds[index] =
                                                ReaderBlockBounds(
                                                    topPx = coordinates.positionInParent().y,
                                                    heightPx = coordinates.size.height.toFloat(),
                                                )
                                        }
                                    }
                                TiptapBlockContent(
                                    block = block,
                                    modifier = blockModifier,
                                    style = style,
                                    blockIndex = index,
                                    decorations = decorations.byBlock[index].orEmpty(),
                                    onDecorationClick = onDecorationClick,
                                    inlineMarkers = markersByBlock[index].orEmpty(),
                                    inlineMarkerContent = markerContent,
                                    textAnchors = anchorsByBlock[index].orEmpty(),
                                    onTextAnchorsPositioned = onTextAnchorRect,
                                )
                            }
                        }
                        if (interactive) {
                            Spacer(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .navigationBarsPadding()
                                        .height(96.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArticleReadingHeader(
    title: String,
    author: String,
    date: String?,
    style: TiptapDocumentStyle,
) {
    val meta = listOfNotNull(author.takeIf { it.isNotBlank() }, formatArticleDate(date)).joinToString(" · ")
    Column(
        modifier = Modifier.fillMaxWidth().padding(bottom = style.spacing.blockSpacing),
    ) {
        Text(
            text = title,
            modifier = Modifier.semantics { heading() },
            style = style.headings.h1,
            color = style.colors.content,
        )
        if (meta.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = meta,
                style =
                    style.body.copy(
                        fontSize = 14.sp,
                        lineHeight = 1.5.em,
                        textDecoration = TextDecoration.None,
                    ),
                color = style.colors.muted,
            )
        }
    }
}

private fun formatArticleDate(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    return try {
        val local = Instant.parse(raw).toLocalDateTime(TimeZone.currentSystemDefault())
        "${local.year}-${local.month.number.toString().padStart(2, '0')}-${local.day.toString().padStart(2, '0')}"
    } catch (_: IllegalArgumentException) {
        raw
    }
}

internal fun readingBarVisible(
    previous: Boolean?,
    lastY: Int,
    y: Int,
    atEnd: Boolean,
): Boolean =
    when {
        atEnd || y <= 2 -> true
        y < lastY - 2 -> true
        y > lastY + 2 -> false
        else -> previous != false
    }

private fun closestSelectionCandidates(
    candidates: List<TextSelection>,
    blockBounds: Map<Int, ReaderBlockBounds>,
    pointerContentY: Float?,
): List<TextSelection> {
    if (candidates.size <= 1) return candidates
    if (pointerContentY == null) return candidates
    var bestScore = Float.MAX_VALUE
    val best = mutableListOf<TextSelection>()
    for (candidate in candidates) {
        val bounds = blockBounds[candidate.block] ?: continue
        val bottom = bounds.topPx + bounds.heightPx
        val score =
            when {
                pointerContentY < bounds.topPx -> bounds.topPx - pointerContentY
                pointerContentY > bottom -> pointerContentY - bottom
                else -> 0f
            }
        if (score < bestScore) {
            bestScore = score
            best.clear()
            best += candidate
        } else if (score == bestScore) {
            best += candidate
        }
    }
    return if (best.isEmpty()) candidates else best
}

private fun pointerPassageAnchor(
    pointer: ReaderPointer,
    viewport: ReaderViewport,
    lineHeightPx: Float,
): PassageAnchor {
    val viewportWidth = viewport.widthPx
    val viewportHeight = viewport.heightPx
    if (viewportWidth <= 0 || viewportHeight <= 0) return PassageAnchor(0.5f, 0.4f, 0.45f)
    val halfLine = lineHeightPx / 2f
    val topPx =
        (pointer.y - halfLine).coerceIn(
            0f,
            (viewportHeight - lineHeightPx).coerceAtLeast(0f),
        )
    val bottomPx = (topPx + lineHeightPx).coerceIn(0f, viewportHeight.toFloat())
    return PassageAnchor(
        x = (pointer.x / viewportWidth).coerceIn(0f, 1f),
        top = topPx / viewportHeight,
        bottom = bottomPx / viewportHeight,
    )
}

private fun fallbackPointerAnchor(
    pointer: ReaderPointer,
    pointerRecent: Boolean,
    viewport: ReaderViewport,
    lineHeightPx: Float,
): PassageAnchor =
    if (pointerRecent) {
        pointerPassageAnchor(pointer, viewport, lineHeightPx)
    } else {
        PassageAnchor(0.5f, 0.4f, 0.45f)
    }

private fun chooseFocusRect(
    startRect: Rect?,
    endRect: Rect?,
    pointer: ReaderPointer,
    viewport: ReaderViewport,
): Rect? {
    if (startRect == null) return endRect
    if (endRect == null) return startRect
    val nowMs = pointerClock.elapsedNow().inWholeMilliseconds
    if (!pointer.isRecent(nowMs) || viewport.widthPx <= 0 || viewport.heightPx <= 0) return endRect
    val pointerRoot = Offset(viewport.originX + pointer.x, viewport.originY + pointer.y)
    val startDistance = squaredDistance(pointerRoot, startRect.center)
    val endDistance = squaredDistance(pointerRoot, endRect.center)
    return if (startDistance < endDistance) startRect else endRect
}

private fun rectToPassageAnchor(
    rect: Rect,
    viewport: ReaderViewport,
): PassageAnchor? {
    val viewportWidth = viewport.widthPx
    val viewportHeight = viewport.heightPx
    if (viewportWidth <= 0 || viewportHeight <= 0) return null
    return PassageAnchor(
        x = ((rect.center.x - viewport.originX) / viewportWidth).coerceIn(0f, 1f),
        top = ((rect.top - viewport.originY) / viewportHeight).coerceIn(0f, 1f),
        bottom = ((rect.bottom - viewport.originY) / viewportHeight).coerceIn(0f, 1f),
    )
}

private fun squaredDistance(
    first: Offset,
    second: Offset,
): Float {
    val dx = first.x - second.x
    val dy = first.y - second.y
    return dx * dx + dy * dy
}

private object SuppressedReaderTextToolbar : TextToolbar {
    override fun showMenu(
        rect: Rect,
        onCopyRequested: (() -> Unit)?,
        onPasteRequested: (() -> Unit)?,
        onCutRequested: (() -> Unit)?,
        onSelectAllRequested: (() -> Unit)?,
    ) = Unit

    override fun hide() = Unit

    override val status: TextToolbarStatus = TextToolbarStatus.Hidden
}

/** Blocks the platform text context menu while leaving selection handles and custom tools intact. */
private object SuppressedReaderContextMenuProvider : TextContextMenuProvider {
    override suspend fun showTextContextMenu(dataProvider: TextContextMenuDataProvider) = Unit
}
