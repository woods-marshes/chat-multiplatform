package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.document.TiptapHorizontalRule
import com.github.woodsmarshes.chat.core.document.TiptapImage
import com.github.woodsmarshes.chat.core.document.editor.EditorLineType
import com.github.woodsmarshes.chat.core.document.ui.TiptapDocumentStyle

/** Geometry of one interactive task checkbox, in draw-layer pixels. */
internal data class EditorTaskCheckboxTarget(
    val lineIndex: Int,
    val left: Float,
    val top: Float,
    val size: Float,
    val checked: Boolean,
)

/** Geometry of one rendered atomic block, in draw-layer pixels. */
internal data class EditorAtomTarget(
    val atom: EditorDisplayAtom,
    val rect: Rect,
)

/** Hit target and text for one code block copy action, in draw-layer pixels. */
internal data class EditorCodeCopyTarget(
    val blockId: String,
    val text: String,
    val rect: Rect,
)

/** Vertical extent of one blockquote container bar, in draw-layer pixels. */
internal data class EditorQuoteBarGeometry(
    val depth: Int,
    val left: Float,
    val top: Float,
    val bottom: Float,
)

/** Resolves every blockquote container to one continuous vertical bar over its child blocks. */
internal fun collectEditorQuoteBars(
    plan: EditorDisplayPlan,
    layout: TextLayoutResult,
): List<EditorQuoteBarGeometry> {
    val textLength = layout.layoutInput.text.length
    if (textLength == 0) return emptyList()
    val lastOffset = textLength - 1
    return plan.quotes.mapNotNull { quote ->
        if (quote.endOffset <= quote.startOffset) return@mapNotNull null
        val firstLine = layout.getLineForOffset(quote.startOffset.coerceIn(0, lastOffset))
        val lastLine = layout.getLineForOffset((quote.endOffset - 1).coerceIn(0, lastOffset))
        val top = layout.getLineTop(firstLine)
        val bottom = layout.getLineBottom(lastLine)
        if (bottom <= top) null else EditorQuoteBarGeometry(quote.depth, quote.indentPx, top, bottom)
    }
}

/** Layout-derived hit targets and rectangles computed alongside decoration drawing. */
internal data class EditorDecorationGeometry(
    val lineRects: List<Rect>,
    val checkboxes: List<EditorTaskCheckboxTarget>,
    val atoms: List<EditorAtomTarget>,
    val codeCopyButtons: List<EditorCodeCopyTarget> = emptyList(),
)

private data class CodeChromeMetrics(
    val cardLeft: Float,
    val cardTop: Float,
    val cardRight: Float,
    val cardBottom: Float,
    val headerTop: Float,
    val actionRect: Rect?,
    val languageLeft: Float,
    val actionSizePx: Float,
)

private fun codeChromeMetrics(
    chrome: EditorCodeBlockChrome,
    line: EditorDisplayLine,
    layout: TextLayoutResult,
    style: TiptapDocumentStyle,
    density: Density,
    layoutDirection: LayoutDirection,
): CodeChromeMetrics? {
    val textLength = layout.layoutInput.text.length
    if (textLength == 0) return null
    val lastOffset = (textLength - 1).coerceAtLeast(0)
    val topOffset = (chrome.topAreaOffset ?: line.displayStart).coerceIn(0, lastOffset)
    val topLine = layout.getLineForOffset(topOffset)
    val codeRange = visualLineRange(layout, line.displayStart, line.displayEnd, textLength)
    val bottomLine =
        chrome.bottomPaddingOffset?.let { layout.getLineForOffset(it.coerceIn(0, lastOffset)) }
            ?: codeRange.last
    val cardTop = layout.getLineTop(topLine)
    val cardBottom = layout.getLineBottom(bottomLine).coerceAtLeast(cardTop)
    val contentWidth = layout.size.width.toFloat()
    val rtl = layoutDirection == LayoutDirection.Rtl
    val codePaddingStart =
        with(density) {
            style.codeBlock.contentPadding
                .calculateLeftPadding(LayoutDirection.Ltr)
                .toPx()
        }
    val codePaddingEnd =
        with(density) {
            style.codeBlock.contentPadding
                .calculateRightPadding(LayoutDirection.Ltr)
                .toPx()
        }
    val baseIndent = (line.indentPx - codePaddingStart).coerceAtLeast(0f)
    val originX =
        if (rtl) {
            with(density) {
                style.codeBlock.contentPadding
                    .calculateRightPadding(layoutDirection)
                    .toPx() +
                    EDITOR_SCROLLBAR_GUTTER_DP.dp.toPx()
            }
        } else {
            0f
        }
    val cardLeft: Float
    val cardRight: Float
    if (rtl) {
        cardLeft = originX
        cardRight = (originX + contentWidth - baseIndent).coerceAtLeast(cardLeft)
    } else {
        cardLeft = baseIndent
        cardRight = (contentWidth + codePaddingEnd).coerceAtLeast(cardLeft)
    }
    val headerVisible = chrome.showLanguage || chrome.showCopyButton
    val actionSize = chrome.actionSizePx
    val headerTop = cardTop + chrome.topInsetPx
    val actionRect =
        if (chrome.showCopyButton && headerVisible) {
            val left = (cardRight - codePaddingEnd - actionSize).coerceAtLeast(cardLeft)
            Rect(left, headerTop, left + actionSize, headerTop + actionSize)
        } else {
            null
        }
    val languageLeft = cardLeft + codePaddingStart
    return CodeChromeMetrics(
        cardLeft = cardLeft,
        cardTop = cardTop,
        cardRight = cardRight,
        cardBottom = cardBottom,
        headerTop = headerTop,
        actionRect = actionRect,
        languageLeft = languageLeft,
        actionSizePx = actionSize,
    )
}

private fun editorTaskCheckboxTop(
    lineTop: Float,
    firstLineHeight: Float,
    taskSizePx: Float,
    taskTopPaddingPx: Float,
): Float = lineTop + ((firstLineHeight - taskSizePx).coerceAtLeast(0f) / 2f) + taskTopPaddingPx

internal fun collectEditorDecorationGeometry(
    plan: EditorDisplayPlan,
    layout: TextLayoutResult,
    style: TiptapDocumentStyle,
    density: Density,
    layoutDirection: LayoutDirection = LayoutDirection.Ltr,
    markerWidthsPx: Map<String, Float> = emptyMap(),
): EditorDecorationGeometry {
    val textLength = layout.layoutInput.text.length
    if (textLength == 0) return EditorDecorationGeometry(emptyList(), emptyList(), emptyList())
    val lineRects = ArrayList<Rect>(plan.lines.size)
    val checkboxes = mutableListOf<EditorTaskCheckboxTarget>()
    val taskSizePx = with(density) { style.list.taskCheckboxSize.toPx() }
    val taskGapPx = with(density) { style.list.taskCheckboxGap.toPx() }
    val taskTopPadPx = with(density) { style.list.taskCheckboxTopPadding.toPx() }
    val rtl = layoutDirection == LayoutDirection.Rtl
    val contentWidth = layout.size.width.toFloat()
    val originX =
        if (rtl) {
            with(density) {
                style.codeBlock.contentPadding
                    .calculateRightPadding(layoutDirection)
                    .toPx() +
                    EDITOR_SCROLLBAR_GUTTER_DP.dp.toPx()
            }
        } else {
            0f
        }
    for (line in plan.lines) {
        val range = visualLineRange(layout, line.displayStart, line.displayEnd, textLength)
        val top = layout.getLineTop(range.first)
        val bottom = layout.getLineBottom(range.last)
        val firstLineHeight = layout.getLineBottom(range.first) - top
        lineRects += Rect(originX, top, originX + contentWidth, bottom)
        val taskChecked = line.presentation.taskChecked
        if (taskChecked != null) {
            val leftLocal = (line.indentPx - taskSizePx - taskGapPx).coerceAtLeast(0f)
            val left =
                if (rtl) {
                    (originX + contentWidth - line.indentPx + taskGapPx)
                        .coerceIn(originX, (originX + contentWidth - taskSizePx).coerceAtLeast(originX))
                } else {
                    leftLocal
                }
            checkboxes +=
                EditorTaskCheckboxTarget(
                    lineIndex = line.presentation.index,
                    left = left,
                    top = editorTaskCheckboxTop(top, firstLineHeight, taskSizePx, taskTopPadPx),
                    size = taskSizePx,
                    checked = taskChecked,
                )
        }
    }
    val atoms = mutableListOf<EditorAtomTarget>()
    for (atom in plan.atoms) {
        val offset = atom.displayOffset ?: continue
        val visualLine = layout.getLineForOffset(offset.coerceIn(0, textLength - 1))
        val top = layout.getLineTop(visualLine)
        val bottom = layout.getLineBottom(visualLine)
        atoms +=
            EditorAtomTarget(
                atom = atom,
                rect = Rect(originX, top, originX + contentWidth, bottom),
            )
    }
    val codeCopyButtons = mutableListOf<EditorCodeCopyTarget>()
    for (chrome in plan.codeBlocks) {
        val line = plan.lines.getOrNull(chrome.lineIndex) ?: continue
        val metrics = codeChromeMetrics(chrome, line, layout, style, density, layoutDirection) ?: continue
        val action = metrics.actionRect ?: continue
        codeCopyButtons +=
            EditorCodeCopyTarget(
                blockId = chrome.blockId,
                text = line.presentation.text,
                rect = action,
            )
    }
    return EditorDecorationGeometry(lineRects, checkboxes, atoms, codeCopyButtons)
}

internal fun DrawScope.drawEditorDecorations(
    plan: EditorDisplayPlan,
    layout: TextLayoutResult,
    style: TiptapDocumentStyle,
    density: Density,
    textMeasurer: TextMeasurer,
    copiedCodeBlockId: String? = null,
    markerWidthsPx: Map<String, Float> = emptyMap(),
    copyLabel: String,
    copiedLabel: String,
    visibleTopPx: Float = 0f,
    visibleBottomPx: Float = Float.MAX_VALUE,
) {
    val textLength = layout.layoutInput.text.length
    if (textLength == 0) return
    val colors = style.colors
    val barWidthPx = with(density) { style.spacing.quoteBarWidth.toPx() }
    val codeCorner = with(density) { style.codeBlock.cornerRadius.toPx() }
    val codeStroke = with(density) { 1.dp.toPx() }
    val listGapPx = with(density) { style.list.markerGap.toPx() }
    val listMinWidthPx = with(density) { style.list.markerMinWidth.toPx() }
    val taskSizePx = with(density) { style.list.taskCheckboxSize.toPx() }
    val taskGapPx = with(density) { style.list.taskCheckboxGap.toPx() }
    val taskTopPadPx = with(density) { style.list.taskCheckboxTopPadding.toPx() }
    val taskCornerPx = with(density) { style.list.taskCheckboxCornerRadius.toPx() }
    val ruleStrokePx = with(density) { 1.dp.toPx() }
    val imageCornerPx = with(density) { style.imageCornerRadius.toPx() }
    val atomGapPx = with(density) { 8.dp.toPx() }
    val contentWidth = layout.size.width.toFloat()
    val rtl = layoutDirection == LayoutDirection.Rtl
    val originX =
        if (rtl) {
            with(density) {
                style.codeBlock.contentPadding
                    .calculateRightPadding(layoutDirection)
                    .toPx() +
                    EDITOR_SCROLLBAR_GUTTER_DP.dp.toPx()
            }
        } else {
            0f
        }

    for (bar in collectEditorQuoteBars(plan, layout)) {
        if (bar.bottom < visibleTopPx || bar.top > visibleBottomPx) continue
        val x = (originX + bar.left).coerceIn(originX, (originX + contentWidth - barWidthPx).coerceAtLeast(originX))
        drawRoundRect(
            color = colors.quoteBar,
            topLeft = Offset(x, bar.top),
            size = Size(barWidthPx, bar.bottom - bar.top),
            cornerRadius = CornerRadius(barWidthPx / 2f, barWidthPx / 2f),
        )
    }

    for (chrome in plan.codeBlocks) {
        val line = plan.lines.getOrNull(chrome.lineIndex) ?: continue
        val metrics = codeChromeMetrics(chrome, line, layout, style, density, layoutDirection) ?: continue
        if (metrics.cardBottom < visibleTopPx || metrics.cardTop > visibleBottomPx) continue
        val cardWidth = (metrics.cardRight - metrics.cardLeft).coerceAtLeast(0f)
        val cardHeight = (metrics.cardBottom - metrics.cardTop).coerceAtLeast(0f)
        if (cardWidth > 0f && cardHeight > 0f) {
            drawRoundRect(
                color = style.codeBlock.background,
                topLeft = Offset(metrics.cardLeft, metrics.cardTop),
                size = Size(cardWidth, cardHeight),
                cornerRadius = CornerRadius(codeCorner),
            )
            drawRoundRect(
                color = style.codeBlock.borderColor,
                topLeft = Offset(metrics.cardLeft, metrics.cardTop),
                size = Size(cardWidth, cardHeight),
                cornerRadius = CornerRadius(codeCorner),
                style = Stroke(width = codeStroke),
            )
        }
        val language = chrome.language
        if (chrome.showLanguage && language != null) {
            val languageStyle = style.codeBlock.languageStyle.copy(color = colors.muted)
            val measured = textMeasurer.measure(language, languageStyle)
            val y = metrics.headerTop + (metrics.actionSizePx - measured.size.height) / 2f
            drawText(measured, topLeft = Offset(metrics.languageLeft, y))
        }
        val actionRect = metrics.actionRect
        if (actionRect != null) {
            val copied = copiedCodeBlockId == chrome.blockId
            val corner = CornerRadius(with(density) { style.codeBlock.actionCornerRadius.toPx() })
            drawRoundRect(
                color = if (copied) colors.accent.copy(alpha = 0.14f) else colors.codeActionBackground,
                topLeft = actionRect.topLeft,
                size = actionRect.size,
                cornerRadius = corner,
            )
            val labelStyle: TextStyle =
                style.codeBlock.languageStyle.copy(
                    color = if (copied) colors.codeActionCopiedForeground else colors.codeActionForeground,
                )
            val measure = textMeasurer.measure(if (copied) copiedLabel else copyLabel, labelStyle)
            val labelX = actionRect.left + (actionRect.width - measure.size.width) / 2f
            val labelY = actionRect.top + (actionRect.height - measure.size.height) / 2f
            drawText(measure, topLeft = Offset(labelX, labelY))
        }
    }

    for (line in plan.lines) {
        val presentation = line.presentation
        val range = visualLineRange(layout, line.displayStart, line.displayEnd, textLength)
        val top = layout.getLineTop(range.first)
        val firstLineHeight = layout.getLineBottom(range.first) - top
        if (top + firstLineHeight < visibleTopPx || top > visibleBottomPx) continue

        val marker = presentation.listMarker
        if (marker != null) {
            val measured = textMeasurer.measure(marker, style.list.markerStyle)
            val measuredWidth = measured.size.width.toFloat()
            val columnWidth = maxOf(listMinWidthPx, measuredWidth) + listGapPx
            val itemStartLocal = (line.indentPx - columnWidth).coerceAtLeast(0f)
            val markerX =
                if (rtl) {
                    (originX + contentWidth - itemStartLocal - measuredWidth).coerceAtLeast(originX)
                } else {
                    originX + itemStartLocal
                }
            val markerY = top + (firstLineHeight - measured.size.height) / 2f
            drawText(measured, topLeft = Offset(markerX, markerY))
        }

        val taskChecked = presentation.taskChecked
        if (taskChecked != null) {
            val columnWidth = taskSizePx + taskGapPx
            val itemStartLocal = (line.indentPx - columnWidth).coerceAtLeast(0f)
            val left =
                if (rtl) {
                    (originX + contentWidth - itemStartLocal - taskSizePx).coerceAtLeast(originX)
                } else {
                    originX + itemStartLocal
                }
            val boxTop = editorTaskCheckboxTop(top, firstLineHeight, taskSizePx, taskTopPadPx)
            val corner = CornerRadius(taskCornerPx)
            if (taskChecked) {
                drawRoundRect(
                    color = colors.accent,
                    topLeft = Offset(left, boxTop),
                    size = Size(taskSizePx, taskSizePx),
                    cornerRadius = corner,
                )
                val path =
                    Path().apply {
                        moveTo(left + taskSizePx * 0.24f, boxTop + taskSizePx * 0.52f)
                        lineTo(left + taskSizePx * 0.43f, boxTop + taskSizePx * 0.70f)
                        lineTo(left + taskSizePx * 0.76f, boxTop + taskSizePx * 0.32f)
                    }
                drawPath(
                    path = path,
                    color = colors.onAccent,
                    style =
                        Stroke(
                            width = taskSizePx * 0.11f,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                )
            } else {
                drawRoundRect(
                    color = colors.muted,
                    topLeft = Offset(left, boxTop),
                    size = Size(taskSizePx, taskSizePx),
                    cornerRadius = corner,
                    style = Stroke(width = taskSizePx * 0.09f),
                )
            }
        }
    }

    for (atom in plan.atoms) {
        val offset = atom.displayOffset ?: continue
        val visualLine = layout.getLineForOffset(offset.coerceIn(0, textLength - 1))
        val lineTop = layout.getLineTop(visualLine)
        val lineBottom = layout.getLineBottom(visualLine)
        if (lineBottom < visibleTopPx || lineTop > visibleBottomPx) continue
        when (atom.presentation.block) {
            is TiptapHorizontalRule -> {
                val y = (lineTop + lineBottom) / 2f
                val inset = 2.dp.toPx()
                drawLine(
                    color = colors.divider,
                    start = Offset(originX + inset, y),
                    end = Offset((originX + contentWidth - inset).coerceAtLeast(originX + inset), y),
                    strokeWidth = ruleStrokePx,
                )
            }

            is TiptapImage -> {
                val top = lineTop + atomGapPx
                val bottom = lineBottom - atomGapPx
                val baseIndent =
                    editorAtomIndentPx(atom.presentation, density, style, markerWidthsPx)
                        .coerceAtMost(contentWidth)
                val imageWidth = (contentWidth - baseIndent).coerceAtLeast(0f)
                val left = if (rtl) originX else originX + baseIndent
                if (bottom > top && imageWidth > 0f) {
                    drawRoundRect(
                        color = colors.imagePlaceholder,
                        topLeft = Offset(left, top),
                        size = Size(imageWidth, bottom - top),
                        cornerRadius = CornerRadius(imageCornerPx),
                    )
                }
            }

            else -> {
                Unit
            }
        }
    }
}

internal fun visualLineRange(
    layout: TextLayoutResult,
    start: Int,
    endExclusive: Int,
    textLength: Int = layout.layoutInput.text.length,
): IntRange {
    val safeStart = start.coerceIn(0, (textLength - 1).coerceAtLeast(0))
    val lastOffset =
        if (endExclusive > start) (endExclusive - 1).coerceIn(0, (textLength - 1).coerceAtLeast(0)) else safeStart
    val first = layout.getLineForOffset(safeStart)
    val last = layout.getLineForOffset(lastOffset).coerceAtLeast(first)
    return first..last
}
