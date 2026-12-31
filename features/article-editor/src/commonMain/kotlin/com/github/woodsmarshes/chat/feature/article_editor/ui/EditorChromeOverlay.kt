package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.AltRoute
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Publish
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts.EditorContentWidth
import com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts.EditorQuickBarConfig
import com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts.EditorQuickBarPrimaryFunction
import com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts.editorPrimaryFunctionIcon

@Composable
private fun glassBorderColor(): Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)

/** Translucent floating surface shared by the editor chrome overlays. */
@Composable
internal fun EditorChromeGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(50),
    surfaceAlpha: Float = 0.92f,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = shape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = surfaceAlpha),
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 0.dp,
        shadowElevation = 3.dp,
        border = BorderStroke(1.dp, glassBorderColor()),
        content = content,
    )
}

@Composable
internal fun EditorFloatingBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val colors = MaterialTheme.colorScheme
    EditorChromeGlassSurface(
        modifier =
            modifier
                .size(44.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = strings.articleEditorChromeBack },
        shape = CircleShape,
    ) {
        Box(modifier = Modifier.size(44.dp), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = null,
                tint = colors.onSurface,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
internal fun EditorFloatingTopCapsule(
    badgeLabel: String,
    onBadgeClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
    badgeCount: Int = 0,
) {
    val strings = LocalStrings.current
    val colors = MaterialTheme.colorScheme
    EditorChromeGlassSurface(
        modifier = modifier.height(44.dp),
        shape = RoundedCornerShape(24.dp),
    ) {
        Row(
            modifier = Modifier.height(44.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier =
                    Modifier
                        .height(44.dp)
                        .clickable(role = Role.Button, onClick = onBadgeClick)
                        .padding(horizontal = 14.dp)
                        .semantics { contentDescription = badgeLabel },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = badgeLabel,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                    maxLines = 1,
                )
            }
            Box(
                modifier =
                    Modifier
                        .height(44.dp)
                        .clickable(role = Role.Button, onClick = onMoreClick)
                        .padding(start = 4.dp, end = 12.dp)
                        .semantics { contentDescription = strings.articleEditorChromeMore },
                contentAlignment = Alignment.Center,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.MoreHoriz,
                        contentDescription = null,
                        tint = colors.onSurface,
                        modifier = Modifier.size(22.dp),
                    )
                    if (badgeCount > 0) {
                        Box(
                            modifier =
                                Modifier
                                    .align(Alignment.TopEnd)
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(colors.error),
                        )
                    }
                }
            }
        }
    }
}

/** Small floating chip showing the caret offset and the document character count. */
@Composable
internal fun EditorFloatingCursorCounter(
    cursorPosition: Int,
    totalCharacters: Int,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val cursorText = cursorPosition.coerceAtLeast(0).toString()
    val totalText = totalCharacters.coerceAtLeast(0).toString()
    EditorChromeGlassSurface(
        modifier =
            modifier
                .testTag("editor-cursor-counter")
                .semantics {
                    contentDescription = strings.articleEditorChromeCursorCounterCd(cursorText, totalText)
                },
        shape = RoundedCornerShape(50),
    ) {
        Text(
            text = "$cursorText/$totalText",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
internal fun EditorFloatingDocumentChip(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    EditorChromeGlassSurface(
        modifier =
            modifier
                .widthIn(max = 232.dp)
                .clip(RoundedCornerShape(22.dp))
                .clickable(role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(22.dp),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun EditorFloatingAddButton(
    canEdit: Boolean,
    canSave: Boolean,
    canPublish: Boolean,
    onSaveVersion: () -> Unit,
    onPublish: () -> Unit,
    onOpenDisplaySettings: () -> Unit,
    onOpenMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val strings = LocalStrings.current
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        EditorChromeGlassSurface(
            modifier =
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = { expanded = true })
                    .semantics { contentDescription = strings.articleEditorChromeMoreActions },
            shape = CircleShape,
        ) {
            Box(modifier = Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    tint = colors.onSurface,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.widthIn(min = 220.dp),
        ) {
            if (canEdit) {
                DropdownMenuItem(
                    text = { Text(strings.articleSaveVersion) },
                    leadingIcon = { Icon(Icons.Outlined.Save, contentDescription = null) },
                    enabled = canSave,
                    onClick = {
                        expanded = false
                        onSaveVersion()
                    },
                )
            }
            if (canPublish) {
                DropdownMenuItem(
                    text = { Text(strings.articlePublish) },
                    leadingIcon = { Icon(Icons.Outlined.Publish, contentDescription = null) },
                    enabled = canSave,
                    onClick = {
                        expanded = false
                        onPublish()
                    },
                )
            }
            if (canEdit || canPublish) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            }
            DropdownMenuItem(
                text = { Text(strings.editorVisibilitySettings) },
                leadingIcon = { Icon(Icons.Outlined.Tune, contentDescription = null) },
                onClick = {
                    expanded = false
                    onOpenDisplaySettings()
                },
            )
            DropdownMenuItem(
                text = { Text(strings.articleEditorChromeMenuTitle) },
                leadingIcon = { Icon(Icons.Outlined.Settings, contentDescription = null) },
                onClick = {
                    expanded = false
                    onOpenMenu()
                },
            )
        }
    }
}

/** Floating menu for switching the quick bar's primary function without stealing IME focus. */
@Composable
internal fun EditorPrimaryFunctionMenu(
    current: EditorQuickBarPrimaryFunction,
    onSelect: (EditorQuickBarPrimaryFunction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val colors = MaterialTheme.colorScheme
    EditorChromeGlassSurface(
        modifier = modifier.widthIn(min = 220.dp, max = 300.dp),
        shape = RoundedCornerShape(18.dp),
        surfaceAlpha = 0.97f,
    ) {
        Column(
            modifier =
                Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 6.dp),
        ) {
            Text(
                text = strings.editorPrimaryFunctionSwitch,
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            EditorQuickBarPrimaryFunction.entries.forEach { function ->
                val selected = function == current
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable(role = Role.Button) { onSelect(function) }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = editorPrimaryFunctionIcon(function),
                        contentDescription = null,
                        tint = if (selected) colors.primary else colors.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = function.label(strings),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) colors.primary else colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (selected) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun EditorActionMenuSheet(
    show: Boolean,
    onDismiss: () -> Unit,
    canEdit: Boolean,
    canSave: Boolean,
    canPublish: Boolean,
    canHistory: Boolean,
    proposalAttentionCount: Int,
    checkpointText: String?,
    statusText: String?,
    collaborators: Int,
    wordCount: Int,
    onSaveVersion: () -> Unit,
    onPublish: () -> Unit,
    onHistory: () -> Unit,
    onProposals: () -> Unit,
    onDisplaySettings: () -> Unit,
    onBack: (() -> Unit)?,
    onDismissFinished: () -> Unit = {},
    onMountedChanged: (Boolean) -> Unit = {},
    panelHeightPx: Int = 0,
) {
    val strings = LocalStrings.current
    val colors = MaterialTheme.colorScheme
    EditorInlineBottomSheet(
        show = show,
        onDismissRequest = onDismiss,
        title = strings.articleEditorChromeMenuTitle,
        onDismissFinished = onDismissFinished,
        onMountedChanged = onMountedChanged,
        panelHeightPx = panelHeightPx,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState()),
        ) {
            if (!checkpointText.isNullOrBlank() || !statusText.isNullOrBlank() || collaborators > 0) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (!statusText.isNullOrBlank()) {
                        Box(
                            modifier =
                                Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(colors.onSurfaceVariant),
                        )
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    if (!checkpointText.isNullOrBlank()) {
                        Text(
                            text = checkpointText,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    if (collaborators > 0) {
                        Text(
                            text = strings.articleEditorHostCollaborators(collaborators.toString()),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
            Text(
                text = strings.articleEditorHostWordCount(wordCount.toString()),
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 6.dp),
            )
            if (canEdit) {
                EditorMenuRow(
                    icon = Icons.Outlined.Save,
                    label = strings.articleSaveVersion,
                    enabled = canSave,
                    onClick = {
                        onDismiss()
                        onSaveVersion()
                    },
                )
            }
            if (canPublish) {
                EditorMenuRow(
                    icon = Icons.Outlined.Publish,
                    label = strings.articlePublish,
                    enabled = canSave,
                    onClick = {
                        onDismiss()
                        onPublish()
                    },
                )
            }
            if (canHistory) {
                EditorMenuRow(
                    icon = Icons.Outlined.History,
                    label = strings.articleHistory,
                    onClick = {
                        onDismiss()
                        onHistory()
                    },
                )
            }
            EditorMenuRow(
                icon = Icons.AutoMirrored.Outlined.AltRoute,
                label = strings.articleProposalWorkspaceTitle,
                trailingText = proposalAttentionCount.takeIf { it > 0 }?.coerceAtMost(99)?.toString(),
                onClick = {
                    onDismiss()
                    onProposals()
                },
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
            EditorMenuRow(
                icon = Icons.Outlined.Tune,
                label = strings.editorVisibilitySettings,
                onClick = {
                    onDismiss()
                    onDisplaySettings()
                },
            )
            if (onBack != null) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                EditorMenuRow(
                    icon = Icons.AutoMirrored.Outlined.ArrowBack,
                    label = strings.articleEditorChromeBack,
                    onClick = {
                        onDismiss()
                        onBack()
                    },
                )
            }
        }
    }
}

@Composable
private fun EditorMenuRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    trailingText: String? = null,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) colors.onSurfaceVariant else colors.onSurface.copy(alpha = 0.38f),
            modifier = Modifier.size(22.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.38f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (trailingText != null) {
            Box(
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(colors.error)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = trailingText,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onError,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
internal fun EditorDisplaySettingsSheet(
    show: Boolean,
    onDismiss: () -> Unit,
    config: EditorQuickBarConfig,
    showFormatToggle: Boolean,
    onConfigChange: (EditorQuickBarConfig) -> Unit,
    onAfterAction: () -> Unit = {},
    onDismissFinished: () -> Unit = {},
    onMountedChanged: (Boolean) -> Unit = {},
    panelHeightPx: Int = 0,
) {
    val strings = LocalStrings.current
    val colors = MaterialTheme.colorScheme
    EditorInlineBottomSheet(
        show = show,
        onDismissRequest = onDismiss,
        title = strings.editorVisibilitySettings,
        onDismissFinished = onDismissFinished,
        onMountedChanged = onMountedChanged,
        panelHeightPx = panelHeightPx,
    ) {
        Column(modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
            Text(
                text = strings.editorVisibilityWidthTitle,
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 4.dp),
            )
            EditorContentWidth.entries.forEach { width ->
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .selectable(
                                selected = config.contentWidth == width,
                                role = Role.RadioButton,
                                onClick = {
                                    onConfigChange(config.copy(contentWidth = width))
                                    onAfterAction()
                                },
                            ).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    RadioButton(selected = config.contentWidth == width, onClick = null)
                    Text(
                        text = width.label(strings),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurface,
                    )
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
            if (showFormatToggle) {
                EditorSettingsSwitchRow(
                    label = strings.editorVisibilityFormatToolbar,
                    checked = config.showFormatToolbar,
                    onCheckedChange = {
                        onConfigChange(config.copy(showFormatToolbar = !config.showFormatToolbar))
                        onAfterAction()
                    },
                )
            }
            EditorSettingsSwitchRow(
                label = strings.editorVisibilityQuickBar,
                checked = config.showQuickBar,
                onCheckedChange = {
                    onConfigChange(config.copy(showQuickBar = !config.showQuickBar))
                    onAfterAction()
                },
            )
        }
    }
}

@Composable
private fun EditorSettingsSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(12.dp))
                .toggleable(value = checked, role = Role.Switch, onValueChange = { onCheckedChange() })
                .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.onSurface,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, onCheckedChange = null)
    }
}
