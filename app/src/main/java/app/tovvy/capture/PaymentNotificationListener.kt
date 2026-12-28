package app.tovvy.capture

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import app.tovvy.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Sees every notification (OS permission is broad); keeps only allowlisted payment apps' money alerts. */
class PaymentNotificationListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val pkg = sbn.packageName
        val testPost = BuildConfig.DEBUG && pkg == "com.android.shell"      // adb-posted test notifications (debug only)
        if (pkg !in Filter.NOTIFICATION_APPS && !testPost) return          // discard everything else at once
        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val ex = n.extras
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT))
            ?.toString().orEmpty()
        if (text.isBlank()) return
        val smsActive = BuildConfig.SMS_CAPTURE && Sms.permitted(this)
        val asPkg = if (testPost) "net.one97.paytm" else pkg
        scope.launch { Capture.notification(applicationContext, asPkg, sbn.key, title, text, sbn.postTime, smsActive) }
    }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}
