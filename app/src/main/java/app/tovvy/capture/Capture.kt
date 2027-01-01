package app.tovvy.capture

import android.content.Context
import app.tovvy.data.Keys
import app.tovvy.data.PendingEvent
import app.tovvy.data.Beta
import app.tovvy.data.Prefs
import app.tovvy.data.TovvyDb
import app.tovvy.places.Places
import app.tovvy.work.Workers

/** Single entry point for every capture path: filter -> redact -> durable queue -> schedule upload. */
object Capture {
    private var appCtx: Context? = null
    private val redactor = Redactor(Keys::digest).apply { holderName = { appCtx?.let { Prefs(it).holderName } } }

    suspend fun sms(ctx: Context, sender: String?, body: String, sentAtMs: Long, path: String): Boolean {
        appCtx = ctx.applicationContext
        if (!Beta.captureAllowed(Prefs(ctx)) || !Filter.acceptSms(sender, body)) return false
        // Same id from live receiver and inbox scan (sender + SC timestamp + body) -> server sees a duplicate.
        val id = "sms:" + Keys.eventId("$sender|$sentAtMs|$body")
        return enqueue(ctx, PendingEvent(id, path, "sms", sender, sender ?: "", redactor.redact(body), sentAtMs))
    }

    suspend fun notification(ctx: Context, pkg: String, key: String, title: String, text: String, postedMs: Long,
                             smsCaptureActive: Boolean): Boolean {
        appCtx = ctx.applicationContext
        if (!Beta.captureAllowed(Prefs(ctx)) || !Filter.acceptNotification(pkg, title, text, smsCaptureActive)) return false
        val id = "ntf:" + Keys.eventId("$pkg|$key|$postedMs|$title|$text")
        val sender = if (pkg in Filter.SMS_APPS) title else null
        return enqueue(ctx, PendingEvent(id, "notification", pkg, sender, redactor.redact(title),
            redactor.redact(text), postedMs))
    }

    private suspend fun enqueue(ctx: Context, e: PendingEvent): Boolean {
        val added = TovvyDb.get(ctx).pending().insert(e) != -1L
        if (added) {
            Workers.uploadSoon(ctx)
            Places.onPayment(ctx, e.clientEventId, e.observedAtMs, e.body)   // A-4: once, only if opted in
        }
        return added
    }
}
