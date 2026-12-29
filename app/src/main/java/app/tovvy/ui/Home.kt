package app.tovvy.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GppGood
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.tovvy.data.Api
import app.tovvy.data.Auth
import app.tovvy.data.Dashboard
import app.tovvy.data.Health
import app.tovvy.data.People
import app.tovvy.data.Picture
import app.tovvy.data.PlacesOut
import app.tovvy.data.Prefs
import app.tovvy.data.SpotOut
import app.tovvy.data.TipOut
import app.tovvy.ui.theme.Brand
import app.tovvy.ui.theme.TovvyText
import app.tovvy.work.sendHeartbeat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.YearMonth
import java.time.format.DateTimeFormatter

@Composable
fun rememberApi(): Api { val ctx = LocalContext.current; return remember { Api(Prefs(ctx)) } }

private data class HomeData(val d: Dashboard, val h: Health, val p: People, val tips: List<TipOut>, val places: PlacesOut?,
                            val snap: app.tovvy.data.Snapshot?)

private data class Problem(val title: String, val body: String?, val button: String?, val fix: String?)

/** Capture warnings that stop payments showing (handoff 16). Calm ones are handled in the Capture section. */
private val PROBLEMS = mapOf(
    "notification_access_off" to Problem("Tovvy can't see new payments.", "Notification access is off.", "Turn on", "notif"),
    "sms_permission_off" to Problem("Tovvy can't see bank SMS.", "SMS access is off.", "Turn on", "sms"),
    "capture_paused" to Problem("Capture is paused.", "Tovvy isn't reading new alerts.", "Resume", "resume"),
    "device_silent_48h" to Problem("This phone hasn't synced in 2 days.", "Open Tovvy with internet on.", null, null),
    "no_events_72h" to Problem("No payment alerts in 3 days.", "If you've been paying, check permissions.", "Check", "account"),
)
private val CALM = mapOf(
    "device_backlog" to "Some alerts are waiting to upload.",
    "processing_paused_budget" to "Some payments are queued and will be sorted shortly. Nothing is lost.",
)

fun monthName(ym: String): String = runCatching {
    YearMonth.parse(ym).format(DateTimeFormatter.ofPattern("MMMM"))
}.getOrDefault(ym)

@Composable
fun HomeScreen(goTab: (Tab) -> Unit) {
    val api = rememberApi()
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val scope = rememberCoroutineScope()
    val stopped = !AppState.consented
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().height(60.dp).padding(start = 20.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Wordmark(26.dp)
            Spacer(Modifier.weight(1f))
            Row(Modifier.heightIn(min = 48.dp).clip(CircleShape).background(Brand.Jamun).clickable { AppState.push(Route.Ask) }
                .padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(18.dp), tint = Brand.Marigold)
                Text("Ask", style = MaterialTheme.typography.labelLarge, color = androidx.compose.ui.graphics.Color.White)
            }
            Spacer(Modifier.width(4.dp))
            Box(Modifier.size(48.dp).clip(CircleShape).clickable { AppState.push(Route.Account) }
                .semantics { contentDescription = "Account" }, contentAlignment = Alignment.Center) {
                Avatar(prefs.holderName ?: Auth.email ?: "You", 36.dp)
            }
        }
        Loading(AppState.dataVersion, {
            HomeData(api.dashboard(), api.health(), api.people(), runCatching { api.tips().items }.getOrDefault(emptyList()),
                runCatching { api.places() }.getOrNull(), runCatching { api.snapshot() }.getOrNull())
        }, placeholder = { HomeSkeleton() }) { (d, h, p, tips, places, snap), _ ->
            val problems = if (stopped) emptyList() else h.warnings.mapNotNull { PROBLEMS[it] }
            LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp)) {
                if (stopped) item {
                    ProblemBanner("Tovvy is stopped.", "You withdrew consent, so Tovvy isn't reading money alerts. What's already " +
                        "stored stays until you delete your account. Starting again won't bring in alerts from while Tovvy was stopped.",
                        "Start again") { AppState.restarting = true }
                    Spacer(Modifier.height(12.dp))
                }
                problems.forEach { pr ->
                    item {
                        ProblemBanner(pr.title, pr.body, pr.button) {
                            when (pr.fix) {
                                "notif" -> openNotificationAccess(ctx)
                                "sms" -> openAppSettings(ctx)
                                "account" -> AppState.push(Route.Account)
                                "resume" -> {
                                    prefs.capturePaused = false
                                    scope.launch { withContext(Dispatchers.IO) { runCatching { sendHeartbeat(ctx) } }; AppState.changed() }
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                }
                if (d.payments == 0 && tips.isEmpty()) item {
                    SoftCard(padding = PaddingValues(20.dp, 22.dp), radius = 28.dp) {
                        AlertPing("Bank alert · now", "₹410 paid to Food app", sms = true, compact = true)
                        Spacer(Modifier.height(16.dp))
                        Text("Waiting for your first payment", style = MaterialTheme.typography.headlineMedium)
                        Spacer(Modifier.height(6.dp))
                        Text("Pay for anything with UPI and it'll show up here.", style = TovvyText.Body15)
                    }
                    Spacer(Modifier.height(26.dp))
                }
                item { AskBar { AppState.push(Route.Ask) }; Spacer(Modifier.height(22.dp)) }
                item { ThisWeek(api, tips, d.payments > 0, snap?.items.orEmpty(), snap?.since) }
                if (d.payments > 0 || p.total_owed_to_you_minor > 0) item {
                    SectionHeader("This month")
                    SpendCard(d, p, stopped) { goTab(Tab.People) }
                }
                d.picture?.takeIf { it.categories.any { c -> c.minor > 0 } }?.let { pic ->
                    item { SectionHeader("Where it went"); MonthlyPicture(pic) }
                }
                places?.takeIf { it.items.any { pl -> pl.payments > 0 } || it.spots.isNotEmpty() }?.let { pl ->
                    item { SectionHeader("Where you spend"); WhereYouSpend(api, pl) }
                }
                if (!stopped) item { LocationPromptCard() }
                item {
                    SectionHeader("Capture")
                    CaptureSection(h, problems.isEmpty())
                }
                if (d.payments == 0) item {
                    Spacer(Modifier.height(14.dp))
                    TovvyCard {
                        Text("Split a bill from day 1", style = MaterialTheme.typography.titleSmall)
                        Muted("Open a payment in Activity and tap Split this.")
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeSkeleton() {
    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SkeletonBlock(24.dp, Modifier.padding(end = 200.dp), radius = 8.dp)
        SkeletonBlock(236.dp, radius = 28.dp)
        SkeletonBlock(56.dp, radius = 28.dp)
        SkeletonBlock(160.dp)
    }
}

/** Home entry point for Ask Tovvy (P-15). */
@Composable
fun AskBar(onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(28.dp)).background(Brand.RoseMilk2)
        .clickable(onClick = onClick).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(Icons.Rounded.Search, null, tint = Brand.Jamun)
        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
            Text("Ask about your money", style = MaterialTheme.typography.titleMedium, color = Brand.Jamun)
            Muted("e.g. Where did my money go this month?", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun SpendCard(d: Dashboard, p: People, stopped: Boolean, onPeople: () -> Unit) {
    TovvyCard(padding = PaddingValues(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 6.dp)) {
        Eyebrow("You spent in ${monthName(d.month)} · your share", Brand.Ink2)
        Text(inrWhole(d.personal_spend_minor), style = TovvyText.HeroAmount, modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
            .semantics { contentDescription = "You spent ${spoken(inr(d.personal_spend_minor))} this month, your share" })
        if (d.personal_spend_minor != d.observed_spend_minor)
            Muted("${inrWhole(d.observed_spend_minor)} paid · ${inrWhole(d.observed_spend_minor - d.personal_spend_minor)} was friends' share")
        else Muted("${d.payments} payment${if (d.payments == 1) "" else "s"}")
        if (stopped) Muted("Tovvy isn't adding new payments.", modifier = Modifier.padding(top = 2.dp))
        Spacer(Modifier.height(14.dp))
        Divider()
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onPeople), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Friends owe you", style = MaterialTheme.typography.titleSmall)
                val n = p.people.count { it.owes_you_minor > 0 }
                Muted(if (n == 0) "Nobody right now" else "$n ${if (n == 1) "person" else "people"}",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = MaterialTheme.typography.bodySmall.fontSize))
            }
            Text(inrWhole(p.total_owed_to_you_minor), style = TovvyText.SectionAmount)
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Brand.Ink2)
        }
    }
}

/** P-21: where the money went (your share), stacked bar + labelled rows. Tap a row to see its payments. */
@Composable
private fun MonthlyPicture(p: Picture) {
    var all by remember { mutableStateOf(false) }
    val rows = p.categories.filter { it.minor > 0 }.sortedByDescending { it.minor }
    val total = rows.sumOf { it.minor }.coerceAtLeast(1)
    TovvyCard(padding = PaddingValues(18.dp)) {
        Row(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp)), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            rows.take(8).forEachIndexed { i, c ->
                Box(Modifier.weight((c.minor.toFloat() / total).coerceAtLeast(0.01f)).height(14.dp)
                    .background(Brand.Chart[i.coerceAtMost(Brand.Chart.lastIndex)]))
            }
        }
        p.highlights.take(1).forEach { h ->
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.RoseMilk2).padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(20.dp), tint = Brand.GuavaDeep)
                Text("${label(h.category)} is ${h.direction} ${inr(h.change_minor)} on " +
                    (if (p.is_current) "this time last month" else "the month before") + ".", style = MaterialTheme.typography.titleSmall)
            }
        }
        Spacer(Modifier.height(6.dp))
        (if (all) rows else rows.take(6)).forEachIndexed { i, c ->
            if (i > 0) Divider()
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { AppState.push(Route.CategorySpend(c.category, p.month)) },
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(Brand.Chart[i.coerceAtMost(Brand.Chart.lastIndex)]))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(label(c.category), style = MaterialTheme.typography.titleSmall)
                    c.change_minor?.takeIf { p.compared_with != null && c.prev_minor != null && it != 0L }?.let { ch ->
                        Muted((if (ch > 0) "▲ " else "▼ ") + inr(kotlin.math.abs(ch)) + " vs " + p.compared_with,
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
                Text(inr(c.minor), style = TovvyText.RowAmount)
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Brand.Ink2)
            }
        }
        if (rows.size > 6) LinkButton(if (all) "Show less" else "All ${rows.size} categories", { all = !all },
            color = Brand.GuavaDeep, underline = false)
        if (p.compared_with == null) Muted("Month-on-month changes show up once there's a month to compare with.",
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
    }
}

/** Drill-down: a category's payments this month, biggest first. Tap one to fix its category. */
@Composable
fun CategorySpendScreen(category: String, month: String) {
    val api = rememberApi()
    Column {
        TopBar(label(category), onBack = { AppState.pop() })
        Loading(AppState.dataVersion, { api.spend(category, month) }) { page, _ ->
            LazyColumn(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp)) {
                item {
                    Text(inrWhole(page.total_minor), style = TovvyText.HeroAmount)
                    Muted("${page.count} payment${if (page.count == 1) "" else "s"} in ${monthName(month)} · your share")
                    Muted("Tap a payment to see it or fix its category.", style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
                }
                page.items.forEachIndexed { i, t ->
                    item(t.id) {
                        if (i > 0) Divider()
                        PaymentRow(payeeName(t.counterparty, t.category), "${shortDay(t.occurred_at)} · ${timeOf(t.occurred_at)}",
                            inr(t.share_minor), t.category,
                            subline = if (t.share_minor != t.amount_minor) "of ${inr(t.amount_minor)}" else null,
                            onClick = { AppState.push(Route.Payment(t.toTxn())) })
                    }
                }
                if (page.count > page.items.size) item {
                    Muted("Showing the ${page.items.size} biggest.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
    }
}

/** A-10: where your money goes, by place (last 30 days). Named places first, then spots you can name. */
@Composable
private fun WhereYouSpend(api: Api, pl: PlacesOut) {
    var naming by remember { mutableStateOf<SpotOut?>(null) }
    TovvyCard(padding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
        var first = true
        pl.items.filter { it.payments > 0 }.take(6).forEach { p ->
            if (!first) Divider(); first = false
            Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconTile(Icons.Rounded.LocationOn, size = 40.dp)
                Column(Modifier.weight(1f)) {
                    Text(p.name, style = MaterialTheme.typography.titleSmall)
                    Muted("${p.payments} payment${if (p.payments == 1) "" else "s"}" + (p.category?.let { " · ${label(it)}" } ?: ""),
                        style = MaterialTheme.typography.bodySmall)
                }
                Text(inr(p.total_minor), style = TovvyText.RowAmount)
            }
        }
        pl.spots.take(3).forEach { sp ->
            if (!first) Divider(); first = false
            Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconTile(Icons.Rounded.LocationOn, size = 40.dp, bg = Brand.RoseMilk2, tint = Brand.Ink2)
                Column(Modifier.weight(1f)) {
                    Text("Unnamed spot", style = MaterialTheme.typography.titleSmall)
                    Muted("${sp.payments} payments" + (sp.payees.firstOrNull()?.let { " · paid to $it" } ?: ""),
                        style = MaterialTheme.typography.bodySmall)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(inr(sp.total_minor), style = TovvyText.RowAmount)
                    Text("Name it", style = MaterialTheme.typography.titleSmall, color = Brand.GuavaDeep,
                        modifier = Modifier.clip(CircleShape).clickable { naming = sp }.padding(horizontal = 4.dp, vertical = 8.dp))
                }
            }
        }
    }
    naming?.let { sp ->
        NamePlaceSheet(api, sp.lat, sp.lon, "${sp.payments} payments here, ${inr(sp.total_minor)}.", null,
            onClose = { naming = null }, onSaved = { naming = null; AppState.changed() })
    }
}

/** Name a spot (A-9 / A-10). Open in Maps hands the spot to the user's own maps app; Tovvy never geocodes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NamePlaceFields(api: Api, lat: Double, lon: Double, interventionId: String?, onSaved: () -> Unit, onNotNow: () -> Unit) {
    val ctx = LocalContext.current
    val snack = LocalSnack.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf<String?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    SecondaryButton("Open in Maps", {
        val uri = Uri.parse("geo:$lat,$lon?q=$lat,$lon(${Uri.encode("Where you paid")})")
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, uri)) }.onFailure { err = "No maps app found on this phone." }
    }, small = true, icon = Icons.Rounded.LocationOn)
    Spacer(Modifier.height(12.dp))
    TovvyField(name, { name = it.take(60) }, "e.g. Chai ki tapri")
    Spacer(Modifier.height(10.dp))
    Muted("Category (optional)", style = MaterialTheme.typography.labelMedium)
    Spacer(Modifier.height(6.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("food_dining", "groceries", "shopping", "cabs", "health", "entertainment").forEach { k ->
            Pill(label(k), if (cat == k) PillStyle.Selected else PillStyle.Soft, onClick = { cat = if (cat == k) null else k })
        }
    }
    err?.let { Text(it, color = Brand.GuavaDeep, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp)) }
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        PrimaryButton("Save", enabled = name.isNotBlank(), busy = if (busy) "Saving…" else null, small = true, onClick = {
            busy = true
            scope.launch {
                runCatching { withContext(Dispatchers.IO) { api.createPlace(name.trim(), lat, lon, interventionId, cat) } }
                    .onSuccess { snack.show("Saved as ${name.trim()}."); onSaved() }.onFailure { err = friendly(it) }
                busy = false
            }
        })
        LinkButton("Not now", onNotNow, underline = false)
    }
}

@Composable
private fun NamePlaceSheet(api: Api, lat: Double, lon: Double, sub: String, interventionId: String?, onClose: () -> Unit, onSaved: () -> Unit) {
    TovvySheet(onDismiss = onClose) {
        Text("Name this place", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(6.dp))
        Muted(sub, style = TovvyText.Body15)
        Spacer(Modifier.height(14.dp))
        NamePlaceFields(api, lat, lon, interventionId, onSaved, onClose)
    }
}

@Composable
private fun CaptureSection(h: Health, ok: Boolean) {
    val ctx = LocalContext.current
    TovvyCard(onClick = { AppState.push(Route.Account) }, padding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            IconTile(if (ok) Icons.Rounded.GppGood else Icons.Rounded.CloudOff, bg = Brand.RoseMilk2)
            Column(Modifier.weight(1f)) {
                Text(if (ok) "Watching for money alerts" else "Capture needs a look", style = MaterialTheme.typography.titleSmall)
                val (listener, sms, _) = remember { app.tovvy.work.captureState(ctx) }
                Muted(listOfNotNull(if (sms == true) "SMS" else null, if (listener) "app notifications" else null)
                    .joinToString(" and ").replaceFirstChar { it.uppercase() }.ifEmpty { "Nothing" } + " on",
                    style = MaterialTheme.typography.bodySmall)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Brand.Ink2)
        }
    }
    h.warnings.mapNotNull { CALM[it] }.forEach { Spacer(Modifier.height(10.dp)); CalmNote(it) }
    h.warnings.firstOrNull { it.startsWith("small_payments_unalerted") }?.let { Spacer(Modifier.height(10.dp)); CoverageGapNote(it) }
}

/** "Says what it can't see" (GTM): a calm note, not an error. GTM final copy. */
@Composable
private fun CoverageGapNote(code: String) {
    val parts = code.split(":")
    val bank = parts.getOrNull(1) ?: "Your bank"
    val limit = parts.getOrNull(2)?.toLongOrNull()?.let(::inr) ?: "a small amount"
    var open by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Brand.RoseMilk2).clickable { open = !open }
        .padding(horizontal = 16.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Some small UPI payments may not show here.", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, if (open) "Hide" else "Here's why", tint = Brand.Jamun)
        }
        if (open) {
            Spacer(Modifier.height(6.dp))
            Text("$bank sends SMS alerts only for payments above $limit. Tovvy still sees smaller ones when your UPI app shows " +
                "a notification, so keep those notifications on. Use Paytm? You can also import your Paytm statement from Activity.",
                style = TovvyText.Body15)
        }
    }
}

