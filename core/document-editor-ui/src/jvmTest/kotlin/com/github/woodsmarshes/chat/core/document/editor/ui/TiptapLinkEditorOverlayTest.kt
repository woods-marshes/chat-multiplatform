package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapMark
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapText
import com.github.woodsmarshes.chat.core.document.editor.EditorMarkKind
import com.github.woodsmarshes.chat.core.document.editor.EditorSelection
import com.github.woodsmarshes.chat.core.document.editor.TiptapEditorState
import com.github.woodsmarshes.chat.lyricist.ZhStrings
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private val LINK_EDITOR_EDITOR_TEXT_MATCHER = hasSetTextAction() and hasText("Hello Example world", substring = true)

private class TestLinkHostState {
    var request by mutableStateOf<LinkEditorRequest?>(null)
    var requestId by mutableLongStateOf(0L)
    var pointerDownId by mutableLongStateOf(0L)
    var pointerDownPosition by mutableStateOf(Offset.Zero)
    var dismissId by mutableLongStateOf(0L)
    var anchor by mutableStateOf<Rect?>(null)
    var visible by mutableStateOf(false)
    var hostOrigin by mutableStateOf(IntOffset.Zero)
    var hostSize by mutableStateOf(IntSize.Zero)
    var enabled by mutableStateOf(true)

    fun requestOpen(
        href: String,
        autoFocusInput: Boolean = false,
        toggle: Boolean = false,
    ) {
        requestId += 1L
        request = LinkEditorRequest(requestId, href, autoFocusInput, toggle)
    }

    fun dismiss() {
        dismissId += 1L
    }
}

@Composable
private fun TestLinkEditorHost(
    binding: TiptapEditorBinding,
    state: TestLinkHostState,
    editorFocusRequester: FocusRequester? = null,
    hostWidth: Dp = 720.dp,
    onEditorTextLayout: ((TextLayoutResult) -> Unit)? = null,
) {
    LaunchedEffect(binding) { binding.observeStateChanges() }
    Box(
        modifier =
            Modifier
                .width(hostWidth)
                .height(420.dp)
                .onGloballyPositioned { coordinates ->
                    val origin = coordinates.positionInRoot()
                    state.hostOrigin = IntOffset(origin.x.roundToInt(), origin.y.roundToInt())
                    state.hostSize = coordinates.size
                }.pointerInput(binding) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.type == PointerEventType.Press) {
                                val pressed = event.changes.firstOrNull { it.pressed } ?: continue
                                state.pointerDownId += 1L
                                state.pointerDownPosition = pressed.position
                            }
                        }
                    }
                }.onPreviewKeyEvent { event ->
                    if (
                        state.visible &&
                        event.type == KeyEventType.KeyDown &&
                        event.key == Key.Escape
                    ) {
                        state.dismissId += 1L
                        true
                    } else {
                        false
                    }
                },
    ) {
        Column(modifier = Modifier.fillMaxWidth().height(420.dp)) {
            TiptapEditorToolbar(
                binding = binding,
                enabled = state.enabled,
                editorFocusRequester = editorFocusRequester,
                onLinkEditorToggle = { href ->
                    state.requestId += 1L
                    state.request =
                        LinkEditorRequest(
                            id = state.requestId,
                            href = href,
                            autoFocusInput = true,
                            toggle = true,
                        )
                },
                onLinkEditorAnchorChanged = { rect ->
                    if (state.anchor != rect) state.anchor = rect
                },
            )
            TiptapNativeEditor(
                binding = binding,
                modifier = Modifier.fillMaxWidth().weight(1f),
                readOnly = !state.enabled,
                focusRequester = editorFocusRequester,
                onTextLayout = onEditorTextLayout,
                onLinkClick = { link ->
                    state.requestId += 1L
                    state.request =
                        LinkEditorRequest(
                            id = state.requestId,
                            href = link.href,
                            autoFocusInput = false,
                            toggle = false,
                        )
                },
            )
        }
        TiptapLinkEditorOverlay(
            binding = binding,
            enabled = state.enabled,
            request = state.request,
            onRequestHandled = { state.request = null },
            pointerDownId = state.pointerDownId,
            pointerDownPosition = state.pointerDownPosition,
            dismissRequestId = state.dismissId,
            anchorInRoot = state.anchor,
            hostOriginInRoot = state.hostOrigin,
            hostSize = state.hostSize,
            onVisibleChanged = { state.visible = it },
            editorFocusRequester = editorFocusRequester,
        )
    }
}

@OptIn(ExperimentalTestApi::class)
class TiptapLinkEditorOverlayTest {
    private fun createLinkedBinding(
        initialSelection: EditorSelection = EditorSelection.Zero,
        link: TiptapMark.Link = TiptapMark.Link(href = "https://old.example"),
    ): Pair<TiptapEditorState, TiptapEditorBinding> {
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

    private fun createSelectionBinding(): Pair<TiptapEditorState, TiptapEditorBinding> {
        val engine =
            TiptapEditorState(
                TiptapDocument(
                    listOf(TiptapParagraph(blockId = "p1", content = listOf(TiptapText("Hello")))),
                ),
            )
        engine.setSelection(0, 5)
        return engine to TiptapEditorBinding(engine, initialSelection = engine.selection)
    }

    @Test
    fun clickingLinkOpensEditorWithoutStealingEditorFocus() =
        runComposeUiTest {
            val (engine, binding) = createLinkedBinding()
            val state = TestLinkHostState()
            val focusRequester = FocusRequester()
            var layoutResult: TextLayoutResult? = null
            setContent {
                MaterialTheme {
                    TestLinkEditorHost(
                        binding = binding,
                        state = state,
                        editorFocusRequester = focusRequester,
                        onEditorTextLayout = { layoutResult = it },
                    )
                }
            }
            waitForIdle()
            val editorField = onNode(hasSetTextAction())
            editorField.performClick()
            waitForIdle()
            editorField.assertIsFocused()

            val layout = assertNotNull(layoutResult)
            val layoutText = layout.layoutInput.text.toString()
            val linkStart = layoutText.indexOf("Example")
            assertTrue(linkStart >= 0)
            val linkCenter = layout.getBoundingBox(linkStart + 2).center
            editorField.performTouchInput { click(linkCenter) }
            waitForIdle()

            onNodeWithContentDescription(ZhStrings.editorLinkAddressCd).assertExists()
            onNodeWithContentDescription(ZhStrings.editorLinkAddressCd).assertIsNotFocused()
            onNode(LINK_EDITOR_EDITOR_TEXT_MATCHER).assertIsFocused()
            assertTrue(engine.isMarkTypeActive(EditorMarkKind.LINK.type))
        }

    @Test
    fun clickingOutsidePopupClosesItAndResumesEditorEditing() =
        runComposeUiTest {
            val (_, binding) = createLinkedBinding()
            val state = TestLinkHostState()
            val focusRequester = FocusRequester()
            var layoutResult: TextLayoutResult? = null
            setContent {
                MaterialTheme {
                    TestLinkEditorHost(
                        binding = binding,
                        state = state,
                        editorFocusRequester = focusRequester,
                        onEditorTextLayout = { layoutResult = it },
                    )
                }
            }
            waitForIdle()
            val editorField = onNode(hasSetTextAction())
            editorField.performClick()
            waitForIdle()
            val layout = assertNotNull(layoutResult)
            val layoutText = layout.layoutInput.text.toString()
            val linkCenter = layout.getBoundingBox(layoutText.indexOf("Example") + 2).center
            editorField.performTouchInput { click(linkCenter) }
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorLinkAddressCd).assertExists()
            onNodeWithContentDescription(ZhStrings.editorLinkAddressCd).performClick()
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorLinkAddressCd).assertIsFocused()
            onNode(LINK_EDITOR_EDITOR_TEXT_MATCHER).assertIsNotFocused()

            val plainCenter = layout.getBoundingBox(layoutText.indexOf("world") + 1).center
            onNode(LINK_EDITOR_EDITOR_TEXT_MATCHER).performTouchInput { click(plainCenter) }
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorLinkAddressCd).assertDoesNotExist()
            onNode(LINK_EDITOR_EDITOR_TEXT_MATCHER).assertIsFocused()
        }

    @Test
    fun clickingLinkDoesNotActivateLinkEditorWhenDisabled() =
        runComposeUiTest {
            val (_, binding) = createLinkedBinding()
            val state = TestLinkHostState()
            state.enabled = false
            setContent {
                MaterialTheme {
                    TestLinkEditorHost(binding = binding, state = state)
                }
            }
            waitForIdle()
            assertTrue(state.request == null)
            onNodeWithContentDescription(ZhStrings.editorLinkAddressCd).assertDoesNotExist()
        }

    @Test
    fun openingWithAutoFocusSelectsEntireUrlForImmediateReplacement() =
        runComposeUiTest {
            val (_, binding) = createLinkedBinding(EditorSelection(8, 8))
            val state = TestLinkHostState()
            setContent {
                MaterialTheme {
                    TestLinkEditorHost(binding = binding, state = state)
                }
            }
            waitForIdle()
            state.requestOpen("https://old.example", autoFocusInput = true)
            waitForIdle()

            val urlField = onNodeWithContentDescription(ZhStrings.editorLinkAddressCd)
            urlField.assertIsFocused()
            urlField.assertTextContains("https://old.example")
            urlField.performTextInput("https://replacement.example")
            waitForIdle()
            urlField.assertTextContains("https://replacement.example")
        }

    @Test
    fun requestOpeningEditorKeepsEditorFocusWhenNotAutoFocused() =
        runComposeUiTest {
            val (_, binding) = createLinkedBinding(EditorSelection(8, 8))
            val state = TestLinkHostState()
            val focusRequester = FocusRequester()
            setContent {
                MaterialTheme {
                    TestLinkEditorHost(
                        binding = binding,
                        state = state,
                        editorFocusRequester = focusRequester,
                    )
                }
            }
            waitForIdle()
            onNode(LINK_EDITOR_EDITOR_TEXT_MATCHER).performClick()
            waitForIdle()
            onNode(LINK_EDITOR_EDITOR_TEXT_MATCHER).assertIsFocused()

            state.requestOpen("https://old.example", autoFocusInput = false)
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorLinkAddressCd).assertExists()
            onNodeWithContentDescription(ZhStrings.editorLinkAddressCd).assertIsNotFocused()
            onNode(LINK_EDITOR_EDITOR_TEXT_MATCHER).assertIsFocused()
        }

    @Test
    fun updatingLinkFromCollapsedCursorUpdatesWholeLinkAndKeepsSelection() =
        runComposeUiTest {
            val (engine, binding) = createLinkedBinding(EditorSelection(8, 8))
            val state = TestLinkHostState()
            setContent {
                MaterialTheme {
                    TestLinkEditorHost(binding = binding, state = state)
                }
            }
            waitForIdle()
            state.requestOpen("https://old.example")
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorLinkAddressCd).assertExists()
            onNodeWithContentDescription(ZhStrings.editorLinkAddressCd).performTextReplacement("https://updated.example")
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorLinkApply).performClick()
            waitForIdle()

            onNodeWithContentDescription(ZhStrings.editorLinkAddressCd).assertDoesNotExist()
            assertEquals(EditorSelection(8, 8), engine.selection)
            assertEquals(
                listOf(
                    TiptapText("Hello "),
                    TiptapText("Example", listOf(TiptapMark.Link("https://updated.example"))),
                    TiptapText(" world"),
                ),
                (engine.tiptapDocument.blocks.single() as TiptapParagraph).content,
            )
        }

    @Test
    fun removeLinkRemovesWholeLinkFromCollapsedCursor() =
        runComposeUiTest {
            val (engine, binding) = createLinkedBinding(EditorSelection(8, 8))
            val state = TestLinkHostState()
            setContent {
                MaterialTheme {
                    TestLinkEditorHost(binding = binding, state = state)
                }
            }
            waitForIdle()
            state.requestOpen("https://old.example")
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorLinkRemove).performClick()
            waitForIdle()

            onNodeWithContentDescription(ZhStrings.editorLinkAddressCd).assertDoesNotExist()
            assertEquals(EditorSelection(8, 8), engine.selection)
            assertEquals(
                listOf(TiptapText("Hello Example world")),
                (engine.tiptapDocument.blocks.single() as TiptapParagraph).content,
            )
        }

    @Test
    fun toolbarLinkButtonOpensEditorAndAppliesLinkToSelection() =
        runComposeUiTest {
            val (engine, binding) = createSelectionBinding()
            val state = TestLinkHostState()
            val focusRequester = FocusRequester()
            setContent {
                MaterialTheme {
                    TestLinkEditorHost(
                        binding = binding,
                        state = state,
                        editorFocusRequester = focusRequester,
                    )
                }
            }
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorToolbarLinkAdd).performClick()
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorLinkAddressCd).assertIsFocused()
            onNodeWithContentDescription(ZhStrings.editorLinkApply).assertIsNotEnabled()

            onNodeWithContentDescription(ZhStrings.editorLinkAddressCd).performTextReplacement("javascript:alert(1)")
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorLinkApply).performClick()
            waitForIdle()
            onNodeWithText(ZhStrings.editorLinkErrorScheme).assertExists()
            assertFalse(engine.isMarkTypeActive(EditorMarkKind.LINK.type))

            onNodeWithContentDescription(ZhStrings.editorLinkAddressCd).performTextReplacement("https://new.example")
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorLinkApply).performClick()
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorLinkAddressCd).assertDoesNotExist()
            assertEquals(EditorSelection(0, 5), engine.selection)
            assertEquals(
                listOf(TiptapText("Hello", listOf(TiptapMark.Link("https://new.example")))),
                (engine.tiptapDocument.blocks.single() as TiptapParagraph).content,
            )
        }

    @Test
    fun updatingExistingLinkValidatesAndPreservesExtraAttributes() =
        runComposeUiTest {
            val originalLink =
                TiptapMark.Link(
                    href = "https://old.example",
                    target = "_self",
                    rel = "noopener",
                    className = "custom-link",
                    title = "Example title",
                )
            val (engine, binding) = createLinkedBinding(EditorSelection(8, 8), link = originalLink)
            val state = TestLinkHostState()
            setContent {
                MaterialTheme {
                    TestLinkEditorHost(binding = binding, state = state)
                }
            }
            waitForIdle()
            state.requestOpen(originalLink.href)
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorLinkAddressCd).performTextReplacement("javascript:alert(1)")
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorLinkApply).performClick()
            waitForIdle()
            onNodeWithText(ZhStrings.editorLinkErrorScheme).assertExists()
            assertEquals(
                listOf(TiptapText("Example", listOf(originalLink))),
                (engine.tiptapDocument.blocks.single() as TiptapParagraph).content.let { content ->
                    listOf((content[1] as TiptapText))
                },
            )

            onNodeWithContentDescription(ZhStrings.editorLinkAddressCd).performTextReplacement("https://new.example")
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorLinkApply).performClick()
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorLinkAddressCd).assertDoesNotExist()
            val updatedLink =
                TiptapMark.Link(
                    href = "https://new.example",
                    target = "_self",
                    rel = "noopener",
                    className = "custom-link",
                    title = "Example title",
                )
            assertEquals(
                listOf(
                    TiptapText("Hello "),
                    TiptapText("Example", listOf(updatedLink)),
                    TiptapText(" world"),
                ),
                (engine.tiptapDocument.blocks.single() as TiptapParagraph).content,
            )
        }

    @Test
    fun openLinkActionDelegatesToPlatformUriHandler() =
        runComposeUiTest {
            val opened = mutableListOf<String>()
            val uriHandler =
                object : UriHandler {
                    override fun openUri(uri: String) {
                        opened += uri
                    }
                }
            val (_, binding) = createLinkedBinding(EditorSelection(8, 8))
            val state = TestLinkHostState()
            setContent {
                CompositionLocalProvider(LocalUriHandler provides uriHandler) {
                    MaterialTheme {
                        TestLinkEditorHost(binding = binding, state = state)
                    }
                }
            }
            waitForIdle()
            state.requestOpen("https://old.example", autoFocusInput = true)
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorLinkOpen).performClick()
            waitForIdle()
            assertEquals(listOf("https://old.example"), opened)
            onNodeWithContentDescription(ZhStrings.editorLinkAddressCd).assertExists()
        }

    @Test
    fun escapeClosesEditorAndRestoresEditorFocus() =
        runComposeUiTest {
            val (_, binding) = createLinkedBinding(EditorSelection(8, 8))
            val state = TestLinkHostState()
            val focusRequester = FocusRequester()
            setContent {
                MaterialTheme {
                    TestLinkEditorHost(
                        binding = binding,
                        state = state,
                        editorFocusRequester = focusRequester,
                    )
                }
            }
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorToolbarLinkEdit).performClick()
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorLinkAddressCd).assertIsFocused()
            onNodeWithContentDescription(ZhStrings.editorLinkAddressCd).performKeyInput { pressKey(Key.Escape) }
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorLinkAddressCd).assertDoesNotExist()
            onNode(LINK_EDITOR_EDITOR_TEXT_MATCHER).assertIsFocused()
        }

    @Test
    fun narrowToolbarOpensLinkEditorFromOverflowMenuAction() =
        runComposeUiTest {
            val (_, binding) = createLinkedBinding(EditorSelection(8, 8))
            val state = TestLinkHostState()
            setContent {
                MaterialTheme {
                    TestLinkEditorHost(binding = binding, state = state, hostWidth = 300.dp)
                }
            }
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorToolbarLinkEdit).assertDoesNotExist()
            onNodeWithContentDescription(ZhStrings.editorToolbarMoreFormats).performClick()
            waitForIdle()
            onNodeWithText(ZhStrings.editorToolbarLinkEdit).performClick()
            waitForIdle()

            onNodeWithContentDescription(ZhStrings.editorLinkAddressCd).assertExists()
            onNodeWithContentDescription(ZhStrings.editorLinkAddressCd).assertIsDisplayed()
            onNodeWithContentDescription(ZhStrings.editorLinkAddressCd).assertIsFocused()
        }
}
