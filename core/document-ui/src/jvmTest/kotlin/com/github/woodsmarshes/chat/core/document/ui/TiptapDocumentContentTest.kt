package com.github.woodsmarshes.chat.core.document.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.SelectionState
import androidx.compose.foundation.text.selection.rememberSelectionState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.github.woodsmarshes.chat.core.document.TiptapBlockquote
import com.github.woodsmarshes.chat.core.document.TiptapBulletList
import com.github.woodsmarshes.chat.core.document.TiptapCodeBlock
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapHardBreak
import com.github.woodsmarshes.chat.core.document.TiptapHeading
import com.github.woodsmarshes.chat.core.document.TiptapHorizontalRule
import com.github.woodsmarshes.chat.core.document.TiptapListItem
import com.github.woodsmarshes.chat.core.document.TiptapMark
import com.github.woodsmarshes.chat.core.document.TiptapOrderedList
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapTaskItem
import com.github.woodsmarshes.chat.core.document.TiptapTaskList
import com.github.woodsmarshes.chat.core.document.TiptapText
import com.github.woodsmarshes.chat.core.document.TiptapTextAlign
import com.github.woodsmarshes.chat.core.model.DarkThemeConfig
import com.github.woodsmarshes.chat.core.model.ThemeBrand
import com.github.woodsmarshes.chat.core.ui.theme.LocalThemeConfig
import com.github.woodsmarshes.chat.core.ui.theme.ThemeConfig
import com.github.woodsmarshes.chat.lyricist.ZhStrings
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.defaultTextStyles
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import top.yukonga.miuix.kmp.theme.darkColorScheme as miuixDarkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme as miuixLightColorScheme

@OptIn(ExperimentalTestApi::class)
class TiptapDocumentContentTest {
    private val document =
        TiptapDocument(
            listOf(
                TiptapHeading(
                    blockId = "h1",
                    level = 2,
                    content = listOf(TiptapText("Title")),
                ),
                TiptapParagraph(
                    blockId = "p1",
                    textAlign = TiptapTextAlign.CENTER,
                    content =
                        listOf(
                            TiptapText("Hello ", listOf(TiptapMark.Bold)),
                            TiptapText("world", listOf(TiptapMark.Highlight("var(--tt-color-highlight-yellow)"))),
                        ),
                ),
                TiptapBlockquote(
                    blockId = "q1",
                    content = listOf(TiptapParagraph(content = listOf(TiptapText("Quote")))),
                ),
                TiptapBulletList(
                    blockId = "ul1",
                    items =
                        listOf(
                            TiptapListItem(listOf(TiptapParagraph(content = listOf(TiptapText("Bullet"))))),
                        ),
                ),
                TiptapOrderedList(
                    blockId = "ol1",
                    start = 3,
                    type = "a",
                    items =
                        listOf(
                            TiptapListItem(listOf(TiptapParagraph(content = listOf(TiptapText("Ordered"))))),
                        ),
                ),
                TiptapTaskList(
                    blockId = "tl1",
                    items =
                        listOf(
                            TiptapTaskItem(
                                checked = true,
                                content = listOf(TiptapParagraph(content = listOf(TiptapText("Done")))),
                            ),
                            TiptapTaskItem(
                                checked = false,
                                content = listOf(TiptapParagraph(content = listOf(TiptapText("Todo")))),
                            ),
                        ),
                ),
                TiptapCodeBlock(
                    blockId = "cb1",
                    language = "kotlin",
                    text = "fun main() = Unit",
                ),
                TiptapHorizontalRule(blockId = "hr1"),
            ),
        )

    @Test
    fun styleResolvesDualThemeTokens() =
        runComposeUiTest {
            val materialScheme = lightColorScheme()
            val miuixLight = miuixLightColorScheme()
            val miuixDark = miuixDarkColorScheme()
            var materialStyle: TiptapDocumentStyle? = null
            var miuixLightStyle: TiptapDocumentStyle? = null
            var miuixDarkStyle: TiptapDocumentStyle? = null

            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(ThemeBrand.MATERIAL3, DarkThemeConfig.LIGHT),
                ) {
                    MaterialTheme(colorScheme = materialScheme) {
                        materialStyle = rememberTiptapDocumentStyle()
                    }
                }
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(ThemeBrand.MIUIX, DarkThemeConfig.LIGHT),
                ) {
                    MiuixTheme(colors = miuixLight, textStyles = defaultTextStyles()) {
                        miuixLightStyle = rememberTiptapDocumentStyle()
                    }
                    MiuixTheme(colors = miuixDark, textStyles = defaultTextStyles()) {
                        miuixDarkStyle = rememberTiptapDocumentStyle()
                    }
                }
            }
            waitForIdle()

            val material = requireNotNull(materialStyle)
            val light = requireNotNull(miuixLightStyle)
            val dark = requireNotNull(miuixDarkStyle)

            assertEquals(materialScheme.onSurface, material.colors.content)
            assertEquals(materialScheme.primary, material.colors.accent)
            assertEquals(materialScheme.surfaceContainerLow, material.colors.codeBlockBackground)
            assertEquals(28.sp, material.headings.h1.fontSize)
            assertEquals(17.sp, material.body.fontSize)

            assertEquals(miuixLight.onSurface, light.colors.content)
            assertEquals(miuixLight.primary, light.colors.accent)
            assertEquals(miuixLight.surfaceContainerHigh, light.colors.codeBlockBackground)
            assertEquals(32.sp, light.headings.h1.fontSize)
            assertEquals(
                TiptapHighlightColors.palette(isDark = false)["var(--tt-color-highlight-yellow)"],
                light.colors.defaultHighlight,
            )

            assertTrue(miuixDark.surface.luminance() < 0.5f)
            assertEquals(miuixDark.surfaceContainerHigh, dark.colors.codeBlockBackground)
            assertEquals(
                TiptapHighlightColors.palette(isDark = true)["var(--tt-color-highlight-yellow)"],
                dark.colors.defaultHighlight,
            )
            assertNotNull(material.link.style)
            assertNotNull(material.link.focusedStyle)
            assertNotNull(material.link.hoveredStyle)
            assertNotNull(material.link.pressedStyle)
            assertNotNull(light.link.focusedStyle)
            assertNotNull(light.link.hoveredStyle)

            assertExplicitDocumentLineHeightStyle(material)
            assertExplicitDocumentLineHeightStyle(light)
            assertExplicitDocumentLineHeightStyle(dark)
        }

    @Test
    fun miuixTextKeepsFullHeightOnFirstAndLastVisualLines() =
        runComposeUiTest {
            val block =
                TiptapParagraph(
                    blockId = "wrapped",
                    content =
                        listOf(
                            TiptapText("First visual line"),
                            TiptapHardBreak(),
                            TiptapText("Middle visual line"),
                            TiptapHardBreak(),
                            TiptapText("Last visual line"),
                        ),
                )
            val text = "First visual line\nMiddle visual line\nLast visual line"
            val lineStarts =
                listOf(
                    0,
                    "First visual line\n".length,
                    "First visual line\nMiddle visual line\n".length,
                )
            val measured = mutableMapOf<String, Rect>()
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(ThemeBrand.MIUIX, DarkThemeConfig.LIGHT),
                ) {
                    MiuixTheme(
                        colors = miuixLightColorScheme(),
                        textStyles = defaultTextStyles(),
                    ) {
                        TiptapBlockContent(
                            block = block,
                            modifier = Modifier.width(320.dp),
                            textAnchors =
                                listOf(
                                    TiptapTextAnchor(0, lineStarts[0], "first", TiptapTextAnchorAffinity.Leading),
                                    TiptapTextAnchor(0, lineStarts[1], "middle", TiptapTextAnchorAffinity.Leading),
                                    TiptapTextAnchor(0, lineStarts[2], "last", TiptapTextAnchorAffinity.Leading),
                                ),
                            onTextAnchorsPositioned = { measured[it.tag] = it.rect },
                        )
                    }
                }
            }
            waitForIdle()

            val layouts = mutableListOf<TextLayoutResult>()
            onNodeWithText(text).performSemanticsAction(SemanticsActions.GetTextLayoutResult) {
                assertTrue(it(layouts))
            }
            val layout = layouts.single()
            assertEquals(3, layout.lineCount)
            val lines = lineStarts.map(layout::getLineForOffset)
            assertEquals(3, lines.distinct().size, "Expected one visual line per anchor: $lines")
            val cursorHeights = lines.map { line -> layout.getCursorRect(lineStartOffset(layout, line)).height }
            val reference = cursorHeights.max()
            assertTrue(
                cursorHeights.all { abs(it - reference) < 0.5f },
                "Cursor heights must stay uniform on first, middle and last lines: $cursorHeights",
            )
            val anchorHeights = listOf("first", "middle", "last").map { requireNotNull(measured[it]).height }
            assertTrue(
                anchorHeights.all { abs(it - reference) < 0.5f },
                "Anchor rects must use the full first/last line height: anchors=$anchorHeights reference=$reference",
            )
        }

    @Test
    fun miuixTaskCheckboxCentersInFirstLine() =
        runComposeUiTest {
            val block =
                TiptapTaskList(
                    blockId = "tasks",
                    items =
                        listOf(
                            TiptapTaskItem(
                                checked = false,
                                content =
                                    listOf(
                                        TiptapParagraph(
                                            blockId = "task",
                                            content = listOf(TiptapText("Task item")),
                                        ),
                                    ),
                            ),
                        ),
                )
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(ThemeBrand.MIUIX, DarkThemeConfig.LIGHT),
                ) {
                    MiuixTheme(
                        colors = miuixLightColorScheme(),
                        textStyles = defaultTextStyles(),
                    ) {
                        TiptapBlockContent(
                            block = block,
                            modifier = Modifier.width(320.dp),
                        )
                    }
                }
            }
            waitForIdle()

            val textBounds = onNodeWithText("Task item").fetchSemanticsNode().boundsInRoot
            val checkboxBounds =
                onNode(
                    SemanticsMatcher.expectValue(
                        SemanticsProperties.ToggleableState,
                        ToggleableState.Off,
                    ),
                ).fetchSemanticsNode().boundsInRoot
            assertTrue(
                abs(checkboxBounds.center.y - textBounds.center.y) <= 1.5f,
                "Checkbox must center in the first text line: checkbox=$checkboxBounds text=$textBounds",
            )
        }

    private fun lineStartOffset(
        layout: TextLayoutResult,
        line: Int,
    ): Int =
        ((layout.getLineStart(line) + layout.getLineEnd(line)) / 2)
            .coerceIn(0, layout.layoutInput.text.length)

    private fun assertExplicitDocumentLineHeightStyle(style: TiptapDocumentStyle) {
        fun assertStyle(
            label: String,
            textStyle: TextStyle,
        ) {
            if (textStyle.lineHeight.isSpecified) {
                assertEquals(
                    TiptapDocumentLineHeightStyle,
                    textStyle.lineHeightStyle,
                    "$label must keep the full line height",
                )
            }
        }
        assertStyle("body", style.body)
        for (level in 1..6) assertStyle("heading$level", style.heading(level))
        assertStyle("listMarker", style.list.markerStyle)
        assertStyle("inlineCode", style.inlineCode.textStyle)
        assertStyle("codeBlock", style.codeBlock.textStyle)
        assertStyle("codeLanguage", style.codeBlock.languageStyle)
    }

    @Test
    fun rememberedStyleSurvivesUnrelatedRecomposition() =
        runComposeUiTest {
            var tick by mutableStateOf(0)
            var first: TiptapDocumentStyle? = null
            var second: TiptapDocumentStyle? = null
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(ThemeBrand.MATERIAL3, DarkThemeConfig.LIGHT),
                ) {
                    MaterialTheme(colorScheme = lightColorScheme()) {
                        val style = rememberTiptapDocumentStyle()
                        if (tick == 0) first = style else second = style
                        BasicText(text = "tick-$tick")
                    }
                }
            }
            waitForIdle()
            runOnIdle { tick = 1 }
            waitForIdle()
            assertSame(requireNotNull(first), requireNotNull(second))
        }

    @Test
    fun lazyDocumentContentRendersAndUsesStableThemedBlocks() =
        runComposeUiTest {
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(ThemeBrand.MATERIAL3, DarkThemeConfig.LIGHT),
                ) {
                    MaterialTheme(colorScheme = lightColorScheme()) {
                        TiptapLazyDocumentContent(
                            document = document,
                            modifier = Modifier.width(480.dp),
                        )
                    }
                }
            }
            waitForIdle()
            assertContentVisible()
        }

    @Test
    fun lazyDocumentContentSupportsCustomTopLevelBlockSlot() =
        runComposeUiTest {
            val small =
                TiptapDocument(
                    listOf(
                        TiptapParagraph(blockId = "slot-p", content = listOf(TiptapText("Slot"))),
                    ),
                )
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(ThemeBrand.MATERIAL3, DarkThemeConfig.LIGHT),
                ) {
                    MaterialTheme(colorScheme = lightColorScheme()) {
                        TiptapLazyDocumentContent(
                            document = small,
                            modifier = Modifier.width(480.dp),
                            blockContent = { block, decorations ->
                                val text =
                                    (block as? TiptapParagraph)?.content?.joinToString("") {
                                        (it as? TiptapText)?.text.orEmpty()
                                    }
                                BasicText(text = "slot:$text:${decorations.size}")
                            },
                        )
                    }
                }
            }
            waitForIdle()
            onNodeWithText("slot:Slot:0").assertExists()
        }

    @Test
    fun documentContentRendersInMaterial3AndMiuixThemes() =
        runComposeUiTest {
            var useMiuix by mutableStateOf(false)
            var activeStyle: TiptapDocumentStyle? = null
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides
                        ThemeConfig(
                            themeBrand = if (useMiuix) ThemeBrand.MIUIX else ThemeBrand.MATERIAL3,
                            darkThemeConfig = DarkThemeConfig.LIGHT,
                        ),
                ) {
                    if (useMiuix) {
                        MiuixTheme(colors = miuixLightColorScheme(), textStyles = defaultTextStyles()) {
                            val style = rememberTiptapDocumentStyle()
                            activeStyle = style
                            TiptapDocumentContent(
                                document = document,
                                modifier = Modifier.width(480.dp),
                                style = style,
                            )
                        }
                    } else {
                        MaterialTheme(colorScheme = lightColorScheme()) {
                            val style = rememberTiptapDocumentStyle()
                            activeStyle = style
                            TiptapDocumentContent(
                                document = document,
                                modifier = Modifier.width(480.dp),
                                style = style,
                            )
                        }
                    }
                }
            }
            waitForIdle()

            assertContentVisible()
            assertEquals(lightColorScheme().onSurface, requireNotNull(activeStyle).colors.content)

            runOnIdle { useMiuix = true }
            waitForIdle()

            assertContentVisible()
            assertEquals(miuixLightColorScheme().onSurface, requireNotNull(activeStyle).colors.content)
        }

    @Test
    fun inlineMarkersOverlayLeafTextWithoutChangingSelectionText() =
        runComposeUiTest {
            val small =
                TiptapDocument(
                    listOf(
                        TiptapParagraph(blockId = "p1", content = listOf(TiptapText("Hello world"))),
                        TiptapParagraph(blockId = "p2", content = listOf(TiptapText("Next"))),
                    ),
                )
            val clicked = mutableListOf<String>()
            var selectionState: SelectionState? = null
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(ThemeBrand.MATERIAL3, DarkThemeConfig.LIGHT),
                ) {
                    MaterialTheme(colorScheme = lightColorScheme()) {
                        val selection = rememberSelectionState()
                        selectionState = selection
                        SelectionContainer(state = selection) {
                            TiptapDocumentContent(
                                document = small,
                                modifier = Modifier.width(320.dp),
                                inlineMarkers =
                                    listOf(
                                        TiptapInlineMarker(blockIndex = 0, offset = 11, tag = "end"),
                                        TiptapInlineMarker(blockIndex = 1, offset = 0, tag = "start"),
                                    ),
                                inlineMarkerContent = { marker ->
                                    Box(
                                        modifier =
                                            Modifier
                                                .size(16.dp)
                                                .clickable { clicked += marker.tag }
                                                .semantics { contentDescription = "marker:${marker.tag}" },
                                    )
                                },
                            )
                        }
                    }
                }
            }
            waitForIdle()

            assertEquals(
                listOf("Hello world", "Next"),
                requireNotNull(selectionState).getSelectableTexts().map { it.text },
            )
            val first = onNodeWithText("Hello world").fetchSemanticsNode().boundsInRoot
            val second = onNodeWithText("Next").fetchSemanticsNode().boundsInRoot
            val end = onNodeWithContentDescription("marker:end").fetchSemanticsNode().boundsInRoot
            val start = onNodeWithContentDescription("marker:start").fetchSemanticsNode().boundsInRoot
            assertTrue(end.center.y in first.top..first.bottom)
            assertTrue(end.top < second.top)
            assertTrue(start.center.y in second.top..second.bottom)

            onNodeWithContentDescription("marker:end").performClick()
            waitForIdle()
            assertEquals(listOf("end"), clicked)
        }

    @Test
    fun inlineMarkerOnLeafBoundaryStaysAtEndOfPrecedingLeaf() =
        runComposeUiTest {
            val block =
                TiptapBlockquote(
                    blockId = "q1",
                    content =
                        listOf(
                            TiptapParagraph(blockId = "a", content = listOf(TiptapText("Alpha"))),
                            TiptapParagraph(blockId = "b", content = listOf(TiptapText("Beta"))),
                        ),
                )
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(ThemeBrand.MATERIAL3, DarkThemeConfig.LIGHT),
                ) {
                    MaterialTheme(colorScheme = lightColorScheme()) {
                        TiptapBlockContent(
                            block = block,
                            modifier = Modifier.width(320.dp),
                            blockIndex = 0,
                            inlineMarkers = listOf(TiptapInlineMarker(blockIndex = 0, offset = 5, tag = "boundary")),
                            inlineMarkerContent = { marker ->
                                Box(
                                    modifier =
                                        Modifier
                                            .size(12.dp)
                                            .semantics { contentDescription = "marker:${marker.tag}" },
                                )
                            },
                        )
                    }
                }
            }
            waitForIdle()

            val alpha = onNodeWithText("Alpha").fetchSemanticsNode().boundsInRoot
            val beta = onNodeWithText("Beta").fetchSemanticsNode().boundsInRoot
            val marker = onNodeWithContentDescription("marker:boundary").fetchSemanticsNode().boundsInRoot
            assertTrue(marker.center.y in alpha.top..alpha.bottom)
            assertTrue(marker.top < beta.top)
        }

    @Test
    fun lazyDocumentContentRendersInlineMarkers() =
        runComposeUiTest {
            val small =
                TiptapDocument(
                    listOf(
                        TiptapParagraph(blockId = "p1", content = listOf(TiptapText("Lazy"))),
                    ),
                )
            var clicked: String? = null
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(ThemeBrand.MATERIAL3, DarkThemeConfig.LIGHT),
                ) {
                    MaterialTheme(colorScheme = lightColorScheme()) {
                        TiptapLazyDocumentContent(
                            document = small,
                            modifier = Modifier.width(320.dp),
                            inlineMarkers = listOf(TiptapInlineMarker(blockIndex = 0, offset = 4, tag = "lazy")),
                            inlineMarkerContent = { marker ->
                                Box(
                                    modifier =
                                        Modifier
                                            .size(12.dp)
                                            .clickable { clicked = marker.tag }
                                            .semantics { contentDescription = "marker:${marker.tag}" },
                                )
                            },
                        )
                    }
                }
            }
            waitForIdle()

            onNodeWithContentDescription("marker:lazy").performClick()
            waitForIdle()
            assertEquals("lazy", clicked)
        }

    @Test
    fun inlineMarkerWithFollowingTextMovesToRightGutterWithoutCoveringText() =
        runComposeUiTest {
            val text = "Hello world and the rest of the sentence stays visible"
            val clicked = mutableListOf<String>()
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(ThemeBrand.MATERIAL3, DarkThemeConfig.LIGHT),
                ) {
                    MaterialTheme(colorScheme = lightColorScheme()) {
                        Box(Modifier.size(400.dp, 240.dp)) {
                            TiptapDocumentContent(
                                document =
                                    TiptapDocument(
                                        listOf(
                                            TiptapParagraph(
                                                blockId = "p1",
                                                content = listOf(TiptapText(text)),
                                            ),
                                        ),
                                    ),
                                modifier = Modifier.width(320.dp),
                                inlineMarkers =
                                    listOf(
                                        TiptapInlineMarker(blockIndex = 0, offset = 5, tag = "first"),
                                        TiptapInlineMarker(blockIndex = 0, offset = 8, tag = "second"),
                                    ),
                                inlineMarkerContent = { marker ->
                                    Box(
                                        modifier =
                                            Modifier
                                                .size(20.dp)
                                                .semantics { contentDescription = "marker:${marker.tag}" }
                                                .clickable { clicked += marker.tag },
                                    )
                                },
                            )
                        }
                    }
                }
            }
            waitForIdle()

            val textBounds = onNodeWithText(text).fetchSemanticsNode().boundsInRoot
            val first = onNodeWithContentDescription("marker:first").fetchSemanticsNode().boundsInRoot
            val second = onNodeWithContentDescription("marker:second").fetchSemanticsNode().boundsInRoot
            assertTrue(
                first.left >= textBounds.right - 0.5f,
                "Expected marker in right gutter outside text bounds, marker=$first text=$textBounds",
            )
            assertTrue(second.left >= textBounds.right - 0.5f)
            assertTrue(
                second.top >= first.bottom - 0.5f,
                "Expected gutter markers on one line to stack without overlap, first=$first second=$second",
            )
            onNodeWithContentDescription("marker:first").performMouseInput { click() }
            waitForIdle()
            assertEquals(listOf("first"), clicked)
        }

    @Test
    fun textAnchorsMeasureCaretRectsWithLeafAffinityInRootCoordinates() =
        runComposeUiTest {
            val block =
                TiptapBlockquote(
                    blockId = "q1",
                    content =
                        listOf(
                            TiptapParagraph(blockId = "a", content = listOf(TiptapText("Alpha"))),
                            TiptapParagraph(blockId = "b", content = listOf(TiptapText("Beta"))),
                        ),
                )
            val measured = mutableMapOf<String, Rect>()
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(ThemeBrand.MATERIAL3, DarkThemeConfig.LIGHT),
                ) {
                    MaterialTheme(colorScheme = lightColorScheme()) {
                        TiptapBlockContent(
                            block = block,
                            modifier = Modifier.width(320.dp),
                            blockIndex = 0,
                            textAnchors =
                                listOf(
                                    TiptapTextAnchor(0, 5, "leading", TiptapTextAnchorAffinity.Leading),
                                    TiptapTextAnchor(0, 5, "trailing", TiptapTextAnchorAffinity.Trailing),
                                    TiptapTextAnchor(0, 0, "start", TiptapTextAnchorAffinity.Leading),
                                    TiptapTextAnchor(0, 9, "end", TiptapTextAnchorAffinity.Trailing),
                                ),
                            onTextAnchorsPositioned = { measured[it.tag] = it.rect },
                        )
                    }
                }
            }
            waitForIdle()

            val alpha = onNodeWithText("Alpha").fetchSemanticsNode().boundsInRoot
            val beta = onNodeWithText("Beta").fetchSemanticsNode().boundsInRoot
            val trailing = requireNotNull(measured["trailing"])
            val leading = requireNotNull(measured["leading"])
            val start = requireNotNull(measured["start"])
            val end = requireNotNull(measured["end"])
            assertTrue(trailing.center.y in alpha.top..alpha.bottom)
            assertTrue(leading.center.y in beta.top..beta.bottom)
            assertTrue(start.center.y in alpha.top..alpha.bottom)
            assertTrue(end.center.y in beta.top..beta.bottom)
            assertTrue(trailing.height > 0f && leading.height > 0f)
            val alphaLayoutResults = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            onNodeWithText("Alpha").performSemanticsAction(SemanticsActions.GetTextLayoutResult) {
                assertTrue(it(alphaLayoutResults))
            }
            val alphaLayout = alphaLayoutResults.single()
            val alphaCursorStart = alphaLayout.getCursorRect(0)
            val alphaCursorEnd = alphaLayout.getCursorRect(5)
            assertEquals(alpha.left + alphaCursorStart.left, start.left, 1.5f)
            assertEquals(alpha.top + alphaCursorStart.top, start.top, 1.5f)
            assertEquals(alpha.left + alphaCursorEnd.left, trailing.left, 1.5f)
            assertEquals(alpha.top + alphaCursorEnd.top, trailing.top, 1.5f)
        }

    private fun ComposeUiTest.assertContentVisible() {
        onNodeWithText("Title").assertExists()
        onNodeWithText("Hello world").assertExists()
        onNodeWithText("Quote").assertExists()
        onNodeWithText("Bullet").assertExists()
        onNodeWithText("Ordered").assertExists()
        onNodeWithText("Done").assertExists()
        onNodeWithText("Todo").assertExists()
        onNodeWithText("kotlin").assertExists()
        onNodeWithText("fun main() = Unit").assertExists()
        onNodeWithContentDescription(ZhStrings.copy).assertExists()
    }
}
