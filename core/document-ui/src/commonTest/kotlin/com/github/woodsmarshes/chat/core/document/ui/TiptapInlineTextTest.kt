package com.github.woodsmarshes.chat.core.document.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.sp
import com.github.woodsmarshes.chat.core.document.TiptapCodeTokenKind
import com.github.woodsmarshes.chat.core.document.TiptapHardBreak
import com.github.woodsmarshes.chat.core.document.TiptapInline
import com.github.woodsmarshes.chat.core.document.TiptapMark
import com.github.woodsmarshes.chat.core.document.TiptapText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TiptapInlineTextTest {
    private val palette = TiptapHighlightColors.palette(isDark = false)

    private val style =
        TiptapDocumentStyle(
            body = TextStyle(fontSize = 17.sp, color = Color.Black),
            headings =
                TiptapHeadingStyles(
                    h1 = TextStyle(fontSize = 28.sp),
                    h2 = TextStyle(fontSize = 24.sp),
                    h3 = TextStyle(fontSize = 22.sp),
                    h4 = TextStyle(fontSize = 19.sp),
                    h5 = TextStyle(fontSize = 17.sp),
                    h6 = TextStyle(fontSize = 15.sp),
                ),
            colors =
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
                    codeBlockBorder = Color(0xFFDDDDDD),
                    codeBlockForeground = Color.Black,
                    codeActionBackground = Color(0xFFE5E5E5),
                    codeActionForeground = Color.Gray,
                    codeActionCopiedForeground = Color.Blue,
                    imagePlaceholder = Color(0xFFEEEEEE),
                    highlightPalette = palette,
                    defaultHighlight = TiptapHighlightColors.defaultHighlight(isDark = false),
                ),
            inlineCode =
                TiptapInlineCodeStyle(
                    textStyle =
                        TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 14.sp,
                            color = Color.DarkGray,
                        ),
                    background = Color(0xFFEEEEEE),
                ),
            codeBlock =
                TiptapCodeBlockStyle(
                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp),
                    languageStyle = TextStyle(fontSize = 12.sp),
                    background = Color(0xFFF5F5F5),
                    borderColor = Color(0xFFDDDDDD),
                ),
            link =
                TextLinkStyles(
                    style = SpanStyle(color = Color.Blue, textDecoration = TextDecoration.Underline),
                ),
        )

    @Test
    fun buildsInlineMarksInExpectedRanges() {
        val content: List<TiptapInline> =
            listOf(
                TiptapText("bold", listOf(TiptapMark.Bold)),
                TiptapText(" italic", listOf(TiptapMark.Italic)),
                TiptapText(" strike", listOf(TiptapMark.Strike)),
                TiptapText(" under", listOf(TiptapMark.Underline)),
                TiptapText(" code", listOf(TiptapMark.Code)),
                TiptapText(" link", listOf(TiptapMark.Link("https://example.com/"))),
                TiptapText(" hl", listOf(TiptapMark.Highlight("var(--tt-color-highlight-blue)"))),
                TiptapText(" sup", listOf(TiptapMark.Superscript)),
                TiptapText(" sub", listOf(TiptapMark.Subscript)),
                TiptapHardBreak(),
                TiptapText("tail"),
            )
        val annotated = buildTiptapAnnotatedString(content, style)
        val text = annotated.text
        assertEquals("bold italic strike under code link hl sup sub\ntail", text)

        fun styleAtSubstring(substring: String): SpanStyle? {
            val index = text.indexOf(substring)
            assertTrue(index >= 0, "missing '$substring'")
            return annotated.spanStyles.lastOrNull { index in it.start until it.end }?.item
        }

        assertEquals(FontWeight.Bold, styleAtSubstring("bold")?.fontWeight)
        assertEquals(FontStyle.Italic, styleAtSubstring("italic")?.fontStyle)
        assertTrue(styleAtSubstring("strike")?.textDecoration == TextDecoration.LineThrough)
        assertTrue(styleAtSubstring("under")?.textDecoration == TextDecoration.Underline)
        val codeStyle = styleAtSubstring("code")
        assertEquals(FontFamily.Monospace, codeStyle?.fontFamily)
        assertEquals(Color(0xFFEEEEEE), codeStyle?.background)
        val highlightStyle = styleAtSubstring("hl")
        assertEquals(palette["var(--tt-color-highlight-blue)"], highlightStyle?.background)
        assertEquals(BaselineShift.Superscript, styleAtSubstring("sup")?.baselineShift)
        assertEquals(BaselineShift.Subscript, styleAtSubstring("sub")?.baselineShift)
        assertEquals(Color.Unspecified, styleAtSubstring("link")?.background)

        val linkStart = text.indexOf(" link")
        val linkEnd = linkStart + " link".length
        val links = annotated.getLinkAnnotations(linkStart, linkEnd)
        val link = links.single().item as LinkAnnotation.Url
        assertEquals("https://example.com/", link.url)
        assertNull(link.styles?.style)
        assertNull(link.linkInteractionListener)
        assertEquals(Color.Blue, styleAtSubstring("link")?.color)
        assertTrue(styleAtSubstring("link")?.textDecoration == TextDecoration.Underline)
    }

    @Test
    fun combinedMarksPreserveDecorationsAndLinkStyle() {
        val annotated =
            buildTiptapAnnotatedString(
                content =
                    listOf(
                        TiptapText("both", listOf(TiptapMark.Strike, TiptapMark.Underline)),
                        TiptapText(
                            "link",
                            listOf(TiptapMark.Strike, TiptapMark.Link("https://example.com/")),
                        ),
                    ),
                style = style,
            )
        val bothStyle = annotated.spanStyles.single { it.start == 0 && it.end == 4 }.item
        assertTrue(bothStyle.textDecoration?.contains(TextDecoration.LineThrough) == true)
        assertTrue(bothStyle.textDecoration?.contains(TextDecoration.Underline) == true)

        val linkIndex = annotated.text.indexOf("link")
        val linkStyle = annotated.spanStyles.single { linkIndex in it.start until it.end }.item
        assertEquals(Color.Blue, linkStyle.color)
        assertTrue(linkStyle.textDecoration?.contains(TextDecoration.LineThrough) == true)
        assertTrue(linkStyle.textDecoration?.contains(TextDecoration.Underline) == true)
        val link = annotated.getLinkAnnotations(linkIndex, linkIndex + 4).single().item as LinkAnnotation.Url
        assertNull(link.styles?.style)
    }

    @Test
    fun linkClickCallbackReceivesHref() {
        var clicked: String? = null
        val annotated =
            buildTiptapAnnotatedString(
                content = listOf(TiptapText("site", listOf(TiptapMark.Link("mailto:alice@example.com")))),
                style = style,
                onLinkClick = { clicked = it },
            )
        val link = annotated.getLinkAnnotations(0, 4).single().item as LinkAnnotation.Url
        val listener = link.linkInteractionListener
        assertNotNull(listener)
        listener.onClick(link)
        assertEquals("mailto:alice@example.com", clicked)
    }

    @Test
    fun decorationsMapBlockOffsetsAcrossTextSegments() {
        val captured = mutableListOf<String>()
        val annotated =
            buildTiptapAnnotatedString(
                content = listOf(TiptapText("ab"), TiptapText("cd"), TiptapHardBreak(), TiptapText("ef")),
                style = style,
                blockOffset = 10,
                decorations =
                    listOf(
                        TiptapTextDecoration(
                            blockIndex = 0,
                            start = 11,
                            endExclusive = 14,
                            style = SpanStyle(background = Color.Yellow),
                            tag = "group-1",
                        ),
                    ),
                onDecorationClick = { captured += it },
            )
        assertEquals("abcd\nef", annotated.text)
        val decoratedIndices =
            annotated.spanStyles
                .filter { it.item.background == Color.Yellow }
                .flatMap { it.start until it.end }
                .toSet()
        assertEquals(setOf(1, 2, 3), decoratedIndices)

        val clickables = annotated.getLinkAnnotations(1, 4).map { it.item as LinkAnnotation.Clickable }
        assertTrue(clickables.isNotEmpty())
        assertTrue(clickables.all { it.tag == "group-1" })
        val listener: LinkInteractionListener? = clickables.first().linkInteractionListener
        assertNotNull(listener)
        listener.onClick(clickables.first())
        assertEquals(listOf("group-1"), captured)
    }

    @Test
    fun codeDecorationsMapPlainTextOffsets() {
        val annotated =
            buildTiptapDecoratedString(
                text = "0123456789",
                blockOffset = 20,
                decorations =
                    listOf(
                        TiptapTextDecoration(
                            blockIndex = 2,
                            start = 23,
                            endExclusive = 27,
                            style = SpanStyle(background = Color.Cyan),
                        ),
                    ),
            )
        val span = annotated.spanStyles.single()
        assertEquals(TextRangeLocal(3, 7), TextRangeLocal(span.start, span.end))
        assertEquals(Color.Cyan, span.item.background)
    }

    @Test
    fun codeHighlightColorsMapKindsToSpanStyles() {
        val colors = TiptapCodeHighlightColors()
        assertEquals(SpanStyle(color = Color(0xFFC2619D)), colors.spanStyle(TiptapCodeTokenKind.KEYWORD))
        assertEquals(SpanStyle(color = Color(0xFF4E9A51)), colors.spanStyle(TiptapCodeTokenKind.STRING))
        assertEquals(SpanStyle(color = Color(0xFFC77B2B)), colors.spanStyle(TiptapCodeTokenKind.NUMBER))
        assertEquals(SpanStyle(color = Color(0xFFA9882F)), colors.spanStyle(TiptapCodeTokenKind.ANNOTATION))
        val comment = colors.spanStyle(TiptapCodeTokenKind.COMMENT)
        assertEquals(Color(0xFF8A8F98), comment.color)
        assertEquals(FontStyle.Italic, comment.fontStyle)
        assertNull(colors.spanStyle(TiptapCodeTokenKind.KEYWORD).fontStyle)

        val custom = TiptapCodeHighlightColors(keyword = Color.Magenta)
        assertEquals(Color.Magenta, custom.spanStyle(TiptapCodeTokenKind.KEYWORD).color)
    }

    @Test
    fun codeSpanStylesApplyBeforeDecorations() {
        val highlight = SpanStyle(color = Color(0xFFC2619D))
        val annotated =
            buildTiptapDecoratedString(
                text = "val value = 42",
                blockOffset = 10,
                decorations =
                    listOf(
                        TiptapTextDecoration(
                            blockIndex = 0,
                            start = 10,
                            endExclusive = 13,
                            style = SpanStyle(background = Color.Yellow),
                        ),
                    ),
                spanStyles =
                    listOf(
                        AnnotatedString.Range(highlight, 0, 3),
                        AnnotatedString.Range(SpanStyle(), 4, 6),
                        AnnotatedString.Range(highlight, -1, 2),
                        AnnotatedString.Range(highlight, 4, 99),
                        AnnotatedString.Range(highlight, 7, 7),
                        AnnotatedString.Range(SpanStyle(color = Color(0xFF4E9A51)), 12, 14),
                    ),
            )
        assertEquals("val value = 42", annotated.text)
        assertEquals(
            listOf(TextRangeLocal(0, 3), TextRangeLocal(12, 14), TextRangeLocal(0, 3)),
            annotated.spanStyles.map { TextRangeLocal(it.start, it.end) },
        )
        assertEquals(highlight, annotated.spanStyles[0].item)
        assertEquals(Color(0xFF4E9A51), annotated.spanStyles[1].item.color)
        assertEquals(SpanStyle(background = Color.Yellow), annotated.spanStyles[2].item)
    }

    @Test
    fun highlightColorsResolveCssVariablesHexAndRgb() {
        assertEquals(
            Color(0xFFE0F2FE),
            TiptapHighlightColors.resolve("var(--tt-color-highlight-blue)", palette, Color.Transparent),
        )
        assertEquals(
            Color(0xFF6B6524),
            TiptapHighlightColors.resolve(
                "var(--tt-color-highlight-yellow)",
                TiptapHighlightColors.palette(isDark = true),
                Color.Transparent,
            ),
        )
        assertEquals(Color(1f, 0f, 0f, 1f), TiptapHighlightColors.parseCssColor("#ff0000"))
        assertEquals(Color(0f, 1f, 0f, 1f), TiptapHighlightColors.parseCssColor("#0f0"))
        assertEquals(Color(1f, 0f, 0f, 128f / 255f), TiptapHighlightColors.parseCssColor("#ff000080"))
        assertEquals(Color(0f, 0f, 1f, 1f), TiptapHighlightColors.parseCssColor("rgb(0, 0, 255)"))
        assertEquals(Color(0f, 0f, 0f, 0.25f), TiptapHighlightColors.parseCssColor("rgba(0, 0, 0, 0.25)"))
        assertEquals(Color.Transparent, TiptapHighlightColors.parseCssColor("transparent"))
        assertNull(TiptapHighlightColors.parseCssColor("not-a-color"))
        assertEquals(
            style.colors.defaultHighlight,
            TiptapHighlightColors.resolve("not-a-color", palette, style.colors.defaultHighlight),
        )
    }

    @Test
    fun orderedListMarkersRespectTiptapType() {
        assertEquals("1.", formatOrderedListMarker(0, 1, null))
        assertEquals("5.", formatOrderedListMarker(2, 3, null))
        assertEquals("a.", formatOrderedListMarker(0, 1, "a"))
        assertEquals("z.", formatOrderedListMarker(25, 1, "a"))
        assertEquals("aa.", formatOrderedListMarker(26, 1, "a"))
        assertEquals("C.", formatOrderedListMarker(2, 1, "A"))
        assertEquals("iv.", formatOrderedListMarker(3, 1, "i"))
        assertEquals("IX.", formatOrderedListMarker(8, 1, "I"))
        assertEquals("4000.", formatOrderedListMarker(3999, 1, "i"))
        assertEquals("3.", formatOrderedListMarker(2, 1, "unknown"))
    }

    private data class TextRangeLocal(
        val start: Int,
        val end: Int,
    )
}
