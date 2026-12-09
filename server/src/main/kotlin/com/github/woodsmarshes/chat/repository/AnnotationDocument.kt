package com.github.woodsmarshes.chat.repository

import com.github.woodsmarshes.chat.core.contract.dto.article.TextAnchor
import com.github.woodsmarshes.chat.core.contract.dto.article.TextSelection
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.uuid.Uuid

internal class AnnotationDocument(
    content: JsonElement,
) {
    private data class Block(
        val id: String?,
        val text: String,
        val paragraphs: List<IntRange>,
    )

    private val blocks =
        content.children().map { node ->
            val text = node.flatten()
            val paragraphs = mutableListOf<IntRange>()

            fun visit(
                child: JsonElement,
                offset: Int,
            ): Int {
                val kind = (child as? JsonObject)?.string("type")
                if (kind in setOf("paragraph", "heading", "codeBlock")) {
                    val end = offset + child.flatten().length
                    paragraphs += offset until end
                    return end
                }
                if (child.children().isEmpty()) return offset + child.flatten().length
                return child.children().fold(offset) { next, item -> visit(item, next) }
            }
            visit(node, 0)
            Block(((node as? JsonObject)?.get("attrs") as? JsonObject)?.string("blockId"), text, paragraphs)
        }

    fun withinParagraph(selection: TextSelection): Boolean =
        (selection.endBlock ?: selection.block) == selection.block && selection.end > selection.start &&
            blocks.getOrNull(selection.block)?.paragraphs?.any { selection.start in it && selection.end - 1 in it } == true

    fun anchor(
        revision: Uuid,
        selection: TextSelection,
    ): TextAnchor? {
        val (index, start, end, quote) = selection
        val lastIndex = selection.endBlock ?: index
        if (index !in blocks.indices || lastIndex !in blocks.indices || lastIndex - index !in 0..15) return null
        val block = blocks[index]
        val last = blocks[lastIndex]
        if (start !in 0..block.text.length || end !in 0..last.text.length || quote.length !in 1..1000 || quote.isBlank()) return null
        if (!block.text.isBoundary(start) || !last.text.isBoundary(end)) return null
        val range = blocks.subList(index, lastIndex + 1)
        val expected =
            if (index == lastIndex) {
                if (end <= start) return null
                block.text.substring(start, end)
            } else {
                (
                    listOf(
                        block.text.substring(start),
                    ) + range.drop(1).dropLast(1).map { it.text } + last.text.substring(0, end)
                ).joinToString("\n")
            }
        if (expected != quote) return null
        val ids = range.mapNotNull { it.id }.takeIf { it.size == range.size }.orEmpty()
        return TextAnchor(
            revision,
            block.id,
            selection,
            block.text.substring((start - 32).coerceAtLeast(0).let { if (!block.text.isBoundary(it)) it + 1 else it }, start),
            last.text.substring(end, (end + 32).coerceAtMost(last.text.length).let { if (!last.text.isBoundary(it)) it - 1 else it }),
            ids,
        )
    }

    fun locate(
        anchor: TextAnchor,
        revision: Uuid,
    ): TextSelection? {
        if (revision == anchor.revisionId) return anchor.selection
        if (anchor.selection.endBlock != null && anchor.selection.endBlock != anchor.selection.block) return locateAcrossBlocks(anchor)
        val eligible = if (anchor.blockId == null) blocks.indices.toList() else blocks.indices.filter { blocks[it].id == anchor.blockId }
        if (anchor.blockId != null && eligible.size != 1) return null
        val quote = anchor.selection.quote
        var candidate: TextSelection? = null
        var exact: TextSelection? = null
        var multiple = false
        for (index in eligible) {
            val text = blocks[index].text
            var offset = text.indexOf(quote)
            while (offset >= 0) {
                val end = offset + quote.length
                val match = TextSelection(index, offset, end, quote)
                if (candidate != null) multiple = true else candidate = match
                val hasContext = anchor.before.isNotEmpty() || anchor.after.isNotEmpty()
                if (hasContext && offset >= anchor.before.length && text.startsWith(anchor.before, offset - anchor.before.length) &&
                    text.startsWith(anchor.after, end)
                ) {
                    if (exact != null) return null
                    exact = match
                }
                offset = text.indexOf(quote, offset + 1)
            }
        }
        return if (multiple) exact else candidate
    }

    private fun locateAcrossBlocks(anchor: TextAnchor): TextSelection? {
        val span = checkNotNull(anchor.selection.endBlock) - anchor.selection.block + 1
        if (span !in 2..16) return null
        var result: TextSelection? = null
        for (start in 0..(blocks.size - span)) {
            val part = blocks.subList(start, start + span)
            if (anchor.blockIds.isNotEmpty() && part.map { it.id } != anchor.blockIds) continue
            val texts = part.map { it.text }
            val first = texts.first()
            val last = texts.last()
            val quote = anchor.selection.quote
            val middle =
                texts
                    .drop(1)
                    .dropLast(1)
                    .joinToString("\n", postfix = "\n")
                    .takeIf { span > 2 }
                    .orEmpty()
            for (length in 0..minOf(quote.length - 1, first.length)) {
                if (quote[length] != '\n') continue
                val offset = first.length - length
                if (!quote.regionMatches(0, first, offset, length) || !quote.startsWith(middle, length + 1)) continue
                val tail = quote.substring(length + 1 + middle.length)
                if (!last.startsWith(tail) || !first.isBoundary(offset) || !last.isBoundary(tail.length)) continue
                if (result != null) return null
                result = TextSelection(start, offset, tail.length, quote, start + span - 1)
            }
        }
        return result
    }
}

private val grapheme = Regex("\\X")

private fun String.isBoundary(index: Int): Boolean = index == 0 || index == length || grapheme.findAll(this).any { it.range.first == index }

private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun JsonElement.children(): List<JsonElement> = ((this as? JsonObject)?.get("content") as? JsonArray).orEmpty()

private fun JsonElement.flatten(): String =
    when ((this as? JsonObject)?.string("type")) {
        "text" -> (this as JsonObject).string("text").orEmpty()
        "hardBreak" -> "\n"
        else -> children().joinToString("") { it.flatten() }
    }
