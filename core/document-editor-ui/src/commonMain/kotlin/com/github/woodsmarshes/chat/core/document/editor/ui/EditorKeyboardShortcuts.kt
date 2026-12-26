package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import com.github.woodsmarshes.chat.core.document.editor.EditorLineType
import com.github.woodsmarshes.chat.core.document.editor.TiptapEditorState
import com.github.woodsmarshes.chat.core.document.editor.canIndentListItem
import com.github.woodsmarshes.chat.core.document.editor.canOutdentListItem
import com.github.woodsmarshes.chat.core.document.editor.deleteBackward
import com.github.woodsmarshes.chat.core.document.editor.deleteForward
import com.github.woodsmarshes.chat.core.document.editor.indentListItem
import com.github.woodsmarshes.chat.core.document.editor.insertHardBreak
import com.github.woodsmarshes.chat.core.document.editor.insertLineBreak
import com.github.woodsmarshes.chat.core.document.editor.insertText
import com.github.woodsmarshes.chat.core.document.editor.moveToAdjacentParagraph
import com.github.woodsmarshes.chat.core.document.editor.outdentListItem
import com.github.woodsmarshes.chat.core.document.editor.setParagraph
import com.github.woodsmarshes.chat.core.document.editor.toggleBlockquote
import com.github.woodsmarshes.chat.core.document.editor.toggleBold
import com.github.woodsmarshes.chat.core.document.editor.toggleBulletList
import com.github.woodsmarshes.chat.core.document.editor.toggleCode
import com.github.woodsmarshes.chat.core.document.editor.toggleCodeBlock
import com.github.woodsmarshes.chat.core.document.editor.toggleHeading
import com.github.woodsmarshes.chat.core.document.editor.toggleItalic
import com.github.woodsmarshes.chat.core.document.editor.toggleOrderedList
import com.github.woodsmarshes.chat.core.document.editor.toggleStrike
import com.github.woodsmarshes.chat.core.document.editor.toggleTaskList
import com.github.woodsmarshes.chat.core.document.editor.toggleUnderline

/**
 * Handles editor shortcuts and structural keys before the text field consumes them.
 *
 * Toggle-like shortcuts ignore auto-repeat events so holding a key does not flip formatting on and
 * off. Editing keys (Enter, Backspace, Delete) intentionally allow repeats.
 */
internal fun handleEditorPreviewKeyEvent(
    binding: TiptapEditorBinding,
    event: KeyEvent,
    readOnly: Boolean,
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val key = event.key
    val shift = event.isShiftPressed
    val alt = event.isAltPressed
    val ctrlOnly = event.isCtrlPressed && !alt && !event.isMetaPressed
    val altOnly = alt && !event.isCtrlPressed && !event.isMetaPressed
    if (
        (ctrlOnly || altOnly) &&
        (
            key == Key.DirectionUp ||
                key == Key.DirectionDown ||
                key == Key.NumPadDirectionUp ||
                key == Key.NumPadDirectionDown
        )
    ) {
        val up = key == Key.DirectionUp || key == Key.NumPadDirectionUp
        binding.performCommand {
            moveToAdjacentParagraph(up = up, extendSelection = shift)
        }
        return true
    }
    if (readOnly) return false
    val ctrl = event.isCtrlPressed || event.isMetaPressed
    val repeat = isAutoRepeatKeyEvent(event)

    fun runOnce(command: TiptapEditorState.() -> Unit): Boolean {
        if (repeat) return true
        binding.performCommand(command)
        return true
    }

    if (ctrl && !alt) {
        when {
            key == Key.Z && shift -> return runOnce { redo() }
            key == Key.Z -> return runOnce { undo() }
            key == Key.Y -> return runOnce { redo() }
            key == Key.B && !shift -> return runOnce { toggleBold() }
            key == Key.I && !shift -> return runOnce { toggleItalic() }
            key == Key.U && !shift -> return runOnce { toggleUnderline() }
            key == Key.E && !shift -> return runOnce { toggleCode() }
            key == Key.S && shift -> return runOnce { toggleStrike() }
            key == Key.B && shift -> return runOnce { toggleBlockquote() }
            key == Key.Seven && shift -> return runOnce { toggleOrderedList() }
            key == Key.Eight && shift -> return runOnce { toggleBulletList() }
            key == Key.Nine && shift -> return runOnce { toggleTaskList() }
            (key == Key.Enter || key == Key.NumPadEnter) && !shift -> return runOnce { insertHardBreak() }
        }
    }

    if (ctrl && alt && !shift) {
        when (key) {
            Key.Zero -> return runOnce { setParagraph() }
            Key.C -> return runOnce { toggleCodeBlock() }
            Key.One -> return runOnce { toggleHeading(1) }
            Key.Two -> return runOnce { toggleHeading(2) }
            Key.Three -> return runOnce { toggleHeading(3) }
            Key.Four -> return runOnce { toggleHeading(4) }
            Key.Five -> return runOnce { toggleHeading(5) }
            Key.Six -> return runOnce { toggleHeading(6) }
        }
    }

    if (!ctrl && !alt) {
        when (key) {
            Key.Enter,
            Key.NumPadEnter,
            -> {
                binding.performCommand {
                    if (shift) insertHardBreak() else insertLineBreak()
                }
                return true
            }

            Key.Backspace -> {
                binding.performCommand { deleteBackward() }
                return true
            }

            Key.Delete -> {
                binding.performCommand { deleteForward() }
                return true
            }

            Key.Tab -> {
                binding.syncSelectionFromState()
                val line = binding.engine.currentLine ?: return false
                val presentationLine =
                    binding.engine.presentation.lines
                        .getOrNull(line.index)
                return when {
                    presentationLine?.hasListMarker == true -> {
                        if (shift) {
                            if (!binding.engine.canOutdentListItem()) return false
                            binding.performCommand { outdentListItem() }
                        } else {
                            if (!binding.engine.canIndentListItem()) return false
                            binding.performCommand { indentListItem() }
                        }
                        true
                    }

                    line.type == EditorLineType.CODE_BLOCK && !shift -> {
                        binding.performCommand { insertText("  ") }
                        true
                    }

                    else -> {
                        false
                    }
                }
            }
        }
    }
    return false
}
