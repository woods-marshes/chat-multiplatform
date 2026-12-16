package com.github.woodsmarshes.chat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PublicOriginHostTest {
    @Test
    fun `parses https public origin`() {
        assertEquals("chat.iaminpain.top" to "https", publicOriginHost("https://chat.iaminpain.top"))
    }

    @Test
    fun `parses http localhost origin with port`() {
        assertEquals("localhost" to "http", publicOriginHost("http://localhost:8080"))
    }

    @Test
    fun `rejects non-http schemes, user info, and non-origin paths`() {
        assertNull(publicOriginHost("ftp://chat.example.test"))
        assertNull(publicOriginHost("https://user@chat.example.test"))
        assertNull(publicOriginHost("https://chat.example.test/path"))
        assertNull(publicOriginHost("not a url"))
    }
}
