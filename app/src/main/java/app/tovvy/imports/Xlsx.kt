package app.tovvy.imports

import org.w3c.dom.Element
import java.io.InputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Minimal .xlsx reader: worksheets as rows of cell strings (numbers as written in the sheet, e.g. Excel date
 * serials). Enough for bank/wallet statements; avoids a multi-MB spreadsheet library. Legacy .xls is unsupported.
 */
object Xlsx {
    data class Sheet(val name: String, val rows: List<List<String?>>)

    class NotXlsx : Exception("not an .xlsx file")

    fun read(input: InputStream): List<Sheet> {
        val parts = HashMap<String, ByteArray>()
        ZipInputStream(input).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (e.name.startsWith("xl/") && (e.name.endsWith(".xml") || e.name.endsWith(".rels"))) {
                    if (parts.values.sumOf { it.size } > 50_000_000) throw NotXlsx()   // zip-bomb guard
                    parts[e.name] = z.readBytes()
                }
            }
        }
        val wb = parts["xl/workbook.xml"]?.let(::dom) ?: throw NotXlsx()
        val rels = parts["xl/_rels/workbook.xml.rels"]?.let(::dom)
        val target = HashMap<String, String>()
        rels?.byTag("Relationship")?.forEach { target[it.getAttribute("Id")] = it.getAttribute("Target") }
        val shared = parts["xl/sharedStrings.xml"]?.let(::dom)?.byTag("si")?.map { si -> si.byTag("t").joinToString("") { it.textContent } }
            ?: emptyList()
        return wb.byTag("sheet").mapNotNull { sh ->
            val rid = sh.getAttribute("r:id").ifEmpty { sh.attributes.let { a -> (0 until a.length).map { a.item(it) }
                .firstOrNull { it.nodeName.endsWith(":id") }?.nodeValue ?: "" } }
            val path = target[rid]?.let { if (it.startsWith("/")) it.drop(1) else "xl/" + it.removePrefix("./") } ?: return@mapNotNull null
            val xml = parts[path] ?: return@mapNotNull null
            Sheet(sh.getAttribute("name"), rowsOf(dom(xml), shared))
        }
    }

    private fun rowsOf(doc: Element, shared: List<String>): List<List<String?>> = doc.byTag("row").map { row ->
        val cells = sortedMapOf<Int, String?>()
        var next = 0
        row.byTag("c").forEach { c ->
            val col = c.getAttribute("r").takeIf { it.isNotEmpty() }?.let(::colIndex) ?: next
            next = col + 1
            val v = c.byTag("v").firstOrNull()?.textContent
            cells[col] = when (c.getAttribute("t")) {
                "s" -> v?.toIntOrNull()?.let { shared.getOrNull(it) }
                "inlineStr" -> c.byTag("t").joinToString("") { it.textContent }
                else -> v
            }?.trim()?.ifEmpty { null }
        }
        val width = (cells.keys.maxOrNull() ?: -1) + 1
        List(width) { cells[it] }
    }

    internal fun colIndex(ref: String): Int = ref.takeWhile { it.isLetter() }.fold(0) { acc, ch -> acc * 26 + (ch.uppercaseChar() - 'A' + 1) } - 1

    private fun dom(bytes: ByteArray): Element {
        val f = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            // No XXE. Android's parser rejects unknown features (and never fetches external entities anyway).
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            isExpandEntityReferences = false
        }
        return f.newDocumentBuilder().parse(bytes.inputStream()).documentElement
    }

    private fun Element.byTag(tag: String): List<Element> {
        val nl = getElementsByTagName(tag)
        return (0 until nl.length).map { nl.item(it) as Element }
    }
}
