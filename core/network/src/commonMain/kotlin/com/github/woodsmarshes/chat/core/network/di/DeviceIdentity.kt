package com.github.woodsmarshes.chat.core.network.di

import com.github.woodsmarshes.chat.core.common.di.PlatformContext
import io.ktor.util.sha256

/** Client identity sent during authentication so sessions can be grouped by physical device. */
data class DeviceIdentity(
    val deviceName: String?,
    val deviceId: String?,
)

internal expect fun platformDeviceIdentity(platformContext: PlatformContext): DeviceIdentity

/** Hashes a platform identifier so raw hardware or OS identifiers never leave the device. */
internal fun hashDeviceIdentifier(raw: String): String =
    sha256(raw.encodeToByteArray()).joinToString("") { byte ->
        (byte.toInt() and 0xFF).toString(16).padStart(2, '0')
    }

internal fun describeWebDevice(userAgent: String): String {
    val browser =
        when {
            userAgent.contains("Edg/", true) ||
                userAgent.contains("EdgA/", true) ||
                userAgent.contains("EdgiOS/", true) -> "Edge"

            userAgent.contains("OPR/", true) || userAgent.contains("Opera", true) -> "Opera"

            userAgent.contains("Firefox/", true) || userAgent.contains("FxiOS/", true) -> "Firefox"

            userAgent.contains("Chrome/", true) || userAgent.contains("CriOS/", true) -> "Chrome"

            userAgent.contains("Safari/", true) -> "Safari"

            else -> null
        }
    val platform =
        when {
            userAgent.contains("Windows", true) -> "Windows"

            userAgent.contains("Android", true) -> "Android"

            userAgent.contains("iPhone", true) ||
                userAgent.contains("iPad", true) ||
                userAgent.contains("iPod", true) -> "iOS"

            userAgent.contains("CrOS", true) -> "ChromeOS"

            userAgent.contains("Mac OS X", true) || userAgent.contains("Macintosh", true) -> "macOS"

            userAgent.contains("Linux", true) -> "Linux"

            else -> null
        }
    return listOfNotNull("Web", browser, platform).joinToString(" · ")
}
