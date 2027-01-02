package app.tovvy.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.tovvy.data.ApiException
import app.tovvy.data.ChatItem
import app.tovvy.data.ChatOut
import app.tovvy.data.ChatProposal
import app.tovvy.data.Txn
import app.tovvy.ui.theme.Brand
import app.tovvy.ui.theme.TovvyText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** P-15 suggested questions; the first two are the founder's. The last two ask for a change (ADR-019). */
val ASK_SUGGESTIONS = listOf(
    "Biggest payments this month", "Where did my 'Other' go?", "Where did my money go this month?",
    "Who did I pay the most?", "How much do friends owe me?", "Compare this month with last month",
    "Sort my biggest Other payment", "Split my last dinner equally",
)

private class Exchange(val question: String, val answer: ChatOut? = null, val error: String? = null)

/** This screen's view of the chat. The server keeps 30 days of history; nothing is stored on the phone. */
private val log = mutableStateListOf<Exchange>()

/** ADR-019: what happened to each proposal shown here: "confirmed" | "cancelled" | "undone" | "gone". */
private val decided = mutableStateMapOf<String, String>()

private fun actionError(e: Throwable): String = when {
    e is ApiException && e.error?.contains("proposal_expired") == true -> "This expired. Ask again."
    e is ApiException && e.error?.contains("changed_since") == true -> "Something changed since I suggested this. Ask again."
    e is ApiException && e.error?.contains("proposal_used") == true -> "Already done."
    e is ApiException && e.error?.contains("undo_expired") == true -> "Too late to undo here. Change it from the payment."
    else -> friendly(e)
}

private fun askError(e: Throwable): String = when {
    e is ApiException && e.code == 429 -> "That's today's questions. Ask again tomorrow."
    else -> friendly(e)
}

/** P-15 Ask Tovvy: question → server answer + tappable payments. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AskScreen() {
    val api = rememberApi()
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var opening by remember { mutableStateOf(false) }
    val snack = LocalSnack.current
    val list = rememberLazyListState()

    fun ask(q: String) {
        val question = q.trim()
        if (question.isEmpty() || busy) return
        text = ""; busy = true
        scope.launch {
            val ex = runCatching { withContext(Dispatchers.IO) { api.chat(question) } }
                .fold({ Exchange(question, answer = it) }, { Exchange(question, error = askError(it)) })
            log.add(ex)
            busy = false
        }
    }

    fun openPayment(item: ChatItem) {
        if (opening) return
        opening = true
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { api.transaction(item.id) } }
                .onSuccess { d ->
                    AppState.push(Route.Payment(Txn(d.id, d.kind, d.direction, d.status, d.amount_minor, d.currency, d.occurred_at,
                        d.counterparty, d.category, d.counts_as_spend, d.user_excluded, d.version)))
                }
                .onFailure { snack.show(friendly(it)) }
            opening = false
        }
    }

    var acting by remember { mutableStateOf<String?>(null) }

    fun confirm(p: ChatProposal) {
        if (acting != null) return
        acting = p.id
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { api.confirmAction(p.id) } }
                .onSuccess { out ->
                    decided[p.id] = "confirmed"
                    AppState.changed()
                    snack.show(out.message, action = "Undo") {
                        snack.scope.launch {
                            runCatching { withContext(Dispatchers.IO) { api.undoAction(p.id) } }
                                .onSuccess { decided[p.id] = "undone"; snack.show("Undone."); AppState.changed() }
                                .onFailure { snack.show(actionError(it)) }
                        }
                    }
                }
                .onFailure { e ->
                    if (e is ApiException && e.code in listOf(404, 409, 410)) decided[p.id] = "gone"
                    snack.show(actionError(e))
                }
            acting = null
        }
    }

    fun cancel(p: ChatProposal) {
        if (acting != null) return
        decided[p.id] = "cancelled"
        scope.launch { runCatching { withContext(Dispatchers.IO) { api.cancelAction(p.id) } } }
    }

    var menu by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {                                  // scroll-back: the last 30 days from the server
        if (log.isEmpty()) runCatching { withContext(Dispatchers.IO) { api.chatHistory().items } }.onSuccess { past ->
            if (log.isEmpty()) log.addAll(past.map { Exchange(it.question, answer = ChatOut(it.answer, it.intent, it.items)) })
        }
    }

    LaunchedEffect(log.size, busy) { if (log.isNotEmpty()) list.animateScrollToItem(list.layoutInfo.totalItemsCount.coerceAtLeast(1) - 1) }

    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar("Ask Tovvy", onBack = { log.clear(); AppState.pop() }) {
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "More options") }
                DropdownMenu(menu, { menu = false }, containerColor = Brand.Raised) {
                    DropdownMenuItem({ Text("Clear chat") }, {
                        menu = false
                        scope.launch {
                            runCatching { withContext(Dispatchers.IO) { api.clearChat() } }
                                .onSuccess { log.clear(); snack.show("Chat cleared.") }.onFailure { snack.show(friendly(it)) }
                        }
                    })
                }
            }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp)) {
            if (log.isEmpty()) item {
                Text("Questions about your own payments. Numbers come from your payments, not guesses. You can also ask " +
                    "me to sort payments. Nothing changes until you tap Confirm.", style = TovvyText.Body15)
                Spacer(Modifier.height(14.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ASK_SUGGESTIONS.forEach { s -> Pill(s, onClick = { ask(s) }) }
                }
                Spacer(Modifier.height(16.dp))
                Muted("Your question and the payments needed to answer it go to an AI service (OpenAI) to write the answer. Card " +
                    "and account numbers, phone numbers, UPI IDs and codes like OTPs that you type are scrambled first. " +
                    "Tovvy keeps your chat for 30 days (backups catch up within about a month) so you can scroll back, and the Tovvy team may read it to fix " +
                    "wrong answers. Clear it any time from ⋮.", style = MaterialTheme.typography.bodySmall)
            }
            items(log) { ex -> ExchangeView(ex, ::openPayment, acting, ::confirm, ::cancel) }
            if (busy) item { CircularProgressIndicator(Modifier.padding(8.dp).size(24.dp), color = Brand.Ink, strokeWidth = 2.dp) }
        }
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TovvyField(text, { if (it.length <= 300) text = it }, "e.g. How much on cabs last month?", Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { ask(text) }))
            IconButton(onClick = { ask(text) }, enabled = text.isNotBlank() && !busy) {
                Icon(Icons.AutoMirrored.Rounded.Send, "Ask", tint = if (text.isNotBlank()) Brand.Ink else Brand.Outline)
            }
        }
    }
}

@Composable
private fun ExchangeView(ex: Exchange, onOpen: (ChatItem) -> Unit, acting: String?, onConfirm: (ChatProposal) -> Unit,
                         onCancel: (ChatProposal) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(ex.question, style = MaterialTheme.typography.titleSmall, color = Brand.OnPrimary,
            modifier = Modifier.align(Alignment.End).clip(RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp)).background(Brand.Primary)
                .padding(horizontal = 14.dp, vertical = 10.dp))
        ex.error?.let { Text(it, color = Brand.GuavaDeep, style = MaterialTheme.typography.bodyMedium) }
        ex.answer?.let { a ->
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp)).background(Brand.Surface2).padding(16.dp, 14.dp)) {
                Text(a.answer, style = TovvyText.Body15)
                if (a.items.isNotEmpty()) {
                    Muted("Tap a payment to see it or change its category", style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(top = 10.dp))
                    a.items.forEachIndexed { i, item ->
                        if (i > 0) Divider()
                        PaymentRow(item.payee ?: label(item.category), "${shortDay(item.occurred_at)} · ${label(item.category)}",
                            (if (item.direction == "credit") "+" else "") + inr(item.amount_minor), item.category,
                            subline = item.user_share_minor?.takeIf { it != item.amount_minor }?.let { "Your share ${inr(it)}" },
                            onClick = { onOpen(item) })
                    }
                }
            }
            a.proposal?.let { p -> ProposalCard(p, decided[p.id], acting == p.id, onConfirm, onCancel) }
        }
    }
}

/** ADR-019: the change Tovvy proposed. Only Confirm applies it; the server re-checks everything first. */
@Composable
private fun ProposalCard(p: ChatProposal, state: String?, busy: Boolean, onConfirm: (ChatProposal) -> Unit,
                         onCancel: (ChatProposal) -> Unit) {
    TovvyCard(Modifier.padding(top = 12.dp)) {
        Text(p.summary, style = TovvyText.Body15)
        val size = if (p.payments_count > 0) "${p.payments_count} payment${if (p.payments_count == 1) "" else "s"} · ${inr(p.total_minor)}"
            else inr(p.total_minor)
        Muted(size, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(10.dp))
        when (state) {
            "confirmed" -> Muted("Done.")
            "undone" -> Muted("Undone. Nothing changed.")
            "cancelled" -> Muted("Cancelled. Nothing changed.")
            "gone" -> Muted("Not applied. Ask again.")
            else -> Row(verticalAlignment = Alignment.CenterVertically) {
                PrimaryButton("Confirm", { onConfirm(p) }, busy = if (busy) "Saving" else null, small = true)
                Spacer(Modifier.width(8.dp))
                LinkButton("Cancel", { onCancel(p) }, enabled = !busy)
            }
        }
    }
}
