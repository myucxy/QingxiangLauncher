package com.qingxiang.launcher.core.rom

import com.qingxiang.launcher.core.guard.root.ShellExecutor
import com.qingxiang.launcher.core.guard.root.ShellResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeLunarisShell : ShellExecutor {
    val commands = mutableListOf<String>()

    override suspend fun isRootAvailable(): Boolean = true

    override suspend fun execRoot(command: String, timeoutSeconds: Long): ShellResult {
        commands.add(command)
        return when (command) {
            "cmd overlay list android" -> ShellResult(
                0,
                "[x] com.android.internal.systemui.navbar.gestural\n[ ] com.android.internal.systemui.navbar.threebutton",
                ""
            )
            "settings get system font_scale" -> ShellResult(0, "1.0", "")
            "settings get secure font_weight_adjustment" -> ShellResult(0, "0", "")
            "settings get secure long_press_timeout" -> ShellResult(0, "400", "")
            "settings get system screen_off_timeout" -> ShellResult(0, "60000", "")
            "settings get system accelerometer_rotation" -> ShellResult(0, "1", "")
            "settings get secure sysui_qs_tiles" -> ShellResult(0, "internet,bt,flashlight,custom(com.demo/.Tile)", "")
            "settings get global private_dns_mode" -> ShellResult(0, "opportunistic", "")
            else -> ShellResult(0, "ok", "")
        }
    }
}

class LunarisSeniorOptimizerTest {

    @Test
    fun `snapshots original settings, applies LunarisAOSP senior optimizations, and protects essential apps from silencing`() = runTest {
        val shell = FakeLunarisShell()
        val optimizer = LunarisSeniorOptimizer("com.qingxiang.launcher", shell)

        val options = LunarisOptimizationOptions(
            globalLargeBoldFont = true,
            antiTremorAndTimeout = true,
            threeButtonNavigation = true,
            minimalQuickSettingsTiles = true,
            weChatAndLauncherKeepAlive = true,
            privateDnsAdBlock = true,
            silenceNonWhitelistNotifications = true
        )

        val result = optimizer.applyRootOptimizations(
            options = options,
            existingBackup = null,
            privateDnsHost = "dns.adguard-dns.com",
            candidatePackagesToSilence = listOf(
                "com.tencent.mm",
                "com.google.android.dialer",
                "com.whitelisted.video",
                "com.spam.news",
                "com.bad; rm -rf /"
            ),
            whitelistedPackages = setOf("com.whitelisted.video")
        ).getOrThrow()

        assertTrue(result.backup.wasGesturalNav)
        assertEquals("1.0", result.backup.fontScale)
        assertEquals("internet,bt,flashlight,custom(com.demo/.Tile)", result.backup.sysuiQsTiles)
        assertEquals(setOf("com.spam.news"), result.backup.silencedPackages)

        assertTrue(shell.commands.contains("settings put system font_scale 1.30"))
        assertTrue(shell.commands.contains("settings put secure font_weight_adjustment 300"))
        assertTrue(shell.commands.contains("settings put secure long_press_timeout 1000"))
        assertTrue(shell.commands.contains("cmd overlay enable com.android.internal.systemui.navbar.threebutton"))
        assertTrue(shell.commands.contains("settings put secure sysui_qs_tiles flashlight"))
        assertTrue(shell.commands.contains("dumpsys deviceidle whitelist +com.tencent.mm"))
        assertTrue(shell.commands.contains("appops set com.qingxiang.launcher ACCESS_RESTRICTED_SETTINGS allow"))
        assertTrue(shell.commands.contains("settings put global captive_portal_https_url https://connect.rom.miui.com/generate_204"))
        assertTrue(
            shell.commands.contains(
                "cmd overlay fabricate --target com.android.launcher3 --name ${LunarisSeniorOptimizer.RECENTS_CLEAR_ALL_OVERLAY_NAME} com.android.launcher3:string/recents_clear_all_title 0x03 '全部清除'"
            )
        )
        assertTrue(shell.commands.contains("cmd overlay enable ${LunarisSeniorOptimizer.RECENTS_CLEAR_ALL_OVERLAY_ID}"))
        assertTrue(result.backup.recentsClearAllLocalizedApplied)
        assertTrue(shell.commands.contains("cmd appops set com.spam.news POST_NOTIFICATION ignore"))
        // Essential & whitelisted apps must never be silenced, and injected package names rejected
        assertFalse(shell.commands.any { it.contains("com.tencent.mm POST_NOTIFICATION ignore") })
        assertFalse(shell.commands.any { it.contains("com.whitelisted.video POST_NOTIFICATION ignore") })
        assertFalse(shell.commands.any { it.contains("rm -rf") })
    }

    @Test
    fun `preserves existing pre-optimization backup when re-applying optimizations`() = runTest {
        val shell = FakeLunarisShell()
        val optimizer = LunarisSeniorOptimizer("com.qingxiang.launcher", shell)
        val original = LunarisSystemBackup(fontScale = "0.95", wasGesturalNav = true)

        val res = optimizer.applyRootOptimizations(
            options = LunarisOptimizationOptions(globalLargeBoldFont = true),
            existingBackup = original
        ).getOrThrow()

        assertEquals("0.95", res.backup.fontScale)
        assertTrue(res.backup.wasGesturalNav)
    }

    @Test
    fun `restores original settings safely while rejecting poisoned backup fields`() = runTest {
        val shell = FakeLunarisShell()
        val optimizer = LunarisSeniorOptimizer("com.qingxiang.launcher", shell)

        val backup = LunarisSystemBackup(
            fontScale = "1.0",
            fontWeightAdjustment = "0; rm -rf /",
            longPressTimeout = "400",
            screenOffTimeout = "60000",
            sysuiQsTiles = "internet,flashlight,custom(com.demo/.Tile)",
            wasGesturalNav = true,
            privateDnsMode = "opportunistic",
            silencedPackages = setOf("com.spam.news", "bad; id"),
            recentsClearAllLocalizedApplied = true
        )

        val restored = optimizer.restoreFromBackup(backup)
        assertTrue(restored.isSuccess)
        assertTrue(shell.commands.contains("settings put system font_scale 1.0"))
        assertTrue(shell.commands.contains("settings put secure sysui_qs_tiles 'internet,flashlight,custom(com.demo/.Tile)'"))
        assertTrue(shell.commands.contains("cmd overlay enable com.android.internal.systemui.navbar.gestural"))
        assertTrue(shell.commands.contains("cmd overlay disable ${LunarisSeniorOptimizer.RECENTS_CLEAR_ALL_OVERLAY_ID}"))
        assertTrue(shell.commands.contains("cmd appops set com.spam.news POST_NOTIFICATION allow"))
        assertFalse(shell.commands.any { it.contains("rm -rf") })
        assertFalse(shell.commands.any { it.contains("bad; id") })
    }
}
