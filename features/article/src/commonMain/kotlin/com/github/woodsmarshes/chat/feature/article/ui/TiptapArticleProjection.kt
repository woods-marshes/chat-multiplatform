package com.github.woodsmarshes.chat.feature.article.ui

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.style.TextDecoration
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleAnnotation
import com.github.woodsmarshes.chat.core.contract.dto.article.TextSelection
import com.github.woodsmarshes.chat.core.document.TiptapBlock
import com.github.woodsmarshes.chat.core.document.TiptapBlockquote
import com.github.woodsmarshes.chat.core.document.TiptapBulletList
import com.github.woodsmarshes.chat.core.document.TiptapCodeBlock
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapHeading
import com.github.woodsmarshes.chat.core.document.TiptapHorizontalRule
import com.github.woodsmarshes.chat.core.document.TiptapImage
import com.github.woodsmarshes.chat.core.document.TiptapOrderedList
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapTaskList
import com.github.woodsmarshes.chat.core.document.TiptapTextBlock
import com.github.woodsmarshes.chat.core.document.flattenedText
import com.github.woodsmarshes.chat.core.document.textProjection
import com.github.woodsmarshes.chat.core.document.ui.TiptapInlineMarker
import com.github.woodsmarshes.chat.core.document.ui.TiptapTextDecoration
import kotlin.uuid.Uuid

/** One selectable BasicText leaf in document order. */
internal data class ArticleTextLeaf(
    val topBlockIndex: Int,
    val offsetInBlock: Int,
    val text: String,
)

/** A concrete offset range inside one top-level Tiptap block. */
internal data class ArticleBlockRange(
    val blockIndex: Int,
    val start: Int,
    val endExclusive: Int,
)

/**
 * Bridges Tiptap's top-level block projection with Compose's flattened selectable text list.
 *
 * Annotation selections are stored against top-level blocks and offsets into each block's
 * flattened text. Selectable BasicText nodes exist per paragraph, heading and code block, so a
 * selection dragged across nested list/quote paragraphs has to be translated back to those block
 * coordinates.
 */
internal class TiptapArticleProjection(
    document: TiptapDocument,
) {
    val blocks: List<TiptapTextBlock> = document.textProjection().blocks

    val leaves: List<ArticleTextLeaf> = buildLeaves(document)

    fun blockText(blockIndex: Int): String = blocks.getOrNull(blockIndex)?.text.orEmpty()

    /**
     * Rebuilds every [TextSelection] candidate matching Compose's `selectedTexts` and
     * `getSelectableTexts()`. Returns an empty list when the selectable layout does not match
     * this document or no contiguous selection can be located.
     *
     * Repeated paragraphs can produce more than one candidate; callers can disambiguate with
     * pointer/layout geometry before falling back to the first entry.
     */
    fun readSelectionCandidates(
        selectableTexts: List<String>,
        selectedTexts: List<String>,
    ): List<TextSelection> {
        if (selectableTexts.size != leaves.size) return emptyList()
        for (index in leaves.indices) {
            if (selectableTexts[index] != leaves[index].text) return emptyList()
        }
        if (selectedTexts.isEmpty() || selectedTexts.all { it.isEmpty() }) return emptyList()
        val count = selectedTexts.size
        if (count > leaves.size) return emptyList()
        val candidates = mutableListOf<TextSelection>()
        for (startLeaf in 0..leaves.size - count) {
            if (count == 1) {
                val fragment = selectedTexts[0]
                if (fragment.isEmpty()) continue
                val text = selectableTexts[startLeaf]
                var offset = text.indexOf(fragment)
                while (offset >= 0) {
                    buildSelection(startLeaf, offset, startLeaf, offset + fragment.length)?.let(candidates::add)
                    if (candidates.size >= MAX_SELECTION_CANDIDATES) return candidates
                    offset = text.indexOf(fragment, offset + 1)
                }
            } else {
                val firstFragment = selectedTexts.first()
                val firstText = selectableTexts[startLeaf]
                if (!firstText.endsWith(firstFragment)) continue
                var middleMatches = true
                for (index in 1 until count - 1) {
                    if (selectedTexts[index] != selectableTexts[startLeaf + index]) {
                        middleMatches = false
                        break
                    }
                }
                if (!middleMatches) continue
                val lastFragment = selectedTexts.last()
                val lastText = selectableTexts[startLeaf + count - 1]
                if (!lastText.startsWith(lastFragment)) continue
                buildSelection(
                    startLeaf = startLeaf,
                    startLocal = firstText.length - firstFragment.length,
                    endLeaf = startLeaf + count - 1,
                    endLocal = lastFragment.length,
                )?.let(candidates::add)
                if (candidates.size >= MAX_SELECTION_CANDIDATES) return candidates
            }
        }
        return candidates
    }

    /** Convenience wrapper returning the first candidate. */
    fun readSelection(
        selectableTexts: List<String>,
        selectedTexts: List<String>,
    ): TextSelection? = readSelectionCandidates(selectableTexts, selectedTexts).firstOrNull()

    /** Expected server-compatible quote for [position], or null when the offsets are invalid. */
    fun quoteFor(position: TextSelection): String? {
        val endBlock = position.endBlock ?: position.block
        if (position.block !in blocks.indices || endBlock !in blocks.indices || endBlock < position.block) {
            return null
        }
        if (endBlock == position.block) {
            val text = blocks[position.block].text
            if (position.start !in 0..text.length || position.end !in position.start..text.length) return null
            return text.substring(position.start, position.end)
        }
        val first = blocks[position.block].text
        val last = blocks[endBlock].text
        if (position.start !in 0..first.length || position.end !in 0..last.length) return null
        return buildString {
            append(first, position.start, first.length)
            for (index in position.block + 1 until endBlock) {
                append('\n')
                append(blocks[index].text)
            }
            append('\n')
            append(last, 0, position.end)
        }
    }

    fun resolves(position: TextSelection): Boolean = quoteFor(position) == position.quote

    /** Mirrors the server `AnnotationDocument.withinParagraph` check. */
    fun isWithinParagraph(selection: TextSelection): Boolean {
        if ((selection.endBlock ?: selection.block) != selection.block) return false
        if (selection.end <= selection.start) return false
        val block = blocks.getOrNull(selection.block) ?: return false
        return block.paragraphs.any { range ->
            selection.start in range && selection.end - 1 in range
        }
    }

    fun isValidPassage(selection: TextSelection): Boolean =
        selection.quote.isNotBlank() &&
            selection.quote.length <= 1000 &&
            isWithinParagraph(selection) &&
            resolves(selection)

    fun decorationRanges(position: TextSelection): List<ArticleBlockRange> {
        val endBlock = position.endBlock ?: position.block
        if (position.block !in blocks.indices || endBlock !in blocks.indices || endBlock < position.block) {
            return emptyList()
        }
        if (endBlock == position.block) {
            val length = blocks[position.block].text.length
            val start = position.start.coerceIn(0, length)
            val end = position.end.coerceIn(start, length)
            return if (end > start) {
                listOf(ArticleBlockRange(position.block, start, end))
            } else {
                emptyList()
            }
        }
        val ranges = mutableListOf<ArticleBlockRange>()
        val firstLength = blocks[position.block].text.length
        val firstStart = position.start.coerceIn(0, firstLength)
        if (firstStart < firstLength) {
            ranges += ArticleBlockRange(position.block, firstStart, firstLength)
        }
        for (index in position.block + 1 until endBlock) {
            val length = blocks[index].text.length
            if (length > 0) ranges += ArticleBlockRange(index, 0, length)
        }
        val lastLength = blocks[endBlock].text.length
        val lastEnd = position.end.coerceIn(0, lastLength)
        if (lastEnd > 0) {
            ranges += ArticleBlockRange(endBlock, 0, lastEnd)
        }
        return ranges
    }

    private companion object {
        private const val MAX_SELECTION_CANDIDATES: Int = 128
    }

    private fun buildSelection(
        startLeaf: Int,
        startLocal: Int,
        endLeaf: Int,
        endLocal: Int,
    ): TextSelection? {
        if (startLeaf !in leaves.indices || endLeaf !in leaves.indices || endLeaf < startLeaf) return null
        val first = leaves[startLeaf]
        val last = leaves[endLeaf]
        if (startLocal !in 0..first.text.length || endLocal !in 0..last.text.length) return null
        val startBlock = first.topBlockIndex
        val endBlock = last.topBlockIndex
        val startOffset = first.offsetInBlock + startLocal
        val endOffset = last.offsetInBlock + endLocal
        if (startBlock == endBlock) {
            val text = blocks[startBlock].text
            if (startOffset !in 0..text.length || endOffset !in startOffset..text.length) return null
            if (endOffset <= startOffset) return null
            return TextSelection(
                block = startBlock,
                start = startOffset,
                end = endOffset,
                quote = text.substring(startOffset, endOffset),
            )
        }
        if (endBlock < startBlock) return null
        val firstText = blocks[startBlock].text
        val lastText = blocks[endBlock].text
        if (startOffset !in 0..firstText.length || endOffset !in 0..lastText.length) return null
        val quote =
            buildString {
                append(firstText, startOffset, firstText.length)
                for (index in startBlock + 1 until endBlock) {
                    append('\n')
                    append(blocks[index].text)
                }
                append('\n')
                append(lastText, 0, endOffset)
            }
        if (quote.isEmpty()) return null
        return TextSelection(
            block = startBlock,
            start = startOffset,
            end = endOffset,
            quote = quote,
            endBlock = endBlock,
        )
    }

    private fun buildLeaves(document: TiptapDocument): List<ArticleTextLeaf> {
        val result = mutableListOf<ArticleTextLeaf>()
        document.blocks.forEachIndexed { blockIndex, block ->
            var offset = 0

            fun visit(current: TiptapBlock) {
                when (current) {
                    is TiptapParagraph,
                    is TiptapHeading,
                    is TiptapCodeBlock,
                    -> {
                        val text = current.flattenedText()
                        result += ArticleTextLeaf(blockIndex, offset, text)
                        offset += text.length
                    }

                    is TiptapBlockquote -> {
                        current.content.forEach(::visit)
                    }

                    is TiptapBulletList -> {
                        current.items.forEach { item -> item.content.forEach(::visit) }
                    }

                    is TiptapOrderedList -> {
                        current.items.forEach { item -> item.content.forEach(::visit) }
                    }

                    is TiptapTaskList -> {
                        current.items.forEach { item -> item.content.forEach(::visit) }
                    }

                    is TiptapImage,
                    is TiptapHorizontalRule,
                    -> {
                        Unit
                    }
                }
            }
            visit(block)
        }
        return result
    }
}

/** One visual highlight group and the annotations attached to the same range. */
@Immutable
internal data class ArticleAnnotationGroup(
    val selection: TextSelection,
    val annotations: List<ArticleAnnotation>,
) {
    val highlights: Int
        get() =
            annotations
                .filter { !it.discussion }
                .map { it.author }
                .distinct()
                .size

    val comments: Int
        get() = annotations.flatMap { it.commenters }.distinct().size

    val mineId: Uuid?
        get() =
            annotations
                .firstOrNull {
                    val position = it.position
                    it.canDelete &&
                        position != null &&
                        position.start == selection.start &&
                        position.end == selection.end
                }?.id
}

/** Mirrors the viewer's `groupsFor` grouping used for highlight counts and tools. */
internal fun groupArticleAnnotations(
    projection: TiptapArticleProjection,
    annotations: List<ArticleAnnotation>,
): List<ArticleAnnotationGroup> {
    data class MutableGroup(
        val selection: TextSelection,
        val annotations: MutableList<ArticleAnnotation>,
    )

    val items =
        annotations.filter { annotation ->
            !annotation.hidden &&
                !annotation.fullArticle &&
                annotation.position?.let(projection::resolves) == true
        }
    val groups = mutableListOf<MutableGroup>()
    val comparator =
        Comparator<ArticleAnnotation> { left, right ->
            val a = left.position!!
            val b = right.position!!
            val blockCompare = a.block.compareTo(b.block)
            if (blockCompare != 0) {
                blockCompare
            } else {
                val startCompare = a.start.compareTo(b.start)
                if (startCompare != 0) startCompare else b.end.compareTo(a.end)
            }
        }
    items.sortedWith(comparator).forEach { item ->
        val position = item.position!!
        val singleBlock = (position.endBlock ?: position.block) == position.block
        val parents =
            groups.filter { group ->
                val existing = group.selection
                existing.block == position.block &&
                    (existing.endBlock ?: existing.block) == (position.endBlock ?: position.block) &&
                    existing.start <= position.start &&
                    existing.end >= position.end &&
                    (singleBlock || (existing.start == position.start && existing.end == position.end))
            }
        if (parents.isEmpty()) {
            groups += MutableGroup(position, mutableListOf(item))
        } else {
            parents.forEach { it.annotations += item }
        }
    }
    return groups.map { ArticleAnnotationGroup(it.selection, it.annotations) }
}

/** Inline comment markers and their owning annotation groups. */
internal data class ArticleAnnotationMarkers(
    val markers: List<TiptapInlineMarker>,
    val groupsByTag: Map<String, ArticleAnnotationGroup>,
)

/**
 * Builds one inline marker at the end of every highlight group that has comments.
 *
 * Mirrors the viewer's inline marker placement: the marker is anchored after the group's last
 * selected character in block coordinates so clicking it opens that group's comments directly.
 */
internal fun buildArticleAnnotationMarkers(
    projection: TiptapArticleProjection,
    groups: List<ArticleAnnotationGroup>,
): ArticleAnnotationMarkers {
    val markers = mutableListOf<TiptapInlineMarker>()
    val groupsByTag = LinkedHashMap<String, ArticleAnnotationGroup>()
    groups.forEachIndexed { index, group ->
        if (group.comments <= 0 || projection.decorationRanges(group.selection).isEmpty()) {
            return@forEachIndexed
        }
        val tag = "comments:$index"
        markers +=
            TiptapInlineMarker(
                blockIndex = group.selection.endBlock ?: group.selection.block,
                offset = group.selection.end,
                tag = tag,
            )
        groupsByTag[tag] = group
    }
    return ArticleAnnotationMarkers(markers = markers, groupsByTag = groupsByTag)
}

/** Generated decorations and the selection lookup for each clickable tag. */
internal data class ArticleAnnotationDecorations(
    val byBlock: Map<Int, List<TiptapTextDecoration>>,
    val selectionsByTag: Map<String, TextSelection>,
)

internal fun buildArticleAnnotationDecorations(
    projection: TiptapArticleProjection,
    groups: List<ArticleAnnotationGroup>,
    background: Color,
): ArticleAnnotationDecorations {
    val style =
        SpanStyle(
            background = background,
            textDecoration = TextDecoration.Underline,
        )
    val byBlock = LinkedHashMap<Int, MutableList<TiptapTextDecoration>>()
    val selectionsByTag = LinkedHashMap<String, TextSelection>()
    groups.forEachIndexed { index, group ->
        val ranges = projection.decorationRanges(group.selection)
        if (ranges.isEmpty()) return@forEachIndexed
        val tag = "annotation:$index"
        selectionsByTag[tag] = group.selection
        for (range in ranges) {
            byBlock.getOrPut(range.blockIndex) { mutableListOf() } +=
                TiptapTextDecoration(
                    blockIndex = range.blockIndex,
                    start = range.start,
                    endExclusive = range.endExclusive,
                    style = style,
                    tag = tag,
                )
        }
    }
    return ArticleAnnotationDecorations(
        byBlock = byBlock.mapValues { it.value.toList() },
        selectionsByTag = selectionsByTag,
    )
}
