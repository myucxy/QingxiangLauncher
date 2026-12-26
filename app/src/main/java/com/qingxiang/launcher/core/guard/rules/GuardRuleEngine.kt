package com.qingxiang.launcher.core.guard.rules

import com.qingxiang.launcher.core.wechat.UiNodeSnapshot
import com.qingxiang.launcher.core.wechat.UiScreenSnapshot
import com.qingxiang.launcher.data.prefs.GuardSettings
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class GuardRuleCategory(val label: String) {
    INSTALLER_BLOCK("拦截非法安装"),
    DOWNLOAD_POPUP_BLOCK("拦截诱导下载"),
    AD_SKIP("跳过广告弹窗")
}

@Serializable
data class CustomGuardRule(
    val id: String,
    val description: String,
    val targetPackages: List<String> = emptyList(),
    val requiredAnyText: List<String> = emptyList(),
    val clickTokens: List<String> = emptyList(),
    val fallbackBack: Boolean = false
)

sealed interface GuardDecision {
    data object Allow : GuardDecision
    data class ClickNode(
        val nodeId: Int,
        val ruleId: String,
        val category: GuardRuleCategory,
        val reason: String
    ) : GuardDecision

    data class PerformBack(
        val ruleId: String,
        val category: GuardRuleCategory,
        val reason: String
    ) : GuardDecision
}

/**
 * Pure deterministic rule engine for blocking unauthorized app installations,
 * deceptive APK download prompts, and splash/popup ads across major Chinese Android ROMs.
 */
class GuardRuleEngine(
    private val selfPackageName: String = "com.qingxiang.launcher"
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    @Volatile
    private var cachedRawRules: String = ""
    @Volatile
    private var cachedParsedRules: List<CustomGuardRule> = emptyList()

    companion object {
        /** Packages that must NEVER be interfered with to protect calls, SOS, permissions, Recents, and system UI. */
        val NEVER_INTERFERE_PACKAGES: Set<String> = setOf(
            "com.android.systemui",
            "com.android.launcher3",
            "com.android.emergency",
            "com.google.android.apps.safetyhub",
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller",
            "com.android.incallui",
            "com.android.server.telecom",
            "com.android.dialer",
            "com.google.android.dialer",
            "com.oplus.dialer",
            "com.coloros.dialer",
            "com.oneplus.dialer",
            "com.oplus.incallui",
            "com.vivo.dialer",
            "com.bbk.dialer",
            "com.samsung.android.dialer",
            "com.samsung.android.incallui",
            "com.samsung.android.app.telephonyui",
            "com.android.contacts",
            "com.google.android.contacts",
            "com.huawei.contacts",
            "com.hihonor.contacts",
            "com.android.mms",
            "com.android.messaging",
            "com.google.android.apps.messaging",
            "com.android.deskclock",
            "com.android.phone"
        )

        /**
         * Dedicated package installers, third-party/vendor app stores, and quick-app launchers
         * that can be blocked outright when not in maintenance mode.
         */
        val STRICT_INSTALLER_PACKAGES: Set<String> = setOf(
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.miui.packageinstaller",
            "com.oplus.packageinstaller",
            "com.oplus.appdetail",
            "com.samsung.android.packageinstaller",
            "com.rosan.installer.x",
            "com.aefyr.sai",
            "com.android.vending",
            "com.tencent.android.qqdownloader",
            "com.wandoujia.phoenix2",
            "com.qihoo.appstore",
            "com.baidu.appsearch",
            "com.huawei.appmarket",
            "com.hihonor.appmarket",
            "com.vivo.appstore",
            "com.bbk.appstore",
            "com.heytap.market",
            "com.xiaomi.market",
            "com.miui.hybrid",
            "com.nearme.instant.platform",
            "com.vivo.hybrid"
        )

        /**
         * Multi-purpose vendor security/permission apps (also used for autostart/permissions setup).
         * NEVER block blindly; require explicit install confirmation signals so guardian settings work!
         */
        val SECURITY_CENTER_PACKAGES: Set<String> = setOf(
            "com.coloros.safecenter",
            "com.oplus.safecenter",
            "com.miui.securitycenter",
            "com.iqoo.secure"
        )

        val INSTALL_CONFIRM_SIGNALS: List<String> = listOf(
            "继续安装",
            "允许安装",
            "立即安装",
            "要安装此应用吗",
            "安装此应用",
            "是否安装",
            "安装未知应用",
            "授权本次安装",
            "安全安装",
            "单次授权安装",
            "安装该应用",
            "Do you want to install",
            "Install this app",
            "Install app",
            "Install unknown apps",
            "Allow from this source"
        )

        val CANCEL_BUTTON_TOKENS: List<String> = listOf(
            "取消",
            "拒绝",
            "禁止",
            "不允许",
            "暂不安装",
            "暂不下载",
            "不安装",
            "不了",
            "以后再说",
            "退出安装",
            "关闭",
            "Cancel",
            "Decline",
            "Deny",
            "Don't allow",
            "Not now",
            "Close"
        )

        val DECEPTIVE_DOWNLOAD_SIGNALS: List<String> = listOf(
            "高速下载",
            "安全下载",
            "安全高速下载",
            "极速下载",
            "普通下载",
            "立即下载",
            "一键下载",
            "立即安装体验",
            "下载并安装",
            "是否下载",
            "允许下载",
            "仍然下载",
            "仍要下载",
            "文件可能有害",
            "Download anyway",
            "File might be harmful",
            "Download file"
        )

        private val SPLASH_SKIP_REGEX = Regex(
            pattern = "^(跳过(\\s*广告)?(\\s*\\d+[sS秒]?)?|\\d+[sS秒]?\\s*跳过|关闭广告|跳过\\s*\\|\\s*\\d+.*)$"
        )

        private val sharedJson = Json {
            ignoreUnknownKeys = true
            prettyPrint = true
            encodeDefaults = true
        }

        fun defaultCustomRulesTemplate(): String {
            val sample = listOf(
                CustomGuardRule(
                    id = "sample_teen_popup",
                    description = "示例：自动关闭视频软件弹窗",
                    targetPackages = listOf("com.example.video"),
                    requiredAnyText = listOf("青少年模式"),
                    clickTokens = listOf("我知道了", "关闭"),
                    fallbackBack = false
                )
            )
            return sharedJson.encodeToString(sample)
        }

        fun validateCustomRulesJson(rawJson: String): Result<List<CustomGuardRule>> = runCatching {
            if (rawJson.isBlank()) return@runCatching emptyList()
            sharedJson.decodeFromString<List<CustomGuardRule>>(rawJson)
        }
    }

    fun evaluate(
        screen: UiScreenSnapshot,
        settings: GuardSettings,
        isMaintenanceMode: Boolean,
        isWeChatAutomationActive: Boolean
    ): GuardDecision {
        val pkg = screen.packageName
        if (pkg.isBlank() || pkg == selfPackageName || pkg in NEVER_INTERFERE_PACKAGES) {
            return GuardDecision.Allow
        }

        if (isWeChatAutomationActive && pkg == "com.tencent.mm") {
            return GuardDecision.Allow
        }

        // 1. Block unauthorized APK / app store installation (paused during maintenance mode)
        if (!isMaintenanceMode && settings.accessibilityBlockInstaller) {
            evaluateInstallerBlock(screen)?.let { return it }
        }

        // 2. Block deceptive download popups (paused during maintenance mode)
        if (!isMaintenanceMode && settings.accessibilityBlockDownloadPopup) {
            evaluateDownloadPopupBlock(screen)?.let { return it }
        }

        // 3. Evaluate custom JSON rules configured by guardian (paused completely during maintenance mode)
        if (!isMaintenanceMode && settings.customGuardRulesJson.isNotBlank()) {
            evaluateCustomRules(screen, settings.customGuardRulesJson, isMaintenanceMode)?.let { return it }
        }

        // 4. Skip splash ads & explicit ad close buttons (never touch WeChat, Settings, or vendor security centers)
        if (settings.accessibilitySkipAds &&
            pkg != "com.tencent.mm" &&
            pkg != "com.android.settings" &&
            pkg !in SECURITY_CENTER_PACKAGES
        ) {
            evaluateAdSkip(screen)?.let { return it }
        }

        return GuardDecision.Allow
    }

    private fun evaluateInstallerBlock(screen: UiScreenSnapshot): GuardDecision? {
        val pkg = screen.packageName
        // Never disrupt WeChat chats or calls when a message mentions "安装" or "install"
        if (pkg == "com.tencent.mm") return null

        val isStrictInstaller = pkg in STRICT_INSTALLER_PACKAGES
        val isSecurityCenter = pkg in SECURITY_CENTER_PACKAGES
        val hasInstallSignal = screen.nodes.any { node ->
            val t = node.text.trim()
            val d = node.contentDescription.trim()
            // Match dialog titles/buttons only (avoid matching long unrelated settings paragraphs)
            val shortText = if (t.length <= 36) t else ""
            val shortDesc = if (d.length <= 36) d else ""
            val combined = "$shortText $shortDesc"
            val matchedPhrase = combined.isNotBlank() &&
                INSTALL_CONFIRM_SIGNALS.any { combined.contains(it, ignoreCase = true) }
            val matchedExactInstallBtn = (isStrictInstaller || isSecurityCenter) &&
                (t.equals("Install", ignoreCase = true) || d.equals("Install", ignoreCase = true))
            matchedPhrase || matchedExactInstallBtn
        }

        // Security centers (OPPO/Xiaomi/vivo permission UIs) ONLY trigger when explicit install confirmation appears
        if (isSecurityCenter && !hasInstallSignal) {
            return null
        }

        if (!isStrictInstaller && !hasInstallSignal) return null

        val cancelNode = findCancelNode(screen.nodes)
        return if (cancelNode != null) {
            GuardDecision.ClickNode(
                nodeId = cancelNode.id,
                ruleId = "builtin_installer_cancel",
                category = GuardRuleCategory.INSTALLER_BLOCK,
                reason = "拦截非法软件安装界面 ($pkg)"
            )
        } else {
            GuardDecision.PerformBack(
                ruleId = "builtin_installer_back",
                category = GuardRuleCategory.INSTALLER_BLOCK,
                reason = "强行退出安装器界面 ($pkg)"
            )
        }
    }

    /**
     * Only matches short button/dialog texts (<= 28 chars) to avoid false positives
     * when reading legitimate news/WeChat articles that merely mention words like "立即下载".
     */
    private fun evaluateDownloadPopupBlock(screen: UiScreenSnapshot): GuardDecision? {
        if (screen.packageName in SECURITY_CENTER_PACKAGES ||
            screen.packageName == "com.tencent.mm" ||
            screen.packageName == "com.android.settings"
        ) return null

        val hasDeceptiveButtonOrDialog = screen.nodes.any { node ->
            val t = node.text.trim()
            val d = node.contentDescription.trim()
            val checkText = t.isNotEmpty() && t.length <= 28
            val checkDesc = d.isNotEmpty() && d.length <= 28
            val matchSignal = (checkText && DECEPTIVE_DOWNLOAD_SIGNALS.any { t.contains(it, ignoreCase = true) }) ||
                (checkDesc && DECEPTIVE_DOWNLOAD_SIGNALS.any { d.contains(it, ignoreCase = true) })
            val matchApk = (checkText && t.contains(".apk", ignoreCase = true)) ||
                (checkDesc && d.contains(".apk", ignoreCase = true))
            matchSignal || matchApk
        }
        if (!hasDeceptiveButtonOrDialog) return null

        val cancelNode = findCancelNode(screen.nodes) ?: return null
        return GuardDecision.ClickNode(
            nodeId = cancelNode.id,
            ruleId = "builtin_download_popup_cancel",
            category = GuardRuleCategory.DOWNLOAD_POPUP_BLOCK,
            reason = "拦截广告诱导下载弹窗 (${screen.packageName})"
        )
    }

    private fun evaluateAdSkip(screen: UiScreenSnapshot): GuardDecision? {
        val skipNode = screen.nodes.firstOrNull { node ->
            val text = node.text.trim()
            val desc = node.contentDescription.trim()
            val matchText = text.isNotEmpty() && text.length <= 12 && SPLASH_SKIP_REGEX.matches(text)
            val matchDesc = desc.isNotEmpty() && desc.length <= 12 && SPLASH_SKIP_REGEX.matches(desc)
            matchText || matchDesc
        } ?: return null

        return GuardDecision.ClickNode(
            nodeId = skipNode.id,
            ruleId = "builtin_splash_ad_skip",
            category = GuardRuleCategory.AD_SKIP,
            reason = "自动跳过开屏/弹窗广告 (${screen.packageName})"
        )
    }

    private fun getParsedCustomRules(rawJson: String): List<CustomGuardRule> {
        if (rawJson == cachedRawRules) return cachedParsedRules
        val parsed = runCatching { json.decodeFromString<List<CustomGuardRule>>(rawJson) }
            .getOrDefault(emptyList())
        cachedRawRules = rawJson
        cachedParsedRules = parsed
        return parsed
    }

    private fun evaluateCustomRules(
        screen: UiScreenSnapshot,
        rawJson: String,
        isMaintenanceMode: Boolean
    ): GuardDecision? {
        val rules = getParsedCustomRules(rawJson)
        for (rule in rules) {
            if (rule.targetPackages.isNotEmpty() && screen.packageName !in rule.targetPackages) {
                continue
            }
            if (isMaintenanceMode && rule.id.contains("install", ignoreCase = true)) {
                continue
            }
            val matchedRequired = rule.requiredAnyText.isEmpty() || screen.nodes.any { node ->
                val combined = "${node.text} ${node.contentDescription}"
                rule.requiredAnyText.any { combined.contains(it, ignoreCase = true) }
            }
            if (!matchedRequired) continue

            val clickNode = screen.nodes.firstOrNull { it.matchesAnyToken(rule.clickTokens) }
            if (clickNode != null) {
                return GuardDecision.ClickNode(
                    nodeId = clickNode.id,
                    ruleId = rule.id,
                    category = GuardRuleCategory.AD_SKIP,
                    reason = rule.description.ifBlank { "命中自定义规则 ${rule.id}" }
                )
            }
            if (rule.fallbackBack) {
                return GuardDecision.PerformBack(
                    ruleId = rule.id,
                    category = GuardRuleCategory.AD_SKIP,
                    reason = rule.description.ifBlank { "命中自定义规则 ${rule.id}" }
                )
            }
        }
        return null
    }

    private fun findCancelNode(nodes: List<UiNodeSnapshot>): UiNodeSnapshot? {
        return nodes.firstOrNull { node ->
            val t = node.text.trim()
            val d = node.contentDescription.trim()
            CANCEL_BUTTON_TOKENS.any { token ->
                t.equals(token, ignoreCase = true) || d.equals(token, ignoreCase = true)
            }
        }
    }
}
