package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DataObject
import androidx.compose.material.icons.outlined.FormatAlignCenter
import androidx.compose.material.icons.outlined.FormatAlignJustify
import androidx.compose.material.icons.outlined.FormatAlignLeft
import androidx.compose.material.icons.outlined.FormatAlignRight
import androidx.compose.material.icons.outlined.FormatBold
import androidx.compose.material.icons.outlined.FormatItalic
import androidx.compose.material.icons.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.FormatStrikethrough
import androidx.compose.material.icons.outlined.FormatUnderlined
import androidx.compose.material.icons.outlined.Highlight
import androidx.compose.material.icons.outlined.HorizontalRule
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Redo
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.document.TiptapTextAlign
import com.github.woodsmarshes.chat.core.document.editor.EditorMarkKind
import com.github.woodsmarshes.chat.core.document.editor.EditorTrigger
import com.github.woodsmarshes.chat.core.document.editor.TiptapEditorState
import com.github.woodsmarshes.chat.core.document.editor.indentListItem
import com.github.woodsmarshes.chat.core.document.editor.insertHorizontalRule
import com.github.woodsmarshes.chat.core.document.editor.outdentListItem
import com.github.woodsmarshes.chat.core.document.editor.removeLink
import com.github.woodsmarshes.chat.core.document.editor.setCodeBlock
import com.github.woodsmarshes.chat.core.document.editor.setHeading
import com.github.woodsmarshes.chat.core.document.editor.setLink
import com.github.woodsmarshes.chat.core.document.editor.setParagraph
import com.github.woodsmarshes.chat.core.document.editor.setTextAlign
import com.github.woodsmarshes.chat.core.document.editor.toggleBlockquote
import com.github.woodsmarshes.chat.core.document.editor.toggleBold
import com.github.woodsmarshes.chat.core.document.editor.toggleBulletList
import com.github.woodsmarshes.chat.core.document.editor.toggleCode
import com.github.woodsmarshes.chat.core.document.editor.toggleCodeBlock
import com.github.woodsmarshes.chat.core.document.editor.toggleHighlight
import com.github.woodsmarshes.chat.core.document.editor.toggleItalic
import com.github.woodsmarshes.chat.core.document.editor.toggleOrderedList
import com.github.woodsmarshes.chat.core.document.editor.toggleStrike
import com.github.woodsmarshes.chat.core.document.editor.toggleTaskList
import com.github.woodsmarshes.chat.core.document.editor.toggleUnderline
import com.github.woodsmarshes.chat.core.document.editor.ui.TiptapEditorBinding

/**
 * Non-focus-stealing formatting toolbar for [TiptapNativeEditor].
 *
 * Buttons use tap-gesture handlers without focus targets so clicking them keeps the text field's
 * focus and selection intact. Commands sync the current buffer selection into the engine before
 * executing so formatting always applies to what the user sees selected.
 */
@Composable
fun TiptapEditorToolbar(
    binding: TiptapEditorBinding,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    editorFocusRequester: FocusRequester? = null,
    onRequestImage: (() -> Unit)? = null,
    extraActions: @Composable RowScope.() -> Unit = {},
) {
    val snapshot = binding.snapshot
    val engine = binding.engine
    val activeMarks = engine.activeMarks
    val lineIndex = engine.currentLine?.index
    val line =
        lineIndex?.let {
            snapshot.document.presentation.lines
                .getOrNull(it)
        }
    val headingLevel = line?.headingLevel
    val isCodeBlock = line?.kind == com.github.woodsmarshes.chat.core.document.editor.EditorLineType.CODE_BLOCK
    val listMarker = line?.listMarker
    val taskChecked = line?.taskChecked
    val textAlign = line?.textAlign
    val hasLink = activeMarks.any { it.type == EditorMarkKind.LINK.type }
    val colors = MaterialTheme.colorScheme

    var headingMenuOpen by remember { mutableStateOf(false) }
    var linkDialogOpen by remember { mutableStateOf(false) }
    var linkValue by remember { mutableStateOf("") }

    fun restoreFocus() {
        editorFocusRequester?.requestFocus()
    }

    fun command(block: TiptapEditorState.() -> Unit) {
        if (!enabled) return
        binding.performCommand(block)
        restoreFocus()
    }

    LaunchedEffect(enabled) {
        if (!enabled) {
            linkDialogOpen = false
            headingMenuOpen = false
        }
    }

    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .background(colors.surface)
                .border(1.dp, colors.outlineVariant.copy(alpha = 0.5f))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        ToolbarIconButton(
            enabled = enabled && engine.canUndo,
            icon = Icons.Outlined.Undo,
            label = "撤销",
            onClick = { command { undo() } },
        )
        ToolbarIconButton(
            enabled = enabled && engine.canRedo,
            icon = Icons.Outlined.Redo,
            label = "重做",
            onClick = { command { redo() } },
        )
        ToolbarSeparator()
        Box {
            ToolbarTextButton(
                text = if (headingLevel != null) "H$headingLevel" else "P",
                label = "段落样式",
                enabled = enabled,
                active = headingLevel != null,
                onClick = { headingMenuOpen = true },
            )
            DropdownMenu(
                expanded = headingMenuOpen,
                onDismissRequest = {
                    headingMenuOpen = false
                    restoreFocus()
                },
            ) {
                DropdownMenuItem(
                    text = { Text("正文") },
                    onClick = {
                        headingMenuOpen = false
                        command { setParagraph() }
                    },
                )
                for (level in 1..6) {
                    DropdownMenuItem(
                        text = { Text("标题 $level") },
                        onClick = {
                            headingMenuOpen = false
                            command { setHeading(level) }
                        },
                    )
                }
            }
        }
        ToolbarSeparator()
        ToolbarIconButton(
            enabled = enabled,
            icon = Icons.Outlined.FormatBold,
            label = "加粗",
            active = activeMarks.any { it.type == EditorMarkKind.BOLD.type },
            onClick = { command { toggleBold() } },
        )
        ToolbarIconButton(
            enabled = enabled,
            icon = Icons.Outlined.FormatItalic,
            label = "斜体",
            active = activeMarks.any { it.type == EditorMarkKind.ITALIC.type },
            onClick = { command { toggleItalic() } },
        )
        ToolbarIconButton(
            enabled = enabled,
            icon = Icons.Outlined.FormatUnderlined,
            label = "下划线",
            active = activeMarks.any { it.type == EditorMarkKind.UNDERLINE.type },
            onClick = { command { toggleUnderline() } },
        )
        ToolbarIconButton(
            enabled = enabled,
            icon = Icons.Outlined.FormatStrikethrough,
            label = "删除线",
            active = activeMarks.any { it.type == EditorMarkKind.STRIKE.type },
            onClick = { command { toggleStrike() } },
        )
        ToolbarIconButton(
            enabled = enabled,
            icon = Icons.Outlined.Code,
            label = "行内代码",
            active = activeMarks.any { it.type == EditorMarkKind.CODE.type },
            onClick = { command { toggleCode() } },
        )
        ToolbarIconButton(
            enabled = enabled,
            icon = Icons.Outlined.Highlight,
            label = "高亮",
            active = activeMarks.any { it.type == EditorMarkKind.HIGHLIGHT.type },
            onClick = { command { toggleHighlight("#ffcc00") } },
        )
        ToolbarIconButton(
            enabled = enabled,
            icon = if (hasLink) Icons.Outlined.LinkOff else Icons.Outlined.Link,
            label = if (hasLink) "移除链接" else "添加链接",
            active = hasLink,
            onClick = {
                if (hasLink) {
                    command { removeLink() }
                } else {
                    linkValue = ""
                    linkDialogOpen = true
                }
            },
        )
        ToolbarSeparator()
        ToolbarIconButton(
            enabled = enabled,
            icon = Icons.Outlined.FormatListBulleted,
            label = "无序列表",
            active =
                listMarker != null && taskChecked == null && listMarker != "" &&
                    line?.listKind == com.github.woodsmarshes.chat.core.document.editor.EditorListKind.BULLET,
            onClick = { command { toggleBulletList() } },
        )
        ToolbarIconButton(
            enabled = enabled,
            icon = Icons.Outlined.FormatListNumbered,
            label = "有序列表",
            active = line?.listKind == com.github.woodsmarshes.chat.core.document.editor.EditorListKind.ORDERED,
            onClick = { command { toggleOrderedList() } },
        )
        ToolbarIconButton(
            enabled = enabled,
            icon = Icons.Outlined.Checklist,
            label = "任务列表",
            active = line?.listKind == com.github.woodsmarshes.chat.core.document.editor.EditorListKind.TASK,
            onClick = { command { toggleTaskList() } },
        )
        ToolbarIconButton(
            enabled = enabled,
            icon = Icons.Outlined.FormatQuote,
            label = "引用",
            active = (line?.quoteDepth ?: 0) > 0,
            onClick = { command { toggleBlockquote() } },
        )
        ToolbarIconButton(
            enabled = enabled,
            icon = Icons.Outlined.DataObject,
            label = "代码块",
            active = isCodeBlock,
            onClick = { command { toggleCodeBlock() } },
        )
        ToolbarSeparator()
        ToolbarIconButton(
            enabled = enabled,
            icon = Icons.Outlined.FormatAlignLeft,
            label = "左对齐",
            active = textAlign == TiptapTextAlign.LEFT,
            onClick = { command { setTextAlign(TiptapTextAlign.LEFT) } },
        )
        ToolbarIconButton(
            enabled = enabled,
            icon = Icons.Outlined.FormatAlignCenter,
            label = "居中对齐",
            active = textAlign == TiptapTextAlign.CENTER,
            onClick = { command { setTextAlign(TiptapTextAlign.CENTER) } },
        )
        ToolbarIconButton(
            enabled = enabled,
            icon = Icons.Outlined.FormatAlignRight,
            label = "右对齐",
            active = textAlign == TiptapTextAlign.RIGHT,
            onClick = { command { setTextAlign(TiptapTextAlign.RIGHT) } },
        )
        ToolbarIconButton(
            enabled = enabled,
            icon = Icons.Outlined.FormatAlignJustify,
            label = "两端对齐",
            active = textAlign == TiptapTextAlign.JUSTIFY,
            onClick = { command { setTextAlign(TiptapTextAlign.JUSTIFY) } },
        )
        ToolbarSeparator()
        ToolbarIconButton(
            enabled = enabled,
            icon = Icons.Outlined.HorizontalRule,
            label = "分割线",
            onClick = { command { insertHorizontalRule() } },
        )
        if (onRequestImage != null) {
            ToolbarIconButton(
                enabled = enabled,
                icon = Icons.Outlined.Image,
                label = "插入图片",
                onClick = onRequestImage,
            )
        }
        if (listMarker != null || taskChecked != null) {
            ToolbarSeparator()
            ToolbarTextButton(
                text = "缩进",
                label = "增加列表缩进",
                enabled = enabled,
                onClick = { command { indentListItem() } },
            )
            ToolbarTextButton(
                text = "取消缩进",
                label = "减少列表缩进",
                enabled = enabled,
                onClick = { command { outdentListItem() } },
            )
        }
        extraActions()
    }

    if (linkDialogOpen) {
        AlertDialog(
            onDismissRequest = {
                linkDialogOpen = false
                restoreFocus()
            },
            title = { Text("添加链接") },
            text = {
                OutlinedTextField(
                    value = linkValue,
                    onValueChange = { linkValue = it },
                    singleLine = true,
                    label = { Text("https://...") },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val href = linkValue.trim()
                        linkDialogOpen = false
                        if (href.isNotEmpty()) {
                            command { setLink(href) }
                        } else {
                            restoreFocus()
                        }
                    },
                ) { Text("应用") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        linkDialogOpen = false
                        restoreFocus()
                    },
                ) { Text("取消") }
            },
        )
    }
}

@Composable
private fun ToolbarIconButton(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    active: Boolean? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val background =
        when {
            !enabled -> Color.Transparent
            active == true -> colors.primary.copy(alpha = 0.14f)
            hovered -> colors.onSurface.copy(alpha = 0.08f)
            else -> Color.Transparent
        }
    val tint =
        when {
            !enabled -> colors.onSurface.copy(alpha = 0.32f)
            active == true -> colors.primary
            else -> colors.onSurfaceVariant
        }
    val currentOnClickState = rememberUpdatedState(onClick)
    Box(
        modifier =
            modifier
                .size(34.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(background)
                .hoverable(interactionSource, enabled = enabled)
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectTapGestures { currentOnClickState.value() }
                }.semantics {
                    contentDescription = label
                    role = Role.Button
                    if (active != null) {
                        stateDescription = if (active) "已开启" else "未开启"
                    }
                    if (enabled) {
                        onClick {
                            currentOnClickState.value()
                            true
                        }
                    } else {
                        disabled()
                    }
                },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(19.dp),
        )
    }
}

@Composable
private fun ToolbarTextButton(
    text: String,
    label: String,
    modifier: Modifier = Modifier,
    active: Boolean? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val background =
        when {
            !enabled -> Color.Transparent
            active == true -> colors.primary.copy(alpha = 0.14f)
            hovered -> colors.onSurface.copy(alpha = 0.08f)
            else -> Color.Transparent
        }
    val currentOnClickState = rememberUpdatedState(onClick)
    val spokenLabel = if (label.contains(text)) label else "$label, $text"
    Box(
        modifier =
            modifier
                .height(34.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(background)
                .hoverable(interactionSource, enabled = enabled)
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectTapGestures { currentOnClickState.value() }
                }.clearAndSetSemantics {
                    contentDescription = spokenLabel
                    role = Role.Button
                    if (active != null) {
                        stateDescription = if (active) "已开启" else "未开启"
                    }
                    if (enabled) {
                        onClick {
                            currentOnClickState.value()
                            true
                        }
                    } else {
                        disabled()
                    }
                }.padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color =
                when {
                    !enabled -> colors.onSurface.copy(alpha = 0.32f)
                    active == true -> colors.primary
                    else -> colors.onSurfaceVariant
                },
        )
    }
}

@Composable
private fun ToolbarSeparator() {
    Box(
        modifier =
            Modifier
                .padding(horizontal = 4.dp)
                .width(1.dp)
                .height(20.dp)
                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
    )
}
