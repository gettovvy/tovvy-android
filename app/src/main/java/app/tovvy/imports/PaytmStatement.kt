package app.tovvy.imports

import app.tovvy.capture.Redactor
import app.tovvy.data.StatementRowIn
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatterBuilder
import java.util.Locale

/**
 * Paytm UPI statement (.xlsx) -> redacted structured rows. Runs on the phone: raw UPI ids, account numbers and
 * references never leave it; they become the same install-keyed tokens the SMS/notification redactor emits.
 *
 * Column headers are matched by alias, not position, because Paytm has changed the layout over time.
 * PROVISIONAL until verified against a real statement file.
 */
class PaytmStatement(private val redactor: Redactor) {

    data class Result(val rows: List<StatementRowIn>, val skipped: Int, val sheet: String?, val source: String = "paytm")

    class Unrecognized : Exception("This doesn't look like a Paytm or PhonePe statement.")

    private var own: Set<String> = emptySet()

    private enum class Col { DATE, TIME, DETAILS, OTHER, ACCOUNT, AMOUNT, REF, STATUS, TAG, TYPE }

    private val aliases = mapOf(
        Col.DATE to listOf("date", "transaction date", "txn date", "date & time", "date and time"),
        Col.TIME to listOf("time", "transaction time"),
        Col.DETAILS to listOf("transaction details", "details", "description", "narration", "paid to / received from"),
        Col.OTHER to listOf("other transaction details (upi id or a/c no)", "other transaction details", "upi id",
            "vpa", "other party"),
        Col.ACCOUNT to listOf("your account", "account", "bank account", "credit/debit instrument"),
        Col.AMOUNT to listOf("amount", "amount (rs.)", "amount (inr)", "amount(rs)"),
        Col.REF to listOf("upi ref no.", "upi ref no", "upi ref. no.", "upi reference no", "upi ref", "rrn", "utr"),
        Col.STATUS to listOf("status", "transaction status"),
        Col.TAG to listOf("tags", "tag", "category"),
        Col.TYPE to listOf("type", "dr/cr", "debit/credit", "transaction type"),
    )

    fun parse(sheets: List<Xlsx.Sheet>): Result {
        for (sheet in sheets) {
            val hdrIdx = sheet.rows.take(40).indexOfFirst { header(it) != null }
            if (hdrIdx < 0) continue
            val cols = header(sheet.rows[hdrIdx])!!
            val out = ArrayList<StatementRowIn>()
            var skipped = 0
            // QA: "Transfer to XXXXXX1234" is an own transfer only when 1234 is one of the user's own instruments in this
            // statement ("Paid by / Credited to XXXXXX1234"); rent to a landlord's account must stay spending.
            own = cols[Col.ACCOUNT]?.let { a -> sheet.rows.drop(hdrIdx + 1).mapNotNull { r ->
                r.getOrNull(a)?.let { LAST4.findAll(it).lastOrNull()?.value?.takeLast(4) } }.toSet() } ?: emptySet()
            for (r in sheet.rows.drop(hdrIdx + 1)) {
                if (r.all { it.isNullOrBlank() }) continue
                if (cols[Col.AMOUNT]?.let { r.getOrNull(it) }.isNullOrBlank()) continue   // footers and notes, not rows
                val row = runCatching { toRow(r, cols) }.getOrNull()
                if (row == null) skipped++ else out += row
            }
            // PhonePe's export (CSV) has a "Credit/debit instrument" column; Paytm's (.xlsx) doesn't
            val phonepe = sheet.rows[hdrIdx].any { it?.trim()?.lowercase() == "credit/debit instrument" }
            return Result(withOccurrence(out), skipped, sheet.name, if (phonepe) "phonepe" else "paytm")
        }
        throw Unrecognized()
    }

    private fun header(cells: List<String?>): Map<Col, Int>? {
        val norm = cells.map { it?.trim()?.lowercase()?.replace(Regex("\\s+"), " ") }
        val found = HashMap<Col, Int>()
        for ((col, names) in aliases) {
            val i = norm.indexOfFirst { it != null && it in names }
            if (i >= 0) found[col] = i
        }
        return found.takeIf { Col.DATE in it && Col.AMOUNT in it && (Col.DETAILS in it || Col.OTHER in it) }
    }

    private fun toRow(r: List<String?>, c: Map<Col, Int>): StatementRowIn? {
        fun cell(col: Col) = c[col]?.let { r.getOrNull(it) }?.trim()?.ifEmpty { null }
        val amountRaw = cell(Col.AMOUNT) ?: return null
        val signed = parseAmount(amountRaw) ?: return null
        val details = cell(Col.DETAILS) ?: ""
        val type = cell(Col.TYPE)?.lowercase()
        val direction = when {
            type != null && (type.startsWith("cr") || "credit" in type) -> "credit"
            type != null && (type.startsWith("dr") || "debit" in type) -> "debit"
            amountRaw.trim().startsWith("+") -> "credit"
            amountRaw.trim().startsWith("-") -> "debit"
            RECEIVED.containsMatchIn(details) -> "credit"
            PAID.containsMatchIn(details) -> "debit"
            else -> return null
        }
        val at = parseWhen(cell(Col.DATE) ?: return null, cell(Col.TIME)) ?: return null
        val other = cell(Col.OTHER)
        val vpa = other?.let { VPA.find(it)?.value }
        // PhonePe "Transfer to XXXXXX6264": money moved to the user's own account -> own transfer on the server
        val ownTo = OWN_ACCOUNT.find(details.trim())?.groupValues?.get(2)?.takeLast(4)
        val name = when {
            ownTo != null && ownTo in own -> "[ACCOUNT_HOLDER]"
            ownTo != null -> "Bank account transfer"                 // someone else's account: stays To a person
            else -> PREFIX.replace(details, "").trim().ifEmpty { null }?.let { redactor.redact(it).take(120) }
        }
        val status = when (cell(Col.STATUS)?.lowercase()) {
            null, "", "success", "successful", "completed" -> "successful"
            "failed", "failure", "declined" -> "failed"
            "pending", "processing" -> "pending"
            else -> "successful"
        }
        val refDigits = cell(Col.REF)?.let { REF.find(it)?.value }
        val acctDigits = cell(Col.ACCOUNT)?.let { LAST4.findAll(it).lastOrNull()?.value }
        return StatementRowIn(
            occurred_at = at, direction = direction, amount_minor = kotlin.math.abs(signed), status = status,
            counterparty = name, payee_token = vpa?.let(redactor::payeeId),
            account_token = acctDigits?.let(redactor::accountId), ref_token = refDigits?.let(redactor::refId),
            tag = cell(Col.TAG)?.split(Regex("[,\\s]+"))?.firstOrNull { it.startsWith("#") || it.isNotBlank() }?.take(40),
        )
    }

    /** Two genuinely identical rows (same time/amount/party/no ref) must stay two transactions. */
    private fun withOccurrence(rows: List<StatementRowIn>): List<StatementRowIn> {
        val seen = HashMap<StatementRowIn, Int>()
        return rows.map { r -> val n = (seen[r] ?: 0) + 1; seen[r] = n; if (n == 1) r else r.copy(occurrence = n) }
    }

    companion object {
        private val IST: ZoneId = ZoneId.of("Asia/Kolkata")
        private val RECEIVED = Regex("^(received|money received|refund|cashback)", RegexOption.IGNORE_CASE)
        private val PAID = Regex("^(paid|sent|money sent|payment to|transferred)", RegexOption.IGNORE_CASE)
        private val PREFIX = Regex("^(paid to|money sent to|sent to|received from|money received from|payment to|" +
            "transferred to)\\s*", RegexOption.IGNORE_CASE)
        private val OWN_ACCOUNT = Regex("^transfer(red)? to x+(\\d{3,4})$", RegexOption.IGNORE_CASE)
        private val VPA = Regex("[\\w.\\-]{2,}@[a-zA-Z]{2,}")
        private val REF = Regex("\\d{6,}")
        private val LAST4 = Regex("\\d{4,}")
        private val DATE_FORMATS = listOf("d/M/yyyy", "d-M-yyyy", "d MMM yyyy", "d MMM, yyyy", "yyyy-MM-dd", "d/M/yy",
            "d-MMM-yyyy", "d-MMM-yy", "MMM d, yyyy", "MMM dd, yyyy").map { DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(it)
            .toFormatter(Locale.ENGLISH) }
        private val TIME_FORMATS = listOf("H:mm:ss", "H:mm", "h:mm:ss a", "h:mm a", "hh:mm a")
            .map { DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(it).toFormatter(Locale.ENGLISH) }

        /** "-1,200.00", "+ Rs. 500", "₹1,200" -> signed paise. Never via floating point. */
        internal fun parseAmount(raw: String): Long? {
            val neg = raw.trim().startsWith("-")
            val m = Regex("(\\d[\\d,]*)(?:\\.(\\d{1,2}))?").find(raw.replace(" ", "")) ?: return null
            val rupees = m.groupValues[1].replace(",", "").toLongOrNull() ?: return null
            val paise = m.groupValues[2].padEnd(2, '0').ifEmpty { "00" }.toLong()
            val v = rupees * 100 + paise
            return if (v == 0L) null else if (neg) -v else v
        }

        internal fun parseWhen(date: String, time: String?): String? {
            val d: LocalDate
            var t: LocalTime? = null
            val serial = date.toDoubleOrNull()
            if (serial != null && serial > 20000) {               // Excel serial date(-time)
                val days = serial.toLong()
                d = LocalDate.of(1899, 12, 30).plusDays(days)
                val frac = serial - days
                if (frac > 0) t = LocalTime.ofSecondOfDay(Math.round(frac * 86400).coerceAtMost(86399))
            } else {
                val parts = date.trim().split(Regex("\\s+(?=\\d{1,2}:\\d{2})"), limit = 2)
                d = DATE_FORMATS.firstNotNullOfOrNull { f -> runCatching { LocalDate.parse(parts[0].trim(), f) }.getOrNull() }
                    ?: return null
                if (parts.size == 2) t = parseTime(parts[1])
            }
            if (time != null) t = parseTime(time) ?: t
            return LocalDateTime.of(d, t ?: LocalTime.NOON).atZone(IST).toOffsetDateTime().toString()
        }

        private fun parseTime(raw: String): LocalTime? {
            raw.trim().toDoubleOrNull()?.let { f -> if (f < 1) return LocalTime.ofSecondOfDay(Math.round(f * 86400).coerceAtMost(86399)) }
            return TIME_FORMATS.firstNotNullOfOrNull { f -> runCatching { LocalTime.parse(raw.trim().uppercase(), f) }.getOrNull() }
        }
    }
}
