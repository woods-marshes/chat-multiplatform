package com.github.woodsmarshes.chat.core.document.collab

import com.github.woodsmarshes.chat.core.document.TiptapBlock
import com.github.woodsmarshes.chat.core.document.TiptapBlockquote
import com.github.woodsmarshes.chat.core.document.TiptapBulletList
import com.github.woodsmarshes.chat.core.document.TiptapCodeBlock
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapDocumentException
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
import com.github.woodsmarshes.chat.core.document.TiptapTextAlign
import com.github.woodsmarshes.chat.core.yjs.YDoc
import com.github.woodsmarshes.chat.core.yjs.YTextDeltaOp
import com.github.woodsmarshes.chat.core.yjs.YXmlElementType
import com.github.woodsmarshes.chat.core.yjs.YXmlFragment
import com.github.woodsmarshes.chat.core.yjs.YXmlTextType
import kotlinx.serialization.json.JsonPrimitive

/** Names of the Yjs root types used by the collaborative article document. */
object TiptapYjsNames {
    const val FRAGMENT: String = "default"
    const val METADATA: String = "article-metadata"
    const val TITLE: String = "title"
    const val EXCERPT: String = "excerpt"
    const val COVER_IMAGE: String = "coverImage"
}

/** Tiptap node names in the Yjs XML fragment. */
internal object TiptapYjsNodes {
    const val PARAGRAPH = "paragraph"
    const val HEADING = "heading"
    const val BLOCKQUOTE = "blockquote"
    const val BULLET_LIST = "bulletList"
    const val ORDERED_LIST = "orderedList"
    const val TASK_LIST = "taskList"
    const val LIST_ITEM = "listItem"
    const val TASK_ITEM = "taskItem"
    const val CODE_BLOCK = "codeBlock"
    const val IMAGE = "image"
    const val HORIZONTAL_RULE = "horizontalRule"
    const val HARD_BREAK = "hardBreak"
}

/** Reads and writes canonical Tiptap documents as Yjs XML shared types. */
object TiptapYjsCodec {
    fun readDocument(doc: YDoc): TiptapDocument = readFragment(doc.getXmlFragment(TiptapYjsNames.FRAGMENT))

    fun readFragment(fragment: YXmlFragment): TiptapDocument {
        val blocks = fragment.toArray().mapNotNull { readBlock(it) }
        if (blocks.isEmpty()) return TiptapDocument.blank()
        return TiptapDocument(blocks)
    }

    /** Replaces all blocks in the `default` fragment with [document]. */
    fun writeDocument(
        doc: YDoc,
        document: TiptapDocument,
        origin: Any? = null,
    ) {
        doc.transact(origin = origin) {
            val fragment = doc.getXmlFragment(TiptapYjsNames.FRAGMENT)
            if (fragment.length > 0) {
                fragment.delete(0, fragment.length)
            }
            document.blocks.forEach { block -> fragment.push(buildBlock(doc, block)) }
        }
    }

    internal fun buildBlock(
        doc: YDoc,
        block: TiptapBlock,
    ): YXmlElementType {
        val element = doc.createXmlElement(nodeNameOf(block))
        writeBlockAttributes(element, block)
        when (block) {
            is TiptapParagraph -> {
                appendInlineContent(doc, element, block.content)
            }

            is TiptapHeading -> {
                appendInlineContent(doc, element, block.content)
            }

            is TiptapBlockquote -> {
                block.content.forEach { child -> element.push(buildBlock(doc, child)) }
            }

            is TiptapBulletList -> {
                block.items.forEach { item -> element.push(buildListItem(doc, item)) }
            }

            is TiptapOrderedList -> {
                block.items.forEach { item -> element.push(buildListItem(doc, item)) }
            }

            is TiptapTaskList -> {
                block.items.forEach { item -> element.push(buildTaskItem(doc, item)) }
            }

            is TiptapCodeBlock -> {
                if (block.text.isNotEmpty()) {
                    val text = doc.createXmlText()
                    text.insert(0, block.text)
                    element.push(text)
                }
            }

            is TiptapImage -> {
                Unit
            }

            is TiptapHorizontalRule -> {
                Unit
            }
        }
        return element
    }

    internal fun buildListItem(
        doc: YDoc,
        item: TiptapListItem,
    ): YXmlElementType {
        val itemElement = doc.createXmlElement(TiptapYjsNodes.LIST_ITEM)
        item.content.forEach { child -> itemElement.push(buildBlock(doc, child)) }
        return itemElement
    }

    internal fun buildTaskItem(
        doc: YDoc,
        item: TiptapTaskItem,
    ): YXmlElementType {
        val itemElement = doc.createXmlElement(TiptapYjsNodes.TASK_ITEM)
        itemElement.setAttr("checked", item.checked)
        item.content.forEach { child -> itemElement.push(buildBlock(doc, child)) }
        return itemElement
    }

    private fun appendInlineContent(
        doc: YDoc,
        element: YXmlElementType,
        content: List<TiptapInline>,
    ) {
        var textNode: YXmlTextType? = null
        var textOffset = 0

        fun flushText() {
            val current = textNode ?: return
            element.push(current)
            textNode = null
            textOffset = 0
        }

        for (inline in content) {
            when (inline) {
                is TiptapText -> {
                    val text = textNode ?: doc.createXmlText().also { textNode = it }
                    text.insert(
                        index = textOffset,
                        text = inline.text,
                        attributes = marksToYjsAttributes(inline.marks),
                    )
                    textOffset += inline.text.length
                }

                is TiptapHardBreak -> {
                    flushText()
                    val breakElement = doc.createXmlElement(TiptapYjsNodes.HARD_BREAK)
                    marksToYjsAttributes(inline.marks).forEach { (key, value) ->
                        breakElement.setAttr(key, value)
                    }
                    element.push(breakElement)
                }
            }
        }
        flushText()
    }

    internal fun blockAttributes(block: TiptapBlock): Map<String, Any?> {
        val attrs = LinkedHashMap<String, Any?>()
        block.blockId?.let { attrs["blockId"] = it }
        when (block) {
            is TiptapParagraph -> {
                block.textAlign?.let { attrs["textAlign"] = it.wireValue }
            }

            is TiptapHeading -> {
                attrs["level"] = block.level.toLong()
                block.textAlign?.let { attrs["textAlign"] = it.wireValue }
            }

            is TiptapOrderedList -> {
                attrs["start"] = block.start.toLong()
                block.type?.let { attrs["type"] = it }
            }

            is TiptapCodeBlock -> {
                block.language?.let { attrs["language"] = it }
            }

            is TiptapImage -> {
                attrs["src"] = block.src
                block.alt?.let { attrs["alt"] = it }
                block.title?.let { attrs["title"] = it }
                block.width?.let { attrs["width"] = jsonPrimitiveToYjs(it) }
                block.height?.let { attrs["height"] = jsonPrimitiveToYjs(it) }
            }

            is TiptapBlockquote,
            is TiptapBulletList,
            is TiptapTaskList,
            is TiptapHorizontalRule,
            -> {
                Unit
            }
        }
        return attrs
    }

    private fun writeBlockAttributes(
        element: YXmlElementType,
        block: TiptapBlock,
    ) {
        blockAttributes(block).forEach { (key, value) -> element.setAttr(key, value) }
    }

    private fun readBlock(node: Any?): TiptapBlock? {
        val element =
            node as? YXmlElementType
                ?: throw TiptapDocumentException("Unsupported Tiptap Yjs node: ${node?.let { it::class.simpleName }}")
        val blockId = element.getAttr("blockId") as? String
        return when (val name = element.nodeName) {
            TiptapYjsNodes.PARAGRAPH -> {
                TiptapParagraph(
                    blockId = blockId,
                    textAlign = readTextAlign(element),
                    content = readInlineChildren(element),
                )
            }

            TiptapYjsNodes.HEADING -> {
                TiptapHeading(
                    blockId = blockId,
                    textAlign = readTextAlign(element),
                    level = intAttr(element, "level", 1).coerceIn(1, 6),
                    content = readInlineChildren(element),
                )
            }

            TiptapYjsNodes.BLOCKQUOTE -> {
                val content = readBlockChildren(element)
                if (content.isEmpty()) null else TiptapBlockquote(blockId = blockId, content = content)
            }

            TiptapYjsNodes.BULLET_LIST -> {
                val items = readListItems(element)
                if (items.isEmpty()) null else TiptapBulletList(blockId = blockId, items = items)
            }

            TiptapYjsNodes.ORDERED_LIST -> {
                val items = readListItems(element)
                if (items.isEmpty()) {
                    null
                } else {
                    TiptapOrderedList(
                        blockId = blockId,
                        start = intAttr(element, "start", 1),
                        type = element.getAttr("type") as? String,
                        items = items,
                    )
                }
            }

            TiptapYjsNodes.TASK_LIST -> {
                val items = readTaskItems(element)
                if (items.isEmpty()) null else TiptapTaskList(blockId = blockId, items = items)
            }

            TiptapYjsNodes.CODE_BLOCK -> {
                TiptapCodeBlock(
                    blockId = blockId,
                    language = element.getAttr("language") as? String,
                    text = readPlainText(element),
                )
            }

            TiptapYjsNodes.IMAGE -> {
                TiptapImage(
                    blockId = blockId,
                    src =
                        element.getAttr("src") as? String
                            ?: throw TiptapDocumentException("Image node is missing src"),
                    alt = element.getAttr("alt") as? String,
                    title = element.getAttr("title") as? String,
                    width = readJsonPrimitive(element.getAttr("width")),
                    height = readJsonPrimitive(element.getAttr("height")),
                )
            }

            TiptapYjsNodes.HORIZONTAL_RULE -> {
                TiptapHorizontalRule(blockId = blockId)
            }

            else -> {
                throw TiptapDocumentException("Unsupported Tiptap Yjs node: $name")
            }
        }
    }

    private fun readBlockChildren(element: YXmlElementType): List<TiptapBlock> = element.toArray().mapNotNull { readBlock(it) }

    private fun readListItems(element: YXmlElementType): List<TiptapListItem> =
        element.toArray().mapNotNull { node ->
            val item =
                node as? YXmlElementType
                    ?: throw TiptapDocumentException("List item must be an XML element")
            if (item.nodeName != TiptapYjsNodes.LIST_ITEM) {
                throw TiptapDocumentException("Unexpected list child: ${item.nodeName}")
            }
            val content = readBlockChildren(item)
            if (content.isEmpty()) null else TiptapListItem(ensureLeadingParagraph(content))
        }

    private fun readTaskItems(element: YXmlElementType): List<TiptapTaskItem> =
        element.toArray().mapNotNull { node ->
            val item =
                node as? YXmlElementType
                    ?: throw TiptapDocumentException("Task item must be an XML element")
            if (item.nodeName != TiptapYjsNodes.TASK_ITEM) {
                throw TiptapDocumentException("Unexpected task list child: ${item.nodeName}")
            }
            val content = readBlockChildren(item)
            if (content.isEmpty()) {
                null
            } else {
                TiptapTaskItem(
                    checked = booleanAttr(item, "checked", false),
                    content = ensureLeadingParagraph(content),
                )
            }
        }

    private fun ensureLeadingParagraph(content: List<TiptapBlock>): List<TiptapBlock> =
        if (content.firstOrNull() is TiptapParagraph) content else listOf(TiptapParagraph(), *content.toTypedArray())

    private fun readInlineChildren(element: YXmlElementType): List<TiptapInline> {
        val result = mutableListOf<TiptapInline>()
        for (child in element.toArray()) {
            when (child) {
                is YXmlTextType -> {
                    appendDeltaText(child.toDelta().ops, result)
                }

                is YXmlElementType -> {
                    when (child.nodeName) {
                        TiptapYjsNodes.HARD_BREAK -> {
                            result += TiptapHardBreak(readMarks(child.getAttrs()))
                        }

                        else -> {
                            throw TiptapDocumentException(
                                "Unsupported inline element: ${child.nodeName}",
                            )
                        }
                    }
                }

                else -> {
                    throw TiptapDocumentException(
                        "Unsupported inline child: ${child?.let { it::class.simpleName }}",
                    )
                }
            }
        }
        return normalizeInline(result)
    }

    private fun appendDeltaText(
        ops: List<YTextDeltaOp>,
        result: MutableList<TiptapInline>,
    ) {
        for (op in ops) {
            val text = op.insert as? String ?: continue
            if (text.isEmpty()) continue
            result += TiptapText(text, readMarks(op.attributes))
        }
    }

    private fun readPlainText(element: YXmlElementType): String {
        val builder = StringBuilder()
        for (child in element.toArray()) {
            when (child) {
                is YXmlTextType -> {
                    for (op in child.toDelta().ops) {
                        val text = op.insert as? String ?: continue
                        builder.append(text)
                    }
                }

                is YXmlElementType -> {
                    if (child.nodeName == TiptapYjsNodes.HARD_BREAK) builder.append('\n')
                }

                else -> {
                    Unit
                }
            }
        }
        return builder.toString()
    }

    private fun normalizeInline(input: List<TiptapInline>): List<TiptapInline> {
        val result = mutableListOf<TiptapInline>()
        for (inline in input) {
            when (inline) {
                is TiptapText -> {
                    if (inline.text.isEmpty()) continue
                    val marks = canonicalMarks(inline.marks)
                    val previous = result.lastOrNull()
                    if (previous is TiptapText && previous.marks == marks) {
                        result[result.lastIndex] = TiptapText(previous.text + inline.text, marks)
                    } else {
                        result += TiptapText(inline.text, marks)
                    }
                }

                is TiptapHardBreak -> {
                    result += TiptapHardBreak(canonicalMarks(inline.marks))
                }
            }
        }
        return result
    }

    private fun readTextAlign(element: YXmlElementType): TiptapTextAlign? {
        val value = element.getAttr("textAlign") as? String ?: return null
        return TiptapTextAlign.entries.firstOrNull { it.wireValue == value }
    }

    private fun intAttr(
        element: YXmlElementType,
        name: String,
        default: Int,
    ): Int =
        when (val value = element.getAttr(name)) {
            is Number -> value.toInt()
            is String -> value.toIntOrNull() ?: default
            else -> default
        }

    private fun booleanAttr(
        element: YXmlElementType,
        name: String,
        default: Boolean,
    ): Boolean =
        when (val value = element.getAttr(name)) {
            is Boolean -> value
            is String -> value.toBooleanStrictOrNull() ?: default
            is Number -> value.toInt() != 0
            else -> default
        }

    private fun readJsonPrimitive(value: Any?): JsonPrimitive? =
        when (value) {
            is String -> {
                JsonPrimitive(value)
            }

            is Boolean -> {
                JsonPrimitive(value)
            }

            is Number -> {
                val doubleValue = value.toDouble()
                if (doubleValue % 1.0 == 0.0 && !doubleValue.isInfinite()) {
                    JsonPrimitive(value.toLong())
                } else {
                    JsonPrimitive(doubleValue)
                }
            }

            else -> {
                null
            }
        }

    private fun jsonPrimitiveToYjs(value: JsonPrimitive): Any? {
        if (value.isString) return value.content
        value.content.toLongOrNull()?.let { return it }
        value.content.toDoubleOrNull()?.let { return it }
        return value.content
    }

    internal fun marksToYjsAttributes(marks: List<TiptapMark>): Map<String, Any?> {
        if (marks.isEmpty()) return emptyMap()
        val result = LinkedHashMap<String, Any?>(marks.size)
        for (mark in canonicalMarks(marks)) {
            result[mark.type] =
                when (mark) {
                    TiptapMark.Bold,
                    TiptapMark.Italic,
                    TiptapMark.Strike,
                    TiptapMark.Underline,
                    TiptapMark.Code,
                    TiptapMark.Superscript,
                    TiptapMark.Subscript,
                    -> {
                        emptyMap<String, Any?>()
                    }

                    is TiptapMark.Link -> {
                        linkedMapOf(
                            "href" to mark.href,
                            "target" to mark.target,
                            "rel" to mark.rel,
                            "class" to mark.className,
                            "title" to mark.title,
                        )
                    }

                    is TiptapMark.Highlight -> {
                        linkedMapOf("color" to mark.color)
                    }
                }
        }
        return result
    }

    internal fun readMarks(attributes: Map<String, Any?>): List<TiptapMark> {
        if (attributes.isEmpty()) return emptyList()
        val marks = mutableListOf<TiptapMark>()
        for ((key, raw) in attributes) {
            val mark: TiptapMark? =
                when (key) {
                    TiptapMark.BOLD -> if (isMarkEnabled(raw)) TiptapMark.Bold else null
                    TiptapMark.ITALIC -> if (isMarkEnabled(raw)) TiptapMark.Italic else null
                    TiptapMark.STRIKE -> if (isMarkEnabled(raw)) TiptapMark.Strike else null
                    TiptapMark.UNDERLINE -> if (isMarkEnabled(raw)) TiptapMark.Underline else null
                    TiptapMark.CODE -> if (isMarkEnabled(raw)) TiptapMark.Code else null
                    TiptapMark.SUPERSCRIPT -> if (isMarkEnabled(raw)) TiptapMark.Superscript else null
                    TiptapMark.SUBSCRIPT -> if (isMarkEnabled(raw)) TiptapMark.Subscript else null
                    TiptapMark.LINK -> readLinkMark(raw)
                    TiptapMark.HIGHLIGHT -> readHighlightMark(raw)
                    else -> null
                }
            if (mark != null) marks += mark
        }
        return canonicalMarks(marks)
    }

    private fun isMarkEnabled(raw: Any?): Boolean = raw != null && raw != false

    private fun readLinkMark(raw: Any?): TiptapMark.Link? {
        val map = raw as? Map<*, *> ?: return null
        val href = map["href"] as? String ?: return null
        return TiptapMark.Link(
            href = href,
            target = map["target"] as? String,
            rel = map["rel"] as? String,
            className = (map["class"] as? String) ?: (map["className"] as? String),
            title = map["title"] as? String,
        )
    }

    private fun readHighlightMark(raw: Any?): TiptapMark.Highlight? {
        if (!isMarkEnabled(raw)) return null
        val map = raw as? Map<*, *> ?: return TiptapMark.Highlight(null)
        return TiptapMark.Highlight(map["color"] as? String)
    }

    private fun canonicalMarks(marks: List<TiptapMark>): List<TiptapMark> {
        if (marks.isEmpty()) return emptyList()
        if (marks.size == 1) return marks
        val byType = LinkedHashMap<String, TiptapMark>(marks.size)
        for (mark in marks) {
            byType[mark.type] = mark
        }
        if (byType.containsKey(TiptapMark.CODE)) return listOf(TiptapMark.Code)
        return byType.values.sortedBy { mark -> TiptapMark.order.indexOf(mark.type) }
    }

    private fun nodeNameOf(block: TiptapBlock): String =
        when (block) {
            is TiptapParagraph -> TiptapYjsNodes.PARAGRAPH
            is TiptapHeading -> TiptapYjsNodes.HEADING
            is TiptapBlockquote -> TiptapYjsNodes.BLOCKQUOTE
            is TiptapBulletList -> TiptapYjsNodes.BULLET_LIST
            is TiptapOrderedList -> TiptapYjsNodes.ORDERED_LIST
            is TiptapTaskList -> TiptapYjsNodes.TASK_LIST
            is TiptapCodeBlock -> TiptapYjsNodes.CODE_BLOCK
            is TiptapImage -> TiptapYjsNodes.IMAGE
            is TiptapHorizontalRule -> TiptapYjsNodes.HORIZONTAL_RULE
        }
}
