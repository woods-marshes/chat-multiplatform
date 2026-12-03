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
    )

    private val blocks =
        content.children().map { node ->
            Block(((node as? JsonObject)?.get("attrs") as? JsonObject)?.string("blockId"), node.flatten())
        }

    fun anchor(
        revision: Uuid,
        selection: TextSelection,
    ): TextAnchor? {
        val block = blocks.getOrNull(selection.block) ?: return null
        val (index, start, end, quote) = selection
        if (start < 0 || end > block.text.length || end <= start || quote.length !in 1..1000 || quote.isBlank()) return null
        if (block.text.substring(start, end) != quote || !block.text.isBoundary(start) || !block.text.isBoundary(end)) return null
        return TextAnchor(
            revision,
            block.id,
            TextSelection(index, start, end, quote),
            block.text.substring((start - 32).coerceAtLeast(0).let { if (!block.text.isBoundary(it)) it + 1 else it }, start),
            block.text.substring(end, (end + 32).coerceAtMost(block.text.length).let { if (!block.text.isBoundary(it)) it - 1 else it }),
        )
    }

    fun locate(
        anchor: TextAnchor,
        revision: Uuid,
    ): TextSelection? {
        if (revision == anchor.revisionId) return anchor.selection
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
}

private fun String.isBoundary(index: Int): Boolean = index == 0 || index == length || !this[index].isLowSurrogate()

private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun JsonElement.children(): List<JsonElement> = ((this as? JsonObject)?.get("content") as? JsonArray).orEmpty()

private fun JsonElement.flatten(): String =
    when ((this as? JsonObject)?.string("type")) {
        "text" -> (this as JsonObject).string("text").orEmpty()
        "hardBreak" -> "\n"
        else -> children().joinToString("") { it.flatten() }
    }
