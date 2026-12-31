package com.github.woodsmarshes.chat.core.ui.components.avatar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import com.github.woodsmarshes.chat.core.ui.theme.LocalBubbleColors

val LocalServerBaseUrl = compositionLocalOf { "http://127.0.0.1:9051" }

private val avatarPalette =
    listOf(
        Color(0xFFC62828),
        Color(0xFF2E7D32),
        Color(0xFF1565C0),
        Color(0xFFBF360C),
        Color(0xFF6A1B9A),
        Color(0xFF00695C),
        Color(0xFFAD1457),
        Color(0xFF283593),
    )

fun resolveMediaUrl(
    url: String?,
    baseUrl: String,
): String? {
    val trimmed = url?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return when {
        trimmed.startsWith("http://") || trimmed.startsWith("https://") || trimmed.startsWith("file://") -> trimmed
        trimmed.startsWith("//") -> "https:$trimmed"
        trimmed.startsWith("/") -> "${baseUrl.trimEnd('/')}$trimmed"
        else -> "${baseUrl.trimEnd('/')}/$trimmed"
    }
}

/** First two code points of a display name, avoiding split surrogate pairs. */
internal fun avatarInitials(name: String?): String {
    val trimmed = name?.trim().orEmpty()
    if (trimmed.isEmpty()) return "?"
    val builder = StringBuilder()
    var index = 0
    var count = 0
    while (index < trimmed.length && count < 2) {
        val high = trimmed[index]
        val pair =
            high.isHighSurrogate() &&
                index + 1 < trimmed.length &&
                trimmed[index + 1].isLowSurrogate()
        val next = index + if (pair) 2 else 1
        builder.append(trimmed, index, next)
        index = next
        count++
    }
    return builder.toString().uppercase()
}

@Composable
fun UserAvatar(
    name: String?,
    avatarUrl: String?,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    showBorder: Boolean = false,
    showOnlineDot: Boolean = false,
    onClick: (() -> Unit)? = null,
    onLongPress: (() -> Unit)? = null,
    decorative: Boolean = false,
    onlineStatusDescription: String? = null,
) {
    val initials = avatarInitials(name)
    val bgColor = avatarColor(name)
    val contentColor = avatarContentColor(bgColor)
    val bubbleColors = LocalBubbleColors.current
    val resolvedAvatarUrl = resolveMediaUrl(avatarUrl, LocalServerBaseUrl.current)
    val strings = LocalStrings.current
    val initialsFontSize = with(LocalDensity.current) { (size * 0.38f).toSp() }

    val interactionModifier =
        when {
            onClick != null && onLongPress != null -> {
                Modifier
                    .clip(CircleShape)
                    .combinedClickable(
                        onClick = onClick,
                        onLongClick = onLongPress,
                    )
            }

            onClick != null -> {
                Modifier
                    .clip(CircleShape)
                    .clickable { onClick() }
            }

            else -> {
                Modifier
            }
        }
    val semanticsModifier =
        when {
            decorative -> {
                Modifier.clearAndSetSemantics {}
            }

            showOnlineDot && !onlineStatusDescription.isNullOrBlank() -> {
                Modifier.semantics(mergeDescendants = true) {
                    stateDescription = onlineStatusDescription
                }
            }

            else -> {
                Modifier
            }
        }

    Box(
        modifier =
            modifier
                .size(size)
                .then(interactionModifier)
                .then(semanticsModifier),
        contentAlignment = Alignment.Center,
    ) {
        if (resolvedAvatarUrl != null) {
            // State-driven AsyncImage: same visuals as the former SubcomposeAsyncImage
            // loading/error slots, without the per-avatar subcomposition cost in list rows.
            // Keyed on the URL: a recycled row whose avatar changed must not
            // keep showing the previous image's Success state.
            var imageState by remember(resolvedAvatarUrl) {
                mutableStateOf<AsyncImagePainter.State>(AsyncImagePainter.State.Empty)
            }
            Box(
                modifier =
                    Modifier
                        .size(size)
                        .clip(CircleShape)
                        .background(bgColor)
                        .then(
                            if (showBorder) {
                                Modifier.border(2.dp, bubbleColors.inputFieldBackground, CircleShape)
                            } else {
                                Modifier
                            },
                        ),
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(
                    model = resolvedAvatarUrl,
                    contentDescription = if (decorative) null else name ?: strings.avatarCd,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    onState = { imageState = it },
                )
                if (imageState !is AsyncImagePainter.State.Success) {
                    placeholderImage(size, contentColor)
                }
            }
        } else {
            Box(
                modifier =
                    Modifier
                        .size(size)
                        .clip(CircleShape)
                        .background(bgColor)
                        .then(
                            if (showBorder) {
                                Modifier.border(2.dp, bubbleColors.inputFieldBackground, CircleShape)
                            } else {
                                Modifier
                            },
                        ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = initials,
                    color = contentColor,
                    fontSize = initialsFontSize,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }

        if (showOnlineDot) {
            val dotSize = (size * 0.25f).coerceIn(8.dp, 14.dp)
            Box(
                modifier =
                    Modifier
                        .align(Alignment.BottomEnd)
                        .size(dotSize)
                        .clip(CircleShape)
                        .background(Color(0xFF2E7D32))
                        .border(1.5.dp, bubbleColors.surfaceColor, CircleShape)
                        .clearAndSetSemantics {},
            )
        }
    }
}

@Composable
private fun placeholderImage(
    size: Dp,
    tint: Color,
) {
    androidx.compose.material3.Icon(
        imageVector = Icons.Default.Person,
        contentDescription = null,
        modifier = Modifier.size(size * 0.6f),
        tint = tint.copy(alpha = 0.6f),
    )
}

private fun avatarContentColor(background: Color): Color = if (background.luminance() > 0.45f) Color(0xFF1B1B1F) else Color.White

private fun avatarColor(key: String?): Color {
    val hash = key?.hashCode() ?: 0
    val index = hash.mod(avatarPalette.size).let { if (it < 0) it + avatarPalette.size else it }
    return avatarPalette[index]
}
