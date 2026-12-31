package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

private const val SHEET_ENTER_MILLIS = 220
private const val SHEET_EXIT_MILLIS = 180
private const val SHEET_MAX_HEIGHT_FRACTION = 0.9f
private const val SHEET_SCRIM_ALPHA = 0.32f
private const val IME_HANDOFF_TIMEOUT_MILLIS = 600L

/**
 * In-window modal bottom sheet for the editor.
 *
 * It opens while the IME is still animating away instead of waiting for the keyboard to
 * finish hiding, so the sheet replaces the keyboard in one motion. The content owns any
 * text fields; once the opening IME handoff settles, [imePadding] keeps those fields above
 * a keyboard opened from inside the sheet.
 */
@Composable
internal fun EditorInlineBottomSheet(
    show: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    onDismissFinished: (() -> Unit)? = null,
    onMountedChanged: (Boolean) -> Unit = {},
    panelHeightPx: Int = 0,
    content: @Composable ColumnScope.() -> Unit,
) {
    val currentOnDismissRequest by rememberUpdatedState(onDismissRequest)
    val currentOnDismissFinished by rememberUpdatedState(onDismissFinished)
    val currentOnMountedChanged by rememberUpdatedState(onMountedChanged)
    val keyboardController = LocalSoftwareKeyboardController.current
    val imeState = rememberEditorImeHandoffState()
    val progress = remember { Animatable(0f) }
    var mounted by remember { mutableStateOf(false) }
    var handoffImeHiding by remember { mutableStateOf(false) }
    var hasSeenImeTargetHidden by remember { mutableStateOf(false) }
    var finishPending by remember { mutableStateOf(false) }
    var expandedHeightDp by remember { mutableStateOf(0.dp) }
    val scrimInteraction = remember { MutableInteractionSource() }

    LaunchedEffect(show) {
        if (show) {
            mounted = true
            currentOnMountedChanged(true)
            finishPending = false
            expandedHeightDp = 0.dp
            val hidKeyboard = imeState.imeActive
            handoffImeHiding = hidKeyboard
            hasSeenImeTargetHidden = false
            // Keep editor focus while only hiding the IME; restoring focus would scroll the
            // text field and move the article under the keyboard-handoff panel.
            keyboardController?.hide()
            progress.animateTo(1f, tween(SHEET_ENTER_MILLIS))
        } else if (mounted) {
            progress.animateTo(0f, tween(SHEET_EXIT_MILLIS))
            mounted = false
            finishPending = true
        }
    }
    LaunchedEffect(mounted, finishPending) {
        if (!mounted && finishPending) {
            finishPending = false
            currentOnDismissFinished?.invoke()
            currentOnMountedChanged(false)
        }
    }
    LaunchedEffect(handoffImeHiding) {
        if (handoffImeHiding) {
            delay(IME_HANDOFF_TIMEOUT_MILLIS)
            handoffImeHiding = false
        }
    }
    LaunchedEffect(imeState.imeActive, imeState.targetVisible) {
        if (handoffImeHiding && imeState.targetVisible && hasSeenImeTargetHidden) {
            // A field inside the sheet asked for the keyboard again; start lifting immediately.
            handoffImeHiding = false
        }
        if (imeState.targetVisible) {
            hasSeenImeTargetHidden = false
        } else {
            hasSeenImeTargetHidden = true
            if (!imeState.imeActive) handoffImeHiding = false
        }
    }

    if (!mounted) return

    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxSize()
                .then(
                    if (shouldApplyEditorSheetImePadding(show = show, handoffImeHiding = handoffImeHiding)) {
                        Modifier.imePadding()
                    } else {
                        Modifier
                    },
                ),
    ) {
        val maxSheetHeight = maxHeight * SHEET_MAX_HEIGHT_FRACTION
        val panelHeightDp = with(LocalDensity.current) { panelHeightPx.toDp() }
        val maxExpandedHeightDp = (maxHeight - 24.dp).coerceAtLeast(panelHeightDp)
        val sheetHeightDp =
            (panelHeightDp + expandedHeightDp).coerceIn(panelHeightDp, maxExpandedHeightDp)
        Box(
            modifier =
                Modifier
                    .matchParentSize()
                    .graphicsLayer { alpha = progress.value }
                    .background(Color.Black.copy(alpha = SHEET_SCRIM_ALPHA))
                    .clickable(
                        interactionSource = scrimInteraction,
                        indication = null,
                        onClick = { if (show) currentOnDismissRequest() },
                    ),
        )
        Surface(
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .then(if (panelHeightPx > 0) Modifier.height(sheetHeightDp) else Modifier)
                    .graphicsLayer {
                        val progressValue = progress.value
                        alpha = progressValue
                        val slidePx = if (panelHeightPx > 0) 32.dp.toPx() else 48.dp.toPx()
                        translationY = (1f - progressValue) * slidePx
                    }.pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent()
                            }
                        }
                    },
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp,
            shadowElevation = 12.dp,
        ) {
            Box(modifier = if (panelHeightPx > 0) Modifier.fillMaxSize() else Modifier.fillMaxWidth()) {
                Column(
                    modifier =
                        Modifier
                            .then(
                                if (panelHeightPx > 0) {
                                    Modifier.fillMaxSize()
                                } else {
                                    Modifier.fillMaxWidth().heightIn(max = maxSheetHeight)
                                },
                            ).navigationBarsPadding()
                            .verticalScroll(rememberScrollState())
                            .padding(
                                start = 24.dp,
                                end = 24.dp,
                                top = if (panelHeightPx > 0) 28.dp else 16.dp,
                                bottom = 16.dp,
                            ),
                ) {
                    if (title != null) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Spacer(Modifier.height(16.dp))
                    }
                    content()
                }
                if (panelHeightPx > 0) {
                    val density = LocalDensity.current
                    Box(
                        modifier =
                            Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .height(24.dp)
                                .pointerInput(panelHeightDp, maxExpandedHeightDp) {
                                    detectDragGestures { change, dragAmount ->
                                        change.consume()
                                        val dragDp = with(density) { dragAmount.y.toDp() }
                                        val currentHeightDp =
                                            (panelHeightDp + expandedHeightDp)
                                                .coerceIn(panelHeightDp, maxExpandedHeightDp)
                                        expandedHeightDp =
                                            (currentHeightDp - dragDp)
                                                .coerceIn(panelHeightDp, maxExpandedHeightDp) - panelHeightDp
                                    }
                                },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier =
                                Modifier
                                    .size(width = 36.dp, height = 4.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)),
                        )
                    }
                }
            }
        }
    }
}

/** A dismissing sheet must stay anchored while the editor IME is restored underneath it. */
internal fun shouldApplyEditorSheetImePadding(
    show: Boolean,
    handoffImeHiding: Boolean,
): Boolean = show && !handoffImeHiding
