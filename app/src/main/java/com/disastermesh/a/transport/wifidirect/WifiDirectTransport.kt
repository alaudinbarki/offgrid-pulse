package com.disastermesh.a.transport.wifidirect

import android.content.Context
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pManager
import com.disastermesh.a.protocol.MessageEnvelope
import com.disastermesh.a.transport.Transport
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors

/**
 * Wi-Fi Direct secondary transport: higher throughput than BLE, used for
 * payloads large enough that it's worth the heavier group-formation
 * handshake. Length-prefixed socket stream over the P2P group's connection.
 *
 * NOT RUNNABLE OR INSTRUMENTED-TESTABLE in this environment (no Android
 * emulator/device) — see the SDD ledger for Task 7.
 */
class WifiDirectTransport(private val context: Context) : Transport {

    companion object {
        private const val PORT = 7347
    }

    override var onEnvelopeReceived: (MessageEnvelope) -> Unit = {}
    override var onPeerDiscovered: (peerId: String) -> Unit = {}

    private val manager = context.getSystemService(Context.WIFI_P2P_SERVICE) as WifiP2pManager
    private var channel: WifiP2pManager.Channel? = null
    private var serverSocket: ServerSocket? = null
    private val executor = Executors.newCachedThreadPool()
    private val peerSockets = mutableMapOf<String, Socket>()

    override fun start() {
        channel = manager.initialize(context, context.mainLooper, null)
        manager.discoverPeers(channel, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {}
            override fun onFailure(reason: Int) {}
        })
        startServerSocket()
    }

    override fun stop() {
        executor.shutdownNow()
        serverSocket?.close()
        peerSockets.values.forEach { it.close() }
        peerSockets.clear()
    }

    override fun send(peerId: String, envelope: MessageEnvelope) {
        val socket = peerSockets[peerId] ?: return
        executor.submit {
            val out = DataOutputStream(socket.getOutputStream())
            val bytes = envelope.encode()
            out.writeInt(bytes.size)
            out.write(bytes)
            out.flush()
        }
    }

    fun onPeersAvailable(peers: Collection<WifiP2pDevice>) {
        peers.forEach { onPeerDiscovered(it.deviceAddress) }
    }

    fun onGroupFormed(peerId: String, socket: Socket) {
        peerSockets[peerId] = socket
        executor.submit { readLoop(socket) }
    }

    private fun startServerSocket() {
        val server = ServerSocket(PORT)
        serverSocket = server
        executor.submit {
            while (!server.isClosed) {
                val client = server.accept()
                executor.submit { readLoop(client) }
            }
        }
    }

    private fun readLoop(socket: Socket) {
        val input = DataInputStream(socket.getInputStream())
        while (!socket.isClosed) {
            val length = input.readInt()
            val bytes = ByteArray(length)
            input.readFully(bytes)
            onEnvelopeReceived(MessageEnvelope.decode(bytes))
        }
    }
}
