package com.github.woodsmarshes.chat.core.network.api.rest

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FileApiUploadFileNameTest {
    @Test
    fun sanitizeUploadFileNameReplacesQuotesPathSeparatorsAndControls() {
        val sanitized = sanitizeUploadFileName("a\"b\\c/d\r\ne.txt")

        assertEquals("a'b_c_de.txt", sanitized)
        assertFalse(sanitized.contains('"'))
        assertFalse(sanitized.contains('\n'))
        assertFalse(sanitized.contains('\r'))
    }

    @Test
    fun sanitizeUploadFileNameKeepsExtensionWhenTruncating() {
        val sanitized = sanitizeUploadFileName("a".repeat(300) + ".png")

        assertEquals(200, sanitized.length)
        assertTrue(sanitized.endsWith(".png"))
    }

    @Test
    fun contentDispositionFileNameUsesQuotedString() {
        val header = "form-data; name=\"file\"; ${contentDispositionFileName("photo.jpg")}"

        assertEquals("form-data; name=\"file\"; filename=\"photo.jpg\"", header)
    }
}
