package com.github.woodsmarshes.chat.repository.database.schema

import com.github.woodsmarshes.chat.core.contract.serialization.ProjectJson
import com.github.woodsmarshes.chat.core.model.MediaContent
import com.github.woodsmarshes.chat.utils.PRIVATE_ATTACHMENT_KEY_MAX_LENGTH
import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.datetime.timestamp
import org.jetbrains.exposed.v1.json.jsonb

object ChatUploads : Table("chat_uploads") {
    val fileName = varchar("file_name", PRIVATE_ATTACHMENT_KEY_MAX_LENGTH)
    val owner = reference("owner_id", Users, onDelete = ReferenceOption.CASCADE)
    val content = jsonb<MediaContent>("content", ProjectJson)
    val createdAt = timestamp("created_at")
    val ready = bool("ready").default(true)
    val attached = bool("attached").default(false)

    override val primaryKey = PrimaryKey(fileName)

    init {
        index(false, attached, createdAt)
    }
}
