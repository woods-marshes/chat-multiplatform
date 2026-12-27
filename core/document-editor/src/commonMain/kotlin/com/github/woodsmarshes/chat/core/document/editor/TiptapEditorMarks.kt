package com.github.woodsmarshes.chat.core.document.editor

import com.github.woodsmarshes.chat.core.document.TiptapBlock
import com.github.woodsmarshes.chat.core.document.TiptapHeading
import com.github.woodsmarshes.chat.core.document.TiptapInline
import com.github.woodsmarshes.chat.core.document.TiptapMark
import com.github.woodsmarshes.chat.core.document.TiptapParagraph

/** Toggles a mark on the selection, or stages it for future typing at a collapsed caret. */
fun TiptapEditorState.toggleMark(mark: TiptapMark) {
    val beforeSelection = selection
    if (beforeSelection.isCollapsed) {
        applyStoredMarks { base ->
            if (base.hasEditorMark(mark)) {
                withoutEditorMark(base, mark.type)
            } else {
                withEditorMark(base, mark)
            }
        }
        return
    }
    val doc = document
    val targets = inlineRangeTargets(doc, beforeSelection)
    if (targets.isEmpty()) return
    val allHaveMark =
        targets.all { target ->
            hasEditorMarkThroughout(target.block.content, target.from, target.to, mark)
        }
    applyMarksToRange(beforeSelection) { marks ->
        if (allHaveMark) withoutEditorMark(marks, mark.type) else withEditorMark(marks, mark)
    }
}

/** Applies [mark] to the selection without toggling it off. */
fun TiptapEditorState.setMark(mark: TiptapMark) {
    if (selection.isCollapsed) {
        applyStoredMarks { marks -> withEditorMark(marks, mark) }
    } else {
        applyMarksToRange(selection) { marks -> withEditorMark(marks, mark) }
    }
}

/** Removes every mark of [markType] from the selection or staged typing marks. */
fun TiptapEditorState.removeMark(markType: String) {
    if (selection.isCollapsed) {
        applyStoredMarks { marks -> withoutEditorMark(marks, markType) }
    } else {
        applyMarksToRange(selection) { marks -> withoutEditorMark(marks, markType) }
    }
}

/** Removes all inline marks from the selection or staged typing marks. */
fun TiptapEditorState.clearMarks() {
    if (selection.isCollapsed) {
        applyStoredMarks { emptyList() }
    } else {
        applyMarksToRange(selection) { emptyList() }
    }
}

fun TiptapEditorState.toggleBold() = toggleMark(TiptapMark.Bold)

fun TiptapEditorState.toggleItalic() = toggleMark(TiptapMark.Italic)

fun TiptapEditorState.toggleStrike() = toggleMark(TiptapMark.Strike)

fun TiptapEditorState.toggleUnderline() = toggleMark(TiptapMark.Underline)

fun TiptapEditorState.toggleCode() = toggleMark(TiptapMark.Code)

fun TiptapEditorState.toggleSuperscript() = toggleMark(TiptapMark.Superscript)

fun TiptapEditorState.toggleSubscript() = toggleMark(TiptapMark.Subscript)

fun TiptapEditorState.toggleHighlight(color: String? = null) = toggleMark(TiptapMark.Highlight(color = color))

fun TiptapEditorState.setHighlight(color: String? = null) = setMark(TiptapMark.Highlight(color = color))

fun TiptapEditorState.removeHighlight() = removeMark(TiptapMark.HIGHLIGHT)

fun TiptapEditorState.setLink(
    href: String,
    target: String? = "_blank",
    rel: String? = "noopener noreferrer nofollow",
    className: String? = null,
    title: String? = null,
) {
    val link =
        TiptapMark.Link(
            href = href,
            target = target,
            rel = rel,
            className = className,
            title = title,
        )
    setMark(link)
}

fun TiptapEditorState.removeLink() = removeMark(TiptapMark.LINK)

/** Returns the link mark carried by the exact text character at [offset], ignoring boundaries. */
fun TiptapEditorState.linkAtCharacterOffset(offset: Int): TiptapMark.Link? {
    val doc = document
    val position = doc.resolve(offset) ?: return null
    val leaf = doc.leafAtLine(position.lineIndex)
    if (position.offset >= leaf.line.length) return null
    val block = leaf.block
    val content =
        when (block) {
            is TiptapParagraph -> block.content
            is TiptapHeading -> block.content
            else -> return null
        }
    return editorMarksAtCharacterOffset(content, position.offset).filterIsInstance<TiptapMark.Link>().firstOrNull()
}

/**
 * Updates the complete link run containing the current selection, keeping the caret/selection.
 *
 * Returns false when the selection is not inside an existing link run that can be expanded in one
 * inline block; callers can then fall back to [setLink].
 */
fun TiptapEditorState.updateActiveLink(
    href: String,
    target: String? = "_blank",
    rel: String? = "noopener noreferrer nofollow",
    className: String? = null,
    title: String? = null,
): Boolean {
    val link =
        TiptapMark.Link(
            href = href,
            target = target,
            rel = rel,
            className = className,
            title = title,
        )
    val range = activeLinkRange() ?: return false
    return applyMarksToRange(range, outcomeSelection = selection) { marks -> withEditorMark(marks, link) }
}

/**
 * Removes the complete link run containing the current selection, keeping the caret/selection.
 *
 * Returns false when the selection is not inside an existing link run that can be expanded in one
 * inline block; callers can then fall back to [removeLink].
 */
fun TiptapEditorState.removeActiveLink(): Boolean {
    val range = activeLinkRange() ?: return false
    return applyMarksToRange(range, outcomeSelection = selection) { marks -> withoutEditorMark(marks, TiptapMark.LINK) }
}

private fun TiptapEditorState.activeLinkRange(): EditorSelection? {
    val doc = document
    val selection = selection
    val resolved = doc.resolveSelection(selection) ?: return null
    if (resolved.start.lineIndex != resolved.end.lineIndex) return null
    val leaf = doc.leafAtLine(resolved.start.lineIndex)
    val content =
        when (val block = leaf.block) {
            is TiptapParagraph -> block.content
            is TiptapHeading -> block.content
            else -> return null
        }
    val span = editorLinkSpanInRange(content, resolved.start.offset, resolved.end.offset) ?: return null
    return EditorSelection(
        anchor = leaf.line.start + span.start,
        focus = leaf.line.start + span.endExclusive,
    )
}

private fun TiptapEditorState.applyStoredMarks(transform: (List<TiptapMark>) -> List<TiptapMark>): Boolean {
    val currentStored = storedMarks
    val base = activeMarks
    val updated = canonicalEditorMarks(transform(base))
    if (currentStored == null && updated == base) return false
    if (currentStored != null && updated == currentStored) return false
    val selectionBefore = selection
    return commitEdit(EditorTrigger.FORMAT, EditorHistoryContext.Isolated) { doc ->
        EditorEditOutcome(
            document = doc,
            selection = selectionBefore,
            storedMarks = updated,
        )
    }
}

private data class InlineRangeTarget(
    val block: InlineMarkBlock,
    val from: Int,
    val to: Int,
)

private data class InlineMarkBlock(
    val block: TiptapBlock,
    val content: List<TiptapInline>,
)

private fun inlineRangeTargets(
    doc: TiptapEditorDocument,
    selection: EditorSelection,
): List<InlineRangeTarget> {
    val resolved = doc.resolveSelection(selection) ?: return emptyList()
    val targets = mutableListOf<InlineRangeTarget>()
    for (lineIndex in resolved.start.lineIndex..resolved.end.lineIndex) {
        val leaf = doc.leafAtLine(lineIndex)
        val block = leaf.block
        val content =
            when (block) {
                is TiptapParagraph -> block.content
                is TiptapHeading -> block.content
                else -> continue
            }
        val from = if (lineIndex == resolved.start.lineIndex) resolved.start.offset else 0
        val to = if (lineIndex == resolved.end.lineIndex) resolved.end.offset else leaf.line.length
        if (to > from) {
            targets += InlineRangeTarget(InlineMarkBlock(block, content), from, to)
        }
    }
    return targets
}

private fun TiptapEditorState.applyMarksToRange(
    range: EditorSelection,
    outcomeSelection: EditorSelection = range,
    transform: (List<TiptapMark>) -> List<TiptapMark>,
): Boolean =
    commitEdit(EditorTrigger.FORMAT, EditorHistoryContext.Isolated) { doc ->
        val newDoc = applyEditorMarksToSelection(doc, range, transform) ?: return@commitEdit null
        EditorEditOutcome(document = newDoc, selection = outcomeSelection, storedMarks = null)
    }

private fun applyEditorMarksToSelection(
    doc: TiptapEditorDocument,
    selection: EditorSelection,
    transform: (List<TiptapMark>) -> List<TiptapMark>,
): TiptapEditorDocument? {
    val resolved = doc.resolveSelection(selection) ?: return null
    var blocks = doc.blocks
    var changed = false
    for (lineIndex in resolved.start.lineIndex..resolved.end.lineIndex) {
        val leaf = doc.leafAtLine(lineIndex)
        val block = leaf.block
        val content =
            when (block) {
                is TiptapParagraph -> block.content
                is TiptapHeading -> block.content
                else -> continue
            }
        val from = if (lineIndex == resolved.start.lineIndex) resolved.start.offset else 0
        val to = if (lineIndex == resolved.end.lineIndex) resolved.end.offset else leaf.line.length
        if (to <= from) continue
        val updated = mapEditorMarksInRange(content, from, to, transform)
        if (updated == content) continue
        val newBlock =
            when (block) {
                is TiptapParagraph -> block.copy(content = updated)
                is TiptapHeading -> block.copy(content = updated)
            }
        blocks = replaceEditorBlock(blocks, leaf.address) { newBlock }
        changed = true
    }
    return if (changed) TiptapEditorDocument.fromBlocks(blocks) else null
}
