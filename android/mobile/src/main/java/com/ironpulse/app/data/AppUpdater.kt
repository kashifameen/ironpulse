package com.ironpulse.app.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class AppUpdateInfo(
    val latestVersion: String,
    val tagName: String,
    val releaseTitle: String,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long,
    val releasePageUrl: String,
)

sealed class AppUpdateState {
    data object Idle : AppUpdateState()
    data object Checking : AppUpdateState()
    data class UpToDate(val currentVersion: String) : AppUpdateState()
    data class Available(val info: AppUpdateInfo) : AppUpdateState()
    data class Downloading(
        val info: AppUpdateInfo,
        val bytesDownloaded: Long,
        val totalBytes: Long,
    ) : AppUpdateState() {
        val progressFraction: Float
            get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
    }
    data class ReadyToInstall(
        val info: AppUpdateInfo,
        val apkFilePath: String,
        val needsUnknownSourcesPermission: Boolean = false,
    ) : AppUpdateState()
    data class Error(val message: String) : AppUpdateState()
}

enum class InstallLaunchResult {
    LAUNCHED_INSTALLER,
    OPENED_PERMISSION_SETTINGS,
    FAILED,
}

object AppUpdater {

    private const val REPO_OWNER = "kashifameen"
    private const val REPO_NAME = "ironpulse"
    private const val PHONE_APK_ASSET_NAME = "IronPulse-Android-Phone.apk"
    private const val LATEST_API_URL = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"
    private const val LATEST_WEB_URL = "https://github.com/$REPO_OWNER/$REPO_NAME/releases/latest"
    const val EXPECTED_PERMANENT_CERT_PREFIX = "05FF1793"

    private val apiClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val downloadClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    /** Compares semantic version strings like "v3.5.0" vs "3.4.0". Returns >0 if latest > current. */
    fun compareSemver(latest: String, current: String): Int {
        val a = parseVersionParts(latest)
        val b = parseVersionParts(current)
        val maxLen = maxOf(a.size, b.size)
        for (i in 0 until maxLen) {
            val av = a.getOrElse(i) { 0 }
            val bv = b.getOrElse(i) { 0 }
            if (av != bv) return av.compareTo(bv)
        }
        return 0
    }

    internal fun parseVersionParts(raw: String): List<Int> {
        val clean = raw.trim().removePrefix("v").removePrefix("V").substringBefore("-")
        return clean.split(".").map { part ->
            part.takeWhile { it.isDigit() }.toIntOrNull() ?: 0
        }.ifEmpty { listOf(0) }
    }

    fun installedVersionName(context: Context): String {
        return runCatching {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0)
            }
            info.versionName ?: "3.5.0"
        }.getOrDefault("3.5.0")
    }

    fun installedVersionCode(context: Context): Long {
        return runCatching {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode
            else @Suppress("DEPRECATION") info.versionCode.toLong()
        }.getOrDefault(0L)
    }

    /** Returns the first 8 uppercase hex chars of the installed APK's SHA-256 signing certificate. */
    fun installedCertShortSha256(context: Context): String {
        return runCatching {
            val pm = context.packageManager
            val certBytes: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val flags = PackageManager.GET_SIGNING_CERTIFICATES.toLong()
                val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(flags))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                }
                pkgInfo.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
                    .signatures?.firstOrNull()?.toByteArray()
            }
            if (certBytes == null) return "UNKNOWN"
            val digest = MessageDigest.getInstance("SHA-256").digest(certBytes)
            digest.take(4).joinToString("") { "%02X".format(it) }
        }.getOrDefault("UNKNOWN")
    }

    /** Checks GitHub Releases API (with automatic zero-rate-limit web redirect fallback). */
    suspend fun checkForUpdate(currentVersion: String): Result<AppUpdateInfo?> = withContext(Dispatchers.IO) {
        runCatching {
            val apiInfo = fetchViaGitHubApi() ?: fetchViaWebRedirectFallback()
                ?: error("Could not reach GitHub Releases")
            if (compareSemver(apiInfo.latestVersion, currentVersion) > 0) {
                apiInfo
            } else {
                null
            }
        }
    }

    private fun fetchViaGitHubApi(): AppUpdateInfo? {
        return runCatching {
            val req = Request.Builder()
                .url(LATEST_API_URL)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "IronPulse-Android")
                .build()
            apiClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return null
                val json = JSONObject(body)
                val tag = json.optString("tag_name").trim()
                if (tag.isBlank()) return null
                val version = tag.removePrefix("v").removePrefix("V")
                val title = json.optString("name").ifBlank { "IronPulse $tag" }
                val notes = json.optString("body").trim()
                val htmlUrl = json.optString("html_url").ifBlank { "https://github.com/$REPO_OWNER/$REPO_NAME/releases/tag/$tag" }
                val assets = json.optJSONArray("assets")
                var apkUrl = ""
                var apkSize = 0L
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val a = assets.optJSONObject(i) ?: continue
                        val name = a.optString("name")
                        if (name.equals(PHONE_APK_ASSET_NAME, ignoreCase = true) ||
                            (name.endsWith(".apk", ignoreCase = true) && !name.contains("wear", ignoreCase = true))
                        ) {
                            apkUrl = a.optString("browser_download_url")
                            apkSize = a.optLong("size", 0L)
                            break
                        }
                    }
                }
                if (apkUrl.isBlank()) {
                    apkUrl = "https://github.com/$REPO_OWNER/$REPO_NAME/releases/download/$tag/$PHONE_APK_ASSET_NAME"
                }
                AppUpdateInfo(
                    latestVersion = version,
                    tagName = tag,
                    releaseTitle = title,
                    releaseNotes = notes,
                    apkDownloadUrl = apkUrl,
                    apkSizeBytes = apkSize,
                    releasePageUrl = htmlUrl,
                )
            }
        }.getOrNull()
    }

    /** Zero-quota fallback using GitHub's /releases/latest HTTP 302 redirect target. */
    private fun fetchViaWebRedirectFallback(): AppUpdateInfo? {
        return runCatching {
            val req = Request.Builder()
                .url(LATEST_WEB_URL)
                .header("User-Agent", "IronPulse-Android")
                .build()
            apiClient.newCall(req).execute().use { resp ->
                val finalUrl = resp.request.url.toString()
                val marker = "/releases/tag/"
                val idx = finalUrl.indexOf(marker)
                if (idx < 0) return null
                val tag = finalUrl.substring(idx + marker.length).substringBefore("?").substringBefore("#").trim()
                if (tag.isBlank()) return null
                val version = tag.removePrefix("v").removePrefix("V")
                AppUpdateInfo(
                    latestVersion = version,
                    tagName = tag,
                    releaseTitle = "IronPulse $tag",
                    releaseNotes = "New IronPulse release ready to install in-app.",
                    apkDownloadUrl = "https://github.com/$REPO_OWNER/$REPO_NAME/releases/download/$tag/$PHONE_APK_ASSET_NAME",
                    apkSizeBytes = 0L,
                    releasePageUrl = finalUrl,
                )
            }
        }.getOrNull()
    }

    /** Streams the signed release APK into cache/updates/ with real-time progress reporting. */
    suspend fun downloadApk(
        context: Context,
        info: AppUpdateInfo,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, "updates").apply { mkdirs() }
            // Clean previous cached updates
            dir.listFiles()?.forEach { old -> runCatching { old.delete() } }

            val safeTag = info.tagName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val partFile = File(dir, "ironpulse-$safeTag.apk.part")
            val finalFile = File(dir, "ironpulse-$safeTag.apk")

            val req = Request.Builder()
                .url(info.apkDownloadUrl)
                .header("User-Agent", "IronPulse-Android")
                .build()

            downloadClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Download failed (HTTP ${resp.code})")
                val body = resp.body ?: error("Empty download response")
                val total = body.contentLength().takeIf { it > 0L } ?: info.apkSizeBytes
                var downloaded = 0L
                var lastEmit = 0L
                body.byteStream().use { input ->
                    FileOutputStream(partFile).use { output ->
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            output.write(buf, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastEmit >= 120L || (total > 0L && downloaded >= total)) {
                                lastEmit = now
                                onProgress(downloaded, total)
                            }
                        }
                        output.flush()
                    }
                }
            }

            if (!partFile.exists() || partFile.length() < 1_000_000L) {
                partFile.delete()
                error("Downloaded APK appears incomplete")
            }
            // Verify ZIP/APK magic header ("PK")
            val magic = partFile.inputStream().use { s -> ByteArray(2).also { s.read(it) } }
            if (magic[0].toInt() != 0x50 || magic[1].toInt() != 0x4B) {
                partFile.delete()
                error("Downloaded file is not a valid APK package")
            }

            if (finalFile.exists()) finalFile.delete()
            if (!partFile.renameTo(finalFile)) {
                partFile.copyTo(finalFile, overwrite = true)
                partFile.delete()
            }
            finalFile
        }
    }

    /** Launches Android's native in-place package installer for the downloaded APK. */
    fun launchApkInstaller(context: Context, apkFile: File): InstallLaunchResult {
        if (!apkFile.exists()) return InstallLaunchResult.FAILED
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                !context.packageManager.canRequestPackageInstalls()
            ) {
                val permIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}"),
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(permIntent)
                return InstallLaunchResult.OPENED_PERMISSION_SETTINGS
            }

            val apkUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile,
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(installIntent)
            InstallLaunchResult.LAUNCHED_INSTALLER
        }.getOrDefault(InstallLaunchResult.FAILED)
    }

    fun formatBytesMb(bytes: Long): String {
        if (bytes <= 0L) return "0.0 MB"
        return "%.1f MB".format(bytes / (1024.0 * 1024.0))
    }
}
