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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import app.tovvy.data.Txn
import app.tovvy.ui.theme.Brand
import app.tovvy.ui.theme.TovvyText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** P-15 suggested questions; the first two are the founder's. */
val ASK_SUGGESTIONS = listOf(
    "Biggest payments this month", "Where did my 'Other' go?", "Where did my money go this month?",
    "Who did I pay the most?", "How much do friends owe me?", "Compare this month with last month",
)

private class Exchange(val question: String, val answer: ChatOut? = null, val error: String? = null)

/** Kept for the screen's lifetime only: nothing about questions is stored on the phone. */
private val log = mutableStateListOf<Exchange>()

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

    LaunchedEffect(log.size, busy) { if (log.isNotEmpty()) list.animateScrollToItem(list.layoutInfo.totalItemsCount.coerceAtLeast(1) - 1) }

    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar("Ask Tovvy", onBack = { log.clear(); AppState.pop() })
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp)) {
            if (log.isEmpty()) item {
                Text("Questions about your own payments. Numbers come from your payments, not guesses.", style = TovvyText.Body15)
                Spacer(Modifier.height(14.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ASK_SUGGESTIONS.forEach { s -> Pill(s, onClick = { ask(s) }) }
                }
                Spacer(Modifier.height(16.dp))
                Muted("Your question and the payments needed to answer it go to an AI service (OpenAI) to write the answer.",
                    style = MaterialTheme.typography.bodySmall)
            }
            items(log) { ex -> ExchangeView(ex, ::openPayment) }
            if (busy) item { CircularProgressIndicator(Modifier.padding(8.dp).size(24.dp), color = Brand.Jamun, strokeWidth = 2.dp) }
        }
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TovvyField(text, { if (it.length <= 300) text = it }, "e.g. How much on cabs last month?", Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { ask(text) }))
            IconButton(onClick = { ask(text) }, enabled = text.isNotBlank() && !busy) {
                Icon(Icons.AutoMirrored.Rounded.Send, "Ask", tint = if (text.isNotBlank()) Brand.Jamun else Brand.Outline)
            }
        }
    }
}

@Composable
private fun ExchangeView(ex: Exchange, onOpen: (ChatItem) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(ex.question, style = MaterialTheme.typography.titleSmall, color = Color.White,
            modifier = Modifier.align(Alignment.End).clip(RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp)).background(Brand.Jamun)
                .padding(horizontal = 14.dp, vertical = 10.dp))
        ex.error?.let { Text(it, color = Brand.GuavaDeep, style = MaterialTheme.typography.bodyMedium) }
        ex.answer?.let { a ->
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp)).background(Brand.RoseMilk2).padding(16.dp, 14.dp)) {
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
        }
    }
}
