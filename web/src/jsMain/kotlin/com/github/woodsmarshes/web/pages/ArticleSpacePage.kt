package com.github.woodsmarshes.web.pages

import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationTarget
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleAuthorDto
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleBookmark
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceArticleChoice
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceChange
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceChangeKind
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceEntry
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceManifest
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceMode
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceReviewState
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceRole
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceStatus
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceSummary
import com.github.woodsmarshes.chat.core.contract.dto.article.breadcrumb
import com.github.woodsmarshes.chat.core.contract.dto.article.changes
import com.github.woodsmarshes.chat.core.contract.dto.article.chapterCount
import com.github.woodsmarshes.chat.core.contract.dto.article.chapterNumbers
import com.github.woodsmarshes.chat.core.contract.dto.article.insertEntry
import com.github.woodsmarshes.chat.core.contract.dto.article.moveEntry
import com.github.woodsmarshes.chat.core.contract.dto.article.moveEntryTo
import com.github.woodsmarshes.chat.core.contract.dto.article.outline
import com.github.woodsmarshes.chat.core.contract.dto.article.volumeChapterCounts
import com.github.woodsmarshes.chat.core.contract.dto.article.volumeCount
import com.github.woodsmarshes.chat.core.contract.dto.article.withEntry
import com.github.woodsmarshes.chat.core.data.repository.ArticleAnnotationRepository
import com.github.woodsmarshes.chat.core.data.repository.ArticleSpaceRepository
import com.github.woodsmarshes.chat.core.data.repository.SpaceErrorScope
import com.github.woodsmarshes.chat.core.data.repository.SpaceRequestError
import com.github.woodsmarshes.chat.core.data.repository.SpaceScreenState
import com.github.woodsmarshes.chat.core.data.repository.SpaceScreenStateHolder
import com.github.woodsmarshes.web.Router
import com.github.woodsmarshes.web.components.ArticleContentRenderer
import com.github.woodsmarshes.web.koinInject
import com.github.woodsmarshes.web.state.useCurrentContext
import com.github.woodsmarshes.web.wrapper.tiptap.articleText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import react.ChildrenBuilder
import react.FC
import react.Key
import react.Props
import react.dom.html.ReactHTML.a
import react.dom.html.ReactHTML.button
import react.dom.html.ReactHTML.div
import react.dom.html.ReactHTML.h1
import react.dom.html.ReactHTML.h2
import react.dom.html.ReactHTML.h3
import react.dom.html.ReactHTML.input
import react.dom.html.ReactHTML.label
import react.dom.html.ReactHTML.option
import react.dom.html.ReactHTML.p
import react.dom.html.ReactHTML.select
import react.dom.html.ReactHTML.span
import react.dom.html.ReactHTML.textarea
import react.useEffect
import react.useRef
import react.useState
import web.cssom.ClassName
import web.html.InputType
import web.html.checkbox
import kotlin.time.Instant
import kotlin.uuid.Uuid

private enum class HomeTab { BOOKS, DISCOVER, BOOKMARKS }

private enum class WorkspaceTab { DIRECTORY, PREVIEW, PUBLISH, MEMBERS }

private enum class DiscoverKind { ALL, BOOKS, ARTICLES }

private sealed interface WorkspaceDialog {
    data class VolumeEdit(
        val entry: SpaceEntry?,
        val beforeId: Uuid? = null,
        val afterId: Uuid? = null,
        val parentId: Uuid? = null,
    ) : WorkspaceDialog

    data class DeleteVolume(
        val entry: SpaceEntry,
    ) : WorkspaceDialog

    data class RemoveChapter(
        val entry: SpaceEntry,
    ) : WorkspaceDialog

    data class PickChapter(
        val parentId: Uuid?,
        val beforeId: Uuid? = null,
        val afterId: Uuid? = null,
    ) : WorkspaceDialog

    data class EditChapter(
        val entry: SpaceEntry,
    ) : WorkspaceDialog

    data class Version(
        val entry: SpaceEntry,
    ) : WorkspaceDialog

    data class MoveChapter(
        val entry: SpaceEntry,
    ) : WorkspaceDialog
}

private sealed interface DirectoryRow {
    data object Unnumbered : DirectoryRow

    data class Volume(
        val entry: SpaceEntry,
        val hasChildren: Boolean,
        val depth: Int,
    ) : DirectoryRow

    data class EmptyVolume(
        val entry: SpaceEntry,
        val depth: Int,
    ) : DirectoryRow

    data class Chapter(
        val entry: SpaceEntry,
        val depth: Int,
    ) : DirectoryRow
}

private sealed interface TocRow {
    data object Unnumbered : TocRow

    data class Volume(
        val entry: SpaceEntry,
        val childCount: Int,
        val depth: Int,
    ) : TocRow

    data class Chapter(
        val entry: SpaceEntry,
        val depth: Int,
    ) : TocRow
}

private fun indentStyle(
    depth: Int,
    perLevel: Int = 16,
): react.CSSProperties? {
    if (depth <= 0) return null
    val style = js("({})")
    style.paddingLeft = "${depth * perLevel}px"
    return style.unsafeCast<react.CSSProperties>()
}

private fun personName(
    displayName: String?,
    username: String,
): String = displayName?.takeIf(String::isNotBlank) ?: username

private fun authorName(author: ArticleAuthorDto?): String? = author?.let { personName(it.displayName, it.username) }

private fun bookInitial(title: String): String = title.trim().firstOrNull()?.toString() ?: "?"

private fun formatSpaceInstant(instant: Instant): String =
    try {
        val dt = instant.toLocalDateTime(TimeZone.currentSystemDefault())

        fun Int.two() = toString().padStart(2, '0')
        "${dt.year}-${dt.month.number.two()}-${dt.day.two()} ${dt.hour.two()}:${dt.minute.two()}"
    } catch (_: Exception) {
        ""
    }

private fun chapterPrefix(number: Int): String = articleText("Chapter {n}").replace("{n}", number.toString())

private fun chapterProgress(
    index: Int,
    total: Int,
): String =
    articleText("Chapter {index} of {total}")
        .replace("{index}", index.toString())
        .replace("{total}", total.toString())

private fun volumeAndChapterCount(
    volumes: Int,
    chapters: Int,
): String =
    articleText("{volumes} volumes · {chapters} chapters")
        .replace("{volumes}", volumes.toString())
        .replace("{chapters}", chapters.toString())

private fun totalChapters(count: Int): String = articleText("Total {n} chapters").replace("{n}", count.toString())

private fun volumeChapters(count: Int): String = articleText("{n} chapters").replace("{n}", count.toString())

private fun authorLine(name: String): String = articleText("By author · {author}").replace("{author}", name)

private fun moveChapterTitle(label: String): String = articleText("Move chapter {label}").replace("{label}", label)

private fun statusLabel(status: SpaceStatus): String =
    when (status) {
        SpaceStatus.DRAFT -> articleText("Draft")
        SpaceStatus.IN_REVIEW -> articleText("In review")
        SpaceStatus.CHANGES_REQUESTED -> articleText("Changes requested")
        SpaceStatus.APPROVED -> articleText("Approved")
        SpaceStatus.PUBLISHED -> articleText("Published")
        SpaceStatus.UPDATED -> articleText("Updated")
    }

private fun statusTone(status: SpaceStatus): String =
    when (status) {
        SpaceStatus.DRAFT -> "is-neutral"
        SpaceStatus.IN_REVIEW -> "is-warning"
        SpaceStatus.CHANGES_REQUESTED -> "is-danger"
        SpaceStatus.APPROVED -> "is-success"
        SpaceStatus.PUBLISHED -> "is-success"
        SpaceStatus.UPDATED -> "is-accent"
    }

private fun visibilityLabel(
    isPublic: Boolean,
    discoverable: Boolean,
): String =
    when {
        !isPublic -> articleText("Private")
        discoverable -> articleText("Public and discoverable")
        else -> articleText("Public")
    }

private fun roleLabel(role: SpaceRole?): String =
    when (role) {
        SpaceRole.OWNER -> articleText("Owner")
        SpaceRole.EDITOR -> articleText("Editor")
        SpaceRole.REVIEWER -> articleText("Reviewer")
        SpaceRole.READER -> articleText("Reader")
        null -> "—"
    }

private fun reviewStateLabel(state: SpaceReviewState): String =
    when (state) {
        SpaceReviewState.PENDING -> articleText("Pending")
        SpaceReviewState.APPROVED -> articleText("Approved")
        SpaceReviewState.CHANGES_REQUESTED -> articleText("Changes requested")
        SpaceReviewState.PUBLISHED -> articleText("Published")
    }

private fun versionLabel(choice: SpaceArticleChoice): String {
    val time = choice.createdAt?.let { formatSpaceInstant(it).takeIf(String::isNotBlank) }
    val base = if (time != null) "${articleText("Saved at")} $time" else articleText("Version time unknown")
    return if (choice.published) {
        articleText("{base} · {version}")
            .replace("{base}", base)
            .replace("{version}", articleText("Published version"))
    } else {
        base
    }
}

private fun changeLabel(change: SpaceChange): String =
    when (change.kind) {
        SpaceChangeKind.TITLE -> {
            articleText("Title changed: {before} → {after}")
                .replace("{before}", change.before ?: "—")
                .replace("{after}", change.after ?: change.label)
        }

        SpaceChangeKind.DESCRIPTION -> {
            articleText("Description changed: {after}")
                .replace("{after}", change.after?.ifBlank { "—" } ?: "—")
        }

        SpaceChangeKind.VISIBILITY -> {
            articleText(if (change.after == "true") "Now public" else "Now private")
        }

        SpaceChangeKind.DISCOVERABLE -> {
            articleText(if (change.after == "true") "Added to the article feed" else "Removed from the article feed")
        }

        SpaceChangeKind.ADDED -> {
            articleText("Added: {label}").replace("{label}", change.label)
        }

        SpaceChangeKind.REMOVED -> {
            articleText("Removed: {label}").replace("{label}", change.label)
        }

        SpaceChangeKind.RENAMED -> {
            articleText("Renamed: {before} → {after}")
                .replace("{before}", change.before ?: "—")
                .replace("{after}", change.after ?: change.label)
        }

        SpaceChangeKind.MOVED -> {
            articleText("Moved: {label}").replace("{label}", change.label)
        }

        SpaceChangeKind.VERSION -> {
            articleText("Version changed: {label}").replace("{label}", change.label)
        }

        SpaceChangeKind.TAGS -> {
            articleText("Tags changed: {tags}").replace("{tags}", change.after?.ifEmpty { "—" } ?: "—")
        }

        SpaceChangeKind.NUMBERING -> {
            if (change.after == "true") {
                articleText("Numbering enabled: {label}").replace("{label}", change.label)
            } else {
                articleText("Numbering disabled: {label}").replace("{label}", change.label)
            }
        }
    }

private fun canMoveEntry(
    manifest: SpaceManifest,
    id: Uuid,
    offset: Int,
): Boolean {
    val entry = manifest.entries.firstOrNull { it.id == id } ?: return false
    val siblings = manifest.entries.filter { it.parentId == entry.parentId }
    val index = siblings.indexOfFirst { it.id == id }
    return index >= 0 && siblings.getOrNull(index + offset) != null
}

private fun directoryRows(
    draft: SpaceManifest,
    collapsed: Set<Uuid>,
): List<DirectoryRow> {
    val outline = draft.outline()
    val hasVolumes = outline.any { it.second.articleId == null }
    val children = draft.entries.filter { it.parentId != null }.groupBy { it.parentId }
    return buildList {
        var unnumberedAdded = false
        outline.forEach { (depth, entry) ->
            val ancestors = draft.breadcrumb(entry.id).dropLast(1)
            if (ancestors.any { it.id in collapsed }) return@forEach
            if (entry.articleId == null) {
                val kids = children[entry.id].orEmpty()
                add(DirectoryRow.Volume(entry, kids.isNotEmpty(), depth))
                if (entry.id !in collapsed && kids.isEmpty()) add(DirectoryRow.EmptyVolume(entry, depth))
            } else {
                if (hasVolumes && depth == 0 && !unnumberedAdded) {
                    unnumberedAdded = true
                    add(DirectoryRow.Unnumbered)
                }
                add(DirectoryRow.Chapter(entry, depth))
            }
        }
    }
}

private fun tocRows(
    manifest: SpaceManifest,
    collapsed: Set<Uuid>,
): List<TocRow> {
    val outline = manifest.outline()
    val hasVolumes = outline.any { it.second.articleId == null }
    val chapterCounts = manifest.volumeChapterCounts()
    return buildList {
        var unnumberedAdded = false
        outline.forEach { (depth, entry) ->
            val ancestors = manifest.breadcrumb(entry.id).dropLast(1)
            if (ancestors.any { it.id in collapsed }) return@forEach
            if (entry.articleId == null) {
                val childCount = chapterCounts[entry.id] ?: 0
                add(TocRow.Volume(entry, childCount, depth))
            } else {
                if (hasVolumes && depth == 0 && !unnumberedAdded) {
                    unnumberedAdded = true
                    add(TocRow.Unnumbered)
                }
                add(TocRow.Chapter(entry, depth))
            }
        }
    }
}

private fun ChildrenBuilder.spaceBadge(
    text: String,
    tone: String = "is-neutral",
) {
    span {
        className = ClassName("space-badge $tone")
        +text
    }
}

private fun ChildrenBuilder.spaceCover(
    title: String,
    sizeClass: String = "is-sm",
) {
    div {
        className = ClassName("space-cover $sizeClass")
        span { +bookInitial(title) }
    }
}

private fun ChildrenBuilder.spaceNotice(
    message: String,
    tone: String = "is-warning",
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
) {
    div {
        className = ClassName("space-notice $tone")
        span {
            className = ClassName("space-notice-text")
            +message
        }
        if (actionLabel != null && onAction != null) {
            val runAction = onAction
            button {
                className = ClassName("space-notice-action")
                onClick = { runAction() }
                +actionLabel
            }
        }
        if (onDismiss != null) {
            val dismiss = onDismiss
            button {
                className = ClassName("space-notice-dismiss")
                onClick = { dismiss() }
                +articleText("Close")
            }
        }
    }
}

private fun ChildrenBuilder.spaceEmpty(
    title: String,
    body: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    div {
        className = ClassName("space-empty")
        h2 { +title }
        p { +body }
        if (actionLabel != null && onAction != null) {
            val runAction = onAction
            button {
                className = ClassName("btn btn-primary")
                onClick = { runAction() }
                +actionLabel
            }
        }
    }
}

private fun ChildrenBuilder.spaceLoading() {
    div {
        className = ClassName("loading-container")
        div { className = ClassName("loading-spinner") }
    }
}

private external interface PromptDialogProps : Props {
    var title: String
    var label: String
    var confirmLabel: String
    var initialValue: String
    var busy: Boolean
    var allowEmpty: Boolean
    var errorText: String?
    var onConfirm: (String) -> Unit
    var onDismiss: () -> Unit
}

private val SpacePromptDialog =
    FC<PromptDialogProps> { props ->
        var inputText by useState(props.initialValue)
        val trimmed = inputText.trim()
        val invalid = !props.allowEmpty && trimmed.isEmpty()
        div {
            className = ClassName("space-modal-backdrop")
            div {
                className = ClassName("space-modal")
                h2 { +props.title }
                label {
                    className = ClassName("space-field")
                    span { +props.label }
                    input {
                        className = ClassName("space-input")
                        value = inputText
                        placeholder = props.label
                        disabled = props.busy
                        autoFocus = true
                        onChange = { inputText = it.target.value }
                    }
                }
                if (!props.errorText.isNullOrBlank()) {
                    p {
                        className = ClassName("space-form-error")
                        +props.errorText.orEmpty()
                    }
                }
                div {
                    className = ClassName("space-modal-actions")
                    button {
                        className = ClassName("btn")
                        disabled = props.busy
                        onClick = { props.onDismiss() }
                        +articleText("Cancel")
                    }
                    button {
                        className = ClassName("btn btn-primary")
                        disabled = props.busy || invalid
                        onClick = { props.onConfirm(trimmed) }
                        +props.confirmLabel
                    }
                }
            }
        }
    }

private external interface ConfirmDialogProps : Props {
    var title: String
    var message: String
    var confirmLabel: String
    var busy: Boolean
    var errorText: String?
    var onConfirm: () -> Unit
    var onDismiss: () -> Unit
}

private val SpaceConfirmDialog =
    FC<ConfirmDialogProps> { props ->
        div {
            className = ClassName("space-modal-backdrop")
            div {
                className = ClassName("space-modal")
                h2 { +props.title }
                p {
                    className = ClassName("space-modal-message")
                    +props.message
                }
                if (!props.errorText.isNullOrBlank()) {
                    p {
                        className = ClassName("space-form-error")
                        +props.errorText.orEmpty()
                    }
                }
                div {
                    className = ClassName("space-modal-actions")
                    button {
                        className = ClassName("btn")
                        disabled = props.busy
                        onClick = { props.onDismiss() }
                        +articleText("Cancel")
                    }
                    button {
                        className = ClassName("btn btn-danger")
                        disabled = props.busy
                        onClick = { props.onConfirm() }
                        +props.confirmLabel
                    }
                }
            }
        }
    }

private external interface ChapterEditDialogProps : Props {
    var entry: SpaceEntry
    var busy: Boolean
    var onSave: (String, List<String>) -> Unit
    var onDismiss: () -> Unit
}

private val SpaceChapterEditDialog =
    FC<ChapterEditDialogProps> { props ->
        var chapterLabel by useState(props.entry.label)
        var chapterTags by useState(props.entry.tags.joinToString())
        val trimmed = chapterLabel.trim()
        div {
            className = ClassName("space-modal-backdrop")
            div {
                className = ClassName("space-modal")
                h2 { +articleText("Edit chapter") }
                p {
                    className = ClassName("space-modal-message")
                    +articleText("Chapter editor summary")
                }
                label {
                    className = ClassName("space-field")
                    span { +articleText("Chapter name") }
                    input {
                        className = ClassName("space-input")
                        value = chapterLabel
                        disabled = props.busy
                        placeholder = articleText("Chapter name")
                        onChange = { chapterLabel = it.target.value }
                    }
                }
                if (chapterLabel.isNotEmpty() && trimmed.isEmpty()) {
                    p {
                        className = ClassName("space-form-error")
                        +articleText("Chapter name required")
                    }
                }
                label {
                    className = ClassName("space-field")
                    span { +articleText("Tags (comma separated)") }
                    input {
                        className = ClassName("space-input")
                        value = chapterTags
                        disabled = props.busy
                        placeholder = articleText("Tags (comma separated)")
                        onChange = { chapterTags = it.target.value }
                    }
                }
                div {
                    className = ClassName("space-modal-actions")
                    button {
                        className = ClassName("btn")
                        disabled = props.busy
                        onClick = { props.onDismiss() }
                        +articleText("Cancel")
                    }
                    button {
                        className = ClassName("btn btn-primary")
                        disabled = props.busy || trimmed.isEmpty()
                        onClick = {
                            props.onSave(
                                trimmed,
                                chapterTags.split(',', '，').map(String::trim).filter(String::isNotEmpty),
                            )
                        }
                        +articleText("Apply")
                    }
                }
            }
        }
    }

private external interface PickChapterDialogProps : Props {
    var draft: SpaceManifest
    var choices: List<SpaceArticleChoice>
    var onSelect: (SpaceArticleChoice) -> Unit
    var onDismiss: () -> Unit
}

private val SpacePickChapterDialog =
    FC<PickChapterDialogProps> { props ->
        var query by useState("")
        val alreadyAdded =
            props.draft.entries
                .mapNotNull { it.articleId }
                .toSet()
        val seen = mutableSetOf<Uuid>()
        val articles =
            props.choices.filter { choice ->
                seen.add(choice.articleId) &&
                    (query.isBlank() || choice.title.contains(query.trim(), ignoreCase = true))
            }
        div {
            className = ClassName("space-modal-backdrop")
            div {
                className = ClassName("space-modal")
                h2 { +articleText("Add chapter") }
                p {
                    className = ClassName("space-modal-message")
                    +articleText("Choose an article as a chapter. The latest saved version is used by default.")
                }
                input {
                    className = ClassName("space-input")
                    value = query
                    placeholder = articleText("Search articles")
                    onChange = { query = it.target.value }
                }
                if (articles.isEmpty()) {
                    p {
                        className = ClassName("space-muted")
                        +articleText("No available articles yet. Write and save a version first.")
                    }
                } else {
                    div {
                        className = ClassName("space-pick-list")
                        articles.forEach { choice ->
                            val added = choice.articleId in alreadyAdded
                            button {
                                this.key = Key(choice.articleId.toString())
                                className = ClassName(if (added) "space-pick-row is-disabled" else "space-pick-row")
                                disabled = added
                                onClick = { props.onSelect(choice) }
                                span {
                                    className = ClassName("space-pick-title")
                                    +choice.title
                                }
                                span {
                                    className = ClassName("space-pick-subtitle")
                                    +(
                                        if (added) {
                                            articleText("Already added")
                                        } else {
                                            choice.createdAt?.let { "${articleText("Saved at")} ${formatSpaceInstant(it)}" }
                                                ?: articleText("Version time unknown")
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
                div {
                    className = ClassName("space-modal-actions")
                    button {
                        className = ClassName("btn")
                        onClick = { props.onDismiss() }
                        +articleText("Cancel")
                    }
                }
            }
        }
    }

private external interface VersionDialogProps : Props {
    var entry: SpaceEntry
    var versions: List<SpaceArticleChoice>
    var onSelect: (SpaceArticleChoice) -> Unit
    var onDismiss: () -> Unit
}

private val SpaceVersionDialog =
    FC<VersionDialogProps> { props ->
        div {
            className = ClassName("space-modal-backdrop")
            div {
                className = ClassName("space-modal")
                h2 { +articleText("Change version") }
                p {
                    className = ClassName("space-modal-message")
                    +articleText("Choose the article version this chapter should reference.")
                }
                if (props.versions.isEmpty()) {
                    p {
                        className = ClassName("space-muted")
                        +articleText("No versions available.")
                    }
                } else {
                    div {
                        className = ClassName("space-pick-list")
                        props.versions.forEach { choice ->
                            button {
                                this.key = Key(choice.revisionId.toString())
                                className =
                                    ClassName(
                                        if (choice.revisionId == props.entry.revisionId) {
                                            "space-pick-row is-selected"
                                        } else {
                                            "space-pick-row"
                                        },
                                    )
                                onClick = { props.onSelect(choice) }
                                span {
                                    className = ClassName("space-pick-title")
                                    +choice.title
                                }
                                span {
                                    className = ClassName("space-pick-subtitle")
                                    +versionLabel(choice)
                                }
                            }
                        }
                    }
                }
                div {
                    className = ClassName("space-modal-actions")
                    button {
                        className = ClassName("btn")
                        onClick = { props.onDismiss() }
                        +articleText("Cancel")
                    }
                }
            }
        }
    }

private external interface MoveDialogProps : Props {
    var entry: SpaceEntry
    var draft: SpaceManifest
    var onMove: (Uuid?) -> Unit
    var onDismiss: () -> Unit
}

private val SpaceMoveDialog =
    FC<MoveDialogProps> { props ->
        val volumeCounts = props.draft.volumeChapterCounts()
        val volumes =
            props.draft
                .outline()
                .filter { (_, item) -> item.articleId == null }
                .map { (depth, item) -> item to depth }
        val currentParent = props.entry.parentId
        div {
            className = ClassName("space-modal-backdrop")
            div {
                className = ClassName("space-modal")
                h2 { +articleText("Move chapter") }
                p {
                    className = ClassName("space-modal-message")
                    +moveChapterTitle(props.entry.label)
                }
                div {
                    className = ClassName("space-pick-list")
                    button {
                        className =
                            ClassName(
                                if (currentParent == null) "space-pick-row is-selected" else "space-pick-row",
                            )
                        disabled = currentParent == null
                        onClick = { props.onMove(null) }
                        span {
                            className = ClassName("space-pick-title")
                            +articleText("Move to root")
                        }
                    }
                    volumes.forEach { (volume, depth) ->
                        val count = volumeCounts[volume.id] ?: 0
                        val isCurrentParent = currentParent == volume.id
                        button {
                            this.key = Key(volume.id.toString())
                            className =
                                ClassName(
                                    if (isCurrentParent) "space-pick-row is-selected" else "space-pick-row",
                                )
                            disabled = isCurrentParent
                            style = indentStyle(depth, 12)
                            onClick = {
                                if (!isCurrentParent) props.onMove(volume.id)
                            }
                            span {
                                className = ClassName("space-pick-title")
                                +volume.label.ifBlank { articleText("Untitled volume") }
                            }
                            span {
                                className = ClassName("space-pick-subtitle")
                                +volumeChapters(count)
                            }
                        }
                    }
                }
                div {
                    className = ClassName("space-modal-actions")
                    button {
                        className = ClassName("btn")
                        onClick = { props.onDismiss() }
                        +articleText("Cancel")
                    }
                }
            }
        }
    }

val ArticleSpacePage =
    FC<Props> {
        val session = useCurrentContext()
        val url = Router.currentPath().substringBefore('?')
        val parts = url.split('/').filter(String::isNotEmpty)
        val id = parts.getOrNull(1)?.let(Uuid::parseOrNull)
        val mode = if (url == "/feed") SpaceMode.FEED else SpaceMode.fromWire(parts.getOrNull(2) ?: "list")
        val entry = parts.getOrNull(3)?.let(Uuid::parseOrNull)
        val revision = (parts.getOrNull(4) ?: Router.currentPath().substringAfter("?release=", "")).let(Uuid::parseOrNull)
        val repository = koinInject<ArticleSpaceRepository>()
        val bookmarksRepository = koinInject<ArticleAnnotationRepository>()
        val sessionKey = "${session.generation}|${session.isLoggedIn}"
        val spaceScope = id?.let { "space:$it" } ?: "home"
        val routeKey = "${Router.currentPath()}|$sessionKey"
        val caches = useRef<Pair<String, MutableMap<String, SpaceScreenStateHolder>>>()
        val cache =
            caches.current?.takeIf { it.first == sessionKey }?.second
                ?: mutableMapOf<String, SpaceScreenStateHolder>().also { caches.current = sessionKey to it }
        val controller = cache.getOrPut(spaceScope) { SpaceScreenStateHolder(repository) }
        var copiedState by useState<Pair<SpaceScreenStateHolder, SpaceScreenState>?>(null)
        val state = copiedState?.takeIf { it.first === controller }?.second ?: controller.state.value
        val scope = useRef<CoroutineScope>()
        val isHome = mode == SpaceMode.FEED || id == null

        var homeTab by useState(if (mode == SpaceMode.FEED) HomeTab.DISCOVER else HomeTab.BOOKS)
        var discoverQuery by useState("")
        var discoverKind by useState(DiscoverKind.ALL)
        var creating by useState(false)
        var deletingBook by useState<SpaceSummary?>(null)
        var tagsArticle by useState<Uuid?>(null)
        var tagsText by useState("")
        var bookmarks by useState<Pair<Long, List<ArticleBookmark>>?>(null)
        var bookmarksError by useState(false)
        var bookmarksLoading by useState(false)
        var bookmarksReload by useState(0)

        var workspaceTab by useState<WorkspaceTab?>(null)
        var selectedEntryId by useState<Uuid?>(null)
        var workspaceDialog by useState<WorkspaceDialog?>(null)
        var collapsedVolumes by useState<Set<Uuid>>(emptySet())
        var previewCollapsed by useState<Set<Uuid>>(emptySet())
        var memberUsername by useState("")
        var memberRole by useState<SpaceRole>(SpaceRole.EDITOR)
        var readCollapsed by useState<Set<Uuid>>(emptySet())

        fun run(action: suspend () -> Unit) {
            scope.current?.launch { action() }
        }

        fun link(
            space: Uuid,
            section: SpaceMode,
            item: Uuid? = null,
            release: Uuid? = null,
        ): String =
            "/spaces/$space/${section.name.lowercase()}" +
                if (item != null) {
                    "/$item" + (release?.let { "/$it" } ?: "")
                } else {
                    release?.let { "?release=$it" }.orEmpty()
                }

        useEffect(routeKey, session.initialized) {
            if (!session.initialized) return@useEffect
            scope.current = this
            homeTab = if (mode == SpaceMode.FEED) HomeTab.DISCOVER else HomeTab.BOOKS
            discoverQuery = ""
            discoverKind = DiscoverKind.ALL
            creating = false
            deletingBook = null
            tagsArticle = null
            tagsText = ""
            workspaceTab = null
            selectedEntryId = null
            workspaceDialog = null
            collapsedVolumes = emptySet()
            previewCollapsed = emptySet()
            memberUsername = ""
            memberRole = SpaceRole.EDITOR
            readCollapsed = emptySet()
            launch { controller.state.collect { copiedState = controller to it } }
            when {
                mode == SpaceMode.FEED || id == null -> {
                    controller.list(session.isLoggedIn)
                    controller.feed(controller.state.value.filter)
                }

                mode == SpaceMode.MANAGE && session.isLoggedIn && id != null -> {
                    controller.manage(id)
                }

                mode.reads && id != null -> {
                    controller.read(id, entry, revision, mode.restricted)
                }
            }
        }

        useEffect(
            isHome,
            homeTab,
            session.initialized,
            session.isLoggedIn,
            session.generation,
            bookmarksReload,
        ) {
            if (!session.initialized || !session.isLoggedIn || homeTab != HomeTab.BOOKMARKS || !isHome) {
                bookmarks = null
                bookmarksError = false
                bookmarksLoading = false
                return@useEffect
            }
            bookmarks = null
            bookmarksError = false
            bookmarksLoading = true
            try {
                bookmarks = session.generation to bookmarksRepository.bookmarks()
                bookmarksError = false
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                bookmarksError = true
            } finally {
                bookmarksLoading = false
            }
        }

        val workspace = state.workspace
        val draft = state.draft
        val workspaceEditable = draft != null
        val workspaceTabs =
            buildList {
                if (workspaceEditable) add(WorkspaceTab.DIRECTORY)
                add(WorkspaceTab.PREVIEW)
                add(WorkspaceTab.PUBLISH)
                if (workspace?.role == SpaceRole.OWNER) add(WorkspaceTab.MEMBERS)
            }
        val activeWorkspaceTab =
            workspaceTabs.firstOrNull { it == workspaceTab }
                ?: if (workspaceEditable) WorkspaceTab.DIRECTORY else WorkspaceTab.PUBLISH
        val workspaceBusy =
            state.isPending(SpaceRequestError.OpenWorkspace) ||
                state.isPending(SpaceRequestError.SaveDirectory) ||
                state.isPending(SpaceRequestError.SubmitDirectory) ||
                state.isPending(SpaceRequestError.ReviewChanged) ||
                state.isPending(SpaceRequestError.PublishSpace) ||
                state.isPending(SpaceRequestError.UpdateMember)
        val previewTabActive =
            mode == SpaceMode.MANAGE &&
                workspace != null &&
                workspace.role != SpaceRole.READER &&
                activeWorkspaceTab == WorkspaceTab.DIRECTORY
        val selectedChapter = draft?.entries?.firstOrNull { it.id == selectedEntryId && it.articleId != null }
        val savedSelected =
            selectedChapter?.let { selected ->
                workspace?.draft?.entries?.firstOrNull {
                    it.id == selected.id &&
                        it.articleId == selected.articleId &&
                        it.revisionId == selected.revisionId
                }
            }
        useEffect(
            mode,
            id,
            activeWorkspaceTab,
            previewTabActive,
            selectedChapter?.id,
            selectedChapter?.revisionId,
            savedSelected != null,
            session.isLoggedIn,
            session.generation,
        ) {
            if (mode != SpaceMode.MANAGE || !previewTabActive) {
                controller.clearDraftChapter()
                controller.clearError(SpaceErrorScope.Chapter)
                return@useEffect
            }
            val spaceId = id
            if (spaceId == null) {
                controller.clearDraftChapter()
                controller.clearError(SpaceErrorScope.Chapter)
                return@useEffect
            }
            val chapterToLoad = selectedChapter
            if (chapterToLoad == null) {
                controller.clearDraftChapter()
                controller.clearError(SpaceErrorScope.Chapter)
                return@useEffect
            }
            if (savedSelected != null) {
                controller.loadDraftChapter(spaceId, chapterToLoad.id)
            } else {
                controller.clearDraftChapter()
                controller.clearError(SpaceErrorScope.Chapter)
            }
        }

        div {
            className = ClassName("layout-main space-page")

            if (!session.initialized) {
                spaceLoading()
            } else {
                when {
                    isHome -> {
                        h1 { +articleText("Spaces") }
                        div {
                            className = ClassName("space-tabs")
                            listOf(
                                HomeTab.BOOKS to articleText("My books"),
                                HomeTab.DISCOVER to articleText("Discover"),
                                HomeTab.BOOKMARKS to articleText("Bookmarks"),
                            ).forEach { (tab, label) ->
                                button {
                                    this.key = Key(tab.name)
                                    className = ClassName(if (homeTab == tab) "space-tab is-active" else "space-tab")
                                    onClick = { homeTab = tab }
                                    +label
                                }
                            }
                        }

                        when (homeTab) {
                            HomeTab.BOOKS -> {
                                if (!session.isLoggedIn) {
                                    spaceEmpty(
                                        title = articleText("My books"),
                                        body = articleText("Log in to view the books you created or joined."),
                                        actionLabel = articleText("Login"),
                                        onAction = { Router.navigate("/login") },
                                    )
                                } else {
                                    val owned = state.mySpaces.filter { it.role == null || it.role == SpaceRole.OWNER }
                                    val participated =
                                        state.mySpaces.filter { it.role != null && it.role != SpaceRole.OWNER }
                                    val libraryError = state.errorFor(SpaceErrorScope.Library)
                                    when {
                                        state.isPending(SpaceRequestError.LoadSpaces) &&
                                            state.mySpaces.isEmpty() &&
                                            libraryError == null -> {
                                            spaceLoading()
                                        }

                                        libraryError == SpaceRequestError.LoadSpaces && state.mySpaces.isEmpty() -> {
                                            spaceEmpty(
                                                title = articleText("LoadSpaces"),
                                                body = articleText(SpaceRequestError.LoadSpaces.name),
                                                actionLabel = articleText("Retry"),
                                                onAction = {
                                                    run {
                                                        controller.list(session.isLoggedIn)
                                                        controller.feed(state.filter)
                                                    }
                                                },
                                            )
                                        }

                                        else -> {
                                            if (state.mySpaces.isEmpty()) {
                                                spaceEmpty(
                                                    title = articleText("No books yet"),
                                                    body =
                                                        articleText(
                                                            "New book, organize articles into volumes. Keep it private or publish it for readers.",
                                                        ),
                                                    actionLabel = articleText("New book"),
                                                    onAction = {
                                                        controller.clearError(SpaceErrorScope.Library)
                                                        creating = true
                                                    },
                                                )
                                            } else {
                                                div {
                                                    className = ClassName("space-section-head")
                                                    span {
                                                        className = ClassName("space-section-title")
                                                        +articleText("My books")
                                                    }
                                                    button {
                                                        className = ClassName("btn btn-primary btn-sm")
                                                        onClick = {
                                                            controller.clearError(SpaceErrorScope.Library)
                                                            creating = true
                                                        }
                                                        +articleText("New book")
                                                    }
                                                }
                                                val err = state.errorFor(SpaceErrorScope.Library)
                                                if (err != null) {
                                                    spaceNotice(
                                                        message = articleText(err.name),
                                                        tone = "is-error",
                                                        onDismiss = { controller.clearError(SpaceErrorScope.Library) },
                                                    )
                                                }
                                            }
                                            if (owned.isNotEmpty()) {
                                                div {
                                                    className = ClassName("space-book-grid")
                                                    owned.forEach { book ->
                                                        div {
                                                            this.key = Key("owned-${book.id}")
                                                            className = ClassName("space-book-card")
                                                            a {
                                                                className = ClassName("space-book-card-link")
                                                                href = "#" + link(book.id, SpaceMode.MANAGE)
                                                                spaceCover(book.title, "is-sm")
                                                                div {
                                                                    className = ClassName("space-book-info")
                                                                    span {
                                                                        className = ClassName("space-book-card-title")
                                                                        +book.title.ifBlank { articleText("Untitled book") }
                                                                    }
                                                                    if (book.description.isNotBlank()) {
                                                                        p {
                                                                            className = ClassName("space-book-desc")
                                                                            +book.description
                                                                        }
                                                                    }
                                                                    div {
                                                                        className = ClassName("space-book-badges")
                                                                        spaceBadge(statusLabel(book.status), statusTone(book.status))
                                                                        spaceBadge(
                                                                            visibilityLabel(book.isPublic, book.discoverable),
                                                                            if (book.isPublic) "is-accent" else "is-neutral",
                                                                        )
                                                                    }
                                                                    val updated =
                                                                        book.updatedAt
                                                                            ?.let { formatSpaceInstant(it).takeIf(String::isNotBlank) }
                                                                    p {
                                                                        className = ClassName("space-book-meta")
                                                                        val meta =
                                                                            volumeAndChapterCount(
                                                                                book.volumeCount,
                                                                                book.chapterCount,
                                                                            )
                                                                        +(
                                                                            if (updated != null) {
                                                                                articleText("{summary} · {updated}")
                                                                                    .replace("{summary}", meta)
                                                                                    .replace("{updated}", updated)
                                                                            } else {
                                                                                meta
                                                                            }
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                            if (book.role == SpaceRole.OWNER) {
                                                                div {
                                                                    className = ClassName("space-book-card-actions")
                                                                    button {
                                                                        className =
                                                                            ClassName("btn btn-sm space-mini-btn is-danger")
                                                                        onClick = {
                                                                            controller.clearError(SpaceErrorScope.Library)
                                                                            deletingBook = book
                                                                        }
                                                                        +articleText("Delete book")
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                            if (participated.isNotEmpty()) {
                                                h2 {
                                                    className = ClassName("space-subhead")
                                                    +articleText("Participated books")
                                                }
                                                div {
                                                    className = ClassName("space-book-grid")
                                                    participated.forEach { book ->
                                                        val targetMode =
                                                            when (book.role) {
                                                                SpaceRole.READER -> SpaceMode.RESTRICTED
                                                                SpaceRole.REVIEWER, SpaceRole.EDITOR -> SpaceMode.MANAGE
                                                                else -> SpaceMode.PUBLIC
                                                            }
                                                        div {
                                                            this.key = Key("member-${book.id}")
                                                            className = ClassName("space-book-card")
                                                            a {
                                                                className = ClassName("space-book-card-link")
                                                                href = "#" + link(book.id, targetMode)
                                                                spaceCover(book.title, "is-sm")
                                                                div {
                                                                    className = ClassName("space-book-info")
                                                                    div {
                                                                        className = ClassName("space-book-title-row")
                                                                        span {
                                                                            className =
                                                                                ClassName("space-book-card-title")
                                                                            +book.title.ifBlank {
                                                                                articleText("Untitled book")
                                                                            }
                                                                        }
                                                                        spaceBadge(
                                                                            roleLabel(book.role),
                                                                            "is-accent",
                                                                        )
                                                                    }
                                                                    if (book.description.isNotBlank()) {
                                                                        p {
                                                                            className = ClassName("space-book-desc")
                                                                            +book.description
                                                                        }
                                                                    }
                                                                    div {
                                                                        className = ClassName("space-book-badges")
                                                                        spaceBadge(statusLabel(book.status), statusTone(book.status))
                                                                        spaceBadge(
                                                                            visibilityLabel(book.isPublic, book.discoverable),
                                                                            if (book.isPublic) "is-accent" else "is-neutral",
                                                                        )
                                                                    }
                                                                    val updated =
                                                                        book.updatedAt
                                                                            ?.let { formatSpaceInstant(it).takeIf(String::isNotBlank) }
                                                                    p {
                                                                        className = ClassName("space-book-meta")
                                                                        val meta =
                                                                            volumeAndChapterCount(
                                                                                book.volumeCount,
                                                                                book.chapterCount,
                                                                            )
                                                                        +(
                                                                            if (updated != null) {
                                                                                articleText("{summary} · {updated}")
                                                                                    .replace("{summary}", meta)
                                                                                    .replace("{updated}", updated)
                                                                            } else {
                                                                                meta
                                                                            }
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            HomeTab.DISCOVER -> {
                                val selectedTag = state.filter
                                val tags =
                                    (listOfNotNull(selectedTag) + state.feed.flatMap { it.tags })
                                        .distinct()
                                        .take(16)
                                val trimmedQuery = discoverQuery.trim()
                                val books =
                                    if (discoverKind != DiscoverKind.ARTICLES && selectedTag == null) {
                                        state.publicSpaces.filter { book ->
                                            trimmedQuery.isEmpty() ||
                                                book.title.contains(trimmedQuery, ignoreCase = true) ||
                                                book.description.contains(trimmedQuery, ignoreCase = true) ||
                                                book.owner?.let {
                                                    it.username.contains(trimmedQuery, ignoreCase = true) ||
                                                        it.displayName.orEmpty().contains(trimmedQuery, ignoreCase = true)
                                                } == true
                                        }
                                    } else {
                                        emptyList()
                                    }
                                val articles =
                                    if (discoverKind != DiscoverKind.BOOKS) {
                                        state.feed.filter { item ->
                                            trimmedQuery.isEmpty() ||
                                                item.title.contains(trimmedQuery, ignoreCase = true) ||
                                                item.author.username.contains(trimmedQuery, ignoreCase = true) ||
                                                item.author.displayName
                                                    .orEmpty()
                                                    .contains(trimmedQuery, ignoreCase = true) ||
                                                item.tags.any { it.contains(trimmedQuery, ignoreCase = true) }
                                        }
                                    } else {
                                        emptyList()
                                    }
                                val discoverError = state.errorFor(SpaceErrorScope.Discover)
                                val loadingInitial =
                                    state.isPending(SpaceRequestError.LoadFeed) &&
                                        state.publicSpaces.isEmpty() &&
                                        state.feed.isEmpty() &&
                                        discoverError == null
                                val filtered =
                                    trimmedQuery.isNotEmpty() || selectedTag != null || discoverKind != DiscoverKind.ALL
                                val emptyResult =
                                    !loadingInitial &&
                                        !state.isPending(SpaceRequestError.LoadFeed) &&
                                        discoverError == null &&
                                        books.isEmpty() &&
                                        articles.isEmpty()

                                div {
                                    className = ClassName("space-discover-controls")
                                    input {
                                        className = ClassName("space-input")
                                        value = discoverQuery
                                        placeholder = articleText("Search books, articles or authors")
                                        onChange = { discoverQuery = it.target.value }
                                    }
                                    div {
                                        className = ClassName("space-chip-row")
                                        listOf(
                                            DiscoverKind.ALL to "All",
                                            DiscoverKind.BOOKS to "Books",
                                            DiscoverKind.ARTICLES to "Articles",
                                        ).forEach { (kind, textKey) ->
                                            button {
                                                this.key = Key(kind.name)
                                                className =
                                                    ClassName(
                                                        if (discoverKind == kind) "space-chip is-active" else "space-chip",
                                                    )
                                                onClick = { discoverKind = kind }
                                                +articleText(textKey)
                                            }
                                        }
                                    }
                                    if (tags.isNotEmpty()) {
                                        div {
                                            className = ClassName("space-chip-row")
                                            tags.forEach { tagName ->
                                                button {
                                                    this.key = Key("tag-$tagName")
                                                    className =
                                                        ClassName(
                                                            if (tagName == selectedTag) {
                                                                "space-chip is-active"
                                                            } else {
                                                                "space-chip"
                                                            },
                                                        )
                                                    onClick = {
                                                        if (tagName == selectedTag) {
                                                            run { controller.feed(null) }
                                                        } else {
                                                            discoverKind = DiscoverKind.ARTICLES
                                                            run { controller.feed(tagName) }
                                                        }
                                                    }
                                                    +"#$tagName"
                                                }
                                            }
                                            if (selectedTag != null) {
                                                button {
                                                    className = ClassName("space-chip space-chip-clear")
                                                    onClick = { run { controller.feed(null) } }
                                                    +articleText("Clear tag filter")
                                                }
                                            }
                                        }
                                    }
                                }
                                if (discoverError != null) {
                                    spaceNotice(
                                        message = articleText(discoverError.name),
                                        tone = "is-error",
                                        actionLabel = articleText("Retry"),
                                        onAction = {
                                            run {
                                                controller.list(session.isLoggedIn)
                                                controller.feed(state.filter)
                                            }
                                        },
                                        onDismiss = { controller.clearError(SpaceErrorScope.Discover) },
                                    )
                                }
                                when {
                                    loadingInitial -> {
                                        spaceLoading()
                                    }

                                    emptyResult -> {
                                        if (filtered) {
                                            spaceEmpty(
                                                title = articleText("No results"),
                                                body = articleText("No matching articles"),
                                                actionLabel = articleText("Clear filters"),
                                                onAction = {
                                                    discoverQuery = ""
                                                    discoverKind = DiscoverKind.ALL
                                                    if (selectedTag != null) run { controller.feed(null) }
                                                },
                                            )
                                        } else {
                                            spaceEmpty(
                                                title = articleText("No discoverable content yet"),
                                                body =
                                                    articleText(
                                                        "Public books or articles appear here after publishing and turning on discover.",
                                                    ),
                                            )
                                        }
                                    }

                                    else -> {
                                        if (books.isNotEmpty()) {
                                            div {
                                                className = ClassName("space-section-head")
                                                span {
                                                    className = ClassName("space-section-title")
                                                    +articleText("Books")
                                                }
                                                span {
                                                    className = ClassName("space-section-count")
                                                    +books.size.toString()
                                                }
                                            }
                                            div {
                                                className = ClassName("space-book-grid")
                                                books.forEach { book ->
                                                    div {
                                                        this.key = Key("public-book-${book.id}")
                                                        className = ClassName("space-book-card")
                                                        a {
                                                            className = ClassName("space-book-card-link")
                                                            href = "#" + link(book.id, SpaceMode.PUBLIC)
                                                            spaceCover(book.title, "is-sm")
                                                            div {
                                                                className = ClassName("space-book-info")
                                                                span {
                                                                    className = ClassName("space-book-card-title")
                                                                    +book.title.ifBlank { articleText("Untitled book") }
                                                                }
                                                                authorName(book.owner)?.let { owner ->
                                                                    p {
                                                                        className = ClassName("space-book-author")
                                                                        +owner
                                                                    }
                                                                }
                                                                if (book.description.isNotBlank()) {
                                                                    p {
                                                                        className = ClassName("space-book-desc")
                                                                        +book.description
                                                                    }
                                                                }
                                                                p {
                                                                    className = ClassName("space-book-meta")
                                                                    +volumeAndChapterCount(book.volumeCount, book.chapterCount)
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        if (articles.isNotEmpty()) {
                                            div {
                                                className = ClassName("space-section-head")
                                                span {
                                                    className = ClassName("space-section-title")
                                                    +articleText("Articles")
                                                }
                                                span {
                                                    className = ClassName("space-section-count")
                                                    +articles.size.toString()
                                                }
                                            }
                                            div {
                                                className = ClassName("space-article-list")
                                                articles.forEach { item ->
                                                    div {
                                                        this.key = Key("feed-${item.id}")
                                                        className = ClassName("space-article-row")
                                                        val href =
                                                            item.spaceId?.let { space ->
                                                                "#" + link(space, SpaceMode.PUBLIC, item.entryId)
                                                            } ?: "#/articles/${item.id}"
                                                        a {
                                                            className = ClassName("space-article-title")
                                                            this.href = href
                                                            +item.title
                                                        }
                                                        div {
                                                            className = ClassName("space-article-meta")
                                                            span {
                                                                +personName(
                                                                    item.author.displayName,
                                                                    item.author.username,
                                                                )
                                                            }
                                                            span {
                                                                +articleText("· {time}")
                                                                    .replace("{time}", formatSpaceInstant(item.publishedAt))
                                                            }
                                                        }
                                                        if (
                                                            item.tags.isNotEmpty() ||
                                                            (item.spaceId == null && session.user?.id == item.author.id)
                                                        ) {
                                                            div {
                                                                className = ClassName("space-tag-line")
                                                                item.tags.forEach { tagName ->
                                                                    button {
                                                                        this.key = Key("tag-$tagName")
                                                                        className = ClassName("space-tag-button")
                                                                        onClick = {
                                                                            discoverKind = DiscoverKind.ARTICLES
                                                                            run { controller.feed(tagName) }
                                                                        }
                                                                        +"#$tagName"
                                                                    }
                                                                }
                                                                if (
                                                                    item.spaceId == null &&
                                                                    session.user?.id == item.author.id
                                                                ) {
                                                                    button {
                                                                        className =
                                                                            ClassName("space-tag-button space-tag-edit")
                                                                        onClick = {
                                                                            run {
                                                                                controller.clearError(SpaceErrorScope.Discover)
                                                                                controller.getTags(item.id)?.let { list ->
                                                                                    tagsText = list.joinToString()
                                                                                    tagsArticle = item.id
                                                                                }
                                                                            }
                                                                        }
                                                                        +articleText("Tags")
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        if (
                                            state.cursor != null &&
                                            discoverKind != DiscoverKind.BOOKS &&
                                            selectedTag == null
                                        ) {
                                            button {
                                                className = ClassName("btn space-load-more")
                                                disabled = state.isPending(SpaceRequestError.LoadFeed)
                                                onClick = { run { controller.feed(state.filter, true) } }
                                                +articleText("More")
                                            }
                                        }
                                    }
                                }
                            }

                            HomeTab.BOOKMARKS -> {
                                if (!session.isLoggedIn) {
                                    spaceEmpty(
                                        title = articleText("Bookmarks"),
                                        body = articleText("Log in to view bookmarks."),
                                        actionLabel = articleText("Login"),
                                        onAction = { Router.navigate("/login") },
                                    )
                                } else {
                                    val loaded = bookmarks?.takeIf { it.first == session.generation }?.second
                                    when {
                                        bookmarksLoading || (loaded == null && !bookmarksError) -> {
                                            spaceLoading()
                                        }

                                        bookmarksError -> {
                                            spaceEmpty(
                                                title = articleText("Could not load bookmarks."),
                                                body = articleText("Could not load bookmarks."),
                                                actionLabel = articleText("Retry"),
                                                onAction = { bookmarksReload++ },
                                            )
                                        }

                                        loaded.isNullOrEmpty() -> {
                                            spaceEmpty(
                                                title = articleText("No bookmarks title"),
                                                body = articleText("Bookmarks empty body"),
                                                actionLabel = articleText("Go to discover"),
                                                onAction = { homeTab = HomeTab.DISCOVER },
                                            )
                                        }

                                        else -> {
                                            val savedList = loaded.orEmpty()
                                            div {
                                                className = ClassName("space-bookmark-list")
                                                savedList.forEach { bookmark ->
                                                    val spaceId = bookmark.spaceId
                                                    val href =
                                                        if (spaceId != null) {
                                                            "#" + link(spaceId, SpaceMode.PUBLIC, bookmark.entryId)
                                                        } else {
                                                            "#/articles/${bookmark.id}"
                                                        }
                                                    a {
                                                        this.key =
                                                            Key("bookmark-${spaceId ?: "article"}-${bookmark.entryId ?: ""}-${bookmark.id}")
                                                        className = ClassName("space-bookmark-card")
                                                        this.href = href
                                                        div {
                                                            className = ClassName("space-bookmark-head")
                                                            spaceBadge(
                                                                if (spaceId != null) {
                                                                    articleText("Chapter")
                                                                } else {
                                                                    articleText("Article")
                                                                },
                                                                if (spaceId != null) "is-accent" else "is-neutral",
                                                            )
                                                            bookmark.spaceTitle
                                                                ?.takeIf { it.isNotBlank() }
                                                                ?.let { spaceTitle ->
                                                                    span {
                                                                        className = ClassName("space-bookmark-book")
                                                                        +articleText("“{title}”").replace("{title}", spaceTitle)
                                                                    }
                                                                }
                                                        }
                                                        span {
                                                            className = ClassName("space-bookmark-title")
                                                            +bookmark.title
                                                        }
                                                        bookmark.authorName
                                                            ?.takeIf { it.isNotBlank() }
                                                            ?.let { author ->
                                                                span {
                                                                    className = ClassName("space-bookmark-author")
                                                                    +author
                                                                }
                                                            }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    mode == SpaceMode.MANAGE -> {
                        val spaceId = id
                        if (spaceId == null) {
                            spaceEmpty(
                                title = articleText("Unavailable"),
                                body = articleText(SpaceRequestError.Unavailable.name),
                            )
                        } else if (!session.isLoggedIn) {
                            spaceEmpty(
                                title = articleText("Sign in to manage this book"),
                                body = articleText("Log in to open the workspace"),
                                actionLabel = articleText("Login"),
                                onAction = { Router.navigate("/login") },
                            )
                        } else {
                            val ws = workspace
                            if (ws == null) {
                                val manageError = state.errorFor(SpaceErrorScope.Workspace)
                                if (manageError != null) {
                                    spaceEmpty(
                                        title = articleText("OpenWorkspace"),
                                        body = articleText(manageError.name),
                                        actionLabel = articleText("Retry"),
                                        onAction = { run { controller.manage(spaceId) } },
                                    )
                                } else {
                                    spaceLoading()
                                }
                            } else if (ws.role == SpaceRole.READER) {
                                val published = ws.published
                                spaceEmpty(
                                    title = published?.manifest?.title ?: articleText("Spaces"),
                                    body = articleText("No edit permission"),
                                    actionLabel = if (published != null) articleText("Read published space") else null,
                                    onAction =
                                        if (published != null) {
                                            { Router.navigate(link(spaceId, SpaceMode.RESTRICTED)) }
                                        } else {
                                            null
                                        },
                                )
                            } else {
                                val dirty = draft != null && draft != ws.draft
                                val published = ws.published
                                val review = ws.review
                                val shownReview = review?.takeIf { it.state != SpaceReviewState.PUBLISHED }
                                val workspaceTitle =
                                    draft?.title?.takeIf { it.isNotBlank() }
                                        ?: published?.manifest?.title
                                        ?: review?.manifest?.title
                                        ?: draft?.title
                                        ?: articleText("Spaces")

                                div {
                                    className = ClassName("space-workspace-header")
                                    a {
                                        className = ClassName("space-back-link")
                                        href = "#/spaces"
                                        +"← ${articleText("Spaces")}"
                                    }
                                    h1 { +workspaceTitle }
                                }
                                div {
                                    className = ClassName("space-tabs")
                                    workspaceTabs.forEach { tab ->
                                        val tabLabel =
                                            when (tab) {
                                                WorkspaceTab.DIRECTORY -> articleText("Directory")
                                                WorkspaceTab.PREVIEW -> articleText("Preview")
                                                WorkspaceTab.PUBLISH -> articleText("Publish")
                                                WorkspaceTab.MEMBERS -> articleText("Members")
                                            }
                                        button {
                                            this.key = Key(tab.name)
                                            className =
                                                ClassName(if (activeWorkspaceTab == tab) "space-tab is-active" else "space-tab")
                                            onClick = { workspaceTab = tab }
                                            +tabLabel
                                        }
                                    }
                                }
                                val manageNotice = state.errorFor(SpaceErrorScope.Workspace)
                                if (manageNotice != null) {
                                    spaceNotice(
                                        message = articleText(manageNotice.name),
                                        tone = "is-error",
                                        onDismiss = { controller.clearError(SpaceErrorScope.Workspace) },
                                    )
                                }

                                when (activeWorkspaceTab) {
                                    WorkspaceTab.DIRECTORY -> {
                                        if (draft != null) {
                                            val manifestDraft = draft
                                            val canAddArticles = ws.role == SpaceRole.OWNER
                                            val numbers = manifestDraft.chapterNumbers()
                                            val volumeCount = manifestDraft.volumeCount()
                                            val chapterCount = manifestDraft.chapterCount()
                                            val volumeCounts = manifestDraft.volumeChapterCounts()
                                            div {
                                                className = ClassName("space-toolbar")
                                                div {
                                                    className = ClassName("space-toolbar-main")
                                                    span {
                                                        className = ClassName("space-toolbar-count")
                                                        +(
                                                            if (volumeCount > 0) {
                                                                volumeAndChapterCount(volumeCount, chapterCount)
                                                            } else {
                                                                totalChapters(chapterCount)
                                                            }
                                                        )
                                                    }
                                                    if (dirty) {
                                                        spaceBadge(articleText("Unsaved changes"), "is-warning")
                                                    }
                                                }
                                                div {
                                                    className = ClassName("space-toolbar-actions")
                                                    button {
                                                        className =
                                                            ClassName(if (dirty) "btn btn-primary btn-sm" else "btn btn-sm")
                                                        disabled = !dirty || workspaceBusy
                                                        onClick = { run { controller.save(spaceId) } }
                                                        +articleText("Save")
                                                    }
                                                    if (canAddArticles) {
                                                        button {
                                                            className = ClassName("btn btn-primary btn-sm")
                                                            onClick = {
                                                                controller.clearError(SpaceErrorScope.Workspace)
                                                                workspaceDialog =
                                                                    WorkspaceDialog.PickChapter(parentId = null)
                                                            }
                                                            +articleText("Add chapter")
                                                        }
                                                    }
                                                    button {
                                                        className = ClassName("btn btn-sm")
                                                        onClick = {
                                                            controller.clearError(SpaceErrorScope.Workspace)
                                                            workspaceDialog = WorkspaceDialog.VolumeEdit(entry = null)
                                                        }
                                                        +articleText("New volume")
                                                    }
                                                }
                                            }
                                            if (!canAddArticles) {
                                                spaceNotice(articleText("Editor cannot add"), "is-info")
                                            }
                                            if (manifestDraft.entries.isEmpty()) {
                                                spaceEmpty(
                                                    title = articleText("Directory empty title"),
                                                    body =
                                                        articleText(
                                                            if (canAddArticles) "Directory empty body" else "Editor cannot add",
                                                        ),
                                                )
                                            }
                                            val rows = directoryRows(manifestDraft, collapsedVolumes)
                                            div {
                                                className = ClassName("space-directory-layout")
                                                div {
                                                    className = ClassName("space-directory-pane space-card")
                                                    div {
                                                        className = ClassName("space-directory-list")
                                                        rows.forEach { row ->
                                                            when (row) {
                                                                DirectoryRow.Unnumbered -> {
                                                                    div {
                                                                        className = ClassName("space-toc-unnumbered")
                                                                        +articleText("Unnumbered")
                                                                    }
                                                                }

                                                                is DirectoryRow.Volume -> {
                                                                    val volume = row.entry
                                                                    val childCount = volumeCounts[volume.id] ?: 0
                                                                    div {
                                                                        this.key = Key("volume-${volume.id}")
                                                                        className =
                                                                            ClassName("space-entry-row space-volume-row")
                                                                        style = indentStyle(row.depth)
                                                                        div {
                                                                            className = ClassName("space-entry-main")
                                                                            button {
                                                                                className = ClassName("space-collapse-btn")
                                                                                onClick = {
                                                                                    collapsedVolumes =
                                                                                        if (volume.id in collapsedVolumes) {
                                                                                            collapsedVolumes - volume.id
                                                                                        } else {
                                                                                            collapsedVolumes + volume.id
                                                                                        }
                                                                                }
                                                                                span {
                                                                                    className = ClassName("space-toc-chevron")
                                                                                    +(if (volume.id in collapsedVolumes) "▸" else "▾")
                                                                                }
                                                                                span {
                                                                                    +volume.label.ifBlank {
                                                                                        articleText("Untitled volume")
                                                                                    }
                                                                                }
                                                                            }
                                                                            if (!volume.numbered) {
                                                                                spaceBadge(articleText("Not numbered"), "is-neutral")
                                                                            }
                                                                            span {
                                                                                className = ClassName("space-muted space-volume-meta")
                                                                                +volumeChapters(childCount)
                                                                            }
                                                                        }
                                                                        div {
                                                                            className = ClassName("space-row-actions")
                                                                            if (canAddArticles) {
                                                                                button {
                                                                                    className =
                                                                                        ClassName("btn btn-sm space-mini-btn")
                                                                                    onClick = {
                                                                                        controller.clearError(SpaceErrorScope.Workspace)
                                                                                        collapsedVolumes =
                                                                                            collapsedVolumes - volume.id
                                                                                        workspaceDialog =
                                                                                            WorkspaceDialog.PickChapter(
                                                                                                parentId = volume.id,
                                                                                            )
                                                                                    }
                                                                                    +articleText("Add chapter to volume")
                                                                                }
                                                                            }
                                                                            button {
                                                                                className =
                                                                                    ClassName("btn btn-sm space-mini-btn")
                                                                                onClick = {
                                                                                    controller.clearError(SpaceErrorScope.Workspace)
                                                                                    workspaceDialog =
                                                                                        WorkspaceDialog.VolumeEdit(entry = volume)
                                                                                }
                                                                                +articleText("Rename volume")
                                                                            }
                                                                            button {
                                                                                className =
                                                                                    ClassName("btn btn-sm space-mini-btn")
                                                                                onClick = {
                                                                                    controller.clearError(SpaceErrorScope.Workspace)
                                                                                    workspaceDialog =
                                                                                        WorkspaceDialog.VolumeEdit(
                                                                                            entry = null,
                                                                                            beforeId = volume.id,
                                                                                            parentId = volume.parentId,
                                                                                        )
                                                                                }
                                                                                +articleText("Insert volume above")
                                                                            }
                                                                            button {
                                                                                className =
                                                                                    ClassName("btn btn-sm space-mini-btn")
                                                                                onClick = {
                                                                                    controller.clearError(SpaceErrorScope.Workspace)
                                                                                    workspaceDialog =
                                                                                        WorkspaceDialog.VolumeEdit(
                                                                                            entry = null,
                                                                                            afterId = volume.id,
                                                                                            parentId = volume.parentId,
                                                                                        )
                                                                                }
                                                                                +articleText("Insert volume below")
                                                                            }
                                                                            button {
                                                                                className =
                                                                                    ClassName("btn btn-sm space-mini-btn")
                                                                                disabled =
                                                                                    !canMoveEntry(manifestDraft, volume.id, -1)
                                                                                onClick = {
                                                                                    controller.change(
                                                                                        manifestDraft.moveEntry(volume.id, -1),
                                                                                    )
                                                                                }
                                                                                +articleText("Up")
                                                                            }
                                                                            button {
                                                                                className =
                                                                                    ClassName("btn btn-sm space-mini-btn")
                                                                                disabled =
                                                                                    !canMoveEntry(manifestDraft, volume.id, 1)
                                                                                onClick = {
                                                                                    controller.change(
                                                                                        manifestDraft.moveEntry(volume.id, 1),
                                                                                    )
                                                                                }
                                                                                +articleText("Down")
                                                                            }
                                                                            button {
                                                                                className =
                                                                                    ClassName("btn btn-sm space-mini-btn")
                                                                                onClick = {
                                                                                    controller.change(
                                                                                        manifestDraft.withEntry(
                                                                                            volume.copy(
                                                                                                numbered = !volume.numbered,
                                                                                            ),
                                                                                        ),
                                                                                    )
                                                                                }
                                                                                +(
                                                                                    if (volume.numbered) {
                                                                                        articleText("Not numbered")
                                                                                    } else {
                                                                                        articleText("Numbered")
                                                                                    }
                                                                                )
                                                                            }
                                                                            button {
                                                                                className =
                                                                                    ClassName(
                                                                                        "btn btn-sm space-mini-btn is-danger",
                                                                                    )
                                                                                disabled = row.hasChildren
                                                                                title =
                                                                                    if (row.hasChildren) {
                                                                                        articleText("Delete volume nonempty hint")
                                                                                    } else {
                                                                                        null
                                                                                    }
                                                                                onClick = {
                                                                                    controller.clearError(SpaceErrorScope.Workspace)
                                                                                    workspaceDialog =
                                                                                        WorkspaceDialog.DeleteVolume(volume)
                                                                                }
                                                                                +articleText("Delete volume")
                                                                            }
                                                                        }
                                                                    }
                                                                }

                                                                is DirectoryRow.EmptyVolume -> {
                                                                    div {
                                                                        this.key = Key("empty-volume-${row.entry.id}")
                                                                        className = ClassName("space-empty-volume")
                                                                        style = indentStyle(row.depth + 1)
                                                                        span { +articleText("Volume empty") }
                                                                        if (canAddArticles) {
                                                                            button {
                                                                                className =
                                                                                    ClassName("btn btn-sm space-mini-btn")
                                                                                onClick = {
                                                                                    controller.clearError(SpaceErrorScope.Workspace)
                                                                                    workspaceDialog =
                                                                                        WorkspaceDialog.PickChapter(
                                                                                            parentId = row.entry.id,
                                                                                        )
                                                                                }
                                                                                +articleText("Add chapter")
                                                                            }
                                                                        }
                                                                    }
                                                                }

                                                                is DirectoryRow.Chapter -> {
                                                                    val chapterEntry = row.entry
                                                                    val chapterNumber = numbers[chapterEntry.id]
                                                                    val selected = selectedEntryId == chapterEntry.id
                                                                    val canMoveChapter =
                                                                        chapterEntry.parentId != null ||
                                                                            manifestDraft.entries.any {
                                                                                it.articleId == null && it.id != chapterEntry.parentId
                                                                            }
                                                                    div {
                                                                        this.key = Key("chapter-${chapterEntry.id}")
                                                                        className =
                                                                            ClassName(
                                                                                "space-entry-row space-chapter-row" +
                                                                                    (if (selected) " is-selected" else ""),
                                                                            )
                                                                        style = indentStyle(row.depth)
                                                                        div {
                                                                            className = ClassName("space-entry-main")
                                                                            span {
                                                                                className =
                                                                                    ClassName("space-chapter-number")
                                                                                +(chapterNumber?.let { chapterPrefix(it) } ?: "—")
                                                                            }
                                                                            button {
                                                                                className = ClassName("space-chapter-label")
                                                                                onClick = {
                                                                                    selectedEntryId = chapterEntry.id
                                                                                }
                                                                                +chapterEntry.label.ifBlank {
                                                                                    articleText("Untitled chapter")
                                                                                }
                                                                            }
                                                                            if (!chapterEntry.numbered) {
                                                                                spaceBadge(articleText("Not numbered"), "is-neutral")
                                                                            }
                                                                        }
                                                                        div {
                                                                            className = ClassName("space-row-actions")
                                                                            button {
                                                                                className =
                                                                                    ClassName("btn btn-sm space-mini-btn")
                                                                                onClick = {
                                                                                    controller.clearError(SpaceErrorScope.Workspace)
                                                                                    workspaceDialog =
                                                                                        WorkspaceDialog.EditChapter(chapterEntry)
                                                                                }
                                                                                +articleText("Edit")
                                                                            }
                                                                            button {
                                                                                className =
                                                                                    ClassName("btn btn-sm space-mini-btn")
                                                                                onClick = {
                                                                                    controller.clearError(SpaceErrorScope.Workspace)
                                                                                    workspaceDialog =
                                                                                        WorkspaceDialog.Version(chapterEntry)
                                                                                }
                                                                                +articleText("Change version")
                                                                            }
                                                                            button {
                                                                                className =
                                                                                    ClassName("btn btn-sm space-mini-btn")
                                                                                disabled = !canMoveChapter
                                                                                onClick = {
                                                                                    controller.clearError(SpaceErrorScope.Workspace)
                                                                                    workspaceDialog =
                                                                                        WorkspaceDialog.MoveChapter(
                                                                                            chapterEntry,
                                                                                        )
                                                                                }
                                                                                +articleText("Move to…")
                                                                            }
                                                                            if (canAddArticles) {
                                                                                button {
                                                                                    className =
                                                                                        ClassName(
                                                                                            "btn btn-sm space-mini-btn",
                                                                                        )
                                                                                    onClick = {
                                                                                        controller.clearError(SpaceErrorScope.Workspace)
                                                                                        workspaceDialog =
                                                                                            WorkspaceDialog.PickChapter(
                                                                                                parentId =
                                                                                                    chapterEntry.parentId,
                                                                                                beforeId = chapterEntry.id,
                                                                                            )
                                                                                    }
                                                                                    +articleText("Insert chapter above")
                                                                                }
                                                                                button {
                                                                                    className =
                                                                                        ClassName(
                                                                                            "btn btn-sm space-mini-btn",
                                                                                        )
                                                                                    onClick = {
                                                                                        controller.clearError(SpaceErrorScope.Workspace)
                                                                                        workspaceDialog =
                                                                                            WorkspaceDialog.PickChapter(
                                                                                                parentId =
                                                                                                    chapterEntry.parentId,
                                                                                                afterId = chapterEntry.id,
                                                                                            )
                                                                                    }
                                                                                    +articleText("Insert chapter below")
                                                                                }
                                                                            }
                                                                            button {
                                                                                className =
                                                                                    ClassName("btn btn-sm space-mini-btn")
                                                                                disabled =
                                                                                    !canMoveEntry(
                                                                                        manifestDraft,
                                                                                        chapterEntry.id,
                                                                                        -1,
                                                                                    )
                                                                                onClick = {
                                                                                    controller.change(
                                                                                        manifestDraft.moveEntry(
                                                                                            chapterEntry.id,
                                                                                            -1,
                                                                                        ),
                                                                                    )
                                                                                }
                                                                                +articleText("Up")
                                                                            }
                                                                            button {
                                                                                className =
                                                                                    ClassName("btn btn-sm space-mini-btn")
                                                                                disabled =
                                                                                    !canMoveEntry(
                                                                                        manifestDraft,
                                                                                        chapterEntry.id,
                                                                                        1,
                                                                                    )
                                                                                onClick = {
                                                                                    controller.change(
                                                                                        manifestDraft.moveEntry(
                                                                                            chapterEntry.id,
                                                                                            1,
                                                                                        ),
                                                                                    )
                                                                                }
                                                                                +articleText("Down")
                                                                            }
                                                                            button {
                                                                                className =
                                                                                    ClassName("btn btn-sm space-mini-btn")
                                                                                onClick = {
                                                                                    controller.change(
                                                                                        manifestDraft.withEntry(
                                                                                            chapterEntry.copy(
                                                                                                numbered =
                                                                                                    !chapterEntry.numbered,
                                                                                            ),
                                                                                        ),
                                                                                    )
                                                                                }
                                                                                +(
                                                                                    if (chapterEntry.numbered) {
                                                                                        articleText("Not numbered")
                                                                                    } else {
                                                                                        articleText("Numbered")
                                                                                    }
                                                                                )
                                                                            }
                                                                            button {
                                                                                className =
                                                                                    ClassName(
                                                                                        "btn btn-sm space-mini-btn is-danger",
                                                                                    )
                                                                                onClick = {
                                                                                    controller.clearError(SpaceErrorScope.Workspace)
                                                                                    workspaceDialog =
                                                                                        WorkspaceDialog.RemoveChapter(
                                                                                            chapterEntry,
                                                                                        )
                                                                                }
                                                                                +articleText("Remove from book")
                                                                            }
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                                div {
                                                    className = ClassName("space-directory-preview space-card")
                                                    val selected =
                                                        selectedEntryId?.let { selectedId ->
                                                            manifestDraft.entries.firstOrNull {
                                                                it.id == selectedId && it.articleId != null
                                                            }
                                                        }
                                                    if (selected == null) {
                                                        h2 {
                                                            className = ClassName("space-card-title")
                                                            +articleText("Chapter preview")
                                                        }
                                                        p {
                                                            className = ClassName("space-muted")
                                                            +articleText("Select a chapter to preview")
                                                        }
                                                    } else {
                                                        val previewNumber = numbers[selected.id]
                                                        val savedEntry =
                                                            ws.draft?.entries?.firstOrNull {
                                                                it.id == selected.id &&
                                                                    it.articleId == selected.articleId &&
                                                                    it.revisionId == selected.revisionId
                                                            }
                                                        val preview =
                                                            state.draftChapter?.takeIf {
                                                                it.entry.id == selected.id &&
                                                                    it.entry.revisionId == selected.revisionId
                                                            }
                                                        val source =
                                                            state.choices.firstOrNull {
                                                                it.articleId == selected.articleId &&
                                                                    it.revisionId == selected.revisionId
                                                            }
                                                        div {
                                                            className = ClassName("space-preview-head")
                                                            spaceBadge(
                                                                previewNumber?.let { chapterPrefix(it) }
                                                                    ?: articleText("Unnumbered"),
                                                                if (previewNumber != null) {
                                                                    "is-accent"
                                                                } else {
                                                                    "is-neutral"
                                                                },
                                                            )
                                                            if (!selected.numbered) {
                                                                spaceBadge(
                                                                    articleText("Not numbered"),
                                                                    "is-neutral",
                                                                )
                                                            }
                                                        }
                                                        h2 {
                                                            className = ClassName("space-preview-title")
                                                            +selected.label.ifBlank {
                                                                articleText("Untitled chapter")
                                                            }
                                                        }
                                                        source?.let { choice ->
                                                            p {
                                                                className = ClassName("space-preview-source")
                                                                +articleText("{title} · {version}")
                                                                    .replace("{title}", choice.title)
                                                                    .replace("{version}", versionLabel(choice))
                                                            }
                                                        }
                                                        if (selected.tags.isNotEmpty()) {
                                                            p {
                                                                className = ClassName("space-preview-tags")
                                                                +selected.tags.joinToString("  ") { "#$it" }
                                                            }
                                                        }
                                                        if (savedEntry == null) {
                                                            spaceNotice(
                                                                articleText("Preview unsaved entry"),
                                                                "is-warning",
                                                            )
                                                        } else if (preview != null) {
                                                            div {
                                                                className =
                                                                    ClassName(
                                                                        "article-view space-preview-content",
                                                                    )
                                                                ArticleContentRenderer {
                                                                    content = preview.article.content
                                                                    annotationTarget = null
                                                                }
                                                            }
                                                        } else if (
                                                            state.errorFor(SpaceErrorScope.Chapter) == SpaceRequestError.LoadChapter
                                                        ) {
                                                            spaceNotice(
                                                                message = articleText("LoadChapter"),
                                                                tone = "is-error",
                                                                actionLabel = articleText("Retry"),
                                                                onAction = {
                                                                    run {
                                                                        controller.loadDraftChapter(
                                                                            spaceId,
                                                                            selected.id,
                                                                        )
                                                                    }
                                                                },
                                                            )
                                                            p {
                                                                className = ClassName("space-muted")
                                                                +articleText("LoadChapter body")
                                                            }
                                                        } else {
                                                            p {
                                                                className = ClassName("space-muted")
                                                                +articleText("Loading chapter…")
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    WorkspaceTab.PREVIEW -> {
                                        val manifest =
                                            draft ?: shownReview?.manifest ?: published?.manifest ?: review?.manifest
                                        if (manifest == null) {
                                            spaceEmpty(
                                                title = articleText("No book directory yet"),
                                                body = articleText("Directory empty body"),
                                            )
                                        } else {
                                            val previewAuthor = authorName(review?.author ?: published?.author)?.takeIf { it.isNotBlank() }
                                            val badgeText =
                                                when {
                                                    draft != null -> articleText("Draft preview badge")
                                                    shownReview != null -> articleText("Review version badge")
                                                    else -> articleText("Published version badge")
                                                }
                                            val badgeTone =
                                                when {
                                                    draft != null -> "is-neutral"
                                                    shownReview != null -> "is-warning"
                                                    else -> "is-success"
                                                }
                                            val outline = manifest.outline()
                                            val numbers = manifest.chapterNumbers()
                                            val chapters = outline.map { it.second }.filter { it.articleId != null }
                                            val volumeCount = manifest.volumeCount()
                                            val chapterCount = manifest.chapterCount()
                                            val previewActions =
                                                buildList {
                                                    if (draft == null && shownReview != null) {
                                                        add(
                                                            articleText("Preview this version") to
                                                                link(spaceId, SpaceMode.REVIEW, null, shownReview.id),
                                                        )
                                                    }
                                                    if (published != null) {
                                                        add(
                                                            articleText("Read published space") to
                                                                link(spaceId, SpaceMode.RESTRICTED),
                                                        )
                                                    }
                                                    if (draft != null && shownReview != null) {
                                                        add(
                                                            articleText("Preview this version") to
                                                                link(spaceId, SpaceMode.REVIEW, null, shownReview.id),
                                                        )
                                                    }
                                                }
                                            div {
                                                className = ClassName("space-book-page")
                                                div {
                                                    className = ClassName("space-book-hero")
                                                    spaceCover(manifest.title, "is-lg")
                                                    div {
                                                        className = ClassName("space-book-meta")
                                                        h2 {
                                                            className = ClassName("space-book-title")
                                                            +manifest.title.ifBlank {
                                                                articleText("Untitled book")
                                                            }
                                                        }
                                                        if (previewAuthor != null) {
                                                            p {
                                                                className = ClassName("space-book-author")
                                                                +authorLine(previewAuthor)
                                                            }
                                                        }
                                                        div {
                                                            className = ClassName("space-book-badges")
                                                            spaceBadge(badgeText, badgeTone)
                                                            span {
                                                                className = ClassName("space-book-count")
                                                                +(
                                                                    if (volumeCount > 0) {
                                                                        volumeAndChapterCount(
                                                                            volumeCount,
                                                                            chapterCount,
                                                                        )
                                                                    } else {
                                                                        totalChapters(chapterCount)
                                                                    }
                                                                )
                                                            }
                                                        }
                                                        if (manifest.description.isNotBlank()) {
                                                            p {
                                                                className = ClassName("space-book-desc")
                                                                +manifest.description
                                                            }
                                                        }
                                                        div {
                                                            className = ClassName("space-preview-actions")
                                                            spaceNotice(
                                                                articleText("Preview reading tip"),
                                                                "is-info",
                                                            )
                                                            previewActions.forEach { (actionLabel, actionHref) ->
                                                                a {
                                                                    this.key = Key(actionHref)
                                                                    className = ClassName("btn btn-sm")
                                                                    this.href = "#$actionHref"
                                                                    +actionLabel
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                                div {
                                                    className = ClassName("space-toc")
                                                    div {
                                                        className = ClassName("space-toc-head")
                                                        h2 { +articleText("Directory") }
                                                        if (chapterCount > 0) {
                                                            span {
                                                                className = ClassName("space-muted")
                                                                +totalChapters(chapterCount)
                                                            }
                                                        }
                                                    }
                                                    if (chapterCount == 0) {
                                                        spaceEmpty(
                                                            title = articleText("No chapters yet"),
                                                            body = articleText("No chapters yet body"),
                                                        )
                                                    } else {
                                                        tocRows(manifest, previewCollapsed).forEach { row ->
                                                            when (row) {
                                                                TocRow.Unnumbered -> {
                                                                    div {
                                                                        className =
                                                                            ClassName("space-toc-unnumbered")
                                                                        +articleText("Unnumbered")
                                                                    }
                                                                }

                                                                is TocRow.Volume -> {
                                                                    val collapsed =
                                                                        row.entry.id in previewCollapsed
                                                                    button {
                                                                        this.key =
                                                                            Key("preview-volume-${row.entry.id}")
                                                                        className = ClassName("space-toc-volume")
                                                                        style = indentStyle(row.depth)
                                                                        onClick = {
                                                                            previewCollapsed =
                                                                                if (collapsed) {
                                                                                    previewCollapsed - row.entry.id
                                                                                } else {
                                                                                    previewCollapsed + row.entry.id
                                                                                }
                                                                        }
                                                                        span {
                                                                            className = ClassName("space-toc-chevron")
                                                                            +(if (collapsed) "▸" else "▾")
                                                                        }
                                                                        span {
                                                                            className =
                                                                                ClassName("space-toc-volume-label")
                                                                            +row.entry.label.ifBlank {
                                                                                articleText("Untitled volume")
                                                                            }
                                                                        }
                                                                        if (!row.entry.numbered) {
                                                                            spaceBadge(
                                                                                articleText("Not numbered"),
                                                                                "is-neutral",
                                                                            )
                                                                        }
                                                                        span {
                                                                            className = ClassName("space-toc-count")
                                                                            +volumeChapters(row.childCount)
                                                                        }
                                                                    }
                                                                }

                                                                is TocRow.Chapter -> {
                                                                    val item = row.entry
                                                                    val chapterNumber = numbers[item.id]
                                                                    button {
                                                                        this.key = Key("preview-chapter-${item.id}")
                                                                        className = ClassName("space-toc-chapter")
                                                                        style = indentStyle(row.depth)
                                                                        onClick = {
                                                                            when {
                                                                                draft != null -> {
                                                                                    selectedEntryId = item.id
                                                                                    workspaceTab =
                                                                                        WorkspaceTab.DIRECTORY
                                                                                }

                                                                                shownReview != null -> {
                                                                                    Router.navigate(
                                                                                        link(
                                                                                            spaceId,
                                                                                            SpaceMode.REVIEW,
                                                                                            item.id,
                                                                                            shownReview.id,
                                                                                        ),
                                                                                    )
                                                                                }

                                                                                published != null -> {
                                                                                    Router.navigate(
                                                                                        link(
                                                                                            spaceId,
                                                                                            SpaceMode.RESTRICTED,
                                                                                            item.id,
                                                                                            published.id,
                                                                                        ),
                                                                                    )
                                                                                }

                                                                                else -> {}
                                                                            }
                                                                        }
                                                                        span {
                                                                            className = ClassName("space-toc-number")
                                                                            +(
                                                                                chapterNumber?.let { chapterPrefix(it) }
                                                                                    ?: "—"
                                                                            )
                                                                        }
                                                                        span {
                                                                            className = ClassName("space-toc-label")
                                                                            +item.label.ifBlank {
                                                                                articleText("Untitled chapter")
                                                                            }
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    WorkspaceTab.PUBLISH -> {
                                        val role = ws.role
                                        val owner = role == SpaceRole.OWNER
                                        val reviewStale = ws.reviewStale
                                        val activeReview = shownReview?.takeIf { !reviewStale }
                                        val hasUnpublished = ws.hasUnpublishedChanges || dirty
                                        val status =
                                            when {
                                                activeReview?.state == SpaceReviewState.PENDING -> {
                                                    SpaceStatus.IN_REVIEW
                                                }

                                                activeReview?.state == SpaceReviewState.CHANGES_REQUESTED -> {
                                                    SpaceStatus.CHANGES_REQUESTED
                                                }

                                                activeReview?.state == SpaceReviewState.APPROVED -> {
                                                    SpaceStatus.APPROVED
                                                }

                                                published != null &&
                                                    (draft == null || draft == published.manifest) &&
                                                    !dirty -> {
                                                    SpaceStatus.PUBLISHED
                                                }

                                                published != null -> {
                                                    SpaceStatus.UPDATED
                                                }

                                                else -> {
                                                    SpaceStatus.DRAFT
                                                }
                                            }
                                        val hintKey =
                                            when {
                                                reviewStale -> {
                                                    "Review stale notice"
                                                }

                                                activeReview?.state == SpaceReviewState.PENDING -> {
                                                    "Stage hint review"
                                                }

                                                activeReview?.state == SpaceReviewState.CHANGES_REQUESTED -> {
                                                    "Stage hint changes"
                                                }

                                                activeReview?.state == SpaceReviewState.APPROVED -> {
                                                    "Stage hint approved"
                                                }

                                                published != null &&
                                                    (draft == null || draft == published.manifest) &&
                                                    !dirty -> {
                                                    "Stage hint published"
                                                }

                                                published != null -> {
                                                    "Stage hint updated"
                                                }

                                                else -> {
                                                    "Stage hint draft"
                                                }
                                            }
                                        val canReview =
                                            activeReview?.state == SpaceReviewState.PENDING &&
                                                (
                                                    role == SpaceRole.REVIEWER ||
                                                        (
                                                            role == SpaceRole.OWNER &&
                                                                ws.members.none { it.role == SpaceRole.REVIEWER }
                                                        )
                                                )
                                        val canEdit = draft != null
                                        val currentDraft = draft
                                        val titleValid = currentDraft?.title?.isNotBlank() == true
                                        val canSubmit =
                                            canEdit &&
                                                titleValid &&
                                                activeReview?.state != SpaceReviewState.PENDING &&
                                                (
                                                    activeReview?.state == SpaceReviewState.CHANGES_REQUESTED ||
                                                        activeReview == null ||
                                                        (
                                                            activeReview?.state == SpaceReviewState.APPROVED &&
                                                                dirty
                                                        )
                                                ) &&
                                                (dirty || reviewStale || currentDraft != published?.manifest)
                                        val canPublish =
                                            owner &&
                                                activeReview?.state == SpaceReviewState.APPROVED &&
                                                !dirty &&
                                                !reviewStale
                                        val submitLabel =
                                            if (review != null || published != null) {
                                                articleText("Resubmit for review")
                                            } else {
                                                articleText("Save and submit for review")
                                            }
                                        div {
                                            className = ClassName("space-publish-stack")
                                            if (currentDraft != null) {
                                                div {
                                                    className = ClassName("space-card")
                                                    h2 {
                                                        className = ClassName("space-card-title")
                                                        +articleText("Book info")
                                                    }
                                                    div {
                                                        className = ClassName("space-book-info-form")
                                                        label {
                                                            className = ClassName("space-field")
                                                            span { +articleText("Book title") }
                                                            input {
                                                                className = ClassName("space-input")
                                                                value = currentDraft.title
                                                                disabled = workspaceBusy
                                                                placeholder = articleText("Book title")
                                                                onChange = {
                                                                    controller.change(
                                                                        currentDraft.copy(title = it.target.value),
                                                                    )
                                                                }
                                                            }
                                                        }
                                                        if (currentDraft.title.isBlank()) {
                                                            p {
                                                                className = ClassName("space-form-error")
                                                                +articleText("Fields required error")
                                                            }
                                                        }
                                                        label {
                                                            className = ClassName("space-field")
                                                            span { +articleText("Book description label") }
                                                            textarea {
                                                                className = ClassName("space-textarea")
                                                                value = currentDraft.description
                                                                rows = 3
                                                                disabled = workspaceBusy
                                                                placeholder =
                                                                    articleText("Book description placeholder")
                                                                onChange = {
                                                                    controller.change(
                                                                        currentDraft.copy(
                                                                            description = it.target.value,
                                                                        ),
                                                                    )
                                                                }
                                                            }
                                                        }
                                                        p {
                                                            className = ClassName("space-muted space-small")
                                                            +articleText("Book info updated unsaved")
                                                        }
                                                    }
                                                }
                                                if (owner) {
                                                    div {
                                                        className = ClassName("space-card")
                                                        h2 {
                                                            className = ClassName("space-card-title")
                                                            +articleText("Publish visibility")
                                                        }
                                                        label {
                                                            className = ClassName("space-switch")
                                                            input {
                                                                type = InputType.checkbox
                                                                checked = currentDraft.isPublic
                                                                disabled = workspaceBusy
                                                                onChange = {
                                                                    val nextPublic = it.target.checked
                                                                    controller.change(
                                                                        currentDraft.copy(
                                                                            isPublic = nextPublic,
                                                                            discoverable =
                                                                                if (nextPublic) {
                                                                                    currentDraft.discoverable
                                                                                } else {
                                                                                    false
                                                                                },
                                                                        ),
                                                                    )
                                                                }
                                                            }
                                                            span {
                                                                className = ClassName("space-switch-text")
                                                                span {
                                                                    className = ClassName("space-switch-title")
                                                                    +(
                                                                        if (currentDraft.isPublic) {
                                                                            articleText("Public")
                                                                        } else {
                                                                            articleText("Private")
                                                                        }
                                                                    )
                                                                }
                                                                span {
                                                                    className = ClassName("space-switch-hint")
                                                                    +(
                                                                        if (currentDraft.isPublic) {
                                                                            articleText("Visibility hint public")
                                                                        } else {
                                                                            articleText("Visibility hint private")
                                                                        }
                                                                    )
                                                                }
                                                            }
                                                        }
                                                        div { className = ClassName("space-divider") }
                                                        label {
                                                            className =
                                                                ClassName(
                                                                    if (currentDraft.isPublic) {
                                                                        "space-switch"
                                                                    } else {
                                                                        "space-switch is-disabled"
                                                                    },
                                                                )
                                                            input {
                                                                type = InputType.checkbox
                                                                checked = currentDraft.discoverable
                                                                disabled = workspaceBusy || !currentDraft.isPublic
                                                                onChange = {
                                                                    controller.change(
                                                                        currentDraft.copy(
                                                                            discoverable = it.target.checked,
                                                                        ),
                                                                    )
                                                                }
                                                            }
                                                            span {
                                                                className = ClassName("space-switch-text")
                                                                span {
                                                                    className = ClassName("space-switch-title")
                                                                    +articleText("In feed")
                                                                }
                                                                span {
                                                                    className = ClassName("space-switch-hint")
                                                                    +articleText("Discoverable hint")
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                            div {
                                                className = ClassName("space-card")
                                                div {
                                                    className = ClassName("space-card-head")
                                                    h2 {
                                                        className = ClassName("space-card-title")
                                                        +articleText("Publish status")
                                                    }
                                                    spaceBadge(statusLabel(status), statusTone(status))
                                                }
                                                p {
                                                    className = ClassName("space-muted space-small")
                                                    +articleText(hintKey)
                                                }
                                                if (dirty) {
                                                    spaceNotice(articleText("Unsaved changes"), "is-warning")
                                                }
                                                if (reviewStale) {
                                                    spaceNotice(articleText("Review stale notice"), "is-warning")
                                                }
                                                if (!owner && currentDraft != null) {
                                                    p {
                                                        className = ClassName("space-muted space-small")
                                                        +visibilityLabel(
                                                            currentDraft.isPublic,
                                                            currentDraft.discoverable,
                                                        )
                                                    }
                                                }
                                                if (
                                                    activeReview?.state == SpaceReviewState.APPROVED &&
                                                    !canReview
                                                ) {
                                                    val waitingKey =
                                                        if (owner) {
                                                            if (dirty) {
                                                                "Publish needs save"
                                                            } else {
                                                                "Stage hint approved"
                                                            }
                                                        } else {
                                                            "Waiting publisher"
                                                        }
                                                    p {
                                                        className = ClassName("space-muted space-small")
                                                        +articleText(waitingKey)
                                                    }
                                                }
                                                if (
                                                    activeReview?.state == SpaceReviewState.PENDING &&
                                                    owner &&
                                                    ws.members.any { it.role == SpaceRole.REVIEWER }
                                                ) {
                                                    p {
                                                        className = ClassName("space-muted space-small")
                                                        +articleText("Waiting reviewer")
                                                    }
                                                }
                                                val hasAction = canReview || canPublish || canSubmit
                                                if (hasAction) {
                                                    div { className = ClassName("space-divider") }
                                                    div {
                                                        className = ClassName("space-action-row")
                                                        if (canReview) {
                                                            button {
                                                                className = ClassName("btn btn-sm")
                                                                disabled = workspaceBusy
                                                                onClick = {
                                                                    run { controller.decide(spaceId, false) }
                                                                }
                                                                +articleText("Request changes")
                                                            }
                                                            button {
                                                                className = ClassName("btn btn-primary btn-sm")
                                                                disabled = workspaceBusy
                                                                onClick = {
                                                                    run { controller.decide(spaceId, true) }
                                                                }
                                                                +articleText("Approve")
                                                            }
                                                        }
                                                        if (canSubmit) {
                                                            button {
                                                                className = ClassName("btn btn-primary btn-sm")
                                                                disabled = workspaceBusy || !titleValid
                                                                onClick = {
                                                                    run { controller.submit(spaceId) }
                                                                }
                                                                +submitLabel
                                                            }
                                                        }
                                                        if (canPublish) {
                                                            button {
                                                                className = ClassName("btn btn-primary btn-sm")
                                                                disabled = workspaceBusy
                                                                onClick = {
                                                                    run { controller.publish(spaceId) }
                                                                }
                                                                +articleText("Publish")
                                                            }
                                                        }
                                                    }
                                                } else if (
                                                    published != null &&
                                                    owner &&
                                                    activeReview == null &&
                                                    !hasUnpublished
                                                ) {
                                                    div { className = ClassName("space-divider") }
                                                    div {
                                                        className = ClassName("space-action-row")
                                                        a {
                                                            className = ClassName("btn btn-sm")
                                                            href =
                                                                "#" + link(spaceId, SpaceMode.RESTRICTED)
                                                            +articleText("Read published space")
                                                        }
                                                    }
                                                }
                                            }
                                            if (published != null && owner && activeReview != null) {
                                                div {
                                                    className = ClassName("space-action-row")
                                                    a {
                                                        className = ClassName("btn btn-sm")
                                                        href = "#" + link(spaceId, SpaceMode.RESTRICTED)
                                                        +articleText("Read published space")
                                                    }
                                                }
                                            }
                                            if (shownReview != null) {
                                                val differences = shownReview.changes(published)
                                                val reviewNumbers = shownReview.manifest.chapterNumbers()
                                                val reviewChapters =
                                                    shownReview.manifest
                                                        .outline()
                                                        .map { it.second }
                                                        .filter { it.articleId != null }
                                                div {
                                                    className = ClassName("space-card")
                                                    div {
                                                        className = ClassName("space-card-head")
                                                        h2 {
                                                            className = ClassName("space-card-title")
                                                            +articleText("Review changes title")
                                                        }
                                                        spaceBadge(
                                                            reviewStateLabel(shownReview.state),
                                                            "is-accent",
                                                        )
                                                    }
                                                    if (differences.isEmpty()) {
                                                        p {
                                                            className = ClassName("space-muted space-small")
                                                            +articleText("No changes since publish")
                                                        }
                                                    } else {
                                                        div {
                                                            className = ClassName("space-change-list")
                                                            differences.forEach { change ->
                                                                p {
                                                                    +articleText("· {change}")
                                                                        .replace("{change}", changeLabel(change))
                                                                }
                                                            }
                                                        }
                                                    }
                                                    div { className = ClassName("space-divider") }
                                                    h3 {
                                                        className = ClassName("space-subtitle")
                                                        +articleText("Review chapters title")
                                                    }
                                                    if (reviewChapters.isEmpty()) {
                                                        p {
                                                            className = ClassName("space-muted space-small")
                                                            +articleText("Directory empty body")
                                                        }
                                                    } else {
                                                        div {
                                                            className = ClassName("space-review-chapters")
                                                            reviewChapters.forEach { reviewEntry ->
                                                                val reviewNumber = reviewNumbers[reviewEntry.id]
                                                                a {
                                                                    this.key =
                                                                        Key("review-chapter-${reviewEntry.id}")
                                                                    className =
                                                                        ClassName("space-review-chapter")
                                                                    href =
                                                                        "#" +
                                                                        link(
                                                                            spaceId,
                                                                            SpaceMode.REVIEW,
                                                                            reviewEntry.id,
                                                                            shownReview.id,
                                                                        )
                                                                    span {
                                                                        className = ClassName("space-toc-number")
                                                                        +(
                                                                            reviewNumber?.let { chapterPrefix(it) }
                                                                                ?: "—"
                                                                        )
                                                                    }
                                                                    span {
                                                                        className = ClassName("space-toc-label")
                                                                        +reviewEntry.label.ifBlank {
                                                                            articleText("Untitled chapter")
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    WorkspaceTab.MEMBERS -> {
                                        div {
                                            className = ClassName("space-publish-stack")
                                            div {
                                                className = ClassName("space-card")
                                                h2 {
                                                    className = ClassName("space-card-title")
                                                    +articleText("Members")
                                                }
                                                if (ws.members.isEmpty()) {
                                                    p {
                                                        className = ClassName("space-muted space-small")
                                                        +articleText("No other members yet.")
                                                    }
                                                }
                                                ws.members.forEach { member ->
                                                    div {
                                                        this.key = Key(member.username)
                                                        className = ClassName("space-member-row")
                                                        span {
                                                            className = ClassName("space-member-name")
                                                            +member.username
                                                        }
                                                        select {
                                                            className =
                                                                ClassName("space-select space-member-role")
                                                            value = member.role?.name ?: ""
                                                            disabled = workspaceBusy
                                                            onChange = { changeEvent ->
                                                                val raw = changeEvent.target.value
                                                                val next =
                                                                    SpaceRole.entries.firstOrNull { it.name == raw }
                                                                run {
                                                                    controller.member(
                                                                        spaceId,
                                                                        member.username,
                                                                        next,
                                                                    )
                                                                }
                                                            }
                                                            option {
                                                                value = ""
                                                                +articleText("Remove access")
                                                            }
                                                            listOf(
                                                                SpaceRole.EDITOR,
                                                                SpaceRole.REVIEWER,
                                                                SpaceRole.READER,
                                                            ).forEach { memberOptionRole ->
                                                                option {
                                                                    value = memberOptionRole.name
                                                                    +roleLabel(memberOptionRole)
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                                div { className = ClassName("space-divider") }
                                                p {
                                                    className = ClassName("space-muted space-small")
                                                    +articleText("Members hint")
                                                }
                                            }
                                            div {
                                                className = ClassName("space-card")
                                                h2 {
                                                    className = ClassName("space-card-title")
                                                    +articleText("Add member")
                                                }
                                                div {
                                                    className = ClassName("space-invite-form")
                                                    label {
                                                        className = ClassName("space-field")
                                                        span { +articleText("Username") }
                                                        input {
                                                            className = ClassName("space-input")
                                                            value = memberUsername
                                                            disabled = workspaceBusy
                                                            placeholder = articleText("Username")
                                                            onChange = {
                                                                memberUsername = it.target.value
                                                            }
                                                        }
                                                    }
                                                    label {
                                                        className = ClassName("space-field")
                                                        span { +articleText("Role") }
                                                        select {
                                                            className = ClassName("space-select")
                                                            value = memberRole.name
                                                            disabled = workspaceBusy
                                                            onChange = { changeEvent ->
                                                                memberRole =
                                                                    SpaceRole.entries.firstOrNull {
                                                                        it.name == changeEvent.target.value
                                                                    } ?: SpaceRole.EDITOR
                                                            }
                                                            listOf(
                                                                SpaceRole.EDITOR,
                                                                SpaceRole.REVIEWER,
                                                                SpaceRole.READER,
                                                            ).forEach { memberOptionRole ->
                                                                option {
                                                                    value = memberOptionRole.name
                                                                    +roleLabel(memberOptionRole)
                                                                }
                                                            }
                                                        }
                                                    }
                                                    div {
                                                        className = ClassName("space-action-row")
                                                        button {
                                                            className = ClassName("btn btn-primary btn-sm")
                                                            disabled = workspaceBusy || memberUsername.isBlank()
                                                            onClick = {
                                                                run {
                                                                    if (
                                                                        controller.member(
                                                                            spaceId,
                                                                            memberUsername.trim(),
                                                                            memberRole,
                                                                        ) != null
                                                                    ) {
                                                                        memberUsername = ""
                                                                    }
                                                                }
                                                            }
                                                            +articleText("Add member")
                                                        }
                                                    }
                                                }
                                                p {
                                                    className = ClassName("space-muted space-small")
                                                    +articleText("Member added removed")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    mode.reads -> {
                        val spaceId = id
                        if (spaceId == null) {
                            spaceEmpty(
                                title = articleText("Unavailable"),
                                body = articleText(SpaceRequestError.Unavailable.name),
                            )
                        } else {
                            val release = state.release?.takeIf { state.releaseSpaceId == spaceId }
                            if (release == null) {
                                val readingError = state.errorFor(SpaceErrorScope.Reader)
                                if (readingError != null) {
                                    spaceEmpty(
                                        title = articleText("Unavailable"),
                                        body = articleText(readingError.name),
                                        actionLabel = articleText("Retry"),
                                        onAction = {
                                            run {
                                                controller.read(
                                                    spaceId,
                                                    entry,
                                                    revision,
                                                    mode.restricted,
                                                )
                                            }
                                        },
                                    )
                                } else {
                                    spaceLoading()
                                }
                            } else if (entry == null) {
                                val manifest = release.manifest
                                val outline = manifest.outline()
                                val numbers = manifest.chapterNumbers()
                                val chapters = outline.map { it.second }.filter { it.articleId != null }
                                val volumeCount = manifest.volumeCount()
                                val chapterCount = manifest.chapterCount()
                                val inReview =
                                    release.state != SpaceReviewState.PUBLISHED || mode == SpaceMode.REVIEW
                                val releaseAuthor = authorName(release.author)?.takeIf { it.isNotBlank() }
                                div {
                                    className = ClassName("space-book-page")
                                    div {
                                        className = ClassName("space-book-hero")
                                        spaceCover(manifest.title, "is-lg")
                                        div {
                                            className = ClassName("space-book-meta")
                                            h1 {
                                                className = ClassName("space-book-title")
                                                +manifest.title.ifBlank { articleText("Untitled book") }
                                            }
                                            if (releaseAuthor != null) {
                                                p {
                                                    className = ClassName("space-book-author")
                                                    +authorLine(releaseAuthor)
                                                }
                                            }
                                            div {
                                                className = ClassName("space-book-badges")
                                                spaceBadge(
                                                    if (inReview) {
                                                        articleText("Review version badge")
                                                    } else {
                                                        articleText("Published version badge")
                                                    },
                                                    if (inReview) "is-warning" else "is-success",
                                                )
                                                span {
                                                    className = ClassName("space-book-count")
                                                    +(
                                                        if (volumeCount > 0) {
                                                            volumeAndChapterCount(volumeCount, chapterCount)
                                                        } else {
                                                            totalChapters(chapterCount)
                                                        }
                                                    )
                                                }
                                            }
                                            if (manifest.description.isNotBlank()) {
                                                p {
                                                    className = ClassName("space-book-desc")
                                                    +manifest.description
                                                }
                                            }
                                            if (chapters.isNotEmpty()) {
                                                a {
                                                    className = ClassName("btn btn-primary space-start-reading")
                                                    href =
                                                        "#" +
                                                        link(
                                                            spaceId,
                                                            mode,
                                                            chapters.first().id,
                                                            release.id,
                                                        )
                                                    +articleText("Start reading")
                                                }
                                            }
                                        }
                                    }
                                    div {
                                        className = ClassName("space-toc")
                                        div {
                                            className = ClassName("space-toc-head")
                                            h2 { +articleText("Directory") }
                                            if (chapterCount > 0) {
                                                span {
                                                    className = ClassName("space-muted")
                                                    +totalChapters(chapterCount)
                                                }
                                            }
                                        }
                                        if (chapterCount == 0) {
                                            spaceEmpty(
                                                title = articleText("No chapters yet"),
                                                body = articleText("No chapters yet body"),
                                            )
                                        } else {
                                            tocRows(manifest, readCollapsed).forEach { row ->
                                                when (row) {
                                                    TocRow.Unnumbered -> {
                                                        div {
                                                            className = ClassName("space-toc-unnumbered")
                                                            +articleText("Unnumbered")
                                                        }
                                                    }

                                                    is TocRow.Volume -> {
                                                        val collapsed = row.entry.id in readCollapsed
                                                        button {
                                                            this.key = Key("read-volume-${row.entry.id}")
                                                            className = ClassName("space-toc-volume")
                                                            style = indentStyle(row.depth)
                                                            onClick = {
                                                                readCollapsed =
                                                                    if (collapsed) {
                                                                        readCollapsed - row.entry.id
                                                                    } else {
                                                                        readCollapsed + row.entry.id
                                                                    }
                                                            }
                                                            span {
                                                                className = ClassName("space-toc-chevron")
                                                                +(if (collapsed) "▸" else "▾")
                                                            }
                                                            span {
                                                                className = ClassName("space-toc-volume-label")
                                                                +row.entry.label.ifBlank {
                                                                    articleText("Untitled volume")
                                                                }
                                                            }
                                                            if (!row.entry.numbered) {
                                                                spaceBadge(
                                                                    articleText("Not numbered"),
                                                                    "is-neutral",
                                                                )
                                                            }
                                                            span {
                                                                className = ClassName("space-toc-count")
                                                                +volumeChapters(row.childCount)
                                                            }
                                                        }
                                                    }

                                                    is TocRow.Chapter -> {
                                                        val item = row.entry
                                                        val chapterNumber = numbers[item.id]
                                                        a {
                                                            this.key = Key("read-chapter-${item.id}")
                                                            className = ClassName("space-toc-chapter")
                                                            style = indentStyle(row.depth)
                                                            href =
                                                                "#" +
                                                                link(
                                                                    spaceId,
                                                                    mode,
                                                                    item.id,
                                                                    release.id,
                                                                )
                                                            span {
                                                                className = ClassName("space-toc-number")
                                                                +(
                                                                    chapterNumber?.let { chapterPrefix(it) }
                                                                        ?: "—"
                                                                )
                                                            }
                                                            span {
                                                                className = ClassName("space-toc-label")
                                                                +item.label.ifBlank {
                                                                    articleText("Untitled chapter")
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                val entryId = entry
                                val chapter =
                                    state.chapter?.takeIf {
                                        state.chapterEntryId == entryId && state.releaseSpaceId == spaceId
                                    }
                                if (chapter == null) {
                                    val chapterError = state.errorFor(SpaceErrorScope.Reader)
                                    if (chapterError != null) {
                                        spaceEmpty(
                                            title = articleText("Unavailable"),
                                            body = articleText(chapterError.name),
                                            actionLabel = articleText("Retry"),
                                            onAction = {
                                                run {
                                                    controller.read(
                                                        spaceId,
                                                        entryId,
                                                        revision,
                                                        mode.restricted,
                                                    )
                                                }
                                            },
                                        )
                                    } else {
                                        spaceLoading()
                                    }
                                } else {
                                    val currentRelease = chapter.release
                                    val manifest = currentRelease.manifest
                                    val outline = manifest.outline()
                                    val numbers = manifest.chapterNumbers()
                                    val chapters = outline.map { it.second }.filter { it.articleId != null }
                                    val index = chapters.indexOfFirst { it.id == entryId }
                                    val inReview =
                                        currentRelease.state != SpaceReviewState.PUBLISHED ||
                                            mode == SpaceMode.REVIEW
                                    val entryRow = manifest.entries.firstOrNull { it.id == entryId }
                                    val breadcrumb =
                                        manifest.breadcrumb(entryId).joinToString(" / ") { item ->
                                            if (item.articleId == null) {
                                                item.label
                                            } else {
                                                val number = numbers[item.id]
                                                if (number != null) {
                                                    "${chapterPrefix(number)} ${item.label}"
                                                } else {
                                                    item.label
                                                }
                                            }
                                        }
                                    div {
                                        className = ClassName("article-view space-reader")
                                        div {
                                            className = ClassName("space-reader-top")
                                            a {
                                                className = ClassName("space-back-link")
                                                href =
                                                    "#" +
                                                    link(
                                                        spaceId,
                                                        mode,
                                                        release = currentRelease.id,
                                                    )
                                                +"← ${articleText("Back to directory")}"
                                            }
                                            if (index >= 0) {
                                                span {
                                                    className = ClassName("space-chapter-progress")
                                                    +chapterProgress(index + 1, chapters.size)
                                                }
                                            }
                                            if (inReview) {
                                                spaceBadge(articleText("Review version badge"), "is-warning")
                                            }
                                        }
                                        p {
                                            className = ClassName("space-breadcrumb")
                                            +breadcrumb
                                        }
                                        h1 {
                                            className = ClassName("space-chapter-title")
                                            +(
                                                entryRow?.label?.ifBlank { chapter.article.title }
                                                    ?: chapter.article.title
                                            )
                                        }
                                        p {
                                            className = ClassName("space-chapter-author")
                                            +personName(
                                                chapter.article.author.displayName,
                                                chapter.article.author.username,
                                            )
                                        }
                                        ArticleContentRenderer {
                                            content = chapter.article.content
                                            annotationTarget =
                                                chapter.article.publishedRevisionId?.let {
                                                    AnnotationTarget(
                                                        articleId = chapter.article.id,
                                                        revisionId = it,
                                                        spaceId = spaceId,
                                                        entryId = entryId,
                                                        releaseId = currentRelease.id,
                                                        review = mode == SpaceMode.REVIEW,
                                                    )
                                                }
                                        }
                                        div {
                                            className = ClassName("space-reader-nav")
                                            val previous = chapters.getOrNull(index - 1)
                                            val next = chapters.getOrNull(index + 1)
                                            if (previous != null) {
                                                a {
                                                    href =
                                                        "#" +
                                                        link(
                                                            spaceId,
                                                            mode,
                                                            previous.id,
                                                            currentRelease.id,
                                                        )
                                                    +"← ${articleText("Previous")}"
                                                }
                                            } else {
                                                span {
                                                    className = ClassName("space-reader-nav-disabled")
                                                    +"← ${articleText("Previous")}"
                                                }
                                            }
                                            a {
                                                className = ClassName("space-reader-nav-toc")
                                                href =
                                                    "#" +
                                                    link(
                                                        spaceId,
                                                        mode,
                                                        release = currentRelease.id,
                                                    )
                                                +articleText("Back to directory")
                                            }
                                            if (next != null) {
                                                a {
                                                    href =
                                                        "#" +
                                                        link(
                                                            spaceId,
                                                            mode,
                                                            next.id,
                                                            currentRelease.id,
                                                        )
                                                    +"${articleText("Next")} →"
                                                }
                                            } else {
                                                span {
                                                    className = ClassName("space-reader-nav-disabled")
                                                    +"${articleText("Next")} →"
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        spaceEmpty(
                            title = articleText("Unavailable"),
                            body = articleText(SpaceRequestError.Unavailable.name),
                        )
                    }
                }
            }

            if (creating && session.isLoggedIn && isHome) {
                SpacePromptDialog {
                    key = Key("create-book")
                    title = articleText("New book")
                    label = articleText("Book title")
                    confirmLabel = articleText("New book")
                    initialValue = ""
                    busy = state.isPending(SpaceRequestError.CreateSpace)
                    allowEmpty = false
                    errorText =
                        if (state.errorFor(SpaceErrorScope.Library) == SpaceRequestError.CreateSpace) {
                            articleText(SpaceRequestError.CreateSpace.name)
                        } else {
                            null
                        }
                    onDismiss = {
                        if (!state.isPending(SpaceRequestError.CreateSpace)) {
                            creating = false
                            controller.clearError(SpaceErrorScope.Library)
                        }
                    }
                    onConfirm = { titleValue ->
                        run {
                            val created = controller.create(titleValue)
                            if (created != null) {
                                creating = false
                                Router.navigate(link(created, SpaceMode.MANAGE))
                            }
                        }
                    }
                }
            }

            deletingBook?.let { book ->
                SpaceConfirmDialog {
                    key = Key("delete-book-${book.id}")
                    title = articleText("Delete book")
                    message =
                        articleText("“{title}” {message}")
                            .replace("{title}", book.title)
                            .replace("{message}", articleText("Delete book message"))
                    confirmLabel = articleText("Delete book")
                    busy = state.isPending(SpaceRequestError.DeleteSpace)
                    errorText =
                        if (state.errorFor(SpaceErrorScope.Library) == SpaceRequestError.DeleteSpace) {
                            articleText(SpaceRequestError.DeleteSpace.name)
                        } else {
                            null
                        }
                    onDismiss = {
                        if (!state.isPending(SpaceRequestError.DeleteSpace)) {
                            deletingBook = null
                            controller.clearError(SpaceErrorScope.Library)
                        }
                    }
                    onConfirm = {
                        run {
                            if (controller.delete(book.id)) {
                                deletingBook = null
                                controller.list(session.isLoggedIn)
                            }
                        }
                    }
                }
            }

            tagsArticle?.let { articleId ->
                SpacePromptDialog {
                    key = Key("tags-$articleId")
                    title = articleText("Article tags")
                    label = articleText("Tags (comma separated)")
                    confirmLabel = articleText("Save tags")
                    initialValue = tagsText
                    busy = state.isPending(SpaceRequestError.SaveTags)
                    allowEmpty = true
                    errorText =
                        if (state.errorFor(SpaceErrorScope.Discover) == SpaceRequestError.SaveTags) {
                            articleText(SpaceRequestError.SaveTags.name)
                        } else {
                            null
                        }
                    onDismiss = {
                        if (!state.isPending(SpaceRequestError.SaveTags)) {
                            tagsArticle = null
                            controller.clearError(SpaceErrorScope.Discover)
                        }
                    }
                    onConfirm = { value ->
                        val parsed = value.split(',', '，').map(String::trim).filter(String::isNotEmpty)
                        run {
                            if (controller.setTags(articleId, parsed) != null) {
                                tagsArticle = null
                                controller.feed(state.filter)
                            }
                        }
                    }
                }
            }

            val activeDialog = workspaceDialog
            val dialogDraft = draft
            if (activeDialog != null && dialogDraft != null && id != null && mode == SpaceMode.MANAGE) {
                when (activeDialog) {
                    is WorkspaceDialog.VolumeEdit -> {
                        SpacePromptDialog {
                            key =
                                Key(
                                    "volume-edit-${activeDialog.entry?.id ?: "new"}-${activeDialog.beforeId}-${activeDialog.afterId}-${activeDialog.parentId}",
                                )
                            title =
                                if (activeDialog.entry == null) {
                                    articleText("New volume")
                                } else {
                                    articleText("Rename volume")
                                }
                            label = articleText("Volume name")
                            confirmLabel = articleText("Apply")
                            initialValue = activeDialog.entry?.label.orEmpty()
                            busy = false
                            allowEmpty = false
                            errorText = null
                            onDismiss = { workspaceDialog = null }
                            onConfirm = { labelValue ->
                                val existing = activeDialog.entry
                                val next =
                                    if (existing != null) {
                                        dialogDraft.withEntry(existing.copy(label = labelValue))
                                    } else {
                                        dialogDraft.insertEntry(
                                            SpaceEntry(
                                                id = Uuid.random(),
                                                label = labelValue,
                                                parentId = activeDialog.parentId,
                                            ),
                                            beforeId = activeDialog.beforeId,
                                            afterId = activeDialog.afterId,
                                        )
                                    }
                                controller.change(next)
                                workspaceDialog = null
                            }
                        }
                    }

                    is WorkspaceDialog.DeleteVolume -> {
                        SpaceConfirmDialog {
                            key = Key("delete-volume-${activeDialog.entry.id}")
                            title = articleText("Delete volume")
                            message =
                                "${articleText("Delete volume confirm")} " +
                                articleText("Delete volume confirm body")
                            confirmLabel = articleText("Delete volume")
                            busy = false
                            errorText = null
                            onDismiss = { workspaceDialog = null }
                            onConfirm = {
                                controller.change(
                                    dialogDraft.copy(
                                        entries = dialogDraft.entries.filterNot { it.id == activeDialog.entry.id },
                                    ),
                                )
                                workspaceDialog = null
                            }
                        }
                    }

                    is WorkspaceDialog.RemoveChapter -> {
                        SpaceConfirmDialog {
                            key = Key("remove-chapter-${activeDialog.entry.id}")
                            title = articleText("Remove chapter title")
                            message = articleText("Remove chapter confirm")
                            confirmLabel = articleText("Remove from book")
                            busy = false
                            errorText = null
                            onDismiss = { workspaceDialog = null }
                            onConfirm = {
                                controller.change(
                                    dialogDraft.copy(
                                        entries = dialogDraft.entries.filterNot { it.id == activeDialog.entry.id },
                                    ),
                                )
                                if (selectedEntryId == activeDialog.entry.id) selectedEntryId = null
                                workspaceDialog = null
                            }
                        }
                    }

                    is WorkspaceDialog.PickChapter -> {
                        SpacePickChapterDialog {
                            key = Key("pick-${activeDialog.parentId}-${activeDialog.beforeId}-${activeDialog.afterId}")
                            this.draft = dialogDraft
                            choices = state.choices
                            onDismiss = { workspaceDialog = null }
                            onSelect = { choice ->
                                val picked =
                                    SpaceEntry(
                                        id = Uuid.random(),
                                        label = choice.title,
                                        parentId = activeDialog.parentId,
                                        articleId = choice.articleId,
                                        revisionId = choice.revisionId,
                                        numbered = true,
                                    )
                                controller.change(
                                    dialogDraft.insertEntry(
                                        picked,
                                        beforeId = activeDialog.beforeId,
                                        afterId = activeDialog.afterId,
                                    ),
                                )
                                selectedEntryId = picked.id
                                workspaceDialog = null
                            }
                        }
                    }

                    is WorkspaceDialog.EditChapter -> {
                        SpaceChapterEditDialog {
                            key = Key("edit-chapter-${activeDialog.entry.id}")
                            this.entry = activeDialog.entry
                            busy = false
                            onDismiss = { workspaceDialog = null }
                            onSave = { labelValue, tagsValue ->
                                controller.change(
                                    dialogDraft.withEntry(
                                        activeDialog.entry.copy(label = labelValue, tags = tagsValue),
                                    ),
                                )
                                workspaceDialog = null
                            }
                        }
                    }

                    is WorkspaceDialog.Version -> {
                        SpaceVersionDialog {
                            key = Key("version-${activeDialog.entry.id}")
                            this.entry = activeDialog.entry
                            versions =
                                state.choices.filter { it.articleId == activeDialog.entry.articleId }
                            onDismiss = { workspaceDialog = null }
                            onSelect = { choice ->
                                controller.change(
                                    dialogDraft.withEntry(
                                        activeDialog.entry.copy(revisionId = choice.revisionId),
                                    ),
                                )
                                workspaceDialog = null
                            }
                        }
                    }

                    is WorkspaceDialog.MoveChapter -> {
                        SpaceMoveDialog {
                            key = Key("move-${activeDialog.entry.id}")
                            this.entry = activeDialog.entry
                            this.draft = dialogDraft
                            onDismiss = { workspaceDialog = null }
                            onMove = { parentId ->
                                controller.change(dialogDraft.moveEntryTo(activeDialog.entry.id, parentId))
                                workspaceDialog = null
                            }
                        }
                    }
                }
            }
        }
    }
