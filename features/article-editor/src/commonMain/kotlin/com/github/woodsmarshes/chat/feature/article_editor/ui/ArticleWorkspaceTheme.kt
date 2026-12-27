package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.github.woodsmarshes.chat.core.ui.theme.isMiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton

@Immutable
internal data class WorkspaceDiffColors(
    val addedContainer: Color,
    val addedContent: Color,
    val removedContainer: Color,
    val removedContent: Color,
    val noteContainer: Color,
    val noteContent: Color,
)

@Composable
internal fun workspaceSheetColor(): Color = MaterialTheme.colorScheme.surface

@Composable
internal fun workspacePaperColor(): Color = MaterialTheme.colorScheme.surfaceContainerLow

@Composable
internal fun workspaceControlTrackColor(): Color = MaterialTheme.colorScheme.surfaceContainerHigh

@Composable
internal fun workspaceBorderColor(): Color = MaterialTheme.colorScheme.outlineVariant

@Composable
internal fun workspaceMutedColor(): Color = MaterialTheme.colorScheme.onSurfaceVariant

@Composable
internal fun workspaceOverlaySurfaceColor(): Color =
    if (isMiuixTheme()) {
        MiuixTheme.colorScheme.background
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }

@Composable
internal fun workspaceScrimColor(): Color {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return if (isMiuixTheme()) {
        MiuixTheme.colorScheme.windowDimming
    } else {
        MaterialTheme.colorScheme.scrim.copy(alpha = if (isDark) 0.6f else 0.32f)
    }
}

@Composable
internal fun workspaceSheetCornerRadius(): androidx.compose.ui.unit.Dp = if (isMiuixTheme()) 28.dp else 24.dp

@Composable
internal fun workspaceSelectedContainerColor(): Color = MaterialTheme.colorScheme.secondaryContainer

@Composable
internal fun workspaceOnSelectedContainerColor(): Color = MaterialTheme.colorScheme.onSecondaryContainer

@Composable
internal fun workspaceDiffColors(): WorkspaceDiffColors {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return if (dark) {
        WorkspaceDiffColors(
            addedContainer = Color(0xFF1D3A29),
            addedContent = Color(0xFFB9EBCD),
            removedContainer = Color(0xFF3D2327),
            removedContent = Color(0xFFFFB4AB),
            noteContainer = Color(0xFF2B2930),
            noteContent = Color(0xFFD0C8D8),
        )
    } else {
        WorkspaceDiffColors(
            addedContainer = Color(0xFFE7F5EC),
            addedContent = Color(0xFF175B34),
            removedContainer = Color(0xFFFBEAEB),
            removedContent = Color(0xFF8B2B33),
            noteContainer = Color(0xFFF0F0F0),
            noteContent = Color(0xFF55505A),
        )
    }
}

@Composable
internal fun workspaceWarningContainerColor(): Color =
    if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) {
        Color(0xFF3E2E12)
    } else {
        Color(0xFFFFF3D6)
    }

@Composable
internal fun workspaceWarningContentColor(): Color =
    if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) {
        Color(0xFFFFD48A)
    } else {
        Color(0xFF765000)
    }

@Composable
internal fun workspaceHeaderTitleStyle(): TextStyle =
    if (isMiuixTheme()) {
        MiuixTheme.textStyles.title4.copy(fontWeight = FontWeight.SemiBold, lineHeight = 1.3.em)
    } else {
        MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
    }

@Composable
internal fun workspaceLargeTitleStyle(): TextStyle =
    if (isMiuixTheme()) {
        MiuixTheme.textStyles.title3.copy(fontWeight = FontWeight.SemiBold, lineHeight = 1.25.em)
    } else {
        MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
    }

@Composable
internal fun workspaceSectionTitleStyle(): TextStyle =
    if (isMiuixTheme()) {
        MiuixTheme.textStyles.body1.copy(fontWeight = FontWeight.SemiBold, lineHeight = 1.4.em)
    } else {
        MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
    }

@Composable
internal fun workspaceItemTitleStyle(): TextStyle =
    if (isMiuixTheme()) {
        MiuixTheme.textStyles.body1.copy(fontWeight = FontWeight.SemiBold, lineHeight = 1.35.em)
    } else {
        MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
    }

@Composable
internal fun workspaceBodyStyle(): TextStyle =
    if (isMiuixTheme()) {
        MiuixTheme.textStyles.body2.copy(lineHeight = 1.5.em)
    } else {
        MaterialTheme.typography.bodyMedium
    }

@Composable
internal fun workspaceSmallStyle(): TextStyle =
    if (isMiuixTheme()) {
        MiuixTheme.textStyles.footnote1.copy(lineHeight = 1.45.em)
    } else {
        MaterialTheme.typography.bodySmall
    }

@Composable
internal fun workspaceLabelStyle(): TextStyle =
    if (isMiuixTheme()) {
        MiuixTheme.textStyles.footnote2.copy(lineHeight = 1.35.em)
    } else {
        MaterialTheme.typography.labelSmall
    }

@Composable
internal fun workspaceButtonTextStyle(): TextStyle =
    if (isMiuixTheme()) {
        MiuixTheme.textStyles.button
    } else {
        MaterialTheme.typography.labelLarge
    }

@Composable
internal fun WorkspaceIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    if (isMiuixTheme()) {
        MiuixIconButton(onClick = onClick, modifier = modifier, enabled = enabled) {
            MiuixIcon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (enabled) tint else MiuixTheme.colorScheme.disabledOnSurface,
            )
        }
    } else {
        IconButton(onClick = onClick, modifier = modifier, enabled = enabled) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
            )
        }
    }
}

@Composable
internal fun WorkspaceUnderlineTabs(
    tabs: List<String>,
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    fillWidth: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier.selectableGroup(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            Column(
                modifier =
                    Modifier
                        .then(if (fillWidth) Modifier.weight(1f) else Modifier)
                        .selectable(
                            selected = selected,
                            onClick = { onTabSelected(index) },
                            role = Role.Tab,
                        ),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style =
                            workspaceSmallStyle().copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                        color = if (selected) colors.primary else colors.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    modifier =
                        Modifier
                            .width(if (fillWidth) 24.dp else 20.dp)
                            .height(2.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(if (selected) colors.primary else Color.Transparent),
                )
            }
        }
    }
}

@Composable
internal fun WorkspaceSegmentedControl(
    options: List<String>,
    selectedIndex: Int?,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier =
            modifier
                .clip(RoundedCornerShape(12.dp))
                .background(workspaceControlTrackColor())
                .padding(2.dp)
                .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) workspaceSelectedContainerColor() else Color.Transparent)
                        .selectable(
                            selected = selected,
                            enabled = enabled,
                            role = Role.RadioButton,
                            onClick = { onSelect(index) },
                        ).padding(horizontal = 8.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style =
                        workspaceSmallStyle().copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                    color =
                        when {
                            !enabled -> colors.onSurfaceVariant.copy(alpha = 0.5f)
                            selected -> colors.primary
                            else -> colors.onSurfaceVariant
                        },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
