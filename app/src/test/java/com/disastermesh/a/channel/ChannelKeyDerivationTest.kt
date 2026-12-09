package com.disastermesh.a.channel

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class ChannelKeyDerivationTest {

    @Test
    fun `deriving a channel key twice from the same name produces the same key`() {
        assertThat(ChannelKeyDerivation.deriveKey("flood-relief-zone-4"))
            .isEqualTo(ChannelKeyDerivation.deriveKey("flood-relief-zone-4"))
    }

    @Test
    fun `different channel names produce different keys`() {
        assertThat(ChannelKeyDerivation.deriveKey("zone-4"))
            .isNotEqualTo(ChannelKeyDerivation.deriveKey("zone-5"))
    }

    @Test
    fun `derived key is 32 bytes`() {
        assertThat(ChannelKeyDerivation.deriveKey("any-channel")).hasSize(32)
    }
}
