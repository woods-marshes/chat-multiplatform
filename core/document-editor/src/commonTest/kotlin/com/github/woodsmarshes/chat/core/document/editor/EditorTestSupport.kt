package com.github.woodsmarshes.chat.core.document.editor

import com.github.woodsmarshes.chat.core.document.TiptapBlock
import com.github.woodsmarshes.chat.core.document.TiptapCodec
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapMark
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapText
import com.github.woodsmarshes.chat.core.document.TiptapTextAlign
import kotlin.test.assertEquals

internal class TestClock(
    var nowMs: Long = 0L,
) {
    fun advanceBy(milliseconds: Long) {
        nowMs += milliseconds
    }
}

internal class TestBlockIds(
    private val prefix: String = "gen",
) {
    private var next = 0

    fun next(): String = "$prefix-${++next}"
}

internal fun testConfig(
    blockIds: TestBlockIds = TestBlockIds(),
    clock: TestClock = TestClock(),
    historyLimit: Int = 100,
    coalesceWindowMs: Long = 500L,
): TiptapEditorConfig =
    TiptapEditorConfig(
        historyLimit = historyLimit,
        coalesceWindowMs = coalesceWindowMs,
        blockIdGenerator = blockIds::next,
        clock = { clock.nowMs },
    )

internal fun testParagraph(
    text: String = "",
    blockId: String? = null,
    textAlign: TiptapTextAlign? = null,
    marks: List<TiptapMark> = emptyList(),
): TiptapParagraph =
    TiptapParagraph(
        blockId = blockId,
        textAlign = textAlign,
        content = if (text.isEmpty()) emptyList() else listOf(TiptapText(text, marks)),
    )

internal fun testDocument(vararg blocks: TiptapBlock): TiptapDocument = TiptapDocument(blocks.toList())

internal fun assertCanonicalRoundTrip(document: TiptapDocument) {
    val encoded = TiptapCodec.encode(document)
    val decoded = TiptapCodec.decode(encoded)
    assertEquals(encoded, TiptapCodec.encode(decoded))
}

internal fun TiptapEditorState.blockIds(): List<String> = document.blocks.mapNotNull { it.blockId }
