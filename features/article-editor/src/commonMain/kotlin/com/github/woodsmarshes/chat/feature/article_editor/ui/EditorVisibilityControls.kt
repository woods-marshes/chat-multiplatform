package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.WidthNormal
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.ui.components.AppTooltip
import com.github.woodsmarshes.chat.core.ui.components.AppTooltipPosition
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts.EditorContentWidth
import com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts.EditorQuickBarConfig
import com.github.woodsmarshes.chat.lyricist.Strings

/** Below this width the editor top bar is too narrow for extra visibility toggles. */
internal val EDITOR_COMPACT_CHROME_BREAKPOINT = 680.dp

internal fun isCompactEditorChrome(
    windowWidthPx: Int,
    density: Density,
): Boolean = with(density) { windowWidthPx.toDp() < EDITOR_COMPACT_CHROME_BREAKPOINT }

/** Shared format-toolbar, quick-bar and page-width controls for the top bar and compact status bar. */
@Composable
internal fun EditorVisibilityButtons(
    config: EditorQuickBarConfig,
    showFormatToggle: Boolean,
    onConfigChange: (EditorQuickBarConfig) -> Unit,
    modifier: Modifier = Modifier,
    statusBar: Boolean = false,
    onAfterToggle: (() -> Unit)? = null,
) {
    val strings = LocalStrings.current
    if (statusBar) {
        CompactVisibilityMenu(
            config = config,
            showFormatToggle = showFormatToggle,
            onConfigChange = onConfigChange,
            modifier = modifier,
            onAfterToggle = onAfterToggle,
        )
        return
    }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        if (showFormatToggle) {
            EditorVisibilityButton(
                icon = Icons.Outlined.TextFields,
                visible = config.showFormatToolbar,
                label = strings.editorVisibilityFormatToolbar,
                onClick = {
                    onConfigChange(config.copy(showFormatToolbar = !config.showFormatToolbar))
                    onAfterToggle?.invoke()
                },
            )
        }
        EditorVisibilityButton(
            icon = Icons.Outlined.Keyboard,
            visible = config.showQuickBar,
            label = strings.editorVisibilityQuickBar,
            hint = quickBarShortcutHint(config.showQuickBar, strings),
            onClick = {
                onConfigChange(config.copy(showQuickBar = !config.showQuickBar))
                onAfterToggle?.invoke()
            },
        )
        EditorContentWidthButton(
            width = config.contentWidth,
            onClick = {
                onConfigChange(config.copy(contentWidth = config.contentWidth.next()))
                onAfterToggle?.invoke()
            },
        )
    }
}

@Composable
private fun EditorContentWidthButton(
    width: EditorContentWidth,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val next = width.next()
    val label = width.label(strings)
    VisibilityIconBox(
        icon = Icons.Outlined.WidthNormal,
        contentDescription = strings.editorVisibilityWidthCd(label),
        tooltip = strings.editorVisibilityWidthTooltip(label, next.label(strings)),
        tooltipPosition = AppTooltipPosition.Below,
        iconSize = 22.dp,
        modifier = modifier.size(40.dp),
        state = strings.editorVisibilityWidthState(label),
        onClick = onClick,
    )
}

private fun quickBarShortcutHint(
    visible: Boolean,
    strings: Strings,
): String =
    if (visible) {
        strings.editorVisibilityQuickBarHintHidden
    } else {
        strings.editorVisibilityQuickBarHint
    }

@Composable
private fun CompactVisibilityMenu(
    config: EditorQuickBarConfig,
    showFormatToggle: Boolean,
    onConfigChange: (EditorQuickBarConfig) -> Unit,
    modifier: Modifier = Modifier,
    onAfterToggle: (() -> Unit)? = null,
) {
    var expanded by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val strings = LocalStrings.current
    Box(modifier = modifier) {
        VisibilityIconBox(
            icon = Icons.Default.Visibility,
            contentDescription = strings.editorVisibilitySettings,
            tooltip = strings.editorVisibilitySettings,
            tooltipPosition = AppTooltipPosition.Above,
            iconSize = 18.dp,
            modifier = Modifier.size(32.dp),
            onClick = { expanded = true },
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = {
                expanded = false
                onAfterToggle?.invoke()
            },
            modifier = Modifier.widthIn(min = 230.dp),
        ) {
            if (showFormatToggle) {
                DropdownMenuItem(
                    text = {
                        Text(
                            if (config.showFormatToolbar) {
                                strings.editorVisibilityHideFormat
                            } else {
                                strings.editorVisibilityShowFormat
                            },
                        )
                    },
                    leadingIcon = {
                        Icon(Icons.Outlined.TextFields, contentDescription = null)
                    },
                    onClick = {
                        expanded = false
                        onConfigChange(config.copy(showFormatToolbar = !config.showFormatToolbar))
                        onAfterToggle?.invoke()
                    },
                )
            }
            DropdownMenuItem(
                text = {
                    Column {
                        Text(
                            if (config.showQuickBar) {
                                strings.editorVisibilityHideQuickBar
                            } else {
                                strings.editorVisibilityShowQuickBar
                            },
                        )
                        Text(
                            text = quickBarShortcutHint(config.showQuickBar, strings),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                },
                leadingIcon = {
                    Icon(Icons.Outlined.Keyboard, contentDescription = null)
                },
                onClick = {
                    expanded = false
                    onConfigChange(config.copy(showQuickBar = !config.showQuickBar))
                    onAfterToggle?.invoke()
                },
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            Text(
                text = strings.editorVisibilityWidthTitle,
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
            EditorContentWidth.entries.forEach { width ->
                DropdownMenuItem(
                    text = { Text(width.label(strings)) },
                    leadingIcon = {
                        RadioButton(
                            selected = config.contentWidth == width,
                            onClick = null,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    onClick = {
                        expanded = false
                        onConfigChange(config.copy(contentWidth = width))
                        onAfterToggle?.invoke()
                    },
                )
            }
        }
    }
}

/**
 * Shared show/hide toggle for editor chrome such as the format toolbar and quick bar.
 *
 * The toggle is keyboard focusable; callers that want to keep typing after a pointer click
 * pass [onAfterToggle] to restore editor focus. Hidden toggles are dimmed.
 */
@Composable
internal fun EditorVisibilityButton(
    icon: ImageVector,
    visible: Boolean,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
) {
    val strings = LocalStrings.current
    val action =
        if (visible) {
            strings.editorVisibilityActionHide(label)
        } else {
            strings.editorVisibilityActionShow(label)
        }
    val tooltip = if (hint != null) strings.editorVisibilityTooltipWithHint(action, hint) else action
    val colors = MaterialTheme.colorScheme
    VisibilityIconBox(
        icon = icon,
        contentDescription = if (hint != null) strings.editorVisibilityCdWithHint(action, hint) else action,
        tooltip = tooltip,
        tooltipPosition = AppTooltipPosition.Below,
        iconSize = 22.dp,
        modifier = modifier.size(40.dp),
        state =
            if (visible) {
                strings.editorVisibilityStateShown
            } else {
                strings.editorVisibilityStateHidden
            },
        tint = if (visible) colors.onSurfaceVariant else colors.onSurface.copy(alpha = 0.55f),
        onClick = onClick,
    )
}

@Composable
private fun VisibilityIconBox(
    icon: ImageVector,
    contentDescription: String,
    tooltip: String,
    tooltipPosition: AppTooltipPosition,
    iconSize: Dp,
    modifier: Modifier = Modifier,
    state: String? = null,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onClick: () -> Unit,
) {
    val currentOnClick by rememberUpdatedState(onClick)
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val focused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(8.dp)
    AppTooltip(text = tooltip, position = tooltipPosition) {
        Box(
            modifier =
                modifier
                    .clip(shape)
                    .background(
                        if (hovered || focused) {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                        } else {
                            Color.Transparent
                        },
                    ).then(
                        if (focused) {
                            Modifier.border(1.dp, MaterialTheme.colorScheme.primary, shape)
                        } else {
                            Modifier
                        },
                    ).hoverable(interactionSource)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Button,
                        onClick = { currentOnClick() },
                    ).semantics {
                        this.contentDescription = contentDescription
                        if (state != null) stateDescription = state
                    },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}
