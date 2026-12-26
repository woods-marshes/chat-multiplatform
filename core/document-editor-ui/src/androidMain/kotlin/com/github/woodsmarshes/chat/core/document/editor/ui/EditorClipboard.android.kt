package com.github.woodsmarshes.chat.core.document.editor.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.github.woodsmarshes.chat.core.document.editor.EditorClipboardContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
actual fun rememberEditorClipboard(): EditorClipboard {
    val context = LocalContext.current.applicationContext
    return remember(context) { AndroidEditorClipboard(context) }
}

private class AndroidEditorClipboard(
    private val context: Context,
) : EditorClipboard {
    private val manager: ClipboardManager =
        context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    override suspend fun read(): EditorClipboardContent? =
        withContext(Dispatchers.Main) {
            try {
                val clip = manager.primaryClip ?: return@withContext null
                if (clip.itemCount == 0) return@withContext null
                val item = clip.getItemAt(0)
                val html = item.htmlText?.toString()
                val plain = item.text?.toString() ?: item.coerceToText(context)?.toString().orEmpty()
                val json = html?.let(::extractTiptapJsonFromHtml)
                if (plain.isEmpty() && html.isNullOrEmpty() && json.isNullOrEmpty()) {
                    null
                } else {
                    EditorClipboardContent(plainText = plain, html = html, tiptapJson = json)
                }
            } catch (_: Throwable) {
                null
            }
        }

    override suspend fun write(content: EditorClipboardContent) {
        withContext(Dispatchers.Main) {
            try {
                val html = content.html?.let { embedTiptapJsonInHtml(it, content.tiptapJson) }
                val clip =
                    if (html != null) {
                        ClipData.newHtmlText("tiptap", content.plainText, html)
                    } else {
                        ClipData.newPlainText("tiptap", content.plainText)
                    }
                manager.setPrimaryClip(clip)
            } catch (_: Throwable) {
                // Clipboard access can be denied while the app is not in the foreground.
            }
        }
    }
}
