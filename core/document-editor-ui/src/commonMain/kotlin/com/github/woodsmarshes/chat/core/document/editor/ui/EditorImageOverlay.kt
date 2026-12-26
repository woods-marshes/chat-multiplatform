package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.github.woodsmarshes.chat.core.document.TiptapImage
import com.github.woodsmarshes.chat.core.document.ui.TiptapDocumentStyle
import com.github.woodsmarshes.chat.core.ui.components.avatar.LocalServerBaseUrl
import com.github.woodsmarshes.chat.core.ui.components.avatar.resolveMediaUrl
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun EditorImageOverlay(
    atom: EditorDisplayAtom,
    layout: TextLayoutResult,
    style: TiptapDocumentStyle,
    density: Density,
    scrollOffsetPx: () -> Int,
    onHeightMeasured: (Int) -> Unit,
    markerWidthsPx: Map<String, Float> = emptyMap(),
) {
    val image = atom.presentation.block as? TiptapImage ?: return
    val displayOffset = atom.displayOffset ?: return
    val textLength = layout.layoutInput.text.length
    if (textLength == 0) return
    val visualLine = layout.getLineForOffset(displayOffset.coerceIn(0, textLength - 1))
    val gapPx = with(density) { 8.dp.toPx() }
    val topPx = layout.getLineTop(visualLine) + gapPx
    val heightDp = with(density) { atom.contentHeightPx.toDp() }
    val baseUrl = LocalServerBaseUrl.current
    val model =
        remember(image.src, baseUrl) {
            if (image.src.startsWith("data:", ignoreCase = true)) {
                image.src
            } else {
                resolveMediaUrl(image.src, baseUrl) ?: image.src
            }
        }
    val declaredRatio = remember(image.width, image.height) { imageAspectRatio(image.width, image.height) }
    var loadedRatio by remember(image.src, model) { mutableStateOf<Float?>(null) }
    val ratio = declaredRatio ?: loadedRatio
    val indentPx = editorAtomIndentPx(atom.presentation, density, style, markerWidthsPx)
    val availableWidthPx = (layout.size.width.toFloat() - indentPx).coerceAtLeast(1f)
    LaunchedEffect(ratio, availableWidthPx) {
        val activeRatio = ratio
        if (activeRatio != null && activeRatio > 0f) {
            val measured = (availableWidthPx / activeRatio).roundToInt().coerceIn(48, 6000)
            if (abs(measured - atom.contentHeightPx) > 1f) {
                onHeightMeasured(measured)
            }
        }
    }
    var failed by remember(image.src) { mutableStateOf(false) }
    val indentDp = with(density) { indentPx.toDp() }
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(start = indentDp)
                .offset { IntOffset(0, topPx.roundToInt() - scrollOffsetPx()) }
                .height(heightDp)
                .clip(RoundedCornerShape(style.imageCornerRadius))
                .background(style.colors.imagePlaceholder),
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = model,
            contentDescription = image.alt ?: "image",
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit,
            onState = { state ->
                when (state) {
                    is AsyncImagePainter.State.Success -> {
                        failed = false
                        val intrinsic = state.painter.intrinsicSize
                        if (intrinsic.width > 0f && intrinsic.height > 0f) {
                            loadedRatio = intrinsic.width / intrinsic.height
                        }
                    }

                    is AsyncImagePainter.State.Error -> {
                        failed = true
                    }

                    else -> {
                        Unit
                    }
                }
            },
        )
        if (failed) {
            Text(
                text = image.alt?.takeIf { it.isNotBlank() } ?: LocalStrings.current.imageLoadFailed,
                modifier = Modifier.padding(16.dp),
                style =
                    style.body.copy(
                        color = style.colors.muted,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                    ),
            )
        }
    }
}

private fun imageAspectRatio(
    width: JsonPrimitive?,
    height: JsonPrimitive?,
): Float? {
    val widthValue = parseImageDimension(width) ?: return null
    val heightValue = parseImageDimension(height) ?: return null
    if (widthValue <= 0f || heightValue <= 0f) return null
    return widthValue / heightValue
}

private fun parseImageDimension(value: JsonPrimitive?): Float? =
    value
        ?.content
        ?.trim()
        ?.lowercase()
        ?.removeSuffix("px")
        ?.toFloatOrNull()
