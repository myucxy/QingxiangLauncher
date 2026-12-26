package com.qingxiang.launcher.core.wechat

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.qingxiang.launcher.core.call.CallerNameResolver
import com.qingxiang.launcher.data.db.CallActionType
import com.qingxiang.launcher.data.db.FamilyContactEntity

/**
 * Official zero-click WeChat VoIP launcher via Android ContactsContract SyncAdapter MIME types:
 * - vnd.android.cursor.item/vnd.com.tencent.mm.chatting.voip.video
 * - vnd.android.cursor.item/vnd.com.tencent.mm.chatting.voip
 *
 * When a family member is saved in Android Contacts and synced by WeChat, this initiates the
 * WeChat video/voice call in a single standard ACTION_VIEW intent without touching WeChat's UI tree.
 */
class WeChatDirectIntentHelper(private val context: Context) {

    fun tryLaunchDirectCall(contact: FamilyContactEntity, action: CallActionType): Boolean {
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

        val dataRowId = findWeChatDataRowId(contact, mimeType) ?: return false
        val uri = ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, dataRowId)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            setPackage("com.tencent.mm")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    private fun findWeChatDataRowId(contact: FamilyContactEntity, mimeType: String): Long? {
        val targetContactIds = LinkedHashSet<Long>()
        val normalizedPhone = CallerNameResolver.normalizePhoneNumber(contact.phoneNumber)

        // 1. Resolve matching CONTACT_IDs by normalized phone number first (most reliable)
        if (normalizedPhone.length >= 7) {
            runCatching {
                context.contentResolver.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    arrayOf(
                        ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                        ContactsContract.CommonDataKinds.Phone.NUMBER
                    ),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    while (cursor.moveToNext()) {
                        val cid = cursor.getLong(0)
                        val rawNum = cursor.getString(1)
                        val norm = CallerNameResolver.normalizePhoneNumber(rawNum)
                        if (norm.isNotBlank() && (norm == normalizedPhone ||
                                norm.endsWith(normalizedPhone) ||
                                normalizedPhone.endsWith(norm))
                        ) {
                            targetContactIds.add(cid)
                        }
                    }
                }
            }
        }

        // 2. Also match by displayName / wechatSearchName / wechatBackupName
        val candidateNames = listOf(
            contact.wechatSearchName.trim(),
            contact.displayName.trim(),
            contact.wechatBackupName.trim()
        ).filter { it.isNotEmpty() }.map { it.lowercase() }.toSet()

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
                    val dispName = cursor.getString(2)?.trim()?.lowercase().orEmpty()
                    if (cid in targetContactIds) {
                        return@use rowId
                    }
                    if (nameMatchedRowId == null && dispName.isNotEmpty() && dispName in candidateNames) {
                        nameMatchedRowId = rowId
                    }
                }
                nameMatchedRowId
            }
        }.getOrNull()
    }

    companion object {
        const val MIME_WECHAT_VIDEO = "vnd.android.cursor.item/vnd.com.tencent.mm.chatting.voip.video"
        const val MIME_WECHAT_VOICE = "vnd.android.cursor.item/vnd.com.tencent.mm.chatting.voip"
    }
}
