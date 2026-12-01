package com.projectfinance.ui.dashboard

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.projectfinance.domain.Month
import com.projectfinance.domain.Report
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

val seriesNames = linkedMapOf("revenue" to "Revenue", "expenses" to "Expenses", "netProfit" to "Net profit")
fun Month.value(key: String): BigDecimal = when (key) { "revenue" -> revenue; "expenses" -> expenses; else -> netProfit }

@Composable
fun seriesColor(key: String): Color = when (key) {
    "revenue" -> MaterialTheme.colorScheme.primary
    "expenses" -> MaterialTheme.colorScheme.error
    else -> MaterialTheme.colorScheme.tertiary
}

@Composable
fun FinancialChart(report: Report, series: Set<String>, currency: String) {
    if (series.isEmpty()) {
        Text("Select at least one checkbox to show a graph. Your totals above stay unchanged.", Modifier.padding(vertical = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    var page by remember(report.months.map { it.month }) { mutableIntStateOf(0) }
    var selected by remember(report.months.map { it.month }, page) { mutableIntStateOf(0) }
    val months = report.months.drop(page * 24).take(24)
    if (months.isEmpty()) { Text("No months in this selection."); return }
    val visible = seriesNames.keys.filter { it in series }
    val colors = visible.associateWith { seriesColor(it) }
    val grid = MaterialTheme.colorScheme.outlineVariant
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant
    val density = LocalDensity.current
    // Floating point is used only for drawing; totals and displayed values remain BigDecimal.
    val values = months.flatMap { month -> visible.map { month.value(it).toFloat() } }
    val low = minOf(0f, values.minOrNull() ?: 0f)
    val high = maxOf(0f, values.maxOrNull() ?: 0f).let { if (it == low) low + 1f else it }
    val span = high - low
    val textSize = with(density) { 11.sp.toPx() }
    val paint = remember(textColor, textSize) { Paint(Paint.ANTI_ALIAS_FLAG).apply { color = textColor.toArgb(); this.textSize = textSize; textAlign = Paint.Align.RIGHT } }
    val formatter = remember { DateTimeFormatter.ofPattern("MMM yy", Locale.getDefault()) }
    if (report.months.size > 24) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(enabled = page > 0, onClick = { page-- }) { Text("Previous months") }
            TextButton(enabled = (page + 1) * 24 < report.months.size, onClick = { page++ }) { Text("Next months") }
        }
    }
    Row(Modifier.fillMaxWidth()) {
        Canvas(Modifier.width((58 * density.fontScale).dp).height(200.dp)) {
            val top = 14.dp.toPx(); val plot = size.height - 28.dp.toPx()
            repeat(5) { tick ->
                drawContext.canvas.nativeCanvas.drawText(axisLabel(high - span * tick / 4), size.width - 6.dp.toPx(), top + plot * tick / 4 + textSize / 3, paint)
            }
        }
        BoxWithConstraints(Modifier.weight(1f)) {
            val columnWidth = maxOf(76.dp, maxWidth / months.size)
            Column(Modifier.horizontalScroll(rememberScrollState())) {
                Canvas(Modifier.width(columnWidth * months.size).height(200.dp)
                    .semantics { contentDescription = "Monthly line graph: ${visible.joinToString { seriesNames.getValue(it) }}. ${months.first().month} to ${months.last().month}. Exact amounts below." }
                    .pointerInput(months) { detectTapGestures { point -> selected = (point.x / (size.width.toFloat() / months.size)).toInt().coerceIn(months.indices) } }) {
                    val top = 14.dp.toPx(); val plot = size.height - 28.dp.toPx()
                    val step = size.width / months.size
                    fun y(value: Float) = top + (high - value) / span * plot
                    repeat(5) { tick -> val line = top + plot * tick / 4; drawLine(grid, Offset(0f, line), Offset(size.width, line), 1.dp.toPx()) }
                    drawLine(textColor.copy(alpha = 0.6f), Offset(0f, y(0f)), Offset(size.width, y(0f)), 1.dp.toPx())
                    val marker = step * (selected + 0.5f)
                    drawLine(grid, Offset(marker, top), Offset(marker, top + plot), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
                    visible.forEach { key ->
                        var previous: Offset? = null
                        months.forEachIndexed { index, month ->
                            val point = Offset(step * (index + 0.5f), y(month.value(key).toFloat()))
                            previous?.let { drawLine(colors.getValue(key), it, point, 2.5.dp.toPx(), pathEffect = if (key == "netProfit") PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 4.dp.toPx())) else null) }
                            if (key == "expenses") drawRect(colors.getValue(key), point - Offset(3.dp.toPx(), 3.dp.toPx()), Size(6.dp.toPx(), 6.dp.toPx()))
                            else drawCircle(colors.getValue(key), 3.5.dp.toPx(), point)
                            previous = point
                        }
                    }
                }
                Row {
                    months.forEach { month -> Box(Modifier.width(columnWidth).padding(top = 8.dp), contentAlignment = Alignment.Center) { Text(YearMonth.parse(month.month).format(formatter), style = MaterialTheme.typography.labelSmall) } }
                }
            }
        }
    }
    Text(if (months.size == 1) "One month selected. Widen your reporting period to compare trends." else "Tap a month for exact amounts. Swipe the graph to see more months.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val month = months[selected]
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.medium) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(YearMonth.parse(month.month).format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())), style = MaterialTheme.typography.titleSmall)
            visible.forEach { key -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(seriesNames.getValue(key), Modifier.weight(1f), color = colors.getValue(key), style = MaterialTheme.typography.bodyMedium)
                Text(money(month.value(key), currency), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            } }
        }
    }
}

private fun axisLabel(value: Float): String {
    val (divisor, suffix) = when {
        kotlin.math.abs(value) >= 1e12f -> 1e12f to "T"
        kotlin.math.abs(value) >= 1e9f -> 1e9f to "B"
        kotlin.math.abs(value) >= 1e6f -> 1e6f to "M"
        kotlin.math.abs(value) >= 1e3f -> 1e3f to "K"
        else -> 1f to ""
    }
    return NumberFormat.getNumberInstance().apply { maximumFractionDigits = if (suffix.isEmpty()) 4 else 1 }.format(value / divisor) + suffix
}
