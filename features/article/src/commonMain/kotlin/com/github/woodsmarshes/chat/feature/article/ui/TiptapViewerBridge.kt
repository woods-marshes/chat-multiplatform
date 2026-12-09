package com.github.woodsmarshes.chat.feature.article.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

@Composable
expect fun TiptapViewerWebView(
    jsonContentStr: String,
    header: String,
    modifier: Modifier = Modifier,
    annotationJson: String? = null,
    glassBounds: List<Float>? = null,
    onAnnotation: (String, (Boolean) -> Unit) -> Unit = { _, reply -> reply(false) },
)

/**
 * Builds the JavaScript expression that invokes `window.__viewerShell.renderContent(...)`
 * inside the viewer WebView using the UTF-8 Base64 bridge protocol.
 */
@OptIn(ExperimentalEncodingApi::class)
internal fun buildViewerRenderScript(
    jsonContentStr: String,
    requestId: String? = null,
): String {
    val encoded = Base64.encode(jsonContentStr.encodeToByteArray())
    val contentExpr = "decodeURIComponent(escape(window.atob(\"$encoded\")))"
    return if (requestId != null) {
        val escapedRequestId =
            requestId
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
        "window.__viewerShell.renderContent($contentExpr, \"$escapedRequestId\");"
    } else {
        "window.__viewerShell.renderContent($contentExpr);"
    }
}

@OptIn(ExperimentalEncodingApi::class)
internal fun viewerAnnotationScript(json: String?): String {
    val encoded = json?.let { Base64.encode(it.encodeToByteArray()) }
    val value = encoded?.let { "decodeURIComponent(escape(window.atob(\"$it\")))" } ?: "null"
    return "window.__viewerShell.setAnnotations($value);"
}

internal fun handleViewerAnnotation(
    payload: String,
    handle: (String, (Boolean) -> Unit) -> Unit,
    reply: (String, Boolean) -> Unit,
) {
    if (payload.length > 8_000_000) return
    val obj = runCatching { Json.parseToJsonElement(payload).jsonObject }.getOrNull() ?: return
    val id = obj["id"]?.jsonPrimitive?.content?.takeIf { it.matches(Regex("[0-9-]{7,43}")) } ?: return
    val command = obj["command"]?.jsonPrimitive?.content
    if (command == null ||
        (command.length > 60_000 && !command.startsWith("tool:"))
    ) {
        reply(id, false)
    } else {
        handle(command) { reply(id, it) }
    }
}

internal fun viewerHeaderScript(header: String): String {
    val encoded = Base64.encode(header.encodeToByteArray())
    return "window.__viewerShell.setHeader(decodeURIComponent(escape(window.atob('$encoded'))));"
}
