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
import com.github.woodsmarshes.chat.core.document.editor.copySelectionToClipboard
import com.github.woodsmarshes.chat.core.document.editor.deleteSelection
import com.github.woodsmarshes.chat.core.document.editor.pasteClipboardContent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Handles rich clipboard shortcuts before the text field sees them.
 *
 * Copy works in read-only mode; cut and paste are no-ops when [readOnly] or [enabled] is false.
 */
internal fun handleEditorClipboardKeyEvent(
    event: KeyEvent,
    binding: TiptapEditorBinding,
    readOnly: Boolean,
    clipboard: EditorClipboard,
    scope: CoroutineScope,
    enabled: Boolean,
): Boolean {
    if (!enabled) return false
    val ctrl = event.isCtrlPressed || event.isMetaPressed
    if (!ctrl || event.isAltPressed) return false
    val key = event.key
    if (key != Key.C && key != Key.X && key != Key.V) return false
    if (event.type != KeyEventType.KeyDown) return true
    if (isAutoRepeatKeyEvent(event)) return true
    val shift = event.isShiftPressed
    when (key) {
        Key.C -> {
            binding.commitPendingPreview()
            binding.syncSelectionFromState()
            val content = binding.engine.copySelectionToClipboard() ?: return true
            scope.launch { clipboard.write(content) }
        }

        Key.X -> {
            if (readOnly) return true
            binding.commitPendingPreview()
            binding.syncSelectionFromState()
            val content = binding.engine.copySelectionToClipboard() ?: return true
            binding.performCommand { deleteSelection() }
            scope.launch { clipboard.write(content) }
        }

        Key.V -> {
            if (readOnly) return true
            scope.launch {
                val content = clipboard.read() ?: return@launch
                if (shift) {
                    val plain = content.plainText
                    if (plain.isNotEmpty()) {
                        binding.performCommand {
                            pasteClipboardContent(
                                com.github.woodsmarshes.chat.core.document.editor
                                    .EditorClipboardContent(plain),
                            )
                        }
                    }
                } else {
                    binding.performCommand { pasteClipboardContent(content) }
                }
            }
        }

        else -> {
            return false
        }
    }
    return true
}
