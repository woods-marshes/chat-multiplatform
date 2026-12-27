package com.github.woodsmarshes.chat.core.ui.components.item

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.model.ArticleStatus
import com.github.woodsmarshes.chat.core.model.presentation.ArticleListUiModel
import com.github.woodsmarshes.chat.core.ui.components.AppDropdownMenu
import com.github.woodsmarshes.chat.core.ui.components.AppDropdownMenuItem
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import com.github.woodsmarshes.chat.core.ui.theme.isMiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType
import kotlin.math.roundToInt
import kotlin.uuid.Uuid
import top.yukonga.miuix.kmp.basic.Card as MiuixCard
import top.yukonga.miuix.kmp.basic.CardColors as MiuixCardColors
import top.yukonga.miuix.kmp.basic.CardDefaults as MiuixCardDefaults

/**
 * Renders article cards into a [LazyListScope] with per-item keys.
 */
fun LazyListScope.articleItems(
    itemCount: Int,
    itemProvider: (Int) -> ArticleListUiModel?,
    onArticleClick: (id: Uuid, authorId: Uuid) -> Unit,
    selectedArticleId: Uuid? = null,
    selectionMode: Boolean = false,
    selectedArticleIds: Set<Uuid> = emptySet(),
    onToggleSelection: ((id: Uuid) -> Unit)? = null,
    onDelete: ((id: Uuid) -> Unit)? = null,
    onMultiSelect: ((id: Uuid) -> Unit)? = null,
) {
    items(
        count = itemCount,
        key = { index -> itemProvider(index)?.id?.toString() ?: "pending_$index" },
        contentType = { "article" },
    ) { index ->
        val article = itemProvider(index) ?: return@items
        ArticleCardItem(
            article = article,
            selected = article.id == selectedArticleId,
            selectionMode = selectionMode,
            checked = article.id in selectedArticleIds,
            onClick = {
                if (selectionMode) {
                    onToggleSelection?.invoke(article.id)
                } else {
                    onArticleClick(article.id, article.authorId)
                }
            },
            onDelete = if (selectionMode) null else onDelete?.let { callback -> { callback(article.id) } },
            onMultiSelect = if (selectionMode) null else onMultiSelect?.let { callback -> { callback(article.id) } },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ArticleCardItem(
    article: ArticleListUiModel,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    selectionMode: Boolean = false,
    checked: Boolean = false,
    onDelete: (() -> Unit)? = null,
    onMultiSelect: (() -> Unit)? = null,
) {
    val strings = LocalStrings.current
    val highlighted = selected || (selectionMode && checked)
    val hasMenu = !selectionMode && (onDelete != null || onMultiSelect != null)
    var menuExpanded by remember { mutableStateOf(false) }
    var pressOffset by remember { mutableStateOf(Offset.Zero) }

    val cardContent: @Composable () -> Unit = {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = article.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val excerpt = article.excerpt
                    if (!excerpt.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = excerpt,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (selectionMode) {
                    Box(
                        modifier = Modifier.padding(start = 10.dp).size(22.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (checked) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                        } else {
                            Box(
                                modifier =
                                    Modifier
                                        .size(20.dp)
                                        .border(
                                            width = 1.5.dp,
                                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
                                            shape = CircleShape,
                                        ),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text =
                        when (article.status) {
                            ArticleStatus.DRAFT -> LocalStrings.current.articleStatusDraft
                            ArticleStatus.PUBLISHED -> LocalStrings.current.articleStatusPublished
                        },
                    style = MaterialTheme.typography.labelSmall,
                    color =
                        when (article.status) {
                            ArticleStatus.PUBLISHED -> MaterialTheme.colorScheme.primary
                            ArticleStatus.DRAFT -> MaterialTheme.colorScheme.error
                        },
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = article.authorDisplayName ?: article.authorUsername,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    val onLongClick: (() -> Unit)? =
        if (hasMenu) {
            { menuExpanded = true }
        } else {
            null
        }

    val outerModifier =
        modifier
            .fillMaxWidth()
            .then(
                if (isMiuixTheme()) {
                    Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp)
                } else {
                    Modifier.padding(start = 12.dp, end = 12.dp, top = 6.dp)
                },
            ).then(
                if (hasMenu) {
                    Modifier
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    if (event.type == PointerEventType.Press) {
                                        event.changes
                                            .firstOrNull()
                                            ?.position
                                            ?.let { pressOffset = it }
                                        if (event.buttons.isSecondaryPressed) {
                                            menuExpanded = true
                                            event.changes.forEach { it.consume() }
                                        }
                                    }
                                }
                            }
                        }.onPreviewKeyEvent { event ->
                            val isMenuKey =
                                event.key == Key.Menu ||
                                    (event.key == Key.F10 && event.isShiftPressed)
                            if (hasMenu && event.type == KeyEventType.KeyDown && isMenuKey) {
                                pressOffset = Offset.Zero
                                menuExpanded = true
                                true
                            } else {
                                false
                            }
                        }
                } else {
                    Modifier
                },
            ).then(
                if (selectionMode) {
                    Modifier.semantics {
                        this.selected = checked
                        role = Role.Checkbox
                        toggleableState = ToggleableState(checked)
                    }
                } else {
                    Modifier
                },
            )

    Box(modifier = outerModifier) {
        if (isMiuixTheme()) {
            val colors =
                if (highlighted) {
                    MiuixCardColors(
                        color = MiuixTheme.colorScheme.tertiaryContainer,
                        contentColor = MiuixTheme.colorScheme.onSurfaceContainer,
                    )
                } else {
                    MiuixCardDefaults.defaultColors()
                }
            MiuixCard(
                modifier = Modifier.fillMaxWidth(),
                colors = colors,
                pressFeedbackType = PressFeedbackType.Sink,
                showIndication = true,
                onClick = onClick,
                onLongPress = onLongClick,
            ) {
                cardContent()
            }
        } else {
            Card(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .combinedClickable(onClick = onClick, onLongClick = onLongClick),
                colors =
                    if (highlighted) {
                        CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        )
                    } else {
                        CardDefaults.cardColors()
                    },
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            ) {
                cardContent()
            }
        }

        // Mount the menu subtree only while open so closed cards stay cheap.
        if (hasMenu && menuExpanded) {
            Box(
                modifier =
                    Modifier
                        .align(Alignment.TopStart)
                        .offset {
                            IntOffset(
                                x = pressOffset.x.roundToInt(),
                                y = pressOffset.y.roundToInt(),
                            )
                        },
            ) {
                AppDropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    onMultiSelect?.let { callback ->
                        AppDropdownMenuItem(
                            text = strings.multiSelect,
                            leadingIcon = Icons.Default.CheckCircle,
                            onClick = {
                                menuExpanded = false
                                callback()
                            },
                        )
                    }
                    onDelete?.let { callback ->
                        AppDropdownMenuItem(
                            text = strings.articleDelete,
                            leadingIcon = Icons.Outlined.Delete,
                            danger = true,
                            onClick = {
                                menuExpanded = false
                                callback()
                            },
                        )
                    }
                }
            }
        }
    }
}
