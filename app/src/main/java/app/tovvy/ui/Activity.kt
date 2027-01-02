package app.tovvy.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import app.tovvy.capture.Redactor
import app.tovvy.data.Api
import app.tovvy.data.Corrected
import app.tovvy.data.Keys
import app.tovvy.data.Prefs
import app.tovvy.data.Txn
import app.tovvy.data.TxnDetail
import app.tovvy.imports.Csv
import app.tovvy.imports.PaytmStatement
import app.tovvy.imports.Xlsx
import app.tovvy.ui.theme.Brand
import app.tovvy.ui.theme.TovvyText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun amountText(t: Txn): String =
    (if (t.direction == "credit") "+" else "") + (if (t.currency == "INR") inr(t.amount_minor) else "${t.currency} ${t.amount_minor / 100}.${"%02d".format(t.amount_minor % 100)}")

private fun subtitleOf(t: Txn): String {
    // No readable payee: the title already is the category ("Other", "To a person"), so don't say it twice.
    val named = payeeName(t.counterparty, t.category) != label(t.category)
    val what = if (t.direction == "credit") (if (t.kind == "settlement") "Paid you back" else "Received")
        else if (named) label(t.category) else "Payment"
    return "$what · ${timeOf(t.occurred_at)}"
}

private fun tagsOf(t: Txn): List<String> = buildList {
    if (t.kind == "own_transfer" || t.category == "transfer_self") add("Own transfer · not counted")
    if (t.user_excluded) add("Not counted")
    when (t.status) { "failed" -> add("Failed"); "pending" -> add("Pending") }
}

@Composable
fun ActivityScreen() {
    val api = rememberApi()
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val importer = rememberImporter()
    var menu by remember { mutableStateOf(false) }
    var hintHidden by remember { mutableStateOf(prefs.paytmHintHidden) }
    Column {
        TopBar("Activity") {
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "More options") }
                DropdownMenu(menu, { menu = false }, containerColor = Brand.Raised) {
                    DropdownMenuItem({ Text("Import a statement") }, { menu = false; importer.pick() })
                }
            }
        }
        Loading(AppState.dataVersion, { api.transactions() }) { page, _ ->
            LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp)) {
                if (!hintHidden && page.items.isNotEmpty()) item {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Brand.Surface2)
                        .clickable { importer.pick() }.padding(start = 16.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Use Paytm or PhonePe?", style = MaterialTheme.typography.titleSmall)
                            Muted("Import your statement to fill in past payments")
                        }
                        IconButton(onClick = { prefs.paytmHintHidden = true; hintHidden = true }) {
                            Icon(Icons.Rounded.Close, "Hide", tint = Brand.Ink2)
                        }
                    }
                }
                if (page.items.isEmpty()) item {
                    EmptyState("No payments yet", "They'll appear here as your money alerts come in. Pay for anything with UPI to see the first one.",
                        action = "Import a statement", onAction = { importer.pick() })
                }
                var lastDay = ""
                page.items.forEach { t ->
                    val day = dayLabel(t.occurred_at)
                    if (day != lastDay) { val d = day; item("d-$d-${t.id}") { DayHeader(d) }; lastDay = day }
                    item(t.id) {
                        PaymentRow(payeeName(t.counterparty, t.category), subtitleOf(t), amountText(t),
                            if (t.direction == "credit") "received" else t.category, tags = tagsOf(t), place = t.place,
                            subline = t.user_share_minor?.let { "Your share ${inr(it)}" },
                            struck = t.status == "failed" || t.user_excluded,
                            a11y = "${payeeName(t.counterparty, t.category)}, ${spoken(amountText(t))}, ${subtitleOf(t)}",
                            onClick = { AppState.push(Route.Payment(t)) })
                        Divider()
                    }
                }
            }
        }
    }
    importer.Sheet()
}

// ------------------------------------------------------------------ Paytm import (sheet)

class Importer(val pick: () -> Unit, val Sheet: @Composable () -> Unit)

/** Import a Paytm UPI statement (.xlsx): parsed and redacted on the phone, then reconciled on the server. */
@Composable
fun rememberImporter(): Importer {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<List<Pair<String, Int>>?>(null) }
    var extra by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        open = true; busy = true; result = null; extra = null; error = null
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val bytes = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                    require(bytes.size < 20_000_000) { "File too large" }
                    val sha = java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
                    val me = Prefs(ctx).holderName        // own name -> [ACCOUNT_HOLDER], so transfers to yourself count as own transfers
                    val sheets = runCatching { Xlsx.read(bytes.inputStream()) }.getOrElse { listOf(Csv.read(bytes.decodeToString())) }
                    val parsed = PaytmStatement(Redactor(Keys::digest).apply { holderName = { me } }).parse(sheets)
                    if (parsed.rows.isEmpty()) error("No transactions found in this file.")
                    val api = Api(Prefs(ctx))
                    var out = parsed.rows.chunked(2000).map { api.importStatement(parsed.source, sha, it) }
                    repeat(10) {                                   // wait briefly for reconciliation
                        if (out.sumOf { it.processing } == 0) return@repeat
                        kotlinx.coroutines.delay(1500)
                        out = out.map { api.importStatus(it.id) }
                    }
                    result = listOf("rows" to out.sumOf { it.rows_total }, "matched" to out.sumOf { it.matched_existing },
                        "added" to out.sumOf { it.backfilled })
                    extra = listOfNotNull(
                        out.sumOf { it.rows_duplicate }.takeIf { it > 0 }?.let { "$it already imported" },
                        parsed.skipped.takeIf { it > 0 }?.let { "$it unreadable" },
                        out.sumOf { it.processing }.takeIf { it > 0 }?.let { "$it still processing" },
                    ).joinToString(" · ").ifEmpty { null }
                }
            }.onFailure { e ->
                error = when (e) {
                    is PaytmStatement.Unrecognized -> e.message
                    is Xlsx.NotXlsx, is Csv.NotCsv -> "Please pick the Paytm statement (.xlsx) or the PhonePe statement (.csv)."
                    is IllegalStateException, is IllegalArgumentException -> e.message
                    else -> friendly(e)
                }
            }
            busy = false
            AppState.changed()
        }
    }
    val pick = {
        launcher.launch(arrayOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/octet-stream", "application/vnd.ms-excel", "text/csv", "text/comma-separated-values"))
    }
    return remember {
        Importer(pick) {
            if (open) TovvySheet(onDismiss = { if (!busy) open = false }) {
                Text("Import a statement", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(8.dp))
                Muted("Download your statement from the Paytm app (.xlsx) or the PhonePe app (.csv), then pick it here. Tovvy " +
                    "reads it on your phone and turns account numbers into codes before anything is sent.", style = TovvyText.Body15)
                Spacer(Modifier.height(16.dp))
                if (busy) {
                    Text("Reading statement…", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(Modifier.fillMaxWidth(), color = Brand.Ink, trackColor = Brand.Surface)
                }
                result?.let { r ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        r.forEach { (k, v) ->
                            SoftCard(Modifier.weight(1f), padding = PaddingValues(12.dp), radius = 16.dp) {
                                Text("$v", style = TovvyText.SectionAmount)
                                Muted(k, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    extra?.let { Muted(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) }
                }
                error?.let { Text(it, color = Brand.GuavaDeep, style = MaterialTheme.typography.bodyMedium) }
                Spacer(Modifier.height(16.dp))
                if (!busy) {
                    PrimaryButton("Done", { open = false }, Modifier.fillMaxWidth())
                    LinkButton("Pick another file", { pick() }, Modifier.align(Alignment.CenterHorizontally))
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Payment detail (full screen)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PaymentScreen(t0: Txn) {
    val api = rememberApi()
    val snack = LocalSnack.current
    val scope = rememberCoroutineScope()
    var reload by remember { mutableIntStateOf(0) }
    var menu by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var splitting by remember { mutableStateOf(false) }
    var shareText by remember { mutableStateOf<Pair<String, List<String>>?>(null) }
    var confirmCancel by remember { mutableStateOf<String?>(null) }
    var naming by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf<TxnDetail?>(null) }

    fun exclude(d: TxnDetail) {
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { api.correct(d.id, d.version, excluded = !d.user_excluded) } }
                .onSuccess {
                    snack.show(if (d.user_excluded) "Counted again." else "Not counted in your spending.")
                    AppState.changed(); reload++
                }.onFailure { snack.show(friendly(it)) }
        }
    }

    Column {
        TopBar("Payment", onBack = { AppState.pop() }) {
            detail?.let { d ->
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "More options") }
                    DropdownMenu(menu, { menu = false }, containerColor = Brand.Raised) {
                        DropdownMenuItem({ Text(if (d.user_excluded) "Count it again" else "Not a real payment") }, { menu = false; exclude(d) })
                    }
                }
            }
        }
        Loading(reload to AppState.dataVersion, { api.transaction(t0.id).also { detail = it } }) { d, _ ->
            val t = Txn(d.id, d.kind, d.direction, d.status, d.amount_minor, d.currency, d.occurred_at, d.counterparty, d.category,
                d.counts_as_spend, d.user_excluded, d.version)
            val ok = d.status == "successful"
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp)) {
                Column(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    CategoryTile(if (d.direction == "credit") "received" else d.category, size = 56.dp)
                    Spacer(Modifier.height(12.dp))
                    Text(payeeName(d.counterparty, d.category), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                    Text(amountText(t), style = TovvyText.DetailAmount,
                        color = if (!ok || d.user_excluded) Brand.Ink.copy(alpha = .6f) else Brand.Ink,
                        textDecoration = if (d.status == "failed" || d.user_excluded) TextDecoration.LineThrough else null)
                    Muted(longWhen(d.occurred_at) + if (d.direction == "credit") " · Received" else " · Paid", textAlign = TextAlign.Center)
                    Spacer(Modifier.height(14.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                        if (!ok) Pill(d.status.replaceFirstChar { it.uppercase() }, PillStyle.Outline, icon = Icons.Rounded.Info)
                        if (d.direction == "debit" && ok) Pill(label(d.category), PillStyle.Outline, icon = Icons.Rounded.Edit,
                            onClick = { picking = true })
                        else if (ok) Pill(if (d.kind == "settlement") "Paid you back" else label(d.category))
                        d.location?.let { loc ->
                            if (loc.place != null) Pill(loc.place, icon = Icons.Rounded.LocationOn)
                            else Pill("Name this place", icon = Icons.Rounded.LocationOn, onClick = { naming = true })
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
                when {
                    d.status == "failed" -> CalmNote("This payment didn't go through, so it isn't counted in your spending.")
                    d.status == "pending" -> CalmNote("Pending. It's counted once Tovvy sees the success alert.")
                    d.user_excluded -> CalmNote("Not counted in your spending.") {
                        LinkButton("Count it again", { exclude(d) }, underline = false, color = Brand.GuavaDeep)
                    }
                    d.split != null -> TovvyCard(padding = PaddingValues(18.dp)) {
                        Eyebrow("Split", Brand.Ink2)
                        Text("Your share ${inr(d.split.user_share_minor)}", style = MaterialTheme.typography.headlineSmall,
                            modifier = Modifier.padding(top = 4.dp))
                        Muted("of ${inr(d.split.total_minor)}. Friends' shares are in People until they pay you back.")
                        Spacer(Modifier.height(10.dp))
                        LinkButton("Cancel split", { confirmCancel = d.split.split_id }, underline = false, color = Brand.GuavaDeep)
                    }
                    d.direction == "debit" && d.kind == "payment" -> SoftCard(padding = PaddingValues(18.dp)) {
                        Eyebrow("Was this shared?")
                        Spacer(Modifier.height(4.dp))
                        Text("Split it equally with friends.", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(12.dp))
                        PrimaryButton("Split this", { splitting = true }, small = true)
                    }
                }
                val kept = d.evidence.filter { it.body.isNotBlank() }
                if (d.evidence.isNotEmpty() && kept.isEmpty()) {
                    SectionHeader("Seen in ${d.evidence.size} alert${if (d.evidence.size == 1) "" else "s"}")
                    Muted("Alert text is removed after 30 days. The payment stays.", style = MaterialTheme.typography.bodySmall)
                }
                if (kept.isNotEmpty()) {
                    SectionHeader("Seen in ${d.evidence.size} alert${if (d.evidence.size == 1) "" else "s"}")
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        kept.take(3).forEach { e ->
                            val sms = e.source_family.contains("sms", ignoreCase = true)
                            AlertPing((if (sms) "Bank SMS" else "App notification") + " · " + when_(e.observed_at), e.body.take(300), sms)
                        }
                    }
                    Muted("Shown as stored: account numbers and references were turned into codes on your phone.",
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 10.dp))
                }
                if (!d.user_excluded && ok) LinkButton("Not a real payment? Don't count it", { exclude(d) },
                    Modifier.align(Alignment.CenterHorizontally).padding(top = 16.dp), color = Brand.Ink2)
            }
            if (picking) CategorySheet(api, t, onClose = { picking = false }, onDone = { picking = false; reload++ })
            if (splitting) SplitSheet(api, t.id, t.amount_minor, onClose = { splitting = false }) { text, names ->
                splitting = false; shareText = text to names; reload++
            }
            if (naming) d.location?.let { loc ->
                TovvySheet(onDismiss = { naming = false }) {
                    Text("Name this place", style = MaterialTheme.typography.headlineMedium)
                    Spacer(Modifier.height(14.dp))
                    NamePlaceFields(api, loc.lat, loc.lon, null, onSaved = { naming = false; AppState.changed(); reload++ }, onNotNow = { naming = false })
                }
            }
        }
    }
    shareText?.let { (text, names) -> ShareSheet(text, names) { shareText = null } }
    confirmCancel?.let { sid ->
        ConfirmDialog("Cancel this split?", "Friends' shares for this payment are removed, so nobody owes you for it any more.",
            confirm = "Cancel split", dismiss = "Keep it", destructive = true, onDismiss = { confirmCancel = null }, onConfirm = {
                confirmCancel = null
                scope.launch {
                    runCatching { withContext(Dispatchers.IO) { api.cancelSplit(sid) } }
                        .onSuccess { snack.show("Split cancelled."); AppState.changed(); reload++ }
                        .onFailure { snack.show(friendly(it)) }
                }
            })
    }
}

/** Category picker (22) + learned snackbar with Undo (23). Learns per payee. */
@Composable
private fun CategorySheet(api: Api, t: Txn, onClose: () -> Unit, onDone: () -> Unit) {
    val snack = LocalSnack.current
    val scope = rememberCoroutineScope()
    val who = payeeName(t.counterparty, "this payee").let { if (t.counterparty?.startsWith("[") != false) "this payee" else it }
    var busy by remember { mutableStateOf(false) }
    fun pick(cat: String) {
        if (cat == t.category) { onClose(); return }
        busy = true
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { api.correct(t.id, t.version, category = cat, applyToPayee = true) } }
                .onSuccess { res: Corrected ->
                    val msg = "Changed to ${label(res.category)}." + when {
                        res.rule_ids.isEmpty() -> ""
                        res.applied_to_others > 0 -> " Also changed ${res.applied_to_others} other payment" +
                            "${if (res.applied_to_others == 1) "" else "s"} from $who, and future ones."
                        else -> " Future payments from $who will be ${label(res.category)} too."
                    }
                    snack.show(msg, action = "Undo") {
                        snack.scope.launch {             // the sheet's own scope is gone by now
                            runCatching {
                                withContext(Dispatchers.IO) {
                                    res.rule_ids.forEach { api.deleteRule(it) }
                                    api.correct(t.id, res.version, category = t.category)
                                }
                            }.onSuccess { AppState.changed() }.onFailure { snack.show(friendly(it)) }
                        }
                    }
                    AppState.changed(); onDone()
                }.onFailure { snack.show(friendly(it)); busy = false }
        }
    }
    TovvySheet(onDismiss = onClose) {
        Text("Pick a category", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(6.dp))
        Muted("We'll use it for $who's past and future payments.", style = TovvyText.Body15)
        Spacer(Modifier.height(14.dp))
        LazyVerticalGrid(GridCells.Fixed(2), Modifier.heightIn(max = 520.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(CATEGORY_LABELS.keys.filter { it != "income_salary" }) { key ->
                val sel = key == t.category
                Row(Modifier.heightIn(min = 52.dp).clip(RoundedCornerShape(16.dp)).background(if (sel) Brand.Primary else Brand.Bg)
                    .border(1.5.dp, if (sel) Brand.Primary else Brand.Line, RoundedCornerShape(16.dp))
                    .clickable(enabled = !busy) { pick(key) }.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(categoryIcon(key), null, Modifier.size(20.dp), tint = if (sel) Brand.OnPrimary else Brand.Ink)
                    Text(label(key), style = MaterialTheme.typography.titleSmall, color = if (sel) Brand.OnPrimary else Brand.Ink,
                        modifier = Modifier.weight(1f), maxLines = 1)
                    if (sel) Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = Brand.OnPrimary)
                }
            }
        }
    }
}

/** Split: who was in (24). Recent people as chips, add new names, live equal shares (server rounding: you keep the paise). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SplitSheet(api: Api, txnId: String, amountMinor: Long, onClose: () -> Unit, onSplit: (String, List<String>) -> Unit) {
    val scope = rememberCoroutineScope()
    val chosen = remember { mutableStateListOf<String>() }
    var recent by remember { mutableStateOf<List<String>>(emptyList()) }
    var typed by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        runCatching { withContext(Dispatchers.IO) { api.people().people.map { it.name } } }.onSuccess { recent = it.take(12) }
    }
    fun add() {
        val n = typed.trim().take(40)
        if (n.isNotEmpty() && chosen.none { it.equals(n, true) }) chosen.add(n)
        typed = ""
    }
    TovvySheet(onDismiss = onClose) {
        Text("Split ${inr(amountMinor)} equally", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(4.dp))
        Muted("Who else was in?", style = TovvyText.Body15)
        Spacer(Modifier.height(14.dp))
        val all = (recent + chosen).distinctBy { it.lowercase() }
        if (all.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            all.forEach { name ->
                val sel = chosen.any { it.equals(name, true) }
                Pill(name, if (sel) PillStyle.Selected else PillStyle.Soft, icon = if (sel) Icons.Rounded.Check else null, onClick = {
                    if (sel) chosen.removeAll { it.equals(name, true) } else chosen.add(name)
                })
            }
        }
        Spacer(Modifier.height(10.dp))
        TovvyField(typed, { typed = it }, "Add a name",
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { add() }),
            trailing = { if (typed.isNotBlank()) IconButton(onClick = { add() }) { Icon(Icons.Rounded.Add, "Add") } })
        if (chosen.isNotEmpty()) {
            val n = chosen.size + 1
            val base = amountMinor / n
            val mine = base + amountMinor % n
            Spacer(Modifier.height(14.dp))
            SoftCard(color = Brand.Surface2, padding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), radius = 16.dp) {
                (listOf("You" to mine) + chosen.map { it to base }).forEach { (who, amt) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Text(who, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text(inr(amt), style = TovvyText.RowAmount.copy(fontSize = MaterialTheme.typography.bodyMedium.fontSize))
                    }
                }
            }
        }
        err?.let { Text(it, color = Brand.GuavaDeep, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp)) }
        Spacer(Modifier.height(16.dp))
        PrimaryButton(if (chosen.size <= 1) "Split with ${if (chosen.isEmpty()) "friends" else "1 friend"}" else "Split with ${chosen.size} friends",
            busy = if (busy) "Splitting…" else null, modifier = Modifier.fillMaxWidth(), onClick = {
                if (typed.isNotBlank()) add()
                if (chosen.isEmpty()) { err = "Add at least one name."; return@PrimaryButton }
                busy = true; err = null
                scope.launch {
                    runCatching { withContext(Dispatchers.IO) { api.split(txnId, chosen.toList()) } }
                        .onSuccess { AppState.changed(); onSplit(it.share_text, chosen.toList()) }
                        .onFailure { err = friendly(it) }
                    busy = false
                }
            })
    }
}

/** Share message (25): the user picks the app and sends it. Tovvy never messages anyone. */
@Composable
fun ShareSheet(text: String, names: List<String>, onClose: () -> Unit) {
    val ctx = LocalContext.current
    TovvySheet(onDismiss = onClose) {
        Text(when (names.size) {
            1 -> "Send ${names[0]} their share"
            2 -> "Send ${names[0]} and ${names[1]} their share"
            else -> "Send ${names.size} friends their share"
        }, style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(6.dp))
        Muted("You choose the app and send it. Tovvy never messages anyone for you.", style = TovvyText.Body15)
        Spacer(Modifier.height(14.dp))
        Text(text, style = TovvyText.Body15, modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp)).background(Brand.Surface2)
            .border(1.dp, Brand.Line, RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp)).padding(16.dp, 14.dp))
        Spacer(Modifier.height(16.dp))
        PrimaryButton("Share message", {
            ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text)
            }, "Share split"))
        }, Modifier.fillMaxWidth())
        LinkButton("Done", onClose, Modifier.align(Alignment.CenterHorizontally))
    }
}

