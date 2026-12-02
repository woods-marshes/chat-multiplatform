package com.github.woodsmarshes.chat.core.network.di

internal actual fun platformDeviceName(): String =
    System
        .getProperty("os.name")
        ?.takeIf(String::isNotBlank)
        ?.let { "Desktop · $it" }
        ?.take(100) ?: "Desktop"
