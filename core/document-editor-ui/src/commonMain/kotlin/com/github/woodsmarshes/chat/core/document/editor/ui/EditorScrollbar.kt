package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

internal data class EditorScrollbarGeometry(
    val thumbTopPx: Float,
    val thumbHeightPx: Float,
    val trackRangePx: Float,
    val maxScroll: Int,
)

internal fun editorScrollbarGeometry(
    viewportHeightPx: Int,
    maxScroll: Int,
    scrollValue: Int,
    minThumbPx: Float,
): EditorScrollbarGeometry? {
    if (viewportHeightPx <= 0 || maxScroll <= 0 || maxScroll == Int.MAX_VALUE) return null
    val viewport = viewportHeightPx.toFloat()
    val contentHeight = viewport + maxScroll
    val thumbHeight = (viewport * viewport / contentHeight).coerceIn(minOf(minThumbPx, viewport), viewport)
    val trackRange = (viewport - thumbHeight).coerceAtLeast(0f)
    val fraction = scrollValue.coerceIn(0, maxScroll).toFloat() / maxScroll.toFloat()
    return EditorScrollbarGeometry(
        thumbTopPx = trackRange * fraction,
        thumbHeightPx = thumbHeight,
        trackRangePx = trackRange,
        maxScroll = maxScroll,
    )
}

/** Draggable vertical scrollbar bound to an editor viewport's [ScrollState]. */
@Composable
fun EditorScrollbar(
    scrollState: ScrollState,
    viewportHeightPx: Int,
    thumbColor: Color,
    modifier: Modifier = Modifier,
) {
    val currentViewportHeight by rememberUpdatedState(viewportHeightPx)
    Box(
        modifier =
            modifier
                .semantics { contentDescription = "Editor scrollbar" }
                .pointerInput(scrollState) {
                    val minThumbPx = 28.dp.toPx()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val geometry =
                            editorScrollbarGeometry(
                                viewportHeightPx = currentViewportHeight,
                                maxScroll = scrollState.maxValue,
                                scrollValue = scrollState.value,
                                minThumbPx = minThumbPx,
                            ) ?: return@awaitEachGesture
                        if (geometry.trackRangePx <= 0f) return@awaitEachGesture
                        val onThumb =
                            down.position.y in geometry.thumbTopPx..(geometry.thumbTopPx + geometry.thumbHeightPx)
                        val grabOffset =
                            if (onThumb) {
                                down.position.y - geometry.thumbTopPx
                            } else {
                                geometry.thumbHeightPx / 2f
                            }
                        down.consume()
                        if (!onThumb) {
                            val targetTop = (down.position.y - grabOffset).coerceIn(0f, geometry.trackRangePx)
                            val target = ((targetTop / geometry.trackRangePx) * geometry.maxScroll).roundToInt()
                            scrollState.dispatchRawDelta((target - scrollState.value).toFloat())
                        }
                        drag(down.id) { change ->
                            change.consume()
                            val current = scrollState.maxValue
                            val updated =
                                editorScrollbarGeometry(
                                    viewportHeightPx = currentViewportHeight,
                                    maxScroll = current,
                                    scrollValue = scrollState.value,
                                    minThumbPx = minThumbPx,
                                ) ?: return@drag
                            if (updated.trackRangePx <= 0f) return@drag
                            val newThumbTop = (change.position.y - grabOffset).coerceIn(0f, updated.trackRangePx)
                            val target = ((newThumbTop / updated.trackRangePx) * updated.maxScroll).roundToInt()
                            scrollState.dispatchRawDelta((target - scrollState.value).toFloat())
                        }
                    }
                }.drawBehind {
                    val geometry =
                        editorScrollbarGeometry(
                            viewportHeightPx = viewportHeightPx,
                            maxScroll = scrollState.maxValue,
                            scrollValue = scrollState.value,
                            minThumbPx = 28.dp.toPx(),
                        ) ?: return@drawBehind
                    val inset = 2.dp.toPx()
                    val thumbWidth = (size.width - inset * 2f).coerceAtLeast(1f)
                    drawRoundRect(
                        color = thumbColor,
                        topLeft = Offset(inset, geometry.thumbTopPx),
                        size = Size(thumbWidth, geometry.thumbHeightPx),
                        cornerRadius = CornerRadius(thumbWidth / 2f),
                    )
                },
    )
}
