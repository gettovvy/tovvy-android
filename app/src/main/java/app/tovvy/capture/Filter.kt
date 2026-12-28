package app.tovvy.capture

/**
 * On-device gate: decides whether an SMS/notification may leave the phone at all.
 * Unrelated, personal and OTP/credential messages are discarded here and never uploaded.
 */
object Filter {
    /** Wallet, UPI and bank apps whose notifications may describe money movement. */
    val NOTIFICATION_APPS = setOf(
        "com.google.android.apps.nbu.paisa.user",   // Google Pay
        "com.phonepe.app", "net.one97.paytm", "in.org.npci.upiapp", "in.amazon.mShop.android.shopping",
        "com.csam.icici.bank.imobile", "com.snapwork.hdfc", "com.sbi.lotusintouch", "com.sbi.SBIFreedomPlus",
        "com.axis.mobile", "com.msf.kbank.mobile", "com.cred.club", "com.freecharge.android",
        "com.mobikwik_new", "com.dreamplug.androidapp",
        // SMS apps: used only when direct SMS capture is unavailable (Play flavor / permission denied).
        "com.google.android.apps.messaging", "com.samsung.android.messaging", "com.android.mms",
    )
    val SMS_APPS = setOf("com.google.android.apps.messaging", "com.samsung.android.messaging", "com.android.mms")

    private val DLT_SENDER = Regex("^[A-Z]{2}-[A-Z0-9]{3,9}(-[A-Z])?$")
    private val SHORT_ALPHA = Regex("^[A-Z0-9]{4,9}$")   // short codes; contact names never match
    private val PHONE_SENDER = Regex("^\\+?\\d{6,15}$")
    // QA-5. Strong cues: always a secret. Weak cues ("PIN", "approve", "never share"…) also appear as boilerplate in
    // real debit alerts, so they drop a message only when it carries a code-like number and no completed payment.
    // The Redactor masks every standalone 4-8 digit non-amount number anyway, so a missed wording can't leak a code.
    private val SECRET = Regex(
        "\\b(otp|one[- ]?time|verification code|passcode|cvv|m-?pin|upi pin|password)\\b|" +
            "\\b(your|secure|security|auth\\w*|verification|confirmation) code\\b|\\bcode (is|for)\\b|" +
            "\\b\\d{4,8} is your\\b|\\bto authenticate\\b",
        RegexOption.IGNORE_CASE)
    private val WEAK_SECRET = Regex(
        "\\b(pin|key|approve|approval|expires?|enter|to complete|use this|(do not|don'?t|never) share|" +
            "valid( for| till| upto| up to)? \\d+ ?min)\\b",      // QA-13: whole words ("ENTERTAINMENT" isn't "enter")
        RegexOption.IGNORE_CASE)
    // QA-14: "••4821" is a masked account; "2026-11-26" is a date
    private val CODE_NUMBER = Regex("(?<![\\w₹.,/:*•\\-])\\d{4,8}(?![\\w,/:\\-]|\\.\\d)")
    private val COMPLETED = Regex("\\b(debited|credited|spent|paid|sent|received|withdrawn|transferred|deducted)\\b",
        RegexOption.IGNORE_CASE)
    private val MONEY = Regex(
        "(₹|\\brs\\.?|\\binr|\\busd)\\s?[\\d,]+|\\b(debited|credited|spent|received|paid|sent|refund\\w*|" +
            "withdrawn|transferred|due|bill|mandate|autopay)\\b",
        RegexOption.IGNORE_CASE)

    /** Commercial senders only: personal numbers are never captured. */
    fun isCommercialSender(sender: String?): Boolean {
        val s = sender?.trim() ?: return false
        if (PHONE_SENDER.matches(s.replace(" ", ""))) return false
        return DLT_SENDER.matches(s) || SHORT_ALPHA.matches(s)
    }

    fun looksFinancial(text: String): Boolean = MONEY.containsMatchIn(text)
    /** A code needs a cue AND a code-like number; a strong cue without a completed payment is a code request.
     *  "Rs.1,250 debited … Never share your OTP/PIN" is a real alert with boilerplate: kept (no code number). */
    fun containsSecret(text: String): Boolean {
        val strong = SECRET.containsMatchIn(text)
        val weak = WEAK_SECRET.containsMatchIn(text)
        val completed = COMPLETED.containsMatchIn(text)
        // QA-13: weak cues never fire on a completed payment (boilerplate in real debit/credit/autopay alerts)
        return (strong && hasCodeNumber(text)) || (weak && !completed && hasCodeNumber(text)) || (strong && !completed)
    }

    /** A standalone 4-8 digit number that isn't an amount (₹/Rs/INR before it, or decimals/commas). */
    fun hasCodeNumber(text: String): Boolean = CODE_NUMBER.findAll(text).any { !isAmount(text, it.range.first) }

    internal fun isAmount(text: String, start: Int): Boolean =
        Regex("(₹|rs\\.?|inr|usd)\\s?$", RegexOption.IGNORE_CASE).containsMatchIn(text.substring(maxOf(0, start - 5), start))

    fun acceptSms(sender: String?, body: String): Boolean =
        isCommercialSender(sender) && !containsSecret(body) && looksFinancial(body) && body.length <= 2000

    fun acceptNotification(pkg: String, title: String, text: String, smsCaptureActive: Boolean): Boolean {
        if (pkg !in NOTIFICATION_APPS) return false
        if (smsCaptureActive && pkg in SMS_APPS) return false          // receiver already has the SMS
        if (pkg in SMS_APPS && !isCommercialSender(title)) return false  // personal conversation
        val all = "$title\n$text"
        return !containsSecret(all) && looksFinancial(all) && all.length <= 2000
    }
}
