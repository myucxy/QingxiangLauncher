package com.qingxiang.launcher.core.call

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.qingxiang.launcher.QingxiangApp

class IncomingCallReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        val app = context.applicationContext as? QingxiangApp ?: return
        val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return

        when (state) {
            TelephonyManager.EXTRA_STATE_OFFHOOK,
            TelephonyManager.EXTRA_STATE_IDLE -> {
                app.incomingCallCoordinator.onPhoneAnsweredOrIdle()
            }

            TelephonyManager.EXTRA_STATE_RINGING -> {
                val hasCallLogPerm = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.READ_CALL_LOG
                ) == PackageManager.PERMISSION_GRANTED

                // On Android 9+, RINGING broadcasts twice when READ_CALL_LOG is granted:
                // 1st without EXTRA_INCOMING_NUMBER, 2nd milliseconds later WITH the number.
                // Skip the first empty broadcast so family calls are never mislabeled as unknown.
                @Suppress("DEPRECATION")
                val hasNumberExtra = intent.hasExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
                if (hasCallLogPerm && !hasNumberExtra) {
                    return
                }

                @Suppress("DEPRECATION")
                val incomingNumber = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
                app.incomingCallCoordinator.onPhoneRinging(incomingNumber)
            }
        }
    }
}
