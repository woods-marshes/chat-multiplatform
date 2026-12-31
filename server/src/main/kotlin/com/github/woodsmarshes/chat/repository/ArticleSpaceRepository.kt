package com.github.woodsmarshes.chat.repository

import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleAuthorDto
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleFeedCursor
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleFeedItem
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleFeedPage
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleTags
import com.github.woodsmarshes.chat.core.contract.dto.article.SaveSpaceDraft
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceArticleChoice
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceChapter
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceDraftChapter
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceEntry
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceManifest
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceMember
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceRelease
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceReviewState
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceRole
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceStatus
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceSummary
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceWorkspace
import com.github.woodsmarshes.chat.core.contract.dto.article.volumeCount
import com.github.woodsmarshes.chat.core.model.Article
import com.github.woodsmarshes.chat.core.model.ArticleStatus
import com.github.woodsmarshes.chat.core.model.error.ArticleError
import com.github.woodsmarshes.chat.exceptions.AppException
import com.github.woodsmarshes.chat.repository.database.schema.ArticleBranches
import com.github.woodsmarshes.chat.repository.database.schema.ArticleRevisions
import com.github.woodsmarshes.chat.repository.database.schema.ArticleSpaceFeed
import com.github.woodsmarshes.chat.repository.database.schema.ArticleSpaceMembers
import com.github.woodsmarshes.chat.repository.database.schema.ArticleSpaceReleases
import com.github.woodsmarshes.chat.repository.database.schema.ArticleSpaces
import com.github.woodsmarshes.chat.repository.database.schema.Articles
import com.github.woodsmarshes.chat.repository.database.schema.Users
import com.github.woodsmarshes.chat.utils.dbQuery
import kotlinx.serialization.json.JsonPrimitive
import org.jetbrains.exposed.v1.core.Column
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.Op
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.TextColumnType
import org.jetbrains.exposed.v1.core.alias
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.castTo
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.isNotNull
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.core.notExists
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.core.regexp
import org.jetbrains.exposed.v1.core.vendors.H2Dialect
import org.jetbrains.exposed.v1.core.vendors.currentDialect
import org.jetbrains.exposed.v1.jdbc.andWhere
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid
import org.jetbrains.exposed.v1.json.contains as jsonContains

class ArticleSpaceRepository {
    suspend fun create(
        user: Uuid,
        title: String,
    ): SpaceSummary =
        dbQuery {
            val draft = normalize(SpaceManifest(title))
            val now = Clock.System.now()
            val id =
                ArticleSpaces
                    .insert {
                        it[ownerId] = user
                        it[ArticleSpaces.draft] = draft
                        it[draftToken] = Uuid.random()
                        it[updatedAt] = now
                    }[ArticleSpaces.id]
                    .value
            SpaceSummary(
                id = id,
                title = draft.title,
                role = SpaceRole.OWNER,
                description = draft.description,
                owner = authorOf(user),
                chapterCount = 0,
                volumeCount = 0,
                updatedAt = now,
                status = SpaceStatus.DRAFT,
                isPublic = draft.isPublic,
                discoverable = draft.discoverable,
            )
        }

    suspend fun delete(
        id: Uuid,
        user: Uuid,
    ) = dbQuery {
        val space = find(id, lock = true)
        requireRole(space, user, SpaceRole.OWNER)
        ArticleSpaceFeed.deleteWhere { spaceId eq id }
        ArticleSpaceReleases.deleteWhere { spaceId eq id }
        ArticleSpaceMembers.deleteWhere { spaceId eq id }
        ArticleSpaces.deleteWhere { ArticleSpaces.id eq id }
    }

    suspend fun list(user: Uuid?): List<SpaceSummary> =
        dbQuery {
            if (user == null) {
                ArticleSpaces
                    .selectAll()
                    .where { ArticleSpaces.publishedId.isNotNull() }
                    .mapNotNull { row ->
                        val release = getRelease(row[ArticleSpaces.id].value, row[ArticleSpaces.publishedId]) ?: return@mapNotNull null
                        if (!release.manifest.isPublic) return@mapNotNull null
                        summaryFor(row, role = null, author = authorOf(row[ArticleSpaces.ownerId].value))
                    }.sortedWith(compareByDescending<SpaceSummary> { it.updatedAt ?: Instant.DISTANT_PAST }.thenBy { it.title })
            } else {
                val memberships =
                    ArticleSpaceMembers
                        .selectAll()
                        .where { ArticleSpaceMembers.userId eq user }
                        .associate { it[ArticleSpaceMembers.spaceId].value to it[ArticleSpaceMembers.role] }
                val owned =
                    ArticleSpaces
                        .selectAll()
                        .where { ArticleSpaces.ownerId eq user }
                        .map { summaryFor(it, SpaceRole.OWNER, authorOf(user)) }
                val member =
                    if (memberships.isEmpty()) {
                        emptyList()
                    } else {
                        ArticleSpaces.selectAll().where { ArticleSpaces.id inList memberships.keys }.mapNotNull { row ->
                            val id = row[ArticleSpaces.id].value
                            val role = memberships[id] ?: return@mapNotNull null
                            summaryFor(row, role, authorOf(row[ArticleSpaces.ownerId].value))
                        }
                    }
                (owned + member).sortedWith(compareByDescending<SpaceSummary> { it.updatedAt ?: Instant.DISTANT_PAST }.thenBy { it.title })
            }
        }

    private fun summaryFor(
        space: ResultRow,
        role: SpaceRole?,
        author: ArticleAuthorDto?,
    ): SpaceSummary {
        val id = space[ArticleSpaces.id].value
        val draft = space[ArticleSpaces.draft]
        val reviewRow = space[ArticleSpaces.reviewId]?.let { releaseRow(id, it) }
        val review = reviewRow?.toRelease()
        val published = getRelease(id, space[ArticleSpaces.publishedId])
        val visibleManifest =
            when (role) {
                SpaceRole.OWNER, SpaceRole.EDITOR -> draft
                SpaceRole.REVIEWER -> review?.manifest ?: published?.manifest ?: SpaceManifest(draft.title)
                SpaceRole.READER -> published?.manifest ?: SpaceManifest(draft.title)
                null -> published?.manifest ?: SpaceManifest(draft.title)
            }
        val freshReviewState =
            reviewRow
                ?.takeIf {
                    it[ArticleSpaceReleases.draftToken] == space[ArticleSpaces.draftToken] &&
                        it[ArticleSpaceReleases.state] != SpaceReviewState.PUBLISHED
                }?.get(ArticleSpaceReleases.state)
        val status =
            when {
                role == null || role == SpaceRole.READER -> if (published != null) SpaceStatus.PUBLISHED else SpaceStatus.DRAFT
                freshReviewState == SpaceReviewState.PENDING -> SpaceStatus.IN_REVIEW
                freshReviewState == SpaceReviewState.CHANGES_REQUESTED -> SpaceStatus.CHANGES_REQUESTED
                freshReviewState == SpaceReviewState.APPROVED -> SpaceStatus.APPROVED
                published != null && draft == published.manifest -> SpaceStatus.PUBLISHED
                published != null -> SpaceStatus.UPDATED
                else -> SpaceStatus.DRAFT
            }
        return SpaceSummary(
            id = id,
            title = visibleManifest.title,
            role = role,
            description = visibleManifest.description,
            owner = author,
            chapterCount = visibleManifest.entries.count { it.articleId != null },
            volumeCount = visibleManifest.volumeCount(),
            updatedAt = space[ArticleSpaces.updatedAt],
            status = status,
            isPublic = visibleManifest.isPublic,
            discoverable = visibleManifest.discoverable,
        )
    }

    suspend fun workspace(
        id: Uuid,
        user: Uuid,
    ): SpaceWorkspace =
        dbQuery {
            val space = find(id, lock = true)
            val role = role(space, user) ?: fail(ArticleError.NotFound)
            val edits = role == SpaceRole.OWNER || role == SpaceRole.EDITOR
            val ownerAuthor = authorOf(space[ArticleSpaces.ownerId].value)
            val reviewRow = if (role != SpaceRole.READER) space[ArticleSpaces.reviewId]?.let { releaseRow(id, it) } else null
            val review = reviewRow?.toRelease()?.copy(author = ownerAuthor)
            val published = getRelease(id, space[ArticleSpaces.publishedId])?.copy(author = ownerAuthor)
            val reviewStale =
                reviewRow != null &&
                    reviewRow[ArticleSpaceReleases.state] != SpaceReviewState.PUBLISHED &&
                    reviewRow[ArticleSpaceReleases.draftToken] != space[ArticleSpaces.draftToken]
            SpaceWorkspace(
                role,
                space[ArticleSpaces.draft].takeIf { edits },
                space[ArticleSpaces.draftToken].takeIf { edits },
                review,
                published,
                if (role == SpaceRole.OWNER) {
                    (ArticleSpaceMembers innerJoin Users)
                        .selectAll()
                        .where { ArticleSpaceMembers.spaceId eq id }
                        .map { SpaceMember(it[Users.username], it[ArticleSpaceMembers.role]) }
                } else {
                    emptyList()
                },
                reviewStale = reviewStale,
                hasUnpublishedChanges = published != null && space[ArticleSpaces.draft] != published.manifest,
            )
        }

    suspend fun saveDraft(
        id: Uuid,
        user: Uuid,
        request: SaveSpaceDraft,
    ): Uuid =
        dbQuery {
            val space = find(id, lock = true)
            val role = requireRole(space, user, SpaceRole.OWNER, SpaceRole.EDITOR)
            if (request.token != space[ArticleSpaces.draftToken]) fail(ArticleError.RevisionConflict)
            val manifest = normalize(request.manifest)
            val old = space[ArticleSpaces.draft]
            if (role != SpaceRole.OWNER && (old.isPublic != manifest.isPublic || old.discoverable != manifest.discoverable)) {
                fail(ArticleError.PermissionDenied)
            }
            validateChapters(space, manifest, role)
            val next = if (manifest == old) request.token else Uuid.random()
            if (next != request.token) {
                ArticleSpaces.update({ ArticleSpaces.id eq id }) {
                    it[draft] = manifest
                    it[draftToken] = next
                    it[updatedAt] = Clock.System.now()
                }
            }
            next
        }

    suspend fun updateMember(
        id: Uuid,
        actor: Uuid,
        member: SpaceMember,
    ) = dbQuery {
        val space = find(id, lock = true)
        requireRole(space, actor, SpaceRole.OWNER)
        val user =
            Users
                .selectAll()
                .where { (Users.username eq member.username.trim()) and Users.deletedAt.isNull() }
                .singleOrNull()
                ?.get(Users.id)
                ?.value ?: fail(ArticleError.NotFound)
        if (user == actor || member.role == SpaceRole.OWNER) fail(ArticleError.InvalidSpace)
        val prior =
            ArticleSpaceMembers
                .selectAll()
                .where { (ArticleSpaceMembers.spaceId eq id) and (ArticleSpaceMembers.userId eq user) }
                .singleOrNull()
                ?.get(ArticleSpaceMembers.role)
        if (prior == member.role) return@dbQuery
        ArticleSpaceMembers.deleteWhere { (spaceId eq id) and (userId eq user) }
        if (prior == SpaceRole.REVIEWER || member.role == SpaceRole.REVIEWER) {
            space[ArticleSpaces.reviewId]?.let { review ->
                ArticleSpaceReleases.update({
                    (ArticleSpaceReleases.id eq review) and
                        (ArticleSpaceReleases.state eq SpaceReviewState.APPROVED)
                }) {
                    it[state] = SpaceReviewState.PENDING
                }
            }
        }
        member.role?.let { next ->
            ArticleSpaceMembers.insert {
                it[spaceId] = id
                it[userId] = user
                it[role] = next
            }
        }
        ArticleSpaces.update({ ArticleSpaces.id eq id }) { it[updatedAt] = Clock.System.now() }
    }

    suspend fun choices(
        id: Uuid,
        user: Uuid,
    ): List<SpaceArticleChoice> =
        dbQuery {
            val space = find(id, lock = true)
            val role = requireRole(space, user, SpaceRole.OWNER, SpaceRole.EDITOR)
            val allowed = space[ArticleSpaces.draft].entries.mapNotNull { it.articleId }.toSet()
            val versions = available(space[ArticleSpaces.ownerId].value, if (role == SpaceRole.OWNER) null else allowed)
            val published =
                Articles
                    .selectAll()
                    .where { Articles.id inList versions.keys }
                    .associate { it[Articles.id].value to it[Articles.publishedRevisionId] }
            versions
                .flatMap { (article, revisions) ->
                    revisions.values.map { row ->
                        val revision = row[ArticleRevisions.id].value
                        SpaceArticleChoice(
                            articleId = article,
                            title = row[ArticleRevisions.snapshot].title,
                            revisionId = revision,
                            createdAt = row[ArticleRevisions.createdAt],
                            published = published[article] == revision,
                        )
                    }
                }.sortedByDescending { it.createdAt }
        }

    suspend fun submit(
        id: Uuid,
        user: Uuid,
        expectedToken: Uuid,
    ): SpaceRelease =
        dbQuery {
            val space = find(id, lock = true)
            val role = requireRole(space, user, SpaceRole.OWNER, SpaceRole.EDITOR)
            val manifest = space[ArticleSpaces.draft]
            validateChapters(space, manifest, role)
            val token = space[ArticleSpaces.draftToken]
            if (expectedToken != token) fail(ArticleError.RevisionConflict)
            val currentRow = space[ArticleSpaces.reviewId]?.let { releaseRow(id, it) }
            if (currentRow != null &&
                currentRow[ArticleSpaceReleases.draftToken] == token &&
                currentRow[ArticleSpaceReleases.state] == SpaceReviewState.PENDING
            ) {
                return@dbQuery currentRow.toRelease()
            }
            val release =
                ArticleSpaceReleases
                    .insert {
                        it[spaceId] = id
                        it[ArticleSpaceReleases.manifest] = manifest
                        it[draftToken] = token
                        it[state] = SpaceReviewState.PENDING
                        it[public] = manifest.isPublic
                    }[ArticleSpaceReleases.id]
                    .value
            ArticleSpaces.update({ ArticleSpaces.id eq id }) {
                it[reviewId] = release
                it[updatedAt] = Clock.System.now()
            }
            SpaceRelease(release, manifest, SpaceReviewState.PENDING)
        }

    suspend fun decide(
        id: Uuid,
        release: Uuid,
        user: Uuid,
        approved: Boolean,
    ): SpaceRelease =
        dbQuery {
            val space = find(id, lock = true)
            val role = requireRole(space, user, SpaceRole.OWNER, SpaceRole.REVIEWER)
            if (role == SpaceRole.OWNER &&
                ArticleSpaceMembers
                    .selectAll()
                    .where {
                        (ArticleSpaceMembers.spaceId eq id) and (ArticleSpaceMembers.role eq SpaceRole.REVIEWER)
                    }.any()
            ) {
                fail(ArticleError.PermissionDenied)
            }
            val row = currentReview(space, release)
            if (row[ArticleSpaceReleases.state] == SpaceReviewState.PUBLISHED) fail(ArticleError.RevisionConflict)
            val next = if (approved) SpaceReviewState.APPROVED else SpaceReviewState.CHANGES_REQUESTED
            ArticleSpaceReleases.update({ ArticleSpaceReleases.id eq release }) { it[state] = next }
            ArticleSpaces.update({ ArticleSpaces.id eq id }) { it[updatedAt] = Clock.System.now() }
            SpaceRelease(release, row[ArticleSpaceReleases.manifest], next)
        }

    suspend fun publish(
        id: Uuid,
        release: Uuid,
        user: Uuid,
    ): SpaceRelease =
        dbQuery {
            val space = find(id, lock = true)
            requireRole(space, user, SpaceRole.OWNER)
            if (space[ArticleSpaces.publishedId] == release) return@dbQuery getRelease(id, release) ?: fail(ArticleError.NotFound)
            val row = currentReview(space, release)
            if (row[ArticleSpaceReleases.state] != SpaceReviewState.APPROVED) fail(ArticleError.RevisionConflict)
            val manifest = row[ArticleSpaceReleases.manifest]
            val chapters = manifest.entries.filter { it.articleId != null }
            val active =
                Articles
                    .selectAll()
                    .where { (Articles.id inList chapters.mapNotNull { it.articleId }) and Articles.deletedAt.isNull() }
                    .orderBy(Articles.id)
                    .forUpdate()
                    .map { it[Articles.id].value }
                    .toSet()
            if (chapters.any { it.articleId !in active }) fail(ArticleError.RevisionConflict)
            val previous =
                ArticleSpaceFeed
                    .selectAll()
                    .where { ArticleSpaceFeed.spaceId eq id }
                    .associate { it[ArticleSpaceFeed.articleId].value to it[ArticleSpaceFeed.announcedAt] }
            ArticleSpaceFeed.deleteWhere { spaceId eq id }
            if (manifest.isPublic && manifest.discoverable) {
                val now = Instant.fromEpochMilliseconds(Clock.System.now().toEpochMilliseconds())
                chapters.forEach { chapter ->
                    val article = checkNotNull(chapter.articleId)
                    ArticleSpaceFeed.insert {
                        it[spaceId] = id
                        it[articleId] = article
                        it[entryId] = chapter.id
                        it[revisionId] = checkNotNull(chapter.revisionId)
                        it[label] = chapter.label
                        it[announcedAt] = previous[article] ?: now
                        it[tags] = chapter.tags
                    }
                }
            }
            ArticleSpaceReleases.update({ ArticleSpaceReleases.id eq release }) { it[state] = SpaceReviewState.PUBLISHED }
            ArticleSpaces.update({ ArticleSpaces.id eq id }) {
                it[publishedId] = release
                it[updatedAt] = Clock.System.now()
            }
            SpaceRelease(release, manifest, SpaceReviewState.PUBLISHED)
        }

    suspend fun read(
        id: Uuid,
        user: Uuid?,
        release: Uuid? = null,
    ): SpaceRelease =
        dbQuery {
            val space = find(id, lock = true)
            readable(space, user, release).copy(author = authorOf(space[ArticleSpaces.ownerId].value))
        }

    suspend fun chapter(
        id: Uuid,
        entryId: Uuid,
        release: Uuid?,
        user: Uuid?,
    ): SpaceChapter =
        dbQuery {
            val space = find(id, lock = true)
            val publication = readable(space, user, release).copy(author = authorOf(space[ArticleSpaces.ownerId].value))
            val entry = publication.manifest.entries.find { it.id == entryId && it.articleId != null } ?: fail(ArticleError.NotFound)
            SpaceChapter(publication, chapterArticle(entry))
        }

    /** Reads one chapter from the saved draft for owner/editor preview. */
    suspend fun draftChapter(
        id: Uuid,
        entryId: Uuid,
        user: Uuid,
    ): SpaceDraftChapter =
        dbQuery {
            val space = find(id, lock = true)
            requireRole(space, user, SpaceRole.OWNER, SpaceRole.EDITOR)
            val entry =
                space[ArticleSpaces.draft].entries.find { it.id == entryId && it.articleId != null }
                    ?: fail(ArticleError.NotFound)
            SpaceDraftChapter(entry, chapterArticle(entry))
        }

    private fun chapterArticle(entry: SpaceEntry): Article {
        val row =
            (Articles innerJoin Users)
                .join(ArticleRevisions, JoinType.INNER, Articles.id, ArticleRevisions.articleId)
                .selectAll()
                .where {
                    (ArticleRevisions.id eq checkNotNull(entry.revisionId)) and
                        (Articles.id eq checkNotNull(entry.articleId)) and Articles.deletedAt.isNull()
                }.singleOrNull() ?: fail(ArticleError.NotFound)
        val snapshot = row[ArticleRevisions.snapshot]
        return row.toArticle().copy(
            title = snapshot.title,
            content = snapshot.content,
            excerpt = snapshot.excerpt,
            coverImage = snapshot.coverImage,
            status = ArticleStatus.PUBLISHED,
            updatedAt = row[ArticleRevisions.createdAt],
            publishedRevisionId = entry.revisionId,
            publishedAt = null,
            draftRoomId = null,
        )
    }

    internal fun currentPublicBookmark(
        spaceId: Uuid,
        entry: Uuid,
        article: Uuid,
    ): SpaceEntry? {
        val space = ArticleSpaces.selectAll().where { ArticleSpaces.id eq spaceId }.singleOrNull() ?: return null
        val release = getRelease(spaceId, space[ArticleSpaces.publishedId]) ?: return null
        if (!release.manifest.isPublic) return null
        return release.manifest.entries.firstOrNull { it.id == entry && it.articleId == article }
    }

    /** Title and owner display name shown beside a bookmarked chapter. */
    internal fun publicBookmarkSpaceInfo(spaceId: Uuid): Pair<String, String>? {
        val space = ArticleSpaces.selectAll().where { ArticleSpaces.id eq spaceId }.singleOrNull() ?: return null
        val release = getRelease(spaceId, space[ArticleSpaces.publishedId]) ?: return null
        if (!release.manifest.isPublic) return null
        val owner = Users.selectAll().where { Users.id eq space[ArticleSpaces.ownerId] }.singleOrNull() ?: return null
        return release.manifest.title to (owner[Users.displayName]?.takeIf { it.isNotBlank() } ?: owner[Users.username])
    }

    internal fun isPublicAnnotationEntry(
        spaceId: Uuid,
        entry: Uuid,
        releaseId: Uuid,
    ): Boolean {
        val space = find(spaceId)
        if (space[ArticleSpaces.publishedId] != releaseId) return false
        val release = getRelease(spaceId, releaseId) ?: return false
        return release.manifest.isPublic && release.manifest.entries.any { it.id == entry && it.articleId != null }
    }

    internal fun annotationAccess(
        id: Uuid,
        entryId: Uuid,
        releaseId: Uuid,
        user: Uuid?,
        review: Boolean,
        lock: Boolean,
    ): Pair<SpaceEntry, Boolean> {
        val space = find(id, lock = lock)
        val role = user?.let { role(space, it) }
        val publication =
            if (review) {
                if (role !in setOf(SpaceRole.OWNER, SpaceRole.EDITOR, SpaceRole.REVIEWER)) fail(ArticleError.NotFound)
                getRelease(id, releaseId)?.takeIf { space[ArticleSpaces.reviewId] == it.id } ?: fail(ArticleError.NotFound)
            } else {
                readable(space, user, releaseId).takeIf { it.state == SpaceReviewState.PUBLISHED } ?: fail(ArticleError.NotFound)
            }
        val entry = publication.manifest.entries.find { it.id == entryId && it.articleId != null } ?: fail(ArticleError.NotFound)
        return entry to (role == SpaceRole.OWNER || role == SpaceRole.EDITOR)
    }

    internal fun annotationRevisions(
        id: Uuid,
        entry: Uuid,
        article: Uuid,
        actor: Uuid?,
        review: Boolean,
        release: Uuid,
        current: Uuid,
    ): Map<Uuid, Uuid> {
        if (review) return mapOf(release to current)
        val space = find(id)
        val member = actor?.let { role(space, it) } != null
        return ArticleSpaceReleases
            .selectAll()
            .where {
                (ArticleSpaceReleases.spaceId eq id) and (ArticleSpaceReleases.state eq SpaceReviewState.PUBLISHED)
            }.mapNotNull { row ->
                val manifest = row[ArticleSpaceReleases.manifest]
                if (!member && !manifest.isPublic) return@mapNotNull null
                val version = manifest.entries.firstOrNull { it.id == entry && it.articleId == article }?.revisionId
                version?.let { row[ArticleSpaceReleases.id].value to it }
            }.toMap()
    }

    suspend fun feed(
        beforeTime: String?,
        beforeId: Uuid?,
        rawTag: String?,
        standaloneOnly: Boolean = false,
    ): ArticleFeedPage =
        dbQuery {
            val time = beforeTime?.let { runCatching { Instant.parse(it) }.getOrNull() ?: fail(ArticleError.InvalidSpace) }
            if ((beforeId == null) != (time == null)) fail(ArticleError.InvalidSpace)
            val tag = rawTag?.let { normalizeTags(listOf(it)).single() }
            val standalone =
                (Articles innerJoin Users)
                    .join(ArticleRevisions, JoinType.INNER, Articles.publishedRevisionId, ArticleRevisions.id)
                    .select(
                        Articles.id,
                        Users.id,
                        Users.username,
                        Users.displayName,
                        Users.avatarUrl,
                        Users.createdAt,
                        Users.updatedAt,
                        Users.deletedAt,
                        ArticleRevisions.snapshot,
                        Articles.publishedAt,
                        Articles.tags,
                    ).where {
                        Articles.deletedAt.isNull() and Articles.publishedAt.isNotNull() and
                            (ArticleRevisions.articleId eq Articles.id)
                    }
            if (time != null && beforeId != null) {
                standalone.andWhere { (Articles.publishedAt less time) or ((Articles.publishedAt eq time) and (Articles.id less beforeId)) }
            }
            if (tag != null) standalone.andWhere { Articles.tags.hasFeedTag(tag) }
            val independent =
                standalone
                    .orderBy(Articles.publishedAt, SortOrder.DESC)
                    .orderBy(Articles.id, SortOrder.DESC)
                    .limit(21)
                    .map {
                        ArticleFeedItem(
                            it[Articles.id].value,
                            it[ArticleRevisions.snapshot].title,
                            it.feedAuthor(),
                            checkNotNull(it[Articles.publishedAt]),
                            it[Articles.tags],
                        )
                    }.toList()
            if (standaloneOnly) {
                return@dbQuery ArticleFeedPage(
                    independent.take(20),
                    independent.getOrNull(19)?.takeIf { independent.size > 20 }?.let {
                        ArticleFeedCursor(it.publishedAt, it.id)
                    },
                )
            }
            // Choose the canonical space before applying the cursor or tag
            // Otherwise a duplicate can appear on a later page.
            val earlier = ArticleSpaceFeed.alias("earlier")
            val chapterQuery =
                (ArticleSpaceFeed innerJoin Articles innerJoin Users)
                    .select(
                        Articles.id,
                        Users.id,
                        Users.username,
                        Users.displayName,
                        Users.avatarUrl,
                        Users.createdAt,
                        Users.updatedAt,
                        Users.deletedAt,
                        ArticleSpaceFeed.label,
                        ArticleSpaceFeed.announcedAt,
                        ArticleSpaceFeed.tags,
                        ArticleSpaceFeed.spaceId,
                        ArticleSpaceFeed.entryId,
                    ).where { Articles.deletedAt.isNull() and Articles.publishedRevisionId.isNull() }
                    .andWhere {
                        notExists(
                            earlier.select(earlier[ArticleSpaceFeed.articleId]).where {
                                (earlier[ArticleSpaceFeed.articleId] eq ArticleSpaceFeed.articleId) and
                                    (
                                        (earlier[ArticleSpaceFeed.announcedAt] less ArticleSpaceFeed.announcedAt) or
                                            (
                                                (earlier[ArticleSpaceFeed.announcedAt] eq ArticleSpaceFeed.announcedAt) and
                                                    (earlier[ArticleSpaceFeed.spaceId] less ArticleSpaceFeed.spaceId)
                                            )
                                    )
                            },
                        )
                    }
            if (time != null && beforeId != null) {
                chapterQuery.andWhere {
                    (ArticleSpaceFeed.announcedAt less time) or ((ArticleSpaceFeed.announcedAt eq time) and (Articles.id less beforeId))
                }
            }
            if (tag != null) chapterQuery.andWhere { ArticleSpaceFeed.tags.hasFeedTag(tag) }
            val chapters =
                chapterQuery
                    .orderBy(ArticleSpaceFeed.announcedAt, SortOrder.DESC)
                    .orderBy(Articles.id, SortOrder.DESC)
                    .limit(21)
                    .map {
                        ArticleFeedItem(
                            it[Articles.id].value,
                            it[ArticleSpaceFeed.label],
                            it.feedAuthor(),
                            it[ArticleSpaceFeed.announcedAt],
                            it[ArticleSpaceFeed.tags],
                            it[ArticleSpaceFeed.spaceId].value,
                            it[ArticleSpaceFeed.entryId],
                        )
                    }
            val order = compareByDescending<ArticleFeedItem> { it.publishedAt }.thenByDescending { it.id }
            val page = (independent.asSequence() + chapters).sortedWith(order).take(21).toList()
            ArticleFeedPage(page.take(20), page.getOrNull(19)?.takeIf { page.size > 20 }?.let { ArticleFeedCursor(it.publishedAt, it.id) })
        }

    private fun Column<List<String>>.hasFeedTag(tag: String): Op<Boolean> =
        if (currentDialect is H2Dialect) {
            // H2 lacks JSON containment. Match complete JSON string elements, including escaped quotes.
            val encoded = Regex.escape(JsonPrimitive(tag).toString())
            castTo(TextColumnType()) regexp """^\s*\[\s*(?:"(?:[^"\\]|\\.)*"\s*,\s*)*$encoded\s*[,\]]"""
        } else {
            this.jsonContains(listOf(tag))
        }

    private fun ResultRow.authorDto() =
        ArticleAuthorDto(
            this[Users.id].value,
            this[Users.username],
            this[Users.displayName],
            this[Users.avatarUrl],
            this[Users.createdAt],
            this[Users.updatedAt],
            this[Users.deletedAt],
        )

    private fun authorOf(userId: Uuid): ArticleAuthorDto? =
        Users
            .selectAll()
            .where { Users.id eq userId }
            .singleOrNull()
            ?.authorDto()

    private fun ResultRow.toRelease() =
        SpaceRelease(
            this[ArticleSpaceReleases.id].value,
            this[ArticleSpaceReleases.manifest],
            this[ArticleSpaceReleases.state],
        )

    private fun ResultRow.feedAuthor() = authorDto()

    suspend fun tags(
        article: Uuid,
        user: Uuid,
        data: ArticleTags,
    ) = dbQuery {
        val tags = normalizeTags(data.tags)
        if (Articles.update({
                (Articles.id eq article) and (Articles.authorId eq user) and
                    Articles.deletedAt.isNull() and Articles.publishedRevisionId.isNotNull()
            }) {
                it[Articles.tags] = tags
            } != 1
        ) {
            fail(ArticleError.NotFound)
        }
    }

    suspend fun tags(
        article: Uuid,
        user: Uuid,
    ): ArticleTags =
        dbQuery {
            val row =
                Articles
                    .selectAll()
                    .where {
                        val ownsArticle = (Articles.id eq article) and (Articles.authorId eq user)
                        val published = Articles.deletedAt.isNull() and Articles.publishedRevisionId.isNotNull()
                        ownsArticle and published
                    }.singleOrNull() ?: fail(ArticleError.NotFound)
            ArticleTags(row[Articles.tags])
        }

    private fun find(
        id: Uuid,
        lock: Boolean = false,
    ): ResultRow =
        ArticleSpaces
            .selectAll()
            .where { ArticleSpaces.id eq id }
            .let { if (lock) it.forUpdate() else it }
            .singleOrNull() ?: fail(ArticleError.NotFound)

    private fun role(
        space: ResultRow,
        user: Uuid,
    ): SpaceRole? =
        if (space[ArticleSpaces.ownerId].value == user) {
            SpaceRole.OWNER
        } else {
            ArticleSpaceMembers
                .selectAll()
                .where {
                    (ArticleSpaceMembers.spaceId eq space[ArticleSpaces.id]) and
                        (ArticleSpaceMembers.userId eq user)
                }.singleOrNull()
                ?.get(ArticleSpaceMembers.role)
        }

    private fun requireRole(
        space: ResultRow,
        user: Uuid,
        vararg permitted: SpaceRole,
    ): SpaceRole {
        val role = role(space, user) ?: fail(ArticleError.NotFound)
        if (role !in permitted) fail(ArticleError.PermissionDenied)
        return role
    }

    private fun currentReview(
        space: ResultRow,
        id: Uuid,
    ): ResultRow {
        if (space[ArticleSpaces.reviewId] != id) fail(ArticleError.RevisionConflict)
        val row = releaseRow(space[ArticleSpaces.id].value, id) ?: fail(ArticleError.NotFound)
        if (row[ArticleSpaceReleases.draftToken] != space[ArticleSpaces.draftToken]) fail(ArticleError.RevisionConflict)
        return row
    }

    private fun releaseRow(
        id: Uuid,
        release: Uuid,
    ) = ArticleSpaceReleases
        .selectAll()
        .where {
            (ArticleSpaceReleases.spaceId eq id) and (ArticleSpaceReleases.id eq release)
        }.singleOrNull()

    private fun getRelease(
        id: Uuid,
        release: Uuid?,
    ): SpaceRelease? =
        release?.let { version ->
            releaseRow(id, version)?.let { SpaceRelease(version, it[ArticleSpaceReleases.manifest], it[ArticleSpaceReleases.state]) }
        }

    private fun readable(
        space: ResultRow,
        user: Uuid?,
        requested: Uuid?,
    ): SpaceRelease {
        val id = space[ArticleSpaces.id].value
        val active = getRelease(id, space[ArticleSpaces.publishedId])
        val role = user?.let { role(space, it) }
        val release = getRelease(id, requested ?: active?.id) ?: fail(ArticleError.NotFound)
        if (role in setOf(SpaceRole.OWNER, SpaceRole.EDITOR, SpaceRole.REVIEWER) &&
            requested == space[ArticleSpaces.reviewId]
        ) {
            return release
        }
        val publicAccess = active?.manifest?.isPublic == true && release.manifest.isPublic
        if (release.state == SpaceReviewState.PUBLISHED && (role != null || publicAccess)) return release
        fail(ArticleError.NotFound)
    }

    private fun validateChapters(
        space: ResultRow,
        manifest: SpaceManifest,
        role: SpaceRole,
    ) {
        val previous = space[ArticleSpaces.draft].entries.mapNotNull { it.articleId }.toSet()
        val chapters = manifest.entries.filter { it.articleId != null }
        // Lock chapter articles in a stable order. Trash locks spaces first and
        // then the article before detaching, so a stale save that started before
        // the trash either commits first (and gets detached) or blocks here and
        // observes deletedAt once the trash commits instead of writing the entry
        // back into the manifest.
        val articleIds = chapters.mapNotNull { it.articleId }.distinct().sortedBy { it.toString() }
        if (articleIds.isNotEmpty()) {
            Articles
                .select(Articles.id)
                .where { Articles.id inList articleIds }
                .orderBy(Articles.id)
                .forUpdate()
                .toList()
        }
        val versions = available(space[ArticleSpaces.ownerId].value, chapters.mapNotNull { it.articleId }.toSet())
        for (entry in chapters) {
            val articleId = checkNotNull(entry.articleId)
            if (role == SpaceRole.EDITOR && articleId !in previous) fail(ArticleError.PermissionDenied)
            if (articleId !in versions || entry.revisionId !in versions[articleId].orEmpty()) fail(ArticleError.InvalidSpace)
        }
    }

    private fun available(
        owner: Uuid,
        restrictTo: Set<Uuid>?,
    ): Map<Uuid, Map<Uuid, ResultRow>> {
        val query = Articles.selectAll().where { (Articles.authorId eq owner) and Articles.deletedAt.isNull() }
        if (restrictTo != null) query.andWhere { Articles.id inList restrictTo }
        val articles = query.associateBy { it[Articles.id].value }
        val revisions =
            ArticleRevisions
                .selectAll()
                .where { ArticleRevisions.articleId inList articles.keys }
                .groupBy { it[ArticleRevisions.articleId].value }
        val heads =
            ArticleBranches
                .selectAll()
                .where { ArticleBranches.id inList articles.keys }
                .associate { it[ArticleBranches.id] to it[ArticleBranches.headRevisionId]?.value }
        return articles.mapValues { (id, row) ->
            val all = revisions[id].orEmpty().associateBy { it[ArticleRevisions.id].value }
            buildMap {
                var head = heads[id]
                while (head != null && head !in this) {
                    val version = all[head] ?: break
                    put(head, version)
                    head = version[ArticleRevisions.parentId]
                }
                row[Articles.publishedRevisionId]?.let { published -> all[published]?.let { put(published, it) } }
            }
        }
    }
}

internal fun normalizeTags(tags: List<String>): List<String> {
    if (tags.size > 12 || tags.any { it.trim().length !in 1..40 }) fail(ArticleError.InvalidSpace)
    return tags.map { it.trim().lowercase() }.distinct()
}

private fun normalize(manifest: SpaceManifest): SpaceManifest {
    val title = manifest.title.trim()
    val description = manifest.description.trim()
    if (title.length !in 1..120 || description.length > 500 || manifest.entries.size > 250 ||
        (!manifest.isPublic && manifest.discoverable)
    ) {
        fail(ArticleError.InvalidSpace)
    }
    val entries = manifest.entries.map { it.copy(label = it.label.trim(), tags = normalizeTags(it.tags)) }
    val indexed = entries.associateBy(SpaceEntry::id)
    val chapters = entries.mapNotNull(SpaceEntry::articleId)
    if (indexed.size != entries.size || chapters.size != chapters.toSet().size) fail(ArticleError.InvalidSpace)
    for (entry in entries) {
        val isGroup = entry.articleId == null
        if (entry.label.length !in 1..200 || isGroup != (entry.revisionId == null) || (isGroup && entry.tags.isNotEmpty())) {
            fail(ArticleError.InvalidSpace)
        }
        val seen = mutableSetOf(entry.id)
        var parent = entry.parentId
        while (parent != null) {
            val group = indexed[parent] ?: fail(ArticleError.InvalidSpace)
            if (group.articleId != null || !seen.add(parent) || seen.size > 12) fail(ArticleError.InvalidSpace)
            parent = group.parentId
        }
    }
    return manifest.copy(title = title, description = description, entries = entries)
}

private fun fail(error: ArticleError): Nothing = throw AppException(error)
