package com.github.woodsmarshes.chat.core.document.editor

import com.github.woodsmarshes.chat.core.document.TiptapBlock
import com.github.woodsmarshes.chat.core.document.TiptapBlockquote
import com.github.woodsmarshes.chat.core.document.TiptapBulletList
import com.github.woodsmarshes.chat.core.document.TiptapCodeBlock
import com.github.woodsmarshes.chat.core.document.TiptapHeading
import com.github.woodsmarshes.chat.core.document.TiptapHorizontalRule
import com.github.woodsmarshes.chat.core.document.TiptapImage
import com.github.woodsmarshes.chat.core.document.TiptapListItem
import com.github.woodsmarshes.chat.core.document.TiptapOrderedList
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapTaskItem
import com.github.woodsmarshes.chat.core.document.TiptapTaskList

/** One step of a block-list path inside an editor document tree. */
internal sealed interface EditorBlockListStep {
    val blockIndex: Int

    data class Blockquote(
        override val blockIndex: Int,
    ) : EditorBlockListStep

    data class ListItem(
        override val blockIndex: Int,
        val itemIndex: Int,
    ) : EditorBlockListStep

    data class TaskItem(
        override val blockIndex: Int,
        val itemIndex: Int,
    ) : EditorBlockListStep
}

/** Address of a block: its containing block-list path and its index in that list. */
internal data class EditorLeafAddress(
    val steps: List<EditorBlockListStep>,
    val blockIndex: Int,
)

/** Internal leaf record combining a public line descriptor with its tree address. */
internal data class EditorLeafRef(
    val address: EditorLeafAddress,
    val block: TiptapBlock,
    val line: TiptapEditorLine,
)

/** A leaf block or atomic block in document order. */
internal data class EditorAtomRef(
    val address: EditorLeafAddress,
    val block: TiptapBlock,
)

/** Allocates unique block ids while preserving valid ids from an existing document. */
internal class EditorBlockIdAllocator(
    private val generator: () -> String,
) {
    private val used = HashSet<String>()

    fun allocate(preferred: String? = null): String {
        if (!preferred.isNullOrEmpty() && used.add(preferred)) return preferred
        repeat(MAX_GENERATION_ATTEMPTS) {
            val candidate = generator()
            if (candidate.isNotEmpty() && used.add(candidate)) return candidate
        }
        throw TiptapEditorException("Block id generator failed to produce a unique block id")
    }

    private companion object {
        const val MAX_GENERATION_ATTEMPTS: Int = 256
    }
}

internal fun assignEditorBlockIds(
    blocks: List<TiptapBlock>,
    allocate: (String?) -> String,
): List<TiptapBlock> = blocks.map { assignEditorBlockId(it, allocate) }

private fun assignEditorBlockId(
    block: TiptapBlock,
    allocate: (String?) -> String,
): TiptapBlock =
    when (block) {
        is TiptapParagraph -> {
            block.copy(blockId = allocate(block.blockId))
        }

        is TiptapHeading -> {
            block.copy(blockId = allocate(block.blockId))
        }

        is TiptapBlockquote -> {
            block.copy(
                blockId = allocate(block.blockId),
                content = block.content.map { assignEditorBlockId(it, allocate) },
            )
        }

        is TiptapBulletList -> {
            block.copy(
                blockId = allocate(block.blockId),
                items =
                    block.items.map { item ->
                        TiptapListItem(item.content.map { assignEditorBlockId(it, allocate) })
                    },
            )
        }

        is TiptapOrderedList -> {
            block.copy(
                blockId = allocate(block.blockId),
                items =
                    block.items.map { item ->
                        TiptapListItem(item.content.map { assignEditorBlockId(it, allocate) })
                    },
            )
        }

        is TiptapTaskList -> {
            block.copy(
                blockId = allocate(block.blockId),
                items =
                    block.items.map { item ->
                        TiptapTaskItem(
                            checked = item.checked,
                            content = item.content.map { assignEditorBlockId(it, allocate) },
                        )
                    },
            )
        }

        is TiptapCodeBlock -> {
            block.copy(blockId = allocate(block.blockId))
        }

        is TiptapImage -> {
            block.copy(blockId = allocate(block.blockId))
        }

        is TiptapHorizontalRule -> {
            block.copy(blockId = allocate(block.blockId))
        }
    }

internal fun buildEditorLeaves(blocks: List<TiptapBlock>): List<EditorLeafRef> {
    data class PendingLeaf(
        val address: EditorLeafAddress,
        val block: TiptapBlock,
        val text: String,
    )

    val pending = mutableListOf<PendingLeaf>()

    fun visit(
        list: List<TiptapBlock>,
        steps: List<EditorBlockListStep>,
    ) {
        list.forEachIndexed { index, block ->
            when (block) {
                is TiptapParagraph -> {
                    pending +=
                        PendingLeaf(
                            address = EditorLeafAddress(steps, index),
                            block = block,
                            text = flattenedInlineText(block.content),
                        )
                }

                is TiptapHeading -> {
                    pending +=
                        PendingLeaf(
                            address = EditorLeafAddress(steps, index),
                            block = block,
                            text = flattenedInlineText(block.content),
                        )
                }

                is TiptapCodeBlock -> {
                    pending +=
                        PendingLeaf(
                            address = EditorLeafAddress(steps, index),
                            block = block,
                            text = block.text,
                        )
                }

                is TiptapBlockquote -> {
                    visit(block.content, steps + EditorBlockListStep.Blockquote(index))
                }

                is TiptapBulletList -> {
                    block.items.forEachIndexed { itemIndex, item ->
                        visit(
                            item.content,
                            steps + EditorBlockListStep.ListItem(index, itemIndex),
                        )
                    }
                }

                is TiptapOrderedList -> {
                    block.items.forEachIndexed { itemIndex, item ->
                        visit(
                            item.content,
                            steps + EditorBlockListStep.ListItem(index, itemIndex),
                        )
                    }
                }

                is TiptapTaskList -> {
                    block.items.forEachIndexed { itemIndex, item ->
                        visit(
                            item.content,
                            steps + EditorBlockListStep.TaskItem(index, itemIndex),
                        )
                    }
                }

                is TiptapImage, is TiptapHorizontalRule -> {
                    Unit
                }
            }
        }
    }
    visit(blocks, emptyList())

    var cursor = 0
    return pending.mapIndexed { lineIndex, leaf ->
        if (lineIndex > 0) cursor += 1
        val start = cursor
        val end = start + leaf.text.length
        cursor = end
        val blockId =
            leaf.block.blockId
                ?: throw TiptapEditorException("Editor blocks must carry a blockId")
        val line =
            when (val block = leaf.block) {
                is TiptapParagraph -> {
                    TiptapEditorLine(
                        index = lineIndex,
                        blockId = blockId,
                        type = EditorLineType.PARAGRAPH,
                        headingLevel = null,
                        textAlign = block.textAlign,
                        codeLanguage = null,
                        text = leaf.text,
                        start = start,
                        end = end,
                    )
                }

                is TiptapHeading -> {
                    TiptapEditorLine(
                        index = lineIndex,
                        blockId = blockId,
                        type = EditorLineType.HEADING,
                        headingLevel = block.level,
                        textAlign = block.textAlign,
                        codeLanguage = null,
                        text = leaf.text,
                        start = start,
                        end = end,
                    )
                }

                is TiptapCodeBlock -> {
                    TiptapEditorLine(
                        index = lineIndex,
                        blockId = blockId,
                        type = EditorLineType.CODE_BLOCK,
                        headingLevel = null,
                        textAlign = null,
                        codeLanguage = block.language,
                        text = leaf.text,
                        start = start,
                        end = end,
                    )
                }

                else -> {
                    throw TiptapEditorException("Unsupported editable block")
                }
            }
        EditorLeafRef(
            address = leaf.address,
            block = leaf.block,
            line = line,
        )
    }
}

internal fun collectEditorAtoms(blocks: List<TiptapBlock>): List<EditorAtomRef> {
    val result = mutableListOf<EditorAtomRef>()

    fun visit(
        list: List<TiptapBlock>,
        steps: List<EditorBlockListStep>,
    ) {
        list.forEachIndexed { index, block ->
            val address = EditorLeafAddress(steps, index)
            when (block) {
                is TiptapParagraph,
                is TiptapHeading,
                is TiptapCodeBlock,
                is TiptapImage,
                is TiptapHorizontalRule,
                -> {
                    result += EditorAtomRef(address, block)
                }

                is TiptapBlockquote -> {
                    visit(block.content, steps + EditorBlockListStep.Blockquote(index))
                }

                is TiptapBulletList -> {
                    block.items.forEachIndexed { itemIndex, item ->
                        visit(
                            item.content,
                            steps + EditorBlockListStep.ListItem(index, itemIndex),
                        )
                    }
                }

                is TiptapOrderedList -> {
                    block.items.forEachIndexed { itemIndex, item ->
                        visit(
                            item.content,
                            steps + EditorBlockListStep.ListItem(index, itemIndex),
                        )
                    }
                }

                is TiptapTaskList -> {
                    block.items.forEachIndexed { itemIndex, item ->
                        visit(
                            item.content,
                            steps + EditorBlockListStep.TaskItem(index, itemIndex),
                        )
                    }
                }
            }
        }
    }
    visit(blocks, emptyList())
    return result
}

internal fun findEditorBlockList(
    blocks: List<TiptapBlock>,
    steps: List<EditorBlockListStep>,
): List<TiptapBlock> {
    var current = blocks
    for (step in steps) {
        val block =
            current.getOrNull(step.blockIndex)
                ?: throw TiptapEditorException("Invalid editor block path")
        current =
            when (step) {
                is EditorBlockListStep.Blockquote -> {
                    val quote =
                        block as? TiptapBlockquote
                            ?: throw TiptapEditorException("Expected a blockquote at path step")
                    quote.content
                }

                is EditorBlockListStep.ListItem -> {
                    when (block) {
                        is TiptapBulletList -> {
                            block.items.getOrNull(step.itemIndex)?.content
                                ?: throw TiptapEditorException("Invalid list item path")
                        }

                        is TiptapOrderedList -> {
                            block.items.getOrNull(step.itemIndex)?.content
                                ?: throw TiptapEditorException("Invalid list item path")
                        }

                        else -> {
                            throw TiptapEditorException("Expected a list at path step")
                        }
                    }
                }

                is EditorBlockListStep.TaskItem -> {
                    val list =
                        block as? TiptapTaskList
                            ?: throw TiptapEditorException("Expected a task list at path step")
                    list.items.getOrNull(step.itemIndex)?.content
                        ?: throw TiptapEditorException("Invalid task item path")
                }
            }
    }
    return current
}

internal fun findEditorBlock(
    blocks: List<TiptapBlock>,
    address: EditorLeafAddress,
): TiptapBlock =
    findEditorBlockList(blocks, address.steps).getOrNull(address.blockIndex)
        ?: throw TiptapEditorException("Invalid editor block address")

/**
 * Rebuilds the block list at [steps] with [transform].
 *
 * The transform must keep intermediate list items and containers valid; structural commands that
 * can empty a container use [removeEditorBlocks] or prune explicitly.
 */
internal fun updateEditorBlockList(
    blocks: List<TiptapBlock>,
    steps: List<EditorBlockListStep>,
    transform: (List<TiptapBlock>) -> List<TiptapBlock>,
): List<TiptapBlock> {
    if (steps.isEmpty()) return transform(blocks)
    val step = steps.first()
    val rest = steps.drop(1)
    val block =
        blocks.getOrNull(step.blockIndex)
            ?: throw TiptapEditorException("Invalid editor block path")
    val updated =
        when (step) {
            is EditorBlockListStep.Blockquote -> {
                val quote =
                    block as? TiptapBlockquote
                        ?: throw TiptapEditorException("Expected a blockquote at path step")
                quote.copy(content = updateEditorBlockList(quote.content, rest, transform))
            }

            is EditorBlockListStep.ListItem -> {
                when (block) {
                    is TiptapBulletList -> {
                        block.copy(
                            items =
                                block.items.mapIndexed { index, item ->
                                    if (index != step.itemIndex) {
                                        item
                                    } else {
                                        TiptapListItem(
                                            updateEditorBlockList(item.content, rest, transform),
                                        )
                                    }
                                },
                        )
                    }

                    is TiptapOrderedList -> {
                        block.copy(
                            items =
                                block.items.mapIndexed { index, item ->
                                    if (index != step.itemIndex) {
                                        item
                                    } else {
                                        TiptapListItem(
                                            updateEditorBlockList(item.content, rest, transform),
                                        )
                                    }
                                },
                        )
                    }

                    else -> {
                        throw TiptapEditorException("Expected a list at path step")
                    }
                }
            }

            is EditorBlockListStep.TaskItem -> {
                val list =
                    block as? TiptapTaskList
                        ?: throw TiptapEditorException("Expected a task list at path step")
                list.copy(
                    items =
                        list.items.mapIndexed { index, item ->
                            if (index != step.itemIndex) {
                                item
                            } else {
                                TiptapTaskItem(
                                    checked = item.checked,
                                    content =
                                        updateEditorBlockList(item.content, rest, transform),
                                )
                            }
                        },
                )
            }
        }
    val result = blocks.toMutableList()
    result[step.blockIndex] = updated
    return result
}

internal fun replaceEditorBlock(
    blocks: List<TiptapBlock>,
    address: EditorLeafAddress,
    transform: (TiptapBlock) -> TiptapBlock,
): List<TiptapBlock> =
    updateEditorBlockList(blocks, address.steps) { list ->
        val result = list.toMutableList()
        result[address.blockIndex] = transform(list[address.blockIndex])
        result
    }

internal fun replaceEditorBlockWithMany(
    blocks: List<TiptapBlock>,
    address: EditorLeafAddress,
    replacement: List<TiptapBlock>,
): List<TiptapBlock> =
    updateEditorBlockList(blocks, address.steps) { list ->
        val result = list.toMutableList()
        result.removeAt(address.blockIndex)
        result.addAll(address.blockIndex, replacement)
        result
    }

/**
 * Removes blocks addressed by [removed] and prunes container structures that became empty.
 *
 * List items always retain a leading paragraph: when the first paragraph is removed while later
 * blocks remain, a blank paragraph with a fresh id is inserted by [newBlockId]. A document never
 * loses its final block; an empty root receives a blank paragraph.
 */
internal fun removeEditorBlocks(
    blocks: List<TiptapBlock>,
    removed: Set<EditorLeafAddress>,
    newBlockId: () -> String,
): List<TiptapBlock> {
    if (removed.isEmpty()) return blocks
    val rebuilt = rebuildBlockList(blocks, emptyList(), removed, newBlockId)
    return rebuilt.ifEmpty { listOf(TiptapParagraph(blockId = newBlockId())) }
}

private fun rebuildBlockList(
    blocks: List<TiptapBlock>,
    steps: List<EditorBlockListStep>,
    removed: Set<EditorLeafAddress>,
    newBlockId: () -> String,
): List<TiptapBlock> {
    val result = ArrayList<TiptapBlock>(blocks.size)
    blocks.forEachIndexed { index, block ->
        val address = EditorLeafAddress(steps, index)
        if (address in removed) return@forEachIndexed
        when (block) {
            is TiptapParagraph,
            is TiptapHeading,
            is TiptapCodeBlock,
            is TiptapImage,
            is TiptapHorizontalRule,
            -> {
                result += block
            }

            is TiptapBlockquote -> {
                val content =
                    rebuildBlockList(
                        block.content,
                        steps + EditorBlockListStep.Blockquote(index),
                        removed,
                        newBlockId,
                    )
                if (content.isNotEmpty()) result += block.copy(content = content)
            }

            is TiptapBulletList -> {
                val items =
                    rebuildListItems(block.items, index, steps, removed, newBlockId)
                if (items.isNotEmpty()) result += block.copy(items = items)
            }

            is TiptapOrderedList -> {
                val items =
                    rebuildListItems(block.items, index, steps, removed, newBlockId)
                if (items.isNotEmpty()) result += block.copy(items = items)
            }

            is TiptapTaskList -> {
                val items =
                    block.items.mapIndexedNotNull { itemIndex, item ->
                        val content =
                            rebuildBlockList(
                                item.content,
                                steps + EditorBlockListStep.TaskItem(index, itemIndex),
                                removed,
                                newBlockId,
                            )
                        if (content.isEmpty()) {
                            null
                        } else {
                            TiptapTaskItem(
                                checked = item.checked,
                                content = ensureLeadingParagraph(content, newBlockId),
                            )
                        }
                    }
                if (items.isNotEmpty()) result += block.copy(items = items)
            }
        }
    }
    return result
}

private fun rebuildListItems(
    items: List<TiptapListItem>,
    blockIndex: Int,
    steps: List<EditorBlockListStep>,
    removed: Set<EditorLeafAddress>,
    newBlockId: () -> String,
): List<TiptapListItem> =
    items.mapIndexedNotNull { itemIndex, item ->
        val content =
            rebuildBlockList(
                item.content,
                steps + EditorBlockListStep.ListItem(blockIndex, itemIndex),
                removed,
                newBlockId,
            )
        if (content.isEmpty()) {
            null
        } else {
            TiptapListItem(ensureLeadingParagraph(content, newBlockId))
        }
    }

private fun ensureLeadingParagraph(
    blocks: List<TiptapBlock>,
    newBlockId: () -> String,
): List<TiptapBlock> =
    if (blocks.first() is TiptapParagraph) {
        blocks
    } else {
        listOf(TiptapParagraph(blockId = newBlockId())) + blocks
    }

internal fun TiptapBlock.editableText(): String =
    when (this) {
        is TiptapParagraph -> flattenedInlineText(content)
        is TiptapHeading -> flattenedInlineText(content)
        is TiptapCodeBlock -> text
        else -> ""
    }
