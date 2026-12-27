package com.github.woodsmarshes.chat.feature.articleeditor.ui

import com.github.woodsmarshes.chat.lyricist.ZhStrings
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ArticleProposalConflictTest {
    private fun conflict(key: String): JsonObject =
        Json.parseToJsonElement("""{"key":"$key","base":"a","main":"b","proposal":"c"}""") as JsonObject

    @Test
    fun formatsConflictValuesForDisplay() {
        assertEquals("null", formatConflictValue(null))
        assertEquals("null", formatConflictValue(JsonNull))
        assertEquals("plain", formatConflictValue(JsonPrimitive("plain")))
        assertEquals("42", formatConflictValue(JsonPrimitive(42)))
        assertEquals("[1,2]", formatConflictValue(Json.parseToJsonElement("[1,2]")))
        assertEquals("{\"a\":1}", formatConflictValue(Json.parseToJsonElement("""{"a":1}""")))
    }

    @Test
    fun acceptsMainProposalAndValidManualResolutions() {
        val titleConflict = conflict("title")
        val validation =
            validateConflictResolutions(
                listOf(titleConflict, conflict("excerpt")),
                mapOf("title" to ConflictChoice("main"), "excerpt" to ConflictChoice("manual", "\"摘要\"")),
                ZhStrings,
            )
        assertTrue(validation.allChosen)
        assertTrue(validation.errors.isEmpty())
        val resolutions = assertNotNull(validation.resolutions)
        assertEquals(
            "main",
            resolutions
                .getValue("title")
                .asObject()
                .getValue("side")
                .asPrimitive()
                .content,
        )
        val manual = resolutions.getValue("excerpt").asObject()
        assertEquals("manual", manual.getValue("side").asPrimitive().content)
        assertEquals("摘要", manual.getValue("value").asPrimitive().content)

        val proposalOnly =
            validateConflictResolutions(
                listOf(conflict("text:block-1")),
                mapOf("text:block-1" to ConflictChoice("proposal")),
                ZhStrings,
            )
        assertTrue(proposalOnly.errors.isEmpty())
        val proposalResolutions = assertNotNull(proposalOnly.resolutions)
        assertEquals(
            "proposal",
            proposalResolutions
                .getValue("text:block-1")
                .asObject()
                .getValue("side")
                .asPrimitive()
                .content,
        )
    }

    @Test
    fun reportsMissingAndInvalidManualResolutions() {
        val missing = validateConflictResolutions(listOf(conflict("title")), emptyMap(), ZhStrings)
        assertEquals(false, missing.allChosen)
        assertNull(missing.resolutions)
        assertTrue(missing.errors.isEmpty())

        val invalidJson =
            validateConflictResolutions(
                listOf(conflict("title")),
                mapOf("title" to ConflictChoice("manual", "{broken")),
                ZhStrings,
            )
        assertNotNull(invalidJson.errors["title"])

        val invalidShape =
            validateConflictResolutions(
                listOf(conflict("title"), conflict("order:document"), conflict("block:123")),
                mapOf(
                    "title" to ConflictChoice("manual", "42"),
                    "order:document" to ConflictChoice("manual", "[1, 2]"),
                    "block:123" to ConflictChoice("manual", "\"not a block\""),
                ),
                ZhStrings,
            )
        assertNotNull(invalidShape.errors["title"])
        assertNotNull(invalidShape.errors["order:document"])
        assertNotNull(invalidShape.errors["block:123"])
        assertNull(invalidShape.resolutions)
    }

    @Test
    fun validatesKnownManualValueShapesByConflictKey() {
        val keysAndValues =
            listOf(
                "title" to "\"标题\"",
                "excerpt" to "null",
                "coverImage" to "\"https://example.com/cover.png\"",
                "block:abc" to "null",
                "block:abc2" to """{"type":"paragraph","attrs":{"blockId":"abc"}}""",
                "text:abc" to """[{"type":"text","text":"hello"}]""",
                "marks:abc" to "[]",
                "order:document" to """["a","b"]""",
                "structure:document" to """[{"type":"paragraph"}]""",
                "attr:abc:textAlign" to "\"center\"",
            )
        val conflicts = keysAndValues.map { (key, _) -> conflict(key) }
        val choices =
            keysAndValues
                .filterNot { (key, _) -> key == "title" }
                .associate { (key, value) -> key to ConflictChoice("manual", value) }
                .plus("title" to ConflictChoice("main"))
        val validation = validateConflictResolutions(conflicts, choices, ZhStrings)
        assertTrue(validation.allChosen)
        assertTrue(validation.errors.isEmpty(), "unexpected errors: ${validation.errors}")

        val badTokens =
            listOf(
                "excerpt" to "12",
                "coverImage" to "[]",
                "text:abc" to "\"plain\"",
                "marks:abc" to "{}",
                "order:document" to """[{"id":"a"}]""",
                "structure:document" to "\"doc\"",
            )
        for ((key, value) in badTokens) {
            val result =
                validateConflictResolutions(
                    listOf(conflict(key)),
                    mapOf(key to ConflictChoice("manual", value)),
                    ZhStrings,
                )
            assertNotNull(result.errors[key], "expected $key to reject $value")
        }
    }

    @Test
    fun rejectsUnknownManualSideButKeepsOtherChoices() {
        val validation =
            validateConflictResolutions(
                listOf(conflict("title")),
                mapOf("title" to ConflictChoice("other")),
                ZhStrings,
            )
        assertNotNull(validation.errors["title"])
        assertTrue(validation.allChosen)
        assertNull(validation.resolutions)
    }

    private fun JsonElement.asObject(): JsonObject = this as JsonObject

    private fun JsonElement.asPrimitive(): JsonPrimitive = this as JsonPrimitive
}
