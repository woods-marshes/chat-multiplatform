package com.github.woodsmarshes.chat.core.ui.components.avatar

import kotlin.test.Test
import kotlin.test.assertEquals

class UserAvatarInitialsTest {
    @Test
    fun keepsWholeSurrogatePairs() {
        assertEquals("😀A", avatarInitials("😀Alice"))
        assertEquals("😀𠮷", avatarInitials("😀𠮷Alice"))
    }

    @Test
    fun handlesShortAndBlankNames() {
        assertEquals("A", avatarInitials("a"))
        assertEquals("AL", avatarInitials("alice"))
        assertEquals("AL", avatarInitials("  alice  "))
        assertEquals("?", avatarInitials("   "))
        assertEquals("?", avatarInitials(null))
    }
}
