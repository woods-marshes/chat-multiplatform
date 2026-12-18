package com.github.woodsmarshes.chat.core.network.di

import com.github.woodsmarshes.chat.core.common.di.PlatformContext
import kotlinx.browser.window
import kotlin.uuid.Uuid

private const val WEB_DEVICE_ID_STORAGE_KEY = "chat-multiplatform.deviceId"

internal actual fun platformDeviceIdentity(platformContext: PlatformContext): DeviceIdentity {
    val userAgent = runCatching { window.navigator.userAgent }.getOrNull().orEmpty()
    val persistentId = loadOrCreateWebDeviceId()
    return if (persistentId != null) {
        DeviceIdentity(
            deviceName = describeWebDevice(userAgent).take(100),
            deviceId = hashDeviceIdentifier("web|$persistentId"),
        )
    } else {
        // Without localStorage, fall back to the legacy name so the server can
        // still replace the previous session by matching the User-Agent.
        DeviceIdentity(
            deviceName = "Web",
            deviceId = null,
        )
    }
}

private fun loadOrCreateWebDeviceId(): String? =
    runCatching {
        val storage = window.localStorage
        storage.getItem(WEB_DEVICE_ID_STORAGE_KEY)?.takeIf(String::isNotBlank)
            ?: Uuid.random().toString().also { storage.setItem(WEB_DEVICE_ID_STORAGE_KEY, it) }
    }.getOrNull()
