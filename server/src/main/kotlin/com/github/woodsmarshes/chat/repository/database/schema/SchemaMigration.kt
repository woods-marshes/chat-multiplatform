package com.github.woodsmarshes.chat.repository.database.schema

import org.jetbrains.exposed.v1.core.ColumnDiff
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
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
