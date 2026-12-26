package com.github.woodsmarshes.chat.core.document.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import com.github.woodsmarshes.chat.core.document.TiptapHardBreak
import com.github.woodsmarshes.chat.core.document.TiptapInline
import com.github.woodsmarshes.chat.core.document.TiptapMark
import com.github.woodsmarshes.chat.core.document.TiptapText

/**
 * Presentation-only decoration over a character range of one top-level document block.
 *
 * Offsets are UTF-16 offsets in the block's flattened text (`TiptapBlock.flattenedText()`), with
 * an inclusive [start] and exclusive [endExclusive], matching annotation selections. The renderer
 * maps the range onto the nested paragraph, list item or code block text for [blockIndex].
 *
 * A non-null [tag] makes the range clickable when [onDecorationClick] is provided.
 */
@Immutable
data class TiptapTextDecoration(
    val blockIndex: Int,
    val start: Int,
    val endExclusive: Int,
    val style: SpanStyle = SpanStyle(),
    val tag: String? = null,
)

/**
 * Presentation-only inline marker anchored at a UTF-16 offset in a top-level block's flattened
 * text.
 *
 * The marker is composed as an overlay sibling of the selectable text, so it never changes text
 * offsets, quotes or selection projection. Offsets on a leaf boundary attach to the end of the
 * preceding leaf. [tag] identifies the marker passed to `inlineMarkerContent` and must be unique
 * within one leaf.
 */
@Immutable
data class TiptapInlineMarker(
    val blockIndex: Int,
    val offset: Int,
    val tag: String,
)

/**
 * Returns a stable callback identity that always invokes the latest [callback].
 *
 * Annotation builders can key `remember` on the returned wrapper instead of the caller's lambda,
 * so recomposing a screen with a fresh lambda does not rebuild every annotated string. Nullability
 * changes still produce a new wrapper because the link or clickable annotation itself changes.
 */
@Composable
internal fun <T> rememberStableCallback(callback: ((T) -> Unit)?): ((T) -> Unit)? {
    val enabled = callback != null
    val latest = rememberUpdatedState(callback)
    return remember(enabled) {
        if (enabled) {
            { value: T -> latest.value?.invoke(value) }
        } else {
            null
        }
    }
}

/**
 * Builds the annotated text for a paragraph or heading's inline content.
 *
 * [blockOffset] is the inline content's starting offset in the top-level block's flattened text.
 * [decorations] must already be filtered to that top-level block.
 */
fun buildTiptapAnnotatedString(
    content: List<TiptapInline>,
    style: TiptapDocumentStyle,
    blockOffset: Int = 0,
    decorations: List<TiptapTextDecoration> = emptyList(),
    onLinkClick: ((String) -> Unit)? = null,
    onDecorationClick: ((String) -> Unit)? = null,
): AnnotatedString =
    buildAnnotatedString {
        var blockCursor = blockOffset
        for (item in content) {
            when (item) {
                is TiptapText -> {
                    val localStart = length
                    append(item.text)
                    val localEnd = length
                    applyMarks(item.marks, localStart, localEnd, style, onLinkClick)
                    applyDecorations(
                        blockStart = blockCursor,
                        blockEnd = blockCursor + item.text.length,
                        localStart = localStart,
                        localEnd = localEnd,
                        decorations = decorations,
                        onDecorationClick = onDecorationClick,
                    )
                    blockCursor += item.text.length
                }

                is TiptapHardBreak -> {
                    val localStart = length
                    append("\n")
                    val localEnd = length
                    applyDecorations(
                        blockStart = blockCursor,
                        blockEnd = blockCursor + 1,
                        localStart = localStart,
                        localEnd = localEnd,
                        decorations = decorations,
                        onDecorationClick = onDecorationClick,
                    )
                    blockCursor += 1
                }
            }
        }
    }

/**
 * Applies block-relative decorations to plain text such as a code block.
 *
 * [spanStyles] use block-local offsets and are applied before decorations, so decoration styles
 * layer on top of syntax highlighting.
 */
fun buildTiptapDecoratedString(
    text: String,
    blockOffset: Int = 0,
    decorations: List<TiptapTextDecoration> = emptyList(),
    onDecorationClick: ((String) -> Unit)? = null,
    spanStyles: List<AnnotatedString.Range<SpanStyle>> = emptyList(),
): AnnotatedString =
    buildAnnotatedString {
        append(text)
        for (span in spanStyles) {
            if (span.start < 0 || span.end > text.length || span.start >= span.end) continue
            if (span.item != SpanStyle()) addStyle(span.item, span.start, span.end)
        }
        applyDecorations(
            blockStart = blockOffset,
            blockEnd = blockOffset + text.length,
            localStart = 0,
            localEnd = text.length,
            decorations = decorations,
            onDecorationClick = onDecorationClick,
        )
    }

private fun AnnotatedString.Builder.applyMarks(
    marks: List<TiptapMark>,
    start: Int,
    end: Int,
    style: TiptapDocumentStyle,
    onLinkClick: ((String) -> Unit)?,
) {
    var spanStyle = SpanStyle()
    var link: TiptapMark.Link? = null
    for (mark in marks) {
        when (mark) {
            TiptapMark.Bold -> {
                spanStyle = spanStyle.mergeMarks(SpanStyle(fontWeight = FontWeight.Bold))
            }

            TiptapMark.Italic -> {
                spanStyle = spanStyle.mergeMarks(SpanStyle(fontStyle = FontStyle.Italic))
            }

            TiptapMark.Strike -> {
                spanStyle = spanStyle.mergeMarks(SpanStyle(textDecoration = TextDecoration.LineThrough))
            }

            TiptapMark.Underline -> {
                spanStyle = spanStyle.mergeMarks(SpanStyle(textDecoration = TextDecoration.Underline))
            }

            TiptapMark.Superscript -> {
                spanStyle = spanStyle.mergeMarks(SpanStyle(baselineShift = BaselineShift.Superscript))
            }

            TiptapMark.Subscript -> {
                spanStyle = spanStyle.mergeMarks(SpanStyle(baselineShift = BaselineShift.Subscript))
            }

            TiptapMark.Code -> {
                spanStyle = spanStyle.mergeMarks(style.inlineCode.spanStyle())
            }

            is TiptapMark.Highlight -> {
                spanStyle =
                    spanStyle.mergeMarks(
                        SpanStyle(background = style.colors.highlightColor(mark.color)),
                    )
            }

            is TiptapMark.Link -> {
                link = mark
                spanStyle = spanStyle.mergeMarks(style.link.style ?: SpanStyle())
            }
        }
    }
    if (spanStyle != SpanStyle()) addStyle(spanStyle, start, end)
    if (link != null) {
        val listener =
            onLinkClick?.let { callback ->
                LinkInteractionListener { callback(link.href) }
            }
        addLink(
            LinkAnnotation.Url(
                url = link.href,
                // Base link styling is part of the merged SpanStyle above, so it cannot override
                // decorations from other marks. Link state styles still layer on interaction.
                styles = style.link.linkStateStyles(),
                linkInteractionListener = listener,
            ),
            start,
            end,
        )
    }
}

/**
 * `SpanStyle.merge` replaces [TextDecoration] instead of combining it; marks such as underline and
 * strike must both survive on the same run.
 */
private fun SpanStyle.mergeMarks(other: SpanStyle): SpanStyle {
    val ownDecoration = textDecoration
    val otherDecoration = other.textDecoration
    if (ownDecoration != null && otherDecoration != null && ownDecoration != otherDecoration) {
        return merge(other.copy(textDecoration = TextDecoration.combine(listOf(ownDecoration, otherDecoration))))
    }
    return merge(other)
}

private fun TextLinkStyles.linkStateStyles(): TextLinkStyles =
    TextLinkStyles(
        style = null,
        focusedStyle = focusedStyle,
        hoveredStyle = hoveredStyle,
        pressedStyle = pressedStyle,
    )

private fun AnnotatedString.Builder.applyDecorations(
    blockStart: Int,
    blockEnd: Int,
    localStart: Int,
    localEnd: Int,
    decorations: List<TiptapTextDecoration>,
    onDecorationClick: ((String) -> Unit)?,
) {
    if (decorations.isEmpty()) return
    for (decoration in decorations) {
        val start = maxOf(decoration.start, blockStart)
        val end = minOf(decoration.endExclusive, blockEnd)
        if (start >= end) continue
        val localDecorationStart = localStart + (start - blockStart)
        val localDecorationEnd = localStart + (end - blockStart)
        if (localDecorationStart >= localDecorationEnd) continue
        if (decoration.style != SpanStyle()) {
            addStyle(decoration.style, localDecorationStart, localDecorationEnd)
        }
        val tag = decoration.tag
        if (tag != null && onDecorationClick != null) {
            addLink(
                LinkAnnotation.Clickable(
                    tag = tag,
                    styles = null,
                    linkInteractionListener = LinkInteractionListener { onDecorationClick(tag) },
                ),
                localDecorationStart,
                localDecorationEnd,
            )
        }
    }
}

private fun TiptapInlineCodeStyle.spanStyle(): SpanStyle =
    SpanStyle(
        color = textStyle.color,
        fontSize = textStyle.fontSize,
        fontWeight = textStyle.fontWeight,
        fontStyle = textStyle.fontStyle,
        fontFamily = textStyle.fontFamily,
        letterSpacing = textStyle.letterSpacing,
        background = background,
    )
