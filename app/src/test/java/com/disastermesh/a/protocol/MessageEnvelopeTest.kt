package com.disastermesh.a.protocol

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.security.SecureRandom

private fun randomBytes(n: Int): ByteArray = ByteArray(n).also { SecureRandom().nextBytes(it) }

class MessageEnvelopeTest {

    @Test
    fun `envelope encode then decode returns an equal envelope`() {
        val original = MessageEnvelope(randomBytes(16), MessageType.DATA, ttl = 7, senderId = randomBytes(32), payload = "ct".toByteArray())
        assertThat(MessageEnvelope.decode(original.encode())).isEqualTo(original)
    }

    @Test
    fun `envelope addressed to a specific recipient round trips with that recipientId intact`() {
        val recipient = randomBytes(32)
        val original = MessageEnvelope(randomBytes(16), MessageType.DATA, 7, randomBytes(32), "hi".toByteArray(), recipientId = recipient)
        val decoded = MessageEnvelope.decode(original.encode())
        assertThat(decoded.recipientId).isEqualTo(recipient)
        assertThat(decoded).isEqualTo(original)
    }

    @Test
    fun `envelope with no explicit recipientId defaults to the broadcast sentinel`() {
        val original = MessageEnvelope(randomBytes(16), MessageType.DATA, 7, randomBytes(32), "hi".toByteArray())
        assertThat(original.recipientId).isEqualTo(MessageEnvelope.BROADCAST)
    }

    @Test
    fun `decode throws MalformedEnvelopeException on truncated bytes`() {
        assertThatThrownBy { MessageEnvelope.decode(byteArrayOf(1, 2, 3)) }
            .isInstanceOf(MalformedEnvelopeException::class.java)
    }

    @Test
    fun `decode throws MalformedEnvelopeException on unknown message type byte`() {
        val original = MessageEnvelope(randomBytes(16), MessageType.DATA, 7, randomBytes(32), "x".toByteArray())
        val corrupted = original.encode()
        corrupted[16] = 99 // type byte offset: id(16) then type(1)
        assertThatThrownBy { MessageEnvelope.decode(corrupted) }
            .isInstanceOf(MalformedEnvelopeException::class.java)
    }

    @Test
    fun `decode throws MalformedEnvelopeException when declared payload length exceeds actual bytes`() {
        val original = MessageEnvelope(randomBytes(16), MessageType.DATA, 7, randomBytes(32), "x".toByteArray())
        val corrupted = original.encode()
        // payloadLen is a big-endian short at offset 16+1+1+32+32 = 82
        corrupted[82] = 0x7F
        corrupted[83] = 0xFF.toByte()
        assertThatThrownBy { MessageEnvelope.decode(corrupted) }
            .isInstanceOf(MalformedEnvelopeException::class.java)
    }
}
