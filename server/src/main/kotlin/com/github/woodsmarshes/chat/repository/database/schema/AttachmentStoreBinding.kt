package com.github.woodsmarshes.chat.repository.database.schema

import org.jetbrains.exposed.v1.core.Table

object AttachmentStoreBinding : Table("attachment_store_binding") {
    val key = integer("binding_key")
    val fingerprint = varchar("fingerprint", 64)
    override val primaryKey = PrimaryKey(key)
}
