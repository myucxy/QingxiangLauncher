package com.qingxiang.launcher.core.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateSecurityPolicyTest {

    @Test
    fun semanticVersionParsesAndComparesCorrectly() {
        val v100 = SemanticVersion.parse("1.0.0")!!
        val v101 = SemanticVersion.parse("v1.0.1")!!
        val v120 = SemanticVersion.parse("V1.2")!!
        val v200 = SemanticVersion.parse("v2.0.0-rc1")!!

        assertTrue(v101 > v100)
        assertTrue(v120 > v101)
        assertTrue(v200 > v120)
        assertEquals(SemanticVersion(1, 2, 0), v120)
        assertNull(SemanticVersion.parse("invalid"))
        assertNull(SemanticVersion.parse(""))

        assertTrue(UpdateSecurityPolicy.isRemoteVersionNewer("1.0.0", "v1.0.1"))
        assertFalse(UpdateSecurityPolicy.isRemoteVersionNewer("1.0.1", "v1.0.1"))
        assertFalse(UpdateSecurityPolicy.isRemoteVersionNewer("1.2.0", "v1.1.9"))
    }

    @Test
    fun updateUrlAllowlistRejectsHttpAndSpoofedDomains() {
        assertTrue(UpdateSecurityPolicy.isAllowedUpdateUrl(UpdateSecurityPolicy.OFFICIAL_LATEST_RELEASE_API))
        assertTrue(
            UpdateSecurityPolicy.isAllowedUpdateUrl(
                "https://github.com/myucxy/QingxiangLauncher/releases/download/v1.0.1/app-release.apk"
            )
        )
        assertTrue(
            UpdateSecurityPolicy.isAllowedUpdateUrl(
                "https://objects.githubusercontent.com/github-production-release-asset-123/file.apk"
            )
        )

        // Reject plaintext HTTP
        assertFalse(
            UpdateSecurityPolicy.isAllowedUpdateUrl(
                "http://github.com/myucxy/QingxiangLauncher/releases/download/v1.0.1/app.apk"
            )
        )
        // Reject phishing / lookalike domains
        assertFalse(UpdateSecurityPolicy.isAllowedUpdateUrl("https://github.com.evil.com/app.apk"))
        assertFalse(UpdateSecurityPolicy.isAllowedUpdateUrl("https://evil-github.com/app.apk"))
        assertFalse(UpdateSecurityPolicy.isAllowedUpdateUrl("https://example.com/update.apk"))
        assertFalse(UpdateSecurityPolicy.isAllowedUpdateUrl("not a url"))
    }

    @Test
    fun parseSha256HandlesBareHashAndMultiLineManifest() {
        val hashA = "a".repeat(64)
        val hashB = "B".repeat(64)

        assertEquals(hashA, UpdateSecurityPolicy.parseSha256FromDigestText(hashA))

        val manifest = """
            $hashA  other-file.apk
            $hashB *QingxiangLauncher-v1.1.0.apk
        """.trimIndent()
        assertEquals(
            hashB.lowercase(),
            UpdateSecurityPolicy.parseSha256FromDigestText(manifest, "QingxiangLauncher-v1.1.0.apk")
        )
        assertNull(UpdateSecurityPolicy.parseSha256FromDigestText("short-invalid-hash"))
    }

    @Test
    fun verifyApkMetadataAcceptsValidUpgradeAndBlocksTamperedOrDowngradedApks() {
        val certHash = "0123456789abcdef".repeat(4)
        val otherCert = "fedcba9876543210".repeat(4)
        val fileHash = "a1b2c3d4e5f60718".repeat(4)

        val valid = UpdateSecurityPolicy.verifyApkMetadata(
            expectedPackageName = "com.qingxiang.launcher",
            currentVersionCode = 1L,
            installedSigningCertSha256s = setOf(certHash),
            archivePackageName = "com.qingxiang.launcher",
            archiveVersionName = "1.1.0",
            archiveVersionCode = 2L,
            archiveSigningCertSha256s = setOf(certHash.uppercase()),
            actualFileSha256 = fileHash,
            expectedFileSha256 = fileHash.uppercase()
        )
        assertTrue(valid is ApkVerificationResult.Valid)
        assertEquals("1.1.0", (valid as ApkVerificationResult.Valid).versionName)

        // Wrong package name
        val wrongPkg = UpdateSecurityPolicy.verifyApkMetadata(
            expectedPackageName = "com.qingxiang.launcher",
            currentVersionCode = 1L,
            installedSigningCertSha256s = setOf(certHash),
            archivePackageName = "com.fake.adware",
            archiveVersionName = "9.9.9",
            archiveVersionCode = 99L,
            archiveSigningCertSha256s = setOf(certHash),
            actualFileSha256 = fileHash
        )
        assertTrue(wrongPkg is ApkVerificationResult.Rejected)

        // Anti-downgrade / same versionCode
        val downgrade = UpdateSecurityPolicy.verifyApkMetadata(
            expectedPackageName = "com.qingxiang.launcher",
            currentVersionCode = 5L,
            installedSigningCertSha256s = setOf(certHash),
            archivePackageName = "com.qingxiang.launcher",
            archiveVersionName = "1.0.5",
            archiveVersionCode = 5L,
            archiveSigningCertSha256s = setOf(certHash),
            actualFileSha256 = fileHash
        )
        assertTrue(downgrade is ApkVerificationResult.Rejected)

        // Mismatched signing certificate
        val wrongCert = UpdateSecurityPolicy.verifyApkMetadata(
            expectedPackageName = "com.qingxiang.launcher",
            currentVersionCode = 1L,
            installedSigningCertSha256s = setOf(certHash),
            archivePackageName = "com.qingxiang.launcher",
            archiveVersionName = "1.1.0",
            archiveVersionCode = 2L,
            archiveSigningCertSha256s = setOf(otherCert),
            actualFileSha256 = fileHash
        )
        assertTrue(wrongCert is ApkVerificationResult.Rejected)

        // Corrupted / tampered SHA-256
        val badSha = UpdateSecurityPolicy.verifyApkMetadata(
            expectedPackageName = "com.qingxiang.launcher",
            currentVersionCode = 1L,
            installedSigningCertSha256s = setOf(certHash),
            archivePackageName = "com.qingxiang.launcher",
            archiveVersionName = "1.1.0",
            archiveVersionCode = 2L,
            archiveSigningCertSha256s = setOf(certHash),
            actualFileSha256 = fileHash,
            expectedFileSha256 = "f".repeat(64)
        )
        assertTrue(badSha is ApkVerificationResult.Rejected)
    }
}
