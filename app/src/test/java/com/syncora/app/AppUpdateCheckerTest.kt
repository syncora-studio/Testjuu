package com.syncora.app

import com.syncora.app.data.AppUpdateChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppUpdateCheckerTest {

    @Test
    fun `detects newer buildNumber from version json`() {
        val json = """
            {
              "version": "1.2",
              "buildNumber": 42,
              "apkUrl": "https://github.com/syncora-studio/syncora/releases/latest/download/Syncora-release.apk",
              "releaseUrl": "https://github.com/syncora-studio/syncora/releases/latest",
              "notes": "Cleaner player & share target"
            }
        """.trimIndent()
        val info = AppUpdateChecker.parseIfNewer(json, localBuildNumber = 40, localVersionName = "1.0")
        assertNotNull(info)
        assertEquals(42, info?.buildNumber)
        assertEquals("1.2", info?.version)
        assertEquals(
            "https://github.com/syncora-studio/syncora/releases/latest/download/Syncora-release.apk",
            info?.downloadUrl
        )
    }

    @Test
    fun `accepts trusted syncora GitHub Pages download URLs`() {
        val pagesUrl = "https://syncora-studio.github.io/syncora/version.json"
        assertEquals(pagesUrl, AppUpdateChecker.sanitizeAllowedUrl(pagesUrl))
        assertNull(AppUpdateChecker.sanitizeAllowedUrl("https://evil.github.io/syncora/Syncora.apk"))
    }

    @Test
    fun `ignores same or older buildNumber`() {
        val json = """{"version":"1.0","buildNumber":40,"apkUrl":"https://github.com/syncora-studio/syncora/releases/latest/download/Syncora-debug.apk"}"""
        assertNull(AppUpdateChecker.parseIfNewer(json, localBuildNumber = 40, localVersionName = "1.0"))
        assertNull(AppUpdateChecker.parseIfNewer(json, localBuildNumber = 50, localVersionName = "1.0"))
    }

    @Test
    fun `falls back safely when download url points to untrusted host`() {
        val json = """
            {
              "version": "2.0",
              "buildNumber": 99,
              "apkUrl": "https://evil.example.com/fake.apk",
              "releaseUrl": "http://github.com/syncora-studio/syncora/releases/latest"
            }
        """.trimIndent()
        val info = AppUpdateChecker.parseIfNewer(json, localBuildNumber = 10, localVersionName = "1.0")
        assertNotNull(info)
        assertEquals(AppUpdateChecker.RELEASES_PAGE_URL, info?.downloadUrl)
    }

    @Test
    fun `compares semver strings accurately`() {
        assertEquals(0, AppUpdateChecker.compareSemver("v1.2.0", "1.2"))
        assertEquals(1, AppUpdateChecker.compareSemver("1.10.0", "1.2.9"))
        assertEquals(-1, AppUpdateChecker.compareSemver("1.2.0", "1.2.1"))
    }

    @Test
    fun `detects remote update on manual check or semver bump`() {
        val json = """{"version":"1.3.0","buildNumber":5,"apkUrl":"https://github.com/syncora-studio/syncora/releases/latest/download/Syncora-release.apk"}"""
        assertNull(AppUpdateChecker.parseIfNewer(json, localBuildNumber = 0, localVersionName = "1.3.0", forceManualCheck = false))
        val manual = AppUpdateChecker.parseIfNewer(json, localBuildNumber = 0, localVersionName = "1.3.0", forceManualCheck = true)
        assertNotNull(manual)
        assertEquals(5, manual?.buildNumber)

        val semverBump = AppUpdateChecker.parseIfNewer(json, localBuildNumber = 5, localVersionName = "1.2.0", forceManualCheck = false)
        assertNotNull(semverBump)
    }

    @Test
    fun `detects CI release automatically from local AI Studio build`() {
        val json = """{"version":"1.0.7","buildNumber":7,"apkUrl":"https://github.com/syncora-studio/syncora/releases/latest/download/Syncora-debug.apk"}"""
        val info = AppUpdateChecker.parseIfNewer(json, localBuildNumber = 0, localVersionName = "1.0", forceManualCheck = false)
        assertNotNull(info)
        assertEquals("1.0.7", info?.version)
        assertEquals(7, info?.buildNumber)
    }

    @Test
    fun `parses GitHub Releases API payload safely as fallback`() {
        val apiJson = """
            {
              "tag_name": "latest",
              "name": "Syncora v1.0.12 (Build #12)",
              "html_url": "https://github.com/syncora-studio/syncora/releases/tag/latest",
              "body": "Built-in browser & data saver",
              "assets": [
                {
                  "name": "Syncora-debug.apk",
                  "browser_download_url": "https://github.com/syncora-studio/syncora/releases/download/latest/Syncora-debug.apk"
                }
              ]
            }
        """.trimIndent()
        val info = AppUpdateChecker.parseGitHubReleaseJson(apiJson, localBuildNumber = 0, localVersionName = "1.0")
        assertNotNull(info)
        assertEquals("1.0.12", info?.version)
        assertEquals(12, info?.buildNumber)
        assertEquals(
            "https://github.com/syncora-studio/syncora/releases/download/latest/Syncora-debug.apk",
            info?.downloadUrl
        )
    }
}
