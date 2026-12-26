package com.github.woodsmarshes.chat.core.document.editor

import com.github.woodsmarshes.chat.core.document.TiptapMark
import com.github.woodsmarshes.chat.core.document.TiptapTextAlign
import kotlin.time.TimeSource
import kotlin.uuid.Uuid

/**
 * Thrown when an editor operation cannot be performed or the editor state is inconsistent.
 */
class TiptapEditorException(
    message: String,
    cause: Throwable? = null,
) : IllegalArgumentException(message, cause)

/** List containers that can be toggled by the editor. */
enum class EditorListKind {
    BULLET,
    ORDERED,
    TASK,
}

/** Mark kinds exposed to toolbars without depending on concrete Tiptap mark payloads. */
enum class EditorMarkKind(
    val type: String,
) {
    BOLD("bold"),
    ITALIC("italic"),
    STRIKE("strike"),
    UNDERLINE("underline"),
    CODE("code"),
    SUPERSCRIPT("superscript"),
    SUBSCRIPT("subscript"),
    LINK("link"),
    HIGHLIGHT("highlight"),
}

/** Origin of a committed editor transaction. */
enum class EditorOrigin {
    /** A direct user edit or selection change. */
    LOCAL,

    /** A programmatic API call such as [TiptapEditorState.load]. */
    PROGRAMMATIC,

    /** Restoring a history snapshot. */
    UNDO,
    REDO,

    /** An update coming from a collaboration or synchronization layer. */
    REMOTE,
}

/** Coarse classification of a committed edit, used by history coalescing and observers. */
enum class EditorTrigger {
    TEXT_INPUT,
    DELETE,
    LINE_BREAK,
    FORMAT,
    STRUCTURE,
    PASTE,
    REPLACE,
    SELECTION,
    TRANSACTION,
    HISTORY,
    REMOTE,
    INPUT_RULE,
}

/** Kind of editable leaf block represented by a [TiptapEditorLine]. */
enum class EditorLineType {
    PARAGRAPH,
    HEADING,
    CODE_BLOCK,
}

/** Keyboard-driven cursor motions that do not depend on text layout metrics. */
enum class EditorMovement {
    LEFT,
    RIGHT,
    LINE_START,
    LINE_END,
    DOCUMENT_START,
    DOCUMENT_END,
    WORD_LEFT,
    WORD_RIGHT,
}

/**
 * Flat UTF-16 selection in [TiptapEditorState.text].
 *
 * [anchor] is the fixed end and [focus] is the moving end, mirroring Compose's selection model.
 */
data class EditorSelection(
    val anchor: Int,
    val focus: Int,
) {
    init {
        if (anchor < 0 || focus < 0) {
            throw TiptapEditorException("Selection offsets must be non-negative")
        }
    }

    val start: Int get() = minOf(anchor, focus)
    val end: Int get() = maxOf(anchor, focus)
    val isCollapsed: Boolean get() = anchor == focus
    val isReversed: Boolean get() = anchor > focus

    fun collapse(offset: Int): EditorSelection = EditorSelection(offset, offset)

    companion object {
        val Zero: EditorSelection = EditorSelection(0, 0)
    }
}

/** A resolved position inside one editable leaf line. */
data class EditorPosition(
    val lineIndex: Int,
    val offset: Int,
)

/** Selection resolved to leaf-line coordinates. */
internal data class ResolvedSelection(
    val start: EditorPosition,
    val end: EditorPosition,
)

/**
 * Immutable metadata for one editable leaf line in a [TiptapEditorDocument].
 *
 * [start] and [end] are UTF-16 offsets in the document's flat text. Lines are joined by a single
 * separator `'\n'`, so `end + 1` is the next line's start. Hard breaks and code-block newlines
 * contribute one offset inside a line.
 */
data class TiptapEditorLine(
    val index: Int,
    val blockId: String,
    val type: EditorLineType,
    val headingLevel: Int?,
    val textAlign: TiptapTextAlign?,
    val codeLanguage: String?,
    val text: String,
    val start: Int,
    val end: Int,
) {
    val length: Int get() = end - start
}

/**
 * Point-in-time editor state stored by history and exposed to collaboration adapters.
 *
 * Snapshots are immutable and share document structure across edits.
 */
data class TiptapEditorSnapshot(
    val document: TiptapEditorDocument,
    val selection: EditorSelection,
    val storedMarks: List<TiptapMark>?,
    val revision: Long,
)

/**
 * Transport-neutral description of one committed change.
 *
 * A synchronization layer can inspect [before] and [after] snapshots, or forward [after]'s
 * document, without depending on any transport implementation.
 */
data class TiptapEditorTransaction(
    val revision: Long,
    val origin: EditorOrigin,
    val trigger: EditorTrigger,
    val label: String?,
    val documentChanged: Boolean,
    val before: TiptapEditorSnapshot,
    val after: TiptapEditorSnapshot,
) {
    val document: TiptapEditorDocument get() = after.document
    val selection: EditorSelection get() = after.selection
    val storedMarks: List<TiptapMark>?
        get() = after.storedMarks

    /** Structured diff for adapters and incremental renderers. */
    val changeSet: EditorChangeSet by lazy(LazyThreadSafetyMode.NONE) {
        if (documentChanged) {
            EditorChangeSet.diff(before.document, after.document, trigger)
        } else {
            EditorChangeSet(trigger, emptyList())
        }
    }
}

/** Receives every committed transaction on the thread that performed it. */
fun interface TiptapEditorListener {
    fun onTransaction(transaction: TiptapEditorTransaction)
}

/** Handle used to remove a [TiptapEditorListener]. */
fun interface TiptapEditorSubscription {
    fun dispose()
}

/** Monotonic millisecond clock used by default for history coalescing. */
object TiptapEditorClock {
    private val origin = TimeSource.Monotonic.markNow()

    fun nowMillis(): Long = origin.elapsedNow().inWholeMilliseconds
}

/**
 * Configuration for [TiptapEditorState].
 *
 * @param historyLimit maximum undo groups retained; `0` disables history.
 * @param coalesceWindowMs idle window for merging consecutive typing or deletion groups.
 * @param blockIdGenerator source of stable block ids for blocks created by editing commands.
 * @param clock millisecond clock used for coalescing; injectable for deterministic tests.
 */
data class TiptapEditorConfig(
    val historyLimit: Int = 100,
    val coalesceWindowMs: Long = 500L,
    val blockIdGenerator: () -> String = { Uuid.random().toString() },
    val clock: () -> Long = TiptapEditorClock::nowMillis,
) {
    init {
        if (historyLimit < 0) throw TiptapEditorException("historyLimit must be non-negative")
        if (coalesceWindowMs < 0) {
            throw TiptapEditorException("coalesceWindowMs must be non-negative")
        }
    }
}
