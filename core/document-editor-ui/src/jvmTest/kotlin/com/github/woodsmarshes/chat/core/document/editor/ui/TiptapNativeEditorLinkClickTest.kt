package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.down
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.up
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapMark
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapText
import com.github.woodsmarshes.chat.core.document.editor.EditorMarkKind
import com.github.woodsmarshes.chat.core.document.editor.TiptapEditorState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class TiptapNativeEditorLinkClickTest {
    private fun linkedDocument(
        text: String,
        linkStart: Int,
        linkLength: Int,
    ): Triple<TiptapEditorState, TiptapEditorBinding, TiptapMark.Link> {
        val link = TiptapMark.Link(href = "https://example.com")
        val content =
            buildList {
                if (linkStart > 0) add(TiptapText(text.substring(0, linkStart)))
                add(TiptapText(text.substring(linkStart, linkStart + linkLength), listOf(link)))
                if (linkStart + linkLength < text.length) add(TiptapText(text.substring(linkStart + linkLength)))
            }
        val engine =
            TiptapEditorState(
                TiptapDocument(listOf(TiptapParagraph(blockId = "p", content = content))),
            )
        return Triple(engine, TiptapEditorBinding(engine), link)
    }

    @Test
    fun tappingLinkTextInvokesCallbackAndSelectsTappedOffset() =
        runComposeUiTest {
            val (engine, binding, link) = linkedDocument("Hello Example world", linkStart = 6, linkLength = 7)
            var clicked: TiptapMark.Link? = null
            var layoutResult: TextLayoutResult? = null
            setContent {
                MaterialTheme {
                    Box(Modifier.width(500.dp).fillMaxSize()) {
                        LaunchedEffect(binding) { binding.observeStateChanges() }
                        TiptapNativeEditor(
                            binding = binding,
                            modifier = Modifier.testTag("editor"),
                            onTextLayout = { layoutResult = it },
                            onLinkClick = { clicked = it },
                        )
                    }
                }
            }
            waitForIdle()
            val layout = assertNotNull(layoutResult)
            val layoutText = layout.layoutInput.text.toString()
            val linkStart = layoutText.indexOf("Example")
            assertTrue(linkStart >= 0)
            val linkCenter = layout.getBoundingBox(linkStart + 2).center
            val field = onNode(hasSetTextAction())
            field.performTouchInput { click(linkCenter) }
            waitForIdle()

            assertEquals(link, clicked)
            assertTrue(engine.selection.isCollapsed)
            assertTrue(engine.isMarkTypeActive(EditorMarkKind.LINK.type))

            val plainStart = layoutText.indexOf("world")
            assertTrue(plainStart >= 0)
            val plainCenter = layout.getBoundingBox(plainStart + 1).center
            field.performTouchInput { click(plainCenter) }
            waitForIdle()
            assertEquals(link, clicked)
            assertTrue(!engine.isMarkTypeActive(EditorMarkKind.LINK.type))
        }

    @Test
    fun linkHitTestingUsesCharacterBoundsAtBoundaries() =
        runComposeUiTest {
            val (_, binding, link) = linkedDocument("Hello Exampleworld", linkStart = 6, linkLength = 7)
            val clicks = mutableListOf<TiptapMark.Link>()
            var layoutResult: TextLayoutResult? = null
            setContent {
                MaterialTheme {
                    Box(Modifier.width(500.dp).fillMaxSize()) {
                        LaunchedEffect(binding) { binding.observeStateChanges() }
                        TiptapNativeEditor(
                            binding = binding,
                            modifier = Modifier.testTag("editor"),
                            onTextLayout = { layoutResult = it },
                            onLinkClick = { clicks += it },
                        )
                    }
                }
            }
            waitForIdle()
            val layout = assertNotNull(layoutResult)
            val layoutText = layout.layoutInput.text.toString()
            val linkStart = layoutText.indexOf("Example")
            assertTrue(linkStart >= 0)
            val field = onNode(hasSetTextAction())

            val firstCharBox = layout.getBoundingBox(linkStart)
            field.performTouchInput {
                click(Offset(firstCharBox.left + firstCharBox.width * 0.2f, firstCharBox.center.y))
            }
            waitForIdle()
            assertEquals(listOf(link), clicks)

            clicks.clear()
            val lastCharBox = layout.getBoundingBox(linkStart + 6)
            field.performTouchInput {
                click(Offset(lastCharBox.right - lastCharBox.width * 0.2f, lastCharBox.center.y))
            }
            waitForIdle()
            assertEquals(listOf(link), clicks)

            clicks.clear()
            val plainCharBox = layout.getBoundingBox(linkStart + 7)
            field.performTouchInput {
                click(Offset(plainCharBox.left + plainCharBox.width * 0.2f, plainCharBox.center.y))
            }
            waitForIdle()
            assertTrue(clicks.isEmpty(), "Clicking plain text right after a link should not open the link editor")
        }

    @Test
    fun clickingBlankAreaAfterLineEndLinkDoesNotTrigger() =
        runComposeUiTest {
            val (_, binding, _) = linkedDocument("Hello Example", linkStart = 6, linkLength = 7)
            val clicks = mutableListOf<TiptapMark.Link>()
            var layoutResult: TextLayoutResult? = null
            setContent {
                MaterialTheme {
                    Box(Modifier.width(500.dp).fillMaxSize()) {
                        LaunchedEffect(binding) { binding.observeStateChanges() }
                        TiptapNativeEditor(
                            binding = binding,
                            modifier = Modifier.testTag("editor"),
                            onTextLayout = { layoutResult = it },
                            onLinkClick = { clicks += it },
                        )
                    }
                }
            }
            waitForIdle()
            val layout = assertNotNull(layoutResult)
            val layoutText = layout.layoutInput.text.toString()
            val linkStart = layoutText.indexOf("Example")
            assertTrue(linkStart >= 0)
            val lastCharBox = layout.getBoundingBox(linkStart + 6)
            val blankX = lastCharBox.right + 24f
            assertTrue(blankX < layout.size.width)
            onNode(hasSetTextAction()).performTouchInput {
                click(Offset(blankX, lastCharBox.center.y))
            }
            waitForIdle()
            assertTrue(clicks.isEmpty())
        }

    @Test
    fun rtlLinkHitTestingUsesGlyphBounds() =
        runComposeUiTest {
            val text = "مرحبا رابط عالم"
            val linkStart = text.indexOf("رابط")
            val (_, binding, link) = linkedDocument(text, linkStart = linkStart, linkLength = 4)
            val clicks = mutableListOf<TiptapMark.Link>()
            var layoutResult: TextLayoutResult? = null
            setContent {
                MaterialTheme {
                    Box(Modifier.width(500.dp).fillMaxSize()) {
                        LaunchedEffect(binding) { binding.observeStateChanges() }
                        TiptapNativeEditor(
                            binding = binding,
                            modifier = Modifier.testTag("editor"),
                            onTextLayout = { layoutResult = it },
                            onLinkClick = { clicks += it },
                        )
                    }
                }
            }
            waitForIdle()
            val layout = assertNotNull(layoutResult)
            val layoutText = layout.layoutInput.text.toString()
            val displayLinkStart = layoutText.indexOf("رابط")
            assertTrue(displayLinkStart >= 0)
            val field = onNode(hasSetTextAction())
            field.performTouchInput {
                click(layout.getBoundingBox(displayLinkStart + 1).center)
            }
            waitForIdle()
            assertEquals(listOf(link), clicks)

            clicks.clear()
            val plainBox = layout.getBoundingBox(1)
            field.performTouchInput { click(plainBox.center) }
            waitForIdle()
            assertTrue(clicks.isEmpty())
        }

    @Test
    fun readOnlyEditorDoesNotTriggerLinkClick() =
        runComposeUiTest {
            val (_, binding, _) = linkedDocument("Hello Example world", linkStart = 6, linkLength = 7)
            val clicks = mutableListOf<TiptapMark.Link>()
            var layoutResult: TextLayoutResult? = null
            setContent {
                MaterialTheme {
                    Box(Modifier.width(500.dp).fillMaxSize()) {
                        LaunchedEffect(binding) { binding.observeStateChanges() }
                        TiptapNativeEditor(
                            binding = binding,
                            modifier = Modifier.testTag("editor"),
                            readOnly = true,
                            onTextLayout = { layoutResult = it },
                            onLinkClick = { clicks += it },
                        )
                    }
                }
            }
            waitForIdle()
            val layout = assertNotNull(layoutResult)
            val layoutText = layout.layoutInput.text.toString()
            val linkStart = layoutText.indexOf("Example")
            assertTrue(linkStart >= 0)
            val linkCenter = layout.getBoundingBox(linkStart + 2).center
            onNodeWithTag("editor").performTouchInput { click(linkCenter) }
            waitForIdle()
            assertTrue(clicks.isEmpty(), "Read-only editors should not open the link editor")
        }

    @Test
    fun draggingFromLinkDoesNotTriggerLinkClick() =
        runComposeUiTest {
            val (_, binding, _) = linkedDocument("Hello Example world", linkStart = 6, linkLength = 7)
            val clicks = mutableListOf<TiptapMark.Link>()
            var layoutResult: TextLayoutResult? = null
            setContent {
                MaterialTheme {
                    Box(Modifier.width(500.dp).fillMaxSize()) {
                        LaunchedEffect(binding) { binding.observeStateChanges() }
                        TiptapNativeEditor(
                            binding = binding,
                            modifier = Modifier.testTag("editor"),
                            onTextLayout = { layoutResult = it },
                            onLinkClick = { clicks += it },
                        )
                    }
                }
            }
            waitForIdle()
            val layout = assertNotNull(layoutResult)
            val layoutText = layout.layoutInput.text.toString()
            val linkStart = layoutText.indexOf("Example")
            assertTrue(linkStart >= 0)
            val linkCenter = layout.getBoundingBox(linkStart + 2).center
            onNode(hasSetTextAction()).performTouchInput {
                down(linkCenter)
                moveBy(Offset(40f, 0f))
                up()
            }
            waitForIdle()
            assertTrue(clicks.isEmpty(), "Dragging from a link should select text instead of opening the editor")
        }
}
