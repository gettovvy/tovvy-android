package app.tovvy.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** QA-17/18/19 regressions. Synthetic texts only. */
class RedactionQaTest {
    private val digest = { ns: String, v: String -> "${ns}h${v.hashCode().toUInt().toString(16)}" }
    private val red = Redactor(digest).apply { holderName = { "Rohan Mehta" } }

    @Test fun upiRefFollowedByFullStopIsTokenized() {
        val out = red.redact("Acct XX903 debited for Rs 883.00; CAFE NINE credited. UPI:600000000017. Call 1800000000.")
        assertFalse(out, Regex("\\d{9,}").containsMatchIn(out))
        assertTrue(out, "Rs 883.00" in out)
    }

    @Test fun refresmentsIsNotAReference() {
        val out = red.redact("Paid Rs.120 to SARDAR REFRESHMENTS on 26-11-26")
        assertTrue(out, "SARDAR REFRESHMENTS" in out)
    }

    @Test fun threeAndFourDigitAccountFormsMatch() {
        val a = Regex("\\[ACCT:[^\\]]+]").find(red.redact("ICICI Bank Acct XX903 debited for Rs 50"))!!.value
        val b = Regex("\\[ACCT:[^\\]]+]").find(red.redact("Paid from A/c XX4903 Rs 50"))!!.value
        assertEquals(a, b)
    }

    @Test fun ownFullNameBecomesAccountHolderButFirstNameAloneDoesNot() {
        assertEquals("Rs.5000 trf to [ACCOUNT_HOLDER] done", red.redact("Rs.5000 trf to ROHAN MEHTA done"))
        assertTrue(red.redact("Rs.200 from Rohan Sharma").contains("Rohan Sharma"))
    }

    @Test fun gpayMaskedAccountIsTokenizedAndMatchesSms() {
        val sms = Regex("\\[ACCT:[^\\]]+]").find(red.redact("Sent Rs.12.00 From HDFC Bank A/C *4821 To Raju Tea Corner"))!!.value
        val gpay = red.redact("Paid ₹12 to Raju Tea Corner. Paid using HDFC Bank ••4821")
        assertTrue(gpay, sms in gpay)
        assertFalse(gpay, "4821" in gpay)
    }

    @Test fun ownTokensAreNeverReTokenised() {
        val d = { ns: String, _: String -> "${ns}b123456789abc" }          // a hash with 9+ digits in a row
        val r = Redactor(d)
        val out = r.redact("Rs 500 debited from Kotak A/c XX4821 to SHOP. Ref 600000000101.")
        assertTrue(out, "[ACCT:acct_acctb123456789abc]" in out && "[REF:ref_refb123456789abc]" in out)
        assertFalse(out, "[ID:" in out)
    }
}
