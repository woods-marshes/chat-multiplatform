package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.ui.components.AppTooltip
import com.github.woodsmarshes.chat.core.ui.components.AppTooltipPosition
import com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts.EditorContentWidth
import com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts.EditorQuickBarConfig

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
                label = "格式栏",
                onClick = {
                    onConfigChange(config.copy(showFormatToolbar = !config.showFormatToolbar))
                },
            )
        }
        EditorVisibilityButton(
            icon = Icons.Outlined.Keyboard,
            visible = config.showQuickBar,
            label = "快捷栏",
            hint = quickBarShortcutHint(config.showQuickBar),
            onClick = {
                onConfigChange(config.copy(showQuickBar = !config.showQuickBar))
            },
        )
        EditorContentWidthButton(
            width = config.contentWidth,
            onClick = {
                onConfigChange(config.copy(contentWidth = config.contentWidth.next()))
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
    val next = width.next()
    VisibilityIconBox(
        icon = Icons.Outlined.WidthNormal,
        contentDescription = "页面宽度：${width.label}",
        tooltip = "页面宽度：${width.label}（点击切换为${next.label}）",
        tooltipPosition = AppTooltipPosition.Below,
        iconSize = 22.dp,
        modifier = modifier.size(40.dp),
        state = "当前：${width.label}",
        onClick = onClick,
    )
}

private fun quickBarShortcutHint(visible: Boolean): String = if (visible) "隐藏后 Alt+数字仍可用" else "Alt+数字仍可用"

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
    Box(modifier = modifier) {
        VisibilityIconBox(
            icon = Icons.Default.Visibility,
            contentDescription = "显示设置",
            tooltip = "显示设置",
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
                    text = { Text(if (config.showFormatToolbar) "隐藏格式栏" else "显示格式栏") },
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
                        Text(if (config.showQuickBar) "隐藏快捷栏" else "显示快捷栏")
                        Text(
                            text = quickBarShortcutHint(config.showQuickBar),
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
                text = "页面宽度",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
            EditorContentWidth.entries.forEach { width ->
                DropdownMenuItem(
                    text = { Text(width.label) },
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
 * It intentionally does not take focus so clicking a toggle leaves the editor selection and
 * keyboard shortcuts active. The tooltip describes the next action; hidden toggles are dimmed.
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
    val action = if (visible) "隐藏$label" else "显示$label"
    val tooltip = if (hint != null) "$action（$hint）" else action
    val colors = MaterialTheme.colorScheme
    VisibilityIconBox(
        icon = icon,
        contentDescription = if (hint != null) "$action，$hint" else action,
        tooltip = tooltip,
        tooltipPosition = AppTooltipPosition.Below,
        iconSize = 22.dp,
        modifier = modifier.size(40.dp),
        state = if (visible) "已显示" else "已隐藏",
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
    AppTooltip(text = tooltip, position = tooltipPosition) {
        Box(
            modifier =
                modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        if (hovered) {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                        } else {
                            Color.Transparent
                        },
                    ).hoverable(interactionSource)
                    .pointerInput(Unit) {
                        detectTapGestures { currentOnClick() }
                    }.semantics {
                        this.contentDescription = contentDescription
                        role = Role.Button
                        if (state != null) stateDescription = state
                        onClick {
                            currentOnClick()
                            true
                        }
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
