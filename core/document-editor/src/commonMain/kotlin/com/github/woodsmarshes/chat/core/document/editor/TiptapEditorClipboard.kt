package com.github.woodsmarshes.chat.core.document.editor

import com.github.woodsmarshes.chat.core.document.TiptapBlock
import com.github.woodsmarshes.chat.core.document.TiptapBlockquote
import com.github.woodsmarshes.chat.core.document.TiptapBulletList
import com.github.woodsmarshes.chat.core.document.TiptapCodeBlock
import com.github.woodsmarshes.chat.core.document.TiptapCodec
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapHeading
import com.github.woodsmarshes.chat.core.document.TiptapHorizontalRule
import com.github.woodsmarshes.chat.core.document.TiptapHtmlCodec
import com.github.woodsmarshes.chat.core.document.TiptapImage
import com.github.woodsmarshes.chat.core.document.TiptapInline
import com.github.woodsmarshes.chat.core.document.TiptapListItem
import com.github.woodsmarshes.chat.core.document.TiptapOrderedList
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapTaskItem
import com.github.woodsmarshes.chat.core.document.TiptapTaskList
import com.github.woodsmarshes.chat.core.document.TiptapText

/** Rich clipboard payload produced and consumed by the native editor. */
data class EditorClipboardContent(
    val plainText: String,
    val html: String? = null,
    val tiptapJson: String? = null,
)

/** Extracts the current selection as a standalone Tiptap document, or null when collapsed. */
fun TiptapEditorState.extractSelectionDocument(): TiptapDocument? {
    val selected = selection
    if (selected.isCollapsed) return null
    val doc = document
    val start = doc.resolve(selected.start) ?: return null
    val end = doc.resolve(selected.end) ?: return null
    val blocks = mutableListOf<TiptapBlock>()
    val atomsByBoundary = presentation.atoms.groupBy { it.boundary }

    fun appendAtoms(boundary: Int) {
        atomsByBoundary[boundary]?.forEach { atom -> blocks += copyClipboardBlock(atom.block) }
    }
    if (start.lineIndex == end.lineIndex) {
        val line = doc.lines[start.lineIndex]
        val block = doc.leafAtLine(start.lineIndex).block
        val full = start.offset <= 0 && end.offset >= line.length
        sliceClipboardBlock(block, line, start.offset, end.offset, full)?.let { blocks += it }
    } else {
        val startLine = doc.lines[start.lineIndex]
        val startBlock = doc.leafAtLine(start.lineIndex).block
        sliceClipboardBlock(
            block = startBlock,
            line = startLine,
            from = start.offset,
            to = startLine.length,
            full = start.offset <= 0,
        )?.let { blocks += it }
        appendAtoms(start.lineIndex + 1)
        for (lineIndex in (start.lineIndex + 1) until end.lineIndex) {
            val line = doc.lines[lineIndex]
            blocks += copyClipboardBlock(doc.leafAtLine(lineIndex).block)
            appendAtoms(lineIndex + 1)
        }
        if (end.offset > 0) {
            val endLine = doc.lines[end.lineIndex]
            val endBlock = doc.leafAtLine(end.lineIndex).block
            sliceClipboardBlock(
                block = endBlock,
                line = endLine,
                from = 0,
                to = end.offset,
                full = end.offset >= endLine.length,
            )?.let { blocks += it }
        }
    }
    if (blocks.isEmpty()) return null
    return TiptapDocument(blocks)
}

/** Builds plain/HTML/Tiptap-JSON clipboard content from the current selection. */
fun TiptapEditorState.copySelectionToClipboard(): EditorClipboardContent? {
    val selectedDoc = extractSelectionDocument() ?: return null
    return EditorClipboardContent(
        plainText = selectedText,
        html = TiptapHtmlCodec.encode(selectedDoc),
        tiptapJson = TiptapCodec.encodeToString(selectedDoc),
    )
}

/** Extracts the selection and removes it as one undo group. */
fun TiptapEditorState.cutSelectionToClipboard(): EditorClipboardContent? {
    val selected = selection
    if (selected.isCollapsed) return null
    val content = copySelectionToClipboard() ?: return null
    commitEdit(EditorTrigger.DELETE, EditorHistoryContext.Isolated, label = "cut") { doc ->
        deleteEditorRange(doc, selected) { newBlockId() }
    }
    return content
}

/**
 * Pastes rich clipboard content as one undo group. Prefers Tiptap JSON, then HTML, then plain
 * text. Single-paragraph content is inserted inline into editable text blocks.
 */
fun TiptapEditorState.pasteClipboardContent(content: EditorClipboardContent) {
    val document = decodeClipboardDocument(content)
    if (document == null) {
        pasteText(content.plainText)
        return
    }
    if (document.blocks.size == 1) {
        val only = document.blocks.single()
        if (only is TiptapParagraph && only.content.isEmpty()) return
    }
    pasteTiptapDocument(document)
}

private fun decodeClipboardDocument(content: EditorClipboardContent): TiptapDocument? {
    val json = content.tiptapJson?.takeIf { it.isNotBlank() }
    if (json != null) {
        try {
            return TiptapCodec.decode(json)
        } catch (_: Throwable) {
            // Fall back to HTML and then plain text.
        }
    }
    val html = content.html?.takeIf { it.isNotBlank() }
    if (html != null) {
        try {
            TiptapHtmlCodec.decode(html)?.let { return it }
        } catch (_: Throwable) {
            // Fall back to plain text.
        }
    }
    return null
}

private fun TiptapEditorState.pasteTiptapDocument(pasted: TiptapDocument) {
    val selectionBefore = selection
    commitEdit(EditorTrigger.PASTE, EditorHistoryContext.Isolated, label = "paste") { original ->
        val workingDoc: TiptapEditorDocument
        val caretSelection: EditorSelection
        if (selectionBefore.isCollapsed) {
            workingDoc = original
            caretSelection = selectionBefore
        } else {
            val deleted = deleteEditorRange(original, selectionBefore) { newBlockId() } ?: return@commitEdit null
            workingDoc = deleted.document
            caretSelection = deleted.selection
        }
        val freshBlocks = pasted.blocks.map(::freshClipboardBlock)
        if (workingDoc.lines.isEmpty()) {
            val newDoc = TiptapEditorDocument.fromBlocks(workingDoc.blocks + freshBlocks)
            val caret = lastPastedCaret(newDoc, freshBlocks) ?: newDoc.length
            return@commitEdit EditorEditOutcome(newDoc, EditorSelection(caret, caret), null)
        }
        val position = workingDoc.resolve(caretSelection.start) ?: return@commitEdit null
        val leaf = workingDoc.leafAtLine(position.lineIndex)
        val current = leaf.block
        val currentLine = workingDoc.lines[position.lineIndex]
        val offset = position.offset.coerceIn(0, currentLine.length)

        if (freshBlocks.size == 1 && freshBlocks.single() is TiptapParagraph) {
            val paragraph = freshBlocks.single() as TiptapParagraph
            if (current is TiptapParagraph || current is TiptapHeading) {
                val (left, right) = splitEditorInline(inlineOf(current), offset)
                val inserted = paragraph.content
                val newContent = normalizeEditorInline(left + inserted + right)
                val newBlock = replaceEditableInline(current, newContent)
                val newBlocks = replaceEditorBlock(workingDoc.blocks, leaf.address) { newBlock }
                val newDoc = workingDoc.replaceLeafBlock(newBlocks, position.lineIndex, newBlock)
                val newLine = newDoc.lineForBlockId(leaf.line.blockId) ?: return@commitEdit null
                val newOffset = (offset + inlineLength(inserted)).coerceIn(0, newLine.length)
                val caret = newLine.start + newOffset
                return@commitEdit EditorEditOutcome(newDoc, EditorSelection(caret, caret), null)
            }
            if (current is TiptapCodeBlock) {
                val insertedText = inlinePlainText(paragraph.content)
                if (insertedText.isEmpty()) return@commitEdit null
                val at = offset.coerceIn(0, current.text.length)
                val newBlock =
                    current.copy(text = current.text.substring(0, at) + insertedText + current.text.substring(at))
                val newBlocks = replaceEditorBlock(workingDoc.blocks, leaf.address) { newBlock }
                val newDoc = workingDoc.replaceLeafBlock(newBlocks, position.lineIndex, newBlock)
                val newLine = newDoc.lineForBlockId(leaf.line.blockId) ?: return@commitEdit null
                val caret = newLine.start + (at + insertedText.length).coerceIn(0, newLine.length)
                return@commitEdit EditorEditOutcome(newDoc, EditorSelection(caret, caret), null)
            }
        }

        val leftBlock: TiptapBlock?
        val rightBlock: TiptapBlock?
        when (current) {
            is TiptapParagraph -> {
                val (left, right) = splitEditorInline(current.content, offset)
                leftBlock =
                    if (offset == 0 && left.isEmpty()) {
                        null
                    } else {
                        current.copy(content = normalizeEditorInline(left))
                    }
                rightBlock =
                    if (offset >= currentLine.length && right.isEmpty()) {
                        null
                    } else {
                        TiptapParagraph(
                            blockId = newBlockId(),
                            textAlign = current.textAlign,
                            content = normalizeEditorInline(right),
                        )
                    }
            }

            is TiptapHeading -> {
                val (left, right) = splitEditorInline(current.content, offset)
                leftBlock =
                    if (offset == 0 && left.isEmpty()) {
                        null
                    } else {
                        current.copy(content = normalizeEditorInline(left))
                    }
                rightBlock =
                    if (offset >= currentLine.length && right.isEmpty()) {
                        null
                    } else {
                        TiptapParagraph(
                            blockId = newBlockId(),
                            textAlign = current.textAlign,
                            content = normalizeEditorInline(right),
                        )
                    }
            }

            is TiptapCodeBlock -> {
                val at = offset.coerceIn(0, current.text.length)
                val prefix = current.text.substring(0, at)
                val suffix = current.text.substring(at)
                leftBlock = if (prefix.isEmpty()) null else current.copy(text = prefix)
                rightBlock =
                    if (suffix.isEmpty()) {
                        null
                    } else {
                        TiptapCodeBlock(blockId = newBlockId(), language = current.language, text = suffix)
                    }
            }

            else -> {
                leftBlock = current
                rightBlock = null
            }
        }
        val needsLeadingParagraph =
            leftBlock == null &&
                (
                    leaf.address.steps.lastOrNull() is EditorBlockListStep.ListItem ||
                        leaf.address.steps.lastOrNull() is EditorBlockListStep.TaskItem
                ) &&
                freshBlocks.firstOrNull() !is TiptapParagraph
        val replacement =
            buildList {
                if (needsLeadingParagraph) {
                    // List/task items require a leading paragraph; keep the pasted non-paragraph block
                    // valid by inserting an empty paragraph ahead of it instead of throwing.
                    add(
                        TiptapParagraph(
                            blockId = newBlockId(),
                            textAlign = (current as? TiptapParagraph)?.textAlign,
                        ),
                    )
                } else {
                    leftBlock?.let(::add)
                }
                addAll(freshBlocks)
                rightBlock?.let(::add)
            }
        val newBlocks = replaceEditorBlockWithMany(workingDoc.blocks, leaf.address, replacement)
        val newDoc = TiptapEditorDocument.fromBlocks(newBlocks)
        val caret =
            lastPastedCaret(newDoc, freshBlocks)
                ?: rightBlock?.blockId?.let { id -> newDoc.lineForBlockId(id)?.start }
                ?: newDoc.length
        EditorEditOutcome(newDoc, EditorSelection(caret, caret), null)
    }
}

private fun TiptapEditorState.lastPastedCaret(
    doc: TiptapEditorDocument,
    pasted: List<TiptapBlock>,
): Int? {
    val lastLineId = lastEditableBlockId(pasted) ?: return null
    val line = doc.lineForBlockId(lastLineId) ?: return null
    return line.start + line.length
}

private fun lastEditableBlockId(blocks: List<TiptapBlock>): String? {
    for (block in blocks.asReversed()) {
        val id =
            when (block) {
                is TiptapParagraph -> block.blockId
                is TiptapHeading -> block.blockId
                is TiptapCodeBlock -> block.blockId
                is TiptapBlockquote -> lastEditableBlockId(block.content)
                is TiptapBulletList -> block.items.asReversed().firstNotNullOfOrNull { lastEditableBlockId(it.content) }
                is TiptapOrderedList -> block.items.asReversed().firstNotNullOfOrNull { lastEditableBlockId(it.content) }
                is TiptapTaskList -> block.items.asReversed().firstNotNullOfOrNull { lastEditableBlockId(it.content) }
                is TiptapImage, is TiptapHorizontalRule -> null
            }
        if (id != null) return id
    }
    return null
}

private fun sliceClipboardBlock(
    block: TiptapBlock,
    line: TiptapEditorLine,
    from: Int,
    to: Int,
    full: Boolean,
): TiptapBlock? {
    val length = line.length
    val start = from.coerceIn(0, length)
    val end = to.coerceIn(start, length)
    if (full) return copyClipboardBlock(block)
    if (start >= end) return null
    return when (block) {
        is TiptapParagraph -> {
            TiptapParagraph(
                textAlign = block.textAlign,
                content = sliceEditorInline(block.content, start, end),
            )
        }

        is TiptapHeading -> {
            TiptapParagraph(
                textAlign = block.textAlign,
                content = sliceEditorInline(block.content, start, end),
            )
        }

        is TiptapCodeBlock -> {
            TiptapCodeBlock(language = block.language, text = block.text.substring(start, end))
        }

        else -> {
            copyClipboardBlock(block)
        }
    }
}

private fun copyClipboardBlock(block: TiptapBlock): TiptapBlock =
    when (block) {
        is TiptapParagraph -> {
            block.copy(blockId = null)
        }

        is TiptapHeading -> {
            block.copy(blockId = null)
        }

        is TiptapCodeBlock -> {
            block.copy(blockId = null)
        }

        is TiptapBlockquote -> {
            block.copy(blockId = null, content = block.content.map(::copyClipboardBlock))
        }

        is TiptapBulletList -> {
            block.copy(
                blockId = null,
                items = block.items.map { item -> TiptapListItem(item.content.map(::copyClipboardBlock)) },
            )
        }

        is TiptapOrderedList -> {
            block.copy(
                blockId = null,
                items = block.items.map { item -> TiptapListItem(item.content.map(::copyClipboardBlock)) },
            )
        }

        is TiptapTaskList -> {
            block.copy(
                blockId = null,
                items =
                    block.items.map { item ->
                        TiptapTaskItem(item.checked, item.content.map(::copyClipboardBlock))
                    },
            )
        }

        is TiptapImage -> {
            block.copy(blockId = null)
        }

        is TiptapHorizontalRule -> {
            block.copy(blockId = null)
        }
    }

private fun TiptapEditorState.freshClipboardBlock(block: TiptapBlock): TiptapBlock =
    when (block) {
        is TiptapParagraph -> {
            block.copy(blockId = newBlockId())
        }

        is TiptapHeading -> {
            block.copy(blockId = newBlockId())
        }

        is TiptapCodeBlock -> {
            block.copy(blockId = newBlockId())
        }

        is TiptapBlockquote -> {
            block.copy(
                blockId = newBlockId(),
                content = block.content.map(::freshClipboardBlock),
            )
        }

        is TiptapBulletList -> {
            block.copy(
                blockId = newBlockId(),
                items =
                    block.items.map { item ->
                        TiptapListItem(item.content.map(::freshClipboardBlock))
                    },
            )
        }

        is TiptapOrderedList -> {
            block.copy(
                blockId = newBlockId(),
                items =
                    block.items.map { item ->
                        TiptapListItem(item.content.map(::freshClipboardBlock))
                    },
            )
        }

        is TiptapTaskList -> {
            block.copy(
                blockId = newBlockId(),
                items =
                    block.items.map { item ->
                        TiptapTaskItem(item.checked, item.content.map(::freshClipboardBlock))
                    },
            )
        }

        is TiptapImage -> {
            block.copy(blockId = newBlockId())
        }

        is TiptapHorizontalRule -> {
            block.copy(blockId = newBlockId())
        }
    }

private fun inlineOf(block: TiptapBlock): List<TiptapInline> =
    when (block) {
        is TiptapParagraph -> block.content
        is TiptapHeading -> block.content
        else -> emptyList()
    }

private fun replaceEditableInline(
    block: TiptapBlock,
    content: List<TiptapInline>,
): TiptapBlock =
    when (block) {
        is TiptapParagraph -> block.copy(content = content)
        is TiptapHeading -> block.copy(content = content)
        else -> block
    }

internal fun inlinePlainText(content: List<TiptapInline>): String =
    buildString {
        for (inline in content) {
            when (inline) {
                is TiptapText -> append(inline.text)
                is com.github.woodsmarshes.chat.core.document.TiptapHardBreak -> append('\n')
            }
        }
    }
