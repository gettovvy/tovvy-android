package app.tovvy.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureTest {
    private val r = Redactor { ns, v -> "h" + (ns + v).hashCode().toUInt().toString(16).take(6) }

    @Test fun keepsAmountsMerchantsAndNames() {
        val out = r.redact("Sent Rs.1,200.00 From HDFC Bank A/C *1234 To Green Valley Cafe On 21/12/26 Ref 633512345678")
        assertTrue(out.contains("Rs.1,200.00"))
        assertTrue(out.contains("Green Valley Cafe"))
        assertFalse(out.contains("1234 ") || out.contains("633512345678"))
        assertTrue(out.contains("[ACCT:acct_") && out.contains("[REF:ref_"))
    }

    @Test fun sameReferenceSameToken() {
        val a = r.redact("UPI Ref No 0000633512345678")
        val b = r.redact("ref 633512345678")
        assertEquals(Regex("\\[REF:[^]]+]").find(a)!!.value, Regex("\\[REF:[^]]+]").find(b)!!.value)
    }

    @Test fun removesContactAndIdentity() {
        val out = r.redact("Call 9876543210 or mail me@x.com, VPA asha.rao@okicici PAN ABCDE1234F see https://bank.in/x")
        assertFalse(out.contains("9876543210") || out.contains("me@x.com") || out.contains("asha.rao") ||
            out.contains("ABCDE1234F") || out.contains("bank.in"))
    }

    @Test fun balanceWithIndianGroupingSurvives() {
        assertTrue(r.redact("Avl Bal Rs 13,33,847.90").contains("13,33,847.90"))
    }

    @Test fun filterDropsOtpPersonalAndNoise() {
        assertFalse(Filter.acceptSms("AX-HDFCBK-T", "123456 is your OTP for txn of Rs.500. Do not share"))
        assertFalse(Filter.acceptSms("+919876543210", "Paid you Rs.400 for dinner"))
        assertFalse(Filter.acceptSms("AX-HDFCBK-T", "Your statement is ready to view"))
        assertTrue(Filter.acceptSms("AX-HDFCBK-T", "Sent Rs.275.00 From HDFC Bank A/C *1234 To X"))
        assertTrue(Filter.acceptSms("JX-HDFCBK-S", "Credit Alert! Rs.50000.00 credited to HDFC Bank A/c"))
    }

    @Test fun notificationRules() {
        assertTrue(Filter.acceptNotification("net.one97.paytm", "Received ₹180 from Kirti", "Deposited", false))
        assertFalse(Filter.acceptNotification("com.whatsapp", "Asha", "sent ₹400", false))
        assertFalse(Filter.acceptNotification("com.google.android.apps.messaging", "AX-HDFCBK-T",
            "Sent Rs.10 to X", smsCaptureActive = true))
        assertTrue(Filter.acceptNotification("com.google.android.apps.messaging", "AX-HDFCBK-T",
            "Sent Rs.10 to X", smsCaptureActive = false))
        assertFalse(Filter.acceptNotification("com.google.android.apps.messaging", "Mom", "send ₹500 pls", false))
    }
}
