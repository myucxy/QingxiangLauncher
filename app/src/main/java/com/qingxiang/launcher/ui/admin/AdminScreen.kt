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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.qingxiang.launcher.core.guard.GuardStatusSnapshot
import com.qingxiang.launcher.core.guard.dpc.DpcPolicyController
import com.qingxiang.launcher.core.guard.root.ProtectedPackages
import com.qingxiang.launcher.core.guard.rules.GuardRuleEngine
import com.qingxiang.launcher.core.rom.LunarisOptimizationOptions
import com.qingxiang.launcher.core.rom.RomBrand
import com.qingxiang.launcher.core.rom.RomHelper
import com.qingxiang.launcher.core.tts.TtsEngineStatus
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
import com.qingxiang.launcher.ui.theme.AlertRed
import com.qingxiang.launcher.ui.theme.JadePrimary
import com.qingxiang.launcher.ui.theme.QingxiangTheme
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminScreen(
    settings: LauncherSettings,
    contacts: List<FamilyContactEntity>,
    pinnedApps: List<WhitelistAppEntity>,
    installedApps: List<InstalledAppInfo>,
    blockLogs: List<BlockLogEntity>,
    guardStatus: GuardStatusSnapshot,
    maintenanceRemainingSec: Long,
    ttsEngineStatus: TtsEngineStatus,
    onCreateCameraUri: () -> Pair<Uri, File>,
    onBackToHome: () -> Unit,
    onRefreshInstalledApps: () -> Unit,
    onRefreshGuardStatus: (probeRoot: Boolean) -> Unit,
    onSaveContact: (FamilyContactEntity, Uri?) -> Unit,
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
    onToggleAccessibilityGuard: (installer: Boolean?, download: Boolean?, ads: Boolean?) -> Unit,
    onEnterMaintenance: (Int) -> Unit,
    onExitMaintenance: () -> Unit,
    onApplyDpcLockdown: () -> Unit,
    onToggleDpcHideRiskApp: (String, Boolean) -> Unit,
    onClearDpcOwner: () -> Unit,
    onApplyRootKeepAlive: () -> Unit,
    onToggleRootFreezePkg: (String, Boolean) -> Unit,
    onToggleRootPrivateDns: (Boolean, String) -> Unit,
    onApplyLunarisOptimization: (LunarisOptimizationOptions) -> Unit,
    onRestoreLunarisSettings: () -> Unit,
    onRequestPhonePermissions: () -> Unit,
    onClearBlockLogs: () -> Unit,
    onSaveCustomRulesJson: (wechatJson: String, guardJson: String) -> Unit,
    onChangePin: (currentPin: String, newPin: String, onResult: (Boolean) -> Unit) -> Unit,
    onExportBackupJson: ((String) -> Unit) -> Unit,
    onImportBackupJson: (String) -> Unit,
    onShowMessage: (String) -> Unit
) {
    // Keep Guardian Admin Console at readable 1.0x scale so dialogs never overflow even when Home is HUGE
    QingxiangTheme(themeMode = settings.themeMode, fontScale = FontScaleLevel.LARGE) {
        var selectedTab by remember { mutableIntStateOf(0) }
        var editingContact by remember { mutableStateOf<FamilyContactEntity?>(null) }
        var deletingContact by remember { mutableStateOf<FamilyContactEntity?>(null) }
        var isAddingContact by remember { mutableStateOf(false) }

        LaunchedEffect(Unit) {
            onRefreshGuardStatus(false)
            onRefreshInstalledApps()
        }

        val tabs = listOf("亲友", "白名单", "语音显示", "防护体检")

        Scaffold(
            modifier = Modifier.statusBarsPadding(),
            topBar = {
                TopAppBar(
                    title = { Text("子女管理后台", style = MaterialTheme.typography.titleLarge) },
                    navigationIcon = {
                        IconButton(onClick = onBackToHome) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回桌面")
                        }
                    },
                    actions = {
                        IconButton(onClick = {
                            onRefreshGuardStatus(false)
                            onRefreshInstalledApps()
                            onShowMessage("已刷新权限与应用状态")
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
                        contentColor = Color.White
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
                            text = { Text(title, maxLines = 1) }
                        )
                    }
                }

                when (selectedTab) {
                    0 -> ContactsAdminTab(
                        contacts = contacts,
                        onEdit = { editingContact = it },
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
                        ttsEngineStatus = ttsEngineStatus,
                        onUpdateUiSettings = onUpdateUiSettings,
                        onUpdateTtsSettings = onUpdateTtsSettings,
                        onTestTts = onTestTts
                    )

                    3 -> GuardAndHealthTab(
                        settings = settings,
                        installedApps = installedApps,
                        guardStatus = guardStatus,
                        maintenanceRemainingSec = maintenanceRemainingSec,
                        blockLogs = blockLogs,
                        onProbeRoot = { onRefreshGuardStatus(true) },
                        onToggleAccessibilityGuard = onToggleAccessibilityGuard,
                        onEnterMaintenance = onEnterMaintenance,
                        onExitMaintenance = onExitMaintenance,
                        onApplyDpcLockdown = onApplyDpcLockdown,
                        onToggleDpcHideRiskApp = onToggleDpcHideRiskApp,
                        onClearDpcOwner = onClearDpcOwner,
                        onApplyRootKeepAlive = onApplyRootKeepAlive,
                        onToggleRootFreezePkg = onToggleRootFreezePkg,
                        onToggleRootPrivateDns = onToggleRootPrivateDns,
                        onApplyLunarisOptimization = onApplyLunarisOptimization,
                        onRestoreLunarisSettings = onRestoreLunarisSettings,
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
            AlertDialog(
                onDismissRequest = { deletingContact = null },
                title = { Text("确认删除亲友卡片？") },
                text = { Text("将从老人桌面移除【${target.displayName}】卡片及其本地头像。") },
                confirmButton = {
                    Button(
                        colors = ButtonDefaults.buttonColors(containerColor = AlertRed),
                        onClick = {
                            onDeleteContact(target)
                            deletingContact = null
                        }
                    ) { Text("确认删除") }
                },
                dismissButton = {
                    OutlinedButton(onClick = { deletingContact = null }) { Text("取消") }
                }
            )
        }
    }
}

@Composable
private fun ContactsAdminTab(
    contacts: List<FamilyContactEntity>,
    onEdit: (FamilyContactEntity) -> Unit,
    onRequestDelete: (FamilyContactEntity) -> Unit,
    onMove: (Int, Int) -> Unit
) {
    if (contacts.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(
                text = "点击右下角 + 添加亲友，可从相册或拍照设置大头像并自由修改桌面显示名称。",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        itemsIndexed(contacts, key = { _, item -> item.id }) { index, contact ->
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ContactAvatarView(
                        displayName = contact.displayName,
                        avatarPath = contact.avatarPath,
                        bgColor = Color(contact.avatarBgColor),
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(14.dp))
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(contact.displayName, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "微信名: ${contact.wechatSearchName.ifBlank { "未填" }} · 主动作: ${contact.defaultAction.label}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (contact.phoneNumber.isNotBlank()) {
                            Text(
                                "电话: ${contact.phoneNumber}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Row {
                            IconButton(
                                onClick = { if (index > 0) onMove(index, index - 1) },
                                enabled = index > 0
                            ) { Icon(Icons.Default.ArrowUpward, contentDescription = "上移") }
                            IconButton(
                                onClick = { if (index < contacts.lastIndex) onMove(index, index + 1) },
                                enabled = index < contacts.lastIndex
                            ) { Icon(Icons.Default.ArrowDownward, contentDescription = "下移") }
                        }
                        Row {
                            IconButton(onClick = { onEdit(contact) }) {
                                Icon(Icons.Default.Edit, contentDescription = "编辑")
                            }
                            IconButton(onClick = { onRequestDelete(contact) }) {
                                Icon(Icons.Default.Delete, contentDescription = "删除", tint = AlertRed)
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(72.dp)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ContactEditorDialog(
    initial: FamilyContactEntity?,
    onCreateCameraUri: () -> Pair<Uri, File>,
    onDismiss: () -> Unit,
    onConfirm: (FamilyContactEntity, Uri?) -> Unit
) {
    var displayName by remember { mutableStateOf(initial?.displayName ?: "") }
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

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "添加亲友卡片" else "修改亲友信息") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ContactAvatarView(
                        displayName = displayName.ifBlank { "亲友" },
                        avatarPath = existingAvatarPath,
                        previewModel = pickedAvatarUri,
                        bgColor = Color(selectedColor),
                        modifier = Modifier
                            .size(70.dp)
                            .clip(RoundedCornerShape(14.dp))
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                onClick = {
                                    photoPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                            ) {
                                Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("相册")
                            }
                            OutlinedButton(
                                onClick = {
                                    val (uri, _) = onCreateCameraUri()
                                    pendingCameraUri = uri
                                    cameraLauncher.launch(uri)
                                }
                            ) {
                                Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("拍照")
                            }
                        }
                        if (existingAvatarPath != null || pickedAvatarUri != null) {
                            TextButton(onClick = {
                                existingAvatarPath = null
                                pickedAvatarUri = null
                            }) { Text("清除照片，改用文字头像") }
                        }
                    }
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AVATAR_COLOR_PALETTE.forEach { argb ->
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(
                                    width = if (selectedColor == argb) 3.dp else 0.dp,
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
                    label = { Text("桌面显示名称（如：大儿子）*") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = wechatName,
                    onValueChange = { wechatName = it },
                    label = { Text("微信备注名/昵称（自动拨微信用）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = wechatBackup,
                    onValueChange = { wechatBackup = it },
                    label = { Text("备选微信名称（防改备注失效，可选）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = phoneNumber,
                    onValueChange = { phoneNumber = it },
                    label = { Text("手机号码（直拨与来电播报用）") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("主按钮默认动作：", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    CallActionType.entries.forEach { action ->
                        FilterChip(
                            selected = defaultAction == action,
                            onClick = { defaultAction = action },
                            label = { Text(action.label) }
                        )
                    }
                }

                Text("副按钮动作（双按钮模式显示）：", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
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

                validationError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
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
                    val resolvedWeChat = if (
                        (defaultAction == CallActionType.WECHAT_VIDEO || defaultAction == CallActionType.WECHAT_VOICE) &&
                        wechatName.isBlank()
                    ) {
                        trimmedDisplay
                    } else {
                        wechatName.trim()
                    }
                    val entity = (initial ?: FamilyContactEntity(displayName = trimmedDisplay)).copy(
                        displayName = trimmedDisplay,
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
            ) { Text("保存") }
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

    val filtered = remember(installedApps, searchQuery) {
        val q = searchQuery.trim()
        if (q.isBlank()) installedApps
        else installedApps.filter {
            it.label.contains(q, ignoreCase = true) || it.packageName.contains(q, ignoreCase = true)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            label = { Text("搜索已安装应用（仅勾选的会显示在桌面）") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        )
        Text(
            text = "已固定显示 ${pinnedApps.size} 个应用（其余应用已对老人完全隐藏）",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
        )
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(filtered, key = { it.packageName }) { appInfo ->
                val pinnedEntity = pinnedMap[appInfo.packageName]
                val isPinned = pinnedEntity != null
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onTogglePin(appInfo, !isPinned) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = isPinned,
                            onCheckedChange = { checked -> onTogglePin(appInfo, checked) }
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = pinnedEntity?.displayLabel ?: appInfo.label,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = appInfo.packageName,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (pinnedEntity != null) {
                            IconButton(onClick = { renamingApp = pinnedEntity }) {
                                Icon(Icons.Default.Edit, contentDescription = "修改显示名称")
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
    ttsEngineStatus: TtsEngineStatus,
    onUpdateUiSettings: (
        FontScaleLevel?,
        ThemeMode?,
        CardInteractionMode?,
        ClockFormatMode?,
        HomeSectionOrder?,
        HomeScrollDirection?
    ) -> Unit,
    onUpdateTtsSettings: ((TtsSettings) -> TtsSettings) -> Unit,
    onTestTts: (String) -> Unit
) {
    val context = LocalContext.current
    val tts = settings.tts
    var sliderRate by remember(tts.speechRate) { mutableFloatStateOf(tts.speechRate) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("桌面显示与布局设置", style = MaterialTheme.typography.titleLarge)
                Text("字体大小", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FontScaleLevel.entries.forEach { level ->
                        FilterChip(
                            selected = settings.fontScale == level,
                            onClick = { onUpdateUiSettings(level, null, null, null, null, null) },
                            label = { Text(level.label) }
                        )
                    }
                }
                Text("高对比度配色", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = { onUpdateUiSettings(null, mode, null, null, null, null) },
                            label = { Text(mode.label) }
                        )
                    }
                }
                Text("时间显示格式", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ClockFormatMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.clockFormatMode == mode,
                            onClick = { onUpdateUiSettings(null, null, null, mode, null, null) },
                            label = { Text(mode.label) }
                        )
                    }
                }
                Text("桌面滑动方式", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HomeScrollDirection.entries.forEach { dir ->
                        FilterChip(
                            selected = settings.homeScrollDirection == dir,
                            onClick = { onUpdateUiSettings(null, null, null, null, null, dir) },
                            label = { Text(dir.label) }
                        )
                    }
                }
                Text("栏目显示顺序（无亲友时自动隐藏亲友栏）", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HomeSectionOrder.entries.forEach { order ->
                        FilterChip(
                            selected = settings.homeSectionOrder == order,
                            onClick = { onUpdateUiSettings(null, null, null, null, order, null) },
                            label = { Text(order.label) }
                        )
                    }
                }
                Text("亲友卡片点击模式", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                CardInteractionMode.entries.forEach { mode ->
                    FilterChip(
                        selected = settings.cardInteractionMode == mode,
                        onClick = { onUpdateUiSettings(null, null, mode, null, null, null) },
                        label = { Text(mode.label) }
                    )
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("语音播报与来电提醒设置", style = MaterialTheme.typography.titleLarge)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "引擎状态：${ttsEngineStatus.label}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (ttsEngineStatus == TtsEngineStatus.READY) JadePrimary else AlertRed,
                        modifier = Modifier.weight(1f)
                    )
                    if (ttsEngineStatus != TtsEngineStatus.READY) {
                        TextButton(onClick = { RomHelper.openTtsSettings(context) }) { Text("去系统设置") }
                    }
                }

                if (ttsEngineStatus != TtsEngineStatus.READY) {
                    Text(
                        text = "提示：LunarisAOSP 等类原生系统自带 Google 语音引擎在国内离线可能无声，建议安装离线中文 TTS（如讯飞语记 / MultiTTS / Sherpa-ONNX）后点右侧切换首选引擎。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = AlertRed
                    )
                }

                SwitchRow(
                    title = "语音播报总开关",
                    subtitle = "关闭后所有点击与来电播报均静音",
                    checked = tts.masterEnabled
                ) { enabled ->
                    onUpdateTtsSettings { it.copy(masterEnabled = enabled) }
                }
                HorizontalDivider()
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
                    subtitle = "响铃时循环播报来电亲友称呼，接通即停",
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
                    subtitle = "自动识别微信来电并播报自定义亲友称呼",
                    checked = tts.speakWeChatIncoming,
                    enabled = tts.masterEnabled
                ) { v -> onUpdateTtsSettings { it.copy(speakWeChatIncoming = v) } }
                SwitchRow(
                    title = "夜间来电播报免打扰",
                    subtitle = String.format(
                        Locale.CHINA,
                        "当前时段：%02d:00 - %02d:00 静音，避免夜间吓到老人",
                        tts.nightDndStartHour,
                        tts.nightDndEndHour
                    ),
                    checked = tts.nightDndEnabled,
                    enabled = tts.masterEnabled
                ) { v -> onUpdateTtsSettings { it.copy(nightDndEnabled = v) } }

                if (tts.nightDndEnabled && tts.masterEnabled) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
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

                Text(
                    text = String.format(Locale.CHINA, "播报语速：%.1fx", sliderRate),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold
                )
                Slider(
                    value = sliderRate,
                    onValueChange = { sliderRate = it },
                    onValueChangeFinished = {
                        onUpdateTtsSettings { it.copy(speechRate = sliderRate) }
                    },
                    valueRange = 0.6f..1.4f,
                    steps = 7
                )

                Button(
                    onClick = { onTestTts("您好，清享桌面语音播报正常，大儿子打来微信视频了。") },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("试听当前语音播报效果") }
            }
        }
    }
}

@Composable
private fun HourStepper(
    label: String,
    hour: Int,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(String.format(Locale.CHINA, "%s %02d:00", label, hour), style = MaterialTheme.typography.bodyMedium)
        Row {
            TextButton(onClick = { onChange((hour + 23) % 24) }) { Text("-") }
            TextButton(onClick = { onChange((hour + 1) % 24) }) { Text("+") }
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
    onProbeRoot: () -> Unit,
    onToggleAccessibilityGuard: (installer: Boolean?, download: Boolean?, ads: Boolean?) -> Unit,
    onEnterMaintenance: (Int) -> Unit,
    onExitMaintenance: () -> Unit,
    onApplyDpcLockdown: () -> Unit,
    onToggleDpcHideRiskApp: (String, Boolean) -> Unit,
    onClearDpcOwner: () -> Unit,
    onApplyRootKeepAlive: () -> Unit,
    onToggleRootFreezePkg: (String, Boolean) -> Unit,
    onToggleRootPrivateDns: (Boolean, String) -> Unit,
    onApplyLunarisOptimization: (LunarisOptimizationOptions) -> Unit,
    onRestoreLunarisSettings: () -> Unit,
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
    var dnsInput by remember(guard.rootPrivateDnsHost) { mutableStateOf(guard.rootPrivateDnsHost) }
    var lunarisOptions by remember { mutableStateOf(LunarisOptimizationOptions()) }
    var confirmRestoreLunaris by remember { mutableStateOf(false) }

    val installedPkgSet = remember(installedApps) { installedApps.map { it.packageName }.toSet() }
    // Show ALL risk packages (sorted so installed or already-hidden/frozen packages appear first)
    val sortedRiskApps = remember(installedPkgSet, guard.dpcHiddenPackages, guard.rootFrozenPackages) {
        ProtectedPackages.COMMON_AD_RISK_PACKAGES.sortedByDescending { c ->
            (c.packageName in installedPkgSet) ||
                (c.packageName in guard.dpcHiddenPackages) ||
                (c.packageName in guard.rootFrozenPackages)
        }
    }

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
                if (content.isNotBlank()) {
                    pendingImportJson = content
                }
            }.onFailure { onShowMessage("读取文件失败: ${it.message}") }
        }
    }

    val hasCallPhone = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
    val hasPhoneState = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
    val hasCallLog = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED
    val hasContacts = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "当前最高防护等级：${guardStatus.highestTier.label}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                val a11yText = when {
                    guardStatus.accessibilityEnabled -> "运行中"
                    guardStatus.isAccessibilityZombie -> "服务已掉线(需重开)"
                    else -> "未开启"
                }
                Text(
                    text = "无障碍: $a11yText · Device Owner: ${if (guardStatus.isDeviceOwner) "已激活" else "未激活"} · " +
                        "Root: ${when {
                            guardStatus.isRootAvailable -> "已获取"
                            guardStatus.rootProbed -> "未授权"
                            else -> "未检测"
                        }}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }

        if (guardStatus.isAccessibilityZombie) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("检测到无障碍服务已掉线（系统杀后台故障态）", color = AlertRed, fontWeight = FontWeight.Bold)
                    Text(
                        "请前往无障碍设置先关闭再重新开启【清享桌面】，并在下方开启自启动与电池白名单。",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Button(onClick = { RomHelper.openAccessibilitySettings(context) }) { Text("立即去重新开启无障碍") }
                }
            }
        }

        // Exclusive LunarisAOSP Auto-Optimization Card (ONLY shown when LunarisAOSP is detected)
        if (isLunarisAosp) {
            val hasLunarisBackup = guard.lunarisBackupJson.isNotBlank()
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "LunarisAOSP 专属适老化一键优化",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (hasLunarisBackup) {
                            "已应用适老化优化并备份原始系统参数，随时可一键还原。"
                        } else {
                            "已检测到 LunarisAOSP，勾选需要自动应用的老人友好系统优化（修改前自动备份原配置）："
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    LunarisOptionCheckRow("全局系统大字 (1.3x) + 全局粗体", lunarisOptions.globalLargeBoldFont) {
                        lunarisOptions = lunarisOptions.copy(globalLargeBoldFont = it)
                    }
                    LunarisOptionCheckRow("1 秒防手抖长按 + 2 分钟息屏 + 锁定竖屏 + 减弱动画", lunarisOptions.antiTremorAndTimeout) {
                        lunarisOptions = lunarisOptions.copy(antiTremorAndTimeout = it)
                    }
                    LunarisOptionCheckRow("自动切换为传统三键导航（防手势误触）", lunarisOptions.threeButtonNavigation) {
                        lunarisOptions = lunarisOptions.copy(threeButtonNavigation = it)
                    }
                    LunarisOptionCheckRow("精简下拉快捷磁贴仅留手电筒（防误点飞行模式/勿扰）", lunarisOptions.minimalQuickSettingsTiles) {
                        lunarisOptions = lunarisOptions.copy(minimalQuickSettingsTiles = it)
                    }
                    LunarisOptionCheckRow("微信 + 桌面防休眠保活 + 解锁受限制设置 + 关勿扰开震动", lunarisOptions.weChatAndLauncherKeepAlive) {
                        lunarisOptions = lunarisOptions.copy(weChatAndLauncherKeepAlive = it)
                    }
                    LunarisOptionCheckRow("修复国内 Wi-Fi 叹号检测（切换国内 204 连通性服务器）", lunarisOptions.fixChinaCaptivePortal) {
                        lunarisOptions = lunarisOptions.copy(fixChinaCaptivePortal = it)
                    }
                    LunarisOptionCheckRow(
                        "开启私人 DNS（谨慎：境外去广告 DNS 在国内宽带可能触发 Wi-Fi 断网，建议用阿里 DNS 或保持关闭）",
                        lunarisOptions.privateDnsAdBlock
                    ) {
                        lunarisOptions = lunarisOptions.copy(privateDnsAdBlock = it)
                    }
                    if (guardStatus.isDeviceOwner) {
                        LunarisOptionCheckRow("Device Owner 防失联锁（禁飞行模式/禁改流量/防重置）", lunarisOptions.dpcAntiLostLock) {
                            lunarisOptions = lunarisOptions.copy(dpcAntiLostLock = it)
                        }
                    }
                    LunarisOptionCheckRow("静音非白名单应用推送与悬浮窗（保留微信/电话/短信）", lunarisOptions.silenceNonWhitelistNotifications) {
                        lunarisOptions = lunarisOptions.copy(silenceNonWhitelistNotifications = it)
                    }

                    Button(
                        onClick = { onApplyLunarisOptimization(lunarisOptions) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (hasLunarisBackup) "重新应用 LunarisAOSP 适老化优化" else "一键应用 LunarisAOSP 适老化优化")
                    }

                    if (!guardStatus.isRootAvailable && !guardStatus.isDeviceOwner) {
                        OutlinedButton(
                            onClick = {
                                copyToClipboard(context, ".\\scripts\\optimize-lunaris-senior.ps1")
                                onShowMessage("已复制免 Root ADB 一键脚本命令，连接电脑在项目目录运行即可")
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("免 Root？复制电脑端 ADB 一键优化脚本命令")
                        }
                    }

                    if (hasLunarisBackup) {
                        OutlinedButton(
                            onClick = { confirmRestoreLunaris = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("一键还原 LunarisAOSP 原始系统设置", color = AlertRed)
                        }
                    }
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("子女限时维护模式（升级微信 / 安装软件用）", style = MaterialTheme.typography.titleMedium)
                if (maintenanceRemainingSec > 0L) {
                    val m = maintenanceRemainingSec / 60
                    val s = maintenanceRemainingSec % 60
                    Text(
                        text = String.format(Locale.CHINA, "维护模式进行中，剩余 %02d:%02d 后自动重锁", m, s),
                        color = AlertRed,
                        fontWeight = FontWeight.Bold
                    )
                    Button(
                        onClick = onExitMaintenance,
                        colors = ButtonDefaults.buttonColors(containerColor = AlertRed),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("立即结束维护并重锁安装权限") }
                } else {
                    Text(
                        "开启后临时放开无障碍拦截、Device Owner 安装锁及 Root 冻结包，到期（含重启）自动恢复锁死。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(5, 10, 20).forEach { mins ->
                            OutlinedButton(
                                onClick = { onEnterMaintenance(mins) },
                                modifier = Modifier.weight(1f)
                            ) { Text("${mins}分钟") }
                        }
                    }
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("L1 无障碍轻量防护（免电脑通用）", style = MaterialTheme.typography.titleMedium)
                SwitchRow("拦截非法软件安装器", "拦截小米/OPPO/vivo/原生 APK 安装与商店诱导安装", guard.accessibilityBlockInstaller) {
                    onToggleAccessibilityGuard(it, null, null)
                }
                SwitchRow("拦截广告诱导下载弹窗", "自动取消浏览器/新闻/微信网页中的“高速下载/立即下载”", guard.accessibilityBlockDownloadPopup) {
                    onToggleAccessibilityGuard(null, it, null)
                }
                SwitchRow("自动跳过开屏广告弹窗", "跳过常见 App 开屏广告（不干扰通话与微信）", guard.accessibilitySkipAds) {
                    onToggleAccessibilityGuard(null, null, it)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { showLogsDialog = true }, modifier = Modifier.weight(1f)) {
                        Text("拦截日志 (${blockLogs.size})")
                    }
                    OutlinedButton(onClick = { showRulesDialog = true }, modifier = Modifier.weight(1f)) {
                        Text("自定义规则 JSON")
                    }
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("L2 Device Owner 强力防护（ADB 一次性激活）", style = MaterialTheme.typography.titleMedium)
                if (!guardStatus.isDeviceOwner) {
                    Text(
                        "首次装机在电脑连接数据线执行以下 ADB 命令即可彻底锁死系统安装通道：",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = {
                            copyToClipboard(context, DpcPolicyController.ADB_ACTIVATE_COMMAND)
                            onShowMessage("已复制 ADB 激活命令")
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("复制 ADB 激活命令")
                    }
                } else {
                    Button(onClick = onApplyDpcLockdown, modifier = Modifier.fillMaxWidth()) {
                        Text("重新应用底层防安装 / 防未知来源 / 防误删")
                    }
                    Text("一键隐藏高危预装商店与快应用（小米/OPPO/vivo 全覆盖）：", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                    sortedRiskApps.forEach { candidate ->
                        val isHidden = candidate.packageName in guard.dpcHiddenPackages
                        val isPresent = candidate.packageName in installedPkgSet
                        if (isPresent || isHidden) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${candidate.label} (${candidate.category})")
                                    Text(
                                        if (isHidden) "状态：已隐藏" else candidate.packageName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (isHidden) JadePrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                OutlinedButton(onClick = { onToggleDpcHideRiskApp(candidate.packageName, !isHidden) }) {
                                    Text(if (isHidden) "恢复" else "隐藏")
                                }
                            }
                        }
                    }
                    TextButton(onClick = { confirmClearDpc = true }) {
                        Text("安全解除 Device Owner（如需卸载本应用）", color = AlertRed)
                    }
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("L3 Root 超级防护（Magisk / KernelSU）", style = MaterialTheme.typography.titleMedium)
                if (!guardStatus.isRootAvailable) {
                    Text(
                        "若手机已 Root，点击下方检测并授予 su 权限，即可解锁：一键自动保活无障碍/通知/默认桌面、静默冻结广告源、系统级私人 DNS 去广告。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(onClick = onProbeRoot, modifier = Modifier.fillMaxWidth()) {
                        Text("检测并申请 Root (su) 权限")
                    }
                } else {
                    Button(onClick = onApplyRootKeepAlive, modifier = Modifier.fillMaxWidth()) {
                        Text("一键 Root 防杀保活（开无障碍/通知/默认桌面）")
                    }
                    OutlinedTextField(
                        value = dnsInput,
                        onValueChange = { dnsInput = it },
                        label = { Text("系统私人 DNS 主机名（国内稳连建议 dns.alidns.com）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = { dnsInput = "dns.alidns.com" }) { Text("阿里DNS(稳)") }
                        TextButton(onClick = { dnsInput = "dot.pub" }) { Text("腾讯DNS(稳)") }
                        TextButton(onClick = { dnsInput = "dns.adguard-dns.com" }) { Text("AdGuard") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onToggleRootPrivateDns(true, dnsInput) },
                            modifier = Modifier.weight(1f)
                        ) { Text("开启 DNS 去广告") }
                        OutlinedButton(
                            onClick = { onToggleRootPrivateDns(false, dnsInput) },
                            modifier = Modifier.weight(1f)
                        ) { Text("恢复默认 DNS") }
                    }
                    Text(
                        "静默冻结预装广告源（已内置核心系统包防误冻保护）：",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold
                    )
                    sortedRiskApps.forEach { candidate ->
                        val isFrozen = candidate.packageName in guard.rootFrozenPackages
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(candidate.label, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    if (isFrozen) "已静默冻结 · ${candidate.packageName}" else candidate.packageName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (isFrozen) JadePrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            OutlinedButton(onClick = { onToggleRootFreezePkg(candidate.packageName, !isFrozen) }) {
                                Text(if (isFrozen) "恢复" else "冻结")
                            }
                        }
                    }
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("国产机型权限体检：${brand.displayName}", style = MaterialTheme.typography.titleMedium)
                brand.keepAliveTips.forEach { tip ->
                    Text("• $tip", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    "运行时权限状态：拨号(${if (hasCallPhone) "√" else "×"}) · 来电状态(${if (hasPhoneState) "√" else "×"}) · 来电号码(${if (hasCallLog) "√" else "×"}) · 通讯录(${if (hasContacts) "√" else "×"})",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (hasCallPhone && hasPhoneState && hasCallLog && hasContacts) JadePrimary else AlertRed
                )
                OutlinedButton(onClick = onRequestPhonePermissions, modifier = Modifier.fillMaxWidth()) {
                    Text("申请电话直拨、来电识别与通讯录权限")
                }
                OutlinedButton(onClick = { RomHelper.openDefaultHomeSettings(context) }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (guardStatus.isDefaultHome) "默认桌面：已设为清享桌面" else "设置清享桌面为默认主屏幕")
                }
                OutlinedButton(onClick = { RomHelper.openAccessibilitySettings(context) }, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        when {
                            guardStatus.accessibilityEnabled -> "无障碍服务：运行中"
                            guardStatus.isAccessibilityZombie -> "无障碍服务：已掉线（点此重新开关）"
                            else -> "去开启无障碍服务"
                        }
                    )
                }
                OutlinedButton(onClick = { RomHelper.openAppDetailsSettings(context) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Android 13/14 无障碍变灰？点此右上角“允许受限制的设置”")
                }
                OutlinedButton(onClick = { RomHelper.openNotificationListenerSettings(context) }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (guardStatus.notificationListenerEnabled) "通知使用权：已开启（微信来电播报）" else "去开启通知使用权（微信来电播报）")
                }
                OutlinedButton(onClick = { RomHelper.openVendorAutoStartSettings(context) }, modifier = Modifier.fillMaxWidth()) {
                    Text("去开启自启动与后台防杀（${brand.displayName}）")
                }
                OutlinedButton(onClick = { RomHelper.openBatteryOptimizationSettings(context) }, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        if (RomHelper.isIgnoringBatteryOptimizations(context)) "电池优化白名单：已加入"
                        else "加入电池优化白名单"
                    )
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("管理密码与配置备份", style = MaterialTheme.typography.titleMedium)
                OutlinedButton(onClick = { showChangePinDialog = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("修改 6 位管理密码（PIN）")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { exportFileLauncher.launch("qingxiang_backup.json") },
                        modifier = Modifier.weight(1f)
                    ) { Text("导出 JSON 文件") }
                    OutlinedButton(
                        onClick = { importFileLauncher.launch(arrayOf("application/json", "text/plain")) },
                        modifier = Modifier.weight(1f)
                    ) { Text("导入 JSON 文件") }
                }
                TextButton(
                    onClick = {
                        onExportBackupJson { json ->
                            exportedJson = json
                            showBackupDialog = true
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("通过剪贴板查看 / 粘贴备份 JSON") }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }

    if (confirmRestoreLunaris) {
        AlertDialog(
            onDismissRequest = { confirmRestoreLunaris = false },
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
            title = { Text("拦截审计日志（最近 ${blockLogs.size} 条）") },
            text = {
                if (blockLogs.isEmpty()) {
                    Text("暂无拦截记录，说明老人手机目前非常清净。")
                } else {
                    val fmt = remember { SimpleDateFormat("MM-dd HH:mm:ss", Locale.CHINA) }
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        blockLogs.take(50).forEach { log ->
                            Text(
                                text = "[${fmt.format(Date(log.timestamp))}] ${log.appLabel}\n${log.reason} → ${log.actionTaken}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            HorizontalDivider()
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
            title = { Text("自定义微信 / 广告拦截规则 JSON") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("留空则使用内置默认规则；保存前将自动校验 JSON 语法。", style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = { wechatRuleText = WeChatRuleConfig.toJson(WeChatRuleConfig()) }) {
                            Text("载入微信默认模板")
                        }
                        TextButton(onClick = { guardRuleText = GuardRuleEngine.defaultCustomRulesTemplate() }) {
                            Text("载入拦截示例模板")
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
                    ruleError?.let { Text(it, color = AlertRed) }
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
                    err?.let { Text(it, color = AlertRed) }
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
            title = { Text("剪贴板导出 / 导入配置 JSON") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "不含 PIN 密码哈希，可安全复制到其他老人机导入（照片头像需在目标机重新选择）。",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = importText,
                        onValueChange = { importText = it },
                        minLines = 6,
                        maxLines = 12,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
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

@Composable
private fun LunarisOptionCheckRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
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
            .alpha(if (enabled) 1f else 0.45f)
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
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
