package com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.lyricist.ZhStrings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class PureWriterQuickBarLayoutTest {
    @Composable
    private fun TestQuickBar(
        items: List<EditorQuickBarItem>,
        primaryFunction: EditorQuickBarPrimaryFunction = EditorQuickBarPrimaryFunction.FORMAT_OPTIONS,
        onPrimaryExecute: () -> Unit = {},
        onPrimaryLongClick: () -> Unit = {},
        onCursorDragStart: (Offset) -> Unit = {},
        onCursorDragMove: (Offset) -> Unit = {},
        onCursorDragEnd: () -> Unit = {},
        onExecute: (EditorQuickBarItem) -> Unit = {},
        onAdd: () -> Unit = {},
        onEdit: (EditorQuickBarItem) -> Unit = {},
        modifier: Modifier = Modifier,
        writable: Boolean = true,
        onRestoreEditorFocus: () -> Unit = {},
        scrollState: ScrollState = rememberScrollState(),
        canStartCursorDrag: () -> Boolean = { true },
    ) {
        PureWriterQuickBar(
            items = items,
            primaryFunction = primaryFunction,
            onPrimaryExecute = onPrimaryExecute,
            onPrimaryLongClick = onPrimaryLongClick,
            onCursorDragStart = onCursorDragStart,
            onCursorDragMove = onCursorDragMove,
            onCursorDragEnd = onCursorDragEnd,
            onExecute = onExecute,
            onAdd = onAdd,
            onEdit = onEdit,
            modifier = modifier,
            writable = writable,
            onRestoreEditorFocus = onRestoreEditorFocus,
            scrollState = scrollState,
            canStartCursorDrag = canStartCursorDrag,
        )
    }

    @Test
    fun defaultItemsShowSymbolsWithFixedMoveCursorInSingleRowAt360dp() =
        runComposeUiTest {
            var addCount = 0
            val executed = mutableListOf<String>()
            setContent {
                MaterialTheme {
                    Box(modifier = Modifier.width(360.dp)) {
                        TestQuickBar(
                            items = defaultEditorQuickBarItems(),
                            onAdd = { addCount++ },
                            onExecute = { executed += it.id },
                            modifier = Modifier.testTag("quick-bar"),
                        )
                    }
                }
            }
            waitForIdle()

            val barBounds = onNodeWithTag("quick-bar").getUnclippedBoundsInRoot()
            val barHeight = barBounds.bottom - barBounds.top
            assertTrue(barHeight <= 56.dp, "quick bar should stay a single compact row, was $barHeight")

            val moveCursorButton = onNodeWithContentDescription(ZhStrings.editorQuickBarMoveCursor)
            moveCursorButton.assertIsDisplayed()
            val moveCursorBounds = moveCursorButton.getUnclippedBoundsInRoot()

            val labels =
                listOf(
                    "——",
                    "⇥",
                    "“”",
                    "「」",
                    "（）",
                    ZhStrings.copy,
                    ZhStrings.editorQuickBarScrollTop,
                    ZhStrings.editorQuickBarScrollBottom,
                    ZhStrings.editorToolbarUndo,
                    ZhStrings.editorToolbarRedo,
                    ZhStrings.editorQuickBarPaste,
                )
            labels.forEach { label ->
                val node = onNodeWithText(label, substring = true).performScrollTo().assertIsDisplayed()
                val bounds = node.getUnclippedBoundsInRoot()
                assertTrue(
                    bounds.top >= barBounds.top - 0.5.dp &&
                        bounds.bottom <= barBounds.bottom + 0.5.dp,
                    "$label falls outside the single quick bar row: $bounds vs $barBounds",
                )
            }

            val semanticLabels =
                listOf(
                    ZhStrings.editorQuickBarDefaultDash,
                    ZhStrings.editorQuickBarDefaultIndent,
                    ZhStrings.editorQuickBarDefaultQuotes,
                    ZhStrings.editorQuickBarDefaultCornerQuotes,
                    ZhStrings.editorQuickBarDefaultParens,
                    ZhStrings.copy,
                    ZhStrings.editorQuickBarDefaultTop,
                    ZhStrings.editorQuickBarDefaultBottom,
                    ZhStrings.editorToolbarUndo,
                    ZhStrings.editorToolbarRedo,
                    ZhStrings.editorQuickBarPaste,
                )
            semanticLabels.forEach { label ->
                onNodeWithContentDescription(label, substring = true).performScrollTo().assertIsDisplayed()
            }

            val addButton = onNodeWithContentDescription(ZhStrings.editorQuickBarAdd).performScrollTo().assertIsDisplayed()
            val addBounds = addButton.getUnclippedBoundsInRoot()
            assertTrue(
                addBounds.top >= barBounds.top - 0.5.dp &&
                    addBounds.bottom <= barBounds.bottom + 0.5.dp,
                "add button falls outside the quick bar: $addBounds vs $barBounds",
            )
            addButton.performClick()
            assertEquals(1, addCount)

            assertEquals(moveCursorBounds, moveCursorButton.getUnclippedBoundsInRoot())
            onNodeWithContentDescription(ZhStrings.editorQuickBarPaste, substring = true)
                .performScrollTo()
                .performClick()
            waitForIdle()
            assertEquals(listOf("default-paste"), executed)
        }

    @Test
    fun moveCursorIsFilteredFromMiddleAndKeepsOriginalShortcutSlots() =
        runComposeUiTest {
            val executed = mutableListOf<String>()
            setContent {
                MaterialTheme {
                    Box(modifier = Modifier.width(360.dp)) {
                        TestQuickBar(
                            items =
                                listOf(
                                    quickBarFunction("paste", EditorQuickBarFunction.PASTE),
                                    quickBarText("default-dash", "——"),
                                    quickBarFunction("move", EditorQuickBarFunction.MOVE_CURSOR, iconOnly = true),
                                ),
                            onExecute = { executed += it.id },
                            modifier = Modifier.testTag("quick-bar"),
                        )
                    }
                }
            }
            waitForIdle()

            onNodeWithContentDescription("${ZhStrings.editorQuickBarPaste}, Alt+1")
                .assertIsDisplayed()
                .performClick()
            waitForIdle()
            assertEquals(listOf("paste"), executed)
            onNodeWithContentDescription(ZhStrings.editorQuickBarMoveCursor).assertIsDisplayed()
            onNodeWithContentDescription("${ZhStrings.editorQuickBarDefaultDash}, Alt+2").assertIsDisplayed()
            onAllNodesWithContentDescription(ZhStrings.editorQuickBarPaste, substring = true).assertCountEquals(1)
            onAllNodesWithContentDescription(ZhStrings.editorQuickBarMoveCursor, substring = true).assertCountEquals(1)
        }

    @Test
    fun primaryButtonClickExecutesAndLongPressRequestsMenu() =
        runComposeUiTest {
            var primaryExecutions = 0
            var primaryLongClicks = 0
            setContent {
                MaterialTheme {
                    Box(modifier = Modifier.width(360.dp)) {
                        TestQuickBar(
                            items = emptyList(),
                            primaryFunction = EditorQuickBarPrimaryFunction.FORMAT_OPTIONS,
                            onPrimaryExecute = { primaryExecutions++ },
                            onPrimaryLongClick = { primaryLongClicks++ },
                        )
                    }
                }
            }
            waitForIdle()

            val primaryNode =
                onNodeWithContentDescription(
                    ZhStrings.editorPrimaryFunctionCd(ZhStrings.editorPrimaryFunctionFormatOptions),
                )
            primaryNode.performClick()
            waitForIdle()
            assertEquals(1, primaryExecutions)

            primaryNode.performTouchInput { longClick() }
            waitForIdle()
            assertEquals(1, primaryLongClicks)
            assertEquals(1, primaryExecutions)
        }

    @Test
    fun itemClickExecutesLongPressAndRightClickOpenEditor() =
        runComposeUiTest {
            val executed = mutableListOf<String>()
            val edited = mutableListOf<String>()
            setContent {
                MaterialTheme {
                    Box(modifier = Modifier.width(360.dp)) {
                        TestQuickBar(
                            items = listOf(quickBarText("dash", "——", "破折号")),
                            onExecute = { executed += it.id },
                            onEdit = { edited += it.id },
                        )
                    }
                }
            }
            waitForIdle()

            val itemMatcher = hasText("破折号", substring = true) and hasClickAction()
            val itemNode = onNode(itemMatcher)
            itemNode.performClick()
            waitForIdle()
            assertEquals(listOf("dash"), executed)
            assertTrue(edited.isEmpty())

            itemNode.performMouseInput { rightClick() }
            waitForIdle()
            assertEquals(listOf("dash"), edited)

            itemNode.performTouchInput { longClick() }
            waitForIdle()
            assertEquals(listOf("dash", "dash"), edited)
            onNodeWithText(ZhStrings.editorQuickBarDelete).assertDoesNotExist()
        }

    @Test
    fun manyItemsStaySingleRowAndLimitReachedDisablesAddButton() =
        runComposeUiTest {
            val items =
                List(MAX_EDITOR_QUICK_BAR_ITEMS) { index ->
                    quickBarText("id-$index", "x", "item $index")
                }
            setContent {
                MaterialTheme {
                    Box(modifier = Modifier.width(600.dp)) {
                        TestQuickBar(
                            items = items,
                            modifier = Modifier.testTag("quick-bar"),
                        )
                    }
                }
            }
            waitForIdle()

            val barBounds = onNodeWithTag("quick-bar").getUnclippedBoundsInRoot()
            val barHeight = barBounds.bottom - barBounds.top
            assertTrue(barHeight <= 56.dp, "quick bar height should stay a single row, was $barHeight")

            val first = onNodeWithText("item 0", substring = true).assertIsDisplayed()
            assertTrue(first.getUnclippedBoundsInRoot().top >= barBounds.top - 0.5.dp)

            val last = onNodeWithText("item 39", substring = true)
            assertTrue(
                last.getUnclippedBoundsInRoot().right > barBounds.right,
                "last item should start off-screen and require horizontal scrolling",
            )
            val lastScrolled = last.performScrollTo().assertIsDisplayed()
            val lastBounds = lastScrolled.getUnclippedBoundsInRoot()
            assertTrue(
                lastBounds.top >= barBounds.top - 0.5.dp &&
                    lastBounds.bottom <= barBounds.bottom + 0.5.dp,
                "last item should stay on the same row: $lastBounds vs $barBounds",
            )

            onNodeWithContentDescription(ZhStrings.editorQuickBarLimitReached)
                .performScrollTo()
                .assertIsDisplayed()
                .assertIsNotEnabled()
        }

    @Test
    fun defaultItemsRemainReachableAtLargeFontScale() =
        runComposeUiTest {
            setContent {
                val density = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(density.density, fontScale = 1.3f),
                ) {
                    MaterialTheme {
                        Box(modifier = Modifier.width(360.dp)) {
                            TestQuickBar(
                                items = defaultEditorQuickBarItems(),
                                modifier = Modifier.testTag("quick-bar"),
                            )
                        }
                    }
                }
            }
            waitForIdle()

            val barBounds = onNodeWithTag("quick-bar").getUnclippedBoundsInRoot()
            val barHeight = barBounds.bottom - barBounds.top
            assertTrue(barHeight <= 56.dp, "large font scale should not wrap or grow the row, was $barHeight")
            onNodeWithContentDescription(ZhStrings.editorQuickBarPaste, substring = true)
                .performScrollTo()
                .assertIsDisplayed()
            onNodeWithContentDescription(ZhStrings.editorQuickBarMoveCursor).assertIsDisplayed()
            val labels =
                listOf(
                    "——",
                    "⇥",
                    "“”",
                    "「」",
                    "（）",
                    ZhStrings.copy,
                    ZhStrings.editorQuickBarScrollTop,
                    ZhStrings.editorQuickBarScrollBottom,
                    ZhStrings.editorToolbarUndo,
                    ZhStrings.editorToolbarRedo,
                    ZhStrings.editorQuickBarPaste,
                )
            labels.forEach { label ->
                val bounds = onNodeWithText(label, substring = true).performScrollTo().assertIsDisplayed().getUnclippedBoundsInRoot()
                assertTrue(
                    bounds.top >= barBounds.top - 0.5.dp &&
                        bounds.bottom <= barBounds.bottom + 0.5.dp,
                    "$label is clipped at fontScale 1.3: $bounds vs $barBounds",
                )
            }
            onNodeWithContentDescription(ZhStrings.editorQuickBarDefaultDash, substring = true)
                .performScrollTo()
                .assertIsDisplayed()
            onNodeWithContentDescription(ZhStrings.editorQuickBarAdd).performScrollTo().assertIsDisplayed()
        }

    @Test
    fun longTitleChipIsBoundedAndKeepsSingleRow() =
        runComposeUiTest {
            val longTitle = "很长的快捷项标题".repeat(12)
            setContent {
                MaterialTheme {
                    Box(modifier = Modifier.width(360.dp)) {
                        TestQuickBar(
                            items = listOf(quickBarText("long", "——", longTitle)),
                            modifier = Modifier.testTag("quick-bar"),
                        )
                    }
                }
            }
            waitForIdle()

            val barBounds = onNodeWithTag("quick-bar").getUnclippedBoundsInRoot()
            val barHeight = barBounds.bottom - barBounds.top
            assertTrue(barHeight <= 56.dp, "long title should not grow the row, was $barHeight")

            val chipBounds =
                onNodeWithText(longTitle, substring = true).performScrollTo().assertIsDisplayed().getUnclippedBoundsInRoot()
            val chipWidth = chipBounds.right - chipBounds.left
            assertTrue(chipWidth <= 216.dp, "long title chip should be width-bounded, was $chipWidth")
            assertTrue(chipBounds.right <= barBounds.right + 0.5.dp, "bounded chip should fit inside the bar")
            assertTrue(chipBounds.bottom - chipBounds.top <= 44.dp, "chip height should stay compact")

            onNodeWithContentDescription(ZhStrings.editorQuickBarAdd).performScrollTo().assertIsDisplayed()
        }

    @Test
    fun readOnlyModeBlocksWritableItemsOnly() =
        runComposeUiTest {
            val executed = mutableListOf<String>()
            var restoredFocus = 0
            setContent {
                MaterialTheme {
                    Box(modifier = Modifier.width(360.dp)) {
                        TestQuickBar(
                            items =
                                listOf(
                                    quickBarText("default-dash", "——"),
                                    quickBarFunction("copy", EditorQuickBarFunction.COPY, ZhStrings.copy),
                                ),
                            onExecute = { executed += it.id },
                            writable = false,
                            onRestoreEditorFocus = { restoredFocus++ },
                        )
                    }
                }
            }
            waitForIdle()

            val moveCursorButton = onNodeWithContentDescription(ZhStrings.editorQuickBarMoveCursor)
            moveCursorButton.assertIsDisplayed()

            val readonlyItem = onNodeWithText("——", substring = true)
            readonlyItem.assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.StateDescription,
                    ZhStrings.editorQuickBarStateReadonly,
                ),
            )
            readonlyItem.assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.ContentDescription,
                    listOf("${ZhStrings.editorQuickBarDefaultDash}${ZhStrings.editorQuickBarReadonlySuffix}, Alt+1"),
                ),
            )
            readonlyItem.performClick()
            waitForIdle()
            assertTrue(executed.isEmpty())

            val copyItem = onNodeWithText(ZhStrings.copy, substring = true)
            copyItem.assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
            copyItem.performClick()
            waitForIdle()
            assertEquals(listOf("copy"), executed)

            moveCursorButton.performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
            assertEquals(1, restoredFocus)
        }

    @Test
    fun emptyStateShowsPrimaryHintAndAddButton() =
        runComposeUiTest {
            var addCount = 0
            setContent {
                MaterialTheme {
                    Box(modifier = Modifier.width(360.dp)) {
                        TestQuickBar(
                            items = emptyList(),
                            onAdd = { addCount++ },
                            modifier = Modifier.testTag("quick-bar"),
                        )
                    }
                }
            }
            waitForIdle()

            val barBounds = onNodeWithTag("quick-bar").getUnclippedBoundsInRoot()
            assertTrue(barBounds.bottom - barBounds.top <= 56.dp)
            onNodeWithContentDescription(ZhStrings.editorQuickBarMoveCursor).assertIsDisplayed()
            onNodeWithContentDescription(
                ZhStrings.editorPrimaryFunctionCd(ZhStrings.editorPrimaryFunctionFormatOptions),
            ).assertIsDisplayed()
            onNodeWithText(ZhStrings.editorQuickBarEmpty, substring = true).performScrollTo().assertIsDisplayed()
            onNodeWithContentDescription(ZhStrings.editorQuickBarAdd)
                .performScrollTo()
                .assertIsDisplayed()
                .performClick()
            assertEquals(1, addCount)
        }

    @Test
    fun fixedMoveCursorButtonDragsCursorAndLongPressDoesNotEditAndTapRestoresFocus() =
        runComposeUiTest {
            val dragStarts = mutableListOf<Offset>()
            val dragMoves = mutableListOf<Offset>()
            var dragEnds = 0
            val edited = mutableListOf<String>()
            val executed = mutableListOf<String>()
            var restoredFocus = 0
            setContent {
                MaterialTheme {
                    Box(modifier = Modifier.width(360.dp)) {
                        TestQuickBar(
                            items = listOf(quickBarFunction("move", EditorQuickBarFunction.MOVE_CURSOR, iconOnly = true)),
                            onCursorDragStart = { dragStarts += it },
                            onCursorDragMove = { dragMoves += it },
                            onCursorDragEnd = { dragEnds++ },
                            onExecute = { executed += it.id },
                            onEdit = { edited += it.id },
                            onRestoreEditorFocus = { restoredFocus++ },
                        )
                    }
                }
            }
            waitForIdle()

            val moveNode = onNodeWithContentDescription(ZhStrings.editorQuickBarMoveCursor)
            moveNode.assertIsDisplayed()

            moveNode.performTouchInput {
                down(center)
                moveBy(Offset(80f, 120f))
                moveBy(Offset(20f, 30f))
                up()
            }
            waitForIdle()
            assertEquals(1, dragStarts.size)
            assertEquals(1, dragEnds)
            assertTrue(dragMoves.size >= 2, "expected cursor drag moves, got ${dragMoves.size}")
            val dragDelta = dragMoves.last() - dragStarts.first()
            assertEquals(20f, dragDelta.x, 1.5f)
            assertEquals(30f, dragDelta.y, 1.5f)
            assertTrue(edited.isEmpty())
            assertEquals(0, restoredFocus)
            assertTrue(executed.isEmpty())

            moveNode.performTouchInput { longClick() }
            waitForIdle()
            assertTrue(edited.isEmpty())
            assertEquals(1, dragStarts.size)
            assertEquals(1, dragEnds)
            assertEquals(0, restoredFocus)
            assertTrue(executed.isEmpty())

            moveNode.performTouchInput { click(center) }
            waitForIdle()
            assertEquals(1, restoredFocus)
            assertTrue(executed.isEmpty())
            assertTrue(edited.isEmpty())
            assertEquals(1, dragStarts.size)
            assertEquals(1, dragEnds)
        }

    @Test
    fun moveCursorDragIsDisabledWhileSelectionGuardIsActive() =
        runComposeUiTest {
            var allowDrag = false
            val dragStarts = mutableListOf<Offset>()
            var dragEnds = 0
            var restoredFocus = 0
            setContent {
                MaterialTheme {
                    Box(modifier = Modifier.width(360.dp)) {
                        TestQuickBar(
                            items = listOf(quickBarFunction("move", EditorQuickBarFunction.MOVE_CURSOR, iconOnly = true)),
                            onCursorDragStart = { dragStarts += it },
                            onCursorDragEnd = { dragEnds++ },
                            onRestoreEditorFocus = { restoredFocus++ },
                            writable = false,
                            canStartCursorDrag = { allowDrag },
                        )
                    }
                }
            }
            waitForIdle()

            val moveNode = onNodeWithContentDescription(ZhStrings.editorQuickBarMoveCursor)
            moveNode.performTouchInput {
                down(center)
                moveBy(Offset(0f, 80f))
                moveBy(Offset(0f, 60f))
                up()
            }
            waitForIdle()
            assertTrue(dragStarts.isEmpty(), "guard should block cursor drag start")
            assertEquals(0, dragEnds)
            assertEquals(0, restoredFocus)

            allowDrag = true
            moveNode.performTouchInput {
                down(center)
                moveBy(Offset(0f, 80f))
                moveBy(Offset(0f, 60f))
                up()
            }
            waitForIdle()
            assertEquals(1, dragStarts.size)
            assertEquals(1, dragEnds)

            moveNode.performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
            assertEquals(1, restoredFocus)
        }

    @Test
    fun hoistedScrollStateKeepsQuickBarScrollPosition() =
        runComposeUiTest {
            val scrollState = ScrollState(0)
            setContent {
                MaterialTheme {
                    Box(modifier = Modifier.width(320.dp)) {
                        TestQuickBar(
                            items = defaultEditorQuickBarItems(),
                            scrollState = scrollState,
                            modifier = Modifier.testTag("quick-bar"),
                        )
                    }
                }
            }
            waitForIdle()
            assertEquals(0, scrollState.value)
            onNodeWithContentDescription(ZhStrings.editorQuickBarAdd).performScrollTo().assertIsDisplayed()
            waitForIdle()
            assertTrue(scrollState.value > 0, "expected hoisted scroll state to advance, was ${scrollState.value}")
        }

    @Test
    fun mouseWheelScrollsTheQuickBarHorizontally() =
        runComposeUiTest {
            setContent {
                MaterialTheme {
                    Box(modifier = Modifier.width(320.dp)) {
                        TestQuickBar(
                            items = defaultEditorQuickBarItems(),
                            modifier = Modifier.testTag("quick-bar"),
                        )
                    }
                }
            }
            waitForIdle()
            val addButton = onNodeWithContentDescription(ZhStrings.editorQuickBarAdd)
            onNodeWithTag("quick-bar").performMouseInput { scroll(20f) }
            waitForIdle()
            addButton.assertIsDisplayed()
        }
}
