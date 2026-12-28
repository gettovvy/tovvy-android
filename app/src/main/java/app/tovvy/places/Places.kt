package app.tovvy.places

import android.Manifest
import android.annotation.SuppressLint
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
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.tovvy.R
import app.tovvy.data.Api
import app.tovvy.data.ApiException
import app.tovvy.data.LocationPost
import app.tovvy.data.Prefs
import app.tovvy.ui.MainActivity
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.android.gms.tasks.Tasks
import java.io.IOException
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * A-4: where you were when you paid. One location reading per payment, never tracking:
 * - default ("while using the app"): Tovvy posts "₹X paid. Tap to save where you are."; tapping (or opening the app
 *   within 10 minutes of the payment) reads the location once in the foreground and sends it for those payments
 * - optional "tag automatically" (Android's "Allow all the time"): a background job reads it once per payment
 * Coordinates go only to Tovvy's server (rounded there to ~11 m) and are never sent to the AI.
 */
object Places {
    const val EXTRA_TAG = "tag_places"
    private const val CHANNEL = "places"
    private const val NOTIF_ID = 2001
    const val FRESH_MS = 10 * 60_000L
    private val AMOUNT = Regex("(?:₹|\\bRs\\.?|\\bINR)\\s?([\\d,]+(?:\\.\\d{1,2})?)", RegexOption.IGNORE_CASE)
    private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun foregroundGranted(ctx: Context) = listOf(Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION).any {
        ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED
    }

    fun backgroundGranted(ctx: Context) = Build.VERSION.SDK_INT < 29 ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun createChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Save where you paid", NotificationManager.IMPORTANCE_LOW)
                .apply { description = "A quiet nudge after a payment, so Tovvy can learn your places" })
    }

    /** Called by Capture for each newly queued, fresh payment alert. */
    fun onPayment(ctx: Context, clientEventId: String, observedAtMs: Long, text: String) {
        val p = Prefs(ctx)
        if (!p.locationOn || System.currentTimeMillis() - observedAtMs > FRESH_MS) return
        p.addRecentPayment(clientEventId, observedAtMs)
        when {
            p.autoTag && foregroundGranted(ctx) && backgroundGranted(ctx) ->
                enqueue(ctx, clientEventId, observedAtMs, null, "auto")
            foregroundGranted(ctx) -> nudge(ctx, AMOUNT.find(text)?.groupValues?.get(1))
        }
    }

    private fun nudge(ctx: Context, amount: String?) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val open = PendingIntent.getActivity(ctx, 1,
            Intent(ctx, MainActivity::class.java).putExtra(EXTRA_TAG, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(if (amount != null) "₹$amount paid" else "Payment noticed")
            .setContentText("Tap to save where you are.")
            .setContentIntent(open).setAutoCancel(true).setOnlyAlertOnce(true)
            .setTimeoutAfter(FRESH_MS)                       // after 10 minutes the place would be wrong anyway
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build()
        NotificationManagerCompat.from(ctx).notify(NOTIF_ID, n)
    }

    /** Foreground path (notification tap or app open): one reading, sent for every fresh untagged payment. */
    @SuppressLint("MissingPermission")
    fun tagRecent(ctx: Context, source: String): Int {
        val p = Prefs(ctx)
        if (!p.locationOn || !foregroundGranted(ctx)) return 0
        val due = p.recentPayments().filter { System.currentTimeMillis() - it.second <= FRESH_MS }
        if (due.isEmpty()) return 0
        val loc = runCatching {
            Tasks.await(LocationServices.getFusedLocationProviderClient(ctx)
                .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, CancellationTokenSource().token), 15, TimeUnit.SECONDS)
        }.getOrNull() ?: return 0
        due.forEach { (id, at) -> enqueue(ctx, id, at, doubleArrayOf(loc.latitude, loc.longitude, loc.accuracy.toDouble(),
            loc.time.toDouble()), source) }
        p.clearRecentPayments(due.map { it.first })
        NotificationManagerCompat.from(ctx).cancel(NOTIF_ID)
        return due.size
    }

    private fun enqueue(ctx: Context, id: String, observedAtMs: Long, fix: DoubleArray?, source: String) {
        val data = workDataOf("id" to id, "observed" to observedAtMs, "source" to source,
            "lat" to (fix?.get(0) ?: Double.NaN), "lon" to (fix?.get(1) ?: Double.NaN),
            "acc" to (fix?.get(2) ?: Double.NaN), "time" to (fix?.get(3)?.toLong() ?: 0L))
        val req = OneTimeWorkRequestBuilder<LocateWorker>().setInputData(data).setConstraints(online)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("locate:$id", ExistingWorkPolicy.REPLACE, req)
    }
}

/** Sends one reading; in auto mode it reads the location itself (background, "Allow all the time"). */
class LocateWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    @SuppressLint("MissingPermission")
    override suspend fun doWork(): Result {
        val id = inputData.getString("id") ?: return Result.failure()
        var lat = inputData.getDouble("lat", Double.NaN)
        var lon = inputData.getDouble("lon", Double.NaN)
        var acc = inputData.getDouble("acc", Double.NaN)
        var time = inputData.getLong("time", 0L)
        if (lat.isNaN()) {                                   // auto mode: read it now
            if (!Places.foregroundGranted(applicationContext) || !Places.backgroundGranted(applicationContext)) return Result.success()
            val loc = runCatching {
                Tasks.await(LocationServices.getFusedLocationProviderClient(applicationContext)
                    .getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, CancellationTokenSource().token), 20, TimeUnit.SECONDS)
            }.getOrNull() ?: return Result.success()
            lat = loc.latitude; lon = loc.longitude; acc = loc.accuracy.toDouble(); time = loc.time
        }
        val api = Api(Prefs(applicationContext))
        return try {
            api.postLocation(LocationPost(api.device, id, lat, lon, acc, Instant.ofEpochMilli(time).toString(),
                inputData.getString("source") ?: "tap"))
            Result.success()
        } catch (e: ApiException) {
            // 404: the payment alert hasn't uploaded yet -> retry; 403/422: no consent or stale/vague -> drop
            if (e.code == 404 || e.code >= 500 || e.code == 401) (if (runAttemptCount < 8) Result.retry() else Result.success())
            else Result.success()
        } catch (e: IOException) {
            Result.retry()
        }
    }
}
