package dev.watchlink.app

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager

internal data class UsbDeviceSummary(
    val displayName: String,
    val vendorId: Int,
    val productId: Int,
    val interfaceCount: Int,
    val deviceClass: Int,
)

internal data class UsbHostSnapshot(
    val hostSupported: Boolean,
    val devices: List<UsbDeviceSummary>,
)

/** Read-only USB enumeration for the optional dongle research track. */
internal object UsbHostDiagnostics {
    fun inspect(context: Context): UsbHostSnapshot {
        val hostSupported = context.packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST)
        if (!hostSupported) return UsbHostSnapshot(hostSupported = false, devices = emptyList())

        val manager = context.getSystemService(UsbManager::class.java)
        val devices = runCatching { manager?.deviceList?.values.orEmpty() }
            .getOrDefault(emptyList())
            .map(::summarize)
            .sortedWith(compareBy(UsbDeviceSummary::vendorId, UsbDeviceSummary::productId))
        return UsbHostSnapshot(hostSupported = true, devices = devices)
    }

    private fun summarize(device: UsbDevice): UsbDeviceSummary {
        val manufacturer = runCatching { device.manufacturerName }.getOrNull().orEmpty().trim()
        val product = runCatching { device.productName }.getOrNull().orEmpty().trim()
        val displayName = listOf(manufacturer, product)
            .filter(String::isNotBlank)
            .distinct()
            .joinToString(" ")
            .ifBlank { "이름을 제공하지 않는 USB 장치" }
        return UsbDeviceSummary(
            displayName = displayName,
            vendorId = device.vendorId,
            productId = device.productId,
            interfaceCount = device.interfaceCount,
            deviceClass = device.deviceClass,
        )
    }
}
