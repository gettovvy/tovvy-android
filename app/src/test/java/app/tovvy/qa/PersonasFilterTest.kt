package app.tovvy.qa

import app.tovvy.capture.Filter
import app.tovvy.capture.Redactor
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.JsonNull
import org.junit.Test
import java.io.File

/**
 * QA: replays every raw alert of the synthetic personas-v1 dataset (docs/qa/datasets/personas-v1) through the
 * real on-device Filter + Redactor and scores it against the answer key (README checklist row 1):
 *  - every `device`-stage drop must be discarded, and **no payment alert may be discarded**
 *  - anything that passes must leave the phone with no OTP-like code, phone number, UPI ID or long digit run
 *
 * Also writes what the phone would upload (real Filter + Redactor, holder name = persona's full name, event shape as
 * Capture.kt builds it) to app/build/qa/personas-events/<user>.jsonl, which backend/tests/qa/replay_personas.py
 * replays (`--phone kotlin`), so the server replay never drifts from the shipped phone code.
 *
 * Report-only: never fails (EPD's suite stays green while bugs are open). Results go to
 * app/build/qa/personas-filter.md; QA reads them and files bugs. Synthetic data only, no network.
 */
class PersonasFilterTest {
    private val users = File("../../docs/qa/datasets/personas-v1/users")
    private val red = Redactor { ns, v -> "${ns}h${v.hashCode().toUInt().toString(16)}" }
    private val json = Json { ignoreUnknownKeys = true }

    private val phone = Regex("(?<![\\w,.])(?:\\+91[\\s-]?)?[6-9]\\d{9}(?![\\w,.])")
    private val vpa = Regex("\\b[\\w.\\-]{2,}@[a-zA-Z]{2,}\\b")
    private val longDigits = Regex("\\d{9,}")
    private val bareCode = Regex("(?<![\\d,.₹]|Rs\\.?\\s?|INR\\s?)\\b\\d{4,8}\\b(?![\\d,.]|\\s?(?:am|pm|hrs))", RegexOption.IGNORE_CASE)

    private fun csv(line: String): List<String> {
        val out = mutableListOf<String>(); val sb = StringBuilder(); var q = false; var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                q && c == '"' && i + 1 < line.length && line[i + 1] == '"' -> { sb.append('"'); i++ }
                c == '"' -> q = !q
                c == ',' && !q -> { out.add(sb.toString()); sb.clear() }
                else -> sb.append(c)
            }
            i++
        }
        out.add(sb.toString()); return out
    }

    private fun records(f: File): List<Map<String, String>> {
        // fields may contain quoted newlines: join physical lines until quotes balance
        val lines = f.readLines(); val rows = mutableListOf<String>(); val buf = StringBuilder()
        for (l in lines) {
            if (buf.isNotEmpty()) buf.append('\n'); buf.append(l)
            if (buf.count { it == '"' } % 2 == 0) { rows.add(buf.toString()); buf.clear() }
        }
        val head = csv(rows.first())
        return rows.drop(1).filter { it.isNotBlank() }.map { r -> head.zip(csv(r)).toMap() }
    }

    @Test fun personasDeviceFilterReport() {
        if (!users.isDirectory) { println("personas dataset not found at ${users.absolutePath}; skipping"); return }
        val report = StringBuilder("# personas-v1: on-device Filter + Redactor (real Kotlin code)\n\n")
        report.append("| user | alerts | device drops expected | dropped ✓ | **device drop missed** | payment alerts | **payment alerts wrongly dropped** | server-stage passed | **leaks after redaction** |\n|---|---|---|---|---|---|---|---|---|\n")
        val problems = StringBuilder()
        var tot = IntArray(8); var maskedAll = 0
        for (u in users.listFiles()!!.filter { it.isDirectory }.sortedBy { it.name }) {
            val persona = json.parseToJsonElement(File(u, "persona.json").readText()) as JsonObject
            red.holderName = { persona["name"]?.jsonPrimitive?.contentOrNull }
            val evDir = File("build/qa/personas-events"); evDir.mkdirs()
            val evOut = File(evDir, "${u.name}.jsonl").bufferedWriter()
            val dropped = records(File(u, "dropped.csv")).associateBy { it["alert_id"]!! }
            val ledgerAlerts = records(File(u, "ledger.csv")).flatMap { it["source_alert_ids"]!!.split(";") }.toSet()
            var masked = 0; var n = 0; var expDev = 0; var devOk = 0; var devMissed = 0; var pay = 0; var payDropped = 0; var srvPassed = 0; var leaks = 0
            File(u, "alerts.jsonl").forEachLine { line ->
                if (line.isBlank()) return@forEachLine
                n++
                val o = json.parseToJsonElement(line) as JsonObject
                fun s(k: String) = o[k]?.jsonPrimitive?.contentOrNull
                val id = s("alert_id")!!; val src = s("source"); val text = s("text") ?: ""; val title = s("title") ?: ""
                val accepted = if (src == "sms") Filter.acceptSms(s("sender"), text)
                               else Filter.acceptNotification(s("package") ?: "", title, text, smsCaptureActive = true)
                val d = dropped[id]
                when {
                    d?.get("expected_drop_stage") == "device" -> {
                        expDev++
                        if (accepted) { devMissed++; problems.append("- **device drop missed** `$id` (${d["device_filter_reason"]}): ${text.take(140).replace("\n", " ")}\n") } else devOk++
                    }
                    id in ledgerAlerts -> {
                        pay++
                        if (!accepted) { payDropped++; problems.append("- **payment alert dropped** `$id` (${src}, ${s("sender") ?: s("package")}): ${(title + " | " + text).take(140).replace("\n", " ")}\n") }
                    }
                    d?.get("expected_drop_stage") == "server" -> if (accepted) srvPassed++
                }
                if (accepted) {
                    val pkg = s("package")
                    val ev = buildJsonObject {
                        put("schema_version", 1); put("client_event_id", id)
                        if (src == "sms") {
                            put("capture_path", "sms_receiver"); put("source_package", "sms")
                            put("sender", s("sender")); put("title", s("sender") ?: ""); put("body", red.redact(text))
                        } else {
                            put("capture_path", "notification"); put("source_package", pkg)
                            if (pkg in Filter.SMS_APPS) put("sender", title) else put("sender", JsonNull)
                            put("title", red.redact(title)); put("body", red.redact(text))
                        }
                        put("observed_at", s("observed_at")); put("captured_at", s("observed_at")); put("location_context", JsonNull)
                    }
                    evOut.write(ev.toString()); evOut.newLine()
                    val out = red.redact(title) + "\n" + red.redact(text)
                    val hits = listOfNotNull(
                        phone.find(out)?.let { "phone:${it.value}" }, vpa.find(out)?.let { "vpa:${it.value}" },
                        longDigits.find(out)?.let { "digits:${it.value}" },
                        if (d?.get("device_filter_reason") == "secret_otp") bareCode.find(out)?.let { "otp-code:${it.value}" } else null)
                    if (id in ledgerAlerts && "[CODE]" in out) { masked++; problems.append("- **payment alert has [CODE]** `$id`: ${out.take(160).replace("\n", " ")}\n") }
                    if (hits.isNotEmpty()) { leaks++; problems.append("- **leak** `$id`: ${hits.joinToString()} in: ${out.take(160).replace("\n", " ")}\n") }
                }
            }
            evOut.close()
            maskedAll += masked
            report.append("| ${u.name} | $n | $expDev | $devOk | $devMissed | $pay | $payDropped | $srvPassed | $leaks |\n")
            tot = intArrayOf(tot[0] + n, tot[1] + expDev, tot[2] + devOk, tot[3] + devMissed, tot[4] + pay, tot[5] + payDropped, tot[6] + srvPassed, tot[7] + leaks)
        }
        report.append("| **all** | ${tot[0]} | ${tot[1]} | ${tot[2]} | ${tot[3]} | ${tot[4]} | ${tot[5]} | ${tot[6]} | ${tot[7]} |\n\nPayment alerts containing [CODE] after redaction (QA-5 trade-off: possibly masked amount): $maskedAll\n\n")
        report.append("Pass criteria (README row 1): device drops missed = 0, payment alerts wrongly dropped = 0, leaks = 0.\n\n## Problems\n").append(problems.ifEmpty { "none\n" })
        val outFile = File("build/qa/personas-filter.md"); outFile.parentFile.mkdirs(); outFile.writeText(report.toString())
        println(report.lines().take(16).joinToString("\n"))
    }
}
