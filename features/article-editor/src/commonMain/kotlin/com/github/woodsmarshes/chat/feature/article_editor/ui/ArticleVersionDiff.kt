package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.runtime.Immutable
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
import com.github.woodsmarshes.chat.lyricist.Strings

internal enum class RevisionDiffKind {
    REMOVED,
    ADDED,
    NOTE,
}

@Immutable
internal data class RevisionDiffLine(
    val kind: RevisionDiffKind,
    val text: String,
)

@Immutable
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
    strings: Strings,
): RevisionDiffResult {
    val lines = mutableListOf<RevisionDiffLine>()
    if (baseTitle != targetTitle) {
        lines +=
            RevisionDiffLine(
                RevisionDiffKind.REMOVED,
                strings.articleDiffTitleLine(baseTitle.ifBlank { strings.unnamed }),
            )
        lines +=
            RevisionDiffLine(
                RevisionDiffKind.ADDED,
                strings.articleDiffTitleLine(targetTitle.ifBlank { strings.unnamed }),
            )
    }
    val baseBlocks = baseDocument.blocks.mapIndexed { index, block -> DiffBlock(index, block, strings) }
    val targetBlocks = targetDocument.blocks.mapIndexed { index, block -> DiffBlock(index, block, strings) }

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
                        lines +=
                            RevisionDiffLine(
                                RevisionDiffKind.NOTE,
                                strings.articleDiffMovedParagraph(previewText(target.text)),
                            )
                    }
                }

                base.text == target.text -> {
                    if (blockFormatSignature(base.block) != blockFormatSignature(target.block)) {
                        lines +=
                            RevisionDiffLine(
                                RevisionDiffKind.NOTE,
                                strings.articleDiffFormatChanged(previewText(target.text)),
                            )
                    } else if (moved) {
                        lines +=
                            RevisionDiffLine(
                                RevisionDiffKind.NOTE,
                                strings.articleDiffMovedParagraph(previewText(target.text)),
                            )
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
    val strings: Strings,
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

    val text: String = blockDisplayText(block, strings)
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

private fun blockDisplayText(
    block: TiptapBlock,
    strings: Strings,
): String =
    when (block) {
        is TiptapParagraph -> {
            block.flattenedText()
        }

        is TiptapHeading -> {
            "#".repeat(block.level) + " " + block.flattenedText()
        }

        is TiptapBlockquote -> {
            prefixed("> ", blocksDisplayText(block.content, strings))
        }

        is TiptapBulletList -> {
            block.items.joinToString("\n") { item ->
                prefixed("• ", blocksDisplayText(item.content, strings))
            }
        }

        is TiptapOrderedList -> {
            block.items
                .mapIndexed { index, item ->
                    prefixed("${block.start + index}. ", blocksDisplayText(item.content, strings))
                }.joinToString("\n")
        }

        is TiptapTaskList -> {
            block.items.joinToString("\n") { item ->
                prefixed(if (item.checked) "[x] " else "[ ] ", blocksDisplayText(item.content, strings))
            }
        }

        is TiptapCodeBlock -> {
            block.text
        }

        is TiptapImage -> {
            block.alt
                ?.takeIf { it.isNotBlank() }
                ?.let { strings.articleDiffImageWithAlt(it) }
                ?: strings.articleDiffImage
        }

        is TiptapHorizontalRule -> {
            "────────"
        }
    }.ifBlank { strings.articleDiffEmptyParagraph }

private fun blocksDisplayText(
    blocks: List<TiptapBlock>,
    strings: Strings,
): String = blocks.joinToString("\n") { blockDisplayText(it, strings) }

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
    strings: Strings,
): String =
    buildString {
        appendLine("--- $baseLabel")
        appendLine("+++ $targetLabel")
        if (lines.isEmpty()) {
            appendLine(strings.articleDiffClipboardNoChanges)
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
