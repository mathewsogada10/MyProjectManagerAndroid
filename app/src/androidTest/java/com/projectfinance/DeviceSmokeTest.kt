package com.projectfinance

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.projectfinance.data.LedgerStore
import com.projectfinance.domain.*
import com.projectfinance.ui.MainActivity
import com.projectfinance.utilities.Reports
import com.projectfinance.utilities.Transfer
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(AndroidJUnit4::class)
class DeviceSmokeTest {
    @get:Rule val compose = createEmptyComposeRule()
    @Test fun setupCreateProjectRecordCashAndGenerateNativePdf() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.deleteDatabase("ledger.db")
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText("ISO currency (e.g. KES, USD, EUR)").performTextInput("KES")
            compose.onNodeWithText("Save workspace").performClick()
            compose.waitUntil(15000) { compose.onAllNodesWithText("Workspace created").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("OK").performClick()
            navigate("Projects")
            compose.onNodeWithText("New project").performClick()
            compose.onNodeWithText("Title").performTextInput("Device smoke project")
            compose.onNodeWithText("Save").performScrollTo().performClick()
            compose.waitUntil(15000) { compose.onAllNodesWithText("Saved").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("OK").performClick()
            compose.onNodeWithText("Device smoke project").assertExists()
            navigate("Dashboard")
            compose.onNodeWithText("+ Add revenue").performScrollTo().performClick()
            compose.onNodeWithText("Title").performTextInput("Device cash receipt")
            compose.onNodeWithText("Amount KES").performScrollTo().performTextInput("123.45")
            compose.onNodeWithText("Save").performScrollTo().performClick()
            compose.waitUntil(15000) { compose.onAllNodesWithText("Saved").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("OK").performClick()
            compose.onNodeWithText("Device cash receipt").performScrollTo().assertIsDisplayed()
            navigate("Settings")
            compose.onNodeWithText("Theme: System").performScrollTo().performClick()
            compose.onNodeWithText("Dark").performClick()
            val store = LedgerStore(context)
            try {
                assertEquals("Dark",store.setting("theme"))
                val state = store.snapshot(); val report = report(state,Filter()); assertEquals("123.45",report.revenue.toPlainString())
                val output = ByteArrayOutputStream(); Reports.pdf(state,report,setOf("revenue","netProfit"),Filter(),output)
                val bytes = output.toByteArray(); assertTrue(bytes.size > 1000); assertTrue(String(bytes.copyOfRange(0,4),Charsets.US_ASCII) == "%PDF")
                val pdf = File(context.getExternalFilesDir(null),"native-report.pdf").apply { writeBytes(bytes) }
                val descriptor = ParcelFileDescriptor.open(pdf,ParcelFileDescriptor.MODE_READ_ONLY); val renderer = PdfRenderer(descriptor)
                try { assertEquals(2,renderer.pageCount); val page = renderer.openPage(0); val bitmap = Bitmap.createBitmap(page.width,page.height,Bitmap.Config.ARGB_8888); try { page.render(bitmap,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) } finally { page.close(); bitmap.recycle() } } finally { renderer.close(); descriptor.close() }
                val transferBytes = ByteArrayOutputStream(); val transfer = Transfer(context.cacheDir); transfer.export(state,true,transferBytes)
                val restored = transfer.read(transferBytes.toByteArray().inputStream()); fields.keys.forEach { table -> assertEquals(state.rows(table).map { canonical(it,table) },restored.rows(table).map { canonical(it,table) }) }
                File(context.getExternalFilesDir(null),"native-device.sqlite").writeBytes(transferBytes.toByteArray())
            } finally { store.close() }
            compose.onNodeWithText("Theme: Dark").performScrollTo().performClick()
            compose.onNodeWithText("Light").performClick()
            val settings = LedgerStore(context); try { assertEquals("Light",settings.setting("theme")) } finally { settings.close() }
        }
    }

    private fun navigate(destination: String) {
        compose.onNodeWithContentDescription("Open navigation menu").performClick()
        compose.onNodeWithTag("destination-$destination").performScrollTo().performClick()
    }
}
