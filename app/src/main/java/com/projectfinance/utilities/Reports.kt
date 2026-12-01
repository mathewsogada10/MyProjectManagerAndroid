package com.projectfinance.utilities

import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import com.projectfinance.domain.*
import java.io.OutputStream
import java.math.BigDecimal
import java.time.LocalDate
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object Reports {
    private data class DateCell(val value: String)
    private fun excelDate(value: String): Long { val date = LocalDate.parse(value); return java.time.temporal.ChronoUnit.DAYS.between(LocalDate.of(1899,12,30),date) - if(date.isBefore(LocalDate.of(1900,3,1))) 1 else 0 }
    // Double conversion checks Excel representation safety only; all ledger arithmetic stays decimal.
    private fun safeExcel(value: BigDecimal, currencyDigits: Int): Boolean = value.stripTrailingZeros().precision() <= 15 && BigDecimal(value.toDouble()).setScale(currencyDigits, java.math.RoundingMode.HALF_UP).compareTo(value) == 0
    private fun reconcile(report: Report) {
        require(checkedSum(report.transactions.filter { it.str("type") == "REVENUE" }.map { BigDecimal(it.str("amount")) }).compareTo(report.revenue) == 0 && checkedSum(report.transactions.filter { it.str("type") == "EXPENSE" }.map { BigDecimal(it.str("amount")) }).compareTo(report.expenses) == 0) { "Export totals do not reconcile with rows" }
        require(checkedSum(report.months.map { it.revenue }).compareTo(report.revenue) == 0 && checkedSum(report.months.map { it.expenses }).compareTo(report.expenses) == 0) { "Export monthly totals do not reconcile" }
    }
    private fun xml(s: String): String = buildString { s.replace(Regex("_x[0-9a-fA-F]{4}_")) { "_x005F_${it.value.drop(1)}" }.forEach { c -> append(when { c < ' ' && c !in listOf('\t','\n','\r') -> "_x${c.code.toString(16).padStart(4,'0')}_"; c == '&' -> "&amp;"; c == '<' -> "&lt;"; c == '>' -> "&gt;"; c == '"' -> "&quot;"; else -> c.toString() }) } }
    fun xlsx(state: Snapshot, report: Report, output: OutputStream, filter: Filter = Filter()) {
        reconcile(report)
        val projects = state.rows("projects").associate { it.str("recordId") to it.str("title") }; val categories = state.rows("categories").associate { it.str("recordId") to it.str("name") }
        val summary = mutableListOf<List<Any>>(listOf("Project Finance Summary", state.workspace.str("currency")), listOf("Precision policy", "Amounts over 15 significant digits or risking currency-precision loss are exact text"), listOf("Accounting basis", "Actual money received / paid (cash basis)"), listOf("Count", report.transactions.size), listOf("Revenue", report.revenue), listOf("Expenses", report.expenses), listOf("Net profit", report.netProfit), listOf("Month", "Revenue", "Expenses", "Net profit"))
        summary.addAll(3,listOf(listOf("Inclusive period",filter.from.ifEmpty { "Lifetime" },filter.to.ifEmpty { "Latest" }),listOf("Filters",filter.status,filter.archive,filter.type,filter.categoryId,filter.search),listOf("Project IDs",filter.projectIds.sorted().joinToString().ifEmpty { "ALL" })))
        summary.addAll(report.months.map { listOf(it.month, it.revenue, it.expenses, it.netProfit) })
        val sheets = listOf(summary) + entryTypes.map { type ->
            listOf(listOf<Any>("Date", "Project", "Title", "Category", "Amount", "Currency", "Reference", "Notes", "Quantity", "Unit", "Unit rate", "Record ID")) +
                report.transactions.filter { it.str("type") == type }.map { listOf<Any>(DateCell(it.str("transactionDate")), projects[it.str("projectId")].orEmpty(), it.str("title"), categories[it.str("categoryId")].orEmpty(), BigDecimal(it.str("amount")), it.str("currency"), it.str("reference"), it.str("notes"), it.str("quantity"), it.str("unit"), it.str("unitRate"), it.str("recordId")) } +
                listOf(listOf("Total", "", "", "", if(type == "REVENUE") report.revenue else report.expenses))
        }
        ZipOutputStream(output).use { zip ->
            fun add(path: String, data: String) { zip.putNextEntry(ZipEntry(path)); zip.write(data.toByteArray()); zip.closeEntry() }
            add("[Content_Types].xml", """<?xml version="1.0" encoding="UTF-8"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>${(1..3).joinToString("") { "<Override PartName=\"/xl/worksheets/sheet$it.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>" }}</Types>""")
            add("_rels/.rels", """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""")
            add("xl/workbook.xml", """<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>${listOf("Summary", "Revenue", "Expenses").mapIndexed { i, name -> "<sheet name=\"$name\" sheetId=\"${i+1}\" r:id=\"rId${i+1}\"/>" }.joinToString("")}</sheets></workbook>""")
            add("xl/_rels/workbook.xml.rels", """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="styles" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>${(1..3).joinToString("") { "<Relationship Id=\"rId$it\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet$it.xml\"/>" }}</Relationships>""")
            add("xl/styles.xml", """<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><fonts count="1"><font><sz val="11"/><name val="Calibri"/></font></fonts><fills count="2"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill></fills><borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders><cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs><cellXfs count="2"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/><xf numFmtId="14" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/></cellXfs><cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>""")
            sheets.forEachIndexed { index, rows ->
                val data = rows.mapIndexed { i, row -> "<row r=\"${i+1}\">" + row.joinToString("") { value ->
                    when { value is DateCell -> "<c s=\"1\"><v>${excelDate(value.value)}</v></c>"; value is Int || value is BigDecimal && safeExcel(value,precision(state.workspace.str("currency"))) -> "<c><v>$value</v></c>"; else -> "<c t=\"inlineStr\"><is><t xml:space=\"preserve\">${xml(value.toString())}</t></is></c>" }
                } + "</row>" }.joinToString("")
                add("xl/worksheets/sheet${index+1}.xml", """<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>$data</sheetData></worksheet>""")
            }
        }
    }
    fun pdf(state: Snapshot, report: Report, series: Set<String>, filter: Filter, output: OutputStream) {
        require(series.isNotEmpty()) { "Select at least one chart series" }
        reconcile(report)
        val colors = mapOf("revenue" to Color.rgb(0,128,100), "expenses" to Color.rgb(195,70,50), "netProfit" to Color.rgb(60,90,200))
        val document = PdfDocument()
        try {
            val generated = Instant.now().toString()
            val projectNames = state.rows("projects").associate { it.str("recordId") to it.str("title") }
            val details = listOf("Project Finance chart report", "Workspace: ${state.workspace.str("name")}", "Currency: ${state.workspace.str("currency")} | Timezone: ${state.workspace.str("timezone")}", "Generated: $generated", "Cash basis: only actual money received / paid. No accruals or currency conversion.", "Inclusive period: ${filter.from.ifEmpty { "full recorded lifetime" }} to ${filter.to.ifEmpty { "latest recorded date" }}", "Status: ${filter.status} | Archive: ${filter.archive} | Type: ${filter.type}", "Category: ${filter.categoryId.ifEmpty { "ALL" }}", "Search: ${filter.search}", "Visible series: ${series.joinToString()}", "Revenue: ${report.revenue} | Expenses: ${report.expenses} | Net: ${report.netProfit}", "Matching transactions: ${report.transactions.size}", "Selected projects:") + if(filter.projectIds.isEmpty()) listOf("ALL projects, including archived unless excluded by the archive filter") else filter.projectIds.sorted().map { "${projectNames[it] ?: "Unknown project"} [$it]" }
            val detailChunks = details.flatMap { it.split('\n').flatMap { line -> if(line.isEmpty()) listOf("") else line.chunked(110) } }.chunked(30)
            val chunks = report.months.chunked(24)
            val totalPages = detailChunks.size + chunks.size
            detailChunks.forEachIndexed { index, lines ->
                val page = document.startPage(PdfDocument.PageInfo.Builder(842,595,index+1).create()); val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11f; color = Color.BLACK }
                page.canvas.drawText("Report selection / exact totals",30f,30f,paint)
                lines.forEachIndexed { i, line -> page.canvas.drawText(line,30f,60f+i*16f,paint) }
                page.canvas.drawText("Selection page ${index+1}/$totalPages. The following pages contain chart segments and monthly values.",30f,580f,paint)
                document.finishPage(page)
            }
            chunks.forEachIndexed { pageIndex, months ->
                val page = document.startPage(PdfDocument.PageInfo.Builder(842, 595, detailChunks.size + pageIndex + 1).create()); val canvas = page.canvas; val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11f; color = Color.BLACK }
                fun text(s: String, x: Float, y: Float) { paint.color = Color.BLACK; canvas.drawText(s, x, y, paint) }
                text("Project Finance monthly chart • ${state.workspace.str("currency")}", 30f, 30f)
                text("Revenue ${report.revenue}    Expenses ${report.expenses}    Net ${report.netProfit}    Count ${report.transactions.size}", 30f, 49f)
                text("${filter.from.ifEmpty { "Lifetime" }} to ${filter.to.ifEmpty { "latest" }} | ${filter.status} | ${filter.archive} | ${filter.type}", 30f, 67f)
                text("Complete project/category/search selection on selection pages. Zero line centered; exact values below.", 30f, 84f)
                if(report.transactions.isEmpty()) text("No recorded activity", 30f, 100f)
                val values = months.flatMap { m -> series.map { when(it) { "revenue" -> m.revenue; "expenses" -> m.expenses; else -> m.netProfit } } }
                val max = values.maxOfOrNull { it.abs().toFloat() }?.coerceAtLeast(1f) ?: 1f
                paint.color = Color.LTGRAY; canvas.drawLine(35f, 210f, 805f, 210f, paint)
                series.forEachIndexed { s, key -> paint.color = colors.getValue(key); canvas.drawText("$key (${when(key) { "revenue" -> "circles"; "expenses" -> "squares"; else -> "dashed" }})", 35f + s * 230, 121f, paint); paint.strokeWidth = 2f; paint.pathEffect = if(key == "netProfit") android.graphics.DashPathEffect(floatArrayOf(6f,4f),0f) else null
                    var previous: Pair<Float,Float>? = null
                    months.forEachIndexed { i, m -> val value = when(key) { "revenue" -> m.revenue; "expenses" -> m.expenses; else -> m.netProfit }; val x = 40f + i * (755f / (months.size - 1).coerceAtLeast(1)); val y = 210f - value.toFloat() / max * 75f; previous?.let { canvas.drawLine(it.first, it.second, x, y, paint) }; if(key == "expenses") canvas.drawRect(x-2,y-2,x+2,y+2,paint) else canvas.drawCircle(x,y,2f,paint); previous = x to y }
                }
                paint.pathEffect = null; paint.textSize = 9f; text("Month (* partial period)", 35f, 306f); series.forEachIndexed { i, s -> text(s, 210f + 180f * i, 306f) }
                months.forEachIndexed { i, m -> val y = 320f + i * 10; val partial = filter.from.startsWith(m.month) && filter.from.takeLast(2) != "01" || filter.to.startsWith(m.month) && filter.to.takeLast(2).toIntOrNull() != java.time.YearMonth.parse(m.month).lengthOfMonth(); text(m.month + if(partial) " *" else "",35f,y); series.forEachIndexed { j, s -> text(when(s) { "revenue" -> m.revenue; "expenses" -> m.expenses; else -> m.netProfit }.toPlainString(), 210f + 180f * j,y) } }
                text("Page ${detailChunks.size+pageIndex+1}/$totalPages — cash basis: actual received / paid. Generated $generated", 35f, 580f)
                document.finishPage(page)
            }; document.writeTo(output)
        } finally { document.close() }; output.close()
    }
}
