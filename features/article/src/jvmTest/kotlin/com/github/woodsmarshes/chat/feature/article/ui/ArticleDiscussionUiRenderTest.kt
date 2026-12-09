package com.github.woodsmarshes.chat.feature.article.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationMessage
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationView
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleAnnotation
import com.github.woodsmarshes.chat.core.contract.dto.article.TextAnchor
import com.github.woodsmarshes.chat.core.contract.dto.article.TextSelection
import com.github.woodsmarshes.chat.lyricist.ZhStrings
import kotlin.test.Test
import kotlin.uuid.Uuid

/**
 * Renders the rebuilt annotation threads offscreen.
 *
 * Each thread became its own card and the destructive actions moved behind an overflow menu; the
 * reader itself is stubbed so no WebView is created. Opening the panel and asserting the thread
 * bodies proves the card layout composes and that the resolved state is visible.
 */
@OptIn(ExperimentalTestApi::class)
class ArticleDiscussionUiRenderTest {
    private val revision = Uuid.parse("00000000-0000-0000-0000-0000000000b1")

    private fun thread(
        author: String,
        body: String,
        resolved: Boolean = false,
    ): ArticleAnnotation =
        ArticleAnnotation(
            id = Uuid.random(),
            author = author,
            original = TextAnchor(revision, "intro", TextSelection(0, 0, 4, "quote")),
            discussion = true,
            resolved = resolved,
            canManage = true,
            canDelete = true,
            messages = listOf(AnnotationMessage(Uuid.random(), author, body, canDelete = true)),
            fullArticle = true,
        )

    private fun view(vararg threads: ArticleAnnotation) = AnnotationView(annotations = threads.toList(), canWrite = true)

    @Test
    fun openingThePanelRendersOneCardPerThread() =
        runComposeUiTest {
            setContent {
                NativeArticleDiscussion(
                    modifier = Modifier,
                    view = view(thread("alice", "First thread body"), thread("bob", "Second thread body")),
                    onGlass = {},
                    execute = { true },
                    reader = { _, _ -> },
                )
            }

            onNodeWithContentDescription(ZhStrings.readerComments).performClick()

            onNodeWithText("First thread body").assertIsDisplayed()
            onNodeWithText("Second thread body").assertIsDisplayed()
            onNodeWithText("alice").assertIsDisplayed()
            onNodeWithText("bob").assertIsDisplayed()
        }

    @Test
    fun aResolvedThreadShowsItsResolvedBadge() =
        runComposeUiTest {
            setContent {
                NativeArticleDiscussion(
                    modifier = Modifier,
                    view = view(thread("alice", "Closed thread body", resolved = true)),
                    onGlass = {},
                    execute = { true },
                    reader = { _, _ -> },
                )
            }

            onNodeWithContentDescription(ZhStrings.readerComments).performClick()

            onNodeWithText("Closed thread body").assertIsDisplayed()
            onNodeWithText(ZhStrings.readerResolved).assertIsDisplayed()
        }
}
