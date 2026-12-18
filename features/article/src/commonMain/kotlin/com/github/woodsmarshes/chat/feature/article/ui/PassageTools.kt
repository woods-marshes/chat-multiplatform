package com.github.woodsmarshes.chat.feature.article.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleAnnotation
import com.github.woodsmarshes.chat.core.contract.dto.article.TextSelection
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt
import kotlin.uuid.Uuid

@Serializable
internal data class PassageTool(
    val selection: TextSelection,
    val group: TextSelection? = null,
    val existing: Boolean = false,
    val valid: Boolean,
    val x: Float,
    val top: Float,
    val bottom: Float,
)

internal fun TextSelection.containsMark(other: TextSelection): Boolean {
    if (this == other) return true
    return block == other.block && (endBlock ?: block) == block && (other.endBlock ?: other.block) == block &&
        start <= other.start && end >= other.end
}

@Composable
internal fun PassageTools(
    tool: PassageTool,
    readerSize: IntSize,
    readerOffset: IntOffset,
    marks: List<ArticleAnnotation>,
    writable: Boolean,
    busy: Boolean,
    onGlass: (List<Float>?) -> Unit,
    dismiss: () -> Unit,
    copy: () -> Unit,
    highlight: (Uuid?) -> Unit,
    comment: () -> Unit,
) {
    val strings = LocalStrings.current
    val members = marks.filter { (val position, val hidden) ->
        !hidden && position?.let(tool.selection::containsMark) == true
    }
    val mine = members.firstOrNull { (val position, val canDelete) ->
        canDelete && position == tool.selection
    }?.id
    val nHighlights = members.filter { !it.discussion }.distinctBy { it.author }.size
    val nComments = members.flatMap { it.commenters }.distinct().size
    val width = with(LocalDensity.current) { 280.dp.roundToPx() }
    val height = with(LocalDensity.current) { 96.dp.roundToPx() }
    val x = readerOffset.x + (readerSize.width * tool.x).roundToInt()
    val y = readerOffset.y + (readerSize.height * tool.top).roundToInt()
    val below = y < height
    val start = (x - width / 2).coerceIn(readerOffset.x, (readerOffset.x + readerSize.width - width).coerceAtLeast(readerOffset.x))
    val tipHeight = with(LocalDensity.current) { 8.dp.roundToPx() }
    DisposableEffect(Unit) { onDispose { onGlass(null) } }
    val position =
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset {
                val offset =
                    IntOffset(
                        start.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
                        (if (below) readerOffset.y + (readerSize.height * tool.bottom).roundToInt() else y - popupContentSize.height)
                            .coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0)),
                    )
                // Blur the WebView pixels below the native popup, never the controls themselves.
                if (readerSize.width > 0 && readerSize.height > 0) {
                    onGlass(
                        listOf(
                            (offset.x - readerOffset.x).toFloat() / readerSize.width,
                            (offset.y - readerOffset.y + if (below) tipHeight else 0).toFloat() / readerSize.height,
                            popupContentSize.width.toFloat() / readerSize.width,
                            (popupContentSize.height - tipHeight).toFloat() / readerSize.height,
                        ),
                    )
                }
                return offset
            }
        }
    // The popup floats over the article, so it uses the inverse surface instead of a fixed
    // dark colour that ignored the active theme.
    val color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.94f)
    val onColor = MaterialTheme.colorScheme.inverseOnSurface
    Popup(position, dismiss, PopupProperties(focusable = true)) {
        Column(Modifier.width(280.dp)) {
            @Composable fun Tip() {
                Canvas(Modifier.fillMaxWidth().height(8.dp)) {
                    val center = (x - start).toFloat().coerceIn(8.dp.toPx(), size.width - 8.dp.toPx())
                    drawPath(
                        Path().apply {
                            val base = if (below) size.height else 0f
                            val direction = if (below) -1f else 1f
                            val u = 1.dp.toPx()
                            moveTo(center - 9 * u, base)
                            cubicTo(center - 6 * u, base, center - 2 * u, base + direction * 7 * u, center, base + direction * 7 * u)
                            cubicTo(center + 2 * u, base + direction * 7 * u, center + 6 * u, base, center + 9 * u, base)
                            close()
                        },
                        color,
                    )
                }
            }
            if (below) Tip()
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
            if (!below) Tip()
        }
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
    TextButton(
        enabled = enabled,
        onClick = action,
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp),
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
