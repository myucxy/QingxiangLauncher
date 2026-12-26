package com.qingxiang.launcher.core.guard.root

import com.qingxiang.launcher.core.accessibility.QingxiangAccessibilityService
import com.qingxiang.launcher.core.call.WeChatCallNotificationListener
import java.io.File

/**
 * Root-level privilege operations (Magisk / KernelSU / su).
 * Every parameter (package names, component tokens, hostnames) is strictly validated
 * against whitelisted regexes to eliminate shell injection as uid=0.
 */
class RootPolicyController(
    private val appPackageName: String,
    private val shell: ShellExecutor = RootShellExecutor()
) {

    suspend fun isRootAvailable(): Boolean = shell.isRootAvailable()

    suspend fun freezePackage(packageName: String): Result<String> {
        if (!ProtectedPackages.isValidPackageName(packageName)) {
            return Result.failure(IllegalArgumentException("非法包名格式: $packageName"))
        }
        if (ProtectedPackages.isProtectedFromFreeze(packageName)) {
            return Result.failure(IllegalArgumentException("系统核心组件受保护，禁止冻结: $packageName"))
        }
        val res = shell.execRoot("pm disable-user --user 0 $packageName")
        return if (res.isSuccess) {
            Result.success("已静默冻结 $packageName")
        } else {
            Result.failure(IllegalStateException(res.stderr.ifBlank { "冻结失败 (code=${res.exitCode})" }))
        }
    }

    suspend fun unfreezePackage(packageName: String): Result<String> {
        if (!ProtectedPackages.isValidPackageName(packageName)) {
            return Result.failure(IllegalArgumentException("非法包名格式: $packageName"))
        }
        val res = shell.execRoot("pm enable $packageName")
        return if (res.isSuccess) {
            Result.success("已恢复启用 $packageName")
        } else {
            Result.failure(IllegalStateException(res.stderr.ifBlank { "恢复失败 (code=${res.exitCode})" }))
        }
    }

    /**
     * Grants Accessibility, NotificationListener, Battery Whitelist, Core Phone Permissions,
     * and Default Home (including Android 10+ Home Role) via Root without clobbering existing
     * accessibility services and with strict token validation.
     */
    suspend fun applySelfProtectionAndKeepAlive(
        rebindZombieAccessibility: Boolean = false
    ): Result<String> {
        if (!ProtectedPackages.isValidPackageName(appPackageName)) {
            return Result.failure(IllegalArgumentException("非法应用包名"))
        }

        val a11yClass = QingxiangAccessibilityService::class.java.name
        val a11yComponent = "$appPackageName/$a11yClass"
        val currentServicesRes = shell.execRoot("settings get secure enabled_accessibility_services")
        if (!currentServicesRes.isSuccess) {
            return Result.failure(
                IllegalStateException("无法读取当前无障碍配置: ${currentServicesRes.stderr.ifBlank { "code=${currentServicesRes.exitCode}" }}")
            )
        }

        val sanitizedExisting = currentServicesRes.stdout
            .takeIf { it.isNotBlank() && it != "null" }
            ?.split(":")
            ?.map { it.trim() }
            ?.filter { token -> ProtectedPackages.isValidComponentToken(token) }
            ?.toMutableList()
            ?: mutableListOf()

        val canonicalTarget = canonicalComponentKey(a11yComponent)
        val alreadyPresent = sanitizedExisting.any { canonicalComponentKey(it) == canonicalTarget }
        if (!alreadyPresent) {
            sanitizedExisting.add(a11yComponent)
        }
        val mergedA11y = sanitizedExisting.joinToString(":")
        if (mergedA11y.isBlank() || mergedA11y.any { it == '\'' || it == '"' || it == ';' || it == '`' || it == '$' }) {
            return Result.failure(IllegalStateException("无障碍组件字符串校验异常，已拒绝执行"))
        }

        val notifComponent = "$appPackageName/${WeChatCallNotificationListener::class.java.name}"

        val commands = buildList {
            // Unlock Android 13-16 Restricted Settings & unrestricted background execution (LunarisAOSP / AOSP)
            add("appops set $appPackageName ACCESS_RESTRICTED_SETTINGS allow")
            add("cmd appops set $appPackageName RUN_ANY_IN_BACKGROUND allow")
            // Keep core phone/caller-ID runtime permissions granted against Android auto-revoke
            add("pm grant $appPackageName android.permission.CALL_PHONE")
            add("pm grant $appPackageName android.permission.READ_PHONE_STATE")
            add("pm grant $appPackageName android.permission.READ_CALL_LOG")
            add("pm grant $appPackageName android.permission.READ_CONTACTS")
            if (rebindZombieAccessibility) {
                add("settings put secure accessibility_enabled 0")
            }
            add("settings put secure enabled_accessibility_services $mergedA11y")
            add("settings put secure accessibility_enabled 1")
            add("cmd notification allow_listener $notifComponent")
            add("dumpsys deviceidle whitelist +$appPackageName")
            add("cmd role add-role-holder --user 0 android.app.role.HOME $appPackageName")
            add("cmd package set-home-activity $appPackageName/.MainActivity")
            // Keep offline Sherpa-ONNX TTS background playback alive if installed (optional)
            add("dumpsys deviceidle whitelist +com.k2fsa.sherpa.onnx.tts.engine")
            add("cmd appops set com.k2fsa.sherpa.onnx.tts.engine RUN_ANY_IN_BACKGROUND allow")
            add("cmd appops set com.k2fsa.sherpa.onnx.tts.engine PLAY_AUDIO allow")
        }

        val failures = mutableListOf<String>()
        for (cmd in commands) {
            val r = shell.execRoot(cmd)
            // Optional compatibility commands vary slightly across Android 10 vs Android 15/16 ROMs or optional packages
            val isOptionalCompat = cmd.startsWith("cmd package set-home-activity") ||
                cmd.startsWith("appops set") ||
                cmd.startsWith("cmd appops set") ||
                cmd.startsWith("pm grant") ||
                cmd.contains("com.k2fsa.sherpa.onnx.tts.engine")
            if (!r.isSuccess && !isOptionalCompat) {
                failures.add("${cmd.substringBefore(' ')}: ${r.stderr.ifBlank { "code=${r.exitCode}" }}")
            }
        }

        return if (failures.isEmpty()) {
            Result.success("Root 一键守护与防杀保活已生效")
        } else {
            Result.failure(IllegalStateException("部分命令失败: ${failures.joinToString("; ")}"))
        }
    }

    suspend fun setPrivateDnsAdBlock(hostname: String): Result<String> {
        val trimmed = hostname.trim()
        if (!ProtectedPackages.isValidDnsHostname(trimmed)) {
            return Result.failure(IllegalArgumentException("非法 DNS 域名格式: $trimmed"))
        }
        val r1 = shell.execRoot("settings put global private_dns_mode hostname")
        val r2 = shell.execRoot("settings put global private_dns_specifier $trimmed")
        return if (r1.isSuccess && r2.isSuccess) {
            Result.success("已开启全机广告过滤 DNS: $trimmed")
        } else {
            Result.failure(IllegalStateException("设置私人 DNS 失败: ${r1.stderr} ${r2.stderr}".trim()))
        }
    }

    suspend fun clearPrivateDns(): Result<String> {
        val r = shell.execRoot("settings put global private_dns_mode opportunistic")
        return if (r.isSuccess) {
            Result.success("已恢复系统默认 DNS")
        } else {
            Result.failure(IllegalStateException("恢复 DNS 失败: ${r.stderr}"))
        }
    }

    /**
     * Enables or disables cellular mobile data via Root without affecting voice calls or SMS.
     * Covers default data, dual-SIM slots (mobile_data0/1), dynamic newly-inserted SIM subscription IDs
     * (`mobile_data<subId>`), and `mobile_data_always_on` so hot-swapping or inserting a SIM later
     * never leaks cellular data.
     */
    suspend fun setMobileDataEnabled(
        enabled: Boolean,
        activeSubIds: List<Int> = emptyList()
    ): Result<String> {
        val safeSubIds = activeSubIds.filter { it in 1..999 }.distinct()
        val commands = if (!enabled) {
            buildList {
                add("svc data disable" to true)
                add("cmd phone data disable" to false)
                add("settings put global mobile_data 0" to true)
                add("settings put global mobile_data0 0" to false)
                add("settings put global mobile_data1 0" to false)
                add("settings put global mobile_data_always_on 0" to false)
                for (subId in safeSubIds) {
                    if (subId != 1) {
                        add("settings put global mobile_data$subId 0" to false)
                    }
                }
            }
        } else {
            buildList {
                add("svc data enable" to true)
                add("cmd phone data enable" to false)
                add("settings put global mobile_data 1" to true)
                for (subId in safeSubIds) {
                    add("settings put global mobile_data$subId 1" to false)
                }
            }
        }
        val failures = mutableListOf<String>()
        for ((cmd, required) in commands) {
            val res = shell.execRoot(cmd)
            if (!res.isSuccess && required) {
                failures.add("${cmd.substringBefore(' ')}: ${res.stderr.ifBlank { "code=${res.exitCode}" }}")
            }
        }
        return if (failures.isEmpty()) {
            Result.success(
                if (!enabled) "已关闭移动数据（通话与短信不受影响）" else "已恢复允许使用移动数据"
            )
        } else {
            Result.failure(IllegalStateException("移动数据控制失败: ${failures.joinToString("; ")}"))
        }
    }

    /**
     * Installs an offline TTS APK via Root stdin streaming (`cat ... | pm install -r -S <size>`)
     * so SELinux enforcing ROMs never reject app-private file paths, then configures it as the
     * system default TTS engine and whitelists background audio playback.
     */
    suspend fun installApkAndConfigureDefaultTts(
        apkFile: File,
        targetPackage: String
    ): Result<String> {
        if (!ProtectedPackages.isValidPackageName(targetPackage)) {
            return Result.failure(IllegalArgumentException("非法语音引擎包名: $targetPackage"))
        }
        val path = apkFile.absolutePath
        if (!apkFile.exists() || !apkFile.isFile || apkFile.length() <= 0L) {
            return Result.failure(IllegalArgumentException("离线语音安装包不存在或已损坏"))
        }
        if (path.any { it == '\'' || it == '"' || it == ';' || it == '`' || it == '$' || it == '\n' || it == '\r' }) {
            return Result.failure(IllegalArgumentException("安装包路径包含非法字符"))
        }

        val size = apkFile.length()
        val installRes = shell.execRoot(
            "cat '$path' | pm install -r -S $size",
            timeoutSeconds = 90L
        )
        val succeeded = installRes.isSuccess &&
            installRes.stdout.contains("Success", ignoreCase = true) &&
            !installRes.stdout.contains("Failure", ignoreCase = true)
        if (!succeeded) {
            return Result.failure(
                IllegalStateException(
                    "Root 安装失败: ${installRes.stderr.ifBlank { installRes.stdout.ifBlank { "code=${installRes.exitCode}" } }}"
                )
            )
        }
        return setDefaultTtsEngine(targetPackage).map {
            "离线中文语音包已静默安装并自动设为系统默认引擎！"
        }
    }

    suspend fun setDefaultTtsEngine(targetPackage: String): Result<String> {
        if (!ProtectedPackages.isValidPackageName(targetPackage)) {
            return Result.failure(IllegalArgumentException("非法语音引擎包名: $targetPackage"))
        }
        val rDefault = shell.execRoot("settings put secure tts_default_synth $targetPackage")
        shell.execRoot("dumpsys deviceidle whitelist +$targetPackage")
        shell.execRoot("cmd appops set $targetPackage RUN_ANY_IN_BACKGROUND allow")
        shell.execRoot("cmd appops set $targetPackage PLAY_AUDIO allow")
        return if (rDefault.isSuccess) {
            Result.success("已自动将 $targetPackage 设为默认语音引擎并加入防休眠白名单")
        } else {
            Result.failure(IllegalStateException("设置默认语音引擎失败: ${rDefault.stderr}"))
        }
    }

    /**
     * Re-applies the LunarisAOSP Recents "Clear all" -> "全部清除" FRRO overlay when Android 16
     * clears `com.android.shell` fabricated overlays on reboot. Returns true if re-applied.
     */
    suspend fun ensureLunarisRecentsLocalized(): Result<Boolean> {
        val listRes = shell.execRoot("cmd overlay list com.android.launcher3")
        if (listRes.isSuccess && (
                listRes.stdout.contains("[x] com.android.shell:qingxiang_recents_zh") ||
                    listRes.stdout.contains("[x] com.qingxiang.overlay.launcher3.recentszh")
                )
        ) {
            return Result.success(false)
        }
        val fabRes = shell.execRoot(
            "cmd overlay fabricate --target com.android.launcher3 --name qingxiang_recents_zh com.android.launcher3:string/recents_clear_all_title 0x03 '全部清除'"
        )
        val enRes = shell.execRoot("cmd overlay enable com.android.shell:qingxiang_recents_zh")
        return if (fabRes.isSuccess && enRes.isSuccess) {
            Result.success(true)
        } else {
            Result.failure(
                IllegalStateException(
                    "恢复最近任务汉化叠层失败: ${enRes.stderr.ifBlank { fabRes.stderr }}"
                )
            )
        }
    }

    companion object {
        internal fun canonicalComponentKey(token: String): String {
            val parts = token.split("/", limit = 2)
            if (parts.size != 2) return token.lowercase()
            val pkg = parts[0]
            val cls = if (parts[1].startsWith(".")) "$pkg${parts[1]}" else parts[1]
            return "$pkg/$cls".lowercase()
        }
    }
}
