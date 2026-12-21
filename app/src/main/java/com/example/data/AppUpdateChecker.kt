package com.example.data

import android.net.Uri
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

    const val VERSION_FEED_URL = "https://vedir12.github.io/Testjuu/version.json"
    const val RELEASES_PAGE_URL = "https://github.com/vedir12/Testjuu/releases/latest"
    private const val ALLOWED_HOST_GITHUB = "github.com"
    private const val ALLOWED_HOST_PAGES = "vedir12.github.io"
    private const val ALLOWED_REPO_PREFIX = "/vedir12/Testjuu"

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    suspend fun checkForUpdate(
        localBuildNumber: Int = BuildConfig.APP_BUILD_NUMBER,
        localVersionName: String = BuildConfig.VERSION_NAME
    ): AppUpdateInfo? = withContext(Dispatchers.IO) {
        if (localBuildNumber <= 0) {
            // Skip nagging on unversioned local/dev builds unless a future tagged feed is checked manually.
            return@withContext null
        }
        try {
            val req = Request.Builder()
                .url("$VERSION_FEED_URL?t=${System.currentTimeMillis()}")
                .header("Cache-Control", "no-cache")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val body = resp.body?.string()?.takeIf { it.isNotBlank() } ?: return@withContext null
                parseIfNewer(body, localBuildNumber, localVersionName)
            }
        } catch (_: Exception) {
            null
        }
    }

    internal fun parseIfNewer(
        jsonText: String,
        localBuildNumber: Int,
        localVersionName: String
    ): AppUpdateInfo? {
        val obj = try {
            JSONObject(jsonText)
        } catch (_: Exception) {
            return null
        }
        val remoteBuild = obj.optInt("buildNumber", 0)
        val remoteVersion = obj.optString("version", "").trim().ifBlank { localVersionName }
        val isNewer = when {
            remoteBuild > 0 && localBuildNumber > 0 -> remoteBuild > localBuildNumber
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

    internal fun sanitizeAllowedUrl(raw: String): String? {
        if (raw.isBlank()) return null
        val uri = try {
            Uri.parse(raw)
        } catch (_: Exception) {
            return null
        }
        if (!"https".equals(uri.scheme, ignoreCase = true)) return null
        val host = uri.host?.lowercase() ?: return null
        val path = uri.path.orEmpty()
        val allowed = (host == ALLOWED_HOST_GITHUB && path.startsWith(ALLOWED_REPO_PREFIX, ignoreCase = true)) ||
            (host == ALLOWED_HOST_PAGES && path.startsWith(ALLOWED_REPO_PREFIX, ignoreCase = true))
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
