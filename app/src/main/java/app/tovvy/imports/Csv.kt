package app.tovvy.imports

/** Minimal RFC 4180 CSV reader for statement exports (PhonePe). Quoted fields, doubled quotes, CRLF. */
object Csv {
    class NotCsv : Exception("Not a CSV file")

    fun read(text: String): Xlsx.Sheet {
        if (text.isBlank() || text.startsWith("PK")) throw NotCsv()          // PK = a zip (.xlsx)
        val rows = ArrayList<List<String?>>()
        var row = ArrayList<String?>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && i + 1 < text.length && text[i + 1] == '"' -> { cell.append('"'); i++ }
                c == '"' -> quoted = !quoted
                !quoted && c == ',' -> { row.add(cell.toString()); cell.clear() }
                !quoted && (c == '\n' || c == '\r') -> {
                    if (c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                    row.add(cell.toString()); cell.clear(); rows.add(row); row = ArrayList()
                }
                else -> cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) { row.add(cell.toString()); rows.add(row) }
        return Xlsx.Sheet("csv", rows)
    }
}
