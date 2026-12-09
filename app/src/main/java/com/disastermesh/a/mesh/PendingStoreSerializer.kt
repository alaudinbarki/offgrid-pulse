package com.disastermesh.a.mesh

import com.disastermesh.a.protocol.MessageEnvelope
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

/**
 * Length-prefixed concatenation of encoded envelopes — the on-disk format
 * [com.disastermesh.a.service.MeshForegroundService] uses so pending
 * messages survive a process restart. Extracted as pure, Android-free logic
 * so it's actually unit-tested rather than only compiled.
 */
object PendingStoreSerializer {

    fun serialize(envelopes: List<MessageEnvelope>): ByteArray {
        val out = ByteArrayOutputStream()
        val dataOut = DataOutputStream(out)
        envelopes.forEach { envelope ->
            val bytes = envelope.encode()
            dataOut.writeInt(bytes.size)
            dataOut.write(bytes)
        }
        return out.toByteArray()
    }

    fun deserialize(bytes: ByteArray): List<MessageEnvelope> {
        val dataIn = DataInputStream(ByteArrayInputStream(bytes))
        val envelopes = mutableListOf<MessageEnvelope>()
        while (dataIn.available() > 0) {
            val length = dataIn.readInt()
            val envelopeBytes = ByteArray(length)
            dataIn.readFully(envelopeBytes)
            envelopes.add(MessageEnvelope.decode(envelopeBytes))
        }
        return envelopes
    }
}
