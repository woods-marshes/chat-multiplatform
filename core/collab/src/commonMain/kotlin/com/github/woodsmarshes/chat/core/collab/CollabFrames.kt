package com.github.woodsmarshes.chat.core.collab

import com.github.woodsmarshes.chat.core.yjs.BinaryEncoder
import com.github.woodsmarshes.chat.core.yjs.HocuspocusAuthType
import com.github.woodsmarshes.chat.core.yjs.HocuspocusMessage
import com.github.woodsmarshes.chat.core.yjs.HocuspocusMessageType
import com.github.woodsmarshes.chat.core.yjs.SyncMessage
import com.github.woodsmarshes.chat.core.yjs.YDoc
import com.github.woodsmarshes.chat.core.yjs.decodeSyncMessage
import com.github.woodsmarshes.chat.core.yjs.encodeHocuspocusAuthTokenMessage
import com.github.woodsmarshes.chat.core.yjs.encodeHocuspocusAwarenessMessage
import com.github.woodsmarshes.chat.core.yjs.encodeHocuspocusQueryAwarenessMessage
import com.github.woodsmarshes.chat.core.yjs.encodeStateAsUpdate
import com.github.woodsmarshes.chat.core.yjs.encodeSyncStep1
import com.github.woodsmarshes.chat.core.yjs.encodeSyncStep2
import com.github.woodsmarshes.chat.core.yjs.encodeSyncUpdate

/** A decoded Hocuspocus WebSocket frame with its document address prefix. */
data class DecodedCollabFrame(
    val address: String,
    val message: HocuspocusMessage,
)

/**
 * Encodes and decodes Hocuspocus frames including the leading address varString.
 *
 * Sync and SyncReply frames carry the nested y-protocols sync message directly after the outer type
 * byte (without an extra length prefix), matching `@hocuspocus/provider` and `@hocuspocus/server`.
 */
object CollabFrames {
    /** Maximum frame payload accepted by the parser, matching practical server limits. */
    const val MAX_FRAME_BYTES: Int = 32 * 1024 * 1024

    fun encodeAuthToken(
        address: String,
        token: String,
    ): ByteArray = frame(address, encodeHocuspocusAuthTokenMessage(token))

    fun encodeSyncStep1(
        address: String,
        document: YDoc,
    ): ByteArray = encodeSyncFrame(address, encodeSyncStep1(document))

    fun encodeSyncStep2(
        address: String,
        document: YDoc,
        stateVector: ByteArray,
    ): ByteArray = encodeSyncFrame(address, encodeSyncStep2(encodeStateAsUpdate(document, stateVector)))

    fun encodeSyncStep2Update(
        address: String,
        update: ByteArray,
    ): ByteArray = encodeSyncFrame(address, encodeSyncStep2(update))

    fun encodeSyncUpdate(
        address: String,
        update: ByteArray,
    ): ByteArray = encodeSyncFrame(address, encodeSyncUpdate(update))

    fun encodeAwareness(
        address: String,
        update: ByteArray,
    ): ByteArray = frame(address, encodeHocuspocusAwarenessMessage(update))

    fun encodeQueryAwareness(address: String): ByteArray = frame(address, encodeHocuspocusQueryAwarenessMessage())

    fun encodeStateless(
        address: String,
        payload: String,
    ): ByteArray {
        val encoder = BinaryEncoder()
        encoder.writeString(address)
        encoder.writeVarUInt(HocuspocusMessageType.STATELESS.toLong())
        encoder.writeString(payload)
        return encoder.toByteArray()
    }

    fun decode(frame: ByteArray): DecodedCollabFrame {
        require(frame.size in 2..MAX_FRAME_BYTES) { "Invalid Hocuspocus frame size ${frame.size}" }
        val reader = FrameReader(frame)
        val address = reader.readString()
        val type = reader.readVarUInt().toInt()
        val message: HocuspocusMessage =
            when (type) {
                HocuspocusMessageType.SYNC -> {
                    val inner = reader.readRemainingBytes()
                    HocuspocusMessage.Sync(decodeSyncMessage(inner))
                }

                HocuspocusMessageType.SYNC_REPLY -> {
                    val inner = reader.readRemainingBytes()
                    HocuspocusMessage.SyncReply(decodeSyncMessage(inner))
                }

                HocuspocusMessageType.AWARENESS -> {
                    HocuspocusMessage.Awareness(reader.readByteArray())
                }

                HocuspocusMessageType.QUERY_AWARENESS -> {
                    check(!reader.hasRemaining()) { "Hocuspocus query awareness has trailing bytes" }
                    HocuspocusMessage.QueryAwareness
                }

                HocuspocusMessageType.AUTH -> {
                    val authType = reader.readVarUInt().toInt()
                    val payload = if (reader.hasRemaining()) reader.readString() else null
                    check(!reader.hasRemaining()) { "Hocuspocus auth message has trailing bytes" }
                    HocuspocusMessage.Auth(authType, payload)
                }

                HocuspocusMessageType.SYNC_STATUS -> {
                    val saved = reader.readVarUInt() != 0L
                    check(!reader.hasRemaining()) { "Hocuspocus sync status has trailing bytes" }
                    HocuspocusMessage.SyncStatus(saved)
                }

                HocuspocusMessageType.STATELESS,
                HocuspocusMessageType.BROADCAST_STATELESS,
                -> {
                    val payload = reader.readString()
                    check(!reader.hasRemaining()) { "Hocuspocus stateless message has trailing bytes" }
                    HocuspocusMessage.Stateless(payload)
                }

                HocuspocusMessageType.CLOSE -> {
                    val reason = reader.readString()
                    check(!reader.hasRemaining()) { "Hocuspocus close message has trailing bytes" }
                    HocuspocusMessage.Close(reason)
                }

                else -> {
                    HocuspocusMessage.Unknown(type)
                }
            }
        return DecodedCollabFrame(address, message)
    }

    /** Returns the document name part of a routing address (`name` or `name\0session`). */
    fun documentNameOf(address: String): String {
        val separator = address.indexOf('\u0000')
        return if (separator >= 0) address.substring(0, separator) else address
    }

    private fun frame(
        address: String,
        message: ByteArray,
    ): ByteArray {
        val prefix = BinaryEncoder().apply { writeString(address) }.toByteArray()
        return prefix + message
    }

    private fun encodeSyncFrame(
        address: String,
        innerSyncMessage: ByteArray,
    ): ByteArray {
        val encoder = BinaryEncoder()
        encoder.writeString(address)
        encoder.writeVarUInt(HocuspocusMessageType.SYNC.toLong())
        encoder.writeRawBytes(innerSyncMessage)
        return encoder.toByteArray()
    }

    private class FrameReader(
        private val bytes: ByteArray,
    ) {
        private var position: Int = 0

        fun hasRemaining(): Boolean = position < bytes.size

        fun readVarUInt(): Long {
            var result = 0L
            var shift = 0
            while (true) {
                require(position < bytes.size) { "Truncated varUInt" }
                val byte = bytes[position++].toInt() and 0xFF
                result = result or ((byte and 0x7F).toLong() shl shift)
                if ((byte and 0x80) == 0) return result
                shift += 7
                require(shift <= 63) { "varUInt is too long" }
            }
        }

        fun readString(): String {
            val length = readVarUInt()
            require(length >= 0 && length <= bytes.size - position) { "Truncated string" }
            val end = position + length.toInt()
            val value = bytes.decodeToString(position, end)
            position = end
            return value
        }

        fun readByteArray(): ByteArray {
            val length = readVarUInt()
            require(length >= 0 && length <= bytes.size - position) { "Truncated byte array" }
            val end = position + length.toInt()
            val value = bytes.copyOfRange(position, end)
            position = end
            return value
        }

        fun readRemainingBytes(): ByteArray {
            val value = bytes.copyOfRange(position, bytes.size)
            position = bytes.size
            return value
        }
    }
}
