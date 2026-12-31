package com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts

import androidx.compose.runtime.Stable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.github.woodsmarshes.chat.core.common.AppDispatchers
import com.github.woodsmarshes.chat.feature.articleeditor.ui.defaultFormatToolbarVisible
import com.github.woodsmarshes.chat.feature.articleeditor.ui.isImeDrivenEditorPlatform
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

data class EditorQuickBarScope(
    val serverBaseUrl: String?,
    val actorId: String?,
)

@Stable
class EditorQuickBarDataSource(
    private val dataStore: DataStore<Preferences>,
) {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    private val writeScope = CoroutineScope(SupervisorJob() + AppDispatchers.io)
    private val writeMutex = Mutex()

    fun config(scope: EditorQuickBarScope): Flow<EditorQuickBarConfig> {
        var emitted = false
        return dataStore.data
            .map { preferences ->
                val raw = preferences[preferenceKey(scope)]
                val config = if (raw == null) defaultEditorQuickBarConfig() else decode(raw)
                emitted = true
                config
            }.catch { error ->
                if (error is CancellationException) throw error
                // Only a failed initial read falls back; keep the last loaded state on later errors.
                if (!emitted) emit(defaultEditorQuickBarConfig())
            }
    }

    suspend fun save(
        scope: EditorQuickBarScope,
        config: EditorQuickBarConfig,
    ) {
        val normalized = normalizeEditorQuickBarConfig(config)
        val encoded = json.encodeToString(normalized)
        dataStore.edit { preferences ->
            preferences[preferenceKey(scope)] = encoded
        }
    }

    /**
     * Serializes preference writes outside the composition lifecycle so leaving the editor does
     * not cancel a pending toggle; [onSettled] runs on the main dispatcher when the queue drains.
     */
    fun saveInBackground(
        scope: EditorQuickBarScope,
        config: EditorQuickBarConfig,
        onSettled: () -> Unit = {},
    ) {
        writeScope.launch {
            try {
                writeMutex.withLock { save(scope, config) }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Throwable) {
                // Keep the optimistic in-memory state usable when persistence fails.
            } finally {
                withContext(AppDispatchers.main) { onSettled() }
            }
        }
    }

    private fun decode(raw: String): EditorQuickBarConfig {
        val root =
            try {
                json.parseToJsonElement(raw)
            } catch (_: Throwable) {
                return defaultEditorQuickBarConfig()
            }
        val config = root as? JsonObject ?: return defaultEditorQuickBarConfig()
        val itemsArray = config["items"] as? JsonArray ?: return defaultEditorQuickBarConfig()
        val items =
            buildList {
                for (element in itemsArray) {
                    // A structurally invalid item is skipped so it cannot discard its valid siblings.
                    val item =
                        try {
                            json.decodeFromString<EditorQuickBarItem>(element.toString())
                        } catch (_: Throwable) {
                            continue
                        }
                    add(item)
                }
            }
        val version = (config["version"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: 1
        val showQuickBar = (config["showQuickBar"] as? JsonPrimitive)?.booleanOrNull ?: true
        val showFormatToolbar =
            (config["showFormatToolbar"] as? JsonPrimitive)?.booleanOrNull
                ?: defaultFormatToolbarVisible(isImeDrivenEditorPlatform())
        val contentWidth =
            when ((config["contentWidth"] as? JsonPrimitive)?.contentOrNull) {
                "wide" -> EditorContentWidth.WIDE
                "full" -> EditorContentWidth.FULL
                else -> EditorContentWidth.COMFORTABLE
            }
        val primaryFunction =
            when ((config["primaryFunction"] as? JsonPrimitive)?.contentOrNull) {
                "insert_image" -> EditorQuickBarPrimaryFunction.INSERT_IMAGE
                "history" -> EditorQuickBarPrimaryFunction.HISTORY
                "proposals" -> EditorQuickBarPrimaryFunction.PROPOSALS
                "tool_panel" -> EditorQuickBarPrimaryFunction.TOOL_PANEL
                else -> EditorQuickBarPrimaryFunction.FORMAT_OPTIONS
            }
        return normalizeEditorQuickBarConfig(
            EditorQuickBarConfig(
                version = version,
                items = items,
                showQuickBar = showQuickBar,
                showFormatToolbar = showFormatToolbar,
                contentWidth = contentWidth,
                primaryFunction = primaryFunction,
            ),
        )
    }

    private fun preferenceKey(scope: EditorQuickBarScope): Preferences.Key<String> {
        val server = scope.serverBaseUrl?.takeIf { it.isNotBlank() }
        val actor = scope.actorId?.takeIf { it.isNotBlank() }
        val suffix =
            when {
                server != null -> {
                    if (actor != null) "${server.length}:$server:$actor" else "server:${server.length}:$server"
                }

                actor != null -> {
                    "actor:${actor.length}:$actor"
                }

                else -> {
                    "local"
                }
            }
        return stringPreferencesKey("editor-quick-bar:$suffix")
    }
}
