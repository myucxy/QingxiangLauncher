package com.qingxiang.launcher.core.guard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.CarrierConfigManager
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.qingxiang.launcher.QingxiangApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

class MaintenanceRelockWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? QingxiangApp ?: return Result.success()
        app.guardCoordinator.reconcileMaintenanceState()
        return Result.success()
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "qingxiang_maintenance_relock"
        private const val PERIODIC_HEAL_WORK_NAME = "qingxiang_periodic_guard_heal"

        fun scheduleRelock(context: Context, delayMs: Long) {
            val safeDelay = delayMs.coerceAtLeast(1_000L)
            val request = OneTimeWorkRequestBuilder<MaintenanceRelockWorker>()
                .setInitialDelay(safeDelay, TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.REPLACE, request)
        }

        fun cancelRelock(context: Context) {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK_NAME)
        }

        /** Lightweight periodic health watchdog (every 6h) to auto-heal dropped Root/DPC guards. */
        fun schedulePeriodicSelfHeal(context: Context) {
            val request = PeriodicWorkRequestBuilder<MaintenanceRelockWorker>(6L, TimeUnit.HOURS)
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniquePeriodicWork(
                    PERIODIC_HEAL_WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request
                )
        }
    }
}

/**
 * Ensures expired maintenance windows are immediately re-locked after device reboot or app update,
 * and enforces default-off mobile data whenever a SIM card is inserted, swapped, or carrier config loads.
 */
class MaintenanceBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val isBootOrUpdate = action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED
        val isSimEvent = when (action) {
            CarrierConfigManager.ACTION_CARRIER_CONFIG_CHANGED -> true
            ACTION_SIM_STATE_CHANGED -> {
                val simState = intent.getStringExtra("ss").orEmpty()
                simState.isBlank() || simState == "LOADED" || simState == "READY"
            }
            else -> false
        }
        if (!isBootOrUpdate && !isSimEvent) return

        val app = context.applicationContext as? QingxiangApp ?: return
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                if (isBootOrUpdate) {
                    app.guardCoordinator.reconcileMaintenanceState()
                } else {
                    app.guardCoordinator.onSimOrCellularStateChanged()
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val ACTION_SIM_STATE_CHANGED = "android.intent.action.SIM_STATE_CHANGED"
    }
}
