package com.github.woodsmarshes.chat.core.document.editor

import com.github.woodsmarshes.chat.core.document.TiptapBlock
import com.github.woodsmarshes.chat.core.document.TiptapCodeBlock
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapHeading
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapTextAlign

/**
 * Immutable editable view of a Tiptap document with stable block ids assigned to every block.
 *
 * Editing commands create new instances that share unchanged block subtrees and line metadata.
 * [text] is the flattened editable buffer exposed to text-input adapters: editable leaf blocks are
 * joined by one `'\n'` separator, hard breaks contribute `'\n'`, and atomic blocks contribute no
 * characters.
 */
class TiptapEditorDocument private constructor(
    internal val blocks: List<TiptapBlock>,
    internal val leafRefs: List<EditorLeafRef>,
) {
    /** Canonical Tiptap document of this snapshot. */
    val document: TiptapDocument = TiptapDocument(blocks)

    /** Metadata for every editable leaf line in document order. */
    val lines: List<TiptapEditorLine> = leafRefs.map { it.line }

    /** Total length of [text] in UTF-16 code units. */
    val length: Int = lines.lastOrNull()?.end ?: 0

    /** Flattened editable text; computed lazily so single-line edits avoid copying the document. */
    val text: String by lazy(LazyThreadSafetyMode.NONE) {
        buildString(length) {
            lines.forEachIndexed { index, line ->
                if (index > 0) append('\n')
                append(line.text)
            }
        }
    }

    /** Cached presentation projection used by native editor renderers. */
    val presentation: EditorPresentation by lazy(LazyThreadSafetyMode.NONE) {
        buildEditorPresentation(this)
    }

    private val lineIndexByBlockId: Map<String, Int> by lazy(LazyThreadSafetyMode.NONE) {
        val result = HashMap<String, Int>(lines.size)
        lines.forEach { line -> result[line.blockId] = line.index }
        result
    }

    fun toTiptapDocument(): TiptapDocument = document

    internal fun replaceLeafBlock(
        blocks: List<TiptapBlock>,
        lineIndex: Int,
        newBlock: TiptapBlock,
    ): TiptapEditorDocument {
        val oldRef =
            leafRefs.getOrNull(lineIndex)
                ?: throw TiptapEditorException("Invalid editor line index $lineIndex")
        val oldLine = oldRef.line
        val blockId =
            newBlock.blockId
                ?: throw TiptapEditorException("Editor blocks must carry a blockId")
        if (blockId != oldLine.blockId) {
            throw TiptapEditorException("Leaf replacement must preserve its blockId")
        }
        val type: EditorLineType
        val headingLevel: Int?
        val textAlign: TiptapTextAlign?
        val codeLanguage: String?
        val newText: String
        when (newBlock) {
            is TiptapParagraph -> {
                type = EditorLineType.PARAGRAPH
                headingLevel = null
                textAlign = newBlock.textAlign
                codeLanguage = null
                newText = flattenedInlineText(newBlock.content)
            }

            is TiptapHeading -> {
                type = EditorLineType.HEADING
                headingLevel = newBlock.level
                textAlign = newBlock.textAlign
                codeLanguage = null
                newText = flattenedInlineText(newBlock.content)
            }

            is TiptapCodeBlock -> {
                type = EditorLineType.CODE_BLOCK
                headingLevel = null
                textAlign = null
                codeLanguage = newBlock.language
                newText = newBlock.text
            }

            else -> {
                throw TiptapEditorException("Leaf replacement must be an editable text block")
            }
        }
        val newLine =
            TiptapEditorLine(
                index = lineIndex,
                blockId = blockId,
                type = type,
                headingLevel = headingLevel,
                textAlign = textAlign,
                codeLanguage = codeLanguage,
                text = newText,
                start = oldLine.start,
                end = oldLine.start + newText.length,
            )
        val delta = newText.length - oldLine.length
        val newRefs = ArrayList<EditorLeafRef>(leafRefs.size)
        for (index in leafRefs.indices) {
            when {
                index < lineIndex -> {
                    newRefs += leafRefs[index]
                }

                index == lineIndex -> {
                    newRefs += EditorLeafRef(oldRef.address, newBlock, newLine)
                }

                delta == 0 -> {
                    newRefs += leafRefs[index]
                }

                else -> {
                    val ref = leafRefs[index]
                    val line = ref.line
                    newRefs +=
                        EditorLeafRef(
                            address = ref.address,
                            block = ref.block,
                            line =
                                line.copy(
                                    start = line.start + delta,
                                    end = line.end + delta,
                                ),
                        )
                }
            }
        }
        return TiptapEditorDocument(blocks, newRefs)
    }

    /** Resolves any flat offset in `0..length` to a leaf line and in-line offset. */
    fun resolve(offset: Int): EditorPosition? {
        if (lines.isEmpty()) return null
        val clamped = offset.coerceIn(0, length)
        var low = 0
        var high = lines.lastIndex
        while (low < high) {
            val middle = (low + high) ushr 1
            if (clamped <= lines[middle].end) {
                high = middle
            } else {
                low = middle + 1
            }
        }
        val line = lines[low]
        return EditorPosition(
            lineIndex = low,
            offset = (clamped - line.start).coerceIn(0, line.length),
        )
    }

    internal fun resolveSelection(selection: EditorSelection): ResolvedSelection? {
        val start = resolve(selection.start) ?: return null
        val end = resolve(selection.end) ?: return null
        return ResolvedSelection(start = start, end = end)
    }

    fun lineAt(offset: Int): TiptapEditorLine? = resolve(offset)?.let { lines[it.lineIndex] }

    fun line(index: Int): TiptapEditorLine? = lines.getOrNull(index)

    fun lineForBlockId(blockId: String): TiptapEditorLine? = lineIndexByBlockId[blockId]?.let(lines::get)

    internal fun lineIndexOfBlockId(blockId: String): Int? = lineIndexByBlockId[blockId]

    /** Flat offset of [offset] inside [lineIndex]. */
    fun flatOffset(
        lineIndex: Int,
        offset: Int,
    ): Int {
        val line =
            lines.getOrNull(lineIndex)
                ?: throw TiptapEditorException("Invalid editor line index $lineIndex")
        return line.start + offset.coerceIn(0, line.length)
    }

    /** Collapsed flat selection at [offset] inside [lineIndex]. */
    fun selectionAt(
        lineIndex: Int,
        offset: Int,
    ): EditorSelection {
        val flat = flatOffset(lineIndex, offset)
        return EditorSelection(flat, flat)
    }

    /** Flat selection between two resolved line positions. */
    fun selectionBetween(
        anchorLineIndex: Int,
        anchorOffset: Int,
        focusLineIndex: Int,
        focusOffset: Int,
    ): EditorSelection =
        EditorSelection(
            anchor = flatOffset(anchorLineIndex, anchorOffset),
            focus = flatOffset(focusLineIndex, focusOffset),
        )

    /** Substring of [text] clamped to the document bounds. */
    fun textIn(
        start: Int,
        endExclusive: Int,
    ): String {
        if (start >= endExclusive || length == 0) return ""
        val from = start.coerceIn(0, length)
        val to = endExclusive.coerceIn(from, length)
        if (from >= to) return ""
        return text.substring(from, to)
    }

    internal fun leafAtLine(lineIndex: Int): EditorLeafRef =
        leafRefs.getOrNull(lineIndex)
            ?: throw TiptapEditorException("Invalid editor line index $lineIndex")

    internal fun flatSelectionForBlockId(
        blockId: String,
        offsetInBlock: Int,
    ): EditorSelection? {
        val line = lineForBlockId(blockId) ?: return null
        val flat = line.start + offsetInBlock.coerceIn(0, line.length)
        return EditorSelection(flat, flat)
    }

    internal companion object {
        fun fromBlocks(blocks: List<TiptapBlock>): TiptapEditorDocument {
            if (blocks.isEmpty()) {
                throw TiptapEditorException("An editor document requires at least one block")
            }
            return TiptapEditorDocument(blocks, buildEditorLeaves(blocks))
        }

        fun fromDocument(
            document: TiptapDocument,
            allocate: (String?) -> String,
        ): TiptapEditorDocument {
            val blocks = assignEditorBlockIds(document.blocks, allocate)
            return fromBlocks(blocks)
        }
    }
}
