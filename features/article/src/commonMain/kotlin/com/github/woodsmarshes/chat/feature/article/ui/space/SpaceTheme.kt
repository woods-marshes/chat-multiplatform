package com.github.woodsmarshes.chat.feature.article.ui.space

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.ui.components.ButtonSize
import com.github.woodsmarshes.chat.core.ui.components.ButtonStyle
import com.github.woodsmarshes.chat.core.ui.components.ChatAppButton
import com.github.woodsmarshes.chat.core.ui.theme.isMiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Space screens used to read colours from Miuix even under the Material theme, which made
 * cards and text wrong in one of the two themes. Every colour now follows the active theme.
 */
@Composable
internal fun spaceSurface(): Color =
    if (isMiuixTheme()) MiuixTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surfaceContainer

@Composable
internal fun spaceOnSurface(): Color = if (isMiuixTheme()) MiuixTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface

@Composable
internal fun spaceMuted(): Color =
    if (isMiuixTheme()) MiuixTheme.colorScheme.onSurfaceVariantSummary else MaterialTheme.colorScheme.onSurfaceVariant

@Composable
internal fun spaceAccent(): Color = if (isMiuixTheme()) MiuixTheme.colorScheme.primary else MaterialTheme.colorScheme.primary

@Composable
internal fun spaceError(): Color = if (isMiuixTheme()) MiuixTheme.colorScheme.error else MaterialTheme.colorScheme.error

@Composable
internal fun SpaceCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = spaceSurface(),
        contentColor = spaceOnSurface(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}

@Composable
internal fun SpaceSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = spaceOnSurface(),
        )
        trailing?.invoke()
    }
}

/** Small rounded label used for roles, review states and entry kinds. */
@Composable
internal fun SpaceBadge(
    text: String,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = if (emphasized) spaceAccent().copy(alpha = 0.16f) else spaceMuted().copy(alpha = 0.14f),
        contentColor = if (emphasized) spaceAccent() else spaceMuted(),
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

/** Inline message with an optional action, used for errors, hints and empty states. */
@Composable
internal fun SpaceNotice(
    text: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (isError) spaceError() else spaceMuted(),
        )
        if (actionLabel != null && onAction != null) {
            ChatAppButton(
                onClick = onAction,
                label = actionLabel,
                style = ButtonStyle.SECONDARY,
                size = ButtonSize.SM,
            )
        }
    }
}
