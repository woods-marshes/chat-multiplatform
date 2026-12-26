package com.github.woodsmarshes.chat.core.document.editor

import com.github.woodsmarshes.chat.core.document.TiptapBlock
import com.github.woodsmarshes.chat.core.document.TiptapCodeBlock
import com.github.woodsmarshes.chat.core.document.TiptapHardBreak
import com.github.woodsmarshes.chat.core.document.TiptapHeading
import com.github.woodsmarshes.chat.core.document.TiptapHorizontalRule
import com.github.woodsmarshes.chat.core.document.TiptapInline
import com.github.woodsmarshes.chat.core.document.TiptapMark
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapText

private val codeFenceBacktickRule = Regex("^```([a-z]+)?[\\s\\n]$")
private val codeFenceTildeRule = Regex("^~~~([a-z]+)?[\\s\\n]$")
private val headingInputRule = Regex("^(#{1,6})\\s$")
private val bulletListInputRule = Regex("^\\s*([-+*])\\s$")
private val orderedListInputRule = Regex("^(\\d+)\\.\\s$")
private val taskItemInputRule = Regex("^\\s*\\[([ (|x])?\\]\\s$")
private val blockquoteInputRule = Regex("^\\s*>\\s$")
private val horizontalRuleInputRule = Regex("^(?:---|—-|___\\s|\\*\\*\\*\\s)$")

private val boldStarInputRule = Regex("(?:^|\\s)(\\*\\*(?!\\s+\\*\\*)((?:[^*]+))\\*\\*(?!\\s+\\*))$")
private val boldUnderscoreInputRule = Regex("(?:^|\\s)(__(?!\\s+__)((?:[^_]+))__(?!\\s+__))$")
private val italicStarInputRule = Regex("(?:^|\\s)(\\*(?!\\s+\\*)((?:[^*]+))\\*(?!\\s+\\*))$")
private val italicUnderscoreInputRule = Regex("(?:^|\\s)(_(?!\\s+_)((?:[^_]+))_(?!\\s+_))$")
private val strikeInputRule = Regex("(?:^|\\s)(~~(?!\\s+~~)((?:[^~]+))~~(?!\\s+~~))$")
private val highlightInputRule = Regex("(?:^|\\s)(==(?!\\s+==)((?:[^=]+))==(?!\\s+==))$")
private val inlineCodeInputRule = Regex("`([^`]+)`(?!`)$")
private val markdownLinkInputRule =
    Regex(
        "\\[([^\\[\\]]+)\\]\\(((?:[^\\s()]|\\([^\\s()]*\\))+)(?:\\s+(?:\"([^\"]*)\"|'([^']*)'|“([^”]*)”|‘([^’]*)’))?\\)$",
    )

private data class DelimitedInlineRule(
    val mark: TiptapMark,
    val matchStart: Int,
    val leadingSpaces: Int,
    val contentStart: Int,
    val contentEnd: Int,
    val closeEnd: Int,
) {
    val openStart: Int get() = matchStart + leadingSpaces
}

private data class RangeInlineRule(
    val mark: TiptapMark,
    val start: Int,
    val endExclusive: Int,
)

/**
 * Applies Tiptap-style Markdown input rules after literal text insertion.
 *
 * Block prefix rules (headings, lists, tasks, quotes, code fences, horizontal rules) and inline
 * delimiter rules (bold, italic, strike, code, highlight, links and auto-linked URLs) convert the
 * literal text through one input-rule transaction after insertion. Pressing undo once restores the
 * literal markup typed by the user.
 */
internal fun TiptapEditorState.applyEditorInputRules(
    insertedAt: Int? = null,
    insertedText: String? = null,
) {
    applyEditorInputRulesInternal(
        enterTriggered = false,
        insertedAt = insertedAt,
        insertedText = insertedText,
    )
}

/**
 * Applies input rules that match a newline after the caret (for example ``` then Enter).
 *
 * Returns true when a rule consumed the Enter key. Tiptap runs InputRule matching for Enter before
 * the keymap, so a matched rule replaces the pending line break instead of inserting one.
 */
internal fun TiptapEditorState.applyEditorInputRulesForEnter(): Boolean = applyEditorInputRulesInternal(enterTriggered = true)

private fun TiptapEditorState.applyEditorInputRulesInternal(
    enterTriggered: Boolean,
    insertedAt: Int? = null,
    insertedText: String? = null,
): Boolean {
    if (!selection.isCollapsed) return false
    val doc = document
    val position = doc.resolve(selection.focus) ?: return false
    val leaf = doc.leafAtLine(position.lineIndex)
    val block = leaf.block
    if (block is TiptapCodeBlock) return false
    val content =
        when (block) {
            is TiptapParagraph -> block.content
            is TiptapHeading -> block.content
            else -> return false
        }
    val line = doc.lines[position.lineIndex]
    val offset = position.offset
    if (offset < 0 || offset > line.text.length) return false
    if (offset == 0 && !enterTriggered) return false
    val actualPrefix = line.text.substring(0, offset)
    if (hasAdjacentCodeMark(content, offset)) return false

    if (!enterTriggered) {
        detectInlineRule(actualPrefix)?.let { rule ->
            if (isInlineDelimitedRuleAllowed(content, rule, insertedAt)) {
                applyInlineDelimitedRule(doc, position, leaf, content, total = inlineLength(content), rule = rule)
                return true
            }
        }
    }

    val ruleText = if (enterTriggered) "$actualPrefix\n" else actualPrefix
    val triggerWhitespaceLength = if (enterTriggered) 1 else 0

    codeFenceBacktickRule.matchEntire(ruleText)?.let { match ->
        val prefixLength = match.value.length - triggerWhitespaceLength
        if (!canReplaceCurrentTextblock(leaf)) return false
        applyBlockRuleWithLiteral(prefixLength, literal = snapshot) {
            setCodeBlock(match.groupValues[1].takeIf { it.isNotEmpty() })
        }
        return true
    }
    codeFenceTildeRule.matchEntire(ruleText)?.let { match ->
        val prefixLength = match.value.length - triggerWhitespaceLength
        if (!canReplaceCurrentTextblock(leaf)) return false
        applyBlockRuleWithLiteral(prefixLength, literal = snapshot) {
            setCodeBlock(match.groupValues[1].takeIf { it.isNotEmpty() })
        }
        return true
    }

    if (block is TiptapParagraph && horizontalRuleInputRule.matchEntire(ruleText) != null) {
        val prefixLength = ruleText.length - triggerWhitespaceLength
        if (leaf.address.steps.isEmpty()) {
            applyHorizontalRuleRule(leaf, prefixLength)
            return true
        }
    }

    headingInputRule.matchEntire(ruleText)?.let { match ->
        val prefixLength = match.value.length - triggerWhitespaceLength
        if (!canReplaceCurrentTextblock(leaf)) return false
        val level = match.groupValues[1].length.coerceIn(1, 6)
        applyBlockRuleWithLiteral(prefixLength, literal = snapshot) { setHeading(level) }
        return true
    }

    if (block is TiptapParagraph) {
        bulletListInputRule.matchEntire(ruleText)?.let { match ->
            val prefixLength = match.value.length - triggerWhitespaceLength
            if (!canWrapInListRule(leaf)) return false
            applyWrapRuleWithLiteral(prefixLength, literal = snapshot) {
                applyWrappedList(EditorListKind.BULLET, orderedStart = 1)
            }
            return true
        }
        orderedListInputRule.matchEntire(ruleText)?.let { match ->
            val prefixLength = match.value.length - triggerWhitespaceLength
            if (!canWrapInListRule(leaf)) return false
            val start = match.groupValues[1].toIntOrNull() ?: 1
            applyWrapRuleWithLiteral(prefixLength, literal = snapshot) {
                applyWrappedList(EditorListKind.ORDERED, orderedStart = start)
            }
            return true
        }
        taskItemInputRule.matchEntire(ruleText)?.let { match ->
            val prefixLength = match.value.length - triggerWhitespaceLength
            if (!canWrapInListRule(leaf)) return false
            val checked = match.groupValues[1] == "x"
            applyWrapRuleWithLiteral(prefixLength, literal = snapshot) {
                applyWrappedList(EditorListKind.TASK, orderedStart = 1)
                if (checked) setTaskItemChecked(true)
            }
            return true
        }
        blockquoteInputRule.matchEntire(ruleText)?.let { match ->
            val prefixLength = match.value.length - triggerWhitespaceLength
            if (!canWrapInBlockquoteRule(leaf)) return false
            applyWrapRuleWithLiteral(prefixLength, literal = snapshot) {
                applyWrappedBlockquote()
            }
            return true
        }
    }
    if (!enterTriggered && applyEditorAutoLink(insertedAt, insertedText)) return true
    return false
}

private fun TiptapEditorState.applyBlockRuleWithLiteral(
    prefixLength: Int,
    literal: TiptapEditorSnapshot,
    transform: TiptapEditorState.() -> Unit,
) {
    runGroupedTransaction(EditorTrigger.INPUT_RULE) {
        removeRulePrefix(prefixLength)
        transform()
    }
    if (hasPreview && snapshot.document !== literal.document) {
        markPreviewLiteralBefore(literal)
    }
}

private fun TiptapEditorState.applyWrapRuleWithLiteral(
    prefixLength: Int,
    literal: TiptapEditorSnapshot,
    transform: TiptapEditorState.() -> Unit,
) {
    applyBlockRuleWithLiteral(prefixLength, literal, transform)
}

private fun TiptapEditorState.applyWrappedList(
    kind: EditorListKind,
    orderedStart: Int,
) {
    val doc = document
    val range = findEditorBlockRange(doc, selection)
    if (range != null) {
        val newBlocks = wrapBlockRangeInList(doc, range, kind, orderedStart) { newBlockId() }
        val newDoc = TiptapEditorDocument.fromBlocks(newBlocks)
        replaceWholeDocumentInTransaction(newDoc)
    }
}

private fun TiptapEditorState.applyWrappedBlockquote() {
    val doc = document
    val range = findEditorBlockRange(doc, selection) ?: return
    val parentLastStep = range.parentSteps.lastOrNull()
    if (
        (parentLastStep is EditorBlockListStep.ListItem || parentLastStep is EditorBlockListStep.TaskItem) &&
        range.startIndex == 0
    ) {
        return
    }
    val newBlocks = wrapBlockRangeInBlockquote(doc, range, allowEnclosingListWrap = false) { newBlockId() }
    val newDoc = TiptapEditorDocument.fromBlocks(newBlocks)
    replaceWholeDocumentInTransaction(newDoc)
}

private fun TiptapEditorState.replaceWholeDocumentInTransaction(newDoc: TiptapEditorDocument) {
    // The enclosing grouped transaction records the final document; updating the current snapshot
    // through commitEdit keeps selection/history handling in one place.
    val selectionBefore = selection
    val newSelection = remapSelectionByBlockId(document, selectionBefore, newDoc) ?: selectionBefore
    commitEdit(EditorTrigger.INPUT_RULE, EditorHistoryContext.Isolated) { _ ->
        EditorEditOutcome(newDoc, newSelection, null)
    }
}

private fun TiptapEditorState.removeRulePrefix(prefixLength: Int) {
    commitEdit(EditorTrigger.INPUT_RULE, EditorHistoryContext.Isolated) { doc ->
        val position = doc.resolve(selection.focus) ?: return@commitEdit null
        val leaf = doc.leafAtLine(position.lineIndex)
        val newBlock: TiptapBlock =
            when (val block = leaf.block) {
                is TiptapParagraph -> {
                    val length = inlineLength(block.content)
                    if (prefixLength > length) return@commitEdit null
                    block.copy(content = normalizeEditorInline(sliceEditorInline(block.content, prefixLength, length)))
                }

                is TiptapHeading -> {
                    val length = inlineLength(block.content)
                    if (prefixLength > length) return@commitEdit null
                    block.copy(content = normalizeEditorInline(sliceEditorInline(block.content, prefixLength, length)))
                }

                else -> {
                    return@commitEdit null
                }
            }
        val blocks = replaceEditorBlock(doc.blocks, leaf.address) { newBlock }
        val newDoc = doc.replaceLeafBlock(blocks, position.lineIndex, newBlock)
        val line = newDoc.lineForBlockId(leaf.line.blockId) ?: return@commitEdit null
        EditorEditOutcome(newDoc, EditorSelection(line.start, line.start), null)
    }
}

private fun TiptapEditorState.applyHorizontalRuleRule(
    leaf: EditorLeafRef,
    prefixLength: Int,
) {
    val literal = snapshot
    val doc = document
    val paragraph = leaf.block as? TiptapParagraph ?: return
    val content = paragraph.content
    val total = inlineLength(content)
    if (prefixLength > total) return
    val remaining = normalizeEditorInline(sliceEditorInline(content, prefixLength, total))
    val keptParagraph = paragraph.copy(content = remaining)
    val rule = TiptapHorizontalRule(blockId = newBlockId())
    val newBlocks = replaceEditorBlockWithMany(doc.blocks, leaf.address, listOf(rule, keptParagraph))
    val newDoc = TiptapEditorDocument.fromBlocks(newBlocks)
    val keptLine = newDoc.lineForBlockId(paragraph.blockId ?: return) ?: return
    commitEdit(EditorTrigger.INPUT_RULE, EditorHistoryContext.Isolated) { _ ->
        EditorEditOutcome(
            document = newDoc,
            selection = EditorSelection(keptLine.start, keptLine.start),
            storedMarks = null,
        )
    }
    if (hasPreview && snapshot.document !== literal.document) {
        markPreviewLiteralBefore(literal)
    }
}

private fun canReplaceCurrentTextblock(leaf: EditorLeafRef): Boolean {
    val lastStep = leaf.address.steps.lastOrNull()
    val inListItem = lastStep is EditorBlockListStep.ListItem || lastStep is EditorBlockListStep.TaskItem
    return !(inListItem && leaf.address.blockIndex == 0)
}

private fun canWrapInListRule(leaf: EditorLeafRef): Boolean {
    val lastStep = leaf.address.steps.lastOrNull()
    val inListItem = lastStep is EditorBlockListStep.ListItem || lastStep is EditorBlockListStep.TaskItem
    return !(inListItem && leaf.address.blockIndex == 0)
}

private fun canWrapInBlockquoteRule(leaf: EditorLeafRef): Boolean {
    val lastStep = leaf.address.steps.lastOrNull()
    val inListItem = lastStep is EditorBlockListStep.ListItem || lastStep is EditorBlockListStep.TaskItem
    return !(inListItem && leaf.address.blockIndex == 0)
}

private fun TiptapEditorState.applyInlineDelimitedRule(
    doc: TiptapEditorDocument,
    position: EditorPosition,
    leaf: EditorLeafRef,
    content: List<TiptapInline>,
    total: Int,
    rule: DelimitedInlineRule,
) {
    if (rule.openStart < 0 || rule.contentStart > rule.contentEnd || rule.closeEnd > total) return
    val literal = snapshot
    val before = sliceEditorInline(content, 0, rule.openStart)
    val inner =
        sliceEditorInline(content, rule.contentStart, rule.contentEnd).map { inline ->
            applyRuleMark(inline, rule.mark)
        }
    val after = sliceEditorInline(content, rule.closeEnd, total)
    val newContent = normalizeEditorInline(before + inner + after)
    val newBlock = replaceBlockInline(leaf.block, newContent)
    val newBlocks = replaceEditorBlock(doc.blocks, leaf.address) { newBlock }
    val newDoc = doc.replaceLeafBlock(newBlocks, position.lineIndex, newBlock)
    val line = newDoc.lineForBlockId(leaf.line.blockId) ?: return
    val caret = line.start + (rule.openStart + (rule.contentEnd - rule.contentStart)).coerceIn(0, line.length)
    val changed =
        commitEdit(EditorTrigger.INPUT_RULE, EditorHistoryContext.Isolated) { _ ->
            EditorEditOutcome(newDoc, EditorSelection(caret, caret), storedMarks = emptyList())
        }
    if (changed && hasPreview) {
        markPreviewLiteralBefore(literal)
    }
}

private fun TiptapEditorState.applyInlineRangeRule(
    doc: TiptapEditorDocument,
    position: EditorPosition,
    leaf: EditorLeafRef,
    content: List<TiptapInline>,
    total: Int,
    rule: RangeInlineRule,
) {
    if (rule.start < 0 || rule.endExclusive > total || rule.start >= rule.endExclusive) return
    val literal = snapshot
    val updated = mapEditorMarksInRange(content, rule.start, rule.endExclusive) { marks -> withEditorMark(marks, rule.mark) }
    if (updated == content) return
    val newBlock = replaceBlockInline(leaf.block, updated)
    val newBlocks = replaceEditorBlock(doc.blocks, leaf.address) { newBlock }
    val newDoc = doc.replaceLeafBlock(newBlocks, position.lineIndex, newBlock)
    val changed =
        commitEdit(EditorTrigger.INPUT_RULE, EditorHistoryContext.Isolated) { _ ->
            EditorEditOutcome(newDoc, selection, storedMarks = emptyList())
        }
    if (changed && hasPreview) {
        markPreviewLiteralBefore(literal)
    }
}

private fun replaceBlockInline(
    block: TiptapBlock,
    newContent: List<TiptapInline>,
): TiptapBlock =
    when (block) {
        is TiptapParagraph -> block.copy(content = newContent)
        is TiptapHeading -> block.copy(content = newContent)
        else -> block
    }

private fun applyRuleMark(
    inline: TiptapInline,
    mark: TiptapMark,
): TiptapInline =
    when (inline) {
        is TiptapText -> inline.copy(marks = withEditorMark(inline.marks, mark))
        is TiptapHardBreak -> inline.copy(marks = withEditorMark(inline.marks, mark))
    }

private fun detectInlineRule(prefix: String): DelimitedInlineRule? {
    if (prefix.isEmpty()) return null

    detectDelimitedRegex(prefix, boldStarInputRule, TiptapMark.Bold)?.let { return it }
    detectDelimitedRegex(prefix, boldUnderscoreInputRule, TiptapMark.Bold)?.let { return it }
    detectDelimitedRegex(prefix, italicStarInputRule, TiptapMark.Italic)?.let { return it }
    detectDelimitedRegex(prefix, italicUnderscoreInputRule, TiptapMark.Italic)?.let { return it }
    detectDelimitedRegex(prefix, strikeInputRule, TiptapMark.Strike)?.let { return it }
    detectDelimitedRegex(prefix, highlightInputRule, TiptapMark.Highlight(null))?.let { return it }

    detectCodeSpan(prefix)?.let { return it }
    detectMarkdownLink(prefix)?.let { return it }
    return null
}

private fun isInlineDelimitedRuleAllowed(
    content: List<TiptapInline>,
    rule: DelimitedInlineRule,
    insertedAt: Int?,
): Boolean {
    if (insertedAt != null && rule.openStart >= insertedAt) return false
    return isPlainInlineRange(content, rule.matchStart, rule.closeEnd)
}

private fun isPlainInlineRange(
    content: List<TiptapInline>,
    start: Int,
    endExclusive: Int,
): Boolean {
    if (start < 0 || endExclusive <= start) return false
    val total = inlineLength(content)
    if (endExclusive > total) return false
    var cursor = 0
    for (inline in content) {
        val length = inline.flattenedLength()
        val itemStart = cursor
        val itemEnd = cursor + length
        cursor = itemEnd
        if (itemEnd <= start) continue
        if (itemStart >= endExclusive) break
        if (inline.editorMarks.isNotEmpty()) return false
    }
    return true
}

private fun detectDelimitedRegex(
    prefix: String,
    regex: Regex,
    mark: TiptapMark,
): DelimitedInlineRule? {
    val match = regex.find(prefix) ?: return null
    if (match.range.last != prefix.lastIndex) return null
    val full = match.value
    val capture = match.groupValues.getOrNull(match.groupValues.lastIndex)?.takeIf { it.isNotEmpty() } ?: return null
    val leadingSpaces = full.indexOfFirst { !it.isWhitespace() }
    if (leadingSpaces < 0) return null
    val contentIndex = full.indexOf(capture, leadingSpaces)
    if (contentIndex < 0) return null
    val matchStart = match.range.first
    val contentStart = matchStart + contentIndex
    return DelimitedInlineRule(
        mark = mark,
        matchStart = matchStart,
        leadingSpaces = leadingSpaces,
        contentStart = contentStart,
        contentEnd = contentStart + capture.length,
        closeEnd = matchStart + full.length,
    )
}

private fun detectCodeSpan(prefix: String): DelimitedInlineRule? {
    val match = inlineCodeInputRule.find(prefix) ?: return null
    if (match.range.last != prefix.lastIndex) return null
    val start = match.range.first
    if (start > 0 && prefix[start - 1] == '`') return null
    val capture = match.groupValues[1]
    if (capture.isEmpty()) return null
    val contentStart = start + 1
    return DelimitedInlineRule(
        mark = TiptapMark.Code,
        matchStart = start,
        leadingSpaces = 0,
        contentStart = contentStart,
        contentEnd = contentStart + capture.length,
        closeEnd = start + match.value.length,
    )
}

private fun detectMarkdownLink(prefix: String): DelimitedInlineRule? {
    val match = markdownLinkInputRule.find(prefix) ?: return null
    if (match.range.last != prefix.lastIndex) return null
    val start = match.range.first
    if (start > 0 && prefix[start - 1] == '!') return null
    if (isEscaped(prefix, start)) return null
    if (isInsideCodeSpan(prefix, start)) return null
    val label = match.groupValues[1]
    val href = match.groupValues[2]
    if (label.isBlank()) return null
    val title =
        match.groupValues.getOrNull(3)?.takeIf { it.isNotEmpty() }
            ?: match.groupValues.getOrNull(4)?.takeIf { it.isNotEmpty() }
            ?: match.groupValues.getOrNull(5)?.takeIf { it.isNotEmpty() }
            ?: match.groupValues.getOrNull(6)?.takeIf { it.isNotEmpty() }
    val link =
        try {
            TiptapMark.Link(href = href, title = title)
        } catch (_: Throwable) {
            return null
        }
    val contentStart = start + match.value.indexOf(label)
    return DelimitedInlineRule(
        mark = link,
        matchStart = start,
        leadingSpaces = 0,
        contentStart = contentStart,
        contentEnd = contentStart + label.length,
        closeEnd = start + match.value.length,
    )
}

private data class AutoLinkMatch(
    val start: Int,
    val endExclusive: Int,
    val link: TiptapMark.Link,
)

private const val AUTO_LINK_LEADING_PUNCTUATION: String = "([{<\"'（"
private const val AUTO_LINK_TRAILING_PUNCTUATION: String = ".,;:!?\"']}>"
private const val AUTO_LINK_HOST_TERMINATORS: String = "/?#:"

/**
 * Adds an automatic link mark to a plain-text URL at the caret without touching surrounding text.
 *
 * Runs as an isolated input-rule edit so callers such as paste can invoke it after their own group.
 */
internal fun TiptapEditorState.applyEditorAutoLink(
    insertedAt: Int? = null,
    insertedText: String? = null,
): Boolean {
    if (!selection.isCollapsed) return false
    val doc = document
    val position = doc.resolve(selection.focus) ?: return false
    val leaf = doc.leafAtLine(position.lineIndex)
    val content =
        when (val block = leaf.block) {
            is TiptapParagraph -> block.content
            is TiptapHeading -> block.content
            else -> return false
        }
    val line = doc.lines[position.lineIndex]
    val offset = position.offset
    if (offset < 0 || offset > line.text.length) return false
    val rule = detectAutoLinkRange(line.text, offset, insertedAt, insertedText) ?: return false
    if (!isPlainInlineRange(content, rule.start, rule.endExclusive)) return false
    applyInlineRangeRule(
        doc = doc,
        position = position,
        leaf = leaf,
        content = content,
        total = inlineLength(content),
        rule = rule,
    )
    return true
}

private fun detectAutoLinkRange(
    lineText: String,
    offset: Int,
    insertedAt: Int?,
    insertedText: String?,
): RangeInlineRule? {
    val prefix = lineText.substring(0, offset)
    val boundaryTrigger = insertedText == "\n" || insertedText == "\r\n"
    val match =
        detectInsertedAutoLink(lineText, insertedAt, insertedText)
            ?: (if (boundaryTrigger) detectWordBeforeBoundaryAutoLink(prefix) else null)
            ?: detectWhitespaceAutoLink(prefix)
            ?: return null
    return RangeInlineRule(mark = match.link, start = match.start, endExclusive = match.endExclusive)
}

private fun detectInsertedAutoLink(
    lineText: String,
    insertedAt: Int?,
    insertedText: String?,
): AutoLinkMatch? {
    if (insertedAt == null || insertedText.isNullOrEmpty()) return null
    if (insertedAt < 0 || insertedAt + insertedText.length > lineText.length) return null
    if (lineText.substring(insertedAt, insertedAt + insertedText.length) != insertedText) return null
    var from = 0
    var to = insertedText.length
    while (from < to && insertedText[from].isWhitespace()) from++
    while (to > from && insertedText[to - 1].isWhitespace()) to--
    if (from >= to) return null
    val local = detectAutoLinkToken(insertedText.substring(from, to)) ?: return null
    val start = insertedAt + from + local.start
    val endExclusive = insertedAt + from + local.endExclusive
    return AutoLinkMatch(start = start, endExclusive = endExclusive, link = local.link)
}

private fun detectWhitespaceAutoLink(prefix: String): AutoLinkMatch? {
    if (prefix.isEmpty() || !prefix.last().isWhitespace()) return null
    return detectWordBeforeBoundaryAutoLink(prefix)
}

private fun detectWordBeforeBoundaryAutoLink(prefix: String): AutoLinkMatch? {
    if (prefix.isEmpty()) return null
    var wordEnd = prefix.length
    while (wordEnd > 0 && prefix[wordEnd - 1].isWhitespace()) wordEnd--
    if (wordEnd == 0) return null
    var wordStart = wordEnd
    while (wordStart > 0 && !prefix[wordStart - 1].isWhitespace()) wordStart--
    val local = detectAutoLinkToken(prefix.substring(wordStart, wordEnd)) ?: return null
    return AutoLinkMatch(
        start = wordStart + local.start,
        endExclusive = wordStart + local.endExclusive,
        link = local.link,
    )
}

private fun detectAutoLinkToken(text: String): AutoLinkMatch? {
    var start = 0
    var end = text.length
    while (start < end && text[start] in AUTO_LINK_LEADING_PUNCTUATION) start++
    while (start < end) {
        val last = text[end - 1]
        val strip =
            when (last) {
                ')' -> {
                    val candidate = text.substring(start, end)
                    candidate.count { it == '(' } < candidate.count { it == ')' }
                }

                '）' -> {
                    val candidate = text.substring(start, end)
                    candidate.count { it == '（' } < candidate.count { it == '）' }
                }

                else -> {
                    last in AUTO_LINK_TRAILING_PUNCTUATION
                }
            }
        if (!strip) break
        end--
    }
    if (start >= end) return null
    val link = createAutoLinkMark(text.substring(start, end)) ?: return null
    return AutoLinkMatch(start = start, endExclusive = end, link = link)
}

private fun createAutoLinkMark(token: String): TiptapMark.Link? {
    val lower = token.lowercase()
    val href =
        when {
            lower.startsWith("http://") || lower.startsWith("https://") -> token
            lower.startsWith("www.") -> "https://$token"
            else -> return null
        }
    val schemeEnd = href.indexOf("://")
    val hostStart = schemeEnd + 3
    if (schemeEnd < 0 || hostStart >= href.length) return null
    var hostEnd = hostStart
    while (hostEnd < href.length && href[hostEnd] !in AUTO_LINK_HOST_TERMINATORS) hostEnd++
    if (hostEnd <= hostStart) return null
    val host = href.substring(hostStart, hostEnd)
    if (!isAutoLinkAlphanumeric(host.first())) return null
    if (lower.startsWith("www.")) {
        val labels = host.split('.')
        if (labels.size < 3 || labels.any { it.isEmpty() }) return null
    }
    return try {
        TiptapMark.Link(href = href)
    } catch (_: Throwable) {
        null
    }
}

private fun isAutoLinkAlphanumeric(char: Char): Boolean = char in 'a'..'z' || char in 'A'..'Z' || char in '0'..'9'

private fun isEscaped(
    text: String,
    index: Int,
): Boolean {
    var backslashes = 0
    var position = index - 1
    while (position >= 0 && text[position] == '\\') {
        backslashes++
        position--
    }
    return backslashes % 2 == 1
}

private fun isInsideCodeSpan(
    text: String,
    matchIndex: Int,
): Boolean {
    var openRunLength = 0
    var index = 0
    while (index < matchIndex) {
        if (text[index] != '`') {
            index++
            continue
        }
        if (openRunLength == 0 && isEscaped(text, index)) {
            index++
            continue
        }
        var runLength = 0
        while (index < matchIndex && text[index] == '`') {
            runLength++
            index++
        }
        if (openRunLength == 0) {
            openRunLength = runLength
        } else if (runLength == openRunLength) {
            openRunLength = 0
        }
    }
    return openRunLength > 0
}

private fun hasAdjacentCodeMark(
    content: List<TiptapInline>,
    offset: Int,
): Boolean {
    if (content.isEmpty()) return false
    val total = inlineLength(content)
    val before = offset - 1
    if (before in 0 until total && marksAtInlineOffset(content, before).any { it.type == TiptapMark.CODE }) return true
    if (offset in 0 until total && marksAtInlineOffset(content, offset).any { it.type == TiptapMark.CODE }) return true
    return false
}

private fun marksAtInlineOffset(
    content: List<TiptapInline>,
    target: Int,
): List<TiptapMark> {
    var cursor = 0
    for (inline in content) {
        val length = inline.flattenedLength()
        if (length > 0 && target in cursor until (cursor + length)) {
            return when (inline) {
                is TiptapText -> inline.marks
                is TiptapHardBreak -> inline.marks
            }
        }
        cursor += length
    }
    return emptyList()
}
