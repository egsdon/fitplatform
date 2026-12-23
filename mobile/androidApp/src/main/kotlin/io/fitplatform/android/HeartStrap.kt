package io.fitplatform.android

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import io.fitplatform.domain.Strap
import io.fitplatform.shared.record.HeartStrap
import io.fitplatform.shared.record.StrapState
import io.fitplatform.shared.record.heartRateIn
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Heart rate straps over the phone's Bluetooth. Without its leave, every call does nothing. */
@SuppressLint("MissingPermission") // a missing one is caught where it is used
class AndroidHeartStrap(private val context: Context) : HeartStrap {
    private val _state = MutableStateFlow(StrapState())
    override val state: StateFlow<StrapState> = _state.asStateFlow()
    private val adapter get() = context.getSystemService(BluetoothManager::class.java)?.adapter
    private val main = Handler(Looper.getMainLooper())
    private var gatt: BluetoothGatt? = null
    private var wanted: String? = null

    private val scan = object : ScanCallback() {
        override fun onScanResult(type: Int, result: ScanResult) {
            val name = result.scanRecord?.deviceName ?: return
            _state.update { s -> if (s.found.any { it.id == result.device.address }) s else s.copy(found = s.found + Strap(result.device.address, name)) }
        }
    }

    override fun look() = allowed {
        val scanner = adapter?.takeIf { it.isEnabled }?.bluetoothLeScanner
        _state.update { it.copy(found = emptyList(), bluetoothOff = scanner == null) }
        scanner?.startScan(
            listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(SERVICE)).build()),
            ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), scan,
        )
    }

    override fun stopLooking() = allowed { adapter?.takeIf { it.isEnabled }?.bluetoothLeScanner?.stopScan(scan) }

    override fun connect(id: String) = allowed {
        if (wanted == id && gatt != null) return@allowed
        disconnect()
        val on = adapter?.takeIf { it.isEnabled }
        _state.update { it.copy(bluetoothOff = on == null) }
        if (on == null) return@allowed
        wanted = id
        // By itself: now or when it comes near, and again after it was lost.
        gatt = on.getRemoteDevice(id).connectGatt(context, true, beats, BluetoothDevice.TRANSPORT_LE, BluetoothDevice.PHY_LE_1M_MASK, main)
    }

    override fun disconnect() = allowed {
        wanted = null
        gatt?.disconnect()
        gatt?.close()
        gatt = null
        _state.update { it.copy(connected = false, bpm = null) }
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION") // the newer calls start at Android 13, and call these
    private val beats = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, to: Int) {
            if (g !== gatt) return
            val on = to == BluetoothProfile.STATE_CONNECTED
            _state.update { it.copy(connected = on, bpm = null) }
            if (on) allowed { g.discoverServices() }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) = allowed {
            val c = g.getService(SERVICE)?.getCharacteristic(BEATS) ?: return@allowed
            g.setCharacteristicNotification(c, true)
            c.getDescriptor(NOTIFY)?.let {
                it.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                g.writeDescriptor(it)
            }
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (g === gatt && c.uuid == BEATS) _state.update { it.copy(bpm = c.value?.let(::heartRateIn)) }
        }
    }

    private inline fun allowed(use: () -> Unit) {
        try {
            use()
        } catch (_: SecurityException) {
            _state.update { it.copy(connected = false, bpm = null) }
        }
    }

    private companion object {
        val SERVICE: UUID = UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb")
        val BEATS: UUID = UUID.fromString("00002a37-0000-1000-8000-00805f9b34fb")
        val NOTIFY: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }
}
