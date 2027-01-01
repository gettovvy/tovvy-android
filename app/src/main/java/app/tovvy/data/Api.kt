package app.tovvy.data

import app.tovvy.BuildConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import okhttp3.CertificatePinner
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URI
import java.time.Instant
import java.util.concurrent.TimeUnit

class ApiException(val code: Int, val error: String?) : IOException("HTTP $code ${error ?: ""}")

@Serializable data class DeviceIn(val client_device_id: String, val platform: String, val app_version: String)
@Serializable data class EventIn(
    val client_event_id: String, val capture_path: String, val source_package: String?, val sender: String?,
    val title: String, val body: String, val observed_at: String,
)
@Serializable data class CaptureConsent(val granted: Boolean, val version: String? = null, val at: String? = null)
@Serializable data class Me(val consent_version_required: String, val capture_consent: CaptureConsent,
                            val capture_allowed: Boolean)
@Serializable data class ConsentIn(val purpose: String, val version: String, val granted: Boolean)
@Serializable data class DeleteIn(val confirm: String)
@Serializable data class StatementRowIn(
    val occurred_at: String, val direction: String, val amount_minor: Long, val status: String = "successful",
    val counterparty: String? = null, val payee_token: String? = null, val account_token: String? = null,
    val ref_token: String? = null, val tag: String? = null, val occurrence: Int = 1,
)
@Serializable data class ImportIn(val device: DeviceIn, val source: String, val file_sha256: String?,
                                  val rows: List<StatementRowIn>)
@Serializable data class ImportOut(val id: String, val rows_total: Int, val rows_new: Int, val rows_duplicate: Int,
                                   val processing: Int, val matched_existing: Int, val backfilled: Int, val skipped: Int)
@Serializable data class LocationPost(val device: DeviceIn, val client_event_id: String, val lat: Double,
                                      val lon: Double, val accuracy_m: Double, val sampled_at: String, val source: String)
@Serializable data class PushTokenIn(val device: DeviceIn, val token: String?)
@Serializable data class EventBatch(val device: DeviceIn, val events: List<EventIn>)
@Serializable data class EventResult(val client_event_id: String, val status: String, val reason: String? = null)
@Serializable data class BatchResult(val results: List<EventResult>)
@Serializable data class Heartbeat(
    val device: DeviceIn, val notification_access: Boolean, val sms_permission: Boolean?,
    val location_permission: String? = "none", val queue_backlog: Int, val capture_paused: Boolean,
)
@Serializable data class Txn(
    val id: String, val kind: String, val direction: String, val status: String, val amount_minor: Long,
    val currency: String, val occurred_at: String, val counterparty: String? = null, val category: String,
    val counts_as_spend: Boolean, val user_excluded: Boolean, val version: Int,
    val user_share_minor: Long? = null, val place: String? = null,
)
@Serializable data class SpendTxn(
    val id: String, val kind: String, val direction: String, val status: String, val amount_minor: Long,
    val currency: String, val occurred_at: String, val counterparty: String? = null, val category: String,
    val counts_as_spend: Boolean, val user_excluded: Boolean, val version: Int, val share_minor: Long,
) {
    fun toTxn() = Txn(id, kind, direction, status, amount_minor, currency, occurred_at, counterparty, category,
        counts_as_spend, user_excluded, version)
}
@Serializable data class SpendPage(val category: String, val month: String, val total_minor: Long, val count: Int,
                                   val items: List<SpendTxn>)
@Serializable data class Corrected(val id: String, val version: Int, val category: String,
                                   val rule_ids: List<String> = emptyList(), val applied_to_others: Int = 0)
@Serializable data class TipOut(
    val id: String, val type: String, val title: String, val body: String, val action: String? = null,
    val saving_minor: Long? = null, val state: String, val week: String, val created_at: String,
    val facts: JsonObject = JsonObject(emptyMap()),
)
@Serializable data class SnapItem(val type: String, val text: String)
@Serializable data class Snapshot(val items: List<SnapItem> = emptyList(), val days: Int = 0, val since: String? = null)
@Serializable data class TipsList(val items: List<TipOut>, val muted: List<String>, val types: List<String>)
@Serializable data class TipEvidence(val id: String, val occurred_at: String, val amount_minor: Long,
                                     val counterparty: String? = null, val category: String)
@Serializable data class TipDetail(
    val id: String, val type: String, val title: String, val body: String, val action: String? = null,
    val saving_minor: Long? = null, val state: String, val method: String, val evidence: List<TipEvidence>,
    val facts: JsonObject = JsonObject(emptyMap()),
)
@Serializable data class PlaceOut(val id: String, val name: String, val lat: Double, val lon: Double,
                                  val category: String? = null, val payments: Int = 0, val total_minor: Long = 0)
@Serializable data class SpotOut(val lat: Double, val lon: Double, val payments: Int, val total_minor: Long,
                                 val payees: List<String> = emptyList())
@Serializable data class PlacesOut(val days: Int = 30, val items: List<PlaceOut>, val spots: List<SpotOut> = emptyList())
@Serializable data class TxnPage(val items: List<Txn>, val next_cursor: String? = null)
@Serializable data class Evidence(val decision: String, val source_family: String, val observed_at: String,
                                  val title: String, val body: String)
@Serializable data class TxnDetail(
    val id: String, val kind: String, val direction: String, val status: String, val amount_minor: Long,
    val currency: String, val occurred_at: String, val counterparty: String? = null, val category: String,
    val counts_as_spend: Boolean, val user_excluded: Boolean, val version: Int, val evidence: List<Evidence>,
    val split: SplitRef? = null, val location: TxnLocation? = null,
)
@Serializable data class SplitRef(val split_id: String, val user_share_minor: Long, val total_minor: Long)
@Serializable data class TxnLocation(val lat: Double, val lon: Double, val accuracy_m: Int, val source: String,
                                     val place: String? = null)
@Serializable data class Dashboard(
    val month: String, val observed_spend_minor: Long, val personal_spend_minor: Long, val payments: Int,
    val credits_minor: Long, val reimbursements_minor: Long, val pending: Int,
    val by_category_minor: Map<String, Long>, val coverage_note: String, val picture: Picture? = null,
)
@Serializable data class PictureCat(val category: String, val minor: Long, val payments: Int,
                                    val prev_minor: Long? = null, val change_minor: Long? = null,
                                    val change_pct: Int? = null)
@Serializable data class Highlight(val category: String, val direction: String, val change_minor: Long)
@Serializable data class Picture(val month: String, val is_current: Boolean, val compared_with: String? = null,
                                 val total_minor: Long, val prev_total_minor: Long? = null,
                                 val change_minor: Long? = null, val categories: List<PictureCat>,
                                 val highlights: List<Highlight>)
@Serializable data class Health(val warnings: List<String>, val processing_backlog: Int, val coverage_note: String)
@Serializable data class Obl(val id: String, val person: String, val direction: String, val principal_minor: Long,
                             val remaining_minor: Long, val state: String, val note: String? = null)
@Serializable data class PersonSummary(val person_id: String, val name: String, val owes_you_minor: Long,
                                       val you_owe_minor: Long, val open: List<Obl>, val settled_count: Int)
@Serializable data class People(val people: List<PersonSummary>, val total_owed_to_you_minor: Long,
                                val total_you_owe_minor: Long)
@Serializable data class IvTxn(val id: String, val amount_minor: Long, val counterparty: String? = null,
                               val occurred_at: String, val category: String)
@Serializable data class Intervention(val id: String, val kind: String, val reason: JsonObject, val transaction: IvTxn? = null)
@Serializable data class Inbox(val items: List<Intervention>)
@Serializable data class Participant(val name: String)
@Serializable data class SplitIn(val transaction_id: String, val participants: List<Participant>, val method: String = "equal")
@Serializable data class ChatIn(val question: String, val actions: Boolean)   // always sent: this build shows Confirm cards
@Serializable data class ChatItem(val id: String, val occurred_at: String, val payee: String? = null,
                                  val amount_minor: Long, val user_share_minor: Long? = null,
                                  val direction: String = "debit", val category: String)
/** ADR-019: a change Tovvy proposes. Nothing changes until the user taps Confirm (single use, 15 minutes). */
@Serializable data class ChatProposal(val id: String, val kind: String, val summary: String,
                                      val items: List<ChatItem> = emptyList(), val payments_count: Int = 0,
                                      val total_minor: Long = 0, val category: String? = null, val expires_at: String)
/** P-15: [answer] is phrased from [items]/facts the server computed; numbers never come from the model. */
@Serializable data class ChatOut(val answer: String, val intent: String, val items: List<ChatItem> = emptyList(),
                                 val phrased_by: String = "template", val proposal: ChatProposal? = null)
@Serializable data class ChatActionOut(val proposal_id: String, val message: String = "Done.",
                                       val rule_ids: List<String> = emptyList(), val split_id: String? = null,
                                       val settlement_id: String? = null)
@Serializable data class ChatPast(val at: String, val question: String, val answer: String, val intent: String,
                                  val items: List<ChatItem> = emptyList())
@Serializable data class ChatHistory(val items: List<ChatPast> = emptyList(), val keep_days: Int = 30)
@Serializable data class SplitOut(val split_id: String, val share_text: String, val user_share_minor: Long)

class Api(private val prefs: Prefs) {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val jsonType = "application/json".toMediaType()
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS)
        .apply {
            if (BuildConfig.API_PIN.isNotEmpty()) {
                certificatePinner(CertificatePinner.Builder().add(URI(BuildConfig.API_BASE).host, BuildConfig.API_PIN).build())
            }
        }.build()

    val device get() = DeviceIn(prefs.deviceId, "android-${android.os.Build.VERSION.SDK_INT}", BuildConfig.VERSION_NAME)

    private fun token(forceRefresh: Boolean = false): String =
        if (BuildConfig.DEV_AUTH) "dev:${prefs.devUid}" + BuildConfig.DEV_EMAIL.let { if (it.isEmpty()) "" else "|$it" }
        else Auth.idToken(forceRefresh)

    private inline fun <reified T> call(method: String, path: String, body: String? = null): T {
        val text = text(method, path, body)
        if (T::class == Unit::class) return Unit as T
        return json.decodeFromString(text)
    }

    private fun text(method: String, path: String, body: String?): String = try {
        send(method, path, body, refresh = false)
    } catch (e: ApiException) {
        // A cached ID token can be revoked or skewed; refresh once before giving up.
        if (e.code != 401 || BuildConfig.DEV_AUTH || e.error?.contains("reauth_required") == true) throw e
        send(method, path, body, refresh = true)
    }

    private fun send(method: String, path: String, body: String?, refresh: Boolean): String {
        val rb = body?.toRequestBody(jsonType) ?: if (method == "GET") null else "{}".toRequestBody(jsonType)
        val req = Request.Builder().url(BuildConfig.API_BASE + path).method(method, rb)
            .header("Authorization", "Bearer ${token(refresh)}").build()
        http.newCall(req).execute().use { r ->
            val text = r.body.string()
            if (!r.isSuccessful) {
                val code = runCatching { json.parseToJsonElement(text).let { (it as JsonObject)["detail"].toString() } }.getOrNull()
                if (r.code == 403 && code?.contains("not_invited") == true) Beta.notInvited(prefs)
                throw ApiException(r.code, code)
            }
            return text
        }
    }

    fun upload(events: List<EventIn>): BatchResult = call("POST", "/v1/events:batch", json.encodeToString(EventBatch(device, events)))
    fun importStatement(source: String, fileSha: String?, rows: List<StatementRowIn>): ImportOut =
        call("POST", "/v1/imports", json.encodeToString(ImportIn(device, source, fileSha, rows)))
    fun importStatus(id: String): ImportOut = call("GET", "/v1/imports/$id")
    fun tips(): TipsList = call("GET", "/v1/tips")
    fun snapshot(): Snapshot = call("GET", "/v1/snapshot")
    fun tip(id: String): TipDetail = call("GET", "/v1/tips/$id")
    fun respondTip(id: String, action: String) { call<JsonElement>("POST", "/v1/tips/$id/respond", "{\"action\":\"$action\"}") }
    fun muteTip(type: String, muted: Boolean) {
        call<Unit>("POST", "/v1/tips/mute", "{\"type\":\"$type\",\"muted\":$muted}")
    }
    fun me(): Me = call("GET", "/v1/me")
    /** ADR-020: is this Google account invited? Never creates an account on the server. */
    fun access(): Access = call("GET", "/v1/access")
    fun joinWaitlist(): Access = call("POST", "/v1/waitlist")
    fun consent(version: String, granted: Boolean, purpose: String = "capture") {
        call<Unit>("POST", "/v1/consents", json.encodeToString(ConsentIn(purpose, version, granted)))
    }
    fun postLocation(l: LocationPost) { call<Unit>("POST", "/v1/locations", json.encodeToString(l)) }
    /** Raw JSON of everything stored about this user (P-01). */
    fun exportJson(): String = text("GET", "/v1/me/export", null)
    fun deleteAccount() { call<JsonElement>("POST", "/v1/me/delete", json.encodeToString(DeleteIn("DELETE"))) }
    fun pushToken(token: String?) {
        call<Unit>("PUT", "/v1/devices/push-token", json.encodeToString(PushTokenIn(device, token)))
    }
    fun heartbeat(h: Heartbeat) { call<Unit>("POST", "/v1/capture/heartbeat", json.encodeToString(h)) }
    fun dashboard(): Dashboard = call("GET", "/v1/dashboard")
    fun health(): Health = call("GET", "/v1/capture/health")
    fun transactions(): TxnPage = call("GET", "/v1/transactions?limit=100")
    fun transaction(id: String): TxnDetail = call("GET", "/v1/transactions/$id")
    fun correct(id: String, version: Int, excluded: Boolean? = null, category: String? = null,
                applyToPayee: Boolean = false): Corrected {
        val parts = buildList {
            add("\"expected_version\":$version")
            excluded?.let { add("\"excluded\":$it") }
            category?.let { add("\"category\":\"$it\"") }
            if (applyToPayee) add("\"apply_to_payee\":true")
        }
        return call("POST", "/v1/transactions/$id/corrections", "{${parts.joinToString(",")}}")
    }
    fun deleteRule(id: String) { call<JsonElement>("DELETE", "/v1/category-rules/$id") }
    fun people(): People = call("GET", "/v1/people")
    /** Returns the settlement id (for Undo). */
    fun settleCash(oblId: String, amountMinor: Long): String? =
        (call<JsonObject>("POST", "/v1/obligations/$oblId/settle", "{\"amount_minor\":$amountMinor}")["settlement_id"]
            as? kotlinx.serialization.json.JsonPrimitive)?.content
    fun undoSettlement(id: String) { call<Unit>("POST", "/v1/settlements/$id/undo") }   // 204
    fun inbox(): Inbox = call("GET", "/v1/interventions")
    /** Returns the settlement id when a repayment was confirmed (for Undo), else null. */
    fun respond(id: String, action: String, obligationId: String? = null): String? {
        val extra = obligationId?.let { ",\"obligation_id\":\"$it\"" } ?: ""
        val out = call<JsonObject>("POST", "/v1/interventions/$id/respond", "{\"action\":\"$action\"$extra}")
        return (out["settlement_id"] as? kotlinx.serialization.json.JsonPrimitive)?.content
    }
    fun createPlace(name: String, lat: Double, lon: Double, interventionId: String?, category: String? = null) {
        val parts = buildList {
            add("\"name\":${json.encodeToString(name)}"); add("\"lat\":$lat"); add("\"lon\":$lon")
            interventionId?.let { add("\"intervention_id\":\"$it\"") }
            category?.let { add("\"category\":\"$it\"") }
        }
        call<JsonElement>("POST", "/v1/places", "{${parts.joinToString(",")}}")
    }
    fun spend(category: String, month: String): SpendPage = call("GET", "/v1/spend?category=$category&month=$month")
    fun places(): PlacesOut = call("GET", "/v1/places?days=30")
    fun cancelSplit(splitId: String) { call<Unit>("DELETE", "/v1/splits/$splitId") }   // 204, empty body
    fun dismissObligation(id: String) { call<JsonElement>("POST", "/v1/obligations/$id/dismiss") }
    fun chat(question: String): ChatOut = call("POST", "/v1/chat", json.encodeToString(ChatIn(question, actions = true)))
    fun chatHistory(): ChatHistory = call("GET", "/v1/chat/history")
    fun clearChat() { call<Unit>("DELETE", "/v1/chat/history") }   // 204
    fun confirmAction(id: String): ChatActionOut = call("POST", "/v1/chat/actions/$id/confirm")
    fun cancelAction(id: String) { call<JsonElement>("POST", "/v1/chat/actions/$id/cancel") }
    /** Undoes a confirmed change through the server's existing undo paths (rules, split, settlement). */
    fun undoAction(id: String) { call<JsonElement>("POST", "/v1/chat/actions/$id/undo") }
    fun split(txnId: String, names: List<String>): SplitOut =
        call("POST", "/v1/splits", json.encodeToString(SplitIn(txnId, names.map { Participant(it) })))

    companion object {
        fun iso(ms: Long): String = Instant.ofEpochMilli(ms).toString()
    }
}
