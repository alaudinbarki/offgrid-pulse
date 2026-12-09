package com.disastermesh.a.receipts

import com.disastermesh.a.mesh.MessageStore

enum class DeliveryStatus { SENT, RELAYED, DELIVERED }

/**
 * Tracks sender-side delivery status (Sent → Relayed → Delivered) and
 * marks the backing [MessageStore] delivered once an ack comes back
 * through the mesh for a given envelope.
 */
class DeliveryReceiptTracker(private val store: MessageStore, private val maxEntries: Int = 1_000) {

    private fun idHex(id: ByteArray): String = id.joinToString("") { "%02x".format(it) }

    private val statuses = LinkedHashMap<String, DeliveryStatus>()

    fun onSent(envelopeId: ByteArray) {
        setStatus(envelopeId, DeliveryStatus.SENT)
    }

    fun onAckReceived(ackedEnvelopeId: ByteArray) {
        setStatus(ackedEnvelopeId, DeliveryStatus.DELIVERED)
        store.markDelivered(ackedEnvelopeId)
    }

    fun statusOf(envelopeId: ByteArray): DeliveryStatus? = statuses[idHex(envelopeId)]

    private fun setStatus(envelopeId: ByteArray, status: DeliveryStatus) {
        statuses[idHex(envelopeId)] = status
        pruneOldestDelivered()
    }

    private fun pruneOldestDelivered() {
        while (statuses.size > maxEntries) {
            val oldestDeliveredKey = statuses.entries.firstOrNull { it.value == DeliveryStatus.DELIVERED }?.key
                ?: statuses.keys.first()
            statuses.remove(oldestDeliveredKey)
        }
    }
}
