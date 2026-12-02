package com.github.woodsmarshes.chat.storage

import com.github.woodsmarshes.chat.repository.database.schema.AttachmentStoreBinding
import com.github.woodsmarshes.chat.repository.database.schema.ChatUploads
import com.github.woodsmarshes.chat.repository.database.schema.Messages
import io.ktor.server.config.ApplicationConfig
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.isNotNull
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.insertIgnore
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import java.io.File
import java.net.URI
import java.security.MessageDigest

internal fun bindAttachmentStore(
    database: Database,
    identity: String,
    allowNewBinding: () -> Boolean,
) {
    val digest = MessageDigest.getInstance("SHA-256").digest(identity.encodeToByteArray()).toHexString()
    transaction(database) {
        val inserted =
            AttachmentStoreBinding
                .insertIgnore {
                    it[key] = 1
                    it[fingerprint] = digest
                }.insertedCount == 1
        if (inserted) check(allowNewBinding()) { "Existing local attachments prevent enabling S3 without migration" }
        check(
            AttachmentStoreBinding.selectAll().where { AttachmentStoreBinding.key eq 1 }.single()[AttachmentStoreBinding.fingerprint] ==
                digest,
        ) {
            "Attachment storage does not match the database binding; restore the previous storage configuration"
        }
    }
}

internal fun configureAttachmentStorage(
    config: ApplicationConfig,
    database: Database,
    postgres: Boolean,
    directory: File = File("private-uploads/file"),
): AttachmentStorage {
    fun property(key: String) =
        config
            .propertyOrNull("storage.$key")
            ?.getString()
            ?.trim()
            .orEmpty()

    return when (property("driver").ifEmpty { "local" }.lowercase()) {
        "local" -> {
            bindAttachmentStore(database, "local") { true }
            LocalAttachmentStorage(directory)
        }

        "s3" -> {
            require(postgres) { "S3 attachment storage requires PostgreSQL" }
            val bucket = property("s3.bucket")
            require(bucket.matches(Regex("[a-z0-9][a-z0-9.-]{1,61}[a-z0-9]"))) { "Set a valid S3 bucket name" }
            val region = property("s3.region")
            require(region.isNotBlank()) { "Set the S3 signing region" }
            val pathStyle = property("s3.pathStyle").ifEmpty { "false" }.toBooleanStrictOrNull()
            require(pathStyle != null) { "STORAGE_S3_PATH_STYLE must be true or false" }
            val endpoint = property("s3.endpoint").takeIf(String::isNotEmpty)?.let(::URI)
            val development = config.propertyOrNull("ktor.development")?.getString() == "true"
            if (endpoint != null) {
                val allowedProtocol = endpoint.scheme == "https" || (development && endpoint.scheme == "http")
                require(
                    allowedProtocol && endpoint.host != null && endpoint.userInfo == null &&
                        endpoint.rawQuery == null && endpoint.rawFragment == null && endpoint.rawPath in setOf("", "/"),
                ) {
                    "Use an HTTPS S3 origin without credentials, path or query (HTTP only in development)"
                }
            }
            val client = s3Client(region, endpoint, pathStyle)
            try {
                client.headBucket { it.bucket(bucket) }
                val origin = endpoint?.let { "${it.scheme}://${it.host.lowercase()}:${it.port}" } ?: "aws"
                bindAttachmentStore(database, "s3|$origin|$region|$bucket") {
                    ChatUploads.selectAll().limit(1).empty() &&
                        Messages
                            .selectAll()
                            .where { Messages.attachmentKey.isNotNull() }
                            .limit(1)
                            .empty() &&
                        directory.listFiles().orEmpty().none(File::isFile)
                }
            } catch (e: Throwable) {
                client.close()
                throw e
            }
            S3AttachmentStorage(client, bucket)
        }

        else -> {
            error("STORAGE_DRIVER must be local or s3")
        }
    }
}
