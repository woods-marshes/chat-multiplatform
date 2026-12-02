package com.github.woodsmarshes.chat

import com.github.woodsmarshes.chat.base.hashing.HashingService
import com.github.woodsmarshes.chat.core.model.UserRole
import com.github.woodsmarshes.chat.repository.AdminAuditLogRepository
import com.github.woodsmarshes.chat.repository.UserRepository
import com.github.woodsmarshes.chat.repository.UserSettingRepository
import com.github.woodsmarshes.chat.repository.database.schema.AdminBootstrap
import io.ktor.server.application.Application
import io.ktor.server.application.log
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.insertIgnore
import org.jetbrains.exposed.v1.jdbc.transactions.suspendTransaction
import org.koin.ktor.ext.getKoin
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

internal fun Application.configureAdminBootstrap(database: Database) {
    val config = environment.config
    val username =
        config
            .propertyOrNull("admin.bootstrap.username")
            ?.getString()
            .orEmpty()
            .trim()
    val email =
        config
            .propertyOrNull("admin.bootstrap.email")
            ?.getString()
            .orEmpty()
            .trim()
            .lowercase()
    val passwordFile =
        config
            .propertyOrNull("admin.bootstrap.passwordFile")
            ?.getString()
            .orEmpty()
            .trim()
    if (username.isEmpty() && email.isEmpty() && passwordFile.isEmpty()) return

    val koin = getKoin()
    val created =
        runBlocking {
            bootstrapAdmin(database, username, email, passwordFile, koin.get(), koin.get(), koin.get(), koin.get())
        }
    if (created) log.info("Created the initial administrator; remove the bootstrap configuration and password file")
}

internal suspend fun bootstrapAdmin(
    database: Database,
    username: String,
    email: String,
    passwordFile: String,
    users: UserRepository,
    settings: UserSettingRepository,
    audit: AdminAuditLogRepository,
    hashing: HashingService,
): Boolean =
    suspendTransaction(database) {
        // The singleton insert serializes concurrent boots and rolls back on failure.
        if (AdminBootstrap.insertIgnore { it[key] = 1 }.insertedCount == 0) return@suspendTransaction false
        if (users.countAdmins() > 0) return@suspendTransaction false

        require(
            username.length in 1..64 && email.length in 3..255 &&
                email.count { it == '@' } == 1 && !email.startsWith('@') && !email.endsWith('@') && email.none(Char::isWhitespace),
        ) { "Set a valid BOOTSTRAP_ADMIN_USERNAME and BOOTSTRAP_ADMIN_EMAIL" }
        require(passwordFile.isNotEmpty()) { "Set BOOTSTRAP_ADMIN_PASSWORD_FILE" }
        check(!users.checkExists(email, username)) { "Bootstrap username or email already belongs to an existing account" }

        val bytes =
            try {
                Files.newInputStream(Path.of(passwordFile)).use { it.readNBytes(75) }
            } catch (_: IOException) {
                error("Cannot read the bootstrap password file; check the mount and container read permissions")
            }
        val password = bytes.decodeToString(throwOnInvalidSequence = true).removeSuffix("\r\n").removeSuffix("\n")
        require(password.length >= 12 && password.encodeToByteArray().size <= 72 && password.none(Char::isISOControl)) {
            "Bootstrap password must have at least 12 characters and at most 72 UTF-8 bytes, without control characters"
        }
        val hash = hashing.generateSaltedHash(password)
        val user =
            checkNotNull(users.insertUser(username, email, hash.hash, hash.salt, UserRole.ADMIN)) {
                "Could not create the bootstrap administrator"
            }
        checkNotNull(settings.initSettings(user.id)) { "Could not initialize administrator settings" }
        audit.record(user.id, "bootstrap-admin", user.id, "actor=deployment")
        true
    }
