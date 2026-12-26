@file:OptIn(ExperimentalWasmJsInterop::class)

package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.github.woodsmarshes.chat.core.document.editor.EditorClipboardContent
import kotlinx.coroutines.await
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.JsAny
import kotlin.js.Promise

@Composable
actual fun rememberEditorClipboard(): EditorClipboard = remember { WebEditorClipboard() }

private external interface ClipboardPayload : JsAny {
    val value: String
}

@OptIn(ExperimentalEncodingApi::class)
private class WebEditorClipboard : EditorClipboard {
    override suspend fun read(): EditorClipboardContent? {
        return try {
            val encoded = readClipboardPayload().await().value
            if (encoded.isEmpty()) return null
            val separator = encoded.indexOf('\n')
            if (separator < 0) return null
            val plain = decodeBase64(encoded.substring(0, separator))
            val html = decodeBase64(encoded.substring(separator + 1)).takeIf { it.isNotEmpty() }
            val json = html?.let(::extractTiptapJsonFromHtml)
            if (plain.isEmpty() && html == null && json == null) {
                null
            } else {
                EditorClipboardContent(plainText = plain, html = html, tiptapJson = json)
            }
        } catch (_: Throwable) {
            null
        }
    }

    override suspend fun write(content: EditorClipboardContent) {
        val plain = content.plainText
        val html = content.html?.let { embedTiptapJsonInHtml(it, content.tiptapJson) }.orEmpty()
        try {
            writeClipboardPayload(plain, html).await()
        } catch (_: Throwable) {
            // Clipboard access needs a secure context and user activation.
        }
    }

    private fun decodeBase64(value: String): String =
        try {
            Base64.Default.decode(value).decodeToString()
        } catch (_: Throwable) {
            ""
        }
}

private fun readClipboardPayload(): Promise<ClipboardPayload> =
    js(
        """(() => {
            try {
                const clipboard = window.navigator && window.navigator.clipboard;
                if (!clipboard) return Promise.resolve({ value: '' });
                const encode = value => btoa(unescape(encodeURIComponent(value || '')));
                const format = (plain, html) => {
                    const text = plain || '';
                    const markup = html || '';
                    return { value: text || markup ? encode(text) + '\n' + encode(markup) : '' };
                };
                const readPlain = () =>
                    clipboard.readText ? clipboard.readText().catch(() => '') : Promise.resolve('');
                const fallback = () => readPlain().then(text => format(text, ''));
                if (clipboard.read && typeof ClipboardItem !== 'undefined') {
                    return clipboard.read().then(items => {
                        let htmlItem = null;
                        let plainItem = null;
                        for (let i = 0; i < items.length; i++) {
                            const item = items[i];
                            const types = item.types || [];
                            if (!htmlItem && types.includes('text/html')) htmlItem = item;
                            if (!plainItem && types.includes('text/plain')) plainItem = item;
                        }
                        const htmlPromise = htmlItem
                            ? htmlItem.getType('text/html').then(blob => blob.text()).catch(() => '')
                            : Promise.resolve('');
                        const plainPromise = plainItem
                            ? plainItem.getType('text/plain').then(blob => blob.text()).catch(() => '')
                            : Promise.resolve('');
                        return Promise.all([plainPromise, htmlPromise]).then(values => {
                            const plain = values[0] || '';
                            const html = values[1] || '';
                            if (plain || html) return format(plain, html);
                            return fallback();
                        });
                    }).catch(() => fallback());
                }
                return fallback();
            } catch (_) {
                return Promise.resolve({ value: '' });
            }
        })()""",
    )

private fun writeClipboardPayload(
    plain: String,
    html: String,
): Promise<JsAny?> =
    js(
        """(() => {
            try {
                const clipboard = window.navigator && window.navigator.clipboard;
                if (!clipboard) return Promise.resolve(null);
                const writePlain = () =>
                    clipboard.writeText ? clipboard.writeText(plain).catch(() => null) : Promise.resolve(null);
                if (html && clipboard.write && typeof ClipboardItem !== 'undefined') {
                    return clipboard.write([new ClipboardItem({
                        'text/html': new Blob([html], { type: 'text/html' }),
                        'text/plain': new Blob([plain], { type: 'text/plain' })
                    })]).catch(() => writePlain());
                }
                return writePlain();
            } catch (_) {
                return Promise.resolve(null);
            }
        })()""",
    )
