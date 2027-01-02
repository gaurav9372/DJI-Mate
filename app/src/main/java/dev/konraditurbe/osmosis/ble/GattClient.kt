package dev.konraditurbe.osmosis.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import dev.konraditurbe.osmosis.duml.DjiMessage
import java.util.ArrayDeque
import java.util.UUID

/**
 * Connects to an Osmo over GATT and brings up the DUML channel:
 *   connect -> MTU 517 -> discover fff0 -> enable notifications on fff4 & fff5
 *   -> write [01 00] to fff4 (arm pairing) -> onReady().
 * All notifications (raw + best-effort DUML parse) are surfaced to the listener.
 *
 * Callbacks arrive on a binder thread; the listener implementation must marshal to UI.
 */
@SuppressLint("MissingPermission")
class GattClient(
    private val context: Context,
    private val listener: Listener,
    // Media path arms pairing by writing [01 00] to fff4 before onReady. The R-SDK flow doesn't
    // (it drives its own 0x00/0x19 handshake), so it connects with armPairing = false.
    private val armPairing: Boolean = true,
) {
    interface Listener {
        fun onLog(s: String)
        fun onReady(gatt: GattClient)
        fun onNotification(sourceChar: UUID, raw: ByteArray, parsed: DjiMessage?)
        fun onDisconnected()
    }

    private var gatt: BluetoothGatt? = null
    @Volatile private var closed = false
    private val cccdLock = Any()
    private val cccdQueue = ArrayDeque<BluetoothGattCharacteristic>()

    @Volatile
    var negotiatedMtu: Int = 23
        private set

    fun connect(device: BluetoothDevice) {
        // Close any prior handle so repeated connects never leak Android GATT slots or keep the camera busy.
        gatt?.let { old ->
            runCatching { old.disconnect() }
            runCatching { old.close() }
        }
        synchronized(cccdLock) { cccdQueue.clear() }
        closed = false
        listener.onLog("GATT: connecting to ${device.address} ...")
        gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
    }

    fun disconnect() {
        gatt?.disconnect()
    }

    fun close() {
        closed = true
        synchronized(cccdLock) { cccdQueue.clear() }
        try {
            gatt?.close()
        } catch (_: Exception) {
        }
        gatt = null
    }

    /** Write a DUML command frame to fff5 (write-without-response). */
    fun writeCommand(bytes: ByteArray): Boolean {
        val g = gatt ?: return false
        val ch = g.getService(BleConstants.SERVICE_FFF0)?.getCharacteristic(BleConstants.CHAR_FFF5)
            ?: run { listener.onLog("GATT: fff5 missing, cannot write"); return false }
        return writeChar(g, ch, bytes, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE)
    }

    @Suppress("DEPRECATION")
    private fun writeChar(
        g: BluetoothGatt,
        ch: BluetoothGattCharacteristic,
        value: ByteArray,
        writeType: Int,
    ): Boolean {
        return if (Build.VERSION.SDK_INT >= 33) {
            g.writeCharacteristic(ch, value, writeType) == BluetoothStatusCodes.SUCCESS
        } else {
            ch.writeType = writeType
            ch.value = value
            g.writeCharacteristic(ch)
        }
    }

    fun setConnectionPriority(priority: Int) {
        runCatching { gatt?.requestConnectionPriority(priority) }
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (closed) return
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    listener.onLog("GATT: connected (status=$status); HIGH priority + MTU 517")
                    runCatching { g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH) }
                    g.requestMtu(517)
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    listener.onLog("GATT: disconnected (status=$status)")
                    listener.onDisconnected()
                }
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
            if (closed) return
            if (status == BluetoothGatt.GATT_SUCCESS && mtu > 23) negotiatedMtu = mtu
            listener.onLog("GATT: MTU=$mtu (status=$status); discovering services")
            g.discoverServices()
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (closed) return
            if (status != BluetoothGatt.GATT_SUCCESS) {
                listener.onLog("GATT: service discovery failed (status=$status)")
                listener.onDisconnected()
                return
            }
            val svc = g.getService(BleConstants.SERVICE_FFF0)
            if (svc == null) {
                listener.onLog(
                    "GATT: service fff0 NOT found. Present: " +
                        g.services.joinToString { short(it.uuid) }
                )
                return
            }
            listener.onLog("GATT: fff0 chars: " + svc.characteristics.joinToString { short(it.uuid) })
            synchronized(cccdLock) {
                cccdQueue.clear()
                for (u in listOf(BleConstants.CHAR_FFF4, BleConstants.CHAR_FFF5)) {
                    svc.getCharacteristic(u)?.let {
                        g.setCharacteristicNotification(it, true)
                        cccdQueue.add(it)
                    }
                }
            }
            writeNextCccd(g)
        }

        @Suppress("DEPRECATION")
        private fun writeNextCccd(g: BluetoothGatt) {
            val ch = synchronized(cccdLock) { cccdQueue.poll() } ?: run {
                if (armPairing) writeArmPairing(g) else listener.onReady(this@GattClient)
                return
            }
            val d = ch.getDescriptor(BleConstants.CCCD)
            if (d == null) {
                listener.onLog("GATT: ${short(ch.uuid)} has no CCCD; skipping")
                writeNextCccd(g)
                return
            }
            val value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            if (Build.VERSION.SDK_INT >= 33) {
                g.writeDescriptor(d, value)
            } else {
                d.value = value
                g.writeDescriptor(d)
            }
        }

        override fun onDescriptorWrite(
            g: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int,
        ) {
            if (closed) return
            listener.onLog("GATT: notify enabled on ${short(descriptor.characteristic.uuid)} (status=$status)")
            writeNextCccd(g)
        }

        private fun writeArmPairing(g: BluetoothGatt) {
            if (closed) return
            val ch = g.getService(BleConstants.SERVICE_FFF0)?.getCharacteristic(BleConstants.CHAR_FFF4)
            if (ch == null) {
                listener.onReady(this@GattClient)
                return
            }
            // Write-with-response so we can sequence pairing AFTER this completes (onCharacteristicWrite).
            val ok = writeChar(g, ch, byteArrayOf(0x01, 0x00), BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
            listener.onLog("GATT: writing [01 00] to fff4 (arm pairing) issued=$ok")
            if (!ok) {
                listener.onLog("GATT: failed to issue arm-pairing write; closing session")
                listener.onDisconnected()
            }
        }

        override fun onCharacteristicWrite(
            g: BluetoothGatt,
            ch: BluetoothGattCharacteristic,
            status: Int,
        ) {
            if (closed) return
            if (ch.uuid == BleConstants.CHAR_FFF4) {
                listener.onLog("GATT: fff4 arm write complete (status=$status)")
                listener.onReady(this@GattClient)
            }
        }

        // API <= 32 delivers notifications here.
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic) {
            if (closed) return
            dispatch(ch.uuid, ch.value ?: ByteArray(0))
        }

        // API 33+ delivers notifications here (value passed explicitly).
        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            ch: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            if (closed) return
            dispatch(ch.uuid, value)
        }
    }

    private fun dispatch(sourceChar: UUID, value: ByteArray) {
        val parsed = try {
            DjiMessage.fromBytes(value)
        } catch (_: Exception) {
            null
        }
        listener.onNotification(sourceChar, value, parsed)
    }

    private fun short(u: UUID) = u.toString().substring(4, 8)
}
