package com.qingxiang.launcher.core.wechat

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Process
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.qingxiang.launcher.core.call.CallerNameResolver
import com.qingxiang.launcher.data.db.CallActionType
import com.qingxiang.launcher.data.db.FamilyContactEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class PickedSystemContact(
    val displayName: String,
    val phoneNumber: String = "",
    val photoUri: Uri? = null
)

/**
 * Official WeChat VoIP & Shortcut bridge:
 * 1. ContactsContract SyncAdapter MIME types (`vnd.android.cursor.item/vnd.com.tencent.mm.chatting.voip.video`)
 *    queried off the Main Thread via indexed `PhoneLookup.CONTENT_FILTER_URI` (zero ANR, zero short-number misdials).
 * 2. Official Android `LauncherApps.startShortcut()` for pinned WeChat contact shortcuts (0.1s direct chat entry).
 * 3. Async `PickContact` URI reader for 1-tap system Contacts import.
 */
class WeChatDirectIntentHelper(private val context: Context) {

    suspend fun tryLaunchDirectCall(contact: FamilyContactEntity, action: CallActionType): Boolean {
        val mimeType = when (action) {
            CallActionType.WECHAT_VIDEO -> MIME_WECHAT_VIDEO
            CallActionType.WECHAT_VOICE -> MIME_WECHAT_VOICE
            CallActionType.PHONE_CALL -> return false
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }

        val dataRowId = withContext(Dispatchers.IO) {
            findWeChatDataRowId(contact, mimeType)
        } ?: return false

        val uri = ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, dataRowId)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            setPackage(WECHAT_PACKAGE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return withContext(Dispatchers.Main.immediate) {
            runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
        }
    }

    /**
     * Launches a WeChat contact chat room directly in ~0.1s via an official pinned shortcut
     * received from WeChat's "添加到桌面" flow (immune to nickname changes, skips search completely).
     */
    fun launchPinnedWeChatShortcut(shortcutId: String): Boolean {
        if (shortcutId.isBlank()) return false
        val launcherApps = context.getSystemService(LauncherApps::class.java) ?: return false
        return runCatching {
            launcherApps.startShortcut(
                WECHAT_PACKAGE,
                shortcutId,
                null,
                null,
                Process.myUserHandle()
            )
            true
        }.getOrDefault(false)
    }

    fun syncPinnedWeChatShortcuts(remainingShortcutIds: List<String>) {
        val launcherApps = context.getSystemService(LauncherApps::class.java) ?: return
        runCatching {
            launcherApps.pinShortcuts(
                WECHAT_PACKAGE,
                remainingShortcutIds.filter { it.isNotBlank() },
                Process.myUserHandle()
            )
        }
    }

    /** Reads display name, first phone number, and photo URI from a PickContact result URI off the UI thread. */
    suspend fun readContactFromPickerUri(contactUri: Uri): PickedSystemContact? = withContext(Dispatchers.IO) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return@withContext null
        }
        runCatching {
            var contactId = -1L
            var name = ""
            var photoUriStr: String? = null
            context.contentResolver.query(
                contactUri,
                arrayOf(
                    ContactsContract.Contacts._ID,
                    ContactsContract.Contacts.DISPLAY_NAME,
                    ContactsContract.Contacts.PHOTO_URI
                ),
                null,
                null,
                null
            )?.use { c ->
                if (c.moveToFirst()) {
                    contactId = c.getLong(0)
                    name = c.getString(1)?.trim().orEmpty()
                    photoUriStr = c.getString(2)
                }
            }
            if (contactId < 0L) return@runCatching null

            var phone = ""
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
                arrayOf(contactId.toString()),
                null
            )?.use { c ->
                if (c.moveToFirst()) {
                    phone = CallerNameResolver.normalizePhoneNumber(c.getString(0))
                }
            }
            if (name.isBlank() && phone.isBlank()) return@runCatching null
            PickedSystemContact(
                displayName = name.ifBlank { phone },
                phoneNumber = phone,
                photoUri = photoUriStr?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
            )
        }.getOrNull()
    }

    private fun findWeChatDataRowId(contact: FamilyContactEntity, mimeType: String): Long? {
        val targetContactIds = LinkedHashSet<Long>()
        val normalizedPhone = CallerNameResolver.normalizePhoneNumber(contact.phoneNumber)

        // 1. SQLite-indexed PhoneLookup query (strictly requires >= 7 digits, prevents short-number misdials)
        if (normalizedPhone.length >= 7) {
            runCatching {
                val lookupUri = Uri.withAppendedPath(
                    ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                    Uri.encode(normalizedPhone)
                )
                context.contentResolver.query(
                    lookupUri,
                    arrayOf(
                        ContactsContract.PhoneLookup.CONTACT_ID,
                        ContactsContract.PhoneLookup.NUMBER
                    ),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    while (cursor.moveToNext()) {
                        val cid = cursor.getLong(0)
                        val norm = CallerNameResolver.normalizePhoneNumber(cursor.getString(1))
                        if (norm.length >= 7 && (norm == normalizedPhone ||
                                (norm.length >= 11 && normalizedPhone.endsWith(norm)) ||
                                (normalizedPhone.length >= 11 && norm.endsWith(normalizedPhone)))
                        ) {
                            targetContactIds.add(cid)
                        }
                    }
                }
            }
        }

        // Only allow exact name matching if phone number was NOT matched to a contact (prevents homonym misdial)
        val allowNameFallback = targetContactIds.isEmpty() && contact.phoneNumber.isBlank()
        val candidateNames = if (allowNameFallback) {
            listOf(
                contact.wechatSearchName.trim(),
                contact.displayName.trim(),
                contact.wechatBackupName.trim()
            ).filter { it.isNotEmpty() }.map { it.lowercase() }.toSet()
        } else {
            emptySet()
        }

        if (targetContactIds.isEmpty() && candidateNames.isEmpty()) return null

        return runCatching {
            context.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(
                    ContactsContract.Data._ID,
                    ContactsContract.Data.CONTACT_ID,
                    ContactsContract.Data.DISPLAY_NAME
                ),
                "${ContactsContract.Data.MIMETYPE} = ?",
                arrayOf(mimeType),
                null
            )?.use { cursor ->
                var nameMatchedRowId: Long? = null
                while (cursor.moveToNext()) {
                    val rowId = cursor.getLong(0)
                    val cid = cursor.getLong(1)
                    if (cid in targetContactIds) {
                        return@use rowId
                    }
                    if (allowNameFallback && nameMatchedRowId == null) {
                        val dispName = cursor.getString(2)?.trim()?.lowercase().orEmpty()
                        if (dispName.isNotEmpty() && dispName in candidateNames) {
                            nameMatchedRowId = rowId
                        }
                    }
                }
                nameMatchedRowId
            }
        }.getOrNull()
    }

    companion object {
        const val WECHAT_PACKAGE = "com.tencent.mm"
        const val MIME_WECHAT_VIDEO = "vnd.android.cursor.item/vnd.com.tencent.mm.chatting.voip.video"
        const val MIME_WECHAT_VOICE = "vnd.android.cursor.item/vnd.com.tencent.mm.chatting.voip"
    }
}
