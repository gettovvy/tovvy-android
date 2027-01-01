package app.tovvy.capture

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.core.content.ContextCompat
import app.tovvy.BuildConfig
import app.tovvy.data.Beta
import app.tovvy.data.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object Sms {
    fun permitted(ctx: Context): Boolean = BuildConfig.SMS_CAPTURE &&
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED &&
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED

    /**
     * Inbox reconciliation: catches messages missed while the app was killed/offline. Starts from the last
     * watermark (first run: last 3 days only — no historical import without explicit consent).
     */
    suspend fun scanInbox(ctx: Context): Int {
        if (!permitted(ctx)) return 0
        val prefs = Prefs(ctx)
        if (!Beta.captureAllowed(prefs)) {     // paused/withdrawn/not invited: never backfill this period later
            prefs.smsWatermarkMs = System.currentTimeMillis()
            return 0
        }
        val since = prefs.smsWatermarkMs.takeIf { it > 0 } ?: (System.currentTimeMillis() - 3 * 86_400_000L)
        var newest = since
        var added = 0
        ctx.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.DATE_SENT),
            "${Telephony.Sms.DATE} > ?", arrayOf(since.toString()), "${Telephony.Sms.DATE} ASC",
        )?.use { c ->
            while (c.moveToNext()) {
                val sender = c.getString(0)
                val body = c.getString(1) ?: continue
                val date = c.getLong(2)
                val sent = c.getLong(3).takeIf { it > 0 } ?: date
                if (Capture.sms(ctx, sender, body, sent, "sms_inbox")) added++
                if (date > newest) newest = date
            }
        }
        prefs.smsWatermarkMs = newest
        return added
    }
}

/** Live SMS. Declared only in the beta flavor manifest. Multipart messages are joined before filtering. */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION || !Sms.permitted(ctx)) return
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        val sender = parts.firstOrNull()?.originatingAddress
        val body = parts.joinToString("") { it.messageBody.orEmpty() }
        val sentAt = parts.firstOrNull()?.timestampMillis ?: System.currentTimeMillis()
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try { Capture.sms(ctx.applicationContext, sender, body, sentAt, "sms_receiver") } finally { pending.finish() }
        }
    }
}
