package com.disastermesh.a.transport.ultrasonic

import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper

private const val SAMPLE_RATE = 44_100
private const val BEACON_INTERVAL_MS = 10_000L // duty-cycled: a short chirp burst, never continuous playback/listening
private const val LISTEN_WINDOW_MS = 4_000L

/**
 * Discovery-only: never implements [com.disastermesh.a.transport.Transport]
 * and never carries a [com.disastermesh.a.protocol.MessageEnvelope] — it
 * only bootstraps a BLE/Wi-Fi Aware connection attempt once a fingerprint
 * is heard, since ultrasonic bandwidth (~10-100bps) is far too low for a
 * real message.
 *
 * NOT RUNNABLE OR INSTRUMENTED-TESTABLE in this environment (no Android
 * emulator/device, and no audio hardware in this sandbox either) — see the
 * SDD ledger for Task 14. [UltrasonicHandshakeCodec], which this class
 * wraps, is fully unit-tested separately.
 */
class UltrasonicHandshakeTransport {

    private val handler = Handler(Looper.getMainLooper())
    private var beaconing = false
    private var listening = false
    private var audioTrack: AudioTrack? = null
    private var audioRecord: AudioRecord? = null

    fun startBeaconing(publicKeyFingerprint: ByteArray) {
        beaconing = true
        beaconCycle(publicKeyFingerprint)
    }

    fun startListening(onFingerprintHeard: (ByteArray) -> Unit) {
        listening = true
        listenCycle(onFingerprintHeard)
    }

    fun stop() {
        beaconing = false
        listening = false
        handler.removeCallbacksAndMessages(null)
        audioTrack?.release()
        audioRecord?.release()
    }

    private fun beaconCycle(fingerprint: ByteArray) {
        if (!beaconing) return
        val samples = UltrasonicHandshakeCodec.encodeBeacon(fingerprint)
        val track = AudioTrack.Builder()
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setBufferSizeInBytes(samples.size * 2)
            .build()
        audioTrack = track
        track.write(samples, 0, samples.size)
        track.play()
        handler.postDelayed({ beaconCycle(fingerprint) }, BEACON_INTERVAL_MS)
    }

    private fun listenCycle(onFingerprintHeard: (ByteArray) -> Unit) {
        if (!listening) return
        val minBufferSize = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val record = AudioRecord(
            android.media.MediaRecorder.AudioSource.MIC,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minBufferSize,
        )
        audioRecord = record
        val buffer = ShortArray(SAMPLE_RATE * (LISTEN_WINDOW_MS / 1000).toInt())
        record.startRecording()
        record.read(buffer, 0, buffer.size)
        record.stop()
        record.release()

        UltrasonicHandshakeCodec.decodeBeacon(buffer)?.let { fingerprint -> onFingerprintHeard(fingerprint) }

        handler.postDelayed({ listenCycle(onFingerprintHeard) }, 0)
    }
}
