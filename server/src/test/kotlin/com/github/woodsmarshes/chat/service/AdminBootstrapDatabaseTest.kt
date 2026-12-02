package com.github.woodsmarshes.chat.service

import com.github.woodsmarshes.chat.base.DatabaseConfig
import com.github.woodsmarshes.chat.base.hashing.HashingServiceImpl
import com.github.woodsmarshes.chat.bootstrapAdmin
import com.github.woodsmarshes.chat.core.contract.dto.auth.AuthResponse
import com.github.woodsmarshes.chat.core.contract.dto.auth.LoginRequest
import com.github.woodsmarshes.chat.core.contract.serialization.ProjectJson
import com.github.woodsmarshes.chat.core.model.UserRole
import com.github.woodsmarshes.chat.module
import com.github.woodsmarshes.chat.repository.AdminAuditLogDataSourceImpl
import com.github.woodsmarshes.chat.repository.AuthSessionSourceImpl
import com.github.woodsmarshes.chat.repository.UserDataSourceImpl
import com.github.woodsmarshes.chat.repository.UserSettingDataSourceImpl
import com.github.woodsmarshes.chat.repository.database.schema.ALL_SCHEMA_TABLES
import com.github.woodsmarshes.chat.support.TestDb
import com.github.woodsmarshes.chat.utils.closeHikariDataSource
import com.github.woodsmarshes.chat.utils.connectToPostgresDatabase
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.config.MapApplicationConfig
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.junit.Assume.assumeTrue
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

class AdminBootstrapDatabaseTest {
    @Test
    fun applicationBootstrapsBeforeItAcceptsLoginRequests() =
        testApplication {
            TestDb.reset()
            withPasswordFile { file ->
                environment {
                    config =
                        MapApplicationConfig(
                            "ktor.development" to "true",
                            "database.type" to "h2",
                            "postgres.url" to "jdbc:postgresql://localhost:5432/unused",
                            "postgres.username" to "postgres",
                            "postgres.password" to "unused-by-h2",
                            "jwt.secret" to "bootstrap-test-only-secret",
                            "admin.bootstrap.username" to "admin",
                            "admin.bootstrap.email" to "admin@test.local",
                            "admin.bootstrap.passwordFile" to file.toString(),
                        )
                }
                application { module() }
                val loginClient = createClient { install(ContentNegotiation) { json(ProjectJson) } }
                val response =
                    loginClient.post("/v1/auth/login") {
                        contentType(ContentType.Application.Json)
                        setBody(LoginRequest("admin@test.local", "test-only-long-password"))
                    }
                assertEquals(HttpStatusCode.OK, response.status)
                assertEquals(UserRole.ADMIN, response.body<AuthResponse>().user.role)
            }
        }

    @Test
    fun createsAdministratorOnceAndDoesNotRereadTheSecret() =
        runBlocking {
            TestDb.reset()
            withPasswordFile { file ->
                assertTrue(create(TestDb.database, file))
                val users = UserDataSourceImpl()
                val id = assertNotNull(users.findAuthInfoByEmail("admin@test.local")).userId
                val user = assertNotNull(users.getUserById(id))
                assertEquals(UserRole.ADMIN, user.role)
                assertFalse(create(TestDb.database, file.resolveSibling("missing-secret")))
                assertEquals(1, AdminAuditLogDataSourceImpl().listRecent(10).size)
            }
        }

    @Test
    fun conflictingMemberIsNotPromotedAndBootstrapCanBeRetried() =
        runBlocking {
            TestDb.reset()
            val users = UserDataSourceImpl()
            val existing = assertNotNull(users.insertUser("admin", "admin@test.local", "old-hash", "", UserRole.MEMBER))
            withPasswordFile { file ->
                assertFailsWith<IllegalStateException> { create(TestDb.database, file) }
                assertEquals(UserRole.MEMBER, users.getUserById(existing.id)?.role)
                assertTrue(create(TestDb.database, file, username = "another-admin", email = "another@test.local"))
            }
        }

    @Test
    fun failedSecretReadLeavesNoAdministratorOrBootstrapMarker() =
        runBlocking {
            TestDb.reset()
            withPasswordFile { file ->
                assertFailsWith<IllegalStateException> { create(TestDb.database, file.resolveSibling("missing-secret")) }
                assertEquals(0L, UserDataSourceImpl().countAdmins())
                assertTrue(create(TestDb.database, file))
            }
        }

    @Test
    fun postgresSerializesBootstrapAndRefreshRotation() =
        runBlocking {
            val configuredUrl = System.getenv("TEST_POSTGRES_URL")
            assumeTrue("TEST_POSTGRES_URL is required for PostgreSQL tests", !configuredUrl.isNullOrBlank())
            val url = requireNotNull(configuredUrl)
            val db = connectToPostgresDatabase(DatabaseConfig(url, "postgres", System.getenv("TEST_POSTGRES_PASSWORD").orEmpty()))
            val previous = TransactionManager.defaultDatabase
            try {
                TransactionManager.defaultDatabase = db
                transaction(db) { SchemaUtils.create(*ALL_SCHEMA_TABLES.toTypedArray()) }
                withPasswordFile { file ->
                    val results = List(2) { async(Dispatchers.IO) { create(db, file) } }.awaitAll()
                    assertEquals(1, results.count { it })
                    val userId = assertNotNull(UserDataSourceImpl().findAuthInfoByEmail("admin@test.local")).userId
                    val sessions = AuthSessionSourceImpl()
                    val expiresAt = Clock.System.now() + 1.days
                    val sid = assertNotNull(sessions.createSession(userId, "initial-refresh", expiresAt))
                    val rotations =
                        List(2) { n ->
                            async(Dispatchers.IO) { sessions.rotateRefreshToken("initial-refresh", "rotated-$n", expiresAt) }
                        }.awaitAll()
                    assertEquals(1, rotations.count { it })
                    assertTrue(sessions.isActive(sid, userId))
                    assertEquals(1, sessions.listByUser(userId).size)
                    assertTrue(sessions.revokeById(sid, userId))
                    assertFalse(sessions.isActive(sid, userId))
                }
            } finally {
                closeHikariDataSource(db)
                TransactionManager.defaultDatabase = previous
            }
        }

    private suspend fun create(
        db: Database,
        file: Path,
        username: String = "admin",
        email: String = "admin@test.local",
    ): Boolean =
        bootstrapAdmin(
            db,
            username,
            email,
            file.toString(),
            UserDataSourceImpl(),
            UserSettingDataSourceImpl(),
            AdminAuditLogDataSourceImpl(),
            HashingServiceImpl(),
        )

    private suspend fun withPasswordFile(block: suspend (Path) -> Unit) {
        val file = Files.createTempFile("bootstrap-test-", ".secret")
        try {
            Files.writeString(file, "test-only-long-password\n")
            block(file)
        } finally {
            Files.deleteIfExists(file)
        }
    }
}
