package app.tovvy.ui

import android.content.Intent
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tovvy.data.Api
import app.tovvy.data.Obl
import app.tovvy.data.PersonSummary
import app.tovvy.ui.theme.Brand
import app.tovvy.ui.theme.TovvyText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PeopleScreen() {
    val api = rememberApi()
    var open by remember { mutableStateOf<PersonSummary?>(null) }
    Column {
        TopBar("People")
        Loading(AppState.dataVersion, { api.people() }) { p, _ ->
            val oweYou = p.people.filter { it.owes_you_minor > 0 }.sortedByDescending { it.owes_you_minor }
            val youOwe = p.people.filter { it.you_owe_minor > 0 && it.owes_you_minor == 0L }.sortedByDescending { it.you_owe_minor }
            val sorted = p.people.filter { it.open.isEmpty() }
            LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp)) {
                item {
                    SoftCard(padding = PaddingValues(20.dp), radius = 28.dp) {
                        Eyebrow("Friends owe you", Brand.Jamun)
                        Text(inrWhole(p.total_owed_to_you_minor), style = TovvyText.HeroAmount, modifier = Modifier.padding(top = 4.dp))
                        if (p.total_you_owe_minor > 0) Muted("You owe ${inr(p.total_you_owe_minor)}")
                    }
                }
                if (p.people.isEmpty()) item {
                    EmptyState("Nobody owes you anything. Enjoy it.",
                        "Paid for the group? Open the payment in Activity and tap Split this. People show up here until they've paid you back.")
                }
                if (oweYou.isNotEmpty()) item { SectionHeader("Owe you") }
                oweYou.forEachIndexed { i, per -> item(per.person_id) { if (i > 0) Divider(); PersonRow(per) { open = per } } }
                if (youOwe.isNotEmpty()) item { SectionHeader("You owe") }
                youOwe.forEachIndexed { i, per -> item("o" + per.person_id) { if (i > 0) Divider(); PersonRow(per) { open = per } } }
                if (sorted.isNotEmpty()) item { SectionHeader("All sorted") }
                sorted.forEachIndexed { i, per -> item("s" + per.person_id) { if (i > 0) Divider(); PersonRow(per, null) } }
            }
        }
    }
    open?.let { per -> PersonSheet(api, per) { open = null } }
}

@Composable
private fun PersonRow(per: PersonSummary, onClick: (() -> Unit)?) {
    val large = LocalDensity.current.fontScale >= 1.3f
    val owes = per.owes_you_minor > 0
    val amt = if (owes) per.owes_you_minor else per.you_owe_minor
    val word = if (owes) "owes you" else "you owe"
    val sub = per.open.firstOrNull()?.let { o -> (o.note ?: "A split") + if (per.open.size > 1) " and ${per.open.size - 1} more" else "" }
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).let { if (onClick != null) it.clickable(onClick = onClick) else it }
        .semantics(mergeDescendants = true) {
            contentDescription = if (per.open.isEmpty()) "${per.name}, sorted" else if (owes) "${per.name} owes you ${spoken(inr(amt))}"
                else "You owe ${per.name} ${spoken(inr(amt))}"
        }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar(per.name)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(per.name, style = MaterialTheme.typography.titleMedium)
            sub?.let { Muted(it, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), modifier = Modifier.padding(top = 1.dp)) }
            if (large && per.open.isNotEmpty()) {
                Text(inr(amt), style = TovvyText.OwedAmount.copy(fontSize = 26.sp, lineHeight = 30.sp), modifier = Modifier.padding(top = 4.dp))
                Muted(word, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (per.open.isEmpty()) SortedPill()
        else if (!large) Column(horizontalAlignment = Alignment.End) {
            Text(inr(amt), style = TovvyText.OwedAmount)
            Muted(word, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Person (31): open items with Mark paid / Dismiss, and a nudge the user sends themselves. */
@Composable
private fun PersonSheet(api: Api, per: PersonSummary, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val snack = LocalSnack.current
    val scope = rememberCoroutineScope()
    var dismissing by remember { mutableStateOf<Obl?>(null) }
    var busy by remember { mutableStateOf(false) }
    val owes = per.owes_you_minor > 0
    TovvySheet(onDismiss = onClose) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(per.name, 52.dp)
            Spacer(Modifier.width(14.dp))
            Column {
                Text(per.name, style = MaterialTheme.typography.headlineMedium)
                Muted(if (owes) "Owes you ${inr(per.owes_you_minor)}" else "You owe ${inr(per.you_owe_minor)}")
            }
        }
        Spacer(Modifier.height(16.dp))
        Column(Modifier.verticalScroll(rememberScrollState()).heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            per.open.forEach { o ->
                TovvyCard(padding = PaddingValues(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(o.note ?: "A split", style = MaterialTheme.typography.titleSmall)
                            if (o.remaining_minor != o.principal_minor) Muted("${inr(o.remaining_minor)} left of ${inr(o.principal_minor)}",
                                style = MaterialTheme.typography.bodySmall)
                        }
                        Text(inr(o.remaining_minor), style = TovvyText.OwedAmount)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        PrimaryButton("Mark paid", small = true, enabled = !busy, onClick = {
                            busy = true
                            scope.launch {
                                runCatching { withContext(Dispatchers.IO) { api.settleCash(o.id, o.remaining_minor) } }
                                    .onSuccess { sid ->
                                        snack.sorted(if (o.direction == "owed_to_user") "${per.name} paid you back ${inr(o.remaining_minor)}. Sorted."
                                            else "You paid ${per.name} back ${inr(o.remaining_minor)}. Sorted.", sid, api)
                                        AppState.changed(); onClose()
                                    }.onFailure { snack.show(friendly(it)) }
                                busy = false
                            }
                        })
                        LinkButton("Dismiss", { dismissing = o }, underline = false, color = Brand.GuavaDeep)
                    }
                }
            }
        }
        if (owes) {
            Spacer(Modifier.height(16.dp))
            PrimaryButton("Send ${per.name} a nudge", {
                val text = "Just a nudge about the ${inr(per.owes_you_minor)} from our splits. No rush, whenever you can. Sorted with Tovvy"
                ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text)
                }, "Send a nudge"))
            }, Modifier.fillMaxWidth())
            Muted("You pick the app. Tovvy never messages anyone.", style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp))
        }
    }
    dismissing?.let { o ->
        ConfirmDialog("Dismiss ${inr(o.remaining_minor)}?", "Use this when nobody owes it any more, like a mistake. It won't count " +
            "as paid back and can't be undone.", confirm = "Dismiss", dismiss = "Keep", destructive = true,
            onDismiss = { dismissing = null }, onConfirm = {
                dismissing = null
                scope.launch {
                    runCatching { withContext(Dispatchers.IO) { api.dismissObligation(o.id) } }
                        .onSuccess { snack.show("Dismissed."); AppState.changed(); onClose() }.onFailure { snack.show(friendly(it)) }
                }
            })
    }
}

