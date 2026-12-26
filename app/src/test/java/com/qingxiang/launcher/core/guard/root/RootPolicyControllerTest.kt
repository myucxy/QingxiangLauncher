package com.qingxiang.launcher.core.guard.root

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

private class FakeShellExecutor(
    private val existingAccessibilityServices: String = "com.other.app/.OtherService",
    private val failSettingsGet: Boolean = false,
    private val pmInstallStdout: String = "Success",
    private val overlayListStdout: String = "com.android.launcher3\n[x] com.android.launcher3.auto_generated_rro_product__"
) : ShellExecutor {
    val executedCommands = mutableListOf<String>()

    override suspend fun isRootAvailable(): Boolean = true

    override suspend fun execRoot(command: String, timeoutSeconds: Long): ShellResult {
        executedCommands.add(command)
        return when {
            command == "settings get secure enabled_accessibility_services" -> {
                if (failSettingsGet) ShellResult(1, "", "permission denied")
                else ShellResult(0, existingAccessibilityServices, "")
            }
            command == "cmd overlay list com.android.launcher3" -> ShellResult(0, overlayListStdout, "")
            command.contains("pm install") -> ShellResult(0, pmInstallStdout, "")
            else -> ShellResult(0, "ok", "")
        }
    }
}

class RootPolicyControllerTest {

    @Test
    fun `rejects shell injection attempts in package names and DNS hostnames`() = runTest {
        val fakeShell = FakeShellExecutor()
        val controller = RootPolicyController("com.qingxiang.launcher", fakeShell)

        assertTrue(controller.freezePackage("com.evil.app; rm -rf /").isFailure)
        assertTrue(controller.freezePackage("com.evil.app && id").isFailure)
        assertTrue(controller.unfreezePackage("bad package").isFailure)
        assertTrue(controller.setPrivateDnsAdBlock("dns.evil.com; reboot").isFailure)
        assertTrue(fakeShell.executedCommands.isEmpty())
    }

    @Test
    fun `protects critical system packages, vendor security centers, IME, TTS, and WeChat from accidental freeze`() = runTest {
        val fakeShell = FakeShellExecutor()
        val controller = RootPolicyController("com.qingxiang.launcher", fakeShell)

        val criticalList = listOf(
            "com.tencent.mm",
            "com.android.systemui",
            "com.qingxiang.launcher",
            "com.android.providers.contacts",
            "com.android.permissioncontroller",
            "com.miui.securitycenter",
            "com.coloros.safecenter",
            "com.vivo.permissionmanager",
            "com.google.android.tts",
            "com.google.android.dialer",
            "com.google.android.contacts",
            "com.google.android.gms"
        )
        for (pkg in criticalList) {
            assertTrue("Expected $pkg to be protected", controller.freezePackage(pkg).isFailure)
        }
        assertTrue(fakeShell.executedCommands.isEmpty())
    }

    @Test
    fun `freezes and unfreezes legitimate risk app stores safely`() = runTest {
        val fakeShell = FakeShellExecutor()
        val controller = RootPolicyController("com.qingxiang.launcher", fakeShell)

        assertTrue(controller.freezePackage("com.xiaomi.market").isSuccess)
        assertTrue(controller.unfreezePackage("com.xiaomi.market").isSuccess)
        assertEquals(
            listOf(
                "pm disable-user --user 0 com.xiaomi.market",
                "pm enable com.xiaomi.market"
            ),
            fakeShell.executedCommands
        )
    }

    @Test
    fun `keep alive filters injected tokens, deduplicates short form, and sets Android Home role`() = runTest {
        val poisonedSetting = "com.existing.tool/.KeepMeService:bad' ; rm -rf / ; echo ':com.qingxiang.launcher/.core.accessibility.QingxiangAccessibilityService"
        val fakeShell = FakeShellExecutor(poisonedSetting)
        val controller = RootPolicyController("com.qingxiang.launcher", fakeShell)

        val result = controller.applySelfProtectionAndKeepAlive()
        assertTrue(result.isSuccess)
        val putCmd = fakeShell.executedCommands.first { it.startsWith("settings put secure enabled_accessibility_services") }
        assertTrue(putCmd.contains("com.existing.tool/.KeepMeService"))
        assertFalse(putCmd.contains("rm -rf"))
        assertFalse(putCmd.contains("'"))
        // Should NOT duplicate QingxiangAccessibilityService when short form already exists
        assertEquals(1, putCmd.split("QingxiangAccessibilityService").size - 1)
        assertTrue(fakeShell.executedCommands.any { it.contains("appops set com.qingxiang.launcher ACCESS_RESTRICTED_SETTINGS allow") })
        assertTrue(fakeShell.executedCommands.any { it.contains("cmd appops set com.qingxiang.launcher RUN_ANY_IN_BACKGROUND allow") })
        assertTrue(fakeShell.executedCommands.any { it.contains("cmd role add-role-holder --user 0 android.app.role.HOME com.qingxiang.launcher") })
        assertTrue(fakeShell.executedCommands.any { it.contains("pm grant com.qingxiang.launcher android.permission.CALL_PHONE") })
    }

    @Test
    fun `zombie accessibility rebind resets accessibility_enabled to 0 before re-enabling`() = runTest {
        val fakeShell = FakeShellExecutor("com.qingxiang.launcher/.core.accessibility.QingxiangAccessibilityService")
        val controller = RootPolicyController("com.qingxiang.launcher", fakeShell)

        val result = controller.applySelfProtectionAndKeepAlive(rebindZombieAccessibility = true)
        assertTrue(result.isSuccess)
        val idxZero = fakeShell.executedCommands.indexOf("settings put secure accessibility_enabled 0")
        val idxOne = fakeShell.executedCommands.indexOf("settings put secure accessibility_enabled 1")
        assertTrue(idxZero >= 0 && idxOne > idxZero)
    }

    @Test
    fun `controls cellular mobile data across default, dual-SIM, and dynamic subIds while rejecting invalid subIds`() = runTest {
        val fakeShell = FakeShellExecutor()
        val controller = RootPolicyController("com.qingxiang.launcher", fakeShell)

        assertTrue(controller.setMobileDataEnabled(false, activeSubIds = listOf(1, 3, -1, 5000, 3)).isSuccess)
        assertEquals(
            listOf(
                "svc data disable",
                "cmd phone data disable",
                "settings put global mobile_data 0",
                "settings put global mobile_data0 0",
                "settings put global mobile_data1 0",
                "settings put global mobile_data_always_on 0",
                "settings put global mobile_data3 0"
            ),
            fakeShell.executedCommands
        )

        fakeShell.executedCommands.clear()
        assertTrue(controller.setMobileDataEnabled(true, activeSubIds = listOf(2)).isSuccess)
        assertEquals(
            listOf(
                "svc data enable",
                "cmd phone data enable",
                "settings put global mobile_data 1",
                "settings put global mobile_data2 1"
            ),
            fakeShell.executedCommands
        )
    }

    @Test
    fun `keep alive aborts cleanly if reading existing accessibility settings fails`() = runTest {
        val fakeShell = FakeShellExecutor(failSettingsGet = true)
        val controller = RootPolicyController("com.qingxiang.launcher", fakeShell)

        val result = controller.applySelfProtectionAndKeepAlive()
        assertTrue(result.isFailure)
        assertEquals(1, fakeShell.executedCommands.size)
    }

    @Test
    fun `validates private DNS hostnames accurately`() {
        assertTrue(ProtectedPackages.isValidDnsHostname("dns.adguard-dns.com"))
        assertTrue(ProtectedPackages.isValidDnsHostname("dns.alidns.com"))
        assertFalse(ProtectedPackages.isValidDnsHostname("localhost"))
        assertFalse(ProtectedPackages.isValidDnsHostname("-bad.example.com"))
        assertFalse(ProtectedPackages.isValidDnsHostname("dns.example.com/path"))
    }

    @Test
    fun `installs bundled TTS APK via stdin pipe, configures default synth, and rejects unsafe inputs`() = runTest {
        val fakeShell = FakeShellExecutor()
        val controller = RootPolicyController("com.qingxiang.launcher", fakeShell)

        val tempApk = File.createTempFile("sherpa_tts_test_", ".apk").apply {
            writeBytes(ByteArray(2048) { 0x5A })
            deleteOnExit()
        }
        try {
            // Valid flow
            val ok = controller.installApkAndConfigureDefaultTts(tempApk, "com.k2fsa.sherpa.onnx.tts.engine")
            assertTrue(ok.isSuccess)
            assertTrue(fakeShell.executedCommands.any { it.contains("pm install -r -S 2048") })
            assertTrue(fakeShell.executedCommands.contains("settings put secure tts_default_synth com.k2fsa.sherpa.onnx.tts.engine"))
            assertTrue(fakeShell.executedCommands.contains("dumpsys deviceidle whitelist +com.k2fsa.sherpa.onnx.tts.engine"))

            // Invalid package name rejected before shell
            fakeShell.executedCommands.clear()
            assertTrue(controller.installApkAndConfigureDefaultTts(tempApk, "bad; rm -rf /").isFailure)
            assertTrue(controller.setDefaultTtsEngine("bad pkg").isFailure)
            // Missing APK file rejected
            assertTrue(controller.installApkAndConfigureDefaultTts(File(tempApk.parentFile, "nonexistent_tts.apk"), "com.k2fsa.sherpa.onnx.tts.engine").isFailure)
            assertTrue(fakeShell.executedCommands.isEmpty())

            // Detects pm install stdout Failure or missing Success even when exitCode is 0
            val failingShell = FakeShellExecutor(pmInstallStdout = "Failure [INSTALL_FAILED_USER_RESTRICTED]")
            val failingController = RootPolicyController("com.qingxiang.launcher", failingShell)
            assertTrue(failingController.installApkAndConfigureDefaultTts(tempApk, "com.k2fsa.sherpa.onnx.tts.engine").isFailure)

            val errorShell = FakeShellExecutor(pmInstallStdout = "Error: invalid apk stream")
            val errorController = RootPolicyController("com.qingxiang.launcher", errorShell)
            assertTrue(errorController.installApkAndConfigureDefaultTts(tempApk, "com.k2fsa.sherpa.onnx.tts.engine").isFailure)
        } finally {
            tempApk.delete()
        }
    }

    @Test
    fun `re-applies Lunaris Recents Chinese overlay only when cleared on reboot`() = runTest {
        val clearedShell = FakeShellExecutor()
        val clearedController = RootPolicyController("com.qingxiang.launcher", clearedShell)
        assertEquals(true, clearedController.ensureLunarisRecentsLocalized().getOrNull())
        assertTrue(clearedShell.executedCommands.any { it.contains("cmd overlay fabricate") && it.contains("全部清除") })
        assertTrue(clearedShell.executedCommands.any { it == "cmd overlay enable com.android.shell:qingxiang_recents_zh" })

        val alreadyActiveShell = FakeShellExecutor(
            overlayListStdout = "com.android.launcher3\n[x] com.android.shell:qingxiang_recents_zh"
        )
        val alreadyActiveController = RootPolicyController("com.qingxiang.launcher", alreadyActiveShell)
        assertEquals(false, alreadyActiveController.ensureLunarisRecentsLocalized().getOrNull())
        assertEquals(1, alreadyActiveShell.executedCommands.size)
    }
}
