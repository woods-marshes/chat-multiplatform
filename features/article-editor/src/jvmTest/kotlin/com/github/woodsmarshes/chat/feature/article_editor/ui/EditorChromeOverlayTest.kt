package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapText
import com.github.woodsmarshes.chat.core.document.editor.TiptapEditorState
import com.github.woodsmarshes.chat.core.document.editor.ui.TiptapEditorBinding
import com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts.EditorQuickBarConfig
import com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts.EditorQuickBarPrimaryFunction
import com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts.defaultEditorQuickBarConfig
import com.github.woodsmarshes.chat.lyricist.ZhStrings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class EditorChromeOverlayTest {
    @Test
    fun cursorCounterShowsCaretPositionAndTotalCharacters() =
        runComposeUiTest {
            setContent {
                MaterialTheme {
                    EditorFloatingCursorCounter(cursorPosition = 12, totalCharacters = 345)
                }
            }
            waitForIdle()
            onNodeWithText("12/345").assertExists()
            onNodeWithContentDescription(
                ZhStrings.articleEditorChromeCursorCounterCd("12", "345"),
            ).assertExists()
        }

    @Test
    fun desktopStatusCursorCounterShowsCaretPositionAndTotalCharacters() =
        runComposeUiTest {
            val engine =
                TiptapEditorState(
                    TiptapDocument(
                        listOf(TiptapParagraph(blockId = "p", content = listOf(TiptapText("Hello")))),
                    ),
                )
            engine.setSelection(2, 2)
            val binding = TiptapEditorBinding(engine)
            setContent {
                MaterialTheme {
                    EditorCursorPositionCounterText(binding = binding)
                }
            }
            waitForIdle()
            onNodeWithText("2/5").assertExists()
            onNodeWithContentDescription(
                ZhStrings.articleEditorChromeCursorCounterCd("2", "5"),
            ).assertExists()
        }

    @Test
    fun backButtonAndTopCapsuleInvokeTheirActions() =
        runComposeUiTest {
            var backs = 0
            var badges = 0
            var mores = 0
            setContent {
                MaterialTheme {
                    androidx.compose.foundation.layout.Row {
                        EditorFloatingBackButton(onClick = { backs++ })
                        EditorFloatingTopCapsule(
                            badgeLabel = ZhStrings.articleEditorChromeBadge,
                            onBadgeClick = { badges++ },
                            onMoreClick = { mores++ },
                            badgeCount = 3,
                        )
                    }
                }
            }
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.articleEditorChromeBack).performClick()
            onNodeWithContentDescription(ZhStrings.articleEditorChromeBadge).performClick()
            onNodeWithContentDescription(ZhStrings.articleEditorChromeMore).performClick()
            waitForIdle()
            assertEquals(1, backs)
            assertEquals(1, badges)
            assertEquals(1, mores)
        }

    @Test
    fun documentChipShowsTitleSubtitleAndOpensMenu() =
        runComposeUiTest {
            var clicks = 0
            setContent {
                MaterialTheme {
                    EditorFloatingDocumentChip(
                        title = ZhStrings.articleEditorChromeUntitled,
                        subtitle = "已保存 · 字数 12",
                        onClick = { clicks++ },
                    )
                }
            }
            waitForIdle()
            onNodeWithText(ZhStrings.articleEditorChromeUntitled).assertExists()
            onNodeWithText("已保存 · 字数 12").performClick()
            waitForIdle()
            assertEquals(1, clicks)
        }

    @Test
    fun addButtonMenuInvokesSaveAndHideReadOnlyActions() =
        runComposeUiTest {
            var saves = 0
            var publishes = 0
            setContent {
                MaterialTheme {
                    EditorFloatingAddButton(
                        canEdit = true,
                        canSave = true,
                        canPublish = true,
                        onSaveVersion = { saves++ },
                        onPublish = { publishes++ },
                        onOpenDisplaySettings = {},
                        onOpenMenu = {},
                    )
                }
            }
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.articleEditorChromeMoreActions).performClick()
            waitForIdle()
            onNodeWithText(ZhStrings.articleSaveVersion).performClick()
            waitForIdle()
            assertEquals(1, saves)
            assertEquals(0, publishes)

            onNodeWithContentDescription(ZhStrings.articleEditorChromeMoreActions).performClick()
            waitForIdle()
            onNodeWithText(ZhStrings.articlePublish).performClick()
            waitForIdle()
            assertEquals(1, publishes)
        }

    @Test
    fun displaySettingsSheetTogglesQuickBarAndFormatToolbar() =
        runComposeUiTest {
            var config = defaultEditorQuickBarConfig()
            setContent {
                MaterialTheme {
                    EditorDisplaySettingsSheet(
                        show = true,
                        onDismiss = {},
                        config = config,
                        showFormatToggle = true,
                        onConfigChange = { config = it },
                    )
                }
            }
            waitForIdle()
            onNodeWithText(ZhStrings.editorVisibilityFormatToolbar).performClick()
            waitForIdle()
            assertFalse(config.showFormatToolbar)
            assertTrue(config.showQuickBar)
            onNodeWithText(ZhStrings.editorVisibilityQuickBar).performClick()
            waitForIdle()
            assertFalse(config.showQuickBar)
        }

    @Test
    fun actionMenuSheetRowsReflectAvailability() =
        runComposeUiTest {
            var history = 0
            var proposals = 0
            setContent {
                MaterialTheme {
                    EditorActionMenuSheet(
                        show = true,
                        onDismiss = {},
                        canEdit = true,
                        canSave = true,
                        canPublish = true,
                        canHistory = true,
                        proposalAttentionCount = 2,
                        checkpointText = null,
                        statusText = null,
                        collaborators = 0,
                        wordCount = 42,
                        onSaveVersion = {},
                        onPublish = {},
                        onHistory = { history++ },
                        onProposals = { proposals++ },
                        onDisplaySettings = {},
                        onBack = {},
                    )
                }
            }
            waitForIdle()
            onNodeWithText(ZhStrings.articleEditorHostWordCount("42")).assertExists()
            onNodeWithText(ZhStrings.articleHistory).performClick()
            waitForIdle()
            assertEquals(1, history)
            onNodeWithText(ZhStrings.articleProposalWorkspaceTitle).performClick()
            waitForIdle()
            assertEquals(1, proposals)
        }

    @Test
    fun primaryFunctionMenuSelectsFunctionAndShowsAllOptions() =
        runComposeUiTest {
            var selected: EditorQuickBarPrimaryFunction? = null
            setContent {
                MaterialTheme {
                    EditorPrimaryFunctionMenu(
                        current = EditorQuickBarPrimaryFunction.FORMAT_OPTIONS,
                        onSelect = { selected = it },
                    )
                }
            }
            waitForIdle()
            onNodeWithText(ZhStrings.editorPrimaryFunctionSwitch).assertExists()
            onNodeWithText(ZhStrings.editorPrimaryFunctionInsertImage).assertExists()
            onNodeWithText(ZhStrings.editorPrimaryFunctionHistory).performClick()
            waitForIdle()
            assertEquals(EditorQuickBarPrimaryFunction.HISTORY, selected)
        }

    @Test
    fun primaryFunctionLabelsAreLocalized() {
        assertEquals(
            ZhStrings.editorPrimaryFunctionFormatOptions,
            EditorQuickBarPrimaryFunction.FORMAT_OPTIONS.label(ZhStrings),
        )
        assertEquals(
            ZhStrings.editorPrimaryFunctionInsertImage,
            EditorQuickBarPrimaryFunction.INSERT_IMAGE.label(ZhStrings),
        )
        assertEquals(
            ZhStrings.editorPrimaryFunctionHistory,
            EditorQuickBarPrimaryFunction.HISTORY.label(ZhStrings),
        )
        assertEquals(
            ZhStrings.editorPrimaryFunctionProposals,
            EditorQuickBarPrimaryFunction.PROPOSALS.label(ZhStrings),
        )
        assertEquals(
            ZhStrings.editorPrimaryFunctionToolPanel,
            EditorQuickBarPrimaryFunction.TOOL_PANEL.label(ZhStrings),
        )
        assertEquals(EditorQuickBarConfig().primaryFunction, EditorQuickBarPrimaryFunction.FORMAT_OPTIONS)
    }
}
