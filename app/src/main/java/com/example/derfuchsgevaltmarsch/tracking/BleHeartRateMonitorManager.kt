package com.example.derfuchsgevaltmarsch.tracking

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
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
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

enum class BleHrConnectionStatus {
    DISCONNECTED,
    SCANNING,
    CONNECTING,
    CONNECTED_SYNCED,
}

data class DiscoveredHrDevice(
    val name: String,
    val address: String,
)

data class BleHrUiState(
    val status: BleHrConnectionStatus = BleHrConnectionStatus.DISCONNECTED,
    val connectedDeviceName: String? = null,
    val connectedDeviceAddress: String? = null,
    val liveHeartRateBpm: Int = 0,
    val hasReceivedHrSync: Boolean = false,
    val discoveredDevices: List<DiscoveredHrDevice> = emptyList(),
    val statusMessage: String? = null,
) {
    /**
     * True ONLY when an external BLE HR monitor is connected AND subscribed to the
     * standard Heart Rate Measurement characteristic (0x2A37).
     */
    val isHrEnabled: Boolean
        get() = status == BleHrConnectionStatus.CONNECTED_SYNCED
}

/**
 * Pure parser for the Bluetooth SIG Heart Rate Measurement characteristic (0x2A37).
 */
object HeartRateMeasurementParser {
    val HEART_RATE_SERVICE_UUID: UUID = UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb")
    val HEART_RATE_MEASUREMENT_CHAR_UUID: UUID = UUID.fromString("00002a37-0000-1000-8000-00805f9b34fb")
    val CLIENT_CHARACTERISTIC_CONFIG_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    /**
     * Parses BPM from a raw 0x2A37 characteristic payload (supports both UINT8 and UINT16 formats).
     * Returns `null` if the payload is malformed or out of physiological range (1..250 bpm).
     */
    fun parseHeartRateBpm(payload: ByteArray): Int? {
        if (payload.size < 2) return null
        val flags = payload[0].toInt() and 0xFF
        val isUint16 = (flags and 0x01) != 0
        val bpm = if (isUint16) {
            if (payload.size < 3) return null
            (payload[1].toInt() and 0xFF) or ((payload[2].toInt() and 0xFF) shl 8)
        } else {
            payload[1].toInt() and 0xFF
        }
        return bpm.takeIf { it in 1..250 }
    }
}

/**
 * Manages optional scanning, GATT connection, and live BPM streaming from external
 * Bluetooth Low Energy Heart Rate Monitors (chest straps, armbands, optical pods)
 * supporting the standard Bluetooth Heart Rate Service (0x180D).
 */
class BleHeartRateMonitorManager(context: Context) {

    private val appContext = context.applicationContext
    private val bluetoothManager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter?
        get() = bluetoothManager?.adapter

    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeGatt: BluetoothGatt? = null
    private var isScanning = false

    private val _state = MutableStateFlow(BleHrUiState())
    val state: StateFlow<BleHrUiState> = _state.asStateFlow()

    private val stopScanRunnable = Runnable {
        stopScan()
    }

    fun hasBlePermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_SCAN) ==
                PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    @SuppressLint("MissingPermission")
    fun startScan() {
        val adapter = bluetoothAdapter
        if (adapter == null) {
            _state.value = _state.value.copy(statusMessage = "Bluetooth is not supported on this phone.")
            return
        }
        if (!adapter.isEnabled) {
            _state.value = _state.value.copy(statusMessage = "Turn on Bluetooth to scan for HR monitors.")
            return
        }
        if (!hasBlePermissions()) {
            _state.value = _state.value.copy(statusMessage = "Bluetooth permission required to scan HR monitors.")
            return
        }

        val scanner = adapter.bluetoothLeScanner
        if (scanner == null) {
            _state.value = _state.value.copy(statusMessage = "BLE scanner unavailable.")
            return
        }

        stopScan()
        try {
            val filter = ScanFilter.Builder()
                .setServiceUuid(ParcelUuid(HeartRateMeasurementParser.HEART_RATE_SERVICE_UUID))
                .build()
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build()

            isScanning = true
            _state.value = _state.value.copy(
                status = if (_state.value.isHrEnabled) {
                    BleHrConnectionStatus.CONNECTED_SYNCED
                } else {
                    BleHrConnectionStatus.SCANNING
                },
                discoveredDevices = emptyList(),
                statusMessage = "Scanning for BLE heart rate monitors...",
            )

            scanner.startScan(listOf(filter), settings, scanCallback)
            mainHandler.removeCallbacks(stopScanRunnable)
            mainHandler.postDelayed(stopScanRunnable, SCAN_TIMEOUT_MS)
        } catch (_: SecurityException) {
            isScanning = false
            _state.value = _state.value.copy(
                status = BleHrConnectionStatus.DISCONNECTED,
                statusMessage = "Bluetooth scan permission denied.",
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        mainHandler.removeCallbacks(stopScanRunnable)
        if (!isScanning) return
        isScanning = false
        try {
            bluetoothAdapter?.bluetoothLeScanner?.stopScan(scanCallback)
        } catch (_: Exception) {
        }
        if (_state.value.status == BleHrConnectionStatus.SCANNING) {
            val found = _state.value.discoveredDevices.size
            _state.value = _state.value.copy(
                status = BleHrConnectionStatus.DISCONNECTED,
                statusMessage = if (found == 0) {
                    "No BLE HR monitors found. Ensure strap/sensor is awake."
                } else {
                    "Select a sensor below to connect."
                },
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun connect(address: String, displayName: String? = null) {
        stopScan()
        val adapter = bluetoothAdapter ?: return
        if (!hasBlePermissions()) {
            _state.value = _state.value.copy(statusMessage = "Bluetooth connect permission required.")
            return
        }

        disconnectInternal(clearMessage = false)

        try {
            val device = adapter.getRemoteDevice(address)
            val resolvedName = displayName?.takeIf { it.isNotBlank() }
                ?: runCatching { device.name }.getOrNull()?.takeIf { it.isNotBlank() }
                ?: "HR Monitor"

            _state.value = _state.value.copy(
                status = BleHrConnectionStatus.CONNECTING,
                connectedDeviceName = resolvedName,
                connectedDeviceAddress = address,
                liveHeartRateBpm = 0,
                hasReceivedHrSync = false,
                statusMessage = "Connecting to $resolvedName...",
            )

            activeGatt = device.connectGatt(appContext, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        } catch (_: Exception) {
            _state.value = _state.value.copy(
                status = BleHrConnectionStatus.DISCONNECTED,
                connectedDeviceName = null,
                connectedDeviceAddress = null,
                liveHeartRateBpm = 0,
                hasReceivedHrSync = false,
                statusMessage = "Failed to connect to HR monitor.",
            )
        }
    }

    fun disconnect() {
        stopScan()
        disconnectInternal(clearMessage = true)
    }

    @SuppressLint("MissingPermission")
    private fun disconnectInternal(clearMessage: Boolean) {
        try {
            activeGatt?.disconnect()
            activeGatt?.close()
        } catch (_: Exception) {
        }
        activeGatt = null
        _state.value = _state.value.copy(
            status = BleHrConnectionStatus.DISCONNECTED,
            connectedDeviceName = null,
            connectedDeviceAddress = null,
            liveHeartRateBpm = 0,
            hasReceivedHrSync = false,
            statusMessage = if (clearMessage) null else _state.value.statusMessage,
        )
    }

    fun release() {
        stopScan()
        disconnectInternal(clearMessage = true)
    }

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device ?: return
            val address = device.address ?: return
            val name = result.scanRecord?.deviceName
                ?: runCatching { device.name }.getOrNull()
                ?: "BLE HR Sensor"

            val existing = _state.value.discoveredDevices
            if (existing.none { it.address == address }) {
                _state.value = _state.value.copy(
                    discoveredDevices = existing + DiscoveredHrDevice(name = name, address = address),
                )
            }
        }

        override fun onScanFailed(errorCode: Int) {
            isScanning = false
            _state.value = _state.value.copy(
                status = BleHrConnectionStatus.DISCONNECTED,
                statusMessage = "BLE scan failed (code $errorCode).",
            )
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                disconnectInternal(clearMessage = false)
                _state.value = _state.value.copy(
                    statusMessage = "HR monitor disconnected.",
                )
                return
            }

            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    _state.value = _state.value.copy(
                        statusMessage = "Syncing Heart Rate service...",
                    )
                    gatt.discoverServices()
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    disconnectInternal(clearMessage = false)
                    _state.value = _state.value.copy(
                        statusMessage = "HR monitor disconnected.",
                    )
                }
            }
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                disconnectInternal(clearMessage = false)
                _state.value = _state.value.copy(statusMessage = "Could not discover HR service.")
                return
            }

            val hrService = gatt.getService(HeartRateMeasurementParser.HEART_RATE_SERVICE_UUID)
            val hrChar = hrService?.getCharacteristic(HeartRateMeasurementParser.HEART_RATE_MEASUREMENT_CHAR_UUID)
            if (hrChar == null) {
                disconnectInternal(clearMessage = false)
                _state.value = _state.value.copy(
                    statusMessage = "Device does not provide standard BLE Heart Rate Service.",
                )
                return
            }

            gatt.setCharacteristicNotification(hrChar, true)
            val cccd = hrChar.getDescriptor(HeartRateMeasurementParser.CLIENT_CHARACTERISTIC_CONFIG_UUID)
            if (cccd != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    gatt.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                } else {
                    @Suppress("DEPRECATION")
                    cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    @Suppress("DEPRECATION")
                    gatt.writeDescriptor(cccd)
                }
            } else {
                // Some minimal sensors stream notifications without CCCD descriptor write
                markSynced()
            }
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int,
        ) {
            if (descriptor.uuid == HeartRateMeasurementParser.CLIENT_CHARACTERISTIC_CONFIG_UUID &&
                status == BluetoothGatt.GATT_SUCCESS
            ) {
                markSynced()
            }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            if (characteristic.uuid == HeartRateMeasurementParser.HEART_RATE_MEASUREMENT_CHAR_UUID) {
                handleHeartRatePayload(value)
            }
        }

        @Deprecated("Deprecated in API 33")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
        ) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU &&
                characteristic.uuid == HeartRateMeasurementParser.HEART_RATE_MEASUREMENT_CHAR_UUID
            ) {
                @Suppress("DEPRECATION")
                val bytes = characteristic.value ?: return
                handleHeartRatePayload(bytes)
            }
        }
    }

    private fun markSynced() {
        val deviceName = _state.value.connectedDeviceName ?: "HR Monitor"
        _state.value = _state.value.copy(
            status = BleHrConnectionStatus.CONNECTED_SYNCED,
            hasReceivedHrSync = true,
            statusMessage = "Synced to $deviceName",
        )
    }

    private fun handleHeartRatePayload(payload: ByteArray) {
        val bpm = HeartRateMeasurementParser.parseHeartRateBpm(payload) ?: return
        val deviceName = _state.value.connectedDeviceName ?: "HR Monitor"
        _state.value = _state.value.copy(
            status = BleHrConnectionStatus.CONNECTED_SYNCED,
            liveHeartRateBpm = bpm,
            hasReceivedHrSync = true,
            statusMessage = "Synced to $deviceName",
        )
    }

    companion object {
        private const val SCAN_TIMEOUT_MS = 12_000L
    }
}
