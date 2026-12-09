package com.github.woodsmarshes.chat.repository

import com.github.woodsmarshes.chat.core.contract.dto.article.TextSelection
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.uuid.Uuid

class AnnotationDocumentTest {
    private val original = Uuid.random()
    private val changed = Uuid.random()

    private fun document(vararg blocks: Pair<String?, String>): AnnotationDocument {
        val nodes =
            blocks.joinToString(",") { (id, value) ->
                val attr = id?.let { "\"attrs\":{\"blockId\":\"$it\"}," }.orEmpty()
                """{"type":"paragraph",$attr"content":[{"type":"text","text":${Json.encodeToString(value)}}]}"""
            }
        return AnnotationDocument(Json.parseToJsonElement("""{"type":"doc","content":[$nodes]}"""))
    }

    @Test
    fun findsMovedBlockWithoutConfusingItWithAnIdenticalParagraph() {
        val before = document("a" to "Start 🌲 same end", "b" to "Start 🌲 same end")
        val anchor = assertNotNull(before.anchor(original, TextSelection(0, 6, 13, "🌲 same")))
        assertEquals(
            TextSelection(1, 8, 15, "🌲 same"),
            document("b" to "Start 🌲 same end", "a" to "X Start 🌲 same end").locate(anchor, changed),
        )
        assertNull(document("b" to "Start 🌲 same end").locate(anchor, changed))
        assertNull(before.anchor(original, TextSelection(0, 7, 8, "\uDF32")))
    }

    @Test
    fun legacyQuoteMustBeUnambiguousAndSubmittedQuoteMustMatch() {
        val before = document(null to "old")
        val anchor = assertNotNull(before.anchor(original, TextSelection(0, 0, 3, "old")))
        assertNull(before.anchor(original, TextSelection(0, 0, 3, "new")))
        assertNull(document(null to "old and old").locate(anchor, changed))
        assertNull(document(null to "edited").locate(anchor, changed))
        assertEquals(TextSelection(0, 4, 7, "old"), document(null to "the old text").locate(anchor, changed))
    }

    @Test
    fun crossBlockSelectionMovesTogetherAndCannotSplitGraphemes() {
        val before = document("a" to "prefix first", "b" to "second suffix", "c" to "Other")
        val selected = TextSelection(0, 7, 6, "first\nsecond", 1)
        kotlin.test.assertFalse(before.withinParagraph(selected))
        kotlin.test.assertTrue(before.withinParagraph(TextSelection(0, 7, 12, "first")))
        val anchor = assertNotNull(before.anchor(original, selected))
        assertEquals(
            selected.copy(block = 1, endBlock = 2),
            document("c" to "Other", "a" to "prefix first", "b" to "second suffix").locate(anchor, changed),
        )
        assertNull(document("a" to "prefix first", "c" to "Other", "b" to "second suffix").locate(anchor, changed))
        assertNull(document("a" to "e\u0301").anchor(original, TextSelection(0, 0, 1, "e")))
        assertNull(document("a" to "👩‍💻").anchor(original, TextSelection(0, 0, 2, "👩")))
    }
}
