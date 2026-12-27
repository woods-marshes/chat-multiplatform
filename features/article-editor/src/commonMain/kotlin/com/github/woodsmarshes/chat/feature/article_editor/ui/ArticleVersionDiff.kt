package com.github.woodsmarshes.chat.feature.articleeditor.ui

import com.github.woodsmarshes.chat.core.document.TiptapBlock
import com.github.woodsmarshes.chat.core.document.TiptapBlockquote
import com.github.woodsmarshes.chat.core.document.TiptapBulletList
import com.github.woodsmarshes.chat.core.document.TiptapCodeBlock
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapHardBreak
import com.github.woodsmarshes.chat.core.document.TiptapHeading
import com.github.woodsmarshes.chat.core.document.TiptapHorizontalRule
import com.github.woodsmarshes.chat.core.document.TiptapImage
import com.github.woodsmarshes.chat.core.document.TiptapInline
import com.github.woodsmarshes.chat.core.document.TiptapOrderedList
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapTaskList
import com.github.woodsmarshes.chat.core.document.TiptapText
import com.github.woodsmarshes.chat.core.document.flattenedText

internal enum class RevisionDiffKind {
    REMOVED,
    ADDED,
    NOTE,
}

internal data class RevisionDiffLine(
    val kind: RevisionDiffKind,
    val text: String,
)

internal data class RevisionDiffResult(
    val lines: List<RevisionDiffLine>,
) {
    val addedCount: Int
        get() = lines.count { it.kind == RevisionDiffKind.ADDED }

    val removedCount: Int
        get() = lines.count { it.kind == RevisionDiffKind.REMOVED }

    val isEmpty: Boolean
        get() = lines.isEmpty()
}

/**
 * Builds a block-level diff from [base] (typically the current draft) to [target] (an older or
 * proposal version). Removed lines belong to the base; added lines belong to the target.
 */
internal fun buildRevisionDiff(
    baseTitle: String,
    baseDocument: TiptapDocument,
    targetTitle: String,
    targetDocument: TiptapDocument,
): RevisionDiffResult {
    val lines = mutableListOf<RevisionDiffLine>()
    if (baseTitle != targetTitle) {
        lines += RevisionDiffLine(RevisionDiffKind.REMOVED, "标题：${baseTitle.ifBlank { "未命名" }}")
        lines += RevisionDiffLine(RevisionDiffKind.ADDED, "标题：${targetTitle.ifBlank { "未命名" }}")
    }
    val baseBlocks = baseDocument.blocks.mapIndexed { index, block -> DiffBlock(index, block) }
    val targetBlocks = targetDocument.blocks.mapIndexed { index, block -> DiffBlock(index, block) }

    val pairs = matchBlocks(baseBlocks, targetBlocks)
    val baseIndexByTarget = pairs.entries.associate { (target, base) -> target to base }
    val matchedBase = pairs.values.toSet()

    var cursor = 0
    var maxMatchedBaseIndex = -1
    targetBlocks.forEach { target ->
        val baseIndex = baseIndexByTarget[target.index]
        if (baseIndex != null) {
            if (baseIndex >= cursor) {
                while (cursor < baseIndex) {
                    if (cursor !in matchedBase) {
                        val removed = baseBlocks[cursor]
                        lines += RevisionDiffLine(RevisionDiffKind.REMOVED, removed.text)
                    }
                    cursor++
                }
                cursor = baseIndex + 1
            }
            val base = baseBlocks[baseIndex]
            val moved = baseIndex < maxMatchedBaseIndex
            maxMatchedBaseIndex = maxOf(maxMatchedBaseIndex, baseIndex)
            when {
                base.block == target.block -> {
                    if (moved) {
                        lines += RevisionDiffLine(RevisionDiffKind.NOTE, "移动段落：${previewText(target.text)}")
                    }
                }

                base.text == target.text -> {
                    if (blockFormatSignature(base.block) != blockFormatSignature(target.block)) {
                        lines +=
                            RevisionDiffLine(
                                RevisionDiffKind.NOTE,
                                "格式或属性变化：${previewText(target.text)}",
                            )
                    } else if (moved) {
                        lines += RevisionDiffLine(RevisionDiffKind.NOTE, "移动段落：${previewText(target.text)}")
                    }
                }

                else -> {
                    lines += RevisionDiffLine(RevisionDiffKind.REMOVED, base.text)
                    lines += RevisionDiffLine(RevisionDiffKind.ADDED, target.text)
                }
            }
        } else {
            lines += RevisionDiffLine(RevisionDiffKind.ADDED, target.text)
        }
    }
    while (cursor < baseBlocks.size) {
        if (cursor !in matchedBase) {
            lines += RevisionDiffLine(RevisionDiffKind.REMOVED, baseBlocks[cursor].text)
        }
        cursor++
    }
    return RevisionDiffResult(lines)
}

private data class DiffBlock(
    val index: Int,
    val block: TiptapBlock,
) {
    val blockId: String? = block.blockId

    val typeKey: String =
        when (block) {
            is TiptapParagraph -> "paragraph"
            is TiptapHeading -> "heading:${block.level}"
            is TiptapBlockquote -> "blockquote"
            is TiptapBulletList -> "bulletList"
            is TiptapOrderedList -> "orderedList"
            is TiptapTaskList -> "taskList"
            is TiptapCodeBlock -> "codeBlock"
            is TiptapImage -> "image"
            is TiptapHorizontalRule -> "horizontalRule"
        }

    val text: String = blockDisplayText(block)
}

/** Returns mapping from target block index to base block index. */
private fun matchBlocks(
    base: List<DiffBlock>,
    target: List<DiffBlock>,
): Map<Int, Int> {
    val result = linkedMapOf<Int, Int>()
    val matchedBase = mutableSetOf<Int>()
    val baseByBlockId = mutableMapOf<String, Int>()
    base.forEach { block ->
        val id = block.blockId
        if (id != null && id !in baseByBlockId) baseByBlockId[id] = block.index
    }
    target.forEach { block ->
        val id = block.blockId ?: return@forEach
        val baseIndex = baseByBlockId[id] ?: return@forEach
        if (baseIndex !in matchedBase) {
            result[block.index] = baseIndex
            matchedBase += baseIndex
        }
    }
    // Legacy blocks without IDs: match identical type and text before falling back to position.
    val legacyBuckets = mutableMapOf<String, MutableList<Int>>()
    base.forEach { block ->
        if (block.index !in matchedBase) {
            legacyBuckets.getOrPut(block.typeKey + "\u0000" + block.text) { mutableListOf() }.add(block.index)
        }
    }
    target.forEach { block ->
        if (block.index in result) return@forEach
        val candidates = legacyBuckets[block.typeKey + "\u0000" + block.text] ?: return@forEach
        while (candidates.isNotEmpty() && candidates.first() in matchedBase) {
            candidates.removeAt(0)
        }
        val baseIndex = candidates.firstOrNull() ?: return@forEach
        val baseBlock = base[baseIndex]
        if (baseBlock.blockId == null || block.blockId == null) {
            result[block.index] = baseIndex
            matchedBase += baseIndex
            candidates.removeAt(0)
        }
    }
    target.forEach { block ->
        if (block.index in result) return@forEach
        val baseBlock = base.getOrNull(block.index) ?: return@forEach
        if (
            baseBlock.index !in matchedBase &&
            baseBlock.typeKey == block.typeKey &&
            (baseBlock.blockId == null || block.blockId == null)
        ) {
            result[block.index] = baseBlock.index
            matchedBase += baseBlock.index
        }
    }
    return result
}

private fun blockDisplayText(block: TiptapBlock): String =
    when (block) {
        is TiptapParagraph -> {
            block.flattenedText()
        }

        is TiptapHeading -> {
            "#".repeat(block.level) + " " + block.flattenedText()
        }

        is TiptapBlockquote -> {
            prefixed("> ", blocksDisplayText(block.content))
        }

        is TiptapBulletList -> {
            block.items.joinToString("\n") { item ->
                prefixed("• ", blocksDisplayText(item.content))
            }
        }

        is TiptapOrderedList -> {
            block.items
                .mapIndexed { index, item ->
                    prefixed("${block.start + index}. ", blocksDisplayText(item.content))
                }.joinToString("\n")
        }

        is TiptapTaskList -> {
            block.items.joinToString("\n") { item ->
                prefixed(if (item.checked) "[x] " else "[ ] ", blocksDisplayText(item.content))
            }
        }

        is TiptapCodeBlock -> {
            block.text
        }

        is TiptapImage -> {
            "[图片${block.alt?.takeIf { it.isNotBlank() }?.let { "：$it" }.orEmpty()}]"
        }

        is TiptapHorizontalRule -> {
            "────────"
        }
    }.ifBlank { "（空段落）" }

private fun blocksDisplayText(blocks: List<TiptapBlock>): String = blocks.joinToString("\n") { blockDisplayText(it) }

private fun blockFormatSignature(block: TiptapBlock): String =
    when (block) {
        is TiptapParagraph -> {
            "p:${block.textAlign}:${inlineSignature(block.content)}"
        }

        is TiptapHeading -> {
            "h${block.level}:${block.textAlign}:${inlineSignature(block.content)}"
        }

        is TiptapBlockquote -> {
            "q:" + block.content.joinToString(";") { child -> blockFormatSignature(child) }
        }

        is TiptapBulletList -> {
            "ul:" +
                block.items.joinToString(";") { item ->
                    item.content.joinToString(",") { child -> blockFormatSignature(child) }
                }
        }

        is TiptapOrderedList -> {
            "ol:${block.start}:${block.type}:" +
                block.items.joinToString(";") { item ->
                    item.content.joinToString(",") { child -> blockFormatSignature(child) }
                }
        }

        is TiptapTaskList -> {
            "tl:" +
                block.items.joinToString(";") { item ->
                    "${item.checked}:" +
                        item.content.joinToString(",") { child -> blockFormatSignature(child) }
                }
        }

        is TiptapCodeBlock -> {
            "code:${block.language}:${block.text}"
        }

        is TiptapImage -> {
            "img:${block.src}:${block.alt}:${block.title}:${block.width}:${block.height}"
        }

        is TiptapHorizontalRule -> {
            "hr"
        }
    }

private fun inlineSignature(content: List<TiptapInline>): String {
    val runs = mutableListOf<Pair<String, String>>()

    fun append(
        marksKey: String,
        text: String,
    ) {
        if (text.isEmpty()) return
        val last = runs.lastOrNull()
        if (last != null && last.first == marksKey) {
            runs[runs.lastIndex] = marksKey to (last.second + text)
        } else {
            runs += marksKey to text
        }
    }

    for (inline in content) {
        when (inline) {
            is TiptapText -> {
                val marks =
                    inline.marks
                        .map { it.toString() }
                        .sorted()
                        .joinToString("+")
                append(marks, inline.text)
            }

            is TiptapHardBreak -> {
                val marks =
                    inline.marks
                        .map { it.toString() }
                        .sorted()
                        .joinToString("+")
                append("br+$marks", "\n")
            }
        }
    }
    return runs.joinToString("|") { (marks, text) -> "$marks=$text" }
}

private fun prefixed(
    prefix: String,
    text: String,
): String {
    val indent = " ".repeat(prefix.length)
    return text
        .lineSequence()
        .mapIndexed { index, line ->
            if (index == 0) "$prefix$line" else "$indent$line"
        }.joinToString("\n")
}

private fun previewText(text: String): String {
    val compact = text.replace(Regex("\\s+"), " ").trim()
    return if (compact.length <= 72) compact else compact.take(72).trimEnd() + "…"
}

internal fun RevisionDiffResult.asClipboardText(
    baseLabel: String,
    targetLabel: String,
): String =
    buildString {
        appendLine("--- $baseLabel")
        appendLine("+++ $targetLabel")
        if (lines.isEmpty()) {
            appendLine("与当前版本没有差异。")
        } else {
            for (line in lines) {
                val prefix =
                    when (line.kind) {
                        RevisionDiffKind.REMOVED -> "- "
                        RevisionDiffKind.ADDED -> "+ "
                        RevisionDiffKind.NOTE -> "! "
                    }
                append(prefix)
                appendLine(line.text)
            }
        }
    }.trimEnd()
