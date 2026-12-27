package com.github.woodsmarshes.chat.core.document.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.github.woodsmarshes.chat.core.document.TiptapBlock
import com.github.woodsmarshes.chat.core.document.TiptapBlockquote
import com.github.woodsmarshes.chat.core.document.TiptapBulletList
import com.github.woodsmarshes.chat.core.document.TiptapCodeBlock
import com.github.woodsmarshes.chat.core.document.TiptapCodeTokenCache
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapHeading
import com.github.woodsmarshes.chat.core.document.TiptapHorizontalRule
import com.github.woodsmarshes.chat.core.document.TiptapImage
import com.github.woodsmarshes.chat.core.document.TiptapListItem
import com.github.woodsmarshes.chat.core.document.TiptapOrderedList
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapTaskItem
import com.github.woodsmarshes.chat.core.document.TiptapTaskList
import com.github.woodsmarshes.chat.core.document.TiptapTextAlign
import com.github.woodsmarshes.chat.core.document.flattenedText
import com.github.woodsmarshes.chat.core.ui.components.avatar.LocalServerBaseUrl
import com.github.woodsmarshes.chat.core.ui.components.avatar.resolveMediaUrl
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import com.github.woodsmarshes.chat.core.ui.utils.setPlainText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.roundToInt

private data class TiptapBlockOverlayLayer(
    val markers: List<TiptapInlineMarker>,
    val markerContent: (@Composable (TiptapInlineMarker) -> Unit)?,
    val anchors: List<TiptapTextAnchor>,
    val onAnchorRect: ((TiptapTextAnchorRect) -> Unit)?,
)

private val EmptyTiptapBlockOverlayLayer =
    TiptapBlockOverlayLayer(
        markers = emptyList(),
        markerContent = null,
        anchors = emptyList(),
        onAnchorRect = null,
    )

private val LocalTiptapBlockOverlays =
    compositionLocalOf<TiptapBlockOverlayLayer> { EmptyTiptapBlockOverlayLayer }

@Composable
private fun rememberStableMarkerContent(
    content: (@Composable (TiptapInlineMarker) -> Unit)?,
): (@Composable (TiptapInlineMarker) -> Unit)? {
    val enabled = content != null
    val latest = rememberUpdatedState(content)
    return remember(enabled) {
        if (enabled) {
            { marker -> latest.value?.invoke(marker) }
        } else {
            null
        }
    }
}

@Composable
private fun TiptapBlockOverlaysHost(
    markers: List<TiptapInlineMarker>,
    markerContent: (@Composable (TiptapInlineMarker) -> Unit)?,
    anchors: List<TiptapTextAnchor>,
    onAnchorRect: ((TiptapTextAnchorRect) -> Unit)?,
    block: @Composable () -> Unit,
) {
    // Keep the provider in the tree even when empty: toggling its presence would recreate the
    // text leaves and invalidate SelectionContainer's stable selectable IDs mid-gesture.
    val layer =
        remember(markers, markerContent, anchors, onAnchorRect) {
            TiptapBlockOverlayLayer(markers, markerContent, anchors, onAnchorRect)
        }
    CompositionLocalProvider(LocalTiptapBlockOverlays provides layer) {
        block()
    }
}

/**
 * Renders a full Tiptap document as a selectable Compose column.
 *
 * The content renderer owns no scrolling or scrolling chrome; wrap it in the caller's scroll
 * container. Put it inside a `SelectionContainer` to enable text selection. List markers, code
 * copy controls and image error text are disabled for selection so selected text stays aligned
 * with `TiptapBlock.flattenedText()`.
 *
 * @param decorations presentation-only overlays relative to each top-level block's flattened text.
 * @param inlineMarkers presentation-only overlay markers anchored in each top-level block's
 *   flattened text; they never alter text offsets or selection projection.
 * @param inlineMarkerContent composable content for [inlineMarkers], keyed by
 *   [TiptapInlineMarker.tag]. Markers are ignored when this is null or when `blockContent` replaces
 *   the built-in block renderer.
 * @param textAnchors caret geometry requests relative to each top-level block's flattened text.
 * @param onTextAnchorsPositioned receives measured [TiptapTextAnchorRect]s in Compose root
 *   coordinates; anchors are ignored when this is null or when `blockContent` replaces the
 *   built-in block renderer.
 * @param onLinkClick optional link handler; when null, `LinkAnnotation.Url` uses the platform URI
 * handler.
 * @param onDecorationClick invoked with [TiptapTextDecoration.tag] when a tagged decoration is
 * clicked.
 * @param onImageClick optional callback for tapping an image block.
 * @param imageUrlResolver resolves relative image sources; defaults to the app server base URL.
 */
@Composable
fun TiptapDocumentContent(
    document: TiptapDocument,
    modifier: Modifier = Modifier,
    style: TiptapDocumentStyle = rememberTiptapDocumentStyle(),
    decorations: List<TiptapTextDecoration> = emptyList(),
    inlineMarkers: List<TiptapInlineMarker> = emptyList(),
    onLinkClick: ((String) -> Unit)? = null,
    onDecorationClick: ((String) -> Unit)? = null,
    onImageClick: ((TiptapImage) -> Unit)? = null,
    imageUrlResolver: ((String) -> String)? = null,
    inlineMarkerContent: (@Composable (TiptapInlineMarker) -> Unit)? = null,
    textAnchors: List<TiptapTextAnchor> = emptyList(),
    onTextAnchorsPositioned: ((TiptapTextAnchorRect) -> Unit)? = null,
    blockContent: (@Composable (TiptapBlock, List<TiptapTextDecoration>) -> Unit)? = null,
) {
    val decorationsByBlock = remember(decorations) { decorations.groupBy { it.blockIndex } }
    val markersByBlock = remember(inlineMarkers) { inlineMarkers.groupBy { it.blockIndex } }
    val anchorsByBlock = remember(textAnchors) { textAnchors.groupBy { it.blockIndex } }
    val markerContent = rememberStableMarkerContent(inlineMarkerContent)
    val stableAnchorRect = rememberStableCallback(onTextAnchorsPositioned)
    val resolver = rememberTiptapImageUrlResolver(imageUrlResolver)
    val stableLinkClick = rememberStableCallback(onLinkClick)
    val stableDecorationClick = rememberStableCallback(onDecorationClick)
    val stableImageClick = rememberStableCallback(onImageClick)
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(style.spacing.blockSpacing),
    ) {
        document.blocks.forEachIndexed { index, block ->
            val blockDecorations = decorationsByBlock[index].orEmpty()
            key(index) {
                if (blockContent != null) {
                    blockContent(block, blockDecorations)
                } else {
                    TiptapBlockOverlaysHost(
                        markers = markersByBlock[index].orEmpty(),
                        markerContent = markerContent,
                        anchors = anchorsByBlock[index].orEmpty(),
                        onAnchorRect = stableAnchorRect,
                    ) {
                        TiptapBlockRenderer(
                            block = block,
                            blockOffset = 0,
                            style = style,
                            decorations = blockDecorations,
                            onLinkClick = stableLinkClick,
                            onDecorationClick = stableDecorationClick,
                            onImageClick = stableImageClick,
                            imageUrlResolver = resolver,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Lazy, scrolling variant of [TiptapDocumentContent] for long documents with many images.
 *
 * Unlike [TiptapDocumentContent], this composable owns its scroll container through [state] and
 * [LazyColumn]. It uses [LazyLayoutCacheWindow] to keep nearby blocks composed while scrolling and
 * stable keys/content types so only changed blocks recompose.
 *
 * @param cacheWindow prefetch/retention window; defaults to one viewport ahead and half a viewport
 * behind only during scrolling so offscreen images are not prefetched on idle.
 * @param inlineMarkers presentation-only overlay markers anchored in each top-level block's
 *   flattened text; they are ignored when `blockContent` replaces the built-in renderer.
 * @param inlineMarkerContent composable content for [inlineMarkers], keyed by
 *   [TiptapInlineMarker.tag].
 * @param textAnchors caret geometry requests relative to each top-level block's flattened text;
 *   they are ignored when `blockContent` replaces the built-in renderer.
 * @param onTextAnchorsPositioned receives measured [TiptapTextAnchorRect]s in Compose root
 *   coordinates.
 * @param blockContent optional top-level block slot; receives the block and its filtered
 * decorations. When null, the built-in block renderer is used.
 */
@Composable
fun TiptapLazyDocumentContent(
    document: TiptapDocument,
    modifier: Modifier = Modifier,
    style: TiptapDocumentStyle = rememberTiptapDocumentStyle(),
    decorations: List<TiptapTextDecoration> = emptyList(),
    inlineMarkers: List<TiptapInlineMarker> = emptyList(),
    onLinkClick: ((String) -> Unit)? = null,
    onDecorationClick: ((String) -> Unit)? = null,
    onImageClick: ((TiptapImage) -> Unit)? = null,
    imageUrlResolver: ((String) -> String)? = null,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    cacheWindow: LazyLayoutCacheWindow =
        remember {
            LazyLayoutCacheWindow(
                aheadFraction = 1f,
                behindFraction = 0.5f,
                isNonScrollCachingEnabled = false,
            )
        },
    inlineMarkerContent: (@Composable (TiptapInlineMarker) -> Unit)? = null,
    textAnchors: List<TiptapTextAnchor> = emptyList(),
    onTextAnchorsPositioned: ((TiptapTextAnchorRect) -> Unit)? = null,
    blockContent: (@Composable (TiptapBlock, List<TiptapTextDecoration>) -> Unit)? = null,
) {
    val decorationsByBlock = remember(decorations) { decorations.groupBy { it.blockIndex } }
    val markersByBlock = remember(inlineMarkers) { inlineMarkers.groupBy { it.blockIndex } }
    val anchorsByBlock = remember(textAnchors) { textAnchors.groupBy { it.blockIndex } }
    val markerContent = rememberStableMarkerContent(inlineMarkerContent)
    val stableAnchorRect = rememberStableCallback(onTextAnchorsPositioned)
    val resolver = rememberTiptapImageUrlResolver(imageUrlResolver)
    val stableLinkClick = rememberStableCallback(onLinkClick)
    val stableDecorationClick = rememberStableCallback(onDecorationClick)
    val stableImageClick = rememberStableCallback(onImageClick)
    LazyColumn(
        modifier = modifier,
        state = state,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(style.spacing.blockSpacing),
        cacheWindow = cacheWindow,
    ) {
        itemsIndexed(
            items = document.blocks,
            key = { index, block ->
                block.blockId?.takeIf { it.isNotBlank() }?.let { "block:$it" } ?: "index:$index"
            },
            contentType = { _, block -> block::class },
        ) { index, block ->
            val blockDecorations = decorationsByBlock[index].orEmpty()
            if (blockContent != null) {
                blockContent(block, blockDecorations)
            } else {
                TiptapBlockOverlaysHost(
                    markers = markersByBlock[index].orEmpty(),
                    markerContent = markerContent,
                    anchors = anchorsByBlock[index].orEmpty(),
                    onAnchorRect = stableAnchorRect,
                ) {
                    TiptapBlockRenderer(
                        block = block,
                        blockOffset = 0,
                        style = style,
                        decorations = blockDecorations,
                        onLinkClick = stableLinkClick,
                        onDecorationClick = stableDecorationClick,
                        onImageClick = stableImageClick,
                        imageUrlResolver = resolver,
                    )
                }
            }
        }
    }
}

/**
 * Renders one block using the same primitives as [TiptapDocumentContent]. Useful for previews and
 * for an editor's block-level surface.
 *
 * @param inlineMarkers presentation-only overlay markers anchored in the block's flattened text;
 *   only markers whose [TiptapInlineMarker.blockIndex] matches [blockIndex] are composed.
 * @param inlineMarkerContent composable content for [inlineMarkers], keyed by
 *   [TiptapInlineMarker.tag].
 * @param textAnchors caret geometry requests relative to the block's flattened text; only
 *   anchors whose [TiptapTextAnchor.blockIndex] matches [blockIndex] are measured.
 * @param onTextAnchorsPositioned receives measured [TiptapTextAnchorRect]s in Compose root
 *   coordinates.
 */
@Composable
fun TiptapBlockContent(
    block: TiptapBlock,
    modifier: Modifier = Modifier,
    style: TiptapDocumentStyle = rememberTiptapDocumentStyle(),
    blockIndex: Int = 0,
    decorations: List<TiptapTextDecoration> = emptyList(),
    onLinkClick: ((String) -> Unit)? = null,
    onDecorationClick: ((String) -> Unit)? = null,
    onImageClick: ((TiptapImage) -> Unit)? = null,
    imageUrlResolver: ((String) -> String)? = null,
    inlineMarkers: List<TiptapInlineMarker> = emptyList(),
    inlineMarkerContent: (@Composable (TiptapInlineMarker) -> Unit)? = null,
    textAnchors: List<TiptapTextAnchor> = emptyList(),
    onTextAnchorsPositioned: ((TiptapTextAnchorRect) -> Unit)? = null,
) {
    val resolver = rememberTiptapImageUrlResolver(imageUrlResolver)
    val stableLinkClick = rememberStableCallback(onLinkClick)
    val stableDecorationClick = rememberStableCallback(onDecorationClick)
    val stableImageClick = rememberStableCallback(onImageClick)
    val stableAnchorRect = rememberStableCallback(onTextAnchorsPositioned)
    val markerContent = rememberStableMarkerContent(inlineMarkerContent)
    val filteredDecorations =
        remember(decorations, blockIndex) {
            decorations.filter { it.blockIndex == blockIndex }
        }
    val filteredMarkers =
        remember(inlineMarkers, blockIndex) {
            inlineMarkers.filter { it.blockIndex == blockIndex }
        }
    val filteredAnchors =
        remember(textAnchors, blockIndex) {
            textAnchors.filter { it.blockIndex == blockIndex }
        }
    Box(modifier) {
        TiptapBlockOverlaysHost(
            markers = filteredMarkers,
            markerContent = markerContent,
            anchors = filteredAnchors,
            onAnchorRect = stableAnchorRect,
        ) {
            TiptapBlockRenderer(
                block = block,
                blockOffset = 0,
                style = style,
                decorations = filteredDecorations,
                onLinkClick = stableLinkClick,
                onDecorationClick = stableDecorationClick,
                onImageClick = stableImageClick,
                imageUrlResolver = resolver,
            )
        }
    }
}

@Composable
private fun rememberTiptapImageUrlResolver(provided: ((String) -> String)?): (String) -> String {
    val baseUrl = LocalServerBaseUrl.current
    val latestProvided = rememberUpdatedState(provided)
    return remember(baseUrl) {
        { source ->
            latestProvided.value?.invoke(source) ?: resolveTiptapImageUrl(source, baseUrl)
        }
    }
}

private fun resolveTiptapImageUrl(
    source: String,
    baseUrl: String,
): String =
    if (source.startsWith("data:", ignoreCase = true)) {
        source
    } else {
        resolveMediaUrl(source, baseUrl) ?: source
    }

@Composable
private fun TiptapBlockRenderer(
    block: TiptapBlock,
    blockOffset: Int,
    style: TiptapDocumentStyle,
    decorations: List<TiptapTextDecoration>,
    onLinkClick: ((String) -> Unit)?,
    onDecorationClick: ((String) -> Unit)?,
    onImageClick: ((TiptapImage) -> Unit)?,
    imageUrlResolver: (String) -> String,
    strikeThroughParagraph: Boolean = false,
) {
    when (block) {
        is TiptapParagraph -> {
            TiptapParagraphView(
                block = block,
                blockOffset = blockOffset,
                style = style,
                decorations = decorations,
                onLinkClick = onLinkClick,
                onDecorationClick = onDecorationClick,
                strikeThroughParagraph = strikeThroughParagraph,
            )
        }

        is TiptapHeading -> {
            TiptapHeadingView(
                block = block,
                blockOffset = blockOffset,
                style = style,
                decorations = decorations,
                onLinkClick = onLinkClick,
                onDecorationClick = onDecorationClick,
            )
        }

        is TiptapBlockquote -> {
            TiptapBlockquoteView(
                block = block,
                blockOffset = blockOffset,
                style = style,
                decorations = decorations,
                onLinkClick = onLinkClick,
                onDecorationClick = onDecorationClick,
                onImageClick = onImageClick,
                imageUrlResolver = imageUrlResolver,
            )
        }

        is TiptapBulletList -> {
            TiptapBulletListView(
                block = block,
                blockOffset = blockOffset,
                style = style,
                decorations = decorations,
                onLinkClick = onLinkClick,
                onDecorationClick = onDecorationClick,
                onImageClick = onImageClick,
                imageUrlResolver = imageUrlResolver,
            )
        }

        is TiptapOrderedList -> {
            TiptapOrderedListView(
                block = block,
                blockOffset = blockOffset,
                style = style,
                decorations = decorations,
                onLinkClick = onLinkClick,
                onDecorationClick = onDecorationClick,
                onImageClick = onImageClick,
                imageUrlResolver = imageUrlResolver,
            )
        }

        is TiptapTaskList -> {
            TiptapTaskListView(
                block = block,
                blockOffset = blockOffset,
                style = style,
                decorations = decorations,
                onLinkClick = onLinkClick,
                onDecorationClick = onDecorationClick,
                onImageClick = onImageClick,
                imageUrlResolver = imageUrlResolver,
            )
        }

        is TiptapCodeBlock -> {
            TiptapCodeBlockView(
                block = block,
                blockOffset = blockOffset,
                style = style,
                decorations = decorations,
                onDecorationClick = onDecorationClick,
            )
        }

        is TiptapImage -> {
            TiptapImageView(
                image = block,
                style = style,
                imageUrlResolver = imageUrlResolver,
                onClick = onImageClick,
            )
        }

        is TiptapHorizontalRule -> {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .height(1.dp)
                        .background(style.colors.divider),
            )
        }
    }
}

@Composable
private fun TiptapLeafText(
    text: AnnotatedString,
    blockOffset: Int,
    style: TextStyle,
    modifier: Modifier = Modifier,
    softWrap: Boolean = true,
) {
    val layer = LocalTiptapBlockOverlays.current
    val textLength = text.length
    val markers =
        remember(layer.markers, blockOffset, textLength) {
            layer.markers.filter { it.anchorsLeaf(blockOffset, textLength) }
        }
    val anchors =
        remember(layer.anchors, blockOffset, textLength) {
            layer.anchors.filter { it.anchorsLeaf(blockOffset, textLength) }
        }
    // Keep the observed wrapper stable for every leaf: swapping between a bare BasicText and a
    // Box-wrapped tree would recreate the selectable and stale SelectionContainer anchors.
    TiptapObservedLeafText(
        text = text,
        blockOffset = blockOffset,
        markers = if (layer.markerContent != null) markers else emptyList(),
        markerContent = layer.markerContent,
        anchors = if (layer.onAnchorRect != null) anchors else emptyList(),
        onAnchorRect = layer.onAnchorRect,
        style = style,
        modifier = modifier,
        softWrap = softWrap,
    )
}

@Composable
private fun TiptapObservedLeafText(
    text: AnnotatedString,
    blockOffset: Int,
    markers: List<TiptapInlineMarker>,
    markerContent: (@Composable (TiptapInlineMarker) -> Unit)?,
    anchors: List<TiptapTextAnchor>,
    onAnchorRect: ((TiptapTextAnchorRect) -> Unit)?,
    style: TextStyle,
    modifier: Modifier,
    softWrap: Boolean,
) {
    val layoutState = remember { mutableStateOf<TextLayoutResult?>(null) }
    val onTextLayout =
        remember(layoutState) {
            { result: TextLayoutResult -> layoutState.value = result }
        }
    val observesCoordinates = anchors.isNotEmpty() && onAnchorRect != null
    val coordinatesState = remember { mutableStateOf<LayoutCoordinates?>(null) }
    val coordinatesGeneration = remember { mutableIntStateOf(0) }
    val boxModifier =
        remember(observesCoordinates) {
            if (observesCoordinates) {
                Modifier.onGloballyPositioned { coordinates ->
                    coordinatesState.value = coordinates
                    coordinatesGeneration.intValue += 1
                }
            } else {
                Modifier
            }
        }
    Box(modifier = boxModifier) {
        BasicText(
            text = text,
            modifier = modifier,
            style = style,
            onTextLayout = onTextLayout,
            softWrap = softWrap,
        )
        if (anchors.isNotEmpty() && onAnchorRect != null) {
            TiptapTextAnchorReporter(
                layoutState = layoutState,
                coordinatesState = coordinatesState,
                coordinatesGeneration = coordinatesGeneration,
                anchors = anchors,
                blockOffset = blockOffset,
                onAnchorRect = onAnchorRect,
            )
        }
        if (markers.isNotEmpty() && markerContent != null) {
            TiptapInlineMarkerOverlay(
                layoutState = layoutState,
                blockOffset = blockOffset,
                markers = markers,
                content = markerContent,
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}

@Composable
private fun TiptapTextAnchorReporter(
    layoutState: State<TextLayoutResult?>,
    coordinatesState: State<LayoutCoordinates?>,
    coordinatesGeneration: State<Int>,
    anchors: List<TiptapTextAnchor>,
    blockOffset: Int,
    onAnchorRect: (TiptapTextAnchorRect) -> Unit,
) {
    val layout = layoutState.value ?: return
    val coordinates = coordinatesState.value ?: return
    val generation = coordinatesGeneration.value
    if (!coordinates.isAttached) return
    LaunchedEffect(layout, coordinates, generation, anchors, blockOffset, onAnchorRect) {
        val textLength = layout.layoutInput.text.length
        anchors.forEach { anchor ->
            val localOffset = (anchor.offset - blockOffset).coerceIn(0, textLength)
            val cursor = layout.getCursorRect(localOffset)
            val topLeft = coordinates.localToRoot(Offset(cursor.left, cursor.top))
            onAnchorRect(
                TiptapTextAnchorRect(
                    tag = anchor.tag,
                    rect =
                        Rect(
                            left = topLeft.x,
                            top = topLeft.y,
                            right = topLeft.x + cursor.width,
                            bottom = topLeft.y + cursor.height,
                        ),
                ),
            )
        }
    }
}

@Composable
private fun TiptapInlineMarkerOverlay(
    layoutState: State<TextLayoutResult?>,
    blockOffset: Int,
    markers: List<TiptapInlineMarker>,
    content: @Composable (TiptapInlineMarker) -> Unit,
    modifier: Modifier = Modifier,
) {
    val layout = layoutState.value ?: return
    Layout(
        modifier = modifier,
        content = {
            markers.forEach { marker ->
                key(marker.tag) { content(marker) }
            }
        },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val placeables = measurables.map { it.measure(Constraints(maxWidth = width, maxHeight = height)) }
        val textLength = layout.layoutInput.text.length
        val gapPx = 1.dp.roundToPx()
        val isLtr = layoutDirection == LayoutDirection.Ltr
        val anchorAdvances = mutableMapOf<Int, Int>()
        val gutterRanges = mutableListOf<IntRange>()
        layout(width, height) {
            markers.forEachIndexed { index, marker ->
                val placeable = placeables[index]
                val localOffset = (marker.offset - blockOffset).coerceIn(0, textLength)
                val cursor = layout.getCursorRect(localOffset)
                val line = layout.getLineForOffset(localOffset)
                val lineEnd = layout.getLineEnd(line, visibleEnd = true)
                val advance = anchorAdvances[localOffset] ?: 0
                val rawX =
                    if (isLtr) {
                        cursor.left + gapPx + advance
                    } else {
                        cursor.left - placeable.width - gapPx - advance
                    }
                val fitsInline =
                    localOffset >= lineEnd &&
                        if (isLtr) rawX + placeable.width <= width else rawX >= 0f
                val maxTop = (height - placeable.height).coerceAtLeast(0)
                val x: Int
                val y: Int
                if (fitsInline) {
                    anchorAdvances[localOffset] = advance + placeable.width
                    x = rawX.roundToInt().coerceIn(0, (width - placeable.width).coerceAtLeast(0))
                    y = cursor.top.roundToInt().coerceIn(0, maxTop)
                } else {
                    // Text follows the marker or the line has no room left; use the right gutter
                    // so the icon never covers article text.
                    x = width
                    var top =
                        (cursor.top + (cursor.height - placeable.height) / 2f)
                            .roundToInt()
                            .coerceAtLeast(0)
                    while (true) {
                        val covering =
                            gutterRanges.filter {
                                top <= it.last && top + placeable.height - 1 >= it.first
                            }
                        if (covering.isEmpty()) break
                        top = covering.maxOf { it.last } + 1
                    }
                    gutterRanges += top..(top + placeable.height - 1)
                    y = top
                }
                placeable.place(x, y)
            }
        }
    }
}

private fun TiptapInlineMarker.anchorsLeaf(
    blockOffset: Int,
    textLength: Int,
): Boolean {
    if (offset > blockOffset) return offset <= blockOffset + textLength
    return offset == 0 && blockOffset == 0 && textLength > 0
}

private fun TiptapTextAnchor.anchorsLeaf(
    blockOffset: Int,
    textLength: Int,
): Boolean {
    if (textLength <= 0) return false
    val leafEnd = blockOffset + textLength
    return when (affinity) {
        TiptapTextAnchorAffinity.Leading -> {
            offset >= blockOffset && offset < leafEnd
        }

        TiptapTextAnchorAffinity.Trailing -> {
            if (offset > blockOffset) offset <= leafEnd else offset == 0 && blockOffset == 0
        }
    }
}

@Composable
private fun TiptapParagraphView(
    block: TiptapParagraph,
    blockOffset: Int,
    style: TiptapDocumentStyle,
    decorations: List<TiptapTextDecoration>,
    onLinkClick: ((String) -> Unit)?,
    onDecorationClick: ((String) -> Unit)?,
    strikeThroughParagraph: Boolean = false,
) {
    val annotated =
        remember(block.content, blockOffset, style, decorations, onLinkClick, onDecorationClick) {
            buildTiptapAnnotatedString(
                content = block.content,
                style = style,
                blockOffset = blockOffset,
                decorations = decorations,
                onLinkClick = onLinkClick,
                onDecorationClick = onDecorationClick,
            )
        }
    val textStyle =
        remember(style, block.textAlign, strikeThroughParagraph) {
            style.body
                .withContentColor(style.colors.content)
                .withBlockAlignment(block.textAlign)
                .let { if (strikeThroughParagraph) it.copy(textDecoration = TextDecoration.LineThrough) else it }
        }
    TiptapLeafText(
        text = annotated,
        blockOffset = blockOffset,
        modifier =
            Modifier
                .fillMaxWidth()
                .let { if (strikeThroughParagraph) it.graphicsLayer(alpha = 0.5f) else it },
        style = textStyle,
    )
}

@Composable
private fun TiptapHeadingView(
    block: TiptapHeading,
    blockOffset: Int,
    style: TiptapDocumentStyle,
    decorations: List<TiptapTextDecoration>,
    onLinkClick: ((String) -> Unit)?,
    onDecorationClick: ((String) -> Unit)?,
) {
    val annotated =
        remember(block.content, blockOffset, style, decorations, onLinkClick, onDecorationClick) {
            buildTiptapAnnotatedString(
                content = block.content,
                style = style,
                blockOffset = blockOffset,
                decorations = decorations,
                onLinkClick = onLinkClick,
                onDecorationClick = onDecorationClick,
            )
        }
    val textStyle =
        remember(style, block.level, block.textAlign) {
            style
                .heading(block.level)
                .withContentColor(style.colors.content)
                .withBlockAlignment(block.textAlign)
        }
    TiptapLeafText(
        text = annotated,
        blockOffset = blockOffset,
        modifier =
            Modifier
                .fillMaxWidth()
                .semantics { heading() },
        style = textStyle,
    )
}

@Composable
private fun TiptapBlockquoteView(
    block: TiptapBlockquote,
    blockOffset: Int,
    style: TiptapDocumentStyle,
    decorations: List<TiptapTextDecoration>,
    onLinkClick: ((String) -> Unit)?,
    onDecorationClick: ((String) -> Unit)?,
    onImageClick: ((TiptapImage) -> Unit)?,
    imageUrlResolver: (String) -> String,
) {
    val childOffsets = remember(block.content, blockOffset) { childBlockOffsets(block.content, blockOffset) }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .drawBehind {
                    val barWidth = style.spacing.quoteBarWidth.toPx()
                    val barLeft = if (layoutDirection == LayoutDirection.Rtl) size.width - barWidth else 0f
                    drawRoundRect(
                        color = style.colors.quoteBar,
                        topLeft = Offset(barLeft, 0f),
                        size = Size(barWidth, size.height),
                        cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
                    )
                }.padding(start = style.spacing.quoteBarWidth + style.spacing.quoteGap),
        verticalArrangement = Arrangement.spacedBy(style.spacing.nestedBlockSpacing),
    ) {
        block.content.forEachIndexed { index, child ->
            key(index) {
                TiptapBlockRenderer(
                    block = child,
                    blockOffset = childOffsets[index],
                    style = style,
                    decorations = decorations,
                    onLinkClick = onLinkClick,
                    onDecorationClick = onDecorationClick,
                    onImageClick = onImageClick,
                    imageUrlResolver = imageUrlResolver,
                )
            }
        }
    }
}

@Composable
private fun TiptapBulletListView(
    block: TiptapBulletList,
    blockOffset: Int,
    style: TiptapDocumentStyle,
    decorations: List<TiptapTextDecoration>,
    onLinkClick: ((String) -> Unit)?,
    onDecorationClick: ((String) -> Unit)?,
    onImageClick: ((TiptapImage) -> Unit)?,
    imageUrlResolver: (String) -> String,
) {
    val itemOffsets = remember(block.items, blockOffset) { listItemOffsets(block.items, blockOffset) }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(style.list.itemSpacing),
    ) {
        block.items.forEachIndexed { index, item ->
            key(index) {
                TiptapListItemView(
                    marker = style.list.bullet,
                    item = item,
                    blockOffset = itemOffsets[index],
                    style = style,
                    decorations = decorations,
                    onLinkClick = onLinkClick,
                    onDecorationClick = onDecorationClick,
                    onImageClick = onImageClick,
                    imageUrlResolver = imageUrlResolver,
                )
            }
        }
    }
}

@Composable
private fun TiptapOrderedListView(
    block: TiptapOrderedList,
    blockOffset: Int,
    style: TiptapDocumentStyle,
    decorations: List<TiptapTextDecoration>,
    onLinkClick: ((String) -> Unit)?,
    onDecorationClick: ((String) -> Unit)?,
    onImageClick: ((TiptapImage) -> Unit)?,
    imageUrlResolver: (String) -> String,
) {
    val itemOffsets = remember(block.items, blockOffset) { listItemOffsets(block.items, blockOffset) }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(style.list.itemSpacing),
    ) {
        block.items.forEachIndexed { index, item ->
            key(index) {
                TiptapListItemView(
                    marker = formatOrderedListMarker(index, block.start, block.type),
                    item = item,
                    blockOffset = itemOffsets[index],
                    style = style,
                    decorations = decorations,
                    onLinkClick = onLinkClick,
                    onDecorationClick = onDecorationClick,
                    onImageClick = onImageClick,
                    imageUrlResolver = imageUrlResolver,
                )
            }
        }
    }
}

@Composable
private fun TiptapListItemView(
    marker: String,
    item: TiptapListItem,
    blockOffset: Int,
    style: TiptapDocumentStyle,
    decorations: List<TiptapTextDecoration>,
    onLinkClick: ((String) -> Unit)?,
    onDecorationClick: ((String) -> Unit)?,
    onImageClick: ((TiptapImage) -> Unit)?,
    imageUrlResolver: (String) -> String,
) {
    val childOffsets = remember(item.content, blockOffset) { childBlockOffsets(item.content, blockOffset) }
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Box(
            modifier =
                Modifier
                    .defaultMinSize(minWidth = style.list.markerMinWidth)
                    .padding(end = style.list.markerGap),
        ) {
            DisableSelection {
                BasicText(
                    text = marker,
                    style = style.list.markerStyle.withContentColor(style.colors.muted),
                    softWrap = false,
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(style.spacing.nestedBlockSpacing),
        ) {
            item.content.forEachIndexed { index, child ->
                key(index) {
                    TiptapBlockRenderer(
                        block = child,
                        blockOffset = childOffsets[index],
                        style = style,
                        decorations = decorations,
                        onLinkClick = onLinkClick,
                        onDecorationClick = onDecorationClick,
                        onImageClick = onImageClick,
                        imageUrlResolver = imageUrlResolver,
                    )
                }
            }
        }
    }
}

@Composable
private fun TiptapTaskListView(
    block: TiptapTaskList,
    blockOffset: Int,
    style: TiptapDocumentStyle,
    decorations: List<TiptapTextDecoration>,
    onLinkClick: ((String) -> Unit)?,
    onDecorationClick: ((String) -> Unit)?,
    onImageClick: ((TiptapImage) -> Unit)?,
    imageUrlResolver: (String) -> String,
) {
    val itemOffsets = remember(block.items, blockOffset) { taskItemOffsets(block.items, blockOffset) }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(style.list.itemSpacing),
    ) {
        block.items.forEachIndexed { index, item ->
            key(index) {
                TiptapTaskItemView(
                    item = item,
                    blockOffset = itemOffsets[index],
                    style = style,
                    decorations = decorations,
                    onLinkClick = onLinkClick,
                    onDecorationClick = onDecorationClick,
                    onImageClick = onImageClick,
                    imageUrlResolver = imageUrlResolver,
                )
            }
        }
    }
}

@Composable
private fun TiptapTaskItemView(
    item: TiptapTaskItem,
    blockOffset: Int,
    style: TiptapDocumentStyle,
    decorations: List<TiptapTextDecoration>,
    onLinkClick: ((String) -> Unit)?,
    onDecorationClick: ((String) -> Unit)?,
    onImageClick: ((TiptapImage) -> Unit)?,
    imageUrlResolver: (String) -> String,
) {
    val childOffsets = remember(item.content, blockOffset) { childBlockOffsets(item.content, blockOffset) }
    val density = LocalDensity.current
    val checkboxTopPadding =
        remember(style.body, style.list.taskCheckboxSize, style.list.taskCheckboxTopPadding, density) {
            val lineHeight = style.body.resolvedLineHeight()
            val centered =
                if (lineHeight.isSp) {
                    with(density) {
                        ((lineHeight.toDp() - style.list.taskCheckboxSize) / 2).coerceAtLeast(0.dp)
                    }
                } else {
                    0.dp
                }
            centered + style.list.taskCheckboxTopPadding
        }
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        TiptapTaskCheckbox(
            checked = item.checked,
            style = style,
            modifier =
                Modifier
                    .padding(top = checkboxTopPadding)
                    .padding(end = style.list.taskCheckboxGap),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(style.spacing.nestedBlockSpacing),
        ) {
            item.content.forEachIndexed { index, child ->
                key(index) {
                    TiptapBlockRenderer(
                        block = child,
                        blockOffset = childOffsets[index],
                        style = style,
                        decorations = decorations,
                        onLinkClick = onLinkClick,
                        onDecorationClick = onDecorationClick,
                        onImageClick = onImageClick,
                        imageUrlResolver = imageUrlResolver,
                        strikeThroughParagraph = item.checked && child is TiptapParagraph,
                    )
                }
            }
        }
    }
}

@Composable
private fun TiptapTaskCheckbox(
    checked: Boolean,
    style: TiptapDocumentStyle,
    modifier: Modifier = Modifier,
) {
    Canvas(
        modifier =
            modifier
                .size(style.list.taskCheckboxSize)
                .semantics {
                    role = Role.Checkbox
                    toggleableState = ToggleableState(checked)
                },
    ) {
        val strokeWidth = 1.5.dp.toPx()
        val inset = strokeWidth / 2f
        val width = size.width - strokeWidth
        val height = size.height - strokeWidth
        val corner = CornerRadius(style.list.taskCheckboxCornerRadius.toPx(), style.list.taskCheckboxCornerRadius.toPx())
        if (checked) {
            drawRoundRect(
                color = style.colors.accent,
                topLeft = Offset(inset, inset),
                size = Size(width, height),
                cornerRadius = corner,
            )
            val check =
                Path().apply {
                    moveTo(size.width * 0.24f, size.height * 0.52f)
                    lineTo(size.width * 0.43f, size.height * 0.7f)
                    lineTo(size.width * 0.77f, size.height * 0.31f)
                }
            drawPath(
                path = check,
                color = style.colors.onAccent,
                style =
                    Stroke(
                        width = strokeWidth * 1.35f,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
            )
        } else {
            drawRoundRect(
                color = style.colors.muted.copy(alpha = 0.62f),
                topLeft = Offset(inset, inset),
                size = Size(width, height),
                cornerRadius = corner,
                style = Stroke(width = strokeWidth),
            )
        }
    }
}

@Composable
private fun TiptapCodeBlockView(
    block: TiptapCodeBlock,
    blockOffset: Int,
    style: TiptapDocumentStyle,
    decorations: List<TiptapTextDecoration>,
    onDecorationClick: ((String) -> Unit)?,
) {
    val tokenCache = remember { TiptapCodeTokenCache() }
    val language = block.language?.takeIf { it.isNotBlank() }
    val highlightColors = style.codeBlock.highlightColors
    val highlightStyles =
        remember(block.text, language, highlightColors) {
            tokenCache.tokenize(block.text, language).map { token ->
                AnnotatedString.Range(
                    highlightColors.spanStyle(token.kind),
                    token.start,
                    token.endExclusive,
                )
            }
        }
    val showHeader = (style.codeBlock.showLanguage && language != null) || style.codeBlock.showCopyButton
    val shape = RoundedCornerShape(style.codeBlock.cornerRadius)
    val code =
        remember(block.text, blockOffset, decorations, onDecorationClick, highlightStyles) {
            buildTiptapDecoratedString(
                text = block.text,
                blockOffset = blockOffset,
                decorations = decorations,
                onDecorationClick = onDecorationClick,
                spanStyles = highlightStyles,
            )
        }
    // Code always reads left to right, so the language and copy action keep their usual corners.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(style.codeBlock.background)
                    .border(1.dp, style.codeBlock.borderColor, shape)
                    .padding(style.codeBlock.contentPadding),
        ) {
            if (showHeader) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(bottom = style.codeBlock.headerSpacing),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        if (style.codeBlock.showLanguage && language != null) {
                            DisableSelection {
                                BasicText(
                                    text = language,
                                    style = style.codeBlock.languageStyle.withContentColor(style.colors.muted),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    if (style.codeBlock.showCopyButton) {
                        TiptapCodeCopyButton(code = block.text, style = style)
                    }
                }
            }
            Box(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                TiptapLeafText(
                    text = code,
                    blockOffset = blockOffset,
                    style = style.codeBlock.textStyle.withContentColor(style.colors.codeBlockForeground),
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun TiptapCodeCopyButton(
    code: String,
    style: TiptapDocumentStyle,
) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val strings = LocalStrings.current
    var copied by remember(code) { mutableStateOf(false) }
    LaunchedEffect(copied, code) {
        if (copied) {
            delay(1600)
            copied = false
        }
    }
    val colors = style.colors
    val description = if (copied) strings.copied else strings.copy
    Box(
        modifier =
            Modifier
                .size(style.codeBlock.actionSize)
                .clip(RoundedCornerShape(style.codeBlock.actionCornerRadius))
                .background(if (copied) colors.accent.copy(alpha = 0.14f) else colors.codeActionBackground)
                .clickable(role = Role.Button, onClickLabel = description) {
                    scope.launch {
                        try {
                            clipboard.setPlainText(code)
                            copied = true
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Exception) {
                            // Clipboard unavailable: keep the action silent.
                        }
                    }
                }.semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
            contentDescription = null,
            tint = if (copied) colors.codeActionCopiedForeground else colors.codeActionForeground,
            modifier = Modifier.size(style.codeBlock.actionIconSize),
        )
    }
}

@Composable
private fun TiptapImageView(
    image: TiptapImage,
    style: TiptapDocumentStyle,
    imageUrlResolver: (String) -> String,
    onClick: ((TiptapImage) -> Unit)?,
) {
    val resolvedUrl = remember(image.src, imageUrlResolver) { imageUrlResolver(image.src) }
    val declaredRatio = remember(image.width, image.height) { imageAspectRatio(image.width, image.height) }
    var aspectRatio by remember(image.src, resolvedUrl) { mutableStateOf(declaredRatio ?: DEFAULT_IMAGE_ASPECT_RATIO) }
    var failed by remember(image.src, resolvedUrl) { mutableStateOf(false) }
    val shape = RoundedCornerShape(style.imageCornerRadius)
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .aspectRatio(aspectRatio)
                .clip(shape)
                .background(style.colors.imagePlaceholder)
                .then(
                    if (onClick != null) {
                        Modifier.clickable { onClick(image) }
                    } else {
                        Modifier
                    },
                ),
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = resolvedUrl,
            contentDescription = image.alt,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit,
            onState = { state ->
                when (state) {
                    is AsyncImagePainter.State.Success -> {
                        failed = false
                        val intrinsic = state.painter.intrinsicSize
                        if (declaredRatio == null && intrinsic.isSpecified && intrinsic.width > 0f && intrinsic.height > 0f) {
                            aspectRatio = intrinsic.width / intrinsic.height
                        }
                    }

                    is AsyncImagePainter.State.Error -> {
                        failed = true
                    }

                    else -> {
                        Unit
                    }
                }
            },
        )
        if (failed) {
            DisableSelection {
                BasicText(
                    text = image.alt?.takeIf { it.isNotBlank() } ?: LocalStrings.current.imageLoadFailed,
                    modifier = Modifier.padding(16.dp),
                    style =
                        style.body.copy(
                            color = style.colors.muted,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                        ),
                )
            }
        }
    }
}

private fun TextStyle.withContentColor(fallback: Color): TextStyle = if (color == Color.Unspecified) copy(color = fallback) else this

private fun TextStyle.withBlockAlignment(alignment: TiptapTextAlign?): TextStyle =
    alignment?.toTextAlign()?.let { copy(textAlign = it) } ?: this

private fun TiptapTextAlign.toTextAlign(): TextAlign =
    when (this) {
        TiptapTextAlign.LEFT -> TextAlign.Left
        TiptapTextAlign.CENTER -> TextAlign.Center
        TiptapTextAlign.RIGHT -> TextAlign.Right
        TiptapTextAlign.JUSTIFY -> TextAlign.Justify
    }

private fun childBlockOffsets(
    blocks: List<TiptapBlock>,
    start: Int,
): List<Int> {
    var cursor = start
    return blocks.map { block ->
        val offset = cursor
        cursor += block.flattenedText().length
        offset
    }
}

private fun listItemOffsets(
    items: List<TiptapListItem>,
    start: Int,
): List<Int> {
    var cursor = start
    return items.map { item ->
        val offset = cursor
        cursor += item.content.sumOf { it.flattenedText().length }
        offset
    }
}

private fun taskItemOffsets(
    items: List<TiptapTaskItem>,
    start: Int,
): List<Int> {
    var cursor = start
    return items.map { item ->
        val offset = cursor
        cursor += item.content.sumOf { it.flattenedText().length }
        offset
    }
}

/**
 * Formats an ordered-list marker using the HTML type attribute values Tiptap persists.
 */
internal fun formatOrderedListMarker(
    index: Int,
    start: Int,
    type: String?,
): String {
    val number = start + index
    val marker =
        when (type) {
            "a", "lower-alpha", "lower-latin" -> alphaMarker(number)?.lowercase()
            "A", "upper-alpha", "upper-latin" -> alphaMarker(number)?.uppercase()
            "i", "lower-roman" -> romanMarker(number)?.lowercase()
            "I", "upper-roman" -> romanMarker(number)?.uppercase()
            else -> null
        }
    return "${marker ?: number}."
}

private fun alphaMarker(number: Int): String? {
    if (number <= 0) return null
    val letters = StringBuilder()
    var remaining = number
    while (remaining > 0) {
        val index = (remaining - 1) % 26
        letters.append(('a' + index))
        remaining = (remaining - 1) / 26
    }
    return letters.reverse().toString()
}

private fun romanMarker(number: Int): String? {
    if (number !in 1..3999) return null
    val values = intArrayOf(1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1)
    val symbols = arrayOf("m", "cm", "d", "cd", "c", "xc", "l", "xl", "x", "ix", "v", "iv", "i")
    val builder = StringBuilder()
    var remaining = number
    for (index in values.indices) {
        while (remaining >= values[index]) {
            builder.append(symbols[index])
            remaining -= values[index]
        }
    }
    return builder.toString()
}

private fun imageAspectRatio(
    width: JsonPrimitive?,
    height: JsonPrimitive?,
): Float? {
    val widthValue = parseImageDimension(width) ?: return null
    val heightValue = parseImageDimension(height) ?: return null
    if (widthValue <= 0f || heightValue <= 0f) return null
    return widthValue / heightValue
}

private fun parseImageDimension(value: JsonPrimitive?): Float? =
    value
        ?.content
        ?.trim()
        ?.lowercase()
        ?.removeSuffix("px")
        ?.toFloatOrNull()

private const val DEFAULT_IMAGE_ASPECT_RATIO = 16f / 9f
