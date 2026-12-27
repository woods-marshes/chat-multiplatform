package com.github.woodsmarshes.chat.feature.article.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionState
import androidx.compose.foundation.text.selection.rememberSelectionState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.ScrollWheel
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationMessage
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationView
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleAnnotation
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleShareConversation
import com.github.woodsmarshes.chat.core.contract.dto.article.TextAnchor
import com.github.woodsmarshes.chat.core.contract.dto.article.TextSelection
import com.github.woodsmarshes.chat.core.document.TiptapBlockquote
import com.github.woodsmarshes.chat.core.document.TiptapCodec
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapText
import com.github.woodsmarshes.chat.core.document.ui.TiptapDocumentLayout
import com.github.woodsmarshes.chat.core.model.DarkThemeConfig
import com.github.woodsmarshes.chat.core.model.ThemeBrand
import com.github.woodsmarshes.chat.core.ui.theme.LocalThemeConfig
import com.github.woodsmarshes.chat.core.ui.theme.ThemeConfig
import com.github.woodsmarshes.chat.lyricist.ZhStrings
import kotlinx.coroutines.CompletableDeferred
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
class NativeArticleReaderTest {
    private val revision = Uuid.parse("00000000-0000-0000-0000-0000000000b1")

    private val document =
        TiptapDocument(
            listOf(
                TiptapParagraph(blockId = "empty"),
                TiptapParagraph(blockId = "p1", content = listOf(TiptapText("Hello world"))),
                TiptapBlockquote(
                    blockId = "q1",
                    content =
                        listOf(
                            TiptapParagraph(blockId = "q1-p1", content = listOf(TiptapText("Alpha"))),
                            TiptapParagraph(blockId = "q1-p2", content = listOf(TiptapText("Beta"))),
                        ),
                ),
            ),
        )

    private val projection = TiptapArticleProjection(document)

    private fun selectLeaves(
        state: SelectionState,
        startLeaf: Int,
        startLocal: Int,
        endLeaf: Int,
        endLocal: Int,
    ) {
        var start = startLocal
        for (index in 0 until startLeaf) {
            start += projection.leaves[index].text.length
        }
        var end = endLocal
        for (index in 0 until endLeaf) {
            end += projection.leaves[index].text.length
        }
        state.select(TextRange(start, end))
    }

    @Test
    fun articleReaderRendersHeaderAndNativeDocument() =
        runComposeUiTest {
            setContent {
                MaterialTheme(colorScheme = lightColorScheme()) {
                    ArticleReader(
                        content = TiptapCodec.encode(document),
                        target = null,
                        modifier = Modifier.width(480.dp),
                        title = "Article Title",
                        author = "Alice",
                        date = "2026-12-23T10:00:00Z",
                    )
                }
            }
            waitForIdle()

            onNodeWithText("Article Title").assertIsDisplayed()
            onNodeWithText("Alice", substring = true).assertIsDisplayed()
            onNodeWithText("Hello world").assertIsDisplayed()
            onNodeWithText("Alpha").assertIsDisplayed()
            onNodeWithText("Beta").assertIsDisplayed()
        }

    @Test
    fun nativeReaderMapsComposeSelectionAndClearsTool() =
        runComposeUiTest {
            var selectionState: SelectionState? = null
            val tools = mutableListOf<PassageTool?>()
            val barVisibility = mutableListOf<Boolean>()
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(ThemeBrand.MATERIAL3, DarkThemeConfig.LIGHT),
                ) {
                    MaterialTheme(colorScheme = lightColorScheme()) {
                        val state = rememberSelectionState()
                        selectionState = state
                        NativeTiptapArticleReader(
                            document = document,
                            title = "Title",
                            author = "Alice",
                            date = null,
                            modifier = Modifier.width(480.dp),
                            interactive = true,
                            onBarVisible = { barVisibility += it },
                            onTool = { tools += it },
                            selectionState = state,
                        )
                    }
                }
            }
            waitForIdle()

            val state = requireNotNull(selectionState)
            assertEquals(
                projection.leaves.map { it.text },
                state.getSelectableTexts().map { it.text },
            )
            assertEquals(listOf(true), barVisibility)

            // Select "world" inside the paragraph at top-level block 1.
            runOnIdle { selectLeaves(state, startLeaf = 1, startLocal = 6, endLeaf = 1, endLocal = 11) }
            waitForIdle()

            val single = tools.filterNotNull().lastOrNull()
            assertNotNull(single)
            assertEquals(
                TextSelection(block = 1, start = 6, end = 11, quote = "world"),
                single.selection,
            )
            assertTrue(single.valid)
            assertFalse(single.existing)
            assertEquals(null, single.group)

            // Select across the two quote paragraphs; it maps to one top-level block but two
            // paragraph ranges, so it stays a copyable but non-annotation passage.
            runOnIdle { selectLeaves(state, startLeaf = 2, startLocal = 1, endLeaf = 3, endLocal = 2) }
            waitForIdle()
            val nested = tools.filterNotNull().last()
            assertEquals(
                TextSelection(block = 2, start = 1, end = 7, quote = "lphaBe"),
                nested.selection,
            )
            assertFalse(nested.valid)

            val beforeClear = tools.size
            runOnIdle { state.clear() }
            waitForIdle()
            assertTrue(tools.drop(beforeClear).any { it == null })
        }

    @Test
    fun selectionToolAnchorsAtCaretInsteadOfPointerRelease() =
        runComposeUiTest {
            val tools = mutableListOf<PassageTool?>()
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(ThemeBrand.MATERIAL3, DarkThemeConfig.LIGHT),
                ) {
                    MaterialTheme(colorScheme = lightColorScheme()) {
                        NativeTiptapArticleReader(
                            document = document,
                            title = "Title",
                            author = "Alice",
                            date = null,
                            modifier = Modifier.width(480.dp),
                            interactive = true,
                            onTool = { tools += it },
                        )
                    }
                }
            }
            waitForIdle()

            val node = onNodeWithText("Hello world").fetchSemanticsNode()
            val centerY = node.size.height / 2f
            onNodeWithText("Hello world").performMouseInput {
                moveTo(Offset(2f, centerY), delayMillis = 0)
                press()
                moveTo(Offset(400f, centerY), delayMillis = 100)
                release()
            }
            waitForIdle()

            val tool = tools.filterNotNull().lastOrNull()
            assertNotNull(tool)
            assertEquals("Hello world", tool.selection.quote)
            // The pointer released far right (0.83 of reader width); the anchor follows the
            // caret at the end of the short text instead of the release point or selection start.
            assertTrue(tool.anchor.x > 0.1f && tool.anchor.x < 0.5f, "Unexpected anchor: ${tool.anchor}")
            assertTrue(tool.anchor.top in 0f..1f)
            assertTrue(tool.anchor.bottom >= tool.anchor.top)
        }

    @Test
    fun repeatedSelectionTextAnchorsAtTheDraggedOccurrence() =
        runComposeUiTest {
            val repeatedText = "Target " + "filler ".repeat(36) + "Target tail"
            val firstOffset = repeatedText.indexOf("Target")
            val secondOffset = repeatedText.lastIndexOf("Target")
            val repeatedDocument =
                TiptapDocument(
                    listOf(
                        TiptapParagraph(blockId = "p1", content = listOf(TiptapText(repeatedText))),
                    ),
                )
            val tools = mutableListOf<PassageTool?>()
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(ThemeBrand.MATERIAL3, DarkThemeConfig.LIGHT),
                ) {
                    MaterialTheme(colorScheme = lightColorScheme()) {
                        NativeTiptapArticleReader(
                            document = repeatedDocument,
                            title = "Title",
                            author = "Alice",
                            date = null,
                            modifier = Modifier.width(480.dp),
                            interactive = true,
                            onTool = { tools += it },
                        )
                    }
                }
            }
            waitForIdle()

            val layouts = mutableListOf<TextLayoutResult>()
            onNodeWithText(repeatedText).performSemanticsAction(SemanticsActions.GetTextLayoutResult) {
                assertTrue(it(layouts))
            }
            val layout = layouts.single()
            assertTrue(
                layout.getLineForOffset(firstOffset) != layout.getLineForOffset(secondOffset),
                "Expected repeated occurrences on different wrapped lines",
            )
            val secondEnd = secondOffset + "Target".length
            val startCursor = layout.getCursorRect(secondOffset)
            val endCursor = layout.getCursorRect(secondEnd)
            onNodeWithText(repeatedText).performMouseInput {
                moveTo(Offset(startCursor.left + 1f, startCursor.center.y), delayMillis = 0)
                press()
                moveTo(Offset(endCursor.left + 1f, endCursor.center.y), delayMillis = 100)
                release()
            }
            waitForIdle()

            val tool = tools.filterNotNull().lastOrNull()
            assertNotNull(tool)
            assertEquals(
                TextSelection(0, secondOffset, secondEnd, "Target"),
                tool.selection,
                "Expected the dragged occurrence, not the first repeated match",
            )
        }

    @Test
    fun wrappedQuoteSelectionAnchorsAtCaretWhenPointerReleasesPastLineEnd() =
        runComposeUiTest {
            val quoteText =
                "原神你跳过了，崩铁你也不下，这次绝区零你还不玩就退群吧，看不到你一点进步，真的。" +
                    "玩笑归玩笑，第一眼确实没分辨出来没想到手游能够真实到这种地步，难怪法环DLC要提前上线，" +
                    "这要是撞上绝区零，那谁还买那玩儿。只能说黑神话要倒霉了，直面绝区零这个天命，销量估计会很惨。" +
                    "绝区零真的是动作游戏爱好者福音吧。本人法环dlc30小时，黑神话50小时，鬼泣50小时，燕云30小时，" +
                    "许多旧动作游戏也都玩过了，只有绝区零能给我一种刚接触动作游戏时的感动。这个盛夏，不简单..."
            val longDocument =
                TiptapDocument(
                    listOf(
                        TiptapBlockquote(
                            blockId = "q1",
                            content =
                                listOf(
                                    TiptapParagraph(blockId = "q-p", content = listOf(TiptapText(quoteText))),
                                ),
                        ),
                        TiptapParagraph(blockId = "after", content = listOf(TiptapText("6~7月：处处惊喜"))),
                    ),
                )
            val tools = mutableListOf<PassageTool?>()
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(ThemeBrand.MATERIAL3, DarkThemeConfig.LIGHT),
                ) {
                    MaterialTheme(colorScheme = lightColorScheme()) {
                        NativeTiptapArticleReader(
                            document = longDocument,
                            title = "Title",
                            author = "Alice",
                            date = null,
                            modifier = Modifier.width(480.dp),
                            interactive = true,
                            onTool = { tools += it },
                        )
                    }
                }
            }
            waitForIdle()

            val quoteNode = onNodeWithText(quoteText).fetchSemanticsNode()
            val startY = quoteNode.size.height / 12f
            val endY = quoteNode.size.height - startY
            onNodeWithText(quoteText).performMouseInput {
                moveTo(Offset(2f, startY), delayMillis = 0)
                press()
                moveTo(Offset(quoteNode.size.width - 2f, endY), delayMillis = 100)
                release()
            }
            waitForIdle()

            val tool = tools.filterNotNull().lastOrNull()
            assertNotNull(tool)
            assertTrue(tool.selection.block >= 0, "Expected mapped selection, got ${tool.selection}")
            assertTrue(tool.anchor.x < 0.85f, "Anchor should follow caret, got ${tool.anchor}")
        }

    @Test
    fun crossBlockDragMapsAndAnchorsAtSelectionEnd() =
        runComposeUiTest {
            val tools = mutableListOf<PassageTool?>()
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(ThemeBrand.MATERIAL3, DarkThemeConfig.LIGHT),
                ) {
                    MaterialTheme(colorScheme = lightColorScheme()) {
                        NativeTiptapArticleReader(
                            document = document,
                            title = "Title",
                            author = "Alice",
                            date = null,
                            modifier = Modifier.width(480.dp),
                            interactive = true,
                            onTool = { tools += it },
                        )
                    }
                }
            }
            waitForIdle()

            val start = onNodeWithText("Hello world").fetchSemanticsNode()
            val startBounds = start.boundsInRoot
            val rootBounds = onRoot().fetchSemanticsNode().boundsInRoot
            onRoot().performMouseInput {
                moveTo(Offset(startBounds.left + 2f, startBounds.center.y), delayMillis = 0)
                press()
                moveTo(Offset(rootBounds.right - 20f, rootBounds.bottom - 20f), delayMillis = 100)
                release()
            }
            waitForIdle()

            val tool = tools.filterNotNull().lastOrNull()
            assertNotNull(tool)
            assertTrue(tool.selection.block >= 0, "Expected mapped cross-block selection, got ${tool.selection}")
        }

    @Test
    fun dragAcrossQuoteAndFollowingBlockAnchorsAtSelectionEnd() =
        runComposeUiTest {
            val quoteText =
                "原神你跳过了，崩铁你也不下，这次绝区零你还不玩就退群吧，看不到你一点进步，真的。" +
                    "玩笑归玩笑，第一眼确实没分辨出来没想到手游能够真实到这种地步，难怪法环DLC要提前上线，" +
                    "这要是撞上绝区零，那谁还买那玩儿。只能说黑神话要倒霉了，直面绝区零这个天命，销量估计会很惨。" +
                    "绝区零真的是动作游戏爱好者福音吧。本人法环dlc30小时，黑神话50小时，鬼泣50小时，燕云30小时，" +
                    "许多旧动作游戏也都玩过了，只有绝区零能给我一种刚接触动作游戏时的感动。这个盛夏，不简单..."
            val longDocument =
                TiptapDocument(
                    listOf(
                        TiptapBlockquote(
                            blockId = "q1",
                            content =
                                listOf(
                                    TiptapParagraph(blockId = "q-p", content = listOf(TiptapText(quoteText))),
                                ),
                        ),
                        TiptapParagraph(blockId = "after", content = listOf(TiptapText("6~7月：处处惊喜"))),
                    ),
                )
            val tools = mutableListOf<PassageTool?>()
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(ThemeBrand.MATERIAL3, DarkThemeConfig.LIGHT),
                ) {
                    MaterialTheme(colorScheme = lightColorScheme()) {
                        NativeTiptapArticleReader(
                            document = longDocument,
                            title = "Title",
                            author = "Alice",
                            date = null,
                            modifier = Modifier.width(480.dp),
                            interactive = true,
                            onTool = { tools += it },
                        )
                    }
                }
            }
            waitForIdle()

            val quoteBounds = onNodeWithText(quoteText).fetchSemanticsNode().boundsInRoot
            val afterNode = onNodeWithText("6~7月：处处惊喜").fetchSemanticsNode()
            val afterBounds = afterNode.boundsInRoot
            onRoot().performMouseInput {
                moveTo(Offset(quoteBounds.left + 2f, quoteBounds.top + 12f), delayMillis = 0)
                press()
                moveTo(Offset(afterBounds.right - 2f, afterBounds.center.y), delayMillis = 100)
                release()
            }
            waitForIdle()

            val tool = tools.filterNotNull().lastOrNull()
            assertNotNull(tool)
            assertTrue(tool.selection.block >= 0, "Expected mapped selection, got ${tool.selection}")
            assertTrue(tool.selection.quote.contains("6~7月"), "Expected cross-block selection, got ${tool.selection.quote}")
            assertTrue(tool.anchor.x in 0f..1f && tool.anchor.top in 0f..1f)
        }

    @Test
    fun repeatedMouseSelectionsKeepStableSelectableNodes() =
        runComposeUiTest {
            var selectionState: SelectionState? = null
            val tools = mutableListOf<PassageTool?>()
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(ThemeBrand.MATERIAL3, DarkThemeConfig.LIGHT),
                ) {
                    MaterialTheme(colorScheme = lightColorScheme()) {
                        val state = rememberSelectionState()
                        selectionState = state
                        NativeTiptapArticleReader(
                            document = document,
                            title = "Title",
                            author = "Alice",
                            date = null,
                            modifier = Modifier.width(480.dp),
                            interactive = true,
                            onTool = { tools += it },
                            selectionState = state,
                        )
                    }
                }
            }
            waitForIdle()

            val centerY = onNodeWithText("Hello world").fetchSemanticsNode().size.height / 2f
            onNodeWithText("Hello world").performMouseInput {
                moveTo(Offset(2f, centerY), delayMillis = 0)
                press()
                moveTo(Offset(100f, centerY), delayMillis = 100)
                release()
            }
            waitForIdle()
            assertNotNull(tools.filterNotNull().lastOrNull())

            // Starting a second drag clears and re-requests text anchors; selectable nodes must
            // keep their IDs so SelectionManager does not lose its anchors mid-gesture.
            onNodeWithText("Hello world").performMouseInput {
                moveTo(Offset(100f, centerY), delayMillis = 0)
                press()
                moveTo(Offset(2f, centerY), delayMillis = 100)
                release()
            }
            waitForIdle()

            assertTrue(requireNotNull(selectionState).selectedTexts.isNotEmpty())
            val secondTool = tools.filterNotNull().lastOrNull()
            assertNotNull(secondTool)
            assertTrue(secondTool.selection.quote.isNotBlank())
        }

    @Test
    fun escapeDismissesSelectionAndTool() =
        runComposeUiTest {
            var selectionState: SelectionState? = null
            val tools = mutableListOf<PassageTool?>()
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(ThemeBrand.MATERIAL3, DarkThemeConfig.LIGHT),
                ) {
                    MaterialTheme(colorScheme = lightColorScheme()) {
                        val state = rememberSelectionState()
                        selectionState = state
                        NativeTiptapArticleReader(
                            document = document,
                            title = "Title",
                            author = "Alice",
                            date = null,
                            modifier = Modifier.width(480.dp),
                            interactive = true,
                            onTool = { tools += it },
                            selectionState = state,
                        )
                    }
                }
            }
            waitForIdle()

            val centerY = onNodeWithText("Hello world").fetchSemanticsNode().size.height / 2f
            onNodeWithText("Hello world").performMouseInput {
                moveTo(Offset(2f, centerY), delayMillis = 0)
                press()
                moveTo(Offset(120f, centerY), delayMillis = 100)
                release()
            }
            waitForIdle()
            assertNotNull(tools.filterNotNull().lastOrNull())

            onRoot().performKeyInput { pressKey(Key.Escape) }
            waitForIdle()
            assertTrue(requireNotNull(selectionState).selectedTexts.isEmpty())
            assertNull(tools.last())
        }

    @Test
    fun reverseDragSelectionAnchorsAtSelectionStart() =
        runComposeUiTest {
            val tools = mutableListOf<PassageTool?>()
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(ThemeBrand.MATERIAL3, DarkThemeConfig.LIGHT),
                ) {
                    MaterialTheme(colorScheme = lightColorScheme()) {
                        NativeTiptapArticleReader(
                            document = document,
                            title = "Title",
                            author = "Alice",
                            date = null,
                            modifier = Modifier.width(480.dp),
                            interactive = true,
                            onTool = { tools += it },
                        )
                    }
                }
            }
            waitForIdle()

            val centerY = onNodeWithText("Hello world").fetchSemanticsNode().size.height / 2f
            onNodeWithText("Hello world").performMouseInput {
                moveTo(Offset(80f, centerY), delayMillis = 0)
                press()
                moveTo(Offset(2f, centerY), delayMillis = 100)
                release()
            }
            waitForIdle()

            val tool = tools.filterNotNull().lastOrNull()
            assertNotNull(tool)
            assertTrue(tool.selection.quote.isNotBlank())
            assertTrue(tool.anchor.x < 0.1f, "Unexpected reverse anchor: ${tool.anchor}")
        }

    @Test
    fun clickingOutsideToolDismissesToolAndSelectionInOneClick() =
        runComposeUiTest {
            var selectionState: SelectionState? = null
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(ThemeBrand.MATERIAL3, DarkThemeConfig.LIGHT),
                ) {
                    MaterialTheme(colorScheme = lightColorScheme()) {
                        Box(Modifier.size(480.dp, 360.dp)) {
                            NativeArticleDiscussion(
                                modifier = Modifier.fillMaxSize(),
                                view = AnnotationView(annotations = emptyList(), canWrite = true),
                                execute = { true },
                            ) { readerModifier, onBarVisible, onTool, onOpenComments ->
                                val state = rememberSelectionState()
                                selectionState = state
                                NativeTiptapArticleReader(
                                    document = document,
                                    title = "Title",
                                    author = "Alice",
                                    date = null,
                                    modifier = readerModifier,
                                    interactive = true,
                                    onBarVisible = onBarVisible,
                                    onTool = onTool,
                                    onOpenComments = onOpenComments,
                                    selectionState = state,
                                )
                            }
                        }
                    }
                }
            }
            waitForIdle()

            val textNode = onNodeWithText("Hello world").fetchSemanticsNode()
            val centerY = textNode.size.height / 2f
            onNodeWithText("Hello world").performMouseInput {
                moveTo(Offset(2f, centerY), delayMillis = 0)
                press()
                moveTo(Offset(120f, centerY), delayMillis = 100)
                release()
            }
            waitForIdle()
            val state = requireNotNull(selectionState)
            assertTrue(state.selectedTexts.isNotEmpty(), "Expected drag selection before checking the toolbar")
            onNodeWithText(ZhStrings.copy).assertIsDisplayed()

            val otherNode = onNodeWithText("Beta").fetchSemanticsNode()
            onNodeWithText("Beta").performMouseInput {
                moveTo(Offset(4f, otherNode.size.height / 2f), delayMillis = 0)
                click(Offset(4f, otherNode.size.height / 2f))
            }
            waitForIdle()

            assertTrue(state.selectedTexts.isEmpty())
            onNodeWithText(ZhStrings.copy).assertDoesNotExist()
        }

    @Test
    fun passageToolButtonsClickWhenComposedAlone() =
        runComposeUiTest {
            var copied = false
            var highlighted = false
            var commented = false
            setContent {
                MaterialTheme(colorScheme = lightColorScheme()) {
                    Box(Modifier.size(480.dp, 360.dp)) {
                        PassageTools(
                            tool =
                                PassageTool(
                                    selection = TextSelection(0, 0, 5, "Hello"),
                                    valid = true,
                                    anchor = PassageAnchor(0.5f, 0.5f, 0.55f),
                                ),
                            marks = emptyList(),
                            writable = true,
                            busy = false,
                            bottomInsetPx = 0,
                            copy = { copied = true },
                            highlight = { highlighted = true },
                            comment = { commented = true },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            waitForIdle()
            onNodeWithText(ZhStrings.copy).performMouseInput { click() }
            waitForIdle()
            assertTrue(copied)
            onNodeWithText(ZhStrings.readerHighlight).performMouseInput { click() }
            waitForIdle()
            assertTrue(highlighted)
            onNodeWithText(ZhStrings.readerComments).performMouseInput { click() }
            waitForIdle()
            assertTrue(commented)
        }

    @Test
    fun selectionToolButtonsReceiveClicks() =
        runComposeUiTest {
            val commands = mutableListOf<String>()
            var selectionState: SelectionState? = null
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(ThemeBrand.MATERIAL3, DarkThemeConfig.LIGHT),
                ) {
                    MaterialTheme(colorScheme = lightColorScheme()) {
                        Box(Modifier.size(480.dp, 360.dp)) {
                            NativeArticleDiscussion(
                                modifier = Modifier.fillMaxSize(),
                                view = AnnotationView(annotations = emptyList(), canWrite = true),
                                execute = { command ->
                                    commands += command
                                    true
                                },
                            ) { readerModifier, onBarVisible, onTool, onOpenComments ->
                                val state = rememberSelectionState()
                                selectionState = state
                                NativeTiptapArticleReader(
                                    document = document,
                                    title = "Title",
                                    author = "Alice",
                                    date = null,
                                    modifier = readerModifier,
                                    interactive = true,
                                    onBarVisible = onBarVisible,
                                    onTool = onTool,
                                    onOpenComments = onOpenComments,
                                    selectionState = state,
                                )
                            }
                        }
                    }
                }
            }
            waitForIdle()

            fun selectHello() {
                val node = onNodeWithText("Hello world").fetchSemanticsNode()
                val centerY = node.size.height / 2f
                onNodeWithText("Hello world").performMouseInput {
                    moveTo(Offset(2f, centerY), delayMillis = 0)
                    press()
                    moveTo(Offset(120f, centerY), delayMillis = 100)
                    release()
                }
                waitForIdle()
            }

            selectHello()
            onNodeWithText(ZhStrings.copy).assertIsDisplayed()
            val copyNode = onNodeWithText(ZhStrings.copy).fetchSemanticsNode()
            onRoot().performMouseInput {
                click(Offset(copyNode.boundsInRoot.center.x, copyNode.boundsInRoot.top - 3f))
            }
            waitForIdle()
            onNodeWithText(ZhStrings.copy).assertIsDisplayed()
            assertTrue(
                requireNotNull(selectionState).selectedTexts.isNotEmpty(),
                "Clicking the toolbar surface collapsed the selection",
            )
            onRoot().performMouseInput { click(copyNode.boundsInRoot.center) }
            waitForIdle()
            onNodeWithText(ZhStrings.copy).assertDoesNotExist()
            assertTrue(
                requireNotNull(selectionState).selectedTexts.isNotEmpty(),
                "Clicking copy collapsed the selection instead of activating the tool",
            )
            val hello = onNodeWithText("Hello world").fetchSemanticsNode()
            onNodeWithText("Hello world").performMouseInput {
                moveTo(Offset(120f, hello.size.height / 2f), delayMillis = 0)
                scroll(30f, ScrollWheel.Vertical)
            }
            waitForIdle()
            onNodeWithText(ZhStrings.copy).assertDoesNotExist()
            assertTrue(requireNotNull(selectionState).selectedTexts.isNotEmpty())

            onRoot().performKeyInput { pressKey(Key.Escape) }
            waitForIdle()
            assertTrue(requireNotNull(selectionState).selectedTexts.isEmpty())

            selectHello()
            onNodeWithText(ZhStrings.readerHighlight).assertIsDisplayed()
            val highlightNode = onNodeWithText(ZhStrings.readerHighlight).fetchSemanticsNode()
            onRoot().performMouseInput { click(highlightNode.boundsInRoot.center) }
            waitForIdle()
            onNodeWithText(ZhStrings.readerHighlight).assertDoesNotExist()
            waitUntil(timeoutMillis = 5_000) { commands.isNotEmpty() }
            assertTrue(commands.any { it.contains("HIGHLIGHT") }, "Expected highlight command, got $commands")
        }

    @Test
    fun selectionToolCommentButtonOpensFilteredComments() =
        runComposeUiTest {
            val narrowWindow =
                object : WindowInfo {
                    override val isWindowFocused: Boolean = true
                    override val containerSize: IntSize = IntSize(360, 800)
                }
            var selectionState: SelectionState? = null
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(ThemeBrand.MATERIAL3, DarkThemeConfig.LIGHT),
                    LocalWindowInfo provides narrowWindow,
                ) {
                    MaterialTheme(colorScheme = lightColorScheme()) {
                        NativeArticleDiscussion(
                            modifier = Modifier,
                            view = AnnotationView(annotations = emptyList(), canWrite = true),
                            execute = { true },
                        ) { readerModifier, onBarVisible, onTool, onOpenComments ->
                            val state = rememberSelectionState()
                            selectionState = state
                            NativeTiptapArticleReader(
                                document = document,
                                title = "Article Title",
                                author = "Alice",
                                date = null,
                                modifier = readerModifier,
                                interactive = true,
                                onBarVisible = onBarVisible,
                                onTool = onTool,
                                onOpenComments = onOpenComments,
                                selectionState = state,
                            )
                        }
                    }
                }
            }
            waitForIdle()

            val textNode = onNodeWithText("Hello world").fetchSemanticsNode()
            val centerY = textNode.size.height / 2f
            onNodeWithText("Hello world").performMouseInput {
                moveTo(Offset(2f, centerY), delayMillis = 0)
                press()
                moveTo(Offset(120f, centerY), delayMillis = 100)
                release()
            }
            waitForIdle()
            assertTrue(requireNotNull(selectionState).selectedTexts.isNotEmpty())
            onNodeWithText(ZhStrings.readerComments).assertIsDisplayed()
            val commentNode = onNodeWithText(ZhStrings.readerComments).fetchSemanticsNode()
            onRoot().performMouseInput { click(commentNode.boundsInRoot.center) }
            waitForIdle()

            onNodeWithText(ZhStrings.readerLine).assertIsDisplayed()
            onNodeWithText(ZhStrings.copy).assertDoesNotExist()
        }

    @Test
    fun scrollingWithSelectionToolVisibleKeepsToolAndFollowsSelection() =
        runComposeUiTest {
            val tallDocument =
                TiptapDocument(
                    (0 until 30).map { index ->
                        TiptapParagraph(
                            blockId = "p$index",
                            content = listOf(TiptapText("Paragraph $index")),
                        )
                    },
                )
            var selectionState: SelectionState? = null
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(ThemeBrand.MATERIAL3, DarkThemeConfig.LIGHT),
                ) {
                    MaterialTheme(colorScheme = lightColorScheme()) {
                        Box(Modifier.size(480.dp, 320.dp)) {
                            NativeArticleDiscussion(
                                modifier = Modifier.fillMaxSize(),
                                view = AnnotationView(annotations = emptyList(), canWrite = true),
                                execute = { true },
                            ) { readerModifier, onBarVisible, onTool, onOpenComments ->
                                val state = rememberSelectionState()
                                selectionState = state
                                NativeTiptapArticleReader(
                                    document = tallDocument,
                                    title = "Title",
                                    author = "Alice",
                                    date = null,
                                    modifier = readerModifier,
                                    interactive = true,
                                    onBarVisible = onBarVisible,
                                    onTool = onTool,
                                    onOpenComments = onOpenComments,
                                    selectionState = state,
                                )
                            }
                        }
                    }
                }
            }
            waitForIdle()

            val first = onNodeWithText("Paragraph 0").fetchSemanticsNode()
            onNodeWithText("Paragraph 0").performMouseInput {
                moveTo(Offset(2f, first.size.height / 2f), delayMillis = 0)
                press()
                moveTo(Offset(120f, first.size.height / 2f), delayMillis = 100)
                release()
            }
            waitForIdle()
            onNodeWithText(ZhStrings.copy).assertIsDisplayed()
            val beforeToolBounds = onNodeWithText(ZhStrings.copy).fetchSemanticsNode().boundsInRoot

            val beforeTop = onNodeWithText("Paragraph 2").fetchSemanticsNode().boundsInRoot.top
            val scrollTarget = onNodeWithText("Paragraph 2").fetchSemanticsNode()
            onNodeWithText("Paragraph 2").performMouseInput {
                moveTo(Offset(10f, scrollTarget.size.height / 2f), delayMillis = 0)
                scroll(120f, ScrollWheel.Vertical)
            }
            waitForIdle()

            val afterTop = onNodeWithText("Paragraph 2").fetchSemanticsNode().boundsInRoot.top
            assertTrue(afterTop < beforeTop, "Expected wheel scroll to move content, before=$beforeTop after=$afterTop")
            // The toolbar stays while the selection remains and follows the anchor on scroll.
            onNodeWithText(ZhStrings.copy).assertIsDisplayed()
            val afterToolBounds = onNodeWithText(ZhStrings.copy).fetchSemanticsNode().boundsInRoot
            assertTrue(
                afterToolBounds.top < beforeToolBounds.top,
                "Expected toolbar to follow the scrolled anchor, before=$beforeToolBounds after=$afterToolBounds",
            )
            assertTrue(requireNotNull(selectionState).selectedTexts.isNotEmpty())

            onRoot().performMouseInput { click(afterToolBounds.center) }
            waitForIdle()
            onNodeWithText(ZhStrings.copy).assertDoesNotExist()
            assertTrue(requireNotNull(selectionState).selectedTexts.isNotEmpty())
        }

    @Test
    fun dragSelectionWaitsForPointerReleaseBeforeShowingTool() =
        runComposeUiTest {
            var selectionState: SelectionState? = null
            val tools = mutableListOf<PassageTool?>()
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(ThemeBrand.MATERIAL3, DarkThemeConfig.LIGHT),
                ) {
                    MaterialTheme(colorScheme = lightColorScheme()) {
                        val state = rememberSelectionState()
                        selectionState = state
                        NativeTiptapArticleReader(
                            document = document,
                            title = "Title",
                            author = "Alice",
                            date = null,
                            modifier = Modifier.width(480.dp),
                            interactive = true,
                            onTool = { tools += it },
                            selectionState = state,
                        )
                    }
                }
            }
            waitForIdle()

            val state = requireNotNull(selectionState)
            val centerY = onNodeWithText("Hello world").fetchSemanticsNode().size.height / 2f
            onNodeWithText("Hello world").performMouseInput {
                moveTo(Offset(2f, centerY), delayMillis = 0)
                press()
                moveTo(Offset(80f, centerY), delayMillis = 50)
            }
            waitForIdle()
            assertTrue(state.selectedTexts.isNotEmpty())
            assertTrue(tools.filterNotNull().isEmpty())

            onNodeWithText("Hello world").performMouseInput {
                moveTo(Offset(140f, centerY), delayMillis = 50)
            }
            waitForIdle()
            assertTrue(tools.filterNotNull().isEmpty())

            onNodeWithText("Hello world").performMouseInput {
                release()
            }
            waitForIdle()
            val selectedText = state.selectedTexts.joinToString("") { it.text }
            assertTrue(selectedText.length > 1, "Expected a multi-character drag selection, got '$selectedText'")
            val tool = tools.filterNotNull().lastOrNull()
            assertNotNull(tool)
            assertTrue(tool.selection.quote.length > 1)
        }

    @Test
    fun clickingHighlightOpensExistingGroupTool() =
        runComposeUiTest {
            val annotation =
                ArticleAnnotation(
                    id = Uuid.random(),
                    author = "Alice",
                    original =
                        TextAnchor(
                            revisionId = revision,
                            blockId = "p1",
                            selection = TextSelection(1, 0, 11, "Hello world"),
                        ),
                    position = TextSelection(1, 0, 11, "Hello world"),
                    canDelete = true,
                    commenters = listOf(Uuid.random()),
                )
            val tools = mutableListOf<PassageTool?>()
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(ThemeBrand.MATERIAL3, DarkThemeConfig.LIGHT),
                ) {
                    MaterialTheme(colorScheme = lightColorScheme()) {
                        NativeTiptapArticleReader(
                            document = document,
                            title = "Title",
                            author = "Alice",
                            date = null,
                            modifier = Modifier.width(480.dp),
                            annotations = listOf(annotation),
                            interactive = true,
                            onTool = { tools += it },
                            onOpenComments = {},
                        )
                    }
                }
            }
            waitForIdle()

            onNodeWithContentDescription("${ZhStrings.readerOpenComments} (1)").assertIsDisplayed()
            // The text semantics node is as wide as the block; click inside the text at the left.
            onNodeWithText("Hello world").performTouchInput { click(Offset(10f, center.y)) }
            waitForIdle()

            val existing = tools.filterNotNull().lastOrNull { it.existing }
            assertNotNull(existing)
            assertEquals(annotation.position, existing.selection)
            assertEquals(annotation.position, existing.group)
            assertTrue(existing.valid)
        }

    @Test
    fun articleReaderWithTargetRefreshesAnnotationsAndShowsBottomBar() =
        runComposeUiTest {
            val annotation =
                ArticleAnnotation(
                    id = Uuid.random(),
                    author = "Bob",
                    original =
                        TextAnchor(
                            revisionId = revision,
                            blockId = "p1",
                            selection = TextSelection(1, 0, 11, "Hello world"),
                        ),
                    position = TextSelection(1, 0, 11, "Hello world"),
                    discussion = true,
                    messages = emptyList(),
                )
            val repository =
                object : com.github.woodsmarshes.chat.core.data.repository.ArticleAnnotationRepository {
                    override suspend fun replies(
                        target: com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationTarget,
                        id: Uuid,
                        cursor: Uuid,
                    ): com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationReplies = error("unused")

                    override suspend fun bookmarks(): List<com.github.woodsmarshes.chat.core.contract.dto.article.ArticleBookmark> =
                        emptyList()

                    override suspend fun conversations(): List<ArticleShareConversation> = emptyList()

                    override suspend fun list(
                        target: com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationTarget,
                        before: Uuid?,
                    ): com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationView =
                        com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationView(
                            annotations = listOf(annotation),
                            canWrite = true,
                        )

                    override suspend fun apply(
                        target: com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationTarget,
                        command: com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationCommand,
                    ): com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationView = error("unused")
                }
            org.koin.core.context.startKoin {
                modules(
                    org.koin.dsl.module {
                        single<com.github.woodsmarshes.chat.core.data.repository.ArticleAnnotationRepository> { repository }
                    },
                )
            }
            try {
                setContent {
                    MaterialTheme(colorScheme = lightColorScheme()) {
                        ArticleReader(
                            content = TiptapCodec.encode(document),
                            target =
                                com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationTarget(
                                    Uuid.random(),
                                    revision,
                                ),
                            modifier = Modifier.width(480.dp),
                            title = "Article Title",
                            author = "Alice",
                            date = null,
                        )
                    }
                }
                waitForIdle()

                onNodeWithText("Article Title").assertIsDisplayed()
                onNodeWithText("Hello world").assertIsDisplayed()
                onNodeWithContentDescription(com.github.woodsmarshes.chat.lyricist.ZhStrings.readerComments)
                    .assertIsDisplayed()
            } finally {
                org.koin.core.context
                    .stopKoin()
            }
        }

    @Test
    fun articleReaderHidesBottomBarUntilAnnotationRefreshCompletes() =
        runComposeUiTest {
            val gate = CompletableDeferred<Unit>()
            val repository =
                object : com.github.woodsmarshes.chat.core.data.repository.ArticleAnnotationRepository {
                    override suspend fun replies(
                        target: com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationTarget,
                        id: Uuid,
                        cursor: Uuid,
                    ): com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationReplies = error("unused")

                    override suspend fun bookmarks(): List<com.github.woodsmarshes.chat.core.contract.dto.article.ArticleBookmark> =
                        emptyList()

                    override suspend fun conversations(): List<ArticleShareConversation> = emptyList()

                    override suspend fun list(
                        target: com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationTarget,
                        before: Uuid?,
                    ): com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationView {
                        gate.await()
                        return com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationView(
                            annotations = emptyList(),
                            canWrite = true,
                            shareUrl = "https://example.test/articles/a",
                        )
                    }

                    override suspend fun apply(
                        target: com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationTarget,
                        command: com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationCommand,
                    ): com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationView = error("unused")
                }
            org.koin.core.context.startKoin {
                modules(
                    org.koin.dsl.module {
                        single<com.github.woodsmarshes.chat.core.data.repository.ArticleAnnotationRepository> { repository }
                    },
                )
            }
            try {
                setContent {
                    MaterialTheme(colorScheme = lightColorScheme()) {
                        ArticleReader(
                            content = TiptapCodec.encode(document),
                            target =
                                com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationTarget(
                                    Uuid.random(),
                                    revision,
                                ),
                            modifier = Modifier.width(480.dp),
                            title = "Article Title",
                            author = "Alice",
                            date = null,
                        )
                    }
                }
                waitForIdle()

                onNodeWithText("Hello world").assertIsDisplayed()
                onNodeWithContentDescription(ZhStrings.readerComments).assertDoesNotExist()
                onNodeWithContentDescription(ZhStrings.readerLike).assertDoesNotExist()

                runOnIdle { gate.complete(Unit) }
                waitForIdle()

                onNodeWithContentDescription(ZhStrings.readerLike).assertIsDisplayed()
                onNodeWithContentDescription(ZhStrings.readerComments).assertIsDisplayed()
                onNodeWithContentDescription(ZhStrings.readerBookmark).assertIsDisplayed()
                onNodeWithContentDescription(ZhStrings.readerShare).assertIsDisplayed()
            } finally {
                org.koin.core.context
                    .stopKoin()
            }
        }

    @Test
    fun inlineCommentMarkerOpensCommentsWithoutChangingSelectionText() =
        runComposeUiTest {
            var selectionState: SelectionState? = null
            val opened = mutableListOf<TextSelection>()
            val tools = mutableListOf<PassageTool?>()
            val annotation =
                ArticleAnnotation(
                    id = Uuid.random(),
                    author = "Alice",
                    original =
                        TextAnchor(
                            revisionId = revision,
                            blockId = "p1",
                            selection = TextSelection(1, 0, 11, "Hello world"),
                        ),
                    position = TextSelection(1, 0, 11, "Hello world"),
                    commenters = listOf(Uuid.random(), Uuid.random()),
                )
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(ThemeBrand.MATERIAL3, DarkThemeConfig.LIGHT),
                ) {
                    MaterialTheme(colorScheme = lightColorScheme()) {
                        val state = rememberSelectionState()
                        selectionState = state
                        NativeTiptapArticleReader(
                            document = document,
                            title = "Title",
                            author = "Alice",
                            date = null,
                            modifier = Modifier.width(480.dp),
                            annotations = listOf(annotation),
                            interactive = true,
                            onTool = { tools += it },
                            onOpenComments = { opened += it },
                            selectionState = state,
                        )
                    }
                }
            }
            waitForIdle()

            val state = requireNotNull(selectionState)
            assertEquals(
                projection.leaves.map { it.text },
                state.getSelectableTexts().map { it.text },
            )
            val markerDescription = "${ZhStrings.readerOpenComments} (2)"
            onNodeWithContentDescription(markerDescription).assertIsDisplayed()

            runOnIdle { selectLeaves(state, startLeaf = 1, startLocal = 6, endLeaf = 1, endLocal = 10) }
            waitForIdle()
            assertNotNull(tools.filterNotNull().lastOrNull())

            onNodeWithContentDescription(markerDescription).performClick()
            waitForIdle()
            assertEquals(listOf(annotation.position), opened)
            assertTrue(state.selectedTexts.isEmpty())
            assertNull(tools.last())
        }

    @Test
    fun inlineCommentMarkerWithFollowingTextUsesReaderRightPadding() =
        runComposeUiTest {
            val longText = "Hello world and the rest of the paragraph remains visible on the line"
            val longDocument =
                TiptapDocument(
                    listOf(
                        TiptapParagraph(blockId = "p1", content = listOf(TiptapText(longText))),
                    ),
                )
            val annotation =
                ArticleAnnotation(
                    id = Uuid.random(),
                    author = "Alice",
                    original =
                        TextAnchor(
                            revisionId = revision,
                            blockId = "p1",
                            selection = TextSelection(0, 0, 11, "Hello world"),
                        ),
                    position = TextSelection(0, 0, 11, "Hello world"),
                    commenters = listOf(Uuid.random()),
                )
            val opened = mutableListOf<TextSelection>()
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(ThemeBrand.MATERIAL3, DarkThemeConfig.LIGHT),
                ) {
                    MaterialTheme(colorScheme = lightColorScheme()) {
                        NativeTiptapArticleReader(
                            document = longDocument,
                            title = "Title",
                            author = "Alice",
                            date = null,
                            modifier = Modifier.width(480.dp),
                            annotations = listOf(annotation),
                            interactive = true,
                            onOpenComments = { opened += it },
                        )
                    }
                }
            }
            waitForIdle()

            val textBounds = onNodeWithText(longText).fetchSemanticsNode().boundsInRoot
            val marker =
                onNodeWithContentDescription("${ZhStrings.readerOpenComments} (1)")
                    .fetchSemanticsNode()
                    .boundsInRoot
            assertTrue(
                marker.left >= textBounds.right - 0.5f,
                "Expected marker in the reader right padding, marker=$marker text=$textBounds",
            )
            assertTrue(marker.right <= 480.5f, "Expected marker inside the reader viewport, marker=$marker")
            onRoot().performMouseInput { click(marker.center) }
            waitForIdle()
            assertEquals(listOf(annotation.position), opened)
        }

    @Test
    fun clickingInlineCommentMarkerOpensFilteredDiscussionPanel() =
        runComposeUiTest {
            val annotation =
                ArticleAnnotation(
                    id = Uuid.random(),
                    author = "Alice",
                    original =
                        TextAnchor(
                            revisionId = revision,
                            blockId = "p1",
                            selection = TextSelection(1, 0, 11, "Hello world"),
                        ),
                    position = TextSelection(1, 0, 11, "Hello world"),
                    discussion = true,
                    messages =
                        listOf(
                            AnnotationMessage(
                                id = Uuid.random(),
                                author = "Bob",
                                text = "Thread body",
                            ),
                        ),
                    commenters = listOf(Uuid.random()),
                )
            val view = AnnotationView(annotations = listOf(annotation), canWrite = true)
            val narrowWindow =
                object : WindowInfo {
                    override val isWindowFocused: Boolean = true
                    override val containerSize: IntSize = IntSize(360, 800)
                }
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(ThemeBrand.MATERIAL3, DarkThemeConfig.LIGHT),
                    LocalWindowInfo provides narrowWindow,
                ) {
                    MaterialTheme(colorScheme = lightColorScheme()) {
                        NativeArticleDiscussion(
                            modifier = Modifier,
                            view = view,
                            execute = { true },
                        ) { readerModifier, _, _, onOpenComments ->
                            NativeTiptapArticleReader(
                                document = document,
                                title = "Article Title",
                                author = "Alice",
                                date = null,
                                modifier = readerModifier,
                                annotations = view.annotations,
                                interactive = true,
                                onOpenComments = onOpenComments,
                            )
                        }
                    }
                }
            }
            waitForIdle()

            onNodeWithContentDescription("${ZhStrings.readerOpenComments} (1)").performClick()
            waitForIdle()

            onNodeWithText(ZhStrings.readerLine).assertIsDisplayed()
            onNodeWithText("Thread body").assertIsDisplayed()
        }

    @Test
    fun readerColumnUsesShared736DpWidth() =
        runComposeUiTest {
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(ThemeBrand.MATERIAL3, DarkThemeConfig.LIGHT),
                ) {
                    MaterialTheme(colorScheme = lightColorScheme()) {
                        Box(modifier = Modifier.size(1200.dp, 800.dp)) {
                            NativeTiptapArticleReader(
                                document = document,
                                title = "Article Title",
                                author = "Alice",
                                date = null,
                                modifier = Modifier.fillMaxSize(),
                                interactive = false,
                            )
                        }
                    }
                }
            }
            waitForIdle()

            val rootBounds = onRoot().getUnclippedBoundsInRoot()
            val expectedLeft =
                (rootBounds.right - rootBounds.left - TiptapDocumentLayout.ComfortableMaxWidth) * 0.5f + 20.dp
            val titleLeft = onNodeWithText("Article Title").getUnclippedBoundsInRoot().left
            val bodyLeft = onNodeWithText("Hello world").getUnclippedBoundsInRoot().left
            assertEquals(expectedLeft, titleLeft)
            assertEquals(expectedLeft, bodyLeft)
        }
}
