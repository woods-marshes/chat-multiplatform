package com.github.woodsmarshes.chat.core.network.di

import android.os.Build
import android.provider.Settings
import com.github.woodsmarshes.chat.core.common.di.AndroidContext
import com.github.woodsmarshes.chat.core.common.di.PlatformContext

internal actual fun platformDeviceIdentity(platformContext: PlatformContext): DeviceIdentity {
    val model = Build.MODEL.orEmpty().trim()
    val manufacturer = Build.MANUFACTURER.orEmpty().trim()
    val deviceModel =
        when {
            model.isNotBlank() &&
                manufacturer.isNotBlank() &&
                !model.startsWith(manufacturer, ignoreCase = true) -> "$manufacturer $model"

            model.isNotBlank() -> model

            manufacturer.isNotBlank() -> manufacturer

            else -> null
        }
    val displayName = deviceModel?.let { "Android · $it" } ?: "Android"
    val androidId =
        (platformContext as? AndroidContext)
            ?.context
            ?.contentResolver
            ?.let { resolver ->
                runCatching { Settings.Secure.getString(resolver, Settings.Secure.ANDROID_ID) }.getOrNull()
            }?.trim()
            ?.takeIf { it.isNotEmpty() && it != "9774d56d682e549c" }
    return DeviceIdentity(
        deviceName = displayName.take(100),
        deviceId = androidId?.let { hashDeviceIdentifier("android|$it") },
    )
}
