package com.github.woodsmarshes.chat.core.document

/**
 * Flattened text of one top-level document block.
 *
 * [paragraphs] contains inclusive UTF-16 ranges inside [text] for each paragraph, heading and
 * code block nested in the block, matching the server-side annotation anchor projection.
 */
data class TiptapTextBlock(
    val index: Int,
    val blockId: String?,
    val text: String,
    val paragraphs: List<IntRange>,
)

/**
 * Text projection of a Tiptap document. Blocks keep their top-level document order so the
 * annotation block index stays aligned with Tiptap JSON.
 */
data class TiptapTextProjection(
    val blocks: List<TiptapTextBlock>,
) {
    /** All block texts joined by a line feed. */
    val text: String
        get() = blocks.joinToString("\n") { it.text }
}

/**
 * Projects a Tiptap document into flattened block text and paragraph ranges without changing the
 * persisted format.
 */
object TiptapTextProjector {
    fun project(document: TiptapDocument): TiptapTextProjection {
        val blocks =
            document.blocks.mapIndexed { index, block ->
                val ranges = mutableListOf<IntRange>()
                visitBlock(block, 0, ranges)
                TiptapTextBlock(
                    index = index,
                    blockId = block.blockId,
                    text = block.flattenedText(),
                    paragraphs = ranges.toList(),
                )
            }
        return TiptapTextProjection(blocks)
    }
}

fun TiptapDocument.textProjection(): TiptapTextProjection = TiptapTextProjector.project(this)

/**
 * Flattened text of this block exactly as counted by annotation offsets: text nodes are joined
 * directly inside a block, hard breaks become line feeds, and list markers or images add no text.
 */
fun TiptapBlock.flattenedText(): String =
    when (this) {
        is TiptapParagraph -> flattenInline(content)
        is TiptapHeading -> flattenInline(content)
        is TiptapBlockquote -> content.joinToString("") { it.flattenedText() }
        is TiptapBulletList -> items.joinToString("") { item -> item.content.joinToString("") { it.flattenedText() } }
        is TiptapOrderedList -> items.joinToString("") { item -> item.content.joinToString("") { it.flattenedText() } }
        is TiptapTaskList -> items.joinToString("") { item -> item.content.joinToString("") { it.flattenedText() } }
        is TiptapCodeBlock -> text
        is TiptapImage -> ""
        is TiptapHorizontalRule -> ""
    }

private fun flattenInline(content: List<TiptapInline>): String =
    content.joinToString("") { item ->
        when (item) {
            is TiptapText -> item.text
            is TiptapHardBreak -> "\n"
        }
    }

private fun visitBlock(
    block: TiptapBlock,
    offset: Int,
    ranges: MutableList<IntRange>,
): Int =
    when (block) {
        is TiptapParagraph -> {
            addLeafRange(block.flattenedText(), offset, ranges)
        }

        is TiptapHeading -> {
            addLeafRange(block.flattenedText(), offset, ranges)
        }

        is TiptapCodeBlock -> {
            addLeafRange(block.text, offset, ranges)
        }

        is TiptapImage, is TiptapHorizontalRule -> {
            offset
        }

        is TiptapBlockquote -> {
            block.content.fold(offset) { next, child -> visitBlock(child, next, ranges) }
        }

        is TiptapBulletList -> {
            block.items.fold(offset) { next, item ->
                item.content.fold(next) { childOffset, child -> visitBlock(child, childOffset, ranges) }
            }
        }

        is TiptapOrderedList -> {
            block.items.fold(offset) { next, item ->
                item.content.fold(next) { childOffset, child -> visitBlock(child, childOffset, ranges) }
            }
        }

        is TiptapTaskList -> {
            block.items.fold(offset) { next, item ->
                item.content.fold(next) { childOffset, child -> visitBlock(child, childOffset, ranges) }
            }
        }
    }

private fun addLeafRange(
    text: String,
    offset: Int,
    ranges: MutableList<IntRange>,
): Int {
    val end = offset + text.length
    ranges += offset until end
    return end
}
