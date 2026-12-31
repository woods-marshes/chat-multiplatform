package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.unit.Density
import com.github.woodsmarshes.chat.core.document.TiptapCodeToken
import com.github.woodsmarshes.chat.core.document.ui.TiptapDocumentStyle

/** Applies [plan] to a raw text buffer inside an [OutputTransformation]. */
internal fun applyEditorDisplayPlan(
    plan: EditorDisplayPlan,
    buffer: TextFieldBuffer,
    rawText: String = buffer.asCharSequence().toString(),
) {
    if (rawText != plan.rawText) return
    for (index in plan.replacements.lastIndex downTo 0) {
        val replacement = plan.replacements[index]
        buffer.replace(replacement.rawStart, replacement.rawEnd, replacement.replacement)
    }
    for (span in plan.spanStyles) {
        buffer.addStyle(span.style, span.start, span.end)
    }
    for (paragraph in plan.paragraphStyles) {
        buffer.addStyle(paragraph.style, paragraph.start, paragraph.end)
    }
}

/**
 * Creates an output transformation whose identity stays stable for [binding] while still observing
 * the latest display plan and style.
 *
 * BasicTextField keys its TransformedTextFieldState (and IME input session) on the transformation
 * instance. Recreating it on every edit restarts the input connection mid-gesture, which breaks
 * IME key repeats such as holding Backspace.
 */
@Composable
internal fun rememberEditorOutputTransformation(
    binding: TiptapEditorBinding,
    plan: EditorDisplayPlan,
    style: TiptapDocumentStyle,
    density: Density,
    imageHeightsPx: Map<String, Int>,
    markerWidthsPx: Map<String, Float> = emptyMap(),
    codeTokens: ((String, String?) -> List<TiptapCodeToken>)? = null,
): OutputTransformation {
    val params =
        rememberUpdatedState(
            EditorOutputTransformationParams(
                plan = plan,
                style = style,
                density = density,
                imageHeightsPx = imageHeightsPx,
                markerWidthsPx = markerWidthsPx,
                codeTokens = codeTokens,
            ),
        )
    return remember(binding) { EditorOutputTransformation(binding, params) }
}

private data class EditorOutputTransformationParams(
    val plan: EditorDisplayPlan,
    val style: TiptapDocumentStyle,
    val density: Density,
    val imageHeightsPx: Map<String, Int>,
    val markerWidthsPx: Map<String, Float>,
    val codeTokens: ((String, String?) -> List<TiptapCodeToken>)?,
)

private class EditorOutputTransformation(
    private val binding: TiptapEditorBinding,
    private val params: State<EditorOutputTransformationParams>,
) : OutputTransformation {
    override fun TextFieldBuffer.transformOutput() {
        val current = params.value
        val rawText = asCharSequence().toString()
        val plan = current.plan
        if (rawText == plan.rawText) {
            applyEditorDisplayPlan(plan, this, rawText)
            return
        }
        val document = binding.document
        if (rawText != document.text) return
        val fallback =
            buildEditorDisplayPlan(
                presentation = document.presentation,
                rawText = rawText,
                style = current.style,
                density = current.density,
                imageHeightsPx = current.imageHeightsPx,
                markerWidthsPx = current.markerWidthsPx,
                codeTokens = current.codeTokens,
            )
        applyEditorDisplayPlan(fallback, this, rawText)
    }
}
