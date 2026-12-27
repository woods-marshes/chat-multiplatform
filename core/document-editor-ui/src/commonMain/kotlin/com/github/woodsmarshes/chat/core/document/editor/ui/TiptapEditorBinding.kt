package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.forEachChange
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.text.TextRange
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.editor.EditorLineType
import com.github.woodsmarshes.chat.core.document.editor.EditorSelection
import com.github.woodsmarshes.chat.core.document.editor.EditorTrigger
import com.github.woodsmarshes.chat.core.document.editor.TiptapEditorDocument
import com.github.woodsmarshes.chat.core.document.editor.TiptapEditorSnapshot
import com.github.woodsmarshes.chat.core.document.editor.TiptapEditorState
import com.github.woodsmarshes.chat.core.document.editor.TiptapEditorSubscription
import com.github.woodsmarshes.chat.core.document.editor.TiptapEditorTransaction
import com.github.woodsmarshes.chat.core.document.editor.deleteSelection
import com.github.woodsmarshes.chat.core.document.editor.insertText
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Bridges one [TiptapEditorState] engine with the Compose [TextFieldState] rendered by a single
 * `BasicTextField`.
 *
 * Compose's text buffer and the engine's flattened text stay identical. Text changes coming from
 * the IME or keyboard are converted to a contiguous range replacement and applied to the engine
 * inside a preview session. The preview is committed as one history entry and one emitted
 * transaction once IME composition finishes, or as each edit when no composition is active.
 */
@Stable
class TiptapEditorBinding(
    val engine: TiptapEditorState,
    initialSelection: EditorSelection = engine.selection,
    private val onPreviewStateChanged: ((Boolean) -> Unit)? = null,
) {
    val state: TextFieldState =
        TextFieldState(
            initialText = engine.text,
            initialSelection =
                TextRange(
                    initialSelection.anchor.coerceIn(0, engine.length),
                    initialSelection.focus.coerceIn(0, engine.length),
                ),
        )

    /** Observable engine snapshot, updated for preview edits as well as committed transactions. */
    var snapshot: TiptapEditorSnapshot by mutableStateOf(engine.snapshot)
        private set

    /** Observable document reference; changes only when the document structure or text changes. */
    var document: TiptapEditorDocument by mutableStateOf(engine.document)
        private set

    /** Revision counter incremented on every applied preview or committed change. */
    var frame: Long by mutableStateOf(0L)
        private set

    private var pendingTrigger: EditorTrigger = EditorTrigger.TEXT_INPUT
    private var syncingFromEngine = false
    private var disposed = false
    private var reportedPreviewActive = false
    private var suppressedTypedChar: Char? = null
    private var suppressedTypedUntil: TimeMark? = null
    private val subscription: TiptapEditorSubscription = engine.subscribe(::onEngineTransaction)

    private fun notifyPreviewState() {
        val active = engine.hasPreview
        if (active == reportedPreviewActive) return
        reportedPreviewActive = active
        onPreviewStateChanged?.invoke(active)
    }

    /** Input transformation to pass to `BasicTextField`. */
    val inputTransformation: InputTransformation = InputTransformation { applyUserInput(this) }

    /**
     * Drops a stray platform text-input character produced alongside an Alt+digit shortcut.
     *
     * AWT can emit a separate KEY_TYPED for Alt+digit on Windows even when the key-down shortcut was
     * consumed, which would otherwise insert the digit after the shortcut action.
     */
    fun suppressNextTypedCharacter(char: Char) {
        suppressedTypedChar = char
        suppressedTypedUntil = TimeSource.Monotonic.markNow() + 300.milliseconds
    }

    fun clearSuppressedTypedCharacter() {
        suppressedTypedChar = null
        suppressedTypedUntil = null
    }

    private fun consumeSuppressedTypedCharacter(
        rawReplacement: String?,
        oldSelection: TextRange,
    ): Boolean {
        val suppressed = suppressedTypedChar ?: return false
        val deadline = suppressedTypedUntil
        val matches =
            deadline != null &&
                deadline.hasNotPassedNow() &&
                !oldSelection.reversed &&
                oldSelection.collapsed &&
                rawReplacement == suppressed.toString()
        clearSuppressedTypedCharacter()
        return matches
    }

    private fun onEngineTransaction(transaction: TiptapEditorTransaction) {
        snapshot = engine.snapshot
        if (document !== engine.document) document = engine.document
        frame++
        if (transaction.documentChanged && !engine.hasPreview) {
            syncStateFromEngine()
        }
    }

    /**
     * Applies the proposed [buffer] content from Compose to the engine.
     *
     * The buffer originally represents [TextFieldBuffer.originalValue]; after this call its text and
     * selection reflect the engine result, which keeps toolbar state and document semantics aligned.
     */
    internal fun applyUserInput(buffer: TextFieldBuffer) {
        val currentText = engine.text
        val proposedText = buffer.asCharSequence().toString()
        val proposedSelection = buffer.selection
        val oldSelection = buffer.originalSelection
        val rawReplacement = buffer.insertedTextSnapshot()
        if (consumeSuppressedTypedCharacter(rawReplacement, oldSelection)) {
            buffer.revertAllChanges()
            return
        }

        val existingChar = currentText.getOrNull(oldSelection.start)
        val singleTypedChar =
            if (
                !oldSelection.reversed &&
                oldSelection.collapsed &&
                oldSelection.start in 0 until currentText.length &&
                proposedText.length == currentText.length + 1 &&
                existingChar != null &&
                proposedText[oldSelection.start] == existingChar &&
                isClosingPairCharacter(existingChar) &&
                proposedText.removeRange(oldSelection.start, oldSelection.start + 1) == currentText
            ) {
                existingChar
            } else {
                null
            }
        if (singleTypedChar != null) {
            val caret = (oldSelection.start + 1).coerceIn(0, currentText.length)
            val targetSelection = TextRange(caret, caret)
            val target = editorSelectionOf(targetSelection, currentText.length)
            if (engine.selection != target) {
                engine.setSelection(target)
            }
            buffer.reconcileEditorText(currentText, targetSelection)
            refreshSnapshot()
            return
        }

        val plan =
            planEditorInput(
                currentText = currentText,
                proposedText = proposedText,
                originalSelection = oldSelection,
                proposedSelection = proposedSelection,
                rawReplacement = rawReplacement,
            )

        try {
            val edit = plan.edit
            if (edit != null && !plan.reverted) {
                val startingPreview = !engine.hasPreview
                if (startingPreview) {
                    engine.beginPreview()
                    notifyPreviewState()
                    pendingTrigger =
                        if (edit.replacement.isNotEmpty()) EditorTrigger.TEXT_INPUT else EditorTrigger.DELETE
                }
                val targetRange = EditorSelection(edit.start, edit.endExclusive)
                // Keep staged marks when the collapsed caret did not move (toolbar mark toggle -> typing).
                if (engine.selection != targetRange) {
                    engine.setSelection(targetRange)
                }
                if (edit.start < edit.endExclusive) {
                    if (edit.replacement.isEmpty()) {
                        engine.deleteSelection()
                    } else {
                        engine.insertText(edit.replacement)
                    }
                } else {
                    engine.insertText(edit.replacement)
                }
            }

            if (engine.text == plan.targetText) {
                val typedPairCloser =
                    if (
                        oldSelection.collapsed &&
                        !oldSelection.reversed &&
                        plan.targetSelection.collapsed &&
                        plan.targetSelection.start == oldSelection.start + 1 &&
                        plan.targetText.length == currentText.length + 1 &&
                        oldSelection.start in 0..currentText.length &&
                        plan.targetText.removeRange(oldSelection.start, oldSelection.start + 1) == currentText
                    ) {
                        pairCloserFor(plan.targetText[oldSelection.start])
                    } else {
                        null
                    }
                val previousChar = plan.targetText.getOrNull(oldSelection.start - 1)
                val nextChar = plan.targetText.getOrNull(oldSelection.start + 1)
                val shouldPair =
                    typedPairCloser != null &&
                        previousChar?.isLetterOrDigit() != true &&
                        (nextChar == null || nextChar.isWhitespace()) &&
                        engine.currentLine?.type != EditorLineType.CODE_BLOCK
                if (shouldPair && oldSelection.start + 1 <= engine.length) {
                    val between = oldSelection.start + 1
                    engine.setSelection(EditorSelection(between, between))
                    engine.insertText(typedPairCloser.toString())
                    engine.setSelection(EditorSelection(between, between))
                } else {
                    val desiredSelection = editorSelectionOf(plan.targetSelection, engine.length)
                    if (engine.selection != desiredSelection) {
                        engine.setSelection(desiredSelection)
                    }
                }
            }

            val finalText = engine.text
            val finalSelection = textRangeOf(engine.selection, finalText.length)
            buffer.reconcileEditorText(finalText, finalSelection)
            refreshSnapshot()
        } catch (error: Throwable) {
            if (engine.hasPreview) {
                engine.cancelPreview()
            }
            notifyPreviewState()
            refreshSnapshot()
            buffer.revertAllChanges()
        } finally {
            notifyPreviewState()
        }
    }

    /**
     * Observes [TextFieldState] changes until the surrounding coroutine is cancelled.
     *
     * IME composition keeps the engine preview open. Once composition clears, the preview is
     * committed as one history entry and one emitted transaction. Selection-only changes are
     * mirrored into the engine and Compose's built-in undo history is cleared because the engine
     * history is authoritative.
     */
    suspend fun observeStateChanges() =
        coroutineScope {
            launch {
                snapshotFlow { state.text to state.composition }
                    .collect { (textSnapshot, composition) ->
                        if (disposed) return@collect
                        if (composition == null) {
                            if (engine.hasPreview) {
                                val trigger = pendingTrigger
                                pendingTrigger = EditorTrigger.TEXT_INPUT
                                engine.commitPreview(trigger)
                                notifyPreviewState()
                                refreshSnapshot()
                            }
                            if (engine.text != textSnapshot.toString()) {
                                // The engine is authoritative for document content.
                                syncStateFromEngine()
                            }
                            state.undoState.clearHistory()
                        }
                    }
            }
            launch {
                snapshotFlow { state.selection to state.composition }
                    .collect { (selection, composition) ->
                        if (disposed) return@collect
                        if (composition == null || engine.hasPreview) {
                            val target = editorSelectionOf(selection, engine.length)
                            if (engine.selection != target) {
                                engine.setSelection(target)
                                refreshSnapshot()
                            }
                        }
                        state.undoState.clearHistory()
                    }
            }
        }

    /**
     * Commits any open preview immediately. Call before programmatic engine commands, undo/redo,
     * document loads, or persistence snapshots.
     */
    fun commitPendingPreview() {
        if (!engine.hasPreview) return
        val trigger = pendingTrigger
        pendingTrigger = EditorTrigger.TEXT_INPUT
        engine.commitPreview(trigger)
        notifyPreviewState()
        refreshSnapshot()
    }

    /** Discards any open preview and restores the last committed engine state. */
    fun cancelPendingPreview() {
        if (!engine.hasPreview) return
        engine.cancelPreview()
        notifyPreviewState()
        refreshSnapshot()
        syncStateFromEngine()
    }

    /** Mirrors the current Compose selection into the engine without changing the document. */
    fun syncSelectionFromState() {
        val range = state.selection
        val target = editorSelectionOf(range, engine.length)
        if (engine.selection != target) {
            engine.setSelection(target)
            refreshSnapshot()
        }
    }

    /** Runs an engine command as one undoable transaction and mirrors the result into Compose. */
    fun performCommand(block: TiptapEditorState.() -> Unit) {
        commitPendingPreview()
        val range = state.selection
        val target = EditorSelection(range.start.coerceIn(0, engine.length), range.end.coerceIn(0, engine.length))
        if (engine.selection != target) {
            engine.setSelection(target)
        }
        engine.block()
        syncStateFromEngine()
    }

    /** Replaces the whole document, clearing engine history. */
    fun loadDocument(
        document: TiptapDocument,
        selection: EditorSelection = EditorSelection.Zero,
    ) {
        if (engine.hasPreview) {
            engine.cancelPreview()
            notifyPreviewState()
            refreshSnapshot()
        }
        engine.load(document, selection)
        refreshSnapshot()
        syncStateFromEngine()
        state.undoState.clearHistory()
    }

    /** Mirrors the current engine document and selection into [state] without recording undo. */
    fun syncStateFromEngine() {
        if (syncingFromEngine) return
        val engineText = engine.text
        val engineSelection = engine.selection
        val targetSelection = textRangeOf(engineSelection, engineText.length)
        val currentText = state.text
        val currentSelection = state.selection
        if (currentText.contentEqualsText(engineText) && currentSelection == targetSelection) {
            state.undoState.clearHistory()
            return
        }
        syncingFromEngine = true
        try {
            state.edit {
                reconcileEditorText(engineText, textRangeOf(engineSelection, engineText.length))
            }
            state.undoState.clearHistory()
        } finally {
            syncingFromEngine = false
        }
    }

    private fun refreshSnapshot() {
        snapshot = engine.snapshot
        if (document !== engine.document) document = engine.document
        frame++
    }

    /** Releases the engine subscription. */
    fun dispose() {
        if (disposed) return
        disposed = true
        subscription.dispose()
    }
}

private fun CharSequence.contentEqualsText(text: String): Boolean {
    if (length != text.length) return false
    for (index in 0 until length) {
        if (this[index] != text[index]) return false
    }
    return true
}

private fun editorSelectionOf(
    range: TextRange,
    length: Int,
): EditorSelection =
    EditorSelection(
        anchor = range.start.coerceIn(0, length),
        focus = range.end.coerceIn(0, length),
    )

private fun textRangeOf(
    selection: EditorSelection,
    length: Int,
): TextRange =
    TextRange(
        selection.anchor.coerceIn(0, length),
        selection.focus.coerceIn(0, length),
    )

private fun isClosingPairCharacter(char: Char): Boolean =
    char == '"' ||
        char == '\'' ||
        char == ')' ||
        char == '）' ||
        char == ']' ||
        char == '】' ||
        char == '}' ||
        char == '」' ||
        char == '』' ||
        char == '》' ||
        char == '”' ||
        char == '’'

private fun pairCloserFor(char: Char): Char? =
    when (char) {
        '"' -> '"'
        '\'' -> '\''
        '(' -> ')'
        '（' -> '）'
        '[' -> ']'
        '【' -> '】'
        '{' -> '}'
        '「' -> '」'
        '『' -> '』'
        '《' -> '》'
        '“' -> '”'
        '‘' -> '’'
        else -> null
    }

/** Syncs the buffer text and selection to [targetText] with a minimal replacement. */
internal fun TextFieldBuffer.reconcileEditorText(
    targetText: String,
    targetSelection: TextRange,
) {
    val currentText = asCharSequence().toString()
    if (currentText != targetText) {
        val prefix = commonPrefixLength(currentText, targetText)
        val suffix = commonSuffixLength(currentText, targetText, prefix)
        replace(
            prefix,
            currentText.length - suffix,
            targetText.substring(prefix, targetText.length - suffix),
        )
    }
    selection = targetSelection.clampedTo(length)
}

private fun TextFieldBuffer.insertedTextSnapshot(): String? {
    if (changes.changeCount == 0) return null
    val proposed = asCharSequence()
    val builder = StringBuilder()
    changes.forEachChange { range, _ ->
        val start = range.min.coerceIn(0, proposed.length)
        val end = range.max.coerceIn(start, proposed.length)
        if (end > start) builder.append(proposed, start, end)
    }
    return builder.toString()
}
