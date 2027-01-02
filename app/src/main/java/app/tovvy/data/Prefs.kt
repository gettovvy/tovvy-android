package app.tovvy.data

import android.content.Context
import java.util.UUID

/** Small local settings. No financial content is stored here. */
class Prefs(ctx: Context) {
    val context: Context = ctx.applicationContext
    private val p = ctx.getSharedPreferences("tovvy", Context.MODE_PRIVATE)

    /** ADR-020: Firebase uid the server last said is invited to the beta; null = not (yet) known to be. */
    var approvedUid: String?
        get() = p.getString("approved_uid", null)
        set(v) = p.edit().putString("approved_uid", v).apply()
    /** ADR-020: true once any beta-access answer (or a sign-out) was seen; closes the pre-allowlist upgrade path. */
    var betaChecked: Boolean
        get() = p.getBoolean("beta_checked", false)
        set(v) = p.edit().putBoolean("beta_checked", v).apply()

    /** One id per install. Synchronized + commit: first-launch workers and UI race to create it. */
    val deviceId: String
        get() = synchronized(LOCK) {
            p.getString("device_id", null) ?: UUID.randomUUID().toString().also { p.edit().putString("device_id", it).commit() }
        }
    var onboarded: Boolean
        get() = p.getBoolean("onboarded", false)
        set(v) = p.edit().putBoolean("onboarded", v).apply()
    var welcomeSeen: Boolean
        get() = p.getBoolean("welcome_seen", false)
        set(v) = p.edit().putBoolean("welcome_seen", v).apply()
    var firstTipShown: Boolean
        get() = p.getBoolean("first_tip_shown", false)
        set(v) = p.edit().putBoolean("first_tip_shown", v).apply()
    /** "system" (default) | "light" | "dark". */
    var themeMode: String
        get() = p.getString("theme_mode", null) ?: "system"
        set(v) = p.edit().putString("theme_mode", v).apply()
    var paytmHintHidden: Boolean
        get() = p.getBoolean("paytm_hint_hidden", false)
        set(v) = p.edit().putBoolean("paytm_hint_hidden", v).apply()
    var capturePaused: Boolean
        get() = p.getBoolean("paused", false)
        set(v) = p.edit().putBoolean("paused", v).apply()
    var smsWatermarkMs: Long
        get() = p.getLong("sms_watermark", 0L)
        set(v) = p.edit().putLong("sms_watermark", v).apply()
    var lastSyncMs: Long
        get() = p.getLong("last_sync", 0L)
        set(v) = p.edit().putLong("last_sync", v).apply()
    /** Privacy-notice version the user accepted; null = not consented (or withdrawn). Server is authoritative. */
    var consentedVersion: String?
        get() = p.getString("consented_version", null)
        set(v) = p.edit().putString("consented_version", v).apply()
    fun clearAll() = p.edit().clear().apply()
    /** A-4 location (server is authoritative via consent; this mirrors it for capture-time decisions). */
    /** Own full name from Google sign-in, used only on the phone to redact it to [ACCOUNT_HOLDER] (QA-19). */
    var holderName: String?
        get() = p.getString("holder_name", null)
        set(v) = p.edit().putString("holder_name", v).apply()
    var locationOn: Boolean
        get() = p.getBoolean("location_on", false)
        set(v) = p.edit().putBoolean("location_on", v).apply()
    var autoTag: Boolean
        get() = p.getBoolean("auto_tag", false)
        set(v) = p.edit().putBoolean("auto_tag", v).apply()
    var locationAsked: Boolean
        get() = p.getBoolean("location_asked", false)
        set(v) = p.edit().putBoolean("location_asked", v).apply()
    /** Fresh payments waiting for a location (client_event_id to observed ms). Only ids and times, no content. */
    @Synchronized fun addRecentPayment(id: String, at: Long) {
        val keep = recentPayments().filter { System.currentTimeMillis() - it.second < 20 * 60_000L && it.first != id } + (id to at)
        p.edit().putString("recent_payments", keep.joinToString(";") { "${it.first}|${it.second}" }).commit()
    }
    fun recentPayments(): List<Pair<String, Long>> = (p.getString("recent_payments", "") ?: "").split(";")
        .mapNotNull { e -> e.split("|").takeIf { it.size == 2 }?.let { it[0] to (it[1].toLongOrNull() ?: return@mapNotNull null) } }
    @Synchronized fun clearRecentPayments(ids: List<String>) {
        val keep = recentPayments().filter { it.first !in ids }
        p.edit().putString("recent_payments", keep.joinToString(";") { "${it.first}|${it.second}" }).commit()
    }
    /** "<uid>:<token hash>" last registered with the server, so token sync only calls the API on change. */
    var sentPushKey: String?
        get() = p.getString("sent_push_key", null)
        set(v) = p.edit().putString("sent_push_key", v).apply()
    /** Debug builds only: identity for the dev server. Replaced by Firebase ID tokens in beta (A-1). */
    val devUid: String get() = "dev-$deviceId"

    private companion object { val LOCK = Any() }
}
