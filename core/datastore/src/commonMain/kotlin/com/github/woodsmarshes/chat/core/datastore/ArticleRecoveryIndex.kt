package com.github.woodsmarshes.chat.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.github.woodsmarshes.chat.core.model.AuthSessionSnapshot
import kotlinx.coroutines.flow.first
import kotlin.uuid.Uuid

class ArticleRecoveryIndex(
    private val store: DataStore<Preferences>,
) {
    suspend fun remember(
        session: AuthSessionSnapshot,
        article: Uuid,
        room: Uuid,
    ) {
        val key = key(session, article) ?: return
        store.edit { it[key] = room.toString() }
    }

    suspend fun room(
        session: AuthSessionSnapshot,
        article: Uuid,
    ): Uuid? {
        val key = key(session, article) ?: return null
        return store.data.first()[key]?.let(Uuid::parseOrNull)
    }

    private fun key(
        session: AuthSessionSnapshot,
        article: Uuid,
    ): Preferences.Key<String>? {
        val server = session.serverBaseUrl ?: return null
        val actor = session.user?.id ?: return null
        return stringPreferencesKey("recovery-room:${server.length}:$server:$actor:$article")
    }
}
