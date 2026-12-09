package com.disastermesh.a.transport.ultrasonic

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Binary FSK encoding of an 8-byte public-key fingerprint into near-ultrasonic
 * audio (18.5-20kHz band), matching the ~10-100bps budget cited in the
 * signal-capabilities research — never a full message, only a discovery
 * beacon that bootstraps a real BLE/Wi-Fi Aware connection attempt.
 */
object UltrasonicHandshakeCodec {

    private const val SAMPLE_RATE = 44_100
    private const val BIT_DURATION_SECONDS = 0.05 // 50ms/bit -> 64 bits in 3.2s, well within the cited bps budget
    private const val BIT_DURATION_SAMPLES = (SAMPLE_RATE * BIT_DURATION_SECONDS).toInt()
    private const val FREQ_ZERO = 18_500.0
    private const val FREQ_ONE = 19_500.0
    private const val AMPLITUDE = Short.MAX_VALUE * 0.8
    private const val TONE_RATIO_THRESHOLD = 0.3 // dominant-frequency energy share required to accept a window as a real tone

    fun encodeBeacon(fingerprint: ByteArray): ShortArray {
        require(fingerprint.size == 8) { "fingerprint must be 8 bytes" }
        val bits = fingerprint.flatMap { byte -> (7 downTo 0).map { bitIndex -> (byte.toInt() ushr bitIndex) and 1 } }
        val samples = ShortArray(bits.size * BIT_DURATION_SAMPLES)
        bits.forEachIndexed { bitPos, bit ->
            val freq = if (bit == 0) FREQ_ZERO else FREQ_ONE
            for (n in 0 until BIT_DURATION_SAMPLES) {
                val t = n.toDouble() / SAMPLE_RATE
                samples[bitPos * BIT_DURATION_SAMPLES + n] = (AMPLITUDE * sin(2 * Math.PI * freq * t)).toInt().toShort()
            }
        }
        return samples
    }

    fun decodeBeacon(samples: ShortArray): ByteArray? {
        val totalBits = 64
        val required = totalBits * BIT_DURATION_SAMPLES
        if (samples.size < required) return null

        val bits = IntArray(totalBits)
        for (bitPos in 0 until totalBits) {
            val window = samples.copyOfRange(bitPos * BIT_DURATION_SAMPLES, (bitPos + 1) * BIT_DURATION_SAMPLES)
            val magZero = goertzelMagnitude(window, FREQ_ZERO)
            val magOne = goertzelMagnitude(window, FREQ_ONE)
            val dominant = maxOf(magZero, magOne)
            val totalEnergy = magZero + magOne
            if (totalEnergy <= 0.0 || dominant / totalEnergy < (0.5 + TONE_RATIO_THRESHOLD / 2)) {
                return null // neither tone dominates clearly enough: not a real beacon window
            }
            bits[bitPos] = if (magOne > magZero) 1 else 0
        }

        val bytes = ByteArray(8)
        for (byteIndex in 0 until 8) {
            var value = 0
            for (bitIndex in 0 until 8) {
                value = (value shl 1) or bits[byteIndex * 8 + bitIndex]
            }
            bytes[byteIndex] = value.toByte()
        }
        return bytes
    }

    /** Goertzel algorithm: magnitude of a single target frequency bin, without a full FFT. */
    private fun goertzelMagnitude(window: ShortArray, targetFreq: Double): Double {
        val n = window.size
        val k = (0.5 + (n * targetFreq) / SAMPLE_RATE).toInt()
        val w = 2 * Math.PI * k / n
        val coeff = 2 * cos(w)
        var sPrev = 0.0
        var sPrev2 = 0.0
        for (sample in window) {
            val s = sample.toDouble() + coeff * sPrev - sPrev2
            sPrev2 = sPrev
            sPrev = s
        }
        val real = sPrev - sPrev2 * cos(w)
        val imag = sPrev2 * sin(w)
        return sqrt(real * real + imag * imag)
    }
}
