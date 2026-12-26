package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.ui.text.TextRange

/** One contiguous replacement applied to the current editor text. */
internal data class EditorTextEdit(
    val start: Int,
    val endExclusive: Int,
    val replacement: String,
)

/** Final text, selection, and relative edit produced from one proposed input buffer. */
internal data class EditorInputPlan(
    val targetText: String,
    val targetSelection: TextRange,
    val edit: EditorTextEdit?,
    val reverted: Boolean = false,
)

/**
 * Computes one smallest contiguous replacement transforming [original] into [rewritten].
 *
 * Repeated characters can produce several equally small edits; [caret] picks the window whose
 * replacement ends at the caret when possible. Returns null when the texts are equal.
 */
internal fun smallestEditorTextEdit(
    original: CharSequence,
    rewritten: CharSequence,
    caret: Int,
): EditorTextEdit? {
    val originalLength = original.length
    val rewrittenLength = rewritten.length
    if (originalLength == rewrittenLength) {
        var same = true
        for (index in 0 until originalLength) {
            if (original[index] != rewritten[index]) {
                same = false
                break
            }
        }
        if (same) return null
    }

    val minLength = minOf(originalLength, rewrittenLength)
    var prefix = 0
    while (prefix < minLength && original[prefix] == rewritten[prefix]) prefix++
    var suffix = 0
    while (
        suffix < minLength &&
        original[originalLength - 1 - suffix] == rewritten[rewrittenLength - 1 - suffix]
    ) {
        suffix++
    }

    val kept = minOf(prefix + suffix, minLength)
    val minStart = maxOf(0, kept - suffix)
    val maxStart = minOf(prefix, kept)
    val replacementLength = rewrittenLength - kept
    val start = (caret - replacementLength).coerceIn(minStart, maxStart)
    val endExclusive = originalLength - kept + start
    val replacementEnd = start + replacementLength
    return EditorTextEdit(
        start = start,
        endExclusive = endExclusive,
        replacement = rewritten.substring(start, replacementEnd),
    )
}

/**
 * Plans the editor-level result for one proposed text field buffer change.
 *
 * Protects paragraph separators from IME edits that replace or delete `'\n'`, and materializes a
 * space when an IME commit steps its caret over a separator.
 */
internal fun planEditorInput(
    currentText: String,
    proposedText: String,
    originalSelection: TextRange,
    proposedSelection: TextRange,
    rawReplacement: String?,
): EditorInputPlan {
    if (proposedText == currentText) {
        return EditorInputPlan(
            targetText = currentText,
            targetSelection = proposedSelection.clampedTo(currentText.length),
            edit = null,
        )
    }

    val edit = smallestEditorTextEdit(currentText, proposedText, proposedSelection.start)

    // IME replaced a paragraph separator with trailing space text: keep the separator.
    if (
        edit != null &&
        edit.start < edit.endExclusive &&
        edit.replacement.endsWith(' ') &&
        edit.endExclusive - 1 in currentText.indices &&
        currentText[edit.endExclusive - 1] == '\n'
    ) {
        val protectedText =
            currentText.replaceRange(edit.start, edit.endExclusive - 1, edit.replacement)
        val protectedSelection = proposedSelection.clampedTo(protectedText.length)
        return EditorInputPlan(
            targetText = protectedText,
            targetSelection = protectedSelection,
            edit = smallestEditorTextEdit(currentText, protectedText, protectedSelection.start),
        )
    }

    // IME deleted a single paragraph separator: ignore the deletion.
    if (
        edit != null &&
        edit.replacement.isEmpty() &&
        edit.endExclusive - edit.start == 1 &&
        edit.start in currentText.indices &&
        currentText[edit.start] == '\n'
    ) {
        return EditorInputPlan(
            targetText = currentText,
            targetSelection = proposedSelection.clampedTo(currentText.length),
            edit = null,
            reverted = true,
        )
    }

    if (
        edit != null &&
        originalSelection.collapsed &&
        originalSelection.start in currentText.indices &&
        currentText[originalSelection.start] == '\n' &&
        proposedSelection.collapsed &&
        proposedSelection.start >= 1
    ) {
        val boundary = proposedSelection.start - 1
        val insertedText = rawReplacement ?: edit.replacement
        val committedText =
            insertedText.isNotEmpty() && '\n' !in insertedText
        if (
            boundary in proposedText.indices &&
            proposedText[boundary] == '\n' &&
            boundary >= edit.start + edit.replacement.length &&
            committedText
        ) {
            val materializedText =
                proposedText.substring(0, boundary) + " " + proposedText.substring(boundary)
            val materializedSelection = proposedSelection.clampedTo(materializedText.length)
            return EditorInputPlan(
                targetText = materializedText,
                targetSelection = materializedSelection,
                edit =
                    smallestEditorTextEdit(
                        original = currentText,
                        rewritten = materializedText,
                        caret = materializedSelection.start,
                    ),
            )
        }
    }

    val clampedSelection = proposedSelection.clampedTo(proposedText.length)
    return EditorInputPlan(
        targetText = proposedText,
        targetSelection = clampedSelection,
        edit = smallestEditorTextEdit(currentText, proposedText, clampedSelection.start),
    )
}

internal fun commonPrefixLength(
    first: String,
    second: String,
): Int {
    val limit = minOf(first.length, second.length)
    var index = 0
    while (index < limit && first[index] == second[index]) index++
    return index
}

internal fun commonSuffixLength(
    first: String,
    second: String,
    prefixLength: Int,
): Int {
    val limit = minOf(first.length, second.length) - prefixLength
    var length = 0
    while (length < limit && first[first.length - 1 - length] == second[second.length - 1 - length]) {
        length++
    }
    return length
}

internal fun TextRange.clampedTo(length: Int): TextRange =
    TextRange(
        start.coerceIn(0, length),
        end.coerceIn(0, length),
    )
