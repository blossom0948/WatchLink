package dev.watchlink.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat

internal data class CallAccountOption(val key: String, val label: String)

internal object PhoneAccountSelectionPolicy {
    fun preferredKey(savedKey: String?, availableKeys: Collection<String>): String? =
        savedKey?.takeIf { it in availableKeys }
}

internal object PhoneAccountSelection {
    private const val PREFS = "watchlink_call_settings"
    private const val KEY = "outgoing_phone_account"

    fun accountKey(handle: PhoneAccountHandle): String =
        "${handle.componentName.flattenToString()}|${handle.id}"

    fun selectedKey(context: Context): String? = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getString(KEY, null)

    fun save(context: Context, key: String?) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
            if (key.isNullOrBlank()) remove(KEY) else putString(KEY, key)
        }.apply()
    }

    @Suppress("MissingPermission")
    fun available(context: Context): List<CallAccountOption> {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED)
            return emptyList()
        val telecom = context.getSystemService(TelecomManager::class.java) ?: return emptyList()
        return runCatching {
            telecom.callCapablePhoneAccounts.mapNotNull { handle ->
                val account = telecom.getPhoneAccount(handle) ?: return@mapNotNull null
                CallAccountOption(accountKey(handle), account.label.toString().take(60))
            }
        }.getOrDefault(emptyList())
    }

    @Suppress("MissingPermission")
    fun selectedHandle(context: Context): PhoneAccountHandle? {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED)
            return null
        val preferred = selectedKey(context) ?: return null
        val telecom = context.getSystemService(TelecomManager::class.java) ?: return null
        return runCatching {
            val handles = telecom.callCapablePhoneAccounts
            val currentKey = PhoneAccountSelectionPolicy.preferredKey(preferred, handles.map(::accountKey)) ?: return@runCatching null
            handles.firstOrNull { accountKey(it) == currentKey }
        }.getOrNull()
    }
}
