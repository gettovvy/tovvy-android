package app.tovvy.push

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.tovvy.R
import app.tovvy.data.Api
import app.tovvy.data.ApiException
import app.tovvy.data.Auth
import app.tovvy.data.Prefs
import app.tovvy.ui.MainActivity
import app.tovvy.ui.inr
import com.google.android.gms.tasks.Tasks
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * P-09 push. The server sends a content-free data message ({type: attention, count}); this app fetches the inbox
 * over our own API and builds the notification locally, so no amounts or names pass through Google.
 */
object Push {
    const val CHANNEL = "attention"
    const val EXTRA_TAB = "open_tab"
    private const val NOTIF_ID = 1001
    private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun createChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val ch = NotificationChannel(CHANNEL, "Needs your attention", NotificationManager.IMPORTANCE_DEFAULT)
            .apply { description = "Split suggestions and repayments to confirm" }
        ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
    }

    /** Send the current FCM token to the server if it (or the signed-in account) changed. Cheap to call often. */
    fun syncToken(ctx: Context) {
        val req = OneTimeWorkRequestBuilder<PushTokenWorker>().setConstraints(online)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES).build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("push_token", ExistingWorkPolicy.REPLACE, req)
    }

    fun fetchAndNotify(ctx: Context) {
        val req = OneTimeWorkRequestBuilder<AttentionWorker>().setConstraints(online)
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST).build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("attention", ExistingWorkPolicy.REPLACE, req)
    }

    /** Before sign-out: tell the server to forget this device's token, then rotate it locally. Best effort. */
    fun unregister(ctx: Context) {
        if (!Auth.configured) return
        runCatching { Api(Prefs(ctx)).pushToken(null) }
        runCatching { Tasks.await(FirebaseMessaging.getInstance().deleteToken(), 10, TimeUnit.SECONDS) }
        Prefs(ctx).sentPushKey = null
        NotificationManagerCompat.from(ctx).cancel(NOTIF_ID)
    }

    internal fun post(ctx: Context, title: String, text: String, tab: String = "Attention") {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val open = PendingIntent.getActivity(ctx, 0,
            Intent(ctx, MainActivity::class.java).putExtra(EXTRA_TAB, tab)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        // Lock screen shows only the generic version; amounts appear once unlocked.
        val public = NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Tovvy").setContentText("Something needs your attention").build()
        val n = NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(public)
            .setContentIntent(open).setAutoCancel(true).setOnlyAlertOnce(true).build()
        NotificationManagerCompat.from(ctx).notify(NOTIF_ID, n)
    }
}

class TovvyMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) = Push.syncToken(applicationContext)
    override fun onMessageReceived(message: RemoteMessage) {
        when (message.data["type"]) {
            "attention" -> Push.fetchAndNotify(applicationContext)
            "tip" -> {   // content-free: nothing to fetch for the notification itself (GTM copy)
                val n = message.data["count"]?.toIntOrNull() ?: 1
                Push.post(applicationContext, "Tovvy", if (n > 1) "$n new tips." else "1 new tip. Quick one.", tab = "Home")
            }
        }
    }
}

class PushTokenWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        if (!Auth.configured || (Auth.required && !Auth.signedIn)) return Result.success()
        val prefs = Prefs(applicationContext)
        return try {
            val token = Tasks.await(FirebaseMessaging.getInstance().token, 20, TimeUnit.SECONDS)
            val key = "${Auth.uid ?: prefs.devUid}:${token.hashCode()}"
            if (prefs.sentPushKey != key) {
                Api(prefs).pushToken(token)
                prefs.sentPushKey = key
            }
            Result.success()
        } catch (e: ApiException) {
            if (e.code in 500..599 || e.code == 401) Result.retry() else Result.failure()
        } catch (e: IOException) {
            Result.retry()
        } catch (e: Exception) {
            Result.retry()          // FCM not ready yet (e.g. Play services updating)
        }
    }
}

class AttentionWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result = try {
        val items = Api(Prefs(applicationContext)).inbox().items
        val first = items.firstOrNull()
        when {
            first == null -> {}
            items.size == 1 && first.kind == "split_suggestion" && first.transaction != null -> {
                val t = first.transaction
                Push.post(applicationContext, "${inr(t.amount_minor)}${t.counterparty?.let { " at $it" } ?: ""}",
                    "Was this shared? Tap to split it with friends.")
            }
            items.size == 1 -> Push.post(applicationContext, "Tovvy", "A repayment needs a quick check.")
            else -> Push.post(applicationContext, "Tovvy", "${items.size} things need your attention.")
        }
        Result.success()
    } catch (e: IOException) {
        if (runAttemptCount < 3) Result.retry() else Result.success()
    }
}
