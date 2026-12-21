package dev.watchlink.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

internal data class FaceCrop(
    val zoom: Float = 1f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
) {
    fun normalized() = FaceCrop(
        zoom = zoom.coerceIn(1f, 3f),
        offsetX = offsetX.coerceIn(-0.75f, 0.75f),
        offsetY = offsetY.coerceIn(-0.75f, 0.75f),
    )
}

internal object WatchAppearanceIdentity {
    /** Derives a private local profile key from the trusted pairing key, never from the BLE address. */
    fun profileKey(trustedPublicKey: String?): String? {
        val value = trustedPublicKey?.takeIf(String::isNotBlank) ?: return null
        return MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .take(16)
            .joinToString("") { "%02x".format(it) }
    }
}

internal class WatchAppearanceStore(context: Context) {
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences("watchlink_appearance", Context.MODE_PRIVATE)

    fun alias(profileKey: String?): String = key(profileKey)?.let { preferences.getString("$it.alias", "") }.orEmpty()

    fun saveAlias(profileKey: String?, value: String) {
        val scoped = key(profileKey) ?: return
        preferences.edit().putString("$scoped.alias", value.trim().take(48)).apply()
    }

    fun crop(profileKey: String?): FaceCrop {
        val scoped = key(profileKey) ?: return FaceCrop()
        return FaceCrop(
            zoom = preferences.getFloat("$scoped.zoom", 1f),
            offsetX = preferences.getFloat("$scoped.offsetX", 0f),
            offsetY = preferences.getFloat("$scoped.offsetY", 0f),
        ).normalized()
    }

    fun hasFace(profileKey: String?): Boolean = key(profileKey)?.let { faceFile(it).isFile } == true

    fun loadFace(profileKey: String?): Bitmap? = key(profileKey)?.let { key ->
        runCatching { BitmapFactory.decodeFile(faceFile(key).absolutePath) }.getOrNull()
    }

    fun saveFace(profileKey: String?, bitmap: Bitmap, crop: FaceCrop): Boolean {
        val scoped = key(profileKey) ?: return false
        return runCatching {
            val directory = File(appContext.filesDir, "appearance/$scoped")
            check(directory.mkdirs() || directory.isDirectory)
            val destination = File(directory, "face-preview.jpg")
            val temporary = File(directory, "face-preview.tmp")
            FileOutputStream(temporary).use { output ->
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, output))
                output.fd.sync()
            }
            if (!temporary.renameTo(destination)) {
                destination.delete()
                check(temporary.renameTo(destination))
            }
            val normalized = crop.normalized()
            preferences.edit()
                .putFloat("$scoped.zoom", normalized.zoom)
                .putFloat("$scoped.offsetX", normalized.offsetX)
                .putFloat("$scoped.offsetY", normalized.offsetY)
                .putLong("$scoped.faceUpdatedAt", System.currentTimeMillis())
                .apply()
        }.isSuccess
    }

    fun deleteFace(profileKey: String?) {
        val scoped = key(profileKey) ?: return
        faceFile(scoped).delete()
        preferences.edit()
            .remove("$scoped.zoom")
            .remove("$scoped.offsetX")
            .remove("$scoped.offsetY")
            .remove("$scoped.faceUpdatedAt")
            .apply()
    }

    fun faceUpdatedAt(profileKey: String?): Long? = key(profileKey)?.let { scoped ->
        if (preferences.contains("$scoped.faceUpdatedAt")) preferences.getLong("$scoped.faceUpdatedAt", 0L) else null
    }

    private fun key(profileKey: String?): String? = profileKey?.takeIf { it.matches(Regex("[a-f0-9]{32}")) }
    private fun faceFile(profileKey: String) = File(appContext.filesDir, "appearance/$profileKey/face-preview.jpg")
}
