package com.github.woodsmarshes.chat.core.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Preferred side of the anchor for an [AppTooltip]. */
enum class AppTooltipPosition {
    Above,
    Below,
}

/**
 * Material 3 plain tooltip with an optional trailing keyboard shortcut hint.
 *
 * Hover or long press opens the tooltip. The default anchor places it above the target, which is
 * right for bottom toolbars and status bars; top toolbars can pass [AppTooltipPosition.Below].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppTooltip(
    text: String,
    modifier: Modifier = Modifier,
    shortcut: String? = null,
    position: AppTooltipPosition = AppTooltipPosition.Above,
    content: @Composable () -> Unit,
) {
    val state = rememberTooltipState()
    val anchor =
        when (position) {
            AppTooltipPosition.Above -> TooltipAnchorPosition.Above
            AppTooltipPosition.Below -> TooltipAnchorPosition.Below
        }
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(positioning = anchor),
        tooltip = {
            PlainTooltip {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(text = text, style = MaterialTheme.typography.labelMedium)
                    if (!shortcut.isNullOrBlank()) {
                        Text(
                            text = shortcut,
                            style = MaterialTheme.typography.labelSmall,
                            color = LocalContentColor.current.copy(alpha = 0.72f),
                        )
                    }
                }
            }
        },
        state = state,
        modifier = modifier,
        content = { content() },
    )
}
