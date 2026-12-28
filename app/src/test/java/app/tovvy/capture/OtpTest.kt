package app.tovvy.capture

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** QA-5: OTP / one-time codes never leave the phone. Synthetic texts only. */
class OtpTest {
    private val red = Redactor { ns, v -> "${ns}h${v.hashCode().toUInt().toString(16)}" }

    private val otps = listOf(
        "482913 is your code for txn of Rs.5,000.00 at QA STORE. Valid for 10 mins. -HDFC Bank",
        "Use 482913 to authenticate your card payment of INR 2,499.00 at QA MART. Never share this code.",
        "Your secure code for Rs 1500 purchase is 482913",
        "Rs.999 payment: confirmation code 7731, valid till 5 min",
        "Dear customer, 551204 is the OTP for Rs.2,000 transaction",
        // QA-5 reopened: wordings without "code"
        "Rs.2,000.00 transaction at QA SHOPA: enter 739101 to approve. Expires in 5 min.",
        "Your PIN for INR 1,250 payment at QA STOREB is 739102",
        "739103 - use this to complete your Rs 999 purchase on QA APPC",
        "Txn of Rs.3,000 at QA MARTD needs approval. Key: 739104. Valid 3 mins",
    )

    @Test fun codeMessagesAreDropped() {
        otps.forEach { assertFalse(it, Filter.acceptSms("AX-HDFCBK-S", it)) }
        otps.forEach { assertFalse(it, Filter.acceptNotification("net.one97.paytm", "Paytm", it, smsCaptureActive = true)) }
    }

    @Test fun realPaymentAlertsStillPass() {
        listOf(
            "Sent Rs.1200.00 From HDFC Bank A/C *4821 To Green Valley Cafe On 21/12/26 Ref 634512987001 Not You? Call 18002586161",
            "Credit Alert! Rs.500.00 credited to HDFC Bank A/c XX4821 on 27-11-26 from VPA asha@okhdfc (UPI 634512987002)",
            "Rs.649 debited for NETFLIX autopay mandate. Avl bal Rs.12,345",
            // real alerts with security boilerplate must still pass
            "Rs.1,250.00 debited from A/c XX4821 on 28-12-26 to QA CAFE. Never share your OTP/PIN with anyone.",
            "INR 2000 spent on card XX1234 at QA STORE on 28/12/26 14:05. Not you? Block card.",
            // QA-13: "enter" inside ENTERTAINMENT; autopay credit wording
            "Rs.649.00 spent on HDFC Bank Card XX1234 At NETFLIX ENTERTAINMENT SERVICES INDIA LLP on 2026-11-26",
            "Rs.199.00 to NETFLIX ENTERTAINMENT SERVICES INDIA LLP credited via AutoPay mandate. UPI:634900112233",
        ).forEach { assertTrue(it, Filter.acceptSms("AX-HDFCBK-S", it)) }
    }

    @Test fun everyStandaloneCodeNumberIsMaskedButAmountsDatesAccountsStay() {
        listOf("enter 739101 to approve", "Your PIN for INR 1,250 payment at QA STOREB is 739102",
            "739103 - use this", "Key: 739104. Valid 3 mins").forEach { t ->
            val out = red.redact(t)
            assertFalse(out, Regex("7391\\d\\d").containsMatchIn(out))
        }
        val keep = red.redact("Rs.1,250.00 and INR 2000 and ₹4500 debited A/c XX4821 on 28/12/26 14:05")
        listOf("Rs.1,250.00", "INR 2000", "₹4500", "28/12/26", "14:05").forEach { assertTrue(keep, it in keep) }
        assertFalse(keep, "4821" in keep.replace("XX4821", ""))       // account is tokenized, not a code
        val gpay = red.redact("Paid ₹40 to Ramesh. Paid using HDFC Bank ••4821 on 2026-11-26")   // QA-14
        assertTrue(gpay, "2026-11-26" in gpay && "[ACCT:" in gpay && "4821" !in gpay)   // QA-22: tokenized, not [CODE]
    }

    @Test fun shortCodesNextToCodeWordsAreMaskedEvenIfAMessageSlipsThrough() {
        val out = red.redact("Your code 482913 for Rs.5,000.00 txn; 7731 is your PIN")
        assertFalse(out, "482913" in out || "7731" in out)
        assertTrue(out, "Rs.5,000.00" in out)            // amounts are never touched
        val amt = red.redact("Paid Rs.1200 to Cafe, code ABC")
        assertTrue(amt, "Rs.1200" in amt)
    }
}
