package com.github.woodsmarshes.chat.core.document.editor

import com.github.woodsmarshes.chat.core.document.TiptapBlock
import com.github.woodsmarshes.chat.core.document.TiptapCodeBlock
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapHeading
import com.github.woodsmarshes.chat.core.document.TiptapMark
import com.github.woodsmarshes.chat.core.document.TiptapParagraph

/** Result of a document transformation applied by [TiptapEditorState]. */
internal data class EditorEditOutcome(
    val document: TiptapEditorDocument,
    val selection: EditorSelection = EditorSelection.Zero,
    val storedMarks: List<TiptapMark>? = null,
)

internal fun EditorSelection.clampedTo(length: Int): EditorSelection =
    EditorSelection(
        anchor = anchor.coerceIn(0, length),
        focus = focus.coerceIn(0, length),
    )

/**
 * Pure-Kotlin editor state machine for the persisted Tiptap document schema.
 *
 * The state owns an immutable [TiptapEditorDocument], a flat [EditorSelection], staged typing marks,
 * an undo/redo history, and transport-neutral transactions. It has no Compose, Koin, or network
 * dependency so it can be driven by native Compose text fields, tests, or collaboration adapters.
 */
class TiptapEditorState(
    document: TiptapDocument = TiptapDocument.blank(),
    val config: TiptapEditorConfig = TiptapEditorConfig(),
) {
    private var blockIds = EditorBlockIdAllocator(config.blockIdGenerator)
    private val history = EditorHistory(config.historyLimit, config.coalesceWindowMs)
    private val listeners = mutableListOf<TiptapEditorListener>()

    private var groupingDepth: Int = 0
    private var groupedBefore: TiptapEditorSnapshot? = null
    private var groupedChanged: Boolean = false
    private var previewStart: TiptapEditorSnapshot? = null
    private var previewLiteralBefore: TiptapEditorSnapshot? = null

    private var current: TiptapEditorSnapshot

    init {
        val editorDocument = TiptapEditorDocument.fromDocument(document, blockIds::allocate)
        current =
            TiptapEditorSnapshot(
                document = editorDocument,
                selection = EditorSelection.Zero.clampedTo(editorDocument.length),
                storedMarks = null,
                revision = 0L,
            )
    }

    /** Current immutable document wrapper with assigned block ids and line metadata. */
    val document: TiptapEditorDocument get() = current.document

    /** Current canonical Tiptap document; safe to persist through `TiptapCodec`. */
    val tiptapDocument: TiptapDocument get() = current.document.document

    val selection: EditorSelection get() = current.selection

    val storedMarks: List<TiptapMark>? get() = current.storedMarks

    val revision: Long get() = current.revision

    val canUndo: Boolean get() = history.canUndo

    val canRedo: Boolean get() = history.canRedo

    /** True while user-input changes are being tracked as an uncommitted preview. */
    val hasPreview: Boolean get() = previewStart != null

    val snapshot: TiptapEditorSnapshot get() = current

    /** Flattened editable text exposed to text-input adapters. */
    val text: String get() = current.document.text

    /** Cached presentation projection for the current document. */
    val presentation: EditorPresentation get() = current.document.presentation

    val length: Int get() = current.document.length

    val currentLine: TiptapEditorLine? get() = current.document.lineAt(current.selection.focus)

    val selectedText: String
        get() = current.document.textIn(current.selection.start, current.selection.end)

    /** Marks that a toolbar should show active at the current selection. */
    val activeMarks: List<TiptapMark>
        get() = resolveActiveMarks(current)

    fun subscribe(listener: TiptapEditorListener): TiptapEditorSubscription {
        listeners += listener
        return TiptapEditorSubscription {
            listeners.remove(listener)
        }
    }

    /** Replaces the selection and clears staged typing marks. */
    fun setSelection(selection: EditorSelection) {
        val clamped = selection.clampedTo(document.length)
        if (clamped == current.selection && current.storedMarks == null) return
        val before = current
        val revision =
            if (groupingDepth > 0) {
                (groupedBefore?.revision ?: before.revision) + 1L
            } else {
                before.revision + 1L
            }
        val after =
            TiptapEditorSnapshot(
                document = before.document,
                selection = clamped,
                storedMarks = null,
                revision = revision,
            )
        current = after
        if (previewStart != null) return
        if (groupingDepth > 0) {
            groupedChanged = true
            return
        }
        history.noteSelectionJump()
        emit(
            TiptapEditorTransaction(
                revision = after.revision,
                origin = EditorOrigin.LOCAL,
                trigger = EditorTrigger.SELECTION,
                label = null,
                documentChanged = false,
                before = before,
                after = after,
            ),
        )
    }

    fun setSelection(
        anchor: Int,
        focus: Int,
    ) {
        setSelection(EditorSelection(anchor, focus))
    }

    fun collapseSelectionToStart() {
        setSelection(selection.start, selection.start)
    }

    fun collapseSelectionToEnd() {
        setSelection(selection.end, selection.end)
    }

    fun selectAll() {
        setSelection(EditorSelection(0, document.length))
    }

    fun clearStoredMarks() {
        if (current.storedMarks == null) return
        commitEdit(EditorTrigger.FORMAT, EditorHistoryContext.Isolated) { doc ->
            EditorEditOutcome(document = doc, selection = current.selection, storedMarks = null)
        }
    }

    /**
     * Runs [block] as one undoable transaction and one emitted transaction.
     *
     * Nested calls join the outer transaction. If [block] throws, state is rolled back to the
     * snapshot captured before the transaction and no transaction is emitted.
     */
    fun transaction(
        label: String? = null,
        block: TiptapEditorState.() -> Unit,
    ) {
        runGroupedTransaction(EditorTrigger.TRANSACTION, label, block)
    }

    /**
     * Runs [block] as one undoable transaction so multi-step structural edits collapse into a
     * single undo entry.
     */
    fun group(
        label: String? = null,
        block: TiptapEditorState.() -> Unit,
    ) = transaction(label, block)

    internal fun runGroupedTransaction(
        trigger: EditorTrigger,
        label: String? = null,
        block: TiptapEditorState.() -> Unit,
    ) {
        if (groupingDepth > 0) {
            groupingDepth++
            try {
                block()
            } finally {
                groupingDepth--
            }
            return
        }
        val before = current
        groupingDepth = 1
        groupedBefore = before
        groupedChanged = false
        var failure: Throwable? = null
        try {
            block()
        } catch (error: Throwable) {
            failure = error
            current = before
        } finally {
            groupingDepth = 0
            val after = current
            val startedAt = groupedBefore ?: before
            val changed = groupedChanged
            groupedBefore = null
            groupedChanged = false
            if (failure == null && changed) {
                val documentChanged = after.document !== startedAt.document
                if (previewStart == null) {
                    if (documentChanged) {
                        history.record(startedAt, after, EditorHistoryContext.Isolated, config.clock())
                    } else {
                        history.noteSelectionJump()
                    }
                    emit(
                        TiptapEditorTransaction(
                            revision = after.revision,
                            origin = EditorOrigin.LOCAL,
                            trigger =
                                if (!documentChanged && trigger == EditorTrigger.TRANSACTION) {
                                    EditorTrigger.SELECTION
                                } else {
                                    trigger
                                },
                            label = label,
                            documentChanged = documentChanged,
                            before = startedAt,
                            after = after,
                        ),
                    )
                }
            }
        }
        failure?.let { throw it }
    }

    fun undo(): Boolean {
        if (groupingDepth > 0) {
            throw TiptapEditorException("Cannot undo inside an editor transaction")
        }
        if (previewStart != null) {
            throw TiptapEditorException("Cannot undo while an input preview is active")
        }
        val target = history.undo() ?: return false
        restoreHistorySnapshot(target, EditorOrigin.UNDO)
        return true
    }

    fun redo(): Boolean {
        if (groupingDepth > 0) {
            throw TiptapEditorException("Cannot redo inside an editor transaction")
        }
        if (previewStart != null) {
            throw TiptapEditorException("Cannot redo while an input preview is active")
        }
        val target = history.redo() ?: return false
        restoreHistorySnapshot(target, EditorOrigin.REDO)
        return true
    }

    /**
     * Begins recording user-input edits as an uncommitted preview.
     *
     * Document and selection changes remain visible through the state getters, but history is not
     * recorded and listeners are not notified until [commitPreview] completes the session. Nested
     * calls keep the original snapshot captured by the first call.
     */
    fun beginPreview() {
        if (groupingDepth > 0) {
            throw TiptapEditorException("Cannot begin an input preview inside an editor transaction")
        }
        if (previewStart == null) {
            previewStart = current
            previewLiteralBefore = null
        }
    }

    internal fun markPreviewLiteralBefore(snapshot: TiptapEditorSnapshot) {
        if (previewStart != null && previewLiteralBefore == null) {
            previewLiteralBefore = snapshot
        }
    }

    /**
     * Finishes a preview session, recording one undo group and emitting one transaction for every
     * edit made since [beginPreview].
     *
     * Returns true when the document changed relative to the preview start snapshot. A preview that
     * ends at the original document (for example, a cancelled IME composition) emits nothing.
     */
    fun commitPreview(
        trigger: EditorTrigger = EditorTrigger.TEXT_INPUT,
        label: String? = null,
    ): Boolean {
        if (groupingDepth > 0) {
            throw TiptapEditorException("Cannot commit an input preview inside an editor transaction")
        }
        val start = previewStart ?: return false
        val literalBefore = previewLiteralBefore
        previewStart = null
        previewLiteralBefore = null
        var after = current
        val documentChanged =
            after.document !== start.document && after.document.document != start.document.document
        if (!documentChanged && after.document !== start.document) {
            after = after.copy(document = start.document)
            current = after
        }
        if (documentChanged) {
            val historyBase = literalBefore ?: start
            val context =
                if (literalBefore != null) {
                    EditorHistoryContext.Isolated
                } else {
                    previewHistoryContext(start, after, trigger)
                }
            history.record(historyBase, after, context, config.clock())
        } else {
            history.noteSelectionJump()
        }
        if (
            documentChanged ||
            after.selection != start.selection ||
            after.storedMarks != start.storedMarks
        ) {
            emit(
                TiptapEditorTransaction(
                    revision = after.revision,
                    origin = EditorOrigin.LOCAL,
                    trigger = if (documentChanged) trigger else EditorTrigger.SELECTION,
                    label = label,
                    documentChanged = documentChanged,
                    before = start,
                    after = after,
                ),
            )
        }
        return documentChanged
    }

    /**
     * Discards an active preview session and restores the snapshot captured by [beginPreview].
     *
     * Returns true when the state was changed back.
     */
    fun cancelPreview(): Boolean {
        val start = previewStart ?: return false
        previewStart = null
        previewLiteralBefore = null
        if (current === start) return false
        current = start.copy(revision = current.revision + 1L)
        return true
    }

    private fun previewHistoryContext(
        before: TiptapEditorSnapshot,
        after: TiptapEditorSnapshot,
        trigger: EditorTrigger,
    ): EditorHistoryContext =
        when {
            trigger == EditorTrigger.TEXT_INPUT &&
                before.selection.isCollapsed &&
                after.selection.isCollapsed -> {
                val addedLength = after.document.length - before.document.length
                if (
                    addedLength > 0 &&
                    after.selection.focus == before.selection.focus + addedLength
                ) {
                    EditorHistoryContext.Typing(
                        beforeCaret = before.selection.focus,
                        afterCaret = after.selection.focus,
                        addedLength = addedLength,
                    )
                } else {
                    EditorHistoryContext.Isolated
                }
            }

            trigger == EditorTrigger.DELETE &&
                before.selection.isCollapsed &&
                after.selection.isCollapsed -> {
                EditorHistoryContext.Deleting(
                    beforeCaret = before.selection.focus,
                    afterCaret = after.selection.focus,
                    forward = after.selection.focus >= before.selection.focus,
                )
            }

            else -> {
                EditorHistoryContext.Isolated
            }
        }

    fun clearHistory() {
        history.clear()
    }

    /** Loads a document as a fresh editing session, clearing history and assigning block ids. */
    fun load(
        document: TiptapDocument,
        selection: EditorSelection = EditorSelection.Zero,
    ) {
        if (groupingDepth > 0) {
            throw TiptapEditorException("Cannot load a document inside an editor transaction")
        }
        if (previewStart != null) {
            throw TiptapEditorException("Cannot load a document while an input preview is active")
        }
        val before = current
        val allocator = EditorBlockIdAllocator(config.blockIdGenerator)
        val loaded = TiptapEditorDocument.fromDocument(document, allocator::allocate)
        blockIds = allocator
        history.clear()
        val after =
            TiptapEditorSnapshot(
                document = loaded,
                selection = selection.clampedTo(loaded.length),
                storedMarks = null,
                revision = before.revision + 1L,
            )
        current = after
        val documentChanged = loaded.blocks != before.document.blocks
        emit(
            TiptapEditorTransaction(
                revision = after.revision,
                origin = EditorOrigin.PROGRAMMATIC,
                trigger = EditorTrigger.REPLACE,
                label = null,
                documentChanged = documentChanged,
                before = before,
                after = after,
            ),
        )
    }

    /**
     * Applies an externally produced document (for example from a collaboration session).
     *
     * When [recordHistory] is true the replacement is stored as one undo group. Otherwise the
     * undo stack is preserved, redo is cleared, and the pending coalescing group is sealed.
     */
    fun replaceDocument(
        document: TiptapDocument,
        selection: EditorSelection? = null,
        origin: EditorOrigin = EditorOrigin.REMOTE,
        recordHistory: Boolean = false,
    ) {
        if (groupingDepth > 0) {
            throw TiptapEditorException("Cannot replace a document inside an editor transaction")
        }
        if (previewStart != null) {
            throw TiptapEditorException("Cannot replace a document while an input preview is active")
        }
        val before = current
        val allocator = EditorBlockIdAllocator(config.blockIdGenerator)
        val replacement = TiptapEditorDocument.fromDocument(document, allocator::allocate)
        val targetSelection = (selection ?: before.selection).clampedTo(replacement.length)
        val documentChanged = replacement.blocks != before.document.blocks
        val selectionChanged = targetSelection != before.selection
        if (!documentChanged && !selectionChanged && before.storedMarks == null) return
        blockIds = allocator
        val after =
            TiptapEditorSnapshot(
                document = replacement,
                selection = targetSelection,
                storedMarks = null,
                revision = before.revision + 1L,
            )
        current = after
        when {
            documentChanged && recordHistory -> {
                history.record(before, after, EditorHistoryContext.Isolated, config.clock())
            }

            documentChanged -> {
                history.noteExternalDocumentChange()
            }

            else -> {
                history.noteSelectionJump()
            }
        }
        emit(
            TiptapEditorTransaction(
                revision = after.revision,
                origin = origin,
                trigger = EditorTrigger.REMOTE,
                label = null,
                documentChanged = documentChanged,
                before = before,
                after = after,
            ),
        )
    }

    /** Moves the focus (and anchor when not extending) using layout-independent navigation. */
    fun moveCursor(
        movement: EditorMovement,
        extendSelection: Boolean = false,
    ) {
        val doc = document
        if (doc.lines.isEmpty()) return
        val currentSelection = selection
        if (!extendSelection && !currentSelection.isCollapsed) {
            val collapsed =
                when (movement) {
                    EditorMovement.LEFT,
                    EditorMovement.LINE_START,
                    EditorMovement.DOCUMENT_START,
                    EditorMovement.WORD_LEFT,
                    -> currentSelection.start

                    EditorMovement.RIGHT,
                    EditorMovement.LINE_END,
                    EditorMovement.DOCUMENT_END,
                    EditorMovement.WORD_RIGHT,
                    -> currentSelection.end
                }
            setSelection(collapsed, collapsed)
            return
        }
        val target = moveOffset(doc, currentSelection.focus, movement)
        val newSelection =
            if (extendSelection) {
                EditorSelection(currentSelection.anchor, target)
            } else {
                EditorSelection(target, target)
            }
        setSelection(newSelection)
    }

    fun isMarkActive(mark: TiptapMark): Boolean = activeMarks.any { it == mark }

    fun isMarkTypeActive(markType: String): Boolean = activeMarks.any { it.type == markType }

    /**
     * Commits one document or staged-mark transformation.
     *
     * Returning null skips the commit. The transform may create a new [TiptapEditorDocument] with
     * [TiptapEditorDocument.fromBlocks] or return the existing document for selection/mark changes.
     */
    internal fun commitEdit(
        trigger: EditorTrigger,
        historyContext: EditorHistoryContext,
        label: String? = null,
        origin: EditorOrigin = EditorOrigin.LOCAL,
        transform: (TiptapEditorDocument) -> EditorEditOutcome?,
    ): Boolean {
        val before = current
        val outcome = transform(before.document) ?: return false
        val normalizedSelection = outcome.selection.clampedTo(outcome.document.length)
        val normalizedStoredMarks =
            outcome.storedMarks?.let { marks -> canonicalEditorMarks(marks) }
        val documentChanged = outcome.document !== before.document
        if (
            !documentChanged &&
            normalizedSelection == before.selection &&
            normalizedStoredMarks == before.storedMarks
        ) {
            return false
        }
        val revision =
            if (groupingDepth > 0) {
                (groupedBefore?.revision ?: before.revision) + 1L
            } else {
                before.revision + 1L
            }
        val after =
            TiptapEditorSnapshot(
                document = outcome.document,
                selection = normalizedSelection,
                storedMarks = normalizedStoredMarks,
                revision = revision,
            )
        current = after
        if (previewStart != null) {
            return true
        }
        if (groupingDepth > 0) {
            groupedChanged = true
            return true
        }
        if (documentChanged) {
            history.record(before, after, historyContext, config.clock())
        } else {
            history.noteSelectionJump()
        }
        emit(
            TiptapEditorTransaction(
                revision = after.revision,
                origin = origin,
                trigger = trigger,
                label = label,
                documentChanged = documentChanged,
                before = before,
                after = after,
            ),
        )
        return true
    }

    internal fun newBlockId(): String = blockIds.allocate()

    private fun restoreHistorySnapshot(
        target: TiptapEditorSnapshot,
        origin: EditorOrigin,
    ) {
        val before = current
        val after =
            TiptapEditorSnapshot(
                document = target.document,
                selection = target.selection.clampedTo(target.document.length),
                storedMarks = target.storedMarks?.let(::canonicalEditorMarks),
                revision = before.revision + 1L,
            )
        current = after
        emit(
            TiptapEditorTransaction(
                revision = after.revision,
                origin = origin,
                trigger = EditorTrigger.HISTORY,
                label = null,
                documentChanged = after.document !== before.document,
                before = before,
                after = after,
            ),
        )
    }

    private fun emit(transaction: TiptapEditorTransaction) {
        if (listeners.isEmpty()) return
        val snapshot = listeners.toList()
        for (listener in snapshot) {
            listener.onTransaction(transaction)
        }
    }

    private fun resolveActiveMarks(snapshot: TiptapEditorSnapshot): List<TiptapMark> {
        val doc = snapshot.document
        val selection = snapshot.selection
        if (doc.lines.isEmpty()) {
            return snapshot.storedMarks?.let(::canonicalEditorMarks) ?: emptyList()
        }
        val resolved =
            doc.resolveSelection(selection)
                ?: return snapshot.storedMarks?.let(::canonicalEditorMarks) ?: emptyList()
        if (selection.isCollapsed) {
            snapshot.storedMarks?.let { return canonicalEditorMarks(it) }
            val leaf = doc.leafAtLine(resolved.start.lineIndex)
            return marksAtLeafOffset(leaf.block, resolved.start.offset)
        }
        var common: List<TiptapMark>? = null
        for (lineIndex in resolved.start.lineIndex..resolved.end.lineIndex) {
            val leaf = doc.leafAtLine(lineIndex)
            val from = if (lineIndex == resolved.start.lineIndex) resolved.start.offset else 0
            val to = if (lineIndex == resolved.end.lineIndex) resolved.end.offset else leaf.line.length
            if (to <= from) continue
            val lineMarks = commonMarksInLeaf(leaf.block, from, to)
            common =
                if (common == null) {
                    lineMarks
                } else {
                    common.filter { mark -> lineMarks.any { it == mark } }
                }
            if (common.isEmpty()) return emptyList()
        }
        return common ?: emptyList()
    }

    private fun marksAtLeafOffset(
        block: TiptapBlock,
        offset: Int,
    ): List<TiptapMark> =
        when (block) {
            is TiptapParagraph -> editorMarksAtCursor(block.content, offset)
            is TiptapHeading -> editorMarksAtCursor(block.content, offset)
            is TiptapCodeBlock -> emptyList()
            else -> emptyList()
        }

    private fun commonMarksInLeaf(
        block: TiptapBlock,
        start: Int,
        endExclusive: Int,
    ): List<TiptapMark> =
        when (block) {
            is TiptapParagraph -> commonEditorMarksInRange(block.content, start, endExclusive)
            is TiptapHeading -> commonEditorMarksInRange(block.content, start, endExclusive)
            is TiptapCodeBlock -> emptyList()
            else -> emptyList()
        }

    private fun moveOffset(
        doc: TiptapEditorDocument,
        from: Int,
        movement: EditorMovement,
    ): Int {
        val position = doc.resolve(from) ?: return 0
        val line = doc.lines[position.lineIndex]
        return when (movement) {
            EditorMovement.LEFT -> (from - 1).coerceAtLeast(0)
            EditorMovement.RIGHT -> (from + 1).coerceAtMost(doc.length)
            EditorMovement.LINE_START -> line.start
            EditorMovement.LINE_END -> line.end
            EditorMovement.DOCUMENT_START -> 0
            EditorMovement.DOCUMENT_END -> doc.length
            EditorMovement.WORD_LEFT -> moveWordLeft(doc, position.lineIndex, position.offset)
            EditorMovement.WORD_RIGHT -> moveWordRight(doc, position.lineIndex, position.offset)
        }
    }

    private fun moveWordLeft(
        doc: TiptapEditorDocument,
        startLineIndex: Int,
        startOffset: Int,
    ): Int {
        var lineIndex = startLineIndex
        var offset = startOffset
        var line = doc.lines[lineIndex]
        if (offset == 0) {
            if (lineIndex == 0) return 0
            lineIndex--
            line = doc.lines[lineIndex]
            offset = line.length
        }
        while (offset > 0 && line.text[offset - 1].isWhitespace()) {
            offset--
        }
        while (offset > 0 && !line.text[offset - 1].isWhitespace()) {
            offset--
        }
        return line.start + offset
    }

    private fun moveWordRight(
        doc: TiptapEditorDocument,
        startLineIndex: Int,
        startOffset: Int,
    ): Int {
        var lineIndex = startLineIndex
        var offset = startOffset
        var line = doc.lines[lineIndex]
        if (offset >= line.length) {
            if (lineIndex == doc.lines.lastIndex) return doc.length
            lineIndex++
            line = doc.lines[lineIndex]
            offset = 0
        }
        while (offset < line.length && line.text[offset].isWhitespace()) {
            offset++
        }
        while (offset < line.length && !line.text[offset].isWhitespace()) {
            offset++
        }
        return line.start + offset
    }
}
