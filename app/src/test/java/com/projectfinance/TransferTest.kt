package com.projectfinance

import com.projectfinance.data.LedgerStore
import com.projectfinance.domain.*
import com.projectfinance.utilities.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.util.UUID
import java.util.zip.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TransferTest {
    private val context get() = RuntimeEnvironment.getApplication()
    @Test fun bothFormatsPreserveEveryFieldIncludingTombstonesAndAreIdempotent() {
        val state = fixture(); state.rows("transactions")[0].put("deletedAt",Instant.now().toString()); state.rows("projects")[0].put("archivedAt",Instant.now().toString())
        listOf(false,true).forEach { sqlite -> val out = ByteArrayOutputStream(); val transfer = Transfer(context.cacheDir); transfer.export(state,sqlite,out); val restored = transfer.read(out.toByteArray().inputStream()); fields.keys.forEach { table -> assertEquals(state.rows(table).map { canonical(it,table) },restored.rows(table).map { canonical(it,table) }) }; assertTrue(changes(state,restored).all { it.action == "IDENTICAL" }) }
    }
    @Test fun rejectsUnsafeZipAndMissingFiles() {
        val bytes = ByteArrayOutputStream(); ZipOutputStream(bytes).use { it.putNextEntry(ZipEntry("../escape")); it.write(byteArrayOf(1)); it.closeEntry() }
        assertThrows(IllegalArgumentException::class.java) { Transfer(context.cacheDir).read(bytes.toByteArray().inputStream()) }
        val empty = ByteArrayOutputStream(); ZipOutputStream(empty).close(); assertThrows(IllegalArgumentException::class.java) { Transfer(context.cacheDir).read(empty.toByteArray().inputStream()) }
    }
    @Test fun rejectsSqliteTriggersWithoutExecutingThem() {
        val file = java.io.File(context.cacheDir,"malicious-${UUID.randomUUID()}.db")
        try { android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(file,null).use { db -> db.version = 1; db.execSQL("CREATE TABLE projects(recordId TEXT PRIMARY KEY,payload TEXT NOT NULL)"); db.execSQL("CREATE TRIGGER evil AFTER INSERT ON projects BEGIN DELETE FROM projects; END") }; assertThrows(IllegalArgumentException::class.java) { Transfer(context.cacheDir).read(file.inputStream()) } } finally { file.delete() }
    }
    @Test fun liveStoreAtomicityRevisionCurrencyLockAndTombstone() {
        context.deleteDatabase("ledger.db"); val store = LedgerStore(context); try { store.setup("Local","KES","Africa/Nairobi"); val fixture = fixture(); val adopted = merge(store.snapshot(),fixture,emptyMap(),true); store.replace(adopted)
            val row = store.snapshot().rows("transactions")[0]; store.save("transactions",row.copy().put("notes","edited"),row.getLong("revision")); assertThrows(IllegalArgumentException::class.java) { store.save("transactions",row,row.getLong("revision")) }
            val before = store.snapshot(); val invalid = before.copy(entities = before.entities + ("categories" to emptyList())); assertThrows(IllegalArgumentException::class.java) { store.replace(invalid) }; assertEquals(1,store.snapshot().rows("transactions").size)
            assertThrows(IllegalArgumentException::class.java) { store.workspace("Local","USD","Africa/Nairobi") }; val current = store.snapshot().rows("transactions")[0]; store.delete("transactions",current.str("recordId"),current.getLong("revision")); assertFalse(store.snapshot().rows("transactions")[0].isNull("deletedAt")); assertThrows(IllegalArgumentException::class.java) { store.workspace("Local","USD","Africa/Nairobi") }
        } finally { store.close() }
    }
    @Test fun workbookIsRealZipAndFreeTextCannotBecomeFormula() { val state = fixture(); state.rows("transactions")[0].put("title","=1+1"); val out = ByteArrayOutputStream(); Reports.xlsx(state,report(state,Filter()),out); val files = mutableMapOf<String,String>(); ZipInputStream(out.toByteArray().inputStream()).use { z -> while(true) { val e = z.nextEntry ?: break; files[e.name] = z.readBytes().toString(Charsets.UTF_8) } }; assertTrue(files.containsKey("xl/workbook.xml")); assertTrue(files.getValue("xl/worksheets/sheet2.xml").contains("=1+1</t>")); assertFalse(files.values.any { it.contains("<f>") }) }
    @Test fun workbookDatesAreDateCellsAndLargeAmountsAreExactText() {
        val state = fixture(); val row = state.rows("transactions")[0]; row.put("amount","99999999999999.90").put("transactionDate","1900-01-01"); listOf("quantity","unit","unitRate").forEach { row.put(it,org.json.JSONObject.NULL) }
        val out = ByteArrayOutputStream(); Reports.xlsx(state,report(state,Filter()),out); val files = mutableMapOf<String,String>(); ZipInputStream(out.toByteArray().inputStream()).use { zip -> while(true) { val entry = zip.nextEntry ?: break; files[entry.name] = zip.readBytes().toString(Charsets.UTF_8) } }
        val sheet = files.getValue("xl/worksheets/sheet2.xml"); assertTrue(sheet.contains("s=\"1\"><v>1</v>")); assertTrue(sheet.contains("99999999999999.90</t>")); assertTrue(files.getValue("xl/styles.xml").contains("numFmtId=\"14\""))
    }
    @Test fun pdfRejectsNoVisibleSeries() { val state = fixture(); assertThrows(IllegalArgumentException::class.java) { Reports.pdf(state,report(state,Filter()),emptySet(),Filter(),ByteArrayOutputStream()) } }
    @Test fun interoperabilityFixturesCoverAllProjectTypesAndLiveAndDeletedMoney() {
        val base = fixture(); val now = Instant.now().toString(); val projects = base.rows("projects") + listOf("CROP","TRANSPORT","LIVESTOCK").map { type -> base.rows("projects")[0].copy().put("recordId",UUID.randomUUID().toString()).put("projectType",type).put("title", "$type project").put("reference","REF-01").put("endDate","2024-12-31").put("transportRecordingBasis",if(type == "TRANSPORT") "OWNER_REMITTANCE" else org.json.JSONObject.NULL).put("archivedAt",if(type == "LIVESTOCK") now else org.json.JSONObject.NULL) }
        val expense = base.rows("categories")[0].copy().put("recordId",UUID.randomUUID().toString()).put("name","Fuel").put("entryType","EXPENSE")
        val transactions = base.rows("transactions") + projects.mapIndexed { index, p -> base.rows("transactions")[0].copy().apply { put("recordId",UUID.randomUUID().toString()); put("projectId",p.str("recordId")); put("categoryId",expense.str("recordId")); put("type","EXPENSE"); put("amount","0.10"); put("reference","receipt-$index"); put("notes",org.json.JSONObject.NULL); listOf("quantity","unit","unitRate").forEach { put(it,org.json.JSONObject.NULL) }; if(index == 3) put("deletedAt",now) } }
        val state = base.copy(entities = mapOf("projects" to projects,"categories" to (base.rows("categories") + expense),"transactions" to transactions)); validate(state)
        val directory = java.io.File("build/interop").apply { mkdirs() }; val transfer = Transfer(context.cacheDir)
        listOf(false,true).forEach { sqlite -> val file = java.io.File(directory,if(sqlite) "android.sqlite" else "android.zip"); transfer.export(state,sqlite,file.outputStream()); val restored = transfer.read(file.inputStream()); fields.keys.forEach { table -> assertEquals(state.rows(table).map { canonical(it,table) },restored.rows(table).map { canonical(it,table) }) } }
        val report = report(state,Filter()); Reports.xlsx(state,report,java.io.File(directory,"android.xlsx").outputStream())
        val expected = org.json.JSONObject().put("workspace",state.workspace); fields.keys.forEach { expected.put(it,org.json.JSONArray(state.rows(it))) }; java.io.File(directory,"expected.json").writeText(expected.toString(2))
        assertEquals("12.35",report.revenue.toPlainString()); assertEquals("0.30",report.expenses.toPlainString())
    }
    @Test fun backendFixturesDecodeAndRoundTripThroughBothNativeCodecs() {
        val transfer = Transfer(context.cacheDir); val decoded = listOf("backend.csv.zip","backend.sqlite").map { name -> javaClass.getResourceAsStream("/interchange/$name")!!.use(transfer::read) }
        fields.keys.forEach { table -> assertEquals(decoded[0].rows(table).map { canonical(it,table) }.sorted(),decoded[1].rows(table).map { canonical(it,table) }.sorted()) }
        val directory = java.io.File("build/interop").apply { mkdirs() }
        decoded.forEachIndexed { index, state ->
            val equipment = state.rows("transactions").first { it.str("quantity").isNotEmpty() }; assertEquals("5.125",equipment.str("quantity")); assertEquals("2000.00",equipment.str("unitRate")); assertEquals("10250.00",equipment.str("amount"))
            listOf(false,true).forEach { sqlite -> val file = java.io.File(directory,"backend-via-android-$index.${if(sqlite) "sqlite" else "zip"}"); transfer.export(state,sqlite,file.outputStream()); val roundTrip = transfer.read(file.inputStream()); fields.keys.forEach { table -> assertEquals(state.rows(table).map { canonical(it,table) }.sorted(),roundTrip.rows(table).map { canonical(it,table) }.sorted()) } }
        }
    }
}
