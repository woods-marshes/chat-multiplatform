package com.github.woodsmarshes.chat.feature.articleeditor.navigation

import androidx.compose.runtime.Immutable
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceMode
import com.github.woodsmarshes.chat.feature.articleeditor.ui.ArticleEditorScreen
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
@Immutable
data class ArticleEditorNavKey(
    val id: Uuid? = null,
    val invitedRoom: String? = null,
) : NavKey

fun EntryProviderScope<NavKey>.editorEntry(
    onBack: () -> Unit,
    onPublished: (Uuid, Uuid) -> Unit,
    onOpenSpace: (Uuid, SpaceMode) -> Unit = { _, _ -> },
    metadata: Map<String, Any> = emptyMap(),
) {
    entry<ArticleEditorNavKey>(metadata = metadata) { key ->
        ArticleEditorScreen(
            articleId = key.id,
            invitedRoom = key.invitedRoom,
            onBack = onBack,
            onPublished = onPublished,
            onOpenSpace = onOpenSpace,
        )
    }
}
