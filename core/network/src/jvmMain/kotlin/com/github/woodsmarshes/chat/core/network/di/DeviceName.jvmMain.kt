package com.github.woodsmarshes.chat.core.network.di

import com.github.woodsmarshes.chat.core.common.di.PlatformContext
import dev.nucleusframework.systeminfo.SystemInfo
import dev.nucleusframework.systeminfo.model.ProductInfo
import java.net.InetAddress

private val PlaceholderHardwareValues =
    setOf(
        "to be filled by o.e.m.",
        "default string",
        "system product name",
        "system manufacturer",
        "not specified",
        "not applicable",
        "none",
        "unknown",
        "n/a",
        "oem",
        "00000000-0000-0000-0000-000000000000",
    )

internal actual fun platformDeviceIdentity(platformContext: PlatformContext): DeviceIdentity {
    val available = runCatching { SystemInfo.isAvailable() }.getOrDefault(false)
    val osInfo = if (available) runCatching { SystemInfo.osInfo() }.getOrNull() else null
    val product = if (available) runCatching { SystemInfo.product() }.getOrNull() else null

    val fallbackOs = System.getProperty("os.name")?.trim().orEmpty()
    val osLabel =
        osInfo?.longOsVersion.meaningful()
            ?: osInfo?.osVersion.meaningful()
            ?: osInfo?.name.meaningful()
            ?: fallbackOs.ifBlank { "Desktop" }
    val hostName = osInfo?.hostName.meaningful() ?: fallbackHostName()
    val productLabel = describeProduct(product)
    val displayName =
        listOfNotNull(osLabel, productLabel, hostName)
            .distinctBy { it.lowercase() }
            .joinToString(" · ")
            .take(100)

    val productUuid = product?.uuid.meaningful()
    val productSerial = product?.serialNumber.meaningful()
    val seed =
        when {
            productUuid != null -> {
                "desktop|uuid=$productUuid"
            }

            productSerial != null -> {
                "desktop|serial=$productSerial"
            }

            hostName != null -> {
                "desktop|host=${hostName.lowercase()}|os=$fallbackOs|arch=${osInfo?.cpuArch.orEmpty()}"
            }

            else -> {
                null
            }
        }
    return DeviceIdentity(
        deviceName = displayName,
        deviceId = seed?.let(::hashDeviceIdentifier),
    )
}

private fun describeProduct(product: ProductInfo?): String? {
    val vendor = product?.vendorName.meaningful()
    val name = product?.name.meaningful()
    val version = product?.version.meaningful()
    return when {
        vendor != null && name != null && !name.contains(vendor, ignoreCase = true) -> "$vendor $name"
        name != null -> name
        vendor != null -> vendor
        version != null -> version
        else -> null
    }
}

private fun fallbackHostName(): String? =
    System.getenv("COMPUTERNAME").meaningful()
        ?: System.getenv("HOSTNAME").meaningful()
        ?: runCatching { InetAddress.getLocalHost().hostName }.getOrNull().meaningful()

private fun String?.meaningful(): String? = this?.trim()?.takeIf { it.isNotEmpty() && it.lowercase() !in PlaceholderHardwareValues }
