package com.github.woodsmarshes.chat.feature.article.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleAnnotation
import com.github.woodsmarshes.chat.core.contract.dto.article.TextSelection
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import com.github.woodsmarshes.chat.lyricist.Strings
import kotlin.math.roundToInt
import kotlin.uuid.Uuid

/**
 * Caret anchor for the passage toolbar in normalized reader viewport coordinates.
 *
 * [x] is the caret horizontal center, [top] and [bottom] are the caret line bounds.
 */
internal data class PassageAnchor(
    val x: Float,
    val top: Float,
    val bottom: Float,
)

@Immutable
internal data class PassageTool(
    val selection: TextSelection,
    val group: TextSelection? = null,
    val existing: Boolean = false,
    val valid: Boolean,
    val anchor: PassageAnchor,
)

internal fun TextSelection.containsMark(other: TextSelection): Boolean {
    if (this == other) return true
    return block == other.block && (endBlock ?: block) == block && (other.endBlock ?: other.block) == block &&
        start <= other.start && end >= other.end
}

@Composable
internal fun PassageTools(
    tool: PassageTool,
    marks: List<ArticleAnnotation>,
    writable: Boolean,
    busy: Boolean,
    bottomInsetPx: Int,
    copy: () -> Unit,
    highlight: (Uuid?) -> Unit,
    comment: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val members = marks.filter { !it.hidden && it.position?.let(tool.selection::containsMark) == true }
    val mine = members.firstOrNull { it.canDelete && it.position == tool.selection }?.id
    val nHighlights = members.filter { !it.discussion }.distinctBy { it.author }.size
    val nComments = members.flatMap { it.commenters }.distinct().size
    // The toolbar floats over the article, so it uses the inverse surface instead of a fixed
    // dark colour that ignored the active theme.
    val color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.94f)
    val onColor = MaterialTheme.colorScheme.inverseOnSurface
    Layout(
        modifier = modifier,
        content = {
            PassageToolCard(
                tool = tool,
                nHighlights = nHighlights,
                nComments = nComments,
                mine = mine,
                writable = writable,
                busy = busy,
                color = color,
                onColor = onColor,
                strings = strings,
                copy = copy,
                highlight = highlight,
                comment = comment,
                modifier = Modifier.width(280.dp),
            )
            PassageToolTip(pointUp = true, color = color)
            PassageToolTip(pointUp = false, color = color)
        },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val margin = 8.dp.roundToPx()
        val gap = 2.dp.roundToPx()
        val maxCardWidth = (width - margin * 2).coerceAtLeast(0)
        val card = measurables[0].measure(Constraints(maxWidth = maxCardWidth, maxHeight = height))
        val tipUp = measurables[1].measure(Constraints())
        val tipDown = measurables[2].measure(Constraints())
        val tipHeight = tipUp.height
        val tipWidth = tipUp.width
        val toolHeight = card.height + tipHeight
        val anchorX = (tool.anchor.x * width).coerceIn(0f, width.toFloat())
        val anchorTop = (tool.anchor.top * height).coerceIn(0f, height.toFloat())
        val anchorBottom = (tool.anchor.bottom * height).coerceIn(0f, height.toFloat())
        val left =
            (anchorX - card.width / 2f).roundToInt().coerceIn(
                margin,
                (width - card.width - margin).coerceAtLeast(margin),
            )
        val spaceAbove = anchorTop - gap - margin
        val spaceBelow = height - bottomInsetPx - anchorBottom - gap - margin
        val below =
            when {
                spaceAbove >= toolHeight -> false
                spaceBelow >= toolHeight -> true
                else -> spaceBelow > spaceAbove
            }
        val availableTop = margin.toFloat()
        val availableBottom = (height - bottomInsetPx - toolHeight - margin).coerceAtLeast(margin).toFloat()
        val desiredTop = if (below) anchorBottom + gap else anchorTop - gap - toolHeight
        val blockTop = desiredTop.roundToInt().coerceIn(availableTop.roundToInt(), availableBottom.roundToInt())
        val tipLeft =
            (anchorX - tipWidth / 2f).roundToInt().coerceIn(
                left,
                (left + card.width - tipWidth).coerceAtLeast(left),
            )
        val tip = if (below) tipUp else tipDown
        val cardTop = if (below) blockTop + tipHeight else blockTop
        val tipTop = if (below) blockTop else blockTop + card.height
        layout(width, height) {
            card.place(left, cardTop)
            tip.place(tipLeft, tipTop)
        }
    }
}

@Composable
private fun PassageToolCard(
    tool: PassageTool,
    nHighlights: Int,
    nComments: Int,
    mine: Uuid?,
    writable: Boolean,
    busy: Boolean,
    color: Color,
    onColor: Color,
    strings: Strings,
    copy: () -> Unit,
    highlight: (Uuid?) -> Unit,
    comment: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Keep clicks on the toolbar surface from reaching the reader underneath. The empty handler
    // only marks the bounds as a hit target; it leaves button taps and focus untouched.
    Column(modifier.pointerInput(Unit) {}) {
        Column(Modifier.fillMaxWidth().background(color, RoundedCornerShape(20.dp)).padding(vertical = 6.dp)) {
            Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                ToolAction(
                    Icons.Outlined.ContentCopy,
                    strings.copy,
                    strings.copy,
                    enabled = true,
                    selected = false,
                    modifier = Modifier.weight(1f),
                    action = copy,
                )
                ToolAction(
                    Icons.Outlined.Edit,
                    strings.readerHighlight,
                    if (tool.existing) nHighlights.toString() else strings.readerHighlight,
                    writable && tool.valid && !busy,
                    mine != null,
                    Modifier.weight(1f),
                ) { highlight(mine) }
                ToolAction(
                    Icons.Outlined.ChatBubbleOutline,
                    strings.readerComments,
                    if (tool.existing) nComments.toString() else strings.readerComments,
                    tool.valid && (writable || tool.existing),
                    false,
                    Modifier.weight(1f),
                    comment,
                )
            }
            if (!tool.valid) {
                Text(
                    strings.readerSingleParagraph,
                    Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    color = onColor,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun PassageToolTip(
    pointUp: Boolean,
    color: Color,
) {
    Canvas(Modifier.size(20.dp, 8.dp).pointerInput(Unit) {}) {
        val u = 1.dp.toPx()
        val center = size.width / 2f
        val base = if (pointUp) size.height else 0f
        val direction = if (pointUp) -1f else 1f
        drawPath(
            Path().apply {
                moveTo(center - 9 * u, base)
                cubicTo(center - 6 * u, base, center - 2 * u, base + direction * 7 * u, center, base + direction * 7 * u)
                cubicTo(center + 2 * u, base + direction * 7 * u, center + 6 * u, base, center + 9 * u, base)
                close()
            },
            color,
        )
    }
}

@Composable
private fun ToolAction(
    icon: ImageVector,
    label: String,
    caption: String,
    enabled: Boolean,
    selected: Boolean,
    modifier: Modifier = Modifier,
    action: () -> Unit,
) {
    val base = MaterialTheme.colorScheme.inverseOnSurface
    val tint =
        if (selected) {
            MaterialTheme.colorScheme.inversePrimary
        } else {
            base.copy(alpha = if (enabled) 1f else .48f)
        }
    // Toolbar actions must not request focus on mouse press: losing focus collapses the
    // SelectionContainer and dismisses the toolbar before the click can complete.
    val latestAction = rememberUpdatedState(action)
    val latestEnabled = rememberUpdatedState(enabled)
    val tap =
        remember {
            Modifier.pointerInput(Unit) {
                detectTapGestures {
                    if (latestEnabled.value) latestAction.value()
                }
            }
        }
    Box(
        modifier =
            modifier
                .then(tap)
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    if (enabled) {
                        onClick(label = label) {
                            action()
                            true
                        }
                    } else {
                        disabled()
                    }
                }.padding(horizontal = 2.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(icon, label, tint = tint, modifier = Modifier.size(20.dp))
            Text(
                caption,
                color = tint,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                softWrap = false,
                textAlign = TextAlign.Center,
            )
        }
    }
}
