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
) {
    if (buffer.asCharSequence().toString() != plan.rawText) return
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
 * Creates a stable output transformation that derives the display plan from the binding's current
 * document so style-only changes (marks, theme, image heights) also refresh the rendered text.
 */
@Composable
internal fun rememberEditorOutputTransformation(
    binding: TiptapEditorBinding,
    style: TiptapDocumentStyle,
    density: Density,
    imageHeightsPx: Map<String, Int>,
    markerWidthsPx: Map<String, Float> = emptyMap(),
    codeTokens: ((String, String?) -> List<TiptapCodeToken>)? = null,
): OutputTransformation =
    remember(binding, style, density, imageHeightsPx, markerWidthsPx, codeTokens) {
        OutputTransformation {
            val document = binding.document
            val rawText = asCharSequence().toString()
            if (rawText != document.text) return@OutputTransformation
            val plan =
                buildEditorDisplayPlan(
                    presentation = document.presentation,
                    rawText = rawText,
                    style = style,
                    density = density,
                    imageHeightsPx = imageHeightsPx,
                    markerWidthsPx = markerWidthsPx,
                    codeTokens = codeTokens,
                )
            applyEditorDisplayPlan(plan, this)
        }
    }
