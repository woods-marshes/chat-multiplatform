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
import com.github.woodsmarshes.chat.core.document.TiptapTextAlign
import kotlinx.serialization.json.JsonPrimitive

/** Sets horizontal alignment on every selected paragraph or heading. */
fun TiptapEditorState.setTextAlign(alignment: TiptapTextAlign) {
    updateSelectedTextBlocks(EditorTrigger.FORMAT) { _, block ->
        when (block) {
            is TiptapParagraph -> {
                if (block.textAlign == alignment) null else block.copy(textAlign = alignment)
            }

            is TiptapHeading -> {
                if (block.textAlign == alignment) null else block.copy(textAlign = alignment)
            }

            else -> {
                null
            }
        }
    }
}

/** Clears horizontal alignment on every selected paragraph or heading. */
fun TiptapEditorState.clearTextAlign() {
    updateSelectedTextBlocks(EditorTrigger.FORMAT) { _, block ->
        when (block) {
            is TiptapParagraph -> {
                if (block.textAlign == null) null else block.copy(textAlign = null)
            }

            is TiptapHeading -> {
                if (block.textAlign == null) null else block.copy(textAlign = null)
            }

            else -> {
                null
            }
        }
    }
}

/** Converts selected headings to paragraphs; code blocks are left unchanged. */
fun TiptapEditorState.setParagraph() {
    updateSelectedTextBlocks(EditorTrigger.STRUCTURE) { _, block ->
        when (block) {
            is TiptapHeading -> {
                TiptapParagraph(
                    blockId = block.blockId,
                    textAlign = block.textAlign,
                    content = normalizeEditorInline(block.content),
                )
            }

            else -> {
                null
            }
        }
    }
}

/** Converts selected paragraphs and headings to the given heading level. */
fun TiptapEditorState.setHeading(level: Int) {
    requireEditorHeadingLevel(level)
    updateSelectedTextBlocksMulti(EditorTrigger.STRUCTURE) { leaf, block ->
        when (block) {
            is TiptapParagraph -> {
                val heading =
                    TiptapHeading(
                        blockId = block.blockId,
                        textAlign = block.textAlign,
                        level = level,
                        content = normalizeEditorInline(block.content),
                    )
                withLeadingParagraphIfNeeded(leaf, block, heading)
            }

            is TiptapHeading -> {
                if (block.level == level) {
                    null
                } else {
                    listOf(block.copy(level = level, content = normalizeEditorInline(block.content)))
                }
            }

            else -> {
                null
            }
        }
    }
}

/** Toggles the given heading level off when every selected text block already has it. */
fun TiptapEditorState.toggleHeading(level: Int) {
    requireEditorHeadingLevel(level)
    commitEdit(EditorTrigger.STRUCTURE, EditorHistoryContext.Isolated) { doc ->
        val selectionBefore = selection
        val eligible = selectedLeafRefs(doc, selectionBefore).filter { it.block is TiptapParagraph || it.block is TiptapHeading }
        if (eligible.isEmpty()) return@commitEdit null
        val toggleOff =
            eligible.all { leaf ->
                val block = leaf.block
                block is TiptapHeading && block.level == level
            }
        val update =
            applySelectedTextBlockReplacements(doc, selectionBefore) { leaf, block ->
                when (block) {
                    is TiptapParagraph -> {
                        if (toggleOff) {
                            listOf(block)
                        } else {
                            val heading =
                                TiptapHeading(
                                    blockId = block.blockId,
                                    textAlign = block.textAlign,
                                    level = level,
                                    content = normalizeEditorInline(block.content),
                                )
                            withLeadingParagraphIfNeeded(leaf, block, heading)
                        }
                    }

                    is TiptapHeading -> {
                        if (toggleOff) {
                            listOf(
                                TiptapParagraph(
                                    blockId = block.blockId,
                                    textAlign = block.textAlign,
                                    content = normalizeEditorInline(block.content),
                                ),
                            )
                        } else if (block.level == level) {
                            listOf(block)
                        } else {
                            listOf(block.copy(level = level, content = normalizeEditorInline(block.content)))
                        }
                    }

                    else -> {
                        null
                    }
                }
            }
        if (!update.changed) {
            null
        } else {
            val newDoc = TiptapEditorDocument.fromBlocks(update.blocks)
            EditorEditOutcome(
                document = newDoc,
                selection =
                    if (update.structureChanged) {
                        remapSelectionByBlockId(doc, selectionBefore, newDoc) ?: selectionBefore
                    } else {
                        selectionBefore
                    },
                storedMarks = null,
            )
        }
    }
}

/** Converts selected paragraphs and headings to code blocks. */
fun TiptapEditorState.setCodeBlock(language: String? = null) {
    val normalizedLanguage = language?.takeIf { it.isNotBlank() }
    updateSelectedTextBlocksMulti(EditorTrigger.STRUCTURE) { leaf, block ->
        when (block) {
            is TiptapParagraph -> {
                val code =
                    TiptapCodeBlock(
                        blockId = block.blockId,
                        language = normalizedLanguage,
                        text = flattenedInlineText(block.content),
                    )
                withLeadingParagraphIfNeeded(leaf, block, code)
            }

            is TiptapHeading -> {
                val code =
                    TiptapCodeBlock(
                        blockId = block.blockId,
                        language = normalizedLanguage,
                        text = flattenedInlineText(block.content),
                    )
                withLeadingParagraphIfNeeded(leaf, block, code)
            }

            else -> {
                null
            }
        }
    }
}

/** Toggles code blocks back to paragraphs, or converts selected paragraphs/headings. */
fun TiptapEditorState.toggleCodeBlock(language: String? = null) {
    val normalizedLanguage = language?.takeIf { it.isNotBlank() }
    commitEdit(EditorTrigger.STRUCTURE, EditorHistoryContext.Isolated) { doc ->
        val selectionBefore = selection
        val leaves =
            selectedLeafRefs(doc, selectionBefore).filter {
                it.block is TiptapParagraph || it.block is TiptapHeading || it.block is TiptapCodeBlock
            }
        if (leaves.isEmpty()) return@commitEdit null
        val allCodeBlocks = leaves.all { it.block is TiptapCodeBlock }
        val update =
            applySelectedTextBlockReplacements(doc, selectionBefore) { leaf, block ->
                when (block) {
                    is TiptapCodeBlock -> {
                        if (allCodeBlocks) {
                            listOf(
                                TiptapParagraph(
                                    blockId = block.blockId,
                                    content = inlineFromPlainText(block.text),
                                ),
                            )
                        } else {
                            if (block.language == normalizedLanguage) {
                                listOf(block)
                            } else {
                                listOf(block.copy(language = normalizedLanguage))
                            }
                        }
                    }

                    is TiptapParagraph -> {
                        if (allCodeBlocks) {
                            listOf(block)
                        } else {
                            val code =
                                TiptapCodeBlock(
                                    blockId = block.blockId,
                                    language = normalizedLanguage,
                                    text = flattenedInlineText(block.content),
                                )
                            withLeadingParagraphIfNeeded(leaf, block, code)
                        }
                    }

                    is TiptapHeading -> {
                        if (allCodeBlocks) {
                            listOf(block)
                        } else {
                            val code =
                                TiptapCodeBlock(
                                    blockId = block.blockId,
                                    language = normalizedLanguage,
                                    text = flattenedInlineText(block.content),
                                )
                            withLeadingParagraphIfNeeded(leaf, block, code)
                        }
                    }

                    else -> {
                        null
                    }
                }
            }
        if (!update.changed) {
            null
        } else {
            val newDoc = TiptapEditorDocument.fromBlocks(update.blocks)
            EditorEditOutcome(
                document = newDoc,
                selection =
                    if (update.structureChanged) {
                        remapSelectionByBlockId(doc, selectionBefore, newDoc) ?: selectionBefore
                    } else {
                        selectionBefore
                    },
                storedMarks = null,
            )
        }
    }
}

/** Updates the optional language label of selected code blocks. */
fun TiptapEditorState.setCodeBlockLanguage(language: String?) {
    val normalized = language?.takeIf { it.isNotBlank() }
    updateSelectedTextBlocks(EditorTrigger.FORMAT) { _, block ->
        when (block) {
            is TiptapCodeBlock -> {
                if (block.language == normalized) null else block.copy(language = normalized)
            }

            else -> {
                null
            }
        }
    }
}

/** Wraps the selected blocks in a blockquote or lifts them out of the enclosing blockquote. */
fun TiptapEditorState.toggleBlockquote() {
    commitEdit(EditorTrigger.STRUCTURE, EditorHistoryContext.Isolated) { doc ->
        val selectionBefore = selection
        val range = findEditorBlockRange(doc, selectionBefore) ?: return@commitEdit null
        val leaves = selectedLeafRefs(doc, selectionBefore)
        val directQuoteStep = range.parentSteps.lastOrNull() as? EditorBlockListStep.Blockquote
        val newBlocks =
            if (directQuoteStep != null) {
                val quoteAddress =
                    EditorLeafAddress(
                        steps = range.parentSteps.dropLast(1),
                        blockIndex = directQuoteStep.blockIndex,
                    )
                val quote =
                    findEditorBlock(doc.blocks, quoteAddress) as? TiptapBlockquote
                        ?: return@commitEdit null
                val before = quote.content.take(range.startIndex)
                val lifted = quote.content.subList(range.startIndex, range.endIndex + 1).toList()
                val after = quote.content.drop(range.endIndex + 1)
                val replacement =
                    buildList {
                        if (before.isNotEmpty()) add(quote.copy(content = before))
                        addAll(lifted)
                        if (after.isNotEmpty()) {
                            add(
                                TiptapBlockquote(
                                    blockId = if (before.isEmpty()) quote.blockId ?: newBlockId() else newBlockId(),
                                    content = after,
                                ),
                            )
                        }
                    }
                replaceEditorBlockWithMany(doc.blocks, quoteAddress, replacement)
            } else {
                val commonQuote = findCommonBlockquoteAncestor(leaves)
                if (commonQuote != null) {
                    val (quoteStep, quoteIndex) = commonQuote
                    val quoteAddress =
                        EditorLeafAddress(
                            steps =
                                leaves
                                    .first()
                                    .address.steps
                                    .take(quoteIndex),
                            blockIndex = quoteStep.blockIndex,
                        )
                    val quote =
                        findEditorBlock(doc.blocks, quoteAddress) as? TiptapBlockquote
                            ?: return@commitEdit null
                    replaceEditorBlockWithMany(doc.blocks, quoteAddress, quote.content)
                } else {
                    wrapBlockRangeInBlockquote(doc, range) { newBlockId() }
                }
            }
        if (newBlocks == doc.blocks) return@commitEdit null
        val newDoc = TiptapEditorDocument.fromBlocks(newBlocks)
        EditorEditOutcome(
            document = newDoc,
            selection = remapSelectionByBlockId(doc, selectionBefore, newDoc) ?: selectionBefore,
            storedMarks = null,
        )
    }
}

private fun findCommonBlockquoteAncestor(leaves: List<EditorLeafRef>): Pair<EditorBlockListStep.Blockquote, Int>? {
    val first = leaves.firstOrNull()?.address?.steps ?: return null
    for (index in first.indices.reversed()) {
        val step = first[index] as? EditorBlockListStep.Blockquote ?: continue
        val prefix = first.take(index)
        val shared =
            leaves.all { leaf ->
                val steps = leaf.address.steps
                steps.take(index) == prefix && steps.getOrNull(index) == step
            }
        if (shared) return step to index
    }
    return null
}

internal fun wrapBlockRangeInBlockquote(
    doc: TiptapEditorDocument,
    range: EditorBlockRange,
    allowEnclosingListWrap: Boolean = true,
    newBlockId: () -> String,
): List<TiptapBlock> {
    val parentLastStep = range.parentSteps.lastOrNull()
    if (
        allowEnclosingListWrap &&
        (parentLastStep is EditorBlockListStep.ListItem || parentLastStep is EditorBlockListStep.TaskItem) &&
        range.startIndex == 0
    ) {
        val outerSteps = range.parentSteps.dropLast(1)
        val enclosingListAddress =
            EditorLeafAddress(steps = outerSteps, blockIndex = parentLastStep.blockIndex)
        val enclosingList = findEditorBlock(doc.blocks, enclosingListAddress)
        val wrapped = TiptapBlockquote(blockId = newBlockId(), content = listOf(enclosingList))
        return replaceEditorBlockWithMany(doc.blocks, enclosingListAddress, listOf(wrapped))
    }
    val parentBlocks = findEditorBlockList(doc.blocks, range.parentSteps)
    val selected = parentBlocks.subList(range.startIndex, range.endIndex + 1).toList()
    val wrapped = TiptapBlockquote(blockId = newBlockId(), content = selected)
    val updated = ArrayList<TiptapBlock>(parentBlocks.size - selected.size + 1)
    for (index in 0 until range.startIndex) updated += parentBlocks[index]
    updated += wrapped
    for (index in range.endIndex + 1 until parentBlocks.size) updated += parentBlocks[index]
    return updateEditorBlockList(doc.blocks, range.parentSteps) { updated }
}

fun TiptapEditorState.toggleBulletList() = toggleList(EditorListKind.BULLET)

fun TiptapEditorState.toggleOrderedList() = toggleList(EditorListKind.ORDERED)

fun TiptapEditorState.toggleTaskList() = toggleList(EditorListKind.TASK)

/** Wraps selected sibling blocks in a list, converts the enclosing list kind, or lifts items. */
fun TiptapEditorState.toggleList(kind: EditorListKind) {
    commitEdit(EditorTrigger.STRUCTURE, EditorHistoryContext.Isolated) { doc ->
        val selectionBefore = selection
        val listSelection = selectedListItemSelection(doc, selectionBefore)
        val newBlocks =
            if (listSelection != null) {
                val listBlock = listSelection.listBlock
                val existingKind = editorListKindOf(listBlock) ?: return@commitEdit null
                if (existingKind != kind) {
                    val converted =
                        createEditorListBlock(
                            kind = kind,
                            blockId = listBlock.blockId ?: newBlockId(),
                            contents = editorListItemContents(listBlock),
                        )
                    replaceEditorBlock(doc.blocks, listSelection.listAddress) { converted }
                } else {
                    liftSelectedListItems(doc, listSelection) { newBlockId() }
                }
            } else {
                val range = findEditorBlockRange(doc, selectionBefore) ?: return@commitEdit null
                wrapBlockRangeInList(doc, range, kind, orderedStart = 1) { newBlockId() }
            }
        val newDoc = TiptapEditorDocument.fromBlocks(newBlocks)
        EditorEditOutcome(
            document = newDoc,
            selection = remapSelectionByBlockId(doc, selectionBefore, newDoc) ?: selectionBefore,
            storedMarks = null,
        )
    }
}

internal fun TiptapEditorState.toggleOrderedListStartingAt(start: Int) {
    val normalizedStart = start.coerceAtLeast(0)
    commitEdit(EditorTrigger.STRUCTURE, EditorHistoryContext.Isolated) { doc ->
        val selectionBefore = selection
        val listSelection = selectedListItemSelection(doc, selectionBefore)
        val newBlocks =
            if (listSelection != null) {
                val listBlock = listSelection.listBlock
                val existingKind = editorListKindOf(listBlock) ?: return@commitEdit null
                if (existingKind == EditorListKind.ORDERED) {
                    val flattened = editorListItemContents(listBlock).flatten()
                    replaceEditorBlockWithMany(doc.blocks, listSelection.listAddress, flattened)
                } else {
                    val converted =
                        createEditorListBlock(
                            kind = EditorListKind.ORDERED,
                            blockId = listBlock.blockId ?: newBlockId(),
                            contents = editorListItemContents(listBlock),
                        )
                    replaceEditorBlock(doc.blocks, listSelection.listAddress) { converted }
                }
            } else {
                val range = findEditorBlockRange(doc, selectionBefore) ?: return@commitEdit null
                wrapBlockRangeInList(doc, range, EditorListKind.ORDERED, orderedStart = normalizedStart) { newBlockId() }
            }
        val newDoc = TiptapEditorDocument.fromBlocks(newBlocks)
        EditorEditOutcome(
            document = newDoc,
            selection = remapSelectionByBlockId(doc, selectionBefore, newDoc) ?: selectionBefore,
            storedMarks = null,
        )
    }
}

private fun liftSelectedListItems(
    doc: TiptapEditorDocument,
    selection: EditorListItemSelection,
    newBlockId: () -> String,
): List<TiptapBlock> {
    val listBlock = selection.listBlock
    val contents = editorListItemContents(listBlock)
    val checked = editorListItemChecked(listBlock)
    val before = contents.take(selection.startItem)
    val after = contents.drop(selection.endItem + 1)
    val lifted = contents.subList(selection.startItem, selection.endItem + 1).flatten()
    val originalId = listBlock.blockId ?: return doc.blocks
    val beforeList =
        if (before.isEmpty()) {
            null
        } else {
            rebuildEditorListBlock(
                original = listBlock,
                contents = before,
                checked = checked.take(selection.startItem),
                blockId = originalId,
            )
        }
    val afterList =
        if (after.isEmpty()) {
            null
        } else {
            rebuildEditorListBlock(
                original = listBlock,
                contents = after,
                checked = checked.drop(selection.endItem + 1),
                blockId = if (beforeList == null) originalId else newBlockId(),
            )
        }
    val replacement =
        buildList {
            beforeList?.let(::add)
            addAll(lifted)
            afterList?.let(::add)
        }
    return replaceEditorBlockWithMany(doc.blocks, selection.listAddress, replacement)
}

internal fun wrapBlockRangeInList(
    doc: TiptapEditorDocument,
    range: EditorBlockRange,
    kind: EditorListKind,
    orderedStart: Int,
    newBlockId: () -> String,
): List<TiptapBlock> {
    val parentBlocks = findEditorBlockList(doc.blocks, range.parentSteps)
    val contents =
        (range.startIndex..range.endIndex).map { blockIndex ->
            when (val block = parentBlocks[blockIndex]) {
                is TiptapParagraph -> {
                    listOf(block)
                }

                is TiptapHeading -> {
                    listOf(
                        TiptapParagraph(
                            blockId = block.blockId,
                            textAlign = block.textAlign,
                            content = normalizeEditorInline(block.content),
                        ),
                    )
                }

                else -> {
                    listOf(
                        TiptapParagraph(blockId = newBlockId()),
                        block,
                    )
                }
            }
        }
    val listBlock =
        when (kind) {
            EditorListKind.ORDERED -> {
                TiptapOrderedList(
                    blockId = newBlockId(),
                    start = orderedStart,
                    type = null,
                    items = contents.map(::TiptapListItem),
                )
            }

            else -> {
                createEditorListBlock(kind, newBlockId(), contents)
            }
        }
    val updated = ArrayList<TiptapBlock>(parentBlocks.size - (range.endIndex - range.startIndex))
    for (index in 0 until range.startIndex) updated += parentBlocks[index]
    updated += listBlock
    for (index in range.endIndex + 1 until parentBlocks.size) updated += parentBlocks[index]
    return updateEditorBlockList(doc.blocks, range.parentSteps) { updated }
}

private data class EditorListItemSelection(
    val listAddress: EditorLeafAddress,
    val listBlock: TiptapBlock,
    val itemStepIndex: Int,
    val startItem: Int,
    val endItem: Int,
)

internal data class EditorBlockRange(
    val parentSteps: List<EditorBlockListStep>,
    val startIndex: Int,
    val endIndex: Int,
)

private fun selectedListItemSelection(
    doc: TiptapEditorDocument,
    selection: EditorSelection,
): EditorListItemSelection? {
    val leaves = selectedLeafRefs(doc, selection)
    if (leaves.isEmpty()) return null
    val firstSteps = leaves.first().address.steps
    val itemStepIndex = firstSteps.indexOfLast { it is EditorBlockListStep.ListItem || it is EditorBlockListStep.TaskItem }
    if (itemStepIndex < 0) return null
    val firstStep = firstSteps[itemStepIndex]
    val listAddress = EditorLeafAddress(firstSteps.take(itemStepIndex), firstStep.blockIndex)
    val listBlock = findEditorBlock(doc.blocks, listAddress)
    var startItem = Int.MAX_VALUE
    var endItem = -1
    for (leaf in leaves) {
        val steps = leaf.address.steps
        if (steps.size <= itemStepIndex) return null
        if (steps.take(itemStepIndex) != listAddress.steps) return null
        val step = steps[itemStepIndex]
        if (step.blockIndex != firstStep.blockIndex) return null
        if (step !is EditorBlockListStep.ListItem && step !is EditorBlockListStep.TaskItem) return null
        val itemIndex = editorStepItemIndex(step)
        startItem = minOf(startItem, itemIndex)
        endItem = maxOf(endItem, itemIndex)
    }
    if (endItem < startItem) return null
    return EditorListItemSelection(
        listAddress = listAddress,
        listBlock = listBlock,
        itemStepIndex = itemStepIndex,
        startItem = startItem,
        endItem = endItem,
    )
}

internal fun findEditorBlockRange(
    doc: TiptapEditorDocument,
    selection: EditorSelection,
): EditorBlockRange? {
    val leaves = selectedLeafRefs(doc, selection)
    if (leaves.isEmpty()) return null
    val first = leaves.first()
    val last = leaves.last()
    val firstSteps = first.address.steps
    val lastSteps = last.address.steps
    var common = 0
    while (common < firstSteps.size && common < lastSteps.size && firstSteps[common] == lastSteps[common]) {
        common++
    }
    if (common == firstSteps.size && common == lastSteps.size) {
        val start = minOf(first.address.blockIndex, last.address.blockIndex)
        val end = maxOf(first.address.blockIndex, last.address.blockIndex)
        return EditorBlockRange(firstSteps, start, end)
    }
    val parentSteps = firstSteps.take(common)
    val startIndex =
        if (firstSteps.size == common) first.address.blockIndex else firstSteps[common].blockIndex
    val endIndex =
        if (lastSteps.size == common) last.address.blockIndex else lastSteps[common].blockIndex
    return if (startIndex <= endIndex) {
        EditorBlockRange(parentSteps, startIndex, endIndex)
    } else {
        EditorBlockRange(parentSteps, endIndex, startIndex)
    }
}

/** True when the selection covers list or task items whose first item can be nested. */
fun TiptapEditorState.canIndentListItem(): Boolean {
    val itemSelection = selectedListItemSelection(document, selection) ?: return false
    return itemSelection.startItem > 0
}

/** True when the selection covers list or task items that can be lifted one level. */
fun TiptapEditorState.canOutdentListItem(): Boolean = selectedListItemSelection(document, selection) != null

/** Nests the selected list items under the previous sibling item. */
fun TiptapEditorState.indentListItem() {
    commitEdit(EditorTrigger.STRUCTURE, EditorHistoryContext.Isolated) { doc ->
        val selectionBefore = selection
        val selection = selectedListItemSelection(doc, selectionBefore) ?: return@commitEdit null
        if (selection.startItem <= 0) return@commitEdit null
        val listBlock = selection.listBlock
        if (selection.endItem >= editorListItemContents(listBlock).size) return@commitEdit null
        val updatedList: TiptapBlock =
            when (listBlock) {
                is TiptapBulletList -> {
                    val originalItems = listBlock.items
                    val nested =
                        TiptapBulletList(
                            blockId = newBlockId(),
                            items = originalItems.subList(selection.startItem, selection.endItem + 1),
                        )
                    val rebuilt =
                        ArrayList<TiptapListItem>(originalItems.size - (selection.endItem - selection.startItem))
                    for (index in 0 until selection.startItem - 1) rebuilt += originalItems[index]
                    val previous = originalItems[selection.startItem - 1]
                    rebuilt += TiptapListItem(previous.content + nested)
                    for (index in selection.endItem + 1 until originalItems.size) rebuilt += originalItems[index]
                    listBlock.copy(items = rebuilt)
                }

                is TiptapOrderedList -> {
                    val originalItems = listBlock.items
                    val nested =
                        TiptapOrderedList(
                            blockId = newBlockId(),
                            start = 1,
                            type = null,
                            items = originalItems.subList(selection.startItem, selection.endItem + 1),
                        )
                    val rebuilt =
                        ArrayList<TiptapListItem>(originalItems.size - (selection.endItem - selection.startItem))
                    for (index in 0 until selection.startItem - 1) rebuilt += originalItems[index]
                    val previous = originalItems[selection.startItem - 1]
                    rebuilt += TiptapListItem(previous.content + nested)
                    for (index in selection.endItem + 1 until originalItems.size) rebuilt += originalItems[index]
                    listBlock.copy(items = rebuilt)
                }

                is TiptapTaskList -> {
                    val originalItems = listBlock.items
                    val nested =
                        TiptapTaskList(
                            blockId = newBlockId(),
                            items = originalItems.subList(selection.startItem, selection.endItem + 1),
                        )
                    val rebuilt =
                        ArrayList<TiptapTaskItem>(originalItems.size - (selection.endItem - selection.startItem))
                    for (index in 0 until selection.startItem - 1) rebuilt += originalItems[index]
                    val previous = originalItems[selection.startItem - 1]
                    rebuilt +=
                        TiptapTaskItem(
                            checked = previous.checked,
                            content = previous.content + nested,
                        )
                    for (index in selection.endItem + 1 until originalItems.size) rebuilt += originalItems[index]
                    listBlock.copy(items = rebuilt)
                }

                else -> {
                    return@commitEdit null
                }
            }
        val newBlocks = replaceEditorBlock(doc.blocks, selection.listAddress) { updatedList }
        val newDoc = TiptapEditorDocument.fromBlocks(newBlocks)
        EditorEditOutcome(
            document = newDoc,
            selection = remapSelectionByBlockId(doc, selectionBefore, newDoc) ?: selectionBefore,
            storedMarks = null,
        )
    }
}

/** Lifts the selected list items to the outer level, splitting a list block if needed. */
fun TiptapEditorState.outdentListItem() {
    val selectionBefore = selection
    val doc = document
    val outcome = outdentListItemDocument(doc, selectionBefore) { newBlockId() } ?: return
    commitEdit(
        EditorTrigger.STRUCTURE,
        EditorHistoryContext.Isolated,
    ) { outcome }
}

internal fun outdentListItemDocument(
    doc: TiptapEditorDocument,
    selectionBefore: EditorSelection,
    newBlockId: () -> String,
): EditorEditOutcome? {
    val selection = selectedListItemSelection(doc, selectionBefore) ?: return null
    val steps = selection.listAddress.steps
    val outerStep = steps.lastOrNull()
    val newBlocks =
        if (
            outerStep is EditorBlockListStep.ListItem ||
            outerStep is EditorBlockListStep.TaskItem
        ) {
            outdentNestedListItems(
                doc = doc,
                selection = selection,
                outerStep = outerStep,
                newBlockId = newBlockId,
            )
        } else {
            outdentTopLevelListItems(doc, selection, newBlockId)
        }
    val newDoc = TiptapEditorDocument.fromBlocks(newBlocks)
    return EditorEditOutcome(
        document = newDoc,
        selection = remapSelectionByBlockId(doc, selectionBefore, newDoc) ?: selectionBefore,
        storedMarks = null,
    )
}

private fun outdentNestedListItems(
    doc: TiptapEditorDocument,
    selection: EditorListItemSelection,
    outerStep: EditorBlockListStep,
    newBlockId: () -> String,
): List<TiptapBlock> {
    val listBlock = selection.listBlock
    val outerListAddress =
        EditorLeafAddress(
            steps = selection.listAddress.steps.dropLast(1),
            blockIndex = outerStep.blockIndex,
        )
    val outerListBlock = findEditorBlock(doc.blocks, outerListAddress)
    val innerContents = editorListItemContents(listBlock)
    val innerChecked = editorListItemChecked(listBlock)
    val liftedContents = innerContents.subList(selection.startItem, selection.endItem + 1).toList()
    val liftedChecked = innerChecked.drop(selection.startItem).take(liftedContents.size)
    val remainingContents =
        innerContents.filterIndexed { index, _ -> index !in selection.startItem..selection.endItem }
    val remainingChecked =
        innerChecked.filterIndexed { index, _ -> index !in selection.startItem..selection.endItem }
    val updatedInnerList: TiptapBlock? =
        if (remainingContents.isEmpty()) {
            null
        } else {
            rebuildEditorListBlock(
                original = listBlock,
                contents = remainingContents,
                checked = remainingChecked,
            )
        }
    val outerItemIndex = editorStepItemIndex(outerStep)
    val outerContents = editorListItemContents(outerListBlock)
    val outerChecked = editorListItemChecked(outerListBlock)
    val outerItemContent = outerContents[outerItemIndex].toMutableList()
    val nestedListIndex = selection.listAddress.blockIndex
    if (updatedInnerList == null) {
        if (nestedListIndex in outerItemContent.indices) outerItemContent.removeAt(nestedListIndex)
    } else {
        outerItemContent[nestedListIndex] = updatedInnerList
    }
    val keptOuterContent = outerItemContent.toList()
    return when (outerListBlock) {
        is TiptapBulletList -> {
            val items = outerListBlock.items.toMutableList()
            items[outerItemIndex] = TiptapListItem(keptOuterContent)
            val liftedItems = liftedContents.map { TiptapListItem(it) }
            items.addAll(outerItemIndex + 1, liftedItems)
            replaceEditorBlock(doc.blocks, outerListAddress) { outerListBlock.copy(items = items) }
        }

        is TiptapOrderedList -> {
            val items = outerListBlock.items.toMutableList()
            items[outerItemIndex] = TiptapListItem(keptOuterContent)
            val liftedItems = liftedContents.map { TiptapListItem(it) }
            items.addAll(outerItemIndex + 1, liftedItems)
            replaceEditorBlock(doc.blocks, outerListAddress) { outerListBlock.copy(items = items) }
        }

        is TiptapTaskList -> {
            val items = outerListBlock.items.toMutableList()
            items[outerItemIndex] =
                TiptapTaskItem(checked = outerChecked[outerItemIndex], content = keptOuterContent)
            val liftedItems =
                liftedContents.mapIndexed { index, content ->
                    TiptapTaskItem(
                        checked = liftedChecked.getOrElse(index) { false },
                        content = content,
                    )
                }
            items.addAll(outerItemIndex + 1, liftedItems)
            replaceEditorBlock(doc.blocks, outerListAddress) { outerListBlock.copy(items = items) }
        }

        else -> {
            doc.blocks
        }
    }
}

private fun outdentTopLevelListItems(
    doc: TiptapEditorDocument,
    selection: EditorListItemSelection,
    newBlockId: () -> String,
): List<TiptapBlock> {
    val listBlock = selection.listBlock
    val contents = editorListItemContents(listBlock)
    val checked = editorListItemChecked(listBlock)
    val beforeItems = contents.take(selection.startItem)
    val lifted = contents.subList(selection.startItem, selection.endItem + 1).flatten()
    val afterItems = contents.drop(selection.endItem + 1)
    val beforeChecked = checked.take(selection.startItem)
    val afterChecked = checked.drop(selection.endItem + 1)
    val originalId = listBlock.blockId ?: newBlockId()
    val beforeList =
        if (beforeItems.isEmpty()) {
            null
        } else {
            rebuildEditorListBlock(
                original = listBlock,
                contents = beforeItems,
                checked = beforeChecked,
                blockId = originalId,
            )
        }
    val afterList =
        if (afterItems.isEmpty()) {
            null
        } else {
            rebuildEditorListBlock(
                original = listBlock,
                contents = afterItems,
                checked = afterChecked,
                blockId = if (beforeList == null) originalId else newBlockId(),
            )
        }
    val replacement =
        buildList {
            beforeList?.let(::add)
            addAll(lifted)
            afterList?.let(::add)
        }
    return replaceEditorBlockWithMany(doc.blocks, selection.listAddress, replacement)
}

/** Inserts a horizontal rule at the caret and moves the cursor to a following paragraph. */
fun TiptapEditorState.insertHorizontalRule() {
    insertAtomicBlock(
        trigger = EditorTrigger.STRUCTURE,
        create = { newId -> TiptapHorizontalRule(blockId = newId) },
    )
}

/** Inserts a block image at the caret and moves the cursor to a following paragraph. */
fun TiptapEditorState.insertImage(
    src: String,
    alt: String? = null,
    title: String? = null,
    width: JsonPrimitive? = null,
    height: JsonPrimitive? = null,
) {
    insertAtomicBlock(
        trigger = EditorTrigger.STRUCTURE,
        create = { newId ->
            TiptapImage(
                blockId = newId,
                src = src,
                alt = alt,
                title = title,
                width = width,
                height = height,
            )
        },
    )
}

private fun TiptapEditorState.insertAtomicBlock(
    trigger: EditorTrigger,
    create: (String) -> TiptapBlock,
) {
    val beforeSelection = selection
    commitEdit(trigger, EditorHistoryContext.Isolated) { doc ->
        val workingDoc: TiptapEditorDocument
        val caretSelection: EditorSelection
        if (beforeSelection.isCollapsed) {
            workingDoc = doc
            caretSelection = beforeSelection
        } else {
            val deleted = deleteEditorRange(doc, beforeSelection) { newBlockId() } ?: return@commitEdit null
            workingDoc = deleted.document
            caretSelection = deleted.selection
        }
        val atomic = create(newBlockId())
        val newParagraph = TiptapParagraph(blockId = newBlockId())
        if (workingDoc.lines.isEmpty()) {
            val newDoc =
                TiptapEditorDocument.fromBlocks(workingDoc.blocks + listOf(atomic, newParagraph))
            val line = newDoc.lineForBlockId(newParagraph.blockId!!) ?: return@commitEdit null
            return@commitEdit EditorEditOutcome(newDoc, EditorSelection(line.start, line.start), null)
        }
        val position = workingDoc.resolve(caretSelection.start) ?: return@commitEdit null
        val leaf = workingDoc.leafAtLine(position.lineIndex)
        val replacement: List<TiptapBlock>
        val targetParagraph: TiptapParagraph
        when (val block = leaf.block) {
            is TiptapParagraph,
            is TiptapHeading,
            -> {
                val content =
                    when (block) {
                        is TiptapParagraph -> block.content
                        is TiptapHeading -> block.content
                    }
                val (leftContent, rightContent) = splitEditorInline(content, position.offset)
                val leftBlock =
                    when (block) {
                        is TiptapParagraph -> block.copy(content = leftContent)
                        is TiptapHeading -> block.copy(content = leftContent)
                    }
                targetParagraph =
                    TiptapParagraph(
                        blockId = newParagraph.blockId!!,
                        textAlign =
                            when (block) {
                                is TiptapParagraph -> block.textAlign
                                is TiptapHeading -> block.textAlign
                            },
                        content = rightContent,
                    )
                replacement = listOf(leftBlock, atomic, targetParagraph)
            }

            is TiptapCodeBlock -> {
                targetParagraph = newParagraph
                replacement = listOf(block, atomic, targetParagraph)
            }

            else -> {
                targetParagraph = newParagraph
                replacement = listOf(block, atomic, targetParagraph)
            }
        }
        val newBlocks = replaceEditorBlockWithMany(workingDoc.blocks, leaf.address, replacement)
        val newDoc = TiptapEditorDocument.fromBlocks(newBlocks)
        val line = newDoc.lineForBlockId(targetParagraph.blockId!!) ?: return@commitEdit null
        EditorEditOutcome(newDoc, EditorSelection(line.start, line.start), null)
    }
}

/** Sets the checked state of the task item containing the selection. */
fun TiptapEditorState.setTaskItemChecked(checked: Boolean) {
    val doc = document
    val lineIndex = doc.resolve(selection.start)?.lineIndex ?: return
    setTaskItemCheckedAt(lineIndex, checked)
}

/** Toggles the checked state of the task item containing the selection. */
fun TiptapEditorState.toggleTaskItemChecked() {
    val doc = document
    val lineIndex = doc.resolve(selection.start)?.lineIndex ?: return
    toggleTaskItemCheckedAt(lineIndex)
}

/** Sets the checked state of the task item containing [lineIndex]. */
fun TiptapEditorState.setTaskItemCheckedAt(
    lineIndex: Int,
    checked: Boolean,
) {
    val doc = document
    if (lineIndex !in doc.lines.indices) return
    val leaf = doc.leafAtLine(lineIndex)
    val steps = leaf.address.steps
    val stepIndex = steps.indexOfLast { it is EditorBlockListStep.TaskItem }
    if (stepIndex < 0) return
    val step = steps[stepIndex] as EditorBlockListStep.TaskItem
    val listAddress = EditorLeafAddress(steps.take(stepIndex), step.blockIndex)
    val taskList = findEditorBlock(doc.blocks, listAddress) as? TiptapTaskList ?: return
    val current = taskList.items.getOrNull(step.itemIndex) ?: return
    if (current.checked == checked) return
    val updatedItems = taskList.items.toMutableList()
    updatedItems[step.itemIndex] = current.copy(checked = checked)
    val newDoc =
        TiptapEditorDocument.fromBlocks(
            replaceEditorBlock(doc.blocks, listAddress) { taskList.copy(items = updatedItems) },
        )
    val beforeSelection = selection
    commitEdit(EditorTrigger.STRUCTURE, EditorHistoryContext.Isolated) { _ ->
        EditorEditOutcome(
            document = newDoc,
            selection = beforeSelection,
            storedMarks = null,
        )
    }
}

/** Toggles the checked state of the task item containing [lineIndex]. */
fun TiptapEditorState.toggleTaskItemCheckedAt(lineIndex: Int) {
    val doc = document
    if (lineIndex !in doc.lines.indices) return
    val leaf = doc.leafAtLine(lineIndex)
    val steps = leaf.address.steps
    val stepIndex = steps.indexOfLast { it is EditorBlockListStep.TaskItem }
    if (stepIndex < 0) return
    val step = steps[stepIndex] as EditorBlockListStep.TaskItem
    val listAddress = EditorLeafAddress(steps.take(stepIndex), step.blockIndex)
    val taskList = findEditorBlock(doc.blocks, listAddress) as? TiptapTaskList ?: return
    val current = taskList.items.getOrNull(step.itemIndex) ?: return
    setTaskItemCheckedAt(lineIndex, !current.checked)
}

private fun TiptapEditorState.withLeadingParagraphIfNeeded(
    leaf: EditorLeafRef,
    original: TiptapBlock,
    replacement: TiptapBlock,
): List<TiptapBlock> {
    val lastStep = leaf.address.steps.lastOrNull()
    val firstInListItem =
        leaf.address.blockIndex == 0 &&
            (lastStep is EditorBlockListStep.ListItem || lastStep is EditorBlockListStep.TaskItem)
    return if (firstInListItem && original is TiptapParagraph && replacement !is TiptapParagraph) {
        listOf(TiptapParagraph(blockId = newBlockId()), replacement)
    } else {
        listOf(replacement)
    }
}

private data class SelectedBlockUpdate(
    val blocks: List<TiptapBlock>,
    val changed: Boolean,
    val structureChanged: Boolean,
)

private fun applySelectedTextBlockReplacements(
    doc: TiptapEditorDocument,
    selection: EditorSelection,
    transform: (EditorLeafRef, TiptapBlock) -> List<TiptapBlock>?,
): SelectedBlockUpdate {
    // Reverse document order keeps earlier block addresses valid while replacements change counts.
    val leaves = selectedLeafRefs(doc, selection).asReversed()
    var blocks = doc.blocks
    var changed = false
    var structureChanged = false
    for (leaf in leaves) {
        val replacement = transform(leaf, leaf.block) ?: continue
        if (replacement.isEmpty()) continue
        if (replacement.size == 1 && replacement.single() == leaf.block) continue
        if (replacement.size == 1) {
            blocks = replaceEditorBlock(blocks, leaf.address) { replacement.single() }
        } else {
            structureChanged = true
            blocks = replaceEditorBlockWithMany(blocks, leaf.address, replacement)
        }
        changed = true
    }
    return SelectedBlockUpdate(
        blocks = blocks,
        changed = changed,
        structureChanged = structureChanged,
    )
}

private fun TiptapEditorState.updateSelectedTextBlocksMulti(
    trigger: EditorTrigger,
    transform: (EditorLeafRef, TiptapBlock) -> List<TiptapBlock>?,
): Boolean =
    commitEdit(trigger, EditorHistoryContext.Isolated) { doc ->
        val selectionBefore = selection
        val update = applySelectedTextBlockReplacements(doc, selectionBefore, transform)
        if (!update.changed) {
            null
        } else {
            val newDoc = TiptapEditorDocument.fromBlocks(update.blocks)
            val mapped =
                if (update.structureChanged) {
                    remapSelectionByBlockId(doc, selectionBefore, newDoc) ?: selectionBefore
                } else {
                    selectionBefore
                }
            EditorEditOutcome(
                document = newDoc,
                selection = mapped,
                storedMarks = null,
            )
        }
    }

private fun TiptapEditorState.updateSelectedTextBlocks(
    trigger: EditorTrigger,
    transform: (EditorLeafRef, TiptapBlock) -> TiptapBlock?,
): Boolean =
    updateSelectedTextBlocksMulti(trigger) { leaf, block ->
        transform(leaf, block)?.let { listOf(it) }
    }

internal fun selectedLeafRefs(
    doc: TiptapEditorDocument,
    selection: EditorSelection,
): List<EditorLeafRef> {
    if (doc.lines.isEmpty()) return emptyList()
    val resolved = doc.resolveSelection(selection) ?: return emptyList()
    val endLine = effectiveEndLineIndex(resolved)
    return (resolved.start.lineIndex..endLine).map(doc::leafAtLine)
}

private fun effectiveEndLineIndex(resolved: ResolvedSelection): Int {
    val startLine = resolved.start.lineIndex
    val endLine = resolved.end.lineIndex
    return if (resolved.end.offset == 0 && endLine > startLine) endLine - 1 else endLine
}

internal fun remapSelectionByBlockId(
    oldDoc: TiptapEditorDocument,
    oldSelection: EditorSelection,
    newDoc: TiptapEditorDocument,
): EditorSelection? {
    val anchorPos = oldDoc.resolve(oldSelection.anchor) ?: return null
    val focusPos = oldDoc.resolve(oldSelection.focus) ?: return null
    val oldAnchorLine = oldDoc.lines[anchorPos.lineIndex]
    val oldFocusLine = oldDoc.lines[focusPos.lineIndex]
    val newAnchorLine = newDoc.lineForBlockId(oldAnchorLine.blockId) ?: return null
    val newFocusLine = newDoc.lineForBlockId(oldFocusLine.blockId) ?: return null
    val anchor = newAnchorLine.start + anchorPos.offset.coerceIn(0, newAnchorLine.length)
    val focus = newFocusLine.start + focusPos.offset.coerceIn(0, newFocusLine.length)
    return EditorSelection(anchor, focus)
}

internal fun editorListKindOf(block: TiptapBlock): EditorListKind? =
    when (block) {
        is TiptapBulletList -> EditorListKind.BULLET
        is TiptapOrderedList -> EditorListKind.ORDERED
        is TiptapTaskList -> EditorListKind.TASK
        else -> null
    }

internal fun editorStepItemIndex(step: EditorBlockListStep): Int =
    when (step) {
        is EditorBlockListStep.ListItem -> step.itemIndex
        is EditorBlockListStep.TaskItem -> step.itemIndex
        is EditorBlockListStep.Blockquote -> throw TiptapEditorException("Expected a list item step")
    }

internal fun editorListItemContents(list: TiptapBlock): List<List<TiptapBlock>> =
    when (list) {
        is TiptapBulletList -> list.items.map { it.content }
        is TiptapOrderedList -> list.items.map { it.content }
        is TiptapTaskList -> list.items.map { it.content }
        else -> emptyList()
    }

private fun editorListItemChecked(list: TiptapBlock): List<Boolean> =
    when (list) {
        is TiptapTaskList -> list.items.map { it.checked }
        else -> emptyList()
    }

private fun rebuildEditorListBlock(
    original: TiptapBlock,
    contents: List<List<TiptapBlock>>,
    checked: List<Boolean>,
    blockId: String = original.blockId ?: throw TiptapEditorException("List block requires a blockId"),
): TiptapBlock =
    when (original) {
        is TiptapBulletList -> {
            TiptapBulletList(blockId = blockId, items = contents.map(::TiptapListItem))
        }

        is TiptapOrderedList -> {
            TiptapOrderedList(
                blockId = blockId,
                start = original.start,
                type = original.type,
                items = contents.map(::TiptapListItem),
            )
        }

        is TiptapTaskList -> {
            TiptapTaskList(
                blockId = blockId,
                items =
                    contents.mapIndexed { index, content ->
                        TiptapTaskItem(checked = checked.getOrElse(index) { false }, content = content)
                    },
            )
        }

        else -> {
            throw TiptapEditorException("Expected a list block")
        }
    }

private fun createEditorListBlock(
    kind: EditorListKind,
    blockId: String,
    contents: List<List<TiptapBlock>>,
): TiptapBlock =
    when (kind) {
        EditorListKind.BULLET -> {
            TiptapBulletList(blockId = blockId, items = contents.map(::TiptapListItem))
        }

        EditorListKind.ORDERED -> {
            TiptapOrderedList(
                blockId = blockId,
                start = 1,
                type = null,
                items = contents.map(::TiptapListItem),
            )
        }

        EditorListKind.TASK -> {
            TiptapTaskList(
                blockId = blockId,
                items = contents.map { content -> TiptapTaskItem(checked = false, content = content) },
            )
        }
    }

private fun requireEditorHeadingLevel(level: Int) {
    if (level !in 1..6) {
        throw TiptapEditorException("Heading level must be between 1 and 6, was $level")
    }
}
