package com.github.woodsmarshes.chat.core.document.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.github.woodsmarshes.chat.core.document.TiptapCodeTokenKind
import com.github.woodsmarshes.chat.core.ui.theme.isMiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.Colors as MiuixColors
import top.yukonga.miuix.kmp.theme.TextStyles as MiuixTextStyles

/**
 * Keeps the first and last visual lines of every document paragraph at its full configured line
 * height. Compose trims the extra leading by default, which makes carets, selection highlights and
 * annotation anchors shorter on the first and last visual lines than on middle lines.
 */
val TiptapDocumentLineHeightStyle: LineHeightStyle =
    LineHeightStyle(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.None,
    )

/**
 * Base colors used by the document renderer, resolved from the active Miuix or Material 3 theme.
 */
@Immutable
data class TiptapDocumentColors(
    val content: Color,
    val muted: Color,
    val accent: Color,
    val onAccent: Color,
    val error: Color,
    val divider: Color,
    val quoteBar: Color,
    val inlineCodeBackground: Color,
    val codeBlockBackground: Color,
    val codeBlockBorder: Color,
    val codeBlockForeground: Color,
    val codeActionBackground: Color,
    val codeActionForeground: Color,
    val codeActionCopiedForeground: Color,
    val imagePlaceholder: Color,
    val highlightPalette: Map<String, Color>,
    val defaultHighlight: Color,
) {
    /** Resolves a persisted Tiptap highlight color (CSS variable, hex or rgb/rgba). */
    fun highlightColor(value: String?): Color = TiptapHighlightColors.resolve(value, highlightPalette, defaultHighlight)
}

@Immutable
data class TiptapHeadingStyles(
    val h1: TextStyle,
    val h2: TextStyle,
    val h3: TextStyle,
    val h4: TextStyle,
    val h5: TextStyle,
    val h6: TextStyle,
) {
    operator fun get(level: Int): TextStyle =
        when (level) {
            1 -> h1
            2 -> h2
            3 -> h3
            4 -> h4
            5 -> h5
            6 -> h6
            else -> h1
        }
}

@Immutable
data class TiptapDocumentSpacing(
    val blockSpacing: Dp = 14.dp,
    val nestedBlockSpacing: Dp = 8.dp,
    val quoteBarWidth: Dp = 3.dp,
    val quoteGap: Dp = 14.dp,
)

@Immutable
data class TiptapListStyle(
    val bullet: String = "•",
    val markerStyle: TextStyle = TextStyle(),
    val markerMinWidth: Dp = 22.dp,
    val markerGap: Dp = 8.dp,
    val itemSpacing: Dp = 6.dp,
    val taskCheckboxSize: Dp = 20.dp,
    val taskCheckboxGap: Dp = 10.dp,
    val taskCheckboxCornerRadius: Dp = 5.dp,
    /** Extra top offset added after vertically centering the checkbox in the first text line. */
    val taskCheckboxTopPadding: Dp = 0.dp,
)

@Immutable
data class TiptapInlineCodeStyle(
    val textStyle: TextStyle,
    val background: Color,
)

/**
 * Colors for read-view code block syntax highlighting, readable on light and dark backgrounds.
 */
@Immutable
data class TiptapCodeHighlightColors(
    val keyword: Color = Color(0xFFC2619D),
    val string: Color = Color(0xFF4E9A51),
    val number: Color = Color(0xFFC77B2B),
    val comment: Color = Color(0xFF8A8F98),
    val annotation: Color = Color(0xFFA9882F),
) {
    /** Returns the span style applied to tokens of [kind]. */
    fun spanStyle(kind: TiptapCodeTokenKind): SpanStyle =
        when (kind) {
            TiptapCodeTokenKind.KEYWORD -> SpanStyle(color = keyword)
            TiptapCodeTokenKind.STRING -> SpanStyle(color = string)
            TiptapCodeTokenKind.NUMBER -> SpanStyle(color = number)
            TiptapCodeTokenKind.COMMENT -> SpanStyle(color = comment, fontStyle = FontStyle.Italic)
            TiptapCodeTokenKind.ANNOTATION -> SpanStyle(color = annotation)
        }
}

@Immutable
data class TiptapCodeBlockStyle(
    val textStyle: TextStyle,
    val languageStyle: TextStyle,
    val background: Color,
    val borderColor: Color,
    val cornerRadius: Dp = 12.dp,
    val contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
    val headerSpacing: Dp = 8.dp,
    val showLanguage: Boolean = true,
    val showCopyButton: Boolean = true,
    val actionSize: Dp = 28.dp,
    val actionIconSize: Dp = 15.dp,
    val actionCornerRadius: Dp = 8.dp,
    val highlightColors: TiptapCodeHighlightColors = TiptapCodeHighlightColors(),
)

/**
 * Shared visual configuration for read-only document content and future editor previews.
 */
@Immutable
data class TiptapDocumentStyle(
    val body: TextStyle,
    val headings: TiptapHeadingStyles,
    val colors: TiptapDocumentColors,
    val spacing: TiptapDocumentSpacing = TiptapDocumentSpacing(),
    val list: TiptapListStyle = TiptapListStyle(),
    val inlineCode: TiptapInlineCodeStyle,
    val codeBlock: TiptapCodeBlockStyle,
    val link: TextLinkStyles,
    val imageCornerRadius: Dp = 12.dp,
) {
    fun heading(level: Int): TextStyle = headings[level]
}

/**
 * Builds the document style from the currently active app theme: Miuix when [isMiuixTheme] is
 * true, Material 3 otherwise. Both themes share the same layout and typography scale intent while
 * using their own color roles and text style tokens.
 */
@Composable
fun rememberTiptapDocumentStyle(): TiptapDocumentStyle =
    if (isMiuixTheme()) {
        val colors = MiuixTheme.colorScheme
        val textStyles = MiuixTheme.textStyles
        remember(colors, textStyles) {
            buildMiuixDocumentStyle(colors = colors, textStyles = textStyles).withDocumentLineHeightStyle()
        }
    } else {
        val colorScheme = MaterialTheme.colorScheme
        val typography = MaterialTheme.typography
        remember(colorScheme, typography) {
            buildMaterialDocumentStyle(colorScheme = colorScheme, typography = typography).withDocumentLineHeightStyle()
        }
    }

internal fun TextStyle.resolvedLineHeight(): TextUnit {
    val lineHeight = lineHeight
    val fontSize = fontSize
    return if (lineHeight.isEm && fontSize.isSp) {
        (lineHeight.value * fontSize.value).sp
    } else {
        lineHeight
    }
}

private fun TextStyle.withDocumentLineHeightStyle(): TextStyle =
    if (lineHeight.isSpecified) copy(lineHeightStyle = TiptapDocumentLineHeightStyle) else this

private fun TiptapDocumentStyle.withDocumentLineHeightStyle(): TiptapDocumentStyle =
    copy(
        body = body.withDocumentLineHeightStyle(),
        headings =
            TiptapHeadingStyles(
                h1 = headings.h1.withDocumentLineHeightStyle(),
                h2 = headings.h2.withDocumentLineHeightStyle(),
                h3 = headings.h3.withDocumentLineHeightStyle(),
                h4 = headings.h4.withDocumentLineHeightStyle(),
                h5 = headings.h5.withDocumentLineHeightStyle(),
                h6 = headings.h6.withDocumentLineHeightStyle(),
            ),
        list = list.copy(markerStyle = list.markerStyle.withDocumentLineHeightStyle()),
        inlineCode = inlineCode.copy(textStyle = inlineCode.textStyle.withDocumentLineHeightStyle()),
        codeBlock =
            codeBlock.copy(
                textStyle = codeBlock.textStyle.withDocumentLineHeightStyle(),
                languageStyle = codeBlock.languageStyle.withDocumentLineHeightStyle(),
            ),
    )

private fun buildMiuixDocumentStyle(
    colors: MiuixColors,
    textStyles: MiuixTextStyles,
): TiptapDocumentStyle {
    val isDark = colors.surface.luminance() < 0.5f
    val palette = TiptapHighlightColors.palette(isDark)
    val content = colors.onSurface
    val muted = colors.onSurfaceVariantSummary
    val accent = colors.primary
    val documentColors =
        TiptapDocumentColors(
            content = content,
            muted = muted,
            accent = accent,
            onAccent = colors.onPrimary,
            error = colors.error,
            divider = colors.dividerLine,
            quoteBar = accent.copy(alpha = 0.48f),
            inlineCodeBackground = colors.surfaceContainerHighest,
            codeBlockBackground = colors.surfaceContainerHigh,
            codeBlockBorder = colors.dividerLine,
            codeBlockForeground = content,
            codeActionBackground = colors.surfaceContainerHighest,
            codeActionForeground = muted,
            codeActionCopiedForeground = accent,
            imagePlaceholder = colors.surfaceContainerHigh,
            highlightPalette = palette,
            defaultHighlight = TiptapHighlightColors.defaultHighlight(isDark),
        )
    val body =
        textStyles.paragraph.copy(
            color = content,
            lineHeight = 1.85.em,
        )
    val codeText =
        textStyles.body2.copy(
            fontFamily = FontFamily.Monospace,
            fontSize = 14.sp,
            lineHeight = 1.6.em,
            letterSpacing = 0.sp,
            color = documentColors.codeBlockForeground,
        )
    return TiptapDocumentStyle(
        body = body,
        headings =
            TiptapHeadingStyles(
                h1 =
                    textStyles.title1.copy(
                        color = content,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 1.24.em,
                    ),
                h2 =
                    textStyles.title2.copy(
                        color = content,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 1.3.em,
                    ),
                h3 =
                    textStyles.title3.copy(
                        color = content,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 1.34.em,
                    ),
                h4 =
                    textStyles.title4.copy(
                        color = content,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 1.4.em,
                    ),
                h5 =
                    textStyles.body1.copy(
                        color = content,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 1.45.em,
                    ),
                h6 =
                    textStyles.body2.copy(
                        color = content,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 1.5.em,
                    ),
            ),
        colors = documentColors,
        list =
            TiptapListStyle(
                markerStyle = body.copy(color = muted),
            ),
        inlineCode =
            TiptapInlineCodeStyle(
                textStyle =
                    TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 15.sp,
                        lineHeight = 1.4.em,
                        letterSpacing = 0.sp,
                        color = content,
                    ),
                background = documentColors.inlineCodeBackground,
            ),
        codeBlock =
            TiptapCodeBlockStyle(
                textStyle = codeText,
                languageStyle = textStyles.footnote2.copy(color = muted),
                background = documentColors.codeBlockBackground,
                borderColor = documentColors.codeBlockBorder,
            ),
        link =
            TextLinkStyles(
                style =
                    SpanStyle(
                        color = accent,
                        textDecoration = TextDecoration.Underline,
                    ),
                focusedStyle =
                    SpanStyle(
                        color = accent,
                        textDecoration = TextDecoration.Underline,
                        background = accent.copy(alpha = 0.12f),
                    ),
                hoveredStyle =
                    SpanStyle(
                        color = accent.copy(alpha = 0.88f),
                        textDecoration = TextDecoration.Underline,
                    ),
                pressedStyle =
                    SpanStyle(
                        color = accent.copy(alpha = 0.7f),
                        textDecoration = TextDecoration.Underline,
                    ),
            ),
    )
}

private fun buildMaterialDocumentStyle(
    colorScheme: androidx.compose.material3.ColorScheme,
    typography: androidx.compose.material3.Typography,
): TiptapDocumentStyle {
    val isDark = colorScheme.surface.luminance() < 0.5f
    val palette = TiptapHighlightColors.palette(isDark)
    val content = colorScheme.onSurface
    val muted = colorScheme.onSurfaceVariant
    val accent = colorScheme.primary
    val documentColors =
        TiptapDocumentColors(
            content = content,
            muted = muted,
            accent = accent,
            onAccent = colorScheme.onPrimary,
            error = colorScheme.error,
            divider = colorScheme.outlineVariant.copy(alpha = 0.7f),
            quoteBar = colorScheme.outline.copy(alpha = 0.58f),
            inlineCodeBackground = colorScheme.surfaceContainerHigh,
            codeBlockBackground = colorScheme.surfaceContainerLow,
            codeBlockBorder = colorScheme.outlineVariant.copy(alpha = 0.6f),
            codeBlockForeground = content,
            codeActionBackground = colorScheme.surfaceContainerHigh,
            codeActionForeground = muted,
            codeActionCopiedForeground = accent,
            imagePlaceholder = colorScheme.surfaceContainerHigh,
            highlightPalette = palette,
            defaultHighlight = TiptapHighlightColors.defaultHighlight(isDark),
        )
    val body =
        typography.bodyLarge.copy(
            color = content,
            fontSize = 17.sp,
            lineHeight = 1.85.em,
            letterSpacing = 0.sp,
        )
    val codeText =
        TextStyle(
            fontFamily = FontFamily.Monospace,
            fontSize = 14.sp,
            lineHeight = 1.6.em,
            letterSpacing = 0.sp,
            color = documentColors.codeBlockForeground,
        )
    return TiptapDocumentStyle(
        body = body,
        headings =
            TiptapHeadingStyles(
                h1 =
                    typography.headlineMedium.copy(
                        color = content,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 1.24.em,
                    ),
                h2 =
                    typography.headlineSmall.copy(
                        color = content,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 1.3.em,
                    ),
                h3 =
                    typography.titleLarge.copy(
                        color = content,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 1.34.em,
                    ),
                h4 =
                    typography.titleMedium.copy(
                        color = content,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 1.4.em,
                    ),
                h5 =
                    typography.titleSmall.copy(
                        color = content,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 1.45.em,
                    ),
                h6 =
                    typography.titleSmall.copy(
                        color = content,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 1.5.em,
                    ),
            ),
        colors = documentColors,
        list =
            TiptapListStyle(
                markerStyle = body.copy(color = muted),
            ),
        inlineCode =
            TiptapInlineCodeStyle(
                textStyle =
                    TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 15.sp,
                        lineHeight = 1.4.em,
                        letterSpacing = 0.sp,
                        color = content,
                    ),
                background = documentColors.inlineCodeBackground,
            ),
        codeBlock =
            TiptapCodeBlockStyle(
                textStyle = codeText,
                languageStyle = typography.labelSmall.copy(color = muted),
                background = documentColors.codeBlockBackground,
                borderColor = documentColors.codeBlockBorder,
            ),
        link =
            TextLinkStyles(
                style =
                    SpanStyle(
                        color = accent,
                        textDecoration = TextDecoration.Underline,
                    ),
                focusedStyle =
                    SpanStyle(
                        color = accent,
                        textDecoration = TextDecoration.Underline,
                        background = accent.copy(alpha = 0.12f),
                    ),
                hoveredStyle =
                    SpanStyle(
                        color = accent.copy(alpha = 0.88f),
                        textDecoration = TextDecoration.Underline,
                    ),
                pressedStyle =
                    SpanStyle(
                        color = accent.copy(alpha = 0.7f),
                        textDecoration = TextDecoration.Underline,
                    ),
            ),
    )
}
