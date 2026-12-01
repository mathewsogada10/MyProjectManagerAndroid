package com.projectfinance.domain

import org.json.JSONObject
import java.math.BigDecimal

data class Change(val entity: String, val recordId: String, val title: String, val action: String) { val key get() = "$entity:$recordId" }
data class Preview(val rows: List<Change>, val workspaceConflict: Boolean, val canAdopt: Boolean, val projected: Report?, val projectedWarning: String?)
fun changes(local: Snapshot, incoming: Snapshot): List<Change> = fields.keys.flatMap { table ->
    val existing = local.rows(table).associateBy { it.str("recordId") }
    incoming.rows(table).map { r -> val old = existing[r.str("recordId")]; Change(table, r.str("recordId"), r.str(if(table == "categories") "name" else "title"), when { old != null && canonical(old, table) == canonical(r, table) -> "IDENTICAL"; r.str("deletedAt").isNotEmpty() -> "DELETE"; old == null -> "NEW"; else -> "CONFLICT" }) }
}
fun merge(local: Snapshot, incoming: Snapshot, choices: Map<String, String>, adopt: Boolean): Snapshot = mergeState(local, incoming, choices, adopt, true)
private fun mergeState(local: Snapshot, incoming: Snapshot, choices: Map<String, String>, adopt: Boolean, check: Boolean): Snapshot {
    val different = local.workspace.str("workspaceId") != incoming.workspace.str("workspaceId")
    val empty = local.rows("projects").isEmpty() && local.rows("transactions").isEmpty()
    require(!different || empty && adopt) { "Different workspace: explicitly adopt into an empty installation, or use a separate installation" }
    require(different || local.workspace.str("currency") == incoming.workspace.str("currency")) { "Workspace currency conflict" }
    val base = if(different) local.copy(workspace = incoming.workspace, entities = local.entities + ("categories" to emptyList())) else local
    val deltas = changes(base, incoming).associateBy { it.key }
    val result = Snapshot(if(different) incoming.workspace else local.workspace, fields.keys.associateWith { table ->
        val rows = base.rows(table).associateBy { it.str("recordId") }.toMutableMap()
        incoming.rows(table).forEach { row -> val change = deltas.getValue("$table:${row.str("recordId")}"); val choice = choices[change.key]
            if(change.action in listOf("CONFLICT", "DELETE")) require(choice in listOf("KEEP", "INCOMING")) { "Choose KEEP or INCOMING for every conflict/deletion" }
            if(change.action == "NEW" || choice == "INCOMING") rows[row.str("recordId")] = row.copy()
        }; rows.values.toList()
    })
    if(check) validate(result); return result
}
fun preview(local: Snapshot, incoming: Snapshot): Preview {
    validate(incoming)
    val different = local.workspace.str("workspaceId") != incoming.workspace.str("workspaceId")
    val empty = local.rows("projects").isEmpty() && local.rows("transactions").isEmpty()
    require(!different || empty) { "Workspace belongs to another installation. Import into a separate empty installation" }
    val rows = changes(if(different) local.copy(entities = local.entities + ("categories" to emptyList())) else local, incoming)
    val projectedState = mergeState(local, incoming, rows.associate { it.key to "INCOMING" }, different, false)
    val projection = runCatching {
        validate(projectedState)
        val transactions = projectedState.live("transactions")
        fun total(type: String) = checkedSum(transactions.filter { it.str("type") == type }.map { BigDecimal(it.str("amount")) })
        Report(transactions,total("REVENUE"),total("EXPENSE"),emptyList())
    }
    return Preview(rows, different, different && empty, projection.getOrNull(), projection.exceptionOrNull()?.message)
}
