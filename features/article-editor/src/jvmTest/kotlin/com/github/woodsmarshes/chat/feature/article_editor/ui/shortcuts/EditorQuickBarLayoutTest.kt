package com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.lyricist.ZhStrings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class EditorQuickBarLayoutTest {
    @Test
    fun defaultItemsAndAddButtonFitAt360dp() =
        runComposeUiTest {
            var addCount = 0
            setContent {
                MaterialTheme {
                    Box(modifier = Modifier.width(360.dp)) {
                        EditorQuickBar(
                            items = defaultEditorQuickBarItems(),
                            onExecute = {},
                            onAdd = { addCount++ },
                            onEdit = {},
                            onMove = { _, _ -> },
                            onDelete = {},
                            modifier = Modifier.testTag("quick-bar"),
                        )
                    }
                }
            }
            waitForIdle()

            val barBounds = onNodeWithTag("quick-bar").getUnclippedBoundsInRoot()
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
                )
            labels.forEach { label ->
                val node = onNodeWithText(label, substring = true)
                node.assertIsDisplayed()
                val bounds = node.getUnclippedBoundsInRoot()
                assertTrue(
                    bounds.top >= barBounds.top &&
                        bounds.bottom <= barBounds.bottom &&
                        bounds.left >= barBounds.left &&
                        bounds.right <= barBounds.right,
                    "$label falls outside the quick bar: $bounds vs $barBounds",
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
                )
            semanticLabels.forEach { label ->
                onNodeWithContentDescription(label, substring = true).assertIsDisplayed()
            }

            val addButton = onNodeWithContentDescription(ZhStrings.editorQuickBarAdd)
            addButton.assertIsDisplayed()
            val addBounds = addButton.getUnclippedBoundsInRoot()
            assertTrue(
                addBounds.top >= barBounds.top &&
                    addBounds.bottom <= barBounds.bottom &&
                    addBounds.left >= barBounds.left &&
                    addBounds.right <= barBounds.right,
                "add button falls outside the quick bar: $addBounds vs $barBounds",
            )
            addButton.performClick()
            assertEquals(1, addCount)
        }

    @Test
    fun manyItemsScrollInsideBoundedHeight() =
        runComposeUiTest {
            val items =
                List(MAX_EDITOR_QUICK_BAR_ITEMS) { index ->
                    quickBarText("id-$index", "x", "item $index")
                }
            setContent {
                MaterialTheme {
                    Box(modifier = Modifier.width(600.dp)) {
                        EditorQuickBar(
                            items = items,
                            onExecute = {},
                            onAdd = {},
                            onEdit = {},
                            onMove = { _, _ -> },
                            onDelete = {},
                            modifier = Modifier.testTag("quick-bar"),
                        )
                    }
                }
            }
            waitForIdle()

            val barBounds = onNodeWithTag("quick-bar").getUnclippedBoundsInRoot()
            val barHeight = barBounds.bottom - barBounds.top
            assertTrue(
                barHeight <= QUICK_BAR_MAX_HEIGHT + 1.dp,
                "quick bar height should stay capped at $QUICK_BAR_MAX_HEIGHT, was $barHeight",
            )

            val first = onNodeWithText("item 0", substring = true)
            first.assertIsDisplayed()
            assertTrue(first.getUnclippedBoundsInRoot().bottom <= barBounds.bottom)

            val last = onNodeWithText("item 39", substring = true)
            assertTrue(
                last.getUnclippedBoundsInRoot().bottom > barBounds.bottom,
                "last item should start below the visible bar and require scrolling",
            )
            last.performScrollTo().assertIsDisplayed()

            onNodeWithContentDescription(ZhStrings.editorQuickBarLimitReached)
                .assertIsNotEnabled()
                .performScrollTo()
                .assertIsDisplayed()
        }

    @Test
    fun defaultItemsStayReachableAtLargeFontScale() =
        runComposeUiTest {
            setContent {
                val density = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(density.density, fontScale = 1.3f),
                ) {
                    MaterialTheme {
                        Box(modifier = Modifier.width(360.dp)) {
                            EditorQuickBar(
                                items = defaultEditorQuickBarItems(),
                                onExecute = {},
                                onAdd = {},
                                onEdit = {},
                                onMove = { _, _ -> },
                                onDelete = {},
                                modifier = Modifier.testTag("quick-bar"),
                            )
                        }
                    }
                }
            }
            waitForIdle()

            val barBounds = onNodeWithTag("quick-bar").getUnclippedBoundsInRoot()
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
                )
            labels.forEach { label ->
                val node = onNodeWithText(label, substring = true).performScrollTo().assertIsDisplayed()
                val bounds = node.getUnclippedBoundsInRoot()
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
    fun longTitleKeepsShortcutVisibleInsideBar() =
        runComposeUiTest {
            val longTitle = "很长的快捷项标题".repeat(12)
            setContent {
                MaterialTheme {
                    Box(modifier = Modifier.width(360.dp)) {
                        EditorQuickBar(
                            items = listOf(quickBarText("long", "——", longTitle)),
                            onExecute = {},
                            onAdd = {},
                            onEdit = {},
                            onMove = { _, _ -> },
                            onDelete = {},
                            modifier = Modifier.testTag("quick-bar"),
                        )
                    }
                }
            }
            waitForIdle()

            val barBounds = onNodeWithTag("quick-bar").getUnclippedBoundsInRoot()
            val shortcut = onNodeWithText("Alt+1").assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue(
                shortcut.right <= barBounds.right + 0.5.dp,
                "Shortcut should keep its width beside a long title: $shortcut vs $barBounds",
            )
        }

    @Test
    fun readOnlyModeKeepsNonEditingActionsAvailable() =
        runComposeUiTest {
            val executed = mutableListOf<String>()
            setContent {
                MaterialTheme {
                    Box(modifier = Modifier.width(360.dp)) {
                        EditorQuickBar(
                            items =
                                listOf(
                                    quickBarText("text", "——", ZhStrings.editorQuickBarDefaultDash),
                                    quickBarFunction("copy", EditorQuickBarFunction.COPY, ZhStrings.copy),
                                ),
                            onExecute = { executed += it.id },
                            onAdd = {},
                            onEdit = {},
                            onMove = { _, _ -> },
                            onDelete = {},
                            writable = false,
                        )
                    }
                }
            }
            waitForIdle()

            val readonlyItem = onNodeWithContentDescription(ZhStrings.editorQuickBarDefaultDash, substring = true)
            readonlyItem.assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.StateDescription,
                    ZhStrings.editorQuickBarStateReadonly,
                ),
            )
            readonlyItem.performClick()
            waitForIdle()
            assertTrue(executed.isEmpty())
            onNodeWithContentDescription(ZhStrings.copy, substring = true).performClick()
            waitForIdle()
            assertEquals(listOf("copy"), executed)
        }

    @Test
    fun emptyStateShowsPromptAndAddButton() =
        runComposeUiTest {
            var addCount = 0
            setContent {
                MaterialTheme {
                    Box(modifier = Modifier.width(360.dp)) {
                        EditorQuickBar(
                            items = emptyList(),
                            onExecute = {},
                            onAdd = { addCount++ },
                            onEdit = {},
                            onMove = { _, _ -> },
                            onDelete = {},
                            modifier = Modifier.testTag("quick-bar"),
                        )
                    }
                }
            }
            waitForIdle()

            onNodeWithText(ZhStrings.editorQuickBarEmpty, substring = true).assertIsDisplayed()
            onNodeWithContentDescription(ZhStrings.editorQuickBarAdd).assertIsDisplayed().performClick()
            assertEquals(1, addCount)
        }

    @Test
    fun touchOnlyMoveCursorItemIsHiddenOnKeyboardDesktopBar() =
        runComposeUiTest {
            setContent {
                MaterialTheme {
                    Box(modifier = Modifier.width(360.dp)) {
                        EditorQuickBar(
                            items = defaultEditorQuickBarItems(),
                            onExecute = {},
                            onAdd = {},
                            onEdit = {},
                            onMove = { _, _ -> },
                            onDelete = {},
                            modifier = Modifier.testTag("quick-bar"),
                        )
                    }
                }
            }
            waitForIdle()
            onNodeWithText(ZhStrings.editorQuickBarMoveCursor, substring = true).assertDoesNotExist()
            onNodeWithContentDescription(ZhStrings.editorQuickBarMoveCursor, substring = true).assertDoesNotExist()
            onNodeWithText("——", substring = true).assertIsDisplayed()
            onNodeWithContentDescription(ZhStrings.editorQuickBarDefaultDash, substring = true).assertIsDisplayed()
        }
}
