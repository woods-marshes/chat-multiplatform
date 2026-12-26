package com.github.woodsmarshes.chat.core.yjs

import kotlin.time.TimeSource

public const val AWARENESS_OUTDATED_TIMEOUT_MILLIS: Long = 30_000L

/** Source-compatible name used by `y-protocols/awareness`. */
@Suppress("ktlint:standard:property-naming")
public const val OUTDATED_TIMEOUT: Long = AWARENESS_OUTDATED_TIMEOUT_MILLIS

private const val MAX_SAFE_JAVASCRIPT_INTEGER: Long = 9_007_199_254_740_991L

private val awarenessClockOrigin = TimeSource.Monotonic.markNow()

/** Wall-clock input for awareness freshness checks. Common code uses a monotonic millisecond clock. */
public fun interface AwarenessClock {
    public fun nowMillis(): Long

    public companion object {
        public val MONOTONIC: AwarenessClock = AwarenessClock { awarenessClockOrigin.elapsedNow().inWholeMilliseconds }
    }
}

/** Typed event origin. Provider-specific origins can implement this interface. */
public interface AwarenessOrigin {
    public data object Local : AwarenessOrigin

    public data object Timeout : AwarenessOrigin
}

/** Immutable JSON-object state carried by the Awareness protocol. */
public class AwarenessState(
    fields: Map<String, YValue> = emptyMap(),
) {
    public val fields: Map<String, YValue> =
        LinkedHashMap(
            fields.mapValues { (key, value) -> copyJsonValue(value, key) },
        )

    public constructor(vararg fields: Pair<String, YValue>) : this(linkedMapOf(*fields))

    public operator fun get(field: String): YValue? = fields[field]

    public fun withField(
        field: String,
        value: YValue,
    ): AwarenessState = AwarenessState(LinkedHashMap(fields).also { next -> next[field] = value })

    public fun withoutField(field: String): AwarenessState = AwarenessState(LinkedHashMap(fields).also { next -> next.remove(field) })

    public fun toMap(): Map<String, YValue> = fields

    public fun toJSON(): Map<String, Any?> = fields.mapValues { (_, value) -> value.toAny() }

    override fun equals(other: Any?): Boolean = other is AwarenessState && fields == other.fields

    override fun hashCode(): Int = fields.hashCode()

    override fun toString(): String = "AwarenessState(fields=$fields)"

    public companion object {
        public val EMPTY: AwarenessState = AwarenessState()
    }
}

public data class AwarenessClientMeta(
    val clock: Long,
    val lastUpdatedMillis: Long,
) {
    init {
        require(clock in 0..MAX_SAFE_JAVASCRIPT_INTEGER) { "awareness clock is outside the JavaScript safe range" }
    }
}

public data class AwarenessClientChanges(
    val added: List<Long> = emptyList(),
    val updated: List<Long> = emptyList(),
    val removed: List<Long> = emptyList(),
) {
    public val isEmpty: Boolean get() = added.isEmpty() && updated.isEmpty() && removed.isEmpty()
}

public data class AwarenessEvent(
    val changes: AwarenessClientChanges,
    val origin: AwarenessOrigin,
)

/**
 * Kotlin Multiplatform implementation of the `y-protocols/awareness` wire protocol.
 *
 * Awareness carries ephemeral presence data such as cursors and online status. Its update bytes
 * match `y-protocols` 1.0.x. Heartbeat scheduling, outdated-client expiry, and concurrent access
 * control are the caller's responsibility; use [removeStates] when a client times out.
 */
public class Awareness(
    public val doc: YDoc,
    public val clock: AwarenessClock = AwarenessClock.MONOTONIC,
) : AutoCloseable {
    public val clientId: Long = doc.clientId.also(::requireSafeClientId)
    public val clientID: Long get() = clientId

    private val statesByClient = linkedMapOf<Long, AwarenessState>()
    private val metaByClient = linkedMapOf<Long, AwarenessClientMeta>()
    private val changeListeners = mutableListOf<(AwarenessEvent) -> Unit>()
    private val updateListeners = mutableListOf<(AwarenessEvent) -> Unit>()
    private val destroyListeners = mutableListOf<(Awareness) -> Unit>()
    private val docDestroySubscription: Subscription
    private var destroying = false
    private var destroyed = false

    init {
        require(!doc.isDestroyed) { "cannot create Awareness for a destroyed YDoc" }
        docDestroySubscription = doc.onDoc("destroy") { destroy(closeDocSubscription = false) }
        setLocalState(AwarenessState.EMPTY)
    }

    public fun getLocalState(): AwarenessState? = statesByClient[clientId]

    public fun getStates(): Map<Long, AwarenessState> = LinkedHashMap(statesByClient)

    public fun getMeta(): Map<Long, AwarenessClientMeta> = LinkedHashMap(metaByClient)

    public fun setLocalState(state: AwarenessState?) {
        emit(setLocalStateLocked(state, AwarenessOrigin.Local))
    }

    public fun setLocalStateField(
        field: String,
        value: YValue,
    ) {
        updateLocalFields { it.withField(field, value) }
    }

    public fun removeLocalStateField(field: String) {
        updateLocalFields { it.withoutField(field) }
    }

    private inline fun updateLocalFields(transform: (AwarenessState) -> AwarenessState) {
        check(!destroyed) { "Awareness is destroyed" }
        val current = statesByClient[clientId] ?: return
        emit(setLocalStateWhileOpen(transform(current), AwarenessOrigin.Local))
    }

    public fun onChange(listener: (AwarenessEvent) -> Unit): Subscription = addListener(changeListeners, listener)

    public fun onUpdate(listener: (AwarenessEvent) -> Unit): Subscription = addListener(updateListeners, listener)

    public fun onDestroy(listener: (Awareness) -> Unit): Subscription {
        check(!destroyed) { "Awareness is destroyed" }
        destroyListeners.add(listener)
        return Subscription { destroyListeners.remove(listener) }
    }

    public fun encodeUpdate(clients: Collection<Long>? = null): ByteArray = encodeAwarenessUpdate(this, clients)

    public fun applyUpdate(
        update: ByteArray,
        origin: AwarenessOrigin,
    ) {
        applyAwarenessUpdate(this, update, origin)
    }

    public fun removeStates(
        clients: Collection<Long>,
        origin: AwarenessOrigin,
    ) {
        removeAwarenessStates(this, clients, origin)
    }

    override fun close() {
        destroy(closeDocSubscription = true)
    }

    public fun destroy() {
        close()
    }

    internal fun snapshotEntries(clients: Collection<Long>?): List<AwarenessWireEntry> =
        (clients?.toList() ?: statesByClient.keys.toList()).map { id ->
            requireSafeClientId(id)
            val meta = checkNotNull(metaByClient[id]) { "missing awareness metadata for client $id" }
            AwarenessWireEntry(id, meta.clock, statesByClient[id])
        }

    internal fun applyEntries(
        entries: List<AwarenessWireEntry>,
        origin: AwarenessOrigin,
    ) {
        check(!destroyed) { "Awareness is destroyed" }
        val timestamp = clock.nowMillis()
        val added = mutableListOf<Long>()
        val updated = mutableListOf<Long>()
        val changedUpdated = mutableListOf<Long>()
        val removed = mutableListOf<Long>()
        entries.forEach { entry ->
            val clientMeta = metaByClient[entry.clientId]
            val previousState = statesByClient[entry.clientId]
            val currentClock = clientMeta?.clock ?: 0L
            if (
                currentClock < entry.clock ||
                (currentClock == entry.clock && entry.state == null && entry.clientId in statesByClient)
            ) {
                var appliedClock = entry.clock
                if (entry.state == null) {
                    if (entry.clientId == clientId && statesByClient[clientId] != null) {
                        appliedClock = incrementClock(appliedClock)
                    } else {
                        statesByClient.remove(entry.clientId)
                    }
                } else {
                    statesByClient[entry.clientId] = entry.state
                }
                metaByClient[entry.clientId] = AwarenessClientMeta(appliedClock, timestamp)
                when {
                    clientMeta == null && entry.state != null -> {
                        added.add(entry.clientId)
                    }

                    clientMeta != null && entry.state == null -> {
                        removed.add(entry.clientId)
                    }

                    entry.state != null -> {
                        if (entry.state != previousState) changedUpdated.add(entry.clientId)
                        updated.add(entry.clientId)
                    }
                }
            }
        }
        val change = AwarenessClientChanges(added, changedUpdated, removed)
        val update = AwarenessClientChanges(added, updated, removed)
        emit(
            PendingEvents(
                change = change.takeUnless(AwarenessClientChanges::isEmpty)?.let { AwarenessEvent(it, origin) },
                update = update.takeUnless(AwarenessClientChanges::isEmpty)?.let { AwarenessEvent(it, origin) },
            ),
        )
    }

    private fun setLocalStateLocked(
        state: AwarenessState?,
        origin: AwarenessOrigin,
    ): PendingEvents {
        check(!destroyed) { "Awareness is destroyed" }
        return setLocalStateWhileOpen(state, origin)
    }

    private fun setLocalStateWhileOpen(
        state: AwarenessState?,
        origin: AwarenessOrigin,
    ): PendingEvents {
        val previousMeta = metaByClient[clientId]
        val clock = previousMeta?.clock?.let(::incrementClock) ?: 0L
        val previousState = statesByClient[clientId]
        if (state == null) statesByClient.remove(clientId) else statesByClient[clientId] = state
        metaByClient[clientId] = AwarenessClientMeta(clock, this.clock.nowMillis())
        val changes =
            when {
                state == null -> AwarenessClientChanges(removed = listOf(clientId))
                previousState == null -> AwarenessClientChanges(added = listOf(clientId))
                state != previousState -> AwarenessClientChanges(updated = listOf(clientId))
                else -> AwarenessClientChanges()
            }
        val update =
            when {
                state == null -> AwarenessClientChanges(removed = listOf(clientId))
                previousState == null -> AwarenessClientChanges(added = listOf(clientId))
                else -> AwarenessClientChanges(updated = listOf(clientId))
            }
        return PendingEvents(
            change = changes.takeUnless(AwarenessClientChanges::isEmpty)?.let { AwarenessEvent(it, origin) },
            update = AwarenessEvent(update, origin),
        )
    }

    private fun removeStatesLocked(
        clients: Collection<Long>,
        origin: AwarenessOrigin,
    ): PendingEvents {
        check(!destroyed) { "Awareness is destroyed" }
        val removed = mutableListOf<Long>()
        clients.forEach { id ->
            requireSafeClientId(id)
            if (statesByClient.remove(id) != null) {
                if (id == clientId) {
                    val current = checkNotNull(metaByClient[id]) { "local awareness metadata is missing" }
                    metaByClient[id] = AwarenessClientMeta(incrementClock(current.clock), clock.nowMillis())
                }
                removed.add(id)
            }
        }
        val changes = AwarenessClientChanges(removed = removed)
        val event = changes.takeUnless(AwarenessClientChanges::isEmpty)?.let { AwarenessEvent(it, origin) }
        return PendingEvents(change = event, update = event)
    }

    private fun <T> addListener(
        listeners: MutableList<(T) -> Unit>,
        listener: (T) -> Unit,
    ): Subscription {
        check(!destroyed) { "Awareness is destroyed" }
        listeners.add(listener)
        return Subscription { listeners.remove(listener) }
    }

    private fun emit(pending: PendingEvents) {
        pending.change?.let { event ->
            callAllYksCallbacks(changeListeners.toList()) { listener -> listener(event) }
        }
        pending.update?.let { event ->
            callAllYksCallbacks(updateListeners.toList()) { listener -> listener(event) }
        }
    }

    private fun destroy(closeDocSubscription: Boolean) {
        if (destroyed || destroying) return
        destroying = true
        try {
            callAllYksCallbacks(destroyListeners.toList()) { listener -> listener(this) }
            emit(setLocalStateLocked(null, AwarenessOrigin.Local))
        } finally {
            destroyed = true
            destroying = false
            changeListeners.clear()
            updateListeners.clear()
            destroyListeners.clear()
            if (closeDocSubscription) docDestroySubscription.close()
        }
    }

    internal fun removeStatesInternal(
        clients: Collection<Long>,
        origin: AwarenessOrigin,
    ) {
        emit(removeStatesLocked(clients, origin))
    }
}

public fun encodeAwarenessUpdate(
    awareness: Awareness,
    clients: Collection<Long>? = null,
    states: Map<Long, AwarenessState>? = null,
): ByteArray {
    val entries = awareness.snapshotEntries(clients)
    val encoder = BinaryEncoder()
    encoder.writeVarUInt(entries.size.toLong())
    entries.forEach { entry ->
        encoder.writeVarUInt(entry.clientId)
        encoder.writeVarUInt(entry.clock)
        encoder.writeString(encodeAwarenessState(if (states == null) entry.state else states[entry.clientId]))
    }
    return encoder.toByteArray()
}

public fun applyAwarenessUpdate(
    awareness: Awareness,
    update: ByteArray,
    origin: AwarenessOrigin,
) {
    awareness.applyEntries(decodeAwarenessEntries(update), origin)
}

public fun removeAwarenessStates(
    awareness: Awareness,
    clients: Collection<Long>,
    origin: AwarenessOrigin,
) {
    awareness.removeStatesInternal(clients, origin)
}

public fun modifyAwarenessUpdate(
    update: ByteArray,
    modify: (AwarenessState?) -> AwarenessState?,
): ByteArray {
    val entries = decodeAwarenessEntries(update)
    val encoder = BinaryEncoder()
    encoder.writeVarUInt(entries.size.toLong())
    entries.forEach { entry ->
        encoder.writeVarUInt(entry.clientId)
        encoder.writeVarUInt(entry.clock)
        encoder.writeString(encodeAwarenessState(modify(entry.state)))
    }
    return encoder.toByteArray()
}

/** Decoded awareness entry retained for protocol inspection. */
public data class AwarenessWireEntry(
    val clientId: Long,
    val clock: Long,
    val state: AwarenessState?,
)

private data class PendingEvents(
    val change: AwarenessEvent?,
    val update: AwarenessEvent?,
)

/** Decodes an awareness update without applying it to a document. */
public fun decodeAwarenessUpdate(update: ByteArray): List<AwarenessWireEntry> = decodeAwarenessEntries(update)

private fun decodeAwarenessEntries(update: ByteArray): List<AwarenessWireEntry> =
    decodeBoundary("Yjs awareness update") {
        val decoder = BinaryDecoder(update)
        val count = decoder.readVarUInt().toDecodedCount("awareness client count", update.size)
        buildDecodedList(count) {
            val clientId = decoder.readVarUInt().also(::requireSafeClientId)
            val clock = decoder.readVarUInt().also(::requireSafeClock)
            AwarenessWireEntry(clientId, clock, decodeAwarenessState(decoder.readString()))
        }.also {
            check(!decoder.hasRemaining()) { "awareness update has trailing bytes" }
        }
    }

private fun encodeAwarenessState(state: AwarenessState?): String = toJsonLiteral(state?.toJSON())

private fun decodeAwarenessState(encoded: String): AwarenessState? {
    val decoded = parseJsonLiteral(encoded) ?: return null
    check(decoded is Map<*, *>) { "awareness state must be a JSON object or null" }
    return AwarenessState(
        decoded.entries.associate { (key, value) ->
            check(key is String) { "awareness state keys must be strings" }
            key to YValue.from(value)
        },
    )
}

private fun copyJsonValue(
    value: YValue,
    path: String,
): YValue =
    when (value) {
        YValue.Null -> {
            YValue.Null
        }

        is YValue.Bool -> {
            value
        }

        is YValue.LongNumber -> {
            value.also {
                require(it.value in -MAX_SAFE_JAVASCRIPT_INTEGER..MAX_SAFE_JAVASCRIPT_INTEGER) {
                    "awareness JSON integer at '$path' is outside the JavaScript safe range"
                }
            }
        }

        is YValue.DoubleNumber -> {
            value.also {
                require(it.value.isFinite()) { "awareness JSON number at '$path' must be finite" }
            }
        }

        is YValue.StringValue -> {
            value
        }

        is YValue.ListValue -> {
            YValue.ListValue(
                value.value.mapIndexed { index, nested ->
                    copyJsonValue(nested, "$path[$index]")
                },
            )
        }

        is YValue.MapValue -> {
            YValue.MapValue(
                LinkedHashMap(
                    value.value.mapValues { (key, nested) ->
                        copyJsonValue(nested, "$path.$key")
                    },
                ),
            )
        }

        YValue.Undefined,
        is YValue.BigIntNumber,
        is YValue.BinaryValue,
        is YValue.SubdocRef,
        is YValue.TypeRef,
        -> {
            throw IllegalArgumentException("awareness field '$path' is not JSON-compatible")
        }
    }

private fun requireSafeClientId(clientId: Long) {
    require(clientId in 0..MAX_SAFE_JAVASCRIPT_INTEGER) {
        "awareness client id is outside the JavaScript safe range: $clientId"
    }
}

private fun requireSafeClock(clock: Long) {
    require(clock in 0..MAX_SAFE_JAVASCRIPT_INTEGER) {
        "awareness clock is outside the JavaScript safe range: $clock"
    }
}

private fun incrementClock(clock: Long): Long = (clock + 1).also(::requireSafeClock)
