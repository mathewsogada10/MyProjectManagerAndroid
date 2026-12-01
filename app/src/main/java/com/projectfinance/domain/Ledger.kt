package com.projectfinance.domain

import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.*
import java.util.Currency
import java.util.UUID

fun JSONObject.str(key: String): String = if (isNull(key)) "" else optString(key, "")
fun JSONObject.copy(): JSONObject = JSONObject(toString())
fun json(vararg pairs: Pair<String, Any?>): JSONObject = JSONObject().apply { pairs.forEach { put(it.first, it.second ?: JSONObject.NULL) } }
val common = listOf("recordId", "revision", "createdAt", "updatedAt", "deletedAt")
val fields = linkedMapOf(
    "projects" to common + listOf("projectType", "title", "description", "reference", "startDate", "endDate", "archivedAt", "transportRecordingBasis"),
    "categories" to common + listOf("name", "entryType", "active"),
    "transactions" to common + listOf("projectId", "type", "transactionDate", "title", "categoryId", "amount", "currency", "reference", "notes", "quantity", "unit", "unitRate")
)
val projectTypes = listOf("CROP", "TRANSPORT", "LIVESTOCK", "EQUIPMENT_SERVICES")
val entryTypes = listOf("REVENUE", "EXPENSE")
val maxDecimal = BigDecimal("999999999999999.9999")
data class Snapshot(val workspace: JSONObject, val entities: Map<String, List<JSONObject>>) {
    fun rows(table: String) = entities.getValue(table)
    fun live(table: String) = rows(table).filter { it.str("deletedAt").isEmpty() }
}
fun fresh(): JSONObject { val now = Instant.now().toString(); return json("recordId" to UUID.randomUUID().toString(), "revision" to 1, "createdAt" to now, "updatedAt" to now, "deletedAt" to null) }
fun precision(currency: String): Int = Currency.getInstance(currency).defaultFractionDigits.also { require(it in 0..4) { "Currency must support 0–4 fraction digits" } }
fun decimal(value: String, scale: Int = 4): BigDecimal {
    require(Regex("[0-9]+(?:\\.[0-9]+)?").matches(value)) { "Invalid plain positive decimal: $value" }
    return BigDecimal(value).also { require(it.signum() > 0 && it.scale() <= scale && it <= maxDecimal) { "Amount or quantity is out of range" } }
}
private fun validUuid(value: String) { require(Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}").matches(value)) { "Invalid UUID" }; UUID.fromString(value) }
private fun validDate(value: String): LocalDate { require(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}").matches(value)) { "Date must be YYYY-MM-DD" }; return LocalDate.parse(value) }
fun product(quantity: String, rate: String, currency: String): String = decimal(quantity).multiply(decimal(rate, precision(currency))).setScale(precision(currency), RoundingMode.HALF_UP).also { require(it.signum() > 0 && it <= maxDecimal) { "Calculated amount is out of range" } }.toPlainString()
fun checkedSum(values: List<BigDecimal>): BigDecimal = values.fold(BigDecimal.ZERO, BigDecimal::add).also { require(it.abs() <= maxDecimal) { "Total exceeds DECIMAL(19,4) range" } }
fun canonical(row: JSONObject, table: String): String = fields.getValue(table).joinToString("\u001f") { key -> val v = row.opt(key); if (v == null || v == JSONObject.NULL) "null" else JSONObject.quote(v.toString()) }
fun validate(state: Snapshot, today: LocalDate = LocalDate.now(ZoneId.of(state.workspace.str("timezone")))) {
    require(state.entities.keys == fields.keys) { "Missing or unknown entity tables" }
    val ws = state.workspace
    validUuid(ws.str("workspaceId")); require(ws.str("name").isNotBlank()) { "Workspace name required" }; require(ws.str("timezone") in ZoneId.getAvailableZoneIds()) { "Choose an IANA timezone" }; val digits = precision(ws.str("currency"))
    val indexes = state.entities.mapValues { (table, rows) ->
        require(rows.map { it.str("recordId") }.distinct().size == rows.size) { "Duplicate $table identifier" }
        rows.associateBy { it.str("recordId") }
    }
    state.entities.forEach { (table, rows) -> rows.forEach { r -> try {
        require(r.keys().asSequence().toSet() == fields.getValue(table).toSet()) { "Unknown or missing $table fields" }
        fields.getValue(table).filterNot { it in listOf("revision", "active") }.forEach { require(r.isNull(it) || r.get(it) is String) { "$table.$it must be text" } }
        validUuid(r.getString("recordId")); require((r.get("revision") is Int || r.get("revision") is Long) && r.getLong("revision") > 0) { "Invalid integer revision" }
        listOf("createdAt","updatedAt","deletedAt").forEach { key -> if(r.str(key).isNotEmpty()) require(r.str(key).endsWith("Z")) { "$key must be a UTC instant" } }
        val created = Instant.parse(r.getString("createdAt")); val updated = Instant.parse(r.getString("updatedAt")); require(!updated.isBefore(created)) { "Audit order invalid" }
        if (r.str("deletedAt").isNotEmpty()) Instant.parse(r.getString("deletedAt"))
        fun text(key: String, max: Int, required: Boolean = false) { require(r.isNull(key) || r.get(key) is String) { "$key must be text" }; require(r.str(key).length <= max && (!required || r.str(key).isNotBlank())) { "$key is required or too long" } }
        when (table) {
            "projects" -> {
                require(r.str("projectType") in projectTypes); text("title", 200, true); text("description", 4000); require(!r.isNull("description")); text("reference", 200)
                val start = validDate(r.getString("startDate")); if (r.str("endDate").isNotEmpty()) require(!validDate(r.getString("endDate")).isBefore(start)) { "End precedes start" }
                if (r.str("archivedAt").isNotEmpty()) { require(r.str("archivedAt").endsWith("Z")) { "archivedAt must be UTC" }; Instant.parse(r.getString("archivedAt")) }
                require(if (r.str("projectType") == "TRANSPORT") r.str("transportRecordingBasis") in listOf("GROSS_FARES", "OWNER_REMITTANCE") else r.isNull("transportRecordingBasis")) { "Choose one transport recording basis" }
            }
            "categories" -> { text("name", 200, true); require(r.str("entryType") in entryTypes); require(r.get("active") is Boolean) }
            "transactions" -> {
                val p = indexes.getValue("projects")[r.str("projectId")] ?: error("Dangling project link")
                val c = indexes.getValue("categories")[r.str("categoryId")] ?: error("Dangling category link")
                require(r.str("type") in entryTypes && c.str("entryType") == r.str("type")) { "Category type mismatch" }
                if (r.str("deletedAt").isEmpty()) require(p.str("deletedAt").isEmpty() && c.str("deletedAt").isEmpty()) { "Live transaction references deleted entity" }
                require(!validDate(r.getString("transactionDate")).isAfter(today)) { "Only actual received/paid money: future dates rejected" }
                text("title", 200, true); text("reference", 200); text("notes", 4000)
                require(r.str("currency") == ws.str("currency")) { "Currency mismatch" }; decimal(r.getString("amount"), digits)
                val service = listOf("quantity", "unit", "unitRate").count { !r.isNull(it) }
                require(service == 0 || service == 3) { "Quantity, unit and rate must be provided together" }
                if (service == 3) { require(p.str("projectType") == "EQUIPMENT_SERVICES" && r.str("type") == "REVENUE" && r.str("unit") in listOf("ACRE", "HOUR", "JOB")); require(BigDecimal(product(r.getString("quantity"), r.getString("unitRate"), r.getString("currency"))).compareTo(BigDecimal(r.getString("amount"))) == 0) { "Amount must equal rounded quantity × rate" } }
            }
        }
    } catch (e: Exception) { throw IllegalArgumentException("$table/${r.str("recordId")}: ${e.message ?: "Invalid record"}", e) } } }
    checkedSum(state.live("transactions").filter { it.str("type") == "REVENUE" }.map { BigDecimal(it.str("amount")) })
    checkedSum(state.live("transactions").filter { it.str("type") == "EXPENSE" }.map { BigDecimal(it.str("amount")) })
}
data class Filter(val from: String = "", val to: String = "", val projectIds: Set<String> = emptySet(), val status: String = "ALL", val archive: String = "ALL", val categoryId: String = "", val search: String = "", val type: String = "ALL")
data class Month(val month: String, val revenue: BigDecimal, val expenses: BigDecimal) { val netProfit: BigDecimal get() = revenue - expenses }
data class Report(val transactions: List<JSONObject>, val revenue: BigDecimal, val expenses: BigDecimal, val months: List<Month>) { val netProfit: BigDecimal get() = revenue - expenses }
fun statusMatches(p: JSONObject, status: String, today: LocalDate): Boolean {
    val start = LocalDate.parse(p.str("startDate")); val end = p.str("endDate").takeIf { it.isNotEmpty() }?.let(LocalDate::parse)
    val active = !today.isBefore(start) && (end == null || !today.isAfter(end))
    return when(status) { "ALL" -> true; "PLANNED" -> today.isBefore(start); "ENDED" -> end != null && today.isAfter(end); "ACTIVE" -> active; "ONGOING" -> active && end == null; else -> error("Unknown status") }
}
fun report(state: Snapshot, f: Filter, today: LocalDate = LocalDate.now(ZoneId.of(state.workspace.str("timezone")))): Report {
    val from = f.from.takeIf { it.isNotEmpty() }?.let(LocalDate::parse); val to = f.to.takeIf { it.isNotEmpty() }?.let(LocalDate::parse)
    require(from == null || to == null || !to.isBefore(from)) { "Invalid date range" }
    val projects = state.live("projects").associateBy { it.str("recordId") }
    val rows = state.live("transactions").filter { t ->
        val p = projects[t.str("projectId")] ?: return@filter false; val date = LocalDate.parse(t.str("transactionDate"))
        (from == null || !date.isBefore(from)) && (to == null || !date.isAfter(to)) && (f.projectIds.isEmpty() || t.str("projectId") in f.projectIds) && statusMatches(p, f.status, today) &&
            (f.archive == "ALL" || (p.str("archivedAt").isNotEmpty() == (f.archive == "ARCHIVED"))) && (f.categoryId.isEmpty() || t.str("categoryId") == f.categoryId) &&
            (f.type == "ALL" || t.str("type") == f.type) && listOf("title", "notes", "reference").any { t.str(it).contains(f.search, true) }
    }.sortedWith(compareByDescending<JSONObject> { it.str("transactionDate") }.thenBy { it.str("recordId") })
    fun sum(list: List<JSONObject>, type: String) = checkedSum(list.filter { it.str("type") == type }.map { BigDecimal(it.str("amount")) })
    val first = YearMonth.from(from ?: rows.minOfOrNull { LocalDate.parse(it.str("transactionDate")) } ?: to ?: today)
    val last = YearMonth.from(to ?: rows.maxOfOrNull { LocalDate.parse(it.str("transactionDate")) } ?: from ?: today)
    val count = java.time.temporal.ChronoUnit.MONTHS.between(first, last) + 1
    require(count in 1..1200) { "Report range must contain 1–1200 months" }
    val grouped = rows.groupBy { it.str("transactionDate").take(7) }
    return Report(rows, sum(rows, "REVENUE"), sum(rows, "EXPENSE"), (0L until count).map { val key = first.plusMonths(it).toString(); val list = grouped[key].orEmpty(); Month(key, sum(list, "REVENUE"), sum(list, "EXPENSE")) })
}
