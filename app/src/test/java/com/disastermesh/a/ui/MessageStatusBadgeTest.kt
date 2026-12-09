package com.disastermesh.a.ui

import com.disastermesh.a.receipts.DeliveryStatus
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class MessageStatusBadgeTest {

    @Test
    fun `null status (not yet sent) maps to Pending`() {
        assertThat(statusLabel(null)).isEqualTo("Pending")
    }

    @Test
    fun `SENT, RELAYED, DELIVERED map to their own distinct labels`() {
        assertThat(statusLabel(DeliveryStatus.SENT)).isEqualTo("Sent")
        assertThat(statusLabel(DeliveryStatus.RELAYED)).isEqualTo("Relayed")
        assertThat(statusLabel(DeliveryStatus.DELIVERED)).isEqualTo("Delivered")
    }
}
