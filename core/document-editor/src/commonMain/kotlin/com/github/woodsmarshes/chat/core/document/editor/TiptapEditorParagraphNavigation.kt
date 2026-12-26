package com.github.woodsmarshes.chat.core.document.editor

/**
 * Moves the selection between paragraph boundaries in the flattened document text.
 *
 * Paragraphs are delimited by raw `'\n'` characters, including hard breaks and line feeds inside
 * code blocks. An offset on a separator belongs to the preceding paragraph. Moving up targets the
 * start of the paragraph containing the selection start, or the previous paragraph start when
 * already there; moving down targets the end of the paragraph containing the selection end, or
 * the next paragraph end when already there.
 */
fun TiptapEditorState.moveToAdjacentParagraph(
    up: Boolean,
    extendSelection: Boolean = false,
) {
    val text = document.text
    val length = text.length
    val current = selection
    val target =
        if (up) {
            paragraphMoveUpTarget(text, current.start.coerceIn(0, length))
        } else {
            paragraphMoveDownTarget(text, current.end.coerceIn(0, length))
        }
    val nextSelection =
        if (extendSelection) {
            EditorSelection(anchor = current.start, focus = target)
        } else {
            EditorSelection(target, target)
        }
    setSelection(nextSelection)
}

private fun paragraphMoveUpTarget(
    text: String,
    offset: Int,
): Int {
    val start = rawParagraphStart(text, offset)
    return if (offset == start && start > 0) rawParagraphStart(text, start - 1) else start
}

private fun paragraphMoveDownTarget(
    text: String,
    offset: Int,
): Int {
    val end = rawParagraphEndAtOrAfter(text, offset)
    return if (offset == end && end < text.length) rawParagraphEndAtOrAfter(text, end + 1) else end
}

private fun rawParagraphStart(
    text: String,
    offset: Int,
): Int {
    var start = offset.coerceIn(0, text.length)
    while (start > 0 && text[start - 1] != '\n') start--
    return start
}

private fun rawParagraphEndAtOrAfter(
    text: String,
    offset: Int,
): Int {
    val start = offset.coerceIn(0, text.length)
    if (start < text.length && text[start] == '\n') return start
    val newline = text.indexOf('\n', start)
    return if (newline < 0) text.length else newline
}
