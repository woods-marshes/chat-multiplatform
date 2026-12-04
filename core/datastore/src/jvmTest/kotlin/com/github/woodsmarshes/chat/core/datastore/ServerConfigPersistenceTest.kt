package com.github.woodsmarshes.chat.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import com.github.woodsmarshes.chat.core.datastore.di.createPreferenceDataSources
import com.github.woodsmarshes.chat.core.model.AuthToken
import com.github.woodsmarshes.chat.core.model.User
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * The selected server address is a device-level setting: every credential
 * cleanup path must leave it untouched so the login screen can offer the last
 * server after logout.
 */
class ServerConfigPersistenceTest {
    private val instant = Instant.fromEpochMilliseconds(0)
    private val user = User(Uuid.NIL, "tester", null, null, null, null, instant, instant, null)
    private val token = AuthToken("access-token", "refresh-token", null)

    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    private fun sources(
        dir: Path,
        scope: CoroutineScope,
    ) = createPreferenceDataSources(
        filePath = dir.resolve("test.preferences_pb").toString(),
        scope = scope,
        json = json,
    )

    @Test
    fun serverSelectionSurvivesEveryCredentialCleanupPath() =
        runBlocking {
            val dir = Files.createTempDirectory("server-config-cleanup-")
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            try {
                val sources = sources(dir, scope)
                val url = "https://chat.example.com:8443"
                sources.authTokenDataSource.commitLoginSession(token, user, url)

                val capturedRefresh =
                    sources.authTokenDataSource.withCredentialLock {
                        sources.authTokenDataSource.invalidateAndClearLocked()
                    }
                assertEquals(token.refreshToken, capturedRefresh.refreshToken)
                assertEquals(url, capturedRefresh.serverBaseUrl)
                assertNull(sources.authTokenDataSource.currentSnapshot().serverBaseUrl)
                assertEquals(url, sources.serverConfigDataSource.currentServerBaseUrl())

                sources.authTokenDataSource.clearLoginSession()
                assertEquals(url, sources.serverConfigDataSource.currentServerBaseUrl())
            } finally {
                scope.cancel()
                dir.toFile().deleteRecursively()
            }
        }

    @Test
    fun credentialsAndTheirEndpointSurviveProcessRestartTogether() =
        runBlocking {
            val dir = Files.createTempDirectory("server-config-restart-")
            val url = "http://192.168.1.5:9051"
            try {
                val firstScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
                try {
                    sources(dir, firstScope).authTokenDataSource.commitLoginSession(token, user, url)
                } finally {
                    firstScope.cancel()
                }

                val secondScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
                try {
                    val sources = sources(dir, secondScope)
                    val session = sources.authTokenDataSource.sessionSnapshot.first()
                    assertEquals(url, sources.serverConfigDataSource.currentServerBaseUrl())
                    assertEquals(url, session.serverBaseUrl)
                    assertEquals(token.jwtToken, session.jwtToken)
                    assertEquals(token.refreshToken, session.refreshToken)
                    assertEquals(user, session.user)
                } finally {
                    secondScope.cancel()
                }
            } finally {
                dir.toFile().deleteRecursively()
            }
        }

    @Test
    fun failedSwitchDoesNotPublishAnyPartOfTheNewSession() =
        runBlocking {
            val store = FailingPreferencesStore()
            val tokens = AuthTokenDataSource(store, UserSettingDataSource(store, json))
            val server = ServerConfigDataSource(store)
            val firstEndpoint = "https://first.example.com:443"
            tokens.commitLoginSession(token, user, firstEndpoint)
            val before = tokens.sessionSnapshot.first()

            val epoch = tokens.beginAuthRequest()
            store.failWrite = true
            assertFailsWith<IOException> {
                tokens.withCredentialLock {
                    tokens.commitSessionLocked(
                        epoch,
                        user,
                        AuthToken("other-access", "other-refresh", null),
                        "https://second.example.com:443",
                    )
                }
            }

            assertEquals(before, tokens.sessionSnapshot.first())
            assertEquals(firstEndpoint, server.currentServerBaseUrl())
        }

    @Test
    fun olderTokensWithoutARecordedEndpointAreNotRestored() =
        runBlocking {
            val store = FailingPreferencesStore()
            store.data.value =
                preferencesOf(
                    AuthTokenDataSource.Keys.JWT_TOKEN to "old-access",
                    AuthTokenDataSource.Keys.REFRESH_TOKEN to "old-refresh",
                    ServerConfigDataSource.Keys.SERVER_BASE_URL to "https://old.example.com:443",
                )
            val tokens = AuthTokenDataSource(store, UserSettingDataSource(store, json))

            assertNull(tokens.currentSnapshot().jwtToken)
            assertNull(tokens.currentSnapshot().refreshToken)
            assertEquals("https://old.example.com:443", ServerConfigDataSource(store).currentServerBaseUrl())
        }

    private class FailingPreferencesStore : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        var failWrite = false

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            val next = transform(data.value)
            if (failWrite) throw IOException("Write failed")
            data.value = next
            return next
        }
    }
}
