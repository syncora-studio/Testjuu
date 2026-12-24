package com.syncora.app.data

import android.content.Context
import androidx.core.net.toUri
import com.syncora.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

data class AppUpdateInfo(
    val version: String,
    val buildNumber: Int,
    val downloadUrl: String,
    val releaseUrl: String,
    val notes: String = "",
    val apkSizeBytes: Long = 0L,
    val publishedAt: String = "",
    val fromCache: Boolean = false
)

/**
 * Lightweight, low-bandwidth GitHub Releases update checker using ETag / If-None-Match
 * conditional requests and a 6-hour automatic check interval.
 * Opening the update link uses zero-permission Intent.ACTION_VIEW — never REQUEST_INSTALL_PACKAGES.
 */
object AppUpdateChecker {

    const val VERSION_FEED_URL = "https://syncora-studio.github.io/syncora/version.json"
    const val RELEASE_VERSION_FEED_URL = "https://github.com/syncora-studio/syncora/releases/latest/download/version.json"
    const val GITHUB_RELEASES_API_URL = "https://api.github.com/repos/syncora-studio/syncora/releases/latest"
    const val RELEASES_PAGE_URL = "https://github.com/syncora-studio/syncora/releases/latest"

    const val AUTO_CHECK_INTERVAL_MS = 6L * 60L * 60L * 1000L // 6 hours
    private const val PREFS_NAME = "syncora_update_prefs"
    private const val KEY_LAST_CHECK_MS = "last_check_ms"
    private const val KEY_CACHED_ETAG = "cached_etag"
    private const val KEY_CACHED_FEED_JSON = "cached_feed_json"
    private const val KEY_DISMISSED_KEY = "dismissed_update_key"

    private const val ALLOWED_HOST_GITHUB = "github.com"
    private const val ALLOWED_HOST_PAGES = "syncora-studio.github.io"
    private const val ALLOWED_GITHUB_REPO_PREFIX = "/syncora-studio/syncora"
    private const val ALLOWED_PAGES_REPO_PREFIX = "/syncora"

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    fun getDismissedKey(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_DISMISSED_KEY, "")
            .orEmpty()

    fun setDismissedKey(context: Context, key: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_DISMISSED_KEY, key)
            .apply()
    }

    fun formatApkSize(bytes: Long): String = when {
        bytes <= 0L -> ""
        bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        else -> "${bytes / 1024L} KB"
    }

    fun updateKey(info: AppUpdateInfo): String = "${info.version}#${info.buildNumber}"

    suspend fun checkForUpdate(
        context: Context? = null,
        localBuildNumber: Int = BuildConfig.APP_BUILD_NUMBER,
        localVersionName: String = BuildConfig.VERSION_NAME,
        forceManualCheck: Boolean = false
    ): AppUpdateInfo? = withContext(Dispatchers.IO) {
        val prefs = context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val effectiveLocalBuild = if (localBuildNumber > 0) {
            localBuildNumber
        } else if (BuildConfig.VERSION_CODE > 1) {
            BuildConfig.VERSION_CODE - 1
        } else {
            0
        }

        val now = System.currentTimeMillis()
        if (!forceManualCheck && prefs != null) {
            val lastCheck = prefs.getLong(KEY_LAST_CHECK_MS, 0L)
            if (lastCheck > 0L && (now - lastCheck) < AUTO_CHECK_INTERVAL_MS) {
                val cachedJson = prefs.getString(KEY_CACHED_FEED_JSON, "").orEmpty()
                if (cachedJson.isNotBlank()) {
                    return@withContext parseIfNewer(cachedJson, effectiveLocalBuild, localVersionName, false)
                        ?.copy(fromCache = true)
                }
                return@withContext null
            }
        }

        // 1) Primary lightweight Pages JSON with ETag conditional GET (saves data on 304!)
        val cachedEtag = if (!forceManualCheck) prefs?.getString(KEY_CACHED_ETAG, "").orEmpty() else ""
        val cachedJson = prefs?.getString(KEY_CACHED_FEED_JSON, "").orEmpty()
        val primaryOutcome = fetchFeedConditional(
            feedUrl = VERSION_FEED_URL,
            etag = cachedEtag,
            cachedJson = cachedJson,
            localBuildNumber = effectiveLocalBuild,
            localVersionName = localVersionName,
            forceManualCheck = forceManualCheck
        )
        if (primaryOutcome.handled) {
            prefs?.edit()?.apply {
                putLong(KEY_LAST_CHECK_MS, now)
                if (primaryOutcome.newEtag.isNotBlank()) putString(KEY_CACHED_ETAG, primaryOutcome.newEtag)
                if (primaryOutcome.rawJson.isNotBlank()) putString(KEY_CACHED_FEED_JSON, primaryOutcome.rawJson)
                apply()
            }
            return@withContext primaryOutcome.info
        }

        // 2) Fallback: Release version.json (only if primary failed)
        val fallbackOutcome = fetchFeedConditional(
            feedUrl = RELEASE_VERSION_FEED_URL,
            etag = "",
            cachedJson = "",
            localBuildNumber = effectiveLocalBuild,
            localVersionName = localVersionName,
            forceManualCheck = forceManualCheck
        )
        if (fallbackOutcome.handled) {
            prefs?.edit()?.apply {
                putLong(KEY_LAST_CHECK_MS, now)
                if (fallbackOutcome.rawJson.isNotBlank()) putString(KEY_CACHED_FEED_JSON, fallbackOutcome.rawJson)
                apply()
            }
            return@withContext fallbackOutcome.info
        }

        // 3) Final fallback: GitHub Releases API (only on manual check or both JSON feeds unreachable)
        val apiInfo = fetchGitHubReleaseApi(effectiveLocalBuild, localVersionName, forceManualCheck)
        if (apiInfo != null || forceManualCheck) {
            prefs?.edit()?.putLong(KEY_LAST_CHECK_MS, now)?.apply()
        }
        apiInfo
    }

    private data class FeedOutcome(
        val handled: Boolean,
        val info: AppUpdateInfo?,
        val newEtag: String = "",
        val rawJson: String = ""
    )

    private fun fetchFeedConditional(
        feedUrl: String,
        etag: String,
        cachedJson: String,
        localBuildNumber: Int,
        localVersionName: String,
        forceManualCheck: Boolean
    ): FeedOutcome = try {
        val reqBuilder = Request.Builder().url(feedUrl)
        if (etag.isNotBlank()) {
            reqBuilder.header("If-None-Match", etag)
        } else if (forceManualCheck) {
            reqBuilder.header("Cache-Control", "no-cache")
        }
        client.newCall(reqBuilder.build()).execute().use { resp ->
            if (resp.code == 304 && cachedJson.isNotBlank()) {
                val info = parseIfNewer(cachedJson, localBuildNumber, localVersionName, forceManualCheck)
                    ?.copy(fromCache = true)
                return FeedOutcome(handled = true, info = info, newEtag = etag, rawJson = cachedJson)
            }
            if (!resp.isSuccessful) {
                return FeedOutcome(handled = false, info = null)
            }
            val body = resp.body?.string()?.takeIf { it.isNotBlank() }
                ?: return FeedOutcome(handled = false, info = null)
            val newEtag = resp.header("ETag").orEmpty().trim()
            val info = parseIfNewer(body, localBuildNumber, localVersionName, forceManualCheck)
            FeedOutcome(handled = true, info = info, newEtag = newEtag, rawJson = body)
        }
    } catch (_: Exception) {
        FeedOutcome(handled = false, info = null)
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
            notes = obj.optString("notes", "").trim().take(240),
            apkSizeBytes = obj.optLong("apkSizeBytes", 0L).coerceAtLeast(0L),
            publishedAt = obj.optString("updatedAt", "").trim().take(32)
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
        var preferredApkSize = 0L
        var fallbackApkUrl: String? = null
        var fallbackApkSize = 0L
        val assets = obj.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "")
                val size = asset.optLong("size", 0L).coerceAtLeast(0L)
                val url = sanitizeAllowedUrl(asset.optString("browser_download_url", "").trim()) ?: continue
                if (name.equals("Syncora-release.apk", ignoreCase = true)) {
                    preferredApkUrl = url
                    preferredApkSize = size
                    break
                } else if (name.equals("Syncora-debug.apk", ignoreCase = true) && fallbackApkUrl == null) {
                    fallbackApkUrl = url
                    fallbackApkSize = size
                }
            }
        }
        val safeDownloadUrl = preferredApkUrl ?: fallbackApkUrl ?: safeReleaseUrl
        val safeSize = if (preferredApkUrl != null) preferredApkSize else fallbackApkSize

        return AppUpdateInfo(
            version = remoteVersion,
            buildNumber = remoteBuild,
            downloadUrl = safeDownloadUrl,
            releaseUrl = safeReleaseUrl,
            notes = obj.optString("body", "").trim().take(240),
            apkSizeBytes = safeSize,
            publishedAt = obj.optString("published_at", "").trim().take(32)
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
