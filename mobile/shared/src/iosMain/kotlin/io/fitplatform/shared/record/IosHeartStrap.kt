package io.fitplatform.shared.record

import io.fitplatform.domain.Strap
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import platform.CoreBluetooth.CBCentralManager
import platform.CoreBluetooth.CBCentralManagerDelegateProtocol
import platform.CoreBluetooth.CBCharacteristic
import platform.CoreBluetooth.CBManagerStatePoweredOn
import platform.CoreBluetooth.CBPeripheral
import platform.CoreBluetooth.CBPeripheralDelegateProtocol
import platform.CoreBluetooth.CBService
import platform.CoreBluetooth.CBUUID
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSNumber
import platform.Foundation.NSUUID
import platform.darwin.NSObject
import platform.posix.memcpy

/** Heart rate straps over the iPhone's Bluetooth. */
class IosHeartStrap : HeartStrap {
    private val _state = MutableStateFlow(StrapState())
    override val state: StateFlow<StrapState> = _state.asStateFlow()

    private val service = CBUUID.UUIDWithString("180D")
    private val beats = CBUUID.UUIDWithString("2A37")
    private val delegate = Delegate()

    // Made on first use: that is when iOS asks for Bluetooth. Null for the queue: the main one.
    private val central by lazy { CBCentralManager(delegate = delegate, queue = null) }
    private var looking = false
    private var wanted: String? = null
    private var peripheral: CBPeripheral? = null

    override fun look() {
        looking = true
        _state.update { it.copy(found = emptyList()) }
        central
        go()
    }

    override fun stopLooking() {
        if (looking && central.state == CBManagerStatePoweredOn) central.stopScan()
        looking = false
    }

    override fun connect(id: String) {
        if (wanted == id && peripheral != null) return
        disconnect()
        wanted = id
        central
        go()
    }

    override fun disconnect() {
        wanted = null
        peripheral?.let { central.cancelPeripheralConnection(it) }
        peripheral = null
        _state.update { it.copy(connected = false, bpm = null) }
    }

    private fun go() {
        val on = central.state == CBManagerStatePoweredOn
        _state.update { it.copy(bluetoothOff = !on) }
        if (!on) return
        if (looking) central.scanForPeripheralsWithServices(listOf(service), null)
        val id = wanted ?: return
        val p = peripheral ?: (central.retrievePeripheralsWithIdentifiers(listOf(NSUUID(uUIDString = id))).firstOrNull() as? CBPeripheral) ?: return
        peripheral = p
        p.delegate = delegate
        // Waits until it comes near.
        central.connectPeripheral(p, null)
    }

    @OptIn(ExperimentalForeignApi::class)
    private inner class Delegate : NSObject(), CBCentralManagerDelegateProtocol, CBPeripheralDelegateProtocol {
        override fun centralManagerDidUpdateState(central: CBCentralManager) {
            if (central.state != CBManagerStatePoweredOn) _state.update { it.copy(connected = false, bpm = null) }
            go()
        }

        override fun centralManager(central: CBCentralManager, didDiscoverPeripheral: CBPeripheral, advertisementData: Map<Any?, *>, RSSI: NSNumber) {
            val strap = Strap(didDiscoverPeripheral.identifier.UUIDString, didDiscoverPeripheral.name ?: return)
            _state.update { s -> if (s.found.any { it.id == strap.id }) s else s.copy(found = s.found + strap) }
        }

        override fun centralManager(central: CBCentralManager, didConnectPeripheral: CBPeripheral) {
            _state.update { it.copy(connected = true) }
            didConnectPeripheral.discoverServices(listOf(service))
        }

        @ObjCSignatureOverride
        override fun centralManager(central: CBCentralManager, didDisconnectPeripheral: CBPeripheral, error: NSError?) {
            _state.update { it.copy(connected = false, bpm = null) }
            if (wanted == didDisconnectPeripheral.identifier.UUIDString) central.connectPeripheral(didDisconnectPeripheral, null)
        }

        override fun peripheral(peripheral: CBPeripheral, didDiscoverServices: NSError?) {
            peripheral.services.orEmpty().filterIsInstance<CBService>().forEach { peripheral.discoverCharacteristics(listOf(beats), it) }
        }

        @ObjCSignatureOverride
        override fun peripheral(peripheral: CBPeripheral, didDiscoverCharacteristicsForService: CBService, error: NSError?) {
            didDiscoverCharacteristicsForService.characteristics.orEmpty().filterIsInstance<CBCharacteristic>().filter { it.UUID == beats }.forEach { peripheral.setNotifyValue(true, it) }
        }

        @ObjCSignatureOverride
        override fun peripheral(peripheral: CBPeripheral, didUpdateValueForCharacteristic: CBCharacteristic, error: NSError?) {
            val message = didUpdateValueForCharacteristic.value?.toBytes() ?: return
            _state.update { it.copy(bpm = heartRateIn(message)) }
        }
    }

    @OptIn(ExperimentalForeignApi::class)
    private fun NSData.toBytes(): ByteArray = ByteArray(length.toInt()).also { b -> if (b.isNotEmpty()) b.usePinned { memcpy(it.addressOf(0), bytes, length) } }
}
