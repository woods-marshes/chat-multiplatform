package com.github.woodsmarshes.chat.core.document.collab

import com.github.woodsmarshes.chat.core.document.editor.TiptapEditorDocument
import com.github.woodsmarshes.chat.core.document.editor.TiptapEditorLine
import com.github.woodsmarshes.chat.core.yjs.RelativePosition
import com.github.woodsmarshes.chat.core.yjs.YDoc
import com.github.woodsmarshes.chat.core.yjs.YXmlElementType
import com.github.woodsmarshes.chat.core.yjs.YXmlFragment
import com.github.woodsmarshes.chat.core.yjs.YXmlTextType
import com.github.woodsmarshes.chat.core.yjs.createAbsolutePositionFromRelativePosition
import com.github.woodsmarshes.chat.core.yjs.createRelativePositionFromTypeIndex

/**
 * Maps between the flat editor text offsets and the Yjs relative positions stored by Tiptap's
 * collaboration caret plugin in awareness state (`cursor.anchor` / `cursor.head`).
 */
class TiptapYjsCursorMapper(
    doc: YDoc,
    private val document: TiptapEditorDocument,
    fragmentName: String = TiptapYjsNames.FRAGMENT,
) {
    private val fragment: YXmlFragment = doc.getXmlFragment(fragmentName)
    private val docRef: YDoc = doc
    private val lineElements: Map<String, YXmlElementType> = indexLineElements()

    private fun indexLineElements(): Map<String, YXmlElementType> {
        val blockIds = document.lines.mapTo(HashSet()) { it.blockId }
        val result = LinkedHashMap<String, YXmlElementType>()

        fun visit(node: Any?) {
            when (node) {
                is YXmlElementType -> {
                    val blockId = node.getAttr("blockId") as? String
                    if (blockId != null && blockId in blockIds && blockId !in result) {
                        result[blockId] = node
                    }
                    node.toArray().forEach(::visit)
                }

                is YXmlTextType -> {
                    Unit
                }

                else -> {
                    Unit
                }
            }
        }
        fragment.toArray().forEach(::visit)
        return result
    }

    /** Maps a flat editor offset to a Yjs relative position inside the matching text node. */
    fun relativePositionForRawOffset(rawOffset: Int): RelativePosition? {
        if (document.lines.isEmpty()) return null
        val offset = rawOffset.coerceIn(0, document.length)
        val position = document.resolve(offset) ?: return null
        val line = document.lines[position.lineIndex]
        val element = lineElements[line.blockId]
        if (element == null) {
            // Unwritten local blank paragraph in an empty room: anchor on the empty fragment.
            if (fragment.length == 0) {
                return createRelativePositionFromTypeIndex(type = fragment, index = 0, assoc = 0)
            }
            return null
        }
        val children = element.toArray()
        if (children.isEmpty()) {
            return createRelativePositionFromTypeIndex(
                type = element,
                index = 0,
                assoc = -1,
            )
        }
        var childStart = 0
        for (child in children) {
            when (child) {
                is YXmlTextType -> {
                    val length = textLength(child)
                    if (length > 0) {
                        if (position.offset in childStart..(childStart + length)) {
                            return createRelativePositionFromTypeIndex(
                                type = child,
                                index = position.offset - childStart,
                                assoc = 0,
                            )
                        }
                        childStart += length
                    }
                }

                is YXmlElementType -> {
                    if (child.nodeName == TiptapYjsNodes.HARD_BREAK) {
                        if (position.offset == childStart) {
                            return createRelativePositionFromTypeIndex(child, index = 0, assoc = -1)
                        }
                        if (position.offset == childStart + 1) {
                            return createRelativePositionFromTypeIndex(child, index = 0, assoc = 0)
                        }
                        childStart += 1
                    }
                }

                else -> {
                    Unit
                }
            }
        }
        return createRelativePositionFromTypeIndex(
            type = element,
            index = children.size.coerceAtMost(element.length),
            assoc = 0,
        )
    }

    /** Maps a Tiptap awareness relative position back to a flat editor offset in [document]. */
    fun rawOffsetForRelativePosition(relativePosition: RelativePosition): Int? {
        if (document.lines.isEmpty()) return null
        val absolute = createAbsolutePositionFromRelativePosition(relativePosition, docRef) ?: return null
        val type = absolute.type
        for (line in document.lines) {
            val element = lineElements[line.blockId] ?: continue
            if (type === element) {
                val children = element.toArray()
                var offset = 0
                var remaining = absolute.index.coerceAtLeast(0)
                var index = 0
                while (index < children.size && index < absolute.index) {
                    offset += nodeLength(children[index])
                    index++
                }
                if (remaining > children.size) offset = line.length
                return (line.start + offset.coerceIn(0, line.length)).coerceIn(0, document.length)
            }
            if (type is YXmlTextType) {
                var childStart = 0
                for (child in element.toArray()) {
                    when (child) {
                        is YXmlTextType -> {
                            val length = textLength(child)
                            if (child === type) {
                                val offset = (childStart + absolute.index).coerceIn(childStart, childStart + length)
                                return (line.start + offset.coerceIn(0, line.length)).coerceIn(0, document.length)
                            }
                            childStart += length
                        }

                        is YXmlElementType -> {
                            if (child.nodeName == TiptapYjsNodes.HARD_BREAK) {
                                if (child === type) {
                                    return (line.start + childStart).coerceIn(0, document.length)
                                }
                                childStart += 1
                            }
                        }

                        else -> {
                            Unit
                        }
                    }
                }
            }
            if (type is YXmlElementType && type.nodeName == TiptapYjsNodes.HARD_BREAK) {
                var childStart = 0
                for (child in element.toArray()) {
                    if (child === type) {
                        val offset = (childStart + if (absolute.assoc < 0) 0 else 1).coerceIn(0, line.length)
                        return (line.start + offset).coerceIn(0, document.length)
                    }
                    childStart += nodeLength(child)
                }
            }
        }
        if (type === fragment || type is com.github.woodsmarshes.chat.core.yjs.YUnopenedRoot) {
            return fragmentIndexToRawOffset(absolute.index)
        }
        if (type is YXmlElementType) {
            return elementPositionToRawOffset(type, absolute.index)
        }
        return null
    }

    private fun fragmentIndexToRawOffset(index: Int): Int {
        val blocks = fragment.toArray()
        if (blocks.isEmpty()) return 0
        if (index <= 0) {
            return blocks.asSequence().mapNotNull(::firstEditableRawOffset).firstOrNull() ?: 0
        }
        if (index >= blocks.size) return document.length
        val candidate = blocks[index]
        firstEditableRawOffset(candidate)?.let { return it }
        // NodeSelection on an atomic block: anchor on the nearest editable neighbor.
        for (neighbor in index - 1 downTo 0) {
            lastEditableRawOffset(blocks[neighbor])?.let { return it }
        }
        for (neighbor in index + 1 until blocks.size) {
            firstEditableRawOffset(blocks[neighbor])?.let { return it }
        }
        return document.length
    }

    private fun elementPositionToRawOffset(
        element: YXmlElementType,
        childIndex: Int,
    ): Int? {
        val firstLine = firstLineElementIn(element) ?: return null
        val children = element.toArray()
        if (childIndex < children.size) {
            val start = childIndex.coerceAtLeast(0)
            for (index in start until children.size) {
                firstEditableRawOffset(children[index])?.let { return it }
            }
            for (index in start - 1 downTo 0) {
                lastEditableRawOffset(children[index])?.let { return it }
            }
        }
        return lastEditableRawOffset(element) ?: firstLine
    }

    private fun firstEditableRawOffset(node: Any?): Int? {
        val line = lineForNode(node) ?: return firstDescendantLine(node)?.let { it.start }
        return line.start
    }

    private fun lastEditableRawOffset(node: Any?): Int? {
        val line = lastDescendantLine(node) ?: return null
        return line.end
    }

    private fun firstLineElementIn(element: YXmlElementType): Int? {
        val line = lineForNode(element) ?: firstDescendantLine(element) ?: return null
        return line.start
    }

    private fun lineForNode(node: Any?): TiptapEditorLine? {
        val element = node as? YXmlElementType ?: return null
        val blockId = element.getAttr("blockId") as? String ?: return null
        return document.lines.firstOrNull { it.blockId == blockId }
    }

    private fun firstDescendantLine(node: Any?): TiptapEditorLine? {
        val element = node as? YXmlElementType ?: return null
        val direct = lineForNode(element)
        if (direct != null) return direct
        element.toArray().forEach { child ->
            firstDescendantLine(child)?.let { return it }
        }
        return null
    }

    private fun lastDescendantLine(node: Any?): TiptapEditorLine? {
        val element = node as? YXmlElementType ?: return null
        val children = element.toArray()
        for (index in children.indices.reversed()) {
            lastDescendantLine(children[index])?.let { return it }
        }
        return lineForNode(element)
    }

    private fun nodeLength(node: Any?): Int =
        when (node) {
            is YXmlTextType -> textLength(node)
            is YXmlElementType -> if (node.nodeName == TiptapYjsNodes.HARD_BREAK) 1 else 0
            else -> 0
        }

    private fun textLength(text: YXmlTextType): Int = text.toDelta().ops.sumOf { op -> (op.insert as? String)?.length ?: 0 }
}
