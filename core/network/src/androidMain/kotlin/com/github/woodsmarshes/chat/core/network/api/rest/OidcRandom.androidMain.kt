package com.github.woodsmarshes.chat.core.network.api.rest

import java.security.SecureRandom

internal actual fun secureOidcRandom(): ByteArray = ByteArray(32).also(SecureRandom()::nextBytes)
