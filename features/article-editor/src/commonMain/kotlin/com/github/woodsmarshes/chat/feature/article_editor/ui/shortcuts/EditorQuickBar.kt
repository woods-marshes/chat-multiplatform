package com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlexBox
import androidx.compose.foundation.layout.FlexDirection
import androidx.compose.foundation.layout.FlexWrap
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.FormatAlignLeft
import androidx.compose.material.icons.automirrored.outlined.FormatIndentDecrease
import androidx.compose.material.icons.automirrored.outlined.FormatIndentIncrease
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DataObject
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FormatBold
import androidx.compose.material.icons.outlined.FormatItalic
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.FormatStrikethrough
import androidx.compose.material.icons.outlined.FormatUnderlined
import androidx.compose.material.icons.outlined.Highlight
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.ui.components.AppTooltip
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import com.github.woodsmarshes.chat.lyricist.Strings
import kotlinx.datetime.TimeZone
import kotlin.time.Clock

// Five chip rows cover the default ten items on narrow screens and with larger system fonts
// (5 * 32 + 4 * 4 + 12 = 188.dp); extra items scroll vertically.
internal val QUICK_BAR_MAX_HEIGHT = 188.dp
private val QUICK_BAR_VERTICAL_PADDING = 6.dp
private val QUICK_BAR_BOTTOM_FADE_HEIGHT = 16.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EditorQuickBar(
    items: List<EditorQuickBarItem>,
    onExecute: (EditorQuickBarItem) -> Unit,
    onAdd: () -> Unit,
    onEdit: (EditorQuickBarItem) -> Unit,
    onMove: (EditorQuickBarItem, Int) -> Unit,
    onDelete: (EditorQuickBarItem) -> Unit,
    modifier: Modifier = Modifier,
    writable: Boolean = true,
    onRestoreEditorFocus: () -> Unit = {},
) {
    val visibleItems = items.filterNot { it.function == EditorQuickBarFunction.MOVE_CURSOR }
    val scrollState = rememberScrollState()
    val surfaceColor = MaterialTheme.colorScheme.surface
    val strings = LocalStrings.current
    val density = LocalDensity.current
    var contentMaxWidth by remember { mutableStateOf(Dp.Unspecified) }
    FlexBox(
        config = {
            direction(FlexDirection.Row)
            wrap(FlexWrap.Wrap)
            gap(row = 4.dp, column = 6.dp)
        },
        modifier =
            modifier
                .fillMaxWidth()
                .background(surfaceColor)
                .heightIn(max = QUICK_BAR_MAX_HEIGHT)
                .verticalScroll(scrollState)
                .drawWithContent {
                    drawContent()
                    if (scrollState.canScrollForward) {
                        val fadeHeight = QUICK_BAR_BOTTOM_FADE_HEIGHT.toPx()
                        drawRect(
                            brush =
                                Brush.verticalGradient(
                                    colors = listOf(Color.Transparent, surfaceColor),
                                    startY = size.height - fadeHeight,
                                    endY = size.height,
                                ),
                            topLeft = Offset(0f, size.height - fadeHeight),
                            size = Size(size.width, fadeHeight),
                        )
                    }
                }.padding(horizontal = 12.dp, vertical = QUICK_BAR_VERTICAL_PADDING)
                .onSizeChanged { contentMaxWidth = with(density) { it.width.toDp() } },
    ) {
        val widthConstraint =
            if (contentMaxWidth == Dp.Unspecified) {
                Modifier
            } else {
                Modifier.widthIn(max = contentMaxWidth)
            }
        val constrainedItemModifier = Modifier.flex { shrink(1f) }.then(widthConstraint)
        if (visibleItems.isEmpty()) {
            Text(
                text = strings.editorQuickBarEmpty,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = constrainedItemModifier.padding(horizontal = 4.dp, vertical = 6.dp),
            )
        }
        visibleItems.forEachIndexed { index, item ->
            Box(modifier = constrainedItemModifier) {
                EditorQuickBarChip(
                    item = item,
                    shortcut = quickBarShortcutLabel(index),
                    canExecute =
                        writable ||
                            (
                                item.kind == EditorQuickBarItemKind.FUNCTION &&
                                    item.function?.requiresWritableEditor == false
                            ),
                    canMoveLeft = index > 0,
                    canMoveRight = index < visibleItems.lastIndex,
                    onExecute = { onExecute(item) },
                    onEdit = { onEdit(item) },
                    onMoveLeft = { onMove(item, -1) },
                    onMoveRight = { onMove(item, 1) },
                    onDelete = { onDelete(item) },
                    onRestoreEditorFocus = onRestoreEditorFocus,
                )
            }
        }
        Box(modifier = Modifier.flex { shrink(0f) }) {
            EditorQuickBarAddButton(
                enabled = items.size < MAX_EDITOR_QUICK_BAR_ITEMS,
                onAdd = onAdd,
            )
        }
    }
}

@Composable
private fun EditorQuickBarAddButton(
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
        Box(
            modifier =
                Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.surfaceContainerHigh)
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

@Composable
private fun EditorQuickBarChip(
    item: EditorQuickBarItem,
    shortcut: String?,
    canExecute: Boolean,
    canMoveLeft: Boolean,
    canMoveRight: Boolean,
    onExecute: () -> Unit,
    onEdit: () -> Unit,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    onDelete: () -> Unit,
    onRestoreEditorFocus: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val strings = LocalStrings.current
    var menuExpanded by remember(item.id) { mutableStateOf(false) }
    val function = item.function
    val icon = if (item.kind == EditorQuickBarItemKind.FUNCTION) quickBarFunctionIcon(function) else null
    val showLabel = item.kind == EditorQuickBarItemKind.TEXT || !item.iconOnly
    val label =
        item.displayTitle(strings).ifBlank {
            item.content
                .lineSequence()
                .map { it.trim() }
                .firstOrNull { it.isNotEmpty() }
                .orEmpty()
        }
    val itemLabel = label.ifBlank { strings.editorQuickBarItemFallback }
    val tooltipLabel =
        if (canExecute) {
            itemLabel
        } else {
            strings.editorQuickBarTooltipReadonly(itemLabel)
        }
    AppTooltip(
        text = tooltipLabel,
        shortcut = shortcut,
    ) {
        Box {
            Row(
                modifier =
                    Modifier
                        .heightIn(min = 32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.surfaceContainerHigh)
                        .pointerInput(item.id) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                                        event.changes.forEach { it.consume() }
                                        menuExpanded = true
                                    }
                                }
                            }
                        }.combinedClickable(
                            onClick = { if (canExecute) onExecute() },
                            onLongClick = { menuExpanded = true },
                        ).semantics(mergeDescendants = true) {
                            if (!showLabel) {
                                contentDescription =
                                    buildString {
                                        append(itemLabel)
                                        if (!canExecute) append(strings.editorQuickBarReadonlySuffix)
                                        if (shortcut != null) append(", $shortcut")
                                    }
                            }
                            if (!canExecute) {
                                stateDescription = strings.editorQuickBarStateReadonly
                            }
                            role = Role.Button
                        }.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val contentAlpha = if (canExecute) 1f else 0.45f
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = colors.onSurfaceVariant.copy(alpha = contentAlpha),
                    )
                }
                if (showLabel) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurface.copy(alpha = contentAlpha),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                if (showLabel && shortcut != null) {
                    Text(
                        text = shortcut,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant.copy(alpha = 0.78f * contentAlpha),
                        maxLines = 1,
                    )
                }
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = {
                    menuExpanded = false
                    onRestoreEditorFocus()
                },
            ) {
                DropdownMenuItem(
                    text = { Text(strings.editorQuickBarEdit) },
                    leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        onEdit()
                    },
                )
                DropdownMenuItem(
                    text = { Text(strings.editorQuickBarMoveLeft) },
                    leadingIcon = {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    },
                    enabled = canMoveLeft,
                    onClick = {
                        menuExpanded = false
                        onMoveLeft()
                        onRestoreEditorFocus()
                    },
                )
                DropdownMenuItem(
                    text = { Text(strings.editorQuickBarMoveRight) },
                    leadingIcon = {
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
                    },
                    enabled = canMoveRight,
                    onClick = {
                        menuExpanded = false
                        onMoveRight()
                        onRestoreEditorFocus()
                    },
                )
                DropdownMenuItem(
                    text = { Text(strings.editorQuickBarDelete, color = colors.error) },
                    leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null, tint = colors.error) },
                    onClick = {
                        menuExpanded = false
                        onDelete()
                        onRestoreEditorFocus()
                    },
                )
            }
        }
    }
}

internal fun quickBarShortcutLabel(index: Int): String? =
    when {
        index in 0..8 -> "Alt+${index + 1}"
        index == 9 -> "Alt+0"
        else -> null
    }

private fun quickBarFunctionIcon(function: EditorQuickBarFunction?): ImageVector? =
    when (function) {
        EditorQuickBarFunction.UNDO -> Icons.AutoMirrored.Outlined.Undo

        EditorQuickBarFunction.REDO -> Icons.AutoMirrored.Outlined.Redo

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

        EditorQuickBarFunction.MOVE_CURSOR -> null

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
internal fun EditorQuickBarItemDialog(
    initial: EditorQuickBarItem?,
    onDismiss: () -> Unit,
    onSave: (EditorQuickBarItem) -> Unit,
) {
    val now = remember { Clock.System.now() }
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

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text =
                    if (initial == null) {
                        strings.editorQuickBarDialogNew
                    } else {
                        strings.editorQuickBarDialogEdit
                    },
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column(modifier = Modifier.width(500.dp).heightIn(max = 520.dp)) {
                PrimaryTabRow(
                    selectedTabIndex = kind.ordinal,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Tab(
                        selected = kind == EditorQuickBarItemKind.TEXT,
                        onClick = { kind = EditorQuickBarItemKind.TEXT },
                        text = { Text(strings.editorQuickBarTabText) },
                    )
                    Tab(
                        selected = kind == EditorQuickBarItemKind.FUNCTION,
                        onClick = { kind = EditorQuickBarItemKind.FUNCTION },
                        text = { Text(strings.editorQuickBarTabFunction) },
                    )
                }
                Spacer(Modifier.height(12.dp))
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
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
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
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
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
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
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                val desktopFunctions =
                                    EditorQuickBarFunction.entries.filterNot {
                                        it == EditorQuickBarFunction.MOVE_CURSOR
                                    }
                                desktopFunctions.chunked(2).forEach { row ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        row.forEach { function ->
                                            val selected = selectedFunction == function
                                            Surface(
                                                onClick = { selectedFunction = function },
                                                modifier = Modifier.weight(1f).height(40.dp),
                                                shape = RoundedCornerShape(8.dp),
                                                color =
                                                    if (selected) {
                                                        MaterialTheme.colorScheme.secondaryContainer
                                                    } else {
                                                        MaterialTheme.colorScheme.surfaceContainerLow
                                                    },
                                                border =
                                                    BorderStroke(
                                                        1.dp,
                                                        if (selected) {
                                                            MaterialTheme.colorScheme.primary
                                                        } else {
                                                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                                                        },
                                                    ),
                                            ) {
                                                Row(
                                                    modifier =
                                                        Modifier
                                                            .fillMaxWidth()
                                                            .padding(horizontal = 10.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                ) {
                                                    quickBarFunctionIcon(function)?.let { icon ->
                                                        Icon(
                                                            imageVector = icon,
                                                            contentDescription = null,
                                                            modifier = Modifier.size(16.dp),
                                                            tint =
                                                                if (selected) {
                                                                    MaterialTheme.colorScheme.primary
                                                                } else {
                                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                                },
                                                        )
                                                    }
                                                    Text(
                                                        text = function.label(strings),
                                                        style = MaterialTheme.typography.labelMedium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                        }
                                        if (row.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { iconOnly = !iconOnly }
                                        .padding(end = 8.dp),
                            ) {
                                Checkbox(
                                    checked = iconOnly,
                                    onCheckedChange = null,
                                )
                                Text(strings.editorQuickBarIconOnly, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = canSave,
                onClick = {
                    val id = initial?.id ?: newEditorQuickBarItemId()
                    val item =
                        when (kind) {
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
                    onSave(item)
                },
            ) {
                Text(strings.save)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.cancel) }
        },
        shape = RoundedCornerShape(20.dp),
    )
}
