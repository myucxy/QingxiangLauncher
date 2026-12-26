package com.qingxiang.launcher.core.call

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.qingxiang.launcher.QingxiangApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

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

                @Suppress("DEPRECATION")
                val hasNumberExtra = intent.hasExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
                @Suppress("DEPRECATION")
                val incomingNumber = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)

                // Hold a bounded 4s goAsync() lease so Android 14-16 App Freezer cannot freeze the
                // process mid-DB lookup before TTS starts speaking. When READ_CALL_LOG is granted
                // and the 1st broadcast omits EXTRA_INCOMING_NUMBER, defer 350ms so private/withheld
                // numbers still get announced if no 2nd broadcast arrives.
                val pending = goAsync()
                val deferForSecondBroadcast = hasCallLogPerm && !hasNumberExtra
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        withTimeoutOrNull(4_000L) {
                            app.incomingCallCoordinator.onPhoneRingingSuspend(
                                incomingNumber = incomingNumber,
                                initialDelayMs = if (deferForSecondBroadcast) 350L else 0L
                            )
                        }
                    } finally {
                        runCatching { pending.finish() }
                    }
                }
            }
        }
    }
}
