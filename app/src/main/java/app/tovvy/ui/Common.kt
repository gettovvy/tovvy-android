package app.tovvy.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.tovvy.data.ApiException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** ₹1,23,456.50 — Indian digit grouping, paise only when non-zero. */
fun inr(minor: Long): String {
    val neg = minor < 0
    val abs = kotlin.math.abs(minor)
    val r = (abs / 100).toString()
    val p = abs % 100
    val grouped = if (r.length <= 3) r else {
        val head = r.dropLast(3)
        head.reversed().chunked(2).joinToString(",").reversed() + "," + r.takeLast(3)
    }
    return (if (neg) "-" else "") + "₹" + grouped + if (p != 0L) ".%02d".format(p) else ""
}

/** Whole rupees for big headline numbers (rounded half up); rows and details keep exact paise. */
fun inrWhole(minor: Long): String = inr(((minor + 50).floorDiv(100)) * 100)

private val dayFmt = DateTimeFormatter.ofPattern("d MMM, h:mm a")
fun when_(iso: String): String = runCatching {
    OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault()).format(dayFmt)
}.getOrDefault(iso).replace("AM", "am").replace("PM", "pm")

/** User-facing category names (P-05a). Order = picker order for payments. */
val CATEGORY_LABELS = linkedMapOf(
    "food_dining" to "Eating out", "food_delivery" to "Food delivery", "groceries" to "Groceries",
    "shopping" to "Shopping", "cabs" to "Cabs", "transport" to "Transport", "travel" to "Travel",
    "fuel" to "Fuel", "bills_utilities" to "Bills", "telecom" to "Phone & internet", "rent_housing" to "Rent",
    "health" to "Health", "entertainment" to "Entertainment", "subscriptions" to "Subscriptions",
    "education" to "Education", "insurance" to "Insurance", "investments" to "Investments",
    "fees_charges" to "Fees", "cash_withdrawal" to "Cash", "transfer_person" to "To a person",
    "transfer_self" to "Own transfer", "lodging" to "Stays", "income_salary" to "Salary", "unknown" to "Other",
)

fun label(category: String): String =
    CATEGORY_LABELS[category] ?: category.replace('_', ' ').replaceFirstChar { it.uppercase() }

fun friendly(e: Throwable): String = when {
    e is ApiException && e.code == 401 -> "Please sign in again."
    e is ApiException && e.error?.contains("split_active") == true -> "This payment is split. Cancel the split first."
    e is ApiException && e.error?.contains("has_settlements") == true ->
        "Someone already paid back part of this split, so it can't be cancelled."
    e is ApiException && e.code == 503 -> "Sign-in isn't set up on the server yet."
    e is ApiException -> "Something went wrong (${e.code})."
    else -> "Can't reach Tovvy. Check your connection."
}

/**
 * Loads data off the main thread. First load shows [placeholder] (skeleton); later reloads keep the last good
 * data on screen (no flicker), and a failed reload keeps it too. [key] changes (AppState.dataVersion) reload.
 */
@Composable
fun <T> Loading(key: Any?, load: suspend () -> T, placeholder: @Composable () -> Unit = { DefaultSkeleton() },
                content: @Composable (T, reload: () -> Unit) -> Unit) {
    var tick by remember { mutableIntStateOf(0) }
    var data by remember { mutableStateOf<Result<T>?>(null) }
    LaunchedEffect(key, tick) {
        val r = withContext(Dispatchers.IO) { runCatching { load() } }
        if (r.isSuccess || data?.isSuccess != true) data = r
    }
    val s = data
    when {
        s == null -> placeholder()
        s.isFailure -> ErrorState(s.exceptionOrNull()!!) { tick++ }
        else -> content(s.getOrThrow()) { tick++ }
    }
}

@Composable
fun DefaultSkeleton() {
    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(5) { SkeletonBlock(56.dp, radius = 16.dp) }
    }
}

@Composable
fun ErrorState(e: Throwable, retry: () -> Unit) {
    val offline = e !is ApiException
    Column(Modifier.fillMaxWidth().padding(20.dp)) {
        EmptyState(if (offline) "Can't reach Tovvy" else "Something went wrong",
            if (offline) "Check your connection. Your alerts are saved on your phone and upload when you're back online."
            else friendly(e), action = "Try again", onAction = retry)
    }
}

private val timeFmt = DateTimeFormatter.ofPattern("h:mm a")
private val dayHeaderFmt = DateTimeFormatter.ofPattern("EEE, d MMM")
private val longFmt = DateTimeFormatter.ofPattern("EEE d MMM, h:mm a")
private val shortDayFmt = DateTimeFormatter.ofPattern("d MMM")

private fun local(iso: String) = runCatching { OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault()) }.getOrNull()

/** "9:14 pm" */
fun timeOf(iso: String): String = local(iso)?.format(timeFmt)?.lowercase() ?: ""
/** "Today" / "Yesterday" / "Sat, 26 Dec" */
fun dayLabel(iso: String): String {
    val d = local(iso)?.toLocalDate() ?: return ""
    val today = java.time.LocalDate.now()
    return when (d) { today -> "Today"; today.minusDays(1) -> "Yesterday"; else -> d.format(dayHeaderFmt) }
}
/** "Sat 26 Dec, 9:14 pm" */
fun longWhen(iso: String): String = local(iso)?.format(longFmt)?.replace("AM", "am")?.replace("PM", "pm") ?: iso
/** "26 Dec" */
fun shortDay(iso: String): String = local(iso)?.format(shortDayFmt) ?: ""

/** A payee name fit to show: tokens like "[acct-…]" fall back to the category name. */
fun payeeName(counterparty: String?, category: String): String =
    counterparty?.takeUnless { it.isBlank() || it.startsWith("[") } ?: label(category)
