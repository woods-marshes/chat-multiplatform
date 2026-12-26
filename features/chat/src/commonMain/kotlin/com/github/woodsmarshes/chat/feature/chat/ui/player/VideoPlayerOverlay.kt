package com.github.woodsmarshes.chat.feature.chat.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.github.woodsmarshes.chat.core.model.VideoContent
import com.github.woodsmarshes.chat.core.network.api.rest.MediaPlaybackSource
import com.github.woodsmarshes.chat.core.network.api.rest.MediaTicketResult
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import com.github.woodsmarshes.chat.feature.chat.ui.rememberChatMediaSource
import dev.nucleusframework.mediaplayer.InitialPlayerState
import dev.nucleusframework.mediaplayer.VideoPlayerSurface
import dev.nucleusframework.mediaplayer.rememberVideoPlayerState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Full-screen video player opened from a [com.github.woodsmarshes.chat.core.model.VideoContent]
 * bubble. Mobile and web render it over the chat pane; desktop hosts it in a separate window.
 * The player state is scoped to this overlay: leaving composition stops playback and releases
 * the native backend.
 */
@Composable
fun VideoPlayerOverlay(
    content: VideoContent,
    onDismiss: () -> Unit,
) {
    val strings = LocalStrings.current
    val media = rememberChatMediaSource(content.url, loadImmediately = false)
    var opened by remember(media) { mutableStateOf<VideoSource?>(null) }
    val source = opened?.source
    val playerState = opened?.let { key(media, it) { rememberVideoPlayerState() } }
    var position by remember(media) { mutableStateOf<Float?>(null) }
    var command by remember(media) { mutableStateOf<VideoLoad?>(VideoLoad(0f, true)) }
    var failedCommand by remember(media) { mutableStateOf<VideoLoad?>(null) }
    var playWhenReady by remember(media) { mutableStateOf(true) }
    var autoRenewed by remember(media) { mutableStateOf(false) }
    val error = playerState?.error

    LaunchedEffect(media, command) {
        val load = command ?: return@LaunchedEffect
        playerState?.pause()
        val refreshed = media.refresh()
        if (refreshed != null) {
            opened = VideoSource(refreshed, load)
        } else {
            opened = null
            failedCommand = load
            command = null
        }
    }

    LaunchedEffect(playerState, opened) {
        val current = opened ?: return@LaunchedEffect
        val player = playerState ?: return@LaunchedEffect
        val load = current.load
        playWhenReady = load.play
        // A fresh player cannot report readiness for the previous source.
        val start = if (load.position == 0f && load.play) InitialPlayerState.PLAY else InitialPlayerState.PAUSE
        player.openUri(current.source.url, start)
        val ready =
            withTimeoutOrNull(15_000) {
                snapshotFlow {
                    val readyToSeek = load.position == 0f || player.duration > 0
                    (player.hasMedia && readyToSeek) || player.error != null
                }.first { it }
                player.error == null
            } == true
        if (ready) {
            if (load.position > 0f) {
                player.seekTo(load.position)
                if (load.play) player.play()
            }
        } else {
            failedCommand = load
        }
        command = null
    }

    LaunchedEffect(error, source, command) {
        val previous = source ?: return@LaunchedEffect
        if (error != null && command == null && previous.needsRenewal() && failedCommand == null && !autoRenewed) {
            autoRenewed = true
            command = VideoLoad(position ?: playerState.sliderPos, playWhenReady)
        }
    }

    fun dismiss() {
        playerState?.pause()
        onDismiss()
    }

    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = true,
        onBackCompleted = ::dismiss,
    )

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(Color.Black),
    ) {
        if (playerState != null) VideoPlayerSurface(playerState, Modifier.fillMaxSize())

        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(12.dp),
        ) {
            IconButton(onClick = ::dismiss) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = strings.backCd,
                    tint = Color.White,
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            val unavailable = media.result == MediaTicketResult.Unavailable
            if (command != null || media.isLoading) {
                CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally), color = Color.White)
            } else if (unavailable || error != null || failedCommand != null) {
                Text(
                    if (unavailable) strings.chatMediaUnavailable else strings.chatMediaPlaybackFailed,
                    color = Color.White,
                )
                if (!unavailable) {
                    TextButton(onClick = {
                        autoRenewed = false
                        command = failedCommand ?: VideoLoad(position ?: playerState?.sliderPos ?: 0f, playWhenReady)
                        failedCommand = null
                    }) { Text(strings.retry, color = Color.White) }
                }
            }

            val controlsEnabled = command == null && !unavailable && error == null && failedCommand == null && source != null

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IconButton(
                    onClick = {
                        val player = playerState ?: return@IconButton
                        playWhenReady = !player.isPlaying
                        if (!playWhenReady) {
                            player.pause()
                        } else if (source?.needsRenewal() == true) {
                            command = VideoLoad(player.sliderPos, true)
                        } else {
                            player.play()
                        }
                    },
                    enabled = controlsEnabled,
                ) {
                    Icon(
                        imageVector = if (playerState?.isPlaying == true) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription =
                            if (playerState?.isPlaying == true) strings.pauseCd else strings.playCd,
                        tint = Color.White,
                    )
                }

                val sliderValue = position ?: playerState?.sliderPos ?: 0f
                val sliderState = rememberSliderState(value = sliderValue, trackRange = 0f..1000f)
                LaunchedEffect(sliderValue) {
                    if (sliderState.value != sliderValue) sliderState.value = sliderValue
                }
                Slider(
                    state = sliderState,
                    onValueChange = { position = it },
                    onValueChangeFinished = {
                        val player = playerState ?: return@Slider
                        position?.let { target ->
                            if (source?.needsRenewal() == true) {
                                command = VideoLoad(target, player.isPlaying)
                            } else {
                                player.seekTo(target)
                            }
                        }
                        position = null
                    },
                    enabled = controlsEnabled && playerState?.hasMedia == true,
                    modifier = Modifier.weight(1f),
                    colors =
                        SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = Color.White,
                            inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                        ),
                )

                Text(
                    text = "${playerState?.positionText.orEmpty()} / ${playerState?.durationText.orEmpty()}",
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

private data class VideoLoad(
    val position: Float,
    val play: Boolean,
)

private class VideoSource(
    val source: MediaPlaybackSource,
    val load: VideoLoad,
)
