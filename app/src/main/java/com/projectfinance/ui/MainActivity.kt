package com.projectfinance.ui

import android.os.Bundle
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.projectfinance.data.LedgerStore
import com.projectfinance.domain.*
import com.projectfinance.ui.dashboard.DashboardScreen
import com.projectfinance.ui.dashboard.FinancialSummary
import com.projectfinance.ui.dashboard.SummaryMode
import com.projectfinance.ui.navigation.FinanceScaffold
import com.projectfinance.ui.projects.ProjectFilters
import com.projectfinance.ui.theme.FinanceTheme
import com.projectfinance.utilities.*
import org.json.JSONObject
import java.time.*
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    private lateinit var store: LedgerStore
    private val worker = Executors.newSingleThreadExecutor()
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); store = LedgerStore(this); setContent { App() } }
    override fun onDestroy() { super.onDestroy(); worker.execute { store.close() }; worker.shutdown() }
    private fun exportDocument(uri: Uri, state: Snapshot, format: String, filter: Filter, series: Set<String>) {
        val staged = File(cacheDir,"export-${UUID.randomUUID()}.bin")
        try {
            staged.outputStream().use { out -> when(format) {
                "csv", "sqlite" -> Transfer(cacheDir).export(state,format == "sqlite",out)
                "xlsx" -> Reports.xlsx(state,report(state,filter),out,filter)
                "pdf" -> Reports.pdf(state,report(state,filter),series,filter,out)
                else -> error("Unknown export format")
            } }
            if(format in listOf("csv","sqlite")) require(staged.length() <= Transfer.MAX_FILE) { "Transfer exceeds 25 MiB; no portable file was written" }
            (contentResolver.openOutputStream(uri,"wt") ?: error("Cannot open destination")).use { out -> staged.inputStream().use { it.copyTo(out) } }
        } catch(e: Exception) {
            val cleaned = runCatching { DocumentsContract.deleteDocument(contentResolver,uri) }.getOrDefault(false)
            throw IllegalStateException("Export failed: ${e.message}. ${if(cleaned) "Incomplete destination removed." else "Destination may contain an incomplete file; remove it before retrying."}",e)
        } finally { staged.delete() }
    }
    @Composable private fun App() {
        var state by remember { mutableStateOf(store.snapshot()) }; var theme by remember { mutableStateOf(store.setting("theme") ?: "System") }
        var busy by remember { mutableStateOf(false) }; var message by remember { mutableStateOf<String?>(null) }; var screen by rememberSaveable { mutableStateOf("Dashboard") }
        var editor by remember { mutableStateOf<Pair<String, JSONObject>?>(null) }; var incoming by remember { mutableStateOf<Snapshot?>(null) }; var staged by remember { mutableStateOf<Preview?>(null) }
        val today = if(state.workspace.has("timezone")) LocalDate.now(ZoneId.of(state.workspace.str("timezone"))) else LocalDate.now()
        var filter by remember { mutableStateOf(Filter(from = today.withDayOfMonth(1).toString(), to = today.withDayOfMonth(today.lengthOfMonth()).toString())) }
        var series by remember { mutableStateOf(setOf("revenue", "expenses", "netProfit")) }; var pendingExport by remember { mutableStateOf("") }; var exportFilter by remember { mutableStateOf(filter) }
        fun run(action: () -> String) { busy = true; worker.execute { val result = runCatching(action); runOnUiThread { busy = false; result.onSuccess { state = store.snapshot(); message = it }.onFailure { message = it.message ?: it.javaClass.simpleName } } } }
        val exportPicker = androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
            if(uri != null) { val captured = state; val selected = pendingExport; val selectedFilter = exportFilter; val selectedSeries = series
                run { exportDocument(uri,captured,selected,selectedFilter,selectedSeries); "Export saved" }
            }
        }
        val importPicker = androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if(uri != null) run {
            val data = Transfer(cacheDir).read(contentResolver.openInputStream(uri) ?: error("Cannot open transfer")); val preview = preview(store.snapshot(), data)
            runOnUiThread { incoming = data; staged = preview }; "Preview ready. Nothing has been imported."
        } }
        FinanceTheme(theme) {
                if(!state.workspace.has("workspaceId")) {
                    Surface(Modifier.fillMaxSize()) {
                        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                            Text("Project Finance", style = MaterialTheme.typography.headlineLarge)
                            Text("A clearer picture of the work that matters.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                            WorkspaceForm(null) { name, currency, zone -> run { store.setup(name, currency, zone); "Workspace created" } }
                        }
                    }
                } else {
                    FinanceScaffold(state, screen, busy, navigate = { screen = it }) { padding ->
                    key(screen) { Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                        when(screen) {
                            "Dashboard", "Revenue", "Expenses" -> {
                                Filters(state, filter, today, screen == "Dashboard") { filter = it }
                                val effective = filter.copy(type = when(screen) { "Revenue" -> "REVENUE"; "Expenses" -> "EXPENSE"; else -> filter.type })
                                val result = runCatching { report(state, effective) }
                                result.onFailure { Text(it.message ?: "Invalid filters", color = MaterialTheme.colorScheme.error) }
                                result.getOrNull()?.let { r ->
                                    if(screen == "Dashboard") {
                                        DashboardScreen(state, r, effective, series, busy,
                                            onSeries = { series = it },
                                            onAdd = { editor = "transactions" to newTransaction(state, today, it) },
                                            onNewProject = { editor = "projects" to newProject(today) },
                                            onNavigate = { screen = it }, onEdit = { editor = "transactions" to it },
                                            onExport = { format -> exportFilter = effective; pendingExport = format; exportPicker.launch(if(format == "pdf") "project-finance.pdf" else "project-finance.xlsx") })
                                    } else {
                                        FinancialSummary(r, state.workspace.str("currency"), mode = if(screen == "Revenue") SummaryMode.REVENUE else SummaryMode.EXPENSE)
                                        if(r.transactions.isEmpty()) Text("No recorded activity for this selection.")
                                        Row { Button(enabled = !busy, onClick = { editor = "transactions" to newTransaction(state, today, if(screen == "Expenses") "EXPENSE" else "REVENUE") }) { Text("Add entry") }; TextButton(enabled = !busy, onClick = { exportFilter = effective; pendingExport = "xlsx"; exportPicker.launch("project-finance.xlsx") }) { Text("XLSX") }; TextButton(enabled = !busy && series.isNotEmpty(), onClick = { exportFilter = effective; pendingExport = "pdf"; exportPicker.launch("project-finance.pdf") }) { Text("PDF") } }
                                        PagedRows(r.transactions, "transactions", state, onEdit = { editor = "transactions" to it }, onDelete = { row -> run { store.delete("transactions", row.str("recordId"), row.getLong("revision")); "Entry deleted (tombstone retained)" } })
                                    }
                                }
                            }
                            "Projects" -> {
                                var archive by rememberSaveable { mutableStateOf("UNARCHIVED") }; var status by rememberSaveable { mutableStateOf("ALL") }; var search by rememberSaveable { mutableStateOf("") }; var projectType by rememberSaveable { mutableStateOf("ALL") }
                                val summary = buildList {
                                    add(if(archive == "ALL") "All archive states" else optionLabel(archive))
                                    add(if(status == "ALL") "All statuses" else optionLabel(status))
                                    add(if(projectType == "ALL") "All types" else optionLabel(projectType))
                                    if(search.isNotEmpty()) add("Search: $search")
                                }.joinToString(" · ")
                                ProjectFilters(summary) {
                                    Choice("Archive", archive, listOf("UNARCHIVED", "ARCHIVED", "ALL")) { archive = it }
                                    Choice("Status", status, listOf("ALL", "PLANNED", "ACTIVE", "ONGOING", "ENDED")) { status = it }
                                    Field("Search title", search) { search = it }
                                    Choice("Project type",projectType,listOf("ALL") + projectTypes) { projectType = it }
                                }
                                Button(onClick = { editor = "projects" to newProject(today) }) { Text("New project") }
                                val rows = state.live("projects").filter { (archive == "ALL" || (it.str("archivedAt").isNotEmpty() == (archive == "ARCHIVED"))) && statusMatches(it, status, today) && (it.str("title").contains(search, true) || it.str("reference").contains(search,true)) && (projectType == "ALL" || it.str("projectType") == projectType) }.sortedBy { it.str("title").lowercase() }
                                PagedRows(rows, "projects", state, { editor = "projects" to it }, { row -> run { store.delete("projects", row.str("recordId"), row.getLong("revision")); "Project deleted" } }, { row -> run { store.save("projects", row.copy().apply { put("archivedAt", if(row.str("archivedAt").isEmpty()) Instant.now().toString() else JSONObject.NULL) }, row.getLong("revision")); "Archive updated; money retained" } })
                            }
                            "Categories" -> {
                                Button(onClick = { editor = "categories" to fresh().apply { put("name", ""); put("entryType", "EXPENSE"); put("active", true) } }) { Text("New category") }
                                state.live("categories").sortedBy { it.str("name") }.forEach { row -> Card(Modifier.fillMaxWidth()) { Row(Modifier.padding(10.dp)) { Text("${row.str("name")} • ${row.str("entryType")} • ${if(row.getBoolean("active")) "Active" else "Inactive"}", Modifier.weight(1f)); TextButton(onClick = { editor = "categories" to row }) { Text("Edit") } } } }
                            }
                            "Transfer" -> {
                                Text("Full private backup, including archived projects and tombstones. Keep exports secure. No account credentials or theme settings are exported.")
                                Button(onClick = { pendingExport = "csv"; exportPicker.launch("project-finance.zip") }) { Text("Export CSV ZIP") }
                                Button(onClick = { pendingExport = "sqlite"; exportPicker.launch("project-finance.sqlite") }) { Text("Export portable SQLite") }
                                Button(onClick = { importPicker.launch(arrayOf("*/*")) }) { Text("Choose transfer to preview") }
                                staged?.let { p -> ImportPreview(p, incoming!!, state, onCancel = { staged = null; incoming = null }, onApply = { choices, adopt -> val data = incoming!!; run { store.replace(merge(store.snapshot(), data, choices, adopt)); runOnUiThread { staged = null; incoming = null }; "Transfer committed atomically" } }) }
                            }
                            "Settings" -> {
                                Text("Appearance"); Choice("Theme", theme, listOf("System", "Light", "Dark")) { theme = it; store.setting("theme", it) }
                                Text("Currency cannot change after any transaction exists. Timezone controls today/status and future-date validation.")
                                WorkspaceForm(state.workspace) { name, currency, zone -> run { store.workspace(name, currency, zone); "Workspace updated" } }
                            }
                        }
                    } }
                }
            }
            editor?.let { (table, row) -> Editor(table, row, state, today, onDismiss = { editor = null }, onSave = { updated, outside, basis, note ->
                val exists = state.rows(table).any { it.str("recordId") == row.str("recordId") }
                run { store.save(table, updated, if(exists) row.getLong("revision") else null, outside, basis, note); runOnUiThread { editor = null }; "Saved" }
            }) }
            message?.let { AlertDialog(onDismissRequest = { message = null }, title = { Text("Project Finance") }, text = { Text(it) }, confirmButton = { TextButton(onClick = { message = null }) { Text("OK") } }) }
        }
    }
}

@Composable fun Field(label: String, value: String, onChange: (String) -> Unit) { OutlinedTextField(value, onChange, label = { Text(label) }, modifier = Modifier.fillMaxWidth()) }
@Composable fun Choice(label: String, value: String, options: List<String>, names: Map<String,String> = emptyMap(), onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    fun display(option: String) = names[option] ?: if(option.isEmpty()) { if("" in options) "All" else "Choose an option" } else optionLabel(option)
    Box { OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) { Text("$label: ${display(value)}") }; DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.heightIn(max = 350.dp)) { options.forEach { option -> DropdownMenuItem(text = { Text(display(option)) }, onClick = { onChange(option); open = false }) } } }
}
private fun optionLabel(value: String) = value.lowercase(java.util.Locale.ROOT).replace('_', ' ').replaceFirstChar { it.titlecase(java.util.Locale.ROOT) }
@Composable fun Check(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, onCheckedChange = null); Text(label, Modifier.weight(1f).padding(start = 12.dp))
    }
}
@Composable fun WorkspaceForm(workspace: JSONObject?, onSave: (String,String,String) -> Unit) {
    var name by remember { mutableStateOf(workspace?.str("name") ?: "My projects") }; var currency by remember { mutableStateOf(workspace?.str("currency") ?: "") }; var zone by remember { mutableStateOf(workspace?.str("timezone") ?: ZoneId.systemDefault().id) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Text(if(workspace == null) "Set up your private offline workspace" else "Workspace settings"); Field("Name",name) { name = it }; Field("ISO currency (e.g. KES, USD, EUR)",currency) { currency = it.uppercase() }; Field("IANA timezone (e.g. Africa/Nairobi)",zone) { zone = it }; Button(onClick = { onSave(name,currency,zone) }) { Text("Save workspace") } }
}
private fun newProject(today: LocalDate) = fresh().apply { put("projectType","CROP"); put("title", ""); put("description", ""); put("reference", JSONObject.NULL); put("startDate",today.toString()); put("endDate",JSONObject.NULL); put("archivedAt",JSONObject.NULL); put("transportRecordingBasis",JSONObject.NULL) }
private fun newTransaction(state: Snapshot, today: LocalDate, type: String) = fresh().apply { put("projectId",state.live("projects").firstOrNull { it.str("archivedAt").isEmpty() }?.str("recordId") ?: ""); put("type",type); put("transactionDate",today.toString()); put("title", ""); put("categoryId",state.live("categories").firstOrNull { it.str("entryType") == type && it.getBoolean("active") }?.str("recordId") ?: ""); put("amount", ""); put("currency",state.workspace.str("currency")); listOf("reference","notes","quantity","unit","unitRate").forEach { put(it, JSONObject.NULL) } }

@Composable fun Filters(state: Snapshot, filter: Filter, today: LocalDate, allowType: Boolean, onChange: (Filter) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text("Reporting period", style = MaterialTheme.typography.titleSmall)
    Text("${filter.from.ifEmpty { "First record" }} to ${filter.to.ifEmpty { "Latest record" }}", style = MaterialTheme.typography.bodyMedium)
    TextButton(onClick = { expanded = !expanded }) { Text(if(expanded) "Hide filters" else "Change dates & filters") }
    if(expanded) {
        Field("From (YYYY-MM-DD, blank = lifetime)",filter.from) { onChange(filter.copy(from = it)) }; Field("To (inclusive, blank = latest)",filter.to) { onChange(filter.copy(to = it)) }
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            TextButton(onClick = { onChange(filter.copy(from = today.withDayOfMonth(1).toString(),to = today.withDayOfMonth(today.lengthOfMonth()).toString())) }) { Text("This month") }
            TextButton(onClick = { onChange(filter.copy(from = today.withDayOfYear(1).toString(),to = today.withMonth(12).withDayOfMonth(31).toString())) }) { Text("This year") }
            TextButton(onClick = { onChange(filter.copy(from = "",to = "")) }) { Text("Lifetime") }
        }
        TextButton(onClick = { onChange(Filter(from = today.withDayOfMonth(1).toString(),to = today.withDayOfMonth(today.lengthOfMonth()).toString())) }) { Text("Clear filters (current month)") }
        Choice("Status",filter.status,listOf("ALL","PLANNED","ACTIVE","ONGOING","ENDED")) { onChange(filter.copy(status = it)) }
        Choice("Archive",filter.archive,listOf("ALL","UNARCHIVED","ARCHIVED")) { onChange(filter.copy(archive = it)) }
        if(allowType) Choice("Type",filter.type,listOf("ALL") + entryTypes) { onChange(filter.copy(type = it)) }
        Choice("Category",filter.categoryId,listOf("") + state.live("categories").map { it.str("recordId") },state.live("categories").associate { it.str("recordId") to "${it.str("name")} (${it.str("entryType")})" }) { onChange(filter.copy(categoryId = it)) }
        Field("Search title / notes / reference",filter.search) { onChange(filter.copy(search = it)) }
        Text("Projects (none checked = ALL)")
        state.live("projects").forEach { p -> val id = p.str("recordId"); Check(p.str("title"), id in filter.projectIds) { onChange(filter.copy(projectIds = if(it) filter.projectIds + id else filter.projectIds - id)) } }
    }
    } }
}
@Composable fun PagedRows(rows: List<JSONObject>, table: String, state: Snapshot, onEdit: (JSONObject) -> Unit, onDelete: (JSONObject) -> Unit, onArchive: ((JSONObject) -> Unit)? = null) {
    var page by remember(rows) { mutableIntStateOf(0) }; var order by remember { mutableStateOf("Date descending") }; var deleting by remember { mutableStateOf<JSONObject?>(null) }
    val sorted = when { table != "transactions" -> rows; order == "Amount ascending" -> rows.sortedWith(compareBy<JSONObject> { java.math.BigDecimal(it.str("amount")) }.thenBy { it.str("recordId") }); order == "Amount descending" -> rows.sortedWith(compareByDescending<JSONObject> { java.math.BigDecimal(it.str("amount")) }.thenBy { it.str("recordId") }); order == "Date ascending" -> rows.sortedWith(compareBy<JSONObject> { it.str("transactionDate") }.thenBy { it.str("recordId") }); else -> rows }
    if(table == "transactions") Choice("Sort",order,listOf("Date descending","Date ascending","Amount descending","Amount ascending")) { order = it; page = 0 }
    sorted.drop(page*25).take(25).forEach { row -> Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp)) {
        Text(row.str("title"),style = MaterialTheme.typography.titleMedium)
        if(table == "transactions") { Text("${row.str("transactionDate")} • ${row.str("type")} ${row.str("amount")} ${row.str("currency")}"); Text(state.rows("projects").find { it.str("recordId") == row.str("projectId") }?.str("title").orEmpty()); Text("${state.rows("categories").find { it.str("recordId") == row.str("categoryId") }?.str("name").orEmpty()} • ${row.str("reference")}"); if(row.str("quantity").isNotEmpty()) Text("${row.str("quantity")} ${row.str("unit")} × ${row.str("unitRate")}"); Text(row.str("notes")) }
        else Text("${optionLabel(row.str("projectType"))} • ${row.str("startDate")} → ${row.str("endDate").ifEmpty { "ongoing" }}\n${row.str("description")}")
        Row { TextButton(onClick = { onEdit(row) }) { Text("Edit") }; TextButton(onClick = { deleting = row }) { Text("Delete") }; if(onArchive != null) TextButton(onClick = { onArchive(row) }) { Text(if(row.str("archivedAt").isEmpty()) "Archive" else "Unarchive") } }
    } } }
    Row { TextButton(enabled = page > 0,onClick = { page-- }) { Text("Previous") }; Text("Page ${page+1} / ${((rows.size+24)/25).coerceAtLeast(1)}"); TextButton(enabled = (page+1)*25 < rows.size,onClick = { page++ }) { Text("Next") } }
    deleting?.let { row -> AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Delete ${row.str("title")}?") }, text = { Text("Deletion retains a transfer tombstone. Projects with linked records must be archived instead.") }, confirmButton = { TextButton(onClick = { deleting = null; onDelete(row) }) { Text("Delete") } }, dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } }) }
}
