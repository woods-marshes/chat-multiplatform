package com.github.woodsmarshes.chat.repository.database.schema

import org.jetbrains.exposed.v1.core.Table

object AdminBootstrap : Table("admin_bootstrap") {
    val key = integer("bootstrap_key")

    override val primaryKey = PrimaryKey(key)
}
