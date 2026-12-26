package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.github.woodsmarshes.chat.core.document.editor.EditorClipboardContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.EventQueue
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.io.InputStream
import java.io.Reader

@Composable
actual fun rememberEditorClipboard(): EditorClipboard = remember { JvmEditorClipboard() }

private class JvmEditorClipboard : EditorClipboard {
    private val htmlFlavor: DataFlavor? =
        try {
            DataFlavor("text/html;class=java.lang.String")
        } catch (_: Throwable) {
            null
        }
    private val jsonFlavor: DataFlavor? =
        try {
            DataFlavor("application/x-tiptap-json;class=java.lang.String")
        } catch (_: Throwable) {
            null
        }

    override suspend fun read(): EditorClipboardContent? =
        withContext(Dispatchers.IO) {
            try {
                onEdt {
                    val clipboard = Toolkit.getDefaultToolkit().systemClipboard
                    val flavors = clipboard.availableDataFlavors
                    val plain =
                        if (DataFlavor.stringFlavor in flavors) {
                            readTransferString(clipboard.getData(DataFlavor.stringFlavor)).orEmpty()
                        } else {
                            ""
                        }
                    val html =
                        readHtml(clipboard, flavors)
                    val json =
                        readJson(clipboard, flavors) ?: html?.let(::extractTiptapJsonFromHtml)
                    if (plain.isEmpty() && html.isNullOrEmpty() && json.isNullOrEmpty()) {
                        null
                    } else {
                        EditorClipboardContent(plainText = plain, html = html, tiptapJson = json)
                    }
                }
            } catch (_: Throwable) {
                null
            }
        }

    override suspend fun write(content: EditorClipboardContent) {
        withContext(Dispatchers.IO) {
            try {
                onEdt {
                    val html = content.html?.let { embedTiptapJsonInHtml(it, content.tiptapJson) }
                    val htmlFlavorValue = html
                    val json = content.tiptapJson
                    val plain = content.plainText
                    val flavors =
                        buildList {
                            add(DataFlavor.stringFlavor)
                            if (htmlFlavorValue != null && htmlFlavor != null) add(htmlFlavor!!)
                            if (!json.isNullOrBlank() && jsonFlavor != null) add(jsonFlavor!!)
                        }.toTypedArray()
                    val transferable =
                        object : Transferable {
                            override fun getTransferDataFlavors(): Array<DataFlavor> = flavors

                            override fun isDataFlavorSupported(flavor: DataFlavor): Boolean =
                                flavors.any { it == flavor || it.mimeType.equals(flavor.mimeType, ignoreCase = true) }

                            override fun getTransferData(flavor: DataFlavor): Any =
                                when {
                                    flavor == DataFlavor.stringFlavor -> {
                                        plain
                                    }

                                    htmlFlavor != null && flavor.mimeType.equals(htmlFlavor!!.mimeType, ignoreCase = true) -> {
                                        htmlFlavorValue.orEmpty()
                                    }

                                    jsonFlavor != null && flavor.mimeType.equals(jsonFlavor!!.mimeType, ignoreCase = true) -> {
                                        json.orEmpty()
                                    }

                                    else -> {
                                        throw IllegalArgumentException("Unsupported flavor: $flavor")
                                    }
                                }
                        }
                    Toolkit.getDefaultToolkit().systemClipboard.setContents(transferable, null)
                }
            } catch (_: Throwable) {
                // Clipboard access can be denied in restricted sessions; leave the engine untouched.
            }
        }
    }

    private fun readHtml(
        clipboard: java.awt.datatransfer.Clipboard,
        flavors: Array<DataFlavor>,
    ): String? {
        val preferred = htmlFlavor?.takeIf { it in flavors }
        val flavor =
            preferred ?: flavors.firstOrNull { it.mimeType.startsWith("text/html", ignoreCase = true) }
        if (flavor == null) return null
        return try {
            readTransferString(clipboard.getData(flavor))
        } catch (_: Throwable) {
            null
        }
    }

    private fun readJson(
        clipboard: java.awt.datatransfer.Clipboard,
        flavors: Array<DataFlavor>,
    ): String? {
        val flavor =
            jsonFlavor?.takeIf { it in flavors }
                ?: flavors.firstOrNull { it.mimeType.startsWith("application/x-tiptap-json", ignoreCase = true) }
        if (flavor == null) return null
        return try {
            readTransferString(clipboard.getData(flavor))
        } catch (_: Throwable) {
            null
        }
    }

    private fun readTransferString(data: Any?): String? =
        when (data) {
            null -> null
            is String -> data
            is InputStream -> data.bufferedReader(Charsets.UTF_8).use { it.readText() }
            is Reader -> data.use { it.readText() }
            is ByteArray -> data.decodeToString()
            else -> data.toString()
        }

    private fun <T> onEdt(block: () -> T): T {
        if (EventQueue.isDispatchThread()) return block()
        val result = arrayOfNulls<Any?>(1)
        val error = arrayOfNulls<Throwable>(1)
        EventQueue.invokeAndWait {
            try {
                result[0] = block()
            } catch (throwable: Throwable) {
                error[0] = throwable
            }
        }
        error[0]?.let { throw it }
        @Suppress("UNCHECKED_CAST")
        return result[0] as T
    }
}
