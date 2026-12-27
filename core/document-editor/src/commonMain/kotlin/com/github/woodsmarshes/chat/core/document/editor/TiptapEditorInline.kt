package com.github.woodsmarshes.chat.core.document.editor

import com.github.woodsmarshes.chat.core.document.TiptapHardBreak
import com.github.woodsmarshes.chat.core.document.TiptapInline
import com.github.woodsmarshes.chat.core.document.TiptapMark
import com.github.woodsmarshes.chat.core.document.TiptapSchema
import com.github.woodsmarshes.chat.core.document.TiptapText

/** Flattened text of inline content; hard breaks contribute one line feed. */
internal fun flattenedInlineText(content: List<TiptapInline>): String {
    if (content.isEmpty()) return ""
    return buildString {
        for (item in content) {
            when (item) {
                is TiptapText -> append(item.text)
                is TiptapHardBreak -> append('\n')
            }
        }
    }
}

internal fun inlineLength(content: List<TiptapInline>): Int {
    var length = 0
    for (item in content) {
        length += item.flattenedLength()
    }
    return length
}

internal fun TiptapInline.flattenedLength(): Int =
    when (this) {
        is TiptapText -> text.length
        is TiptapHardBreak -> 1
    }

internal val TiptapInline.editorMarks: List<TiptapMark>
    get() =
        when (this) {
            is TiptapText -> marks
            is TiptapHardBreak -> marks
        }

/**
 * Normalizes marks into Tiptap's canonical order.
 *
 * Duplicate mark types keep the last occurrence, and [TiptapMark.Code] remains exclusive because
 * the persisted schema rejects combining it with any other mark.
 */
internal fun canonicalEditorMarks(marks: List<TiptapMark>): List<TiptapMark> {
    if (marks.isEmpty()) return emptyList()
    if (marks.size == 1) return marks.toList()
    val byType = LinkedHashMap<String, TiptapMark>(marks.size)
    for (mark in marks) {
        byType[mark.type] = mark
    }
    if (byType.containsKey(TiptapMark.CODE)) {
        return listOf(TiptapMark.Code)
    }
    return byType.values.sortedBy { mark -> TiptapSchema.markOrder.indexOf(mark.type) }
}

/** Adds or replaces a mark; applying code exclusive mark replaces every other mark. */
internal fun withEditorMark(
    marks: List<TiptapMark>,
    mark: TiptapMark,
): List<TiptapMark> {
    if (mark is TiptapMark.Code) return listOf(TiptapMark.Code)
    val filtered = marks.filter { it.type != mark.type && it.type != TiptapMark.CODE }
    return canonicalEditorMarks(filtered + mark)
}

internal fun withoutEditorMark(
    marks: List<TiptapMark>,
    markType: String,
): List<TiptapMark> {
    if (marks.none { it.type == markType }) return marks
    return marks.filter { it.type != markType }
}

internal fun List<TiptapMark>.hasEditorMark(mark: TiptapMark): Boolean = any { it == mark }

internal fun List<TiptapMark>.hasEditorMarkType(type: String): Boolean = any { it.type == type }

/** Merges adjacent text nodes with equal marks and canonicalizes every mark list. */
internal fun normalizeEditorInline(content: List<TiptapInline>): List<TiptapInline> {
    if (content.isEmpty()) return emptyList()
    val result = ArrayList<TiptapInline>(content.size)
    for (item in content) {
        when (item) {
            is TiptapText -> {
                if (item.text.isEmpty()) continue
                val marks = canonicalEditorMarks(item.marks)
                val previous = result.lastOrNull()
                if (previous is TiptapText && previous.marks == marks) {
                    result[result.lastIndex] = TiptapText(previous.text + item.text, marks)
                } else {
                    result += TiptapText(item.text, marks)
                }
            }

            is TiptapHardBreak -> {
                result += TiptapHardBreak(canonicalEditorMarks(item.marks))
            }
        }
    }
    return result
}

/** Slices inline content by flattened UTF-16 offsets. */
internal fun sliceEditorInline(
    content: List<TiptapInline>,
    start: Int,
    endExclusive: Int,
): List<TiptapInline> {
    if (content.isEmpty()) return emptyList()
    val total = inlineLength(content)
    val from = start.coerceIn(0, total)
    val to = endExclusive.coerceIn(from, total)
    if (from >= to) return emptyList()
    val result = ArrayList<TiptapInline>()
    var cursor = 0
    for (item in content) {
        val length = item.flattenedLength()
        val itemStart = cursor
        val itemEnd = cursor + length
        cursor = itemEnd
        if (itemEnd <= from) continue
        if (itemStart >= to) break
        val localStart = maxOf(from, itemStart) - itemStart
        val localEnd = minOf(to, itemEnd) - itemStart
        if (localStart >= localEnd) continue
        when (item) {
            is TiptapText -> {
                result +=
                    TiptapText(
                        text = item.text.substring(localStart, localEnd),
                        marks = canonicalEditorMarks(item.marks),
                    )
            }

            is TiptapHardBreak -> {
                result += TiptapHardBreak(canonicalEditorMarks(item.marks))
            }
        }
    }
    return normalizeEditorInline(result)
}

/** Splits inline content at a flattened offset, preserving marks on both halves. */
internal fun splitEditorInline(
    content: List<TiptapInline>,
    offset: Int,
): Pair<List<TiptapInline>, List<TiptapInline>> {
    val total = inlineLength(content)
    val at = offset.coerceIn(0, total)
    return sliceEditorInline(content, 0, at) to sliceEditorInline(content, at, total)
}

/** Converts plain text to inline runs, turning line feeds into hard breaks. */
internal fun inlineFromPlainText(
    text: String,
    marks: List<TiptapMark> = emptyList(),
): List<TiptapInline> {
    if (text.isEmpty()) return emptyList()
    val canonical = canonicalEditorMarks(marks)
    val result = ArrayList<TiptapInline>()
    val parts = text.split('\n')
    parts.forEachIndexed { index, part ->
        if (index > 0) result += TiptapHardBreak(canonical)
        if (part.isNotEmpty()) result += TiptapText(part, canonical)
    }
    return normalizeEditorInline(result)
}

/** Replaces a flattened inline range with pre-built inline content. */
internal fun replaceEditorInlineRange(
    content: List<TiptapInline>,
    start: Int,
    endExclusive: Int,
    replacement: List<TiptapInline>,
): List<TiptapInline> {
    val total = inlineLength(content)
    val from = start.coerceIn(0, total)
    val to = endExclusive.coerceIn(from, total)
    val result = ArrayList<TiptapInline>()
    if (from > 0) result += sliceEditorInline(content, 0, from)
    result += replacement
    if (to < total) result += sliceEditorInline(content, to, total)
    return normalizeEditorInline(result)
}

internal fun insertEditorInline(
    content: List<TiptapInline>,
    offset: Int,
    inserted: List<TiptapInline>,
): List<TiptapInline> = replaceEditorInlineRange(content, offset, offset, inserted)

/**
 * Maps marks on a flattened range. [transform] receives each affected segment's canonical marks.
 */
internal fun mapEditorMarksInRange(
    content: List<TiptapInline>,
    start: Int,
    endExclusive: Int,
    transform: (List<TiptapMark>) -> List<TiptapMark>,
): List<TiptapInline> {
    val total = inlineLength(content)
    val from = start.coerceIn(0, total)
    val to = endExclusive.coerceIn(from, total)
    if (from >= to) return content
    val result = ArrayList<TiptapInline>(content.size + 2)
    var cursor = 0
    for (item in content) {
        val length = item.flattenedLength()
        val itemStart = cursor
        val itemEnd = cursor + length
        cursor = itemEnd
        if (itemEnd <= from || itemStart >= to) {
            result += item
            continue
        }
        when (item) {
            is TiptapText -> {
                val marks = canonicalEditorMarks(item.marks)
                val localFrom = (maxOf(from, itemStart) - itemStart).coerceIn(0, length)
                val localTo = (minOf(to, itemEnd) - itemStart).coerceIn(localFrom, length)
                if (localFrom > 0) {
                    result += TiptapText(item.text.substring(0, localFrom), marks)
                }
                if (localTo > localFrom) {
                    result +=
                        TiptapText(
                            text = item.text.substring(localFrom, localTo),
                            marks = canonicalEditorMarks(transform(marks)),
                        )
                }
                if (localTo < length) {
                    result += TiptapText(item.text.substring(localTo), marks)
                }
            }

            is TiptapHardBreak -> {
                val marks = canonicalEditorMarks(item.marks)
                result += TiptapHardBreak(canonicalEditorMarks(transform(marks)))
            }
        }
    }
    return normalizeEditorInline(result)
}

/** Marks shared by every character in the flattened range, in canonical order. */
internal fun commonEditorMarksInRange(
    content: List<TiptapInline>,
    start: Int,
    endExclusive: Int,
): List<TiptapMark> {
    val total = inlineLength(content)
    val from = start.coerceIn(0, total)
    val to = endExclusive.coerceIn(from, total)
    if (from >= to) return emptyList()
    var common: List<TiptapMark>? = null
    var cursor = 0
    for (item in content) {
        val length = item.flattenedLength()
        val itemStart = cursor
        val itemEnd = cursor + length
        cursor = itemEnd
        if (itemEnd <= from) continue
        if (itemStart >= to) break
        val marks = canonicalEditorMarks(item.editorMarks)
        common =
            if (common == null) {
                marks
            } else {
                common.filter { mark -> marks.any { it == mark } }
            }
        if (common.isEmpty()) return emptyList()
    }
    return common ?: emptyList()
}

/** True when every character in the range has exactly [mark]. */
internal fun hasEditorMarkThroughout(
    content: List<TiptapInline>,
    start: Int,
    endExclusive: Int,
    mark: TiptapMark,
): Boolean {
    val total = inlineLength(content)
    val from = start.coerceIn(0, total)
    val to = endExclusive.coerceIn(from, total)
    if (from >= to) return false
    var found = false
    var cursor = 0
    for (item in content) {
        val length = item.flattenedLength()
        val itemStart = cursor
        val itemEnd = cursor + length
        cursor = itemEnd
        if (itemEnd <= from) continue
        if (itemStart >= to) break
        found = true
        val marks = canonicalEditorMarks(item.editorMarks)
        if (!marks.any { it == mark }) return false
    }
    return found
}

/**
 * Marks inherited by text typed at a collapsed position. The character before the caret wins so
 * typed text continues the preceding run; at offset zero the following run is used.
 */
internal fun editorMarksAtCursor(
    content: List<TiptapInline>,
    offset: Int,
): List<TiptapMark> {
    if (content.isEmpty()) return emptyList()
    val total = inlineLength(content)
    val clamped = offset.coerceIn(0, total)
    val probe = if (clamped > 0) clamped - 1 else 0
    var cursor = 0
    for (item in content) {
        val length = item.flattenedLength()
        if (probe < cursor + length) {
            return canonicalEditorMarks(item.editorMarks)
        }
        cursor += length
    }
    return canonicalEditorMarks(content.last().editorMarks)
}

internal fun editorMarksAtCharacterOffset(
    content: List<TiptapInline>,
    offset: Int,
): List<TiptapMark> {
    if (offset < 0) return emptyList()
    var cursor = 0
    for (item in content) {
        val length = item.flattenedLength()
        if (offset < cursor + length) {
            return canonicalEditorMarks(item.editorMarks)
        }
        cursor += length
    }
    return emptyList()
}

internal data class EditorLinkSpan(
    val mark: TiptapMark.Link,
    val start: Int,
    val endExclusive: Int,
)

/**
 * Finds the complete contiguous link run touched by an inline selection range.
 *
 * For a collapsed cursor the preceding character wins, matching [editorMarksAtCursor]. A non-empty
 * selection must be covered by the same link mark throughout.
 */
internal fun editorLinkSpanInRange(
    content: List<TiptapInline>,
    start: Int,
    endExclusive: Int,
): EditorLinkSpan? {
    if (content.isEmpty()) return null
    val total = inlineLength(content)
    if (total == 0) return null
    val from = start.coerceIn(0, total)
    val to = endExclusive.coerceIn(from, total)
    val collapsed = from == to
    val probe = if (collapsed) (if (from > 0) from - 1 else 0) else from
    if (probe >= total) return null

    data class Segment(
        val start: Int,
        val endExclusive: Int,
        val link: TiptapMark.Link?,
    )

    val segments = ArrayList<Segment>()
    var cursor = 0
    for (item in content) {
        val length = item.flattenedLength()
        if (length > 0) {
            val link =
                canonicalEditorMarks(item.editorMarks)
                    .filterIsInstance<TiptapMark.Link>()
                    .firstOrNull()
            segments += Segment(cursor, cursor + length, link)
        }
        cursor += length
    }
    if (segments.isEmpty()) return null

    val probeIndex = segments.indexOfFirst { probe in it.start until it.endExclusive }
    if (probeIndex < 0) return null
    val link = segments[probeIndex].link ?: return null
    if (!collapsed) {
        var covered = false
        for (segment in segments) {
            if (segment.endExclusive <= from || segment.start >= to) continue
            if (segment.link != link) return null
            covered = true
        }
        if (!covered) return null
    }

    var first =
        if (collapsed) {
            probeIndex
        } else {
            segments.indexOfFirst { it.endExclusive > from && it.start < to }
        }
    var last =
        if (collapsed) {
            probeIndex
        } else {
            segments.indexOfLast { it.endExclusive > from && it.start < to }
        }
    if (first < 0 || last < first) return null
    while (first > 0 && segments[first - 1].link == link && segments[first - 1].endExclusive == segments[first].start) {
        first--
    }
    while (
        last < segments.lastIndex &&
        segments[last + 1].link == link &&
        segments[last + 1].start == segments[last].endExclusive
    ) {
        last++
    }
    return EditorLinkSpan(mark = link, start = segments[first].start, endExclusive = segments[last].endExclusive)
}
