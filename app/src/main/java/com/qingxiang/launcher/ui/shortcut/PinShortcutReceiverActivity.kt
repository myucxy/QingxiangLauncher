package com.qingxiang.launcher.ui.shortcut

import android.app.Activity
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.DisplayMetrics
import android.widget.Toast
import androidx.core.graphics.drawable.toBitmap
import com.qingxiang.launcher.QingxiangApp
import com.qingxiang.launcher.core.call.VCardContactParser
import com.qingxiang.launcher.data.db.CallActionType
import com.qingxiang.launcher.data.db.FamilyContactEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * Transparent system bridge activity receiving:
 * 1. WeChat "添加到桌面" (LauncherApps.ACTION_CONFIRM_PIN_SHORTCUT)
 * 2. Contacts "分享联系人" (.vcf vCard via ACTION_SEND)
 *
 * Security & reliability:
 * - Never exposes unapproved items directly on the elder's Home Screen (`isPendingApproval = true`).
 * - Runs persistence on `app.appScope` with guaranteed `try/catch/finally` Main-thread `finish()`.
 * - Caps incoming vCard streams to 256 KB and rejects non-`content://` URIs.
 * - Never overwrites a guardian's custom photo on an already-approved contact.
 */
class PinShortcutReceiverActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = applicationContext as? QingxiangApp
        if (app == null) {
            finish()
            return
        }

        when (intent?.action.orEmpty()) {
            LauncherApps.ACTION_CONFIRM_PIN_SHORTCUT -> handlePinShortcutRequest(app, intent)
            Intent.ACTION_SEND -> handleSharedContactIntent(app, intent)
            else -> finish()
        }
    }

    private fun handlePinShortcutRequest(app: QingxiangApp, incoming: Intent) {
        val launcherApps = getSystemService(LauncherApps::class.java)
        val pinRequest = runCatching { launcherApps?.getPinItemRequest(incoming) }.getOrNull()
        val info = pinRequest?.shortcutInfo
        if (pinRequest == null || !pinRequest.isValid ||
            pinRequest.requestType != LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT ||
            info == null
        ) {
            finish()
            return
        }

        // Only accept WeChat contact shortcuts into family contacts pending queue (blocks adware spam)
        if (info.`package` != WECHAT_PACKAGE) {
            Toast.makeText(
                applicationContext,
                "清享桌面仅支持接收微信亲友快捷方式，已忽略其他应用请求",
                Toast.LENGTH_SHORT
            ).show()
            finish()
            return
        }

        val shortcutId = info.id.trim()
        if (shortcutId.isBlank()) {
            finish()
            return
        }

        val label = info.shortLabel?.toString()?.trim().orEmpty()
            .ifBlank { info.longLabel?.toString()?.trim().orEmpty() }
            .ifBlank { "微信亲友" }

        // Accept pin synchronously so Android registers LauncherApps.startShortcut permission for us
        val accepted = runCatching { pinRequest.accept() }.getOrDefault(false)
        if (!accepted) {
            Toast.makeText(applicationContext, "未能接收微信快捷方式，请重试", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        // Request highest possible native shortcut icon density (640dpi XXXHIGH) and preserve raw Bitmap pixels
        val iconBitmap = runCatching {
            val drawable = launcherApps.getShortcutIconDrawable(info, DisplayMetrics.DENSITY_XXXHIGH)
                ?: launcherApps.getShortcutBadgedIconDrawable(info, DisplayMetrics.DENSITY_XXXHIGH)
            when {
                drawable is BitmapDrawable && drawable.bitmap != null && !drawable.bitmap.isRecycled -> {
                    drawable.bitmap.copy(Bitmap.Config.ARGB_8888, false)
                }
                drawable != null -> {
                    val targetSide = maxOf(drawable.intrinsicWidth, drawable.intrinsicHeight, 768)
                        .coerceAtMost(1024)
                    drawable.toBitmap(targetSide, targetSide, Bitmap.Config.ARGB_8888)
                }
                else -> null
            }
        }.getOrNull()

        // Finish transparent activity immediately after synchronous pin acceptance so WeChat isn't blocked
        finish()

        app.appScope.launch {
            val toastText = try {
                val autoApprove = app.settingsRepository.getCurrent().autoApproveWeChatShortcut
                val dao = app.database.familyContactDao()
                val existing = dao.getByShortcutId(shortcutId)
                // Preserve guardian's custom photo on already-approved contacts
                val shouldSaveIcon = existing == null || existing.isPendingApproval || existing.avatarPath.isNullOrBlank()
                val savedAvatarPath = if (shouldSaveIcon && iconBitmap != null) {
                    app.avatarStorageManager.saveBitmapAsAvatar(iconBitmap).getOrNull()
                } else {
                    null
                }

                if (existing != null) {
                    val oldAvatar = existing.avatarPath
                    val finalAvatar = savedAvatarPath ?: oldAvatar
                    if (savedAvatarPath != null && oldAvatar != null && oldAvatar != savedAvatarPath) {
                        app.avatarStorageManager.deleteAvatarIfOwned(oldAvatar)
                    }
                    val promoteNow = existing.isPendingApproval && autoApprove
                    val nextOrder = if (promoteNow) {
                        (dao.getAll().maxOfOrNull { it.sortOrder } ?: -1) + 1
                    } else {
                        existing.sortOrder
                    }
                    dao.update(
                        existing.copy(
                            wechatSearchName = existing.wechatSearchName.ifBlank { label },
                            avatarPath = finalAvatar,
                            isPendingApproval = if (promoteNow) false else existing.isPendingApproval,
                            sortOrder = nextOrder
                        )
                    )
                    when {
                        promoteNow -> "已直接将【${existing.displayName}】显示到老人桌面（默认微信视频）"
                        existing.isPendingApproval -> "已更新待确认微信亲友【${existing.displayName}】，请到子女管理后台确认显示"
                        else -> "亲友【${existing.displayName}】已在老人桌面中（快捷通道已同步）"
                    }
                } else if (!autoApprove && dao.countPending() >= MAX_PENDING_CONTACTS) {
                    savedAvatarPath?.let { app.avatarStorageManager.deleteAvatarIfOwned(it) }
                    "待确认亲友列表已满，请先到子女管理后台处理"
                } else {
                    val nextOrder = if (autoApprove) {
                        (dao.getAll().maxOfOrNull { it.sortOrder } ?: -1) + 1
                    } else {
                        0
                    }
                    dao.insert(
                        FamilyContactEntity(
                            displayName = label,
                            wechatSearchName = label,
                            wechatShortcutId = shortcutId,
                            isPendingApproval = !autoApprove,
                            avatarPath = savedAvatarPath,
                            defaultAction = CallActionType.WECHAT_VIDEO,
                            secondaryAction = CallActionType.PHONE_CALL,
                            sortOrder = nextOrder
                        )
                    )
                    if (autoApprove) {
                        "已直接将微信亲友【$label】添加到老人桌面（默认微信视频）"
                    } else {
                        "已收到微信亲友【$label】，请进入子女管理后台 → 亲友页确认显示"
                    }
                }
            } catch (_: Throwable) {
                "保存微信快捷亲友失败，请稍后重试"
            } finally {
                if (iconBitmap != null && !iconBitmap.isRecycled) {
                    iconBitmap.recycle()
                }
            }

            withContext(Dispatchers.Main) {
                Toast.makeText(applicationContext, toastText, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun handleSharedContactIntent(app: QingxiangApp, incoming: Intent) {
        val streamUri: Uri? = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            incoming.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            incoming.getParcelableExtra(Intent.EXTRA_STREAM)
        }) ?: incoming.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri

        val extraText = incoming.getStringExtra(Intent.EXTRA_TEXT)?.take(MAX_VCARD_CHARS)

        // Read bounded vCard text before finishing so URI read permission stays valid
        app.appScope.launch {
            val toastText = try {
                val rawText = if (streamUri != null) {
                    if (streamUri.scheme.equals("content", ignoreCase = true)) {
                        readBoundedVCard(streamUri)
                    } else {
                        null
                    }
                } else {
                    extraText
                }

                val parsed = VCardContactParser.parse(rawText)
                if (parsed == null) {
                    "未能识别该联系人名片格式"
                } else {
                    val dao = app.database.familyContactDao()
                    when {
                        dao.findPendingDuplicate(parsed.displayName, parsed.phoneNumber) != null ->
                            "【${parsed.displayName}】已在待确认列表中，请进入子女管理后台确认"
                        dao.countPending() >= MAX_PENDING_CONTACTS ->
                            "待确认亲友列表已满，请先到子女管理后台处理"
                        else -> {
                            dao.insert(
                                FamilyContactEntity(
                                    displayName = parsed.displayName,
                                    phoneNumber = parsed.phoneNumber,
                                    wechatSearchName = parsed.displayName,
                                    isPendingApproval = true,
                                    defaultAction = CallActionType.WECHAT_VIDEO,
                                    secondaryAction = CallActionType.PHONE_CALL
                                )
                            )
                            "已收到分享联系人【${parsed.displayName}】，请进入子女管理后台 → 亲友页确认显示"
                        }
                    }
                }
            } catch (_: Throwable) {
                "读取分享联系人失败"
            } finally {
                withContext(Dispatchers.Main.immediate) {
                    if (!isFinishing && !isDestroyed) finish()
                }
            }

            withContext(Dispatchers.Main) {
                Toast.makeText(applicationContext, toastText, Toast.LENGTH_LONG).show()
            }
        }
    }

    /** Reads at most 256 KB while skipping heavy Base64 PHOTO/LOGO blobs to prevent OOM. */
    private fun readBoundedVCard(uri: Uri): String? {
        return runCatching {
            contentResolver.openInputStream(uri)?.use { stream ->
                val reader = BufferedReader(InputStreamReader(stream, Charsets.UTF_8))
                val sb = StringBuilder(4096)
                var skippingBinary = false
                while (sb.length < MAX_VCARD_CHARS) {
                    val line = reader.readLine() ?: break
                    val isContinuation = line.startsWith(" ") || line.startsWith("\t")
                    if (isContinuation && skippingBinary) continue
                    val colon = line.indexOf(':')
                    val prop = if (colon > 0) {
                        line.substring(0, colon).uppercase().substringBefore(';').substringAfterLast('.')
                    } else {
                        ""
                    }
                    if (!isContinuation && (prop == "PHOTO" || prop == "LOGO" || prop == "SOUND")) {
                        skippingBinary = true
                        continue
                    }
                    if (!isContinuation) skippingBinary = false
                    sb.append(line).append('\n')
                    if (line.trim().equals("END:VCARD", ignoreCase = true)) break
                }
                sb.toString()
            }
        }.getOrNull()
    }

    companion object {
        private const val WECHAT_PACKAGE = "com.tencent.mm"
        private const val MAX_VCARD_CHARS = 256 * 1024
        private const val MAX_PENDING_CONTACTS = 30
    }
}
