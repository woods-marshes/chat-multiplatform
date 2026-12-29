package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.document.TiptapCodeToken
import com.github.woodsmarshes.chat.core.document.TiptapCodeTokenCache
import com.github.woodsmarshes.chat.core.document.TiptapImage
import com.github.woodsmarshes.chat.core.document.TiptapMark
import com.github.woodsmarshes.chat.core.document.editor.EditorClipboardContent
import com.github.woodsmarshes.chat.core.document.editor.TiptapEditorState
import com.github.woodsmarshes.chat.core.document.editor.linkAtCharacterOffset
import com.github.woodsmarshes.chat.core.document.editor.toggleTaskItemCheckedAt
import com.github.woodsmarshes.chat.core.document.ui.TiptapDocumentLineHeightStyle
import com.github.woodsmarshes.chat.core.document.ui.TiptapDocumentStyle
import com.github.woodsmarshes.chat.core.document.ui.rememberTiptapDocumentStyle
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.input.key.isAltPressed as keyIsAltPressed
import androidx.compose.ui.input.key.isCtrlPressed as keyIsCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed as keyIsMetaPressed
import androidx.compose.ui.input.key.isShiftPressed as keyIsShiftPressed

/** Remembers a binding for [engine] and starts its state observers. */
@Composable
fun rememberTiptapEditorBinding(engine: TiptapEditorState): TiptapEditorBinding {
    val binding = remember(engine) { TiptapEditorBinding(engine) }
    DisposableEffect(binding) {
        onDispose { binding.dispose() }
    }
    LaunchedEffect(binding) {
        binding.observeStateChanges()
    }
    return binding
}

/** Observable holder for the latest measured text layout. */
@Stable
internal class EditorLayoutHolder {
    var layout: TextLayoutResult? = null
        private set
    var version by mutableIntStateOf(0)
        private set

    fun update(result: TextLayoutResult?) {
        if (result == null || layout === result) return
        layout = result
        version++
    }
}

/**
 * Native Jetpack Compose editor surface backed by a single `BasicTextField(TextFieldState)`.
 *
 * The raw text buffer mirrors the engine's flattened document text at all times. Block spacing,
 * atomic block placeholders, and rich line/mark styling are projected only through the output
 * transformation and draw layer.
 */
@Composable
fun TiptapNativeEditor(
    binding: TiptapEditorBinding,
    modifier: Modifier = Modifier,
    style: TiptapDocumentStyle = rememberTiptapDocumentStyle(),
    readOnly: Boolean = false,
    placeholder: String? = null,
    scrollState: ScrollState = rememberScrollState(),
    remoteCursors: List<EditorRemoteCursor> = emptyList(),
    remoteCursorsProvider: (() -> List<EditorRemoteCursor>)? = null,
    clipboard: EditorClipboard? = null,
    focusRequester: FocusRequester? = null,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    onShortcutKeyEvent: ((KeyEvent) -> Boolean)? = null,
    onFocusChanged: ((Boolean) -> Unit)? = null,
    onLinkClick: ((TiptapMark.Link) -> Unit)? = null,
    geometry: EditorTextGeometry? = null,
    previewCursorOffset: Int? = null,
    reserveTrailingGutter: Boolean = true,
) {
    val currentShortcutKeyEvent = rememberUpdatedState(onShortcutKeyEvent)
    val currentOnLinkClick = rememberUpdatedState(onLinkClick)
    val strings = LocalStrings.current
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val platformClipboard = rememberEditorClipboard()
    val resolvedClipboard = clipboard ?: platformClipboard
    val clipboardScope = rememberCoroutineScope()
    val textMeasurer = rememberTextMeasurer(cacheSize = 64)
    val layoutHolder = remember { EditorLayoutHolder() }
    val verticalGoal = remember(binding) { EditorVerticalGoal() }
    val imageHeightsPx = remember { mutableStateMapOf<String, Int>() }
    val heightsSnapshot = imageHeightsPx.toMap()
    var copiedCodeBlockId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(copiedCodeBlockId) {
        if (copiedCodeBlockId != null) {
            delay(1_600L)
            copiedCodeBlockId = null
        }
    }
    val document = binding.document
    var viewportHeightPx by remember { mutableIntStateOf(0) }
    val markerTexts =
        remember(document.presentation.lines) {
            document.presentation.lines
                .mapNotNull { it.listMarker }
                .distinct()
        }
    val markerWidthsPx =
        remember(markerTexts, style.list.markerStyle, density, textMeasurer) {
            markerTexts.associateWith { marker ->
                textMeasurer
                    .measure(marker, style.list.markerStyle)
                    .size.width
                    .toFloat()
            }
        }
    val codeEndPaddingPx =
        with(density) {
            style.codeBlock.contentPadding
                .calculateRightPadding(LayoutDirection.Ltr)
                .toPx()
        }
    val textEndPadding =
        if (reserveTrailingGutter) {
            with(density) { (EDITOR_SCROLLBAR_GUTTER_DP.dp.toPx() + codeEndPaddingPx).toDp() }
        } else {
            0.dp
        }
    val codeTokenCache = remember { TiptapCodeTokenCache() }
    val codeTokens: (String, String?) -> List<TiptapCodeToken> =
        remember(codeTokenCache) { { code, language -> codeTokenCache.tokenize(code, language) } }
    DisposableEffect(codeTokenCache) {
        onDispose { codeTokenCache.clear() }
    }
    var editorCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var innerCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    // shortcut: the single BasicTextField wraps long code lines instead of horizontally scrolling;
    // upgrade to block-level editors if true per-code-block horizontal scrolling becomes required.
    val plan =
        remember(document, style, density, heightsSnapshot, markerWidthsPx, codeTokens) {
            buildEditorDisplayPlan(
                presentation = document.presentation,
                rawText = document.text,
                style = style,
                density = density,
                imageHeightsPx = heightsSnapshot,
                markerWidthsPx = markerWidthsPx,
                codeTokens = codeTokens,
            )
        }
    SideEffect {
        geometry?.editorCoordinates = editorCoordinates
        geometry?.innerCoordinates = innerCoordinates
        geometry?.layoutHolder = layoutHolder
        geometry?.plan = plan
        geometry?.scrollState = scrollState
    }
    val outputTransformation =
        rememberEditorOutputTransformation(
            binding = binding,
            plan = plan,
            style = style,
            density = density,
            imageHeightsPx = heightsSnapshot,
            markerWidthsPx = markerWidthsPx,
            codeTokens = codeTokens,
        )
    val currentPlan = rememberUpdatedState(plan)
    val currentStyle = rememberUpdatedState(style)
    val currentDensity = rememberUpdatedState(density)
    val currentLayoutDirection = rememberUpdatedState(layoutDirection)
    val currentMarkerWidthsPx = rememberUpdatedState(markerWidthsPx)
    val currentReadOnly = rememberUpdatedState(readOnly)
    val currentClipboard = rememberUpdatedState(resolvedClipboard)
    val remoteCursorLabelCache = remember(textMeasurer) { EditorRemoteCursorLabelCache() }
    val imageOverlayPlacements by remember(plan, style, density, markerWidthsPx, layoutHolder) {
        derivedStateOf {
            layoutHolder.version
            val layout = layoutHolder.layout ?: return@derivedStateOf emptyList()
            val textLength = layout.layoutInput.text.length
            if (textLength == 0) return@derivedStateOf emptyList()
            val gapPx = with(density) { 8.dp.toPx() }
            buildList {
                for (atom in plan.inFlowAtoms) {
                    if (atom.presentation.block !is TiptapImage) continue
                    val displayOffset = atom.displayOffset ?: continue
                    val visualLine = layout.getLineForOffset(displayOffset.coerceIn(0, textLength - 1))
                    val indentPx = editorAtomIndentPx(atom.presentation, density, style, markerWidthsPx)
                    add(
                        EditorImageOverlayPlacement(
                            atom = atom,
                            topPx = layout.getLineTop(visualLine) + gapPx,
                            indentPx = indentPx,
                            availableWidthPx = (layout.size.width.toFloat() - indentPx).coerceAtLeast(1f),
                        ),
                    )
                }
            }
        }
    }

    Box(
        modifier =
            modifier
                .onPlaced {
                    editorCoordinates = it
                    geometry?.editorCoordinates = it
                }.onSizeChanged { viewportHeightPx = it.height }
                .pointerInput(binding, scrollState, verticalGoal) {
                    awaitPointerEventScope {
                        var activePointerId: PointerId? = null
                        var activeTracker: EditorTapGestureTracker? = null
                        var activeTargetRect: Rect? = null
                        var activeTapAction: (() -> Unit)? = null
                        var activeDownUptimeMillis = 0L
                        var pendingLinkPointerId: PointerId? = null
                        var pendingLinkTracker: EditorTapGestureTracker? = null
                        var pendingLinkRawOffset: Int? = null
                        var pendingLinkMark: TiptapMark.Link? = null
                        var pendingLinkDownUptimeMillis = 0L

                        fun rootPositionOf(position: Offset): Offset? = editorCoordinates?.takeIf { it.isAttached }?.localToRoot(position)

                        fun layoutPositionOf(position: Offset): Offset? =
                            editorTextLayoutPositionOf(
                                position = position,
                                editor = editorCoordinates,
                                innerTextField = innerCoordinates,
                                scroll = editorTextLayoutScrollOffset(scrollState.value),
                            )
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val pendingLinkId = pendingLinkPointerId
                            if (pendingLinkId != null) {
                                val tracker = pendingLinkTracker
                                val change = event.changes.firstOrNull { it.id == pendingLinkId }
                                if (tracker == null) {
                                    pendingLinkPointerId = null
                                    pendingLinkTracker = null
                                    pendingLinkRawOffset = null
                                    pendingLinkMark = null
                                    continue
                                }
                                if (change == null) {
                                    if (event.changes.none { it.pressed }) {
                                        pendingLinkPointerId = null
                                        pendingLinkTracker = null
                                        pendingLinkRawOffset = null
                                        pendingLinkMark = null
                                    }
                                    continue
                                }
                                if (event.changes.any { it.id != pendingLinkId && it.pressed }) {
                                    tracker.cancel()
                                }
                                if (
                                    change.uptimeMillis - pendingLinkDownUptimeMillis >=
                                    viewConfiguration.longPressTimeoutMillis
                                ) {
                                    tracker.cancel()
                                }
                                if (change.pressed) {
                                    tracker.move(
                                        positionInRoot = rootPositionOf(change.position),
                                        positionLocal = change.position,
                                    )
                                } else {
                                    val triggered =
                                        tracker.finish(
                                            upInRoot = rootPositionOf(change.position),
                                            upLocal = change.position,
                                            upInsideTarget = true,
                                            upConsumed = false,
                                            upUptimeMillis = change.uptimeMillis,
                                        )
                                    val link = pendingLinkMark
                                    val rawOffset = pendingLinkRawOffset
                                    pendingLinkPointerId = null
                                    pendingLinkTracker = null
                                    pendingLinkRawOffset = null
                                    pendingLinkMark = null
                                    if (triggered && link != null && rawOffset != null) {
                                        binding.performCommand { setSelection(rawOffset, rawOffset) }
                                        currentOnLinkClick.value?.invoke(link)
                                    }
                                }
                                continue
                            }
                            val pointerId = activePointerId
                            if (pointerId == null) {
                                val down =
                                    event.changes.firstOrNull { !it.previousPressed && it.pressed }
                                        ?: continue
                                verticalGoal.reset()
                                if (event.changes.any { it !== down && it.pressed }) continue
                                val layout = layoutHolder.layout ?: continue
                                val pressPlan = currentPlan.value
                                val pressStyle = currentStyle.value
                                val pressDensity = currentDensity.value
                                val pressLayoutDirection = currentLayoutDirection.value
                                val pressMarkerWidthsPx = currentMarkerWidthsPx.value
                                val pressReadOnly = currentReadOnly.value
                                val geometry =
                                    collectEditorDecorationGeometry(
                                        plan = pressPlan,
                                        layout = layout,
                                        style = pressStyle,
                                        density = pressDensity,
                                        layoutDirection = pressLayoutDirection,
                                        markerWidthsPx = pressMarkerWidthsPx,
                                    )
                                val pointerLayoutPosition = layoutPositionOf(down.position) ?: continue
                                val copyTarget =
                                    geometry.codeCopyButtons.firstOrNull { target ->
                                        target.rect.containsPoint(pointerLayoutPosition)
                                    }
                                val checkboxTarget =
                                    if (copyTarget == null && !pressReadOnly) {
                                        geometry.checkboxes.firstOrNull { box ->
                                            pointerLayoutPosition.x in box.left..(box.left + box.size) &&
                                                pointerLayoutPosition.y in box.top..(box.top + box.size)
                                        }
                                    } else {
                                        null
                                    }
                                if (copyTarget == null && checkboxTarget == null) {
                                    if (!pressReadOnly && currentOnLinkClick.value != null) {
                                        val linkTracker =
                                            EditorTapGestureTracker(
                                                touchSlop = viewConfiguration.touchSlop,
                                                longPressTimeoutMillis = viewConfiguration.longPressTimeoutMillis,
                                            )
                                        linkTracker.begin(
                                            primaryPress =
                                                down.type != PointerType.Mouse ||
                                                    event.buttons.isPrimaryPressed,
                                            shiftPressed = event.keyboardModifiers.isShiftPressed,
                                            stoppedByScroll =
                                                down.isConsumed || scrollState.isScrollInProgress,
                                            downInRoot = rootPositionOf(down.position),
                                            downLocal = down.position,
                                            uptimeMillis = down.uptimeMillis,
                                        )
                                        if (linkTracker.isTapCandidateSoFar) {
                                            val hit =
                                                findEditorLinkHit(
                                                    layout = layout,
                                                    plan = pressPlan,
                                                    position = pointerLayoutPosition,
                                                    engine = binding.engine,
                                                )
                                            if (hit != null) {
                                                pendingLinkPointerId = down.id
                                                pendingLinkTracker = linkTracker
                                                pendingLinkRawOffset = hit.rawOffset
                                                pendingLinkMark = hit.link
                                                pendingLinkDownUptimeMillis = down.uptimeMillis
                                            }
                                        }
                                    }
                                    continue
                                }
                                val tracker =
                                    EditorTapGestureTracker(
                                        touchSlop = viewConfiguration.touchSlop,
                                        longPressTimeoutMillis = viewConfiguration.longPressTimeoutMillis,
                                    )
                                tracker.begin(
                                    primaryPress =
                                        down.type != PointerType.Mouse ||
                                            event.buttons.isPrimaryPressed,
                                    shiftPressed = event.keyboardModifiers.isShiftPressed,
                                    stoppedByScroll =
                                        down.isConsumed || scrollState.isScrollInProgress,
                                    downInRoot = rootPositionOf(down.position),
                                    downLocal = down.position,
                                    uptimeMillis = down.uptimeMillis,
                                )
                                if (!tracker.isTapCandidateSoFar) continue
                                val targetRect: Rect
                                val tapAction: () -> Unit
                                if (copyTarget != null) {
                                    targetRect = copyTarget.rect
                                    tapAction = {
                                        clipboardScope.launch {
                                            currentClipboard.value.write(
                                                EditorClipboardContent(plainText = copyTarget.text),
                                            )
                                            copiedCodeBlockId = copyTarget.blockId
                                        }
                                    }
                                } else {
                                    val box = checkboxTarget ?: continue
                                    targetRect =
                                        Rect(
                                            left = box.left,
                                            top = box.top,
                                            right = box.left + box.size,
                                            bottom = box.top + box.size,
                                        )
                                    tapAction = {
                                        binding.performCommand {
                                            toggleTaskItemCheckedAt(box.lineIndex)
                                        }
                                    }
                                }
                                activePointerId = down.id
                                activeTracker = tracker
                                activeTargetRect = targetRect
                                activeTapAction = tapAction
                                activeDownUptimeMillis = down.uptimeMillis
                                down.consume()
                            } else {
                                val activeChange = event.changes.firstOrNull { it.id == pointerId }
                                val tracker = activeTracker ?: continue
                                if (activeChange == null) {
                                    if (event.changes.none { it.pressed }) {
                                        activePointerId = null
                                        activeTracker = null
                                        activeTargetRect = null
                                        activeTapAction = null
                                    }
                                    continue
                                }
                                if (event.changes.any { it.id != pointerId && it.pressed }) {
                                    tracker.cancel()
                                }
                                if (activeChange.isConsumed || scrollState.isScrollInProgress) {
                                    tracker.cancel()
                                }
                                if (
                                    activeChange.uptimeMillis - activeDownUptimeMillis >=
                                    viewConfiguration.longPressTimeoutMillis
                                ) {
                                    tracker.cancel()
                                }
                                if (activeChange.pressed) {
                                    tracker.move(
                                        positionInRoot = rootPositionOf(activeChange.position),
                                        positionLocal = activeChange.position,
                                    )
                                } else {
                                    val upLayout = layoutPositionOf(activeChange.position)
                                    val targetRect = activeTargetRect
                                    val upInside =
                                        upLayout != null &&
                                            targetRect != null &&
                                            targetRect.containsPoint(upLayout)
                                    val triggered =
                                        tracker.finish(
                                            upInRoot = rootPositionOf(activeChange.position),
                                            upLocal = activeChange.position,
                                            upInsideTarget = upInside,
                                            upConsumed = activeChange.isConsumed,
                                            upUptimeMillis = activeChange.uptimeMillis,
                                        )
                                    if (triggered) {
                                        activeChange.consume()
                                        activeTapAction?.invoke()
                                    }
                                    activePointerId = null
                                    activeTracker = null
                                    activeTargetRect = null
                                    activeTapAction = null
                                }
                            }
                        }
                    }
                },
    ) {
        if (placeholder != null && document.length == 0) {
            Text(
                text = placeholder,
                style =
                    style.body.copy(
                        color = style.colors.muted,
                        lineHeightStyle = style.body.lineHeightStyle ?: TiptapDocumentLineHeightStyle,
                    ),
            )
        }
        BasicTextField(
            state = binding.state,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .then(
                        if (focusRequester != null) {
                            Modifier.focusRequester(focusRequester)
                        } else {
                            Modifier
                        },
                    ).then(
                        if (onFocusChanged != null) {
                            Modifier.onFocusChanged { onFocusChanged(it.isFocused) }
                        } else {
                            Modifier
                        },
                    ).onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown) {
                            binding.clearSuppressedTypedCharacter()
                        }
                        if (currentShortcutKeyEvent.value?.invoke(event) == true) {
                            altDigitCharacter(event)?.let(binding::suppressNextTypedCharacter)
                            true
                        } else if (
                            handleEditorArrowKeyEvent(
                                binding = binding,
                                event = event,
                                plan = plan,
                                layout = layoutHolder.layout,
                                verticalGoal = verticalGoal,
                            )
                        ) {
                            true
                        } else {
                            verticalGoal.reset()
                            if (
                                handleEditorClipboardKeyEvent(
                                    event = event,
                                    binding = binding,
                                    readOnly = readOnly,
                                    clipboard = resolvedClipboard,
                                    scope = clipboardScope,
                                    enabled = true,
                                )
                            ) {
                                true
                            } else {
                                handleEditorPreviewKeyEvent(binding, event, readOnly)
                            }
                        }
                    }.drawWithContent {
                        drawContent()
                        val layout = layoutHolder.layout ?: return@drawWithContent
                        layoutHolder.version
                        val textLength = layout.layoutInput.text.length
                        val cursors = remoteCursorsProvider?.invoke() ?: remoteCursors
                        val previewOffset = previewCursorOffset
                        if (textLength == 0 || (cursors.isEmpty() && previewOffset == null)) {
                            return@drawWithContent
                        }
                        val scroll = scrollState.value.toFloat()
                        clipRect {
                            translate(top = -scroll) {
                                if (cursors.isNotEmpty()) {
                                    drawRemoteCursors(
                                        plan = plan,
                                        layout = layout,
                                        cursors = cursors,
                                        textMeasurer = textMeasurer,
                                        density = density,
                                        labelCache = remoteCursorLabelCache,
                                        anonymousLabel = strings.anonymousUser,
                                        visibleTopPx = scroll,
                                        visibleBottomPx = scroll + size.height,
                                    )
                                }
                                if (previewOffset != null) {
                                    drawEditorPreviewCursor(
                                        plan = plan,
                                        layout = layout,
                                        rawOffset = previewOffset,
                                        color = style.colors.content,
                                        density = density,
                                        visibleTopPx = scroll,
                                        visibleBottomPx = scroll + size.height,
                                    )
                                }
                            }
                        }
                    }.drawBehind {
                        val layout = layoutHolder.layout ?: return@drawBehind
                        layoutHolder.version
                        val scroll = scrollState.value.toFloat()
                        clipRect {
                            translate(top = -scroll) {
                                drawEditorDecorations(
                                    plan = plan,
                                    layout = layout,
                                    style = style,
                                    density = density,
                                    textMeasurer = textMeasurer,
                                    copiedCodeBlockId = copiedCodeBlockId,
                                    markerWidthsPx = markerWidthsPx,
                                    copyLabel = strings.copy,
                                    copiedLabel = strings.editorCopied,
                                    visibleTopPx = scroll,
                                    visibleBottomPx = scroll + size.height,
                                )
                            }
                        }
                    }
                    // Keep the right padding inside the draw layer so code cards can include
                    // inner right padding while the scrollbar stays in the outer gutter.
                    .padding(end = textEndPadding),
            decorator =
                TextFieldDecorator { innerTextField ->
                    Layout(
                        content = { innerTextField() },
                        modifier =
                            Modifier.onPlaced {
                                innerCoordinates = it
                                geometry?.innerCoordinates = it
                            },
                    ) { measurables, constraints ->
                        val placeable = measurables.first().measure(constraints)
                        layout(placeable.width, placeable.height) {
                            placeable.placeRelative(0, 0)
                        }
                    }
                },
            readOnly = readOnly,
            inputTransformation = binding.inputTransformation,
            textStyle = style.body,
            keyboardOptions =
                KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                ),
            cursorBrush = SolidColor(style.colors.accent),
            lineLimits = TextFieldLineLimits.MultiLine(),
            outputTransformation = outputTransformation,
            onTextLayout = { resultProvider ->
                val result = resultProvider()
                if (result != null) {
                    layoutHolder.update(result)
                    onTextLayout?.invoke(result)
                }
            },
            scrollState = scrollState,
        )
        if (imageOverlayPlacements.isNotEmpty()) {
            Box(modifier = Modifier.matchParentSize().padding(end = textEndPadding).clipToBounds()) {
                for (placement in imageOverlayPlacements) {
                    val atom = placement.atom
                    key(atom.blockId) {
                        EditorImageOverlay(
                            atom = atom,
                            placement = placement,
                            style = style,
                            density = density,
                            scrollOffsetPx = { scrollState.value },
                            onHeightMeasured = { height ->
                                if (imageHeightsPx[atom.blockId] != height) {
                                    imageHeightsPx[atom.blockId] = height
                                }
                            },
                        )
                    }
                }
            }
        }
        if (viewportHeightPx > 0 && scrollState.maxValue in 1 until Int.MAX_VALUE) {
            EditorScrollbar(
                scrollState = scrollState,
                viewportHeightPx = viewportHeightPx,
                thumbColor = style.colors.muted.copy(alpha = 0.5f),
                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(10.dp),
            )
        }
    }
}

private data class EditorLinkHit(
    val rawOffset: Int,
    val link: TiptapMark.Link,
)

/**
 * Resolves the exact text character under a pointer position before reading its link mark.
 *
 * [TextLayoutResult.getOffsetForPosition] returns the nearest caret boundary, which is ambiguous
 * on the left edge of a link or just after its last character. Checking the bounding boxes of the
 * boundary-adjacent characters avoids treating the preceding character's mark as a hit.
 */
private fun findEditorLinkHit(
    layout: TextLayoutResult,
    plan: EditorDisplayPlan,
    position: Offset,
    engine: TiptapEditorState,
): EditorLinkHit? {
    val boundary = layout.getOffsetForPosition(position)
    val textLength = layout.layoutInput.text.length
    for (index in intArrayOf(boundary - 1, boundary)) {
        if (index !in 0 until textLength) continue
        val box = layout.getBoundingBox(index)
        if (box.width <= 0f) continue
        val inside =
            position.x >= box.left &&
                position.x <= box.right &&
                position.y >= box.top &&
                position.y <= box.bottom
        if (!inside) continue
        val rawOffset = plan.displayOffsetToRaw(index)
        if (rawOffset !in 0 until plan.rawText.length) continue
        if (plan.rawOffsetToDisplay(rawOffset) != index) continue
        val link = engine.linkAtCharacterOffset(rawOffset) ?: continue
        return EditorLinkHit(rawOffset = rawOffset, link = link)
    }
    return null
}

private fun altDigitCharacter(event: KeyEvent): Char? {
    if (
        event.type != KeyEventType.KeyDown ||
        !event.keyIsAltPressed ||
        event.keyIsCtrlPressed ||
        event.keyIsMetaPressed ||
        event.keyIsShiftPressed
    ) {
        return null
    }
    return when (event.key) {
        Key.One -> '1'
        Key.Two -> '2'
        Key.Three -> '3'
        Key.Four -> '4'
        Key.Five -> '5'
        Key.Six -> '6'
        Key.Seven -> '7'
        Key.Eight -> '8'
        Key.Nine -> '9'
        Key.Zero -> '0'
        else -> null
    }
}

private fun Rect.containsPoint(position: Offset): Boolean =
    position.x >= left &&
        position.x <= right &&
        position.y >= top &&
        position.y <= bottom
