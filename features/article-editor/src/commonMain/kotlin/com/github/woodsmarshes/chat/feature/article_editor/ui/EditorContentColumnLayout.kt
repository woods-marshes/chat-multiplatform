package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.document.ui.TiptapDocumentLayout
import com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts.EditorContentWidth

internal data class EditorContentColumnLayout(
    val maxWidth: Dp?,
    val horizontalPadding: Dp,
)

internal fun editorContentColumnLayout(
    mode: EditorContentWidth,
    availableWidth: Dp,
): EditorContentColumnLayout =
    when (mode) {
        EditorContentWidth.COMFORTABLE -> {
            EditorContentColumnLayout(
                maxWidth = TiptapDocumentLayout.ComfortableMaxWidth,
                horizontalPadding = TiptapDocumentLayout.horizontalPadding(availableWidth),
            )
        }

        EditorContentWidth.WIDE -> {
            EditorContentColumnLayout(
                maxWidth = TiptapDocumentLayout.WideMaxWidth,
                horizontalPadding = TiptapDocumentLayout.horizontalPadding(availableWidth),
            )
        }

        EditorContentWidth.FULL -> {
            EditorContentColumnLayout(
                maxWidth = null,
                horizontalPadding = 24.dp,
            )
        }
    }
