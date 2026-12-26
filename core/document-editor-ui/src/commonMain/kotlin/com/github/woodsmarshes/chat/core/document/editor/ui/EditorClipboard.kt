package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.runtime.Composable
import com.github.woodsmarshes.chat.core.document.editor.EditorClipboardContent
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/** Platform clipboard bridge used by the native editor's copy/cut/paste shortcuts. */
interface EditorClipboard {
    suspend fun read(): EditorClipboardContent?

    suspend fun write(content: EditorClipboardContent)
}

@Composable
expect fun rememberEditorClipboard(): EditorClipboard

internal const val TIPTAP_JSON_COMMENT_PREFIX = "<!--tiptap-json:"
internal const val TIPTAP_JSON_COMMENT_SUFFIX = "-->"

@OptIn(ExperimentalEncodingApi::class)
internal fun embedTiptapJsonInHtml(
    html: String,
    tiptapJson: String?,
): String {
    if (tiptapJson.isNullOrBlank()) return html
    val encoded = Base64.Default.encode(tiptapJson.encodeToByteArray())
    return html + TIPTAP_JSON_COMMENT_PREFIX + encoded + TIPTAP_JSON_COMMENT_SUFFIX
}

@OptIn(ExperimentalEncodingApi::class)
internal fun extractTiptapJsonFromHtml(html: String): String? {
    val start = html.lastIndexOf(TIPTAP_JSON_COMMENT_PREFIX)
    if (start < 0) return null
    val contentStart = start + TIPTAP_JSON_COMMENT_PREFIX.length
    val end = html.indexOf(TIPTAP_JSON_COMMENT_SUFFIX, contentStart)
    if (end < 0) return null
    val encoded = html.substring(contentStart, end)
    return try {
        Base64.Default.decode(encoded).decodeToString()
    } catch (_: Throwable) {
        null
    }
}
