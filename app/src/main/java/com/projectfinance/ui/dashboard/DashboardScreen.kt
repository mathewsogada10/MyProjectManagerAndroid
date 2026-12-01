package com.projectfinance.ui.dashboard

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.projectfinance.domain.*
import org.json.JSONObject
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun DashboardScreen(
    state: Snapshot, report: Report, filter: Filter, series: Set<String>, busy: Boolean,
    onSeries: (Set<String>) -> Unit, onAdd: (String) -> Unit, onNewProject: () -> Unit,
    onNavigate: (String) -> Unit, onEdit: (JSONObject) -> Unit, onExport: (String) -> Unit
) {
    val currency = state.workspace.str("currency")
    Text("A clearer view of your projects.", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
    FinancialSummary(report, currency)
    val canRecord = state.live("projects").any { it.str("archivedAt").isEmpty() }
    if (!canRecord) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Start with a project", style = MaterialTheme.typography.titleMedium)
                Text("Create a crop, transport, livestock or equipment-services project, then record money received and paid.", style = MaterialTheme.typography.bodyMedium)
                Button(enabled = !busy, onClick = onNewProject) { Text("Create project") }
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(enabled = canRecord && !busy, onClick = { onAdd("REVENUE") }, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) { Text("+ Add revenue") }
        FilledTonalButton(enabled = canRecord && !busy, onClick = { onAdd("EXPENSE") }, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) { Text("+ Add expense") }
    }
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Monthly cash flow", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text("$currency · Monthly revenue, expenses and net profit", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Show on graph", style = MaterialTheme.typography.labelLarge)
            seriesNames.forEach { (key, label) ->
                val color = seriesColor(key)
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("series-$key")
                    .toggleable(value = key in series, role = Role.Checkbox, onValueChange = { onSeries(if (it) series + key else series - key) }), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = key in series, onCheckedChange = null, colors = CheckboxDefaults.colors(checkedColor = color))
                    Text(label, Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.bodyMedium)
                    Text(when (key) { "expenses" -> "Squares"; "netProfit" -> "Dashed"; else -> "Solid" }, style = MaterialTheme.typography.labelSmall, color = color)
                }
            }
            FinancialChart(report, series, currency)
            var table by remember { mutableStateOf(false) }
            TextButton(enabled = series.isNotEmpty(), onClick = { table = !table }) { Text(if (table) "Hide monthly table" else "Show monthly table") }
            if (table && series.isNotEmpty()) report.months.forEach { month ->
                val ym = YearMonth.parse(month.month)
                val partial = (filter.from.isNotEmpty() && YearMonth.from(LocalDate.parse(filter.from)) == ym && LocalDate.parse(filter.from).dayOfMonth > 1) ||
                    (filter.to.isNotEmpty() && YearMonth.from(LocalDate.parse(filter.to)) == ym && LocalDate.parse(filter.to).dayOfMonth < ym.lengthOfMonth())
                HorizontalDivider()
                Text(month.month + if (partial) " (partial month)" else "", style = MaterialTheme.typography.titleSmall)
                seriesNames.filterKeys { it in series }.forEach { (key, label) -> Text("$label: ${money(month.value(key), currency)}", style = MaterialTheme.typography.bodyMedium) }
            }
            HorizontalDivider()
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = !busy, onClick = { onExport("xlsx") }, modifier = Modifier.weight(1f)) { Text("Excel records") }
                OutlinedButton(enabled = !busy && series.isNotEmpty(), onClick = { onExport("pdf") }, modifier = Modifier.weight(1f)) { Text("PDF graph") }
            }
        }
    }
    Text("Latest activity", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
    Text("The five latest matching entries. Tap an entry to review or edit it.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (report.transactions.isEmpty()) Text("No activity in this period. Add an entry or choose another reporting period.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    report.transactions.take(5).forEach { row ->
        Card(Modifier.fillMaxWidth().clickable(enabled = !busy, onClick = { onEdit(row) }), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (row.str("type") == "REVENUE") Icons.Default.Add else Icons.Default.ShoppingCart, contentDescription = null, tint = if (row.str("type") == "REVENUE") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                    Text(row.str("title"), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                }
                Text("${state.rows("projects").find { it.str("recordId") == row.str("projectId") }?.str("title").orEmpty()} · ${row.str("transactionDate")}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("${if (row.str("type") == "REVENUE") "+" else "−"}${money(BigDecimal(row.str("amount")), currency)}", fontWeight = FontWeight.SemiBold)
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = { onNavigate("Revenue") }) { Text("View all revenue") }
        TextButton(onClick = { onNavigate("Expenses") }) { Text("View all expenses") }
    }
}
