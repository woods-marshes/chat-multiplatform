package com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts

import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class EditorQuickBarTextTest {
    private val now = Instant.parse("2026-12-26T13:43:05Z")
    private val utc = TimeZone.UTC

    @Test
    fun expandsDateTokensWithPaddedAndUnpaddedVariants() {
        val template =
            "\${yyyy}-\${MM}-\${dd} \${HH}:\${mm}:\${ss} | \${yy}-\${M}-\${d} \${hh}:\${m}:\${s}"
        assertEquals(
            "2026-12-26 13:43:05 | 26-12-26 01:43:5",
            expandEditorQuickBarDateTokens(template, now, utc).text,
        )
    }

    @Test
    fun expandsCompositeDateFormatsInsideSingleToken() {
        assertEquals(
            "2026-12-26 13:43",
            expandEditorQuickBarDateTokens("\${yyyy-MM-dd HH:mm}", now, utc).text,
        )
        assertEquals(
            "2026-12-26 01:43",
            expandEditorQuickBarDateTokens("\${yyyy-M-d hh:mm}", now, utc).text,
        )
        assertEquals(
            "2026年12月26日 13:43:05",
            expandEditorQuickBarDateTokens("\${yyyy年M月d日 HH:mm:ss}", now, utc).text,
        )
        val item = quickBarText("composite", "\${yyyy-MM-dd HH:mm}", "日期")
        val insertion = resolveEditorQuickBarText(item, selectedText = "", now = now, timeZone = utc)
        assertEquals("2026-12-26 13:43", insertion.text)
        assertEquals(insertion.text.length, insertion.caretOffset)
    }

    @Test
    fun keepsEscapedAndUnknownDollarBracesLiteral() {
        assertEquals(
            "\${yyyy} \${unknown}",
            expandEditorQuickBarDateTokens("\\\${yyyy} \${unknown}", now, utc).text,
        )
    }

    @Test
    fun mapsCaretOffsetAcrossExpandedTokens() {
        val template = "\${yyyy}年\${MM}月"
        val expanded = expandEditorQuickBarDateTokens(template, now, utc)
        assertEquals("2026年12月", expanded.text)
        val item =
            quickBarText(
                id = "tpl",
                content = template,
                title = "日期",
                cursorOffset = "\${yyyy}年".length,
            )
        val insertion = resolveEditorQuickBarText(item, selectedText = "", now = now, timeZone = utc)
        assertEquals("2026年12月", insertion.text)
        assertEquals("2026年".length, insertion.caretOffset)
    }

    @Test
    fun wrapsSelectionWhenCaretIsInsideTemplate() {
        val item = quickBarText("quotes", "“”", "双引号", cursorOffset = 1)
        val insertion = resolveEditorQuickBarText(item, selectedText = "你好", now = now, timeZone = utc)
        assertEquals("“你好”", insertion.text)
        assertEquals(3, insertion.caretOffset)
    }

    @Test
    fun placeholderIsReplacedBySelectionAndCaretMovesAfterIt() {
        val item =
            EditorQuickBarItem(
                id = "placeholder",
                kind = EditorQuickBarItemKind.TEXT,
                content = "【占位】",
                title = "标题",
                placeholderStart = 1,
                placeholderEnd = 3,
            )
        val replaced = resolveEditorQuickBarText(item, selectedText = "标题", now = now, timeZone = utc)
        assertEquals("【标题】", replaced.text)
        assertEquals(3, replaced.caretOffset)

        val empty = resolveEditorQuickBarText(item, selectedText = "", now = now, timeZone = utc)
        assertEquals("【占位】", empty.text)
        assertEquals(3, empty.caretOffset)
    }

    @Test
    fun endCaretTemplateReplacesSelection() {
        val item = quickBarText("dash", "——", "破折号", cursorOffset = 2)
        val insertion = resolveEditorQuickBarText(item, selectedText = "旧文字", now = now, timeZone = utc)
        assertEquals("——", insertion.text)
        assertEquals(2, insertion.caretOffset)
    }

    @Test
    fun dateTokensAreExpandedBeforeWrappingSelection() {
        val item = quickBarText("date-quotes", "“\${yyyy}”", cursorOffset = 8)
        val insertion = resolveEditorQuickBarText(item, selectedText = "正文", now = now, timeZone = utc)
        assertEquals("“2026正文”", insertion.text)
        assertEquals(7, insertion.caretOffset)
    }
}
