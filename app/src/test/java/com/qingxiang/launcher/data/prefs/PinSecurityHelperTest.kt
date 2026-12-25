package com.qingxiang.launcher.data.prefs

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PinSecurityHelperTest {

    @Test
    fun `validates 6-digit PIN format strictly`() {
        assertTrue(PinSecurityHelper.isValidPinFormat("123456"))
        assertTrue(PinSecurityHelper.isValidPinFormat("000000"))
        assertFalse(PinSecurityHelper.isValidPinFormat("12345"))
        assertFalse(PinSecurityHelper.isValidPinFormat("1234567"))
        assertFalse(PinSecurityHelper.isValidPinFormat("12345a"))
        assertFalse(PinSecurityHelper.isValidPinFormat("123 56"))
    }

    @Test
    fun `validates recovery code length`() {
        assertTrue(PinSecurityHelper.isValidRecoveryCode("2026"))
        assertTrue(PinSecurityHelper.isValidRecoveryCode("大儿子生日"))
        assertFalse(PinSecurityHelper.isValidRecoveryCode("123"))
        assertFalse(PinSecurityHelper.isValidRecoveryCode("   "))
        assertFalse(PinSecurityHelper.isValidRecoveryCode("a".repeat(33)))
    }

    @Test
    fun `hashes with unique random salt and verifies accurately`() {
        val h1 = PinSecurityHelper.hashSecret("654321")
        val h2 = PinSecurityHelper.hashSecret("654321")

        assertNotEquals(h1.saltBase64, h2.saltBase64)
        assertNotEquals(h1.hashBase64, h2.hashBase64)

        assertTrue(PinSecurityHelper.verifySecret("654321", h1.hashBase64, h1.saltBase64))
        assertTrue(PinSecurityHelper.verifySecret("654321", h2.hashBase64, h2.saltBase64))
        assertFalse(PinSecurityHelper.verifySecret("123456", h1.hashBase64, h1.saltBase64))
        assertFalse(PinSecurityHelper.verifySecret("654321", "not-valid-base64!!!", h1.saltBase64))
        assertFalse(PinSecurityHelper.verifySecret("654321", "", ""))
    }
}
