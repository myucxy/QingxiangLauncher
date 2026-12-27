package com.qingxiang.launcher.core.guard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.telephony.CarrierConfigManager
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.qingxiang.launcher.QingxiangApp
import java.util.concurrent.TimeUnit

class MaintenanceRelockWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? QingxiangApp ?: return Result.success()
        when (inputData.getString(KEY_ACTION)) {
            ACTION_SIM_GUARD -> app.guardCoordinator.onSimOrCellularStateChanged()
            else -> app.guardCoordinator.reconcileMaintenanceState()
        }
        return Result.success()
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "qingxiang_maintenance_relock"
        private const val UNIQUE_BOOT_WORK_NAME = "qingxiang_boot_reconcile"
        private const val UNIQUE_SIM_WORK_NAME = "qingxiang_sim_data_guard"
        private const val PERIODIC_HEAL_WORK_NAME = "qingxiang_periodic_guard_heal"
        private const val KEY_ACTION = "action"
        private const val ACTION_RECONCILE = "reconcile"
        private const val ACTION_SIM_GUARD = "sim_guard"

        fun scheduleRelock(context: Context, delayMs: Long) {
            val safeDelay = delayMs.coerceAtLeast(1_000L)
            val request = OneTimeWorkRequestBuilder<MaintenanceRelockWorker>()
                .setInputData(Data.Builder().putString(KEY_ACTION, ACTION_RECONCILE).build())
                .setInitialDelay(safeDelay, TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.REPLACE, request)
        }

        fun cancelRelock(context: Context) {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK_NAME)
        }

        /**
         * Expedited work on API 29-30 requires a foreground service (getForegroundInfo) which this worker does not
         * provide; only API 31+ uses native expedited JobScheduler jobs. Older phones run it as a normal job.
         */
        private fun <B : androidx.work.WorkRequest.Builder<B, *>> B.expeditedOnS(): B {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            }
            return this
        }

        /** Enqueues immediate background reconciliation so BroadcastReceiver never hits the 10s goAsync ANR limit. */
        fun enqueueImmediateReconcile(context: Context) {
            val request = OneTimeWorkRequestBuilder<MaintenanceRelockWorker>()
                .setInputData(Data.Builder().putString(KEY_ACTION, ACTION_RECONCILE).build())
                .expeditedOnS()
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(UNIQUE_BOOT_WORK_NAME, ExistingWorkPolicy.REPLACE, request)
        }

        /** Enqueues immediate SIM/cellular mobile-data guard enforcement off the BroadcastReceiver thread. */
        fun enqueueImmediateSimGuard(context: Context) {
            val request = OneTimeWorkRequestBuilder<MaintenanceRelockWorker>()
                .setInputData(Data.Builder().putString(KEY_ACTION, ACTION_SIM_GUARD).build())
                .expeditedOnS()
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(UNIQUE_SIM_WORK_NAME, ExistingWorkPolicy.REPLACE, request)
        }

        /** Lightweight periodic health watchdog (every 6h) to auto-heal dropped Root/DPC guards. */
        fun schedulePeriodicSelfHeal(context: Context) {
            val request = PeriodicWorkRequestBuilder<MaintenanceRelockWorker>(6L, TimeUnit.HOURS)
                .setInputData(Data.Builder().putString(KEY_ACTION, ACTION_RECONCILE).build())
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
 * Delegates all Root/IO work to expedited WorkManager jobs so onReceive returns in <5ms with zero ANR risk.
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

        runCatching {
            if (isBootOrUpdate) {
                MaintenanceRelockWorker.enqueueImmediateReconcile(context)
            } else {
                MaintenanceRelockWorker.enqueueImmediateSimGuard(context)
            }
        }
    }

    companion object {
        private const val ACTION_SIM_STATE_CHANGED = "android.intent.action.SIM_STATE_CHANGED"
    }
}
