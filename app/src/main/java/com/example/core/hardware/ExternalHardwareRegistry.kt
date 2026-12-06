package com.example.core.hardware

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.usb.UsbManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.core.model.ExternalDeviceDescriptor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Extensible plugin interface for external scientific instrumentation.
 */
interface ExternalSensorPlugin {
    val pluginId: String
    val capabilityName: String
    val supportedTransports: List<String>
    val units: String
    val limitations: String
    fun supportsDevice(deviceName: String, vendorId: Int? = null, productId: Int? = null): Boolean
}

class ExternalMagnetometerPlugin : ExternalSensorPlugin {
    override val pluginId = "ext_mag"
    override val capabilityName = "External Fluxgate / 3-Axis Magnetometer"
    override val supportedTransports = listOf("BLE GATT", "USB Serial")
    override val units = "nT / µT"
    override val limitations = "Requires compatible external BLE/USB magnetometer hardware."
    override fun supportsDevice(deviceName: String, vendorId: Int?, productId: Int?) =
        deviceName.contains("mag", ignoreCase = true) || deviceName.contains("flux", ignoreCase = true)
}

class ExternalRfSdrPlugin : ExternalSensorPlugin {
    override val pluginId = "ext_rf_sdr"
    override val capabilityName = "External RF Spectrum Analyzer / SDR Receiver"
    override val supportedTransports = listOf("USB OTG", "Wi-Fi Local Gateway")
    override val units = "dBm / Hz"
    override val limitations = "Built-in smartphone sensors CANNOT measure arbitrary RF spectrum. Requires RTL-SDR / HackRF / compatible external analyzer."
    override fun supportsDevice(deviceName: String, vendorId: Int?, productId: Int?) =
        vendorId == 0x0BDA || deviceName.contains("sdr", ignoreCase = true) || deviceName.contains("rf", ignoreCase = true)
}

class ExternalAirQualityPlugin : ExternalSensorPlugin {
    override val pluginId = "ext_aq"
    override val capabilityName = "External Air Quality / PM2.5 / CO₂ / Gas Monitor"
    override val supportedTransports = listOf("BLE GATT", "USB Serial", "Wi-Fi Gateway")
    override val units = "µg/m³, ppm"
    override val limitations = "Smartphones lack particulate, gas, or VOC sensors without external hardware."
    override fun supportsDevice(deviceName: String, vendorId: Int?, productId: Int?) =
        deviceName.contains("air", ignoreCase = true) || deviceName.contains("co2", ignoreCase = true) || deviceName.contains("pm", ignoreCase = true)
}

class ExternalRadiationPlugin : ExternalSensorPlugin {
    override val pluginId = "ext_rad"
    override val capabilityName = "External Geiger / Gamma Scintillation Detector"
    override val supportedTransports = listOf("BLE", "USB OTG")
    override val units = "CPM / µSv/h"
    override val limitations = "Dedicated external radiation detector required."
    override fun supportsDevice(deviceName: String, vendorId: Int?, productId: Int?) =
        deviceName.contains("rad", ignoreCase = true) || deviceName.contains("geiger", ignoreCase = true)
}

class ExternalThermalCameraPlugin : ExternalSensorPlugin {
    override val pluginId = "ext_thermal"
    override val capabilityName = "External LWIR Thermal Camera"
    override val supportedTransports = listOf("USB OTG")
    override val units = "°C (radiometric)"
    override val limitations = "Standard smartphone RGB cameras are NOT thermal cameras. External LWIR module required."
    override fun supportsDevice(deviceName: String, vendorId: Int?, productId: Int?) =
        deviceName.contains("thermal", ignoreCase = true) || deviceName.contains("flir", ignoreCase = true) || deviceName.contains("seek", ignoreCase = true)
}

/**
 * Discovers real USB OTG devices via UsbManager and BLE devices via BluetoothLeScanner.
 * Never fabricates connected hardware or fake sensor streams.
 */
class ExternalHardwareRegistry(private val context: Context) {
    val plugins: List<ExternalSensorPlugin> = listOf(
        ExternalMagnetometerPlugin(),
        ExternalRfSdrPlugin(),
        ExternalAirQualityPlugin(),
        ExternalRadiationPlugin(),
        ExternalThermalCameraPlugin()
    )

    private val _discoveredDevices = MutableStateFlow<List<ExternalDeviceDescriptor>>(emptyList())
    val discoveredDevices: StateFlow<List<ExternalDeviceDescriptor>> = _discoveredDevices.asStateFlow()

    private val _isScanningBle = MutableStateFlow(false)
    val isScanningBle: StateFlow<Boolean> = _isScanningBle.asStateFlow()

    private val _statusMessage = MutableStateFlow("Ready to scan USB OTG and Bluetooth LE buses.")
    val statusMessage: StateFlow<String> = _statusMessage.asStateFlow()

    private var scanCallback: ScanCallback? = null

    fun hasBleScanPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun scanUsbDevices() {
        val usbManager = context.getSystemService(Context.USB_SERVICE) as? UsbManager
        if (usbManager == null) {
            _statusMessage.value = "USB Host service unavailable on this device."
            return
        }
        val usbList = usbManager.deviceList.values.map { dev ->
            val name = dev.productName ?: dev.deviceName
            val matchedPlugin = plugins.firstOrNull { it.supportsDevice(name, dev.vendorId, dev.productId) }
            ExternalDeviceDescriptor(
                id = "usb_${dev.deviceId}",
                name = name,
                transport = "USB OTG (VID:${dev.vendorId.toString(16)} PID:${dev.productId.toString(16)})",
                capabilityType = matchedPlugin?.capabilityName ?: "Generic USB Peripheral (Class ${dev.deviceClass})",
                addressOrPort = dev.deviceName,
                isConnected = true,
                units = matchedPlugin?.units ?: "Raw USB frames",
                calibrationStatus = "Hardware-dependent",
                limitations = matchedPlugin?.limitations ?: "No specialized plugin matched this USB descriptor yet.",
                latestReadingText = "USB attached — protocol handshake required"
            )
        }
        val nonUsb = _discoveredDevices.value.filterNot { it.id.startsWith("usb_") }
        _discoveredDevices.value = usbList + nonUsb
        _statusMessage.value = if (usbList.isEmpty()) {
            "No USB OTG instrumentation attached."
        } else {
            "Detected ${usbList.size} USB OTG device(s)."
        }
    }

    @SuppressLint("MissingPermission")
    fun startBleScan() {
        if (!hasBleScanPermission()) {
            _statusMessage.value = "Bluetooth scan/connect permission required to discover BLE instruments."
            return
        }
        val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter: BluetoothAdapter? = bm?.adapter
        val scanner = adapter?.bluetoothLeScanner
        if (adapter == null || !adapter.isEnabled || scanner == null) {
            _statusMessage.value = "Bluetooth adapter is disabled or unavailable."
            return
        }

        stopBleScan()
        val foundMap = linkedMapOf<String, ExternalDeviceDescriptor>()
        _discoveredDevices.value.filter { it.id.startsWith("usb_") }.forEach { foundMap[it.id] = it }

        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val dev = result.device
                val devName = runCatching { dev.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Unnamed BLE Device"
                val matched = plugins.firstOrNull { it.supportsDevice(devName) }
                val desc = ExternalDeviceDescriptor(
                    id = "ble_${dev.address}",
                    name = devName,
                    transport = "Bluetooth Low Energy (${result.rssi} dBm)",
                    capabilityType = matched?.capabilityName ?: "BLE Peripheral (GATT inspection needed)",
                    addressOrPort = dev.address,
                    isConnected = false,
                    units = matched?.units ?: "GATT Characteristics",
                    calibrationStatus = "Unpaired",
                    limitations = matched?.limitations ?: "Requires GATT Environmental Sensing (0x181A) or plugin adapter.",
                    latestReadingText = "RSSI ${result.rssi} dBm (advertising)"
                )
                foundMap[desc.id] = desc
                _discoveredDevices.value = foundMap.values.toList()
            }

            override fun onScanFailed(errorCode: Int) {
                _isScanningBle.value = false
                _statusMessage.value = "BLE scan failed (error code $errorCode)."
            }
        }
        scanCallback = cb
        runCatching {
            scanner.startScan(cb)
            _isScanningBle.value = true
            _statusMessage.value = "Scanning nearby Bluetooth LE instruments..."
        }.onFailure {
            _isScanningBle.value = false
            _statusMessage.value = "Unable to start BLE scan: ${it.localizedMessage}"
        }
    }

    @SuppressLint("MissingPermission")
    fun stopBleScan() {
        val cb = scanCallback ?: return
        val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        runCatching { bm?.adapter?.bluetoothLeScanner?.stopScan(cb) }
        scanCallback = null
        _isScanningBle.value = false
    }
}
