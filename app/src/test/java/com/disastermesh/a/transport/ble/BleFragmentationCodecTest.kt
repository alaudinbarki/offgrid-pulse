package com.disastermesh.a.transport.ble

import com.disastermesh.a.protocol.MessageEnvelope
import com.disastermesh.a.protocol.MessageType
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.security.SecureRandom

private fun randomBytes(n: Int): ByteArray = ByteArray(n).also { SecureRandom().nextBytes(it) }

class BleFragmentationCodecTest {

    @Test
    fun `envelope larger than mtu is split into multiple fragments and reassembles exactly`() {
        val big = MessageEnvelope(randomBytes(16), MessageType.DATA, 7, randomBytes(32), ByteArray(1000) { it.toByte() })
        val fragments = BleFragmentationCodec.fragment(big, mtu = 20)
        assertThat(fragments.size).isGreaterThan(1)
        assertThat(BleFragmentationCodec.reassemble(fragments)).isEqualTo(big)
    }

    @Test
    fun `envelope smaller than mtu still round-trips as a single fragment`() {
        val small = MessageEnvelope(randomBytes(16), MessageType.DATA, 7, randomBytes(32), "hi".toByteArray())
        val fragments = BleFragmentationCodec.fragment(small, mtu = 512)
        assertThat(fragments).hasSize(1)
        assertThat(BleFragmentationCodec.reassemble(fragments)).isEqualTo(small)
    }

    @Test
    fun `reassemble throws IncompleteFragmentsException when a fragment is missing`() {
        val envelope = MessageEnvelope(randomBytes(16), MessageType.DATA, 7, randomBytes(32), ByteArray(100))
        val fragments = BleFragmentationCodec.fragment(envelope, mtu = 20)
        assertThatThrownBy { BleFragmentationCodec.reassemble(fragments.dropLast(1)) }
            .isInstanceOf(IncompleteFragmentsException::class.java)
    }
}
