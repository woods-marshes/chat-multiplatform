package com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.ui.components.AppTooltip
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
    val scrollState = rememberScrollState()
    val surfaceColor = MaterialTheme.colorScheme.surface
    FlowRow(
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
                }.padding(horizontal = 12.dp, vertical = QUICK_BAR_VERTICAL_PADDING),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (items.isEmpty()) {
            Text(
                text = "快捷栏为空，点击 + 添加常用文本或功能",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            )
        }
        items.forEachIndexed { index, item ->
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
                canMoveRight = index < items.lastIndex,
                onExecute = { onExecute(item) },
                onEdit = { onEdit(item) },
                onMoveLeft = { onMove(item, -1) },
                onMoveRight = { onMove(item, 1) },
                onDelete = { onDelete(item) },
                onRestoreEditorFocus = onRestoreEditorFocus,
            )
        }
        EditorQuickBarAddButton(
            enabled = items.size < MAX_EDITOR_QUICK_BAR_ITEMS,
            onAdd = onAdd,
        )
    }
}

@Composable
private fun EditorQuickBarAddButton(
    enabled: Boolean,
    onAdd: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val label = if (enabled) "新建快捷项" else "快捷项已达上限"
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
    var menuExpanded by remember(item.id) { mutableStateOf(false) }
    val function = item.function
    val icon = if (item.kind == EditorQuickBarItemKind.FUNCTION) quickBarFunctionIcon(function) else null
    val showLabel = item.kind == EditorQuickBarItemKind.TEXT || !item.iconOnly
    val label =
        when (item.kind) {
            EditorQuickBarItemKind.TEXT -> {
                item.displayTitle.ifBlank {
                    item.content
                        .lineSequence()
                        .map { it.trim() }
                        .firstOrNull { it.isNotEmpty() }
                        .orEmpty()
                }
            }

            EditorQuickBarItemKind.FUNCTION -> {
                item.title.ifBlank { function?.label.orEmpty() }
            }
        }
    val itemLabel = label.ifBlank { "快捷项" }
    val tooltipLabel = if (canExecute) itemLabel else "$itemLabel（只读不可用）"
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
                                        if (!canExecute) append("，只读不可用")
                                        if (shortcut != null) append(", $shortcut")
                                    }
                            }
                            if (!canExecute) {
                                stateDescription = "只读不可用"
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
                    text = { Text("编辑…") },
                    leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        onEdit()
                    },
                )
                DropdownMenuItem(
                    text = { Text("左移") },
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
                    text = { Text("右移") },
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
                    text = { Text("删除", color = colors.error) },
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

        null -> null
    }

private val dateFormatExamples =
    listOf(
        "yyyy-MM-dd HH:mm",
        "yyyy-M-d hh:mm",
    )

private val dateTokenHelp =
    listOf(
        "yyyy" to "四位年份",
        "yy" to "两位年份",
        "MM" to "两位月份",
        "M" to "不补零月份",
        "dd" to "两位日期",
        "d" to "不补零日期",
        "HH" to "24 小时（补零）",
        "H" to "24 小时",
        "hh" to "12 小时（补零）",
        "h" to "12 小时",
        "mm" to "两位分钟",
        "ss" to "两位秒",
    )

@Composable
internal fun EditorQuickBarItemDialog(
    initial: EditorQuickBarItem?,
    onDismiss: () -> Unit,
    onSave: (EditorQuickBarItem) -> Unit,
) {
    val now = remember { Clock.System.now() }
    val timeZone = remember { TimeZone.currentSystemDefault() }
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
    var contentValue by remember(initial) {
        mutableStateOf(
            TextFieldValue(
                text = initialText?.content.orEmpty(),
                selection = initialSelection,
            ),
        )
    }
    var description by remember(initial) { mutableStateOf(initial?.title.orEmpty()) }
    var selectedFunction by remember(initial) {
        mutableStateOf(initial?.function ?: EditorQuickBarFunction.UNDO)
    }
    var iconOnly by remember(initial) { mutableStateOf(initial?.iconOnly ?: false) }
    var dateHelpExpanded by remember { mutableStateOf(false) }

    fun insertTextToken(token: String) {
        val selection = contentValue.selection
        val start = selection.min
        val end = selection.max
        val text =
            contentValue.text.replaceRange(
                start,
                end,
                token,
            )
        val caret = start + token.length
        contentValue = TextFieldValue(text, selection = TextRange(caret, caret))
    }

    val canSave =
        when (kind) {
            EditorQuickBarItemKind.TEXT -> contentValue.text.isNotEmpty()
            EditorQuickBarItemKind.FUNCTION -> true
        }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (initial == null) "新建快捷项" else "编辑快捷项",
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
                        text = { Text("文本") },
                    )
                    Tab(
                        selected = kind == EditorQuickBarItemKind.FUNCTION,
                        onClick = { kind = EditorQuickBarItemKind.FUNCTION },
                        text = { Text("功能") },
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
                                value = contentValue,
                                onValueChange = { contentValue = it },
                                label = { Text("内容（必填）") },
                                modifier = Modifier.fillMaxWidth(),
                                minLines = 3,
                                maxLines = 6,
                            )
                            Text(
                                text =
                                    "内容里光标所在的位置，就是插入后光标的位置；也可以选中一段占位内容，" +
                                        "插入时用文章里选中的文字替换它。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedTextField(
                                value = description,
                                onValueChange = { description = it.take(MAX_EDITOR_QUICK_BAR_TITLE_LENGTH) },
                                label = { Text("简短描述（非必填）") },
                                placeholder = { Text("显示在快捷输入栏中") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                text = "可以在内容里加入日期和时间格式，使用快捷项时会替换成当时的时间。点击格式即可插入。",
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
                                            text = "示例输出：$sample",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                            TextButton(onClick = { dateHelpExpanded = !dateHelpExpanded }) {
                                Text(if (dateHelpExpanded) "收起日期和时间格式符" else "查看日期和时间格式符")
                            }
                            if (dateHelpExpanded) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    dateTokenHelp.chunked(2).forEach { row ->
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
                                EditorQuickBarFunction.entries.chunked(2).forEach { row ->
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
                                                        text = function.label,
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
                                Text("只显示图标", style = MaterialTheme.typography.bodyMedium)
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
                                val selection = contentValue.selection
                                val start = selection.min.coerceIn(0, contentValue.text.length)
                                val end = selection.max.coerceIn(0, contentValue.text.length)
                                EditorQuickBarItem(
                                    id = id,
                                    kind = EditorQuickBarItemKind.TEXT,
                                    content = contentValue.text,
                                    title = description.trim(),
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
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
        shape = RoundedCornerShape(20.dp),
    )
}
