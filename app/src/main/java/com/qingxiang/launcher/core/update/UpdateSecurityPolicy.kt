package com.qingxiang.launcher.core.update

import java.net.URI

data class SemanticVersion(
    val major: Int,
    val minor: Int,
    val patch: Int
) : Comparable<SemanticVersion> {
    override fun compareTo(other: SemanticVersion): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        return patch.compareTo(other.patch)
    }

    override fun toString(): String = "$major.$minor.$patch"

    companion object {
        private val SEMVER_REGEX = Regex("^[vV]?(\\d+)\\.(\\d+)(?:\\.(\\d+))?(?:[-+].*)?$")

        fun parse(raw: String?): SemanticVersion? {
            if (raw.isNullOrBlank()) return null
            val match = SEMVER_REGEX.matchEntire(raw.trim()) ?: return null
            val major = match.groupValues[1].toIntOrNull() ?: return null
            val minor = match.groupValues[2].toIntOrNull() ?: return null
            val patch = match.groupValues[3].ifBlank { "0" }.toIntOrNull() ?: return null
            return SemanticVersion(major, minor, patch)
        }
    }
}

sealed interface ApkVerificationResult {
    data class Valid(
        val versionName: String,
        val versionCode: Long,
        val fileSha256: String
    ) : ApkVerificationResult

    data class Rejected(val reason: String) : ApkVerificationResult
}

/**
 * Pure security verification rules for hardened manual-only app upgrades.
 * Enforces HTTPS host allowlisting, package identity, anti-downgrade, SHA-256 digest,
 * and signing certificate continuity.
 */
object UpdateSecurityPolicy {

    const val OFFICIAL_GITHUB_REPO = "myucxy/QingxiangLauncher"
    const val OFFICIAL_LATEST_RELEASE_API =
        "https://api.github.com/repos/$OFFICIAL_GITHUB_REPO/releases/latest"

    private val ALLOWED_HOSTS: Set<String> = setOf(
        "api.github.com",
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "github-releases.githubusercontent.com"
    )

    private val SHA256_HEX_REGEX = Regex("^[0-9a-fA-F]{64}$")

    fun isAllowedUpdateUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return runCatching {
            val uri = URI(url.trim())
            val scheme = uri.scheme?.lowercase() ?: return false
            val host = uri.host?.lowercase() ?: return false
            scheme == "https" && host in ALLOWED_HOSTS
        }.getOrDefault(false)
    }

    fun isRemoteVersionNewer(currentVersionName: String, remoteTagName: String): Boolean {
        val current = SemanticVersion.parse(currentVersionName) ?: return false
        val remote = SemanticVersion.parse(remoteTagName) ?: return false
        return remote > current
    }

    /**
     * Parses standard `sha256sum` text (`<64-hex>  <filename>`) or bare 64-char hex digest.
     */
    fun parseSha256FromDigestText(digestText: String?, targetFileName: String? = null): String? {
        if (digestText.isNullOrBlank()) return null
        val lines = digestText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.size == 1 && SHA256_HEX_REGEX.matches(lines.first())) {
            return lines.first().lowercase()
        }
        val candidates = lines.mapNotNull { line ->
            val parts = line.split(Regex("\\s+"), limit = 2)
            val hash = parts.firstOrNull()?.takeIf { SHA256_HEX_REGEX.matches(it) } ?: return@mapNotNull null
            val name = parts.getOrNull(1)?.removePrefix("*")?.trim().orEmpty()
            hash.lowercase() to name
        }
        if (candidates.isEmpty()) return null
        if (!targetFileName.isNullOrBlank()) {
            val exact = candidates.firstOrNull { (_, name) ->
                name.equals(targetFileName, ignoreCase = true) || name.endsWith("/$targetFileName", ignoreCase = true)
            }
            if (exact != null) return exact.first
        }
        return candidates.first().first
    }

    fun verifyApkMetadata(
        expectedPackageName: String,
        currentVersionCode: Long,
        installedSigningCertSha256s: Set<String>,
        archivePackageName: String?,
        archiveVersionName: String?,
        archiveVersionCode: Long,
        archiveSigningCertSha256s: Set<String>,
        actualFileSha256: String,
        expectedFileSha256: String? = null
    ): ApkVerificationResult {
        if (archivePackageName.isNullOrBlank() || archivePackageName != expectedPackageName) {
            return ApkVerificationResult.Rejected(
                "安装包校验失败：包名不匹配（期望 $expectedPackageName，实际 ${archivePackageName ?: "未知"}）"
            )
        }
        if (archiveVersionCode <= currentVersionCode) {
            return ApkVerificationResult.Rejected(
                "防降级拦截：目标版本($archiveVersionCode) 不高于当前已安装版本($currentVersionCode)"
            )
        }
        if (!expectedFileSha256.isNullOrBlank()) {
            val normalizedExpected = expectedFileSha256.trim().lowercase()
            if (!SHA256_HEX_REGEX.matches(normalizedExpected) ||
                !actualFileSha256.equals(normalizedExpected, ignoreCase = true)
            ) {
                return ApkVerificationResult.Rejected("安装包 SHA-256 完整性校验失败，文件可能已损坏或被篡改")
            }
        }
        if (installedSigningCertSha256s.isEmpty() || archiveSigningCertSha256s.isEmpty()) {
            return ApkVerificationResult.Rejected("无法读取安装包数字签名证书，已拒绝安装")
        }
        val normalizedInstalled = installedSigningCertSha256s.map { it.lowercase() }.toSet()
        val normalizedArchive = archiveSigningCertSha256s.map { it.lowercase() }.toSet()
        if (normalizedInstalled.intersect(normalizedArchive).isEmpty()) {
            return ApkVerificationResult.Rejected("签名证书不一致！该安装包非官方同源签名，已拦截以防伪造")
        }

        return ApkVerificationResult.Valid(
            versionName = archiveVersionName?.ifBlank { "v$archiveVersionCode" } ?: "v$archiveVersionCode",
            versionCode = archiveVersionCode,
            fileSha256 = actualFileSha256.lowercase()
        )
    }
}
