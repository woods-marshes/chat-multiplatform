package com.github.woodsmarshes.chat.core.ui.components

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.flow.first

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal actual fun rememberImeSheetAnimation(): ImeSheetAnimation {
    val ime = WindowInsets.ime
    val imeTarget = WindowInsets.imeAnimationTarget
    val imeVisible = WindowInsets.isImeVisible
    val density = LocalDensity.current
    val imeVisibleState = rememberUpdatedState(imeVisible)
    return remember(ime, imeTarget, density) {
        AndroidImeSheetAnimation(
            ime = ime,
            imeTarget = imeTarget,
            imeVisible = imeVisibleState,
            density = density,
        )
    }
}

private class AndroidImeSheetAnimation(
    private val ime: WindowInsets,
    private val imeTarget: WindowInsets,
    private val imeVisible: State<Boolean>,
    private val density: Density,
) : ImeSheetAnimation {
    override val isActive: Boolean
        get() =
            ime.getBottom(density) > 0 ||
                imeTarget.getBottom(density) > 0 ||
                imeVisible.value

    override suspend fun awaitHidden(density: Density) {
        snapshotFlow {
            ime.getBottom(density) == 0 &&
                imeTarget.getBottom(density) == 0 &&
                !imeVisible.value
        }.first { hidden -> hidden }
    }
}
