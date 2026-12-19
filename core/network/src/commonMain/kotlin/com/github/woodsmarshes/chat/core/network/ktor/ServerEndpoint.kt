package com.github.woodsmarshes.chat.core.network.ktor

import com.github.woodsmarshes.chat.core.datastore.ServerConfigStore
import io.ktor.util.sha256
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Parses a user-entered server address into a [NetworkConfig].
 *
 * Accepted forms:
 *  - `host[:port]` defaults to HTTPS
 *  - `http://host[:port]` / `https://host[:port]` selects the protocol explicitly
 *  - IPv6 hosts must be bracketed: `[::1]` or `[::1]:9051`
 *
 * A single trailing `/` is tolerated; any other path, query, fragment, or
 * userinfo is rejected because `V1` routes are absolute paths and a prefix
 * would produce 404s.
 */
fun parseServerAddress(raw: String): Result<NetworkConfig> =
    runCatching {
        var rest = raw.trim()
        require(rest.isNotEmpty()) { "Server address is empty" }

        var schemeTls: Boolean? = null
        val schemeEnd = rest.indexOf("://")
        if (schemeEnd >= 0) {
            val scheme = rest.substring(0, schemeEnd).lowercase()
            require(scheme == "http" || scheme == "https") {
                "Unsupported scheme '$scheme' (use http or https)"
            }
            schemeTls = scheme == "https"
            rest = rest.substring(schemeEnd + 3)
        }

        require(!rest.contains('?') && !rest.contains('#')) {
            "Server address must not contain query or fragment"
        }
        if (rest.endsWith("/")) rest = rest.dropLast(1)
        require(!rest.contains('/')) { "Server address must not contain a path" }
        require(!rest.contains('@')) { "Server address must not contain userinfo" }

        val host: String
        val explicitPort: Int?
        if (rest.startsWith("[")) {
            val close = rest.indexOf(']')
            require(close > 1) { "Malformed IPv6 address" }
            host = rest.substring(1, close)
            val tail = rest.substring(close + 1)
            explicitPort =
                when {
                    tail.isEmpty() -> null
                    tail.startsWith(":") -> parsePort(tail.substring(1))
                    else -> throw IllegalArgumentException("Unexpected characters after IPv6 address")
                }
        } else {
            require(rest.count { it == ':' } <= 1) { "Malformed server address" }
            val colon = rest.indexOf(':')
            if (colon >= 0) {
                host = rest.substring(0, colon)
                explicitPort = parsePort(rest.substring(colon + 1))
            } else {
                host = rest
                explicitPort = null
            }
        }
        require(isValidHost(host)) { "Invalid host '$host'" }

        val useTls = schemeTls ?: true
        val port = explicitPort ?: if (useTls) 443 else 80
        // Hostnames are case-insensitive; normalizing keeps serverKeyFor (and
        // therefore the per-server database namespace) stable across spellings.
        NetworkConfig(host = host.lowercase(), port = port, useTls = useTls)
    }

private fun parsePort(raw: String): Int {
    val port = raw.toIntOrNull()
    require(port != null && port in 1..65535) { "Invalid port '$raw'" }
    return port
}

private fun isValidHost(host: String): Boolean =
    host.isNotEmpty() &&
        host.none {
            it.isWhitespace() || it == '/' || it == '\\' || it.isISOControl() || it == '?' || it == '#' || it == '@' || it == '[' ||
                it == ']'
        }

/** Stable fingerprint for the per-server, per-user database file. */
fun serverKeyFor(config: NetworkConfig): String = "s" + sha256(config.baseUrl.lowercase().encodeToByteArray()).toHexString()

/** Holds the last committed endpoint for UI and unauthenticated requests. */
class ServerEndpointProvider(
    private val seed: NetworkConfig,
    private val serverConfigDataSource: ServerConfigStore,
) {
    private val mutex = Mutex()
    private var loaded = false

    private val _config = MutableStateFlow(seed)
    val config: StateFlow<NetworkConfig> = _config.asStateFlow()
    val current: NetworkConfig get() = config.value
    val currentServerKey: String get() = serverKeyFor(current)

    private val _hasSavedSelection = MutableStateFlow(false)
    val hasSavedSelection: StateFlow<Boolean> = _hasSavedSelection.asStateFlow()

    suspend fun ensureLoaded() {
        mutex.withLock {
            if (loaded) return
            val stored =
                try {
                    serverConfigDataSource.currentServerBaseUrl()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    currentCoroutineContext().ensureActive()
                    null
                }
            stored?.let { parseServerAddress(it).getOrNull() }?.let(::applyCommitted)
            loaded = true
        }
    }

    fun applyCommitted(endpoint: NetworkConfig) {
        _hasSavedSelection.value = true
        _config.value = endpoint
    }
}
