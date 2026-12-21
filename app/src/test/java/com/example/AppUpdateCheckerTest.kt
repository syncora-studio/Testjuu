package com.example

import com.example.data.AppUpdateChecker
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
              "apkUrl": "https://github.com/vedir12/Testjuu/releases/latest/download/PhaseSync-release.apk",
              "releaseUrl": "https://github.com/vedir12/Testjuu/releases/latest",
              "notes": "Cleaner player & share target"
            }
        """.trimIndent()
        val info = AppUpdateChecker.parseIfNewer(json, localBuildNumber = 40, localVersionName = "1.0")
        assertNotNull(info)
        assertEquals(42, info?.buildNumber)
        assertEquals("1.2", info?.version)
        assertEquals(
            "https://github.com/vedir12/Testjuu/releases/latest/download/PhaseSync-release.apk",
            info?.downloadUrl
        )
    }

    @Test
    fun `ignores same or older buildNumber`() {
        val json = """{"version":"1.0","buildNumber":40,"apkUrl":"https://github.com/vedir12/Testjuu/releases/latest/download/PhaseSync-debug.apk"}"""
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
              "releaseUrl": "http://github.com/vedir12/Testjuu/releases/latest"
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
        val json = """{"version":"1.3.0","buildNumber":5,"apkUrl":"https://github.com/vedir12/Testjuu/releases/latest/download/PhaseSync-release.apk"}"""
        assertNull(AppUpdateChecker.parseIfNewer(json, localBuildNumber = 0, localVersionName = "1.3.0", forceManualCheck = false))
        val manual = AppUpdateChecker.parseIfNewer(json, localBuildNumber = 0, localVersionName = "1.3.0", forceManualCheck = true)
        assertNotNull(manual)
        assertEquals(5, manual?.buildNumber)

        val semverBump = AppUpdateChecker.parseIfNewer(json, localBuildNumber = 5, localVersionName = "1.2.0", forceManualCheck = false)
        assertNotNull(semverBump)
    }
}
