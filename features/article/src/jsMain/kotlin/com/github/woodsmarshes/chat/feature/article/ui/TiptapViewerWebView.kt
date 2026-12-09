package com.github.woodsmarshes.chat.feature.article.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

@Composable
actual fun TiptapViewerWebView(
    jsonContentStr: String,
    header: String,
    modifier: Modifier,
    annotationJson: String?,
    glassBounds: List<Float>?,
    onAnnotation: (String, (Boolean) -> Unit) -> Unit,
) {
    // JS target uses web module's React-based rendering instead.
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(com.github.woodsmarshes.chat.core.ui.resources.LocalStrings.current.webViewerHint)
    }
}

@Composable
internal actual fun ReaderLayers(content: @Composable () -> Unit) {
    content()
}
