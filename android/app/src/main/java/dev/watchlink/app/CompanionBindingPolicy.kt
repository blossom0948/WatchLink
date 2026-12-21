package dev.watchlink.app

import android.companion.CompanionDeviceManager
import android.os.Build

/** Only an association for the currently authenticated BLE peer can authorize a call UI. */
internal object CompanionBindingPolicy {
    @Suppress("DEPRECATION")
    fun isActivePeerAssociated(manager: CompanionDeviceManager, activePeerAddress: String?): Boolean {
        val addresses = runCatching {
            if (Build.VERSION.SDK_INT >= 33) manager.myAssociations.mapNotNull { it.deviceMacAddress?.toString() }
            else manager.associations
        }.getOrDefault(emptyList())
        return matchesActivePeer(activePeerAddress, addresses)
    }

    fun matchesActivePeer(activePeerAddress: String?, associatedAddresses: Iterable<String>): Boolean {
        val active = activePeerAddress?.trim()?.takeIf(String::isNotEmpty) ?: return false
        return associatedAddresses.any { it.trim().equals(active, ignoreCase = true) }
    }
}
