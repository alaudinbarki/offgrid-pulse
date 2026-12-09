package com.disastermesh.a.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.disastermesh.a.receipts.DeliveryStatus

/**
 * Pure label mapping, kept outside the composable so it is unit-testable
 * without a device/emulator (Compose rendering itself is not).
 */
fun statusLabel(status: DeliveryStatus?): String = when (status) {
    null -> "Pending"
    DeliveryStatus.SENT -> "Sent"
    DeliveryStatus.RELAYED -> "Relayed"
    DeliveryStatus.DELIVERED -> "Delivered"
}

fun statusColor(status: DeliveryStatus?): Color = when (status) {
    null -> Color(0xFF9E9E9E)
    DeliveryStatus.SENT -> Color(0xFF607D8B)
    DeliveryStatus.RELAYED -> Color(0xFFFFA000)
    DeliveryStatus.DELIVERED -> Color(0xFF2E7D32)
}

@Composable
fun MessageStatusBadge(status: DeliveryStatus?) {
    Text(
        text = statusLabel(status),
        color = Color.White,
        modifier = Modifier
            .background(statusColor(status), shape = RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}
