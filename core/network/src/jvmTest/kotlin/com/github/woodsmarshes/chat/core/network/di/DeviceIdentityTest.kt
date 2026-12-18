package com.github.woodsmarshes.chat.core.network.di

import com.github.woodsmarshes.chat.core.common.di.DesktopContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class DeviceIdentityTest {
    @Test
    fun hashIsStableLowercaseHex() {
        val first = hashDeviceIdentifier("android|test")
        val second = hashDeviceIdentifier("android|test")
        assertEquals(first, second)
        assertEquals(64, first.length)
        assertTrue(first.all { it in '0'..'9' || it in 'a'..'f' })
    }

    @Test
    fun webDeviceDescriptionUsesBrowserAndPlatformFromUserAgent() {
        assertEquals(
            "Web · Chrome · Windows",
            describeWebDevice(
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/150.0.0.0 Safari/537.36",
            ),
        )
        assertEquals(
            "Web · Edge · Windows",
            describeWebDevice(
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/150.0.0.0 Safari/537.36 Edg/150.0",
            ),
        )
        assertEquals(
            "Web · Safari · iOS",
            describeWebDevice(
                "Mozilla/5.0 (iPhone; CPU iPhone OS 19_0 like Mac OS X) AppleWebKit/605.1.15 " +
                    "(KHTML, like Gecko) Version/19.0 Mobile/15E148 Safari/604.1",
            ),
        )
        assertEquals(
            "Web · Firefox · Linux",
            describeWebDevice("Mozilla/5.0 (X11; Linux x86_64; rv:149.0) Gecko/20100101 Firefox/149.0"),
        )
        assertEquals("Web", describeWebDevice(""))
    }

    @Test
    fun desktopIdentityProvidesBoundedDisplayNameAndOpaqueId() {
        val identity = platformDeviceIdentity(DesktopContext())
        val name = assertNotNull(identity.deviceName)
        assertTrue(name.isNotBlank())
        assertTrue(name.length <= 100)
        val id = assertNotNull(identity.deviceId)
        assertEquals(64, id.length)
        assertTrue(id.all { it in '0'..'9' || it in 'a'..'f' })
    }
}
