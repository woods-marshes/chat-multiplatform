package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.github.woodsmarshes.chat.core.document.TiptapBlock
import com.github.woodsmarshes.chat.core.document.TiptapCodeBlock
import com.github.woodsmarshes.chat.core.document.TiptapCodeToken
import com.github.woodsmarshes.chat.core.document.TiptapHorizontalRule
import com.github.woodsmarshes.chat.core.document.TiptapImage
import com.github.woodsmarshes.chat.core.document.TiptapMark
import com.github.woodsmarshes.chat.core.document.TiptapTextAlign
import com.github.woodsmarshes.chat.core.document.editor.EditorAtomPresentation
import com.github.woodsmarshes.chat.core.document.editor.EditorContainerRef
import com.github.woodsmarshes.chat.core.document.editor.EditorLinePresentation
import com.github.woodsmarshes.chat.core.document.editor.EditorLineType
import com.github.woodsmarshes.chat.core.document.editor.EditorListKind
import com.github.woodsmarshes.chat.core.document.editor.EditorPresentation
import com.github.woodsmarshes.chat.core.document.ui.TiptapDocumentLineHeightStyle
import com.github.woodsmarshes.chat.core.document.ui.TiptapDocumentStyle

/**
 * A raw-text range replacement applied in the text field's output transformation.
 *
 * Replacements are stored in display order so an output transformation can apply them from last to
 * first while raw offsets still refer to the untransformed buffer.
 */
internal data class EditorRawReplacement(
    val rawStart: Int,
    val rawEnd: Int,
    val replacement: String,
)

/** Maps one contiguous raw range to its display range. */
internal data class EditorMappingSegment(
    val rawStart: Int,
    val rawEnd: Int,
    val displayStart: Int,
    val displayEnd: Int,
)

/** Display offset metadata for one editable engine line. */
internal data class EditorDisplayLine(
    val presentation: EditorLinePresentation,
    val rawStart: Int,
    val rawEnd: Int,
    val displayStart: Int,
    val displayEnd: Int,
    val indentPx: Float,
)

/** Display placement for one atomic block, with a null [displayOffset] outside the text flow. */
internal data class EditorDisplayAtom(
    val presentation: EditorAtomPresentation,
    val blockId: String,
    val displayOffset: Int?,
    val contentHeightPx: Float,
    val lineHeightPx: Float,
)

internal data class EditorDisplaySpacer(
    val boundary: Int,
    val displayOffset: Int,
    val heightPx: Float,
)

internal data class EditorDisplaySpanStyle(
    val start: Int,
    val end: Int,
    val style: SpanStyle,
)

internal data class EditorDisplayParagraphStyle(
    val start: Int,
    val end: Int,
    val style: ParagraphStyle,
)

/** Display offset range of one blockquote container; [startOffset, endOffset) is half-open. */
internal data class EditorDisplayQuote(
    val blockId: String?,
    val depth: Int,
    val startOffset: Int,
    val endOffset: Int,
    /** Start-side offset of the outer bar, including enclosing list indentation. */
    val indentPx: Float = 0f,
)

/** Display geometry and metadata for one rendered code block card. */
internal data class EditorCodeBlockChrome(
    val lineIndex: Int,
    val blockId: String,
    val language: String?,
    val showLanguage: Boolean,
    val showCopyButton: Boolean,
    /** Display offset of the virtual header/top-padding line preceding the code text. */
    val topAreaOffset: Int?,
    val topAreaHeightPx: Float,
    val topInsetPx: Float,
    val headerSpacingPx: Float,
    val actionSizePx: Float,
    /** Display offset of the virtual bottom-padding line after the code text. */
    val bottomPaddingOffset: Int?,
    val bottomPaddingPx: Float,
)

/**
 * Pure projection from the engine document into the displayed text layout.
 *
 * Compose treats each `ParagraphStyle` range as a paragraph boundary, so raw block-separator
 * newlines are replaced by zero-width virtual characters and line breaks come from adjacent
 * paragraph-style regions. Raw text stays canonical and is never modified by this plan.
 */
internal data class EditorDisplayPlan(
    val rawText: String,
    val displayText: String,
    val replacements: List<EditorRawReplacement>,
    val segments: List<EditorMappingSegment>,
    val lines: List<EditorDisplayLine>,
    val atoms: List<EditorDisplayAtom>,
    val spacers: List<EditorDisplaySpacer>,
    val spanStyles: List<EditorDisplaySpanStyle>,
    val paragraphStyles: List<EditorDisplayParagraphStyle>,
    val quotes: List<EditorDisplayQuote> = emptyList(),
    val codeBlocks: List<EditorCodeBlockChrome> = emptyList(),
) {
    val leadingAtoms: List<EditorDisplayAtom>
        get() = atoms.filter { it.presentation.boundary == 0 }

    val trailingAtoms: List<EditorDisplayAtom>
        get() = atoms.filter { it.presentation.boundary >= lines.size }

    val inFlowAtoms: List<EditorDisplayAtom>
        get() = atoms.filter { it.displayOffset != null }

    fun rawOffsetToDisplay(rawOffset: Int): Int {
        val offset = rawOffset.coerceIn(0, rawText.length)
        for (segment in segments) {
            if (offset < segment.rawStart) return segment.displayStart
            if (offset == segment.rawStart) return segment.displayStart
            if (offset < segment.rawEnd) {
                val rawLength = segment.rawEnd - segment.rawStart
                val displayLength = segment.displayEnd - segment.displayStart
                return if (rawLength == displayLength) {
                    segment.displayStart + (offset - segment.rawStart)
                } else {
                    segment.displayEnd
                }
            }
        }
        return displayText.length
    }

    fun displayOffsetToRaw(displayOffset: Int): Int {
        val offset = displayOffset.coerceIn(0, displayText.length)
        for (segment in segments) {
            if (offset <= segment.displayStart) return segment.rawStart
            if (offset < segment.displayEnd) {
                val rawLength = segment.rawEnd - segment.rawStart
                val displayLength = segment.displayEnd - segment.displayStart
                if (rawLength == 0) return segment.rawStart
                if (rawLength == displayLength) {
                    return (segment.rawStart + (offset - segment.displayStart)).coerceAtMost(segment.rawEnd)
                }
                return if (offset - segment.displayStart >= displayLength / 2) {
                    segment.rawEnd
                } else {
                    segment.rawStart
                }
            }
        }
        return rawText.length
    }
}

internal const val EDITOR_VIRTUAL_LINE_CHAR: Char = '\u200B'

internal const val EDITOR_QUOTE_INDENT_DP = 17f
internal const val EDITOR_LIST_BASE_INDENT_DP = 30f
internal const val EDITOR_LIST_INDENT_STEP_DP = 30f
internal const val EDITOR_CODE_HORIZONTAL_PADDING_DP = 14f
internal const val EDITOR_SCROLLBAR_GUTTER_DP = 14f
private const val DEFAULT_IMAGE_HEIGHT_DP = 180f
private const val ATOM_VERTICAL_GAP_DP = 8f
private const val HORIZONTAL_RULE_LINE_HEIGHT_DP = 28f
private const val EMPTY_LINE_MIN_HEIGHT_DP = 24f
private const val EDITOR_INDENT_EPSILON_SP = 0.01f

internal fun editorListColumnWidthPx(
    ref: EditorContainerRef.ListItem,
    style: TiptapDocumentStyle,
    density: Density,
    markerWidthsPx: Map<String, Float> = emptyMap(),
): Float =
    with(density) {
        if (ref.kind == EditorListKind.TASK) {
            style.list.taskCheckboxSize.toPx() + style.list.taskCheckboxGap.toPx()
        } else {
            val measured = ref.marker?.let { markerWidthsPx[it] } ?: 0f
            maxOf(style.list.markerMinWidth.toPx(), measured) + style.list.markerGap.toPx()
        }
    }

internal fun editorPathListIndentPx(
    path: List<EditorContainerRef>,
    style: TiptapDocumentStyle,
    density: Density,
    markerWidthsPx: Map<String, Float> = emptyMap(),
): Float =
    path
        .filterIsInstance<EditorContainerRef.ListItem>()
        .sumOf { ref ->
            editorListColumnWidthPx(ref, style, density, markerWidthsPx).toDouble()
        }.toFloat()

/** Legacy depth-based indent used only by the fallback plan and quote bars without list paths. */
internal fun editorListIndentPx(
    listDepth: Int?,
    density: Density,
): Float =
    if (listDepth == null) {
        0f
    } else {
        with(density) {
            EDITOR_LIST_BASE_INDENT_DP.dp.toPx() + listDepth * EDITOR_LIST_INDENT_STEP_DP.dp.toPx()
        }
    }

internal fun editorQuoteBarOffsetPx(
    quoteDepth: Int,
    listDepth: Int?,
    style: TiptapDocumentStyle,
    density: Density,
    listPath: List<EditorContainerRef.ListItem> = emptyList(),
    markerWidthsPx: Map<String, Float> = emptyMap(),
): Float {
    val listIndent =
        if (listPath.isNotEmpty()) {
            editorPathListIndentPx(listPath, style, density, markerWidthsPx)
        } else {
            editorListIndentPx(listDepth, density)
        }
    return listIndent +
        with(density) { (quoteDepth - 1).coerceAtLeast(0) * EDITOR_QUOTE_INDENT_DP.dp.toPx() }
}

internal fun editorCodeHorizontalPaddingPx(
    style: TiptapDocumentStyle,
    density: Density,
): Float =
    with(density) {
        style.codeBlock.contentPadding
            .calculateLeftPadding(LayoutDirection.Ltr)
            .toPx()
    }

internal fun editorLineIndentPx(
    presentation: EditorLinePresentation,
    density: Density,
    style: TiptapDocumentStyle? = null,
    markerWidthsPx: Map<String, Float> = emptyMap(),
): Float {
    val quote = with(density) { presentation.quoteDepth * EDITOR_QUOTE_INDENT_DP.dp.toPx() }
    val list =
        if (style != null) {
            editorPathListIndentPx(presentation.containerPath, style, density, markerWidthsPx)
        } else {
            editorListIndentPx(presentation.listDepth, density)
        }
    val codePadding =
        if (presentation.kind == EditorLineType.CODE_BLOCK) {
            if (style != null) {
                editorCodeHorizontalPaddingPx(style, density)
            } else {
                with(density) { EDITOR_CODE_HORIZONTAL_PADDING_DP.dp.toPx() }
            }
        } else {
            0f
        }
    return quote + list + codePadding
}

/** Container left inset of a line, excluding code content padding. */
internal fun editorLineBlockIndentPx(
    presentation: EditorLinePresentation,
    density: Density,
    style: TiptapDocumentStyle? = null,
    markerWidthsPx: Map<String, Float> = emptyMap(),
): Float =
    with(density) { presentation.quoteDepth * EDITOR_QUOTE_INDENT_DP.dp.toPx() } +
        if (style != null) {
            editorPathListIndentPx(presentation.containerPath, style, density, markerWidthsPx)
        } else {
            editorListIndentPx(presentation.listDepth, density)
        }

internal fun editorAtomIndentPx(
    presentation: EditorAtomPresentation,
    density: Density,
    style: TiptapDocumentStyle? = null,
    markerWidthsPx: Map<String, Float> = emptyMap(),
): Float =
    with(density) { presentation.quoteDepth * EDITOR_QUOTE_INDENT_DP.dp.toPx() } +
        if (style != null) {
            editorPathListIndentPx(presentation.containerPath, style, density, markerWidthsPx)
        } else {
            editorListIndentPx(presentation.listDepth, density)
        }

internal fun buildEditorDisplayPlan(
    presentation: EditorPresentation,
    rawText: String,
    style: TiptapDocumentStyle,
    density: Density,
    imageHeightsPx: Map<String, Int>,
    markerWidthsPx: Map<String, Float> = emptyMap(),
    codeTokens: ((String, String?) -> List<TiptapCodeToken>)? = null,
): EditorDisplayPlan {
    var expectedRawOffset = 0
    for (line in presentation.lines) {
        if (line.start != expectedRawOffset || line.text.length != line.end - line.start) {
            return buildFallbackPlan(presentation, rawText, style, density, markerWidthsPx)
        }
        if (!rawText.startsWith(line.text, line.start)) {
            return buildFallbackPlan(presentation, rawText, style, density, markerWidthsPx)
        }
        expectedRawOffset = line.end + 1
    }
    if (presentation.lines.isNotEmpty() && presentation.lines.last().end != rawText.length) {
        return buildFallbackPlan(presentation, rawText, style, density, markerWidthsPx)
    }
    if (presentation.lines.isEmpty() && presentation.atoms.isEmpty()) {
        return buildFallbackPlan(presentation, rawText, style, density, markerWidthsPx)
    }

    val display = StringBuilder(rawText.length + presentation.lines.size * 6)
    val replacements = mutableListOf<EditorRawReplacement>()
    val segments = mutableListOf<EditorMappingSegment>()
    val lines = ArrayList<EditorDisplayLine>(presentation.lines.size)
    val atoms = mutableListOf<EditorDisplayAtom>()
    val spacers = mutableListOf<EditorDisplaySpacer>()
    val spanStyles = mutableListOf<EditorDisplaySpanStyle>()
    val paragraphStyles = mutableListOf<EditorDisplayParagraphStyle>()
    val virtualLines = mutableListOf<Pair<Int, Float>>()
    val topAreaOffsets = arrayOfNulls<Int>(presentation.lines.size)
    val topAreaHeights = FloatArray(presentation.lines.size)
    val bottomPaddingOffsets = arrayOfNulls<Int>(presentation.lines.size)
    val bottomPaddingHeights = FloatArray(presentation.lines.size)

    val atomsByBoundary = presentation.atoms.groupBy { it.boundary }
    val topInsetPx =
        with(density) {
            style.codeBlock.contentPadding
                .calculateTopPadding()
                .toPx()
        }
    val bottomInsetPx =
        with(density) {
            style.codeBlock.contentPadding
                .calculateBottomPadding()
                .toPx()
        }
    val actionSizePx = with(density) { style.codeBlock.actionSize.toPx() }
    val headerSpacingPx = with(density) { style.codeBlock.headerSpacing.toPx() }

    fun codeHeaderVisible(line: EditorLinePresentation): Boolean =
        (style.codeBlock.showLanguage && !line.codeLanguage.isNullOrBlank()) || style.codeBlock.showCopyButton

    fun codeTopAreaHeight(line: EditorLinePresentation): Float =
        topInsetPx + if (codeHeaderVisible(line)) actionSizePx + headerSpacingPx else 0f

    fun appendCodeTopArea(lineIndex: Int) {
        val line = presentation.lines.getOrNull(lineIndex) ?: return
        if (line.kind != EditorLineType.CODE_BLOCK) return
        val offset = display.length
        display.append(EDITOR_VIRTUAL_LINE_CHAR)
        val height = codeTopAreaHeight(line)
        topAreaOffsets[lineIndex] = offset
        topAreaHeights[lineIndex] = height
        virtualLines += offset to height
    }

    fun appendCodeBottomPadding(lineIndex: Int) {
        val line = presentation.lines.getOrNull(lineIndex) ?: return
        if (line.kind != EditorLineType.CODE_BLOCK) return
        val offset = display.length
        display.append(EDITOR_VIRTUAL_LINE_CHAR)
        bottomPaddingOffsets[lineIndex] = offset
        bottomPaddingHeights[lineIndex] = bottomInsetPx
        virtualLines += offset to bottomInsetPx
    }

    fun atomHeightPx(block: TiptapBlock): Float =
        when (block) {
            is TiptapImage -> imageHeightsPx[block.blockId]?.toFloat() ?: with(density) { DEFAULT_IMAGE_HEIGHT_DP.dp.toPx() }
            is TiptapHorizontalRule -> with(density) { HORIZONTAL_RULE_LINE_HEIGHT_DP.dp.toPx() }
            else -> with(density) { EMPTY_LINE_MIN_HEIGHT_DP.dp.toPx() }
        }

    fun makeAtomDisplay(
        atom: EditorAtomPresentation,
        displayOffset: Int?,
    ): EditorDisplayAtom {
        val contentHeight = atomHeightPx(atom.block)
        val gap = with(density) { ATOM_VERTICAL_GAP_DP.dp.toPx() }
        val lineHeight =
            if (atom.block is TiptapHorizontalRule) contentHeight else contentHeight + gap * 2f
        return EditorDisplayAtom(
            presentation = atom,
            blockId = atom.block.blockId.orEmpty(),
            displayOffset = displayOffset,
            contentHeightPx = contentHeight,
            lineHeightPx = lineHeight,
        )
    }

    val leading = atomsByBoundary[0].orEmpty()
    val trailing =
        if (presentation.lines.isEmpty()) {
            // Atom-only documents place every atom on a synthetic line below; boundary 0 is
            // both leading and trailing there, so do not render the same atoms twice.
            emptyList()
        } else {
            atomsByBoundary[presentation.lines.size].orEmpty()
        }
    if (leading.isNotEmpty()) {
        leading.forEach { atom ->
            val offset = display.length
            display.append(EDITOR_VIRTUAL_LINE_CHAR)
            atoms += makeAtomDisplay(atom, displayOffset = offset)
        }
    }
    if (presentation.lines.isNotEmpty() && presentation.lines.first().kind == EditorLineType.CODE_BLOCK) {
        appendCodeTopArea(0)
    }
    if (display.isNotEmpty()) {
        val prefixLength = display.length
        replacements +=
            EditorRawReplacement(
                rawStart = 0,
                rawEnd = 0,
                replacement = display.toString(),
            )
        if (presentation.lines.isEmpty()) {
            segments +=
                EditorMappingSegment(
                    rawStart = 0,
                    rawEnd = 0,
                    displayStart = 0,
                    displayEnd = prefixLength,
                )
        }
    }

    for (index in presentation.lines.indices) {
        val line = presentation.lines[index]
        val displayStart = display.length
        if (line.text.isEmpty()) {
            display.append(EDITOR_VIRTUAL_LINE_CHAR)
            replacements +=
                EditorRawReplacement(
                    rawStart = line.start,
                    rawEnd = line.start,
                    replacement = EDITOR_VIRTUAL_LINE_CHAR.toString(),
                )
        } else {
            display.append(line.text)
        }
        val displayEnd = display.length
        segments +=
            EditorMappingSegment(
                rawStart = line.start,
                rawEnd = line.end,
                displayStart = displayStart,
                displayEnd = displayEnd,
            )
        lines +=
            EditorDisplayLine(
                presentation = line,
                rawStart = line.start,
                rawEnd = line.end,
                displayStart = displayStart,
                displayEnd = displayEnd,
                indentPx = editorLineIndentPx(line, density, style, markerWidthsPx),
            )

        if (index < presentation.lines.lastIndex) {
            val boundary = index + 1
            val boundaryAtoms = atomsByBoundary[boundary].orEmpty()
            val replacementStart = display.length
            // Anchor char stays inside the current line's paragraph so a caret at the raw line
            // end renders at the end of the current visual line instead of the next spacer line.
            display.append(EDITOR_VIRTUAL_LINE_CHAR)
            val placeholderStart = display.length
            appendCodeBottomPadding(index)
            if (boundaryAtoms.isEmpty()) {
                val spacerOffset = display.length
                display.append(EDITOR_VIRTUAL_LINE_CHAR)
                spacers +=
                    EditorDisplaySpacer(
                        boundary = boundary,
                        displayOffset = spacerOffset,
                        heightPx =
                            with(density) {
                                editorBoundarySpacingDp(
                                    previous = line,
                                    next = presentation.lines[index + 1],
                                    style = style,
                                ).value * density.density
                            },
                    )
            } else {
                for (atom in boundaryAtoms) {
                    val atomOffset = display.length
                    display.append(EDITOR_VIRTUAL_LINE_CHAR)
                    atoms += makeAtomDisplay(atom, displayOffset = atomOffset)
                }
            }
            appendCodeTopArea(index + 1)
            val replacementEnd = display.length
            val placeholderText = display.substring(placeholderStart, replacementEnd)
            segments +=
                EditorMappingSegment(
                    rawStart = line.end,
                    rawEnd = line.end + 1,
                    displayStart = replacementStart,
                    displayEnd = replacementEnd,
                )
            // Emit the line-end anchor as an insertion before replacing the raw newline, in this
            // order. The output transformation replays replacements in reverse, so TextFieldBuffer
            // records the anchor insertion distinctly from the newline replacement. Compose then
            // maps line-end navigation (End key) back to the previous line instead of the next.
            replacements +=
                EditorRawReplacement(
                    rawStart = line.end,
                    rawEnd = line.end,
                    replacement = EDITOR_VIRTUAL_LINE_CHAR.toString(),
                )
            replacements +=
                EditorRawReplacement(
                    rawStart = line.end,
                    rawEnd = line.end + 1,
                    replacement = placeholderText,
                )
        }
    }

    val lastLine = presentation.lines.lastOrNull()
    val lastLineIsCodeBlock = lastLine?.kind == EditorLineType.CODE_BLOCK
    val hasTrailingContent = trailing.isNotEmpty() || lastLineIsCodeBlock
    if (hasTrailingContent) {
        val anchorOffset = display.length
        display.append(EDITOR_VIRTUAL_LINE_CHAR)
        if (lastLineIsCodeBlock) {
            appendCodeBottomPadding(presentation.lines.lastIndex)
        }
        trailing.forEach { atom ->
            val offset = display.length
            display.append(EDITOR_VIRTUAL_LINE_CHAR)
            atoms += makeAtomDisplay(atom, displayOffset = offset)
        }
        val endOffset = display.length
        segments +=
            EditorMappingSegment(
                rawStart = rawText.length,
                rawEnd = rawText.length,
                displayStart = anchorOffset,
                displayEnd = endOffset,
            )
        replacements +=
            EditorRawReplacement(
                rawStart = rawText.length,
                rawEnd = rawText.length,
                replacement = display.substring(anchorOffset, endOffset),
            )
    }

    val displayText = display.toString()

    fun addSpanStyle(
        start: Int,
        end: Int,
        spanStyle: SpanStyle,
    ) {
        val safeStart = start.coerceIn(0, displayText.length)
        val safeEnd = end.coerceIn(safeStart, displayText.length)
        if (safeEnd > safeStart && spanStyle != SpanStyle()) {
            spanStyles += EditorDisplaySpanStyle(safeStart, safeEnd, spanStyle)
        }
    }

    fun addParagraphStyle(
        start: Int,
        end: Int,
        paragraphStyle: ParagraphStyle,
    ) {
        val safeStart = start.coerceIn(0, displayText.length)
        val safeEnd = end.coerceIn(safeStart, displayText.length)
        if (safeEnd > safeStart && paragraphStyle != ParagraphStyle()) {
            paragraphStyles += EditorDisplayParagraphStyle(safeStart, safeEnd, paragraphStyle)
        }
    }

    for ((lineIndex, line) in lines.withIndex()) {
        val p = line.presentation
        val dStart = line.displayStart
        val dEnd =
            if (lineIndex < lines.lastIndex || hasTrailingContent) {
                line.displayEnd + 1
            } else {
                line.displayEnd
            }
        addParagraphStyle(dStart, dEnd, editorParagraphStyle(line, style, density))

        val headingLevel = p.headingLevel
        if (headingLevel != null && dEnd > dStart) {
            addSpanStyle(dStart, dEnd, style.heading(headingLevel).toSpanStyle())
        } else if (p.kind == EditorLineType.CODE_BLOCK && dEnd > dStart) {
            addSpanStyle(dStart, dEnd, style.codeBlock.textStyle.toSpanStyle())
            if (codeTokens != null) {
                val codeLength = line.rawEnd - line.rawStart
                for (token in codeTokens(p.text, p.codeLanguage)) {
                    val start = token.start.coerceIn(0, codeLength)
                    val end = token.endExclusive.coerceIn(start, codeLength)
                    if (start < end) {
                        addSpanStyle(
                            dStart + start,
                            dStart + end,
                            style.codeBlock.highlightColors.spanStyle(token.kind),
                        )
                    }
                }
            }
        }
        val checkedTask =
            (p.containerPath.lastOrNull() as? EditorContainerRef.ListItem)?.let { ref ->
                ref.kind == EditorListKind.TASK && ref.checked
            } == true
        val checkedColor = style.colors.content.copy(alpha = 0.5f)
        if (checkedTask && dEnd > dStart) {
            addSpanStyle(
                dStart,
                dEnd,
                SpanStyle(color = checkedColor, textDecoration = TextDecoration.LineThrough),
            )
        }

        for (run in p.runs) {
            if (run.end <= run.start) continue
            var runStyle = editorMarksSpanStyle(run.marks, style)
            if (checkedTask) {
                val combined =
                    when (val decoration = runStyle.textDecoration) {
                        null, TextDecoration.None -> TextDecoration.LineThrough
                        else -> TextDecoration.combine(listOf(decoration, TextDecoration.LineThrough))
                    }
                runStyle = runStyle.copy(color = checkedColor, textDecoration = combined)
            }
            addSpanStyle(dStart + run.start, dStart + run.end, runStyle)
        }
    }

    fun addVirtualLineStyles(
        displayOffset: Int,
        lineHeightPx: Float,
    ) {
        addSpanStyle(displayOffset, displayOffset + 1, SpanStyle(fontSize = 1.sp, color = Color.Transparent))
        val lineHeightSp = with(density) { lineHeightPx.toSp() }
        addParagraphStyle(
            displayOffset,
            displayOffset + 1,
            ParagraphStyle(
                lineHeight = lineHeightSp,
                lineHeightStyle = TiptapDocumentLineHeightStyle,
            ),
        )
    }

    for (spacer in spacers) {
        addVirtualLineStyles(spacer.displayOffset, spacer.heightPx)
    }
    for (atom in atoms) {
        val offset = atom.displayOffset ?: continue
        addVirtualLineStyles(offset, atom.lineHeightPx)
    }
    for ((offset, heightPx) in virtualLines) {
        addVirtualLineStyles(offset, heightPx)
    }

    val codeBlocks =
        presentation.lines.mapIndexedNotNull { lineIndex, line ->
            if (line.kind != EditorLineType.CODE_BLOCK) return@mapIndexedNotNull null
            val language = line.codeLanguage?.takeIf { it.isNotBlank() }
            EditorCodeBlockChrome(
                lineIndex = lineIndex,
                blockId = line.blockId,
                language = language,
                showLanguage = style.codeBlock.showLanguage && language != null,
                showCopyButton = style.codeBlock.showCopyButton,
                topAreaOffset = topAreaOffsets[lineIndex],
                topAreaHeightPx = topAreaHeights[lineIndex],
                topInsetPx = topInsetPx,
                headerSpacingPx = headerSpacingPx,
                actionSizePx = actionSizePx,
                bottomPaddingOffset = bottomPaddingOffsets[lineIndex],
                bottomPaddingPx = bottomPaddingHeights[lineIndex],
            )
        }

    val displayQuotes =
        presentation.quotes.mapNotNull { quote ->
            var first = Int.MAX_VALUE
            var end = -1
            for (lineIndex in quote.startLineIndex until quote.endLineIndex) {
                val line = lines.getOrNull(lineIndex) ?: continue
                if (line.displayEnd > line.displayStart) {
                    first = minOf(first, line.displayStart)
                    end = maxOf(end, line.displayEnd)
                }
            }
            for (atomIndex in quote.startAtomIndex until quote.endAtomIndex) {
                val offset = atoms.getOrNull(atomIndex)?.displayOffset ?: continue
                first = minOf(first, offset)
                end = maxOf(end, offset + 1)
            }
            if (first < end) {
                EditorDisplayQuote(
                    blockId = quote.blockId,
                    depth = quote.depth,
                    startOffset = first,
                    endOffset = end,
                    indentPx =
                        editorQuoteBarOffsetPx(
                            quoteDepth = quote.depth,
                            listDepth = quote.listDepth,
                            style = style,
                            density = density,
                            listPath = quote.listPath,
                            markerWidthsPx = markerWidthsPx,
                        ),
                )
            } else {
                null
            }
        }

    return EditorDisplayPlan(
        rawText = rawText,
        displayText = displayText,
        replacements = replacements,
        segments = segments,
        lines = lines,
        atoms = atoms,
        spacers = spacers,
        spanStyles = spanStyles,
        paragraphStyles = paragraphStyles,
        quotes = displayQuotes,
        codeBlocks = codeBlocks,
    )
}

private fun editorBoundarySpacingDp(
    previous: EditorLinePresentation,
    next: EditorLinePresentation,
    style: TiptapDocumentStyle,
): Dp {
    val previousPath = previous.containerPath
    val nextPath = next.containerPath
    if (previousPath.isEmpty() && nextPath.isEmpty()) return style.spacing.blockSpacing
    var common = 0
    while (
        common < previousPath.size &&
        common < nextPath.size &&
        previousPath[common] == nextPath[common]
    ) {
        common++
    }
    if (common == previousPath.size && common == nextPath.size) {
        return if (previousPath.isEmpty()) style.spacing.blockSpacing else style.spacing.nestedBlockSpacing
    }
    if (common < previousPath.size && common < nextPath.size) {
        val before = previousPath[common]
        val after = nextPath[common]
        if (
            before is EditorContainerRef.ListItem &&
            after is EditorContainerRef.ListItem &&
            before.listBlockId == after.listBlockId &&
            before.itemIndex != after.itemIndex
        ) {
            return style.list.itemSpacing
        }
    }
    if (common == 0) return style.spacing.blockSpacing
    return style.spacing.nestedBlockSpacing
}

private fun editorParagraphStyle(
    line: EditorDisplayLine,
    style: TiptapDocumentStyle,
    density: Density,
): ParagraphStyle {
    val p = line.presentation
    val align = mapTextAlign(p.textAlign) ?: TextAlign.Unspecified
    val headingLevel = p.headingLevel
    val sourceStyle =
        when {
            headingLevel != null -> style.heading(headingLevel)
            p.kind == EditorLineType.CODE_BLOCK -> style.codeBlock.textStyle
            else -> style.body
        }
    val baseLineHeight: TextUnit = resolveParagraphLineHeight(sourceStyle)
    val indentSp =
        if (line.indentPx > 0f) {
            with(density) { line.indentPx.toSp() }
        } else {
            TextUnit.Unspecified
        }
    val textIndent =
        if (indentSp.isSpecified) {
            // Subtract a sub-pixel epsilon: Compose/Skia drops TextIndent and starts the line at
            // x = 0 when the indented text fills the paragraph width exactly.
            val safeIndent = (indentSp.value - EDITOR_INDENT_EPSILON_SP).coerceAtLeast(0f).sp
            TextIndent(firstLine = safeIndent, restLine = safeIndent)
        } else {
            null
        }
    return ParagraphStyle(
        textAlign = align,
        lineHeight = baseLineHeight.takeIf { it.isSpecified } ?: TextUnit.Unspecified,
        // Keep the full line height on the first and last visual lines too. Compose trims the
        // first-line top and last-line bottom by default, which makes the caret shorter there.
        // Proportional keeps wrapped heading lines contiguous when span fonts override the field's
        // base text style; Center adds extra gaps in that mixed-style layout.
        lineHeightStyle =
            LineHeightStyle(
                alignment = LineHeightStyle.Alignment.Proportional,
                trim = LineHeightStyle.Trim.None,
            ),
        textIndent = textIndent,
    )
}

/**
 * Resolves `em` line heights against the paragraph's own text style font size.
 *
 * `ParagraphStyle.lineHeight` resolves `em` units against the field's default text style instead
 * of oversized heading or smaller code spans, which collapses multi-line headings and overlaps
 * glyphs. Converting to `sp` here keeps headings, body text, and code blocks on their own metrics.
 */
private fun resolveParagraphLineHeight(textStyle: TextStyle): TextUnit {
    val lineHeight = textStyle.lineHeight
    if (!lineHeight.isSpecified) return TextUnit.Unspecified
    val fontSize = textStyle.fontSize
    return if (lineHeight.isEm && fontSize.isSp) {
        (lineHeight.value * fontSize.value).sp
    } else {
        lineHeight
    }
}

private fun buildFallbackPlan(
    presentation: EditorPresentation,
    rawText: String,
    style: TiptapDocumentStyle,
    density: Density,
    markerWidthsPx: Map<String, Float>,
): EditorDisplayPlan {
    val atoms =
        presentation.atoms.map { atom ->
            val isRule = atom.block is TiptapHorizontalRule
            val contentHeight = with(density) { DEFAULT_IMAGE_HEIGHT_DP.dp.toPx() }
            val gap = with(density) { ATOM_VERTICAL_GAP_DP.dp.toPx() }
            EditorDisplayAtom(
                presentation = atom,
                blockId = atom.block.blockId.orEmpty(),
                displayOffset = null,
                contentHeightPx =
                    if (isRule) with(density) { HORIZONTAL_RULE_LINE_HEIGHT_DP.dp.toPx() } else contentHeight,
                lineHeightPx =
                    if (isRule) {
                        with(density) { HORIZONTAL_RULE_LINE_HEIGHT_DP.dp.toPx() }
                    } else {
                        contentHeight + gap * 2f
                    },
            )
        }
    val displayText = rawText.ifEmpty { EDITOR_VIRTUAL_LINE_CHAR.toString() }
    return EditorDisplayPlan(
        rawText = rawText,
        displayText = displayText,
        replacements = emptyList(),
        segments =
            if (rawText.isEmpty()) {
                listOf(EditorMappingSegment(0, 0, 0, displayText.length))
            } else {
                listOf(EditorMappingSegment(0, rawText.length, 0, displayText.length))
            },
        lines =
            presentation.lines.map { line ->
                EditorDisplayLine(
                    presentation = line,
                    rawStart = line.start,
                    rawEnd = line.end,
                    displayStart = line.start.coerceIn(0, displayText.length),
                    displayEnd = line.end.coerceIn(0, displayText.length),
                    indentPx = editorLineIndentPx(line, density, style, markerWidthsPx),
                )
            },
        atoms = atoms,
        spacers = emptyList(),
        spanStyles = emptyList(),
        paragraphStyles = emptyList(),
    )
}

private fun mapTextAlign(align: TiptapTextAlign?): TextAlign? =
    when (align) {
        TiptapTextAlign.LEFT -> TextAlign.Left
        TiptapTextAlign.CENTER -> TextAlign.Center
        TiptapTextAlign.RIGHT -> TextAlign.Right
        TiptapTextAlign.JUSTIFY -> TextAlign.Justify
        null -> null
    }

internal fun editorMarksSpanStyle(
    marks: List<TiptapMark>,
    style: TiptapDocumentStyle,
): SpanStyle {
    var spanStyle = SpanStyle()
    var link: TiptapMark.Link? = null
    for (mark in marks) {
        val addition =
            when (mark) {
                TiptapMark.Bold -> {
                    SpanStyle(fontWeight = FontWeight.Bold)
                }

                TiptapMark.Italic -> {
                    SpanStyle(fontStyle = FontStyle.Italic)
                }

                TiptapMark.Strike -> {
                    SpanStyle(textDecoration = TextDecoration.LineThrough)
                }

                TiptapMark.Underline -> {
                    SpanStyle(textDecoration = TextDecoration.Underline)
                }

                TiptapMark.Superscript -> {
                    SpanStyle(baselineShift = BaselineShift.Superscript)
                }

                TiptapMark.Subscript -> {
                    SpanStyle(baselineShift = BaselineShift.Subscript)
                }

                TiptapMark.Code -> {
                    style.inlineCode.textStyle
                        .toSpanStyle()
                        .copy(background = style.inlineCode.background)
                }

                is TiptapMark.Highlight -> {
                    SpanStyle(background = style.colors.highlightColor(mark.color))
                }

                is TiptapMark.Link -> {
                    link = mark
                    style.link.style
                        ?: SpanStyle(color = style.colors.accent, textDecoration = TextDecoration.Underline)
                }
            }
        spanStyle = mergeEditorMarks(spanStyle, addition)
    }
    if (link != null && spanStyle.color == Color.Unspecified) {
        spanStyle = spanStyle.copy(color = style.colors.accent, textDecoration = TextDecoration.Underline)
    }
    return spanStyle
}

private fun mergeEditorMarks(
    base: SpanStyle,
    addition: SpanStyle,
): SpanStyle {
    val baseDecoration = base.textDecoration
    val addDecoration = addition.textDecoration
    return if (baseDecoration != null && addDecoration != null && baseDecoration != addDecoration) {
        base.merge(addition.copy(textDecoration = TextDecoration.combine(listOf(baseDecoration, addDecoration))))
    } else {
        base.merge(addition)
    }
}
