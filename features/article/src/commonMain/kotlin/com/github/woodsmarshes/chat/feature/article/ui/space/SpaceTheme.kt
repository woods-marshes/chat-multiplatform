package com.github.woodsmarshes.chat.feature.article.ui.space

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.github.woodsmarshes.chat.core.ui.components.AppDropdownMenu
import com.github.woodsmarshes.chat.core.ui.components.AppDropdownMenuItem
import com.github.woodsmarshes.chat.core.ui.components.AppHorizontalDivider
import com.github.woodsmarshes.chat.core.ui.components.ButtonSize
import com.github.woodsmarshes.chat.core.ui.components.ButtonStyle
import com.github.woodsmarshes.chat.core.ui.components.ChatAppButton
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import com.github.woodsmarshes.chat.core.ui.theme.appScrimColor
import com.github.woodsmarshes.chat.core.ui.theme.appSuccessContainerColor
import com.github.woodsmarshes.chat.core.ui.theme.appSuccessContentColor
import com.github.woodsmarshes.chat.core.ui.theme.appWarningContainerColor
import com.github.woodsmarshes.chat.core.ui.theme.appWarningContentColor
import com.github.woodsmarshes.chat.core.ui.theme.isMiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.basic.Switch as MiuixSwitch

@Composable
internal fun spacePageColor(): Color = MaterialTheme.colorScheme.background

@Composable
internal fun spaceCardColor(): Color = MaterialTheme.colorScheme.surfaceContainerLow

@Composable
internal fun spaceControlTrackColor(): Color = MaterialTheme.colorScheme.surfaceContainerHigh

@Composable
internal fun spaceBorderColor(): Color = MaterialTheme.colorScheme.outlineVariant

@Composable
internal fun spaceOnSurfaceColor(): Color = MaterialTheme.colorScheme.onSurface

@Composable
internal fun spaceMutedColor(): Color = MaterialTheme.colorScheme.onSurfaceVariant

@Composable
internal fun spaceAccentColor(): Color = MaterialTheme.colorScheme.primary

@Composable
internal fun spaceSelectedColor(): Color = MaterialTheme.colorScheme.secondaryContainer

@Composable
internal fun spaceOnSelectedColor(): Color = MaterialTheme.colorScheme.onSecondaryContainer

@Composable
internal fun spaceSuccessContainerColor(): Color = appSuccessContainerColor()

@Composable
internal fun spaceSuccessContentColor(): Color = appSuccessContentColor()

@Composable
internal fun spaceWarningContainerColor(): Color = appWarningContainerColor()

@Composable
internal fun spaceWarningContentColor(): Color = appWarningContentColor()

@Composable
internal fun spaceDialogSurfaceColor(): Color =
    if (isMiuixTheme()) MiuixTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainerHigh

@Composable
internal fun spaceScrimColor(): Color = appScrimColor()

@Composable
internal fun spaceCardShape(): RoundedCornerShape = RoundedCornerShape(if (isMiuixTheme()) 18.dp else 16.dp)

@Composable
internal fun spaceHeadlineStyle(): TextStyle =
    if (isMiuixTheme()) {
        MiuixTheme.textStyles.title2.copy(fontWeight = FontWeight.SemiBold, lineHeight = 1.25.em)
    } else {
        MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold)
    }

@Composable
internal fun spaceTitleStyle(): TextStyle =
    if (isMiuixTheme()) {
        MiuixTheme.textStyles.title3.copy(fontWeight = FontWeight.SemiBold, lineHeight = 1.3.em)
    } else {
        MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
    }

@Composable
internal fun spaceSectionStyle(): TextStyle =
    if (isMiuixTheme()) {
        MiuixTheme.textStyles.body1.copy(fontWeight = FontWeight.SemiBold, lineHeight = 1.4.em)
    } else {
        MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
    }

@Composable
internal fun spaceItemStyle(): TextStyle =
    if (isMiuixTheme()) {
        MiuixTheme.textStyles.body1.copy(fontWeight = FontWeight.SemiBold, lineHeight = 1.35.em)
    } else {
        MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
    }

@Composable
internal fun spaceBodyStyle(): TextStyle =
    if (isMiuixTheme()) {
        MiuixTheme.textStyles.body2.copy(lineHeight = 1.5.em)
    } else {
        MaterialTheme.typography.bodyMedium
    }

@Composable
internal fun spaceSmallStyle(): TextStyle =
    if (isMiuixTheme()) {
        MiuixTheme.textStyles.footnote1.copy(lineHeight = 1.45.em)
    } else {
        MaterialTheme.typography.bodySmall
    }

@Composable
internal fun spaceLabelStyle(): TextStyle =
    if (isMiuixTheme()) {
        MiuixTheme.textStyles.footnote2.copy(lineHeight = 1.35.em)
    } else {
        MaterialTheme.typography.labelSmall
    }

internal enum class SpaceBadgeTone { ACCENT, NEUTRAL, SUCCESS, WARNING, DANGER }

@Composable
internal fun SpaceBadge(
    text: String,
    modifier: Modifier = Modifier,
    tone: SpaceBadgeTone = SpaceBadgeTone.NEUTRAL,
) {
    val colors = MaterialTheme.colorScheme
    val container =
        when (tone) {
            SpaceBadgeTone.ACCENT -> spaceAccentColor().copy(alpha = 0.14f)
            SpaceBadgeTone.NEUTRAL -> spaceControlTrackColor().copy(alpha = 0.9f)
            SpaceBadgeTone.SUCCESS -> spaceSuccessContainerColor()
            SpaceBadgeTone.WARNING -> spaceWarningContainerColor()
            SpaceBadgeTone.DANGER -> colors.errorContainer
        }
    val content =
        when (tone) {
            SpaceBadgeTone.ACCENT -> spaceAccentColor()
            SpaceBadgeTone.NEUTRAL -> spaceMutedColor()
            SpaceBadgeTone.SUCCESS -> spaceSuccessContentColor()
            SpaceBadgeTone.WARNING -> spaceWarningContentColor()
            SpaceBadgeTone.DANGER -> colors.onErrorContainer
        }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = container,
        contentColor = content,
        tonalElevation = 0.dp,
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            style = spaceSmallStyle().copy(fontWeight = FontWeight.Medium),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun SpaceCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    color: Color = spaceCardColor(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = spaceCardShape()
    val contentModifier = modifier.fillMaxWidth()
    val surfaceModifier =
        if (onClick != null) {
            contentModifier.clip(shape).clickable(role = Role.Button, onClick = onClick)
        } else {
            contentModifier
        }
    Surface(
        modifier = surfaceModifier,
        shape = shape,
        color = color,
        contentColor = spaceOnSurfaceColor(),
        tonalElevation = 0.dp,
    ) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}

@Composable
internal fun SpaceIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = spaceMutedColor(),
) {
    if (isMiuixTheme()) {
        MiuixIconButton(
            onClick = onClick,
            modifier = modifier.minimumInteractiveComponentSize(),
            enabled = enabled,
        ) {
            MiuixIcon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (enabled) tint else MiuixTheme.colorScheme.disabledOnSurface,
            )
        }
    } else {
        IconButton(
            onClick = onClick,
            modifier = modifier.minimumInteractiveComponentSize(),
            enabled = enabled,
        ) {
            Icon(imageVector = icon, contentDescription = contentDescription, tint = tint)
        }
    }
}

@Composable
internal fun SpaceCover(
    title: String,
    modifier: Modifier = Modifier,
    charSize: TextUnit = 24.sp,
) {
    val strings = LocalStrings.current
    val initial = title.trim().take(1).ifEmpty { strings.spaceSpaces.take(1) }
    Box(
        modifier =
            modifier
                .clip(RoundedCornerShape(if (isMiuixTheme()) 12.dp else 10.dp))
                .background(spaceControlTrackColor()),
    ) {
        Box(
            modifier =
                Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .width(4.dp)
                    .background(spaceAccentColor()),
        )
        Text(
            text = initial,
            modifier = Modifier.align(Alignment.Center),
            style =
                spaceHeadlineStyle().copy(
                    fontSize = charSize,
                    lineHeight = charSize * 1.1f,
                    fontWeight = FontWeight.Bold,
                ),
            color = spaceAccentColor(),
            maxLines = 1,
        )
    }
}

@Composable
internal fun SpaceNotice(
    text: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    isWarning: Boolean = false,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val container =
        when {
            isError -> colors.errorContainer
            isWarning -> spaceWarningContainerColor()
            else -> spaceControlTrackColor().copy(alpha = 0.75f)
        }
    val content =
        when {
            isError -> colors.onErrorContainer
            isWarning -> spaceWarningContentColor()
            else -> spaceMutedColor()
        }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = container,
        contentColor = content,
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = text,
                modifier = Modifier.weight(1f),
                style = spaceSmallStyle(),
                color = content,
            )
            if (actionLabel != null && onAction != null) {
                ChatAppButton(
                    onClick = onAction,
                    label = actionLabel,
                    style = ButtonStyle.TEXT,
                    size = ButtonSize.SM,
                )
            }
        }
    }
}

@Composable
internal fun SpaceEmptyState(
    icon: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier.size(56.dp).clip(CircleShape).background(spaceControlTrackColor()),
            contentAlignment = Alignment.Center,
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = spaceMutedColor(), modifier = Modifier.size(26.dp))
        }
        Text(
            text = title,
            style = spaceSectionStyle(),
            color = spaceOnSurfaceColor(),
            textAlign = TextAlign.Center,
        )
        Text(
            text = body,
            style = spaceSmallStyle(),
            color = spaceMutedColor(),
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 360.dp),
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.size(4.dp))
            ChatAppButton(
                onClick = onAction,
                label = actionLabel,
                style = ButtonStyle.PRIMARY,
                size = ButtonSize.SM,
            )
        }
        if (secondaryLabel != null && onSecondary != null) {
            ChatAppButton(
                onClick = onSecondary,
                label = secondaryLabel,
                style = ButtonStyle.TEXT,
                size = ButtonSize.SM,
            )
        }
    }
}

@Composable
internal fun SpaceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val container = if (selected) spaceAccentColor() else spaceControlTrackColor()
    val content = if (selected) colors.onPrimary else colors.onSurface
    Surface(
        modifier =
            modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(50))
                .selectable(
                    selected = selected,
                    enabled = enabled,
                    role = Role.RadioButton,
                    onClick = onClick,
                ),
        shape = RoundedCornerShape(50),
        color = container,
        contentColor = content,
        tonalElevation = 0.dp,
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            style = spaceSmallStyle().copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
            color = content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun SpaceChipRow(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Row(
        modifier = modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        content()
    }
}

@Composable
internal fun SpaceSwitchRow(
    label: String,
    hint: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .toggleable(
                    value = checked,
                    enabled = enabled,
                    role = Role.Switch,
                    onValueChange = onCheckedChange,
                ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = label,
                style = spaceBodyStyle().copy(fontWeight = FontWeight.Medium),
                color = if (enabled) spaceOnSurfaceColor() else spaceMutedColor().copy(alpha = 0.6f),
            )
            Text(
                text = hint,
                style = spaceSmallStyle(),
                color = spaceMutedColor(),
            )
        }
        if (isMiuixTheme()) {
            MiuixSwitch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
            )
        } else {
            Switch(checked = checked, onCheckedChange = null, enabled = enabled)
        }
    }
}

@Composable
internal fun <T> SpaceDropdown(
    label: String,
    options: List<Pair<T, String>>,
    selected: T?,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        Surface(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = enabled && options.isNotEmpty(), role = Role.DropdownList) {
                        expanded = true
                    },
            shape = RoundedCornerShape(12.dp),
            color = spaceControlTrackColor(),
            contentColor = spaceOnSurfaceColor(),
            tonalElevation = 0.dp,
        ) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = label,
                    modifier = Modifier.weight(1f),
                    style = spaceSmallStyle(),
                    color = if (enabled) spaceOnSurfaceColor() else spaceMutedColor().copy(alpha = 0.6f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(
                    imageVector = Icons.Filled.ArrowDropDown,
                    contentDescription = null,
                    tint = spaceMutedColor(),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        AppDropdownMenu(expanded = expanded && enabled, onDismissRequest = { expanded = false }) {
            options.forEach { (value, text) ->
                AppDropdownMenuItem(
                    text = text,
                    onClick = {
                        expanded = false
                        onSelect(value)
                    },
                    leadingIcon = if (value == selected) Icons.Filled.Check else null,
                )
            }
        }
    }
}

@Composable
internal fun SpaceDialog(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    confirmLabel: String? = null,
    onConfirm: (() -> Unit)? = null,
    confirmEnabled: Boolean = true,
    confirmDanger: Boolean = false,
    dismissLabel: String? = null,
    onDismissClick: (() -> Unit)? = null,
    busy: Boolean = false,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(spaceScrimColor())
                    .pointerInput(busy) {
                        detectTapGestures(
                            onTap = {
                                if (!busy) onDismiss()
                            },
                        )
                    },
            contentAlignment = Alignment.Center,
        ) {
            BoxWithConstraints(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    modifier =
                        modifier
                            .widthIn(max = 540.dp)
                            .fillMaxWidth()
                            .heightIn(max = maxHeight)
                            .semantics { paneTitle = title }
                            .pointerInput(Unit) { detectTapGestures(onTap = {}) },
                    shape = RoundedCornerShape(if (isMiuixTheme()) 24.dp else 20.dp),
                    color = spaceDialogSurfaceColor(),
                    contentColor = spaceOnSurfaceColor(),
                    tonalElevation = 0.dp,
                    shadowElevation = 12.dp,
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text(
                            text = title,
                            style = spaceTitleStyle(),
                            color = spaceOnSurfaceColor(),
                        )
                        if (!summary.isNullOrBlank()) {
                            Text(
                                text = summary,
                                style = spaceSmallStyle(),
                                color = spaceMutedColor(),
                            )
                        }
                        if (content != null) {
                            Column(
                                modifier =
                                    Modifier
                                        .weight(1f, fill = false)
                                        .fillMaxWidth()
                                        .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                content = content,
                            )
                        }
                        if (dismissLabel != null || confirmLabel != null) {
                            AppHorizontalDivider()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (dismissLabel != null) {
                                    ChatAppButton(
                                        onClick = onDismissClick ?: onDismiss,
                                        label = dismissLabel,
                                        style = ButtonStyle.TEXT,
                                        size = ButtonSize.SM,
                                        enabled = !busy,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                }
                                if (confirmLabel != null && onConfirm != null) {
                                    ChatAppButton(
                                        onClick = onConfirm,
                                        label = confirmLabel,
                                        style = if (confirmDanger) ButtonStyle.DANGER else ButtonStyle.PRIMARY,
                                        size = ButtonSize.SM,
                                        enabled = confirmEnabled && !busy,
                                        isLoading = busy,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
