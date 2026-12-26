package com.github.woodsmarshes.chat.core.document

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/**
 * Strict codec for the persisted Tiptap/ProseMirror document JSON.
 *
 * Decoding rejects unknown fields, unknown attributes, malformed content nesting and unsafe
 * link/image URLs. Encoding produces the canonical Tiptap JSON shape: schema defaults are filled,
 * marks are sorted by schema rank and adjacent text nodes with equal marks are merged.
 */
object TiptapCodec {
    private val parserJson = Json { isLenient = false }

    private val nodeKeys = setOf("type", "attrs", "content", "marks", "text")
    private val markKeys = setOf("type", "attrs")
    private val emptyAttrs = JsonObject(emptyMap())

    private val blankSentinels: Set<JsonObject> =
        setOf(
            JsonObject(emptyMap()),
            buildJsonObject { put("type", TiptapSchema.DOC) },
            buildJsonObject {
                put("type", TiptapSchema.DOC)
                put("content", JsonArray(emptyList()))
            },
        )

    fun decode(json: String): TiptapDocument =
        try {
            decode(parserJson.parseToJsonElement(json))
        } catch (error: TiptapDocumentException) {
            throw error
        } catch (error: Exception) {
            throw TiptapDocumentException("Invalid Tiptap JSON: ${error.message}", error)
        }

    fun decode(element: JsonElement): TiptapDocument {
        val root = element as? JsonObject ?: throw TiptapDocumentException("Expected a document object")
        if (root in blankSentinels) return TiptapDocument.blank()
        rejectUnknownKeys(root, nodeKeys, "$")
        val type = root.stringField("type", "$")
        if (type != TiptapSchema.DOC) throw TiptapDocumentException("Expected a document")
        if (root.containsKey("text")) throw TiptapDocumentException("$: Unexpected text field on document")
        val attrs = root.attrsObject("$") ?: emptyAttrs
        rejectUnknownAttrs(attrs, emptySet(), "$")
        val marks = parseMarksField(root, "$")
        if (marks.isNotEmpty()) throw TiptapDocumentException("$: Unsupported marks on document")
        val content =
            root["content"] as? JsonArray
                ?: throw TiptapDocumentException("$: A document requires a block array")
        if (content.isEmpty()) throw TiptapDocumentException("$: Invalid content for node doc: empty content")
        val blocks =
            content.mapIndexed { index, child ->
                parseBlock(child, TiptapSchema.DOC, "$.content[$index]")
            }
        return TiptapDocument(blocks)
    }

    fun canonicalize(json: JsonElement): JsonObject = encode(decode(json))

    fun canonicalize(json: String): JsonObject = encode(decode(json))

    fun encode(document: TiptapDocument): JsonObject =
        buildJsonObject {
            put("type", TiptapSchema.DOC)
            put("content", JsonArray(document.blocks.map(::encodeBlock)))
        }

    fun encodeToString(document: TiptapDocument): String = parserJson.encodeToString(JsonElement.serializer(), encode(document))

    private fun parseBlock(
        element: JsonElement,
        parentType: String,
        path: String,
    ): TiptapBlock {
        val node = element as? JsonObject ?: throw TiptapDocumentException("$path: Expected a node object")
        rejectUnknownKeys(node, nodeKeys, path)
        val type = node.stringField("type", path)
        if (type !in TiptapSchema.blockNodeNames) {
            throw TiptapDocumentException("$path: Invalid content for node $parentType: <$type>")
        }
        if (node.containsKey("text")) {
            throw TiptapDocumentException("$path: Unexpected text field for node '$type'")
        }
        rejectBlockMarks(node, type, path)
        return when (type) {
            TiptapSchema.PARAGRAPH -> parseParagraph(node, path)
            TiptapSchema.HEADING -> parseHeading(node, path)
            TiptapSchema.BLOCKQUOTE -> parseBlockquote(node, path)
            TiptapSchema.BULLET_LIST -> parseBulletList(node, path)
            TiptapSchema.ORDERED_LIST -> parseOrderedList(node, path)
            TiptapSchema.TASK_LIST -> parseTaskList(node, path)
            TiptapSchema.CODE_BLOCK -> parseCodeBlock(node, path)
            TiptapSchema.IMAGE -> parseImage(node, path)
            TiptapSchema.HORIZONTAL_RULE -> parseHorizontalRule(node, path)
            else -> throw TiptapDocumentException("$path: Invalid content for node $parentType: <$type>")
        }
    }

    private fun parseParagraph(
        node: JsonObject,
        path: String,
    ): TiptapParagraph {
        val attrs = node.attrsObject(path) ?: emptyAttrs
        rejectUnknownAttrs(attrs, setOf("blockId", "textAlign"), path)
        return TiptapParagraph(
            blockId = attrs.nullableString("blockId", null, path),
            textAlign = attrs.textAlignAttr(path),
            content = parseInlineContent(node, TiptapSchema.PARAGRAPH, path),
        )
    }

    private fun parseHeading(
        node: JsonObject,
        path: String,
    ): TiptapHeading {
        val attrs = node.attrsObject(path) ?: emptyAttrs
        rejectUnknownAttrs(attrs, setOf("blockId", "textAlign", "level"), path)
        val level = attrs.intAttr("level", 1, path)
        if (level !in 1..6) throw TiptapDocumentException("$path: Invalid heading level $level")
        return TiptapHeading(
            blockId = attrs.nullableString("blockId", null, path),
            textAlign = attrs.textAlignAttr(path),
            level = level,
            content = parseInlineContent(node, TiptapSchema.HEADING, path),
        )
    }

    private fun parseBlockquote(
        node: JsonObject,
        path: String,
    ): TiptapBlockquote {
        val attrs = node.attrsObject(path) ?: emptyAttrs
        rejectUnknownAttrs(attrs, setOf("blockId"), path)
        return TiptapBlockquote(
            blockId = attrs.nullableString("blockId", null, path),
            content = parseBlockContent(node, TiptapSchema.BLOCKQUOTE, path, requireNonEmpty = true),
        )
    }

    private fun parseBulletList(
        node: JsonObject,
        path: String,
    ): TiptapBulletList {
        val attrs = node.attrsObject(path) ?: emptyAttrs
        rejectUnknownAttrs(attrs, setOf("blockId"), path)
        val content = contentArray(node, TiptapSchema.BULLET_LIST, path, requireNonEmpty = true)
        val items =
            content.mapIndexed { index, child ->
                parseListItem(child, TiptapSchema.BULLET_LIST, "$path.content[$index]")
            }
        return TiptapBulletList(
            blockId = attrs.nullableString("blockId", null, path),
            items = items,
        )
    }

    private fun parseOrderedList(
        node: JsonObject,
        path: String,
    ): TiptapOrderedList {
        val attrs = node.attrsObject(path) ?: emptyAttrs
        rejectUnknownAttrs(attrs, setOf("blockId", "start", "type"), path)
        val content = contentArray(node, TiptapSchema.ORDERED_LIST, path, requireNonEmpty = true)
        val items =
            content.mapIndexed { index, child ->
                parseListItem(child, TiptapSchema.ORDERED_LIST, "$path.content[$index]")
            }
        return TiptapOrderedList(
            blockId = attrs.nullableString("blockId", null, path),
            start = attrs.intAttr("start", 1, path),
            type = attrs.nullableString("type", null, path),
            items = items,
        )
    }

    private fun parseTaskList(
        node: JsonObject,
        path: String,
    ): TiptapTaskList {
        val attrs = node.attrsObject(path) ?: emptyAttrs
        rejectUnknownAttrs(attrs, setOf("blockId"), path)
        val content = contentArray(node, TiptapSchema.TASK_LIST, path, requireNonEmpty = true)
        val items =
            content.mapIndexed { index, child ->
                parseTaskItem(child, "$path.content[$index]")
            }
        return TiptapTaskList(
            blockId = attrs.nullableString("blockId", null, path),
            items = items,
        )
    }

    private fun parseListItem(
        element: JsonElement,
        parentType: String,
        path: String,
    ): TiptapListItem {
        val node = element as? JsonObject ?: throw TiptapDocumentException("$path: Expected a node object")
        rejectUnknownKeys(node, nodeKeys, path)
        val type = node.stringField("type", path)
        if (type != TiptapSchema.LIST_ITEM) {
            throw TiptapDocumentException("$path: Invalid content for node $parentType: <$type>")
        }
        if (node.containsKey("text")) throw TiptapDocumentException("$path: Unexpected text field for node '$type'")
        rejectBlockMarks(node, type, path)
        val attrs = node.attrsObject(path) ?: emptyAttrs
        rejectUnknownAttrs(attrs, emptySet(), path)
        val content = contentArray(node, type, path, requireNonEmpty = true)
        val blocks =
            content.mapIndexed { index, child ->
                parseBlock(child, type, "$path.content[$index]")
            }
        if (blocks.first() !is TiptapParagraph) {
            throw TiptapDocumentException("$path: Invalid content for node $type: first child must be a paragraph")
        }
        return TiptapListItem(blocks)
    }

    private fun parseTaskItem(
        element: JsonElement,
        path: String,
    ): TiptapTaskItem {
        val node = element as? JsonObject ?: throw TiptapDocumentException("$path: Expected a node object")
        rejectUnknownKeys(node, nodeKeys, path)
        val type = node.stringField("type", path)
        if (type != TiptapSchema.TASK_ITEM) {
            throw TiptapDocumentException("$path: Invalid content for node ${TiptapSchema.TASK_LIST}: <$type>")
        }
        if (node.containsKey("text")) throw TiptapDocumentException("$path: Unexpected text field for node '$type'")
        rejectBlockMarks(node, type, path)
        val attrs = node.attrsObject(path) ?: emptyAttrs
        rejectUnknownAttrs(attrs, setOf("checked"), path)
        val content = contentArray(node, type, path, requireNonEmpty = true)
        val blocks =
            content.mapIndexed { index, child ->
                parseBlock(child, type, "$path.content[$index]")
            }
        if (blocks.first() !is TiptapParagraph) {
            throw TiptapDocumentException("$path: Invalid content for node $type: first child must be a paragraph")
        }
        return TiptapTaskItem(
            checked = attrs.booleanAttr("checked", false, path),
            content = blocks,
        )
    }

    private fun parseCodeBlock(
        node: JsonObject,
        path: String,
    ): TiptapCodeBlock {
        val attrs = node.attrsObject(path) ?: emptyAttrs
        rejectUnknownAttrs(attrs, setOf("blockId", "language"), path)
        val text = StringBuilder()
        if (node.containsKey("content")) {
            val content =
                node["content"] as? JsonArray
                    ?: throw TiptapDocumentException("$path: Expected an array for content")
            content.forEachIndexed { index, child ->
                val childPath = "$path.content[$index]"
                val textNode =
                    child as? JsonObject
                        ?: throw TiptapDocumentException("$childPath: Expected a text node")
                rejectUnknownKeys(textNode, nodeKeys, childPath)
                val childType = textNode.stringField("type", childPath)
                if (childType != TiptapSchema.TEXT) {
                    throw TiptapDocumentException("$childPath: Invalid content for node codeBlock: <$childType>")
                }
                if (textNode.containsKey("content")) {
                    throw TiptapDocumentException("$childPath: Unexpected content for text node")
                }
                val childAttrs = textNode.attrsObject(childPath) ?: emptyAttrs
                rejectUnknownAttrs(childAttrs, emptySet(), childPath)
                val marks = parseMarksField(textNode, childPath)
                if (marks.isNotEmpty()) {
                    throw TiptapDocumentException("$childPath: Marks are not allowed inside a code block")
                }
                val value = textNode.requiredString("text", childPath, "Missing text")
                if (value.isEmpty()) throw TiptapDocumentException("$childPath: Empty text nodes are not allowed")
                text.append(value)
            }
        }
        return TiptapCodeBlock(
            blockId = attrs.nullableString("blockId", null, path),
            language = attrs.nullableString("language", null, path),
            text = text.toString(),
        )
    }

    private fun parseImage(
        node: JsonObject,
        path: String,
    ): TiptapImage {
        val attrs = node.attrsObject(path) ?: emptyAttrs
        rejectUnknownAttrs(attrs, setOf("blockId", "src", "alt", "title", "width", "height"), path)
        val src = attrs.requiredString("src", path, "Unsupported image source")
        if (!TiptapUrls.isSafeMedia(src)) throw TiptapDocumentException("$path: Unsupported image source")
        rejectNonEmptyContent(node, TiptapSchema.IMAGE, path)
        return TiptapImage(
            blockId = attrs.nullableString("blockId", null, path),
            src = src,
            alt = attrs.nullableString("alt", null, path),
            title = attrs.nullableString("title", null, path),
            width = attrs.imageDimensionAttr("width", path),
            height = attrs.imageDimensionAttr("height", path),
        )
    }

    private fun parseHorizontalRule(
        node: JsonObject,
        path: String,
    ): TiptapHorizontalRule {
        val attrs = node.attrsObject(path) ?: emptyAttrs
        rejectUnknownAttrs(attrs, setOf("blockId"), path)
        rejectNonEmptyContent(node, TiptapSchema.HORIZONTAL_RULE, path)
        return TiptapHorizontalRule(attrs.nullableString("blockId", null, path))
    }

    private fun rejectNonEmptyContent(
        node: JsonObject,
        type: String,
        path: String,
    ) {
        if (!node.containsKey("content")) return
        val content =
            node["content"] as? JsonArray
                ?: throw TiptapDocumentException("$path: Expected an array for content")
        if (content.isNotEmpty()) {
            throw TiptapDocumentException("$path: Invalid content for node $type")
        }
    }

    private fun contentArray(
        node: JsonObject,
        parentType: String,
        path: String,
        requireNonEmpty: Boolean,
    ): JsonArray {
        val content =
            node["content"] as? JsonArray
                ?: throw TiptapDocumentException("$path: Expected an array for content")
        if (requireNonEmpty && content.isEmpty()) {
            throw TiptapDocumentException("$path: Invalid content for node $parentType: empty content")
        }
        return content
    }

    private fun parseBlockContent(
        node: JsonObject,
        parentType: String,
        path: String,
        requireNonEmpty: Boolean,
    ): List<TiptapBlock> {
        val content = contentArrayOrEmpty(node, path)
        if (requireNonEmpty && content.isEmpty()) {
            throw TiptapDocumentException("$path: Invalid content for node $parentType: empty content")
        }
        return content.mapIndexed { index, child ->
            parseBlock(child, parentType, "$path.content[$index]")
        }
    }

    private fun contentArrayOrEmpty(
        node: JsonObject,
        path: String,
    ): JsonArray {
        if (!node.containsKey("content")) return JsonArray(emptyList())
        return node["content"] as? JsonArray
            ?: throw TiptapDocumentException("$path: Expected an array for content")
    }

    private fun parseInlineContent(
        node: JsonObject,
        parentType: String,
        path: String,
    ): List<TiptapInline> {
        val content = contentArrayOrEmpty(node, path)
        val inline =
            content.mapIndexed { index, child ->
                parseInline(child, parentType, "$path.content[$index]")
            }
        return normalizeInline(inline, path)
    }

    private fun parseInline(
        element: JsonElement,
        parentType: String,
        path: String,
    ): TiptapInline {
        val node = element as? JsonObject ?: throw TiptapDocumentException("$path: Expected a node object")
        rejectUnknownKeys(node, nodeKeys, path)
        val type = node.stringField("type", path)
        return when (type) {
            TiptapSchema.TEXT -> parseText(node, parentType, path)
            TiptapSchema.HARD_BREAK -> parseHardBreak(node, parentType, path)
            else -> throw TiptapDocumentException("$path: Invalid content for node $parentType: <$type>")
        }
    }

    private fun parseText(
        node: JsonObject,
        parentType: String,
        path: String,
    ): TiptapText {
        if (parentType != TiptapSchema.PARAGRAPH && parentType != TiptapSchema.HEADING) {
            throw TiptapDocumentException("$path: Invalid content for node $parentType: <text>")
        }
        if (node.containsKey("content")) throw TiptapDocumentException("$path: Unexpected content for text node")
        val attrs = node.attrsObject(path) ?: emptyAttrs
        rejectUnknownAttrs(attrs, emptySet(), path)
        val text = node.requiredString("text", path, "Missing text")
        if (text.isEmpty()) throw TiptapDocumentException("$path: Empty text nodes are not allowed")
        return TiptapText(
            text = text,
            marks = parseMarksField(node, path),
        )
    }

    private fun parseHardBreak(
        node: JsonObject,
        parentType: String,
        path: String,
    ): TiptapHardBreak {
        if (parentType != TiptapSchema.PARAGRAPH && parentType != TiptapSchema.HEADING) {
            throw TiptapDocumentException("$path: Invalid content for node $parentType: <hardBreak>")
        }
        if (node.containsKey("text")) throw TiptapDocumentException("$path: Unexpected text for hardBreak")
        val attrs = node.attrsObject(path) ?: emptyAttrs
        rejectUnknownAttrs(attrs, emptySet(), path)
        rejectNonEmptyContent(node, TiptapSchema.HARD_BREAK, path)
        return TiptapHardBreak(marks = parseMarksField(node, path))
    }

    private fun rejectBlockMarks(
        node: JsonObject,
        type: String,
        path: String,
    ) {
        val marks = parseMarksField(node, path)
        if (marks.isNotEmpty()) {
            throw TiptapDocumentException("$path: Invalid collection of marks for node $type")
        }
    }

    private fun parseMarksField(
        node: JsonObject,
        path: String,
    ): List<TiptapMark> {
        if (!node.containsKey("marks")) return emptyList()
        val raw =
            node["marks"] as? JsonArray
                ?: throw TiptapDocumentException("$path: Expected an array for marks")
        val marks =
            raw.mapIndexed { index, item ->
                parseMark(item, "$path.marks[$index]")
            }
        return normalizeMarks(marks, path)
    }

    private fun parseMark(
        element: JsonElement,
        path: String,
    ): TiptapMark {
        val node = element as? JsonObject ?: throw TiptapDocumentException("$path: Expected a mark object")
        rejectUnknownKeys(node, markKeys, path)
        val type = node.stringField("type", path)
        val attrs = node.attrsObject(path) ?: emptyAttrs
        return when (type) {
            TiptapMark.BOLD -> {
                rejectUnknownAttrs(attrs, emptySet(), path)
                TiptapMark.Bold
            }

            TiptapMark.ITALIC -> {
                rejectUnknownAttrs(attrs, emptySet(), path)
                TiptapMark.Italic
            }

            TiptapMark.STRIKE -> {
                rejectUnknownAttrs(attrs, emptySet(), path)
                TiptapMark.Strike
            }

            TiptapMark.UNDERLINE -> {
                rejectUnknownAttrs(attrs, emptySet(), path)
                TiptapMark.Underline
            }

            TiptapMark.CODE -> {
                rejectUnknownAttrs(attrs, emptySet(), path)
                TiptapMark.Code
            }

            TiptapMark.SUPERSCRIPT -> {
                rejectUnknownAttrs(attrs, emptySet(), path)
                TiptapMark.Superscript
            }

            TiptapMark.SUBSCRIPT -> {
                rejectUnknownAttrs(attrs, emptySet(), path)
                TiptapMark.Subscript
            }

            TiptapMark.LINK -> {
                rejectUnknownAttrs(attrs, setOf("href", "target", "rel", "class", "title"), path)
                val href = attrs.requiredString("href", path, "Unsupported link destination")
                if (!TiptapUrls.isSafeLink(href)) {
                    throw TiptapDocumentException("$path: Unsupported link destination")
                }
                TiptapMark.Link(
                    href = href,
                    target = attrs.nullableString("target", "_blank", path),
                    rel = attrs.nullableString("rel", "noopener noreferrer nofollow", path),
                    className = attrs.nullableString("class", null, path),
                    title = attrs.nullableString("title", null, path),
                )
            }

            TiptapMark.HIGHLIGHT -> {
                rejectUnknownAttrs(attrs, setOf("color"), path)
                TiptapMark.Highlight(attrs.nullableString("color", null, path))
            }

            else -> {
                throw TiptapDocumentException("$path: Unsupported mark type '$type'")
            }
        }
    }

    private fun String?.jsonOrNull(): JsonElement = this?.let(::JsonPrimitive) ?: JsonNull

    private fun JsonObject.stringField(
        key: String,
        path: String,
    ): String {
        val value = this[key] ?: throw TiptapDocumentException("$path: Missing '$key'")
        val primitive = value as? JsonPrimitive
        if (primitive == null || primitive is JsonNull || !primitive.isString) {
            throw TiptapDocumentException("$path: Expected a string for '$key'")
        }
        return primitive.content
    }

    private fun JsonObject.requiredString(
        key: String,
        path: String,
        message: String,
    ): String {
        val value = this[key]
        if (value == null || value is JsonNull) throw TiptapDocumentException("$path: $message")
        val primitive = value as? JsonPrimitive
        if (primitive == null || !primitive.isString) throw TiptapDocumentException("$path: $message")
        return primitive.content
    }

    private fun JsonObject.nullableString(
        key: String,
        default: String?,
        path: String,
    ): String? {
        if (!containsKey(key)) return default
        return when (val value = this[key]) {
            is JsonNull -> {
                null
            }

            is JsonPrimitive -> {
                if (!value.isString) throw TiptapDocumentException("$path: Expected a string for '$key'")
                value.content
            }

            else -> {
                throw TiptapDocumentException("$path: Expected a string for '$key'")
            }
        }
    }

    private fun JsonObject.intAttr(
        key: String,
        default: Int,
        path: String,
    ): Int {
        if (!containsKey(key)) return default
        val value = this[key]
        if (value is JsonNull) throw TiptapDocumentException("$path: Expected an integer for '$key'")
        val primitive = value as? JsonPrimitive
        if (primitive == null || primitive.isString) {
            throw TiptapDocumentException("$path: Expected an integer for '$key'")
        }
        return primitive.intOrNull ?: throw TiptapDocumentException("$path: Expected an integer for '$key'")
    }

    private fun JsonObject.booleanAttr(
        key: String,
        default: Boolean,
        path: String,
    ): Boolean {
        if (!containsKey(key)) return default
        val value = this[key]
        if (value is JsonNull) throw TiptapDocumentException("$path: Expected a boolean for '$key'")
        val primitive = value as? JsonPrimitive
        if (primitive == null || primitive.isString) {
            throw TiptapDocumentException("$path: Expected a boolean for '$key'")
        }
        return primitive.booleanOrNull ?: throw TiptapDocumentException("$path: Expected a boolean for '$key'")
    }

    private fun JsonObject.textAlignAttr(path: String): TiptapTextAlign? {
        if (!containsKey("textAlign")) return null
        return when (val value = this["textAlign"]) {
            is JsonNull -> {
                null
            }

            is JsonPrimitive -> {
                if (!value.isString) throw TiptapDocumentException("$path: Expected a string for 'textAlign'")
                TiptapTextAlign.entries.firstOrNull { it.wireValue == value.content }
                    ?: throw TiptapDocumentException("$path: Unsupported textAlign '${value.content}'")
            }

            else -> {
                throw TiptapDocumentException("$path: Expected a string for 'textAlign'")
            }
        }
    }

    private fun JsonObject.imageDimensionAttr(
        key: String,
        path: String,
    ): JsonPrimitive? {
        if (!containsKey(key)) return null
        return when (val value = this[key]) {
            is JsonNull -> {
                null
            }

            is JsonPrimitive -> {
                if (!TiptapUrls.isValidImageDimension(value)) {
                    throw TiptapDocumentException("$path: Unsupported image '$key'")
                }
                value
            }

            else -> {
                throw TiptapDocumentException("$path: Unsupported image '$key'")
            }
        }
    }

    private fun JsonObject.attrsObject(path: String): JsonObject? {
        if (!containsKey("attrs")) return null
        return this["attrs"] as? JsonObject ?: throw TiptapDocumentException("$path: Unsupported document attribute")
    }

    private fun rejectUnknownKeys(
        node: JsonObject,
        allowed: Set<String>,
        path: String,
    ) {
        val unknown = node.keys.firstOrNull { it !in allowed }
        if (unknown != null) throw TiptapDocumentException("$path: Unsupported document field '$unknown'")
    }

    private fun rejectUnknownAttrs(
        attrs: JsonObject,
        allowed: Set<String>,
        path: String,
    ) {
        val unknown = attrs.keys.firstOrNull { it !in allowed }
        if (unknown != null) throw TiptapDocumentException("$path: Unsupported document attribute '$unknown'")
    }

    private fun normalizeMarks(
        marks: List<TiptapMark>,
        path: String,
    ): List<TiptapMark> {
        val sorted = marks.sortedBy { TiptapSchema.markOrder.indexOf(it.type) }
        val types = sorted.map { it.type }
        if (types.size != types.toSet().size) {
            throw TiptapDocumentException("$path: Invalid collection of marks: duplicate mark types")
        }
        if (TiptapMark.CODE in types && types.size > 1) {
            throw TiptapDocumentException("$path: Invalid collection of marks: code excludes every other mark")
        }
        return sorted
    }

    private fun canonicalMarks(marks: List<TiptapMark>): List<TiptapMark> {
        val sorted = marks.sortedBy { TiptapSchema.markOrder.indexOf(it.type) }
        validateMarkSet(sorted)
        return sorted
    }

    private fun normalizeInline(
        content: List<TiptapInline>,
        path: String,
    ): List<TiptapInline> {
        val normalized = mutableListOf<TiptapInline>()
        for (item in content) {
            when (item) {
                is TiptapText -> {
                    val marks = normalizeMarks(item.marks, path)
                    val previous = normalized.lastOrNull()
                    if (previous is TiptapText && canonicalMarks(previous.marks) == marks) {
                        normalized[normalized.lastIndex] = TiptapText(previous.text + item.text, marks)
                    } else {
                        normalized += TiptapText(item.text, marks)
                    }
                }

                is TiptapHardBreak -> {
                    normalized += TiptapHardBreak(normalizeMarks(item.marks, path))
                }
            }
        }
        return normalized
    }

    private fun encodeBlock(block: TiptapBlock): JsonObject =
        when (block) {
            is TiptapParagraph -> {
                buildJsonObject {
                    put("type", TiptapSchema.PARAGRAPH)
                    put(
                        "attrs",
                        buildJsonObject {
                            put("blockId", block.blockId.jsonOrNull())
                            put("textAlign", block.textAlign?.wireValue.jsonOrNull())
                        },
                    )
                    if (block.content.isNotEmpty()) put("content", encodeInlineList(block.content))
                }
            }

            is TiptapHeading -> {
                buildJsonObject {
                    put("type", TiptapSchema.HEADING)
                    put(
                        "attrs",
                        buildJsonObject {
                            put("blockId", block.blockId.jsonOrNull())
                            put("textAlign", block.textAlign?.wireValue.jsonOrNull())
                            put("level", JsonPrimitive(block.level))
                        },
                    )
                    if (block.content.isNotEmpty()) put("content", encodeInlineList(block.content))
                }
            }

            is TiptapBlockquote -> {
                buildJsonObject {
                    put("type", TiptapSchema.BLOCKQUOTE)
                    put("attrs", buildJsonObject { put("blockId", block.blockId.jsonOrNull()) })
                    put("content", JsonArray(block.content.map(::encodeBlock)))
                }
            }

            is TiptapBulletList -> {
                buildJsonObject {
                    put("type", TiptapSchema.BULLET_LIST)
                    put("attrs", buildJsonObject { put("blockId", block.blockId.jsonOrNull()) })
                    put("content", JsonArray(block.items.map(::encodeListItem)))
                }
            }

            is TiptapOrderedList -> {
                buildJsonObject {
                    put("type", TiptapSchema.ORDERED_LIST)
                    put(
                        "attrs",
                        buildJsonObject {
                            put("blockId", block.blockId.jsonOrNull())
                            put("start", JsonPrimitive(block.start))
                            put("type", block.type.jsonOrNull())
                        },
                    )
                    put("content", JsonArray(block.items.map(::encodeListItem)))
                }
            }

            is TiptapTaskList -> {
                buildJsonObject {
                    put("type", TiptapSchema.TASK_LIST)
                    put("attrs", buildJsonObject { put("blockId", block.blockId.jsonOrNull()) })
                    put("content", JsonArray(block.items.map(::encodeTaskItem)))
                }
            }

            is TiptapCodeBlock -> {
                buildJsonObject {
                    put("type", TiptapSchema.CODE_BLOCK)
                    put(
                        "attrs",
                        buildJsonObject {
                            put("blockId", block.blockId.jsonOrNull())
                            put("language", block.language.jsonOrNull())
                        },
                    )
                    if (block.text.isNotEmpty()) {
                        put(
                            "content",
                            JsonArray(
                                listOf(
                                    buildJsonObject {
                                        put("type", TiptapSchema.TEXT)
                                        put("text", block.text)
                                    },
                                ),
                            ),
                        )
                    }
                }
            }

            is TiptapImage -> {
                buildJsonObject {
                    put("type", TiptapSchema.IMAGE)
                    put(
                        "attrs",
                        buildJsonObject {
                            put("blockId", block.blockId.jsonOrNull())
                            put("src", JsonPrimitive(block.src))
                            put("alt", block.alt.jsonOrNull())
                            put("title", block.title.jsonOrNull())
                            put("width", block.width ?: JsonNull)
                            put("height", block.height ?: JsonNull)
                        },
                    )
                }
            }

            is TiptapHorizontalRule -> {
                buildJsonObject {
                    put("type", TiptapSchema.HORIZONTAL_RULE)
                    put("attrs", buildJsonObject { put("blockId", block.blockId.jsonOrNull()) })
                }
            }
        }

    private fun encodeListItem(item: TiptapListItem): JsonObject =
        buildJsonObject {
            put("type", TiptapSchema.LIST_ITEM)
            put("content", JsonArray(item.content.map(::encodeBlock)))
        }

    private fun encodeTaskItem(item: TiptapTaskItem): JsonObject =
        buildJsonObject {
            put("type", TiptapSchema.TASK_ITEM)
            put("attrs", buildJsonObject { put("checked", JsonPrimitive(item.checked)) })
            put("content", JsonArray(item.content.map(::encodeBlock)))
        }

    private fun encodeInlineList(content: List<TiptapInline>): JsonArray {
        val normalized = mutableListOf<TiptapInline>()
        for (item in content) {
            when (item) {
                is TiptapText -> {
                    val marks = canonicalMarks(item.marks)
                    val previous = normalized.lastOrNull()
                    if (previous is TiptapText && canonicalMarks(previous.marks) == marks) {
                        normalized[normalized.lastIndex] = TiptapText(previous.text + item.text, marks)
                    } else {
                        normalized += TiptapText(item.text, marks)
                    }
                }

                is TiptapHardBreak -> {
                    normalized += TiptapHardBreak(canonicalMarks(item.marks))
                }
            }
        }
        return JsonArray(normalized.map(::encodeInline))
    }

    private fun encodeInline(item: TiptapInline): JsonObject =
        when (item) {
            is TiptapText -> {
                buildJsonObject {
                    val marks = canonicalMarks(item.marks)
                    put("type", TiptapSchema.TEXT)
                    if (marks.isNotEmpty()) put("marks", encodeMarks(marks))
                    put("text", item.text)
                }
            }

            is TiptapHardBreak -> {
                buildJsonObject {
                    put("type", TiptapSchema.HARD_BREAK)
                    val marks = canonicalMarks(item.marks)
                    if (marks.isNotEmpty()) put("marks", encodeMarks(marks))
                }
            }
        }

    private fun encodeMarks(marks: List<TiptapMark>): JsonArray = JsonArray(marks.map(::encodeMark))

    private fun encodeMark(mark: TiptapMark): JsonObject =
        when (mark) {
            is TiptapMark.Link -> {
                buildJsonObject {
                    put("type", mark.type)
                    put(
                        "attrs",
                        buildJsonObject {
                            put("href", JsonPrimitive(mark.href))
                            put("target", mark.target.jsonOrNull())
                            put("rel", mark.rel.jsonOrNull())
                            put("class", mark.className.jsonOrNull())
                            put("title", mark.title.jsonOrNull())
                        },
                    )
                }
            }

            is TiptapMark.Highlight -> {
                buildJsonObject {
                    put("type", mark.type)
                    put("attrs", buildJsonObject { put("color", mark.color.jsonOrNull()) })
                }
            }

            else -> {
                buildJsonObject { put("type", mark.type) }
            }
        }
}
