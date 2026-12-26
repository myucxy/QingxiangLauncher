package com.qingxiang.launcher.core.call

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.qingxiang.launcher.QingxiangApp

class WeChatCallNotificationListener : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn ?: return
        if (notification.packageName != WECHAT_PACKAGE) return

        val extras = notification.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()

        (applicationContext as? QingxiangApp)
            ?.incomingCallCoordinator
            ?.onWeChatNotificationPosted(notification.key, title, text)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val removed = sbn ?: return
        if (removed.packageName != WECHAT_PACKAGE) return
        (applicationContext as? QingxiangApp)
            ?.incomingCallCoordinator
            ?.onWeChatNotificationRemoved(removed.key)
    }

    override fun onListenerDisconnected() {
        // Clear any stale notification key so Accessibility fallback is never permanently suppressed
        (applicationContext as? QingxiangApp)
            ?.incomingCallCoordinator
            ?.stopWeChatAnnouncement()
        super.onListenerDisconnected()
    }

    companion object {
        const val WECHAT_PACKAGE = "com.tencent.mm"
    }
}
