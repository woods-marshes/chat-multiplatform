package com.github.woodsmarshes.chat.core.document

import kotlinx.serialization.json.JsonPrimitive

/**
 * Minimal rich-text HTML boundary for clipboard interoperability.
 *
 * The encoder maps the canonical Tiptap block/mark subset to portable HTML tags. The decoder
 * accepts that subset plus common wrappers such as `div`, `span`, `b`, `i` and inline CSS marks.
 * It is intentionally forgiving and returns null when no blocks can be recovered.
 */
object TiptapHtmlCodec {
    fun encode(document: TiptapDocument): String = encodeBlocks(document.blocks)

    fun decode(html: String): TiptapDocument? {
        val root = parseHtml(html)
        val blocks = buildBlocks(root.children)
        if (blocks.isEmpty()) return null
        return try {
            TiptapDocument(blocks)
        } catch (_: TiptapDocumentException) {
            null
        }
    }

    private fun encodeBlocks(blocks: List<TiptapBlock>): String = blocks.joinToString("\n") { encodeBlock(it) }

    private fun encodeBlock(block: TiptapBlock): String =
        when (block) {
            is TiptapParagraph -> {
                val attrs = alignAttr(block.textAlign)
                "<p$attrs>${encodeInline(block.content)}</p>"
            }

            is TiptapHeading -> {
                val attrs = alignAttr(block.textAlign)
                "<h${block.level}$attrs>${encodeInline(block.content)}</h${block.level}>"
            }

            is TiptapBlockquote -> {
                "<blockquote>${encodeBlocks(block.content)}</blockquote>"
            }

            is TiptapBulletList -> {
                "<ul>${block.items.joinToString("") { item -> "<li>${encodeBlocks(item.content)}</li>" }}</ul>"
            }

            is TiptapOrderedList -> {
                val start = if (block.start != 1) " start=\"${block.start}\"" else ""
                val type = block.type?.let { " type=\"${escapeAttr(it)}\"" } ?: ""
                "<ol$start$type>${block.items.joinToString("") { item -> "<li>${encodeBlocks(item.content)}</li>" }}</ol>"
            }

            is TiptapTaskList -> {
                "<ul data-type=\"taskList\">" +
                    block.items.joinToString("") { item ->
                        val checked = if (item.checked) "true" else "false"
                        "<li data-type=\"taskItem\" data-checked=\"$checked\">${encodeBlocks(item.content)}</li>"
                    } +
                    "</ul>"
            }

            is TiptapCodeBlock -> {
                val languageClass = block.language?.takeIf { it.isNotBlank() }?.let { " class=\"language-${escapeAttr(it)}\"" } ?: ""
                "<pre><code$languageClass>${escapeHtml(block.text)}</code></pre>"
            }

            is TiptapImage -> {
                val attrs = StringBuilder()
                attrs.append(" src=\"${escapeAttr(block.src)}\"")
                block.alt?.let { attrs.append(" alt=\"${escapeAttr(it)}\"") }
                block.title?.let { attrs.append(" title=\"${escapeAttr(it)}\"") }
                block.width
                    ?.content
                    ?.takeIf { it.isNotBlank() }
                    ?.let { attrs.append(" width=\"${escapeAttr(it)}\"") }
                block.height
                    ?.content
                    ?.takeIf { it.isNotBlank() }
                    ?.let { attrs.append(" height=\"${escapeAttr(it)}\"") }
                "<img$attrs>"
            }

            is TiptapHorizontalRule -> {
                "<hr>"
            }
        }

    private fun encodeInline(inlines: List<TiptapInline>): String =
        inlines.joinToString("") { inline ->
            when (inline) {
                is TiptapText -> {
                    var result = escapeHtml(inline.text)
                    for (mark in inline.marks.sortedByDescending { TiptapMark.order.indexOf(it.type) }) {
                        result = wrapMark(mark, result)
                    }
                    result
                }

                is TiptapHardBreak -> {
                    "<br>"
                }
            }
        }

    private fun wrapMark(
        mark: TiptapMark,
        content: String,
    ): String =
        when (mark) {
            TiptapMark.Bold -> {
                "<strong>$content</strong>"
            }

            TiptapMark.Italic -> {
                "<em>$content</em>"
            }

            TiptapMark.Strike -> {
                "<s>$content</s>"
            }

            TiptapMark.Underline -> {
                "<u>$content</u>"
            }

            TiptapMark.Code -> {
                "<code>$content</code>"
            }

            TiptapMark.Superscript -> {
                "<sup>$content</sup>"
            }

            TiptapMark.Subscript -> {
                "<sub>$content</sub>"
            }

            is TiptapMark.Highlight -> {
                if (mark.color != null) {
                    "<mark data-color=\"${escapeAttr(mark.color)}\">$content</mark>"
                } else {
                    "<mark>$content</mark>"
                }
            }

            is TiptapMark.Link -> {
                val attrs = StringBuilder()
                attrs.append(" href=\"${escapeAttr(mark.href)}\"")
                mark.target?.let { attrs.append(" target=\"${escapeAttr(it)}\"") }
                mark.rel?.let { attrs.append(" rel=\"${escapeAttr(it)}\"") }
                mark.className?.let { attrs.append(" class=\"${escapeAttr(it)}\"") }
                mark.title?.let { attrs.append(" title=\"${escapeAttr(it)}\"") }
                "<a$attrs>$content</a>"
            }
        }

    private fun alignAttr(align: TiptapTextAlign?): String =
        when (align) {
            TiptapTextAlign.LEFT -> " style=\"text-align: left\""
            TiptapTextAlign.CENTER -> " style=\"text-align: center\""
            TiptapTextAlign.RIGHT -> " style=\"text-align: right\""
            TiptapTextAlign.JUSTIFY -> " style=\"text-align: justify\""
            null -> ""
        }

    private fun escapeHtml(text: String): String =
        buildString(text.length) {
            for (char in text) {
                when (char) {
                    '&' -> append("&amp;")
                    '<' -> append("&lt;")
                    '>' -> append("&gt;")
                    '"' -> append("&quot;")
                    '\'' -> append("&#39;")
                    else -> append(char)
                }
            }
        }

    private fun escapeAttr(text: String): String = escapeHtml(text)

    private sealed interface HtmlNode {
        data class Element(
            val tag: String,
            val attrs: Map<String, String>,
            val children: MutableList<HtmlNode> = mutableListOf(),
        ) : HtmlNode

        data class Text(
            val text: String,
        ) : HtmlNode
    }

    private val voidTags = setOf("br", "img", "hr", "input", "meta", "link")
    private val blockTags =
        setOf(
            "p",
            "div",
            "section",
            "article",
            "header",
            "footer",
            "main",
            "h1",
            "h2",
            "h3",
            "h4",
            "h5",
            "h6",
            "blockquote",
            "ul",
            "ol",
            "li",
            "pre",
            "hr",
            "img",
            "table",
            "tr",
        )

    private fun parseHtml(html: String): HtmlNode.Element {
        val root = HtmlNode.Element("root", emptyMap())
        val stack = ArrayDeque<HtmlNode.Element>()
        stack.addLast(root)
        var index = 0
        val length = html.length
        val text = StringBuilder()

        fun flushText() {
            if (text.isNotEmpty()) {
                stack.last().children += HtmlNode.Text(text.toString())
                text.clear()
            }
        }

        while (index < length) {
            val char = html[index]
            if (char != '<') {
                text.append(char)
                index++
                continue
            }
            if (html.startsWith("<!--", index)) {
                flushText()
                val end = html.indexOf("-->", index + 4)
                index = if (end < 0) length else end + 3
                continue
            }
            if (html.startsWith("<!", index) || html.startsWith("<?", index)) {
                flushText()
                val end = html.indexOf('>', index + 2)
                index = if (end < 0) length else end + 1
                continue
            }
            val tagEnd = findTagEnd(html, index + 1)
            if (tagEnd < 0) {
                text.append(char)
                index++
                continue
            }
            flushText()
            val token = html.substring(index + 1, tagEnd).trim()
            index = tagEnd + 1
            if (token.isEmpty()) continue
            if (token.startsWith("/")) {
                val name =
                    token
                        .drop(1)
                        .trim()
                        .substringBefore(' ')
                        .lowercase()
                var found = -1
                for (position in stack.size - 1 downTo 1) {
                    if (stack[position].tag == name) {
                        found = position
                        break
                    }
                }
                if (found > 0) {
                    while (stack.size > found) stack.removeLast()
                }
                continue
            }
            val selfClosing = token.endsWith("/")
            val normalized = if (selfClosing) token.dropLast(1).trim() else token
            val space = normalized.indexOfFirst { it.isWhitespace() }
            val rawName = if (space < 0) normalized else normalized.substring(0, space)
            val name = rawName.lowercase()
            val attrs = parseAttributes(if (space < 0) "" else normalized.substring(space + 1))
            val element = HtmlNode.Element(name, attrs)
            stack.last().children += element
            if (name == "script" || name == "style") {
                val closing = "</$name"
                val closeIndex = html.indexOf(closing, index, ignoreCase = true)
                if (closeIndex < 0) {
                    index = length
                } else {
                    val closeEnd = html.indexOf('>', closeIndex + closing.length)
                    index = if (closeEnd < 0) length else closeEnd + 1
                }
                stack.last().children.removeAt(stack.last().children.lastIndex)
                continue
            }
            if (!selfClosing && name !in voidTags) {
                stack.addLast(element)
            }
        }
        flushText()
        return root
    }

    private fun findTagEnd(
        html: String,
        from: Int,
    ): Int {
        var index = from
        var quote: Char? = null
        while (index < html.length) {
            val char = html[index]
            if (quote != null) {
                if (char == quote) quote = null
            } else if (char == '"' || char == '\'') {
                quote = char
            } else if (char == '>') {
                return index
            }
            index++
        }
        return -1
    }

    private fun parseAttributes(raw: String): Map<String, String> {
        val attrs = LinkedHashMap<String, String>()
        var index = 0
        val length = raw.length
        while (index < length) {
            while (index < length && raw[index].isWhitespace()) index++
            if (index >= length) break
            val start = index
            while (index < length && !raw[index].isWhitespace() && raw[index] != '=') index++
            val name = raw.substring(start, index).lowercase()
            while (index < length && raw[index].isWhitespace()) index++
            if (index < length && raw[index] == '=') {
                index++
                while (index < length && raw[index].isWhitespace()) index++
                val value: String
                if (index < length && (raw[index] == '"' || raw[index] == '\'')) {
                    val quote = raw[index++]
                    val valueStart = index
                    while (index < length && raw[index] != quote) index++
                    value = raw.substring(valueStart, index)
                    if (index < length) index++
                } else {
                    val valueStart = index
                    while (index < length && !raw[index].isWhitespace()) index++
                    value = raw.substring(valueStart, index)
                }
                attrs[name] = decodeEntities(value)
            } else if (name.isNotEmpty()) {
                attrs[name] = ""
            }
        }
        return attrs
    }

    private fun buildBlocks(nodes: List<HtmlNode>): List<TiptapBlock> {
        val blocks = mutableListOf<TiptapBlock>()
        val inlineRun = mutableListOf<HtmlNode>()

        fun flushInline() {
            if (inlineRun.isEmpty()) return
            val inlines = buildInlines(inlineRun.toList(), emptyList())
            inlineRun.clear()
            if (inlines.isNotEmpty()) blocks += TiptapParagraph(content = inlines)
        }
        for (node in nodes) {
            when (node) {
                is HtmlNode.Text -> {
                    if (node.text.isNotBlank()) inlineRun += node
                }

                is HtmlNode.Element -> {
                    val tag = node.tag
                    if (tag in blockTags || tag in setOf("html", "body", "head")) {
                        flushInline()
                        blocks += buildBlock(node)
                    } else if (tag == "span" || tag == "a" || tag == "strong" || tag == "b" || tag == "em" ||
                        tag == "i" || tag == "u" || tag == "s" || tag == "del" || tag == "code" ||
                        tag == "mark" || tag == "sup" || tag == "sub"
                    ) {
                        inlineRun += node
                    } else {
                        val nested = buildBlocks(node.children)
                        if (nested.isNotEmpty()) {
                            flushInline()
                            blocks += nested
                        }
                    }
                }
            }
        }
        flushInline()
        return blocks
    }

    private fun buildBlock(element: HtmlNode.Element): List<TiptapBlock> =
        when (element.tag) {
            "p" -> {
                val images = element.children.filterIsInstance<HtmlNode.Element>().filter { it.tag == "img" }
                val hasNonImageContent =
                    element.children.any { node ->
                        when (node) {
                            is HtmlNode.Text -> node.text.isNotBlank()
                            is HtmlNode.Element -> node.tag != "img"
                        }
                    }
                if (images.isNotEmpty() && !hasNonImageContent) {
                    images.mapNotNull(::buildImage)
                } else {
                    listOf(TiptapParagraph(textAlign = textAlign(element), content = buildInlines(element.children, emptyList())))
                }
            }

            "div", "section", "article", "header", "footer", "main", "html", "body", "head" -> {
                val nested = buildBlocks(element.children)
                if (nested.isNotEmpty()) {
                    nested
                } else {
                    val inlines = buildInlines(element.children, emptyList())
                    if (inlines.isEmpty()) emptyList() else listOf(TiptapParagraph(textAlign = textAlign(element), content = inlines))
                }
            }

            "h1", "h2", "h3", "h4", "h5", "h6" -> {
                val level =
                    element.tag
                        .drop(1)
                        .toInt()
                        .coerceIn(1, 6)
                listOf(
                    TiptapHeading(
                        textAlign = textAlign(element),
                        level = level,
                        content = buildInlines(element.children, emptyList()),
                    ),
                )
            }

            "blockquote" -> {
                val content = buildBlocks(element.children).ifEmpty { listOf(TiptapParagraph()) }
                listOf(TiptapBlockquote(content = content))
            }

            "ul" -> {
                buildList(element, ordered = false)
            }

            "ol" -> {
                buildList(element, ordered = true)
            }

            "li" -> {
                buildBlocks(element.children)
            }

            "pre" -> {
                val code = element.children.filterIsInstance<HtmlNode.Element>().firstOrNull { it.tag == "code" }
                val language =
                    code
                        ?.attrs
                        ?.get("class")
                        ?.split(' ')
                        ?.firstOrNull { it.startsWith("language-", ignoreCase = true) }
                        ?.substringAfter("language-")
                        ?.takeIf { it.isNotBlank() }
                val text = rawText(code ?: element)
                listOf(TiptapCodeBlock(language = language, text = text.trimEnd('\n')))
            }

            "hr" -> {
                listOf(TiptapHorizontalRule())
            }

            "img" -> {
                buildImage(element)?.let { listOf(it) } ?: emptyList()
            }

            "table" -> {
                buildTableLike(element)
            }

            else -> {
                buildBlocks(element.children)
            }
        }

    private fun buildTableLike(element: HtmlNode.Element): List<TiptapBlock> {
        val rows = mutableListOf<TiptapBlock>()

        fun visit(node: HtmlNode.Element) {
            if (node.tag == "tr") {
                val cells = node.children.filterIsInstance<HtmlNode.Element>().filter { it.tag == "td" || it.tag == "th" }
                if (cells.isNotEmpty()) {
                    val content = cells.flatMap { cell -> buildInlines(cell.children, emptyList()) }
                    rows += TiptapParagraph(content = content)
                }
                return
            }
            node.children.filterIsInstance<HtmlNode.Element>().forEach(::visit)
        }
        visit(element)
        return rows
    }

    private fun buildList(
        element: HtmlNode.Element,
        ordered: Boolean,
    ): List<TiptapBlock> {
        val itemElements = element.children.filterIsInstance<HtmlNode.Element>().filter { it.tag == "li" }
        if (itemElements.isEmpty()) return emptyList()
        val taskItems =
            element.attrs["data-type"] == "taskList" ||
                itemElements.any {
                    it.attrs["data-type"] == "taskItem" || it.attrs["data-checked"] != null ||
                        it.children.any { child -> (child as? HtmlNode.Element)?.tag == "input" }
                }
        return if (taskItems) {
            val items =
                itemElements.map { li ->
                    val checked =
                        li.attrs["data-checked"] == "true" ||
                            li.children.filterIsInstance<HtmlNode.Element>().any { child ->
                                child.tag == "input" && "checked" in child.attrs
                            }
                    TiptapTaskItem(checked = checked, content = listItemContent(li))
                }
            listOf(TiptapTaskList(items = items))
        } else if (ordered) {
            val start = element.attrs["start"]?.toIntOrNull() ?: 1
            val type = element.attrs["type"]?.takeIf { it.isNotBlank() }
            listOf(TiptapOrderedList(start = start, type = type, items = itemElements.map { listItemContent(it) }.map(::TiptapListItem)))
        } else {
            listOf(TiptapBulletList(items = itemElements.map { TiptapListItem(listItemContent(it)) }))
        }
    }

    private fun listItemContent(element: HtmlNode.Element): List<TiptapBlock> {
        val blocks = buildBlocks(element.children).ifEmpty { listOf(TiptapParagraph()) }
        return if (blocks.first() is TiptapParagraph) {
            blocks
        } else {
            listOf(TiptapParagraph()) + blocks
        }
    }

    private fun buildImage(element: HtmlNode.Element): TiptapImage? {
        val src = element.attrs["src"]?.takeIf { it.isNotBlank() } ?: return null
        return try {
            TiptapImage(
                src = src,
                alt = element.attrs["alt"],
                title = element.attrs["title"],
                width = element.attrs["width"]?.takeIf { it.isNotBlank() }?.let(::JsonPrimitive),
                height = element.attrs["height"]?.takeIf { it.isNotBlank() }?.let(::JsonPrimitive),
            )
        } catch (_: TiptapDocumentException) {
            null
        }
    }

    private fun buildInlines(
        nodes: List<HtmlNode>,
        inherited: List<TiptapMark>,
    ): List<TiptapInline> {
        val result = mutableListOf<TiptapInline>()
        for (node in nodes) {
            when (node) {
                is HtmlNode.Text -> {
                    appendInlineText(result, node.text, inherited)
                }

                is HtmlNode.Element -> {
                    when (node.tag) {
                        "br" -> {
                            result += TiptapHardBreak(inherited)
                        }

                        "strong", "b" -> {
                            result += buildInlines(node.children, addMark(inherited, TiptapMark.Bold))
                        }

                        "em", "i" -> {
                            result += buildInlines(node.children, addMark(inherited, TiptapMark.Italic))
                        }

                        "s", "del", "strike" -> {
                            result += buildInlines(node.children, addMark(inherited, TiptapMark.Strike))
                        }

                        "u" -> {
                            result += buildInlines(node.children, addMark(inherited, TiptapMark.Underline))
                        }

                        "code" -> {
                            result += buildInlines(node.children, addMark(inherited, TiptapMark.Code))
                        }

                        "sup" -> {
                            result += buildInlines(node.children, addMark(inherited, TiptapMark.Superscript))
                        }

                        "sub" -> {
                            result += buildInlines(node.children, addMark(inherited, TiptapMark.Subscript))
                        }

                        "mark" -> {
                            val color = node.attrs["data-color"] ?: cssBackgroundColor(node.attrs["style"])
                            result += buildInlines(node.children, addMark(inherited, TiptapMark.Highlight(color)))
                        }

                        "a" -> {
                            val href = node.attrs["href"]?.takeIf { it.isNotBlank() }
                            val marks =
                                if (href == null) {
                                    inherited
                                } else {
                                    try {
                                        addMark(
                                            inherited,
                                            TiptapMark.Link(
                                                href = href,
                                                target = node.attrs["target"] ?: "_blank",
                                                rel = node.attrs["rel"] ?: "noopener noreferrer nofollow",
                                                className = node.attrs["class"]?.takeIf { it.isNotBlank() },
                                                title = node.attrs["title"],
                                            ),
                                        )
                                    } catch (_: TiptapDocumentException) {
                                        inherited
                                    }
                                }
                            result += buildInlines(node.children, marks)
                        }

                        "span", "font" -> {
                            val marks = inherited.toMutableList()
                            val style = node.attrs["style"].orEmpty().lowercase()
                            if ("font-weight: bold" in style || "font-weight:bold" in style || "font-weight: 700" in style ||
                                "font-weight:700" in style
                            ) {
                                addMark(marks, TiptapMark.Bold).let {
                                    marks.clear()
                                    marks.addAll(it)
                                }
                            }
                            if ("font-style: italic" in style || "font-style:italic" in style) {
                                addMark(marks, TiptapMark.Italic).let {
                                    marks.clear()
                                    marks.addAll(it)
                                }
                            }
                            if ("text-decoration: underline" in style || "text-decoration:underline" in style) {
                                addMark(marks, TiptapMark.Underline).let {
                                    marks.clear()
                                    marks.addAll(it)
                                }
                            }
                            if ("line-through" in style) {
                                addMark(marks, TiptapMark.Strike).let {
                                    marks.clear()
                                    marks.addAll(it)
                                }
                            }
                            cssBackgroundColor(node.attrs["style"])?.let { color ->
                                addMark(marks, TiptapMark.Highlight(color)).let {
                                    marks.clear()
                                    marks.addAll(it)
                                }
                            }
                            result += buildInlines(node.children, marks)
                        }

                        "img" -> {
                            Unit
                        }

                        "p", "div" -> {
                            if (result.isNotEmpty()) result += TiptapHardBreak(inherited)
                            result += buildInlines(node.children, inherited)
                        }

                        else -> {
                            result += buildInlines(node.children, inherited)
                        }
                    }
                }
            }
        }
        return normalize(result)
    }

    private fun appendInlineText(
        result: MutableList<TiptapInline>,
        raw: String,
        marks: List<TiptapMark>,
    ) {
        val decoded = decodeEntities(raw).replace('\u00A0', ' ')
        val collapsed = decoded.replace(Regex("\\s+"), " ")
        if (collapsed.isEmpty()) return
        val trimmedLeading = if (result.isEmpty() || result.last() is TiptapHardBreak) collapsed.trimStart() else collapsed
        if (trimmedLeading.isEmpty()) return
        result += TiptapText(trimmedLeading, marks)
    }

    private fun normalize(inlines: List<TiptapInline>): List<TiptapInline> {
        val result = mutableListOf<TiptapInline>()
        for (inline in inlines) {
            when (inline) {
                is TiptapText -> {
                    if (inline.text.isEmpty()) continue
                    val previous = result.lastOrNull()
                    if (previous is TiptapText && previous.marks == inline.marks) {
                        result[result.lastIndex] = TiptapText(previous.text + inline.text, previous.marks)
                    } else {
                        result += inline
                    }
                }

                is TiptapHardBreak -> {
                    while (result.lastOrNull() is TiptapText) {
                        val last = result.last() as TiptapText
                        val trimmed = last.text.trimEnd()
                        if (trimmed == last.text) break
                        if (trimmed.isEmpty()) result.removeAt(result.lastIndex) else result[result.lastIndex] = last.copy(text = trimmed)
                    }
                    result += inline
                }
            }
        }
        while (result.lastOrNull() is TiptapHardBreak) result.removeAt(result.lastIndex)
        if (result.isNotEmpty()) {
            val last = result.last()
            if (last is TiptapText && last.text != last.text.trimEnd()) {
                val trimmed = last.text.trimEnd()
                if (trimmed.isEmpty()) result.removeAt(result.lastIndex) else result[result.lastIndex] = last.copy(text = trimmed)
            }
        }
        return result
    }

    private fun addMark(
        marks: List<TiptapMark>,
        mark: TiptapMark,
    ): List<TiptapMark> {
        if (mark == TiptapMark.Code) return listOf(TiptapMark.Code)
        val withoutCode = marks.filterNot { it == TiptapMark.Code }
        val filtered = withoutCode.filterNot { it.type == mark.type }
        return (filtered + mark).sortedBy { TiptapMark.order.indexOf(it.type) }
    }

    private fun textAlign(element: HtmlNode.Element): TiptapTextAlign? {
        val align = element.attrs["align"]?.lowercase() ?: cssTextAlign(element.attrs["style"])
        return when (align) {
            "left" -> TiptapTextAlign.LEFT
            "center" -> TiptapTextAlign.CENTER
            "right" -> TiptapTextAlign.RIGHT
            "justify" -> TiptapTextAlign.JUSTIFY
            else -> null
        }
    }

    private fun cssTextAlign(style: String?): String? {
        if (style == null) return null
        return Regex("text-align\\s*:\\s*(left|center|right|justify)", RegexOption.IGNORE_CASE)
            .find(style)
            ?.groupValues
            ?.getOrNull(1)
            ?.lowercase()
    }

    private fun cssBackgroundColor(style: String?): String? {
        if (style == null) return null
        return Regex("background(?:-color)?\\s*:\\s*([#a-zA-Z0-9(),.%\\s]+)", RegexOption.IGNORE_CASE)
            .find(style)
            ?.groupValues
            ?.getOrNull(1)
            ?.trim()
            ?.takeIf { it.isNotBlank() }
    }

    private fun rawText(element: HtmlNode.Element): String {
        val builder = StringBuilder()

        fun visit(node: HtmlNode) {
            when (node) {
                is HtmlNode.Text -> {
                    builder.append(node.text)
                }

                is HtmlNode.Element -> {
                    if (node.tag == "br") {
                        builder.append('\n')
                    } else {
                        node.children.forEach(::visit)
                    }
                }
            }
        }
        element.children.forEach(::visit)
        return decodeEntities(builder.toString())
    }

    private fun decodeEntities(text: String): String {
        if ('&' !in text) return text
        val builder = StringBuilder(text.length)
        var index = 0
        while (index < text.length) {
            val char = text[index]
            if (char == '&') {
                val semi = text.indexOf(';', index + 1)
                if (semi in (index + 2)..(index + 12)) {
                    val entity = text.substring(index + 1, semi)
                    val decoded = decodeEntity(entity)
                    if (decoded != null) {
                        builder.append(decoded)
                        index = semi + 1
                        continue
                    }
                }
            }
            builder.append(char)
            index++
        }
        return builder.toString()
    }

    private fun decodeEntity(entity: String): String? {
        if (entity.startsWith("#")) {
            val code =
                if (entity.startsWith("#x", ignoreCase = true)) {
                    entity.drop(2).toIntOrNull(16)
                } else {
                    entity.drop(1).toIntOrNull()
                } ?: return null
            if (code <= 0 || code > 0x10FFFF) return null
            return if (code <= 0xFFFF) {
                code.toChar().toString()
            } else {
                val value = code - 0x10000
                charArrayOf((0xD800 + (value shr 10)).toChar(), (0xDC00 + (value and 0x3FF)).toChar()).concatToString()
            }
        }
        return when (entity.lowercase()) {
            "amp" -> "&"
            "lt" -> "<"
            "gt" -> ">"
            "quot" -> "\""
            "apos" -> "'"
            "nbsp" -> " "
            "mdash" -> "—"
            "ndash" -> "–"
            "hellip" -> "…"
            "copy" -> "©"
            "reg" -> "®"
            else -> null
        }
    }
}
