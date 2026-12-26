package com.qingxiang.launcher.ui.home

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.SystemClock
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalOverscrollConfiguration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CellTower
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.qingxiang.launcher.core.accessibility.WeChatCallUiState
import com.qingxiang.launcher.core.tts.TtsManager
import com.qingxiang.launcher.data.db.CallActionType
import com.qingxiang.launcher.data.db.FamilyContactEntity
import com.qingxiang.launcher.data.db.WhitelistAppEntity
import com.qingxiang.launcher.data.prefs.CardInteractionMode
import com.qingxiang.launcher.data.prefs.ClockFormatMode
import com.qingxiang.launcher.data.prefs.HomeScrollDirection
import com.qingxiang.launcher.data.prefs.HomeSectionOrder
import com.qingxiang.launcher.data.prefs.LauncherSettings
import com.qingxiang.launcher.ui.common.GlobalClickThrottle
import com.qingxiang.launcher.ui.common.rememberGlobalClickThrottle
import com.qingxiang.launcher.ui.theme.AlertRed
import com.qingxiang.launcher.ui.theme.JadePrimary
import com.qingxiang.launcher.ui.theme.PhoneBlue
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.Calendar
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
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
    onOpenDialer: () -> Unit,
    onDialEmergency: (String) -> Unit,
    onCancelWeChatCall: () -> Unit,
    onDismissWeChatFailure: () -> Unit,
    onRelockMaintenanceNow: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiScope = rememberCoroutineScope()
    val clickThrottle = rememberGlobalClickThrottle(cooldownMs = 800L)

    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var batteryPct by remember { mutableIntStateOf(100) }
    var isCharging by remember { mutableStateOf(false) }
    var lowBatterySpoken by remember { mutableStateOf(false) }
    var networkLabel by remember { mutableStateOf(readNetworkLabel(context)) }

    // Refresh wall clock immediately whenever Home resumes (prevents stale minute after Doze)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                nowMillis = System.currentTimeMillis()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Event-driven clock updates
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

    // Event-driven battery & charging monitor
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

    // Event-driven network monitor (derives directly from capabilities with zero extra Binder IPC)
    DisposableEffect(context) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val next = readNetworkLabel(context)
                if (next != networkLabel) networkLabel = next
            }

            override fun onLost(network: Network) {
                val next = readNetworkLabel(context)
                if (next != networkLabel) networkLabel = next
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                val next = networkLabelFromCapabilities(networkCapabilities)
                if (next != networkLabel) networkLabel = next
            }
        }
        runCatching { cm?.registerDefaultNetworkCallback(callback) }
        onDispose { runCatching { cm?.unregisterNetworkCallback(callback) } }
    }

    // Hidden guardian entry: 5 quick taps on the clock header within 2.5 seconds.
    // Debounces single-tap time speech by 260ms so rapid 5-tap admin entry never wastes neural TTS CPU.
    var secretTapCount by remember { mutableIntStateOf(0) }
    var firstTapElapsedMs by remember { mutableLongStateOf(0L) }
    var pendingSpeakJob by remember { mutableStateOf<Job?>(null) }
    val handleClockTap = {
        val tapNow = SystemClock.elapsedRealtime()
        if (firstTapElapsedMs == 0L || (tapNow - firstTapElapsedMs) > 2_500L) {
            firstTapElapsedMs = tapNow
            secretTapCount = 1
            pendingSpeakJob?.cancel()
            pendingSpeakJob = uiScope.launch {
                delay(260L)
                if (secretTapCount == 1) {
                    onTimeClicked()
                }
            }
        } else {
            pendingSpeakJob?.cancel()
            pendingSpeakJob = null
            secretTapCount++
            if (secretTapCount >= 5) {
                secretTapCount = 0
                firstTapElapsedMs = 0L
                onRequestOpenAdmin()
            }
        }
    }

    // Disable Android 12+ stretch overscroll globally on HomeScreen:
    // eliminates the Jetpack Compose AndroidEdgeEffectOverscrollEffect infinite 100-FPS / 40%-CPU
    // jitter loop that swallows clicks inside HorizontalPager and LazyColumn.
    CompositionLocalProvider(LocalOverscrollConfiguration provides null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            when (settings.homeScrollDirection) {
                HomeScrollDirection.VERTICAL -> {
                    VerticalHomeLayout(
                        settings = settings,
                        contacts = contacts,
                        pinnedApps = pinnedApps,
                        appIcons = appIcons,
                        nowMillis = nowMillis,
                        batteryPct = batteryPct,
                        isCharging = isCharging,
                        networkLabel = networkLabel,
                        maintenanceRemainingSec = maintenanceRemainingSec,
                        clickThrottle = clickThrottle,
                        onTapClockHeader = handleClockTap,
                        onContactAction = onContactAction,
                        onLaunchApp = onLaunchApp,
                        onOpenDialer = onOpenDialer,
                        onDialEmergency = onDialEmergency,
                        onRelockMaintenanceNow = onRelockMaintenanceNow
                    )
                }

                HomeScrollDirection.HORIZONTAL -> {
                    HorizontalPagedHomeLayout(
                        settings = settings,
                        contacts = contacts,
                        pinnedApps = pinnedApps,
                        appIcons = appIcons,
                        nowMillis = nowMillis,
                        batteryPct = batteryPct,
                        isCharging = isCharging,
                        networkLabel = networkLabel,
                        maintenanceRemainingSec = maintenanceRemainingSec,
                        clickThrottle = clickThrottle,
                        onTapClockHeader = handleClockTap,
                        onContactAction = onContactAction,
                        onLaunchApp = onLaunchApp,
                        onOpenDialer = onOpenDialer,
                        onDialEmergency = onDialEmergency,
                        onRelockMaintenanceNow = onRelockMaintenanceNow
                    )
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
}

@Composable
private fun VerticalHomeLayout(
    settings: LauncherSettings,
    contacts: List<FamilyContactEntity>,
    pinnedApps: List<WhitelistAppEntity>,
    appIcons: Map<String, ImageBitmap>,
    nowMillis: Long,
    batteryPct: Int,
    isCharging: Boolean,
    networkLabel: String,
    maintenanceRemainingSec: Long,
    clickThrottle: GlobalClickThrottle,
    onTapClockHeader: () -> Unit,
    onContactAction: (FamilyContactEntity, CallActionType) -> Unit,
    onLaunchApp: (WhitelistAppEntity) -> Unit,
    onOpenDialer: () -> Unit,
    onDialEmergency: (String) -> Unit,
    onRelockMaintenanceNow: () -> Unit
) {
    val contactRows = remember(contacts) { contacts.chunked(2) }
    val appRows = remember(pinnedApps) { pinnedApps.chunked(2) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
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
                clockFormatMode = settings.clockFormatMode,
                batteryPct = batteryPct,
                isCharging = isCharging,
                networkLabel = networkLabel,
                onTapHeader = onTapClockHeader
            )
        }

        if (contacts.isEmpty() && pinnedApps.isEmpty()) {
            item(key = "all_empty") {
                EmptyGuideCard(
                    title = "还没有配置桌面内容",
                    subtitle = "请家人连续点击上方时间 5 次，进入子女管理后台添加亲友大头像或勾选常用软件。",
                    onOpenDialer = onOpenDialer,
                    onDialEmergency = onDialEmergency
                )
            }
        } else {
            when (settings.homeSectionOrder) {
                HomeSectionOrder.CONTACTS_FIRST -> {
                    if (contactRows.isNotEmpty()) {
                        contactsSectionItems(contactRows, settings.cardInteractionMode, clickThrottle, onContactAction)
                    }
                    if (appRows.isNotEmpty()) {
                        appsSectionItems(appRows, appIcons, clickThrottle, onLaunchApp)
                    }
                }

                HomeSectionOrder.APPS_FIRST -> {
                    if (appRows.isNotEmpty()) {
                        appsSectionItems(appRows, appIcons, clickThrottle, onLaunchApp)
                    }
                    if (contactRows.isNotEmpty()) {
                        contactsSectionItems(contactRows, settings.cardInteractionMode, clickThrottle, onContactAction)
                    }
                }
            }
        }

        item(key = "bottom_pad") {
            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

private fun LazyListScope.contactsSectionItems(
    contactRows: List<List<FamilyContactEntity>>,
    interactionMode: CardInteractionMode,
    throttle: GlobalClickThrottle,
    onAction: (FamilyContactEntity, CallActionType) -> Unit
) {
    item(key = "contacts_title") {
        Text(
            text = "亲友通话",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(start = 4.dp, top = 2.dp)
        )
    }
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
                    interactionMode = interactionMode,
                    throttle = throttle,
                    onAction = onAction,
                    modifier = Modifier.weight(1f)
                )
            }
            if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
        }
    }
}

private fun LazyListScope.appsSectionItems(
    appRows: List<List<WhitelistAppEntity>>,
    appIcons: Map<String, ImageBitmap>,
    throttle: GlobalClickThrottle,
    onLaunchApp: (WhitelistAppEntity) -> Unit
) {
    item(key = "apps_title") {
        Text(
            text = "常用软件",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(start = 4.dp, top = 2.dp)
        )
    }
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
                    throttle = throttle,
                    onClick = { onLaunchApp(app) },
                    modifier = Modifier.weight(1f)
                )
            }
            if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun HorizontalPagedHomeLayout(
    settings: LauncherSettings,
    contacts: List<FamilyContactEntity>,
    pinnedApps: List<WhitelistAppEntity>,
    appIcons: Map<String, ImageBitmap>,
    nowMillis: Long,
    batteryPct: Int,
    isCharging: Boolean,
    networkLabel: String,
    maintenanceRemainingSec: Long,
    clickThrottle: GlobalClickThrottle,
    onTapClockHeader: () -> Unit,
    onContactAction: (FamilyContactEntity, CallActionType) -> Unit,
    onLaunchApp: (WhitelistAppEntity) -> Unit,
    onOpenDialer: () -> Unit,
    onDialEmergency: (String) -> Unit,
    onRelockMaintenanceNow: () -> Unit
) {
    val pages = remember(contacts, pinnedApps, settings.homeSectionOrder) {
        HomeFormatters.buildHomePages(
            contacts = contacts,
            pinnedApps = pinnedApps,
            order = settings.homeSectionOrder
        )
    }
    val coroutineScope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (maintenanceRemainingSec > 0L) {
            MaintenanceBanner(
                remainingSec = maintenanceRemainingSec,
                onRelockNow = onRelockMaintenanceNow
            )
        }

        ClockStatusHeader(
            nowMillis = nowMillis,
            clockFormatMode = settings.clockFormatMode,
            batteryPct = batteryPct,
            isCharging = isCharging,
            networkLabel = networkLabel,
            onTapHeader = onTapClockHeader
        )

        if (pages.isEmpty()) {
            EmptyGuideCard(
                title = "还没有配置桌面内容",
                subtitle = "请家人连续点击上方时间 5 次，进入子女管理后台添加亲友大头像或勾选常用软件。",
                onOpenDialer = onOpenDialer,
                onDialEmergency = onDialEmergency
            )
            return
        }

        val pagerState = rememberPagerState(pageCount = { pages.size })
        val safePageIdx = pagerState.currentPage.coerceIn(0, pages.lastIndex)
        val activePage = pages[safePageIdx]

        // Section Header + Page Navigation Indicator
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val titleSuffix = if (activePage.totalPagesInSection > 1) {
                " (${activePage.pageIndexInSection}/${activePage.totalPagesInSection})"
            } else {
                ""
            }
            Text(
                text = "${activePage.sectionTitle}$titleSuffix",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (pages.size > 1) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        enabled = safePageIdx > 0,
                        onClick = {
                            coroutineScope.launch {
                                pagerState.animateScrollToPage((safePageIdx - 1).coerceAtLeast(0))
                            }
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "上一页")
                    }
                    pages.indices.forEach { dotIdx ->
                        Box(
                            modifier = Modifier
                                .size(if (dotIdx == safePageIdx) 12.dp else 8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (dotIdx == safePageIdx) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outline
                                )
                        )
                    }
                    IconButton(
                        enabled = safePageIdx < pages.lastIndex,
                        onClick = {
                            coroutineScope.launch {
                                pagerState.animateScrollToPage((safePageIdx + 1).coerceAtMost(pages.lastIndex))
                            }
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "下一页")
                    }
                }
            }
        }

        HorizontalPager(
            state = pagerState,
            userScrollEnabled = pages.size > 1,
            beyondViewportPageCount = 0,
            flingBehavior = PagerDefaults.flingBehavior(
                state = pagerState,
                snapPositionalThreshold = 0.35f
            ),
            key = { idx -> pages.getOrNull(idx)?.pageKey ?: "page_$idx" },
            pageSpacing = 14.dp,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) { pageIdx ->
            val page = pages.getOrNull(pageIdx) ?: return@HorizontalPager
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (page) {
                    is HomePageItem.ContactsPage -> {
                        val rows = remember(page.contacts) { page.contacts.chunked(2) }
                        rows.forEach { pair ->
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
                                if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }

                    is HomePageItem.AppsPage -> {
                        val rows = remember(page.apps) { page.apps.chunked(2) }
                        rows.forEach { pair ->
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
                                if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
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
                    text = String.format(Locale.CHINA, "维护模式 %02d:%02d", min, sec),
                    fontSize = 16.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
            Button(
                onClick = onRelockNow,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AlertRed)
            ) {
                Text(
                    text = "立即重锁",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
private fun ClockStatusHeader(
    nowMillis: Long,
    clockFormatMode: ClockFormatMode,
    batteryPct: Int,
    isCharging: Boolean,
    networkLabel: String,
    onTapHeader: () -> Unit
) {
    val calendar = remember(nowMillis) {
        Calendar.getInstance().apply { timeInMillis = nowMillis }
    }
    val formattedClock = remember(nowMillis, clockFormatMode) {
        HomeFormatters.formatClock(calendar, clockFormatMode)
    }
    val dateText = remember(nowMillis) {
        val week = when (calendar.get(Calendar.DAY_OF_WEEK)) {
            Calendar.SUNDAY -> "星期日"
            Calendar.MONDAY -> "星期一"
            Calendar.TUESDAY -> "星期二"
            Calendar.WEDNESDAY -> "星期三"
            Calendar.THURSDAY -> "星期四"
            Calendar.FRIDAY -> "星期五"
            Calendar.SATURDAY -> "星期六"
            else -> ""
        }
        "${calendar.get(Calendar.MONTH) + 1}月${calendar.get(Calendar.DAY_OF_MONTH)}日 $week"
    }
    val lunarText = remember(nowMillis / 3_600_000L) {
        TtsManager.formatLunarDate(nowMillis)
    }
    val showLowBatteryWarning = !isCharging && batteryPct <= 20

    Card(
        onClick = onTapHeader,
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(2.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = formattedClock.timeText,
                        style = MaterialTheme.typography.displayLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false
                    )
                    if (formattedClock.periodSuffix.isNotEmpty()) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = formattedClock.periodSuffix,
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                    }
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = "点击播报时间",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(32.dp)
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (lunarText.isNotBlank()) "$dateText  $lunarText" else dateText,
                fontSize = 16.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(10.dp))

            // Compact single-line status pills: guaranteed to stay on ONE row even at HUGE font scale
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (showLowBatteryWarning) MaterialTheme.colorScheme.errorContainer
                    else MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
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
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = when {
                                isCharging -> "充电 $batteryPct%"
                                showLowBatteryWarning -> "低电 $batteryPct%"
                                else -> "电量 $batteryPct%"
                            },
                            fontSize = 13.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            color = if (showLowBatteryWarning) AlertRed else MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (networkLabel.contains("Wi-Fi")) Icons.Default.Wifi else Icons.Default.CellTower,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = networkLabel,
                            fontSize = 13.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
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
        onClick = firePrimary,
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(2.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier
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

            if (interactionMode != CardInteractionMode.SINGLE_TAP_MINIMAL) {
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
            } else {
                Spacer(modifier = Modifier.height(2.dp))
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
    val context = LocalContext.current
    var loadFailed by remember(previewModel, avatarPath) { mutableStateOf(false) }
    val imageRequest: Any? = remember(context, previewModel, avatarPath) {
        when {
            previewModel != null -> previewModel
            !avatarPath.isNullOrBlank() -> ImageRequest.Builder(context)
                .data(File(avatarPath))
                .size(384)
                .crossfade(false)
                .build()
            else -> null
        }
    }
    if (imageRequest != null && !loadFailed) {
        AsyncImage(
            model = imageRequest,
            contentDescription = displayName,
            contentScale = ContentScale.Crop,
            filterQuality = FilterQuality.High,
            onError = { loadFailed = true },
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
        onClick = { if (throttle.tryAcquire()) onClick() },
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(2.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier.heightIn(min = 148.dp)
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
private fun EmptyGuideCard(
    title: String,
    subtitle: String,
    onOpenDialer: () -> Unit,
    onDialEmergency: (String) -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = onOpenDialer,
                colors = ButtonDefaults.buttonColors(containerColor = PhoneBlue, contentColor = Color.White),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
            ) {
                Icon(Icons.Default.Call, contentDescription = null, modifier = Modifier.size(24.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("打开电话拨号", style = MaterialTheme.typography.titleLarge)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = { onDialEmergency("120") },
                    colors = ButtonDefaults.buttonColors(containerColor = AlertRed, contentColor = Color.White),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 60.dp)
                ) {
                    Text("急救 120", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = { onDialEmergency("110") },
                    colors = ButtonDefaults.buttonColors(containerColor = AlertRed, contentColor = Color.White),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 60.dp)
                ) {
                    Text("报警 110", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun WeChatCallOverlay(
    state: WeChatCallUiState,
    onCancel: () -> Unit,
    onDismissFailure: () -> Unit
) {
    // UI-level safety watchdogs so an elderly user is never trapped on a stuck overlay
    LaunchedEffect(state) {
        when (state) {
            is WeChatCallUiState.Failed -> {
                delay(8_000L)
                onDismissFailure()
            }
            is WeChatCallUiState.Dialing -> {
                delay(25_000L)
                onCancel()
            }
            WeChatCallUiState.Idle -> Unit
        }
    }

    val blockerInteractionSource = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xDD000000))
            .clickable(
                interactionSource = blockerInteractionSource,
                indication = null,
                onClick = {}
            ),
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

private fun networkLabelFromCapabilities(caps: NetworkCapabilities?): String {
    if (caps == null) return "未联网"
    return when {
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi 已连"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "移动流量"
        else -> "已联网"
    }
}

private fun readNetworkLabel(context: Context): String {
    return runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return "网络未知"
        val network = cm.activeNetwork ?: return "未联网"
        networkLabelFromCapabilities(cm.getNetworkCapabilities(network))
    }.getOrDefault("网络未知")
}
