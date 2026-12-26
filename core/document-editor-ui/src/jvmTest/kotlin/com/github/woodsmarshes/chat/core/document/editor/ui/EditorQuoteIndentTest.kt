package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.document.TiptapBlockquote
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapText
import com.github.woodsmarshes.chat.core.document.editor.TiptapEditorState
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class EditorQuoteIndentTest {
    @Test
    fun quotedParagraphKeepsIndentWhenLinesFillWidthExactly() =
        runSkikoComposeUiTest(size = Size(1700f, 900f)) {
            // 150 CJK characters wrap at 100 characters per line once the editor is exactly
            // wide enough for 100 glyphs plus the quote indent; derive that width from the
            // platform's resolved font metrics because the CI font fallback differs from Windows.
            val lineText = "汉".repeat(100)
            val paragraphText = lineText + "汉".repeat(50)
            val engine =
                TiptapEditorState(
                    TiptapDocument(
                        listOf(
                            TiptapBlockquote(
                                blockId = "quote",
                                content =
                                    listOf(
                                        TiptapParagraph(
                                            blockId = "quoted",
                                            content = listOf(TiptapText(paragraphText)),
                                        ),
                                    ),
                            ),
                        ),
                    ),
                )
            val binding = TiptapEditorBinding(engine)
            val style = testEditorDocumentStyle()
            var layout: TextLayoutResult? = null
            var planDensity = Density(1f)
            var editorWidthDp = 1645.dp
            setContent {
                val density = LocalDensity.current
                planDensity = density
                val textMeasurer = rememberTextMeasurer()
                val lineWidthPx =
                    remember(textMeasurer, style, density) {
                        textMeasurer.measure(lineText, style.body).size.width
                    }
                val rightPaddingPx =
                    remember(style, density) {
                        with(density) {
                            (
                                EDITOR_SCROLLBAR_GUTTER_DP.dp +
                                    style.codeBlock.contentPadding.calculateRightPadding(LayoutDirection.Ltr)
                            ).toPx()
                        }
                    }
                editorWidthDp =
                    with(density) {
                        (
                            lineWidthPx +
                                EDITOR_QUOTE_INDENT_DP.dp.toPx() +
                                rightPaddingPx
                        ).toDp()
                    }
                MaterialTheme {
                    LaunchedEffect(binding) { binding.observeStateChanges() }
                    TiptapNativeEditor(
                        binding = binding,
                        modifier = Modifier.width(editorWidthDp),
                        style = style,
                        onTextLayout = { layout = it },
                    )
                }
            }
            waitForIdle()

            val current = assertNotNull(layout)
            val plan = buildEditorDisplayPlan(engine.document.presentation, engine.text, style, planDensity, emptyMap())
            val block = plan.lines.single()
            val firstVisual = current.getLineForOffset(block.displayStart)
            val lastVisual =
                current.getLineForOffset((block.displayEnd - 1).coerceAtLeast(block.displayStart))
            assertTrue(lastVisual > firstVisual, "Expected the quoted paragraph to wrap: ${current.size}")
            val expectedIndent = block.indentPx
            for (visual in firstVisual..lastVisual) {
                val offset = maxOf(current.getLineStart(visual), block.displayStart)
                val left = current.getCursorRect(offset).left
                assertTrue(
                    abs(left - expectedIndent) < 1f,
                    "Quote line $visual must start at x=$expectedIndent, got $left (size=${current.size})",
                )
            }
        }
}
