package com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts

import androidx.compose.foundation.ScrollState
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapText
import com.github.woodsmarshes.chat.core.document.editor.EditorClipboardContent
import com.github.woodsmarshes.chat.core.document.editor.EditorSelection
import com.github.woodsmarshes.chat.core.document.editor.TiptapEditorState
import com.github.woodsmarshes.chat.core.document.editor.ui.EditorClipboard
import com.github.woodsmarshes.chat.core.document.editor.ui.TiptapEditorBinding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class EditorQuickBarActionsTest {
    private class RecordingClipboard(
        private var content: EditorClipboardContent? = null,
    ) : EditorClipboard {
        override suspend fun read(): EditorClipboardContent? = content

        override suspend fun write(content: EditorClipboardContent) {
            this.content = content
        }
    }

    @Test
    fun keyTrackerSuppressesRepeatedKeyDownUntilKeyUp() {
        val tracker = EditorQuickBarKeyTracker()
        assertFalse(tracker.recordKeyDown(0))
        assertTrue(tracker.recordKeyDown(0))
        tracker.recordKeyUp(0)
        assertFalse(tracker.recordKeyDown(0))
        tracker.clearShortcuts()
        assertFalse(tracker.recordKeyDown(0))
    }

    @Test
    fun textTemplateWrapsSelectionAndMovesCaret() =
        runTest {
            val engine =
                TiptapEditorState(
                    TiptapDocument(
                        listOf(TiptapParagraph(blockId = "p", content = listOf(TiptapText("Hello")))),
                    ),
                )
            engine.setSelection(0, 5)
            val binding = TiptapEditorBinding(engine)
            executeEditorQuickBarItem(
                item = quickBarText("quotes", "“”", "双引号", cursorOffset = 1),
                binding = binding,
                clipboard = RecordingClipboard(),
                scrollState = ScrollState(0),
                writable = true,
                scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
                focusRequester = null,
            )
            assertEquals("“Hello”", engine.text)
            assertEquals(EditorSelection(6, 6), engine.selection)
            engine.undo()
            assertEquals("Hello", engine.text)
        }

    @Test
    fun readOnlyQuickBarSkipsTextInsertion() =
        runTest {
            val engine =
                TiptapEditorState(
                    TiptapDocument(
                        listOf(TiptapParagraph(blockId = "p", content = listOf(TiptapText("Hello")))),
                    ),
                )
            engine.setSelection(0, 0)
            val binding = TiptapEditorBinding(engine)
            executeEditorQuickBarItem(
                item = quickBarText("dash", "——", "破折号", cursorOffset = 2),
                binding = binding,
                clipboard = RecordingClipboard(),
                scrollState = ScrollState(0),
                writable = false,
                scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
                focusRequester = null,
            )
            assertEquals("Hello", engine.text)
        }

    @Test
    fun copyFunctionWorksInReadOnlyMode() =
        runTest {
            val engine =
                TiptapEditorState(
                    TiptapDocument(
                        listOf(TiptapParagraph(blockId = "p", content = listOf(TiptapText("Hello")))),
                    ),
                )
            engine.setSelection(0, 5)
            val binding = TiptapEditorBinding(engine)
            val clipboard = RecordingClipboard()
            executeEditorQuickBarItem(
                item = quickBarFunction("copy", EditorQuickBarFunction.COPY, "复制"),
                binding = binding,
                clipboard = clipboard,
                scrollState = ScrollState(0),
                writable = false,
                scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
                focusRequester = null,
            )
            val copied = clipboard.read()
            assertEquals("Hello", copied?.plainText)
        }
}
