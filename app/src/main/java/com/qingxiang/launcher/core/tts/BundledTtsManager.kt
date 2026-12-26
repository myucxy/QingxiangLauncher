package com.qingxiang.launcher.core.tts

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.provider.Settings
import android.speech.tts.TextToSpeech
import androidx.core.content.FileProvider
import com.qingxiang.launcher.BuildConfig
import com.qingxiang.launcher.core.guard.root.ProtectedPackages
import com.qingxiang.launcher.core.guard.root.RootPolicyController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

enum class BundledTtsAction(val label: String) {
    ALL_READY("离线中文语音已就绪"),
    NEED_SET_DEFAULT("已安装，待设为系统默认语音引擎"),
    READY_TO_INSTALL_EXTRACTED("已释放到目录，可直接安装"),
    NEED_EXTRACT_AND_INSTALL("内置离线语音未释放，一键释放安装"),
    STANDARD_EDITION_SYSTEM_OK("标准轻量版（系统中文语音正常）"),
    STANDARD_EDITION_MISSING_TTS("标准轻量版（缺少中文语音，可导入本地包）")
}

data class BundledTtsStatus(
    val hasBundledAsset: Boolean = BuildConfig.HAS_BUNDLED_TTS,
    val bundledPackageName: String = BuildConfig.BUNDLED_TTS_PACKAGE,
    val bundledSizeBytes: Long = BuildConfig.BUNDLED_TTS_SIZE_BYTES,
    val bundledSha256: String = BuildConfig.BUNDLED_TTS_SHA256,
    val isEngineInstalled: Boolean = false,
    val isDefaultSystemEngine: Boolean = false,
    val currentSystemEngine: String = "",
    val isExtractedAndValid: Boolean = false,
    val extractedFileSizeBytes: Long = 0L,
    val extractedFilePath: String = "",
    val canRequestPackageInstalls: Boolean = false,
    val recommendedAction: BundledTtsAction = BundledTtsAction.STANDARD_EDITION_SYSTEM_OK
)

sealed interface BundledTtsWorkState {
    data object Idle : BundledTtsWorkState
    data class Extracting(val percent: Int, val message: String) : BundledTtsWorkState
    data class Installing(val message: String) : BundledTtsWorkState
    data class NeedUnknownSourcesPermission(val apkPath: String) : BundledTtsWorkState
    data class GuidedNonRootStep(
        val message: String,
        val apkPath: String,
        val maintenanceWindowOpened: Boolean
    ) : BundledTtsWorkState
    data class Completed(val message: String) : BundledTtsWorkState
    data class Error(val reason: String) : BundledTtsWorkState
}

/** Pure-Kotlin policy resolver so all state transitions are JVM unit-testable. */
object BundledTtsPolicy {
    fun resolveRecommendedAction(
        hasBundledAsset: Boolean,
        isEngineInstalled: Boolean,
        isDefaultSystemEngine: Boolean,
        isExtractedAndValid: Boolean,
        systemTtsReady: Boolean
    ): BundledTtsAction {
        if (isEngineInstalled) {
            return if (isDefaultSystemEngine && systemTtsReady) {
                BundledTtsAction.ALL_READY
            } else {
                BundledTtsAction.NEED_SET_DEFAULT
            }
        }
        if (hasBundledAsset) {
            return if (isExtractedAndValid) {
                BundledTtsAction.READY_TO_INSTALL_EXTRACTED
            } else {
                BundledTtsAction.NEED_EXTRACT_AND_INSTALL
            }
        }
        return if (systemTtsReady) {
            BundledTtsAction.STANDARD_EDITION_SYSTEM_OK
        } else {
            BundledTtsAction.STANDARD_EDITION_MISSING_TTS
        }
    }

    fun formatMegabytes(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        val mb = bytes / (1024.0 * 1024.0)
        return String.format(java.util.Locale.CHINA, "%.1f MB", mb)
    }
}

sealed interface TtsInstallerLaunchResult {
    data object Launched : TtsInstallerLaunchResult
    data object NeedUnknownSourcesPermission : TtsInstallerLaunchResult
    data class Failed(val reason: String) : TtsInstallerLaunchResult
}

/**
 * Manages bundled & locally imported offline Chinese TTS packages (Sherpa-ONNX):
 * - Automatically detects if already extracted & SHA-256 verified in private storage
 * - Supports skipping redundant extraction OR forced clean re-extraction ("重新释放安装")
 * - Works seamlessly in BOTH Root (1-tap silent install + auto set default + keep-alive)
 *   AND Non-Root (guided Unknown Sources permission + FileProvider installer + guided TTS switch) modes.
 */
class BundledTtsManager(
    private val context: Context,
    private val rootController: RootPolicyController
) {
    private val workMutex = Mutex()
    private val _status = MutableStateFlow(BundledTtsStatus())
    val status: StateFlow<BundledTtsStatus> = _status.asStateFlow()

    private val _workState = MutableStateFlow<BundledTtsWorkState>(BundledTtsWorkState.Idle)
    val workState: StateFlow<BundledTtsWorkState> = _workState.asStateFlow()

    private val bundleDir: File
        get() = File(context.filesDir, "tts_bundle").apply { if (!exists()) mkdirs() }

    private val extractedBundledApk: File
        get() = File(bundleDir, "sherpa-onnx-tts-zh.apk")

    private val shaMarkerFile: File
        get() = File(bundleDir, "sherpa-onnx-tts-zh.sha256")

    private val importedLocalApk: File
        get() = File(bundleDir, "imported-offline-tts.apk")

    fun resetWorkState() {
        _workState.value = BundledTtsWorkState.Idle
    }

    fun getExtractedOrImportedApkFile(): File? {
        return when {
            extractedBundledApk.exists() && extractedBundledApk.length() > 1024L -> extractedBundledApk
            importedLocalApk.exists() && importedLocalApk.length() > 1024L -> importedLocalApk
            else -> null
        }
    }

    fun resolvePackageNameFromApk(apkFile: File): String? {
        if (!apkFile.exists() || !apkFile.isFile) return null
        val info = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageArchiveInfo(apkFile.absolutePath, 0)
            }
        }.getOrNull()
        return info?.packageName?.takeIf { ProtectedPackages.isValidPackageName(it) }
    }

    fun isInstalledPackageATtsEngine(pkg: String): Boolean {
        if (!ProtectedPackages.isValidPackageName(pkg)) return false
        val intent = Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE).setPackage(pkg)
        val services = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.queryIntentServices(
                    intent,
                    PackageManager.ResolveInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.queryIntentServices(intent, 0)
            }
        }.getOrDefault(emptyList())
        return services.isNotEmpty()
    }

    suspend fun refreshStatus(
        systemTtsReady: Boolean,
        fallbackDefaultEngine: String = ""
    ): BundledTtsStatus = withContext(Dispatchers.IO) {
        val pkg = BuildConfig.BUNDLED_TTS_PACKAGE
        val hasAsset = BuildConfig.HAS_BUNDLED_TTS && BuildConfig.BUNDLED_TTS_ASSET_PATH.isNotBlank()
        val installed = isPackageInstalled(pkg)
        val secureEngine = readDefaultSystemTtsEngine()
        val defaultEngine = secureEngine.ifBlank { fallbackDefaultEngine.trim() }
        val isDefault = defaultEngine.equals(pkg, ignoreCase = true)
        val extractedOk = hasAsset && isBundledApkExtractedAndValid(verifyHashStrictly = false)
        val activeFile = when {
            extractedOk -> extractedBundledApk
            importedLocalApk.exists() && importedLocalApk.length() > 1024L -> importedLocalApk
            else -> null
        }

        val action = BundledTtsPolicy.resolveRecommendedAction(
            hasBundledAsset = hasAsset,
            isEngineInstalled = installed,
            isDefaultSystemEngine = isDefault,
            isExtractedAndValid = extractedOk,
            systemTtsReady = systemTtsReady
        )

        val snap = BundledTtsStatus(
            hasBundledAsset = hasAsset,
            bundledPackageName = pkg,
            bundledSizeBytes = BuildConfig.BUNDLED_TTS_SIZE_BYTES,
            bundledSha256 = BuildConfig.BUNDLED_TTS_SHA256,
            isEngineInstalled = installed,
            isDefaultSystemEngine = isDefault,
            currentSystemEngine = defaultEngine,
            isExtractedAndValid = extractedOk,
            extractedFileSizeBytes = activeFile?.length() ?: 0L,
            extractedFilePath = activeFile?.absolutePath.orEmpty(),
            canRequestPackageInstalls = runCatching {
                context.packageManager.canRequestPackageInstalls()
            }.getOrDefault(false),
            recommendedAction = action
        )
        _status.value = snap
        // If user just granted Unknown Sources permission and returned, clear the blocking warning cleanly
        val curWork = _workState.value
        if (curWork is BundledTtsWorkState.NeedUnknownSourcesPermission && snap.canRequestPackageInstalls) {
            _workState.value = BundledTtsWorkState.GuidedNonRootStep(
                message = "已获得安装权限！请再次点击「调起安装」完成语音包安装。",
                apkPath = curWork.apkPath,
                maintenanceWindowOpened = false
            )
        } else if (curWork is BundledTtsWorkState.GuidedNonRootStep && snap.recommendedAction == BundledTtsAction.ALL_READY) {
            _workState.value = BundledTtsWorkState.Completed("离线中文语音引擎已安装并启用成功！")
        }
        snap
    }

    /**
     * Extracts the bundled offline TTS APK from app assets into `filesDir/tts_bundle/`.
     * When [forceReextract] is false and a valid SHA-256 verified file already exists in the
     * target directory, extraction is skipped immediately.
     */
    suspend fun extractBundledApk(forceReextract: Boolean = false): Result<File> =
        withContext(Dispatchers.IO) {
            workMutex.withLock {
                if (!BuildConfig.HAS_BUNDLED_TTS || BuildConfig.BUNDLED_TTS_ASSET_PATH.isBlank()) {
                    return@withLock Result.failure(IllegalStateException("当前为标准轻量版，未内置离线语音包"))
                }

                val target = extractedBundledApk
                if (!forceReextract && isBundledApkExtractedAndValid(verifyHashStrictly = true)) {
                    _workState.value = BundledTtsWorkState.Extracting(100, "目录中已存在完整离线语音包，跳过重复释放")
                    return@withLock Result.success(target)
                }

                val expectedSize = BuildConfig.BUNDLED_TTS_SIZE_BYTES
                val expectedSha = BuildConfig.BUNDLED_TTS_SHA256.lowercase()
                val dir = bundleDir

                // Clean old files before space check when force re-extracting
                if (forceReextract) {
                    runCatching { target.delete() }
                    runCatching { shaMarkerFile.delete() }
                }
                val tmp = File(dir, "sherpa-onnx-tts-zh.apk.tmp")
                runCatching { if (tmp.exists()) tmp.delete() }

                val availBytes = runCatching { StatFs(dir.absolutePath).availableBytes }.getOrDefault(Long.MAX_VALUE)
                val requiredBytes = expectedSize + 64L * 1024L * 1024L
                if (expectedSize > 0L && availBytes < requiredBytes) {
                    val needMb = BundledTtsPolicy.formatMegabytes(requiredBytes)
                    val err = "手机可用存储不足，释放离线语音包至少需要 $needMb 可用空间"
                    _workState.value = BundledTtsWorkState.Error(err)
                    return@withLock Result.failure(IllegalStateException(err))
                }

                try {
                    _workState.value = BundledTtsWorkState.Extracting(0, "正在释放离线中文语音包...")
                    val md = MessageDigest.getInstance("SHA-256")
                    val buf = ByteArray(128 * 1024)
                    var copied = 0L
                    var lastPct = -1

                    context.assets.open(BuildConfig.BUNDLED_TTS_ASSET_PATH).use { input ->
                        FileOutputStream(tmp).use { output ->
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = input.read(buf)
                                if (read <= 0) break
                                output.write(buf, 0, read)
                                md.update(buf, 0, read)
                                copied += read
                                if (expectedSize > 0L) {
                                    val pct = ((copied * 100L) / expectedSize).toInt().coerceIn(0, 99)
                                    if (pct != lastPct) {
                                        lastPct = pct
                                        _workState.value = BundledTtsWorkState.Extracting(
                                            pct,
                                            "正在释放离线中文语音包（$pct%）..."
                                        )
                                    }
                                }
                            }
                            output.fd.sync()
                        }
                    }

                    val actualSha = md.digest().joinToString("") { "%02x".format(it) }
                    if (expectedSha.isNotBlank() && actualSha != expectedSha) {
                        error("语音包 SHA-256 完整性校验失败，请重试释放")
                    }
                    if (target.exists() && !target.delete()) {
                        error("无法覆盖旧的语音安装包文件")
                    }
                    if (!tmp.renameTo(target)) {
                        error("保存离线语音安装包失败")
                    }
                    shaMarkerFile.writeText("$actualSha:$copied", Charsets.UTF_8)
                    _workState.value = BundledTtsWorkState.Extracting(100, "离线中文语音包释放并校验完成")
                    Result.success(target)
                } catch (ce: CancellationException) {
                    runCatching { if (tmp.exists()) tmp.delete() }
                    _workState.value = BundledTtsWorkState.Idle
                    throw ce
                } catch (ex: Throwable) {
                    runCatching { if (tmp.exists()) tmp.delete() }
                    _workState.value = BundledTtsWorkState.Error(ex.message ?: "释放离线语音包失败")
                    Result.failure(ex)
                }
            }
        }

    /** Imports an external offline TTS APK selected via SAF (great for the 3.7 MB standard edition). */
    suspend fun importLocalTtsApk(sourceUri: Uri): Result<Pair<File, String>> =
        withContext(Dispatchers.IO) {
            workMutex.withLock {
                val dir = bundleDir
                val target = importedLocalApk
                val tmp = File(dir, "imported-offline-tts.apk.tmp")
                runCatching { if (tmp.exists()) tmp.delete() }

                val availBytes = runCatching { StatFs(dir.absolutePath).availableBytes }.getOrDefault(Long.MAX_VALUE)
                val minRequiredBytes = 200L * 1024L * 1024L
                if (availBytes < minRequiredBytes) {
                    val err = "手机可用存储空间不足（建议至少预留 200 MB）"
                    _workState.value = BundledTtsWorkState.Error(err)
                    return@withLock Result.failure(IllegalStateException(err))
                }

                try {
                    _workState.value = BundledTtsWorkState.Extracting(10, "正在读取所选离线语音安装包...")
                    val buf = ByteArray(128 * 1024)
                    var copied = 0L
                    val maxBytes = 350L * 1024L * 1024L
                    context.contentResolver.openInputStream(sourceUri)?.use { input ->
                        FileOutputStream(tmp).use { output ->
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = input.read(buf)
                                if (read <= 0) break
                                copied += read
                                if (copied > maxBytes) error("所选文件超过 350 MB 上限")
                                output.write(buf, 0, read)
                            }
                            output.fd.sync()
                        }
                    } ?: error("无法读取所选文件")

                    val archiveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        context.packageManager.getPackageArchiveInfo(
                            tmp.absolutePath,
                            PackageManager.PackageInfoFlags.of(PackageManager.GET_SERVICES.toLong())
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        context.packageManager.getPackageArchiveInfo(tmp.absolutePath, PackageManager.GET_SERVICES)
                    } ?: error("所选文件不是有效的安卓 APK 安装包")

                    val pkgName = archiveInfo.packageName.orEmpty()
                    if (!ProtectedPackages.isValidPackageName(pkgName) || pkgName == context.packageName) {
                        error("无效的语音引擎安装包：$pkgName")
                    }
                    if (archiveInfo.services.isNullOrEmpty()) {
                        error("所选安装包不包含语音合成服务（Service），请确认选择了正确的 TTS 语音引擎 APK")
                    }
                    if (target.exists() && !target.delete()) error("无法覆盖旧的暂存语音包")
                    if (!tmp.renameTo(target)) error("暂存安装包失败")
                    _workState.value = BundledTtsWorkState.Extracting(100, "已校验语音包（$pkgName）")
                    Result.success(target to pkgName)
                } catch (ce: CancellationException) {
                    runCatching { if (tmp.exists()) tmp.delete() }
                    _workState.value = BundledTtsWorkState.Idle
                    throw ce
                } catch (ex: Throwable) {
                    runCatching { if (tmp.exists()) tmp.delete() }
                    _workState.value = BundledTtsWorkState.Error(ex.message ?: "导入离线语音包失败")
                    Result.failure(ex)
                }
            }
        }

    suspend fun installViaRootAndSetDefault(apkFile: File, targetPackage: String): Result<String> =
        workMutex.withLock {
            _workState.value = BundledTtsWorkState.Installing("正在通过 Root 静默安装并设为默认中文语音引擎...")
            val res = rootController.installApkAndConfigureDefaultTts(apkFile, targetPackage)
            res.onSuccess { msg ->
                _workState.value = BundledTtsWorkState.Completed(msg)
            }.onFailure { ex ->
                _workState.value = BundledTtsWorkState.Error(ex.message ?: "Root 安装离线语音失败")
            }
            res
        }

    suspend fun setDefaultEngineViaRoot(targetPackage: String): Result<String> =
        workMutex.withLock {
            if (!isInstalledPackageATtsEngine(targetPackage)) {
                val err = "未检测到 $targetPackage 提供的系统文字转语音服务，未切换默认引擎"
                _workState.value = BundledTtsWorkState.Error(err)
                return@withLock Result.failure(IllegalStateException(err))
            }
            _workState.value = BundledTtsWorkState.Installing("正在将离线中文语音设为系统首选引擎...")
            val res = rootController.setDefaultTtsEngine(targetPackage)
            res.onSuccess { msg ->
                _workState.value = BundledTtsWorkState.Completed(msg)
            }.onFailure { ex ->
                _workState.value = BundledTtsWorkState.Error(ex.message ?: "切换默认语音引擎失败")
            }
            res
        }

    fun launchSystemInstallerForNonRoot(
        apkFile: File,
        maintenanceWindowOpened: Boolean
    ): TtsInstallerLaunchResult {
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            val err = "语音安装包尚未释放，请先点击释放安装"
            _workState.value = BundledTtsWorkState.Error(err)
            return TtsInstallerLaunchResult.Failed(err)
        }

        if (!context.packageManager.canRequestPackageInstalls()) {
            _workState.value = BundledTtsWorkState.NeedUnknownSourcesPermission(apkFile.absolutePath)
            openUnknownSourcesSettings()
            return TtsInstallerLaunchResult.NeedUnknownSourcesPermission
        }

        return runCatching {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
            _workState.value = BundledTtsWorkState.GuidedNonRootStep(
                message = "已唤起系统安装器：请点「安装」，装完返回后点「去设默认语音引擎」选择 Sherpa-ONNX 即可。",
                apkPath = apkFile.absolutePath,
                maintenanceWindowOpened = maintenanceWindowOpened
            )
            TtsInstallerLaunchResult.Launched
        }.getOrElse { ex ->
            val err = "无法调起系统安装器：${ex.message}"
            _workState.value = BundledTtsWorkState.Error(err)
            TtsInstallerLaunchResult.Failed(err)
        }
    }

    fun openUnknownSourcesSettings() {
        runCatching {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    suspend fun clearExtractedCache(): Long = withContext(Dispatchers.IO) {
        workMutex.withLock {
            var freed = 0L
            bundleDir.listFiles()?.forEach { f ->
                val len = f.length()
                if (f.delete()) freed += len
            }
            freed
        }
    }

    private fun isBundledApkExtractedAndValid(verifyHashStrictly: Boolean): Boolean {
        val file = extractedBundledApk
        val expectedSize = BuildConfig.BUNDLED_TTS_SIZE_BYTES
        val expectedSha = BuildConfig.BUNDLED_TTS_SHA256.lowercase()
        if (!file.exists() || !file.isFile) return false
        if (expectedSize > 0L && file.length() != expectedSize) return false
        if (expectedSha.isBlank()) return file.length() > 1024L

        if (!verifyHashStrictly) {
            val marker = runCatching { shaMarkerFile.readText(Charsets.UTF_8).trim() }.getOrDefault("")
            return marker == "$expectedSha:$expectedSize"
        }

        val actualSha = runCatching { computeFileSha256(file) }.getOrDefault("")
        val ok = actualSha == expectedSha
        if (ok) {
            runCatching { shaMarkerFile.writeText("$actualSha:${file.length()}", Charsets.UTF_8) }
        }
        return ok
    }

    private fun computeFileSha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered(128 * 1024).use { input ->
            val buf = ByteArray(128 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun isPackageInstalled(pkg: String): Boolean {
        if (pkg.isBlank()) return false
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(pkg, 0)
            }
            true
        }.getOrDefault(false)
    }

    private fun readDefaultSystemTtsEngine(): String {
        return runCatching {
            Settings.Secure.getString(context.contentResolver, "tts_default_synth").orEmpty().trim()
        }.getOrDefault("")
    }
}
