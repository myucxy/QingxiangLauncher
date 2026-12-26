package com.qingxiang.launcher.ui.admin

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalOverscrollConfiguration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.qingxiang.launcher.BuildConfig
import com.qingxiang.launcher.core.guard.GuardStatusSnapshot
import com.qingxiang.launcher.core.guard.dpc.DpcPolicyController
import com.qingxiang.launcher.core.guard.root.ProtectedPackages
import com.qingxiang.launcher.core.guard.rules.GuardRuleEngine
import com.qingxiang.launcher.core.rom.LunarisOptimizationOptions
import com.qingxiang.launcher.core.rom.RomBrand
import com.qingxiang.launcher.core.rom.RomHelper
import com.qingxiang.launcher.core.tts.BundledTtsAction
import com.qingxiang.launcher.core.tts.BundledTtsPolicy
import com.qingxiang.launcher.core.tts.BundledTtsStatus
import com.qingxiang.launcher.core.tts.BundledTtsWorkState
import com.qingxiang.launcher.core.tts.TtsEngineStatus
import com.qingxiang.launcher.core.update.ManualUpdateUiState
import com.qingxiang.launcher.core.update.RemoteReleaseInfo
import com.qingxiang.launcher.core.wechat.PickedSystemContact
import com.qingxiang.launcher.core.wechat.WeChatRuleConfig
import com.qingxiang.launcher.data.db.BlockLogEntity
import com.qingxiang.launcher.data.db.CallActionType
import com.qingxiang.launcher.data.db.FamilyContactEntity
import com.qingxiang.launcher.data.db.WhitelistAppEntity
import com.qingxiang.launcher.data.prefs.CardInteractionMode
import com.qingxiang.launcher.data.prefs.ClockFormatMode
import com.qingxiang.launcher.data.prefs.FontScaleLevel
import com.qingxiang.launcher.data.prefs.HomeScrollDirection
import com.qingxiang.launcher.data.prefs.HomeSectionOrder
import com.qingxiang.launcher.data.prefs.LauncherSettings
import com.qingxiang.launcher.data.prefs.PinSecurityHelper
import com.qingxiang.launcher.data.prefs.ThemeMode
import com.qingxiang.launcher.data.prefs.TtsSettings
import com.qingxiang.launcher.data.repo.InstalledAppInfo
import com.qingxiang.launcher.ui.common.AVATAR_COLOR_PALETTE
import com.qingxiang.launcher.ui.home.ContactAvatarView
import com.qingxiang.launcher.ui.theme.AdminCompactTheme
import com.qingxiang.launcher.ui.theme.AlertRed
import com.qingxiang.launcher.ui.theme.JadePrimary
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val AdminCardShape = RoundedCornerShape(14.dp)
private val AdminRowShape = RoundedCornerShape(10.dp)
private val CompactButtonPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun AdminScreen(
    settings: LauncherSettings,
    contacts: List<FamilyContactEntity>,
    pendingContacts: List<FamilyContactEntity>,
    pinnedApps: List<WhitelistAppEntity>,
    installedApps: List<InstalledAppInfo>,
    blockLogs: List<BlockLogEntity>,
    guardStatus: GuardStatusSnapshot,
    maintenanceRemainingSec: Long,
    ttsEngineStatus: TtsEngineStatus,
    bundledTtsStatus: BundledTtsStatus,
    bundledTtsWorkState: BundledTtsWorkState,
    manualUpdateState: ManualUpdateUiState,
    installedCertFingerprint: String,
    onCreateCameraUri: () -> Pair<Uri, File>,
    onReadPickedContact: (Uri, (PickedSystemContact?) -> Unit) -> Unit,
    onBackToHome: () -> Unit,
    onRefreshInstalledApps: () -> Unit,
    onRefreshGuardStatus: (probeRoot: Boolean) -> Unit,
    onRefreshBundledTtsStatus: () -> Unit,
    onSaveContact: (FamilyContactEntity, Uri?) -> Unit,
    onApprovePendingContact: (FamilyContactEntity) -> Unit,
    onToggleAutoApproveWeChatShortcut: (Boolean) -> Unit,
    onDeleteContact: (FamilyContactEntity) -> Unit,
    onMoveContact: (Int, Int) -> Unit,
    onTogglePinApp: (InstalledAppInfo, Boolean) -> Unit,
    onRenamePinnedApp: (WhitelistAppEntity, String) -> Unit,
    onUpdateUiSettings: (
        FontScaleLevel?,
        ThemeMode?,
        CardInteractionMode?,
        ClockFormatMode?,
        HomeSectionOrder?,
        HomeScrollDirection?
    ) -> Unit,
    onUpdateTtsSettings: ((TtsSettings) -> TtsSettings) -> Unit,
    onTestTts: (String) -> Unit,
    onExtractAndInstallBundledTts: (forceReextract: Boolean, preferRoot: Boolean) -> Unit,
    onImportLocalTtsApk: (Uri) -> Unit,
    onInstallPreparedTtsApk: (preferRoot: Boolean) -> Unit,
    onSetBundledTtsDefaultWithRoot: () -> Unit,
    onReinitializeTtsAndTest: () -> Unit,
    onOpenUnknownSourcesForTts: () -> Unit,
    onClearBundledTtsCache: () -> Unit,
    onResetBundledTtsWorkState: () -> Unit,
    onToggleAccessibilityGuard: (installer: Boolean?, download: Boolean?, ads: Boolean?) -> Unit,
    onEnterMaintenance: (Int) -> Unit,
    onExitMaintenance: () -> Unit,
    onApplyDpcLockdown: () -> Unit,
    onToggleDpcHideRiskApp: (String, Boolean) -> Unit,
    onClearDpcOwner: () -> Unit,
    onApplyRootKeepAlive: () -> Unit,
    onToggleRootAutoHeal: (Boolean) -> Unit,
    onToggleKeepMobileDataOff: (Boolean) -> Unit,
    onToggleRootFreezePkg: (String, Boolean) -> Unit,
    onToggleRootPrivateDns: (Boolean, String) -> Unit,
    onApplyLunarisOptimization: (LunarisOptimizationOptions) -> Unit,
    onRestoreLunarisSettings: () -> Unit,
    onCheckManualUpdate: () -> Unit,
    onDownloadManualUpdate: (RemoteReleaseInfo) -> Unit,
    onVerifyLocalApkUpdate: (Uri) -> Unit,
    onInstallVerifiedUpdate: (File) -> Unit,
    onResetManualUpdate: () -> Unit,
    onRequestPhonePermissions: () -> Unit,
    onClearBlockLogs: () -> Unit,
    onSaveCustomRulesJson: (wechatJson: String, guardJson: String) -> Unit,
    onChangePin: (currentPin: String, newPin: String, onResult: (Boolean) -> Unit) -> Unit,
    onExportBackupJson: ((String) -> Unit) -> Unit,
    onImportBackupJson: (String) -> Unit,
    onShowMessage: (String) -> Unit
) {
    // Neutralizes Android's 1.3x senior system font scale inside Guardian Admin Console
    // and disables Android 12+ stretch overscroll effect for crisp, zero-jitter scrolling.
    CompositionLocalProvider(LocalOverscrollConfiguration provides null) {
    AdminCompactTheme(themeMode = settings.themeMode) {
        var selectedTab by remember { mutableIntStateOf(0) }
        var editingContact by remember { mutableStateOf<FamilyContactEntity?>(null) }
        var deletingContact by remember { mutableStateOf<FamilyContactEntity?>(null) }
        var isAddingContact by remember { mutableStateOf(false) }

        LaunchedEffect(Unit) {
            onRefreshGuardStatus(!guardStatus.rootProbed)
            onRefreshInstalledApps()
            onRefreshBundledTtsStatus()
        }

        val tabs = remember(pendingContacts.size) {
            listOf(
                if (pendingContacts.isNotEmpty()) "亲友(${pendingContacts.size})" else "亲友",
                "白名单",
                "显示语音",
                "防护升级"
            )
        }

        Scaffold(
            modifier = Modifier.statusBarsPadding(),
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("子女管理后台", style = MaterialTheme.typography.titleLarge)
                            Text(
                                text = "清享桌面 v${BuildConfig.VERSION_NAME} · ${guardStatus.highestTier.label}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBackToHome) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回桌面")
                        }
                    },
                    actions = {
                        IconButton(onClick = {
                            onRefreshGuardStatus(true)
                            onRefreshInstalledApps()
                            onRefreshBundledTtsStatus()
                            onShowMessage("已刷新权限、语音与应用状态")
                        }) {
                            Icon(Icons.Default.Refresh, contentDescription = "刷新")
                        }
                    }
                )
            },
            floatingActionButton = {
                if (selectedTab == 0) {
                    FloatingActionButton(
                        onClick = { isAddingContact = true },
                        containerColor = JadePrimary,
                        contentColor = Color.White,
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "添加亲友")
                    }
                }
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                TabRow(selectedTabIndex = selectedTab) {
                    tabs.forEachIndexed { idx, title ->
                        Tab(
                            selected = selectedTab == idx,
                            onClick = { selectedTab = idx },
                            text = {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                    }
                }

                when (selectedTab) {
                    0 -> ContactsAdminTab(
                        contacts = contacts,
                        pendingContacts = pendingContacts,
                        autoApproveWeChatShortcut = settings.autoApproveWeChatShortcut,
                        onToggleAutoApproveWeChatShortcut = onToggleAutoApproveWeChatShortcut,
                        onEdit = { editingContact = it },
                        onApprovePending = onApprovePendingContact,
                        onRequestDelete = { deletingContact = it },
                        onMove = onMoveContact
                    )

                    1 -> WhitelistAppsTab(
                        installedApps = installedApps,
                        pinnedApps = pinnedApps,
                        onTogglePin = onTogglePinApp,
                        onRename = onRenamePinnedApp
                    )

                    2 -> TtsAndDisplayTab(
                        settings = settings,
                        guardStatus = guardStatus,
                        ttsEngineStatus = ttsEngineStatus,
                        bundledTtsStatus = bundledTtsStatus,
                        bundledTtsWorkState = bundledTtsWorkState,
                        onUpdateUiSettings = onUpdateUiSettings,
                        onUpdateTtsSettings = onUpdateTtsSettings,
                        onTestTts = onTestTts,
                        onExtractAndInstallBundledTts = onExtractAndInstallBundledTts,
                        onImportLocalTtsApk = onImportLocalTtsApk,
                        onInstallPreparedTtsApk = onInstallPreparedTtsApk,
                        onSetBundledTtsDefaultWithRoot = onSetBundledTtsDefaultWithRoot,
                        onReinitializeTtsAndTest = onReinitializeTtsAndTest,
                        onOpenUnknownSourcesForTts = onOpenUnknownSourcesForTts,
                        onClearBundledTtsCache = onClearBundledTtsCache,
                        onResetBundledTtsWorkState = onResetBundledTtsWorkState
                    )

                    3 -> GuardAndHealthTab(
                        settings = settings,
                        installedApps = installedApps,
                        guardStatus = guardStatus,
                        maintenanceRemainingSec = maintenanceRemainingSec,
                        blockLogs = blockLogs,
                        manualUpdateState = manualUpdateState,
                        installedCertFingerprint = installedCertFingerprint,
                        onProbeRoot = { onRefreshGuardStatus(true) },
                        onToggleAccessibilityGuard = onToggleAccessibilityGuard,
                        onEnterMaintenance = onEnterMaintenance,
                        onExitMaintenance = onExitMaintenance,
                        onApplyDpcLockdown = onApplyDpcLockdown,
                        onToggleDpcHideRiskApp = onToggleDpcHideRiskApp,
                        onClearDpcOwner = onClearDpcOwner,
                        onApplyRootKeepAlive = onApplyRootKeepAlive,
                        onToggleRootAutoHeal = onToggleRootAutoHeal,
                        onToggleKeepMobileDataOff = onToggleKeepMobileDataOff,
                        onToggleRootFreezePkg = onToggleRootFreezePkg,
                        onToggleRootPrivateDns = onToggleRootPrivateDns,
                        onApplyLunarisOptimization = onApplyLunarisOptimization,
                        onRestoreLunarisSettings = onRestoreLunarisSettings,
                        onCheckManualUpdate = onCheckManualUpdate,
                        onDownloadManualUpdate = onDownloadManualUpdate,
                        onVerifyLocalApkUpdate = onVerifyLocalApkUpdate,
                        onInstallVerifiedUpdate = onInstallVerifiedUpdate,
                        onResetManualUpdate = onResetManualUpdate,
                        onRequestPhonePermissions = onRequestPhonePermissions,
                        onClearBlockLogs = onClearBlockLogs,
                        onSaveCustomRulesJson = onSaveCustomRulesJson,
                        onChangePin = onChangePin,
                        onExportBackupJson = onExportBackupJson,
                        onImportBackupJson = onImportBackupJson,
                        onShowMessage = onShowMessage
                    )
                }
            }
        }

        if (isAddingContact || editingContact != null) {
            ContactEditorDialog(
                initial = editingContact,
                onCreateCameraUri = onCreateCameraUri,
                onReadPickedContact = onReadPickedContact,
                onShowMessage = onShowMessage,
                onDismiss = {
                    isAddingContact = false
                    editingContact = null
                },
                onConfirm = { entity, pickedAvatarUri ->
                    onSaveContact(entity, pickedAvatarUri)
                    isAddingContact = false
                    editingContact = null
                }
            )
        }

        deletingContact?.let { target ->
            val isPending = target.isPendingApproval
            AlertDialog(
                onDismissRequest = { deletingContact = null },
                shape = RoundedCornerShape(18.dp),
                title = { Text(if (isPending) "确认忽略待添加亲友？" else "确认删除亲友卡片？") },
                text = {
                    Text(
                        if (isPending) "将移除待确认列表中的【${target.displayName}】并清理其临时头像。"
                        else "将从老人桌面移除【${target.displayName}】卡片及其本地头像。"
                    )
                },
                confirmButton = {
                    Button(
                        colors = ButtonDefaults.buttonColors(containerColor = AlertRed),
                        onClick = {
                            onDeleteContact(target)
                            deletingContact = null
                        }
                    ) { Text(if (isPending) "确认忽略" else "确认删除") }
                },
                dismissButton = {
                    OutlinedButton(onClick = { deletingContact = null }) { Text("取消") }
                }
            )
        }
    }
    }
}

@Composable
private fun AdminSectionCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = AdminCardShape,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content
        )
    }
}

@Composable
private fun StatusPill(
    text: String,
    containerColor: Color,
    contentColor: Color
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = containerColor
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = contentColor,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun CollapsibleRowHeader(
    title: String,
    expanded: Boolean,
    contentColor: Color = MaterialTheme.colorScheme.primary,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AdminRowShape)
            .clickable(onClick = onToggle)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = contentColor,
            modifier = Modifier.weight(1f)
        )
        Icon(
            imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
            contentDescription = if (expanded) "收起" else "展开",
            tint = contentColor,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun ContactsAdminTab(
    contacts: List<FamilyContactEntity>,
    pendingContacts: List<FamilyContactEntity>,
    autoApproveWeChatShortcut: Boolean,
    onToggleAutoApproveWeChatShortcut: (Boolean) -> Unit,
    onEdit: (FamilyContactEntity) -> Unit,
    onApprovePending: (FamilyContactEntity) -> Unit,
    onRequestDelete: (FamilyContactEntity) -> Unit,
    onMove: (Int, Int) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "wechat_auto_approve_switch") {
            AdminSectionCard {
                SwitchRow(
                    title = "微信「添加到桌面」免复核直接显示",
                    subtitle = "默认开启：在微信里把亲友添加到桌面时自动显示到老人主屏（默认一键微信视频）；关闭后则先进入待确认区由子女审核",
                    checked = autoApproveWeChatShortcut,
                    onCheckedChange = onToggleAutoApproveWeChatShortcut
                )
            }
        }

        if (contacts.isEmpty() && pendingContacts.isEmpty()) {
            item(key = "contacts_empty_guide") {
                AdminSectionCard(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                ) {
                    Text(
                        text = "支持 3 种快捷添加方式：\n1. 点击右下角 + 手动添加或「从通讯录导入」；\n2. 在微信亲友资料页右上角点「添加到桌面」，自动带头像添加；\n3. 在系统通讯录「分享联系人」给清享桌面。\n（无亲友时老人主屏自动隐藏亲友栏）",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        if (pendingContacts.isNotEmpty()) {
            item(key = "pending_contacts_header") {
                AdminSectionCard(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                    borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "待确认添加的亲友（${pendingContacts.size}）",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        )
                        StatusPill(
                            text = "未在桌面显示",
                            containerColor = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.secondary
                        )
                    }
                    Text(
                        text = "以下为微信「添加到桌面」或分享名片收到的快捷添加请求；可先修改称呼、更换照片或设定视频/电话动作，确认后才显示在老人桌面：",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    pendingContacts.forEach { pending ->
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    ContactAvatarView(
                                        displayName = pending.displayName,
                                        avatarPath = pending.avatarPath,
                                        bgColor = Color(pending.avatarBgColor),
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(
                                                text = pending.displayName,
                                                style = MaterialTheme.typography.titleMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            StatusPill(
                                                text = if (pending.wechatShortcutId.isNotBlank()) "微信直达" else "名片分享",
                                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                        }
                                        Text(
                                            text = if (pending.phoneNumber.isNotBlank()) {
                                                "电话：${pending.phoneNumber} · 默认：${pending.defaultAction.label}"
                                            } else {
                                                "已绑定微信直达通道 · 默认：${pending.defaultAction.label}"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Button(
                                        contentPadding = CompactButtonPadding,
                                        onClick = { onEdit(pending) },
                                        modifier = Modifier.weight(1f)
                                    ) { Text("修改并确认", maxLines = 1) }
                                    OutlinedButton(
                                        contentPadding = CompactButtonPadding,
                                        onClick = { onApprovePending(pending) }
                                    ) { Text("直接确认", maxLines = 1) }
                                    TextButton(
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                        onClick = { onRequestDelete(pending) }
                                    ) { Text("忽略", color = AlertRed, maxLines = 1) }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (contacts.isNotEmpty()) {
            item(key = "approved_contacts_label") {
                Text(
                    text = "已显示的亲友（${contacts.size}，点卡片可改头像、称呼与拨打方式）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }
        }

        itemsIndexed(contacts, key = { _, item -> item.id }) { index, contact ->
            Card(
                onClick = { onEdit(contact) },
                shape = AdminCardShape,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ContactAvatarView(
                        displayName = contact.displayName,
                        avatarPath = contact.avatarPath,
                        bgColor = Color(contact.avatarBgColor),
                        modifier = Modifier
                            .size(50.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = contact.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (contact.wechatShortcutId.isNotBlank()) {
                                StatusPill(
                                    text = "微信直达",
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                        val wechatSummary = when {
                            contact.wechatShortcutId.isNotBlank() -> "微信快捷直达"
                            contact.wechatId.isNotBlank() -> "微信号：${contact.wechatId}"
                            contact.wechatSearchName.isNotBlank() -> "微信名：${contact.wechatSearchName}"
                            else -> "微信：未填"
                        }
                        Text(
                            text = "$wechatSummary · ${contact.defaultAction.label}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (contact.phoneNumber.isNotBlank()) {
                            Text(
                                text = "电话：${contact.phoneNumber}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { if (index > 0) onMove(index, index - 1) },
                            enabled = index > 0,
                            modifier = Modifier.size(34.dp)
                        ) { Icon(Icons.Default.ArrowUpward, contentDescription = "上移", modifier = Modifier.size(18.dp)) }
                        IconButton(
                            onClick = { if (index < contacts.lastIndex) onMove(index, index + 1) },
                            enabled = index < contacts.lastIndex,
                            modifier = Modifier.size(34.dp)
                        ) { Icon(Icons.Default.ArrowDownward, contentDescription = "下移", modifier = Modifier.size(18.dp)) }
                        IconButton(
                            onClick = { onRequestDelete(contact) },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = "删除",
                                tint = AlertRed,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
        item(key = "contacts_bottom_spacer") { Spacer(modifier = Modifier.height(72.dp)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ContactEditorDialog(
    initial: FamilyContactEntity?,
    onCreateCameraUri: () -> Pair<Uri, File>,
    onReadPickedContact: (Uri, (PickedSystemContact?) -> Unit) -> Unit,
    onShowMessage: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: (FamilyContactEntity, Uri?) -> Unit
) {
    val context = LocalContext.current
    val isApprovingPending = initial?.isPendingApproval == true
    var displayName by remember { mutableStateOf(initial?.displayName ?: "") }
    var wechatId by remember { mutableStateOf(initial?.wechatId ?: "") }
    var wechatName by remember { mutableStateOf(initial?.wechatSearchName ?: "") }
    var wechatBackup by remember { mutableStateOf(initial?.wechatBackupName ?: "") }
    var phoneNumber by remember { mutableStateOf(initial?.phoneNumber ?: "") }
    var selectedColor by remember { mutableLongStateOf(initial?.avatarBgColor ?: AVATAR_COLOR_PALETTE.first()) }
    var defaultAction by remember { mutableStateOf(initial?.defaultAction ?: CallActionType.WECHAT_VIDEO) }
    var secondaryAction by remember {
        mutableStateOf<CallActionType?>(if (initial != null) initial.secondaryAction else CallActionType.PHONE_CALL)
    }
    var existingAvatarPath by remember { mutableStateOf(initial?.avatarPath) }
    var pickedAvatarUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var validationError by remember { mutableStateOf<String?>(null) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) pickedAvatarUri = uri
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        if (success && pendingCameraUri != null) {
            pickedAvatarUri = pendingCameraUri
        }
    }

    val contactPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickContact()
    ) { uri ->
        if (uri != null) {
            onReadPickedContact(uri) { imported ->
                if (imported != null) {
                    val overwriteAll = initial == null
                    if (overwriteAll || displayName.isBlank()) displayName = imported.displayName
                    if ((overwriteAll || phoneNumber.isBlank()) && imported.phoneNumber.isNotBlank()) {
                        phoneNumber = imported.phoneNumber
                    }
                    if (overwriteAll || wechatName.isBlank()) wechatName = imported.displayName
                    if (imported.photoUri != null && (overwriteAll || (existingAvatarPath == null && pickedAvatarUri == null))) {
                        pickedAvatarUri = imported.photoUri
                    }
                    onShowMessage("已从通讯录导入：${imported.displayName}")
                } else {
                    onShowMessage("未能读取所选联系人（请确认已授予通讯录权限）")
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(18.dp),
        title = {
            Text(
                when {
                    isApprovingPending -> "确认并编辑亲友卡片"
                    initial == null -> "添加亲友卡片"
                    else -> "修改亲友信息"
                }
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (initial?.wechatShortcutId?.isNotBlank() == true) {
                    Surface(
                        shape = AdminRowShape,
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "已绑定微信官方直达通道（可任意修改上方照片与下方桌面称呼，不影响点击直拨微信视频）",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ContactAvatarView(
                        displayName = displayName.ifBlank { "亲友" },
                        avatarPath = existingAvatarPath,
                        previewModel = pickedAvatarUri,
                        bgColor = Color(selectedColor),
                        modifier = Modifier
                            .size(60.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            OutlinedButton(
                                contentPadding = CompactButtonPadding,
                                onClick = {
                                    photoPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                            ) {
                                Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("相册")
                            }
                            OutlinedButton(
                                contentPadding = CompactButtonPadding,
                                onClick = {
                                    val (uri, _) = onCreateCameraUri()
                                    pendingCameraUri = uri
                                    cameraLauncher.launch(uri)
                                }
                            ) {
                                Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("拍照")
                            }
                            OutlinedButton(
                                contentPadding = CompactButtonPadding,
                                onClick = {
                                    val hasContactsPerm = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.READ_CONTACTS
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (!hasContactsPerm) {
                                        onShowMessage("请先在「防护升级」→ 权限体检中授予通讯录权限后再导入")
                                    } else {
                                        contactPicker.launch(null)
                                    }
                                }
                            ) {
                                Icon(Icons.Default.Contacts, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("通讯录导入")
                            }
                        }
                        if (existingAvatarPath != null || pickedAvatarUri != null) {
                            TextButton(
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                                onClick = {
                                    existingAvatarPath = null
                                    pickedAvatarUri = null
                                }
                            ) { Text("清除照片，改用文字头像") }
                        }
                    }
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AVATAR_COLOR_PALETTE.forEach { argb ->
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(
                                    width = if (selectedColor == argb) 2.5.dp else 0.dp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    shape = CircleShape
                                )
                                .clickable { selectedColor = argb }
                        )
                    }
                }

                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it; validationError = null },
                    label = { Text("桌面显示称呼 *") },
                    placeholder = { Text("如：大儿子、闺女") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = wechatId,
                    onValueChange = { wechatId = it.trim() },
                    label = { Text("微信号（推荐，唯一不变）") },
                    placeholder = { Text("如 wxid_xxx 或自定义微信号") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = wechatName,
                    onValueChange = { wechatName = it },
                    label = { Text("微信备注名 / 昵称（可选）") },
                    placeholder = { Text("用于来电播报匹配") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = wechatBackup,
                    onValueChange = { wechatBackup = it },
                    label = { Text("备选微信名称（可选）") },
                    placeholder = { Text("防止改备注后匹配不到") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = phoneNumber,
                    onValueChange = { phoneNumber = it },
                    label = { Text("手机号码（直拨与来电播报）") },
                    placeholder = { Text("11 位手机号") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("主按钮默认动作", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    CallActionType.entries.forEach { action ->
                        FilterChip(
                            selected = defaultAction == action,
                            onClick = { defaultAction = action },
                            label = { Text(action.label) }
                        )
                    }
                }

                Text("副按钮动作（双按钮模式）", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(
                        selected = secondaryAction == null,
                        onClick = { secondaryAction = null },
                        label = { Text("无") }
                    )
                    CallActionType.entries.filter { it != defaultAction }.forEach { action ->
                        FilterChip(
                            selected = secondaryAction == action,
                            onClick = { secondaryAction = action },
                            label = { Text(action.label) }
                        )
                    }
                }

                validationError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmedDisplay = displayName.trim()
                    if (trimmedDisplay.isBlank()) {
                        validationError = "请填写桌面显示名称"
                        return@Button
                    }
                    val trimmedWeChatId = wechatId.trim()
                    val resolvedWeChat = if (
                        (defaultAction == CallActionType.WECHAT_VIDEO || defaultAction == CallActionType.WECHAT_VOICE) &&
                        trimmedWeChatId.isBlank() &&
                        wechatName.isBlank()
                    ) {
                        trimmedDisplay
                    } else {
                        wechatName.trim()
                    }
                    val entity = (initial ?: FamilyContactEntity(displayName = trimmedDisplay)).copy(
                        displayName = trimmedDisplay,
                        wechatId = trimmedWeChatId,
                        wechatSearchName = resolvedWeChat,
                        wechatBackupName = wechatBackup.trim(),
                        phoneNumber = phoneNumber.trim(),
                        avatarPath = existingAvatarPath,
                        avatarBgColor = selectedColor,
                        defaultAction = defaultAction,
                        secondaryAction = if (secondaryAction == defaultAction) null else secondaryAction
                    )
                    onConfirm(entity, pickedAvatarUri)
                }
            ) { Text(if (isApprovingPending) "确认并显示到桌面" else "保存") }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun WhitelistAppsTab(
    installedApps: List<InstalledAppInfo>,
    pinnedApps: List<WhitelistAppEntity>,
    onTogglePin: (InstalledAppInfo, Boolean) -> Unit,
    onRename: (WhitelistAppEntity, String) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var renamingApp by remember { mutableStateOf<WhitelistAppEntity?>(null) }
    val pinnedMap = remember(pinnedApps) { pinnedApps.associateBy { it.packageName } }

    val filtered = remember(installedApps, searchQuery, pinnedMap) {
        val q = searchQuery.trim()
        val list = if (q.isBlank()) installedApps
        else installedApps.filter {
            it.label.contains(q, ignoreCase = true) || it.packageName.contains(q, ignoreCase = true)
        }
        list.sortedByDescending { it.packageName in pinnedMap }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("搜索应用名称或包名...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "已勾选 ${pinnedApps.size} 个桌面白名单应用（其余已隐藏）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "共 ${filtered.size} 项",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(filtered, key = { it.packageName }) { appInfo ->
                val pinnedEntity = pinnedMap[appInfo.packageName]
                val isPinned = pinnedEntity != null
                Card(
                    onClick = { onTogglePin(appInfo, !isPinned) },
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isPinned) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                        } else {
                            MaterialTheme.colorScheme.surface
                        }
                    ),
                    border = BorderStroke(
                        1.dp,
                        if (isPinned) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = isPinned,
                            onCheckedChange = { checked -> onTogglePin(appInfo, checked) }
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = pinnedEntity?.displayLabel ?: appInfo.label,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = appInfo.packageName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (pinnedEntity != null) {
                            IconButton(
                                onClick = { renamingApp = pinnedEntity },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = "修改显示名称", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    renamingApp?.let { target ->
        var newLabel by remember(target) { mutableStateOf(target.displayLabel) }
        AlertDialog(
            onDismissRequest = { renamingApp = null },
            shape = RoundedCornerShape(18.dp),
            title = { Text("修改桌面应用显示名称") },
            text = {
                OutlinedTextField(
                    value = newLabel,
                    onValueChange = { newLabel = it },
                    label = { Text("例如：看照片、听戏曲") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (newLabel.isNotBlank()) onRename(target, newLabel.trim())
                    renamingApp = null
                }) { Text("保存") }
            },
            dismissButton = {
                OutlinedButton(onClick = { renamingApp = null }) { Text("取消") }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TtsAndDisplayTab(
    settings: LauncherSettings,
    guardStatus: GuardStatusSnapshot,
    ttsEngineStatus: TtsEngineStatus,
    bundledTtsStatus: BundledTtsStatus,
    bundledTtsWorkState: BundledTtsWorkState,
    onUpdateUiSettings: (
        FontScaleLevel?,
        ThemeMode?,
        CardInteractionMode?,
        ClockFormatMode?,
        HomeSectionOrder?,
        HomeScrollDirection?
    ) -> Unit,
    onUpdateTtsSettings: ((TtsSettings) -> TtsSettings) -> Unit,
    onTestTts: (String) -> Unit,
    onExtractAndInstallBundledTts: (forceReextract: Boolean, preferRoot: Boolean) -> Unit,
    onImportLocalTtsApk: (Uri) -> Unit,
    onInstallPreparedTtsApk: (preferRoot: Boolean) -> Unit,
    onSetBundledTtsDefaultWithRoot: () -> Unit,
    onReinitializeTtsAndTest: () -> Unit,
    onOpenUnknownSourcesForTts: () -> Unit,
    onClearBundledTtsCache: () -> Unit,
    onResetBundledTtsWorkState: () -> Unit
) {
    val context = LocalContext.current
    val tts = settings.tts

    val importTtsApkLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onImportLocalTtsApk(uri)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "display_settings_card") {
            AdminSectionCard {
                Text("老人桌面显示与布局", style = MaterialTheme.typography.titleMedium)
                Text(
                    "管理后台固定使用紧凑清晰排版，以下选项仅影响老人主桌面：",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text("字体大小", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FontScaleLevel.entries.forEach { level ->
                        FilterChip(
                            selected = settings.fontScale == level,
                            onClick = { onUpdateUiSettings(level, null, null, null, null, null) },
                            label = { Text(level.label) }
                        )
                    }
                }

                Text("配色方案", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = { onUpdateUiSettings(null, mode, null, null, null, null) },
                            label = { Text(mode.label) }
                        )
                    }
                }

                Text("时间格式与滑动方式", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ClockFormatMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.clockFormatMode == mode,
                            onClick = { onUpdateUiSettings(null, null, null, mode, null, null) },
                            label = { Text(mode.label) }
                        )
                    }
                    HomeScrollDirection.entries.forEach { dir ->
                        FilterChip(
                            selected = settings.homeScrollDirection == dir,
                            onClick = { onUpdateUiSettings(null, null, null, null, null, dir) },
                            label = { Text(dir.label) }
                        )
                    }
                }

                Text("栏目显示顺序（无亲友时自动隐藏亲友栏）", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    HomeSectionOrder.entries.forEach { order ->
                        FilterChip(
                            selected = settings.homeSectionOrder == order,
                            onClick = { onUpdateUiSettings(null, null, null, null, order, null) },
                            label = { Text(order.label) }
                        )
                    }
                }

                Text("亲友卡片点击模式", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    CardInteractionMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.cardInteractionMode == mode,
                            onClick = { onUpdateUiSettings(null, null, mode, null, null, null) },
                            label = { Text(mode.label) }
                        )
                    }
                }
            }
        }

        item(key = "offline_tts_bundle_card") {
            OfflineTtsBundleCard(
                guardStatus = guardStatus,
                ttsEngineStatus = ttsEngineStatus,
                status = bundledTtsStatus,
                workState = bundledTtsWorkState,
                onExtractAndInstall = onExtractAndInstallBundledTts,
                onPickLocalTtsApk = {
                    importTtsApkLauncher.launch(
                        arrayOf("application/vnd.android.package-archive", "application/octet-stream", "*/*")
                    )
                },
                onInstallPreparedApk = onInstallPreparedTtsApk,
                onSetDefaultWithRoot = onSetBundledTtsDefaultWithRoot,
                onOpenSystemTtsSettings = { RomHelper.openTtsSettings(context) },
                onOpenUnknownSources = onOpenUnknownSourcesForTts,
                onReinitializeAndTest = onReinitializeTtsAndTest,
                onClearCache = onClearBundledTtsCache,
                onResetWorkState = onResetBundledTtsWorkState
            )
        }

        item(key = "tts_settings_card") {
            AdminSectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("语音播报与来电提醒", style = MaterialTheme.typography.titleMedium)
                    StatusPill(
                        text = if (ttsEngineStatus == TtsEngineStatus.READY) "引擎就绪" else "需检查引擎",
                        containerColor = if (ttsEngineStatus == TtsEngineStatus.READY) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.errorContainer
                        },
                        contentColor = if (ttsEngineStatus == TtsEngineStatus.READY) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            AlertRed
                        }
                    )
                }

                if (ttsEngineStatus != TtsEngineStatus.READY) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "状态：${ttsEngineStatus.label}（类原生建议装 Sherpa-ONNX 等离线中文引擎）",
                            style = MaterialTheme.typography.bodySmall,
                            color = AlertRed,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { RomHelper.openTtsSettings(context) }) { Text("去设置") }
                    }
                }

                SwitchRow(
                    title = "语音播报总开关",
                    subtitle = "关闭后所有点击与来电播报均静音",
                    checked = tts.masterEnabled
                ) { enabled -> onUpdateTtsSettings { it.copy(masterEnabled = enabled) } }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                SwitchRow(
                    title = "点击亲友 / 应用朗读",
                    subtitle = "点击时朗读“正在给大儿子打微信视频”",
                    checked = tts.speakOnTap,
                    enabled = tts.masterEnabled
                ) { v -> onUpdateTtsSettings { it.copy(speakOnTap = v) } }
                SwitchRow(
                    title = "点击顶部时间朗读",
                    subtitle = "点击时钟朗读时间、日期、星期和农历",
                    checked = tts.speakTimeOnTap,
                    enabled = tts.masterEnabled
                ) { v -> onUpdateTtsSettings { it.copy(speakTimeOnTap = v) } }
                SwitchRow(
                    title = "普通电话来电语音播报",
                    subtitle = "响铃循环播报亲友称呼，接通/挂断即停",
                    checked = tts.speakPhoneIncoming,
                    enabled = tts.masterEnabled
                ) { v -> onUpdateTtsSettings { it.copy(speakPhoneIncoming = v) } }
                SwitchRow(
                    title = "陌生电话防诈骗播报提醒",
                    subtitle = "未保存号码来电时播报防诈骗提醒",
                    checked = tts.speakUnknownCallerWarning,
                    enabled = tts.masterEnabled && tts.speakPhoneIncoming
                ) { v -> onUpdateTtsSettings { it.copy(speakUnknownCallerWarning = v) } }
                SwitchRow(
                    title = "微信语音 / 视频来电播报",
                    subtitle = "识别微信来电并播报自定义亲友称呼",
                    checked = tts.speakWeChatIncoming,
                    enabled = tts.masterEnabled
                ) { v -> onUpdateTtsSettings { it.copy(speakWeChatIncoming = v) } }
                SwitchRow(
                    title = "夜间来电播报免打扰",
                    subtitle = String.format(
                        Locale.CHINA,
                        "时段 %02d:00 - %02d:00 静音，避免夜间惊扰",
                        tts.nightDndStartHour,
                        tts.nightDndEndHour
                    ),
                    checked = tts.nightDndEnabled,
                    enabled = tts.masterEnabled
                ) { v -> onUpdateTtsSettings { it.copy(nightDndEnabled = v) } }

                if (tts.nightDndEnabled && tts.masterEnabled) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HourStepper(
                            label = "开始",
                            hour = tts.nightDndStartHour,
                            onChange = { h -> onUpdateTtsSettings { it.copy(nightDndStartHour = h) } },
                            modifier = Modifier.weight(1f)
                        )
                        HourStepper(
                            label = "结束",
                            hour = tts.nightDndEndHour,
                            onChange = { h -> onUpdateTtsSettings { it.copy(nightDndEndHour = h) } },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                TtsRateSliderSection(
                    speechRate = tts.speechRate,
                    onRateCommitted = { rate -> onUpdateTtsSettings { it.copy(speechRate = rate) } },
                    onTestTts = onTestTts
                )
            }
        }

        item(key = "tts_bottom_spacer") { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
private fun OfflineTtsBundleCard(
    guardStatus: GuardStatusSnapshot,
    ttsEngineStatus: TtsEngineStatus,
    status: BundledTtsStatus,
    workState: BundledTtsWorkState,
    onExtractAndInstall: (forceReextract: Boolean, preferRoot: Boolean) -> Unit,
    onPickLocalTtsApk: () -> Unit,
    onInstallPreparedApk: (preferRoot: Boolean) -> Unit,
    onSetDefaultWithRoot: () -> Unit,
    onOpenSystemTtsSettings: () -> Unit,
    onOpenUnknownSources: () -> Unit,
    onReinitializeAndTest: () -> Unit,
    onClearCache: () -> Unit,
    onResetWorkState: () -> Unit
) {
    val isBusy = workState is BundledTtsWorkState.Extracting || workState is BundledTtsWorkState.Installing
    val allReady = status.recommendedAction == BundledTtsAction.ALL_READY
    val standardOk = status.recommendedAction == BundledTtsAction.STANDARD_EDITION_SYSTEM_OK
    val isGood = allReady || standardOk
    var showGuide by remember(isGood) { mutableStateOf(!isGood) }

    val pillText = when (status.recommendedAction) {
        BundledTtsAction.ALL_READY -> "离线已就绪"
        BundledTtsAction.NEED_SET_DEFAULT -> "待设默认"
        BundledTtsAction.READY_TO_INSTALL_EXTRACTED -> "已释放待装"
        BundledTtsAction.NEED_EXTRACT_AND_INSTALL -> "待释放安装"
        BundledTtsAction.STANDARD_EDITION_SYSTEM_OK -> "系统语音正常"
        BundledTtsAction.STANDARD_EDITION_MISSING_TTS -> "缺少中文语音"
    }
    val pillBg = if (isGood) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.errorContainer
    }
    val pillFg = if (isGood) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        AlertRed
    }

    val bundledMb = BundledTtsPolicy.formatMegabytes(status.bundledSizeBytes)
    val extractedMb = BundledTtsPolicy.formatMegabytes(status.extractedFileSizeBytes)
    val currentEngineLabel = formatTtsEngineDisplayName(status.currentSystemEngine)

    AdminSectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "离线中文语音包（Sherpa-ONNX）",
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            )
            StatusPill(text = pillText, containerColor = pillBg, contentColor = pillFg)
        }

        // Compact structured status panel: auto-detected at every resume & action
        Surface(
            shape = AdminRowShape,
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TtsStatusInfoRow(
                    label = "当前版本",
                    value = if (status.hasBundledAsset) "内置离线语音版（$bundledMb）" else "标准轻量版（支持本地导入）",
                    ok = true
                )
                TtsStatusInfoRow(
                    label = "释放目录",
                    value = when {
                        status.isExtractedAndValid -> "已释放校验通过（$extractedMb）"
                        status.extractedFileSizeBytes > 0L -> "已暂存导入包（$extractedMb）"
                        status.isEngineInstalled -> "已清理（引擎已装，无需保留）"
                        status.hasBundledAsset -> "尚未释放（点击后自动释放）"
                        else -> "未导入本地安装包"
                    },
                    ok = status.isExtractedAndValid || status.isEngineInstalled || standardOk
                )
                TtsStatusInfoRow(
                    label = "语音引擎",
                    value = when {
                        status.isEngineInstalled -> "已安装 Sherpa-ONNX 离线引擎"
                        standardOk -> "已使用系统中文语音引擎"
                        else -> "尚未安装 Sherpa-ONNX"
                    },
                    ok = status.isEngineInstalled || standardOk
                )
                TtsStatusInfoRow(
                    label = "系统首选",
                    value = when {
                        status.isDefaultSystemEngine -> "Sherpa-ONNX（已设为默认）"
                        standardOk -> "$currentEngineLabel（运行正常）"
                        status.currentSystemEngine.isNotBlank() -> "$currentEngineLabel（建议切换）"
                        else -> "未指定系统默认语音引擎"
                    },
                    ok = status.isDefaultSystemEngine || standardOk
                )
            }
        }

        // Live extraction / installation / guided status banner
        when (workState) {
            is BundledTtsWorkState.Extracting -> {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LinearProgressIndicator(
                        progress = { (workState.percent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = workState.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            is BundledTtsWorkState.Installing -> {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(
                        text = workState.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            is BundledTtsWorkState.NeedUnknownSourcesPermission -> {
                Surface(
                    shape = AdminRowShape,
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "无 Root 安装需先授予「允许安装来自此来源的应用」权限，授权返回后点右侧「立即安装」。",
                            style = MaterialTheme.typography.bodySmall,
                            color = AlertRed
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = onOpenUnknownSources,
                                contentPadding = CompactButtonPadding,
                                modifier = Modifier.weight(1f)
                            ) { Text("去授权", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            Button(
                                onClick = { onInstallPreparedApk(false) },
                                contentPadding = CompactButtonPadding,
                                modifier = Modifier.weight(1f)
                            ) { Text("立即安装", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        }
                    }
                }
            }

            is BundledTtsWorkState.GuidedNonRootStep -> {
                Surface(
                    shape = AdminRowShape,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = workState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        if (workState.maintenanceWindowOpened) {
                            Text(
                                text = "已自动开启 3 分钟维护放行，防止拦截授权与安装界面，结束后自动恢复防护。",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!status.isEngineInstalled && status.extractedFileSizeBytes > 0L) {
                            Button(
                                enabled = !isBusy,
                                onClick = { onInstallPreparedApk(false) },
                                contentPadding = CompactButtonPadding,
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("调起系统安装器", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        }
                    }
                }
            }

            is BundledTtsWorkState.Completed -> {
                Surface(
                    shape = AdminRowShape,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = workState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = onResetWorkState,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                        ) { Text("知道了") }
                    }
                }
            }

            is BundledTtsWorkState.Error -> {
                Surface(
                    shape = AdminRowShape,
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = workState.reason,
                            style = MaterialTheme.typography.bodySmall,
                            color = AlertRed,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = onResetWorkState,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                        ) { Text("关闭") }
                    }
                }
            }

            BundledTtsWorkState.Idle -> Unit
        }

        // Primary & Secondary actions tailored for With-TTS vs Standard edition & Root vs Non-Root
        if (status.hasBundledAsset) {
            val primaryText = when (status.recommendedAction) {
                BundledTtsAction.ALL_READY -> "重载语音引擎并试听验证"
                BundledTtsAction.NEED_SET_DEFAULT ->
                    if (guardStatus.isRootAvailable) "Root 一键设为默认引擎"
                    else "前往系统设置切为 Sherpa-ONNX"
                BundledTtsAction.READY_TO_INSTALL_EXTRACTED ->
                    if (guardStatus.isRootAvailable) "直接安装（已释放免重拷贝）"
                    else "调起安装（已释放免重拷贝）"
                BundledTtsAction.NEED_EXTRACT_AND_INSTALL ->
                    if (guardStatus.isRootAvailable) "一键释放并静默安装（$bundledMb）"
                    else "释放并引导安装（$bundledMb）"
                else -> "一键释放并安装离线语音"
            }

            Button(
                enabled = !isBusy,
                onClick = {
                    when (status.recommendedAction) {
                        BundledTtsAction.ALL_READY -> onReinitializeAndTest()
                        BundledTtsAction.NEED_SET_DEFAULT -> {
                            if (guardStatus.isRootAvailable) onSetDefaultWithRoot()
                            else onOpenSystemTtsSettings()
                        }
                        BundledTtsAction.READY_TO_INSTALL_EXTRACTED,
                        BundledTtsAction.NEED_EXTRACT_AND_INSTALL -> onExtractAndInstall(false, true)
                        else -> onExtractAndInstall(false, true)
                    }
                },
                contentPadding = CompactButtonPadding,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(primaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    enabled = !isBusy,
                    onClick = { onExtractAndInstall(true, true) },
                    contentPadding = CompactButtonPadding,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("重新释放安装", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (status.extractedFileSizeBytes > 0L) {
                    OutlinedButton(
                        enabled = !isBusy,
                        onClick = onClearCache,
                        contentPadding = CompactButtonPadding,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("清理释放缓存", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                } else {
                    OutlinedButton(
                        enabled = !isBusy,
                        onClick = onOpenSystemTtsSettings,
                        contentPadding = CompactButtonPadding,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("系统语音设置", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        } else {
            // Standard 3.7 MB edition: supports importing any local offline TTS APK + cache cleanup + guided flow
            Button(
                enabled = !isBusy,
                onClick = onPickLocalTtsApk,
                contentPadding = CompactButtonPadding,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("导入本地离线语音 APK 并安装", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    enabled = !isBusy,
                    onClick = onOpenSystemTtsSettings,
                    contentPadding = CompactButtonPadding,
                    modifier = Modifier.weight(1f)
                ) { Text("系统语音设置", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                if (status.extractedFileSizeBytes > 0L) {
                    OutlinedButton(
                        enabled = !isBusy,
                        onClick = onClearCache,
                        contentPadding = CompactButtonPadding,
                        modifier = Modifier.weight(1f)
                    ) { Text("清理暂存缓存", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                } else {
                    OutlinedButton(
                        enabled = !isBusy,
                        onClick = onReinitializeAndTest,
                        contentPadding = CompactButtonPadding,
                        modifier = Modifier.weight(1f)
                    ) { Text("重载并试听", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
        }

        // Complete live-updating 3-step Non-Root guided checklist
        val doneSteps = listOf(
            status.isEngineInstalled || standardOk,
            status.isDefaultSystemEngine || standardOk,
            ttsEngineStatus == TtsEngineStatus.READY
        ).count { it }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
        CollapsibleRowHeader(
            title = "无 Root 手机三步启用引导（已完成 $doneSteps/3）",
            expanded = showGuide,
            onToggle = { showGuide = !showGuide }
        )

        if (showGuide) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                GuidedTtsStepRow(
                    stepNumber = 1,
                    done = status.isEngineInstalled || standardOk,
                    title = "释放并安装离线语音包",
                    subtitle = when {
                        status.isEngineInstalled -> "已检测到 Sherpa-ONNX 引擎安装包"
                        standardOk -> "当前系统中文语音引擎已可直接工作"
                        !status.canRequestPackageInstalls -> "首次需先允许本应用安装未知来源（自动维护放行），返回后再点安装"
                        else -> "点击右侧按钮释放并调起系统安装界面，点「安装」即可"
                    },
                    actionLabel = when {
                        !status.hasBundledAsset && status.extractedFileSizeBytes > 0L && !status.isEngineInstalled -> "立即安装"
                        !status.hasBundledAsset -> "选本地包"
                        !status.canRequestPackageInstalls && !status.isEngineInstalled -> "去授权"
                        status.isEngineInstalled -> "重装"
                        else -> "引导安装"
                    },
                    enabled = !isBusy,
                    onAction = {
                        when {
                            !status.hasBundledAsset && status.extractedFileSizeBytes > 0L && !status.isEngineInstalled ->
                                onInstallPreparedApk(false)
                            !status.hasBundledAsset -> onPickLocalTtsApk()
                            !status.canRequestPackageInstalls && !status.isEngineInstalled -> onOpenUnknownSources()
                            else -> onExtractAndInstall(false, false)
                        }
                    }
                )
                GuidedTtsStepRow(
                    stepNumber = 2,
                    done = status.isDefaultSystemEngine || standardOk,
                    title = "系统首选引擎切为 Sherpa-ONNX",
                    subtitle = if (status.isDefaultSystemEngine || standardOk) {
                        "系统默认文字转语音引擎已生效"
                    } else {
                        "打开“文字转语音输出” → 点击“首选引擎” → 选择 Sherpa-ONNX"
                    },
                    actionLabel = if (status.isDefaultSystemEngine || standardOk) "去查看" else "去切换",
                    enabled = !isBusy,
                    onAction = onOpenSystemTtsSettings
                )
                GuidedTtsStepRow(
                    stepNumber = 3,
                    done = ttsEngineStatus == TtsEngineStatus.READY,
                    title = "返回本页重载并试听确认",
                    subtitle = if (ttsEngineStatus == TtsEngineStatus.READY) {
                        "离线中文朗读已就绪，断网也可正常播报时间与来电"
                    } else {
                        "切完引擎返回后点击右侧按钮，立即重载并试听中文播报"
                    },
                    actionLabel = "重载试听",
                    enabled = !isBusy,
                    onAction = onReinitializeAndTest
                )
                Text(
                    text = "说明：安装完成并试听正常后，可点击上方「清理释放缓存」回收约 145 MB 临时安装文件，不影响已安装的语音引擎。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun formatTtsEngineDisplayName(pkg: String): String = when (pkg.lowercase(Locale.ROOT)) {
    "" -> "系统默认"
    "com.k2fsa.sherpa.onnx.tts.engine" -> "Sherpa-ONNX"
    "com.google.android.tts" -> "Google 语音"
    "com.xiaomi.mibrain.speech" -> "小米语音"
    "com.iflytek.speechsuite", "com.iflytek.vflynote" -> "讯飞语音"
    "com.samsung.smt" -> "三星语音"
    "com.huawei.hiai.engines", "com.huawei.tts" -> "华为语音"
    else -> pkg.substringAfterLast('.').ifBlank { pkg }
}

@Composable
private fun TtsStatusInfoRow(
    label: String,
    value: String,
    ok: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = if (ok) MaterialTheme.colorScheme.onSurface else AlertRed,
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun GuidedTtsStepRow(
    stepNumber: Int,
    done: Boolean,
    title: String,
    subtitle: String,
    actionLabel: String,
    enabled: Boolean,
    onAction: () -> Unit
) {
    Surface(
        shape = AdminRowShape,
        color = if (done) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (done) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = "已完成",
                    tint = JadePrimary,
                    modifier = Modifier.size(22.dp)
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stepNumber.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            OutlinedButton(
                enabled = enabled,
                onClick = onAction,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun TtsRateSliderSection(
    speechRate: Float,
    onRateCommitted: (Float) -> Unit,
    onTestTts: (String) -> Unit
) {
    var sliderRate by remember(speechRate) { mutableFloatStateOf(speechRate) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = String.format(Locale.CHINA, "播报语速：%.1fx", sliderRate),
            style = MaterialTheme.typography.labelLarge
        )
        Slider(
            value = sliderRate,
            onValueChange = { sliderRate = it },
            onValueChangeFinished = { onRateCommitted(sliderRate) },
            valueRange = 0.6f..1.4f,
            steps = 7
        )
        Button(
            onClick = { onTestTts("您好，清享桌面语音播报正常，大儿子打来微信视频了。") },
            contentPadding = CompactButtonPadding,
            modifier = Modifier.fillMaxWidth()
        ) { Text("试听当前语音播报效果") }
    }
}

@Composable
private fun HourStepper(
    label: String,
    hour: Int,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = AdminRowShape,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(String.format(Locale.CHINA, "%s %02d:00", label, hour), style = MaterialTheme.typography.bodySmall)
            Row {
                TextButton(
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    onClick = { onChange((hour + 23) % 24) }
                ) { Text("-") }
                TextButton(
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    onClick = { onChange((hour + 1) % 24) }
                ) { Text("+") }
            }
        }
    }
}

@Composable
private fun GuardAndHealthTab(
    settings: LauncherSettings,
    installedApps: List<InstalledAppInfo>,
    guardStatus: GuardStatusSnapshot,
    maintenanceRemainingSec: Long,
    blockLogs: List<BlockLogEntity>,
    manualUpdateState: ManualUpdateUiState,
    installedCertFingerprint: String,
    onProbeRoot: () -> Unit,
    onToggleAccessibilityGuard: (installer: Boolean?, download: Boolean?, ads: Boolean?) -> Unit,
    onEnterMaintenance: (Int) -> Unit,
    onExitMaintenance: () -> Unit,
    onApplyDpcLockdown: () -> Unit,
    onToggleDpcHideRiskApp: (String, Boolean) -> Unit,
    onClearDpcOwner: () -> Unit,
    onApplyRootKeepAlive: () -> Unit,
    onToggleRootAutoHeal: (Boolean) -> Unit,
    onToggleKeepMobileDataOff: (Boolean) -> Unit,
    onToggleRootFreezePkg: (String, Boolean) -> Unit,
    onToggleRootPrivateDns: (Boolean, String) -> Unit,
    onApplyLunarisOptimization: (LunarisOptimizationOptions) -> Unit,
    onRestoreLunarisSettings: () -> Unit,
    onCheckManualUpdate: () -> Unit,
    onDownloadManualUpdate: (RemoteReleaseInfo) -> Unit,
    onVerifyLocalApkUpdate: (Uri) -> Unit,
    onInstallVerifiedUpdate: (File) -> Unit,
    onResetManualUpdate: () -> Unit,
    onRequestPhonePermissions: () -> Unit,
    onClearBlockLogs: () -> Unit,
    onSaveCustomRulesJson: (String, String) -> Unit,
    onChangePin: (String, String, (Boolean) -> Unit) -> Unit,
    onExportBackupJson: ((String) -> Unit) -> Unit,
    onImportBackupJson: (String) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val brand = remember(context) { RomHelper.detectBrand(context) }
    val isLunarisAosp = brand == RomBrand.LUNARIS_AOSP
    val guard = settings.guard

    val installedPkgSet = remember(installedApps) { installedApps.map { it.packageName }.toSet() }
    val sortedRiskApps = remember(installedPkgSet, guard.dpcHiddenPackages, guard.rootFrozenPackages) {
        ProtectedPackages.COMMON_AD_RISK_PACKAGES.sortedByDescending { c ->
            (c.packageName in installedPkgSet) ||
                (c.packageName in guard.dpcHiddenPackages) ||
                (c.packageName in guard.rootFrozenPackages)
        }
    }

    // Cache Binder IPC permission & battery queries keyed by guardStatus refresh ticks
    val permissionSnapshot = remember(guardStatus) {
        PermissionCheckSnapshot(
            hasCallPhone = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED,
            hasPhoneState = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED,
            hasCallLog = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED,
            hasContacts = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED,
            ignoringBatteryOpt = RomHelper.isIgnoringBatteryOptimizations(context)
        )
    }

    var confirmRestoreLunaris by remember { mutableStateOf(false) }
    var showLogsDialog by remember { mutableStateOf(false) }
    var confirmClearLogs by remember { mutableStateOf(false) }
    var confirmClearDpc by remember { mutableStateOf(false) }
    var showRulesDialog by remember { mutableStateOf(false) }
    var showChangePinDialog by remember { mutableStateOf(false) }
    var showBackupDialog by remember { mutableStateOf(false) }
    var pendingImportJson by remember { mutableStateOf<String?>(null) }
    var exportedJson by remember { mutableStateOf("") }

    val exportFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            onExportBackupJson { json ->
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                    }
                    onShowMessage("已导出备份 JSON 文件")
                }.onFailure { onShowMessage("导出文件失败: ${it.message}") }
            }
        }
    }

    val importFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val content = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                    it.readText()
                }.orEmpty()
                if (content.isNotBlank()) pendingImportJson = content
            }.onFailure { onShowMessage("读取文件失败: ${it.message}") }
        }
    }

    val localApkLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onVerifyLocalApkUpdate(uri)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "overview_card") {
            SecurityOverviewCard(guardStatus = guardStatus)
        }

        if (guardStatus.isAccessibilityZombie) {
            item(key = "zombie_alert_card") {
                AdminSectionCard(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    borderColor = AlertRed.copy(alpha = 0.5f)
                ) {
                    Text("无障碍服务已掉线（系统杀后台故障态）", style = MaterialTheme.typography.titleMedium, color = AlertRed)
                    Text(
                        "请前往无障碍设置先关闭再重新开启【清享桌面】，并在下方开启电池白名单。",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Button(
                        contentPadding = CompactButtonPadding,
                        onClick = { RomHelper.openAccessibilitySettings(context) }
                    ) { Text("立即去重新开启无障碍") }
                }
            }
        }

        if (isLunarisAosp) {
            item(key = "lunaris_card") {
                LunarisOptimizationCard(
                    hasBackup = guard.lunarisBackupJson.isNotBlank(),
                    guardStatus = guardStatus,
                    onApply = onApplyLunarisOptimization,
                    onRequestRestore = { confirmRestoreLunaris = true },
                    onOpenRecentsSettings = {
                        if (!RomHelper.openLunarisRecentsSettings(context)) {
                            onShowMessage("未能直接打开系统最近任务设置")
                        }
                    },
                    onCopyAdbCommand = {
                        copyToClipboard(context, ".\\scripts\\optimize-lunaris-senior.ps1")
                        onShowMessage("已复制免 Root ADB 一键脚本命令，连接电脑在项目目录运行即可")
                    }
                )
            }
        }

        item(key = "maintenance_card") {
            MaintenanceModeCard(
                maintenanceRemainingSec = maintenanceRemainingSec,
                onEnterMaintenance = onEnterMaintenance,
                onExitMaintenance = onExitMaintenance
            )
        }

        item(key = "mobile_data_guard_card") {
            MobileDataGuardCard(
                keepMobileDataOff = guard.keepMobileDataOff,
                guardStatus = guardStatus,
                onToggleKeepMobileDataOff = onToggleKeepMobileDataOff
            )
        }

        item(key = "l1_guard_card") {
            AdminSectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("L1 无障碍轻量防护", style = MaterialTheme.typography.titleMedium)
                    StatusPill(
                        text = if (guardStatus.accessibilityEnabled) "运行中" else "未开启",
                        containerColor = if (guardStatus.accessibilityEnabled) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = if (guardStatus.accessibilityEnabled) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                SwitchRow("拦截非法软件安装器", "拦截多品牌 APK 安装页与第三方应用商店诱导安装", guard.accessibilityBlockInstaller) {
                    onToggleAccessibilityGuard(it, null, null)
                }
                SwitchRow("拦截广告诱导下载弹窗", "自动取消浏览器/微信网页中的“高速下载/立即下载”", guard.accessibilityBlockDownloadPopup) {
                    onToggleAccessibilityGuard(null, it, null)
                }
                SwitchRow("自动跳过开屏广告", "跳过常见 App 开屏广告（不干扰通话与微信）", guard.accessibilitySkipAds) {
                    onToggleAccessibilityGuard(null, null, it)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        contentPadding = CompactButtonPadding,
                        onClick = { showLogsDialog = true },
                        modifier = Modifier.weight(1f)
                    ) { Text("拦截日志 (${blockLogs.size})") }
                    OutlinedButton(
                        contentPadding = CompactButtonPadding,
                        onClick = { showRulesDialog = true },
                        modifier = Modifier.weight(1f)
                    ) { Text("自定义规则 JSON") }
                }
            }
        }

        item(key = "l2_dpc_card") {
            L2DpcCard(
                isDeviceOwner = guardStatus.isDeviceOwner,
                dpcHiddenPackages = guard.dpcHiddenPackages,
                installedPkgSet = installedPkgSet,
                sortedRiskApps = sortedRiskApps,
                onCopyAdbActivate = {
                    copyToClipboard(context, DpcPolicyController.ADB_ACTIVATE_COMMAND)
                    onShowMessage("已复制 Device Owner ADB 激活命令")
                },
                onApplyDpcLockdown = onApplyDpcLockdown,
                onToggleDpcHideRiskApp = onToggleDpcHideRiskApp,
                onRequestClearDpc = { confirmClearDpc = true }
            )
        }

        item(key = "l3_root_card") {
            L3RootCard(
                guardStatus = guardStatus,
                rootAutoHealEnabled = guard.rootAutoHealEnabled,
                initialDnsHost = guard.rootPrivateDnsHost,
                rootFrozenPackages = guard.rootFrozenPackages,
                sortedRiskApps = sortedRiskApps,
                onProbeRoot = onProbeRoot,
                onApplyRootKeepAlive = onApplyRootKeepAlive,
                onToggleRootAutoHeal = onToggleRootAutoHeal,
                onToggleRootPrivateDns = onToggleRootPrivateDns,
                onToggleRootFreezePkg = onToggleRootFreezePkg
            )
        }

        item(key = "rom_health_card") {
            RomHealthCard(
                brand = brand,
                guardStatus = guardStatus,
                perms = permissionSnapshot,
                onRequestPhonePermissions = onRequestPhonePermissions
            )
        }

        item(key = "backup_security_card") {
            AdminSectionCard {
                Text("管理密码与配置备份", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        contentPadding = CompactButtonPadding,
                        onClick = { showChangePinDialog = true },
                        modifier = Modifier.weight(1f)
                    ) { Text("修改 6 位 PIN") }
                    OutlinedButton(
                        contentPadding = CompactButtonPadding,
                        onClick = {
                            onExportBackupJson { json ->
                                exportedJson = json
                                showBackupDialog = true
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("剪贴板 JSON") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        contentPadding = CompactButtonPadding,
                        onClick = { exportFileLauncher.launch("qingxiang_backup.json") },
                        modifier = Modifier.weight(1f)
                    ) { Text("导出备份文件") }
                    OutlinedButton(
                        contentPadding = CompactButtonPadding,
                        onClick = { importFileLauncher.launch(arrayOf("application/json", "text/plain")) },
                        modifier = Modifier.weight(1f)
                    ) { Text("导入备份文件") }
                }
            }
        }

        item(key = "manual_update_card") {
            ManualUpdateCard(
                updateState = manualUpdateState,
                installedCertFingerprint = installedCertFingerprint,
                onCheckManualUpdate = onCheckManualUpdate,
                onDownloadManualUpdate = onDownloadManualUpdate,
                onPickLocalApk = { localApkLauncher.launch(arrayOf("application/vnd.android.package-archive")) },
                onInstallVerifiedUpdate = onInstallVerifiedUpdate,
                onResetManualUpdate = onResetManualUpdate
            )
        }

        item(key = "guard_bottom_spacer") { Spacer(modifier = Modifier.height(16.dp)) }
    }

    if (confirmRestoreLunaris) {
        AlertDialog(
            onDismissRequest = { confirmRestoreLunaris = false },
            shape = RoundedCornerShape(18.dp),
            title = { Text("确认还原 LunarisAOSP 原始设置？") },
            text = { Text("将把字体大小、导航栏、下拉磁贴、息屏与长按时间、DNS、静音通知及防失联锁恢复为优化前的原始状态。") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = AlertRed),
                    onClick = {
                        confirmRestoreLunaris = false
                        onRestoreLunarisSettings()
                    }
                ) { Text("确认还原") }
            },
            dismissButton = {
                OutlinedButton(onClick = { confirmRestoreLunaris = false }) { Text("取消") }
            }
        )
    }

    if (confirmClearDpc) {
        AlertDialog(
            onDismissRequest = { confirmClearDpc = false },
            shape = RoundedCornerShape(18.dp),
            title = { Text("确认解除 Device Owner 强力锁？") },
            text = { Text("解除后系统将恢复允许安装软件（并自动恢复所有隐藏的应用）。如需再次激活，需要重新连接电脑执行 ADB 命令。") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = AlertRed),
                    onClick = {
                        confirmClearDpc = false
                        onClearDpcOwner()
                    }
                ) { Text("确认解除") }
            },
            dismissButton = {
                OutlinedButton(onClick = { confirmClearDpc = false }) { Text("取消") }
            }
        )
    }

    if (showLogsDialog) {
        AlertDialog(
            onDismissRequest = { showLogsDialog = false },
            shape = RoundedCornerShape(18.dp),
            title = { Text("拦截审计日志（最近 ${blockLogs.size} 条）") },
            text = {
                if (blockLogs.isEmpty()) {
                    Text("暂无拦截记录，说明老人手机目前非常清净。")
                } else {
                    val fmt = remember { SimpleDateFormat("MM-dd HH:mm:ss", Locale.CHINA) }
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        blockLogs.take(50).forEach { log ->
                            Text(
                                text = "[${fmt.format(Date(log.timestamp))}] ${log.appLabel}\n${log.reason} → ${log.actionTaken}",
                                style = MaterialTheme.typography.bodySmall
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showLogsDialog = false }) { Text("关闭") } },
            dismissButton = {
                if (blockLogs.isNotEmpty()) {
                    TextButton(onClick = { confirmClearLogs = true }) { Text("清空日志", color = AlertRed) }
                }
            }
        )
    }

    if (confirmClearLogs) {
        AlertDialog(
            onDismissRequest = { confirmClearLogs = false },
            shape = RoundedCornerShape(18.dp),
            title = { Text("确认清空所有拦截日志？") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = AlertRed),
                    onClick = {
                        confirmClearLogs = false
                        showLogsDialog = false
                        onClearBlockLogs()
                    }
                ) { Text("确认清空") }
            },
            dismissButton = {
                OutlinedButton(onClick = { confirmClearLogs = false }) { Text("取消") }
            }
        )
    }

    if (showRulesDialog) {
        var wechatRuleText by remember { mutableStateOf(guard.customWeChatRuleJson) }
        var guardRuleText by remember { mutableStateOf(guard.customGuardRulesJson) }
        var ruleError by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showRulesDialog = false },
            shape = RoundedCornerShape(18.dp),
            title = { Text("自定义微信 / 广告拦截规则 JSON") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("留空则使用内置默认规则；保存前将自动校验 JSON 语法。", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = { wechatRuleText = WeChatRuleConfig.toJson(WeChatRuleConfig()) }) {
                            Text("微信默认模板")
                        }
                        TextButton(onClick = { guardRuleText = GuardRuleEngine.defaultCustomRulesTemplate() }) {
                            Text("拦截示例模板")
                        }
                    }
                    OutlinedTextField(
                        value = wechatRuleText,
                        onValueChange = { wechatRuleText = it; ruleError = null },
                        label = { Text("微信选择器 JSON（可选）") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = guardRuleText,
                        onValueChange = { guardRuleText = it; ruleError = null },
                        label = { Text("额外拦截规则 JSON 数组（可选）") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    ruleError?.let { Text(it, color = AlertRed, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val wcTrim = wechatRuleText.trim()
                    val gdTrim = guardRuleText.trim()
                    if (wcTrim.isNotEmpty() && WeChatRuleConfig.validateJson(wcTrim).isFailure) {
                        ruleError = "微信选择器 JSON 语法错误，请检查"
                        return@Button
                    }
                    if (gdTrim.isNotEmpty() && GuardRuleEngine.validateCustomRulesJson(gdTrim).isFailure) {
                        ruleError = "额外拦截规则 JSON 数组语法错误，请检查"
                        return@Button
                    }
                    onSaveCustomRulesJson(wcTrim, gdTrim)
                    showRulesDialog = false
                }) { Text("校验并保存") }
            },
            dismissButton = {
                OutlinedButton(onClick = { showRulesDialog = false }) { Text("取消") }
            }
        )
    }

    if (showChangePinDialog) {
        var currentPin by remember { mutableStateOf("") }
        var newPin by remember { mutableStateOf("") }
        var confirmNewPin by remember { mutableStateOf("") }
        var err by remember { mutableStateOf<String?>(null) }
        var saving by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { if (!saving) showChangePinDialog = false },
            shape = RoundedCornerShape(18.dp),
            title = { Text("修改 6 位数字管理密码") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = currentPin,
                        onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) { currentPin = it; err = null } },
                        label = { Text("当前 6 位管理密码") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = newPin,
                        onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) { newPin = it; err = null } },
                        label = { Text("新 6 位数字 PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = confirmNewPin,
                        onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) { confirmNewPin = it; err = null } },
                        label = { Text("再次确认新 PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true
                    )
                    err?.let { Text(it, color = AlertRed, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = {
                Button(
                    enabled = !saving,
                    onClick = {
                        when {
                            !PinSecurityHelper.isValidPinFormat(currentPin) -> err = "请输入当前 6 位密码"
                            !PinSecurityHelper.isValidPinFormat(newPin) -> err = "新密码必须为 6 位数字"
                            newPin != confirmNewPin -> err = "两次输入的新密码不一致"
                            else -> {
                                saving = true
                                onChangePin(currentPin, newPin) { ok ->
                                    saving = false
                                    if (ok) showChangePinDialog = false
                                    else err = "当前密码不正确"
                                }
                            }
                        }
                    }
                ) { Text(if (saving) "保存中..." else "确认修改") }
            },
            dismissButton = {
                OutlinedButton(enabled = !saving, onClick = { showChangePinDialog = false }) { Text("取消") }
            }
        )
    }

    if (showBackupDialog) {
        var importText by remember { mutableStateOf(exportedJson) }
        AlertDialog(
            onDismissRequest = { showBackupDialog = false },
            shape = RoundedCornerShape(18.dp),
            title = { Text("剪贴板导出 / 导入配置 JSON") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "不含 PIN 密码哈希，可安全复制到其他老人机导入（照片头像需在目标机重新选择）。",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = importText,
                        onValueChange = { importText = it },
                        minLines = 5,
                        maxLines = 10,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        contentPadding = CompactButtonPadding,
                        onClick = {
                            copyToClipboard(context, importText)
                            onShowMessage("已复制备份 JSON 到剪贴板")
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("复制全部 JSON") }
                }
            },
            confirmButton = {
                Button(onClick = {
                    showBackupDialog = false
                    pendingImportJson = importText
                }) { Text("导入此 JSON") }
            },
            dismissButton = {
                OutlinedButton(onClick = { showBackupDialog = false }) { Text("关闭") }
            }
        )
    }

    pendingImportJson?.let { rawJson ->
        AlertDialog(
            onDismissRequest = { pendingImportJson = null },
            shape = RoundedCornerShape(18.dp),
            title = { Text("确认导入并覆盖当前配置？") },
            text = { Text("此操作将覆盖现有亲友卡片（含本地头像）、白名单应用与语音设置。") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = AlertRed),
                    onClick = {
                        pendingImportJson = null
                        onImportBackupJson(rawJson)
                    }
                ) { Text("确认覆盖导入") }
            },
            dismissButton = {
                OutlinedButton(onClick = { pendingImportJson = null }) { Text("取消") }
            }
        )
    }
}

private data class PermissionCheckSnapshot(
    val hasCallPhone: Boolean,
    val hasPhoneState: Boolean,
    val hasCallLog: Boolean,
    val hasContacts: Boolean,
    val ignoringBatteryOpt: Boolean
) {
    val allPhoneGranted: Boolean
        get() = hasCallPhone && hasPhoneState && hasCallLog && hasContacts
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SecurityOverviewCard(guardStatus: GuardStatusSnapshot) {
    AdminSectionCard(
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Shield,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "当前最高防护：${guardStatus.highestTier.label}",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val a11yLabel = when {
                guardStatus.accessibilityEnabled -> "无障碍：运行中"
                guardStatus.isAccessibilityZombie -> "无障碍：已掉线"
                else -> "无障碍：未开启"
            }
            StatusPill(
                text = a11yLabel,
                containerColor = if (guardStatus.accessibilityEnabled) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.errorContainer,
                contentColor = if (guardStatus.accessibilityEnabled) JadePrimary else AlertRed
            )
            StatusPill(
                text = "DPC：${if (guardStatus.isDeviceOwner) "已激活" else "未激活"}",
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                contentColor = if (guardStatus.isDeviceOwner) JadePrimary else MaterialTheme.colorScheme.onSurfaceVariant
            )
            StatusPill(
                text = "Root：${when {
                    guardStatus.isRootAvailable -> "已授权"
                    guardStatus.rootProbed -> "未授权"
                    else -> "未检测"
                }}",
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                contentColor = if (guardStatus.isRootAvailable) JadePrimary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ManualUpdateCard(
    updateState: ManualUpdateUiState,
    installedCertFingerprint: String,
    onCheckManualUpdate: () -> Unit,
    onDownloadManualUpdate: (RemoteReleaseInfo) -> Unit,
    onPickLocalApk: () -> Unit,
    onInstallVerifiedUpdate: (File) -> Unit,
    onResetManualUpdate: () -> Unit
) {
    AdminSectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.SystemUpdate,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("版本检测与安全手动升级", style = MaterialTheme.typography.titleMedium)
            }
            StatusPill(
                text = "禁止自动升级",
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }

        Text(
            text = "当前版本：v${BuildConfig.VERSION_NAME} (Code ${BuildConfig.VERSION_CODE}) · 签名指纹：$installedCertFingerprint…",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "零后台静默联网与零自动更新；仅允许进入子女后台后手动校验官方 HTTPS 发布包或本地 APK（强制校验包名、防降级版本号、SHA-256 及同源签名证书）。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        when (updateState) {
            ManualUpdateUiState.Idle -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        contentPadding = CompactButtonPadding,
                        onClick = onCheckManualUpdate,
                        modifier = Modifier.weight(1f)
                    ) { Text("手动检查新版") }
                    OutlinedButton(
                        contentPadding = CompactButtonPadding,
                        onClick = onPickLocalApk,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("本地 APK 升级")
                    }
                }
            }

            ManualUpdateUiState.Checking -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text("正在安全校验版本信息与签名证书…", style = MaterialTheme.typography.bodyMedium)
                }
            }

            is ManualUpdateUiState.UpToDate -> {
                Surface(
                    shape = AdminRowShape,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = JadePrimary, modifier = Modifier.size(18.dp))
                        Text(
                            text = "已是最新版本（官方最新：${updateState.latestTag}）",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        contentPadding = CompactButtonPadding,
                        onClick = onCheckManualUpdate,
                        modifier = Modifier.weight(1f)
                    ) { Text("重新检测") }
                    OutlinedButton(
                        contentPadding = CompactButtonPadding,
                        onClick = onPickLocalApk,
                        modifier = Modifier.weight(1f)
                    ) { Text("本地 APK 升级") }
                }
            }

            is ManualUpdateUiState.UpdateAvailable -> {
                val release = updateState.release
                val sizeMb = if (release.apkSizeBytes > 0) {
                    String.format(Locale.CHINA, "%.1f MB", release.apkSizeBytes / (1024.0 * 1024.0))
                } else {
                    "未知大小"
                }
                Surface(
                    shape = AdminRowShape,
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "发现新版本：${release.tagName}（$sizeMb）",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Text(
                            text = release.releaseNotes,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 5,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        contentPadding = CompactButtonPadding,
                        onClick = { onDownloadManualUpdate(release) },
                        modifier = Modifier.weight(1f)
                    ) { Text("下载并安全校验") }
                    OutlinedButton(
                        contentPadding = CompactButtonPadding,
                        onClick = onResetManualUpdate
                    ) { Text("暂不升级") }
                }
            }

            is ManualUpdateUiState.Downloading -> {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "正在从官方受信源下载安装包 (${updateState.percent}%)…",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    LinearProgressIndicator(
                        progress = { updateState.percent / 100f },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            is ManualUpdateUiState.ReadyToInstall -> {
                Surface(
                    shape = AdminRowShape,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = JadePrimary, modifier = Modifier.size(18.dp))
                            Text(
                                text = "包名、防降级与同源数字签名校验通过",
                                style = MaterialTheme.typography.labelLarge,
                                color = JadePrimary
                            )
                        }
                        Text(
                            text = "待安装：v${updateState.versionName} (Code ${updateState.versionCode}) · SHA-256: ${updateState.sha256Prefix}…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        contentPadding = CompactButtonPadding,
                        onClick = { onInstallVerifiedUpdate(updateState.apkFile) },
                        modifier = Modifier.weight(1f)
                    ) { Text("立即手动安装（临时放行3分钟）") }
                    OutlinedButton(
                        contentPadding = CompactButtonPadding,
                        onClick = onResetManualUpdate
                    ) { Text("取消") }
                }
            }

            is ManualUpdateUiState.Error -> {
                Surface(
                    shape = AdminRowShape,
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = AlertRed, modifier = Modifier.size(18.dp))
                        Text(
                            text = updateState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = AlertRed,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        contentPadding = CompactButtonPadding,
                        onClick = onCheckManualUpdate,
                        modifier = Modifier.weight(1f)
                    ) { Text("重试检测") }
                    OutlinedButton(
                        contentPadding = CompactButtonPadding,
                        onClick = onPickLocalApk,
                        modifier = Modifier.weight(1f)
                    ) { Text("本地 APK 升级") }
                    TextButton(onClick = onResetManualUpdate) { Text("清除") }
                }
            }
        }
    }
}

@Composable
private fun LunarisOptimizationCard(
    hasBackup: Boolean,
    guardStatus: GuardStatusSnapshot,
    onApply: (LunarisOptimizationOptions) -> Unit,
    onRequestRestore: () -> Unit,
    onOpenRecentsSettings: () -> Unit,
    onCopyAdbCommand: () -> Unit
) {
    var options by remember { mutableStateOf(LunarisOptimizationOptions()) }
    var expanded by remember { mutableStateOf(false) }

    AdminSectionCard(
        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
        borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "LunarisAOSP 专属适老化优化",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
            StatusPill(
                text = if (hasBackup) "已应用并备份" else "已识别系统",
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.secondary
            )
        }
        Text(
            text = if (hasBackup) {
                "已自动备份原始系统参数，随时可重新应用或一键无损还原。"
            } else {
                "检测到 LunarisAOSP，可一键应用大字粗体、三键导航、防误触、微信保活与国内 Wi-Fi 204 修复（修改前自动备份）。"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer
        )

        CollapsibleRowHeader(
            title = if (expanded) "收起细项勾选" else "展开自定义优化细项（默认已选稳妥项）",
            expanded = expanded,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            onToggle = { expanded = !expanded }
        )

        if (expanded) {
            LunarisOptionCheckRow("全局系统大字 (1.3x) + 全局粗体", options.globalLargeBoldFont) {
                options = options.copy(globalLargeBoldFont = it)
            }
            LunarisOptionCheckRow("1 秒防手抖长按 + 2 分钟息屏 + 锁定竖屏 + 减弱动画", options.antiTremorAndTimeout) {
                options = options.copy(antiTremorAndTimeout = it)
            }
            LunarisOptionCheckRow("切换传统三键导航 + 返回键放右侧（防手势误触）", options.threeButtonNavigation) {
                options = options.copy(threeButtonNavigation = it)
            }
            LunarisOptionCheckRow("精简下拉快捷磁贴仅留手电筒（防误点飞行模式/勿扰）", options.minimalQuickSettingsTiles) {
                options = options.copy(minimalQuickSettingsTiles = it)
            }
            LunarisOptionCheckRow("微信 + 桌面 + 离线语音保活 + 解锁受限制设置", options.weChatAndLauncherKeepAlive) {
                options = options.copy(weChatAndLauncherKeepAlive = it)
            }
            LunarisOptionCheckRow("修复国内 Wi-Fi 叹号检测（切换国内 204 服务器）", options.fixChinaCaptivePortal) {
                options = options.copy(fixChinaCaptivePortal = it)
            }
            LunarisOptionCheckRow("汉化最近任务底部 Clear all 为「全部清除」（原生 FRRO 叠层）", options.localizeRecentsClearAll) {
                options = options.copy(localizeRecentsClearAll = it)
            }
            LunarisOptionCheckRow(
                "开启私人 DNS（谨慎：境外 DNS 在国内宽带可能触发断网，建议保持关闭）",
                options.privateDnsAdBlock
            ) {
                options = options.copy(privateDnsAdBlock = it)
            }
            if (guardStatus.isDeviceOwner) {
                LunarisOptionCheckRow("Device Owner 防失联锁（禁飞行模式/禁改流量/防重置）", options.dpcAntiLostLock) {
                    options = options.copy(dpcAntiLostLock = it)
                }
            }
            LunarisOptionCheckRow("静音非白名单应用推送与悬浮窗（保留微信/电话/短信）", options.silenceNonWhitelistNotifications) {
                options = options.copy(silenceNonWhitelistNotifications = it)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                contentPadding = CompactButtonPadding,
                onClick = { onApply(options) },
                modifier = Modifier.weight(1f)
            ) {
                Text(if (hasBackup) "重新应用优化" else "一键适老化优化")
            }
            if (hasBackup) {
                OutlinedButton(
                    contentPadding = CompactButtonPadding,
                    onClick = onRequestRestore
                ) { Text("一键还原", color = AlertRed) }
            }
        }

        OutlinedButton(
            contentPadding = CompactButtonPadding,
            onClick = onOpenRecentsSettings,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                "打开系统最近任务设置（关闭「截屏 / Lens」）",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (!guardStatus.isRootAvailable && !guardStatus.isDeviceOwner) {
            OutlinedButton(
                contentPadding = CompactButtonPadding,
                onClick = onCopyAdbCommand,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("免 Root？复制电脑端 ADB 一键优化命令")
            }
        }
    }
}

@Composable
private fun MobileDataGuardCard(
    keepMobileDataOff: Boolean,
    guardStatus: GuardStatusSnapshot,
    onToggleKeepMobileDataOff: (Boolean) -> Unit
) {
    AdminSectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "防跑流量保护（移动数据管控）",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            )
            StatusPill(
                text = if (keepMobileDataOff) "已锁定关闭" else "未限制",
                containerColor = if (keepMobileDataOff) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                contentColor = if (keepMobileDataOff) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
        SwitchRow(
            title = "默认始终关闭移动数据（换卡仍生效）",
            subtitle = "默认开启：即使未插卡也会预先开启，重新插卡、换卡或重启后自动保持断流防偷跑话费（正常打电话与发短信不受影响）。",
            checked = keepMobileDataOff,
            onCheckedChange = onToggleKeepMobileDataOff
        )
        val capabilityNote = when {
            guardStatus.isRootAvailable && guardStatus.isDeviceOwner ->
                "当前已具备 Root + DPC 双重锁死：立即关闭数据开关、禁止后台常连并锁死系统流量设置。"
            guardStatus.isRootAvailable ->
                "当前已具备 Root 权限：立即关闭数据开关并在重启/返回桌面时自动维持关闭。"
            guardStatus.isDeviceOwner ->
                "当前已具备 DPC 权限：开启后将锁定系统移动网络开关防误开（请先在系统设置中关闭一次移动数据）。"
            else ->
                "提示：开启 Root 或激活 Device Owner 后可自动强制关闭并防误开。"
        }
        Text(
            text = capabilityNote,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun MaintenanceModeCard(
    maintenanceRemainingSec: Long,
    onEnterMaintenance: (Int) -> Unit,
    onExitMaintenance: () -> Unit
) {
    AdminSectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("子女限时维护模式", style = MaterialTheme.typography.titleMedium)
            if (maintenanceRemainingSec > 0L) {
                val m = maintenanceRemainingSec / 60
                val s = maintenanceRemainingSec % 60
                StatusPill(
                    text = String.format(Locale.CHINA, "剩余 %02d:%02d", m, s),
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = AlertRed
                )
            }
        }
        if (maintenanceRemainingSec > 0L) {
            Text(
                text = "当前临时放行安装权限，倒计时结束（或重启后）自动恢复重锁。",
                style = MaterialTheme.typography.bodySmall,
                color = AlertRed
            )
            Button(
                contentPadding = CompactButtonPadding,
                onClick = onExitMaintenance,
                colors = ButtonDefaults.buttonColors(containerColor = AlertRed),
                modifier = Modifier.fillMaxWidth()
            ) { Text("立即结束维护并重锁") }
        } else {
            Text(
                text = "升级微信或安装软件时临时放行无障碍拦截、DPC 锁与 Root 冻结，到期自动重锁。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(5, 10, 20).forEach { mins ->
                    OutlinedButton(
                        contentPadding = CompactButtonPadding,
                        onClick = { onEnterMaintenance(mins) },
                        modifier = Modifier.weight(1f)
                    ) { Text("${mins} 分钟") }
                }
            }
        }
    }
}

@Composable
private fun L2DpcCard(
    isDeviceOwner: Boolean,
    dpcHiddenPackages: Set<String>,
    installedPkgSet: Set<String>,
    sortedRiskApps: List<ProtectedPackages.RiskAppCandidate>,
    onCopyAdbActivate: () -> Unit,
    onApplyDpcLockdown: () -> Unit,
    onToggleDpcHideRiskApp: (String, Boolean) -> Unit,
    onRequestClearDpc: () -> Unit
) {
    var expandRiskApps by remember { mutableStateOf(false) }
    val actionableApps = remember(sortedRiskApps, installedPkgSet, dpcHiddenPackages) {
        sortedRiskApps.filter { it.packageName in installedPkgSet || it.packageName in dpcHiddenPackages }
    }

    AdminSectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("L2 Device Owner 底层防安装锁", style = MaterialTheme.typography.titleMedium)
            StatusPill(
                text = if (isDeviceOwner) "已激活" else "未激活",
                containerColor = if (isDeviceOwner) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                contentColor = if (isDeviceOwner) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (!isDeviceOwner) {
            Text(
                "连接电脑执行一次性 ADB 激活命令，即可从系统底层锁死侧载安装与防误删。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                contentPadding = CompactButtonPadding,
                onClick = onCopyAdbActivate,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("复制 ADB 激活命令")
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    contentPadding = CompactButtonPadding,
                    onClick = onApplyDpcLockdown,
                    modifier = Modifier.weight(1f)
                ) { Text("刷新底层防安装锁") }
                OutlinedButton(
                    contentPadding = CompactButtonPadding,
                    onClick = onRequestClearDpc
                ) { Text("解除 DPC", color = AlertRed) }
            }
            if (actionableApps.isNotEmpty()) {
                CollapsibleRowHeader(
                    title = "高危商店/快应用隐藏管理（已隐藏 ${dpcHiddenPackages.size} / 检测到 ${actionableApps.size}）",
                    expanded = expandRiskApps,
                    onToggle = { expandRiskApps = !expandRiskApps }
                )
                if (expandRiskApps) {
                    actionableApps.forEach { candidate ->
                        val isHidden = candidate.packageName in dpcHiddenPackages
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text("${candidate.label} (${candidate.category})", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    if (isHidden) "已隐藏 · ${candidate.packageName}" else candidate.packageName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isHidden) JadePrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            OutlinedButton(
                                contentPadding = CompactButtonPadding,
                                onClick = { onToggleDpcHideRiskApp(candidate.packageName, !isHidden) }
                            ) { Text(if (isHidden) "恢复" else "隐藏") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun L3RootCard(
    guardStatus: GuardStatusSnapshot,
    rootAutoHealEnabled: Boolean,
    initialDnsHost: String,
    rootFrozenPackages: Set<String>,
    sortedRiskApps: List<ProtectedPackages.RiskAppCandidate>,
    onProbeRoot: () -> Unit,
    onApplyRootKeepAlive: () -> Unit,
    onToggleRootAutoHeal: (Boolean) -> Unit,
    onToggleRootPrivateDns: (Boolean, String) -> Unit,
    onToggleRootFreezePkg: (String, Boolean) -> Unit
) {
    var dnsInput by remember(initialDnsHost) { mutableStateOf(initialDnsHost) }
    var expandFreezeList by remember { mutableStateOf(false) }

    AdminSectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "L3 Root 超级防护（KernelSU / Magisk）",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            )
            StatusPill(
                text = when {
                    guardStatus.isRootAvailable -> "已授权"
                    guardStatus.rootProbed -> "未授权"
                    else -> "未检测"
                },
                containerColor = if (guardStatus.isRootAvailable) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                contentColor = if (guardStatus.isRootAvailable) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (!guardStatus.isRootAvailable) {
            Text(
                "已 Root 设备可解锁：一键防杀保活无障碍/通知/默认桌面、静默冻结广告源与系统私人 DNS。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                contentPadding = CompactButtonPadding,
                onClick = onProbeRoot,
                modifier = Modifier.fillMaxWidth()
            ) { Text("检测并申请 Root (su) 权限") }
        } else {
            SwitchRow(
                title = "Root 自动守护与掉权自愈",
                subtitle = "重启、升级或系统杀后台导致无障碍/通知权/默认桌面/电话权限/电池白名单掉落时，自动静默修复（维护期自动暂停）",
                checked = rootAutoHealEnabled,
                onCheckedChange = onToggleRootAutoHeal
            )
            Button(
                contentPadding = CompactButtonPadding,
                onClick = onApplyRootKeepAlive,
                modifier = Modifier.fillMaxWidth()
            ) { Text("立即执行一次 Root 全面防杀保活") }

            OutlinedTextField(
                value = dnsInput,
                onValueChange = { dnsInput = it },
                label = { Text("私人 DNS 主机名（国内稳连推荐 dns.alidns.com）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp), onClick = { dnsInput = "dns.alidns.com" }) {
                    Text("阿里DNS")
                }
                TextButton(contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp), onClick = { dnsInput = "dot.pub" }) {
                    Text("腾讯DNS")
                }
                TextButton(contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp), onClick = { dnsInput = "dns.adguard-dns.com" }) {
                    Text("AdGuard")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    contentPadding = CompactButtonPadding,
                    onClick = { onToggleRootPrivateDns(true, dnsInput) },
                    modifier = Modifier.weight(1f)
                ) { Text("应用私人 DNS") }
                OutlinedButton(
                    contentPadding = CompactButtonPadding,
                    onClick = { onToggleRootPrivateDns(false, dnsInput) },
                    modifier = Modifier.weight(1f)
                ) { Text("恢复默认 DNS") }
            }

            CollapsibleRowHeader(
                title = "高危广告源静默冻结列表（已冻 ${rootFrozenPackages.size} / 共 ${sortedRiskApps.size} 项）",
                expanded = expandFreezeList,
                onToggle = { expandFreezeList = !expandFreezeList }
            )
            if (expandFreezeList) {
                sortedRiskApps.forEach { candidate ->
                    val isFrozen = candidate.packageName in rootFrozenPackages
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(candidate.label, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                if (isFrozen) "已静默冻结 · ${candidate.packageName}" else candidate.packageName,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isFrozen) JadePrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            contentPadding = CompactButtonPadding,
                            onClick = { onToggleRootFreezePkg(candidate.packageName, !isFrozen) }
                        ) { Text(if (isFrozen) "恢复" else "冻结") }
                    }
                }
            }
        }
    }
}

@Composable
private fun RomHealthCard(
    brand: RomBrand,
    guardStatus: GuardStatusSnapshot,
    perms: PermissionCheckSnapshot,
    onRequestPhonePermissions: () -> Unit
) {
    val context = LocalContext.current
    var showTips by remember { mutableStateOf(false) }

    AdminSectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "机型权限体检：${brand.displayName}",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            )
            StatusPill(
                text = if (perms.allPhoneGranted && guardStatus.isDefaultHome && guardStatus.accessibilityEnabled) "核心就绪" else "待补全",
                containerColor = if (perms.allPhoneGranted && guardStatus.isDefaultHome && guardStatus.accessibilityEnabled) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.errorContainer
                },
                contentColor = if (perms.allPhoneGranted && guardStatus.isDefaultHome && guardStatus.accessibilityEnabled) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    AlertRed
                }
            )
        }

        // Compact 2-column permission & shortcut grid
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HealthTileButton(
                title = "电话与来电权限",
                status = if (perms.allPhoneGranted) "已授予" else "点此申请",
                ok = perms.allPhoneGranted,
                onClick = onRequestPhonePermissions,
                modifier = Modifier.weight(1f)
            )
            HealthTileButton(
                title = "默认主屏幕",
                status = if (guardStatus.isDefaultHome) "已设为清享" else "去设置",
                ok = guardStatus.isDefaultHome,
                onClick = { RomHelper.openDefaultHomeSettings(context) },
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HealthTileButton(
                title = "无障碍服务",
                status = when {
                    guardStatus.accessibilityEnabled -> "运行中"
                    guardStatus.isAccessibilityZombie -> "已掉线"
                    else -> "去开启"
                },
                ok = guardStatus.accessibilityEnabled,
                onClick = { RomHelper.openAccessibilitySettings(context) },
                modifier = Modifier.weight(1f)
            )
            HealthTileButton(
                title = "微信来电通知权",
                status = if (guardStatus.notificationListenerEnabled) "已开启" else "去开启",
                ok = guardStatus.notificationListenerEnabled,
                onClick = { RomHelper.openNotificationListenerSettings(context) },
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HealthTileButton(
                title = "电池白名单",
                status = if (perms.ignoringBatteryOpt) "已加入" else "去加入",
                ok = perms.ignoringBatteryOpt,
                onClick = { RomHelper.openBatteryOptimizationSettings(context) },
                modifier = Modifier.weight(1f)
            )
            HealthTileButton(
                title = "受限制设置 / 自启动",
                status = "应用详情",
                ok = true,
                onClick = { RomHelper.openAppDetailsSettings(context) },
                modifier = Modifier.weight(1f)
            )
        }
        OutlinedButton(
            contentPadding = CompactButtonPadding,
            onClick = { RomHelper.openVendorAutoStartSettings(context) },
            modifier = Modifier.fillMaxWidth()
        ) { Text("打开系统自启动与后台防杀（${brand.displayName}）") }

        CollapsibleRowHeader(
            title = "查看 ${brand.displayName} 防杀保活指引 (${brand.keepAliveTips.size} 条)",
            expanded = showTips,
            onToggle = { showTips = !showTips }
        )
        if (showTips) {
            brand.keepAliveTips.forEach { tip ->
                Text("• $tip", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun HealthTileButton(
    title: String,
    status: String,
    ok: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (ok) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
            } else {
                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
            }
        ),
        border = BorderStroke(
            1.dp,
            if (ok) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
            else AlertRed.copy(alpha = 0.45f)
        ),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = status,
                style = MaterialTheme.typography.bodySmall,
                color = if (ok) JadePrimary else AlertRed,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun LunarisOptionCheckRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AdminRowShape)
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AdminRowShape)
            .alpha(if (enabled) 1f else 0.45f)
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, enabled = enabled, onCheckedChange = onCheckedChange)
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText("qingxiang_copy", text))
}
