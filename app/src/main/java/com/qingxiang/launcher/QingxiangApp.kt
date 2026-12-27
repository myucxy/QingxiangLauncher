package com.qingxiang.launcher

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.telephony.SubscriptionManager
import com.qingxiang.launcher.core.call.IncomingCallCoordinator
import com.qingxiang.launcher.core.call.PhoneDialer
import com.qingxiang.launcher.core.guard.CrashLoopBreaker
import com.qingxiang.launcher.core.guard.CrashRecoveryLevel
import com.qingxiang.launcher.core.guard.GuardCoordinator
import com.qingxiang.launcher.core.guard.MaintenanceRelockWorker
import com.qingxiang.launcher.core.guard.dpc.DpcPolicyController
import com.qingxiang.launcher.core.guard.root.RootPolicyController
import com.qingxiang.launcher.core.rom.LunarisSeniorOptimizer
import com.qingxiang.launcher.core.tts.BundledTtsManager
import com.qingxiang.launcher.core.tts.TtsManager
import com.qingxiang.launcher.core.update.ManualUpdateManager
import com.qingxiang.launcher.core.wechat.WeChatDirectIntentHelper
import com.qingxiang.launcher.data.avatar.AvatarStorageManager
import com.qingxiang.launcher.data.db.QingxiangDatabase
import com.qingxiang.launcher.data.prefs.HomeScrollDirection
import com.qingxiang.launcher.data.prefs.LauncherSettings
import com.qingxiang.launcher.data.prefs.SettingsRepository
import com.qingxiang.launcher.data.repo.InstalledAppScanner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

class QingxiangApp : Application() {

    internal val appScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO +
            CoroutineExceptionHandler { _, t -> Log.e("QingxiangApp", "Uncaught background error", t) }
    )
    private val backgroundInitStarted = AtomicBoolean(false)

    lateinit var database: QingxiangDatabase
        private set
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var avatarStorageManager: AvatarStorageManager
        private set
    lateinit var installedAppScanner: InstalledAppScanner
        private set
    lateinit var ttsManager: TtsManager
        private set
    lateinit var bundledTtsManager: BundledTtsManager
        private set
    lateinit var phoneDialer: PhoneDialer
        private set
    lateinit var incomingCallCoordinator: IncomingCallCoordinator
        private set
    lateinit var guardCoordinator: GuardCoordinator
        private set
    lateinit var lunarisSeniorOptimizer: LunarisSeniorOptimizer
        private set
    lateinit var manualUpdateManager: ManualUpdateManager
        private set
    lateinit var weChatDirectIntentHelper: WeChatDirectIntentHelper
        private set

    /** Fast lock-free cache read by AccessibilityService on hot event path. */
    @Volatile
    var cachedSettings: LauncherSettings = LauncherSettings()
        private set

    /** True once DataStore emits its first real persisted snapshot (avoids evaluating defaults on cold boot). */
    @Volatile
    var cachedSettingsLoaded: Boolean = false
        private set

    override fun onCreate() {
        super.onCreate()
        CrashLoopBreaker.installUncaughtHandler(this)

        database = QingxiangDatabase.getInstance(this)
        settingsRepository = SettingsRepository(this)
        avatarStorageManager = AvatarStorageManager(this)
        installedAppScanner = InstalledAppScanner(this)
        ttsManager = TtsManager(this)
        phoneDialer = PhoneDialer(this)
        incomingCallCoordinator = IncomingCallCoordinator(
            settingsRepository = settingsRepository,
            familyContactDao = database.familyContactDao(),
            phoneDialer = phoneDialer,
            ttsManager = ttsManager
        )
        guardCoordinator = GuardCoordinator(
            context = this,
            settingsRepository = settingsRepository,
            dpcController = DpcPolicyController(this),
            rootController = RootPolicyController(packageName)
        )
        bundledTtsManager = BundledTtsManager(this, guardCoordinator.rootController)
        lunarisSeniorOptimizer = LunarisSeniorOptimizer(packageName)
        manualUpdateManager = ManualUpdateManager(this)
        weChatDirectIntentHelper = WeChatDirectIntentHelper(this)

        // In crash-loop EMERGENCY mode skip all Room/DataStore/WorkManager/TTS startup so the native
        // emergency screen can never be killed by a corrupted store; recovery button calls this explicitly.
        if (CrashLoopBreaker.currentLevel(this) != CrashRecoveryLevel.EMERGENCY_NATIVE_MODE) {
            ensureBackgroundInitialized()
        }
    }

    /** Idempotent: starts settings cache, TTS, guard reconcile, WorkManager and SIM/cellular observers. */
    fun ensureBackgroundInitialized() {
        if (!backgroundInitStarted.compareAndSet(false, true)) return

        appScope.launch {
            settingsRepository.settingsFlow.collect { latest ->
                val isFirstEmission = !cachedSettingsLoaded
                cachedSettings = latest
                cachedSettingsLoaded = true
                if (isFirstEmission) {
                    runColdStartSafetySelfHeal(latest)
                }
            }
        }

        // No voice engine -> voice master switch defaults OFF; engine becomes ready -> turned ON again
        // (only if the guardian never changed it manually).
        appScope.launch {
            ttsManager.engineStatus.collect { st ->
                when (st) {
                    com.qingxiang.launcher.core.tts.TtsEngineStatus.READY ->
                        settingsRepository.syncTtsMasterWithEngine(engineReady = true)
                    com.qingxiang.launcher.core.tts.TtsEngineStatus.UNAVAILABLE,
                    com.qingxiang.launcher.core.tts.TtsEngineStatus.CHINESE_MISSING ->
                        settingsRepository.syncTtsMasterWithEngine(engineReady = false)
                    com.qingxiang.launcher.core.tts.TtsEngineStatus.INITIALIZING -> Unit
                }
            }
        }

        // Defer all Binder/WorkManager/TTS initialization off Application.onCreate() main thread
        appScope.launch {
            ttsManager.initializeAsync()
            guardCoordinator.reconcileMaintenanceState()
            MaintenanceRelockWorker.schedulePeriodicSelfHeal(this@QingxiangApp)
            registerMobileDataSimObservers()
        }
    }

    /**
     * Elder-alone fail-safe self-heal on cold boot:
     * 1. If DataStore was wiped/corrupted but Room already contains configured contacts or apps,
     *    automatically restore `isSetupCompleted = true` so an elder living alone is never stranded
     *    on the SetupWizard screen.
     * 2. If 2 rapid startup crashes occurred, fall back to safe vertical layout automatically.
     */
    private suspend fun runColdStartSafetySelfHeal(latest: LauncherSettings) {
        if (!latest.isSetupCompleted && !latest.hasPinConfigured) {
            val hasPersistedContent = runCatching {
                database.familyContactDao().getAll().isNotEmpty() ||
                    database.whitelistAppDao().getAll().isNotEmpty()
            }.getOrDefault(false)
            if (hasPersistedContent) {
                runCatching { settingsRepository.setSetupCompleted(true) }
            }
        }
        if (CrashLoopBreaker.currentLevel(this) == CrashRecoveryLevel.RESET_SAFE_LAYOUT &&
            latest.homeScrollDirection != HomeScrollDirection.VERTICAL
        ) {
            runCatching {
                settingsRepository.updateUiSettings(homeScrollDirection = HomeScrollDirection.VERTICAL)
            }
        }
    }

    /**
     * Real-time guards for SIM hot-swap / re-insertion and cellular network activation:
     * Even if the phone was initially configured with NO SIM card, inserting a SIM later
     * triggers immediate mobile-data lockdown while keeping voice calls & SMS intact.
     */
    private fun registerMobileDataSimObservers() {
        runCatching {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val cellularReq = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm?.registerNetworkCallback(
                cellularReq,
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        if (cachedSettings.isSetupCompleted &&
                            cachedSettings.guard.keepMobileDataOff &&
                            !cachedSettings.guard.isInMaintenance()
                        ) {
                            appScope.launch { guardCoordinator.onSimOrCellularStateChanged() }
                        }
                    }
                }
            )
        }

        val registerSubListener = {
            runCatching {
                val sm = getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
                val listener = object : SubscriptionManager.OnSubscriptionsChangedListener() {
                    private var initialized = false
                    override fun onSubscriptionsChanged() {
                        if (!initialized) {
                            initialized = true
                            return
                        }
                        if (cachedSettings.isSetupCompleted &&
                            cachedSettings.guard.keepMobileDataOff &&
                            !cachedSettings.guard.isInMaintenance()
                        ) {
                            appScope.launch { guardCoordinator.onSimOrCellularStateChanged() }
                        }
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    sm?.addOnSubscriptionsChangedListener(mainExecutor, listener)
                } else {
                    @Suppress("DEPRECATION")
                    sm?.addOnSubscriptionsChangedListener(listener)
                }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            registerSubListener()
        } else {
            Handler(Looper.getMainLooper()).post { registerSubListener() }
        }
    }

    override fun onTerminate() {
        ttsManager.shutdown()
        super.onTerminate()
    }
}
