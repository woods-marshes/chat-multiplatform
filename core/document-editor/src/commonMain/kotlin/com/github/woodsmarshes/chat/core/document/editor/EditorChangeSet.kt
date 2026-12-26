package com.github.woodsmarshes.chat.core.document.editor

import com.github.woodsmarshes.chat.core.document.TiptapBlock
import com.github.woodsmarshes.chat.core.document.TiptapCodeBlock
import com.github.woodsmarshes.chat.core.document.TiptapHeading
import com.github.woodsmarshes.chat.core.document.TiptapInline
import com.github.woodsmarshes.chat.core.document.TiptapMark
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapText

/** Line context properties that affect markers, indentation and block quoting. */
data class EditorLineContext(
    val quoteDepth: Int,
    val listKind: EditorListKind?,
    val listDepth: Int?,
)

/** One structured change between two editor document snapshots. */
sealed interface EditorChange {
    val blockId: String?

    data class TextChanged(
        override val blockId: String?,
        val start: Int,
        val endExclusive: Int,
        val removedText: String,
        val insertedText: String,
    ) : EditorChange

    data class MarksChanged(
        override val blockId: String?,
        val start: Int,
        val endExclusive: Int,
        val beforeMarks: List<TiptapMark>,
        val afterMarks: List<TiptapMark>,
    ) : EditorChange

    data class BlockFormatChanged(
        override val blockId: String?,
        val before: TiptapBlock,
        val after: TiptapBlock,
    ) : EditorChange

    data class BlockContextChanged(
        override val blockId: String?,
        val before: EditorLineContext,
        val after: EditorLineContext,
    ) : EditorChange

    data class BlockInserted(
        override val blockId: String?,
        val lineIndex: Int,
        val block: TiptapBlock,
    ) : EditorChange

    data class BlockRemoved(
        override val blockId: String?,
        val lineIndex: Int,
        val block: TiptapBlock,
    ) : EditorChange

    data class OrderChanged(
        val blockIds: List<String>,
    ) : EditorChange {
        override val blockId: String? get() = null
    }
}

/**
 * Structured diff between two editor documents.
 *
 * Text and mark edits use line-local UTF-16 offsets; block insertions and removals carry their
 * line (or atomic boundary) position. Collaboration sync and incremental renderers can consume
 * these deltas without re-scanning the whole document when they only need changed blocks.
 */
data class EditorChangeSet(
    val trigger: EditorTrigger,
    val changes: List<EditorChange>,
) {
    val isEmpty: Boolean get() = changes.isEmpty()

    val changedBlockIds: Set<String>
        get() =
            changes.mapNotNullTo(LinkedHashSet()) { change ->
                when (change) {
                    is EditorChange.OrderChanged -> null
                    else -> change.blockId
                }
            }

    fun hasDocumentChange(): Boolean = changes.isNotEmpty()

    companion object {
        fun diff(
            before: TiptapEditorDocument,
            after: TiptapEditorDocument,
            trigger: EditorTrigger,
        ): EditorChangeSet {
            val changes = mutableListOf<EditorChange>()
            val beforeLines = before.lines
            val afterLines = after.lines
            val beforeById = beforeLines.associateBy { it.blockId }
            val afterById = afterLines.associateBy { it.blockId }
            val beforePresentation = before.presentation.lines.associateBy { it.blockId }
            val afterPresentation = after.presentation.lines.associateBy { it.blockId }

            for (line in afterLines) {
                if (line.blockId !in beforeById) {
                    changes +=
                        EditorChange.BlockInserted(
                            blockId = line.blockId,
                            lineIndex = line.index,
                            block = after.leafAtLine(line.index).block,
                        )
                }
            }
            for (line in beforeLines) {
                if (line.blockId !in afterById) {
                    changes +=
                        EditorChange.BlockRemoved(
                            blockId = line.blockId,
                            lineIndex = line.index,
                            block = before.leafAtLine(line.index).block,
                        )
                }
            }
            for (line in afterLines) {
                val oldLine = beforeById[line.blockId] ?: continue
                val oldBlock = before.leafAtLine(oldLine.index).block
                val newBlock = after.leafAtLine(line.index).block
                if (oldLine.index != line.index) {
                    // Index shifts from nearby inserts/removals are implicit; explicit reordering is
                    // reported once below from the relative order of surviving block ids.
                }
                val oldPresentation = beforePresentation[line.blockId]
                val newPresentation = afterPresentation[line.blockId]
                if (oldPresentation != null && newPresentation != null) {
                    val oldContext =
                        EditorLineContext(
                            quoteDepth = oldPresentation.quoteDepth,
                            listKind = oldPresentation.listKind,
                            listDepth = oldPresentation.listDepth,
                        )
                    val newContext =
                        EditorLineContext(
                            quoteDepth = newPresentation.quoteDepth,
                            listKind = newPresentation.listKind,
                            listDepth = newPresentation.listDepth,
                        )
                    if (oldContext != newContext) {
                        changes += EditorChange.BlockContextChanged(line.blockId, oldContext, newContext)
                    }
                }
                if (blockFormatSignature(oldBlock) != blockFormatSignature(newBlock)) {
                    changes += EditorChange.BlockFormatChanged(line.blockId, oldBlock, newBlock)
                    continue
                }
                if (oldLine.text != line.text) {
                    val prefix = commonPrefixLength(oldLine.text, line.text)
                    val suffix = commonSuffixLength(oldLine.text, line.text, prefix)
                    val oldEnd = oldLine.text.length - suffix
                    val newEnd = line.text.length - suffix
                    changes +=
                        EditorChange.TextChanged(
                            blockId = line.blockId,
                            start = prefix,
                            endExclusive = oldEnd,
                            removedText = oldLine.text.substring(prefix, oldEnd),
                            insertedText = line.text.substring(prefix, newEnd),
                        )
                } else if (oldBlock is TiptapParagraph || oldBlock is TiptapHeading) {
                    if (newBlock is TiptapParagraph || newBlock is TiptapHeading) {
                        changes += markChanges(line.blockId, oldBlock, newBlock)
                    }
                }
            }
            val beforeAtoms = before.presentation.atoms
            val afterAtoms = after.presentation.atoms
            val beforeAtomKeys = beforeAtoms.associateBy { atomKey(it.block, it.boundary) }
            val afterAtomKeys = afterAtoms.associateBy { atomKey(it.block, it.boundary) }
            for (atom in afterAtoms) {
                val key = atomKey(atom.block, atom.boundary)
                if (key !in beforeAtomKeys) {
                    changes += EditorChange.BlockInserted(atom.block.blockId, atom.boundary, atom.block)
                }
            }
            for (atom in beforeAtoms) {
                val key = atomKey(atom.block, atom.boundary)
                if (key !in afterAtomKeys) {
                    changes += EditorChange.BlockRemoved(atom.block.blockId, atom.boundary, atom.block)
                }
            }
            val beforeCommon =
                beforeLines.map { it.blockId }.filter { it in afterById }
            val afterCommon =
                afterLines.map { it.blockId }.filter { it in beforeById }
            if (beforeCommon != afterCommon) {
                changes += EditorChange.OrderChanged(afterCommon)
            }
            return EditorChangeSet(trigger, changes)
        }

        private fun atomKey(
            block: TiptapBlock,
            boundary: Int,
        ): String = block.blockId ?: "${block::class.simpleName}:$boundary"

        private fun blockFormatSignature(block: TiptapBlock): List<Any?> =
            when (block) {
                is TiptapParagraph -> listOf(EditorLineType.PARAGRAPH, block.textAlign)
                is TiptapHeading -> listOf(EditorLineType.HEADING, block.level, block.textAlign)
                is TiptapCodeBlock -> listOf(EditorLineType.CODE_BLOCK, block.language)
                else -> listOf(block::class.simpleName)
            }

        private fun markChanges(
            blockId: String,
            before: TiptapBlock,
            after: TiptapBlock,
        ): List<EditorChange.MarksChanged> {
            val beforeRuns = inlineMarkRuns(before)
            val afterRuns = inlineMarkRuns(after)
            if (beforeRuns == afterRuns) return emptyList()
            val boundaries =
                (
                    beforeRuns.flatMap { listOf(it.start, it.endExclusive) } +
                        afterRuns.flatMap { listOf(it.start, it.endExclusive) }
                ).distinct()
                    .sorted()
            val result = mutableListOf<EditorChange.MarksChanged>()
            for (index in 0 until boundaries.lastIndex) {
                val start = boundaries[index]
                val end = boundaries[index + 1]
                if (start >= end) continue
                val beforeMarks = marksAt(beforeRuns, start)
                val afterMarks = marksAt(afterRuns, start)
                if (beforeMarks != afterMarks) {
                    val previous = result.lastOrNull()
                    if (previous != null && previous.endExclusive == start && previous.beforeMarks == beforeMarks &&
                        previous.afterMarks == afterMarks
                    ) {
                        result[result.lastIndex] =
                            previous.copy(endExclusive = end)
                    } else {
                        result += EditorChange.MarksChanged(blockId, start, end, beforeMarks, afterMarks)
                    }
                }
            }
            return result
        }

        private data class MarkRun(
            val start: Int,
            val endExclusive: Int,
            val marks: List<TiptapMark>,
        )

        private fun inlineMarkRuns(block: TiptapBlock): List<MarkRun> {
            val content: List<TiptapInline> =
                when (block) {
                    is TiptapParagraph -> block.content
                    is TiptapHeading -> block.content
                    else -> return emptyList()
                }
            val runs = mutableListOf<MarkRun>()
            var offset = 0
            for (inline in content) {
                val length =
                    when (inline) {
                        is TiptapText -> inline.text.length
                        is com.github.woodsmarshes.chat.core.document.TiptapHardBreak -> 1
                    }
                val marks =
                    when (inline) {
                        is TiptapText -> inline.marks
                        is com.github.woodsmarshes.chat.core.document.TiptapHardBreak -> inline.marks
                    }
                if (length > 0) {
                    runs += MarkRun(offset, offset + length, marks)
                    offset += length
                }
            }
            return runs
        }

        private fun marksAt(
            runs: List<MarkRun>,
            offset: Int,
        ): List<TiptapMark> = runs.firstOrNull { offset in it.start until it.endExclusive }?.marks ?: emptyList()

        private fun commonPrefixLength(
            first: String,
            second: String,
        ): Int {
            val limit = minOf(first.length, second.length)
            var index = 0
            while (index < limit && first[index] == second[index]) index++
            return index
        }

        private fun commonSuffixLength(
            first: String,
            second: String,
            prefix: Int,
        ): Int {
            val limit = minOf(first.length, second.length) - prefix
            var length = 0
            while (length < limit && first[first.length - 1 - length] == second[second.length - 1 - length]) length++
            return length
        }
    }
}
