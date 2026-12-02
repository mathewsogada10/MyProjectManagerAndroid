package com.projectfinance

import androidx.compose.ui.geometry.Offset
import com.projectfinance.ui.dashboard.ChartPoint
import com.projectfinance.ui.dashboard.nearestChartPoints
import org.junit.Assert.*
import org.junit.Test

class ChartHitTest {
    @Test fun tappingUsesBothAxesAndAllowsANearbyTouchWithoutSelectingEmptySpace() {
        val revenue = ChartPoint(0, "revenue", Offset(50f, 20f))
        val expense = ChartPoint(0, "expenses", Offset(50f, 120f))
        val points = listOf(revenue, expense)
        assertEquals(listOf(expense), nearestChartPoints(points, Offset(55f, 115f), 24f, 8f))
        assertTrue(nearestChartPoints(points, Offset(50f, 70f), 24f, 8f).isEmpty())
    }

    @Test fun overlappingPointsStayInTheirMonthAndOnlyUseProvidedVisibleSeries() {
        val revenue = ChartPoint(0, "revenue", Offset(50f, 20f))
        val profit = ChartPoint(0, "netProfit", Offset(50f, 21f))
        val nextMonth = ChartPoint(1, "expenses", Offset(52f, 20f))
        assertEquals(listOf(revenue, profit), nearestChartPoints(listOf(revenue, profit, nextMonth), Offset(50f, 20f), 24f, 8f))
        assertEquals(listOf(profit), nearestChartPoints(listOf(profit), Offset(50f, 20f), 24f, 8f))
    }
}
