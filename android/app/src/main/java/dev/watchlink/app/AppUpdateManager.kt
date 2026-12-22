package dev.watchlink.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.app.PendingIntent
import android.content.pm.PackageInstaller
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Public release repository. Each stable release must include a WatchLink-android.apk asset. */
internal object AppUpdateRepository {
    const val OWNER = "blossom0948"
    const val NAME = "WatchLink"
    const val APK_ASSET_NAME = "WatchLink-android.apk"
    const val MAX_APK_BYTES = 200L * 1024L * 1024L
}

internal data class AppUpdateRelease(
    val version: String,
    val title: String,
    val notes: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val sha256: String?,
)

internal sealed interface AppUpdateCheck {
    data class Current(val installedVersion: String, val latestVersion: String) : AppUpdateCheck
    data class Available(val installedVersion: String, val release: AppUpdateRelease) : AppUpdateCheck
}

internal object AppUpdateManager {
    suspend fun checkLatest(context: Context): AppUpdateCheck = withContext(Dispatchers.IO) {
        val owner = AppUpdateRepository.OWNER
        val repository = AppUpdateRepository.NAME
        require(owner.isNotBlank() && repository.isNotBlank()) {
            "업데이트 저장소 주소를 아직 연결하지 않았습니다."
        }
        require(owner.matches(Regex("[A-Za-z0-9_.-]+")) && repository.matches(Regex("[A-Za-z0-9_.-]+"))) {
            "GitHub 저장소 주소 형식이 올바르지 않습니다."
        }
        val url = URL("https://api.github.com/repos/$owner/$repository/releases/latest")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 18_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("User-Agent", "WatchLink-Android-Updater")
        }
        try {
            val responseCode = connection.responseCode
            if (responseCode !in 200..299) throw IllegalStateException(
                when (responseCode) {
                    404 -> "공개 업데이트 저장소 또는 최신 Release를 찾지 못했습니다."
                    403, 429 -> "GitHub 요청 한도에 도달했습니다. 잠시 뒤 다시 확인해 주세요."
                    else -> "업데이트 정보를 가져오지 못했습니다. (HTTP $responseCode)"
                }
            )
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            require(body.length <= 1_000_000) { "업데이트 정보가 예상보다 큽니다." }
            val installedVersion = context.packageManager
                .getPackageInfo(context.packageName, 0).versionName.orEmpty()
            parseLatestRelease(body, installedVersion, owner, repository)
        } finally {
            connection.disconnect()
        }
    }

    suspend fun downloadAndVerify(context: Context, release: AppUpdateRelease, onProgress: (Int) -> Unit): File =
        withContext(Dispatchers.IO) {
            val uri = Uri.parse(release.downloadUrl)
            require(uri.scheme == "https" && uri.host == "github.com") { "신뢰할 수 없는 업데이트 주소입니다." }
            require(release.sizeBytes in 1..AppUpdateRepository.MAX_APK_BYTES) { "APK 파일 크기가 허용 범위를 벗어났습니다." }
            val directory = File(context.cacheDir, "updates").apply { mkdirs() }
            val partial = File(directory, "WatchLink-update.apk.part")
            val apk = File(directory, "WatchLink-update.apk")
            val requestUrl = cacheBustedDownloadUrl(release.downloadUrl)
            val connection = (URL(requestUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("Accept", "application/octet-stream")
                setRequestProperty("User-Agent", "WatchLink-Android-Updater")
            }
            try {
                val code = connection.responseCode
                require(code in 200..299) { "APK 다운로드에 실패했습니다. (HTTP $code)" }
                require(connection.url.protocol == "https" && connection.url.host in setOf(
                    "github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com",
                )) { "APK 다운로드가 신뢰할 수 있는 HTTPS 주소를 벗어났습니다." }
                val expectedBytes = release.sizeBytes
                var received = 0L
                connection.inputStream.use { input ->
                    FileOutputStream(partial).use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            received += count
                            require(received <= AppUpdateRepository.MAX_APK_BYTES && received <= expectedBytes) {
                                "APK 파일이 서버에 기록된 크기를 초과했습니다."
                            }
                            output.write(buffer, 0, count)
                            onProgress(((received * 100) / expectedBytes).toInt().coerceIn(0, 100))
                        }
                        output.fd.sync()
                    }
                }
                require(received == expectedBytes) { "다운로드한 APK 크기가 GitHub Release 기록과 일치하지 않습니다." }
                if (release.sha256 != null) {
                    require(sha256(partial) == release.sha256) { "APK SHA-256 검증에 실패했습니다." }
                }
                verifyInstalledAppSignature(context, partial)
                if (apk.exists()) apk.delete()
                require(partial.renameTo(apk)) { "받은 APK 파일을 준비하지 못했습니다." }
                onProgress(100)
                apk
            } catch (error: Exception) {
                partial.delete()
                throw error
            } finally {
                connection.disconnect()
            }
        }

    fun openInstaller(context: Context, apk: File): Boolean {
        require(apk.isFile && apk.length() > 0) { "설치할 업데이트 파일이 없습니다." }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return false
        }
        val installer = context.packageManager.packageInstaller
        val parameters = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apk.length())
        }
        val sessionId = installer.createSession(parameters)
        try {
            installer.openSession(sessionId).use { session ->
                apk.inputStream().buffered().use { input ->
                    session.openWrite("watchlink-update.apk", 0, apk.length()).use { output ->
                        input.copyTo(output)
                        session.fsync(output)
                    }
                }
                val statusIntent = Intent(context, AppUpdateInstallReceiver::class.java)
                val statusPendingIntent = PendingIntent.getBroadcast(
                    context,
                    sessionId,
                    statusIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                )
                session.commit(statusPendingIntent.intentSender)
            }
        } catch (error: Exception) {
            runCatching { installer.abandonSession(sessionId) }
            throw error
        }
        return true
    }

    internal fun parseLatestRelease(
        json: String,
        installedVersion: String,
        owner: String,
        repository: String,
    ): AppUpdateCheck {
        val root = JSONObject(json)
        require(!root.optBoolean("draft", false) && !root.optBoolean("prerelease", false)) {
            "안정 Release가 아닙니다."
        }
        val latest = normalizeVersion(root.getString("tag_name"))
        val installed = normalizeVersion(installedVersion)
        val assets = root.getJSONArray("assets")
        var selected: JSONObject? = null
        for (index in 0 until assets.length()) {
            val asset = assets.getJSONObject(index)
            if (asset.optString("name") == AppUpdateRepository.APK_ASSET_NAME) {
                selected = asset
                break
            }
        }
        val asset = selected ?: throw IllegalStateException("최신 Release에 ${AppUpdateRepository.APK_ASSET_NAME} 파일이 없습니다.")
        val downloadUrl = asset.getString("browser_download_url")
        val parsed = java.net.URI(downloadUrl)
        require(parsed.scheme == "https" && parsed.host == "github.com" &&
            parsed.path.startsWith("/$owner/$repository/releases/download/")) {
            "Release APK 주소가 설정된 저장소와 일치하지 않습니다."
        }
        val size = asset.getLong("size")
        require(size in 1..AppUpdateRepository.MAX_APK_BYTES) { "Release APK 크기가 유효하지 않습니다." }
        val digestValue = asset.optString("digest").takeIf { it.startsWith("sha256:") }
            ?.removePrefix("sha256:")?.lowercase()
        if (digestValue != null) require(digestValue.matches(Regex("[0-9a-f]{64}"))) { "Release SHA-256 형식이 올바르지 않습니다." }
        val release = AppUpdateRelease(
            version = latest,
            title = root.optString("name").ifBlank { "WatchLink $latest" },
            notes = root.optString("body").trim(),
            downloadUrl = downloadUrl,
            sizeBytes = size,
            sha256 = digestValue,
        )
        return if (compareVersions(latest, installed) > 0) AppUpdateCheck.Available(installed, release)
        else AppUpdateCheck.Current(installed, latest)
    }

    internal fun cacheBustedDownloadUrl(url: String): String {
        val hasDownloadParameter = url.substringAfter('?', "").substringBefore('#')
            .split('&').any { it.substringBefore('=') == "download" }
        if (hasDownloadParameter) return url
        return url + if ('?' in url) "&download=1" else "?download=1"
    }

    internal fun compareVersions(left: String, right: String): Int {
        val leftParts = normalizeVersion(left).split('.').map(String::toLong)
        val rightParts = normalizeVersion(right).split('.').map(String::toLong)
        val count = maxOf(leftParts.size, rightParts.size)
        for (index in 0 until count) {
            val difference = (leftParts.getOrNull(index) ?: 0L).compareTo(rightParts.getOrNull(index) ?: 0L)
            if (difference != 0) return difference
        }
        return 0
    }

    internal fun currentVersionStatus(installedVersion: String, latestVersion: String): String =
        if (compareVersions(installedVersion, latestVersion) > 0) {
            "설치된 빌드가 최신 공개 버전보다 새롭습니다 · $installedVersion"
        } else {
            "최신 버전입니다 · $latestVersion"
        }

    private fun normalizeVersion(value: String): String {
        val normalized = value.trim().removePrefix("v").removePrefix("V")
        require(normalized.matches(Regex("\\d+(\\.\\d+){1,3}"))) { "버전 형식이 올바르지 않습니다: $value" }
        return normalized
    }

    private fun verifyInstalledAppSignature(context: Context, apk: File) {
        val flags = android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES
        val manager = context.packageManager
        val installed = manager.getPackageInfo(context.packageName, flags)
        val archive = manager.getPackageArchiveInfo(apk.absolutePath, flags)
            ?: throw IllegalStateException("다운로드한 파일이 Android APK가 아닙니다.")
        require(archive.packageName == context.packageName) { "다운로드한 APK의 앱 ID가 WatchLink와 다릅니다." }
        require(archive.longVersionCode > installed.longVersionCode) { "다운로드한 APK가 현재 버전보다 새 버전이 아닙니다." }
        val installedSigners = installed.signingInfo?.apkContentsSigners?.map { sha256(it.toByteArray()) }?.sorted()
        val archiveSigners = archive.signingInfo?.apkContentsSigners?.map { sha256(it.toByteArray()) }?.sorted()
        require(installedSigners != null && installedSigners.isNotEmpty() && installedSigners == archiveSigners) {
            "APK 서명이 현재 WatchLink 설치본과 달라 업데이트를 중단했습니다."
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(it) }
}
