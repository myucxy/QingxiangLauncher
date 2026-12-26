package com.qingxiang.launcher.core.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.qingxiang.launcher.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

@Serializable
private data class GitHubReleaseDto(
    @SerialName("tag_name") val tagName: String = "",
    val name: String = "",
    val body: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
    val assets: List<GitHubAssetDto> = emptyList()
)

@Serializable
private data class GitHubAssetDto(
    val name: String = "",
    val size: Long = 0L,
    @SerialName("browser_download_url") val browserDownloadUrl: String = ""
)

data class RemoteReleaseInfo(
    val tagName: String,
    val title: String,
    val releaseNotes: String,
    val apkName: String,
    val apkSizeBytes: Long,
    val apkDownloadUrl: String,
    val sha256AssetUrl: String?,
    val isNewerThanCurrent: Boolean
)

enum class InstallLaunchResult {
    LAUNCHED,
    NEED_UNKNOWN_SOURCES_PERMISSION,
    FAILED
}

sealed interface ManualUpdateUiState {
    data object Idle : ManualUpdateUiState
    data object Checking : ManualUpdateUiState
    data class UpToDate(val latestTag: String) : ManualUpdateUiState
    data class UpdateAvailable(val release: RemoteReleaseInfo) : ManualUpdateUiState
    data class Downloading(val percent: Int) : ManualUpdateUiState
    data class ReadyToInstall(
        val apkFile: File,
        val versionName: String,
        val versionCode: Long,
        val sha256Prefix: String
    ) : ManualUpdateUiState
    data class Error(val message: String) : ManualUpdateUiState
}

/**
 * Hardened manual-only updater.
 * - Never runs in background or on app startup (zero auto-update).
 * - Only triggered explicitly by guardian inside PIN-protected AdminScreen.
 * - Verifies HTTPS host allowlist, packageName, anti-downgrade versionCode,
 *   optional SHA-256 digest, and signing certificate SHA-256 continuity before launching installer.
 */
class ManualUpdateManager(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }

    private val updatesDir: File
        get() = File(context.cacheDir, "updates").apply { if (!exists()) mkdirs() }

    fun getInstalledSigningCertShortFingerprint(): String {
        val certs = getInstalledSigningCertSha256s()
        return certs.firstOrNull()?.take(16)?.uppercase() ?: "未知"
    }

    suspend fun checkLatestReleaseManually(): Result<RemoteReleaseInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val apiUrl = UpdateSecurityPolicy.OFFICIAL_LATEST_RELEASE_API
            require(UpdateSecurityPolicy.isAllowedUpdateUrl(apiUrl)) { "更新接口地址未通过安全校验" }

            val rawJson = fetchUtf8Text(apiUrl)
            val dto = json.decodeFromString<GitHubReleaseDto>(rawJson)
            require(dto.tagName.isNotBlank()) { "仓库暂未发布正式 Release 版本" }

            val signedApks = dto.assets.filter {
                it.name.endsWith(".apk", ignoreCase = true) && !it.name.contains("unsigned", ignoreCase = true)
            }
            val apkAsset = (if (BuildConfig.HAS_BUNDLED_TTS) {
                signedApks.firstOrNull { it.name.contains("with-tts", ignoreCase = true) }
                    ?: signedApks.firstOrNull()
            } else {
                signedApks.firstOrNull {
                    it.name.contains("standard", ignoreCase = true) ||
                        !it.name.contains("with-tts", ignoreCase = true)
                } ?: signedApks.firstOrNull()
            }) ?: dto.assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }
                ?: error("该 Release 中未找到可安装的 APK 文件")

            require(UpdateSecurityPolicy.isAllowedUpdateUrl(apkAsset.browserDownloadUrl)) {
                "下载地址不在官方受信白名单内"
            }

            val shaAsset = dto.assets.firstOrNull {
                it.name.endsWith(".sha256", ignoreCase = true) ||
                    it.name.equals("SHA256SUMS.txt", ignoreCase = true)
            }?.takeIf { UpdateSecurityPolicy.isAllowedUpdateUrl(it.browserDownloadUrl) }

            RemoteReleaseInfo(
                tagName = dto.tagName,
                title = dto.name.ifBlank { dto.tagName },
                releaseNotes = dto.body.trim().ifBlank { "暂无更新日志" },
                apkName = apkAsset.name,
                apkSizeBytes = apkAsset.size,
                apkDownloadUrl = apkAsset.browserDownloadUrl,
                sha256AssetUrl = shaAsset?.browserDownloadUrl,
                isNewerThanCurrent = UpdateSecurityPolicy.isRemoteVersionNewer(
                    currentVersionName = BuildConfig.VERSION_NAME,
                    remoteTagName = dto.tagName
                )
            )
        }
    }

    suspend fun downloadAndVerifyRelease(
        release: RemoteReleaseInfo,
        onProgress: (Int) -> Unit
    ): Result<ManualUpdateUiState.ReadyToInstall> = withContext(Dispatchers.IO) {
        runCatching {
            require(UpdateSecurityPolicy.isAllowedUpdateUrl(release.apkDownloadUrl)) {
                "下载地址不在官方白名单内"
            }

            cleanupUpdateCache()
            val expectedSha256 = release.sha256AssetUrl?.let { shaUrl ->
                runCatching {
                    val digestText = fetchUtf8Text(shaUrl)
                    UpdateSecurityPolicy.parseSha256FromDigestText(digestText, release.apkName)
                }.getOrNull()
            }

            val outFile = File(updatesDir, "qingxiang_update.apk")
            downloadWithRedirects(release.apkDownloadUrl, outFile, release.apkSizeBytes, onProgress)

            val verification = verifyApkFile(outFile, expectedSha256)
            when (verification) {
                is ApkVerificationResult.Valid -> ManualUpdateUiState.ReadyToInstall(
                    apkFile = outFile,
                    versionName = verification.versionName,
                    versionCode = verification.versionCode,
                    sha256Prefix = verification.fileSha256.take(16).uppercase()
                )
                is ApkVerificationResult.Rejected -> {
                    outFile.delete()
                    error(verification.reason)
                }
            }
        }
    }

    suspend fun importAndVerifyLocalApk(uri: Uri): Result<ManualUpdateUiState.ReadyToInstall> =
        withContext(Dispatchers.IO) {
            runCatching {
                cleanupUpdateCache()
                val outFile = File(updatesDir, "qingxiang_local_update.apk")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(outFile).use { output ->
                        input.copyTo(output, bufferSize = 32 * 1024)
                    }
                } ?: error("无法读取所选 APK 文件")

                val verification = verifyApkFile(outFile, expectedSha256 = null)
                when (verification) {
                    is ApkVerificationResult.Valid -> ManualUpdateUiState.ReadyToInstall(
                        apkFile = outFile,
                        versionName = verification.versionName,
                        versionCode = verification.versionCode,
                        sha256Prefix = verification.fileSha256.take(16).uppercase()
                    )
                    is ApkVerificationResult.Rejected -> {
                        outFile.delete()
                        error(verification.reason)
                    }
                }
            }
        }

    fun launchSystemPackageInstaller(verifiedApk: File): InstallLaunchResult {
        if (!verifiedApk.exists()) return InstallLaunchResult.FAILED
        if (!context.packageManager.canRequestPackageInstalls()) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(permIntent) }
            return InstallLaunchResult.NEED_UNKNOWN_SOURCES_PERMISSION
        }
        val contentUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            verifiedApk
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return if (runCatching { context.startActivity(intent) }.isSuccess) {
            InstallLaunchResult.LAUNCHED
        } else {
            InstallLaunchResult.FAILED
        }
    }

    fun cleanupUpdateCache() {
        runCatching { updatesDir.listFiles()?.forEach { it.delete() } }
    }

    private fun verifyApkFile(apkFile: File, expectedSha256: String?): ApkVerificationResult {
        val actualSha256 = computeFileSha256(apkFile)
        val pm = context.packageManager
        val archiveInfo = getPackageArchiveInfoCompat(pm, apkFile.absolutePath)
            ?: return ApkVerificationResult.Rejected("无法解析安装包，可能不是合法的 Android APK")

        val installedCerts = getInstalledSigningCertSha256s()
        val archiveCerts = extractSigningCertSha256s(archiveInfo)
        val archiveVersionCode = archiveInfo.longVersionCode
        val currentVersionCode = BuildConfig.VERSION_CODE.toLong()

        return UpdateSecurityPolicy.verifyApkMetadata(
            expectedPackageName = context.packageName,
            currentVersionCode = currentVersionCode,
            installedSigningCertSha256s = installedCerts,
            archivePackageName = archiveInfo.packageName,
            archiveVersionName = archiveInfo.versionName,
            archiveVersionCode = archiveVersionCode,
            archiveSigningCertSha256s = archiveCerts,
            actualFileSha256 = actualSha256,
            expectedFileSha256 = expectedSha256
        )
    }

    private fun getInstalledSigningCertSha256s(): Set<String> {
        val pm = context.packageManager
        val pkgInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            }
        }.getOrNull() ?: return emptySet()
        return extractSigningCertSha256s(pkgInfo)
    }

    private fun getPackageArchiveInfoCompat(pm: PackageManager, archivePath: String): PackageInfo? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    archivePath,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(archivePath, PackageManager.GET_SIGNING_CERTIFICATES)
            }
        }.getOrNull()
    }

    private fun extractSigningCertSha256s(info: PackageInfo): Set<String> {
        val signingInfo = info.signingInfo ?: return emptySet()
        val sigs = if (signingInfo.hasMultipleSigners()) {
            signingInfo.apkContentsSigners
        } else {
            signingInfo.signingCertificateHistory ?: signingInfo.apkContentsSigners
        } ?: return emptySet()

        return sigs.map { sig -> sha256Hex(sig.toByteArray()) }.toSet()
    }

    private fun fetchUtf8Text(urlStr: String): String {
        val conn = openSafeConnection(urlStr)
        try {
            val code = conn.responseCode
            if (code == 404) error("仓库暂未发布任何 Release 版本")
            if (code !in 200..299) error("检查更新失败（HTTP $code）")
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun downloadWithRedirects(
        startUrl: String,
        targetFile: File,
        fallbackTotalBytes: Long,
        onProgress: (Int) -> Unit
    ) {
        var currentUrl = startUrl
        var redirects = 0
        while (redirects < 5) {
            require(UpdateSecurityPolicy.isAllowedUpdateUrl(currentUrl)) {
                "重定向地址不在官方白名单内，已中止下载"
            }
            val conn = openSafeConnection(currentUrl)
            try {
                val code = conn.responseCode
                if (code in 301..308) {
                    val location = conn.getHeaderField("Location")
                        ?: error("下载重定向缺少目标地址")
                    currentUrl = location
                    redirects++
                    continue
                }
                if (code !in 200..299) error("下载失败（HTTP $code）")

                val total = conn.contentLengthLong.takeIf { it > 0 } ?: fallbackTotalBytes
                if (total > MAX_APK_SIZE_BYTES) error("安装包体积异常超过安全上限（150MB）")
                var downloaded = 0L
                var lastReported = -1
                conn.inputStream.use { input ->
                    FileOutputStream(targetFile).use { output ->
                        val buffer = ByteArray(32 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            downloaded += read
                            if (downloaded > MAX_APK_SIZE_BYTES) {
                                error("安装包体积超过安全上限（150MB），已中止下载")
                            }
                            output.write(buffer, 0, read)
                            if (total > 0) {
                                val pct = ((downloaded * 100) / total).toInt().coerceIn(0, 100)
                                if (pct != lastReported) {
                                    lastReported = pct
                                    onProgress(pct)
                                }
                            }
                        }
                    }
                }
                onProgress(100)
                return
            } finally {
                conn.disconnect()
            }
        }
        error("下载重定向次数过多")
    }

    private fun openSafeConnection(urlStr: String): HttpURLConnection {
        val conn = URL(urlStr).openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = false
        conn.connectTimeout = 12_000
        conn.readTimeout = 25_000
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("User-Agent", "QingxiangLauncher/${BuildConfig.VERSION_NAME}")
        return conn
    }

    private fun computeFileSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { fis ->
            val buf = ByteArray(32 * 1024)
            while (true) {
                val n = fis.read(buf)
                if (n <= 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun sha256Hex(bytes: ByteArray): String {
        return MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }
    }

    companion object {
        // Supports both 3.7MB standard edition and ~149MB bundled offline-TTS edition with generous headroom
        private const val MAX_APK_SIZE_BYTES = 260L * 1024L * 1024L
    }
}
