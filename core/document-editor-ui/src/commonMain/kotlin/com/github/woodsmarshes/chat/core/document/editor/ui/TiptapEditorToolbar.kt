package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatAlignLeft
import androidx.compose.material.icons.automirrored.outlined.FormatAlignRight
import androidx.compose.material.icons.automirrored.outlined.FormatIndentDecrease
import androidx.compose.material.icons.automirrored.outlined.FormatIndentIncrease
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DataObject
import androidx.compose.material.icons.outlined.FormatAlignCenter
import androidx.compose.material.icons.outlined.FormatAlignJustify
import androidx.compose.material.icons.outlined.FormatBold
import androidx.compose.material.icons.outlined.FormatItalic
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.FormatStrikethrough
import androidx.compose.material.icons.outlined.FormatUnderlined
import androidx.compose.material.icons.outlined.Highlight
import androidx.compose.material.icons.outlined.HorizontalRule
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import com.github.woodsmarshes.chat.core.document.TiptapMark
import com.github.woodsmarshes.chat.core.document.TiptapTextAlign
import com.github.woodsmarshes.chat.core.document.editor.EditorLineType
import com.github.woodsmarshes.chat.core.document.editor.EditorListKind
import com.github.woodsmarshes.chat.core.document.editor.EditorMarkKind
import com.github.woodsmarshes.chat.core.document.editor.TiptapEditorState
import com.github.woodsmarshes.chat.core.document.editor.canIndentListItem
import com.github.woodsmarshes.chat.core.document.editor.canOutdentListItem
import com.github.woodsmarshes.chat.core.document.editor.indentListItem
import com.github.woodsmarshes.chat.core.document.editor.insertHorizontalRule
import com.github.woodsmarshes.chat.core.document.editor.outdentListItem
import com.github.woodsmarshes.chat.core.document.editor.setHeading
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
import com.github.woodsmarshes.chat.core.ui.components.AppTooltip
import com.github.woodsmarshes.chat.core.ui.components.AppTooltipPosition
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import com.github.woodsmarshes.chat.lyricist.Strings

/**
 * Non-focus-stealing formatting toolbar for [TiptapNativeEditor].
 *
 * The toolbar lays out a single row measured against its actual width: high-priority actions stay
 * inline while lower-priority actions move into a grouped overflow menu before the row would
 * wrap or scroll. Inline items never wrap or scroll horizontally; inline actions carry a Material
 * 3 tooltip with their keyboard shortcut when one exists, and overflow items list their name and
 * shortcut. Buttons use tap-gesture handlers without focus targets so clicking them leaves the
 * text field's focus and selection intact. Clicking a link in the editor opens a floating URL
 * editor anchored to the link action, matching the web editor's link popover.
 */
@Composable
fun TiptapEditorToolbar(
    binding: TiptapEditorBinding,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    editorFocusRequester: FocusRequester? = null,
    onRequestImage: (() -> Unit)? = null,
    onLinkEditorToggle: ((href: String) -> Unit)? = null,
    onLinkEditorAnchorChanged: ((Rect) -> Unit)? = null,
    backgroundColor: Color = MaterialTheme.colorScheme.surface,
    horizontalPadding: Dp = TOOLBAR_HORIZONTAL_PADDING,
    itemSpacing: Dp = TOOLBAR_ITEM_SPACING,
    showBottomDivider: Boolean = true,
) {
    val engine = binding.engine
    val editorState by remember(binding) {
        derivedStateOf {
            val snapshot = binding.snapshot
            val currentEngine = binding.engine
            val lineIndex = currentEngine.currentLine?.index
            val line =
                lineIndex?.let {
                    snapshot.document.presentation.lines
                        .getOrNull(it)
                }
            ToolbarEditorState(
                activeMarks = currentEngine.activeMarks,
                canUndo = currentEngine.canUndo,
                canRedo = currentEngine.canRedo,
                headingLevel = line?.headingLevel,
                isCodeBlock = line?.kind == EditorLineType.CODE_BLOCK,
                listKind = line?.listKind,
                listMarkerPresent = line?.listMarker != null,
                nonEmptyListMarker = !line?.listMarker.isNullOrEmpty(),
                taskChecked = line?.taskChecked,
                textAlign = line?.textAlign,
                quoteDepth = line?.quoteDepth ?: 0,
                canIndentListItem = currentEngine.canIndentListItem(),
                canOutdentListItem = currentEngine.canOutdentListItem(),
            )
        }
    }
    val activeMarks = editorState.activeMarks
    val activeLink = activeMarks.filterIsInstance<TiptapMark.Link>().firstOrNull()
    val hasLink = activeLink != null
    val colors = MaterialTheme.colorScheme
    val strings = LocalStrings.current

    var headingMenuOpen by remember { mutableStateOf(false) }
    var overflowMenuOpen by remember { mutableStateOf(false) }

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
            headingMenuOpen = false
            overflowMenuOpen = false
        }
    }

    val actions =
        buildList {
            add(
                ToolbarAction(
                    key = "undo",
                    icon = Icons.AutoMirrored.Outlined.Undo,
                    label = strings.editorToolbarUndo,
                    shortcut = editorShortcut("Z"),
                    enabled = enabled && editorState.canUndo,
                    tier = 0,
                    group = 0,
                    onClick = { command { undo() } },
                ),
            )
            add(
                ToolbarAction(
                    key = "redo",
                    icon = Icons.AutoMirrored.Outlined.Redo,
                    label = strings.editorToolbarRedo,
                    shortcut = editorShortcut("Z", shift = true),
                    enabled = enabled && editorState.canRedo,
                    tier = 0,
                    group = 0,
                    onClick = { command { redo() } },
                ),
            )
            add(
                ToolbarAction(
                    key = "bold",
                    icon = Icons.Outlined.FormatBold,
                    label = strings.editorToolbarBold,
                    shortcut = editorShortcut("B"),
                    active = activeMarks.any { it.type == EditorMarkKind.BOLD.type },
                    enabled = enabled,
                    tier = 0,
                    group = 1,
                    onClick = { command { toggleBold() } },
                ),
            )
            add(
                ToolbarAction(
                    key = "italic",
                    icon = Icons.Outlined.FormatItalic,
                    label = strings.editorToolbarItalic,
                    shortcut = editorShortcut("I"),
                    active = activeMarks.any { it.type == EditorMarkKind.ITALIC.type },
                    enabled = enabled,
                    tier = 0,
                    group = 1,
                    onClick = { command { toggleItalic() } },
                ),
            )
            add(
                ToolbarAction(
                    key = "underline",
                    icon = Icons.Outlined.FormatUnderlined,
                    label = strings.editorToolbarUnderline,
                    shortcut = editorShortcut("U"),
                    active = activeMarks.any { it.type == EditorMarkKind.UNDERLINE.type },
                    enabled = enabled,
                    tier = 0,
                    group = 1,
                    onClick = { command { toggleUnderline() } },
                ),
            )
            add(
                ToolbarAction(
                    key = "strike",
                    icon = Icons.Outlined.FormatStrikethrough,
                    label = strings.editorToolbarStrike,
                    shortcut = editorShortcut("S", shift = true),
                    active = activeMarks.any { it.type == EditorMarkKind.STRIKE.type },
                    enabled = enabled,
                    tier = 1,
                    group = 1,
                    onClick = { command { toggleStrike() } },
                ),
            )
            add(
                ToolbarAction(
                    key = "code",
                    icon = Icons.Outlined.Code,
                    label = strings.editorToolbarInlineCode,
                    shortcut = editorShortcut("E"),
                    active = activeMarks.any { it.type == EditorMarkKind.CODE.type },
                    enabled = enabled,
                    tier = 1,
                    group = 1,
                    onClick = { command { toggleCode() } },
                ),
            )
            add(
                ToolbarAction(
                    key = "highlight",
                    icon = Icons.Outlined.Highlight,
                    label = strings.editorToolbarHighlight,
                    active = activeMarks.any { it.type == EditorMarkKind.HIGHLIGHT.type },
                    enabled = enabled,
                    tier = 1,
                    group = 1,
                    onClick = { command { toggleHighlight("#ffcc00") } },
                ),
            )
            add(
                ToolbarAction(
                    key = "link",
                    icon = Icons.Outlined.Link,
                    label = if (hasLink) strings.editorToolbarLinkEdit else strings.editorToolbarLinkAdd,
                    active = hasLink,
                    enabled = enabled && onLinkEditorToggle != null,
                    tier = 0,
                    group = 1,
                    onClick = {
                        onLinkEditorToggle?.invoke(activeLink?.href.orEmpty())
                    },
                ),
            )
            add(
                ToolbarAction(
                    key = "bullet-list",
                    icon = Icons.AutoMirrored.Outlined.FormatListBulleted,
                    label = strings.editorToolbarBulletList,
                    shortcut = editorShortcut("8", shift = true),
                    active =
                        editorState.listMarkerPresent &&
                            editorState.taskChecked == null &&
                            editorState.nonEmptyListMarker &&
                            editorState.listKind == EditorListKind.BULLET,
                    enabled = enabled,
                    tier = 1,
                    group = 2,
                    onClick = { command { toggleBulletList() } },
                ),
            )
            add(
                ToolbarAction(
                    key = "ordered-list",
                    icon = Icons.Outlined.FormatListNumbered,
                    label = strings.editorToolbarOrderedList,
                    shortcut = editorShortcut("7", shift = true),
                    active = editorState.listKind == EditorListKind.ORDERED,
                    enabled = enabled,
                    tier = 1,
                    group = 2,
                    onClick = { command { toggleOrderedList() } },
                ),
            )
            add(
                ToolbarAction(
                    key = "task-list",
                    icon = Icons.Outlined.Checklist,
                    label = strings.editorToolbarTaskList,
                    shortcut = editorShortcut("9", shift = true),
                    active = editorState.listKind == EditorListKind.TASK,
                    enabled = enabled,
                    tier = 2,
                    group = 2,
                    onClick = { command { toggleTaskList() } },
                ),
            )
            add(
                ToolbarAction(
                    key = "quote",
                    icon = Icons.Outlined.FormatQuote,
                    label = strings.editorToolbarQuote,
                    shortcut = editorShortcut("B", shift = true),
                    active = editorState.quoteDepth > 0,
                    enabled = enabled,
                    tier = 2,
                    group = 2,
                    onClick = { command { toggleBlockquote() } },
                ),
            )
            add(
                ToolbarAction(
                    key = "code-block",
                    icon = Icons.Outlined.DataObject,
                    label = strings.editorToolbarCodeBlock,
                    shortcut = editorShortcut("C", alt = true),
                    active = editorState.isCodeBlock,
                    enabled = enabled,
                    tier = 2,
                    group = 2,
                    onClick = { command { toggleCodeBlock() } },
                ),
            )
            add(
                ToolbarAction(
                    key = "align-left",
                    icon = Icons.AutoMirrored.Outlined.FormatAlignLeft,
                    label = strings.editorToolbarAlignLeft,
                    active = editorState.textAlign == null || editorState.textAlign == TiptapTextAlign.LEFT,
                    enabled = enabled,
                    tier = 2,
                    group = 3,
                    onClick = { command { setTextAlign(TiptapTextAlign.LEFT) } },
                ),
            )
            add(
                ToolbarAction(
                    key = "align-center",
                    icon = Icons.Outlined.FormatAlignCenter,
                    label = strings.editorToolbarAlignCenter,
                    active = editorState.textAlign == TiptapTextAlign.CENTER,
                    enabled = enabled,
                    tier = 2,
                    group = 3,
                    onClick = { command { setTextAlign(TiptapTextAlign.CENTER) } },
                ),
            )
            add(
                ToolbarAction(
                    key = "align-right",
                    icon = Icons.AutoMirrored.Outlined.FormatAlignRight,
                    label = strings.editorToolbarAlignRight,
                    active = editorState.textAlign == TiptapTextAlign.RIGHT,
                    enabled = enabled,
                    tier = 2,
                    group = 3,
                    onClick = { command { setTextAlign(TiptapTextAlign.RIGHT) } },
                ),
            )
            add(
                ToolbarAction(
                    key = "align-justify",
                    icon = Icons.Outlined.FormatAlignJustify,
                    label = strings.editorToolbarAlignJustify,
                    active = editorState.textAlign == TiptapTextAlign.JUSTIFY,
                    enabled = enabled,
                    tier = 3,
                    group = 3,
                    onClick = { command { setTextAlign(TiptapTextAlign.JUSTIFY) } },
                ),
            )
            add(
                ToolbarAction(
                    key = "horizontal-rule",
                    icon = Icons.Outlined.HorizontalRule,
                    label = strings.editorToolbarHorizontalRule,
                    enabled = enabled,
                    tier = 3,
                    group = 4,
                    onClick = { command { insertHorizontalRule() } },
                ),
            )
            if (onRequestImage != null) {
                add(
                    ToolbarAction(
                        key = "image",
                        icon = Icons.Outlined.Image,
                        label = strings.editorToolbarInsertImage,
                        enabled = enabled,
                        tier = 3,
                        group = 4,
                        onClick = onRequestImage,
                    ),
                )
            }
            if (editorState.listMarkerPresent || editorState.taskChecked != null) {
                add(
                    ToolbarAction(
                        key = "indent-list",
                        icon = Icons.AutoMirrored.Outlined.FormatIndentIncrease,
                        label = strings.editorToolbarIndent,
                        shortcut = "Tab",
                        enabled = enabled && editorState.canIndentListItem,
                        tier = 3,
                        group = 4,
                        onClick = { command { indentListItem() } },
                    ),
                )
                add(
                    ToolbarAction(
                        key = "outdent-list",
                        icon = Icons.AutoMirrored.Outlined.FormatIndentDecrease,
                        label = strings.editorToolbarOutdent,
                        shortcut = "Shift+Tab",
                        enabled = enabled && editorState.canOutdentListItem,
                        tier = 3,
                        group = 4,
                        onClick = { command { outdentListItem() } },
                    ),
                )
            }
        }

    val headingButtonWidth =
        TOOLBAR_BUTTON_WIDTH * LocalDensity.current.fontScale.coerceAtLeast(1f)
    val entries = buildToolbarEntries(actions, headingButtonWidth)

    fun reportLinkAnchor(coordinates: LayoutCoordinates) {
        val callback = onLinkEditorAnchorChanged ?: return
        val origin = coordinates.positionInRoot()
        callback(
            Rect(
                left = origin.x,
                top = origin.y,
                right = origin.x + coordinates.size.width,
                bottom = origin.y + coordinates.size.height,
            ),
        )
    }

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .background(backgroundColor),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val layout =
                computeToolbarLayout(
                    entries = entries,
                    maxWidth = maxWidth,
                    horizontalPadding = horizontalPadding,
                    itemSpacing = itemSpacing,
                )
            val linkActionInOverflow = layout.overflowActions.any { it.key == "link" }
            LaunchedEffect(layout.overflowActions.isEmpty()) {
                if (layout.overflowActions.isEmpty()) overflowMenuOpen = false
            }
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(TOOLBAR_HEIGHT)
                        .padding(horizontal = horizontalPadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(itemSpacing),
            ) {
                var lastGroup: Int? = null
                layout.visibleEntries.forEach { entry ->
                    if (lastGroup != null && entry.group != lastGroup) {
                        ToolbarSeparator()
                    }
                    lastGroup = entry.group
                    when (entry) {
                        is HeadingEntry -> {
                            HeadingMenu(
                                headingLevel = editorState.headingLevel,
                                enabled = enabled,
                                expanded = headingMenuOpen,
                                onOpen = { headingMenuOpen = true },
                                onDismiss = {
                                    headingMenuOpen = false
                                    restoreFocus()
                                },
                                onSelect = { block ->
                                    headingMenuOpen = false
                                    command(block)
                                },
                                width = entry.width,
                            )
                        }

                        is ActionEntry -> {
                            val action = entry.action
                            if (action.key == "link") {
                                Box(
                                    modifier =
                                        Modifier.onGloballyPositioned { coordinates ->
                                            if (!linkActionInOverflow) reportLinkAnchor(coordinates)
                                        },
                                ) {
                                    ToolbarActionButton(action)
                                }
                            } else {
                                ToolbarActionButton(action)
                            }
                        }
                    }
                }

                if (layout.overflowActions.isNotEmpty()) {
                    ToolbarSeparator()
                    Box(
                        modifier =
                            Modifier.onGloballyPositioned { coordinates ->
                                if (linkActionInOverflow) reportLinkAnchor(coordinates)
                            },
                    ) {
                        AppTooltip(
                            text = strings.editorToolbarMoreFormats,
                            position = AppTooltipPosition.Below,
                        ) {
                            ToolbarIconButton(
                                icon = Icons.Default.MoreVert,
                                label = strings.editorToolbarMoreFormats,
                                enabled = enabled,
                                onClick = { overflowMenuOpen = true },
                            )
                        }
                        DropdownMenu(
                            expanded = overflowMenuOpen,
                            onDismissRequest = {
                                overflowMenuOpen = false
                                restoreFocus()
                            },
                            properties = PopupProperties(focusable = false),
                            modifier = Modifier.widthIn(min = TOOLBAR_MENU_MIN_WIDTH),
                        ) {
                            val groupedActions = layout.overflowActions.groupBy { it.group }
                            val sections =
                                TOOLBAR_MENU_GROUPS.mapNotNull { group ->
                                    groupedActions[group]?.let { actions ->
                                        toolbarMenuGroupTitle(group, strings) to actions
                                    }
                                }
                            sections.forEachIndexed { index, (title, groupActions) ->
                                if (index > 0) {
                                    HorizontalDivider(
                                        color = colors.outlineVariant.copy(alpha = 0.5f),
                                        modifier = Modifier.padding(vertical = 4.dp),
                                    )
                                }
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                )
                                groupActions.forEach { action ->
                                    DropdownMenuItem(
                                        text = {
                                            ToolbarMenuLabel(
                                                text = action.label,
                                                shortcut = action.shortcut,
                                                enabled = action.enabled,
                                            )
                                        },
                                        onClick = {
                                            overflowMenuOpen = false
                                            action.onClick()
                                        },
                                        modifier =
                                            if (action.active != null) {
                                                Modifier.semantics {
                                                    stateDescription =
                                                        if (action.active) {
                                                            strings.editorToolbarStateOn
                                                        } else {
                                                            strings.editorToolbarStateOff
                                                        }
                                                }
                                            } else {
                                                Modifier
                                            },
                                        enabled = action.enabled,
                                        leadingIcon = {
                                            Icon(
                                                imageVector = action.icon,
                                                contentDescription = null,
                                                tint =
                                                    when {
                                                        !action.enabled -> colors.onSurface.copy(alpha = 0.38f)
                                                        action.active == true -> colors.primary
                                                        else -> colors.onSurfaceVariant
                                                    },
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        if (showBottomDivider) {
            HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
        }
    }
}

private val TOOLBAR_BUTTON_WIDTH = 36.dp
private val TOOLBAR_SEPARATOR_WIDTH = 9.dp
private val TOOLBAR_ITEM_SPACING = 2.dp
private val TOOLBAR_HORIZONTAL_PADDING = 8.dp
private val TOOLBAR_HEIGHT = 44.dp
private val TOOLBAR_MENU_MIN_WIDTH = 230.dp

private val TOOLBAR_MENU_GROUPS = listOf(0, 1, 2, 3, 4)

private fun toolbarMenuGroupTitle(
    group: Int,
    strings: Strings,
): String =
    when (group) {
        0 -> strings.editorToolbarGroupHistory
        1 -> strings.editorToolbarGroupTextStyle
        2 -> strings.editorToolbarGroupParagraphList
        3 -> strings.editorToolbarGroupAlign
        4 -> strings.editorToolbarGroupInsertIndent
        else -> ""
    }

private data class ToolbarEditorState(
    val activeMarks: List<TiptapMark>,
    val canUndo: Boolean,
    val canRedo: Boolean,
    val headingLevel: Int?,
    val isCodeBlock: Boolean,
    val listKind: EditorListKind?,
    val listMarkerPresent: Boolean,
    val nonEmptyListMarker: Boolean,
    val taskChecked: Boolean?,
    val textAlign: TiptapTextAlign?,
    val quoteDepth: Int,
    val canIndentListItem: Boolean,
    val canOutdentListItem: Boolean,
)

private data class ToolbarAction(
    val key: String,
    val icon: ImageVector,
    val label: String,
    val shortcut: String? = null,
    val active: Boolean? = null,
    val enabled: Boolean = true,
    val tier: Int,
    val group: Int,
    val onClick: () -> Unit,
)

private sealed interface ToolbarEntry {
    val group: Int
    val tier: Int
    val width: Dp
}

private data class ActionEntry(
    val action: ToolbarAction,
) : ToolbarEntry {
    override val group: Int get() = action.group
    override val tier: Int get() = action.tier
    override val width: Dp get() = TOOLBAR_BUTTON_WIDTH
}

private data class HeadingEntry(
    override val width: Dp,
) : ToolbarEntry {
    override val group: Int = 1
    override val tier: Int = 0
}

private data class ToolbarLayout(
    val visibleEntries: List<ToolbarEntry>,
    val overflowActions: List<ToolbarAction>,
)

private fun buildToolbarEntries(
    actions: List<ToolbarAction>,
    headingWidth: Dp,
): List<ToolbarEntry> =
    buildList {
        var headingInserted = false
        actions.forEach { action ->
            if (!headingInserted && action.group == 1) {
                add(HeadingEntry(headingWidth))
                headingInserted = true
            }
            add(ActionEntry(action))
        }
    }

/**
 * Keeps inline entries while they fit beside the overflow button, hiding larger [ToolbarEntry.tier]
 * values first and later entries first within a tier. [HeadingEntry] is never hidden.
 */
private fun computeToolbarLayout(
    entries: List<ToolbarEntry>,
    maxWidth: Dp,
    horizontalPadding: Dp,
    itemSpacing: Dp,
): ToolbarLayout {
    if (
        entries.toolbarWidth(
            includeOverflowButton = false,
            horizontalPadding = horizontalPadding,
            itemSpacing = itemSpacing,
        ) <= maxWidth
    ) {
        return ToolbarLayout(visibleEntries = entries, overflowActions = emptyList())
    }
    val visible = entries.toMutableList()
    val hideOrder =
        entries
            .withIndex()
            .filter { (_, entry) -> entry !is HeadingEntry }
            .sortedWith(
                compareByDescending<IndexedValue<ToolbarEntry>> { it.value.tier }
                    .thenByDescending { it.index },
            )
    for ((_, entry) in hideOrder) {
        if (
            visible.toolbarWidth(
                includeOverflowButton = true,
                horizontalPadding = horizontalPadding,
                itemSpacing = itemSpacing,
            ) <= maxWidth
        ) {
            break
        }
        visible.remove(entry)
    }
    val visibleKeys =
        visible
            .mapNotNull { entry ->
                (entry as? ActionEntry)?.action?.key
            }.toSet()
    val overflowActions =
        entries
            .mapNotNull { entry ->
                (entry as? ActionEntry)?.action
            }.filter { it.key !in visibleKeys }
    return ToolbarLayout(visibleEntries = visible, overflowActions = overflowActions)
}

private fun List<ToolbarEntry>.toolbarWidth(
    includeOverflowButton: Boolean,
    horizontalPadding: Dp,
    itemSpacing: Dp,
): Dp {
    var width = horizontalPadding * 2
    var children = 0
    var lastGroup: Int? = null
    for (entry in this) {
        if (lastGroup != null && entry.group != lastGroup) {
            width += TOOLBAR_SEPARATOR_WIDTH
            children++
        }
        width += entry.width
        children++
        lastGroup = entry.group
    }
    if (includeOverflowButton) {
        width += TOOLBAR_SEPARATOR_WIDTH + TOOLBAR_BUTTON_WIDTH
        children += 2
    }
    if (children > 1) {
        width += itemSpacing * (children - 1)
    }
    return width
}

@Composable
private fun HeadingMenu(
    headingLevel: Int?,
    enabled: Boolean,
    expanded: Boolean,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
    onSelect: (TiptapEditorState.() -> Unit) -> Unit,
    width: Dp,
) {
    val strings = LocalStrings.current
    Box {
        ToolbarTextButton(
            text = if (headingLevel != null) "H$headingLevel" else "P",
            label = strings.editorToolbarParagraphStyle,
            modifier = Modifier.width(width),
            enabled = enabled,
            active = headingLevel != null,
            onClick = onOpen,
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismiss,
            properties = PopupProperties(focusable = false),
            modifier = Modifier.widthIn(min = TOOLBAR_MENU_MIN_WIDTH),
        ) {
            DropdownMenuItem(
                text = {
                    ToolbarMenuLabel(
                        text = strings.editorToolbarParagraph,
                        shortcut = editorShortcut("0", alt = true),
                    )
                },
                onClick = { onSelect { setParagraph() } },
            )
            for (level in 1..6) {
                DropdownMenuItem(
                    text = {
                        ToolbarMenuLabel(
                            text = strings.editorToolbarHeading(level.toString()),
                            shortcut = editorShortcut(level.toString(), alt = true),
                        )
                    },
                    onClick = { onSelect { setHeading(level) } },
                )
            }
        }
    }
}

@Composable
private fun ToolbarMenuLabel(
    text: String,
    shortcut: String?,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = text,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (shortcut != null) {
            Text(
                text = shortcut,
                style = MaterialTheme.typography.labelSmall,
                color =
                    if (enabled) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                    },
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ToolbarActionButton(action: ToolbarAction) {
    AppTooltip(
        text = action.label,
        shortcut = action.shortcut,
        position = AppTooltipPosition.Below,
    ) {
        ToolbarIconButton(
            icon = action.icon,
            label = action.label,
            enabled = action.enabled,
            active = action.active,
            onClick = action.onClick,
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
    val strings = LocalStrings.current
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
            !enabled -> colors.onSurface.copy(alpha = 0.38f)
            active == true -> colors.primary
            else -> colors.onSurfaceVariant
        }
    val currentOnClickState = rememberUpdatedState(onClick)
    Box(
        modifier =
            modifier
                .size(TOOLBAR_BUTTON_WIDTH)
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
                        stateDescription =
                            if (active) strings.editorToolbarStateOn else strings.editorToolbarStateOff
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
            modifier = Modifier.size(20.dp),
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
    val strings = LocalStrings.current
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
    AppTooltip(
        text = label,
        position = AppTooltipPosition.Below,
    ) {
        Box(
            modifier =
                modifier
                    .height(TOOLBAR_BUTTON_WIDTH)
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
                            stateDescription =
                                if (active) strings.editorToolbarStateOn else strings.editorToolbarStateOff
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
                        !enabled -> colors.onSurface.copy(alpha = 0.38f)
                        active == true -> colors.primary
                        else -> colors.onSurfaceVariant
                    },
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun ToolbarSeparator() {
    Box(
        modifier =
            Modifier
                .width(TOOLBAR_SEPARATOR_WIDTH)
                .height(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier
                    .width(1.dp)
                    .height(20.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        )
    }
}
