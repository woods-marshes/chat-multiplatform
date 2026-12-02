package com.github.woodsmarshes.chat.core.network.di

internal actual fun platformDeviceName(): String =
    android.os.Build.MODEL
        .takeIf(String::isNotBlank)
        ?.take(100) ?: "Android"
