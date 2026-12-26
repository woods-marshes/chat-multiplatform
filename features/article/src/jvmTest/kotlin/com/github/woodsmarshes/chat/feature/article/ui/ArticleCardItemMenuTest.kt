package com.github.woodsmarshes.chat.feature.article.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.v2.runComposeUiTest
import com.github.woodsmarshes.chat.core.model.ArticleStatus
import com.github.woodsmarshes.chat.core.model.presentation.ArticleListUiModel
import com.github.woodsmarshes.chat.core.ui.components.item.ArticleCardItem
import com.github.woodsmarshes.chat.lyricist.ZhStrings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
class ArticleCardItemMenuTest {
    private val article =
        ArticleListUiModel(
            id = Uuid.parse("00000000-0000-0000-0000-0000000000c1"),
            title = "Article title",
            authorId = Uuid.parse("00000000-0000-0000-0000-0000000000c2"),
            authorUsername = "wood",
            authorDisplayName = null,
            authorAvatar = null,
            status = ArticleStatus.DRAFT,
            excerpt = "Excerpt",
            createdAt = Instant.fromEpochSeconds(0),
            updatedAt = Instant.fromEpochSeconds(0),
            publishedAt = null,
            coverImage = null,
            slug = null,
        )

    @Test
    fun rightClickOpensContextMenuWithDeleteAndMultiSelect() =
        runComposeUiTest {
            var clicked = 0
            var deleted = 0
            var multiSelected = 0
            setContent {
                MaterialTheme {
                    ArticleCardItem(
                        article = article,
                        onClick = { clicked++ },
                        onDelete = { deleted++ },
                        onMultiSelect = { multiSelected++ },
                    )
                }
            }

            onNodeWithText("Article title").performMouseInput { rightClick() }
            onNodeWithText(ZhStrings.articleDelete).assertIsDisplayed()
            onNodeWithText(ZhStrings.multiSelect).assertIsDisplayed()
            onNodeWithText(ZhStrings.articleDelete).performClick()
            assertEquals(1, deleted)
            assertEquals(0, clicked)
            assertEquals(0, multiSelected)

            onNodeWithText("Article title").performMouseInput { rightClick() }
            onNodeWithText(ZhStrings.multiSelect).performClick()
            assertEquals(1, multiSelected)
            assertEquals(0, clicked)
        }

    @Test
    fun longPressOpensContextMenu() =
        runComposeUiTest {
            var multiSelected = 0
            setContent {
                MaterialTheme {
                    ArticleCardItem(
                        article = article,
                        onClick = {},
                        onDelete = {},
                        onMultiSelect = { multiSelected++ },
                    )
                }
            }

            onNodeWithText("Article title").performTouchInput { longClick() }
            onNodeWithText(ZhStrings.multiSelect).assertIsDisplayed()
            onNodeWithText(ZhStrings.multiSelect).performClick()
            assertEquals(1, multiSelected)
        }

    @Test
    fun selectionModeShowsSelectedStateAndTogglesOnClick() =
        runComposeUiTest {
            var clicked = 0
            setContent {
                MaterialTheme {
                    ArticleCardItem(
                        article = article,
                        onClick = { clicked++ },
                        selectionMode = true,
                        checked = true,
                    )
                }
            }

            onNode(isSelected()).assertIsDisplayed()
            onNodeWithText("Article title").performClick()
            assertEquals(1, clicked)
        }
}
