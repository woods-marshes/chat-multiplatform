package com.github.woodsmarshes.chat.core.ui.utils

import android.os.Build
import android.view.RoundedCorner
import androidx.compose.runtime.Composable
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
    val insets = view.rootWindowInsets ?: return 0.dp

    // Read the physical top-left corner radius, if any.
    val topLeftCorner = insets.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)
    return if (topLeftCorner != null) {
        with(density) { topLeftCorner.radius.toDp() }
    } else {
        0.dp // Square screens report no corner radius.
    }
}
