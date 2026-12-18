package com.github.woodsmarshes.chat.app.navigation

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.ui.components.motion.AppMotion
import kotlin.math.roundToInt

private enum class CompactSlot { Navigation, Content }

/** One persistent bar; its drawing animation never resizes destination constraints. */
@Composable
internal fun CompactNavigationLayout(
    showNavigation: Boolean,
    navigation: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (bottomBarHeight: Dp) -> Unit,
) {
    val visibility by animateFloatAsState(
        targetValue = if (showNavigation) 1f else 0f,
        animationSpec = tween(AppMotion.PAGE_MILLIS),
        label = "CompactNavigationVisibility",
    )
    // The bar height changes after window insets arrive. Keep it in snapshot
    // state read by the content slot so subcomposition receives the new value;
    // capturing the first measured height in the subcompose lambda leaves
    // content sized for the inset-less bar and hides bottom FABs behind it.
    val measuredBarHeight = remember { mutableStateOf(0.dp) }
    SubcomposeLayout(modifier.fillMaxSize()) { constraints ->
        val navigationPlaceable =
            subcompose(CompactSlot.Navigation) {
                Box(Modifier.then(if (showNavigation) Modifier else Modifier.semantics { hideFromAccessibility() })) {
                    navigation()
                }
            }.single().measure(constraints.copy(minHeight = 0))
        val barHeight = navigationPlaceable.height.toDp()
        if (measuredBarHeight.value != barHeight) {
            measuredBarHeight.value = barHeight
        }
        val contentPlaceable =
            subcompose(CompactSlot.Content) {
                content(measuredBarHeight.value)
            }.single().measure(Constraints.fixed(constraints.maxWidth, constraints.maxHeight))
        layout(constraints.maxWidth, constraints.maxHeight) {
            contentPlaceable.placeRelative(0, 0)
            if (visibility > 0f) {
                navigationPlaceable.placeRelativeWithLayer(
                    x = 0,
                    y = compactBarTop(constraints.maxHeight, navigationPlaceable.height, visibility),
                ) { alpha = visibility }
            }
        }
    }
}

internal fun compactBarTop(
    containerHeight: Int,
    barHeight: Int,
    visibility: Float,
): Int = containerHeight - (barHeight * visibility.coerceIn(0f, 1f)).roundToInt()
