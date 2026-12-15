package com.github.woodsmarshes.chat.feature.article.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.IntSize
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
 *
 * The test window is forced narrow so the panel uses the in-scene sheet; the desktop DialogWindow
 * cannot be created by the offscreen test runner.
 */
@OptIn(ExperimentalTestApi::class)
class ArticleDiscussionUiRenderTest {
    private val revision = Uuid.parse("00000000-0000-0000-0000-0000000000b1")
    private val narrowWindow =
        object : WindowInfo {
            override val isWindowFocused: Boolean = true
            override val containerSize: IntSize = IntSize(360, 800)
        }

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
                CompositionLocalProvider(LocalWindowInfo provides narrowWindow) {
                    NativeArticleDiscussion(
                        modifier = Modifier,
                        view = view(thread("alice", "First thread body"), thread("bob", "Second thread body")),
                        onGlass = {},
                        execute = { true },
                        reader = { _, _ -> },
                    )
                }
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
                CompositionLocalProvider(LocalWindowInfo provides narrowWindow) {
                    NativeArticleDiscussion(
                        modifier = Modifier,
                        view = view(thread("alice", "Closed thread body", resolved = true)),
                        onGlass = {},
                        execute = { true },
                        reader = { _, _ -> },
                    )
                }
            }

            onNodeWithContentDescription(ZhStrings.readerComments).performClick()

            onNodeWithText("Closed thread body").assertIsDisplayed()
            onNodeWithText(ZhStrings.readerResolved).assertIsDisplayed()
        }
}
