package com.qingxiang.launcher.ui.home

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CellTower
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.qingxiang.launcher.core.accessibility.WeChatCallUiState
import com.qingxiang.launcher.core.tts.TtsManager
import com.qingxiang.launcher.data.db.CallActionType
import com.qingxiang.launcher.data.db.FamilyContactEntity
import com.qingxiang.launcher.data.db.WhitelistAppEntity
import com.qingxiang.launcher.data.prefs.CardInteractionMode
import com.qingxiang.launcher.data.prefs.LauncherSettings
import com.qingxiang.launcher.ui.common.GlobalClickThrottle
import com.qingxiang.launcher.ui.common.rememberGlobalClickThrottle
import com.qingxiang.launcher.ui.theme.AlertRed
import com.qingxiang.launcher.ui.theme.JadePrimary
import com.qingxiang.launcher.ui.theme.PhoneBlue
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun HomeScreen(
    settings: LauncherSettings,
    contacts: List<FamilyContactEntity>,
    pinnedApps: List<WhitelistAppEntity>,
    appIcons: Map<String, ImageBitmap>,
    weChatCallState: WeChatCallUiState,
    maintenanceRemainingSec: Long,
    onTimeClicked: () -> Unit,
    onLowBatteryAlert: (Int) -> Unit,
    onRequestOpenAdmin: () -> Unit,
    onContactAction: (FamilyContactEntity, CallActionType) -> Unit,
    onLaunchApp: (WhitelistAppEntity) -> Unit,
    onCancelWeChatCall: () -> Unit,
    onDismissWeChatFailure: () -> Unit,
    onRelockMaintenanceNow: () -> Unit
) {
    val context = LocalContext.current
    val clickThrottle = rememberGlobalClickThrottle(cooldownMs = 800L)

    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var batteryPct by remember { mutableIntStateOf(100) }
    var isCharging by remember { mutableStateOf(false) }
    var lowBatterySpoken by remember { mutableStateOf(false) }
    var networkLabel by remember { mutableStateOf(readNetworkLabel(context)) }

    // Event-driven clock updates (ACTION_TIME_TICK + TIME_CHANGED + TIMEZONE_CHANGED)
    DisposableEffect(context) {
        val timeReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                nowMillis = System.currentTimeMillis()
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        ContextCompat.registerReceiver(context, timeReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { runCatching { context.unregisterReceiver(timeReceiver) } }
    }

    // Event-driven battery & charging monitor (Android 14 compliant RECEIVER_NOT_EXPORTED)
    DisposableEffect(context) {
        fun updateBattery(intent: Intent?) {
            if (intent == null) return
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            isCharging = charging
            if (level >= 0 && scale > 0) {
                val pct = (level * 100) / scale
                batteryPct = pct
                if (!charging && pct <= 20 && !lowBatterySpoken) {
                    lowBatterySpoken = true
                    onLowBatteryAlert(pct)
                } else if (charging || pct >= 25) {
                    lowBatterySpoken = false
                }
            }
        }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) = updateBattery(intent)
        }
        val sticky = ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        updateBattery(sticky)
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    // Event-driven network monitor via NetworkCallback
    DisposableEffect(context) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                networkLabel = readNetworkLabel(context)
            }

            override fun onLost(network: Network) {
                networkLabel = readNetworkLabel(context)
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                networkLabel = readNetworkLabel(context)
            }
        }
        runCatching { cm?.registerDefaultNetworkCallback(callback) }
        onDispose { runCatching { cm?.unregisterNetworkCallback(callback) } }
    }

    // Hidden guardian entry: 5 quick taps on the clock header within 2.5 seconds
    var secretTapCount by remember { mutableIntStateOf(0) }
    var firstTapTimeMs by remember { mutableLongStateOf(0L) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            if (maintenanceRemainingSec > 0L) {
                item(key = "maintenance_banner") {
                    MaintenanceBanner(
                        remainingSec = maintenanceRemainingSec,
                        onRelockNow = onRelockMaintenanceNow
                    )
                }
            }

            item(key = "clock_header") {
                ClockStatusHeader(
                    nowMillis = nowMillis,
                    batteryPct = batteryPct,
                    isCharging = isCharging,
                    networkLabel = networkLabel,
                    onTapHeader = {
                        val tapNow = System.currentTimeMillis()
                        if (tapNow - firstTapTimeMs > 2_500L) {
                            firstTapTimeMs = tapNow
                            secretTapCount = 1
                            onTimeClicked()
                        } else {
                            secretTapCount++
                            if (secretTapCount >= 5) {
                                secretTapCount = 0
                                firstTapTimeMs = 0L
                                onRequestOpenAdmin()
                            }
                        }
                    }
                )
            }

            item(key = "contacts_title") {
                Text(
                    text = "亲友通话",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }

            if (contacts.isEmpty()) {
                item(key = "contacts_empty") {
                    EmptyGuideCard(
                        title = "还没有添加亲友头像",
                        subtitle = "请家人连续点击上方时间 5 次，进入管理后台添加亲友微信视频与电话卡片。"
                    )
                }
            } else {
                val contactRows = contacts.chunked(2)
                items(
                    count = contactRows.size,
                    key = { rowIdx -> "contact_row_${contactRows[rowIdx].first().id}" }
                ) { rowIdx ->
                    val pair = contactRows[rowIdx]
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        pair.forEach { contact ->
                            FamilyContactCard(
                                contact = contact,
                                interactionMode = settings.cardInteractionMode,
                                throttle = clickThrottle,
                                onAction = onContactAction,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (pair.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            item(key = "apps_title") {
                Text(
                    text = "常用软件",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                )
            }

            if (pinnedApps.isEmpty()) {
                item(key = "apps_empty") {
                    EmptyGuideCard(
                        title = "暂未固定常用软件",
                        subtitle = "连续点击顶部时间 5 次，可在子女后台勾选允许老人使用的软件。"
                    )
                }
            } else {
                val appRows = pinnedApps.chunked(2)
                items(
                    count = appRows.size,
                    key = { rowIdx -> "app_row_${appRows[rowIdx].first().packageName}" }
                ) { rowIdx ->
                    val pair = appRows[rowIdx]
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        pair.forEach { app ->
                            WhitelistAppTile(
                                app = app,
                                iconBitmap = appIcons[app.packageName],
                                throttle = clickThrottle,
                                onClick = { onLaunchApp(app) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (pair.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            item(key = "bottom_pad") {
                Spacer(modifier = Modifier.height(24.dp))
            }
        }

        if (weChatCallState !is WeChatCallUiState.Idle) {
            WeChatCallOverlay(
                state = weChatCallState,
                onCancel = onCancelWeChatCall,
                onDismissFailure = onDismissWeChatFailure
            )
        }
    }
}

@Composable
private fun MaintenanceBanner(
    remainingSec: Long,
    onRelockNow: () -> Unit
) {
    val min = remainingSec / 60
    val sec = remainingSec % 60
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(
                    imageVector = Icons.Default.LockOpen,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = String.format(Locale.CHINA, "维护模式剩余 %02d:%02d", min, sec),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
            Button(
                onClick = onRelockNow,
                colors = ButtonDefaults.buttonColors(containerColor = AlertRed)
            ) {
                Text("立即重锁")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClockStatusHeader(
    nowMillis: Long,
    batteryPct: Int,
    isCharging: Boolean,
    networkLabel: String,
    onTapHeader: () -> Unit
) {
    val date = remember(nowMillis) { Date(nowMillis) }
    val timeText = remember(nowMillis) {
        SimpleDateFormat("HH:mm", Locale.CHINA).format(date)
    }
    val dateText = remember(nowMillis) {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val week = when (cal.get(Calendar.DAY_OF_WEEK)) {
            Calendar.SUNDAY -> "星期日"
            Calendar.MONDAY -> "星期一"
            Calendar.TUESDAY -> "星期二"
            Calendar.WEDNESDAY -> "星期三"
            Calendar.THURSDAY -> "星期四"
            Calendar.FRIDAY -> "星期五"
            Calendar.SATURDAY -> "星期六"
            else -> ""
        }
        "${cal.get(Calendar.MONTH) + 1}月${cal.get(Calendar.DAY_OF_MONTH)}日 $week"
    }
    val lunarText = remember(nowMillis / 3_600_000L) {
        TtsManager.formatLunarDate(nowMillis)
    }
    val showLowBatteryWarning = !isCharging && batteryPct <= 20

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(2.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onTapHeader)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.displayLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = "点击播报时间",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(34.dp)
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (lunarText.isNotBlank()) "$dateText · $lunarText" else dateText,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(12.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (showLowBatteryWarning) MaterialTheme.colorScheme.errorContainer
                    else MaterialTheme.colorScheme.primaryContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = when {
                                isCharging -> Icons.Default.BatteryChargingFull
                                showLowBatteryWarning -> Icons.Default.BatteryAlert
                                else -> Icons.Default.BatteryFull
                            },
                            contentDescription = null,
                            tint = if (showLowBatteryWarning) AlertRed else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = when {
                                isCharging -> "充电中 $batteryPct%"
                                showLowBatteryWarning -> "电量低 $batteryPct% 请充电"
                                else -> "电量 $batteryPct%"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (showLowBatteryWarning) AlertRed else MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (networkLabel.contains("Wi-Fi")) Icons.Default.Wifi else Icons.Default.CellTower,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = networkLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FamilyContactCard(
    contact: FamilyContactEntity,
    interactionMode: CardInteractionMode,
    throttle: GlobalClickThrottle,
    onAction: (FamilyContactEntity, CallActionType) -> Unit,
    modifier: Modifier = Modifier
) {
    val firePrimary = {
        if (throttle.tryAcquire()) {
            onAction(contact, contact.defaultAction)
        }
    }
    val secondaryAction = contact.secondaryAction
    val fireSecondary = {
        if (secondaryAction != null && throttle.tryAcquire()) {
            onAction(contact, secondaryAction)
        }
    }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(2.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier.clickable(onClick = firePrimary)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ContactAvatarView(
                displayName = contact.displayName,
                avatarPath = contact.avatarPath,
                bgColor = Color(contact.avatarBgColor),
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(18.dp))
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = contact.displayName,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))

            ActionBadgeButton(
                actionType = contact.defaultAction,
                onClick = firePrimary,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 60.dp)
            )

            if (interactionMode == CardInteractionMode.DUAL_BUTTON &&
                secondaryAction != null &&
                secondaryAction != contact.defaultAction
            ) {
                Spacer(modifier = Modifier.height(8.dp))
                ActionBadgeButton(
                    actionType = secondaryAction,
                    onClick = fireSecondary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                )
            }
        }
    }
}

@Composable
private fun ActionBadgeButton(
    actionType: CallActionType,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor = when (actionType) {
        CallActionType.WECHAT_VIDEO -> JadePrimary
        CallActionType.WECHAT_VOICE -> Color(0xFF0F766E)
        CallActionType.PHONE_CALL -> PhoneBlue
    }
    val icon = when (actionType) {
        CallActionType.WECHAT_VIDEO -> Icons.Default.Videocam
        CallActionType.WECHAT_VOICE -> Icons.Default.Mic
        CallActionType.PHONE_CALL -> Icons.Default.Call
    }
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = Color.White
        ),
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
        modifier = modifier
    ) {
        Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = actionType.label,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun ContactAvatarView(
    displayName: String,
    avatarPath: String?,
    bgColor: Color,
    modifier: Modifier = Modifier,
    previewModel: Any? = null
) {
    val resolvedModel: Any? = remember(previewModel, avatarPath) {
        previewModel ?: avatarPath?.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.exists() }
    }
    if (resolvedModel != null) {
        AsyncImage(
            model = resolvedModel,
            contentDescription = displayName,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    } else {
        Box(
            modifier = modifier.background(bgColor),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = displayName.trim().take(2).ifBlank { "亲" },
                style = MaterialTheme.typography.headlineLarge,
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun WhitelistAppTile(
    app: WhitelistAppEntity,
    iconBitmap: ImageBitmap?,
    throttle: GlobalClickThrottle,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(2.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier
            .heightIn(min = 148.dp)
            .clickable {
                if (throttle.tryAcquire()) onClick()
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            if (iconBitmap != null) {
                Image(
                    bitmap = iconBitmap,
                    contentDescription = app.displayLabel,
                    modifier = Modifier
                        .size(66.dp)
                        .clip(RoundedCornerShape(16.dp))
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(66.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = app.displayLabel.take(1),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = app.displayLabel,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun EmptyGuideCard(title: String, subtitle: String) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun WeChatCallOverlay(
    state: WeChatCallUiState,
    onCancel: () -> Unit,
    onDismissFailure: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xDD000000))
            .clickable(enabled = false) {},
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = RoundedCornerShape(28.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                when (state) {
                    is WeChatCallUiState.Dialing -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(64.dp),
                            strokeWidth = 6.dp,
                            color = JadePrimary
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        Text(
                            text = "正在拨打 ${state.displayName}",
                            style = MaterialTheme.typography.headlineMedium,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "${state.actionLabel} · ${state.statusText}",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(24.dp))
                        Button(
                            onClick = onCancel,
                            colors = ButtonDefaults.buttonColors(containerColor = AlertRed),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 68.dp)
                        ) {
                            Text("取消拨打", style = MaterialTheme.typography.titleLarge)
                        }
                    }

                    is WeChatCallUiState.Failed -> {
                        Text(
                            text = "未能接通",
                            style = MaterialTheme.typography.headlineLarge,
                            color = AlertRed
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = state.reason,
                            style = MaterialTheme.typography.bodyLarge,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(24.dp))
                        Button(
                            onClick = onDismissFailure,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 68.dp)
                        ) {
                            Text("知道了", style = MaterialTheme.typography.titleLarge)
                        }
                    }

                    WeChatCallUiState.Idle -> Unit
                }
            }
        }
    }
}

private fun readNetworkLabel(context: Context): String {
    return runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return "网络未知"
        val network = cm.activeNetwork ?: return "未联网"
        val caps = cm.getNetworkCapabilities(network) ?: return "未联网"
        when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi 已连接"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "移动流量"
            else -> "已联网"
        }
    }.getOrDefault("网络未知")
}
