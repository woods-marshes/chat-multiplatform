package com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.AltRoute
import androidx.compose.material.icons.automirrored.outlined.FormatAlignLeft
import androidx.compose.material.icons.automirrored.outlined.FormatIndentDecrease
import androidx.compose.material.icons.automirrored.outlined.FormatIndentIncrease
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DataObject
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FormatBold
import androidx.compose.material.icons.outlined.FormatItalic
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.FormatStrikethrough
import androidx.compose.material.icons.outlined.FormatUnderlined
import androidx.compose.material.icons.outlined.Highlight
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.OpenWith
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.ui.components.AppTooltip
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import com.github.woodsmarshes.chat.feature.articleeditor.ui.EditorInlineBottomSheet
import com.github.woodsmarshes.chat.lyricist.Strings
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlin.math.abs
import kotlin.time.Clock

private const val QUICK_BAR_SURFACE_ALPHA = 0.92f
private val QUICK_BAR_PRIMARY_SIZE = 44.dp
private val QUICK_BAR_ITEM_SIZE = 40.dp
private val QUICK_BAR_LABEL_MAX_WIDTH = 160.dp

private class LayoutCoordinatesHolder {
    var value: LayoutCoordinates? = null
}

@Composable
internal fun PureWriterQuickBar(
    items: List<EditorQuickBarItem>,
    primaryFunction: EditorQuickBarPrimaryFunction,
    onPrimaryExecute: () -> Unit,
    onPrimaryLongClick: () -> Unit,
    onCursorDragStart: (Offset) -> Unit,
    onCursorDragMove: (Offset) -> Unit,
    onCursorDragEnd: () -> Unit,
    onExecute: (EditorQuickBarItem) -> Unit,
    onAdd: () -> Unit,
    onEdit: (EditorQuickBarItem) -> Unit,
    modifier: Modifier = Modifier,
    writable: Boolean = true,
    onRestoreEditorFocus: () -> Unit = {},
    scrollState: ScrollState = rememberScrollState(),
    canStartCursorDrag: () -> Boolean = { true },
) {
    val coroutineScope = rememberCoroutineScope()
    val wheelStepPx = with(LocalDensity.current) { 72.dp.toPx() }
    val visibleItems =
        items.withIndex().filterNot { (_, item) ->
            item.function == EditorQuickBarFunction.MOVE_CURSOR
        }
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .pointerInput(scrollState, wheelStepPx) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.type == PointerEventType.Scroll) {
                                var delta = 0f
                                event.changes.forEach { change ->
                                    val scroll = change.scrollDelta
                                    delta += if (abs(scroll.x) > abs(scroll.y)) scroll.x else scroll.y
                                    change.consume()
                                }
                                if (delta != 0f) {
                                    coroutineScope.launch {
                                        scrollState.scrollBy(delta * wheelStepPx)
                                    }
                                }
                            }
                        }
                    }
                }.padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier =
                Modifier
                    .weight(1f)
                    .horizontalScroll(scrollState),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PureWriterQuickBarPrimaryButton(
                primaryFunction = primaryFunction,
                onPrimaryExecute = onPrimaryExecute,
                onPrimaryLongClick = onPrimaryLongClick,
            )
            if (visibleItems.isEmpty()) {
                PureWriterQuickBarEmptyHint()
            } else {
                visibleItems.forEach { (index, item) ->
                    PureWriterQuickBarChip(
                        item = item,
                        shortcut = quickBarShortcutLabel(index),
                        canExecute =
                            writable ||
                                (
                                    item.kind == EditorQuickBarItemKind.FUNCTION &&
                                        item.function?.requiresWritableEditor == false
                                ),
                        onExecute = { onExecute(item) },
                        onEdit = { onEdit(item) },
                        onRestoreEditorFocus = onRestoreEditorFocus,
                        onCursorDragStart = onCursorDragStart,
                        onCursorDragMove = onCursorDragMove,
                        onCursorDragEnd = onCursorDragEnd,
                        canStartCursorDrag = canStartCursorDrag,
                    )
                }
            }
            PureWriterQuickBarAddButton(
                enabled = items.size < MAX_EDITOR_QUICK_BAR_ITEMS,
                onAdd = onAdd,
            )
        }
        PureWriterQuickBarMoveCursorButton(
            onCursorDragStart = onCursorDragStart,
            onCursorDragMove = onCursorDragMove,
            onCursorDragEnd = onCursorDragEnd,
            onRestoreEditorFocus = onRestoreEditorFocus,
            canStartCursorDrag = canStartCursorDrag,
        )
    }
}

@Composable
private fun QuickBarGlassSurface(
    shape: Shape,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = shape,
        color = colors.surface.copy(alpha = QUICK_BAR_SURFACE_ALPHA),
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.65f)),
        shadowElevation = 2.dp,
        content = content,
    )
}

@Composable
private fun PureWriterQuickBarPrimaryButton(
    primaryFunction: EditorQuickBarPrimaryFunction,
    onPrimaryExecute: () -> Unit,
    onPrimaryLongClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val strings = LocalStrings.current
    val primaryDescription = strings.editorPrimaryFunctionCd(primaryFunction.label(strings))
    QuickBarGlassSurface(shape = CircleShape) {
        Box(
            modifier =
                Modifier
                    .size(QUICK_BAR_PRIMARY_SIZE)
                    .combinedClickable(
                        onClick = onPrimaryExecute,
                        onLongClick = onPrimaryLongClick,
                    ).semantics {
                        role = Role.Button
                        contentDescription = primaryDescription
                    },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = editorPrimaryFunctionIcon(primaryFunction),
                contentDescription = null,
                tint = colors.onSurface,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun PureWriterQuickBarEmptyHint() {
    val colors = MaterialTheme.colorScheme
    val strings = LocalStrings.current
    QuickBarGlassSurface(shape = RoundedCornerShape(20.dp)) {
        Box(
            modifier =
                Modifier
                    .height(QUICK_BAR_ITEM_SIZE)
                    .widthIn(max = 240.dp)
                    .padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                text = strings.editorQuickBarEmpty,
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PureWriterQuickBarAddButton(
    enabled: Boolean,
    onAdd: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val strings = LocalStrings.current
    val label =
        if (enabled) {
            strings.editorQuickBarAdd
        } else {
            strings.editorQuickBarLimitReached
        }
    AppTooltip(text = label) {
        QuickBarGlassSurface(shape = CircleShape) {
            Box(
                modifier =
                    Modifier
                        .size(QUICK_BAR_ITEM_SIZE)
                        .clickable(
                            enabled = enabled,
                            role = Role.Button,
                            onClick = onAdd,
                        ).semantics { contentDescription = label },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = colors.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.38f),
                )
            }
        }
    }
}

@Composable
private fun PureWriterQuickBarMoveCursorButton(
    onCursorDragStart: (Offset) -> Unit,
    onCursorDragMove: (Offset) -> Unit,
    onCursorDragEnd: () -> Unit,
    onRestoreEditorFocus: () -> Unit,
    canStartCursorDrag: () -> Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val strings = LocalStrings.current
    val description = strings.editorQuickBarMoveCursor
    val coordinatesHolder = remember { LayoutCoordinatesHolder() }
    val currentOnRestoreFocus by rememberUpdatedState(onRestoreEditorFocus)
    val gestureModifier =
        rememberMoveCursorDragModifier(
            key = "fixed-move-cursor",
            coordinatesHolder = coordinatesHolder,
            canStartCursorDrag = canStartCursorDrag,
            onEdit = {},
            onRestoreEditorFocus = onRestoreEditorFocus,
            onCursorDragStart = onCursorDragStart,
            onCursorDragMove = onCursorDragMove,
            onCursorDragEnd = onCursorDragEnd,
        )
    QuickBarGlassSurface(shape = CircleShape) {
        Box(
            modifier =
                Modifier
                    .size(QUICK_BAR_ITEM_SIZE)
                    .then(gestureModifier)
                    .semantics {
                        role = Role.Button
                        contentDescription = description
                        onClick(label = description) {
                            currentOnRestoreFocus()
                            true
                        }
                    },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Outlined.OpenWith,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = colors.onSurface,
            )
        }
    }
}

@Composable
private fun rememberMoveCursorDragModifier(
    key: Any?,
    coordinatesHolder: LayoutCoordinatesHolder,
    canStartCursorDrag: () -> Boolean,
    onEdit: () -> Unit,
    onRestoreEditorFocus: () -> Unit,
    onCursorDragStart: (Offset) -> Unit,
    onCursorDragMove: (Offset) -> Unit,
    onCursorDragEnd: () -> Unit,
): Modifier {
    val currentCanStartCursorDrag by rememberUpdatedState(canStartCursorDrag)
    val currentOnEdit by rememberUpdatedState(onEdit)
    val currentOnRestoreFocus by rememberUpdatedState(onRestoreEditorFocus)
    val currentOnCursorDragStart by rememberUpdatedState(onCursorDragStart)
    val currentOnCursorDragMove by rememberUpdatedState(onCursorDragMove)
    val currentOnCursorDragEnd by rememberUpdatedState(onCursorDragEnd)
    val hapticFeedback = LocalHapticFeedback.current
    return Modifier
        .onGloballyPositioned { coordinatesHolder.value = it }
        .pointerInput(key) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (!currentCanStartCursorDrag()) {
                    return@awaitEachGesture
                }
                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                if (currentEvent.buttons.isSecondaryPressed) {
                    currentEvent.changes.forEach { it.consume() }
                    currentOnEdit()
                    while (true) {
                        val event = awaitPointerEvent()
                        event.changes.forEach { it.consume() }
                        if (event.changes.none { it.pressed }) break
                    }
                    return@awaitEachGesture
                }

                fun rootPosition(position: Offset): Offset {
                    val coordinates = coordinatesHolder.value
                    return if (coordinates != null && coordinates.isAttached) {
                        coordinates.localToRoot(position)
                    } else {
                        position
                    }
                }

                val downPosition = down.position
                val touchSlop = viewConfiguration.touchSlop
                val longPressTimeout = viewConfiguration.longPressTimeoutMillis
                var lastEventUptime = down.uptimeMillis
                var dragStarted = false
                var longPressHandled = false
                try {
                    while (true) {
                        val elapsed = (lastEventUptime - down.uptimeMillis).coerceAtLeast(0L)
                        val remaining =
                            if (!dragStarted && !longPressHandled) {
                                (longPressTimeout - elapsed).coerceAtLeast(0L)
                            } else {
                                null
                            }
                        val event =
                            if (remaining != null) {
                                withTimeoutOrNull(remaining) { awaitPointerEvent() }
                            } else {
                                awaitPointerEvent()
                            }
                        if (event == null) {
                            longPressHandled = true
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                            currentOnEdit()
                            continue
                        }
                        val change =
                            event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                                ?: break
                        lastEventUptime = maxOf(lastEventUptime, change.uptimeMillis)
                        if (!change.pressed) {
                            if (dragStarted) {
                                dragStarted = false
                                currentOnCursorDragEnd()
                            } else if (!longPressHandled) {
                                currentOnRestoreFocus()
                            }
                            break
                        }
                        if (longPressHandled) {
                            change.consume()
                            continue
                        }
                        val delta = change.position - downPosition
                        if (!dragStarted) {
                            if (delta.getDistance() > touchSlop) {
                                dragStarted = true
                                change.consume()
                                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                val root = rootPosition(change.position)
                                currentOnCursorDragStart(root)
                                currentOnCursorDragMove(root)
                            }
                        } else {
                            change.consume()
                            currentOnCursorDragMove(rootPosition(change.position))
                        }
                    }
                } finally {
                    if (dragStarted) {
                        currentOnCursorDragEnd()
                    }
                }
            }
        }
}

@Composable
private fun PureWriterQuickBarChip(
    item: EditorQuickBarItem,
    shortcut: String?,
    canExecute: Boolean,
    onExecute: () -> Unit,
    onEdit: () -> Unit,
    onRestoreEditorFocus: () -> Unit,
    onCursorDragStart: (Offset) -> Unit,
    onCursorDragMove: (Offset) -> Unit,
    onCursorDragEnd: () -> Unit,
    canStartCursorDrag: () -> Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val strings = LocalStrings.current
    val function = item.function
    val isMoveCursor =
        item.kind == EditorQuickBarItemKind.FUNCTION && function == EditorQuickBarFunction.MOVE_CURSOR
    val icon = if (item.kind == EditorQuickBarItemKind.FUNCTION) quickBarFunctionIcon(function) else null
    val showLabel = item.kind == EditorQuickBarItemKind.TEXT || !item.iconOnly
    val label = item.displayTitle(strings)
    val itemLabel = item.semanticTitle(strings).ifBlank { strings.editorQuickBarItemFallback }
    val tooltipLabel =
        if (canExecute) {
            itemLabel
        } else {
            strings.editorQuickBarTooltipReadonly(itemLabel)
        }
    val contentAlpha = if (canExecute) 1f else 0.45f
    val currentOnExecute by rememberUpdatedState(onExecute)
    val currentOnEdit by rememberUpdatedState(onEdit)
    val currentOnRestoreFocus by rememberUpdatedState(onRestoreEditorFocus)
    val coordinatesHolder = remember(item.id) { LayoutCoordinatesHolder() }

    val gestureModifier =
        if (isMoveCursor) {
            rememberMoveCursorDragModifier(
                key = item.id,
                coordinatesHolder = coordinatesHolder,
                canStartCursorDrag = canStartCursorDrag,
                onEdit = onEdit,
                onRestoreEditorFocus = onRestoreEditorFocus,
                onCursorDragStart = onCursorDragStart,
                onCursorDragMove = onCursorDragMove,
                onCursorDragEnd = onCursorDragEnd,
            )
        } else {
            Modifier.pointerInput(item.id) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                            event.changes.forEach { it.consume() }
                            currentOnEdit()
                        }
                    }
                }
            }
        }

    val semanticsModifier =
        Modifier.semantics(mergeDescendants = true) {
            role = Role.Button
            contentDescription =
                buildString {
                    append(itemLabel)
                    if (!canExecute) append(strings.editorQuickBarReadonlySuffix)
                    if (shortcut != null) append(", $shortcut")
                }
            if (!canExecute) {
                stateDescription = strings.editorQuickBarStateReadonly
            }
            if (isMoveCursor) {
                onClick(label = itemLabel) {
                    currentOnRestoreFocus()
                    true
                }
            }
        }

    val clickModifier =
        if (isMoveCursor) {
            Modifier
        } else {
            Modifier.combinedClickable(
                onClick = { if (canExecute) currentOnExecute() },
                onLongClick = { currentOnEdit() },
            )
        }

    AppTooltip(
        text = tooltipLabel,
        shortcut = shortcut,
    ) {
        QuickBarGlassSurface(shape = if (showLabel) RoundedCornerShape(20.dp) else CircleShape) {
            Row(
                modifier =
                    Modifier
                        .then(
                            if (showLabel) {
                                Modifier.height(QUICK_BAR_ITEM_SIZE)
                            } else {
                                Modifier.size(QUICK_BAR_ITEM_SIZE)
                            },
                        ).then(gestureModifier)
                        .then(clickModifier)
                        .then(semanticsModifier)
                        .padding(horizontal = if (showLabel) 12.dp else 0.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = colors.onSurfaceVariant.copy(alpha = contentAlpha),
                    )
                }
                if (showLabel) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurface.copy(alpha = contentAlpha),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = QUICK_BAR_LABEL_MAX_WIDTH),
                    )
                }
            }
        }
    }
}

internal fun editorPrimaryFunctionIcon(function: EditorQuickBarPrimaryFunction): ImageVector =
    when (function) {
        EditorQuickBarPrimaryFunction.FORMAT_OPTIONS -> Icons.Outlined.TextFields
        EditorQuickBarPrimaryFunction.INSERT_IMAGE -> Icons.Outlined.Image
        EditorQuickBarPrimaryFunction.HISTORY -> Icons.Outlined.History
        EditorQuickBarPrimaryFunction.PROPOSALS -> Icons.AutoMirrored.Outlined.AltRoute
        EditorQuickBarPrimaryFunction.TOOL_PANEL -> Icons.Outlined.Settings
    }

private fun quickBarFunctionIcon(function: EditorQuickBarFunction?): ImageVector? =
    when (function) {
        EditorQuickBarFunction.UNDO -> Icons.AutoMirrored.Outlined.Undo

        EditorQuickBarFunction.REDO -> Icons.AutoMirrored.Outlined.Redo

        EditorQuickBarFunction.MOVE_CURSOR -> Icons.Outlined.OpenWith

        EditorQuickBarFunction.CURSOR_LEFT -> Icons.AutoMirrored.Filled.ArrowBack

        EditorQuickBarFunction.CURSOR_RIGHT -> Icons.AutoMirrored.Filled.ArrowForward

        EditorQuickBarFunction.INDENT_LIST -> Icons.AutoMirrored.Outlined.FormatIndentIncrease

        EditorQuickBarFunction.OUTDENT_LIST -> Icons.AutoMirrored.Outlined.FormatIndentDecrease

        EditorQuickBarFunction.SCROLL_TOP -> Icons.Default.KeyboardArrowUp

        EditorQuickBarFunction.SCROLL_BOTTOM -> Icons.Default.KeyboardArrowDown

        EditorQuickBarFunction.COPY -> Icons.Default.ContentCopy

        EditorQuickBarFunction.PASTE -> Icons.Default.ContentPaste

        EditorQuickBarFunction.BOLD -> Icons.Outlined.FormatBold

        EditorQuickBarFunction.ITALIC -> Icons.Outlined.FormatItalic

        EditorQuickBarFunction.UNDERLINE -> Icons.Outlined.FormatUnderlined

        EditorQuickBarFunction.STRIKE -> Icons.Outlined.FormatStrikethrough

        EditorQuickBarFunction.INLINE_CODE -> Icons.Outlined.Code

        EditorQuickBarFunction.HIGHLIGHT -> Icons.Outlined.Highlight

        EditorQuickBarFunction.BULLET_LIST -> Icons.AutoMirrored.Outlined.FormatListBulleted

        EditorQuickBarFunction.ORDERED_LIST -> Icons.Outlined.FormatListNumbered

        EditorQuickBarFunction.TASK_LIST -> Icons.Outlined.Checklist

        EditorQuickBarFunction.BLOCKQUOTE -> Icons.Outlined.FormatQuote

        EditorQuickBarFunction.CODE_BLOCK -> Icons.Outlined.DataObject

        EditorQuickBarFunction.PARAGRAPH -> Icons.AutoMirrored.Outlined.FormatAlignLeft

        EditorQuickBarFunction.HEADING_1,
        EditorQuickBarFunction.HEADING_2,
        EditorQuickBarFunction.HEADING_3,
        -> Icons.Outlined.TextFields

        null -> null
    }

private val dateFormatExamples =
    listOf(
        "yyyy-MM-dd HH:mm",
        "yyyy-M-d hh:mm",
    )

private fun dateTokenHelp(strings: Strings): List<Pair<String, String>> =
    listOf(
        "yyyy" to strings.editorQuickBarTokenYear4,
        "yy" to strings.editorQuickBarTokenYear2,
        "MM" to strings.editorQuickBarTokenMonth2,
        "M" to strings.editorQuickBarTokenMonth1,
        "dd" to strings.editorQuickBarTokenDay2,
        "d" to strings.editorQuickBarTokenDay1,
        "HH" to strings.editorQuickBarTokenHour24Pad,
        "H" to strings.editorQuickBarTokenHour24,
        "hh" to strings.editorQuickBarTokenHour12Pad,
        "h" to strings.editorQuickBarTokenHour12,
        "mm" to strings.editorQuickBarTokenMinute2,
        "ss" to strings.editorQuickBarTokenSecond2,
    )

@Composable
internal fun PureWriterQuickBarItemDialog(
    initial: EditorQuickBarItem?,
    canMoveLeft: Boolean = false,
    canMoveRight: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (EditorQuickBarItem) -> Unit,
    onMove: (Int) -> Unit = {},
    onDelete: () -> Unit = {},
    show: Boolean = true,
    onDismissFinished: () -> Unit = {},
    onMountedChanged: (Boolean) -> Unit = {},
    panelHeightPx: Int = 0,
) {
    var now by remember { mutableStateOf(Clock.System.now()) }
    val timeZone = remember { TimeZone.currentSystemDefault() }
    val strings = LocalStrings.current
    val tokenHelp = remember(strings) { dateTokenHelp(strings) }
    val initialText = initial?.takeIf { it.kind == EditorQuickBarItemKind.TEXT }
    val initialPlaceholderStart = initialText?.placeholderStart
    val initialPlaceholderEnd = initialText?.placeholderEnd
    val initialSelection =
        if (initialPlaceholderStart != null && initialPlaceholderEnd != null) {
            TextRange(
                initialPlaceholderStart.coerceIn(0, initialText.content.length),
                initialPlaceholderEnd.coerceIn(0, initialText.content.length),
            )
        } else {
            val offset = (initialText?.cursorOffset ?: 0).coerceIn(0, initialText?.content?.length ?: 0)
            TextRange(offset, offset)
        }
    var kind by remember(initial) {
        mutableStateOf(initial?.kind ?: EditorQuickBarItemKind.TEXT)
    }
    val contentState =
        remember(initial) {
            TextFieldState(
                initialText = initialText?.content.orEmpty(),
                initialSelection = initialSelection,
            )
        }
    val descriptionState = remember(initial) { TextFieldState(initialText = initial?.title.orEmpty()) }
    val descriptionLimit =
        remember {
            InputTransformation {
                if (length > MAX_EDITOR_QUICK_BAR_TITLE_LENGTH) {
                    replace(MAX_EDITOR_QUICK_BAR_TITLE_LENGTH, length, "")
                }
            }
        }
    var selectedFunction by remember(initial) {
        mutableStateOf(initial?.function ?: EditorQuickBarFunction.UNDO)
    }
    var iconOnly by remember(initial) { mutableStateOf(initial?.iconOnly ?: false) }
    var dateHelpExpanded by remember { mutableStateOf(false) }
    LaunchedEffect(show, initial) {
        if (!show) return@LaunchedEffect
        now = Clock.System.now()
        kind = initial?.kind ?: EditorQuickBarItemKind.TEXT
        val initialContent = initialText?.content.orEmpty()
        contentState.edit {
            replace(0, length, initialContent)
            selection = initialSelection
        }
        val initialTitle = initial?.title.orEmpty()
        descriptionState.edit {
            replace(0, length, initialTitle)
            selection = TextRange(initialTitle.length)
        }
        selectedFunction = initial?.function ?: EditorQuickBarFunction.UNDO
        iconOnly = initial?.iconOnly ?: false
        dateHelpExpanded = false
    }

    fun insertTextToken(token: String) {
        val currentSelection = contentState.selection
        val text = contentState.text.toString()
        val start = currentSelection.min.coerceIn(0, text.length)
        val end = currentSelection.max.coerceIn(start, text.length)
        val updated = text.replaceRange(start, end, token)
        val caret = start + token.length
        contentState.edit {
            replace(0, length, updated)
            selection = TextRange(caret, caret)
        }
    }

    val canSave =
        when (kind) {
            EditorQuickBarItemKind.TEXT -> contentState.text.isNotEmpty()
            EditorQuickBarItemKind.FUNCTION -> true
        }

    fun buildItem(): EditorQuickBarItem {
        val id = initial?.id ?: newEditorQuickBarItemId()
        return when (kind) {
            EditorQuickBarItemKind.TEXT -> {
                val text = contentState.text.toString()
                val selection = contentState.selection
                val start = selection.min.coerceIn(0, text.length)
                val end = selection.max.coerceIn(0, text.length)
                EditorQuickBarItem(
                    id = id,
                    kind = EditorQuickBarItemKind.TEXT,
                    content = text,
                    title = descriptionState.text.toString().trim(),
                    cursorOffset = start,
                    placeholderStart = start.takeIf { end > start },
                    placeholderEnd = end.takeIf { end > start },
                )
            }

            EditorQuickBarItemKind.FUNCTION -> {
                EditorQuickBarItem(
                    id = id,
                    kind = EditorQuickBarItemKind.FUNCTION,
                    title = "",
                    function = selectedFunction,
                    iconOnly = iconOnly,
                )
            }
        }
    }

    EditorInlineBottomSheet(
        show = show,
        onDismissRequest = onDismiss,
        onDismissFinished = onDismissFinished,
        onMountedChanged = onMountedChanged,
        panelHeightPx = panelHeightPx,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text =
                            if (initial == null) {
                                strings.editorQuickBarDialogNew
                            } else {
                                strings.editorQuickBarDialogEdit
                            },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = strings.editorQuickBarSheetSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (initial != null) {
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Delete,
                            contentDescription = strings.editorQuickBarDeleteCd,
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                    IconButton(
                        onClick = { onMove(-1) },
                        enabled = canMoveLeft,
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = strings.editorQuickBarMoveLeftCd,
                        )
                    }
                    IconButton(
                        onClick = { onMove(1) },
                        enabled = canMoveRight,
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = strings.editorQuickBarMoveRightCd,
                        )
                    }
                }
                IconButton(
                    onClick = { onSave(buildItem()) },
                    enabled = canSave,
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = strings.editorQuickBarSaveCd,
                        tint =
                            if (canSave) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                            },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                QuickBarSheetChip(
                    selected = kind == EditorQuickBarItemKind.TEXT,
                    icon = Icons.Outlined.TextFields,
                    label = strings.editorQuickBarTypeText,
                    onClick = { kind = EditorQuickBarItemKind.TEXT },
                )
                EditorQuickBarFunction.entries.forEach { function ->
                    QuickBarSheetChip(
                        selected = kind == EditorQuickBarItemKind.FUNCTION && selectedFunction == function,
                        icon = quickBarFunctionIcon(function),
                        label = function.label(strings),
                        onClick = {
                            kind = EditorQuickBarItemKind.FUNCTION
                            selectedFunction = function
                        },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (kind) {
                    EditorQuickBarItemKind.TEXT -> {
                        OutlinedTextField(
                            state = contentState,
                            label = { Text(strings.editorQuickBarContentLabel) },
                            modifier = Modifier.fillMaxWidth(),
                            lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 3, maxHeightInLines = 6),
                        )
                        Text(
                            text = strings.editorQuickBarContentHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedTextField(
                            state = descriptionState,
                            inputTransformation = descriptionLimit,
                            label = { Text(strings.editorQuickBarTitleLabel) },
                            placeholder = { Text(strings.editorQuickBarTitlePlaceholder) },
                            lineLimits = TextFieldLineLimits.SingleLine,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            text = strings.editorQuickBarDateHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        dateFormatExamples.forEach { format ->
                            val sample =
                                remember(format, now, timeZone) {
                                    expandEditorQuickBarDateTokens("\${$format}", now, timeZone).text
                                }
                            Surface(
                                onClick = { insertTextToken("\${$format}") },
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border =
                                    BorderStroke(
                                        1.dp,
                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                    ),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "\${$format}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = strings.editorQuickBarExampleOutput(sample),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        TextButton(onClick = { dateHelpExpanded = !dateHelpExpanded }) {
                            Text(
                                if (dateHelpExpanded) {
                                    strings.editorQuickBarDateHelpCollapse
                                } else {
                                    strings.editorQuickBarDateHelpExpand
                                },
                            )
                        }
                        if (dateHelpExpanded) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                tokenHelp.chunked(2).forEach { row ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        row.forEach { (token, meaning) ->
                                            Surface(
                                                onClick = { insertTextToken("\${$token}") },
                                                shape = RoundedCornerShape(8.dp),
                                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                                border =
                                                    BorderStroke(
                                                        1.dp,
                                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                                    ),
                                                modifier = Modifier.weight(1f),
                                            ) {
                                                Text(
                                                    text = "$token  $meaning",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                                )
                                            }
                                        }
                                        if (row.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }

                    EditorQuickBarItemKind.FUNCTION -> {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border =
                                BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                quickBarFunctionIcon(selectedFunction)?.let { icon ->
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Text(
                                    text = selectedFunction.label(strings),
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .toggleable(
                                        value = iconOnly,
                                        role = Role.Switch,
                                        onValueChange = { iconOnly = it },
                                    ).padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = strings.editorQuickBarIconOnly,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Switch(
                                checked = iconOnly,
                                onCheckedChange = null,
                            )
                        }
                        if (selectedFunction == EditorQuickBarFunction.MOVE_CURSOR) {
                            Text(
                                text = strings.editorQuickBarMoveCursorHint,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickBarSheetChip(
    selected: Boolean,
    icon: ImageVector?,
    label: String,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(18.dp)
    Surface(
        shape = shape,
        color = if (selected) colors.primaryContainer else colors.surfaceContainerLow,
        contentColor =
            if (selected) {
                colors.onPrimaryContainer
            } else {
                colors.onSurface
            },
        border =
            BorderStroke(
                width = 1.dp,
                color = if (selected) colors.primary else colors.outlineVariant.copy(alpha = 0.6f),
            ),
    ) {
        Row(
            modifier =
                Modifier
                    .clip(shape)
                    .selectable(
                        selected = selected,
                        role = Role.Button,
                        onClick = onClick,
                    ).heightIn(min = 36.dp)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = if (selected) colors.primary else colors.onSurfaceVariant,
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
            )
            if (selected) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = colors.primary,
                )
            }
        }
    }
}
