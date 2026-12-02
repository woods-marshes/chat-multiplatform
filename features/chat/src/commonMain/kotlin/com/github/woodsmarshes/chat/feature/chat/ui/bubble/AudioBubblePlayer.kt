package com.github.woodsmarshes.chat.feature.chat.ui.bubble

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.github.woodsmarshes.chat.core.model.AudioContent
import com.github.woodsmarshes.chat.core.model.KmpMediaPlaybackState
import com.github.woodsmarshes.chat.core.network.api.rest.MediaPlaybackSource
import com.github.woodsmarshes.chat.core.network.api.rest.MediaTicketResult
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import com.github.woodsmarshes.chat.feature.chat.ui.rememberChatMediaSource
import io.github.kdroidfilter.composemediaplayer.audio.AudioPlayer
import io.github.kdroidfilter.composemediaplayer.audio.AudioPlayerState
import io.github.kdroidfilter.composemediaplayer.audio.ErrorListener
import io.github.kdroidfilter.composemediaplayer.audio.rememberAudioPlayerLiveState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull

internal object ChatAudioCoordinator {
    var activePlayer: AudioPlayer? = null
}

@Composable
fun AudioBubblePlayer(
    content: AudioContent?,
    isOwnMessage: Boolean,
    modifier: Modifier = Modifier,
) {
    if (content == null) return

    val live = rememberAudioPlayerLiveState()
    val player = live.player
    val strings = LocalStrings.current
    val media = rememberChatMediaSource(content.url, loadImmediately = false)
    var source by remember(media) { mutableStateOf<MediaPlaybackSource?>(null) }
    var command by remember(media) { mutableStateOf<AudioLoad?>(null) }
    var failedCommand by remember(media) { mutableStateOf<AudioLoad?>(null) }
    var resumePosition by remember(media) { mutableStateOf(0L) }
    val errorSignal = remember(player) { MutableStateFlow(0) }

    fun claimPlayback() {
        ChatAudioCoordinator.activePlayer?.takeIf { it !== player }?.pause()
        ChatAudioCoordinator.activePlayer = player
    }

    DisposableEffect(player) {
        player.setOnErrorListener(
            object : ErrorListener {
                override fun onError(message: String?) {
                    errorSignal.update { it + 1 }
                }
            },
        )
        onDispose {
            player.setOnErrorListener(
                object : ErrorListener {
                    override fun onError(message: String?) = Unit
                },
            )
            if (ChatAudioCoordinator.activePlayer === player) ChatAudioCoordinator.activePlayer = null
        }
    }

    LaunchedEffect(player, media) {
        errorSignal.collect { count ->
            if (count != 0 && command == null && ChatAudioCoordinator.activePlayer === player) {
                failedCommand = AudioLoad(player.currentPosition()?.takeIf { it > 0 } ?: resumePosition, true)
            }
        }
    }

    LaunchedEffect(player, media, command) {
        val load = command ?: return@LaunchedEffect
        claimPlayback()
        player.pause()
        val refreshed = media.refresh()
        source = refreshed
        if (refreshed != null && ChatAudioCoordinator.activePlayer === player) {
            player.release()
            val beforeStart = errorSignal.value
            player.play(refreshed.url)
            resumePosition = load.position
            if (load.position > 0 || !load.play) {
                val ready =
                    withTimeoutOrNull(15_000) {
                        while (ChatAudioCoordinator.activePlayer === player && errorSignal.value == beforeStart &&
                            player.currentPlayerState() != AudioPlayerState.PLAYING
                        ) {
                            delay(50)
                        }
                        ChatAudioCoordinator.activePlayer === player && errorSignal.value == beforeStart
                    } == true
                if (ready) {
                    if (load.position > 0) player.seekTo(load.position)
                    if (!load.play) player.pause()
                } else if (ChatAudioCoordinator.activePlayer === player) {
                    player.pause()
                    failedCommand = load
                }
            } else if (errorSignal.value != beforeStart) {
                failedCommand = load
            }
        } else if (refreshed == null) {
            player.release()
            failedCommand = load
        }
        command = null
    }

    val unavailable = media.result == MediaTicketResult.Unavailable
    val active = live.state == AudioPlayerState.PLAYING || live.state == AudioPlayerState.BUFFERING
    AudioBubble(
        content = content,
        isOwnMessage = isOwnMessage,
        modifier = modifier,
        state =
            KmpMediaPlaybackState(
                isPlaying = active && command == null && failedCommand == null,
                isLoading = command != null || live.state == AudioPlayerState.BUFFERING,
                progressFraction = if (live.duration > 0) (live.position.toFloat() / live.duration).coerceIn(0f, 1f) else 0f,
                durationMillis = live.duration,
            ),
        errorMessage =
            when {
                unavailable -> strings.chatMediaUnavailable
                failedCommand != null -> strings.chatMediaPlaybackFailed
                else -> null
            },
        onPlayPauseToggle =
            if (command != null || unavailable) {
                null
            } else {
                {
                    val failed = failedCommand
                    if (failed != null) {
                        failedCommand = null
                        command = failed
                    } else if (active) {
                        player.pause()
                    } else if (live.state == AudioPlayerState.IDLE || source?.needsRenewal() == true) {
                        command = AudioLoad(if (live.state == AudioPlayerState.IDLE) 0 else live.position, true)
                    } else {
                        claimPlayback()
                        player.play()
                    }
                }
            },
        onSeek =
            if (command != null || unavailable || failedCommand != null) {
                null
            } else {
                { fraction ->
                    if (live.duration > 0) {
                        val target = (fraction * live.duration).toLong()
                        if (source?.needsRenewal() == true) {
                            command = AudioLoad(target, active)
                        } else {
                            player.seekTo(target)
                        }
                    }
                }
            },
    )
}

private data class AudioLoad(
    val position: Long,
    val play: Boolean,
)
