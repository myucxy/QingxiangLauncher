package com.qingxiang.launcher.core.call

import java.io.ByteArrayOutputStream

data class ParsedContactImport(
    val displayName: String,
    val phoneNumber: String = ""
)

/**
 * Pure, dependency-free O(N) parser for Android vCard (.vcf) contact shares (v2.1 / v3.0 / v4.0).
 * - Handles QUOTED-PRINTABLE UTF-8 Chinese names and soft line breaks safely (never corrupts Base64 '=').
 * - Ignores heavy binary PHOTO/LOGO blobs to prevent OOM.
 * - Handles grouped property names like `item1.TEL` and stops cleanly at the first `END:VCARD`.
 */
object VCardContactParser {

    fun parse(rawVCard: String?): ParsedContactImport? {
        if (rawVCard.isNullOrBlank()) return null
        val logicalLines = unfoldLinesSafely(rawVCard)

        var seenBegin = false
        var fullName = ""
        var structuredName = ""
        var phone = ""

        for (line in logicalLines) {
            val upper = line.trim().uppercase()
            if (upper == "BEGIN:VCARD") {
                seenBegin = true
                continue
            }
            if (upper == "END:VCARD") {
                if (seenBegin) break
                continue
            }

            val colonIdx = line.indexOf(':')
            if (colonIdx <= 0) continue
            val header = line.substring(0, colonIdx).trim()
            val rawValue = line.substring(colonIdx + 1).trim()
            val upperHeader = header.uppercase()
            val propName = upperHeader.substringBefore(';').substringAfterLast('.')

            val isQuotedPrintable = upperHeader.contains("ENCODING=QUOTED-PRINTABLE") ||
                upperHeader.contains(";QUOTED-PRINTABLE")

            when (propName) {
                "FN" -> {
                    if (fullName.isBlank()) {
                        fullName = decodeValue(rawValue, isQuotedPrintable).trim()
                    }
                }

                "N" -> {
                    if (structuredName.isBlank()) {
                        val decoded = decodeValue(rawValue, isQuotedPrintable)
                        val parts = decoded.split(';').map { it.trim() }.filter { it.isNotEmpty() }
                        structuredName = parts.joinToString("")
                    }
                }

                "TEL" -> {
                    if (phone.isBlank()) {
                        val cleaned = CallerNameResolver.normalizePhoneNumber(rawValue)
                        if (cleaned.isNotBlank()) phone = cleaned
                    }
                }
            }
        }

        val resolvedName = fullName.ifBlank { structuredName }.ifBlank { phone }
        if (resolvedName.isBlank()) return null
        return ParsedContactImport(displayName = resolvedName, phoneNumber = phone)
    }

    private fun unfoldLinesSafely(raw: String): List<String> {
        val rawLines = raw.replace("\r\n", "\n").replace("\r", "\n").split("\n")
        val result = ArrayList<String>(32)
        var currentBuilder: StringBuilder? = null
        var currentIsQp = false
        var skippingBinary = false

        fun flushCurrent() {
            val sb = currentBuilder
            if (sb != null && sb.isNotEmpty() && !skippingBinary) {
                result.add(sb.toString())
            }
            currentBuilder = null
            currentIsQp = false
            skippingBinary = false
        }

        for (line in rawLines) {
            if (line.isEmpty()) continue
            val isRfcContinuation = line.startsWith(" ") || line.startsWith("\t")
            val isQpSoftBreakContinuation = !isRfcContinuation &&
                currentIsQp &&
                currentBuilder != null &&
                currentBuilder!!.endsWith("=")

            if (isRfcContinuation) {
                if (!skippingBinary) {
                    currentBuilder?.append(line.substring(1))
                }
            } else if (isQpSoftBreakContinuation) {
                if (!skippingBinary) {
                    currentBuilder!!.setLength(currentBuilder!!.length - 1)
                    currentBuilder!!.append(line)
                }
            } else {
                flushCurrent()
                val colonIdx = line.indexOf(':')
                val headerUpper = if (colonIdx > 0) line.substring(0, colonIdx).uppercase() else ""
                val propName = headerUpper.substringBefore(';').substringAfterLast('.')
                if (propName == "PHOTO" || propName == "LOGO" || propName == "SOUND") {
                    skippingBinary = true
                    currentIsQp = false
                    currentBuilder = null
                } else {
                    skippingBinary = false
                    currentIsQp = headerUpper.contains("ENCODING=QUOTED-PRINTABLE") ||
                        headerUpper.contains(";QUOTED-PRINTABLE")
                    currentBuilder = StringBuilder(line)
                }
            }
        }
        flushCurrent()
        return result
    }

    internal fun decodeQuotedPrintableUtf8(input: String): String {
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            if (ch == '=' && i + 2 < input.length) {
                val hex = input.substring(i + 1, i + 3)
                val b = hex.toIntOrNull(16)
                if (b != null) {
                    out.write(b)
                    i += 3
                    continue
                }
            }
            out.write(ch.toString().toByteArray(Charsets.UTF_8))
            i++
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private fun decodeValue(rawValue: String, isQuotedPrintable: Boolean): String {
        return if (isQuotedPrintable) decodeQuotedPrintableUtf8(rawValue) else rawValue
    }
}
