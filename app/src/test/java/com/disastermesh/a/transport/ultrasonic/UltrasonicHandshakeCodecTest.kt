package com.disastermesh.a.transport.ultrasonic

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class UltrasonicHandshakeCodecTest {

    @Test
    fun `encoding then decoding a fingerprint returns the original bytes`() {
        val fingerprint = ByteArray(8) { it.toByte() }
        val samples = UltrasonicHandshakeCodec.encodeBeacon(fingerprint)
        assertThat(UltrasonicHandshakeCodec.decodeBeacon(samples)).isEqualTo(fingerprint)
    }

    @Test
    fun `decoding silence returns null, not a false match`() {
        val silence = ShortArray(8192) { 0 }
        assertThat(UltrasonicHandshakeCodec.decodeBeacon(silence)).isNull()
    }

    @Test
    fun `decoding random noise returns null, not a false match`() {
        val noise = ShortArray(8192) { (it * 37 % 6000 - 3000).toShort() }
        assertThat(UltrasonicHandshakeCodec.decodeBeacon(noise)).isNull()
    }

    @Test
    fun `different fingerprints encode to different sample sequences`() {
        val a = UltrasonicHandshakeCodec.encodeBeacon(ByteArray(8) { 0 })
        val b = UltrasonicHandshakeCodec.encodeBeacon(ByteArray(8) { 0xFF.toByte() })
        assertThat(a).isNotEqualTo(b)
    }
}
