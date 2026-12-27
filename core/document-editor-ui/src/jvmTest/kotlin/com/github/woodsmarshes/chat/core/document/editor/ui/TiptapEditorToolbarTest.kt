package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapMark
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapText
import com.github.woodsmarshes.chat.core.document.editor.EditorListKind
import com.github.woodsmarshes.chat.core.document.editor.EditorMarkKind
import com.github.woodsmarshes.chat.core.document.editor.EditorSelection
import com.github.woodsmarshes.chat.core.document.editor.TiptapEditorState
import com.github.woodsmarshes.chat.lyricist.ZhStrings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class TiptapEditorToolbarTest {
    private fun createBinding(): Pair<TiptapEditorState, TiptapEditorBinding> {
        val engine =
            TiptapEditorState(
                TiptapDocument(
                    listOf(TiptapParagraph(blockId = "p1", content = listOf(TiptapText("Hello")))),
                ),
            )
        engine.setSelection(0, 5)
        return engine to TiptapEditorBinding(engine, initialSelection = engine.selection)
    }

    private fun createLinkedBinding(
        initialSelection: EditorSelection = EditorSelection.Zero,
    ): Pair<TiptapEditorState, TiptapEditorBinding> {
        val link = TiptapMark.Link(href = "https://old.example")
        val engine =
            TiptapEditorState(
                TiptapDocument(
                    listOf(
                        TiptapParagraph(
                            blockId = "p1",
                            content =
                                listOf(
                                    TiptapText("Hello "),
                                    TiptapText("Example", listOf(link)),
                                    TiptapText(" world"),
                                ),
                        ),
                    ),
                ),
            )
        engine.setSelection(initialSelection)
        return engine to TiptapEditorBinding(engine, initialSelection = engine.selection)
    }

    @Test
    fun narrowToolbarMovesSecondaryActionsIntoOverflowMenu() =
        runComposeUiTest {
            val (engine, binding) = createBinding()
            setContent {
                MaterialTheme {
                    Box(
                        Modifier
                            .width(360.dp)
                            .testTag("toolbar-container"),
                    ) {
                        LaunchedEffect(binding) { binding.observeStateChanges() }
                        TiptapEditorToolbar(binding = binding)
                    }
                }
            }
            waitForIdle()
            val container = onNodeWithTag("toolbar-container").getUnclippedBoundsInRoot()
            val undo = onNodeWithContentDescription(ZhStrings.editorToolbarUndo).assertIsDisplayed()
            val overflow = onNodeWithContentDescription(ZhStrings.editorToolbarMoreFormats).assertIsDisplayed()
            listOf(undo, overflow).forEach { node ->
                val bounds = node.getUnclippedBoundsInRoot()
                assertTrue(
                    bounds.left >= container.left && bounds.right <= container.right + 0.5.dp,
                    "Inline toolbar node should stay inside the container: $bounds vs $container",
                )
            }
            onNodeWithContentDescription(ZhStrings.editorToolbarHighlight).assertDoesNotExist()

            onNodeWithContentDescription(ZhStrings.editorToolbarMoreFormats).performClick()
            waitForIdle()
            onNodeWithText(ZhStrings.editorToolbarHighlight).performClick()
            waitForIdle()
            assertTrue(engine.activeMarks.any { it.type == EditorMarkKind.HIGHLIGHT.type })
        }

    @Test
    fun wideToolbarShowsAllActionsWithoutOverflow() =
        runComposeUiTest {
            val (_, binding) = createBinding()
            setContent {
                MaterialTheme {
                    Box(Modifier.width(1120.dp)) {
                        LaunchedEffect(binding) { binding.observeStateChanges() }
                        TiptapEditorToolbar(
                            binding = binding,
                            onRequestImage = {},
                        )
                    }
                }
            }
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorToolbarHighlight).assertExists()
            onNodeWithContentDescription(ZhStrings.editorToolbarAlignCenter).assertExists()
            onNodeWithContentDescription(ZhStrings.editorToolbarInsertImage).assertExists()
            onNodeWithContentDescription(ZhStrings.editorToolbarMoreFormats).assertDoesNotExist()
        }

    @Test
    fun disabledToolbarBlocksInlineAndOverflowActions() =
        runComposeUiTest {
            val (engine, binding) = createBinding()
            setContent {
                MaterialTheme {
                    Box(Modifier.width(360.dp)) {
                        LaunchedEffect(binding) { binding.observeStateChanges() }
                        TiptapEditorToolbar(binding = binding, enabled = false)
                    }
                }
            }
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorToolbarBold).assertIsNotEnabled()
            onNodeWithContentDescription(ZhStrings.editorToolbarMoreFormats).assertIsNotEnabled()
            assertFalse(engine.activeMarks.any { it.type == EditorMarkKind.BOLD.type })
        }

    @Test
    fun tooltipShowsActionLabelAndShortcut() =
        runComposeUiTest {
            val (_, binding) = createBinding()
            val shortcut = formatEditorShortcut("Z", shift = false, alt = false, isMac = isMacOsShortcutPlatform())
            setContent {
                MaterialTheme {
                    Box(Modifier.width(1120.dp)) {
                        LaunchedEffect(binding) { binding.observeStateChanges() }
                        TiptapEditorToolbar(binding = binding)
                    }
                }
            }
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorToolbarUndo).performMouseInput { moveTo(center) }
            waitUntil(timeoutMillis = 3_000) {
                onAllNodes(hasText(shortcut)).fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithText(shortcut).assertExists()
        }

    @Test
    fun narrowOverflowMenuShowsGroupedSections() =
        runComposeUiTest {
            val (engine, binding) = createBinding()
            setContent {
                MaterialTheme {
                    Box(Modifier.width(360.dp)) {
                        LaunchedEffect(binding) { binding.observeStateChanges() }
                        TiptapEditorToolbar(binding = binding)
                    }
                }
            }
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorToolbarMoreFormats).performClick()
            waitForIdle()
            onNodeWithText(ZhStrings.editorToolbarGroupTextStyle).assertExists()
            onNodeWithText(ZhStrings.editorToolbarGroupParagraphList).assertExists()
            onNodeWithText(ZhStrings.editorToolbarBulletList).performClick()
            waitForIdle()
            assertEquals(
                EditorListKind.BULLET,
                engine.snapshot.document.presentation.lines
                    .first()
                    .listKind,
            )
        }

    @Test
    fun mediumToolbarKeepsPrimaryActionsInlineAndPlacesOverflowAfterContent() =
        runComposeUiTest {
            val (_, binding) = createBinding()
            var density = Density(1f)
            setContent {
                density = LocalDensity.current
                MaterialTheme {
                    Box(
                        Modifier
                            .width(740.dp)
                            .testTag("toolbar-container"),
                    ) {
                        LaunchedEffect(binding) { binding.observeStateChanges() }
                        TiptapEditorToolbar(binding = binding)
                    }
                }
            }
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorToolbarUndo).assertExists()
            onNodeWithContentDescription(ZhStrings.editorToolbarBold).assertExists()
            onNodeWithContentDescription(ZhStrings.editorToolbarMoreFormats).assertExists()
            onNodeWithContentDescription(ZhStrings.editorToolbarAlignCenter).assertDoesNotExist()

            val container = onNodeWithTag("toolbar-container").fetchSemanticsNode().boundsInRoot
            val overflow = onNodeWithContentDescription(ZhStrings.editorToolbarMoreFormats).fetchSemanticsNode().boundsInRoot
            val minRightMargin = with(density) { 20.dp.toPx() }
            assertTrue(
                overflow.right < container.right - minRightMargin,
                "Expected overflow button to follow content instead of pinning to the right edge: " +
                    "overflow=$overflow container=$container",
            )
        }

    @Test
    fun defaultParagraphShowsLeftAlignmentAsActive() =
        runComposeUiTest {
            val (_, binding) = createBinding()
            setContent {
                MaterialTheme {
                    Box(Modifier.width(760.dp)) {
                        LaunchedEffect(binding) { binding.observeStateChanges() }
                        TiptapEditorToolbar(binding = binding)
                    }
                }
            }
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorToolbarAlignLeft)
                .assertIsDisplayed()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, ZhStrings.editorToolbarStateOn))
        }

    @Test
    fun overflowMenuClosesWhenToolbarWidensAndStaysClosedWhenNarrowAgain() =
        runComposeUiTest {
            val (_, binding) = createBinding()
            var width by mutableStateOf(360.dp)
            setContent {
                MaterialTheme {
                    Box(Modifier.width(width)) {
                        LaunchedEffect(binding) { binding.observeStateChanges() }
                        TiptapEditorToolbar(binding = binding)
                    }
                }
            }
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorToolbarMoreFormats).performClick()
            waitForIdle()
            onNodeWithText(ZhStrings.editorToolbarGroupTextStyle).assertExists()

            width = 1200.dp
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorToolbarMoreFormats).assertDoesNotExist()
            onNodeWithText(ZhStrings.editorToolbarGroupTextStyle).assertDoesNotExist()

            width = 360.dp
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorToolbarMoreFormats).assertExists()
            onNodeWithText(ZhStrings.editorToolbarGroupTextStyle).assertDoesNotExist()
        }

    @Test
    fun overflowMenuKeepsActiveStateForFormattingActions() =
        runComposeUiTest {
            val (_, binding) = createBinding()
            setContent {
                MaterialTheme {
                    Box(Modifier.width(360.dp)) {
                        LaunchedEffect(binding) { binding.observeStateChanges() }
                        TiptapEditorToolbar(binding = binding)
                    }
                }
            }
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorToolbarMoreFormats).performClick()
            waitForIdle()
            onNodeWithText(ZhStrings.editorToolbarAlignLeft)
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, ZhStrings.editorToolbarStateOn))
        }

    @Test
    fun linkButtonReportsActiveHrefAndAnchor() =
        runComposeUiTest {
            val (_, binding) = createLinkedBinding(EditorSelection(8, 8))
            var toggledHref: String? = null
            var anchor: Rect? = null
            setContent {
                MaterialTheme {
                    Box(Modifier.width(1000.dp)) {
                        LaunchedEffect(binding) { binding.observeStateChanges() }
                        TiptapEditorToolbar(
                            binding = binding,
                            onLinkEditorToggle = { toggledHref = it },
                            onLinkEditorAnchorChanged = { anchor = it },
                        )
                    }
                }
            }
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorToolbarLinkEdit).performClick()
            assertEquals("https://old.example", toggledHref)
            assertNotNull(anchor)
        }

    @Test
    fun narrowToolbarMovesLinkActionIntoOverflowAndReportsOverflowAnchor() =
        runComposeUiTest {
            val (_, binding) = createLinkedBinding(EditorSelection(8, 8))
            var toggledHref: String? = null
            var anchor: Rect? = null
            setContent {
                MaterialTheme {
                    Box(Modifier.width(300.dp)) {
                        LaunchedEffect(binding) { binding.observeStateChanges() }
                        TiptapEditorToolbar(
                            binding = binding,
                            onLinkEditorToggle = { toggledHref = it },
                            onLinkEditorAnchorChanged = { anchor = it },
                        )
                    }
                }
            }
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorToolbarLinkEdit).assertDoesNotExist()
            onNodeWithContentDescription(ZhStrings.editorToolbarMoreFormats).performClick()
            waitForIdle()
            onNodeWithText(ZhStrings.editorToolbarLinkEdit).performClick()
            assertEquals("https://old.example", toggledHref)
            assertNotNull(anchor)
        }
}
