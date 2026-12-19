package com.github.woodsmarshes.chat.core.network.ktor

import com.github.woodsmarshes.chat.core.datastore.ServerConfigStore
import kotlinx.coroutines.test.runTest
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ServerEndpointTest {
    private class FakeStore(
        var value: String? = null,
        var failRead: Boolean = false,
    ) : ServerConfigStore {
        var reads = 0

        override suspend fun currentServerBaseUrl(): String? {
            reads++
            if (failRead) throw IOException("read failed")
            return value
        }
    }

    private fun parse(raw: String): NetworkConfig = parseServerAddress(raw).getOrElse { error("expected '$raw' to parse: ${it.message}") }

    @Test
    fun bareHostDefaultsToTlsOnPort443() {
        assertEquals(NetworkConfig("example.com", 443, useTls = true), parse("example.com"))
    }

    @Test
    fun bareHostWithExplicitPortStillDefaultsToTls() {
        assertEquals(NetworkConfig("example.com", 443, useTls = true), parse("example.com:443"))
        assertEquals(NetworkConfig("192.168.1.5", 9051, useTls = true), parse("192.168.1.5:9051"))
    }

    @Test
    fun explicitSchemeSelectsTheProtocol() {
        assertEquals(NetworkConfig("example.com", 80, useTls = false), parse("http://example.com"))
        assertEquals(NetworkConfig("example.com", 8443, useTls = true), parse("https://example.com:8443"))
        assertEquals(NetworkConfig("127.0.0.1", 9051, useTls = false), parse("http://127.0.0.1:9051/"))
    }

    @Test
    fun surroundingWhitespaceIsTrimmed() {
        assertEquals(NetworkConfig("example.com", 443, useTls = true), parse("  example.com \t"))
    }

    @Test
    fun ipv6RequiresBracketsAndProducesBracketedUrls() {
        val parsed = parse("http://[::1]:9051")
        assertEquals("::1", parsed.host)
        assertEquals(9051, parsed.port)
        assertEquals("http://[::1]:9051", parsed.baseUrl)
        assertEquals("ws://[::1]:9051/ws", parsed.wsUrl)
        assertEquals("wss://[::1]:443/ws", NetworkConfig("::1", 443, useTls = true).wsUrl)
    }

    @Test
    fun unbracketedIpv6IsRejected() {
        assertTrue(parseServerAddress("::1").isFailure)
        assertTrue(parseServerAddress("[::1").isFailure)
    }

    @Test
    fun pathsQueriesFragmentsAndUserInfoAreRejected() {
        assertTrue(parseServerAddress("http://example.com/api").isFailure)
        assertTrue(parseServerAddress("http://example.com/?q=1").isFailure)
        assertTrue(parseServerAddress("http://example.com/#frag").isFailure)
        assertTrue(parseServerAddress("user:pass@example.com").isFailure)
        assertTrue(parseServerAddress("http://example.com//").isFailure)
    }

    @Test
    fun invalidPortsAndSchemesAreRejected() {
        assertTrue(parseServerAddress("example.com:0").isFailure)
        assertTrue(parseServerAddress("example.com:65536").isFailure)
        assertTrue(parseServerAddress("example.com:").isFailure)
        assertTrue(parseServerAddress("ftp://example.com").isFailure)
        assertTrue(parseServerAddress("   ").isFailure)
        assertTrue(parseServerAddress("host:port").isFailure)
    }

    @Test
    fun requiresHost() {
        assertTrue(parseServerAddress("http://").isFailure)
        assertTrue(parseServerAddress("http://:9051").isFailure)
    }

    @Test
    fun serverKeyIsStableAndDistinguishesEndpoints() {
        val a = NetworkConfig("example.com", 9051, useTls = false)
        val b = NetworkConfig("example.com", 9052, useTls = false)
        val c = NetworkConfig("example.com", 9051, useTls = true)

        assertEquals(serverKeyFor(a), serverKeyFor(a.copy()))
        assertTrue(serverKeyFor(a) != serverKeyFor(b))
        assertTrue(serverKeyFor(a) != serverKeyFor(c))
        assertTrue(Regex("^s[0-9a-f]{64}$").matches(serverKeyFor(a)))
    }

    @Test
    fun ensureLoadedAppliesPersistedSelection() =
        runTest {
            val store = FakeStore(value = "https://chat.example.com")
            val provider = ServerEndpointProvider(NetworkConfig.forDevelopment(), store)
            assertFalse(provider.hasSavedSelection.value)

            provider.ensureLoaded()

            assertEquals(NetworkConfig("chat.example.com", 443, useTls = true), provider.current)
            assertEquals("https://chat.example.com:443", provider.current.baseUrl)
            assertTrue(provider.hasSavedSelection.value)
        }

    @Test
    fun ensureLoadedIsIdempotent() =
        runTest {
            val store = FakeStore(value = "https://a.example.com")
            val provider = ServerEndpointProvider(NetworkConfig.forDevelopment(), store)

            provider.ensureLoaded()
            store.value = "https://b.example.com"
            provider.ensureLoaded()

            assertEquals(1, store.reads)
            assertEquals("a.example.com", provider.current.host)
        }

    @Test
    fun ensureLoadedKeepsSeedWhenStoreIsEmptyCorruptOrFailing() =
        runTest {
            val seed = NetworkConfig.forDevelopment()

            val empty = ServerEndpointProvider(seed, FakeStore(value = null))
            empty.ensureLoaded()
            assertEquals(seed, empty.current)

            val corrupt = ServerEndpointProvider(seed, FakeStore(value = "not a host:port:extra"))
            corrupt.ensureLoaded()
            assertEquals(seed, corrupt.current)

            val failing = ServerEndpointProvider(seed, FakeStore(failRead = true))
            failing.ensureLoaded()
            assertEquals(seed, failing.current)
        }

    @Test
    fun hostIsNormalizedToLowercase() {
        assertEquals(NetworkConfig("example.com", 443, useTls = true), parse("EXAMPLE.com"))
        assertEquals(parse("example.com"), parse("Example.COM:443"))
        assertEquals(serverKeyFor(parse("example.com")), serverKeyFor(NetworkConfig("EXAMPLE.COM", 443, useTls = true)))
    }
}
