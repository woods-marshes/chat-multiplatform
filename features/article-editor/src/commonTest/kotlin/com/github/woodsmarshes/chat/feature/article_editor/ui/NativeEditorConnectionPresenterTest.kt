package com.github.woodsmarshes.chat.feature.articleeditor.ui

import com.github.woodsmarshes.chat.lyricist.ZhStrings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NativeEditorConnectionPresenterTest {
    private fun input(
        isConnected: Boolean = false,
        isAuthenticated: Boolean = false,
        isSynced: Boolean = false,
        isRevoked: Boolean = false,
        hasRecovery: Boolean = false,
        offlineEditSyncCount: Int = 0,
        isForeground: Boolean = true,
    ): NativeEditorConnectionInput =
        NativeEditorConnectionInput(
            isConnected = isConnected,
            isAuthenticated = isAuthenticated,
            isSynced = isSynced,
            isRevoked = isRevoked,
            hasRecovery = hasRecovery,
            offlineEditSyncCount = offlineEditSyncCount,
            isForeground = isForeground,
        )

    private fun healthy(
        hasRecovery: Boolean = false,
        offlineEditSyncCount: Int = 0,
        isForeground: Boolean = true,
    ): NativeEditorConnectionInput =
        input(
            isConnected = true,
            isAuthenticated = true,
            isSynced = true,
            hasRecovery = hasRecovery,
            offlineEditSyncCount = offlineEditSyncCount,
            isForeground = isForeground,
        )

    @Test
    fun fastStartupStaysSilentAndNeverShowsRecoveryNotice() {
        val presenter = NativeEditorConnectionPresenter(ZhStrings)
        assertNull(presenter.onInput(input(), 0L).statusText)
        assertEquals(1_000L, presenter.nextDeadlineMs())

        val ui = presenter.onInput(healthy(), 800L)
        assertNull(ui.statusText)
        assertNull(ui.recoveredNotice)
        assertNull(presenter.nextDeadlineMs())
        assertNull(presenter.onTick(5_000L).recoveredNotice)
    }

    @Test
    fun slowStartupShowsSyncingAfterGraceThenBriefRecoveryNotice() {
        val presenter = NativeEditorConnectionPresenter(ZhStrings)
        assertNull(presenter.onInput(input(), 0L).statusText)
        assertNull(presenter.onTick(999L).statusText)
        assertEquals(ZhStrings.articleEditorConnectionSyncing, presenter.onTick(1_000L).statusText)
        assertNull(presenter.nextDeadlineMs())

        val recovered = presenter.onInput(healthy(), 2_000L)
        assertNull(recovered.statusText)
        assertEquals(ZhStrings.articleEditorConnectionDocumentSynced, recovered.recoveredNotice)
        assertEquals(5_500L, presenter.nextDeadlineMs())
        assertEquals(ZhStrings.articleEditorConnectionDocumentSynced, presenter.onTick(5_499L).recoveredNotice)
        assertNull(presenter.onTick(5_500L).recoveredNotice)
        assertNull(presenter.nextDeadlineMs())
    }

    @Test
    fun briefDropAfterHealthyStaysInvisible() {
        val presenter = NativeEditorConnectionPresenter(ZhStrings)
        presenter.onInput(healthy(), 0L)
        val dropped = presenter.onInput(input(hasRecovery = true), 5_000L)
        assertNull(dropped.statusText)
        assertEquals(7_500L, presenter.nextDeadlineMs())

        val recovered = presenter.onInput(healthy(hasRecovery = true), 7_000L)
        assertNull(recovered.statusText)
        assertNull(recovered.recoveredNotice)
        assertNull(presenter.nextDeadlineMs())
    }

    @Test
    fun sustainedDropShowsReconnectOnlyAfterGrace() {
        val presenter = NativeEditorConnectionPresenter(ZhStrings)
        presenter.onInput(healthy(), 0L)
        assertNull(presenter.onInput(input(), 10_000L).statusText)
        assertNull(presenter.onTick(12_499L).statusText)

        val degraded = presenter.onTick(12_500L)
        assertEquals(ZhStrings.articleEditorConnectionReconnecting, degraded.statusText)
        assertFalse(degraded.isRevoked)

        val recovered = presenter.onInput(healthy(), 14_000L)
        assertNull(recovered.statusText)
        assertEquals(ZhStrings.articleEditorConnectionSyncRestored, recovered.recoveredNotice)
        assertEquals(17_500L, presenter.nextDeadlineMs())
        assertNull(presenter.onTick(17_500L).recoveredNotice)
    }

    @Test
    fun localRecoveryShowsOfflineEditingLabelWhileDisconnected() {
        val presenter = NativeEditorConnectionPresenter(ZhStrings)
        presenter.onInput(healthy(hasRecovery = true), 0L)
        presenter.onInput(input(hasRecovery = true), 10_000L)
        assertNull(presenter.onTick(12_499L).statusText)
        assertEquals(ZhStrings.articleEditorConnectionOfflineSaved, presenter.onTick(12_500L).statusText)

        val initial = NativeEditorConnectionPresenter(ZhStrings)
        assertNull(initial.onInput(input(hasRecovery = true), 0L).statusText)
        assertEquals(ZhStrings.articleEditorConnectionOfflineSaved, initial.onTick(1_000L).statusText)
    }

    @Test
    fun offlineEditsSyncedShowsSyncedNoticeEvenAfterFastReconnect() {
        val presenter = NativeEditorConnectionPresenter(ZhStrings)
        presenter.onInput(healthy(hasRecovery = true), 0L)
        presenter.onInput(input(hasRecovery = true), 1_000L)
        val recovered =
            presenter.onInput(
                healthy(hasRecovery = true, offlineEditSyncCount = 1),
                1_500L,
            )
        assertNull(recovered.statusText)
        assertEquals(ZhStrings.articleEditorConnectionChangesSynced, recovered.recoveredNotice)
        assertEquals(5_000L, presenter.nextDeadlineMs())
    }

    @Test
    fun degradedLabelStaysStableAcrossReconnectHandshakeAttempts() {
        val presenter = NativeEditorConnectionPresenter(ZhStrings)
        presenter.onInput(healthy(hasRecovery = true), 0L)
        presenter.onInput(input(hasRecovery = true), 10_000L)
        assertEquals(ZhStrings.articleEditorConnectionOfflineSaved, presenter.onTick(12_500L).statusText)

        val handshake =
            presenter.onInput(
                input(isConnected = true, isAuthenticated = false, isSynced = false, hasRecovery = true),
                13_000L,
            )
        assertEquals(ZhStrings.articleEditorConnectionOfflineSaved, handshake.statusText)
        assertNull(presenter.nextDeadlineMs())

        val authRetry =
            presenter.onInput(
                input(isConnected = true, isAuthenticated = true, isSynced = false, hasRecovery = true),
                14_000L,
            )
        assertEquals(ZhStrings.articleEditorConnectionOfflineSaved, authRetry.statusText)
        assertEquals(
            ZhStrings.articleEditorConnectionSyncRestored,
            presenter.onInput(healthy(hasRecovery = true), 15_000L).recoveredNotice,
        )
    }

    @Test
    fun backgroundRestartsGraceForNotYetVisibleDropAndSuppressesNoticesOnReturn() {
        val presenter = NativeEditorConnectionPresenter(ZhStrings)
        presenter.onInput(healthy(), 0L)
        presenter.onInput(input(), 1_000L)

        val background = presenter.onInput(input(isForeground = false), 2_000L)
        assertNull(background.statusText)
        assertNull(presenter.nextDeadlineMs())
        assertNull(presenter.onTick(100_000L).statusText)

        val returned = presenter.onInput(input(), 100_000L)
        assertNull(returned.statusText)
        assertEquals(102_500L, presenter.nextDeadlineMs())
        assertNull(presenter.onTick(102_499L).statusText)
        assertEquals(ZhStrings.articleEditorConnectionReconnecting, presenter.onTick(102_500L).statusText)

        presenter.onInput(input(isForeground = false), 103_000L)
        assertNull(presenter.onInput(healthy(offlineEditSyncCount = 2, isForeground = false), 104_000L).recoveredNotice)
        val foregroundHealthy = presenter.onInput(healthy(offlineEditSyncCount = 2), 105_000L)
        assertNull(foregroundHealthy.statusText)
        assertNull(foregroundHealthy.recoveredNotice)
    }

    @Test
    fun visibleDegradationSurvivesBackgroundAndClearsSilentlyIfRecovered() {
        val presenter = NativeEditorConnectionPresenter(ZhStrings)
        presenter.onInput(healthy(), 0L)
        presenter.onInput(input(), 1_000L)
        assertEquals(ZhStrings.articleEditorConnectionReconnecting, presenter.onTick(3_500L).statusText)

        val background = presenter.onInput(input(isForeground = false), 4_000L)
        assertNull(background.statusText)
        assertNull(presenter.nextDeadlineMs())
        assertNull(presenter.onTick(100_000L).statusText)

        val returned = presenter.onInput(input(), 100_000L)
        assertEquals(ZhStrings.articleEditorConnectionReconnecting, returned.statusText)
        assertNull(presenter.nextDeadlineMs())
        assertEquals(ZhStrings.articleEditorConnectionReconnecting, presenter.onTick(100_100L).statusText)

        presenter.onInput(input(isForeground = false), 101_000L)
        presenter.onInput(healthy(offlineEditSyncCount = 1, isForeground = false), 102_000L)
        val foregroundHealthy = presenter.onInput(healthy(offlineEditSyncCount = 1), 103_000L)
        assertNull(foregroundHealthy.statusText)
        assertNull(foregroundHealthy.recoveredNotice)
        assertNull(presenter.nextDeadlineMs())
    }

    @Test
    fun revocationShowsImmediateStatusAndNoTimers() {
        val presenter = NativeEditorConnectionPresenter(ZhStrings)
        val revoked = presenter.onInput(input(isRevoked = true), 0L)
        assertTrue(revoked.isRevoked)
        assertEquals(ZhStrings.articleEditorConnectionRevoked, revoked.statusText)
        assertNull(presenter.nextDeadlineMs())
        assertNull(presenter.onInput(input(isRevoked = true, isForeground = false), 100L).statusText)
        assertEquals(ZhStrings.articleEditorConnectionRevoked, presenter.onInput(input(isRevoked = true), 200L).statusText)
    }
}
