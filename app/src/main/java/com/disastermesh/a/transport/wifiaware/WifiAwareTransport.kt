package com.disastermesh.a.transport.wifiaware

import android.content.Context
import android.net.wifi.aware.DiscoverySessionCallback
import android.net.wifi.aware.PeerHandle
import android.net.wifi.aware.PublishConfig
import android.net.wifi.aware.PublishDiscoverySession
import android.net.wifi.aware.SubscribeConfig
import android.net.wifi.aware.SubscribeDiscoverySession
import android.net.wifi.aware.WifiAwareManager
import android.net.wifi.aware.WifiAwareSession
import com.disastermesh.a.protocol.MessageEnvelope
import com.disastermesh.a.transport.Transport

/**
 * Wi-Fi Aware (NAN) transport: preferred over Wi-Fi Direct for discovery and
 * small messages (lower power than Direct's group-formation handshake).
 * Falls back gracefully on devices/chipsets without Wi-Fi Aware support.
 *
 * NOT RUNNABLE OR INSTRUMENTED-TESTABLE in this environment (no Android
 * emulator/device) — see the SDD ledger for Task 13.
 */
class WifiAwareTransport(private val context: Context) : Transport {

    companion object {
        private const val SERVICE_NAME = "offgridpulse"
    }

    override var onEnvelopeReceived: (MessageEnvelope) -> Unit = {}
    override var onPeerDiscovered: (peerId: String) -> Unit = {}

    private val manager = context.getSystemService(Context.WIFI_AWARE_SERVICE) as? WifiAwareManager
    private var session: WifiAwareSession? = null
    private var publishSession: PublishDiscoverySession? = null
    private var subscribeSession: SubscribeDiscoverySession? = null
    private val peerHandles = mutableMapOf<String, PeerHandle>()

    fun isAvailable(): Boolean = manager?.isAvailable == true

    override fun start() {
        if (!isAvailable()) return
        manager?.attach(object : android.net.wifi.aware.AttachCallback() {
            override fun onAttached(session: WifiAwareSession) {
                this@WifiAwareTransport.session = session
                session.publish(PublishConfig.Builder().setServiceName(SERVICE_NAME).build(), publishCallback, null)
                session.subscribe(SubscribeConfig.Builder().setServiceName(SERVICE_NAME).build(), subscribeCallback, null)
            }
        }, null)
    }

    override fun stop() {
        publishSession?.close()
        subscribeSession?.close()
        session?.close()
        peerHandles.clear()
    }

    override fun send(peerId: String, envelope: MessageEnvelope) {
        val peerHandle = peerHandles[peerId] ?: return
        val bytes = envelope.encode()
        publishSession?.sendMessage(peerHandle, 0, bytes)
            ?: subscribeSession?.sendMessage(peerHandle, 0, bytes)
    }

    private val publishCallback = object : DiscoverySessionCallback() {
        override fun onPublishStarted(session: PublishDiscoverySession) {
            publishSession = session
        }

        override fun onMessageReceived(peerHandle: PeerHandle, message: ByteArray) {
            registerPeerAndDeliver(peerHandle, message)
        }
    }

    private val subscribeCallback = object : DiscoverySessionCallback() {
        override fun onSubscribeStarted(session: SubscribeDiscoverySession) {
            subscribeSession = session
        }

        override fun onServiceDiscovered(peerHandle: PeerHandle, serviceSpecificInfo: ByteArray?, matchFilter: MutableList<ByteArray>?) {
            onPeerDiscovered(peerHandle.toString())
            peerHandles[peerHandle.toString()] = peerHandle
        }

        override fun onMessageReceived(peerHandle: PeerHandle, message: ByteArray) {
            registerPeerAndDeliver(peerHandle, message)
        }
    }

    private fun registerPeerAndDeliver(peerHandle: PeerHandle, message: ByteArray) {
        val peerId = peerHandle.toString()
        if (!peerHandles.containsKey(peerId)) {
            peerHandles[peerId] = peerHandle
            onPeerDiscovered(peerId)
        }
        onEnvelopeReceived(MessageEnvelope.decode(message))
    }
}
