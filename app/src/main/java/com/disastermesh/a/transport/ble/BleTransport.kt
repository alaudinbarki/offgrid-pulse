package com.disastermesh.a.transport.ble

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.disastermesh.a.protocol.MessageEnvelope
import com.disastermesh.a.transport.Transport
import java.util.UUID

/**
 * BLE dual-role (central + peripheral) transport. Duty-cycled scanning
 * (never SCAN_MODE_LOW_LATENCY continuously) per the resource-efficiency
 * constraint. Fragments any payload over the negotiated MTU using
 * [BleFragmentationCodec].
 *
 * NOT RUNNABLE OR INSTRUMENTED-TESTABLE in this environment (no Android
 * emulator/device, compiled only against the platform SDK's stub jar for
 * real API signatures) — see the SDD ledger for Task 6.
 */
class BleTransport(private val context: Context) : Transport {

    companion object {
        val SERVICE_UUID: UUID = UUID.fromString("7a1e9e00-0001-4a7a-8b1e-0ffgridpulse0")
        val WRITE_CHARACTERISTIC_UUID: UUID = UUID.fromString("7a1e9e00-0002-4a7a-8b1e-0ffgridpulse0")
        val NOTIFY_CHARACTERISTIC_UUID: UUID = UUID.fromString("7a1e9e00-0003-4a7a-8b1e-0ffgridpulse0")

        private const val SCAN_WINDOW_MS = 4_000L
        private const val SCAN_REST_MS = 16_000L
        private const val DEFAULT_MTU = 23 // BLE's minimum negotiated MTU; real connections may negotiate higher.
    }

    override var onEnvelopeReceived: (MessageEnvelope) -> Unit = {}
    override var onPeerDiscovered: (peerId: String) -> Unit = {}

    private val handler = Handler(Looper.getMainLooper())
    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    private val adapter: BluetoothAdapter? = bluetoothManager.adapter

    private var gattServer: BluetoothGattServer? = null
    private val connectedGatts = mutableMapOf<String, BluetoothGatt>()
    private val incomingFragments = mutableMapOf<String, MutableList<ByteArray>>()
    private var scanning = false

    override fun start() {
        startGattServer()
        startAdvertising()
        scheduleDutyCycledScan()
    }

    override fun stop() {
        handler.removeCallbacksAndMessages(null)
        scanning = false
        adapter?.bluetoothLeScanner?.stopScan(scanCallback)
        adapter?.bluetoothLeAdvertiser?.stopAdvertising(advertiseCallback)
        gattServer?.close()
        connectedGatts.values.forEach { it.close() }
        connectedGatts.clear()
    }

    override fun send(peerId: String, envelope: MessageEnvelope) {
        val gatt = connectedGatts[peerId] ?: return
        val characteristic = gatt.getService(SERVICE_UUID)?.getCharacteristic(WRITE_CHARACTERISTIC_UUID) ?: return
        val fragments = BleFragmentationCodec.fragment(envelope, DEFAULT_MTU - 3) // 3 bytes of ATT write overhead
        fragments.forEach { fragment ->
            characteristic.value = fragment
            gatt.writeCharacteristic(characteristic)
        }
    }

    // --- Peripheral role: advertise + GATT server, so this device is discoverable and writable. ---

    private fun startGattServer() {
        val server = bluetoothManager.openGattServer(context, gattServerCallback)
        val service = BluetoothGattService(SERVICE_UUID, BluetoothGattService.SERVICE_TYPE_PRIMARY)
        val writeCharacteristic = BluetoothGattCharacteristic(
            WRITE_CHARACTERISTIC_UUID,
            BluetoothGattCharacteristic.PROPERTY_WRITE,
            BluetoothGattCharacteristic.PERMISSION_WRITE,
        )
        val notifyCharacteristic = BluetoothGattCharacteristic(
            NOTIFY_CHARACTERISTIC_UUID,
            BluetoothGattCharacteristic.PROPERTY_NOTIFY,
            BluetoothGattCharacteristic.PERMISSION_READ,
        )
        service.addCharacteristic(writeCharacteristic)
        service.addCharacteristic(notifyCharacteristic)
        server.addService(service)
        gattServer = server
    }

    private val gattServerCallback = object : BluetoothGattServerCallback() {
        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray,
        ) {
            if (characteristic.uuid == WRITE_CHARACTERISTIC_UUID) {
                onFragmentReceived(device.address, value)
            }
            if (responseNeeded) {
                gattServer?.sendResponse(device, requestId, 0, offset, value)
            }
        }
    }

    // --- Central role: duty-cycled scan + connect, so this device discovers and writes to others. ---

    private fun scheduleDutyCycledScan() {
        scanning = true
        runScanCycle()
    }

    private fun runScanCycle() {
        if (!scanning) return
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_POWER).build()
        adapter?.bluetoothLeScanner?.startScan(null, settings, scanCallback)
        handler.postDelayed({
            adapter?.bluetoothLeScanner?.stopScan(scanCallback)
            handler.postDelayed({ runScanCycle() }, SCAN_REST_MS)
        }, SCAN_WINDOW_MS)
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device
            onPeerDiscovered(device.address)
            if (!connectedGatts.containsKey(device.address)) {
                val gatt = device.connectGatt(context, false, gattClientCallback)
                connectedGatts[device.address] = gatt
            }
        }
    }

    private val gattClientCallback = object : BluetoothGattCallback() {
        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            val notifyCharacteristic = gatt.getService(SERVICE_UUID)?.getCharacteristic(NOTIFY_CHARACTERISTIC_UUID)
            if (notifyCharacteristic != null) {
                gatt.setCharacteristicNotification(notifyCharacteristic, true)
            }
        }

        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            if (characteristic.uuid == NOTIFY_CHARACTERISTIC_UUID) {
                onFragmentReceived(gatt.device.address, characteristic.value)
            }
        }
    }

    private fun startAdvertising() {
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_POWER)
            .setConnectable(true)
            .build()
        val data = AdvertiseData.Builder().addServiceUuid(android.os.ParcelUuid(SERVICE_UUID)).build()
        adapter?.bluetoothLeAdvertiser?.startAdvertising(settings, data, advertiseCallback)
    }

    private val advertiseCallback = object : AdvertiseCallback() {}

    // --- Fragment reassembly, shared by both peripheral-write and central-notify paths. ---

    private fun onFragmentReceived(peerId: String, fragment: ByteArray) {
        val fragments = incomingFragments.getOrPut(peerId) { mutableListOf() }
        fragments.add(fragment)
        val total = fragment[1].toInt() and 0xFF
        if (fragments.size >= total) {
            try {
                val envelope = BleFragmentationCodec.reassemble(fragments)
                onEnvelopeReceived(envelope)
            } catch (e: IncompleteFragmentsException) {
                // Wait for more fragments to arrive; do not clear the buffer on a transient gap.
                return
            }
            incomingFragments.remove(peerId)
        }
    }
}
