package com.github.woodsmarshes.web.pages

import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationTarget
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleBookmark
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceEntry
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceReviewState
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceRole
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import react.FC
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
import react.useEffect
import react.useRef
import react.useState
import web.cssom.ClassName
import web.html.InputType
import web.html.checkbox
import kotlin.uuid.Uuid

val ArticleSpacePage =
    FC<Props> {
        val session = useCurrentContext()
        val url = Router.currentPath().substringBefore('?')
        val parts = url.split('/').filter(String::isNotEmpty)
        val id = parts.getOrNull(1)?.let(Uuid::parseOrNull)
        val mode = if (url == "/feed") "feed" else parts.getOrNull(2) ?: "list"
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
        var tag by useState("")
        var edited by useState<SpaceEntry?>(null)
        var tags by useState("")
        var tagsFor by useState<Uuid?>(null)
        useEffect(key, session.initialized) {
            if (!session.initialized) return@useEffect
            scope.current = this
            edited = null
            tagsFor = null
            launch { controller.state.collect { copiedState = controller to it } }
            when {
                mode == "feed" -> controller.feed(null)
                id == null -> controller.list(session.isLoggedIn)
                mode == "manage" && session.isLoggedIn -> controller.manage(id)
                mode != "manage" -> controller.read(id, entry, revision, mode == "restricted" || mode == "review")
            }
        }

        fun run(action: suspend () -> Unit) {
            scope.current?.launch { action() }
        }

        fun link(
            space: Uuid,
            section: String,
            item: Uuid? = null,
            release: Uuid? = null,
        ): String =
            "/spaces/$space/$section" +
                if (item != null) "/$item" + (release?.let { "/$it" } ?: "") else release?.let { "?release=$it" }.orEmpty()
        val bookmarksRepository = koinInject<ArticleAnnotationRepository>()
        var bookmarks by useState<Pair<Long, List<ArticleBookmark>>?>(null)
        var bookmarksError by useState(false)
        val workspace = state.workspace
        val draft = state.draft
        val release = state.release
        val chapter = state.chapter
        div {
            className = ClassName("layout-main article-view")
            a {
                href = "#/"
                +"Articles"
            }
            if (id != null || mode == "feed") {
                p {
                    a {
                        href = "#/spaces"
                        +"Spaces"
                    }
                }
            }
            h1 { +(release?.manifest?.title ?: if (mode == "feed") "Article feed" else "Spaces") }
            if (state.busy) p { +"Loading…" }
            state.error?.let { message -> p { +message } }
            when {
                mode == "feed" -> {
                    input {
                        value = tag
                        placeholder = "Filter by tag"
                        onChange = { tag = it.target.value }
                    }
                    button {
                        disabled = state.busy
                        onClick = { run { controller.feed(tag.trim().ifEmpty { null }) } }
                        +"Filter"
                    }
                    state.feed.forEach { item ->
                        p {
                            val space = item.spaceId
                            a {
                                href = "#" + if (space != null) link(space, "public", item.entryId) else "/articles/${item.id}"
                                +item.title
                            }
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
                                    onClick = {
                                        run {
                                            controller.getTags(item.id)?.let {
                                                tags = it.joinToString()
                                                tagsFor = item.id
                                            }
                                        }
                                    }
                                    +"Tags"
                                }
                            }
                        }
                    }
                    tagsFor?.let { article ->
                        p {
                            input {
                                value = tags
                                placeholder = "Tags (comma separated)"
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
                                +"Save tags"
                            }
                        }
                    }
                    if (state.cursor != null) {
                        button {
                            disabled = state.busy
                            onClick = { run { controller.feed(state.filter, true) } }
                            +"More"
                        }
                    }
                }

                id == null -> {
                    p {
                        a {
                            href = "#/feed"
                            +"Article feed"
                        }
                    }
                    if (session.isLoggedIn) {
                        button {
                            onClick = {
                                run {
                                    try {
                                        bookmarks = session.generation to bookmarksRepository.bookmarks()
                                        bookmarksError = false
                                    } catch (error: CancellationException) {
                                        throw error
                                    } catch (_: Exception) {
                                        bookmarksError = true
                                    }
                                }
                            }
                            +"Bookmarks"
                        }
                        if (bookmarksError) p { +"Could not load bookmarks." }
                        bookmarks?.takeIf { it.first == session.generation }?.second?.let { saved ->
                            if (saved.isEmpty()) p { +"No bookmarks yet." }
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
                    if (session.isLoggedIn) {
                        input {
                            value = title
                            placeholder = "Space title"
                            onChange = { title = it.target.value }
                        }
                        button {
                            disabled = state.busy || title.isBlank()
                            onClick = { run { controller.create(title)?.let { Router.navigate(link(it, "manage")) } } }
                            +"Create space"
                        }
                        h2 { +"My spaces" }
                        state.mySpaces.forEach { space ->
                            p {
                                a {
                                    href = "#" + link(space.id, "manage")
                                    +space.title
                                }
                            }
                        }
                    }
                    h2 { +"Public spaces" }
                    state.publicSpaces.forEach { space ->
                        p {
                            a {
                                href = "#" + link(space.id, "public")
                                +space.title
                            }
                        }
                    }
                }

                mode == "manage" && workspace != null -> {
                    p { +"Workspace · ${workspace.role}" }
                    button {
                        disabled = state.busy
                        onClick = { run { controller.manage(id) } }
                        +"Reload workspace"
                    }
                    if (workspace.published != null) {
                        p {
                            a {
                                href = "#" + link(id, "restricted")
                                +"Read published space"
                            }
                        }
                    }
                    if (draft != null) {
                        p {
                            input {
                                value = draft.title
                                placeholder = "Space title"
                                onChange = { controller.change(draft.copy(title = it.target.value)) }
                            }
                        }
                        if (workspace.role == SpaceRole.OWNER) {
                            label {
                                input {
                                    type = InputType.checkbox
                                    checked = draft.isPublic
                                    onChange = { controller.change(draft.copy(isPublic = it.target.checked, discoverable = false)) }
                                }
                                +"Public"
                            }
                            label {
                                input {
                                    type = InputType.checkbox
                                    checked = draft.discoverable
                                    disabled = !draft.isPublic
                                    onChange = { controller.change(draft.copy(discoverable = it.target.checked)) }
                                }
                                +"Include in article feed"
                            }
                        }
                        p {
                            button {
                                disabled = state.busy
                                onClick = { edited = SpaceEntry(Uuid.random(), "") }
                                +"Add group"
                            }
                            val choice = state.choices.firstOrNull { c -> draft.entries.none { it.articleId == c.articleId } }
                            button {
                                disabled = state.busy || choice == null
                                onClick =
                                    {
                                        choice?.let {
                                            edited =
                                                SpaceEntry(Uuid.random(), it.title, articleId = it.articleId, revisionId = it.revisionId)
                                        }
                                    }
                                +"Add chapter"
                            }
                        }
                        draft.outline().forEach { (depth, item) ->
                            p {
                                +("— ".repeat(depth) + item.label + " ")
                                button {
                                    onClick = { edited = item }
                                    +"Edit"
                                }
                                button {
                                    onClick = { controller.change(draft.moveEntry(item.id, -1)) }
                                    +"Up"
                                }
                                button {
                                    onClick = { controller.change(draft.moveEntry(item.id, 1)) }
                                    +"Down"
                                }
                                button {
                                    disabled = draft.entries.any { it.parentId == item.id }
                                    onClick = { controller.change(draft.copy(entries = draft.entries.filterNot { it.id == item.id })) }
                                    +"Remove"
                                }
                            }
                        }
                        edited?.let { item ->
                            div {
                                h2 { +(if (item.articleId == null) "Group" else "Chapter") }
                                input {
                                    value = item.label
                                    placeholder = "Name"
                                    onChange = { edited = item.copy(label = it.target.value) }
                                }
                                label {
                                    +"Parent "
                                    select {
                                        value = item.parentId?.toString() ?: ""
                                        onChange = { edited = item.copy(parentId = Uuid.parseOrNull(it.target.value)) }
                                        option {
                                            value = ""
                                            +"Root"
                                        }
                                        draft
                                            .outline()
                                            .filter {
                                                (
                                                    _,
                                                    group,
                                                ),
                                                ->
                                                group.articleId == null &&
                                                    draft.breadcrumb(group.id).none {
                                                        it.id == item.id
                                                    }
                                            }.forEach {
                                                (
                                                    depth,
                                                    group,
                                                ),
                                                ->
                                                option {
                                                    value = group.id.toString()
                                                    +("— ".repeat(depth) + group.label)
                                                }
                                            }
                                    }
                                }
                                if (item.articleId != null) {
                                    label {
                                        +"Article version "
                                        select {
                                            value = item.revisionId.toString()
                                            val fresh = draft.entries.none { it.id == item.id }
                                            val choices =
                                                state.choices.filter { candidate ->
                                                    if (fresh) {
                                                        draft.entries.none {
                                                            it.articleId == candidate.articleId
                                                        }
                                                    } else {
                                                        candidate.articleId == item.articleId
                                                    }
                                                }
                                            onChange = { event ->
                                                choices
                                                    .find {
                                                        it.revisionId.toString() == event.target.value
                                                    }?.let {
                                                        edited =
                                                            item.copy(
                                                                articleId = it.articleId,
                                                                revisionId = it.revisionId,
                                                                label = if (fresh) it.title else item.label,
                                                            )
                                                    }
                                            }
                                            choices.forEach {
                                                option {
                                                    value = it.revisionId.toString()
                                                    +"${it.title} · ${it.revisionId.toString().take(8)}"
                                                }
                                            }
                                        }
                                    }
                                    input {
                                        defaultValue = item.tags.joinToString()
                                        placeholder = "Tags (comma separated)"
                                        onChange = {
                                            edited =
                                                item.copy(
                                                    tags =
                                                        it.target.value
                                                            .split(',')
                                                            .map(String::trim)
                                                            .filter(String::isNotEmpty),
                                                )
                                        }
                                    }
                                }
                                button {
                                    disabled = item.label.isBlank() || state.busy
                                    onClick = {
                                        controller.change(draft.withEntry(item))
                                        edited = null
                                    }
                                    +"Apply"
                                }
                                button {
                                    onClick = { edited = null }
                                    +"Cancel"
                                }
                            }
                        }
                        p {
                            button {
                                disabled = state.busy
                                onClick = { run { controller.save(id) } }
                                +"Save directory"
                            }
                            button {
                                disabled = state.busy
                                onClick = { run { controller.submit(id) } }
                                +"Submit directory for review"
                            }
                        }
                    }
                    workspace.review?.let { review ->
                        h2 { +"Review · ${review.state}" }
                        review.changes(workspace.published).forEach { message -> p { +message } }
                        review.manifest.outline().filter { it.second.articleId != null }.forEach { (depth, item) ->
                            p {
                                a {
                                    href = "#" + link(id, "review", item.id, review.id)
                                    +("— ".repeat(depth) + item.label)
                                }
                            }
                        }
                        val canReview =
                            workspace.role == SpaceRole.REVIEWER ||
                                (workspace.role == SpaceRole.OWNER && workspace.members.none { it.role == SpaceRole.REVIEWER })
                        if (review.state != SpaceReviewState.PUBLISHED && canReview) {
                            button {
                                disabled = state.busy
                                onClick = { run { controller.decide(id, true) } }
                                +"Approve"
                            }
                            button {
                                disabled = state.busy
                                onClick = { run { controller.decide(id, false) } }
                                +"Request changes"
                            }
                        }
                        if (workspace.role == SpaceRole.OWNER && review.state == SpaceReviewState.APPROVED) {
                            button {
                                disabled = state.busy
                                onClick = { run { controller.publish(id) } }
                                +"Publish space"
                            }
                        }
                    }
                    if (workspace.role == SpaceRole.OWNER) {
                        h2 { +"Members" }
                        input {
                            value = username
                            placeholder = "Username"
                            onChange = { username = it.target.value }
                        }
                        listOf(SpaceRole.EDITOR, SpaceRole.REVIEWER, SpaceRole.READER, null).forEach { role ->
                            button {
                                disabled = state.busy || username.isBlank()
                                onClick = { run { controller.member(id, username, role) } }
                                +(role?.name ?: "Remove access")
                            }
                        }
                        workspace.members.forEach { p { +"${it.username} · ${it.role}" } }
                    }
                }

                release != null -> {
                    val outline = release.manifest.outline()
                    if (chapter != null && entry != null) {
                        p { +release.manifest.breadcrumb(entry).joinToString(" / ") { it.label } }
                        p {
                            a {
                                href = "#" + link(id, mode, release = release.id)
                                +"Directory"
                            }
                        }
                        h2 { +chapter.article.title }
                        ArticleContentRenderer {
                            content = chapter.article.content
                            annotationTarget =
                                chapter.article.publishedRevisionId?.let {
                                    AnnotationTarget(chapter.article.id, it, id, entry, release.id, mode == "review")
                                }
                        }
                        val chapters = outline.map { it.second }.filter { it.articleId != null }
                        val index = chapters.indexOfFirst { it.id == entry }
                        listOf("Previous" to chapters.getOrNull(index - 1), "Next" to chapters.getOrNull(index + 1)).forEach {
                            (
                                direction,
                                item,
                            ),
                            ->
                            item?.let {
                                p {
                                    a {
                                        href = "#" + link(id, mode, item.id, release.id)
                                        +"$direction: ${item.label}"
                                    }
                                }
                            }
                        }
                    } else {
                        outline.forEach { (depth, item) ->
                            p {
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

                mode == "manage" && !session.isLoggedIn -> {
                    p {
                        a {
                            href = "#/login"
                            +"Log in to open the workspace"
                        }
                    }
                }
            }
        }
    }
