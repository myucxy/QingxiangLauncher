package com.qingxiang.launcher.core.guard.rules

import com.qingxiang.launcher.core.wechat.UiNodeSnapshot
import com.qingxiang.launcher.core.wechat.UiScreenSnapshot
import com.qingxiang.launcher.data.prefs.GuardSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GuardRuleEngineTest {

    private val engine = GuardRuleEngine(selfPackageName = "com.qingxiang.launcher")
    private val defaultSettings = GuardSettings()

    @Test
    fun `blocks multi-vendor package installers when not in maintenance mode`() {
        val miuiInstaller = UiScreenSnapshot(
            packageName = "com.miui.packageinstaller",
            nodes = listOf(
                UiNodeSnapshot(id = 1, text = "要安装此应用吗？"),
                UiNodeSnapshot(id = 2, text = "继续安装", clickable = true),
                UiNodeSnapshot(id = 3, text = "取消", clickable = true)
            )
        )
        val decision = engine.evaluate(miuiInstaller, defaultSettings, isMaintenanceMode = false, isWeChatAutomationActive = false)
        assertTrue(decision is GuardDecision.ClickNode)
        assertEquals(3, (decision as GuardDecision.ClickNode).nodeId)
        assertEquals(GuardRuleCategory.INSTALLER_BLOCK, decision.category)

        // Maintenance mode permits guardian installation
        assertEquals(
            GuardDecision.Allow,
            engine.evaluate(miuiInstaller, defaultSettings, isMaintenanceMode = true, isWeChatAutomationActive = false)
        )
    }

    @Test
    fun `allows OPPO ColorOS safecenter autostart settings while still blocking install dialogs inside it`() {
        // Regression test (P0-8): normal autostart settings MUST NOT be blocked
        val colorOsAutostart = UiScreenSnapshot(
            packageName = "com.coloros.safecenter",
            nodes = listOf(
                UiNodeSnapshot(id = 1, text = "自启动管理"),
                UiNodeSnapshot(id = 2, text = "清享桌面"),
                UiNodeSnapshot(id = 3, text = "关闭", clickable = true)
            )
        )
        assertEquals(
            GuardDecision.Allow,
            engine.evaluate(colorOsAutostart, defaultSettings, isMaintenanceMode = false, isWeChatAutomationActive = false)
        )

        // Explicit install dialog inside safecenter MUST still be blocked
        val colorOsInstallConfirm = UiScreenSnapshot(
            packageName = "com.coloros.safecenter",
            nodes = listOf(
                UiNodeSnapshot(id = 1, text = "要安装此应用吗？"),
                UiNodeSnapshot(id = 2, text = "继续安装", clickable = true),
                UiNodeSnapshot(id = 3, text = "取消", clickable = true)
            )
        )
        val blocked = engine.evaluate(colorOsInstallConfirm, defaultSettings, isMaintenanceMode = false, isWeChatAutomationActive = false)
        assertTrue(blocked is GuardDecision.ClickNode)
        assertEquals(3, (blocked as GuardDecision.ClickNode).nodeId)
    }

    @Test
    fun `falls back to PerformBack when strict installer or quick app has no cancel button`() {
        val vivoStore = UiScreenSnapshot(
            packageName = "com.bbk.appstore",
            nodes = listOf(UiNodeSnapshot(id = 1, text = "立即安装", clickable = true))
        )
        assertTrue(
            engine.evaluate(vivoStore, defaultSettings, isMaintenanceMode = false, isWeChatAutomationActive = false)
                is GuardDecision.PerformBack
        )
    }

    @Test
    fun `blocks short deceptive APK download popup without false-closing long news articles`() {
        val browserPopup = UiScreenSnapshot(
            packageName = "com.android.browser",
            nodes = listOf(
                UiNodeSnapshot(id = 1, text = "发现新版清理大师.apk"),
                UiNodeSnapshot(id = 2, text = "高速下载", clickable = true),
                UiNodeSnapshot(id = 3, text = "暂不下载", clickable = true)
            )
        )
        val blocked = engine.evaluate(browserPopup, defaultSettings, isMaintenanceMode = false, isWeChatAutomationActive = false)
        assertTrue(blocked is GuardDecision.ClickNode)
        assertEquals(3, (blocked as GuardDecision.ClickNode).nodeId)

        // Regression test (P1-10): long news paragraph mentioning "立即下载" must NOT close the article
        val normalArticle = UiScreenSnapshot(
            packageName = "com.tencent.mm",
            nodes = listOf(
                UiNodeSnapshot(id = 1, text = "提醒广大老年朋友注意防骗，遇到陌生网页提示立即下载或高速下载链接时切勿点击，以免手机中毒造成财产损失。"),
                UiNodeSnapshot(id = 2, text = "关闭", clickable = true)
            )
        )
        assertEquals(
            GuardDecision.Allow,
            engine.evaluate(normalArticle, defaultSettings, isMaintenanceMode = false, isWeChatAutomationActive = false)
        )
    }

    @Test
    fun `skips splash ads while protecting self, InCallUI, and WeChat`() {
        val newsAppAd = UiScreenSnapshot(
            packageName = "com.ss.android.article.news",
            nodes = listOf(UiNodeSnapshot(id = 1, text = "跳过 4s", clickable = true))
        )
        val adDecision = engine.evaluate(newsAppAd, defaultSettings, isMaintenanceMode = false, isWeChatAutomationActive = false)
        assertEquals(1, (adDecision as GuardDecision.ClickNode).nodeId)

        val callScreen = UiScreenSnapshot(
            packageName = "com.android.incallui",
            nodes = listOf(UiNodeSnapshot(id = 1, text = "跳过", clickable = true))
        )
        assertEquals(
            GuardDecision.Allow,
            engine.evaluate(callScreen, defaultSettings, isMaintenanceMode = false, isWeChatAutomationActive = false)
        )

        val wechatScreen = UiScreenSnapshot(
            packageName = "com.tencent.mm",
            nodes = listOf(
                UiNodeSnapshot(id = 1, text = "立即下载"),
                UiNodeSnapshot(id = 2, text = "取消", clickable = true)
            )
        )
        assertEquals(
            GuardDecision.Allow,
            engine.evaluate(wechatScreen, defaultSettings, isMaintenanceMode = false, isWeChatAutomationActive = true)
        )
    }

    @Test
    fun `blocks Chrome harmful APK warnings in Chinese and English and protects Google Dialer on LunarisAOSP`() {
        val chromeZh = UiScreenSnapshot(
            packageName = "com.android.chrome",
            nodes = listOf(
                UiNodeSnapshot(id = 1, text = "文件可能有害"),
                UiNodeSnapshot(id = 2, text = "仍然下载", clickable = true),
                UiNodeSnapshot(id = 3, text = "取消", clickable = true)
            )
        )
        val zhDecision = engine.evaluate(chromeZh, defaultSettings, isMaintenanceMode = false, isWeChatAutomationActive = false)
        assertTrue(zhDecision is GuardDecision.ClickNode)
        assertEquals(3, (zhDecision as GuardDecision.ClickNode).nodeId)

        val chromeEn = UiScreenSnapshot(
            packageName = "com.android.chrome",
            nodes = listOf(
                UiNodeSnapshot(id = 1, text = "File might be harmful"),
                UiNodeSnapshot(id = 2, text = "Download anyway", clickable = true),
                UiNodeSnapshot(id = 3, text = "Cancel", clickable = true)
            )
        )
        val enDecision = engine.evaluate(chromeEn, defaultSettings, isMaintenanceMode = false, isWeChatAutomationActive = false)
        assertTrue(enDecision is GuardDecision.ClickNode)
        assertEquals(3, (enDecision as GuardDecision.ClickNode).nodeId)

        // Google Dialer on LunarisAOSP MUST never be touched
        val googleDialer = UiScreenSnapshot(
            packageName = "com.google.android.dialer",
            nodes = listOf(UiNodeSnapshot(id = 1, text = "跳过", clickable = true))
        )
        assertEquals(
            GuardDecision.Allow,
            engine.evaluate(googleDialer, defaultSettings, isMaintenanceMode = false, isWeChatAutomationActive = false)
        )

        // Play Store blocked outside maintenance, allowed inside maintenance
        val playStore = UiScreenSnapshot(
            packageName = "com.android.vending",
            nodes = listOf(UiNodeSnapshot(id = 1, text = "Install", clickable = true))
        )
        assertTrue(
            engine.evaluate(playStore, defaultSettings, isMaintenanceMode = false, isWeChatAutomationActive = false)
                is GuardDecision.PerformBack
        )
        assertEquals(
            GuardDecision.Allow,
            engine.evaluate(playStore, defaultSettings, isMaintenanceMode = true, isWeChatAutomationActive = false)
        )
        // Third-party store (Tencent App Store / 应用宝) blocked outside maintenance
        val qqDownloader = UiScreenSnapshot(
            packageName = "com.tencent.android.qqdownloader",
            nodes = listOf(UiNodeSnapshot(id = 1, text = "立即安装", clickable = true))
        )
        assertTrue(
            engine.evaluate(qqDownloader, defaultSettings, isMaintenanceMode = false, isWeChatAutomationActive = false)
                is GuardDecision.PerformBack
        )
        assertEquals(
            GuardDecision.Allow,
            engine.evaluate(qqDownloader, defaultSettings, isMaintenanceMode = true, isWeChatAutomationActive = false)
        )
    }

    @Test
    fun `evaluates guardian custom JSON rules`() {
        val customJson = """
            [
              {
                "id": "custom_popup_1",
                "description": "关闭青少年弹窗",
                "targetPackages": ["com.example.video"],
                "requiredAnyText": ["青少年模式"],
                "clickTokens": ["我知道了"]
              }
            ]
        """.trimIndent()
        val screen = UiScreenSnapshot(
            packageName = "com.example.video",
            nodes = listOf(
                UiNodeSnapshot(id = 1, text = "开启青少年模式"),
                UiNodeSnapshot(id = 2, text = "我知道了", clickable = true)
            )
        )
        val decision = engine.evaluate(
            screen = screen,
            settings = defaultSettings.copy(customGuardRulesJson = customJson),
            isMaintenanceMode = false,
            isWeChatAutomationActive = false
        )
        assertEquals("custom_popup_1", (decision as GuardDecision.ClickNode).ruleId)

        // Custom rules MUST pause during Maintenance Mode so guardian troubleshooting is never interfered with
        assertEquals(
            GuardDecision.Allow,
            engine.evaluate(
                screen = screen,
                settings = defaultSettings.copy(customGuardRulesJson = customJson),
                isMaintenanceMode = true,
                isWeChatAutomationActive = false
            )
        )
    }

    @Test
    fun `does not false-block Uninstall or Installed apps in Settings, WeChat chats, Emergency, or PermissionController`() {
        // Bare substring "Install" previously matched "Uninstall" / "Installed apps"!
        val settingsUninstall = UiScreenSnapshot(
            packageName = "com.android.settings",
            nodes = listOf(
                UiNodeSnapshot(id = 1, text = "Installed apps"),
                UiNodeSnapshot(id = 2, text = "Uninstall", clickable = true),
                UiNodeSnapshot(id = 3, text = "Cancel", clickable = true)
            )
        )
        assertEquals(
            GuardDecision.Allow,
            engine.evaluate(settingsUninstall, defaultSettings, isMaintenanceMode = false, isWeChatAutomationActive = false)
        )

        // WeChat chat mentioning APK or "立即下载" must NEVER be closed or Back-ed out
        val wechatChat = UiScreenSnapshot(
            packageName = "com.tencent.mm",
            nodes = listOf(
                UiNodeSnapshot(id = 1, text = "这是体检报告.apk"),
                UiNodeSnapshot(id = 2, text = "立即下载"),
                UiNodeSnapshot(id = 3, text = "取消", clickable = true)
            )
        )
        assertEquals(
            GuardDecision.Allow,
            engine.evaluate(wechatChat, defaultSettings, isMaintenanceMode = false, isWeChatAutomationActive = false)
        )

        // Emergency app and PermissionController are strictly protected from interference
        val emergencyScreen = UiScreenSnapshot(
            packageName = "com.android.emergency",
            nodes = listOf(
                UiNodeSnapshot(id = 1, text = "紧急联系人"),
                UiNodeSnapshot(id = 2, text = "跳过", clickable = true)
            )
        )
        assertEquals(
            GuardDecision.Allow,
            engine.evaluate(emergencyScreen, defaultSettings, isMaintenanceMode = false, isWeChatAutomationActive = false)
        )

        val permDialog = UiScreenSnapshot(
            packageName = "com.google.android.permissioncontroller",
            nodes = listOf(
                UiNodeSnapshot(id = 1, text = "要允许微信拨打电话吗？"),
                UiNodeSnapshot(id = 2, text = "仅在使用时允许", clickable = true),
                UiNodeSnapshot(id = 3, text = "取消", clickable = true)
            )
        )
        assertEquals(
            GuardDecision.Allow,
            engine.evaluate(permDialog, defaultSettings, isMaintenanceMode = false, isWeChatAutomationActive = false)
        )

        // Exact "Install" inside strict AOSP PackageInstaller MUST still be blocked
        val aospInstallerEn = UiScreenSnapshot(
            packageName = "com.android.packageinstaller",
            nodes = listOf(
                UiNodeSnapshot(id = 1, text = "Install", clickable = true),
                UiNodeSnapshot(id = 2, text = "Cancel", clickable = true)
            )
        )
        val blocked = engine.evaluate(aospInstallerEn, defaultSettings, isMaintenanceMode = false, isWeChatAutomationActive = false)
        assertTrue(blocked is GuardDecision.ClickNode)
        assertEquals(2, (blocked as GuardDecision.ClickNode).nodeId)
    }
}
