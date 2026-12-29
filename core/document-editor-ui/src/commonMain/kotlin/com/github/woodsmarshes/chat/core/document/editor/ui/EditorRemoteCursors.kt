package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One remote collaborator's caret and selection in flat editor offsets. */
data class EditorRemoteCursor(
    val id: String,
    val name: String,
    val color: Color,
    val anchor: Int,
    val head: Int,
)

internal class EditorRemoteCursorLabelCache {
    private val layouts = mutableMapOf<String, TextLayoutResult>()

    fun layoutFor(
        label: String,
        textMeasurer: TextMeasurer,
    ): TextLayoutResult {
        layouts[label]?.let { return it }
        if (layouts.size >= MAX_CURSOR_LABEL_CACHE_SIZE) layouts.clear()
        return textMeasurer.measure(label, EditorRemoteCursorLabelStyle).also { layouts[label] = it }
    }
}

private val EditorRemoteCursorLabelStyle =
    TextStyle(
        color = Color.White,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
    )

private const val MAX_CURSOR_LABEL_CACHE_SIZE = 64

internal fun DrawScope.drawEditorPreviewCursor(
    plan: EditorDisplayPlan,
    layout: TextLayoutResult,
    rawOffset: Int,
    color: Color,
    density: Density,
    visibleTopPx: Float = 0f,
    visibleBottomPx: Float = Float.MAX_VALUE,
) {
    val textLength = layout.layoutInput.text.length
    if (textLength == 0) return
    val displayOffset = plan.rawOffsetToDisplay(rawOffset).coerceIn(0, textLength)
    val line = layout.getLineForOffset(displayOffset)
    val lineTop = layout.getLineTop(line)
    val lineBottom = layout.getLineBottom(line)
    if (lineBottom < visibleTopPx || lineTop > visibleBottomPx) return
    val x = layout.getHorizontalPosition(displayOffset, usePrimaryDirection = true)
    drawLine(
        color = color,
        start = Offset(x, lineTop),
        end = Offset(x, lineBottom),
        strokeWidth = with(density) { 3.dp.toPx() },
    )
}

internal fun DrawScope.drawRemoteCursors(
    plan: EditorDisplayPlan,
    layout: TextLayoutResult,
    cursors: List<EditorRemoteCursor>,
    textMeasurer: TextMeasurer,
    density: Density,
    labelCache: EditorRemoteCursorLabelCache? = null,
    anonymousLabel: String = "Guest",
    visibleTopPx: Float = 0f,
    visibleBottomPx: Float = Float.MAX_VALUE,
) {
    val textLength = layout.layoutInput.text.length
    if (textLength == 0 || cursors.isEmpty()) return
    val caretWidth = with(density) { 2.dp.toPx() }
    val labelPaddingH = with(density) { 5.dp.toPx() }
    val labelPaddingV = with(density) { 2.dp.toPx() }
    val labelCorner = with(density) { 3.dp.toPx() }
    for (cursor in cursors) {
        val anchorDisplay = plan.rawOffsetToDisplay(cursor.anchor)
        val headDisplay = plan.rawOffsetToDisplay(cursor.head)
        val selectionStart = minOf(anchorDisplay, headDisplay).coerceIn(0, textLength)
        val selectionEnd = maxOf(anchorDisplay, headDisplay).coerceIn(0, textLength)
        if (selectionEnd > selectionStart) {
            val selectionStartLine = layout.getLineForOffset(selectionStart)
            val selectionEndLine = layout.getLineForOffset((selectionEnd - 1).coerceAtLeast(0))
            val selectionTop = layout.getLineTop(selectionStartLine)
            val selectionBottom = layout.getLineBottom(selectionEndLine)
            if (selectionBottom >= visibleTopPx && selectionTop <= visibleBottomPx) {
                drawPath(
                    path = layout.getPathForRange(selectionStart, selectionEnd),
                    color = cursor.color.copy(alpha = 0.24f),
                )
            }
        }
        val caretOffset = headDisplay.coerceIn(0, textLength)
        val caretLine = layout.getLineForOffset(caretOffset)
        val lineTop = layout.getLineTop(caretLine)
        val lineBottom = layout.getLineBottom(caretLine)
        if (lineBottom < visibleTopPx || lineTop > visibleBottomPx) continue
        val caretX = layout.getHorizontalPosition(caretOffset, usePrimaryDirection = true)
        drawLine(
            color = cursor.color,
            start = Offset(caretX, lineTop),
            end = Offset(caretX, lineBottom),
            strokeWidth = caretWidth,
        )
        val labelText = cursor.name.ifBlank { anonymousLabel }
        val label =
            labelCache?.layoutFor(labelText, textMeasurer)
                ?: textMeasurer.measure(labelText, EditorRemoteCursorLabelStyle)
        val labelWidth = label.size.width + labelPaddingH * 2f
        val labelHeight = label.size.height + labelPaddingV * 2f
        val labelX = caretX.coerceIn(0f, (size.width - labelWidth).coerceAtLeast(0f))
        val labelY = (lineTop - labelHeight).takeIf { it >= 0f } ?: lineBottom
        drawRoundRect(
            color = cursor.color,
            topLeft = Offset(labelX, labelY),
            size = Size(labelWidth, labelHeight),
            cornerRadius = CornerRadius(labelCorner),
        )
        drawText(
            textLayoutResult = label,
            topLeft = Offset(labelX + labelPaddingH, labelY + labelPaddingV),
        )
    }
}
