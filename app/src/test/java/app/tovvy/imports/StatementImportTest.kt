package app.tovvy.imports

import app.tovvy.capture.Redactor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Synthetic data only. */
class StatementImportTest {
    private val digest = { ns: String, v: String ->
        MessageDigest.getInstance("SHA-256").digest("$ns|$v".toByteArray()).joinToString("") { "%02x".format(it) }.take(12)
    }
    private val red = Redactor(digest)

    @Test fun statementTokensEqualSmsTokens() {
        val sms = red.redact("Sent Rs.1200.00 From HDFC Bank A/C *4821 To asha@okhdfc On 21/12/26 Ref 634512987001")
        assertTrue(sms, "acct_${red.accountId("HDFC Bank - 4821")}" in sms)
        assertTrue(sms, "ref_${red.refId("634512987001")}" in sms)
        assertTrue(sms, "payee_${red.payeeId("asha@okhdfc")}" in sms)
        // bare 12-digit RRN (no "Ref" label) is tokenized under the same namespace and value
        assertTrue("ref_${red.refId("634512987001")}" in red.redact("UPI 634512987001 credited"))
    }

    @Test fun amountsAreExactPaise() {
        assertEquals(-120000L, PaytmStatement.parseAmount("-1,200.00"))
        assertEquals(50050L, PaytmStatement.parseAmount("+ Rs. 500.5"))
        assertEquals(99L, PaytmStatement.parseAmount("₹0.99"))
        assertNull(PaytmStatement.parseAmount("—"))
    }

    @Test fun datesInTextAndExcelSerialForms() {
        assertEquals("2026-12-21T14:44+05:30", PaytmStatement.parseWhen("21/12/2026", "14:44:00"))
        assertEquals("2026-12-21T14:44+05:30", PaytmStatement.parseWhen("21 Dec 2026", "2:44 PM"))
        assertEquals("2026-12-21T12:00+05:30", PaytmStatement.parseWhen("46377", null))        // serial date
        assertEquals("2026-12-21T18:00+05:30", PaytmStatement.parseWhen("46377.75", null))     // serial date-time
    }

    @Test fun parsesPaytmLikeSheetFromXlsx() {
        val rows = listOf(
            listOf("Paytm UPI Statement"),
            listOf(),
            listOf("Date", "Time", "Transaction Details", "Other Transaction Details (UPI ID or A/c No)",
                "Your Account", "Amount", "UPI Ref No.", "Order ID", "Remarks", "Tags", "Comment"),
            listOf("21/12/2026", "14:44:00", "Paid to Green Valley Cafe", "gvcafe@ybl", "HDFC Bank - 4821",
                "-1,200.00", "634512987001", "", "", "#Food", ""),
            listOf("22/12/2026", "09:10:00", "Received from Asha Rao 9876543210", "asha@okhdfc", "HDFC Bank - 4821",
                "+400", "634512987002", "", "", "", ""),
            listOf("23/12/2026", "10:00:00", "Paid to Tea Stall", "tea@paytm", "HDFC Bank - 4821", "-60", "", "", "", "", ""),
            listOf("23/12/2026", "10:00:00", "Paid to Tea Stall", "tea@paytm", "HDFC Bank - 4821", "-60", "", "", "", "", ""),
            listOf("garbage", "", "", "", "", "abc", "", "", "", "", ""),
        )
        val sheets = Xlsx.read(xlsx(rows).inputStream())
        val res = PaytmStatement(red).parse(sheets)
        assertEquals(4, res.rows.size)
        assertEquals(1, res.skipped)
        val (cafe, asha, tea1, tea2) = res.rows
        assertEquals("debit", cafe.direction); assertEquals(120000L, cafe.amount_minor)
        assertEquals("Green Valley Cafe", cafe.counterparty); assertEquals("#Food", cafe.tag)
        assertEquals(red.refId("634512987001"), cafe.ref_token)
        assertEquals(red.accountId("4821"), cafe.account_token)
        assertEquals("2026-12-21T14:44+05:30", cafe.occurred_at)
        assertEquals("credit", asha.direction); assertEquals(40000L, asha.amount_minor)
        assertTrue("phone redacted", asha.counterparty!!.contains("[PHONE]") && !asha.counterparty!!.contains("98765"))
        assertEquals(1, tea1.occurrence); assertEquals(2, tea2.occurrence)
        val raw = res.rows.toString()
        assertTrue("no raw identifiers leave the parser", listOf("gvcafe@ybl", "634512987001", "4821").none { it in raw })
    }

    /** Minimal xlsx writer for tests (shared strings + one sheet). */
    private fun xlsx(rows: List<List<String>>): ByteArray {
        val strings = rows.flatten().filter { it.isNotEmpty() }.distinct()
        fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;")
        val sheet = buildString {
            append("<worksheet><sheetData>")
            rows.forEachIndexed { ri, r ->
                append("<row r=\"${ri + 1}\">")
                r.forEachIndexed { ci, v ->
                    if (v.isNotEmpty()) append("<c r=\"${'A' + ci}${ri + 1}\" t=\"s\"><v>${strings.indexOf(v)}</v></c>")
                }
                append("</row>")
            }
            append("</sheetData></worksheet>")
        }
        val files = mapOf(
            "xl/workbook.xml" to """<workbook xmlns:r="r"><sheets><sheet name="Passbook" sheetId="1" r:id="rId1"/></sheets></workbook>""",
            "xl/_rels/workbook.xml.rels" to """<Relationships><Relationship Id="rId1" Target="worksheets/sheet1.xml"/></Relationships>""",
            "xl/sharedStrings.xml" to "<sst>" + strings.joinToString("") { "<si><t>${esc(it)}</t></si>" } + "</sst>",
            "xl/worksheets/sheet1.xml" to sheet,
        )
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z -> files.forEach { (n, c) -> z.putNextEntry(ZipEntry(n)); z.write(c.toByteArray()); z.closeEntry() } }
        return bos.toByteArray()
    }

    @Test fun phonePeCsvParsesRedactsAndMarksOwnTransfers() {
        val csv = "Transaction Statement for 9876543210,,,,,,,\n" +
            "Duration,\"1 Dec, 2026 - 28 Dec, 2026\",,,,,,\n,,,,,,,\n" +
            "Date,Time,Transaction Details,Transaction ID,UTR,Transaction Type,Credit/debit instrument,Amount\n" +
            "\"Dec 28, 2026\",8:15 PM,Paid to GREEN VALLEY CAFE,T0000000000000000000001,600000000101,DEBIT,Paid by XXXXXX4821,40\n" +
            "\"Dec 12, 2026\",1:10 PM,Paid to ZOMATO,T0000000000000000000002,600000000102,DEBIT,Paid by XXXXXX4821,212.50\n" +
            "\"Dec 23, 2026\",4:00 PM,Transfer to XXXXXX9911,T0000000000000000000003,600000000103,DEBIT,Paid by XXXXXX4821,3000\n" +
            "\"Dec 22, 2026\",4:00 PM,Paid to SUNRISE STORES,T0000000000000000000006,600000000106,DEBIT,Paid by XXXXXX9911,120\n" +
            "\"Dec 01, 2026\",9:00 AM,Transfer to XXXXXX5555,T0000000000000000000007,600000000107,DEBIT,Paid by XXXXXX4821,15000\n" +
            "\"Dec 23, 2026\",6:30 PM,Received from Asha Rao,T0000000000000000000004,600000000104,CREDIT,Credited to XXXXXX4821,1500\n" +
            "\"Dec 10, 2026\",10:00 AM,Mobile recharged 9876543210,NB0000000000000000000000005,600000000105,DEBIT,Paid by XXXXXX4821,299\n" +
            ",,,,,,,\nThis is an automatically generated statement. Customer(s) are requested to notify PhonePe,,,,,,,\n"
        val r = PaytmStatement(red).parse(listOf(Csv.read(csv)))
        assertEquals("phonepe", r.source)
        assertEquals(7, r.rows.size)
        assertEquals(0, r.skipped)
        val cafe = r.rows[0]
        assertEquals("GREEN VALLEY CAFE", cafe.counterparty); assertEquals("debit", cafe.direction); assertEquals(4000L, cafe.amount_minor)
        assertTrue(cafe.occurred_at.startsWith("2026-12-28T20:15") && cafe.occurred_at.endsWith("+05:30"))
        assertEquals(21250L, r.rows[1].amount_minor)                                     // paise, never floats
        assertEquals("[ACCOUNT_HOLDER]", r.rows[2].counterparty)          // 9911 is the user's own (Paid by XXXXXX9911)
        assertEquals("Bank account transfer", r.rows[4].counterparty)    // 5555 isn't: rent to a landlord stays spending
        assertEquals("credit", r.rows[5].direction)
        val all = r.rows.joinToString { "${it.counterparty} ${it.ref_token} ${it.account_token}" }
        assertTrue(all, "9876543210" !in all && "600000000101" !in all && "4821" !in all)  // phone, UTR, a/c redacted
    }
}
