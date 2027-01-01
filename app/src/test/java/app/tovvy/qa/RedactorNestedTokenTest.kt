package app.tovvy.qa

import app.tovvy.capture.Redactor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Ignore
import org.junit.Test

/**
 * QA-56 (manual pass, 1 Jan 2027): a token whose digest happens to contain 9+ consecutive digits is
 * re-tokenised by the final `longDigits` pass, e.g. `[ACCT:acct_b[ID:ref_…]]`. About 3% of 12-hex digests do;
 * the digest is install-keyed, so on an affected install every alert for that account/ref/VPA is mangled and no
 * longer matches the structured statement path (`accountId()` / `refId()` / `payeeId()`).
 *
 * Synthetic data only. Remove @Ignore when EPD fixes QA-56: the test must then pass.
 */
class RedactorNestedTokenTest {
    // A digest with a long digit run, as a real install-keyed digest sometimes is.
    private val r = Redactor { _, _ -> "b12345678901" }

    @Ignore("QA-56 open: remove when Redactor stops re-tokenising inside tokens")
    @Test fun tokensAreNotRetokenised() {
        val out = r.redact("Sent Rs.40.00 from Kotak Bank AC X6612 to qa.shop@okaxis on 01-01-27.UPI Ref 700110000101.")
        assertFalse(out, out.contains("[ID:"))
        assertEquals(3, Regex("\\[(ACCT|VPA|REF):[a-z]+_b12345678901]").findAll(out).count())
    }

    @Test fun plainLongNumbersAreStillTokenised() {   // guard for the fix: QA-17 behaviour must stay
        val out = r.redact("Txn 553369647841 done")
        assertFalse(out, out.contains("553369647841"))
    }
}
