package app.tovvy.capture

/**
 * Removes identifiers before upload. Account numbers, references and UPI handles become install-keyed,
 * non-reversible tokens (stable on this device, so the server can match alerts about the same payment).
 * Amounts, dates, merchant and counterparty names are kept: they are what Tovvy needs to work.
 */
class Redactor(private val digest: (ns: String, value: String) -> String) {
    /** Supplier of the user's own full name (set by Capture); kept off the constructor so `Redactor { ns, v -> }` works. */
    var holderName: () -> String? = { null }

    /** QA-19: the user's own full name (from Google sign-in) becomes [ACCOUNT_HOLDER]: own-transfer evidence for the
     *  server, and the user's name never leaves the phone. Full name only: a first name alone could be a friend. */
    private fun holder(s: String): String {
        val parts = holderName()?.trim()?.split(Regex("\\s+"))?.filter { it.length >= 2 } ?: return s
        if (parts.size < 2) return s
        val fwd = parts.joinToString("\\s+") { Regex.escape(it) }
        val rev = parts.reversed().joinToString("\\s+") { Regex.escape(it) }
        return Regex("\\b($fwd|$rev)\\b", RegexOption.IGNORE_CASE).replace(s, "[ACCOUNT_HOLDER]")
    }

    private fun tok(kind: String, ns: String, v: String) = "[$kind:${ns}_${digest(ns, v.lowercase())}]"

    /** Token ids (hash part only) for structured sources like statements: identical to what [redact] emits for
     *  the same value in an SMS/notification, so the server can match across sources. */
    fun payeeId(vpa: String) = digest("payee", vpa.trim().lowercase())
    fun accountId(digits: String) = digest("acct", digits.filter(Char::isDigit).takeLast(3))   // QA-18b: banks show 3 or 4
    fun refId(ref: String) = digest("ref", ref.trim().trimStart('0').ifEmpty { "0" }.lowercase())

    private val url = Regex("\\b(?:https?://|www\\.)\\S+|\\b[a-z0-9-]+\\.(?:com|in|co|me|ly|io)/\\S*",
        RegexOption.IGNORE_CASE)
    private val email = Regex("\\b[\\w.+-]+@[\\w-]+\\.[\\w.]+\\b")
    private val vpa = Regex("\\b([\\w.\\-]{2,})@([a-zA-Z]{2,})\\b")
    private val pan = Regex("\\b[A-Z]{5}\\d{4}[A-Z]\\b")
    private val acct = Regex(
        "\\b(a/?c|acct|account|card)(\\s*(?:no\\.?|number|ending(?: with)?|ending in)?)\\s*[:#]?\\s*[xX*•.]*(\\d{3,6})\\b",
        RegexOption.IGNORE_CASE)
    // QA-17/18c: "UPI:600000000017." is a reference; "SARDAR REFRESHMENTS" is not (boundary + must contain a digit)
    private val ref = Regex(
        "\\b(upi ref(?:\\.|erence)?(?: no\\.?)?|upi|ref(?:erence)?(?: no\\.?| id)?|refno|utr|rrn|txn(?: id| no\\.?)?|" +
            "transaction id)\\b\\s*[:#.\\-]?\\s*(?=[A-Za-z]*\\d)([A-Za-z0-9]{6,})",
        RegexOption.IGNORE_CASE)
    // QA-22: a masked account without a label ("Paid using HDFC Bank ••4821", "XX2207") is still an account:
    // same last-3 token as the labelled form, so SMS *4821 = GPay ••4821, and the digits never upload in clear.
    private val maskedAcct = Regex("(?<![\\w\\[])[xX*•●]{2,}\\s?(\\d{3,6})(?!\\d)")
    private val phone = Regex("(?<![\\w,.])(?:\\+91[\\s-]?)?[6-9]\\d{9}(?![\\w,.])")
    // QA-14: "••4821" is a masked account and "2026-11-26" a date: neither is a code
    private val shortNumber = Regex("(?<![\\w₹.,/:*•\\[-])\\d{4,8}(?![\\w,/:\\]\\-]|\\.\\d)")
    // QA-17: a trailing full stop or comma ends it. Letters before the run are fine (QA-60: NEFT UTR "N2633…",
    // UMRN "HDFC7072…" must be tokenised); only a run that starts inside one of our own tokens is skipped
    // ("[ACCT:acct_b123456789a]" has 9+ digits in its hash ~3% of the time).
    private val longDigits = Regex("(?<![\\d,.])\\d{9,}(?!\\d|[,.]\\d)")
    private val ownToken = Regex("\\[[A-Z]+:[a-z]+_[0-9a-z]+\\]")
    // Defense in depth for QA-5: a short number next to code/OTP/PIN wording is a secret, never uploaded.
    private val codeNear = Regex("(?i)\\b(code|otp|pin|passcode)\\b([^\\d₹]{0,15})(?<![\\d,.])\\d{4,8}(?![\\d,.])")
    private val codeBefore = Regex("(?i)(?<![\\d,.₹])\\b\\d{4,8}\\b(?=\\s+(is|as) your\\b)")

    fun redact(input: String): String {
        var s = holder(input)
        s = url.replace(s, "[URL]")
        s = email.replace(s, "[EMAIL]")
        s = vpa.replace(s) { tok("VPA", "payee", it.value) }
        s = pan.replace(s, "[PAN]")
        s = acct.replace(s) { m -> "${m.groupValues[1]}${m.groupValues[2]} ${tok("ACCT", "acct", m.groupValues[3].takeLast(3))}" }
        s = maskedAcct.replace(s) { m -> tok("ACCT", "acct", m.groupValues[1].takeLast(3)) }
        s = ref.replace(s) { m -> "${m.groupValues[1]} ${tok("REF", "ref", m.groupValues[2].trimStart('0').ifEmpty { "0" })}" }
        s = phone.replace(s, "[PHONE]")
        s = codeNear.replace(s) { m -> "${m.groupValues[1]}${m.groupValues[2]}[CODE]" }
        s = codeBefore.replace(s, "[CODE]")
        // QA-5 safety net: any remaining standalone 4-8 digit number that isn't an amount is treated as a code.
        // (Dates/times contain / : -, masked accounts start with X/*, amounts follow ₹/Rs/INR or carry decimals.)
        s = shortNumber.replace(s) { m -> if (Filter.isAmount(s, m.range.first)) m.value else "[CODE]" }
        val spans = ownToken.findAll(s).map { it.range }.toList()
        s = longDigits.replace(s) { m ->
            if (spans.any { m.range.first in it }) m.value else tok("ID", "ref", m.value)
        }
        return s
    }
}
