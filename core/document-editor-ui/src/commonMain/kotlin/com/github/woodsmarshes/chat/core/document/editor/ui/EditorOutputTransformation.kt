package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
 * Creates a stable output transformation that reuses [plan] when it matches the current buffer and
 * only rebuilds the display plan when a pending edit has not reached composition yet.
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
): OutputTransformation =
    remember(binding, plan, style, density, imageHeightsPx, markerWidthsPx, codeTokens) {
        OutputTransformation {
            val rawText = asCharSequence().toString()
            if (rawText == plan.rawText) {
                applyEditorDisplayPlan(plan, this, rawText)
                return@OutputTransformation
            }
            val document = binding.document
            if (rawText != document.text) return@OutputTransformation
            val fallback =
                buildEditorDisplayPlan(
                    presentation = document.presentation,
                    rawText = rawText,
                    style = style,
                    density = density,
                    imageHeightsPx = imageHeightsPx,
                    markerWidthsPx = markerWidthsPx,
                    codeTokens = codeTokens,
                )
            applyEditorDisplayPlan(fallback, this, rawText)
        }
    }
