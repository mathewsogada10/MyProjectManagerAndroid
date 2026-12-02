package com.projectfinance

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.geometry.Offset
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.projectfinance.data.LedgerStore
import com.projectfinance.domain.*
import com.projectfinance.ui.MainActivity
import org.json.JSONObject
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.io.File
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "en-rUS-w360dp-h800dp")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DashboardUiTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Before fun seedWorkspace() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        context.deleteDatabase("ledger.db")
        val store = LedgerStore(context)
        try {
            store.setup("Green Valley", "KES", "UTC")
            val source = fixture()
            val project = source.rows("projects").first().copy()
            store.save("projects", project, null)
            listOf("REVENUE" to "100.00", "EXPENSE" to "20.00").forEach { (type, amount) ->
                val category = store.snapshot().live("categories").first { it.str("entryType") == type }
                val row = source.rows("transactions").first().copy().apply {
                    put("recordId", java.util.UUID.randomUUID().toString()); put("categoryId", category.str("recordId"))
                    put("type", type); put("amount", amount); put("transactionDate", LocalDate.now(java.time.ZoneOffset.UTC).toString())
                    put("title", if (type == "REVENUE") "Tilling payment" else "Fuel")
                    listOf("quantity", "unit", "unitRate").forEach { put(it, JSONObject.NULL) }
                }
                store.save("transactions", row, null)
            }
        } finally { store.close() }
    }

    @Test fun hamburgerProvidesEveryDestinationAndClosesAfterNavigation() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.onNodeWithTag("destination-Projects").assertIsNotDisplayed()
            screenshot(scenario, "dashboard-light")
            compose.onNodeWithContentDescription("Open navigation menu").performClick()
            listOf("Dashboard", "Projects", "Revenue", "Expenses", "Categories", "Transfer", "Settings").forEach {
                compose.onNodeWithTag("destination-$it").performScrollTo().assertIsDisplayed()
            }
            screenshot(scenario, "navigation-drawer")
            compose.onNodeWithTag("destination-Projects").performScrollTo().performClick()
            compose.onNodeWithText("New project").assertIsDisplayed()
            compose.onNodeWithTag("destination-Projects").assertIsNotDisplayed()
            compose.onNodeWithContentDescription("Open navigation menu").performClick()
            compose.onNodeWithTag("destination-Settings").performScrollTo().performClick()
            compose.onNodeWithText("Theme: System").performScrollTo().performClick()
            compose.onNodeWithText("Dark").performClick()
            val settings = LedgerStore(ApplicationProvider.getApplicationContext())
            try { org.junit.Assert.assertEquals("Dark", settings.setting("theme")) } finally { settings.close() }
            compose.onNodeWithContentDescription("Open navigation menu").performClick()
            compose.onNodeWithTag("destination-Dashboard").performScrollTo().performClick()
            screenshot(scenario, "dashboard-dark")
        }
    }

    @Test fun labelledCheckboxesToggleIndependentlyWithoutChangingFinancialTotals() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.onNodeWithTag("summary-netProfit").assertTextEquals("KES 80.00")
            compose.onNodeWithTag("series-revenue").performScrollTo().assertIsOn().performClick().assertIsOff()
            compose.onNodeWithTag("series-expenses").assertIsOn()
            compose.onNodeWithTag("series-netProfit").assertIsOn()
            compose.onNodeWithTag("series-expenses").performScrollTo().performClick().assertIsOff()
            compose.onNodeWithTag("series-netProfit").performScrollTo().performClick().assertIsOff()
            compose.onNodeWithText("Select at least one checkbox", substring = true).assertExists()
            compose.onNodeWithText("PDF graph").assertIsNotEnabled()
            compose.onNodeWithTag("summary-netProfit").assertTextEquals("KES 80.00")
            compose.onNodeWithTag("summary-revenue").assertTextEquals("KES 100.00")
            compose.onNodeWithTag("summary-expenses").assertTextEquals("KES 20.00")
            compose.onNodeWithTag("series-revenue").performScrollTo().performClick().assertIsOn()
            compose.onNodeWithText("PDF graph").assertIsEnabled()
            compose.onNodeWithTag("series-expenses").performScrollTo().performClick().assertIsOn()
            compose.onNodeWithTag("series-netProfit").performScrollTo().performClick().assertIsOn()
            compose.onNodeWithText("PDF graph").performScrollTo()
            screenshot(scenario, "monthly-graph")
        }
    }

    @Test fun ledgerPagesShowOnlyTheirOwnTotalAndKeepDashboardSummaryUnchanged() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            for ((page, key, amount) in listOf(Triple("Expenses", "expenses", "KES 20.00"), Triple("Revenue", "revenue", "KES 100.00"))) {
                navigate(page)
                compose.onNodeWithText("Total ${page.lowercase()}").assertIsDisplayed()
                compose.onNodeWithTag("summary-$key").assertTextEquals(amount)
                compose.onNodeWithTag("summary-netProfit").assertDoesNotExist()
                compose.onNodeWithTag("summary-${if (key == "expenses") "revenue" else "expenses"}").assertDoesNotExist()
                screenshot(scenario, "${page.lowercase()}-page")
            }
            compose.onNodeWithText("Change dates & filters").performClick()
            compose.onNodeWithText("Search title / notes / reference").performScrollTo().performTextInput("no matching record")
            compose.onNodeWithTag("summary-revenue").assertTextEquals("KES 0.00")
            compose.onNodeWithTag("summary-netProfit").assertDoesNotExist()
            compose.onNodeWithTag("summary-expenses").assertDoesNotExist()
            compose.onNodeWithText("Search title / notes / reference").performScrollTo().performTextClearance()
            navigate("Dashboard")
            compose.onNodeWithTag("summary-netProfit").assertTextEquals("KES 80.00")
            compose.onNodeWithTag("summary-revenue").assertTextEquals("KES 100.00")
            compose.onNodeWithTag("summary-expenses").assertTextEquals("KES 20.00")
        }
    }

    @Test fun projectFiltersCollapseWithoutClearingSelectionsAndRestoreAfterRecreation() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            navigate("Projects")
            compose.onNodeWithText("Show filters").assertIsDisplayed()
            compose.onNodeWithText("Search title").assertDoesNotExist()
            compose.onNodeWithText("New project").assertIsDisplayed()
            compose.onNodeWithText("Tractor").assertIsDisplayed()
            screenshot(scenario, "projects-list")

            compose.onNodeWithTag("project-filters-toggle").performClick()
            compose.onNodeWithText("Archive: Unarchived").performClick()
            compose.onNodeWithText("All").performClick()
            compose.onNodeWithText("Status: All").performClick()
            compose.onNodeWithText("Ongoing").performClick()
            compose.onNodeWithText("Project type: All").performScrollTo().performClick()
            compose.onNodeWithText("Equipment services").performClick()
            compose.onNodeWithText("Search title").performScrollTo().performTextInput("Trac")
            compose.onNodeWithTag("project-filters-toggle").performScrollTo().performClick()
            compose.onNodeWithText("Search title").assertDoesNotExist()
            compose.onNodeWithTag("project-filter-summary").assertTextContains("Search: Trac", substring = true)
            compose.onNodeWithText("Tractor").assertIsDisplayed()
            screenshot(scenario, "projects-filters-collapsed")

            scenario.recreate()
            compose.onNodeWithText("Show filters").assertIsDisplayed()
            compose.onNodeWithText("Tractor").assertIsDisplayed()
            compose.onNodeWithTag("project-filters-toggle").performClick()
            compose.onNodeWithText("Archive: All").assertExists()
            compose.onNodeWithText("Status: Ongoing").assertExists()
            compose.onNodeWithText("Project type: Equipment services").assertExists()
            compose.onNodeWithText("Search title").assertTextContains("Trac")
            screenshot(scenario, "projects-filters-expanded")

            compose.onNodeWithText("Search title").performScrollTo().performTextReplacement("no matching project")
            compose.onNodeWithTag("project-filters-toggle").performScrollTo().performClick()
            compose.onNodeWithText("Tractor").assertDoesNotExist()
            compose.onNodeWithTag("project-filter-summary").assertTextContains("Search: no matching project", substring = true)
            compose.onNodeWithTag("project-filters-toggle").performClick()
            compose.onNodeWithText("Search title").performScrollTo().performTextReplacement("Trac")
            compose.onNodeWithTag("project-filters-toggle").performScrollTo().performClick()
            compose.onNodeWithText("Tractor").assertIsDisplayed()
        }
    }

    @Test fun graphPointsOpenExactSeriesFiguresAndMonthButtonsShowAllVisibleAmounts() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            listOf(Triple(0.07f, "revenue", "KES 100.00"), Triple(0.758f, "expenses", "KES 20.00"), Triple(0.242f, "netProfit", "KES 80.00")).forEach { (y, key, amount) ->
                tapChartPoint(0.5f, y)
                compose.onNodeWithTag("chart-point-amount-$key").assertTextEquals(amount)
                (listOf("revenue", "expenses", "netProfit") - key).forEach {
                    compose.onNodeWithTag("chart-point-amount-$it").assertDoesNotExist()
                }
                if (key == "revenue") screenshot(scenario, "graph-point-revenue")
                compose.onNodeWithText("Close").performClick()
            }
            compose.onNodeWithTag("chart-month-${java.time.YearMonth.now(java.time.ZoneOffset.UTC)}").performScrollTo().performClick()
            compose.onNodeWithTag("chart-point-amount-revenue").assertTextEquals("KES 100.00")
            compose.onNodeWithTag("chart-point-amount-expenses").assertTextEquals("KES 20.00")
            compose.onNodeWithTag("chart-point-amount-netProfit").assertTextEquals("KES 80.00")
            compose.onNodeWithText("Close").performClick()
        }
    }

    @Test fun graphOverlapsShowAllMatchingFiguresButExcludeHiddenSeriesAfterToggle() {
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText("Change dates & filters").performClick()
            val previousMonth = java.time.YearMonth.now(java.time.ZoneOffset.UTC).minusMonths(1)
            compose.onNodeWithText("From (YYYY-MM-DD, blank = lifetime)").performTextReplacement(previousMonth.atDay(1).toString())
            compose.onNodeWithText("Hide filters").performScrollTo().performClick()
            tapChartPoint(0.25f, 0.93f)
            listOf("revenue", "expenses", "netProfit").forEach {
                compose.onNodeWithTag("chart-point-amount-$it").assertTextEquals("KES 0.00")
            }
            compose.onNodeWithText("Close").performClick()
            compose.onNodeWithTag("series-expenses").performScrollTo().performClick().assertIsOff()
            tapChartPoint(0.25f, 0.93f)
            compose.onNodeWithTag("chart-point-amount-revenue").assertTextEquals("KES 0.00")
            compose.onNodeWithTag("chart-point-amount-netProfit").assertTextEquals("KES 0.00")
            compose.onNodeWithTag("chart-point-amount-expenses").assertDoesNotExist()
            compose.onNodeWithText("Close").performClick()
        }
    }

    @Test fun graphPointShowsAnExactNegativeNetProfit() {
        val store = LedgerStore(ApplicationProvider.getApplicationContext())
        try {
            val expense = store.snapshot().live("transactions").first { it.str("type") == "EXPENSE" }
            store.save("transactions", expense.copy().apply { put("amount", "150.25") }, expense.getLong("revision"))
        } finally { store.close() }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            tapChartPoint(0.5f, 0.93f)
            compose.onNodeWithTag("chart-point-amount-netProfit").assertTextEquals("KES -50.25")
            screenshot(scenario, "graph-point-loss")
            compose.onNodeWithText("Close").performClick()
        }
    }

    private fun tapChartPoint(x: Float, y: Float) {
        compose.onNodeWithTag("monthly-chart-container").performScrollTo()
        compose.onNodeWithTag("monthly-chart").performTouchInput { click(Offset(width * x, height * y)) }
    }

    private fun navigate(destination: String) {
        compose.onNodeWithContentDescription("Open navigation menu").performClick()
        compose.onNodeWithTag("destination-$destination").performScrollTo().performClick()
    }

    private fun screenshot(scenario: ActivityScenario<MainActivity>, name: String) {
        compose.waitForIdle()
        scenario.onActivity { activity ->
            val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }
            val view = dialog?.window?.decorView ?: activity.window.decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            try {
                view.draw(Canvas(bitmap))
                val file = File("build/reports/ui/$name.png").apply { parentFile!!.mkdirs() }
                file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            } finally { bitmap.recycle() }
        }
    }
}
