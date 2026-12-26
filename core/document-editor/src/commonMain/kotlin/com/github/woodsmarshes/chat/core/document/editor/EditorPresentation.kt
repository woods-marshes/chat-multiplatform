package com.github.woodsmarshes.chat.core.document.editor

import com.github.woodsmarshes.chat.core.document.TiptapBlock
import com.github.woodsmarshes.chat.core.document.TiptapBlockquote
import com.github.woodsmarshes.chat.core.document.TiptapBulletList
import com.github.woodsmarshes.chat.core.document.TiptapCodeBlock
import com.github.woodsmarshes.chat.core.document.TiptapHardBreak
import com.github.woodsmarshes.chat.core.document.TiptapHeading
import com.github.woodsmarshes.chat.core.document.TiptapHorizontalRule
import com.github.woodsmarshes.chat.core.document.TiptapImage
import com.github.woodsmarshes.chat.core.document.TiptapMark
import com.github.woodsmarshes.chat.core.document.TiptapOrderedList
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapTaskList
import com.github.woodsmarshes.chat.core.document.TiptapText
import com.github.woodsmarshes.chat.core.document.TiptapTextAlign

/** One styled inline run within an editor line, using line-local UTF-16 offsets. */
data class EditorInlineRun(
    val start: Int,
    val end: Int,
    val marks: List<TiptapMark>,
)

/** One container in the ancestor chain of an editable line. */
sealed interface EditorContainerRef {
    data class Blockquote(
        val blockId: String,
    ) : EditorContainerRef

    data class ListItem(
        val listBlockId: String,
        val kind: EditorListKind,
        val itemIndex: Int,
        val checked: Boolean = false,
        /** Marker text for the item, or null for task checkboxes. */
        val marker: String? = null,
    ) : EditorContainerRef
}

/** Presentation metadata for one editable leaf line, derived from the block tree. */
data class EditorLinePresentation(
    val line: TiptapEditorLine,
    val runs: List<EditorInlineRun>,
    val quoteDepth: Int,
    val listKind: EditorListKind?,
    val listDepth: Int?,
    val listMarker: String?,
    val taskChecked: Boolean?,
    /** Ancestor containers from outermost to the item/quote directly containing the line. */
    val containerPath: List<EditorContainerRef> = emptyList(),
) {
    val blockId: String get() = line.blockId
    val index: Int get() = line.index
    val text: String get() = line.text
    val start: Int get() = line.start
    val end: Int get() = line.end
    val kind: EditorLineType get() = line.type
    val headingLevel: Int? get() = line.headingLevel
    val textAlign: TiptapTextAlign? get() = line.textAlign
    val codeLanguage: String? get() = line.codeLanguage
    val hasListMarker: Boolean get() = listMarker != null || taskChecked != null
}

/** Presentation placement for one atomic block between editable lines. */
data class EditorAtomPresentation(
    /** Number of editable lines preceding this atom in document order. */
    val boundary: Int,
    val block: TiptapBlock,
    val quoteDepth: Int,
    val listDepth: Int?,
    /** Ancestor containers from outermost to the item/quote directly containing the atom. */
    val containerPath: List<EditorContainerRef> = emptyList(),
)

/**
 * Presentation placement for one blockquote container.
 *
 * [startLineIndex]/[endLineIndex] and [startAtomIndex]/[endAtomIndex] are half-open ranges into
 * [EditorPresentation.lines] and [EditorPresentation.atoms]. [depth] is the one-based nesting level.
 */
data class EditorBlockquotePresentation(
    val blockId: String?,
    val depth: Int,
    val startLineIndex: Int,
    val endLineIndex: Int,
    val startAtomIndex: Int,
    val endAtomIndex: Int,
    /** Enclosing list nesting depth, or null when the quote is not inside a list item. */
    val listDepth: Int? = null,
    /** Enclosing list items from outermost to innermost, for marker-adaptive indentation. */
    val listPath: List<EditorContainerRef.ListItem> = emptyList(),
)

/** Cached, pure presentation projection for rendering an editor document. */
data class EditorPresentation(
    val lines: List<EditorLinePresentation>,
    val atoms: List<EditorAtomPresentation>,
    /** Blockquote containers in pre-order, including nested and sibling containers. */
    val quotes: List<EditorBlockquotePresentation> = emptyList(),
)

internal fun buildEditorPresentation(document: TiptapEditorDocument): EditorPresentation {
    val lines = mutableListOf<EditorLinePresentation>()
    val atoms = mutableListOf<EditorAtomPresentation>()
    val quotes = mutableListOf<EditorBlockquotePresentation>()
    var nextLineIndex = 0

    fun markerFor(
        block: EditorListKind,
        itemIndex: Int,
        listStart: Int,
        type: String?,
        checked: Boolean?,
    ): PendingMarker =
        when (block) {
            EditorListKind.BULLET -> PendingMarker.Bullet
            EditorListKind.ORDERED -> PendingMarker.Ordered(formatEditorOrderedMarker(itemIndex, listStart, type))
            EditorListKind.TASK -> PendingMarker.Task(checked ?: false)
        }

    fun visit(
        blocks: List<TiptapBlock>,
        quoteDepth: Int,
        itemDepth: Int?,
        pendingMarker: PendingMarker?,
        path: List<EditorContainerRef>,
    ) {
        var pending = pendingMarker
        for (block in blocks) {
            when (block) {
                is TiptapParagraph,
                is TiptapHeading,
                is TiptapCodeBlock,
                -> {
                    val expected = document.lines.getOrNull(nextLineIndex)
                    val blockId = block.blockId
                    if (expected == null || blockId == null || expected.blockId != blockId) {
                        throw TiptapEditorException("Editor presentation out of sync at line $nextLineIndex")
                    }
                    val line = expected
                    val marker = pending
                    pending = null
                    val listKind = marker?.kind
                    val listDepth = if (itemDepth != null) itemDepth else null
                    lines +=
                        EditorLinePresentation(
                            line = line,
                            runs = inlineRuns(block),
                            quoteDepth = quoteDepth,
                            listKind = listKind,
                            listDepth = listDepth,
                            listMarker =
                                when (marker) {
                                    is PendingMarker.Bullet -> "\u2022"
                                    is PendingMarker.Ordered -> marker.text
                                    is PendingMarker.Task, null -> null
                                },
                            taskChecked = (marker as? PendingMarker.Task)?.checked,
                            containerPath = path,
                        )
                    nextLineIndex++
                }

                is TiptapBlockquote -> {
                    val depth = quoteDepth + 1
                    val quoteIndex = quotes.size
                    val startLineIndex = nextLineIndex
                    val startAtomIndex = atoms.size
                    visit(
                        block.content,
                        depth,
                        itemDepth,
                        pending,
                        path + EditorContainerRef.Blockquote(block.blockId.orEmpty()),
                    )
                    pending = null
                    quotes.add(
                        quoteIndex,
                        EditorBlockquotePresentation(
                            blockId = block.blockId,
                            depth = depth,
                            startLineIndex = startLineIndex,
                            endLineIndex = nextLineIndex,
                            startAtomIndex = startAtomIndex,
                            endAtomIndex = atoms.size,
                            listDepth = itemDepth,
                            listPath = path.filterIsInstance<EditorContainerRef.ListItem>(),
                        ),
                    )
                }

                is TiptapBulletList -> {
                    val depth = if (itemDepth == null) 0 else itemDepth + 1
                    block.items.forEachIndexed { index, item ->
                        visit(
                            blocks = item.content,
                            quoteDepth = quoteDepth,
                            itemDepth = depth,
                            pendingMarker = markerFor(EditorListKind.BULLET, index, 1, null, null),
                            path =
                                path +
                                    EditorContainerRef.ListItem(
                                        listBlockId = block.blockId.orEmpty(),
                                        kind = EditorListKind.BULLET,
                                        itemIndex = index,
                                        marker = "\u2022",
                                    ),
                        )
                    }
                    pending = null
                }

                is TiptapOrderedList -> {
                    val depth = if (itemDepth == null) 0 else itemDepth + 1
                    block.items.forEachIndexed { index, item ->
                        val marker = markerFor(EditorListKind.ORDERED, index, block.start, block.type, null)
                        val markerText = (marker as? PendingMarker.Ordered)?.text
                        visit(
                            blocks = item.content,
                            quoteDepth = quoteDepth,
                            itemDepth = depth,
                            pendingMarker = marker,
                            path =
                                path +
                                    EditorContainerRef.ListItem(
                                        listBlockId = block.blockId.orEmpty(),
                                        kind = EditorListKind.ORDERED,
                                        itemIndex = index,
                                        marker = markerText,
                                    ),
                        )
                    }
                    pending = null
                }

                is TiptapTaskList -> {
                    val depth = if (itemDepth == null) 0 else itemDepth + 1
                    block.items.forEachIndexed { index, item ->
                        visit(
                            blocks = item.content,
                            quoteDepth = quoteDepth,
                            itemDepth = depth,
                            pendingMarker = markerFor(EditorListKind.TASK, index, 1, null, item.checked),
                            path =
                                path +
                                    EditorContainerRef.ListItem(
                                        listBlockId = block.blockId.orEmpty(),
                                        kind = EditorListKind.TASK,
                                        itemIndex = index,
                                        checked = item.checked,
                                    ),
                        )
                    }
                    pending = null
                }

                is TiptapImage,
                is TiptapHorizontalRule,
                -> {
                    atoms += EditorAtomPresentation(lines.size, block, quoteDepth, itemDepth, path)
                }
            }
        }
    }

    visit(document.blocks, quoteDepth = 0, itemDepth = null, pendingMarker = null, path = emptyList())
    if (nextLineIndex != document.lines.size) {
        throw TiptapEditorException("Editor presentation did not cover every editable line")
    }
    return EditorPresentation(lines = lines, atoms = atoms, quotes = quotes)
}

private sealed interface PendingMarker {
    val kind: EditorListKind

    data object Bullet : PendingMarker {
        override val kind: EditorListKind = EditorListKind.BULLET
    }

    data class Ordered(
        val text: String,
    ) : PendingMarker {
        override val kind: EditorListKind = EditorListKind.ORDERED
    }

    data class Task(
        val checked: Boolean,
    ) : PendingMarker {
        override val kind: EditorListKind = EditorListKind.TASK
    }
}

private fun inlineRuns(block: TiptapBlock): List<EditorInlineRun> {
    val content =
        when (block) {
            is TiptapParagraph -> block.content
            is TiptapHeading -> block.content
            else -> return emptyList()
        }
    val runs = mutableListOf<EditorInlineRun>()
    var offset = 0
    for (inline in content) {
        val length =
            when (inline) {
                is TiptapText -> inline.text.length
                is TiptapHardBreak -> 1
            }
        val marks =
            when (inline) {
                is TiptapText -> inline.marks
                is TiptapHardBreak -> inline.marks
            }
        val start = offset
        val end = offset + length
        offset = end
        val previous = runs.lastOrNull()
        if (previous != null && previous.end == start && previous.marks == marks) {
            runs[runs.lastIndex] = previous.copy(end = end)
        } else {
            runs += EditorInlineRun(start = start, end = end, marks = marks)
        }
    }
    return runs
}

internal fun formatEditorOrderedMarker(
    index: Int,
    start: Int,
    type: String?,
): String {
    val number = start + index
    val marker =
        when (type) {
            "a", "lower-alpha", "lower-latin" -> editorAlphaMarker(number)?.lowercase()
            "A", "upper-alpha", "upper-latin" -> editorAlphaMarker(number)?.uppercase()
            "i", "lower-roman" -> editorRomanMarker(number)?.lowercase()
            "I", "upper-roman" -> editorRomanMarker(number)?.uppercase()
            else -> null
        }
    return "${marker ?: number}."
}

private fun editorAlphaMarker(number: Int): String? {
    if (number <= 0) return null
    val letters = StringBuilder()
    var remaining = number
    while (remaining > 0) {
        val index = (remaining - 1) % 26
        letters.append(('a' + index))
        remaining = (remaining - 1) / 26
    }
    return letters.reverse().toString()
}

private fun editorRomanMarker(number: Int): String? {
    if (number !in 1..3999) return null
    val values = intArrayOf(1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1)
    val symbols = arrayOf("m", "cm", "d", "cd", "c", "xc", "l", "xl", "x", "ix", "v", "iv", "i")
    val builder = StringBuilder()
    var remaining = number
    for (index in values.indices) {
        while (remaining >= values[index]) {
            builder.append(symbols[index])
            remaining -= values[index]
        }
    }
    return builder.toString()
}
