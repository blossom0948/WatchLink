package dev.watchlink.app

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

internal object NotificationAppPolicy {
    private val excludedPackageTokens = listOf("bank", "wallet", "auth", "otp", "pay", "security")

    fun isSensitive(packageName: String): Boolean =
        excludedPackageTokens.any { token -> packageName.contains(token, ignoreCase = true) }

    /** Returns user-launchable apps without requesting the broad QUERY_ALL_PACKAGES permission. */
    fun launchablePackages(context: Context): Set<String> {
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val matches = runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                context.packageManager.queryIntentActivities(
                    launcherIntent,
                    PackageManager.ResolveInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.queryIntentActivities(launcherIntent, 0)
            }
        }.getOrDefault(emptyList())
        return matches.asSequence()
            .mapNotNull { it.activityInfo?.packageName }
            .filterNot(::isSensitive)
            .toSet()
    }
}
