package com.github.woodsmarshes.chat.core.document

/**
 * Names and groups of the Tiptap schema emitted by the article editor.
 */
object TiptapSchema {
    const val DOC: String = "doc"
    const val PARAGRAPH: String = "paragraph"
    const val HEADING: String = "heading"
    const val BLOCKQUOTE: String = "blockquote"
    const val CODE_BLOCK: String = "codeBlock"
    const val BULLET_LIST: String = "bulletList"
    const val ORDERED_LIST: String = "orderedList"
    const val LIST_ITEM: String = "listItem"
    const val TASK_LIST: String = "taskList"
    const val TASK_ITEM: String = "taskItem"
    const val IMAGE: String = "image"
    const val HORIZONTAL_RULE: String = "horizontalRule"
    const val TEXT: String = "text"
    const val HARD_BREAK: String = "hardBreak"

    /** Nodes in the ProseMirror `block` group. */
    val blockNodeNames: Set<String> =
        setOf(
            PARAGRAPH,
            HEADING,
            BLOCKQUOTE,
            CODE_BLOCK,
            BULLET_LIST,
            ORDERED_LIST,
            TASK_LIST,
            IMAGE,
            HORIZONTAL_RULE,
        )

    /** Nodes in the ProseMirror `inline` group. */
    val inlineNodeNames: Set<String> = setOf(TEXT, HARD_BREAK)

    val nodeNames: Set<String> = blockNodeNames + inlineNodeNames + DOC

    /** Tiptap marks and their canonical rank order. */
    val markOrder: List<String> = TiptapMark.order

    val markNames: Set<String> = markOrder.toSet()

    /** Block nodes that carry the custom `blockId` attribute. */
    val blockIdNodeNames: Set<String> = blockNodeNames
}
