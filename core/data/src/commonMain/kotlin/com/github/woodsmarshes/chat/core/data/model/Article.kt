package com.github.woodsmarshes.chat.core.data.model

import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleListResponse
import com.github.woodsmarshes.chat.core.model.presentation.ArticleAuthorUi
import com.github.woodsmarshes.chat.core.model.presentation.ArticleListUiModel
import io.github.woodsmarshes.chat.db.Article
import io.github.woodsmarshes.chat.db.KeyedArticlesWithAuthor
import io.github.woodsmarshes.chat.db.UserEntity
import com.github.woodsmarshes.chat.core.model.Article as baseArticle

fun baseArticle.toDBArticle(isAuthorCopy: Boolean) =
    Article(
        id = this.id,
        is_author_copy = if (isAuthorCopy) 1L else 0L,
        title = this.title,
        content = this.content,
        author_id = this.author.id,
        status = this.status,
        excerpt = this.excerpt,
        created_at = this.createdAt,
        updated_at = this.updatedAt,
        published_at = this.publishedAt,
        cover_image = this.coverImage,
        deleted_at = null,
        slug = this.slug,
        stats = null,
    )

/**
 * Converts a network [ArticleListResponse] to a local database [Article] entity.
 * List endpoints can omit the article body.
 */
fun ArticleListResponse.toDBArticle(isAuthorCopy: Boolean): Article =
    Article(
        id = this.id,
        is_author_copy = if (isAuthorCopy) 1L else 0L,
        title = this.title,
        content = this.content,
        author_id = this.author.id,
        status = this.status,
        excerpt = this.excerpt,
        created_at = this.createdAt,
        updated_at = this.updatedAt,
        published_at = this.publishedAt,
        cover_image = this.coverImage,
        deleted_at = null,
        slug = this.slug,
        stats = null,
    )

/**
 * Extracts the author from an [ArticleListResponse] as a [UserEntity]
 * so it can be cached in the local user table.
 */
fun ArticleListResponse.toUserEntity(): UserEntity =
    UserEntity(
        id = this.author.id,
        username = this.author.username,
        email = null,
        display_name = this.author.displayName,
        avatar = this.author.avatarUrl,
        bio = null,
        created_at = this.author.createdAt,
        updated_at = this.author.updatedAt,
        deleted_at = this.author.deletedAt,
        role = com.github.woodsmarshes.chat.core.model.UserRole.MEMBER,
    )

fun KeyedArticlesWithAuthor.toArticleListUiModel(): ArticleListUiModel =
    ArticleListUiModel(
        id = this.id,
        title = this.title,
        authorId = this.author_id,
        authorUsername = this.username,
        authorDisplayName = this.display_name,
        authorAvatar = this.avatar,
        status = this.status,
        excerpt = this.excerpt,
        createdAt = this.created_at,
        updatedAt = this.updated_at,
        publishedAt = this.published_at,
        coverImage = this.cover_image,
        slug = this.slug,
    )
