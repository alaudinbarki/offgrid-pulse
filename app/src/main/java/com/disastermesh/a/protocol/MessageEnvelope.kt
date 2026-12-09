package com.disastermesh.a.protocol

class MalformedEnvelopeException(message: String) : Exception(message)

/**
 * Binary wire format: id(16) | type(1) | ttl(1) | senderId(32) |
 * recipientId(32) | payloadLen(2, big-endian) | payload(variable).
 *
 * `recipientId` defaults to [MessageEnvelope.BROADCAST] (32 zero bytes) for
 * channel/SOS messages with no single intended recipient. A router only
 * treats an envelope as "delivered to this node" when recipientId is
 * BROADCAST or equals the local node's id — otherwise it is purely a relay
 * hop, never handed to local application code.
 *
 * A manually-declared equals()/hashCode() is required here even though this
 * looks like data class material: Kotlin's generated data class equals()
 * compares ByteArray properties by reference, not content, which would make
 * every round-trip comparison in tests silently fail to actually verify
 * anything.
 */
class MessageEnvelope(
    val id: ByteArray,
    val type: MessageType,
    val ttl: Int,
    val senderId: ByteArray,
    val payload: ByteArray,
    val recipientId: ByteArray = BROADCAST,
) {
    fun encode(): ByteArray {
        val payloadLen = payload.size
        val buffer = ByteArray(16 + 1 + 1 + 32 + 32 + 2 + payloadLen)
        var offset = 0
        id.copyInto(buffer, offset); offset += 16
        buffer[offset] = type.ordinal.toByte(); offset += 1
        buffer[offset] = ttl.toByte(); offset += 1
        senderId.copyInto(buffer, offset); offset += 32
        recipientId.copyInto(buffer, offset); offset += 32
        buffer[offset] = ((payloadLen ushr 8) and 0xFF).toByte(); offset += 1
        buffer[offset] = (payloadLen and 0xFF).toByte(); offset += 1
        payload.copyInto(buffer, offset)
        return buffer
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is MessageEnvelope) return false
        return id.contentEquals(other.id) &&
            type == other.type &&
            ttl == other.ttl &&
            senderId.contentEquals(other.senderId) &&
            recipientId.contentEquals(other.recipientId) &&
            payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = id.contentHashCode()
        result = 31 * result + type.hashCode()
        result = 31 * result + ttl
        result = 31 * result + senderId.contentHashCode()
        result = 31 * result + recipientId.contentHashCode()
        result = 31 * result + payload.contentHashCode()
        return result
    }

    companion object {
        val BROADCAST: ByteArray = ByteArray(32)

        private const val HEADER_LEN = 16 + 1 + 1 + 32 + 32 + 2

        fun decode(bytes: ByteArray): MessageEnvelope {
            if (bytes.size < HEADER_LEN) {
                throw MalformedEnvelopeException("envelope shorter than fixed header ($HEADER_LEN bytes)")
            }
            var offset = 0
            val id = bytes.copyOfRange(offset, offset + 16); offset += 16
            val typeByte = bytes[offset].toInt(); offset += 1
            val type = MessageType.entries.getOrNull(typeByte)
                ?: throw MalformedEnvelopeException("unknown message type byte: $typeByte")
            val ttl = bytes[offset].toInt(); offset += 1
            val senderId = bytes.copyOfRange(offset, offset + 32); offset += 32
            val recipientId = bytes.copyOfRange(offset, offset + 32); offset += 32
            val payloadLen = ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)
            offset += 2
            if (offset + payloadLen > bytes.size) {
                throw MalformedEnvelopeException("declared payload length $payloadLen exceeds actual remaining bytes (${bytes.size - offset})")
            }
            val payload = bytes.copyOfRange(offset, offset + payloadLen)
            return MessageEnvelope(id, type, ttl, senderId, payload, recipientId)
        }
    }
}
