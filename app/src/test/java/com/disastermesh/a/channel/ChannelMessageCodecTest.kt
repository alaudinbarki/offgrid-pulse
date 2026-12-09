package com.disastermesh.a.channel

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class ChannelMessageCodecTest {

    @Test
    fun `message encrypted with a channel key decrypts back to the original plaintext with that same key`() {
        val key = ChannelKeyDerivation.deriveKey("flood-relief-zone-4")
        val ciphertext = ChannelMessageCodec.encrypt(key, "water is out on 5th street".toByteArray())
        assertThat(ChannelMessageCodec.decrypt(key, ciphertext)).isEqualTo("water is out on 5th street".toByteArray())
    }

    @Test
    fun `a peer with the wrong channel key cannot decrypt the message`() {
        val key = ChannelKeyDerivation.deriveKey("zone-4")
        val wrongKey = ChannelKeyDerivation.deriveKey("zone-5")
        val ciphertext = ChannelMessageCodec.encrypt(key, "hello".toByteArray())
        assertThat(ChannelMessageCodec.decrypt(wrongKey, ciphertext)).isNull()
    }

    @Test
    fun `encrypting the same plaintext twice produces different ciphertexts (random nonce)`() {
        val key = ChannelKeyDerivation.deriveKey("zone-4")
        val first = ChannelMessageCodec.encrypt(key, "same text".toByteArray())
        val second = ChannelMessageCodec.encrypt(key, "same text".toByteArray())
        assertThat(first).isNotEqualTo(second)
    }
}
