package com.projectfinance.ui.dashboard

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import java.math.BigDecimal

internal data class ChartGeometry(
    val size: Size, val monthCount: Int, val high: Float, val span: Float, val inset: Float
) {
    fun y(value: Float) = inset + (high - value) / span * (size.height - 2 * inset)
    fun point(index: Int, value: BigDecimal) = Offset(size.width / monthCount * (index + 0.5f), y(value.toFloat()))
}

internal data class ChartPoint(val monthIndex: Int, val series: String, val position: Offset)

internal fun nearestChartPoints(points: List<ChartPoint>, tap: Offset, touchRadius: Float, overlapRadius: Float): List<ChartPoint> {
    val nearest = points.minByOrNull { (it.position - tap).getDistanceSquared() } ?: return emptyList()
    if ((nearest.position - tap).getDistanceSquared() > touchRadius * touchRadius) return emptyList()
    return points.filter {
        it.monthIndex == nearest.monthIndex &&
            (it.position - nearest.position).getDistanceSquared() <= overlapRadius * overlapRadius
    }
}
