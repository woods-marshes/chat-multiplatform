package com.github.woodsmarshes.chat.feature.articleeditor.ui

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.websocket.WebSockets
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ArticleNativeEditorSessionCloseTest {
    @Test
    fun closeBeforeRecoveryReadFinishesDoesNotOverwriteStoredRecovery() =
        runTest {
            val readStarted = CompletableDeferred<Unit>()
            val releaseRead = CompletableDeferred<Unit>()
            val writes = mutableListOf<ByteArray>()
            val store =
                object : NativeEditorRecoveryStore {
                    override suspend fun read(key: String): ByteArray? {
                        readStarted.complete(Unit)
                        releaseRead.await()
                        return byteArrayOf(1, 2, 3)
                    }

                    override suspend fun write(
                        key: String,
                        bytes: ByteArray,
                    ) {
                        writes += bytes
                    }
                }
            val dispatcher = StandardTestDispatcher(testScheduler)
            val sessionScope = CoroutineScope(SupervisorJob() + dispatcher)
            val client = HttpClient(CIO) { install(WebSockets) }
            try {
                val session =
                    ArticleNativeEditorSession(
                        scope = sessionScope,
                        httpClient = client,
                        recoveryStore = store,
                        recoveryKey = "instance-account-draft",
                        collabUrl = "ws://127.0.0.1:1",
                        roomId = "draft:11111111-1111-4111-8111-111111111111",
                        tokenProvider = { null },
                        userInfoName = null,
                        userInfoColor = null,
                        offlineEntry = true,
                        onSaveReady = {},
                        onSaveResult = { _, _ -> },
                    )
                runCurrent()
                assertTrue(readStarted.isCompleted)

                session.close()
                releaseRead.complete(Unit)
                advanceUntilIdle()
                sessionScope.cancel()

                assertFalse(writes.isNotEmpty(), "Uninitialized close must not replace recovered bytes")
            } finally {
                client.close()
            }
        }
}
