package com.github.woodsmarshes.chat.core.yjs

/** Sync message type tags from `y-protocols/sync`. */
public const val SYNC_MESSAGE_STEP_1: Int = 0
public const val SYNC_MESSAGE_STEP_2: Int = 1
public const val SYNC_MESSAGE_UPDATE: Int = 2

/** A decoded `y-protocols/sync` message. */
public sealed interface SyncMessage {
    public data class Step1(
        val stateVector: ByteArray,
    ) : SyncMessage {
        override fun equals(other: Any?): Boolean = other is Step1 && stateVector.contentEquals(other.stateVector)

        override fun hashCode(): Int = stateVector.contentHashCode()
    }

    public data class Step2(
        val update: ByteArray,
    ) : SyncMessage {
        override fun equals(other: Any?): Boolean = other is Step2 && update.contentEquals(other.update)

        override fun hashCode(): Int = update.contentHashCode()
    }

    public data class Update(
        val update: ByteArray,
    ) : SyncMessage {
        override fun equals(other: Any?): Boolean = other is Update && update.contentEquals(other.update)

        override fun hashCode(): Int = update.contentHashCode()
    }
}

/** Encodes a `y-protocols/sync` SyncStep1 message carrying [stateVector] (or the document's state vector). */
public fun encodeSyncStep1(stateVector: ByteArray): ByteArray {
    val encoder = BinaryEncoder()
    encoder.writeVarUInt(SYNC_MESSAGE_STEP_1.toLong())
    encoder.writeBytes(stateVector)
    return encoder.toByteArray()
}

public fun encodeSyncStep1(doc: YDoc): ByteArray = encodeSyncStep1(doc.encodeStateVector())

/** Encodes a `y-protocols/sync` SyncStep2 message carrying [update]. */
public fun encodeSyncStep2(update: ByteArray): ByteArray {
    val encoder = BinaryEncoder()
    encoder.writeVarUInt(SYNC_MESSAGE_STEP_2.toLong())
    encoder.writeBytes(update)
    return encoder.toByteArray()
}

/** Encodes a SyncStep2 reply containing all state missing from [stateVector]. */
public fun encodeSyncStep2(
    doc: YDoc,
    stateVector: ByteArray = ByteArray(0),
): ByteArray = encodeSyncStep2(encodeStateAsUpdate(doc, stateVector))

/** Encodes a `y-protocols/sync` Update message carrying [update]. */
public fun encodeSyncUpdate(update: ByteArray): ByteArray {
    val encoder = BinaryEncoder()
    encoder.writeVarUInt(SYNC_MESSAGE_UPDATE.toLong())
    encoder.writeBytes(update)
    return encoder.toByteArray()
}

/** Decodes one `y-protocols/sync` message. */
public fun decodeSyncMessage(message: ByteArray): SyncMessage =
    decodeBoundary("Yjs sync message") {
        val decoder = BinaryDecoder(message)
        val type = decoder.readVarUInt()
        val payload = decoder.readBytes()
        check(!decoder.hasRemaining()) { "sync message has trailing bytes" }
        when (type) {
            SYNC_MESSAGE_STEP_1.toLong() -> SyncMessage.Step1(payload)
            SYNC_MESSAGE_STEP_2.toLong() -> SyncMessage.Step2(payload)
            SYNC_MESSAGE_UPDATE.toLong() -> SyncMessage.Update(payload)
            else -> error("unknown sync message type: $type")
        }
    }

/**
 * Applies one `y-protocols/sync` message to [doc] and returns the reply message when one is
 * required: a SyncStep1 produces a SyncStep2 reply; SyncStep2 and Update are applied and return null.
 */
public fun handleSyncMessage(
    doc: YDoc,
    message: ByteArray,
    origin: Any? = null,
): ByteArray? =
    when (val decoded = decodeSyncMessage(message)) {
        is SyncMessage.Step1 -> {
            encodeSyncStep2(doc, decoded.stateVector)
        }

        is SyncMessage.Step2 -> {
            applyUpdate(doc, decoded.update, origin)
            null
        }

        is SyncMessage.Update -> {
            applyUpdate(doc, decoded.update, origin)
            null
        }
    }

/** Outer message type tags used by the Hocuspocus WebSocket protocol. */
public object HocuspocusMessageType {
    public const val SYNC: Int = 0
    public const val AWARENESS: Int = 1
    public const val AUTH: Int = 2
    public const val QUERY_AWARENESS: Int = 3
    public const val SYNC_REPLY: Int = 4
    public const val STATELESS: Int = 5
    public const val BROADCAST_STATELESS: Int = 6
    public const val CLOSE: Int = 7
    public const val SYNC_STATUS: Int = 8
}

/** Inner authentication message tags used by the Hocuspocus protocol. */
public object HocuspocusAuthType {
    public const val TOKEN: Int = 0
    public const val PERMISSION_DENIED: Int = 1
    public const val AUTHENTICATED: Int = 2
}

/** A decoded Hocuspocus outer protocol message. */
public sealed interface HocuspocusMessage {
    public data class Sync(
        val sync: SyncMessage,
    ) : HocuspocusMessage

    public data class SyncReply(
        val sync: SyncMessage,
    ) : HocuspocusMessage

    public data class Awareness(
        val update: ByteArray,
    ) : HocuspocusMessage {
        override fun equals(other: Any?): Boolean = other is Awareness && update.contentEquals(other.update)

        override fun hashCode(): Int = update.contentHashCode()
    }

    public data object QueryAwareness : HocuspocusMessage

    public data class Auth(
        val authType: Int,
        val payload: String?,
    ) : HocuspocusMessage

    public data class SyncStatus(
        val saved: Boolean,
    ) : HocuspocusMessage

    public data class Stateless(
        val payload: String,
    ) : HocuspocusMessage

    public data class Close(
        val reason: String,
    ) : HocuspocusMessage

    public data class Unknown(
        val type: Int,
    ) : HocuspocusMessage
}

public fun encodeHocuspocusSyncMessage(syncMessage: ByteArray): ByteArray {
    val encoder = BinaryEncoder()
    encoder.writeVarUInt(HocuspocusMessageType.SYNC.toLong())
    encoder.writeBytes(syncMessage)
    return encoder.toByteArray()
}

public fun encodeHocuspocusSyncReplyMessage(syncMessage: ByteArray): ByteArray {
    val encoder = BinaryEncoder()
    encoder.writeVarUInt(HocuspocusMessageType.SYNC_REPLY.toLong())
    encoder.writeBytes(syncMessage)
    return encoder.toByteArray()
}

public fun encodeHocuspocusAwarenessMessage(awarenessUpdate: ByteArray): ByteArray {
    val encoder = BinaryEncoder()
    encoder.writeVarUInt(HocuspocusMessageType.AWARENESS.toLong())
    encoder.writeBytes(awarenessUpdate)
    return encoder.toByteArray()
}

public fun encodeHocuspocusQueryAwarenessMessage(): ByteArray {
    val encoder = BinaryEncoder()
    encoder.writeVarUInt(HocuspocusMessageType.QUERY_AWARENESS.toLong())
    return encoder.toByteArray()
}

public fun encodeHocuspocusAuthTokenMessage(token: String): ByteArray {
    val encoder = BinaryEncoder()
    encoder.writeVarUInt(HocuspocusMessageType.AUTH.toLong())
    encoder.writeVarUInt(HocuspocusAuthType.TOKEN.toLong())
    encoder.writeString(token)
    return encoder.toByteArray()
}

public fun encodeHocuspocusSyncStatusMessage(saved: Boolean): ByteArray {
    val encoder = BinaryEncoder()
    encoder.writeVarUInt(HocuspocusMessageType.SYNC_STATUS.toLong())
    encoder.writeVarUInt(if (saved) 1L else 0L)
    return encoder.toByteArray()
}

/** Decodes one Hocuspocus outer protocol message. */
public fun decodeHocuspocusMessage(message: ByteArray): HocuspocusMessage =
    decodeBoundary("Hocuspocus message") {
        val decoder = BinaryDecoder(message)
        when (val type = decoder.readVarUInt()) {
            HocuspocusMessageType.SYNC.toLong() -> {
                val sync = decodeSyncMessage(decoder.readBytes())
                check(!decoder.hasRemaining()) { "Hocuspocus sync message has trailing bytes" }
                HocuspocusMessage.Sync(sync)
            }

            HocuspocusMessageType.SYNC_REPLY.toLong() -> {
                val sync = decodeSyncMessage(decoder.readBytes())
                check(!decoder.hasRemaining()) { "Hocuspocus sync reply has trailing bytes" }
                HocuspocusMessage.SyncReply(sync)
            }

            HocuspocusMessageType.AWARENESS.toLong() -> {
                val update = decoder.readBytes()
                check(!decoder.hasRemaining()) { "Hocuspocus awareness message has trailing bytes" }
                HocuspocusMessage.Awareness(update)
            }

            HocuspocusMessageType.QUERY_AWARENESS.toLong() -> {
                check(!decoder.hasRemaining()) { "Hocuspocus query-awareness message has trailing bytes" }
                HocuspocusMessage.QueryAwareness
            }

            HocuspocusMessageType.AUTH.toLong() -> {
                val authType = decoder.readVarUInt().toInt()
                val payload = if (decoder.hasRemaining()) decoder.readString() else null
                check(!decoder.hasRemaining()) { "Hocuspocus auth message has trailing bytes" }
                HocuspocusMessage.Auth(authType, payload)
            }

            HocuspocusMessageType.SYNC_STATUS.toLong() -> {
                val saved =
                    when (val value = decoder.readVarUInt()) {
                        0L -> false
                        1L -> true
                        else -> error("invalid Hocuspocus sync status: $value")
                    }
                check(!decoder.hasRemaining()) { "Hocuspocus sync status message has trailing bytes" }
                HocuspocusMessage.SyncStatus(saved)
            }

            HocuspocusMessageType.STATELESS.toLong(),
            HocuspocusMessageType.BROADCAST_STATELESS.toLong(),
            -> {
                val payload = decoder.readString()
                check(!decoder.hasRemaining()) { "Hocuspocus stateless message has trailing bytes" }
                HocuspocusMessage.Stateless(payload)
            }

            HocuspocusMessageType.CLOSE.toLong() -> {
                val reason = decoder.readString()
                check(!decoder.hasRemaining()) { "Hocuspocus close message has trailing bytes" }
                HocuspocusMessage.Close(reason)
            }

            else -> {
                HocuspocusMessage.Unknown(type.toInt())
            }
        }
    }
