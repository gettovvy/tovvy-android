package app.tovvy.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tovvy.data.Api
import app.tovvy.data.Prefs
import app.tovvy.data.TipDetail
import app.tovvy.data.TipOut
import app.tovvy.ui.theme.Brand
import app.tovvy.ui.theme.TovvyText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The Try / Check chip: white pill on Jamun with a hard 4 dp shadow. It always carries the one step. */
@Composable
fun TryChip(label: String, text: String, onClick: (() -> Unit)?, enabled: Boolean = true) {
    val shape = RoundedCornerShape(24.dp)
    Box {
        Box(Modifier.matchParentSize().offset(y = 4.dp).clip(shape).background(Color.Black.copy(alpha = .18f)))
        Row(Modifier.clip(shape).background(Brand.Bg).let { if (onClick != null) it.clickable(enabled = enabled, onClick = onClick) else it }
            .heightIn(min = 48.dp).padding(start = 16.dp, end = 18.dp, top = 12.dp, bottom = 12.dp)
            .semantics(mergeDescendants = true) { contentDescription = "$label: $text" },
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            // GTM: Marigold is the tip card's accent in dark; on the white light-mode pill it would fail contrast
            Text(label, style = TovvyText.ChipLabel, color = if (Brand.isDark) Brand.Marigold else Brand.GuavaDeep)
            Text(text, style = TovvyText.ChipText, color = Brand.Ink.copy(alpha = if (enabled) 1f else .6f))
        }
    }
}

/** Chip label from the tip (design-system §8.2). Null = no chip (owed_by_friends uses a share button). */
private fun chipFor(t: TipOut): Pair<String, String>? {
    val a = t.action ?: return null
    return when {
        t.type == "owed_by_friends" -> null
        t.type == "subscriptions" -> "Check" to a.removePrefix("Check ").replaceFirstChar { it.uppercase() }
        a.startsWith("Try ") -> "Try" to a.removePrefix("Try ").replaceFirstChar { it.uppercase() }
        else -> "Try" to a
    }
}

/** A-8: Home "This week" tip card + more tips + "How we worked it out". Numbers come from the server. */
@Composable
fun ThisWeek(api: Api, initial: List<TipOut>, hasPayments: Boolean, snapshot: List<app.tovvy.data.SnapItem> = emptyList(),
             since: String? = null) {
    val ctx = LocalContext.current
    val snack = LocalSnack.current
    val scope = rememberCoroutineScope()
    val prefs = remember { Prefs(ctx) }
    var tips by remember(initial) { mutableStateOf(initial) }
    var acted by remember { mutableStateOf(false) }
    var explain by remember { mutableStateOf<TipOut?>(null) }
    var more by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    suspend fun load() {
        runCatching { withContext(Dispatchers.IO) { api.tips().items } }.onSuccess { tips = it }
            .onFailure { android.util.Log.w("TovvyTips", "load failed: ${it.javaClass.simpleName}") }   // type only
    }
    val list = tips.filter { it.state == "new" || it.state == "seen" }   // acted ones are done
    val current = list.firstOrNull()
    // The first tip ever gets its own label, once.
    val first = remember(current?.id) { current != null && !prefs.firstTipShown }
    LaunchedEffect(current?.id) {
        if (current == null) return@LaunchedEffect
        prefs.firstTipShown = true
        if (current.state == "new") runCatching { withContext(Dispatchers.IO) { api.respondTip(current.id, "seen") } }
    }

    fun respond(t: TipOut, action: String, msg: String?) {
        scope.launch {
            busy = true
            runCatching { withContext(Dispatchers.IO) { api.respondTip(t.id, action) } }
                .onSuccess { msg?.let { snack.show(it) } }.onFailure { snack.show(friendly(it)) }
            load(); busy = false
        }
    }
    fun mute(t: TipOut) {
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { api.muteTip(t.type, true) } }
                .onSuccess { snack.show("Muted. You won't see this kind of tip again.") }.onFailure { snack.show(friendly(it)) }
            load()
        }
    }
    fun act(t: TipOut) {
        if (t.type == "owed_by_friends") {
            // Tovvy never messages anyone: the user picks the app and sends it themselves.
            val total = t.facts.str("total") ?: ""
            val text = "Just a nudge about the $total from our splits. No rush, whenever you can. Sorted with Tovvy"
            ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text)
            }, "Send a nudge"))
            respond(t, "acted", null)
        } else { acted = true; respond(t, "acted", null) }
    }

    SectionHeader(if (current == null && !acted && snapshot.isNotEmpty()) "At a glance" else "This week", top = 4.dp)
    if (current == null) {
        if (acted) CalmNote("Nice. We'll see how it goes.", icon = Icons.Rounded.CheckCircle)
        else if (snapshot.isNotEmpty()) SnapshotCard(snapshot, since)
        else TovvyCard {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                IconTile(Icons.Rounded.AutoAwesome, bg = Brand.Surface2, tint = Brand.GuavaDeep)
                Column(Modifier.weight(1f)) {
                    Text("No tip yet", style = MaterialTheme.typography.titleSmall)
                    Muted("Tips appear once there's enough to say, usually week 2 or later. Meanwhile, ask Tovvy where your money went.")
                }
            }
        }
        return
    }

    TipCard(current, first, busy, onAct = { act(current) }, onExplain = { explain = current },
        onHide = { respond(current, "dismissed", "Hidden. We'll rest this kind for a while.") },
        onNotUseful = { respond(current, "not_useful", "Got it. Fewer tips like this.") },
        onMute = { mute(current) })
    if (list.size > 1) LinkButton("${list.size - 1} more tip${if (list.size > 2) "s" else ""}", { more = true },
        color = Brand.GuavaDeep, underline = false)

    if (more) TovvySheet(onDismiss = { more = false }) {
        Text("More tips", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(12.dp))
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            list.drop(1).forEach { t ->
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Brand.Hero)
                    .clickable { more = false; explain = t }.padding(16.dp)) {
                    Text(highlightAmounts(t.title, Brand.Marigold), style = TovvyText.TipTitle.copy(fontSize = 19.sp, lineHeight = 23.sp), color = Brand.OnHero)
                    Text(t.body, style = MaterialTheme.typography.bodyMedium, color = Brand.OnHero2, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
    }
    explain?.let { t ->
        TipExplainSheet(api, t, onClose = { explain = null },
            onNotUseful = { explain = null; respond(t, "not_useful", "Got it. Fewer tips like this.") },
            onMute = { explain = null; mute(t) })
    }
}

/** Day-one snapshot: code-computed observations from the last 30 days, shown until the first tip arrives. */
@Composable
private fun SnapshotCard(items: List<app.tovvy.data.SnapItem>, since: String?) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Brand.Hero)
        .padding(start = 20.dp, end = 18.dp, top = 16.dp, bottom = 4.dp)) {
        Text(since?.let { "Since $it" } ?: "Your last 30 days", style = MaterialTheme.typography.labelMedium, color = Brand.Marigold)
        Spacer(Modifier.height(10.dp))
        items.forEach { it ->
            val (head, rest) = it.text.split(": ", limit = 2).let { p -> if (p.size == 2) p[0] to p[1] else "" to p[0] }
            Row(Modifier.padding(vertical = 7.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(snapIcon(it.type), null, Modifier.size(22.dp).padding(top = 2.dp), tint = Brand.Marigold)
                Column {
                    if (head.isNotEmpty()) Text(head, style = MaterialTheme.typography.titleSmall, color = Brand.OnHero)
                    Text(highlightAmounts(rest, Brand.Marigold), style = TovvyText.Body15.copy(lineHeight = 21.sp),
                        color = Brand.OnHero2)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.OnHero.copy(alpha = .14f)))
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { AppState.push(Route.Ask) },
            verticalAlignment = Alignment.CenterVertically) {
            Text("Ask Tovvy about your month", style = MaterialTheme.typography.titleSmall, color = Brand.OnHero)
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Brand.OnHero)
        }
    }
    Muted("Tips start once there's enough to say, usually week 2 or later.", style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(top = 8.dp, start = 4.dp))
}

private fun snapIcon(type: String) = when (type) {
    "busiest_week" -> Icons.Rounded.DateRange
    "night_owl" -> Icons.Rounded.Bedtime
    "regular" -> Icons.Rounded.Storefront
    "small_stuff" -> Icons.Rounded.LocalCafe
    else -> Icons.Rounded.Today
}

@Composable
private fun TipCard(t: TipOut, first: Boolean, busy: Boolean, onAct: () -> Unit, onExplain: () -> Unit,
                    onHide: () -> Unit, onNotUseful: () -> Unit, onMute: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Brand.Hero)
        .padding(start = 20.dp, end = 18.dp, top = 14.dp, bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(androidx.compose.ui.text.buildAnnotatedString {
                if (first) {
                    pushStyle(androidx.compose.ui.text.SpanStyle(color = Brand.Marigold)); append("Your first tip"); pop()
                    append(" · from your payments")
                } else append("Tip from your payments")
            }, style = MaterialTheme.typography.labelMedium, color = Brand.OnHero2, modifier = Modifier.weight(1f))
            Box {
                IconButton(onClick = { menu = true }, Modifier.size(48.dp).offset(x = 12.dp)) {
                    Icon(Icons.Rounded.MoreVert, "More options for this tip", tint = Brand.OnHero)
                }
                DropdownMenu(menu, { menu = false }, containerColor = Brand.Raised,
                    border = androidx.compose.foundation.BorderStroke(1.dp, Brand.Line)) {
                    DropdownMenuItem({ Text("Hide for now") }, { menu = false; onHide() })
                    DropdownMenuItem({ Text("Not useful") }, { menu = false; onNotUseful() })
                    DropdownMenuItem({ Text("Mute this kind") }, { menu = false; onMute() })
                }
            }
        }
        Text(highlightAmounts(t.title, Brand.Marigold), style = TovvyText.TipTitle, color = Brand.OnHero,
            modifier = Modifier.semantics { contentDescription = "Tip. ${t.title}" })
        Spacer(Modifier.height(6.dp))
        Text(t.body, style = TovvyText.Body15.copy(lineHeight = 21.sp), color = Brand.OnHero2)
        Spacer(Modifier.height(16.dp))
        if (t.type == "owed_by_friends" && t.action != null) {
            Button(onClick = onAct, enabled = !busy, shape = CircleShape, modifier = Modifier.heightIn(min = 44.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Brand.OnHero, contentColor = Brand.Hero)) {
                Icon(Icons.Rounded.Share, null, Modifier.size(18.dp)); Spacer(Modifier.size(8.dp))
                Text("Send a nudge", style = MaterialTheme.typography.labelLarge)
            }
        } else chipFor(t)?.let { (label, text) -> TryChip(label, text, onAct, enabled = !busy) }
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.OnHero.copy(alpha = .14f)))
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onExplain), verticalAlignment = Alignment.CenterVertically) {
            Text("How we worked it out", style = MaterialTheme.typography.titleSmall, color = Brand.OnHero)
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Brand.OnHero)
        }
    }
}

/** The maths behind a tip, as rows (handoff 14). Values come straight from the server's facts. */
private fun mathRows(d: TipDetail): List<Pair<String, String>> {
    val f = d.facts
    fun s(k: String) = f.str(k) ?: "—"
    return when (d.type) {
        "late_night_food" -> listOf("Late-night orders, 30 days" to "${s("count")} · ${s("total")}", "Cook instead" to "${s("swap")} of them",
            "A home meal, about" to "${s("per_meal_cost")} each", "You keep, about" to "${s("saving")} a month")
        "short_cabs" -> listOf("Daytime rides under ₹150, 30 days" to "${s("count")} · ${s("total")}", "Metro or bus instead" to "${s("swap")} trips",
            "A metro or bus trip, about" to s("transit_cost"), "You keep, about" to "${s("saving")} a month")
        "subscriptions" -> listOf("Renewing in the next 10 days" to "${s("count")} · ${s("total")}", "Next" to "${s("next_payee")} · ${s("next_amount")}")
        "weekend_weekday" -> listOf("A weekend day" to s("weekend_day"), "A weekday" to s("weekday_day"),
            "Trim a little, keep about" to "${s("saving")} a month")
        "owed_by_friends" -> listOf("Open from splits older than a week" to s("total"), "People" to s("people"), "Oldest" to "${s("days")} days")
        else -> emptyList()
    }
}

@Composable
private fun TipExplainSheet(api: Api, t: TipOut, onClose: () -> Unit, onNotUseful: () -> Unit, onMute: () -> Unit) {
    TovvySheet(onDismiss = onClose) {
        Text("How we worked it out", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        Loading(t.id, { api.tip(t.id) }) { d, _ ->
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(d.method, style = TovvyText.Body15, color = Brand.Ink2)
                val rows = mathRows(d)
                if (rows.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    rows.forEachIndexed { i, (k, v) ->
                        val last = i == rows.lastIndex
                        if (i > 0) Divider()
                        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(k, style = if (last) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f))
                            Text(v, style = if (last) TovvyText.OwedAmount else TovvyText.RowAmount.copy(fontSize = 14.sp))
                        }
                    }
                }
                if (d.evidence.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    Eyebrow("Payments used (${d.evidence.size})", Brand.Ink2)
                    d.evidence.take(20).forEach { e ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                            Text(when_(e.occurred_at) + " · " + payeeName(e.counterparty, e.category), Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium)
                            Text(inr(e.amount_minor), style = TovvyText.RowAmount.copy(fontSize = 14.sp))
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Muted("Savings are estimates. Numbers come from your payments; the words come from a template.",
                    style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton("Not useful", onNotUseful, small = true)
                    SecondaryButton("Mute this kind", onMute, small = true)
                }
            }
        }
    }
}

internal fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.content

