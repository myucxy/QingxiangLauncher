package com.qingxiang.launcher.core.call

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.telephony.PhoneNumberUtils
import androidx.core.content.ContextCompat

class PhoneDialer(private val context: Context) {

    fun openDialerPad(): Boolean {
        val intent = Intent(Intent.ACTION_DIAL).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun placeCall(rawNumber: String): Boolean {
        val sanitized = rawNumber.trim().filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
        if (sanitized.isBlank()) return false

        // Android 10+ rejects third-party ACTION_CALL for emergency numbers (110/120/119/112/911)
        // with SecurityException; always route emergency numbers via ACTION_DIAL directly.
        val isEmergency = isEmergencyDialNumber(sanitized)
        val hasCallPermission = !isEmergency && ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED

        if (hasCallPermission) {
            val directIntent = Intent(Intent.ACTION_CALL, Uri.fromParts("tel", sanitized, null)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(directIntent); true }.getOrDefault(false)) {
                return true
            }
        }

        // Fail-safe fallback to ACTION_DIAL so calls NEVER silently fail on OEM restrictions
        val dialIntent = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", sanitized, null)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(dialIntent)
            true
        }.getOrDefault(false)
    }

    fun lookupSystemContactName(phoneNumber: String): String? {
        val hasContactsPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasContactsPermission || phoneNumber.isBlank()) return null

        return runCatching {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(phoneNumber)
            )
            context.contentResolver.query(
                uri,
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }

    companion object {
        private val EMERGENCY_NUMBERS = setOf("110", "120", "119", "122", "112", "911", "999")

        fun isEmergencyDialNumber(sanitizedNumber: String): Boolean {
            if (sanitizedNumber in EMERGENCY_NUMBERS) return true
            @Suppress("DEPRECATION")
            return runCatching { PhoneNumberUtils.isEmergencyNumber(sanitizedNumber) }.getOrDefault(false)
        }
    }
}
