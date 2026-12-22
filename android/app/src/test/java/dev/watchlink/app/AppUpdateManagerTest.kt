package dev.watchlink.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateManagerTest {
    @Test
    fun comparesNumericVersionsInsteadOfLexicographicStrings() {
        assertTrue(AppUpdateManager.compareVersions("0.10.0", "0.9.9") > 0)
        assertTrue(AppUpdateManager.compareVersions("v1.0.0", "0.99.99") > 0)
        assertEquals(0, AppUpdateManager.compareVersions("1.2", "1.2.0"))
    }

    @Test
    fun currentStatusDistinguishesInstalledBuildAheadOfPublicRelease() {
        assertEquals(
            "설치된 빌드가 최신 공개 버전보다 새롭습니다 · 0.7.9",
            AppUpdateManager.currentVersionStatus("0.7.9", "0.7.6"),
        )
        assertEquals(
            "최신 버전입니다 · 0.7.9",
            AppUpdateManager.currentVersionStatus("0.7.9", "0.7.9"),
        )
    }

    @Test
    fun latestReleaseFindsNamedApkAndChecksum() {
        val check = AppUpdateManager.parseLatestRelease(
            json = """
                {
                  "tag_name":"v0.2.0",
                  "name":"WatchLink 0.2.0",
                  "body":"업데이트 내용",
                  "draft":false,
                  "prerelease":false,
                  "assets":[{
                    "name":"WatchLink-android.apk",
                    "browser_download_url":"https://github.com/example/WatchLink/releases/download/v0.2.0/WatchLink-android.apk",
                    "size":1234,
                    "digest":"sha256:${"a".repeat(64)}"
                  }]
                }
            """.trimIndent(),
            installedVersion = "0.1.0",
            owner = "example",
            repository = "WatchLink",
        )
        assertTrue(check is AppUpdateCheck.Available)
        check as AppUpdateCheck.Available
        assertEquals("0.2.0", check.release.version)
        assertEquals("업데이트 내용", check.release.notes)
        assertEquals("a".repeat(64), check.release.sha256)
        assertEquals(
            "https://github.com/example/WatchLink/releases/download/v0.2.0/WatchLink-android.apk",
            check.release.downloadUrl,
        )
    }

    @Test
    fun sameOrOlderReleaseIsCurrent() {
        val check = AppUpdateManager.parseLatestRelease(
            json = """
                {"tag_name":"v0.1.0","assets":[{
                  "name":"WatchLink-android.apk",
                  "browser_download_url":"https://github.com/example/watchlink/releases/download/v0.1.0/WatchLink-android.apk",
                  "size":1234
                }]}
            """.trimIndent(),
            installedVersion = "0.1.0",
            owner = "example",
            repository = "watchlink",
        )
        assertTrue(check is AppUpdateCheck.Current)
    }

    @Test(expected = IllegalArgumentException::class)
    fun refusesReleaseAssetFromAnotherHost() {
        AppUpdateManager.parseLatestRelease(
            json = """
                {"tag_name":"v0.2.0","assets":[{
                  "name":"WatchLink-android.apk",
                  "browser_download_url":"https://example.com/WatchLink-android.apk",
                  "size":1234
                }]}
            """.trimIndent(),
            installedVersion = "0.1.0",
            owner = "example",
            repository = "watchlink",
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun refusesModifiedReleaseAssetUrlWithQueryParameters() {
        AppUpdateManager.parseLatestRelease(
            json = """
                {"tag_name":"v0.2.0","assets":[{
                  "name":"WatchLink-android.apk",
                  "browser_download_url":"https://github.com/example/WatchLink/releases/download/v0.2.0/WatchLink-android.apk?download=1",
                  "size":1234
                }]}
            """.trimIndent(),
            installedVersion = "0.1.0",
            owner = "example",
            repository = "WatchLink",
        )
    }
}
