package com.example.data

import androidx.core.net.toUri
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class AppUpdateInfo(
    val version: String,
    val buildNumber: Int,
    val downloadUrl: String,
    val releaseUrl: String,
    val notes: String = ""
)

/**
 * Checks for newer GitHub Releases using Play-compliant read-only HTTPS metadata.
 * Opening the returned URL uses zero-permission Intent.ACTION_VIEW — never REQUEST_INSTALL_PACKAGES.
 */
object AppUpdateChecker {

    const val VERSION_FEED_URL = "https://syncora-studio.github.io/syncora/version.json"
    const val RELEASE_VERSION_FEED_URL = "https://github.com/syncora-studio/syncora/releases/latest/download/version.json"
    const val GITHUB_RELEASES_API_URL = "https://api.github.com/repos/syncora-studio/syncora/releases/latest"
    const val RELEASES_PAGE_URL = "https://github.com/syncora-studio/syncora/releases/latest"
    private const val ALLOWED_HOST_GITHUB = "github.com"
    private const val ALLOWED_HOST_PAGES = "syncora-studio.github.io"
    private const val ALLOWED_GITHUB_REPO_PREFIX = "/syncora-studio/syncora"
    private const val ALLOWED_PAGES_REPO_PREFIX = "/syncora"

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    suspend fun checkForUpdate(
        localBuildNumber: Int = BuildConfig.APP_BUILD_NUMBER,
        localVersionName: String = BuildConfig.VERSION_NAME,
        forceManualCheck: Boolean = false
    ): AppUpdateInfo? = withContext(Dispatchers.IO) {
        val effectiveLocalBuild = if (localBuildNumber > 0) {
            localBuildNumber
        } else if (BuildConfig.VERSION_CODE > 1) {
            BuildConfig.VERSION_CODE - 1
        } else {
            0
        }
        val ts = System.currentTimeMillis()
        for (feedUrl in listOf(VERSION_FEED_URL, RELEASE_VERSION_FEED_URL)) {
            val found = fetchFeed(feedUrl, ts, effectiveLocalBuild, localVersionName, forceManualCheck)
            if (found != null) return@withContext found
        }
        fetchGitHubReleaseApi(effectiveLocalBuild, localVersionName, forceManualCheck)
    }

    private fun fetchFeed(
        feedUrl: String,
        timestampMs: Long,
        localBuildNumber: Int,
        localVersionName: String,
        forceManualCheck: Boolean
    ): AppUpdateInfo? = try {
        val req = Request.Builder()
            .url("$feedUrl?t=$timestampMs")
            .header("Cache-Control", "no-cache")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body?.string()?.takeIf { it.isNotBlank() } ?: return null
            parseIfNewer(body, localBuildNumber, localVersionName, forceManualCheck)
        }
    } catch (_: Exception) {
        null
    }

    internal fun parseIfNewer(
        jsonText: String,
        localBuildNumber: Int,
        localVersionName: String,
        forceManualCheck: Boolean = false
    ): AppUpdateInfo? {
        val obj = try {
            JSONObject(jsonText)
        } catch (_: Exception) {
            return null
        }
        val remoteBuild = obj.optInt("buildNumber", 0)
        val remoteVersion = obj.optString("version", "").trim().ifBlank { localVersionName }
        val isNewer = when {
            remoteBuild > 0 && localBuildNumber > 0 ->
                remoteBuild > localBuildNumber || compareSemver(remoteVersion, localVersionName) > 0
            forceManualCheck && remoteBuild > 0 && localBuildNumber <= 0 -> true
            remoteVersion.isNotBlank() && localVersionName.isNotBlank() ->
                compareSemver(remoteVersion, localVersionName) > 0
            else -> false
        }
        if (!isNewer) return null

        val rawApkUrl = obj.optString("apkUrl", "").trim()
        val rawReleaseUrl = obj.optString("releaseUrl", "").trim()
        val safeReleaseUrl = sanitizeAllowedUrl(rawReleaseUrl) ?: RELEASES_PAGE_URL
        val safeDownloadUrl = sanitizeAllowedUrl(rawApkUrl) ?: safeReleaseUrl

        return AppUpdateInfo(
            version = remoteVersion,
            buildNumber = remoteBuild,
            downloadUrl = safeDownloadUrl,
            releaseUrl = safeReleaseUrl,
            notes = obj.optString("notes", "").trim().take(240)
        )
    }

    private fun fetchGitHubReleaseApi(
        localBuildNumber: Int,
        localVersionName: String,
        forceManualCheck: Boolean
    ): AppUpdateInfo? = try {
        val req = Request.Builder()
            .url(GITHUB_RELEASES_API_URL)
            .header("Accept", "application/vnd.github+json")
            .header("Cache-Control", "no-cache")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body?.string()?.takeIf { it.isNotBlank() } ?: return null
            parseGitHubReleaseJson(body, localBuildNumber, localVersionName, forceManualCheck)
        }
    } catch (_: Exception) {
        null
    }

    internal fun parseGitHubReleaseJson(
        jsonText: String,
        localBuildNumber: Int,
        localVersionName: String,
        forceManualCheck: Boolean = false
    ): AppUpdateInfo? {
        val obj = try {
            JSONObject(jsonText)
        } catch (_: Exception) {
            return null
        }
        val title = obj.optString("name", "").trim()
        val tagName = obj.optString("tag_name", "").trim()
        val versionMatch = Regex("""v?(\d+\.\d+(?:\.\d+)?)""").find(title)
            ?: Regex("""^v?(\d+\.\d+(?:\.\d+)?)$""").find(tagName)
        val remoteVersion = versionMatch?.groupValues?.get(1).orEmpty().ifBlank { localVersionName }
        val buildMatch = Regex("""Build\s*#(\d+)""", RegexOption.IGNORE_CASE).find(title)
        val remoteBuild = buildMatch?.groupValues?.get(1)?.toIntOrNull() ?: 0

        val isNewer = when {
            remoteBuild > 0 && localBuildNumber > 0 ->
                remoteBuild > localBuildNumber || compareSemver(remoteVersion, localVersionName) > 0
            forceManualCheck && remoteBuild > 0 && localBuildNumber <= 0 -> true
            remoteVersion.isNotBlank() && localVersionName.isNotBlank() ->
                compareSemver(remoteVersion, localVersionName) > 0
            else -> false
        }
        if (!isNewer) return null

        val safeReleaseUrl = sanitizeAllowedUrl(obj.optString("html_url", "").trim()) ?: RELEASES_PAGE_URL
        var preferredApkUrl: String? = null
        var fallbackApkUrl: String? = null
        val assets = obj.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "")
                val url = sanitizeAllowedUrl(asset.optString("browser_download_url", "").trim()) ?: continue
                if (name.equals("Syncora-release.apk", ignoreCase = true)) {
                    preferredApkUrl = url
                    break
                } else if (name.equals("Syncora-debug.apk", ignoreCase = true) && fallbackApkUrl == null) {
                    fallbackApkUrl = url
                }
            }
        }
        val safeDownloadUrl = preferredApkUrl ?: fallbackApkUrl ?: safeReleaseUrl

        return AppUpdateInfo(
            version = remoteVersion,
            buildNumber = remoteBuild,
            downloadUrl = safeDownloadUrl,
            releaseUrl = safeReleaseUrl,
            notes = obj.optString("body", "").trim().take(240)
        )
    }

    internal fun sanitizeAllowedUrl(raw: String): String? {
        if (raw.isBlank()) return null
        val uri = try {
            raw.toUri()
        } catch (_: Exception) {
            return null
        }
        if (!"https".equals(uri.scheme, ignoreCase = true)) return null
        val host = uri.host?.lowercase() ?: return null
        val path = uri.path.orEmpty()
        val allowed = (host == ALLOWED_HOST_GITHUB && path.startsWith(ALLOWED_GITHUB_REPO_PREFIX, ignoreCase = true)) ||
            (host == ALLOWED_HOST_PAGES && path.startsWith(ALLOWED_PAGES_REPO_PREFIX, ignoreCase = true))
        return if (allowed) raw else null
    }

    internal fun compareSemver(a: String, b: String): Int {
        val pa = a.removePrefix("v").split('.').map { it.toIntOrNull() ?: 0 }
        val pb = b.removePrefix("v").split('.').map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(pa.size, pb.size)
        for (i in 0 until maxLen) {
            val diff = (pa.getOrNull(i) ?: 0) - (pb.getOrNull(i) ?: 0)
            if (diff != 0) return diff.coerceIn(-1, 1)
        }
        return 0
    }
}
