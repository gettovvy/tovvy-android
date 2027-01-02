package app.tovvy.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tovvy.data.Api
import app.tovvy.data.Intervention
import app.tovvy.data.Obl
import app.tovvy.ui.theme.Brand
import app.tovvy.ui.theme.TovvyText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

@Composable
fun AttentionScreen(count: Int) {
    val api = rememberApi()
    var splitting by remember { mutableStateOf<Intervention?>(null) }
    var share by remember { mutableStateOf<Pair<String, List<String>>?>(null) }
    Column {
        TopBar(when (count) { 0 -> "Inbox"; 1 -> "1 thing to check"; else -> "$count things to check" })
        Loading(AppState.dataVersion, { api.inbox() to api.people() }) { (inbox, people), _ ->
            val obls = people.people.flatMap { it.open }.associateBy { it.id }
            LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (inbox.items.isEmpty()) item {
                    EmptyState("Nothing needs you right now.",
                        "When a bill looks shared, a repayment needs a check or a spot needs a name, it shows up here.")
                }
                items(inbox.items, key = { it.id }) { iv ->
                    when (iv.kind) {
                        "name_place" -> NamePlaceCard(api, iv)
                        "split_suggestion" -> SplitCard(api, iv) { splitting = iv }
                        else -> RepaymentCard(api, iv, obls)
                    }
                }
            }
        }
    }
    splitting?.let { iv ->
        val t = iv.transaction ?: return@let
        SplitSheet(api, t.id, t.amount_minor, onClose = { splitting = null }) { text, names -> splitting = null; share = text to names }
    }
    share?.let { (text, names) -> ShareSheet(text, names) { share = null } }
}

@Composable
private fun AttentionCard(eyebrow: String, onLater: (() -> Unit)?, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brand.Bg)
        .border(1.5.dp, Brand.Line, RoundedCornerShape(24.dp)).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(eyebrow, style = MaterialTheme.typography.labelMedium, color = Brand.GuavaDeep, modifier = Modifier.weight(1f))
            onLater?.let { LinkButton("Later", it, underline = false, color = Brand.Ink2) }
        }
        Spacer(Modifier.height(if (onLater != null) 0.dp else 8.dp))
        content()
    }
}

private fun respondThen(api: Api, scope: kotlinx.coroutines.CoroutineScope, snack: Snacker, id: String, action: String,
                        obl: String? = null, ok: String? = null, sorted: Boolean = false) {
    scope.launch {
        runCatching { withContext(Dispatchers.IO) { api.respond(id, action, obl) } }
            .onSuccess { sid ->
                ok?.let { if (sorted) snack.sorted(it, sid, api) else snack.show(it) }
                AppState.changed()
            }
            .onFailure { snack.show(friendly(it)) }
    }
}

@Composable
private fun SplitCard(api: Api, iv: Intervention, onSplit: () -> Unit) {
    val snack = LocalSnack.current
    val scope = rememberCoroutineScope()
    val t = iv.transaction
    AttentionCard("Was this shared?", onLater = { respondThen(api, scope, snack, iv.id, "snooze", ok = "We'll ask again later.") }) {
        if (t != null) AlertPing("${dayLabel(t.occurred_at)} · ${timeOf(t.occurred_at)}",
            "${inr(t.amount_minor)} at ${payeeName(t.counterparty, t.category)}", sms = true, compact = true, shadow = false)
        (iv.reason["message"] as? JsonPrimitive)?.content?.let {
            Muted(it, modifier = Modifier.padding(top = 10.dp))
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton("Split with friends", onSplit, Modifier.weight(1.4f), small = true, enabled = t != null)
            SecondaryButton("Just me", { respondThen(api, scope, snack, iv.id, "dismiss", ok = "Got it. Just you.") }, Modifier.weight(1f), small = true)
        }
    }
}

@Composable
private fun RepaymentCard(api: Api, iv: Intervention, obls: Map<String, Obl>) {
    val snack = LocalSnack.current
    val scope = rememberCoroutineScope()
    val from = (iv.reason["counterparty"] as? JsonPrimitive)?.content?.takeUnless { it.startsWith("[") } ?: "someone"
    val amount = (iv.reason["amount_minor"] as? JsonPrimitive)?.content?.toLongOrNull() ?: iv.transaction?.amount_minor
    val cands = iv.reason["candidate_obligation_ids"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
    var pick by remember { mutableStateOf(cands.singleOrNull()) }
    val head = when {
        from != "someone" -> amount?.let { "${inr(it)} from $from." } ?: "Money from $from."
        else -> amount?.let { "${inr(it)} came in." } ?: "Money came in."
    }
    AttentionCard("Is this a repayment?", onLater = null) {
        val one = cands.singleOrNull()?.let { obls[it] }
        // QA-64: name the person, never the split label ("Is this for Shared payment?")
        Text(if (one != null) "$head Is this ${one.person} paying you back?" else "$head Is this a repayment?",
            style = TovvyText.TipTitle.copy(fontSize = 21.sp, lineHeight = 26.sp))
        one?.let { o -> Muted("${o.person} owes you ${inr(o.remaining_minor)}" +
            (o.note?.takeUnless { n -> n.startsWith("[") }?.let { n -> " for $n" } ?: "") + ".", modifier = Modifier.padding(top = 4.dp)) }
        if (cands.size > 1) {
            Spacer(Modifier.height(8.dp))
            cands.forEach { id ->
                val o = obls[id]
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).clickable { pick = id }.padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (pick == id) Icons.Rounded.RadioButtonChecked else Icons.Rounded.RadioButtonUnchecked, null,
                        Modifier.size(22.dp), tint = Brand.Ink)
                    // QA manual pass: options from one split all had the same note; the person is what differs
                    Text("  " + (o?.let { ob -> listOfNotNull(ob.person, ob.note?.takeUnless { n -> n.startsWith("[") },
                        inr(ob.remaining_minor)).joinToString(" · ") } ?: "An open split"),
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val who = pick?.let { obls[it]?.person } ?: from
            PrimaryButton(if (cands.size > 1) "Apply" else "Yes", {
                respondThen(api, scope, snack, iv.id, "confirm", pick,
                    ok = "$who paid you back${amount?.let { " " + inr(it) } ?: ""}. Sorted.", sorted = true)
            }, Modifier.weight(1.4f), small = true, enabled = pick != null)
            SecondaryButton(if (cands.size > 1) "Not a repayment" else "No",
                { respondThen(api, scope, snack, iv.id, "dismiss", ok = "Not a repayment.") }, Modifier.weight(1f), small = true)
        }
    }
}

/** A-9: "You've paid here N times. Name this place?" */
@Composable
private fun NamePlaceCard(api: Api, iv: Intervention) {
    val snack = LocalSnack.current
    val scope = rememberCoroutineScope()
    val r = iv.reason
    fun num(k: String) = (r[k] as? JsonPrimitive)?.content
    val lat = num("lat")?.toDoubleOrNull() ?: return
    val lon = num("lon")?.toDoubleOrNull() ?: return
    val n = num("payments") ?: "a few"
    val total = num("total_minor")?.toLongOrNull()
    AttentionCard("Name this place?", onLater = null) {
        Text("You've paid here $n times" + (total?.let { " (${inr(it)})" } ?: "") + ".",
            style = TovvyText.TipTitle.copy(fontSize = 21.sp, lineHeight = 26.sp))
        Spacer(Modifier.height(12.dp))
        NamePlaceFields(api, lat, lon, iv.id, onSaved = { AppState.changed() },
            onNotNow = { respondThen(api, scope, snack, iv.id, "dismiss") })
    }
}
