package com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Stable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import com.github.woodsmarshes.chat.core.document.editor.EditorMovement
import com.github.woodsmarshes.chat.core.document.editor.TiptapEditorState
import com.github.woodsmarshes.chat.core.document.editor.canIndentListItem
import com.github.woodsmarshes.chat.core.document.editor.canOutdentListItem
import com.github.woodsmarshes.chat.core.document.editor.copySelectionToClipboard
import com.github.woodsmarshes.chat.core.document.editor.indentListItem
import com.github.woodsmarshes.chat.core.document.editor.insertLiteralText
import com.github.woodsmarshes.chat.core.document.editor.outdentListItem
import com.github.woodsmarshes.chat.core.document.editor.pasteClipboardContent
import com.github.woodsmarshes.chat.core.document.editor.setHeading
import com.github.woodsmarshes.chat.core.document.editor.setParagraph
import com.github.woodsmarshes.chat.core.document.editor.toggleBlockquote
import com.github.woodsmarshes.chat.core.document.editor.toggleBold
import com.github.woodsmarshes.chat.core.document.editor.toggleBulletList
import com.github.woodsmarshes.chat.core.document.editor.toggleCode
import com.github.woodsmarshes.chat.core.document.editor.toggleCodeBlock
import com.github.woodsmarshes.chat.core.document.editor.toggleHighlight
import com.github.woodsmarshes.chat.core.document.editor.toggleItalic
import com.github.woodsmarshes.chat.core.document.editor.toggleOrderedList
import com.github.woodsmarshes.chat.core.document.editor.toggleStrike
import com.github.woodsmarshes.chat.core.document.editor.toggleTaskList
import com.github.woodsmarshes.chat.core.document.editor.toggleUnderline
import com.github.woodsmarshes.chat.core.document.editor.ui.EditorClipboard
import com.github.woodsmarshes.chat.core.document.editor.ui.TiptapEditorBinding
import com.github.woodsmarshes.chat.core.document.editor.ui.isAutoRepeatKeyEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal fun executeEditorQuickBarItem(
    item: EditorQuickBarItem,
    binding: TiptapEditorBinding,
    clipboard: EditorClipboard,
    scrollState: ScrollState,
    writable: Boolean,
    scope: CoroutineScope,
    focusRequester: FocusRequester?,
) {
    when (item.kind) {
        EditorQuickBarItemKind.TEXT -> {
            if (writable) {
                binding.performCommand {
                    val insertion = resolveEditorQuickBarText(item, selectedText)
                    if (insertion.text.isNotEmpty()) {
                        insertLiteralText(insertion.text, insertion.caretOffset)
                    }
                }
                focusRequester?.requestFocus()
            }
        }

        EditorQuickBarItemKind.FUNCTION -> {
            val function = item.function ?: return
            executeEditorQuickBarFunction(function, binding, clipboard, scrollState, writable, scope)
            if (function != EditorQuickBarFunction.SCROLL_TOP && function != EditorQuickBarFunction.SCROLL_BOTTOM) {
                focusRequester?.requestFocus()
            }
        }
    }
}

private fun executeEditorQuickBarFunction(
    function: EditorQuickBarFunction,
    binding: TiptapEditorBinding,
    clipboard: EditorClipboard,
    scrollState: ScrollState,
    writable: Boolean,
    scope: CoroutineScope,
) {
    if (function.requiresWritableEditor && !writable) return

    fun command(block: TiptapEditorState.() -> Unit) {
        binding.performCommand(block)
    }
    when (function) {
        EditorQuickBarFunction.UNDO -> {
            command { undo() }
        }

        EditorQuickBarFunction.REDO -> {
            command { redo() }
        }

        EditorQuickBarFunction.MOVE_CURSOR -> {
            // Pressing and dragging the quick-bar item is handled by the editor host gesture.
        }

        EditorQuickBarFunction.CURSOR_LEFT -> {
            command { moveCursor(EditorMovement.LEFT) }
        }

        EditorQuickBarFunction.CURSOR_RIGHT -> {
            command { moveCursor(EditorMovement.RIGHT) }
        }

        EditorQuickBarFunction.INDENT_LIST -> {
            command {
                if (canIndentListItem()) indentListItem()
            }
        }

        EditorQuickBarFunction.OUTDENT_LIST -> {
            command {
                if (canOutdentListItem()) outdentListItem()
            }
        }

        EditorQuickBarFunction.SCROLL_TOP -> {
            scope.launch {
                scrollState.animateScrollTo(0)
            }
        }

        EditorQuickBarFunction.SCROLL_BOTTOM -> {
            scope.launch {
                scrollState.animateScrollTo(scrollState.maxValue)
            }
        }

        EditorQuickBarFunction.COPY -> {
            binding.commitPendingPreview()
            binding.syncSelectionFromState()
            val content = binding.engine.copySelectionToClipboard() ?: return
            scope.launch { clipboard.write(content) }
        }

        EditorQuickBarFunction.PASTE -> {
            scope.launch {
                val content = clipboard.read() ?: return@launch
                binding.performCommand { pasteClipboardContent(content) }
            }
        }

        EditorQuickBarFunction.BOLD -> {
            command { toggleBold() }
        }

        EditorQuickBarFunction.ITALIC -> {
            command { toggleItalic() }
        }

        EditorQuickBarFunction.UNDERLINE -> {
            command { toggleUnderline() }
        }

        EditorQuickBarFunction.STRIKE -> {
            command { toggleStrike() }
        }

        EditorQuickBarFunction.INLINE_CODE -> {
            command { toggleCode() }
        }

        EditorQuickBarFunction.HIGHLIGHT -> {
            command { toggleHighlight("#ffcc00") }
        }

        EditorQuickBarFunction.BULLET_LIST -> {
            command { toggleBulletList() }
        }

        EditorQuickBarFunction.ORDERED_LIST -> {
            command { toggleOrderedList() }
        }

        EditorQuickBarFunction.TASK_LIST -> {
            command { toggleTaskList() }
        }

        EditorQuickBarFunction.BLOCKQUOTE -> {
            command { toggleBlockquote() }
        }

        EditorQuickBarFunction.CODE_BLOCK -> {
            command { toggleCodeBlock() }
        }

        EditorQuickBarFunction.PARAGRAPH -> {
            command { setParagraph() }
        }

        EditorQuickBarFunction.HEADING_1 -> {
            command { setHeading(1) }
        }

        EditorQuickBarFunction.HEADING_2 -> {
            command { setHeading(2) }
        }

        EditorQuickBarFunction.HEADING_3 -> {
            command { setHeading(3) }
        }
    }
}

private fun quickBarShortcutIndex(key: Key): Int? =
    when (key) {
        Key.One -> 0
        Key.Two -> 1
        Key.Three -> 2
        Key.Four -> 3
        Key.Five -> 4
        Key.Six -> 5
        Key.Seven -> 6
        Key.Eight -> 7
        Key.Nine -> 8
        Key.Zero -> 9
        else -> null
    }

/** Tracks held shortcut slots so key repeat is ignored even where Compose exposes no repeat flag. */
@Stable
internal class EditorQuickBarKeyTracker {
    private val downSlots = mutableSetOf<Int>()

    fun recordKeyDown(index: Int): Boolean = !downSlots.add(index)

    fun recordKeyUp(index: Int) {
        downSlots.remove(index)
    }

    fun clearShortcuts() {
        downSlots.clear()
    }
}

/**
 * Handles the first ten shortcut-bar slots with Alt+1..9 and Alt+0.
 *
 * Ctrl+Alt+digit keeps its existing heading/paragraph meaning because Ctrl is required to be up
 * here, and IME composition consumes the gesture without inserting a character.
 */
internal fun handleEditorQuickBarKeyEvent(
    event: KeyEvent,
    items: List<EditorQuickBarItem>,
    compositionActive: Boolean,
    onExecute: (EditorQuickBarItem) -> Unit,
    tracker: EditorQuickBarKeyTracker? = null,
): Boolean {
    if (event.type == KeyEventType.KeyUp) {
        quickBarShortcutIndex(event.key)?.let { tracker?.recordKeyUp(it) }
        return false
    }
    if (event.type != KeyEventType.KeyDown) return false
    if (
        !event.isAltPressed ||
        event.isCtrlPressed ||
        event.isMetaPressed ||
        event.isShiftPressed
    ) {
        tracker?.clearShortcuts()
        return false
    }
    val index = quickBarShortcutIndex(event.key) ?: return false
    val item = items.getOrNull(index) ?: return false
    val repeatedByTracker = tracker?.recordKeyDown(index) == true
    if (isAutoRepeatKeyEvent(event) || repeatedByTracker) return true
    if (!compositionActive) onExecute(item)
    return true
}
