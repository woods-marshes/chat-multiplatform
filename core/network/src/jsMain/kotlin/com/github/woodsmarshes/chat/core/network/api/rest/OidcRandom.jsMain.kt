package com.github.woodsmarshes.chat.core.network.api.rest

private fun secureByte(): Int = js("globalThis.crypto.getRandomValues(new Uint8Array(1))[0]")

internal actual fun secureOidcRandom(): ByteArray = ByteArray(32) { secureByte().toByte() }
