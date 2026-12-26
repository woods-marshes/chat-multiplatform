package com.github.woodsmarshes.chat.core.document

import kotlinx.serialization.json.JsonPrimitive

/**
 * Thrown when a Tiptap document violates the persisted document schema or cannot be parsed.
 */
class TiptapDocumentException(
    message: String,
    cause: Throwable? = null,
) : IllegalArgumentException(message, cause)

/**
 * Horizontal alignment stored on paragraph and heading nodes.
 */
enum class TiptapTextAlign(
    val wireValue: String,
) {
    LEFT("left"),
    CENTER("center"),
    RIGHT("right"),
    JUSTIFY("justify"),
}

/**
 * Typed view of the Tiptap document JSON persisted in article content.
 *
 * Instances are immutable, and [TiptapCodec] is the only canonical JSON boundary.
 */
data class TiptapDocument(
    val blocks: List<TiptapBlock>,
) {
    init {
        if (blocks.isEmpty()) {
            throw TiptapDocumentException("A document requires at least one block")
        }
    }

    companion object {
        /** Tiptap's canonical representation of a blank document: one empty paragraph. */
        fun blank(): TiptapDocument = TiptapDocument(listOf(TiptapParagraph()))
    }
}

/**
 * A block node allowed at the top level and inside other block containers.
 */
sealed interface TiptapBlock {
    val blockId: String?
}

data class TiptapParagraph(
    override val blockId: String? = null,
    val textAlign: TiptapTextAlign? = null,
    val content: List<TiptapInline> = emptyList(),
) : TiptapBlock

data class TiptapHeading(
    override val blockId: String? = null,
    val textAlign: TiptapTextAlign? = null,
    val level: Int = 1,
    val content: List<TiptapInline> = emptyList(),
) : TiptapBlock {
    init {
        if (level !in 1..6) {
            throw TiptapDocumentException("Heading level must be between 1 and 6, was $level")
        }
    }
}

data class TiptapBlockquote(
    override val blockId: String? = null,
    val content: List<TiptapBlock>,
) : TiptapBlock {
    init {
        if (content.isEmpty()) {
            throw TiptapDocumentException("A blockquote requires at least one block")
        }
    }
}

data class TiptapBulletList(
    override val blockId: String? = null,
    val items: List<TiptapListItem>,
) : TiptapBlock {
    init {
        if (items.isEmpty()) {
            throw TiptapDocumentException("A bullet list requires at least one item")
        }
    }
}

data class TiptapOrderedList(
    override val blockId: String? = null,
    val start: Int = 1,
    val type: String? = null,
    val items: List<TiptapListItem>,
) : TiptapBlock {
    init {
        if (items.isEmpty()) {
            throw TiptapDocumentException("An ordered list requires at least one item")
        }
    }
}

data class TiptapTaskList(
    override val blockId: String? = null,
    val items: List<TiptapTaskItem>,
) : TiptapBlock {
    init {
        if (items.isEmpty()) {
            throw TiptapDocumentException("A task list requires at least one item")
        }
    }
}

data class TiptapListItem(
    val content: List<TiptapBlock>,
) {
    init {
        requireParagraphFirst("list item", content)
    }
}

data class TiptapTaskItem(
    val checked: Boolean = false,
    val content: List<TiptapBlock>,
) {
    init {
        requireParagraphFirst("task item", content)
    }
}

data class TiptapCodeBlock(
    override val blockId: String? = null,
    val language: String? = null,
    val text: String = "",
) : TiptapBlock

/**
 * A block image. [width] and [height] are kept as JSON primitives because Tiptap accepts
 * both numeric and string HTML dimensions.
 */
data class TiptapImage(
    override val blockId: String? = null,
    val src: String,
    val alt: String? = null,
    val title: String? = null,
    val width: JsonPrimitive? = null,
    val height: JsonPrimitive? = null,
) : TiptapBlock {
    init {
        if (!TiptapUrls.isSafeMedia(src)) {
            throw TiptapDocumentException("Unsupported image source")
        }
        if (width != null && !TiptapUrls.isValidImageDimension(width)) {
            throw TiptapDocumentException("Unsupported image width")
        }
        if (height != null && !TiptapUrls.isValidImageDimension(height)) {
            throw TiptapDocumentException("Unsupported image height")
        }
    }
}

data class TiptapHorizontalRule(
    override val blockId: String? = null,
) : TiptapBlock

sealed interface TiptapInline

data class TiptapText(
    val text: String,
    val marks: List<TiptapMark> = emptyList(),
) : TiptapInline {
    init {
        if (text.isEmpty()) {
            throw TiptapDocumentException("Empty text nodes are not allowed")
        }
        validateMarkSet(marks)
    }
}

data class TiptapHardBreak(
    val marks: List<TiptapMark> = emptyList(),
) : TiptapInline {
    init {
        validateMarkSet(marks)
    }
}

/**
 * Marks are sorted by [order] during canonical encoding and decoding.
 */
sealed interface TiptapMark {
    val type: String

    data object Bold : TiptapMark {
        override val type: String = "bold"
    }

    data object Italic : TiptapMark {
        override val type: String = "italic"
    }

    data object Strike : TiptapMark {
        override val type: String = "strike"
    }

    data object Underline : TiptapMark {
        override val type: String = "underline"
    }

    data object Code : TiptapMark {
        override val type: String = "code"
    }

    data object Superscript : TiptapMark {
        override val type: String = "superscript"
    }

    data object Subscript : TiptapMark {
        override val type: String = "subscript"
    }

    data class Link(
        val href: String,
        val target: String? = "_blank",
        val rel: String? = "noopener noreferrer nofollow",
        val className: String? = null,
        val title: String? = null,
    ) : TiptapMark {
        override val type: String = "link"

        init {
            if (!TiptapUrls.isSafeLink(href)) {
                throw TiptapDocumentException("Unsupported link destination")
            }
        }
    }

    data class Highlight(
        val color: String? = null,
    ) : TiptapMark {
        override val type: String = "highlight"
    }

    companion object {
        const val BOLD: String = "bold"
        const val ITALIC: String = "italic"
        const val STRIKE: String = "strike"
        const val UNDERLINE: String = "underline"
        const val CODE: String = "code"
        const val SUPERSCRIPT: String = "superscript"
        const val SUBSCRIPT: String = "subscript"
        const val LINK: String = "link"
        const val HIGHLIGHT: String = "highlight"

        /**
         * Tiptap schema mark rank. This order is observable in canonical JSON mark arrays.
         */
        val order: List<String> =
            listOf(
                LINK,
                BOLD,
                CODE,
                ITALIC,
                STRIKE,
                UNDERLINE,
                HIGHLIGHT,
                SUPERSCRIPT,
                SUBSCRIPT,
            )
    }
}

internal fun validateMarkSet(marks: List<TiptapMark>) {
    val types = marks.map { it.type }
    if (types.size != types.toSet().size) {
        throw TiptapDocumentException("Invalid collection of marks: duplicate mark types")
    }
    if (TiptapMark.CODE in types && types.size > 1) {
        throw TiptapDocumentException("Invalid collection of marks: the code mark excludes every other mark")
    }
}

private fun requireParagraphFirst(
    owner: String,
    content: List<TiptapBlock>,
) {
    if (content.isEmpty()) {
        throw TiptapDocumentException("A $owner requires at least one block")
    }
    if (content.first() !is TiptapParagraph) {
        throw TiptapDocumentException("A $owner must start with a paragraph")
    }
}
