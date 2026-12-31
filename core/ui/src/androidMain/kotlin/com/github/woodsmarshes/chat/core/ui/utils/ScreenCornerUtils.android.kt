package com.github.woodsmarshes.chat.core.ui.utils

import android.os.Build
import android.view.RoundedCorner
import android.view.ViewTreeObserver
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
actual fun rememberScreenCornerRadius(): Dp {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        return 0.dp
    }

    val view = LocalView.current
    val density = LocalDensity.current
    val cornerRadius = remember { mutableStateOf(0.dp) }
    DisposableEffect(view, density) {
        fun update() {
            val topLeftCorner =
                view.rootWindowInsets?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)
            val radius =
                if (topLeftCorner != null) {
                    with(density) { topLeftCorner.radius.toDp() }
                } else {
                    // Insets may arrive after the first frame; square screens keep zero.
                    0.dp
                }
            if (cornerRadius.value != radius) cornerRadius.value = radius
        }
        val listener = ViewTreeObserver.OnGlobalLayoutListener { update() }
        view.viewTreeObserver.addOnGlobalLayoutListener(listener)
        update()
        onDispose { view.viewTreeObserver.removeOnGlobalLayoutListener(listener) }
    }
    return cornerRadius.value
}
