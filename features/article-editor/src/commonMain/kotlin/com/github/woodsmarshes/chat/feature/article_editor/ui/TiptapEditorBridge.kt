package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.github.woodsmarshes.chat.core.contract.serialization.ProjectJson
import com.github.woodsmarshes.chat.feature.articleeditor.model.CollabConfig
import com.github.woodsmarshes.chat.feature.articleeditor.model.CollabUserInfo
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

@Composable
expect fun TiptapEditorWebView(
    initialTitle: String,
    initialJsonStr: String,
    saveRequestId: String?,
    onSaveReady: (Boolean) -> Unit,
    onSaveResult: (String, String?) -> Unit,
    onMainRoomChanged: (String) -> Unit,
    collabUrl: String? = null,
    roomId: String? = null,
    token: String? = null,
    imageUploadUrl: String? = null,
    userInfoName: String? = null,
    userInfoColor: String? = null,
    modifier: Modifier = Modifier,
    recoveryActor: String? = null,
    recoveryInstance: String? = null,
    offlineEntry: Boolean = false,
)

/**
 * Builds the JavaScript expression that initializes `window.__editorShell` inside the WebView.
 *
 * Uses UTF-8 + Base64 + `decodeURIComponent(escape(window.atob(...)))` so arbitrary
 * titles, Tiptap JSON documents, and collaboration configs (containing CJK, emoji,
 * quotes, backslashes, or newlines) cross the JS bridge without escaping hazards.
 */
@OptIn(ExperimentalEncodingApi::class)
internal fun buildEditorInitializeScript(
    initialTitle: String,
    initialJsonStr: String,
    collabUrl: String? = null,
    roomId: String? = null,
    token: String? = null,
    imageUploadUrl: String? = null,
    userInfoName: String? = null,
    userInfoColor: String? = null,
    recoveryActor: String? = null,
    recoveryInstance: String? = null,
    offlineEntry: Boolean = false,
    useHostStorage: Boolean = false,
    nativeToolbar: Boolean = false,
): String {
    val titleExpr = decodeBase64Utf8JsExpr(initialTitle)
    val jsonExpr = decodeBase64Utf8JsExpr(initialJsonStr)

    val collabJsonStr =
        if (collabUrl != null && roomId != null) {
            ProjectJson.encodeToString(
                CollabConfig.serializer(),
                CollabConfig(
                    collabUrl = collabUrl,
                    roomId = roomId,
                    token = token,
                    imageUploadUrl = imageUploadUrl,
                    recoveryActor = recoveryActor,
                    recoveryInstance = recoveryInstance,
                    useHostStorage = useHostStorage,
                    nativeToolbar = nativeToolbar,
                    offlineEntry = offlineEntry,
                    userInfo =
                        CollabUserInfo(
                            name = userInfoName ?: "Anonymous",
                            color = userInfoColor ?: "#ffcc00",
                        ),
                ),
            )
        } else {
            null
        }

    val args =
        if (collabJsonStr != null) {
            "$titleExpr, $jsonExpr, ${decodeBase64Utf8JsExpr(collabJsonStr)}"
        } else {
            "$titleExpr, $jsonExpr"
        }
    return "window.__editorShell.initialize($args);"
}

@OptIn(ExperimentalEncodingApi::class)
private fun decodeBase64Utf8JsExpr(value: String): String {
    val encoded = Base64.encode(value.encodeToByteArray())
    return "decodeURIComponent(escape(window.atob(\"$encoded\")))"
}

internal data class EditorRecoveryRequest(
    val id: Int,
    val data: String?,
    val version: String?,
)

internal fun parseEditorRecovery(
    payload: String,
    instance: String?,
    actor: String?,
    room: String?,
): Pair<String, EditorRecoveryRequest>? {
    if (actor == null || instance == null || payload.length > 11_200_000) return null
    return runCatching {
        val body = ProjectJson.parseToJsonElement(payload).jsonObject

        fun field(name: String) = (body[name] as? JsonPrimitive)?.contentOrNull
        val id = field("id")?.toIntOrNull()?.takeIf { it > 0 } ?: return null
        val rawKey = field("key") ?: return null
        val parts = ProjectJson.decodeFromString<List<String>>(rawKey)
        if (parts.size != 3 || parts[0] != instance || parts[1] != actor || !parts[2].matches(Regex("draft:[0-9a-fA-F-]{36}"))) return null
        if (parts[2] != room && room?.startsWith("review:") == true) return null
        val data = field("data")
        val version = field("version")
        if (data != null && (data.length > 11_184_812 || version == null || version.length > 64)) return null
        rawKey to EditorRecoveryRequest(id, data, version)
    }.getOrNull()
}

internal fun recoveryReply(
    id: Int,
    ok: Boolean,
    data: String?,
    version: String?,
): String {
    fun js(value: String?) = value?.let { ProjectJson.encodeToString(String.serializer(), it) } ?: "null"
    return "window.__editorShell.recoveryResult($id, $ok, ${js(data)}, ${js(version)});"
}

internal fun editorPhase(payload: String): Pair<String, Long>? =
    runCatching {
        val json = ProjectJson.parseToJsonElement(payload).jsonObject
        val phase = (json["phase"] as? JsonPrimitive)?.content ?: return null
        if (phase !in editorPhases) return null
        val elapsed = (json["elapsed"] as? JsonPrimitive)?.content?.toLongOrNull() ?: return null
        phase to elapsed
    }.getOrNull()

private val editorPhases =
    setOf(
        "socket-open",
        "authenticated",
        "local-restored",
        "synchronized",
        "input-ready",
        "checkpoint-sent",
        "checkpoint-ack",
        "access-revoked",
        "closed",
    )
