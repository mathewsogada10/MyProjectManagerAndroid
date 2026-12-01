package com.projectfinance.ui.dashboard

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.projectfinance.domain.Report
import com.projectfinance.domain.precision
import java.math.BigDecimal
import java.text.NumberFormat

fun money(value: BigDecimal, currency: String): String = "$currency " + NumberFormat.getNumberInstance().apply {
    minimumFractionDigits = precision(currency)
    maximumFractionDigits = precision(currency)
}.format(value)

@Composable
fun FinancialSummary(report: Report, currency: String) {
    val loss = report.netProfit.signum() < 0
    Card(
        Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = if (loss) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("NET PROFIT", style = MaterialTheme.typography.labelLarge)
            Text(money(report.netProfit, currency), Modifier.testTag("summary-netProfit"), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
            Text(if (loss) "Expenses exceed revenue for this period." else "Money received, less money paid out.", style = MaterialTheme.typography.bodyMedium)
            HorizontalDivider(Modifier.padding(vertical = 4.dp), color = LocalContentColor.current.copy(alpha = 0.18f))
            Text("${report.transactions.size} matching records · Cash basis", style = MaterialTheme.typography.labelMedium)
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < 300.dp || LocalDensity.current.fontScale > 1.3f) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                MetricCard("Revenue", money(report.revenue, currency), "Money received", "revenue", Modifier.fillMaxWidth())
                MetricCard("Expenses", money(report.expenses, currency), "Money paid out", "expenses", Modifier.fillMaxWidth())
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MetricCard("Revenue", money(report.revenue, currency), "Money received", "revenue", Modifier.weight(1f))
                MetricCard("Expenses", money(report.expenses, currency), "Money paid out", "expenses", Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MetricCard(title: String, amount: String, subtitle: String, key: String, modifier: Modifier) {
    Card(modifier, shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(amount, Modifier.testTag("summary-$key"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
