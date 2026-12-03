package com.github.woodsmarshes.chat.repository

import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationAction
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationCommand
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationMessage
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationTarget
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationView
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleAnnotation
import com.github.woodsmarshes.chat.core.contract.dto.article.TextAnchor
import com.github.woodsmarshes.chat.core.contract.serialization.ProjectJson
import com.github.woodsmarshes.chat.core.model.error.ArticleError
import com.github.woodsmarshes.chat.exceptions.AppException
import com.github.woodsmarshes.chat.repository.database.schema.ArticlePublications
import com.github.woodsmarshes.chat.repository.database.schema.ArticleRevisions
import com.github.woodsmarshes.chat.repository.database.schema.Articles
import com.github.woodsmarshes.chat.repository.database.schema.Users
import com.github.woodsmarshes.chat.utils.dbQuery
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.insertIgnore
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.security.MessageDigest
import java.util.HexFormat
import kotlin.uuid.Uuid
import com.github.woodsmarshes.chat.repository.database.schema.ArticleAnnotationMessages as Messages
import com.github.woodsmarshes.chat.repository.database.schema.ArticleAnnotationRequests as Requests
import com.github.woodsmarshes.chat.repository.database.schema.ArticleAnnotations as Threads

class ArticleAnnotationRepository(
    private val spaces: ArticleSpaceRepository,
) {
    private data class Access(
        val scope: String,
        val document: AnnotationDocument,
        val maintainer: Boolean,
        val visible: (Uuid) -> Boolean,
        val allowedReleases: Set<Uuid>?,
    )

    suspend fun list(
        target: AnnotationTarget,
        actor: Uuid?,
    ): AnnotationView =
        dbQuery {
            view(access(target, actor), target.revisionId, actor)
        }

    suspend fun apply(
        target: AnnotationTarget,
        actor: Uuid,
        command: AnnotationCommand,
    ): AnnotationView =
        dbQuery {
            val access = access(target, actor)
            if ((command.text?.length ?: 0) > 4000 || (command.selection?.quote?.length ?: 0) > 1000) invalid()
            val signature =
                HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(
                        ProjectJson.encodeToString(AnnotationCommand.serializer(), command).encodeToByteArray(),
                    ),
                )
            val path = "${access.scope}:${target.revisionId}"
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
                return@dbQuery view(access, target.revisionId, actor)
            }

            fun anchor(): TextAnchor = command.selection?.let { access.document.anchor(target.revisionId, it) } ?: invalid()

            fun message(): String = command.text?.trim()?.takeIf { it.isNotEmpty() } ?: invalid()
            if (command.action in setOf(AnnotationAction.HIGHLIGHT, AnnotationAction.DISCUSS)) {
                val selection = anchor()
                val discussion = command.action == AnnotationAction.DISCUSS
                val id =
                    Threads
                        .insert {
                            it[scope] = access.scope
                            it[author] = actor
                            it[originRelease] = target.releaseId
                            it[original] = selection
                            it[anchors] = emptyList()
                            it[Threads.discussion] = discussion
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

                    AnnotationAction.REATTACH -> {
                        if (!manage) fail(ArticleError.PermissionDenied)
                        val next = anchor()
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
    ): Access {
        val (articleId, revision, space, entry, release, review) = target
        var manager = false
        var visibility: (Uuid) -> Boolean = { true }
        var releases: Set<Uuid>? = null
        val scope =
            if (space == null) {
                if (entry != null || release != null || review) invalid()
                "article:$articleId"
            } else {
                if (entry == null || release == null) invalid()
                val (chapter, manages) = spaces.annotationAccess(space, entry, release, actor, review)
                if (chapter.articleId != articleId || chapter.revisionId != revision) fail(ArticleError.NotFound)
                manager = manages
                val visible = spaces.annotationRevisions(space, entry, articleId, actor, review, release, revision)
                visibility = visible.values.toSet()::contains
                releases = visible.keys
                if (review) "review:$space:$entry:$release" else "chapter:$space:$entry:$articleId"
            }
        val article =
            Articles
                .selectAll()
                .where { (Articles.id eq articleId) and Articles.deletedAt.isNull() }
                .forUpdate()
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
        return Access(scope, AnnotationDocument(snapshot.content), manager, visibility, releases)
    }

    private fun visible(
        access: Access,
        row: ResultRow,
    ): Boolean =
        (access.allowedReleases == null || row[Threads.originRelease] in access.allowedReleases) &&
            access.visible(row[Threads.original].revisionId)

    private fun view(
        access: Access,
        revision: Uuid,
        actor: Uuid?,
    ): AnnotationView {
        val threads =
            (Threads innerJoin Users)
                .selectAll()
                .where { (Threads.scope eq access.scope) and (Threads.removed eq false) }
                .orderBy(Threads.id)
                .filter { visible(access, it) }
        val messages =
            (Messages innerJoin Users)
                .selectAll()
                .where { Messages.thread inList threads.map { it[Threads.id] } }
                .orderBy(Messages.id)
                .filter {
                    access.allowedReleases == null || it[Messages.originRelease] in access.allowedReleases
                }.groupBy({ it[Messages.thread].value }) {
                    AnnotationMessage(it[Messages.id].value, it[Users.username], it[Messages.body], actor == it[Messages.author].value)
                }
        val marks =
            threads.map { row ->
                val original = row[Threads.original]
                val anchors = row[Threads.anchors].filter { access.visible(it.revisionId) }
                val anchor =
                    anchors.find { it.revisionId == revision }
                        ?: original.takeIf { it.revisionId == revision }
                        ?: anchors.lastOrNull()
                        ?: original
                val owner = actor == row[Threads.author].value
                val id = row[Threads.id].value
                ArticleAnnotation(
                    id,
                    row[Users.username],
                    original,
                    access.document.locate(anchor, revision),
                    row[Threads.discussion],
                    row[Threads.resolved],
                    owner || access.maintainer,
                    owner && !row[Threads.discussion],
                    messages[id].orEmpty(),
                )
            }
        return AnnotationView(marks, canWrite = actor != null)
    }
}

private fun invalid(): Nothing = fail(ArticleError.InvalidAnnotation)

private fun fail(error: ArticleError): Nothing = throw AppException(error)
