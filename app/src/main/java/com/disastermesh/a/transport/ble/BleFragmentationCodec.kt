package com.disastermesh.a.transport.ble

import com.disastermesh.a.protocol.MessageEnvelope

class IncompleteFragmentsException(message: String) : Exception(message)

/**
 * Splits an envelope's encoded bytes into BLE-MTU-sized chunks and
 * reassembles them. Each fragment: index(1) | total(1) | data(variable).
 */
object BleFragmentationCodec {

    fun fragment(envelope: MessageEnvelope, mtu: Int): List<ByteArray> {
        val headerSize = 2
        val chunkDataSize = mtu - headerSize
        require(chunkDataSize > 0) { "mtu must be greater than the $headerSize-byte fragment header" }

        val encoded = envelope.encode()
        val totalFragments = ((encoded.size + chunkDataSize - 1) / chunkDataSize).coerceAtLeast(1)
        require(totalFragments <= 255) { "envelope too large to fragment with a 1-byte total-count header" }

        return (0 until totalFragments).map { index ->
            val start = index * chunkDataSize
            val end = minOf(start + chunkDataSize, encoded.size)
            val chunkData = encoded.copyOfRange(start, end)
            byteArrayOf(index.toByte(), totalFragments.toByte()) + chunkData
        }
    }

    fun reassemble(fragments: List<ByteArray>): MessageEnvelope {
        if (fragments.isEmpty()) throw IncompleteFragmentsException("no fragments provided")
        val total = fragments[0][1].toInt() and 0xFF
        val byIndex = fragments.associateBy { it[0].toInt() and 0xFF }
        val missing = (0 until total).filterNot { byIndex.containsKey(it) }
        if (missing.isNotEmpty()) {
            throw IncompleteFragmentsException("missing fragment indices: $missing (expected $total total)")
        }
        val encoded = (0 until total).fold(ByteArray(0)) { acc, index ->
            acc + byIndex[index]!!.copyOfRange(2, byIndex[index]!!.size)
        }
        return MessageEnvelope.decode(encoded)
    }
}
