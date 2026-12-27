package com.github.woodsmarshes.chat.core.ui.theme

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.dp

/**
 * Shape tokens for Material 3 and Miuix styles.
 */
@Immutable
data class ShapeTokens(
    val small: CornerBasedShape,
    val medium: CornerBasedShape,
    val large: CornerBasedShape,
    val extraLarge: CornerBasedShape,
    val ownBubble: CornerBasedShape,
    val otherBubble: CornerBasedShape,
    val mediaBubble: CornerBasedShape,
)

object ShapeDefaults {
    val Default =
        ShapeTokens(
            small = RoundedCornerShape(8.dp),
            medium = RoundedCornerShape(12.dp),
            large = RoundedCornerShape(16.dp),
            extraLarge = RoundedCornerShape(24.dp),
            ownBubble = RoundedCornerShape(16.dp, 4.dp, 16.dp, 16.dp),
            otherBubble = RoundedCornerShape(4.dp, 16.dp, 16.dp, 16.dp),
            mediaBubble = RoundedCornerShape(16.dp),
        )

    val Miuix =
        ShapeTokens(
            small = RoundedCornerShape(10.dp),
            medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(20.dp),
            extraLarge = RoundedCornerShape(28.dp),
            ownBubble = RoundedCornerShape(18.dp, 6.dp, 18.dp, 18.dp),
            otherBubble = RoundedCornerShape(6.dp, 18.dp, 18.dp, 18.dp),
            mediaBubble = RoundedCornerShape(18.dp),
        )

    /** Material 3 [Shapes] derived from [Default] so the two shape systems stay in sync. */
    val DefaultM3Shapes: Shapes =
        Shapes(
            extraSmall = RoundedCornerShape(4.dp),
            small = Default.small,
            medium = Default.medium,
            large = Default.large,
            extraLarge = Default.extraLarge,
        )

    /** Material 3 [Shapes] derived from [Miuix] so the two shape systems stay in sync. */
    val MiuixM3Shapes: Shapes =
        Shapes(
            extraSmall = RoundedCornerShape(6.dp),
            small = Miuix.small,
            medium = Miuix.medium,
            large = Miuix.large,
            extraLarge = Miuix.extraLarge,
        )
}
