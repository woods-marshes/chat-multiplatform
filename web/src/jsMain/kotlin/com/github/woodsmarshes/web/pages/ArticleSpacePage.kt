package com.github.woodsmarshes.web.pages

import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationTarget
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleBookmark
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceArticleChoice
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceChange
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceChangeKind
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceEntry
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceMode
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceReviewState
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceRole
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceWorkspace
import com.github.woodsmarshes.chat.core.contract.dto.article.breadcrumb
import com.github.woodsmarshes.chat.core.contract.dto.article.changes
import com.github.woodsmarshes.chat.core.contract.dto.article.moveEntry
import com.github.woodsmarshes.chat.core.contract.dto.article.outline
import com.github.woodsmarshes.chat.core.contract.dto.article.withEntry
import com.github.woodsmarshes.chat.core.data.repository.ArticleAnnotationRepository
import com.github.woodsmarshes.chat.core.data.repository.ArticleSpaceRepository
import com.github.woodsmarshes.chat.core.data.repository.SpaceScreenState
import com.github.woodsmarshes.chat.core.data.repository.SpaceScreenStateHolder
import com.github.woodsmarshes.web.Router
import com.github.woodsmarshes.web.components.ArticleContentRenderer
import com.github.woodsmarshes.web.koinInject
import com.github.woodsmarshes.web.state.useCurrentContext
import com.github.woodsmarshes.web.wrapper.tiptap.articleText
import kotlinx.browser.window
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import react.FC
import react.Key
import react.Props
import react.dom.html.ReactHTML.a
import react.dom.html.ReactHTML.button
import react.dom.html.ReactHTML.div
import react.dom.html.ReactHTML.h1
import react.dom.html.ReactHTML.h2
import react.dom.html.ReactHTML.input
import react.dom.html.ReactHTML.label
import react.dom.html.ReactHTML.option
import react.dom.html.ReactHTML.p
import react.dom.html.ReactHTML.select
import react.dom.html.ReactHTML.span
import react.useEffect
import react.useRef
import react.useState
import web.cssom.ClassName
import web.html.InputType
import web.html.checkbox
import kotlin.uuid.Uuid

private data class EntryEditor(
    val entry: SpaceEntry,
    val chapter: Boolean,
)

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
        val key = "${Router.currentPath()}|${session.generation}|${session.isLoggedIn}"
        val current = useRef<Pair<String, SpaceScreenStateHolder>>()
        val controller =
            current.current?.takeIf { it.first == key }?.second
                ?: SpaceScreenStateHolder(repository).also { current.current = key to it }
        var copiedState by useState<Pair<SpaceScreenStateHolder, SpaceScreenState>?>(null)
        val state = copiedState?.takeIf { it.first === controller }?.second ?: controller.state.value
        val scope = useRef<CoroutineScope>()
        var title by useState("")
        var username by useState("")
        var memberRole by useState<SpaceRole?>(SpaceRole.EDITOR)
        var tag by useState("")
        var editor by useState<EntryEditor?>(null)
        var tags by useState("")
        var tagsFor by useState<Uuid?>(null)

        useEffect(key, session.initialized) {
            if (!session.initialized) return@useEffect
            scope.current = this
            editor = null
            tagsFor = null
            launch { controller.state.collect { copiedState = controller to it } }
            when {
                mode == SpaceMode.FEED -> controller.feed(null)
                id == null -> controller.list(session.isLoggedIn)
                mode == SpaceMode.MANAGE && session.isLoggedIn -> controller.manage(id)
                mode.reads -> controller.read(id, entry, revision, mode.restricted)
            }
        }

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
                if (item != null) "/$item" + (release?.let { "/$it" } ?: "") else release?.let { "?release=$it" }.orEmpty()

        val bookmarksRepository = koinInject<ArticleAnnotationRepository>()
        var bookmarks by useState<Pair<Long, List<ArticleBookmark>>?>(null)
        var bookmarksError by useState(false)
        var bookmarksLoading by useState(false)
        var bookmarksReload by useState(0)

        useEffect(mode, id, session.initialized, session.isLoggedIn, session.generation, bookmarksReload) {
            if (!session.initialized || !session.isLoggedIn || mode != SpaceMode.LIST || id != null) {
                bookmarks = null
                bookmarksError = false
                bookmarksLoading = false
                return@useEffect
            }
            bookmarks = null
            bookmarksError = false
            bookmarksLoading = true
            launch {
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
        }
        useEffect(editor?.entry?.id) {
            if (editor != null) {
                (kotlinx.browser.document.querySelector(".space-entry-editor") as? org.w3c.dom.HTMLElement)
                    ?.scrollIntoView()
            }
        }
        val workspace = state.workspace
        val draft = state.draft
        val release = state.release
        val chapter = state.chapter

        div {
            className = ClassName("layout-main article-view")
            div {
                className = ClassName("space-crumbs")
                a {
                    href = "#/"
                    +articleText("Articles")
                }
                if (id != null || mode == SpaceMode.FEED) {
                    a {
                        href = "#/spaces"
                        +articleText("Spaces")
                    }
                }
                if (chapter != null && release != null && id != null) {
                    a {
                        href = "#" + link(id, mode, release = release.id)
                        +release.manifest.title
                    }
                }
            }
            h1 {
                +(
                    chapter?.article?.title
                        ?: release?.manifest?.title
                        ?: draft?.title?.takeIf { it.isNotBlank() }
                        ?: if (mode == SpaceMode.FEED) articleText("Article feed") else articleText("Spaces")
                )
            }
            if (state.busy) p { +articleText("Loading…") }
            state.error?.let { message ->
                p {
                    className = ClassName("space-error")
                    +articleText(message.name)
                }
            }

            when {
                mode == SpaceMode.FEED -> {
                    div {
                        className = ClassName("feed-filter")
                        label {
                            +articleText("Filter by tag")
                            input {
                                value = tag
                                placeholder = articleText("Filter by tag")
                                onChange = { tag = it.target.value }
                            }
                        }
                        button {
                            className = ClassName("btn")
                            disabled = state.busy
                            onClick = { run { controller.feed(tag.trim().ifEmpty { null }) } }
                            +articleText("Filter")
                        }
                        if (state.filter != null) {
                            button {
                                className = ClassName("btn")
                                disabled = state.busy
                                onClick = {
                                    tag = ""
                                    run { controller.feed(null) }
                                }
                                +articleText("Clear filter")
                            }
                        }
                    }
                    if (state.feed.isEmpty() && !state.busy && state.error == null) p { +articleText("No matching articles") }
                    div {
                        className = ClassName("feed-grid")
                        state.feed.forEach { item ->
                            div {
                                this.key = Key(item.id.toString())
                                className = ClassName("feed-story")
                                p { +(item.author.displayName ?: item.author.username) }
                                val space = item.spaceId
                                a {
                                    href = "#" + if (space != null) link(space, SpaceMode.PUBLIC, item.entryId) else "/articles/${item.id}"
                                    +item.title
                                }
                                div {
                                    className = ClassName("feed-tags")
                                    item.tags.forEach { name ->
                                        button {
                                            onClick = {
                                                tag = name
                                                run { controller.feed(name) }
                                            }
                                            +"#$name"
                                        }
                                    }
                                    if (space == null && session.user?.id == item.author.id) {
                                        button {
                                            className = ClassName("feed-tags-edit")
                                            onClick = {
                                                run {
                                                    controller.getTags(item.id)?.let {
                                                        tags = it.joinToString()
                                                        tagsFor = item.id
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
                    tagsFor?.let { article ->
                        div {
                            className = ClassName("space-inline-form")
                            input {
                                value = tags
                                placeholder = articleText("Tags (comma separated)")
                                onChange = { tags = it.target.value }
                            }
                            button {
                                disabled = state.busy
                                onClick = {
                                    run {
                                        if (controller.setTags(
                                                article,
                                                tags.split(',').map(String::trim).filter(String::isNotEmpty),
                                            ) != null
                                        ) {
                                            tagsFor = null
                                            controller.feed(state.filter)
                                        }
                                    }
                                }
                                +articleText("Save tags")
                            }
                        }
                    }
                    if (state.cursor != null) {
                        button {
                            disabled = state.busy
                            onClick = { run { controller.feed(state.filter, true) } }
                            +articleText("More")
                        }
                    }
                }

                id == null -> {
                    div {
                        className = ClassName("space-welcome")
                        h2 { +articleText("Reading room") }
                        p { +articleText("Explore spaces") }
                        a {
                            href = "#/feed"
                            +articleText("Article feed")
                        }
                    }
                    if (session.isLoggedIn) {
                        div {
                            className = ClassName("space-collection")
                            h2 { +articleText("Bookmarks") }
                            if (bookmarksLoading) {
                                p { +articleText("Loading…") }
                            }
                            if (bookmarksError) {
                                p { +articleText("Could not load bookmarks.") }
                                button {
                                    className = ClassName("btn btn-sm")
                                    onClick = { bookmarksReload++ }
                                    +articleText("Retry")
                                }
                            }
                            bookmarks?.takeIf { it.first == session.generation }?.second?.let { saved ->
                                if (saved.isEmpty()) p { +articleText("No bookmarks yet.") }
                                saved.forEach { bookmark ->
                                    p {
                                        a {
                                            href =
                                                if (bookmark.spaceId ==
                                                    null
                                                ) {
                                                    "#/articles/${bookmark.id}"
                                                } else {
                                                    "#/spaces/${bookmark.spaceId}/public/${bookmark.entryId}"
                                                }
                                            +bookmark.title
                                        }
                                    }
                                }
                            }
                        }
                        div {
                            className = ClassName("space-collection")
                            h2 { +articleText("My spaces") }
                            div {
                                className = ClassName("space-inline-form")
                                input {
                                    value = title
                                    placeholder = articleText("Space title")
                                    onChange = { title = it.target.value }
                                }
                                button {
                                    className = ClassName("btn btn-primary")
                                    disabled = state.busy || title.isBlank()
                                    onClick = { run { controller.create(title)?.let { Router.navigate(link(it, SpaceMode.MANAGE)) } } }
                                    +articleText("Create space")
                                }
                            }
                            if (!state.busy && state.mySpaces.isEmpty()) p { +articleText("No spaces yet.") }
                            state.mySpaces.forEach { space ->
                                div {
                                    className = ClassName("space-row")
                                    a {
                                        href = "#" + link(space.id, SpaceMode.MANAGE)
                                        +space.title
                                    }
                                    span {
                                        className = ClassName("space-badge")
                                        +roleLabel(space.role)
                                    }
                                    if (space.role == SpaceRole.OWNER) {
                                        button {
                                            className = ClassName("btn btn-sm space-delete")
                                            disabled = state.busy
                                            onClick = {
                                                val prompt =
                                                    articleText(
                                                        "Delete this space? Its published version and directory will be removed. Its articles stay.",
                                                    ) + " «${space.title}»"
                                                if (window.confirm(prompt)) {
                                                    run { controller.delete(space.id) }
                                                }
                                            }
                                            +articleText("Delete space")
                                        }
                                    }
                                }
                            }
                        }
                    }
                    div {
                        className = ClassName("space-collection")
                        h2 { +articleText("Public spaces") }
                        if (!state.busy && state.publicSpaces.isEmpty()) p { +articleText("No spaces yet.") }
                        state.publicSpaces.forEach { space ->
                            p {
                                a {
                                    href = "#" + link(space.id, SpaceMode.PUBLIC)
                                    +space.title
                                }
                            }
                        }
                    }
                }

                mode == SpaceMode.MANAGE && workspace != null -> {
                    val dirty = draft != null && draft != workspace.draft
                    div {
                        className = ClassName("space-workspace")
                        div {
                            className = ClassName("space-workspace-main")
                            div {
                                className = ClassName("space-pipeline")
                                h2 { +articleText("Publish progress") }
                                div {
                                    className = ClassName("space-steps")
                                    listOf("Draft", "In review", "Approved", "Published").forEachIndexed { index, label ->
                                        val reached = index <= workspace.stage.ordinal
                                        span {
                                            className = ClassName(if (reached) "space-step is-reached" else "space-step")
                                            +"${index + 1}. ${articleText(label)}"
                                        }
                                    }
                                }
                                p { +articleText(workspace.stageHint) }
                                if (dirty) {
                                    span {
                                        className = ClassName("space-badge is-emphasis")
                                        +articleText("Unsaved changes")
                                    }
                                }
                            }

                            if (draft == null) {
                                p { +articleText("You cannot edit this directory.") }
                            } else {
                                div {
                                    className = ClassName("space-collection")
                                    h2 {
                                        +articleText("Directory")
                                        if (dirty) {
                                            span {
                                                className = ClassName("space-badge is-emphasis")
                                                +articleText("Unsaved changes")
                                            }
                                        }
                                    }
                                    input {
                                        value = draft.title
                                        placeholder = articleText("Space title")
                                        onChange = { controller.change(draft.copy(title = it.target.value)) }
                                    }
                                    if (workspace.role == SpaceRole.OWNER) {
                                        label {
                                            className = ClassName("space-toggle")
                                            input {
                                                type = InputType.checkbox
                                                checked = draft.isPublic
                                                onChange = {
                                                    controller.change(
                                                        draft.copy(
                                                            isPublic = it.target.checked,
                                                            discoverable = if (it.target.checked) draft.discoverable else false,
                                                        ),
                                                    )
                                                }
                                            }
                                            +articleText("Public")
                                        }
                                        label {
                                            className = ClassName(if (draft.isPublic) "space-toggle" else "space-toggle is-disabled")
                                            input {
                                                type = InputType.checkbox
                                                checked = draft.discoverable
                                                disabled = !draft.isPublic
                                                onChange = { controller.change(draft.copy(discoverable = it.target.checked)) }
                                            }
                                            +articleText("Include in article feed")
                                        }
                                    }
                                    div {
                                        className = ClassName("space-inline-form")
                                        button {
                                            className = ClassName("btn")
                                            disabled = state.busy
                                            onClick = { editor = EntryEditor(SpaceEntry(Uuid.random(), ""), chapter = false) }
                                            +articleText("Add group")
                                        }
                                        button {
                                            className = ClassName("btn")
                                            disabled = state.busy || workspace.role != SpaceRole.OWNER || state.choices.isEmpty()
                                            onClick = { editor = EntryEditor(SpaceEntry(Uuid.random(), ""), chapter = true) }
                                            +articleText("Add chapter")
                                        }
                                    }
                                    if (workspace.role != SpaceRole.OWNER) p { +articleText("Only the owner can add articles.") }
                                    if (draft.entries.isEmpty()) p { +articleText("The directory is empty.") }
                                    draft.outline().forEach { (depth, item) ->
                                        div {
                                            className = ClassName("space-directory-entry")
                                            span {
                                                className = ClassName("space-badge")
                                                +articleText(if (item.articleId == null) "Group" else "Chapter")
                                            }
                                            span { +("— ".repeat(depth) + item.label) }
                                            div {
                                                className = ClassName("space-entry-actions")
                                                button {
                                                    className = ClassName("btn btn-sm")
                                                    onClick = { editor = EntryEditor(item, chapter = item.articleId != null) }
                                                    +articleText("Edit")
                                                }
                                                button {
                                                    className = ClassName("btn btn-sm")
                                                    onClick = { controller.change(draft.moveEntry(item.id, -1)) }
                                                    +articleText("Up")
                                                }
                                                button {
                                                    className = ClassName("btn btn-sm")
                                                    onClick = { controller.change(draft.moveEntry(item.id, 1)) }
                                                    +articleText("Down")
                                                }
                                                button {
                                                    className = ClassName("btn btn-sm btn-danger")
                                                    disabled = draft.entries.any { it.parentId == item.id }
                                                    onClick = {
                                                        val remaining = draft.entries.filterNot { it.id == item.id }
                                                        controller.change(draft.copy(entries = remaining))
                                                    }
                                                    +articleText("Remove")
                                                }
                                            }
                                        }
                                    }
                                    editor?.let { current ->
                                        val item = current.entry
                                        val fresh = draft.entries.none { it.id == item.id }
                                        div {
                                            className = ClassName("space-entry-editor")
                                            h2 { +articleText(if (current.chapter) "Chapter" else "Group") }
                                            input {
                                                value = item.label
                                                placeholder = articleText("Name")
                                                onChange = { editor = current.copy(entry = item.copy(label = it.target.value)) }
                                            }
                                            label {
                                                +"${articleText("Parent")} "
                                                select {
                                                    value = item.parentId?.toString() ?: ""
                                                    onChange = { event ->
                                                        val parent = Uuid.parseOrNull(event.target.value)
                                                        editor = current.copy(entry = item.copy(parentId = parent))
                                                    }
                                                    option {
                                                        value = ""
                                                        +articleText("Root")
                                                    }
                                                    draft
                                                        .outline()
                                                        .filter { (_, group) ->
                                                            group.articleId == null && draft.breadcrumb(group.id).none { it.id == item.id }
                                                        }.forEach { (depth, group) ->
                                                            option {
                                                                value = group.id.toString()
                                                                +("— ".repeat(depth) + group.label)
                                                            }
                                                        }
                                                }
                                            }
                                            if (current.chapter) {
                                                val articles =
                                                    state.choices
                                                        .groupBy { it.articleId }
                                                        .map { (articleId, versions) -> articleId to versions.first() }
                                                        .filter { (articleId, _) ->
                                                            if (fresh) {
                                                                draft.entries.none { it.articleId == articleId }
                                                            } else {
                                                                articleId ==
                                                                    item.articleId
                                                            }
                                                        }
                                                if (articles.isEmpty()) {
                                                    p { +articleText("No articles available.") }
                                                } else {
                                                    label {
                                                        +"${articleText("Choose an article")} "
                                                        select {
                                                            value = item.articleId?.toString() ?: ""
                                                            onChange = { event ->
                                                                val picked =
                                                                    articles
                                                                        .firstOrNull { it.first.toString() == event.target.value }
                                                                        ?.second
                                                                if (picked != null) {
                                                                    editor =
                                                                        current.copy(
                                                                            entry =
                                                                                item.copy(
                                                                                    articleId = picked.articleId,
                                                                                    revisionId = picked.revisionId,
                                                                                    label = if (fresh) picked.title else item.label,
                                                                                ),
                                                                        )
                                                                }
                                                            }
                                                            articles.forEach { (articleId, choice) ->
                                                                option {
                                                                    value = articleId.toString()
                                                                    +choice.title
                                                                }
                                                            }
                                                        }
                                                    }
                                                    label {
                                                        +"${articleText("Article version")} "
                                                        select {
                                                            value = item.revisionId?.toString() ?: ""
                                                            onChange = { event ->
                                                                val picked =
                                                                    state.choices.firstOrNull {
                                                                        it.revisionId.toString() == event.target.value
                                                                    }
                                                                if (picked != null) {
                                                                    val revision = picked.revisionId
                                                                    editor = current.copy(entry = item.copy(revisionId = revision))
                                                                }
                                                            }
                                                            state.choices
                                                                .filter { it.articleId == item.articleId }
                                                                .forEach { choice ->
                                                                    option {
                                                                        value = choice.revisionId.toString()
                                                                        +versionLabel(choice)
                                                                    }
                                                                }
                                                        }
                                                    }
                                                }
                                                input {
                                                    defaultValue = item.tags.joinToString()
                                                    placeholder = articleText("Tags (comma separated)")
                                                    onChange = {
                                                        editor =
                                                            current.copy(
                                                                entry =
                                                                    item.copy(
                                                                        tags =
                                                                            it.target.value
                                                                                .split(',')
                                                                                .map(String::trim)
                                                                                .filter(String::isNotEmpty),
                                                                    ),
                                                            )
                                                    }
                                                }
                                            }
                                            button {
                                                className = ClassName("btn btn-primary")
                                                disabled = item.label.isBlank() || (current.chapter && item.articleId == null)
                                                onClick = {
                                                    controller.change(draft.withEntry(item))
                                                    editor = null
                                                }
                                                +articleText("Apply")
                                            }
                                            button {
                                                className = ClassName("btn")
                                                onClick = { editor = null }
                                                +articleText("Cancel")
                                            }
                                        }
                                    }
                                    div {
                                        className = ClassName("space-inline-form")
                                        button {
                                            className = ClassName(if (dirty) "btn btn-primary" else "btn")
                                            disabled = state.busy || !dirty
                                            onClick = { run { controller.save(id) } }
                                            +articleText("Save directory")
                                        }
                                        button {
                                            className = ClassName(if (dirty) "btn" else "btn btn-primary")
                                            disabled = state.busy
                                            onClick = { run { controller.submit(id) } }
                                            +articleText("Submit directory for review")
                                        }
                                    }
                                }
                            }
                        }
                        div {
                            className = ClassName("space-workspace-side")
                            if (workspace.published != null) {
                                p {
                                    a {
                                        href = "#" + link(id, SpaceMode.RESTRICTED)
                                        +articleText("Read published space")
                                    }
                                }
                            }

                            workspace.review?.let { review ->
                                div {
                                    className = ClassName("space-collection")
                                    h2 { +"${articleText("Review")} · ${articleText(review.state.name)}" }
                                    val differences = review.changes(workspace.published)
                                    if (differences.isEmpty()) {
                                        p { +articleText("No differences from the published version.") }
                                    } else {
                                        p { +articleText("Changes in this review") }
                                        differences.forEach { change -> p { +changeLabel(change) } }
                                    }
                                    review.manifest.outline().filter { it.second.articleId != null }.forEach { (depth, item) ->
                                        p {
                                            a {
                                                href = "#" + link(id, SpaceMode.REVIEW, item.id, review.id)
                                                +("— ".repeat(depth) + item.label)
                                            }
                                        }
                                    }
                                    val noReviewer = workspace.members.none { it.role == SpaceRole.REVIEWER }
                                    val canReview =
                                        review.state != SpaceReviewState.PUBLISHED &&
                                            (
                                                workspace.role == SpaceRole.REVIEWER ||
                                                    (workspace.role == SpaceRole.OWNER && noReviewer)
                                            )
                                    if (canReview) {
                                        div {
                                            className = ClassName("space-inline-form")
                                            button {
                                                className = ClassName("btn btn-primary")
                                                disabled = state.busy
                                                onClick = { run { controller.decide(id, true) } }
                                                +articleText("Approve")
                                            }
                                            button {
                                                className = ClassName("btn")
                                                disabled = state.busy
                                                onClick = { run { controller.decide(id, false) } }
                                                +articleText("Request changes")
                                            }
                                        }
                                    }
                                    if (workspace.role == SpaceRole.OWNER && review.state == SpaceReviewState.APPROVED) {
                                        button {
                                            className = ClassName("btn btn-primary")
                                            disabled = state.busy || dirty
                                            onClick = { run { controller.publish(id) } }
                                            +articleText("Publish space")
                                        }
                                        if (dirty) p { +articleText("Save the directory before publishing.") }
                                    }
                                }
                            }

                            if (workspace.role == SpaceRole.OWNER) {
                                div {
                                    className = ClassName("space-collection")
                                    h2 { +articleText("Members") }
                                    if (workspace.members.isEmpty()) p { +articleText("No other members yet.") }
                                    workspace.members.forEach { member ->
                                        div {
                                            className = ClassName("space-directory-entry")
                                            span { +member.username }
                                            select {
                                                value = member.role?.name ?: ""
                                                onChange = { event ->
                                                    val next = SpaceRole.entries.firstOrNull { it.name == event.target.value }
                                                    run { controller.member(id, member.username, next) }
                                                }
                                                option {
                                                    value = ""
                                                    +articleText("Remove access")
                                                }
                                                listOf(SpaceRole.EDITOR, SpaceRole.REVIEWER, SpaceRole.READER).forEach { role ->
                                                    option {
                                                        value = role.name
                                                        +roleLabel(role)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    div {
                                        className = ClassName("space-inline-form")
                                        input {
                                            value = username
                                            placeholder = articleText("Username")
                                            onChange = { username = it.target.value }
                                        }
                                        select {
                                            value = memberRole?.name ?: ""
                                            onChange = { event ->
                                                val picked = SpaceRole.entries.firstOrNull { it.name == event.target.value }
                                                memberRole = picked
                                            }
                                            listOf(SpaceRole.EDITOR, SpaceRole.REVIEWER, SpaceRole.READER).forEach { role ->
                                                option {
                                                    value = role.name
                                                    +roleLabel(role)
                                                }
                                            }
                                        }
                                        button {
                                            className = ClassName("btn")
                                            disabled = state.busy || username.isBlank()
                                            onClick = { run { controller.member(id, username.trim(), memberRole) } }
                                            +articleText("Add member")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                release != null -> {
                    val outline = release.manifest.outline()
                    val chapters = outline.map { it.second }.filter { it.articleId != null }
                    if (chapter != null && entry != null) {
                        val index = chapters.indexOfFirst { it.id == entry }
                        p {
                            className = ClassName("space-crumbs")
                            +release.manifest.breadcrumb(entry).joinToString(" / ") { it.label }
                        }
                        if (index >= 0) {
                            p { +"${articleText("Chapter")} ${index + 1} / ${chapters.size}" }
                        }
                        if (mode == SpaceMode.REVIEW) {
                            span {
                                className = ClassName("space-badge is-emphasis")
                                +articleText("Previewing the review version")
                            }
                        }
                        ArticleContentRenderer {
                            content = chapter.article.content
                            annotationTarget =
                                chapter.article.publishedRevisionId?.let {
                                    AnnotationTarget(chapter.article.id, it, id, entry, release.id, mode == SpaceMode.REVIEW)
                                }
                        }
                        div {
                            className = ClassName("space-reader-nav")
                            a {
                                href = "#" + link(id, mode, release = release.id)
                                +articleText("Back to directory")
                            }
                            chapters.getOrNull(index - 1)?.let { previous ->
                                a {
                                    href = "#" + link(id, mode, previous.id, release.id)
                                    +"${articleText("Previous")}: ${previous.label}"
                                }
                            }
                            chapters.getOrNull(index + 1)?.let { next ->
                                a {
                                    href = "#" + link(id, mode, next.id, release.id)
                                    +"${articleText("Next")}: ${next.label}"
                                }
                            }
                        }
                    } else {
                        div {
                            className = ClassName("space-collection space-public-directory")
                            p {
                                className = ClassName("space-public-count")
                                +"${articleText("Chapter count")} ${chapters.size} 章"
                            }
                            if (chapters.isEmpty()) {
                                p { +articleText("This space has no chapters yet.") }
                            } else {
                                p {
                                    className = ClassName("space-public-start")
                                    a {
                                        href = "#" + link(id, mode, chapters.first().id, release.id)
                                        +articleText("Start reading")
                                    }
                                }
                            }
                            outline.forEach { (depth, item) ->
                                p {
                                    className =
                                        ClassName(
                                            if (item.articleId == null) "space-public-group" else "space-public-chapter",
                                        )
                                    val name = "— ".repeat(depth) + item.label
                                    if (item.articleId == null) {
                                        +name
                                    } else {
                                        a {
                                            href = "#" + link(id, mode, item.id, release.id)
                                            +name
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                mode == SpaceMode.MANAGE && !session.isLoggedIn -> {
                    p {
                        a {
                            href = "#/login"
                            +articleText("Log in to open the workspace")
                        }
                    }
                }
            }
        }
    }

private enum class SpaceStage { DRAFT, IN_REVIEW, APPROVED, PUBLISHED }

private val SpaceWorkspace.stage: SpaceStage
    get() =
        when (review?.state) {
            SpaceReviewState.PENDING -> SpaceStage.IN_REVIEW
            SpaceReviewState.APPROVED -> SpaceStage.APPROVED
            SpaceReviewState.PUBLISHED -> SpaceStage.PUBLISHED
            else -> SpaceStage.DRAFT
        }

private val SpaceWorkspace.stageHint: String
    get() =
        when {
            review?.state == SpaceReviewState.CHANGES_REQUESTED -> "Changes were requested. Adjust the directory and submit again."
            stage == SpaceStage.IN_REVIEW -> "The directory is submitted and waiting for a reviewer."
            stage == SpaceStage.APPROVED -> "The review passed. You can publish it to readers."
            stage == SpaceStage.PUBLISHED -> "Readers see this directory now."
            else -> "The directory is still a draft. Only you and invited members can see it."
        }

private fun roleLabel(role: SpaceRole?): String = role?.let { articleText(it.name) } ?: "—"

private fun versionLabel(choice: SpaceArticleChoice): String {
    val time =
        choice.createdAt
            ?.toString()
            ?.take(16)
            ?.replace('T', ' ')
    val base = if (time != null) "${articleText("Saved at")} $time" else articleText("Version time unknown")
    return if (choice.published) "$base · ${articleText("Published version")}" else base
}

private fun changeLabel(change: SpaceChange): String =
    when (change.kind) {
        SpaceChangeKind.TITLE -> {
            "${articleText("Title changed")}：${change.before ?: "—"} → ${change.after ?: change.label}"
        }

        SpaceChangeKind.VISIBILITY -> {
            articleText(if (change.after == "true") "Now public" else "Now private")
        }

        SpaceChangeKind.DISCOVERABLE -> {
            articleText(if (change.after == "true") "Added to the article feed" else "Removed from the article feed")
        }

        SpaceChangeKind.ADDED -> {
            "${articleText("Added")}《${change.label}》"
        }

        SpaceChangeKind.REMOVED -> {
            "${articleText("Removed entry")}《${change.label}》"
        }

        SpaceChangeKind.RENAMED -> {
            "${articleText("Renamed")}：${change.before ?: "—"} → ${change.after ?: change.label}"
        }

        SpaceChangeKind.MOVED -> {
            "${articleText("Moved entry")}《${change.label}》"
        }

        SpaceChangeKind.VERSION -> {
            "${articleText("Version changed")}《${change.label}》"
        }

        SpaceChangeKind.TAGS -> {
            "${articleText("Tags changed")}：${change.after?.ifEmpty { "—" } ?: "—"}"
        }
    }
