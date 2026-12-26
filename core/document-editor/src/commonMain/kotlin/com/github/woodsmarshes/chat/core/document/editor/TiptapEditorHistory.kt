package com.github.woodsmarshes.chat.core.document.editor

/** Context used by [EditorHistory] to decide whether consecutive edits coalesce. */
internal sealed interface EditorHistoryContext {
    data class Typing(
        val beforeCaret: Int,
        val afterCaret: Int,
        val addedLength: Int,
    ) : EditorHistoryContext

    data class Deleting(
        val beforeCaret: Int,
        val afterCaret: Int,
        val forward: Boolean,
    ) : EditorHistoryContext

    data object Isolated : EditorHistoryContext
}

/**
 * Bounded undo/redo history with a typing/deletion coalescing window.
 *
 * Undo restores each group's [UndoGroup.before] snapshot and redo restores its latest
 * [UndoGroup.after]. Selection changes only seal the pending coalesced group; they never create
 * undo entries.
 */
internal class EditorHistory(
    private val limit: Int,
    private val coalesceWindowMs: Long,
) {
    private data class UndoGroup(
        val before: TiptapEditorSnapshot,
        val after: TiptapEditorSnapshot,
    )

    private val undoStack = ArrayDeque<UndoGroup>()
    private val redoStack = ArrayDeque<UndoGroup>()
    private var lastContext: EditorHistoryContext? = null
    private var lastTimestampMs: Long = 0L

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun record(
        before: TiptapEditorSnapshot,
        after: TiptapEditorSnapshot,
        context: EditorHistoryContext,
        nowMs: Long,
    ) {
        if (limit <= 0) {
            redoStack.clear()
            lastContext = null
            return
        }
        redoStack.clear()
        val effectiveContext =
            if (context is EditorHistoryContext.Typing && context.addedLength <= 0) {
                EditorHistoryContext.Isolated
            } else {
                context
            }
        if (canCoalesce(effectiveContext, nowMs) && undoStack.isNotEmpty()) {
            val tail = undoStack.last()
            undoStack[undoStack.lastIndex] = tail.copy(after = after)
        } else {
            undoStack.addLast(UndoGroup(before = before, after = after))
            while (undoStack.size > limit) {
                undoStack.removeFirst()
            }
        }
        lastContext = effectiveContext
        lastTimestampMs = nowMs
    }

    private fun canCoalesce(
        context: EditorHistoryContext,
        nowMs: Long,
    ): Boolean {
        val previous = lastContext ?: return false
        if (nowMs < lastTimestampMs || nowMs - lastTimestampMs > coalesceWindowMs) return false
        return when {
            context is EditorHistoryContext.Typing && previous is EditorHistoryContext.Typing -> {
                context.addedLength > 0 &&
                    context.beforeCaret == previous.afterCaret &&
                    context.afterCaret == previous.afterCaret + context.addedLength
            }

            context is EditorHistoryContext.Deleting && previous is EditorHistoryContext.Deleting -> {
                context.forward == previous.forward &&
                    context.beforeCaret == previous.afterCaret
            }

            else -> {
                false
            }
        }
    }

    /** Seals the pending group so the next edit starts a fresh undo entry. */
    fun noteSelectionJump() {
        lastContext = null
    }

    /** Marks an externally applied document change: redo is invalidated and coalescing sealed. */
    fun noteExternalDocumentChange() {
        redoStack.clear()
        lastContext = null
    }

    fun undo(): TiptapEditorSnapshot? {
        val group = undoStack.removeLastOrNull() ?: return null
        redoStack.addLast(group)
        lastContext = null
        return group.before
    }

    fun redo(): TiptapEditorSnapshot? {
        val group = redoStack.removeLastOrNull() ?: return null
        undoStack.addLast(group)
        lastContext = null
        return group.after
    }

    fun clear() {
        undoStack.clear()
        redoStack.clear()
        lastContext = null
    }
}
