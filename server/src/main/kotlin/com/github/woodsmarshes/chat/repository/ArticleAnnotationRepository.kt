package com.github.woodsmarshes.chat.repository

import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationAction
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationCommand
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationMessage
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationReplies
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationTarget
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationView
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleAnnotation
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleBookmark
import com.github.woodsmarshes.chat.core.contract.dto.article.TextAnchor
import com.github.woodsmarshes.chat.core.contract.dto.article.TextSelection
import com.github.woodsmarshes.chat.core.contract.serialization.ProjectJson
import com.github.woodsmarshes.chat.core.model.UserRole
import com.github.woodsmarshes.chat.core.model.error.ArticleError
import com.github.woodsmarshes.chat.exceptions.AppException
import com.github.woodsmarshes.chat.repository.database.schema.ArticlePublications
import com.github.woodsmarshes.chat.repository.database.schema.ArticleRevisions
import com.github.woodsmarshes.chat.repository.database.schema.Articles
import com.github.woodsmarshes.chat.repository.database.schema.Users
import com.github.woodsmarshes.chat.utils.dbQuery
import com.github.woodsmarshes.chat.utils.readSnapshot
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.RowNumber
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.alias
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.count
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greaterEq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.isNotNull
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.jdbc.andWhere
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.insertIgnore
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.security.MessageDigest
import java.util.HexFormat
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid
import com.github.woodsmarshes.chat.repository.database.schema.ArticleAnnotationMessages as Messages
import com.github.woodsmarshes.chat.repository.database.schema.ArticleAnnotationReports as Reports
import com.github.woodsmarshes.chat.repository.database.schema.ArticleAnnotationRequests as Requests
import com.github.woodsmarshes.chat.repository.database.schema.ArticleAnnotations as Threads
import com.github.woodsmarshes.chat.repository.database.schema.ArticleReactions as Reactions

class ArticleAnnotationRepository(
    private val spaces: ArticleSpaceRepository,
) {
    private data class Access(
        val scope: String,
        val document: AnnotationDocument,
        val maintainer: Boolean,
        val visible: (Uuid) -> Boolean,
        val allowedReleases: Set<Uuid>?,
        val sharePath: String?,
    )

    suspend fun list(
        target: AnnotationTarget,
        actor: Uuid?,
        before: Uuid? = null,
    ): AnnotationView =
        readSnapshot {
            view(access(target, actor), target.revisionId, actor, before)
        }

    suspend fun apply(
        target: AnnotationTarget,
        actor: Uuid,
        command: AnnotationCommand,
    ): AnnotationView =
        dbQuery {
            val access = access(target, actor, lock = true)
            if ((command.text?.length ?: 0) > 4000 || (command.selection?.quote?.length ?: 0) > 1000) invalid()
            if (!recordRequest(actor, "${access.scope}:${target.revisionId}", command)) {
                return@dbQuery view(access, target.revisionId, actor)
            }
            val reaction =
                when (command.action) {
                    AnnotationAction.LIKE, AnnotationAction.UNLIKE -> "like"
                    AnnotationAction.SAVE, AnnotationAction.UNSAVE -> "save"
                    else -> null
                }
            if (reaction != null) {
                if (target.review || access.sharePath == null) fail(ArticleError.NotFound)
                if (command.action in setOf(AnnotationAction.LIKE, AnnotationAction.SAVE)) {
                    Reactions.insertIgnore {
                        it[scope] = access.scope
                        it[Reactions.actor] = actor
                        it[kind] = reaction
                    }
                } else {
                    Reactions.deleteWhere { (scope eq access.scope) and (Reactions.actor eq actor) and (kind eq reaction) }
                }
                return@dbQuery view(access, target.revisionId, actor)
            }

            fun anchor(): TextAnchor =
                command.selection?.takeIf(access.document::withinParagraph)?.let {
                    access.document.anchor(target.revisionId, it)
                } ?: invalid()

            fun message(): String = command.text?.trim()?.takeIf { it.isNotEmpty() } ?: invalid()
            if (command.action in setOf(AnnotationAction.HIGHLIGHT, AnnotationAction.DISCUSS, AnnotationAction.COMMENT)) {
                val full = command.action == AnnotationAction.COMMENT
                val selection = if (full) TextAnchor(target.revisionId, selection = TextSelection(0, 0, 0, "")) else anchor()
                val discussion = command.action != AnnotationAction.HIGHLIGHT
                if (!discussion) {
                    val exists =
                        Threads
                            .selectAll()
                            .where {
                                (Threads.scope eq access.scope) and (Threads.author eq actor) and (Threads.removed eq false) and
                                    (Threads.hidden eq false) and (Threads.discussion eq false)
                            }.any { row ->
                                val current = displayAnchor(access, row, target.revisionId)
                                visible(access, row) && access.document.locate(current, target.revisionId) == selection.selection
                            }
                    if (exists) return@dbQuery view(access, target.revisionId, actor)
                }
                val id =
                    Threads
                        .insert {
                            it[scope] = access.scope
                            it[author] = actor
                            it[originRelease] = target.releaseId
                            it[original] = selection
                            it[anchors] = emptyList()
                            it[Threads.discussion] = discussion
                            it[fullArticle] = full
                        }[Threads.id]
                        .value
                if (discussion) addMessage(id, actor, target.releaseId, message())
            } else {
                val id = command.threadId ?: invalid()
                val thread =
                    Threads
                        .selectAll()
                        .where {
                            (Threads.id eq id) and (Threads.scope eq access.scope) and (Threads.removed eq false)
                        }.forUpdate()
                        .singleOrNull()
                        ?.takeIf { visible(access, it) } ?: fail(ArticleError.NotFound)
                val moderator = canModerate(access, actor)
                if (thread[Threads.hidden] && !moderator) fail(ArticleError.NotFound)
                val owner = thread[Threads.author].value == actor
                val manage = owner || access.maintainer
                when (command.action) {
                    AnnotationAction.REPLY -> {
                        if (!thread[Threads.discussion] || thread[Threads.resolved]) fail(ArticleError.RevisionConflict)
                        addMessage(id, actor, target.releaseId, message())
                    }

                    AnnotationAction.DELETE -> {
                        val messageId = command.messageId
                        if (messageId == null) {
                            if (!owner || thread[Threads.discussion]) fail(ArticleError.PermissionDenied)
                            Threads.update({ Threads.id eq id }) { it[removed] = true }
                        } else {
                            val item =
                                Messages
                                    .selectAll()
                                    .where { (Messages.id eq messageId) and (Messages.thread eq id) }
                                    .singleOrNull() ?: fail(ArticleError.NotFound)
                            if (item[Messages.author].value != actor ||
                                access.allowedReleases?.let { item[Messages.originRelease] !in it } == true
                            ) {
                                fail(ArticleError.PermissionDenied)
                            }
                            Messages.update({ Messages.id eq messageId }) { it[body] = null }
                        }
                    }

                    AnnotationAction.RESOLVE, AnnotationAction.REOPEN -> {
                        if (!manage || !thread[Threads.discussion]) fail(ArticleError.PermissionDenied)
                        Threads.update({ Threads.id eq id }) { it[resolved] = command.action == AnnotationAction.RESOLVE }
                    }

                    AnnotationAction.REPORT -> {
                        Reports.insertIgnore {
                            it[Reports.thread] = id
                            it[Reports.actor] = actor
                        }
                    }

                    AnnotationAction.HIDE, AnnotationAction.RESTORE -> {
                        if (!moderator) fail(ArticleError.PermissionDenied)
                        Threads.update({ Threads.id eq id }) { it[hidden] = command.action == AnnotationAction.HIDE }
                    }

                    AnnotationAction.REATTACH -> {
                        if (!manage || thread[Threads.fullArticle]) fail(ArticleError.PermissionDenied)
                        val next = anchor().copy(originRelease = target.releaseId)
                        val positions = thread[Threads.anchors]
                        if (positions.size >= 64 && positions.none { it.revisionId == next.revisionId }) fail(ArticleError.RevisionConflict)
                        Threads.update({ Threads.id eq id }) {
                            it[anchors] =
                                positions.filterNot { old -> old.revisionId == next.revisionId } + next
                        }
                    }

                    else -> {
                        invalid()
                    }
                }
            }
            view(access, target.revisionId, actor)
        }

    private fun recordRequest(
        actor: Uuid,
        path: String,
        command: AnnotationCommand,
    ): Boolean {
        Users
            .selectAll()
            .where { Users.id eq actor }
            .forUpdate()
            .singleOrNull() ?: fail(ArticleError.NotFound)
        val signature =
            HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(
                    ProjectJson.encodeToString(AnnotationCommand.serializer(), command).encodeToByteArray(),
                ),
            )
        val inserted =
            Requests
                .insertIgnore {
                    it[Requests.actor] = actor
                    it[request] = command.requestId
                    it[Requests.target] = path
                    it[digest] = signature
                }.insertedCount
        if (inserted == 0) {
            val saved = Requests.selectAll().where { (Requests.actor eq actor) and (Requests.request eq command.requestId) }.single()
            if (saved[Requests.target] != path || saved[Requests.digest] != signature) fail(ArticleError.RevisionConflict)
            return false
        }

        val minimum = Clock.System.now() - 1.minutes
        if (Requests.selectAll().where { (Requests.actor eq actor) and (Requests.createdAt greaterEq minimum) }.count() > 30) {
            fail(ArticleError.AnnotationRateLimit)
        }
        return true
    }

    private fun addMessage(
        id: Uuid,
        actor: Uuid,
        release: Uuid?,
        text: String,
    ) {
        Messages.insert {
            it[thread] = id
            it[author] = actor
            it[originRelease] = release
            it[body] = text
        }
    }

    private fun access(
        target: AnnotationTarget,
        actor: Uuid?,
        lock: Boolean = false,
    ): Access {
        val (articleId, revision, space, entry, release, review) = target
        var manager = false
        var visibility: (Uuid) -> Boolean = { true }
        var releases: Set<Uuid>? = null
        var sharePath: String? = null
        val scope =
            if (space == null) {
                if (entry != null || release != null || review) invalid()
                sharePath = "/#/articles/$articleId"
                "article:$articleId"
            } else {
                if (entry == null || release == null) invalid()
                val (chapter, manages) = spaces.annotationAccess(space, entry, release, actor, review, lock)
                if (chapter.articleId != articleId || chapter.revisionId != revision) fail(ArticleError.NotFound)
                manager = manages
                if (!review && spaces.isPublicAnnotationEntry(space, entry, release)) sharePath = "/#/spaces/$space/public/$entry"
                val visible = spaces.annotationRevisions(space, entry, articleId, actor, review, release, revision)
                visibility = visible.values.toSet()::contains
                releases = visible.keys
                if (review) "review:$space:$entry:$release" else "chapter:$space:$entry:$articleId"
            }
        val article =
            Articles
                .selectAll()
                .where { (Articles.id eq articleId) and Articles.deletedAt.isNull() }
                .let { if (lock) it.forUpdate() else it }
                .singleOrNull() ?: fail(ArticleError.NotFound)
        if (space == null) {
            if (article[Articles.publishedRevisionId] != revision) fail(ArticleError.NotFound)
            manager = actor != null && actor == article[Articles.authorId].value
            val publicRevisions =
                ArticlePublications
                    .selectAll()
                    .where { ArticlePublications.articleId eq articleId }
                    .map { it[ArticlePublications.revisionId].value }
                    .toSet() + revision
            visibility = publicRevisions::contains
        }
        val snapshot =
            ArticleRevisions
                .selectAll()
                .where { (ArticleRevisions.id eq revision) and (ArticleRevisions.articleId eq articleId) }
                .singleOrNull()
                ?.get(ArticleRevisions.snapshot) ?: fail(ArticleError.NotFound)
        return Access(scope, AnnotationDocument(snapshot.content), manager, visibility, releases, sharePath)
    }

    private fun displayAnchor(
        access: Access,
        row: ResultRow,
        revision: Uuid,
    ): TextAnchor {
        val original = row[Threads.original]
        val anchors =
            row[Threads.anchors].filter {
                access.visible(it.revisionId) &&
                    (access.allowedReleases == null || (it.originRelease ?: row[Threads.originRelease]) in access.allowedReleases)
            }
        return anchors.find { it.revisionId == revision }
            ?: original.takeIf { it.revisionId == revision }
            ?: anchors.lastOrNull()
            ?: original
    }

    private fun visible(
        access: Access,
        row: ResultRow,
    ): Boolean =
        (access.allowedReleases == null || row[Threads.originRelease] in access.allowedReleases) &&
            access.visible(row[Threads.original].revisionId)

    suspend fun bookmarks(actor: Uuid): List<ArticleBookmark> =
        dbQuery {
            Reactions.selectAll().where { (Reactions.actor eq actor) and (Reactions.kind eq "save") }.mapNotNull { row ->
                val parts = row[Reactions.scope].split(':')
                val id = parts.lastOrNull()?.let(Uuid::parseOrNull) ?: return@mapNotNull null
                when (parts.first()) {
                    "article" -> {
                        val article = Articles.selectAll().where { (Articles.id eq id) and Articles.deletedAt.isNull() }.singleOrNull()
                        val revision = article?.get(Articles.publishedRevisionId) ?: return@mapNotNull null
                        val snapshot = ArticleRevisions.selectAll().where { ArticleRevisions.id eq revision }.singleOrNull()
                        val authorId = article[Articles.authorId].value
                        val authorRow = Users.selectAll().where { Users.id eq authorId }.singleOrNull()
                        val authorName = authorRow?.let { row -> row[Users.displayName]?.takeIf { it.isNotBlank() } ?: row[Users.username] }
                        snapshot?.let {
                            ArticleBookmark(
                                id = id,
                                title = it[ArticleRevisions.snapshot].title,
                                authorId = authorId,
                                authorName = authorName,
                            )
                        }
                    }

                    "chapter" -> {
                        val space = parts.getOrNull(1)?.let(Uuid::parseOrNull) ?: return@mapNotNull null
                        val entry = parts.getOrNull(2)?.let(Uuid::parseOrNull) ?: return@mapNotNull null
                        val chapter = spaces.currentPublicBookmark(space, entry, id) ?: return@mapNotNull null
                        val info = spaces.publicBookmarkSpaceInfo(space)
                        val exists = Articles.selectAll().where { (Articles.id eq id) and Articles.deletedAt.isNull() }.any()
                        if (exists) {
                            ArticleBookmark(
                                id = id,
                                title = chapter.label,
                                spaceId = space,
                                entryId = entry,
                                spaceTitle = info?.first,
                                authorName = info?.second,
                            )
                        } else {
                            null
                        }
                    }

                    else -> {
                        null
                    }
                }
            }
        }

    suspend fun replies(
        target: AnnotationTarget,
        actor: Uuid?,
        thread: Uuid,
        before: Uuid?,
    ): AnnotationReplies =
        readSnapshot {
            val access = access(target, actor)
            val row =
                Threads
                    .selectAll()
                    .where { (Threads.id eq thread) and (Threads.scope eq access.scope) and (Threads.removed eq false) }
                    .singleOrNull()
                    ?.takeIf { visible(access, it) } ?: fail(ArticleError.NotFound)
            if (row[Threads.hidden] && !canModerate(access, actor)) fail(ArticleError.NotFound)
            val page =
                (Messages innerJoin Users)
                    .selectAll()
                    .where { Messages.thread eq thread }
                    .apply {
                        if (before != null) andWhere { Messages.id less before }
                        access.allowedReleases?.let { allowed -> andWhere { Messages.originRelease inList allowed } }
                    }.orderBy(Messages.id, SortOrder.DESC)
                    .limit(41)
                    .map {
                        AnnotationMessage(it[Messages.id].value, it[Users.username], it[Messages.body], actor == it[Messages.author].value)
                    }
            val items = page.take(40).asReversed()
            AnnotationReplies(items, items.firstOrNull()?.id?.takeIf { page.size > 40 })
        }

    suspend fun authorizeForward(
        target: AnnotationTarget,
        actor: Uuid,
        command: AnnotationCommand,
    ): String =
        dbQuery {
            val access = access(target, null, lock = true)
            val path = access.sharePath ?: fail(ArticleError.NotFound)
            recordRequest(actor, "forward:${access.scope}:${target.revisionId}", command)
            path
        }

    private fun canModerate(
        access: Access,
        actor: Uuid?,
    ): Boolean =
        access.maintainer || (
            actor != null &&
                Users
                    .selectAll()
                    .where { Users.id eq actor }
                    .singleOrNull()
                    ?.get(Users.role) == UserRole.ADMIN
        )

    private fun view(
        access: Access,
        revision: Uuid,
        actor: Uuid?,
        before: Uuid? = null,
    ): AnnotationView {
        val moderator = canModerate(access, actor)
        val candidates =
            (Threads innerJoin Users)
                .selectAll()
                .where { (Threads.scope eq access.scope) and (Threads.removed eq false) }
                .apply {
                    if (before != null) andWhere { Threads.id less before }
                    if (!moderator) andWhere { Threads.hidden eq false }
                    access.allowedReleases?.let { allowed -> andWhere { Threads.originRelease inList allowed } }
                }.orderBy(Threads.id, SortOrder.DESC)
                .asSequence()
                .filter { visible(access, it) }
                .take(31)
                .toList()
        val threads = candidates.take(30)
        val ids = threads.map { it[Threads.id].value }
        val position =
            RowNumber()
                .over()
                .partitionBy(Messages.thread)
                .orderBy(Messages.id, SortOrder.DESC)
                .alias("position_in_thread")
        val count =
            Messages.body
                .count()
                .over()
                .partitionBy(Messages.thread)
                .alias("live_count")
        val ranked =
            (Messages innerJoin Users)
                .select(Messages.id, Messages.thread, Users.username, Messages.author, Messages.body, position, count)
                .where { Messages.thread inList ids }
                .apply { access.allowedReleases?.let { allowed -> andWhere { Messages.originRelease inList allowed } } }
                .alias("ranked_messages")
        val messages =
            ranked
                .select(
                    ranked[Messages.id],
                    ranked[Messages.thread],
                    ranked[Users.username],
                    ranked[Messages.author],
                    ranked[Messages.body],
                    ranked[count],
                ).where {
                    ranked[position] lessEq
                        41L
                }.orderBy(ranked[Messages.id], SortOrder.DESC)
                .groupBy { it[ranked[Messages.thread]].value }
        val commenters =
            Messages
                .select(Messages.thread, Messages.author)
                .withDistinct()
                .where { (Messages.thread inList ids) and Messages.body.isNotNull() }
                .apply { access.allowedReleases?.let { allowed -> andWhere { Messages.originRelease inList allowed } } }
                .groupBy({ it[Messages.thread].value }, { it[Messages.author].value })
        val reportCount = Reports.actor.count()
        val reports =
            if (moderator && ids.isNotEmpty()) {
                Reports
                    .select(Reports.thread, reportCount)
                    .where { Reports.thread inList ids }
                    .groupBy(Reports.thread)
                    .associate { it[Reports.thread].value to it[reportCount].toInt() }
            } else {
                emptyMap()
            }
        val marks =
            threads.map { row ->
                val original = row[Threads.original]
                val anchor = displayAnchor(access, row, revision)
                val owner = actor == row[Threads.author].value
                val id = row[Threads.id].value
                val page = messages[id].orEmpty()
                val replies =
                    page.take(40).asReversed().map {
                        AnnotationMessage(
                            it[ranked[Messages.id]].value,
                            it[ranked[Users.username]],
                            it[ranked[Messages.body]],
                            actor == it[ranked[Messages.author]].value,
                        )
                    }
                ArticleAnnotation(
                    id,
                    row[Users.username],
                    original,
                    if (row[Threads.fullArticle] || row[Threads.hidden]) null else access.document.locate(anchor, revision),
                    row[Threads.discussion],
                    row[Threads.resolved],
                    owner || access.maintainer,
                    owner && !row[Threads.discussion],
                    replies,
                    fullArticle = row[Threads.fullArticle],
                    hidden = row[Threads.hidden],
                    reportCount = reports[id] ?: 0,
                    isMine = owner,
                    commenters = commenters[id].orEmpty(),
                    messageCount = page.firstOrNull()?.get(ranked[count])?.toInt() ?: 0,
                    olderMessage = replies.firstOrNull()?.id?.takeIf { page.size > 40 },
                )
            }
        val reactions = Reactions.selectAll().where { Reactions.scope eq access.scope }
        val likes = Reactions.selectAll().where { (Reactions.scope eq access.scope) and (Reactions.kind eq "like") }.count()
        val saves = Reactions.selectAll().where { (Reactions.scope eq access.scope) and (Reactions.kind eq "save") }.count()
        val mine = if (actor == null) emptySet() else reactions.andWhere { Reactions.actor eq actor }.map { it[Reactions.kind] }.toSet()
        return AnnotationView(
            marks,
            actor != null,
            "like" in mine,
            "save" in mine,
            likes,
            saves,
            access.sharePath,
            moderator,
            threads
                .lastOrNull()
                ?.get(Threads.id)
                ?.value
                ?.takeIf { candidates.size > 30 },
        )
    }
}

private fun invalid(): Nothing = fail(ArticleError.InvalidAnnotation)

private fun fail(error: ArticleError): Nothing = throw AppException(error)
