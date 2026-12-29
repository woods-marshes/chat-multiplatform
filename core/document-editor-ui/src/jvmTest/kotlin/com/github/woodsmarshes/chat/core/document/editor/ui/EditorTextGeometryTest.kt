package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapText
import com.github.woodsmarshes.chat.core.document.editor.TiptapEditorState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class EditorTextGeometryTest {
    @Test
    fun geometryReturnsNullBeforeAttachment() {
        assertNull(EditorTextGeometry().rawOffsetForRootPosition(Offset.Zero))
    }

    @Test
    fun mapsRootPositionsToRawOffsetsAcrossScrollWithoutMutatingPreview() =
        runComposeUiTest {
            val engine =
                TiptapEditorState(
                    TiptapDocument(
                        listOf(
                            TiptapParagraph(blockId = "p1", content = listOf(TiptapText("First paragraph line"))),
                            TiptapParagraph(blockId = "p2", content = listOf(TiptapText("Second paragraph line"))),
                        ),
                    ),
                )
            val binding = TiptapEditorBinding(engine)
            val geometry = EditorTextGeometry()
            val scrollState = ScrollState(0)
            var previewOffset by mutableStateOf<Int?>(null)
            var textLayout by mutableStateOf<TextLayoutResult?>(null)
            setContent {
                MaterialTheme {
                    LaunchedEffect(binding) { binding.observeStateChanges() }
                    Box(modifier = Modifier.width(420.dp).height(400.dp).verticalScroll(scrollState)) {
                        Column(modifier = Modifier.width(420.dp)) {
                            Spacer(modifier = Modifier.height(80.dp))
                            TiptapNativeEditor(
                                binding = binding,
                                modifier = Modifier.width(420.dp).padding(vertical = 10.dp),
                                style = testEditorDocumentStyle(),
                                geometry = geometry,
                                previewCursorOffset = previewOffset,
                                onTextLayout = { textLayout = it },
                            )
                        }
                    }
                }
            }
            waitForIdle()
            val field = onNode(hasSetTextAction())
            val layout = assertNotNull(textLayout)
            val rawText = engine.text

            fun rootPositionOfOffset(offset: Int): Offset {
                val box = layout.getBoundingBox(offset)
                val origin = field.fetchSemanticsNode().boundsInRoot.topLeft
                return Offset(origin.x + box.center.x, origin.y + box.center.y)
            }

            fun rootLeftEdgeOfOffset(offset: Int): Offset {
                val box = layout.getBoundingBox(offset)
                val origin = field.fetchSemanticsNode().boundsInRoot.topLeft
                return Offset(origin.x + box.left + 1f, origin.y + box.center.y)
            }

            val startOffset = assertNotNull(geometry.rawOffsetForRootPosition(rootLeftEdgeOfOffset(0)))
            assertEquals(0, startOffset)

            val endOffset = assertNotNull(geometry.rawOffsetForRootPosition(rootPositionOfOffset(rawText.lastIndex)))
            assertTrue(endOffset >= rawText.length - 2, "Expected caret near end but was $endOffset")

            val firstCaret = assertNotNull(geometry.caretBoundsForRawOffset(0))
            val secondParagraphOffset = rawText.indexOf("Second")
            val secondCaret = assertNotNull(geometry.caretBoundsForRawOffset(secondParagraphOffset))
            assertTrue(firstCaret.bottom - firstCaret.top > 10f)
            assertTrue(secondCaret.top > firstCaret.top)
            assertEquals(secondParagraphOffset, geometry.rawOffsetForRootPosition(Offset(secondCaret.left, secondCaret.center.y)))
            val bounds = assertNotNull(geometry.boundsInRoot())
            assertTrue(bounds.width > 0f && bounds.height > 0f, "bounds=$bounds")
            assertTrue(
                bounds.top <= firstCaret.top + 2f && bounds.left <= firstCaret.left,
                "bounds=$bounds firstCaret=$firstCaret",
            )

            val selectionBefore = binding.snapshot.selection
            previewOffset = 5
            waitForIdle()
            assertEquals(rawText, binding.snapshot.document.text)
            assertEquals(selectionBefore, binding.snapshot.selection)
            assertEquals(previewOffset, 5)
            previewOffset = null
            waitForIdle()

            scrollState.scrollTo(40)
            waitForIdle()
            val scrolledStartOffset = assertNotNull(geometry.rawOffsetForRootPosition(rootLeftEdgeOfOffset(0)))
            assertEquals(0, scrolledStartOffset)
            val scrolledEndOffset = assertNotNull(geometry.rawOffsetForRootPosition(rootPositionOfOffset(rawText.lastIndex)))
            assertTrue(scrolledEndOffset >= rawText.length - 2, "Expected scrolled caret near end but was $scrolledEndOffset")
        }
}
