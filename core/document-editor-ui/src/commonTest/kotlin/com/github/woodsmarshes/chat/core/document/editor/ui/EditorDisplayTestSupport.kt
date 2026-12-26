package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import com.github.woodsmarshes.chat.core.document.ui.TiptapCodeBlockStyle
import com.github.woodsmarshes.chat.core.document.ui.TiptapDocumentColors
import com.github.woodsmarshes.chat.core.document.ui.TiptapDocumentStyle
import com.github.woodsmarshes.chat.core.document.ui.TiptapHeadingStyles
import com.github.woodsmarshes.chat.core.document.ui.TiptapInlineCodeStyle
import com.github.woodsmarshes.chat.core.document.ui.TiptapListStyle

internal val testEditorDensity =
    androidx.compose.ui.unit
        .Density(1f, 1f)

internal fun testEditorDocumentStyle(): TiptapDocumentStyle {
    val body = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, color = Color.Black)
    val heading =
        TextStyle(
            fontSize = 28.sp,
            lineHeight = 36.sp,
            color = Color.Black,
            fontFamily = FontFamily.SansSerif,
        )
    val headings =
        TiptapHeadingStyles(
            h1 = heading,
            h2 = heading,
            h3 = heading,
            h4 = heading,
            h5 = heading,
            h6 = heading,
        )
    val colors =
        TiptapDocumentColors(
            content = Color.Black,
            muted = Color.Gray,
            accent = Color.Blue,
            onAccent = Color.White,
            error = Color.Red,
            divider = Color.LightGray,
            quoteBar = Color.Gray,
            inlineCodeBackground = Color(0xFFEEEEEE),
            codeBlockBackground = Color(0xFFF5F5F5),
            codeBlockBorder = Color.LightGray,
            codeBlockForeground = Color.Black,
            codeActionBackground = Color(0xFFEEEEEE),
            codeActionForeground = Color.Gray,
            codeActionCopiedForeground = Color.Blue,
            imagePlaceholder = Color.LightGray,
            highlightPalette = emptyMap(),
            defaultHighlight = Color.Yellow,
        )
    return TiptapDocumentStyle(
        body = body,
        headings = headings,
        colors = colors,
        list = TiptapListStyle(markerStyle = body),
        inlineCode =
            TiptapInlineCodeStyle(
                textStyle = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, color = Color.Black),
                background = colors.inlineCodeBackground,
            ),
        codeBlock =
            TiptapCodeBlockStyle(
                textStyle = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, color = Color.Black),
                languageStyle = TextStyle(fontSize = 12.sp, color = Color.Gray),
                background = colors.codeBlockBackground,
                borderColor = colors.codeBlockBorder,
            ),
        link = TextLinkStyles(),
    )
}
