package com.github.woodsmarshes.chat.core.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Density

internal interface ImeSheetAnimation {
    val isActive: Boolean

    suspend fun awaitHidden(density: Density)
}

internal object InactiveImeSheetAnimation : ImeSheetAnimation {
    override val isActive: Boolean = false

    override suspend fun awaitHidden(density: Density) = Unit
}

@Composable
internal expect fun rememberImeSheetAnimation(): ImeSheetAnimation
