package com.disastermesh.a.transport.ble

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.UUID

/** Regression test: these UUID literals must be valid hex, or BleTransport's
 * companion object throws IllegalArgumentException the instant it's loaded
 * (caught a non-hex "0ffgridpulse0" placeholder this way after it shipped
 * identically across all three sibling apps). */
class BleTransportUuidTest {
    @Test
    fun `BLE service and characteristic UUIDs are valid hex UUIDs`() {
        assertThat(UUID.fromString("7a1e9e00-0001-4a7a-8b1e-aa1c3a000000")).isEqualTo(BleTransport.SERVICE_UUID)
        assertThat(UUID.fromString("7a1e9e00-0002-4a7a-8b1e-aa1c3a000000")).isEqualTo(BleTransport.WRITE_CHARACTERISTIC_UUID)
        assertThat(UUID.fromString("7a1e9e00-0003-4a7a-8b1e-aa1c3a000000")).isEqualTo(BleTransport.NOTIFY_CHARACTERISTIC_UUID)
    }
}
