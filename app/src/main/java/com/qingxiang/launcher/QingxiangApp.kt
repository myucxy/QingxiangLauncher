package com.qingxiang.launcher

import android.app.Application
import com.qingxiang.launcher.core.call.IncomingCallCoordinator
import com.qingxiang.launcher.core.call.PhoneDialer
import com.qingxiang.launcher.core.guard.GuardCoordinator
import com.qingxiang.launcher.core.guard.MaintenanceRelockWorker
import com.qingxiang.launcher.core.guard.dpc.DpcPolicyController
import com.qingxiang.launcher.core.guard.root.RootPolicyController
import com.qingxiang.launcher.core.rom.LunarisSeniorOptimizer
import com.qingxiang.launcher.core.tts.TtsManager
import com.qingxiang.launcher.core.update.ManualUpdateManager
import com.qingxiang.launcher.core.wechat.WeChatDirectIntentHelper
import com.qingxiang.launcher.data.avatar.AvatarStorageManager
import com.qingxiang.launcher.data.db.QingxiangDatabase
import com.qingxiang.launcher.data.prefs.LauncherSettings
import com.qingxiang.launcher.data.prefs.SettingsRepository
import com.qingxiang.launcher.data.repo.InstalledAppScanner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class QingxiangApp : Application() {

    internal val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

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

    override fun onCreate() {
        super.onCreate()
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
        lunarisSeniorOptimizer = LunarisSeniorOptimizer(packageName)
        manualUpdateManager = ManualUpdateManager(this)
        weChatDirectIntentHelper = WeChatDirectIntentHelper(this)

        appScope.launch {
            settingsRepository.settingsFlow.collect { latest ->
                cachedSettings = latest
            }
        }
        appScope.launch {
            guardCoordinator.reconcileMaintenanceState()
        }
        MaintenanceRelockWorker.schedulePeriodicSelfHeal(this)
    }

    override fun onTerminate() {
        ttsManager.shutdown()
        super.onTerminate()
    }
}
