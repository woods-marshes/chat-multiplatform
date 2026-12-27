package com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts

import androidx.compose.runtime.Immutable
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

data class EditorQuickBarInsertion(
    val text: String,
    val caretOffset: Int,
)

/**
 * Expands `EditorQuickBarItem` text templates and resolves the insertion caret.
 *
 * `${yyyy}`-style tokens are replaced using [now] in [timeZone]. A template created with a
 * selected placeholder replaces that placeholder with the editor selection; a template created
 * with a mid-text caret wraps the editor selection between its prefix and suffix.
 */
fun resolveEditorQuickBarText(
    item: EditorQuickBarItem,
    selectedText: String,
    now: Instant = Clock.System.now(),
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
): EditorQuickBarInsertion {
    val content = item.content
    val expanded = expandEditorQuickBarDateTokens(content, now, timeZone)
    val placeholderStart = item.placeholderStart?.coerceIn(0, content.length)
    val placeholderEnd = item.placeholderEnd?.coerceIn(0, content.length)
    if (placeholderStart != null && placeholderEnd != null && placeholderStart < placeholderEnd) {
        val start = expanded.offsets[placeholderStart]
        val end = expanded.offsets[placeholderEnd]
        return if (selectedText.isNotEmpty()) {
            val replaced = expanded.text.replaceRange(start, end, selectedText)
            EditorQuickBarInsertion(replaced, start + selectedText.length)
        } else {
            EditorQuickBarInsertion(expanded.text, end)
        }
    }
    val rawCursor = item.cursorOffset.coerceIn(0, content.length)
    val cursor = expanded.offsets[rawCursor]
    if (selectedText.isNotEmpty() && rawCursor > 0 && rawCursor < content.length) {
        val wrapped =
            expanded.text.substring(0, cursor) +
                selectedText +
                expanded.text.substring(cursor)
        return EditorQuickBarInsertion(wrapped, cursor + selectedText.length)
    }
    if (selectedText.isNotEmpty()) {
        return EditorQuickBarInsertion(expanded.text, expanded.text.length)
    }
    return EditorQuickBarInsertion(expanded.text, cursor)
}

@Immutable
internal data class ExpandedEditorQuickBarTemplate(
    val text: String,
    val offsets: IntArray,
)

internal fun expandEditorQuickBarDateTokens(
    template: String,
    now: Instant = Clock.System.now(),
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
): ExpandedEditorQuickBarTemplate {
    val local = now.toLocalDateTime(timeZone)
    val out = StringBuilder(template.length)
    val offsets = IntArray(template.length + 1)
    var index = 0
    while (index < template.length) {
        offsets[index] = out.length
        if (
            template[index] == '\\' &&
            template.getOrNull(index + 1) == '$' &&
            template.getOrNull(index + 2) == '{'
        ) {
            out.append("\${")
            offsets[index + 1] = out.length
            offsets[index + 2] = out.length
            index += 3
            offsets[index] = out.length
            continue
        }
        if (template[index] == '$' && template.getOrNull(index + 1) == '{') {
            val close = template.indexOf('}', startIndex = index + 2)
            if (close > index + 2) {
                val token = template.substring(index + 2, close)
                val formatted = formatEditorQuickBarDateFormat(token, local)
                if (formatted != null) {
                    out.append(formatted)
                    for (inner in index + 1..close) {
                        offsets[inner] = out.length
                    }
                    index = close + 1
                    offsets[index] = out.length
                    continue
                }
            }
        }
        out.append(template[index])
        index++
        offsets[index] = out.length
    }
    return ExpandedEditorQuickBarTemplate(out.toString(), offsets)
}

private val dateTokenFormats =
    listOf(
        "yyyy",
        "yy",
        "MM",
        "M",
        "dd",
        "d",
        "HH",
        "H",
        "hh",
        "h",
        "mm",
        "m",
        "ss",
        "s",
    )

/**
 * Expands a token body such as `yyyy-MM-dd HH:mm` by replacing every known token in place.
 *
 * Returns null when the body contains unknown ASCII letters, so plain `${unknown}` text stays
 * literal instead of being partially rewritten.
 */
private fun formatEditorQuickBarDateFormat(
    format: String,
    local: LocalDateTime,
): String? {
    if (format.isEmpty()) return null
    val out = StringBuilder(format.length + 8)
    var matched = false
    var index = 0
    while (index < format.length) {
        val token = dateTokenFormats.firstOrNull { format.startsWith(it, startIndex = index) }
        if (token != null) {
            out.append(formatEditorQuickBarDateToken(token, local))
            matched = true
            index += token.length
            continue
        }
        val char = format[index]
        if (char in 'A'..'Z' || char in 'a'..'z') return null
        out.append(char)
        index++
    }
    return if (matched) out.toString() else null
}

private fun formatEditorQuickBarDateToken(
    token: String,
    local: LocalDateTime,
): String =
    when (token) {
        "yyyy" -> local.year.toString().padStart(4, '0')
        "yy" -> (local.year % 100).toString().padStart(2, '0')
        "MM" -> local.month.number.pad2()
        "M" -> local.month.number.toString()
        "dd" -> local.day.pad2()
        "d" -> local.day.toString()
        "HH" -> local.hour.pad2()
        "H" -> local.hour.toString()
        "hh" -> hour12(local.hour).pad2()
        "h" -> hour12(local.hour).toString()
        "mm" -> local.minute.pad2()
        "m" -> local.minute.toString()
        "ss" -> local.second.pad2()
        "s" -> local.second.toString()
        else -> token
    }

private fun hour12(hour: Int): Int = ((hour + 11) % 12) + 1

private fun Int.pad2(): String = toString().padStart(2, '0')
