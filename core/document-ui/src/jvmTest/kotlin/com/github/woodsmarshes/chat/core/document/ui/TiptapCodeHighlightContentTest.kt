package com.github.woodsmarshes.chat.core.document.ui

import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.document.TiptapCodeBlock
import com.github.woodsmarshes.chat.core.document.TiptapCodeTokenKind
import com.github.woodsmarshes.chat.core.model.DarkThemeConfig
import com.github.woodsmarshes.chat.core.model.ThemeBrand
import com.github.woodsmarshes.chat.core.ui.theme.LocalThemeConfig
import com.github.woodsmarshes.chat.core.ui.theme.ThemeConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class TiptapCodeHighlightContentTest {
    private val code = "// note\nfun main() {\n    val count = 42\n    println(\"hello\")\n}"

    @Test
    fun codeBlockAppliesHighlightStylesWithoutChangingText() =
        runComposeUiTest {
            setCodeContent(code)
            waitForIdle()

            val annotated = renderedText(code)
            assertEquals(code, annotated.text)
            assertHighlight(annotated, code, "fun", TiptapCodeTokenKind.KEYWORD)
            assertHighlight(annotated, code, "hello", TiptapCodeTokenKind.STRING)
            assertHighlight(annotated, code, "42", TiptapCodeTokenKind.NUMBER)
            assertHighlight(annotated, code, "note", TiptapCodeTokenKind.COMMENT, FontStyle.Italic)
        }

    @Test
    fun codeDecorationsLayerOverHighlightsAtUnchangedOffsets() =
        runComposeUiTest {
            val decorated = "val answer = 42"
            val start = decorated.indexOf("answer")
            val end = start + "answer".length
            val backgroundColor = Color(0x33FFC107)
            val block =
                TiptapCodeBlock(
                    blockId = "code",
                    language = "kotlin",
                    text = decorated,
                )
            val decoration =
                TiptapTextDecoration(
                    blockIndex = 0,
                    start = start,
                    endExclusive = end,
                    style = SpanStyle(background = backgroundColor),
                    tag = "selection",
                )
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(ThemeBrand.MATERIAL3, DarkThemeConfig.LIGHT),
                ) {
                    MaterialTheme(colorScheme = lightColorScheme()) {
                        TiptapBlockContent(
                            block = block,
                            modifier = Modifier.width(480.dp),
                            style = rememberTiptapDocumentStyle(),
                            blockIndex = 0,
                            decorations = listOf(decoration),
                            onDecorationClick = {},
                        )
                    }
                }
            }
            waitForIdle()

            val annotated = renderedText(decorated)
            assertEquals(decorated, annotated.text)
            assertHighlight(annotated, decorated, "val", TiptapCodeTokenKind.KEYWORD)
            assertHighlight(annotated, decorated, "42", TiptapCodeTokenKind.NUMBER)
            val decorationSpan = annotated.spanStyles.lastOrNull { it.item.background == backgroundColor }
            assertEquals(start, decorationSpan?.start)
            assertEquals(end, decorationSpan?.end)
            val clickables = annotated.getLinkAnnotations(start, end).map { it.item as LinkAnnotation.Clickable }
            assertTrue(clickables.any { it.tag == "selection" })
        }

    private fun ComposeUiTest.setCodeContent(code: String) {
        setContent {
            CompositionLocalProvider(
                LocalThemeConfig provides ThemeConfig(ThemeBrand.MATERIAL3, DarkThemeConfig.LIGHT),
            ) {
                MaterialTheme(colorScheme = lightColorScheme()) {
                    TiptapBlockContent(
                        block = TiptapCodeBlock(blockId = "code", language = "kotlin", text = code),
                        modifier = Modifier.width(480.dp),
                        style = rememberTiptapDocumentStyle(),
                    )
                }
            }
        }
    }

    private fun ComposeUiTest.renderedText(text: String): AnnotatedString {
        val results = mutableListOf<TextLayoutResult>()
        onNodeWithText(text).performSemanticsAction(SemanticsActions.GetTextLayoutResult) {
            assertTrue(it(results))
        }
        return results.single().layoutInput.text
    }

    private fun assertHighlight(
        annotated: AnnotatedString,
        code: String,
        tokenText: String,
        kind: TiptapCodeTokenKind,
        fontStyle: FontStyle? = null,
    ) {
        val index = code.indexOf(tokenText)
        assertTrue(index >= 0, "missing token '$tokenText'")
        val expectedColor = TiptapCodeHighlightColors().spanStyle(kind).color
        val matching =
            annotated.spanStyles.filter { span ->
                index >= span.start &&
                    index < span.end &&
                    span.item.color == expectedColor &&
                    (fontStyle == null || span.item.fontStyle == fontStyle)
            }
        assertTrue(
            matching.isNotEmpty(),
            "Expected $kind color $expectedColor at '$tokenText' (offset $index), spans=${annotated.spanStyles}",
        )
    }
}
