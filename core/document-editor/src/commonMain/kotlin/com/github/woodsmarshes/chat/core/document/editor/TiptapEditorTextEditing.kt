package com.github.woodsmarshes.chat.core.document.editor

import com.github.woodsmarshes.chat.core.document.TiptapBlock
import com.github.woodsmarshes.chat.core.document.TiptapBlockquote
import com.github.woodsmarshes.chat.core.document.TiptapBulletList
import com.github.woodsmarshes.chat.core.document.TiptapCodeBlock
import com.github.woodsmarshes.chat.core.document.TiptapHardBreak
import com.github.woodsmarshes.chat.core.document.TiptapHeading
import com.github.woodsmarshes.chat.core.document.TiptapHorizontalRule
import com.github.woodsmarshes.chat.core.document.TiptapImage
import com.github.woodsmarshes.chat.core.document.TiptapInline
import com.github.woodsmarshes.chat.core.document.TiptapListItem
import com.github.woodsmarshes.chat.core.document.TiptapMark
import com.github.woodsmarshes.chat.core.document.TiptapOrderedList
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapTaskItem
import com.github.woodsmarshes.chat.core.document.TiptapTaskList
import com.github.woodsmarshes.chat.core.document.TiptapText

/** Inserts text at the selection, splitting blocks for embedded line feeds. */
fun TiptapEditorState.insertText(text: String) {
    if (text.isEmpty()) return
    val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
    if ('\n' in normalized) {
        runGroupedTransaction(EditorTrigger.TEXT_INPUT) {
            val parts = normalized.split('\n')
            parts.forEachIndexed { index, part ->
                if (part.isNotEmpty()) insertSingleLineText(part)
                if (index < parts.lastIndex) insertLineBreakInternal()
            }
        }
        return
    }
    val selectionBefore = selection
    insertSingleLineText(normalized)
    if (selectionBefore.isCollapsed) {
        applyEditorInputRules(
            insertedAt = selectionBefore.focus,
            insertedText = normalized,
        )
    }
}

/**
 * Inserts literal text at the selection as one undo group without input rules or auto-links.
 *
 * [caretOffset] is relative to the inserted text; when null the caret lands after the insertion.
 */
fun TiptapEditorState.insertLiteralText(
    text: String,
    caretOffset: Int? = null,
) {
    if (text.isEmpty()) return
    val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
    val start = selection.start
    runGroupedTransaction(EditorTrigger.TEXT_INPUT) {
        val parts = normalized.split('\n')
        parts.forEachIndexed { index, part ->
            if (part.isNotEmpty()) insertSingleLineText(part)
            if (index < parts.lastIndex) insertLineBreakInternal()
        }
        if (caretOffset != null) {
            val caret = (start + caretOffset).coerceIn(0, length)
            setSelection(EditorSelection(caret, caret))
        }
    }
}

/** Inserts plain clipboard text as one undo group; line feeds create new blocks. */
fun TiptapEditorState.pasteText(text: String) {
    if (text.isEmpty()) return
    val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
    val selectionBefore = selection
    val parts = normalized.split('\n')
    runGroupedTransaction(EditorTrigger.PASTE, label = "paste") {
        parts.forEachIndexed { index, part ->
            if (part.isNotEmpty()) insertSingleLineText(part)
            if (index < parts.lastIndex) insertLineBreakInternal()
        }
    }
    if (selectionBefore.isCollapsed && parts.size == 1) {
        applyEditorAutoLink(
            insertedAt = selectionBefore.focus,
            insertedText = normalized,
        )
    }
}

private fun TiptapEditorState.insertSingleLineText(text: String) {
    if (text.isEmpty()) return
    val beforeSelection = selection
    val insertionMarks = activeMarks
    val historyContext =
        if (beforeSelection.isCollapsed) {
            EditorHistoryContext.Typing(
                beforeCaret = beforeSelection.focus,
                afterCaret = beforeSelection.focus + text.length,
                addedLength = text.length,
            )
        } else {
            EditorHistoryContext.Isolated
        }
    commitEdit(EditorTrigger.TEXT_INPUT, historyContext) { doc ->
        val workingDoc: TiptapEditorDocument
        val workingSelection: EditorSelection
        if (beforeSelection.isCollapsed) {
            workingDoc = doc
            workingSelection = beforeSelection
        } else {
            val deleted = deleteEditorRange(doc, beforeSelection) { newBlockId() } ?: return@commitEdit null
            workingDoc = deleted.document
            workingSelection = deleted.selection
        }
        if (workingDoc.lines.isEmpty()) {
            val paragraph =
                TiptapParagraph(
                    blockId = newBlockId(),
                    content =
                        normalizeEditorInline(
                            listOf(TiptapText(text, insertionMarks)),
                        ),
                )
            val newDoc = TiptapEditorDocument.fromBlocks(workingDoc.blocks + paragraph)
            val line = newDoc.lineForBlockId(paragraph.blockId!!) ?: return@commitEdit null
            val caret = line.start + text.length
            return@commitEdit EditorEditOutcome(newDoc, EditorSelection(caret, caret), null)
        }
        val position = workingDoc.resolve(workingSelection.start) ?: return@commitEdit null
        val leaf = workingDoc.leafAtLine(position.lineIndex)
        val newBlock = insertTextIntoLeaf(leaf.block, position.offset, text, insertionMarks)
        val newBlocks = replaceEditorBlock(workingDoc.blocks, leaf.address) { newBlock }
        val newDoc = workingDoc.replaceLeafBlock(newBlocks, position.lineIndex, newBlock)
        val newLine = newDoc.lineForBlockId(leaf.line.blockId) ?: return@commitEdit null
        val newOffset = (position.offset + text.length).coerceIn(0, newLine.length)
        val caret = newLine.start + newOffset
        EditorEditOutcome(newDoc, EditorSelection(caret, caret), null)
    }
}

/** Inserts a paragraph split (Enter). Auto-links a URL ending the line first, then splits. */
fun TiptapEditorState.insertLineBreak() {
    if (applyEditorInputRulesForEnter()) return
    if (selection.isCollapsed) {
        applyEditorAutoLink(
            insertedAt = selection.focus,
            insertedText = "\n",
        )
    }
    insertLineBreakInternal()
}

private fun TiptapEditorState.insertLineBreakInternal() {
    val beforeSelection = selection
    val marksToKeep = marksToKeepAfterSplit(beforeSelection)
    commitEdit(EditorTrigger.LINE_BREAK, EditorHistoryContext.Isolated) { doc ->
        insertEditorLineBreak(doc, beforeSelection, marksToKeep) { newBlockId() }
    }
}

/** Inserts a hard break (Shift+Enter / Mod-Enter), or exits a code block. */
fun TiptapEditorState.insertHardBreak() {
    val beforeSelection = selection
    val marks = activeMarks
    commitEdit(EditorTrigger.LINE_BREAK, EditorHistoryContext.Isolated) { doc ->
        insertEditorHardBreak(doc, beforeSelection, marks) { newBlockId() }
    }
}

/** Deletes the non-collapsed selection, merging boundary blocks when needed. */
fun TiptapEditorState.deleteSelection() {
    val beforeSelection = selection
    if (beforeSelection.isCollapsed) return
    commitEdit(EditorTrigger.DELETE, EditorHistoryContext.Isolated) { doc ->
        deleteEditorRange(doc, beforeSelection) { newBlockId() }
    }
}

/** Deletes the character or selected range before the caret. */
fun TiptapEditorState.deleteBackward() {
    val beforeSelection = selection
    if (!beforeSelection.isCollapsed) {
        deleteSelection()
        return
    }
    val doc = document
    if (doc.lines.isEmpty()) {
        deleteBoundaryAtom(doc, leading = true, beforeSelection = beforeSelection) { newBlockId() }
        return
    }
    val position = doc.resolve(beforeSelection.focus) ?: return
    val line = doc.lines[position.lineIndex]
    if (position.offset > 0) {
        val boundary = previousCodePointBoundary(line.text, position.offset)
        val newCaret = beforeSelection.focus - (position.offset - boundary)
        val leaf = doc.leafAtLine(position.lineIndex)
        val newBlock = eraseLeafRange(leaf.block, boundary, position.offset)
        val newBlocks = replaceEditorBlock(doc.blocks, leaf.address) { newBlock }
        val newDoc = doc.replaceLeafBlock(newBlocks, position.lineIndex, newBlock)
        commitEdit(
            EditorTrigger.DELETE,
            EditorHistoryContext.Deleting(beforeSelection.focus, newCaret, forward = false),
        ) {
            EditorEditOutcome(newDoc, EditorSelection(newCaret, newCaret), null)
        }
        return
    }
    val leaf = doc.leafAtLine(position.lineIndex)
    val lastStep = leaf.address.steps.lastOrNull()
    if (leaf.block is TiptapCodeBlock) {
        val codeBlock = leaf.block
        val isFirstDocumentBlock =
            leaf.address.steps.isEmpty() && leaf.address.blockIndex == 0
        if (codeBlock.text.isEmpty() || isFirstDocumentBlock) {
            val paragraph =
                TiptapParagraph(
                    blockId = codeBlock.blockId,
                    content = inlineFromPlainText(codeBlock.text),
                )
            val newBlocks = replaceEditorBlock(doc.blocks, leaf.address) { paragraph }
            val newDoc = TiptapEditorDocument.fromBlocks(newBlocks)
            val line = newDoc.lineForBlockId(codeBlock.blockId ?: return) ?: return
            val caret = (line.start + position.offset).coerceIn(line.start, line.end)
            commitEdit(
                EditorTrigger.DELETE,
                EditorHistoryContext.Deleting(beforeSelection.focus, caret, forward = false),
            ) {
                EditorEditOutcome(newDoc, EditorSelection(caret, caret), null)
            }
            return
        }
        if (position.lineIndex > 0) {
            val previousLeaf = doc.leafAtLine(position.lineIndex - 1)
            val previousContent = editableInlineContent(previousLeaf.block)
            if (previousContent != null) {
                val mergedContent =
                    normalizeEditorInline(previousContent + inlineFromPlainText(codeBlock.text))
                val newPrevious =
                    when (val previousBlock = previousLeaf.block) {
                        is TiptapParagraph -> previousBlock.copy(content = mergedContent)
                        is TiptapHeading -> previousBlock.copy(content = mergedContent)
                        else -> return
                    }
                var blocks = replaceEditorBlock(doc.blocks, previousLeaf.address) { newPrevious }
                blocks = removeEditorBlocks(blocks, setOf(leaf.address)) { newBlockId() }
                val newDoc = TiptapEditorDocument.fromBlocks(blocks)
                val line = newDoc.lineForBlockId(previousLeaf.line.blockId) ?: return
                val caret = (line.start + previousLeaf.line.length).coerceIn(line.start, line.end)
                commitEdit(
                    EditorTrigger.DELETE,
                    EditorHistoryContext.Deleting(beforeSelection.focus, caret, forward = false),
                ) {
                    EditorEditOutcome(newDoc, EditorSelection(caret, caret), null)
                }
                return
            }
        }
    }
    if (lastStep is EditorBlockListStep.Blockquote) {
        val outcome = liftBlockquoteChild(doc, leaf) { newBlockId() }
        if (outcome != null) {
            commitEdit(
                EditorTrigger.DELETE,
                EditorHistoryContext.Deleting(beforeSelection.focus, outcome.selection.focus, forward = false),
            ) { outcome }
            return
        }
    }
    if (
        (lastStep is EditorBlockListStep.ListItem || lastStep is EditorBlockListStep.TaskItem) &&
        leaf.address.blockIndex == 0
    ) {
        val outcome = outdentListItemDocument(doc, beforeSelection) { newBlockId() }
        if (outcome != null) {
            commitEdit(
                EditorTrigger.DELETE,
                EditorHistoryContext.Deleting(beforeSelection.focus, outcome.selection.focus, forward = false),
            ) { outcome }
            return
        }
    }
    if (leaf.address.steps.isEmpty()) {
        val merged = mergeTopLevelTextblockIntoPreviousBlockquote(doc, leaf)
        if (merged != null) {
            commitEdit(
                EditorTrigger.DELETE,
                EditorHistoryContext.Deleting(beforeSelection.focus, merged.selection.focus, forward = false),
            ) { merged }
            return
        }
    }
    if (position.lineIndex == 0) {
        deleteBoundaryAtom(doc, leading = true, beforeSelection = beforeSelection) { newBlockId() }
        return
    }
    val previousLine = doc.lines[position.lineIndex - 1]
    val currentLine = line
    val range = EditorSelection(previousLine.end, currentLine.start)
    val newCaret = previousLine.end
    commitEdit(
        EditorTrigger.DELETE,
        EditorHistoryContext.Deleting(beforeSelection.focus, newCaret, forward = false),
    ) { workingDoc ->
        deleteEditorRange(workingDoc, range) { newBlockId() }
    }
}

private fun TiptapEditorState.marksToKeepAfterSplit(selectionBefore: EditorSelection): List<TiptapMark>? {
    val doc = document
    val stored = snapshot.storedMarks
    if (stored != null) return canonicalEditorMarks(stored)
    val start = doc.resolve(selectionBefore.start) ?: return null
    val end = doc.resolve(selectionBefore.end) ?: return null
    // ProseMirror splitBlock/splitListItem: storedMarks || ($to.parentOffset && $from.marks()).
    if (selectionBefore.isCollapsed) {
        if (start.offset <= 0) return null
    } else if (end.offset <= 0) {
        return null
    }
    val leaf = doc.leafAtLine(start.lineIndex)
    val content =
        when (val block = leaf.block) {
            is TiptapParagraph -> block.content
            is TiptapHeading -> block.content
            else -> return null
        }
    if (content.isEmpty()) return emptyList()
    return canonicalEditorMarks(editorMarksAtCursor(content, if (selectionBefore.isCollapsed) start.offset else start.offset))
}

/** Deletes the character or selected range after the caret. */
fun TiptapEditorState.deleteForward() {
    val beforeSelection = selection
    if (!beforeSelection.isCollapsed) {
        deleteSelection()
        return
    }
    val doc = document
    if (doc.lines.isEmpty()) {
        deleteBoundaryAtom(doc, leading = false, beforeSelection = beforeSelection) { newBlockId() }
        return
    }
    val position = doc.resolve(beforeSelection.focus) ?: return
    val line = doc.lines[position.lineIndex]
    if (position.offset < line.length) {
        val boundary = nextCodePointBoundary(line.text, position.offset)
        val leaf = doc.leafAtLine(position.lineIndex)
        val newBlock = eraseLeafRange(leaf.block, position.offset, boundary)
        val newBlocks = replaceEditorBlock(doc.blocks, leaf.address) { newBlock }
        val newDoc = doc.replaceLeafBlock(newBlocks, position.lineIndex, newBlock)
        val caret = beforeSelection.focus
        commitEdit(
            EditorTrigger.DELETE,
            EditorHistoryContext.Deleting(caret, caret, forward = true),
        ) {
            EditorEditOutcome(newDoc, EditorSelection(caret, caret), null)
        }
        return
    }
    if (position.lineIndex >= doc.lines.lastIndex) {
        deleteBoundaryAtom(doc, leading = false, beforeSelection = beforeSelection) { newBlockId() }
        return
    }
    val leaf = doc.leafAtLine(position.lineIndex)
    val nextLeaf = doc.leafAtLine(position.lineIndex + 1)
    val listMerge = mergeNextListItemIntoCurrentItem(doc, leaf, position.offset)
    if (listMerge != null) {
        commitEdit(
            EditorTrigger.DELETE,
            EditorHistoryContext.Deleting(beforeSelection.focus, listMerge.selection.focus, forward = true),
        ) { listMerge }
        return
    }
    if (deeperContainerBoundaryIsMultipart(doc, leaf, nextLeaf)) return
    val nextLine = doc.lines[position.lineIndex + 1]
    val range = EditorSelection(line.end, nextLine.start)
    val newCaret = line.end
    commitEdit(
        EditorTrigger.DELETE,
        EditorHistoryContext.Deleting(beforeSelection.focus, newCaret, forward = true),
    ) { workingDoc ->
        deleteEditorRange(workingDoc, range) { newBlockId() }
    }
}

private fun liftBlockquoteChild(
    doc: TiptapEditorDocument,
    leaf: EditorLeafRef,
    newBlockId: () -> String,
): EditorEditOutcome? {
    val step = leaf.address.steps.lastOrNull() as? EditorBlockListStep.Blockquote ?: return null
    val outerSteps = leaf.address.steps.dropLast(1)
    val quoteAddress = EditorLeafAddress(steps = outerSteps, blockIndex = step.blockIndex)
    val quote = findEditorBlock(doc.blocks, quoteAddress) as? TiptapBlockquote ?: return null
    val child = quote.content.getOrNull(leaf.address.blockIndex) ?: return null
    val before = quote.content.take(leaf.address.blockIndex)
    val after = quote.content.drop(leaf.address.blockIndex + 1)
    val replacement =
        buildList {
            if (before.isNotEmpty()) add(quote.copy(content = before))
            add(child)
            if (after.isNotEmpty()) {
                add(
                    TiptapBlockquote(
                        blockId = if (before.isEmpty()) quote.blockId ?: newBlockId() else newBlockId(),
                        content = after,
                    ),
                )
            }
        }
    val newBlocks = replaceEditorBlockWithMany(doc.blocks, quoteAddress, replacement)
    val newDoc = TiptapEditorDocument.fromBlocks(newBlocks)
    val line = newDoc.lineForBlockId(leaf.line.blockId) ?: return null
    return EditorEditOutcome(newDoc, EditorSelection(line.start, line.start), null)
}

private fun mergeTopLevelTextblockIntoPreviousBlockquote(
    doc: TiptapEditorDocument,
    leaf: EditorLeafRef,
): EditorEditOutcome? {
    if (leaf.address.steps.isNotEmpty()) return null
    val index = leaf.address.blockIndex
    if (index <= 0) return null
    val currentContent = editableInlineContent(leaf.block) ?: return null
    val previousQuote = doc.blocks.getOrNull(index - 1) as? TiptapBlockquote ?: return null
    val previousChild = previousQuote.content.lastOrNull() ?: return null
    val mergedChild: TiptapBlock =
        when (previousChild) {
            is TiptapParagraph -> {
                previousChild.copy(content = normalizeEditorInline(previousChild.content + currentContent))
            }

            is TiptapHeading -> {
                previousChild.copy(content = normalizeEditorInline(previousChild.content + currentContent))
            }

            else -> {
                return null
            }
        }
    val updatedQuote = previousQuote.copy(content = previousQuote.content.dropLast(1) + mergedChild)
    val newBlocks = doc.blocks.toMutableList()
    newBlocks[index - 1] = updatedQuote
    newBlocks.removeAt(index)
    val newDoc = TiptapEditorDocument.fromBlocks(newBlocks)
    val line = newDoc.lineForBlockId(previousChild.blockId ?: return null) ?: return null
    return EditorEditOutcome(newDoc, EditorSelection(line.end, line.end), null)
}

private fun editableInlineContent(block: TiptapBlock): List<TiptapInline>? =
    when (block) {
        is TiptapParagraph -> block.content
        is TiptapHeading -> block.content
        else -> null
    }

private fun mergeNextListItemIntoCurrentItem(
    doc: TiptapEditorDocument,
    leaf: EditorLeafRef,
    caretOffset: Int,
): EditorEditOutcome? {
    val currentContent = editableInlineContent(leaf.block) ?: return null
    val itemStepIndex =
        leaf.address.steps.indexOfLast { it is EditorBlockListStep.ListItem || it is EditorBlockListStep.TaskItem }
    if (itemStepIndex < 0) return null
    val itemStep = leaf.address.steps[itemStepIndex]
    val listAddress = EditorLeafAddress(leaf.address.steps.take(itemStepIndex), itemStep.blockIndex)
    val listBlock = findEditorBlock(doc.blocks, listAddress)
    val contents = editorListItemContents(listBlock)
    val itemIndex = editorStepItemIndex(itemStep)
    if (itemIndex !in contents.indices) return null
    val currentItemContent = contents[itemIndex]
    if (leaf.address.blockIndex != currentItemContent.lastIndex) return null
    val nextItemContent = contents.getOrNull(itemIndex + 1) ?: return null
    val nextFirst = nextItemContent.firstOrNull() ?: return null
    val nextInline = editableInlineContent(nextFirst) ?: return null
    val mergedInline = normalizeEditorInline(currentContent + nextInline)
    val mergedBlock: TiptapBlock =
        when (val block = leaf.block) {
            is TiptapParagraph -> block.copy(content = mergedInline)
            is TiptapHeading -> block.copy(content = mergedInline)
            else -> return null
        }
    val remainingNextBlocks = nextItemContent.drop(1)
    val updatedList: TiptapBlock =
        when (listBlock) {
            is TiptapBulletList -> {
                val items = listBlock.items.toMutableList()
                items.removeAt(itemIndex + 1)
                val current = items[itemIndex]
                val updatedContent =
                    current.content.toMutableList().apply {
                        set(leaf.address.blockIndex, mergedBlock)
                        addAll(remainingNextBlocks)
                    }
                items[itemIndex] = TiptapListItem(updatedContent)
                listBlock.copy(items = items)
            }

            is TiptapOrderedList -> {
                val items = listBlock.items.toMutableList()
                items.removeAt(itemIndex + 1)
                val current = items[itemIndex]
                val updatedContent =
                    current.content.toMutableList().apply {
                        set(leaf.address.blockIndex, mergedBlock)
                        addAll(remainingNextBlocks)
                    }
                items[itemIndex] = TiptapListItem(updatedContent)
                listBlock.copy(items = items)
            }

            is TiptapTaskList -> {
                val items = listBlock.items.toMutableList()
                items.removeAt(itemIndex + 1)
                val current = items[itemIndex]
                val updatedContent =
                    current.content.toMutableList().apply {
                        set(leaf.address.blockIndex, mergedBlock)
                        addAll(remainingNextBlocks)
                    }
                items[itemIndex] = TiptapTaskItem(checked = current.checked, content = updatedContent)
                listBlock.copy(items = items)
            }

            else -> {
                return null
            }
        }
    val newBlocks = replaceEditorBlock(doc.blocks, listAddress) { updatedList }
    val newDoc = TiptapEditorDocument.fromBlocks(newBlocks)
    val line = newDoc.lineForBlockId(leaf.line.blockId) ?: return null
    val caret = (line.start + caretOffset).coerceIn(line.start, line.end)
    return EditorEditOutcome(newDoc, EditorSelection(caret, caret), null)
}

private fun deeperContainerBoundaryIsMultipart(
    doc: TiptapEditorDocument,
    leaf: EditorLeafRef,
    nextLeaf: EditorLeafRef,
): Boolean {
    // Only a forward delete can enter a following sibling container; keep its structure when the
    // container holds more than one block chain instead of flattening its first leaf.
    val currentSteps = leaf.address.steps
    val nextSteps = nextLeaf.address.steps
    if (nextSteps.size <= currentSteps.size) return false
    if (nextSteps.take(currentSteps.size) != currentSteps) return false
    val nextStep = nextSteps[currentSteps.size]
    val container = findEditorBlock(doc.blocks, EditorLeafAddress(currentSteps, nextStep.blockIndex))
    return !isSingleChainContainer(container)
}

private fun isSingleChainContainer(block: TiptapBlock): Boolean =
    when (block) {
        is TiptapParagraph,
        is TiptapHeading,
        is TiptapCodeBlock,
        is TiptapImage,
        is TiptapHorizontalRule,
        -> {
            true
        }

        is TiptapBlockquote -> {
            block.content.size == 1 && isSingleChainContainer(block.content.single())
        }

        is TiptapBulletList -> {
            block.items.size == 1 &&
                block.items
                    .single()
                    .content.size == 1 &&
                isSingleChainContainer(
                    block.items
                        .single()
                        .content
                        .single(),
                )
        }

        is TiptapOrderedList -> {
            block.items.size == 1 &&
                block.items
                    .single()
                    .content.size == 1 &&
                isSingleChainContainer(
                    block.items
                        .single()
                        .content
                        .single(),
                )
        }

        is TiptapTaskList -> {
            block.items.size == 1 &&
                block.items
                    .single()
                    .content.size == 1 &&
                isSingleChainContainer(
                    block.items
                        .single()
                        .content
                        .single(),
                )
        }
    }

/** Deletes from the caret to the previous word boundary. */
fun TiptapEditorState.deleteWordBackward() {
    val beforeSelection = selection
    if (!beforeSelection.isCollapsed) {
        deleteSelection()
        return
    }
    val doc = document
    val position = doc.resolve(beforeSelection.focus) ?: return
    val target = wordBoundaryLeft(doc, position)
    if (target >= beforeSelection.focus) return
    val range = EditorSelection(target, beforeSelection.focus)
    commitEdit(
        EditorTrigger.DELETE,
        EditorHistoryContext.Deleting(beforeSelection.focus, target, forward = false),
    ) { workingDoc ->
        deleteEditorRange(workingDoc, range) { newBlockId() }
    }
}

/** Deletes from the caret to the start of its line. */
fun TiptapEditorState.deleteToLineStart() {
    val beforeSelection = selection
    if (!beforeSelection.isCollapsed) {
        deleteSelection()
        return
    }
    val doc = document
    val position = doc.resolve(beforeSelection.focus) ?: return
    if (position.offset == 0) return
    val line = doc.lines[position.lineIndex]
    val range = EditorSelection(line.start, beforeSelection.focus)
    commitEdit(
        EditorTrigger.DELETE,
        EditorHistoryContext.Deleting(beforeSelection.focus, line.start, forward = false),
    ) { workingDoc ->
        deleteEditorRange(workingDoc, range) { newBlockId() }
    }
}

/** Deletes from the caret to the end of its line. */
fun TiptapEditorState.deleteToLineEnd() {
    val beforeSelection = selection
    if (!beforeSelection.isCollapsed) {
        deleteSelection()
        return
    }
    val doc = document
    val position = doc.resolve(beforeSelection.focus) ?: return
    val line = doc.lines[position.lineIndex]
    if (position.offset >= line.length) return
    val range = EditorSelection(beforeSelection.focus, line.end)
    commitEdit(
        EditorTrigger.DELETE,
        EditorHistoryContext.Deleting(beforeSelection.focus, beforeSelection.focus, forward = true),
    ) { workingDoc ->
        deleteEditorRange(workingDoc, range) { newBlockId() }
    }
}

private fun insertTextIntoLeaf(
    block: TiptapBlock,
    offset: Int,
    text: String,
    marks: List<TiptapMark>,
): TiptapBlock =
    when (block) {
        is TiptapParagraph -> {
            val length = inlineLength(block.content)
            val at = offset.coerceIn(0, length)
            val inserted = TiptapText(text, canonicalEditorMarks(marks))
            block.copy(content = insertEditorInline(block.content, at, listOf(inserted)))
        }

        is TiptapHeading -> {
            val length = inlineLength(block.content)
            val at = offset.coerceIn(0, length)
            val inserted = TiptapText(text, canonicalEditorMarks(marks))
            block.copy(content = insertEditorInline(block.content, at, listOf(inserted)))
        }

        is TiptapCodeBlock -> {
            val at = offset.coerceIn(0, block.text.length)
            block.copy(text = block.text.substring(0, at) + text + block.text.substring(at))
        }

        else -> {
            block
        }
    }

private fun eraseLeafRange(
    block: TiptapBlock,
    start: Int,
    endExclusive: Int,
): TiptapBlock =
    when (block) {
        is TiptapParagraph -> {
            block.copy(content = replaceEditorInlineRange(block.content, start, endExclusive, emptyList()))
        }

        is TiptapHeading -> {
            block.copy(content = replaceEditorInlineRange(block.content, start, endExclusive, emptyList()))
        }

        is TiptapCodeBlock -> {
            val from = start.coerceIn(0, block.text.length)
            val to = endExclusive.coerceIn(from, block.text.length)
            if (from == to) block else block.copy(text = block.text.removeRange(from, to))
        }

        else -> {
            block
        }
    }

private fun mergeEditableBlocks(
    startBlock: TiptapBlock,
    startOffset: Int,
    endBlock: TiptapBlock,
    endOffset: Int,
): TiptapBlock =
    when (startBlock) {
        is TiptapParagraph -> {
            val prefix = sliceEditorInline(startBlock.content, 0, startOffset)
            val suffix = suffixInline(endBlock, endOffset)
            startBlock.copy(content = normalizeEditorInline(prefix + suffix))
        }

        is TiptapHeading -> {
            val prefix = sliceEditorInline(startBlock.content, 0, startOffset)
            val suffix = suffixInline(endBlock, endOffset)
            startBlock.copy(content = normalizeEditorInline(prefix + suffix))
        }

        is TiptapCodeBlock -> {
            val prefixLength = startOffset.coerceIn(0, startBlock.text.length)
            val prefix = startBlock.text.substring(0, prefixLength)
            val suffix = suffixPlainText(endBlock, endOffset)
            startBlock.copy(text = prefix + suffix)
        }

        else -> {
            startBlock
        }
    }

private fun suffixInline(
    endBlock: TiptapBlock,
    endOffset: Int,
): List<TiptapInline> =
    when (endBlock) {
        is TiptapParagraph -> {
            val at = endOffset.coerceIn(0, inlineLength(endBlock.content))
            sliceEditorInline(endBlock.content, at, inlineLength(endBlock.content))
        }

        is TiptapHeading -> {
            val at = endOffset.coerceIn(0, inlineLength(endBlock.content))
            sliceEditorInline(endBlock.content, at, inlineLength(endBlock.content))
        }

        is TiptapCodeBlock -> {
            val at = endOffset.coerceIn(0, endBlock.text.length)
            inlineFromPlainText(endBlock.text.substring(at))
        }

        else -> {
            emptyList()
        }
    }

private fun suffixPlainText(
    endBlock: TiptapBlock,
    endOffset: Int,
): String =
    when (endBlock) {
        is TiptapParagraph -> {
            val text = flattenedInlineText(endBlock.content)
            text.substring(endOffset.coerceIn(0, text.length))
        }

        is TiptapHeading -> {
            val text = flattenedInlineText(endBlock.content)
            text.substring(endOffset.coerceIn(0, text.length))
        }

        is TiptapCodeBlock -> {
            endBlock.text.substring(endOffset.coerceIn(0, endBlock.text.length))
        }

        else -> {
            ""
        }
    }

private fun TiptapBlock.isEditableTextLeaf(): Boolean = this is TiptapParagraph || this is TiptapHeading || this is TiptapCodeBlock

private fun leadingBoundaryAtom(doc: TiptapEditorDocument): EditorAtomRef? {
    val refs = collectEditorAtoms(doc.blocks)
    val firstEditable = refs.indexOfFirst { it.block.isEditableTextLeaf() }
    val limit = if (firstEditable >= 0) firstEditable else refs.size
    return refs.subList(0, limit).lastOrNull { !it.block.isEditableTextLeaf() }
}

private fun trailingBoundaryAtom(doc: TiptapEditorDocument): EditorAtomRef? {
    val refs = collectEditorAtoms(doc.blocks)
    val lastEditable = refs.indexOfLast { it.block.isEditableTextLeaf() }
    val start = if (lastEditable >= 0) lastEditable + 1 else 0
    return refs.subList(start, refs.size).firstOrNull { !it.block.isEditableTextLeaf() }
}

private fun TiptapEditorState.deleteBoundaryAtom(
    doc: TiptapEditorDocument,
    leading: Boolean,
    beforeSelection: EditorSelection,
    newBlockId: () -> String,
) {
    val atom = (if (leading) leadingBoundaryAtom(doc) else trailingBoundaryAtom(doc)) ?: return
    val caret = beforeSelection.focus
    commitEdit(
        EditorTrigger.DELETE,
        EditorHistoryContext.Deleting(caret, caret, forward = !leading),
    ) { workingDoc ->
        val blocks = removeEditorBlocks(workingDoc.blocks, setOf(atom.address), newBlockId)
        val newDoc = TiptapEditorDocument.fromBlocks(blocks)
        val clamped = caret.coerceIn(0, newDoc.length)
        EditorEditOutcome(newDoc, EditorSelection(clamped, clamped), null)
    }
}

/**
 * Deletes a flat range across leaves, merging the boundary leaves into the start leaf's block
 * type and removing every atom between them. The returned selection collapses at the start of
 * the deleted range.
 */
internal fun deleteEditorRange(
    doc: TiptapEditorDocument,
    selection: EditorSelection,
    newBlockId: () -> String,
): EditorEditOutcome? {
    if (selection.isCollapsed) return null
    val resolved = doc.resolveSelection(selection) ?: return null
    val start = resolved.start
    val end = resolved.end
    val selectsWholeDocument = selection.start == 0 && selection.end == doc.length
    if (start.lineIndex == end.lineIndex) {
        val leaf = doc.leafAtLine(start.lineIndex)
        if (start.offset == end.offset) return null
        val newBlock = eraseLeafRange(leaf.block, start.offset, end.offset)
        val newBlocks = replaceEditorBlock(doc.blocks, leaf.address) { newBlock }
        var newDoc = doc.replaceLeafBlock(newBlocks, start.lineIndex, newBlock)
        if (selectsWholeDocument) {
            val boundaryAtoms =
                collectEditorAtoms(newDoc.blocks)
                    .filter { !it.block.isEditableTextLeaf() }
                    .mapTo(HashSet()) { it.address }
            if (boundaryAtoms.isNotEmpty()) {
                newDoc =
                    TiptapEditorDocument.fromBlocks(
                        removeEditorBlocks(newDoc.blocks, boundaryAtoms, newBlockId),
                    )
            }
        }
        val newLine = newDoc.lineForBlockId(leaf.line.blockId) ?: return null
        val caret = newLine.start + start.offset.coerceIn(0, newLine.length)
        return EditorEditOutcome(newDoc, EditorSelection(caret, caret), null)
    }
    val startLeaf = doc.leafAtLine(start.lineIndex)
    val endLeaf = doc.leafAtLine(end.lineIndex)
    val atoms = collectEditorAtoms(doc.blocks)
    val startAtomIndex = atoms.indexOfFirst { it.address == startLeaf.address }
    val endAtomIndex = atoms.indexOfFirst { it.address == endLeaf.address }
    if (startAtomIndex < 0 || endAtomIndex <= startAtomIndex) return null
    val merged = mergeEditableBlocks(startLeaf.block, start.offset, endLeaf.block, end.offset)
    val removed = HashSet<EditorLeafAddress>(endAtomIndex - startAtomIndex)
    for (index in startAtomIndex + 1..endAtomIndex) {
        removed += atoms[index].address
    }
    if (selectsWholeDocument) {
        val firstEditable = atoms.indexOfFirst { it.block.isEditableTextLeaf() }
        val lastEditable = atoms.indexOfLast { it.block.isEditableTextLeaf() }
        for (index in 0 until firstEditable) {
            if (!atoms[index].block.isEditableTextLeaf()) removed += atoms[index].address
        }
        for (index in lastEditable + 1 until atoms.size) {
            if (!atoms[index].block.isEditableTextLeaf()) removed += atoms[index].address
        }
    }
    var blocks = replaceEditorBlock(doc.blocks, startLeaf.address) { merged }
    blocks = removeEditorBlocks(blocks, removed, newBlockId)
    val newDoc = TiptapEditorDocument.fromBlocks(blocks)
    val startLine = newDoc.lineForBlockId(startLeaf.line.blockId) ?: return null
    val caret = startLine.start + start.offset.coerceIn(0, startLine.length)
    return EditorEditOutcome(newDoc, EditorSelection(caret, caret), null)
}

private fun insertEditorLineBreak(
    doc: TiptapEditorDocument,
    selection: EditorSelection,
    marksAfterSplit: List<TiptapMark>?,
    newBlockId: () -> String,
): EditorEditOutcome? {
    val workingDoc: TiptapEditorDocument
    val workingSelection: EditorSelection
    if (selection.isCollapsed) {
        workingDoc = doc
        workingSelection = selection
    } else {
        val deleted = deleteEditorRange(doc, selection, newBlockId) ?: return null
        workingDoc = deleted.document
        workingSelection = deleted.selection
    }
    if (workingDoc.lines.isEmpty()) {
        val paragraph = TiptapParagraph(blockId = newBlockId())
        val newDoc = TiptapEditorDocument.fromBlocks(workingDoc.blocks + paragraph)
        val line = newDoc.lineForBlockId(paragraph.blockId!!) ?: return null
        return EditorEditOutcome(newDoc, EditorSelection(line.start, line.start), null)
    }
    val position = workingDoc.resolve(workingSelection.start) ?: return null
    val leaf = workingDoc.leafAtLine(position.lineIndex)
    val block = leaf.block
    if (block is TiptapCodeBlock) {
        if (selection.isCollapsed && position.offset >= block.text.length && block.text.endsWith("\n\n")) {
            val closed = block.copy(text = block.text.dropLast(2))
            val paragraph = TiptapParagraph(blockId = newBlockId())
            val newBlocks =
                replaceEditorBlockWithMany(workingDoc.blocks, leaf.address, listOf(closed, paragraph))
            val newDoc = TiptapEditorDocument.fromBlocks(newBlocks)
            val line = newDoc.lineForBlockId(paragraph.blockId!!) ?: return null
            return EditorEditOutcome(newDoc, EditorSelection(line.start, line.start), null)
        }
        val at = position.offset.coerceIn(0, block.text.length)
        val newBlock =
            block.copy(text = block.text.substring(0, at) + "\n" + block.text.substring(at))
        val newBlocks = replaceEditorBlock(workingDoc.blocks, leaf.address) { newBlock }
        val newDoc = workingDoc.replaceLeafBlock(newBlocks, position.lineIndex, newBlock)
        val line = newDoc.lineForBlockId(leaf.line.blockId) ?: return null
        val caret = line.start + (at + 1).coerceIn(0, line.length)
        return EditorEditOutcome(newDoc, EditorSelection(caret, caret), null)
    }
    if (block !is TiptapParagraph && block !is TiptapHeading) return null
    val content =
        when (block) {
            is TiptapParagraph -> block.content
            is TiptapHeading -> block.content
        }
    if (block is TiptapParagraph && block.content.isEmpty() && position.offset == 0) {
        val lifted = liftEmptyBlockquoteParagraph(workingDoc, leaf) { newBlockId() }
        if (lifted != null) return lifted
    }
    val (leftContent, rightContent) = splitEditorInline(content, position.offset)
    val lastStep = leaf.address.steps.lastOrNull()
    val inFirstListBlock =
        leaf.address.blockIndex == 0 &&
            (lastStep is EditorBlockListStep.ListItem || lastStep is EditorBlockListStep.TaskItem)
    if (inFirstListBlock && block is TiptapParagraph) {
        val listBlockAddress =
            EditorLeafAddress(
                steps = leaf.address.steps.dropLast(1),
                blockIndex = lastStep.blockIndex,
            )
        val listBlock = findEditorBlock(workingDoc.blocks, listBlockAddress)
        if (position.offset == 0 && leaf.line.length == 0) {
            val lifted =
                liftEmptyListItem(
                    workingDoc = workingDoc,
                    listBlockAddress = listBlockAddress,
                    listBlock = listBlock,
                    step = lastStep,
                    newBlockId = newBlockId,
                )
            if (lifted != null) return lifted
        }
        return splitListItem(
            workingDoc = workingDoc,
            listBlockAddress = listBlockAddress,
            listBlock = listBlock,
            step = lastStep,
            originalParagraph = block,
            leftContent = leftContent,
            rightContent = rightContent,
            marksAfterSplit = marksAfterSplit,
            newBlockId = newBlockId,
        )
    }
    val leftBlock =
        when (block) {
            is TiptapParagraph -> {
                block.copy(content = leftContent)
            }

            is TiptapHeading -> {
                if (position.offset == 0) {
                    TiptapParagraph(
                        blockId = block.blockId,
                        textAlign = block.textAlign,
                        content = emptyList(),
                    )
                } else {
                    block.copy(content = leftContent)
                }
            }
        }
    val rightBlockId = newBlockId()
    val rightBlock: TiptapBlock =
        when (block) {
            is TiptapParagraph -> {
                TiptapParagraph(
                    blockId = rightBlockId,
                    textAlign = block.textAlign,
                    content = rightContent,
                )
            }

            is TiptapHeading -> {
                if (rightContent.isNotEmpty()) {
                    TiptapHeading(
                        blockId = rightBlockId,
                        level = block.level,
                        textAlign = block.textAlign,
                        content = rightContent,
                    )
                } else {
                    TiptapParagraph(blockId = rightBlockId, textAlign = block.textAlign)
                }
            }
        }
    val newBlocks =
        replaceEditorBlockWithMany(workingDoc.blocks, leaf.address, listOf(leftBlock, rightBlock))
    val newDoc = TiptapEditorDocument.fromBlocks(newBlocks)
    val newLine = newDoc.lineForBlockId(rightBlockId) ?: return null
    return EditorEditOutcome(newDoc, EditorSelection(newLine.start, newLine.start), marksAfterSplit)
}

/** Lifts an empty paragraph out of its enclosing blockquote on Enter, splitting the quote. */
private fun liftEmptyBlockquoteParagraph(
    doc: TiptapEditorDocument,
    leaf: EditorLeafRef,
    newBlockId: () -> String,
): EditorEditOutcome? {
    val step = leaf.address.steps.lastOrNull() as? EditorBlockListStep.Blockquote ?: return null
    val parentSteps = leaf.address.steps.dropLast(1)
    val quoteAddress = EditorLeafAddress(steps = parentSteps, blockIndex = step.blockIndex)
    val quote = findEditorBlock(doc.blocks, quoteAddress) as? TiptapBlockquote ?: return null
    val before = quote.content.take(leaf.address.blockIndex)
    val after = quote.content.drop(leaf.address.blockIndex + 1)
    val newParagraph = TiptapParagraph(blockId = newBlockId())
    val replacement =
        buildList {
            if (before.isNotEmpty()) add(quote.copy(content = before))
            add(newParagraph)
            if (after.isNotEmpty()) {
                add(TiptapBlockquote(blockId = newBlockId(), content = after))
            }
        }
    val newBlocks = replaceEditorBlockWithMany(doc.blocks, quoteAddress, replacement)
    val newDoc = TiptapEditorDocument.fromBlocks(newBlocks)
    val line = newDoc.lineForBlockId(newParagraph.blockId!!) ?: return null
    return EditorEditOutcome(newDoc, EditorSelection(line.start, line.start), null)
}

private fun splitListItem(
    workingDoc: TiptapEditorDocument,
    listBlockAddress: EditorLeafAddress,
    listBlock: TiptapBlock,
    step: EditorBlockListStep,
    originalParagraph: TiptapParagraph,
    leftContent: List<TiptapInline>,
    rightContent: List<TiptapInline>,
    marksAfterSplit: List<TiptapMark>?,
    newBlockId: () -> String,
): EditorEditOutcome? {
    val itemIndex =
        when (step) {
            is EditorBlockListStep.ListItem -> step.itemIndex
            is EditorBlockListStep.TaskItem -> step.itemIndex
            else -> return null
        }
    val leftParagraph = originalParagraph.copy(content = leftContent)
    val rightParagraph =
        TiptapParagraph(
            blockId = newBlockId(),
            textAlign = originalParagraph.textAlign,
            content = rightContent,
        )
    val updatedList: TiptapBlock =
        when (step) {
            is EditorBlockListStep.ListItem -> {
                when (listBlock) {
                    is TiptapBulletList -> {
                        val items = listBlock.items.toMutableList()
                        val original = items[itemIndex]
                        val content = original.content.toMutableList()
                        content[0] = leftParagraph
                        items[itemIndex] = TiptapListItem(content)
                        items.add(itemIndex + 1, TiptapListItem(listOf(rightParagraph)))
                        listBlock.copy(items = items)
                    }

                    is TiptapOrderedList -> {
                        val items = listBlock.items.toMutableList()
                        val original = items[itemIndex]
                        val content = original.content.toMutableList()
                        content[0] = leftParagraph
                        items[itemIndex] = TiptapListItem(content)
                        items.add(itemIndex + 1, TiptapListItem(listOf(rightParagraph)))
                        listBlock.copy(items = items)
                    }

                    else -> {
                        return null
                    }
                }
            }

            is EditorBlockListStep.TaskItem -> {
                val taskList = listBlock as? TiptapTaskList ?: return null
                val items = taskList.items.toMutableList()
                val original = items[itemIndex]
                val content = original.content.toMutableList()
                content[0] = leftParagraph
                items[itemIndex] = TiptapTaskItem(checked = original.checked, content = content)
                items.add(itemIndex + 1, TiptapTaskItem(checked = false, content = listOf(rightParagraph)))
                taskList.copy(items = items)
            }
        }
    val newBlocks =
        updateEditorBlockList(workingDoc.blocks, listBlockAddress.steps) { list ->
            val copy = list.toMutableList()
            copy[listBlockAddress.blockIndex] = updatedList
            copy
        }
    val newDoc = TiptapEditorDocument.fromBlocks(newBlocks)
    val line = newDoc.lineForBlockId(rightParagraph.blockId!!) ?: return null
    return EditorEditOutcome(newDoc, EditorSelection(line.start, line.start), marksAfterSplit)
}

private fun liftEmptyListItem(
    workingDoc: TiptapEditorDocument,
    listBlockAddress: EditorLeafAddress,
    listBlock: TiptapBlock,
    step: EditorBlockListStep,
    newBlockId: () -> String,
): EditorEditOutcome? {
    val itemIndex =
        when (step) {
            is EditorBlockListStep.ListItem -> step.itemIndex
            is EditorBlockListStep.TaskItem -> step.itemIndex
            else -> return null
        }
    val currentItemContentCount =
        when (step) {
            is EditorBlockListStep.ListItem -> {
                when (listBlock) {
                    is TiptapBulletList -> {
                        listBlock.items
                            .getOrNull(itemIndex)
                            ?.content
                            ?.size
                    }

                    is TiptapOrderedList -> {
                        listBlock.items
                            .getOrNull(itemIndex)
                            ?.content
                            ?.size
                    }

                    else -> {
                        null
                    }
                }
            }

            is EditorBlockListStep.TaskItem -> {
                (listBlock as? TiptapTaskList)
                    ?.items
                    ?.getOrNull(itemIndex)
                    ?.content
                    ?.size
            }
        } ?: return null
    if (currentItemContentCount != 1) return null
    val newParagraph = TiptapParagraph(blockId = newBlockId())
    val replacement: List<TiptapBlock> =
        when (step) {
            is EditorBlockListStep.ListItem -> {
                val remaining =
                    when (listBlock) {
                        is TiptapBulletList -> {
                            val items = listBlock.items.filterIndexed { index, _ -> index != itemIndex }
                            if (items.isEmpty()) null else listBlock.copy(items = items)
                        }

                        is TiptapOrderedList -> {
                            val items = listBlock.items.filterIndexed { index, _ -> index != itemIndex }
                            if (items.isEmpty()) null else listBlock.copy(items = items)
                        }

                        else -> {
                            return null
                        }
                    }
                listOfNotNull(remaining, newParagraph)
            }

            is EditorBlockListStep.TaskItem -> {
                val taskList = listBlock as? TiptapTaskList ?: return null
                val remainingItems = taskList.items.filterIndexed { index, _ -> index != itemIndex }
                val remaining = if (remainingItems.isEmpty()) null else taskList.copy(items = remainingItems)
                listOfNotNull(remaining, newParagraph)
            }
        }
    val newBlocks =
        updateEditorBlockList(workingDoc.blocks, listBlockAddress.steps) { list ->
            val copy = list.toMutableList()
            copy.removeAt(listBlockAddress.blockIndex)
            copy.addAll(listBlockAddress.blockIndex, replacement)
            copy
        }
    val newDoc = TiptapEditorDocument.fromBlocks(newBlocks)
    val line = newDoc.lineForBlockId(newParagraph.blockId!!) ?: return null
    return EditorEditOutcome(newDoc, EditorSelection(line.start, line.start), null)
}

private fun insertEditorHardBreak(
    doc: TiptapEditorDocument,
    selection: EditorSelection,
    marks: List<TiptapMark>,
    newBlockId: () -> String,
): EditorEditOutcome? {
    val initialRange = doc.resolveSelection(selection)
    if (initialRange != null && initialRange.start.lineIndex == initialRange.end.lineIndex) {
        val currentLeaf = doc.leafAtLine(initialRange.start.lineIndex)
        if (currentLeaf.block is TiptapCodeBlock) {
            val paragraph = TiptapParagraph(blockId = newBlockId())
            val newBlocks =
                replaceEditorBlockWithMany(doc.blocks, currentLeaf.address, listOf(currentLeaf.block, paragraph))
            val newDoc = TiptapEditorDocument.fromBlocks(newBlocks)
            val line = newDoc.lineForBlockId(paragraph.blockId!!) ?: return null
            return EditorEditOutcome(newDoc, EditorSelection(line.start, line.start), null)
        }
    }
    val workingDoc: TiptapEditorDocument
    val workingSelection: EditorSelection
    if (selection.isCollapsed) {
        workingDoc = doc
        workingSelection = selection
    } else {
        val deleted = deleteEditorRange(doc, selection, newBlockId) ?: return null
        workingDoc = deleted.document
        workingSelection = deleted.selection
    }
    if (workingDoc.lines.isEmpty()) return null
    val position = workingDoc.resolve(workingSelection.start) ?: return null
    val leaf = workingDoc.leafAtLine(position.lineIndex)
    val canonicalMarks = canonicalEditorMarks(marks)
    val newBlock: TiptapBlock =
        when (val block = leaf.block) {
            is TiptapParagraph -> {
                val at = position.offset.coerceIn(0, inlineLength(block.content))
                block.copy(
                    content =
                        insertEditorInline(
                            block.content,
                            at,
                            listOf(TiptapHardBreak(canonicalMarks)),
                        ),
                )
            }

            is TiptapHeading -> {
                val at = position.offset.coerceIn(0, inlineLength(block.content))
                block.copy(
                    content =
                        insertEditorInline(
                            block.content,
                            at,
                            listOf(TiptapHardBreak(canonicalMarks)),
                        ),
                )
            }

            is TiptapCodeBlock -> {
                val at = position.offset.coerceIn(0, block.text.length)
                block.copy(text = block.text.substring(0, at) + "\n" + block.text.substring(at))
            }

            else -> {
                return null
            }
        }
    val newBlocks = replaceEditorBlock(workingDoc.blocks, leaf.address) { newBlock }
    val newDoc = workingDoc.replaceLeafBlock(newBlocks, position.lineIndex, newBlock)
    val line = newDoc.lineForBlockId(leaf.line.blockId) ?: return null
    val caret = line.start + (position.offset + 1).coerceIn(0, line.length)
    return EditorEditOutcome(newDoc, EditorSelection(caret, caret), null)
}

private fun previousCodePointBoundary(
    text: String,
    offset: Int,
): Int {
    val end = offset.coerceIn(0, text.length)
    if (end <= 0) return 0
    if (end >= 2 && isHighSurrogate(text[end - 2]) && isLowSurrogate(text[end - 1])) {
        return end - 2
    }
    return end - 1
}

private fun nextCodePointBoundary(
    text: String,
    offset: Int,
): Int {
    val start = offset.coerceIn(0, text.length)
    if (start >= text.length) return text.length
    if (start + 1 < text.length && isHighSurrogate(text[start]) && isLowSurrogate(text[start + 1])) {
        return start + 2
    }
    return start + 1
}

private fun isHighSurrogate(char: Char): Boolean = char in '\uD800'..'\uDBFF'

private fun isLowSurrogate(char: Char): Boolean = char in '\uDC00'..'\uDFFF'

private fun wordBoundaryLeft(
    doc: TiptapEditorDocument,
    position: EditorPosition,
): Int {
    var lineIndex = position.lineIndex
    var offset = position.offset
    var line = doc.lines[lineIndex]
    if (offset == 0) {
        if (lineIndex == 0) return 0
        lineIndex--
        line = doc.lines[lineIndex]
        offset = line.length
    }
    while (offset > 0 && line.text[offset - 1].isWhitespace()) {
        offset--
    }
    while (offset > 0 && !line.text[offset - 1].isWhitespace()) {
        offset--
    }
    return line.start + offset
}
