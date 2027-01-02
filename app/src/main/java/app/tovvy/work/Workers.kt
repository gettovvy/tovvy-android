package app.tovvy.work

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.tovvy.BuildConfig
import app.tovvy.capture.Sms
import app.tovvy.data.Api
import app.tovvy.data.Beta
import app.tovvy.data.ApiException
import app.tovvy.data.EventIn
import app.tovvy.data.Heartbeat
import app.tovvy.data.Prefs
import app.tovvy.data.TovvyDb
import java.io.IOException
import java.util.concurrent.TimeUnit

object Workers {
    private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun uploadSoon(ctx: Context) {
        val req = OneTimeWorkRequestBuilder<UploadWorker>().setConstraints(online)
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("upload", ExistingWorkPolicy.APPEND_OR_REPLACE, req)
    }

    fun schedulePeriodic(ctx: Context) {
        val wm = WorkManager.getInstance(ctx)
        wm.enqueueUniquePeriodicWork("inbox_scan", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<InboxScanWorker>(15, TimeUnit.MINUTES).build())
        wm.enqueueUniquePeriodicWork("heartbeat", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<HeartbeatWorker>(6, TimeUnit.HOURS).setConstraints(online).build())
        wm.enqueueUniquePeriodicWork("upload_sweep", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<UploadWorker>(1, TimeUnit.HOURS).setConstraints(online).build())
    }
}

/** Drains the queue in batches. Accepted/duplicate/rejected rows leave; network/server errors retry later. */
class UploadWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        val dao = TovvyDb.get(applicationContext).pending()
        val prefs = Prefs(applicationContext)
        val api = Api(prefs)
        repeat(20) {
            val batch = dao.oldest(50)
            if (batch.isEmpty()) return Result.success()
            try {
                val res = api.upload(batch.map {
                    EventIn(it.clientEventId, it.capturePath, it.sourcePackage, it.sender, it.title, it.body,
                        Api.iso(it.observedAtMs))
                })
                dao.delete(res.results.map { it.client_event_id })   // accepted, duplicate or permanently rejected
                prefs.lastSyncMs = System.currentTimeMillis()
            } catch (e: ApiException) {
                dao.bump(batch.map { it.clientEventId })
                return if (e.code == 422) { dao.delete(batch.map { it.clientEventId }); Result.success() }
                else Result.retry()
            } catch (e: IOException) {
                return Result.retry()
            }
        }
        return Result.success()
    }
}

class InboxScanWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result { Sms.scanInbox(applicationContext); return Result.success() }
}

class HeartbeatWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result = try {
        sendHeartbeat(applicationContext); Result.success()
    } catch (e: IOException) { Result.retry() }
}

fun captureState(ctx: Context): Triple<Boolean, Boolean?, Boolean> {
    val listener = ctx.packageName in NotificationManagerCompat.getEnabledListenerPackages(ctx)
    val sms = if (BuildConfig.SMS_CAPTURE) Sms.permitted(ctx) else null
    return Triple(listener, sms, Prefs(ctx).capturePaused)
}

suspend fun sendHeartbeat(ctx: Context) {
    val prefs = Prefs(ctx)
    if (prefs.approvedUid == null && !Beta.legacy(prefs)) return     // QA-63: nothing to report before beta approval
    val (listener, sms, paused) = captureState(ctx)
    Api(prefs).heartbeat(Heartbeat(Api(prefs).device, listener, sms, "none",
        TovvyDb.get(ctx).pending().count(), paused))
}
