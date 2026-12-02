package com.github.woodsmarshes.chat.repository.database.schema

import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.datetime.timestamp

object ExternalIdentities : Table("external_identities") {
    val issuer = varchar("issuer", 512)
    val subject = varchar("subject", 255)
    val user = reference("user_id", Users, onDelete = ReferenceOption.CASCADE)
    override val primaryKey = PrimaryKey(issuer, subject)
}

object OidcAttempts : Table("oidc_attempts") {
    val id = varchar("id", 64)
    val verifierHash = varchar("verifier_hash", 64)
    val providerId = varchar("provider_id", 48)
    val expiresAt = timestamp("expires_at").index()
    val browserHash = varchar("browser_hash", 64).nullable()
    val callbackClaimed = bool("callback_claimed").default(false)
    val status = varchar("status", 16).default("pending")
    val issuer = varchar("issuer", 512).nullable()
    val subject = varchar("subject", 255).nullable()
    val email = varchar("email", 255).nullable()
    override val primaryKey = PrimaryKey(id)
}
