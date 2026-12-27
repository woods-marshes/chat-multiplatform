package com.github.woodsmarshes.chat.feature.articleeditor.ui

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class NativeRecoveryFlushCoordinatorTest {
    @Test
    fun readersAndLaterFlushesWaitForEarlierPendingFlushes() =
        runTest {
            val key = "coordinator-order"
            val generation = NativeRecoveryFlushCoordinator.activate(key)
            val first = assertNotNull(NativeRecoveryFlushCoordinator.beginWrite(key, generation))
            val second = assertNotNull(NativeRecoveryFlushCoordinator.beginWrite(key, generation))
            val firstGate = CompletableDeferred<Unit>()
            val events = mutableListOf<String>()

            launch {
                first.awaitPrevious()
                firstGate.await()
                events += "first"
                NativeRecoveryFlushCoordinator.complete(first)
            }
            launch {
                second.awaitPrevious()
                events += "second"
                NativeRecoveryFlushCoordinator.complete(second)
            }
            launch {
                NativeRecoveryFlushCoordinator.await(key)
                events += "read"
            }

            runCurrent()
            assertEquals(emptyList(), events)
            firstGate.complete(Unit)
            runCurrent()
            assertEquals(listOf("first", "second", "read"), events)
        }

    @Test
    fun supersededSessionCannotRegisterWrites() =
        runTest {
            val key = "coordinator-generation"
            val oldGeneration = NativeRecoveryFlushCoordinator.activate(key)
            val newGeneration = NativeRecoveryFlushCoordinator.activate(key)
            assertNull(NativeRecoveryFlushCoordinator.beginWrite(key, oldGeneration))
            val current = assertNotNull(NativeRecoveryFlushCoordinator.beginWrite(key, newGeneration))
            NativeRecoveryFlushCoordinator.complete(current)
            assertEquals(newGeneration, oldGeneration + 1L)
        }
}
