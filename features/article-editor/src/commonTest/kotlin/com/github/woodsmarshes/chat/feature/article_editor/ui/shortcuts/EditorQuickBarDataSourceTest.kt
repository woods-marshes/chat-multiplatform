package com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EditorQuickBarDataSourceTest {
    private class MemoryPreferencesDataStore(
        initial: Preferences = emptyPreferences(),
    ) : DataStore<Preferences> {
        private val state = MutableStateFlow(initial)

        override val data: Flow<Preferences> = state

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            val updated = transform(state.value)
            state.value = updated
            return updated
        }
    }

    private class FailingPreferencesDataStore : DataStore<Preferences> {
        override val data: Flow<Preferences> = flow { error("disk unavailable") }

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences = error("disk unavailable")
    }

    private class ReadThenFailPreferencesDataStore(
        initial: Preferences,
    ) : DataStore<Preferences> {
        override val data: Flow<Preferences> =
            flow {
                emit(initial)
                error("disk unavailable")
            }

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences = error("disk unavailable")
    }

    private class ReadableFailingWritePreferencesDataStore(
        initial: Preferences,
    ) : DataStore<Preferences> {
        override val data: Flow<Preferences> = MutableStateFlow(initial)

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences = error("disk unavailable")
    }

    private val scope = EditorQuickBarScope(serverBaseUrl = "http://127.0.0.1:9051/", actorId = "user-1")

    @Test
    fun emptyStoreReturnsDefaultConfig() =
        runTest {
            val source = EditorQuickBarDataSource(MemoryPreferencesDataStore())
            assertEquals(defaultEditorQuickBarConfig(), source.config(scope).first())
        }

    @Test
    fun saveNormalizesAndRoundTrips() =
        runTest {
            val source = EditorQuickBarDataSource(MemoryPreferencesDataStore())
            val config =
                EditorQuickBarConfig(
                    items =
                        listOf(
                            quickBarText("a", "——", "破折号", cursorOffset = 2),
                            EditorQuickBarItem(id = "broken", kind = EditorQuickBarItemKind.FUNCTION),
                            quickBarFunction("b", EditorQuickBarFunction.SCROLL_BOTTOM, "底部", iconOnly = true),
                        ),
                    showQuickBar = false,
                    showFormatToolbar = false,
                    contentWidth = EditorContentWidth.WIDE,
                )
            source.save(scope, config)
            val loaded = source.config(scope).first()
            assertEquals(2, loaded.items.size)
            assertEquals("a", loaded.items[0].id)
            assertTrue(loaded.items[1].iconOnly)
            assertEquals(false, loaded.showQuickBar)
            assertEquals(false, loaded.showFormatToolbar)
            assertEquals(EditorContentWidth.WIDE, loaded.contentWidth)
        }

    @Test
    fun legacyPayloadWithoutVisibilityFlagsDefaultsToVisible() =
        runTest {
            val key = stringPreferencesKey("editor-quick-bar:${scope.serverBaseUrl!!.length}:${scope.serverBaseUrl}:${scope.actorId}")
            val raw =
                """{"version":1,"items":[{"id":"ok","kind":"TEXT","content":"——","title":"破折号"}]}"""
            val store = MemoryPreferencesDataStore(mutablePreferencesOf(key to raw))
            val loaded = EditorQuickBarDataSource(store).config(scope).first()
            assertEquals(1, loaded.items.size)
            assertTrue(loaded.showQuickBar)
            assertTrue(loaded.showFormatToolbar)
            assertEquals(EditorContentWidth.COMFORTABLE, loaded.contentWidth)
        }

    @Test
    fun contentWidthRoundTripsAllModesAndUnknownValueFallsBackToComfortable() =
        runTest {
            val source = EditorQuickBarDataSource(MemoryPreferencesDataStore())
            EditorContentWidth.entries.forEach { width ->
                source.save(scope, EditorQuickBarConfig(contentWidth = width))
                assertEquals(width, source.config(scope).first().contentWidth)
            }
            val key = stringPreferencesKey("editor-quick-bar:${scope.serverBaseUrl!!.length}:${scope.serverBaseUrl}:${scope.actorId}")
            val raw = """{"version":1,"items":[],"contentWidth":"giant"}"""
            val store = MemoryPreferencesDataStore(mutablePreferencesOf(key to raw))
            val loaded = EditorQuickBarDataSource(store).config(scope).first()
            assertEquals(EditorContentWidth.COMFORTABLE, loaded.contentWidth)
        }

    @Test
    fun primaryFunctionRoundTripsAndUnknownValueFallsBackToFormatOptions() =
        runTest {
            val source = EditorQuickBarDataSource(MemoryPreferencesDataStore())
            EditorQuickBarPrimaryFunction.entries.forEach { function ->
                source.save(scope, EditorQuickBarConfig(primaryFunction = function))
                assertEquals(function, source.config(scope).first().primaryFunction)
            }
            val key = stringPreferencesKey("editor-quick-bar:${scope.serverBaseUrl!!.length}:${scope.serverBaseUrl}:${scope.actorId}")
            val raw = """{"version":1,"items":[],"primaryFunction":"does_not_exist"}"""
            val store = MemoryPreferencesDataStore(mutablePreferencesOf(key to raw))
            val loaded = EditorQuickBarDataSource(store).config(scope).first()
            assertEquals(EditorQuickBarPrimaryFunction.FORMAT_OPTIONS, loaded.primaryFunction)
        }

    @Test
    fun legacyPayloadWithOnlyQuickBarHiddenKeepsFormatBarVisible() =
        runTest {
            val key = stringPreferencesKey("editor-quick-bar:${scope.serverBaseUrl!!.length}:${scope.serverBaseUrl}:${scope.actorId}")
            val raw =
                """{"version":1,"items":[{"id":"ok","kind":"TEXT","content":"——"}],"showQuickBar":false}"""
            val store = MemoryPreferencesDataStore(mutablePreferencesOf(key to raw))
            val loaded = EditorQuickBarDataSource(store).config(scope).first()
            assertFalse(loaded.showQuickBar)
            assertTrue(loaded.showFormatToolbar)
        }

    @Test
    fun unknownItemKindIsSkippedEvenWhenContentIsPresent() =
        runTest {
            val key = stringPreferencesKey("editor-quick-bar:${scope.serverBaseUrl!!.length}:${scope.serverBaseUrl}:${scope.actorId}")
            val raw =
                """{"version":1,"items":[{"id":"bad-kind","kind":"UNKNOWN","content":"text"},{"id":"ok","kind":"TEXT","content":"——"}]}"""
            val store = MemoryPreferencesDataStore(mutablePreferencesOf(key to raw))
            val loaded = EditorQuickBarDataSource(store).config(scope).first()
            assertEquals(listOf("ok"), loaded.items.map { it.id })
        }

    @Test
    fun partialScopesDoNotSharePreferencesWithEachOtherOrLocal() =
        runTest {
            val source = EditorQuickBarDataSource(MemoryPreferencesDataStore())
            val local = EditorQuickBarScope(serverBaseUrl = null, actorId = null)
            val serverOnly = EditorQuickBarScope(serverBaseUrl = "http://server-a", actorId = null)
            val actorOnly = EditorQuickBarScope(serverBaseUrl = null, actorId = "alice")
            val full = EditorQuickBarScope(serverBaseUrl = "http://server-a", actorId = "alice")
            val localConfig = EditorQuickBarConfig(showQuickBar = false)
            val serverConfig = EditorQuickBarConfig(showFormatToolbar = false)
            val actorConfig = EditorQuickBarConfig(showQuickBar = false, showFormatToolbar = false)
            source.save(local, localConfig)
            source.save(serverOnly, serverConfig)
            source.save(actorOnly, actorConfig)
            assertEquals(localConfig, source.config(local).first())
            assertEquals(serverConfig, source.config(serverOnly).first())
            assertEquals(actorConfig, source.config(actorOnly).first())
            assertEquals(defaultEditorQuickBarConfig(), source.config(full).first())
        }

    @Test
    fun scopedPreferencesAreIsolatedByServerAndActor() =
        runTest {
            val source = EditorQuickBarDataSource(MemoryPreferencesDataStore())
            val firstScope = EditorQuickBarScope("http://server-a", "alice")
            val secondScope = EditorQuickBarScope("http://server-a", "bob")
            val thirdScope = EditorQuickBarScope("http://server-b", "alice")
            val custom = EditorQuickBarConfig(items = listOf(quickBarText("only", "——", "破折号")))
            source.save(firstScope, custom)
            assertEquals(custom, source.config(firstScope).first())
            assertEquals(defaultEditorQuickBarConfig(), source.config(secondScope).first())
            assertEquals(defaultEditorQuickBarConfig(), source.config(thirdScope).first())
        }

    @Test
    fun corruptedPayloadFallsBackToDefault() =
        runTest {
            val key = stringPreferencesKey("editor-quick-bar:${scope.serverBaseUrl!!.length}:${scope.serverBaseUrl}:${scope.actorId}")
            val store =
                MemoryPreferencesDataStore(
                    mutablePreferencesOf(key to "{not-json"),
                )
            val loaded = EditorQuickBarDataSource(store).config(scope).first()
            assertEquals(defaultEditorQuickBarConfig(), loaded)
        }

    @Test
    fun partiallyInvalidPayloadKeepsValidItems() =
        runTest {
            val key = stringPreferencesKey("editor-quick-bar:${scope.serverBaseUrl!!.length}:${scope.serverBaseUrl}:${scope.actorId}")
            val raw =
                """{"version":1,"items":[{"id":"ok","kind":"TEXT","content":"——","title":"dash"},{"id":"bad","kind":"TEXT","content":""}]}"""
            val store = MemoryPreferencesDataStore(mutablePreferencesOf(key to raw))
            val loaded = EditorQuickBarDataSource(store).config(scope).first()
            assertEquals(1, loaded.items.size)
            assertEquals("ok", loaded.items.single().id)
            assertEquals(0, loaded.items.single().cursorOffset)
        }

    @Test
    fun structurallyInvalidItemDoesNotDiscardValidSiblings() =
        runTest {
            val key = stringPreferencesKey("editor-quick-bar:${scope.serverBaseUrl!!.length}:${scope.serverBaseUrl}:${scope.actorId}")
            val raw =
                """{"version":1,"items":[{"id":"ok","kind":"TEXT","content":"——","title":"dash"},{"kind":"TEXT","content":"missing id"},{"id":"bad-type","kind":"TEXT","content":123,"title":"bad"}]}"""
            val store = MemoryPreferencesDataStore(mutablePreferencesOf(key to raw))
            val loaded = EditorQuickBarDataSource(store).config(scope).first()
            assertEquals(1, loaded.items.size)
            assertEquals("ok", loaded.items.single().id)
            assertEquals("——", loaded.items.single().content)
        }

    @Test
    fun emptyStoredItemsListStaysEmpty() =
        runTest {
            val key = stringPreferencesKey("editor-quick-bar:${scope.serverBaseUrl!!.length}:${scope.serverBaseUrl}:${scope.actorId}")
            val store = MemoryPreferencesDataStore(mutablePreferencesOf(key to """{"version":1,"items":[]}"""))
            val loaded = EditorQuickBarDataSource(store).config(scope).first()
            assertTrue(loaded.items.isEmpty())
        }

    @Test
    fun readFailureFallsBackToDefault() =
        runTest {
            val loaded = EditorQuickBarDataSource(FailingPreferencesDataStore()).config(scope).first()
            assertEquals(defaultEditorQuickBarConfig(), loaded)
        }

    @Test
    fun laterReadFailureKeepsLastLoadedConfigWithoutEmittingDefault() =
        runTest {
            val key = stringPreferencesKey("editor-quick-bar:${scope.serverBaseUrl!!.length}:${scope.serverBaseUrl}:${scope.actorId}")
            val raw = """{"version":1,"items":[{"id":"ok","kind":"TEXT","content":"——"}],"showQuickBar":false}"""
            val source = EditorQuickBarDataSource(ReadThenFailPreferencesDataStore(mutablePreferencesOf(key to raw)))
            val emissions = source.config(scope).toList()
            assertEquals(1, emissions.size)
            assertFalse(emissions.single().showQuickBar)
        }

    @Test
    fun failedSavePropagatesAndKeepsPreviousStoredConfig() =
        runTest {
            val key = stringPreferencesKey("editor-quick-bar:${scope.serverBaseUrl!!.length}:${scope.serverBaseUrl}:${scope.actorId}")
            val raw = """{"version":1,"items":[{"id":"ok","kind":"TEXT","content":"——"}],"showQuickBar":false}"""
            val store = ReadableFailingWritePreferencesDataStore(mutablePreferencesOf(key to raw))
            val source = EditorQuickBarDataSource(store)
            assertFailsWith<IllegalStateException> {
                source.save(scope, EditorQuickBarConfig(showQuickBar = true, showFormatToolbar = false))
            }
            val loaded = source.config(scope).first()
            assertFalse(loaded.showQuickBar)
            assertTrue(loaded.showFormatToolbar)
        }
}
