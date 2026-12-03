package com.github.woodsmarshes.chat.repository.database.schema

import com.github.woodsmarshes.chat.core.model.ArticleStatus
import org.jetbrains.exposed.v1.core.ColumnDiff
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.isNotNull
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.vendors.currentDialectMetadata
import org.jetbrains.exposed.v1.migration.jdbc.MigrationUtils

internal fun migrateSchema(database: Database) {
    val tables = ALL_SCHEMA_TABLES.toTypedArray()
    transaction(database) { SchemaUtils.create(*tables) }
    transaction(database) {
        // Only apply generated column additions. A full diff also proposes destructive or redundant DDL.
        val additions = tables.flatMap { table -> table.columns.flatMap { it.createStatement() } }.toSet()
        val diff = MigrationUtils.statementsRequiredForDatabaseMigration(*tables, withLogs = false)
        execInBatch(diff.filter { it in additions })

        val passwordHash =
            currentDialectMetadata
                .tableColumns(
                    Users,
                )[Users]
                .orEmpty()
                .single { it.name.equals(Users.passwordHash.name, true) }
        if (!passwordHash.nullable) {
            execInBatch(Users.passwordHash.modifyStatements(ColumnDiff.NoneChanged.copy(nullability = true)))
        }
    }
    transaction(database) {
        backfillPublishedRevisions()

        // Index metadata is read after the new columns commit so composite indices can be matched correctly.
        val existingIndices = currentDialectMetadata.existingIndices(*tables)
        val missingIndices =
            tables.flatMap { table ->
                table.indices.filter { index ->
                    index.customName != null &&
                        existingIndices[table].orEmpty().none {
                            it.unique == index.unique && it.columns == index.columns
                        }
                }
            }
        execInBatch(missingIndices.flatMap { it.createStatement() })
    }
}

private fun backfillPublishedRevisions() {
    while (true) {
        val batch =
            Articles
                .selectAll()
                .where {
                    Articles.publishedRevisionId.isNull() and
                        ((Articles.status eq ArticleStatus.PUBLISHED) or Articles.publishedSnapshot.isNotNull())
                }.orderBy(Articles.id)
                .limit(250)
                .forUpdate()
                .toList()
        if (batch.isEmpty()) return
        for (article in batch) {
            val snapshot =
                article[Articles.publishedSnapshot] ?: PublishedArticle(
                    article[Articles.title],
                    article[Articles.content],
                    article[Articles.excerpt],
                    article[Articles.coverImage],
                )
            recordPublishedRevision(
                article[Articles.id].value,
                article[Articles.authorId].value,
                article[Articles.publishedAt] ?: article[Articles.updatedAt],
                snapshot,
            )
        }
    }
}
