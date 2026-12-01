package com.projectfinance.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.projectfinance.domain.*
import org.json.JSONObject
import java.time.LocalDate

@Composable fun Editor(table: String, original: JSONObject, state: Snapshot, today: LocalDate, onDismiss: () -> Unit, onSave: (JSONObject,Boolean,Boolean,String) -> Unit) {
    val values = remember(original) { mutableStateMapOf<String,String>().apply { fields.getValue(table).forEach { put(it,original.str(it)) } } }
    var outside by remember { mutableStateOf(false) }; var basis by remember { mutableStateOf(false) }; var note by remember { mutableStateOf("") }; var error by remember { mutableStateOf<String?>(null) }
    var service by remember { mutableStateOf(original.str("quantity").isNotEmpty()) }
    fun value(key: String) = values[key].orEmpty()
    Dialog(onDismissRequest = onDismiss) { Surface(shape = MaterialTheme.shapes.large) { Column(Modifier.fillMaxWidth().padding(16.dp).verticalScroll(rememberScrollState()),verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Edit ${table.removeSuffix("s")}",style = MaterialTheme.typography.titleLarge)
        when(table) {
            "projects" -> {
                Choice("Project type",value("projectType"),projectTypes) { values["projectType"] = it; values["transportRecordingBasis"] = if(it == "TRANSPORT") "GROSS_FARES" else "" }
                Field("Title",value("title")) { values["title"] = it }; Field("Description",value("description")) { values["description"] = it }; Field("Reference (optional)",value("reference")) { values["reference"] = it }
                Field("Start YYYY-MM-DD",value("startDate")) { values["startDate"] = it }; Field("End YYYY-MM-DD (blank = ongoing)",value("endDate")) { values["endDate"] = it }
                if(value("projectType") == "TRANSPORT") { Text("Record gross fares OR owner remittances, never both."); Choice("Recording basis",value("transportRecordingBasis"),listOf("GROSS_FARES","OWNER_REMITTANCE")) { values["transportRecordingBasis"] = it } }
                if(state.rows("projects").any { it.str("recordId") == original.str("recordId") } && value("transportRecordingBasis") != original.str("transportRecordingBasis")) { Check("Confirm basis change",basis) { basis = it }; Field("Explanation (dated note retained)",note) { note = it } }
            }
            "categories" -> { Field("Category name",value("name")) { values["name"] = it }; Choice("Entry type",value("entryType"),entryTypes) { values["entryType"] = it }; Check("Active",value("active") == "true") { values["active"] = it.toString() } }
            "transactions" -> {
                val old = state.rows("transactions").any { it.str("recordId") == original.str("recordId") }
                val projects = state.live("projects").filter { old || it.str("archivedAt").isEmpty() }
                Choice("Project",value("projectId"),projects.map { it.str("recordId") },projects.associate { it.str("recordId") to it.str("title") }) { values["projectId"] = it; service = false }
                Choice("Entry type",value("type"),entryTypes) { values["type"] = it; values["categoryId"] = ""; service = false }
                val categories = state.live("categories").filter { it.str("entryType") == value("type") && (it.getBoolean("active") || it.str("recordId") == original.str("categoryId")) }
                Choice("Category",value("categoryId"),categories.map { it.str("recordId") },categories.associate { it.str("recordId") to it.str("name") }) { values["categoryId"] = it }
                Text("Only actual money received / paid. Today: $today")
                Field("Date YYYY-MM-DD",value("transactionDate")) { values["transactionDate"] = it }; Field("Title",value("title")) { values["title"] = it }
                val project = projects.find { it.str("recordId") == value("projectId") }
                if(project?.str("projectType") == "EQUIPMENT_SERVICES" && value("type") == "REVENUE") Check("Calculate quantity × unit rate",service) { service = it }
                if(service) {
                    Field("Quantity (max 4 decimal places)",value("quantity")) { values["quantity"] = it }; Choice("Unit",value("unit"),listOf("ACRE","HOUR","JOB")) { values["unit"] = it }; Field("Unit rate ${state.workspace.str("currency")}",value("unitRate")) { values["unitRate"] = it }
                    val calculated = runCatching { product(value("quantity"),value("unitRate"),state.workspace.str("currency")) }.getOrNull(); Text("Calculated amount: ${calculated ?: "Enter valid quantity / rate"}")
                } else Field("Amount ${state.workspace.str("currency")}",value("amount")) { values["amount"] = it }
                Field("Reference (optional)",value("reference")) { values["reference"] = it }; Field("Notes (optional)",value("notes")) { values["notes"] = it }
                Check("Explicitly confirm any date outside operating period",outside) { outside = it }
            }
        }
        error?.let { Text(it,color = MaterialTheme.colorScheme.error) }
        Row { TextButton(onClick = onDismiss) { Text("Cancel") }; Button(onClick = {
            runCatching {
                val nullable = setOf("deletedAt","reference","endDate","archivedAt","transportRecordingBasis","notes","quantity","unit","unitRate")
                val updated = JSONObject().apply { fields.getValue(table).forEach { key -> val text = value(key); put(key,when { key == "revision" -> original.getLong(key); key == "active" -> text == "true"; key in nullable && text.isEmpty() -> JSONObject.NULL; else -> text }) } }
                if(table == "transactions") {
                    if(service) updated.put("amount",product(value("quantity"),value("unitRate"),state.workspace.str("currency"))) else listOf("quantity","unit","unitRate").forEach { updated.put(it,JSONObject.NULL) }
                }
                onSave(updated,outside,basis,note)
            }.onFailure { error = it.message ?: "Invalid form" }
        }) { Text("Save") } }
    } } }
}

@Composable fun ImportPreview(preview: Preview, incoming: Snapshot, destination: Snapshot, onCancel: () -> Unit, onApply: (Map<String,String>,Boolean) -> Unit) {
    val choices = remember(preview) { mutableStateMapOf<String,String>() }; var adopt by remember(preview) { mutableStateOf(false) }; var page by remember(preview) { mutableIntStateOf(0) }
    val required = preview.rows.filter { it.action in listOf("CONFLICT","DELETE") }
    Text("Staged import — ${incoming.workspace.str("name")} (${incoming.workspace.str("currency")}, ${incoming.workspace.str("timezone")})",style = MaterialTheme.typography.titleMedium)
    Text(listOf("NEW","IDENTICAL","CONFLICT","DELETE").joinToString(" • ") { action -> "$action ${preview.rows.count { it.action == action }}" })
    preview.projected?.let { Text("Projected totals USING INCOMING CONFLICT VERSIONS: Revenue ${it.revenue} / Expenses ${it.expenses} / Net ${it.netProfit}") }
        ?: Text("Incoming-assumed projection unavailable: ${preview.projectedWarning}. Resolve conflict choices; the complete chosen state is validated before commit.",color = MaterialTheme.colorScheme.error)
    if(preview.workspaceConflict) { Text("Ownership differs. Adoption replaces starter categories and adopts incoming workspace identity/metadata. Only allowed with no projects/transactions."); Check("I explicitly confirm workspace adoption",adopt) { adopt = it } }
    Row { TextButton(onClick = { required.forEach { choices[it.key] = "KEEP" } }) { Text("Choose KEEP all") }; TextButton(onClick = { required.forEach { choices[it.key] = "INCOMING" } }) { Text("Choose INCOMING all") } }
    preview.rows.drop(page*25).take(25).forEach { row ->
        Text("${row.entity}: ${row.title.ifEmpty { row.recordId }} — ${row.action}")
        if(row.action in listOf("CONFLICT","DELETE")) {
            var details by remember(row.key) { mutableStateOf(false) }
            TextButton(onClick = { details = !details }) { Text(if(details) "Hide field differences" else "Inspect field differences") }
            if(details) {
                val old = destination.rows(row.entity).find { it.str("recordId") == row.recordId }; val data = incoming.rows(row.entity).first { it.str("recordId") == row.recordId }
                Text("ID ${row.recordId}. Destination → incoming:")
                fields.getValue(row.entity).filter { old == null || old.opt(it) != data.opt(it) }.forEach { key -> Text("$key: ${old?.opt(key) ?: "(absent)"} → ${data.opt(key)}") }
            }
            Choice("Decision",choices[row.key].orEmpty(),listOf("KEEP","INCOMING")) { choices[row.key] = it }
        }
    }
    Row { TextButton(enabled = page > 0,onClick = { page-- }) { Text("Previous") }; TextButton(enabled = (page+1)*25 < preview.rows.size,onClick = { page++ }) { Text("Next") } }
    Text("Absence never deletes data. INCOMING copies exactly, including revisions and tombstones. Complete chosen state is validated before an atomic commit.")
    Row { TextButton(onClick = onCancel) { Text("Cancel") }; Button(enabled = required.all { choices[it.key] in listOf("KEEP","INCOMING") } && (!preview.workspaceConflict || adopt), onClick = { onApply(choices.toMap(),adopt) }) { Text("Commit import") } }
}
