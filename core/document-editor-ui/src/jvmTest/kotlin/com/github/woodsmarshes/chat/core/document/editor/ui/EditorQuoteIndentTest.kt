package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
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
            // 150 CJK characters wrap at 100 characters per line; with the 17sp quote indent,
            // the first line fills 100 * 16px + 17px exactly in the 1617px text viewport.
            val paragraphText = "汉".repeat(150)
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
            var density = Density(1f)
            setContent {
                density = LocalDensity.current
                MaterialTheme {
                    LaunchedEffect(binding) { binding.observeStateChanges() }
                    TiptapNativeEditor(
                        binding = binding,
                        modifier = Modifier.width(1645.dp),
                        style = style,
                        onTextLayout = { layout = it },
                    )
                }
            }
            waitForIdle()

            val current = assertNotNull(layout)
            val plan = buildEditorDisplayPlan(engine.document.presentation, engine.text, style, density, emptyMap())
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
