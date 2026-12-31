package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalDensity

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal actual fun rememberEditorImeHandoffState(): EditorImeHandoffState {
    val density = LocalDensity.current
    val ime = WindowInsets.ime
    val target = WindowInsets.imeAnimationTarget
    val imeVisible = WindowInsets.isImeVisible
    val imeVisibleState = rememberUpdatedState(imeVisible)
    val state by remember(density, ime, target) {
        derivedStateOf {
            val targetVisible = target.getBottom(density) > 0
            EditorImeHandoffState(
                imeActive = ime.getBottom(density) > 0 || targetVisible || imeVisibleState.value,
                targetVisible = targetVisible,
            )
        }
    }
    return state
}
