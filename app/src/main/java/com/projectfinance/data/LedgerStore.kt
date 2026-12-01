package com.projectfinance.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.projectfinance.domain.*
import org.json.JSONObject
import java.time.*
import java.util.UUID

class LedgerStore(context: Context) : SQLiteOpenHelper(context, "ledger.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) { db.execSQL("CREATE TABLE settings(key TEXT PRIMARY KEY,value TEXT NOT NULL)"); fields.keys.forEach { db.execSQL("CREATE TABLE $it(recordId TEXT PRIMARY KEY,payload TEXT NOT NULL)") } }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) { error("Unsupported live-store upgrade $oldVersion → $newVersion") }
    @Synchronized fun setting(key: String): String? = readableDatabase.rawQuery("SELECT value FROM settings WHERE key=?", arrayOf(key)).use { if (it.moveToFirst()) it.getString(0) else null }
    @Synchronized fun setting(key: String, value: String) { writableDatabase.insertWithOnConflict("settings", null, ContentValues().apply { put("key", key); put("value", value) }, SQLiteDatabase.CONFLICT_REPLACE) }
    @Synchronized fun snapshot(): Snapshot = Snapshot(JSONObject(setting("workspace") ?: "{}"), fields.keys.associateWith { table -> readableDatabase.rawQuery("SELECT payload FROM $table", null).use { c -> buildList { while(c.moveToNext()) add(JSONObject(c.getString(0))) } } })
    @Synchronized fun setup(name: String, currency: String, timezone: String) {
        require(setting("workspace") == null) { "Already configured" }; val now = Instant.now().toString()
        val ws = fresh().apply { put("workspaceId", UUID.randomUUID().toString()); put("name", name); put("currency", currency); put("timezone", timezone) }
        val categories = entryTypes.flatMap { type -> listOf("General", if (type == "REVENUE") "Sales / services" else "Supplies / maintenance").map { label -> fresh().apply { put("name", label); put("entryType", type); put("active", true) } } }
        replace(Snapshot(ws, mapOf("projects" to emptyList(), "categories" to categories, "transactions" to emptyList())))
    }
    @Synchronized fun workspace(name: String, currency: String, timezone: String) {
        val state = snapshot(); require(currency == state.workspace.str("currency") || state.rows("transactions").isEmpty()) { "Currency is locked once any transaction exists, including tombstones" }
        replace(state.copy(workspace = state.workspace.copy().apply { put("name", name); put("currency", currency); put("timezone", timezone); put("revision", getInt("revision") + 1); put("updatedAt", Instant.now().toString()) }))
    }
    @Synchronized fun save(table: String, row: JSONObject, expected: Long? = null, confirmOutside: Boolean = false, confirmBasis: Boolean = false, basisNote: String = "") {
        val state = snapshot(); val old = state.rows(table).find { it.str("recordId") == row.str("recordId") }
        require(if(old == null) expected == null else old.getLong("revision") == expected) { "Revision conflict: reload before saving" }
        val saved = row.copy()
        if (old != null) { require(old.str("deletedAt").isEmpty()) { "Deleted records cannot be edited" }; saved.put("createdAt", old.getString("createdAt")); saved.put("revision", old.getLong("revision") + 1); saved.put("updatedAt", Instant.now().toString()) }
        if (table == "projects" && old != null && old.str("transportRecordingBasis") != saved.str("transportRecordingBasis")) {
            require(confirmBasis && basisNote.isNotBlank()) { "Basis changes need confirmation and a dated explanatory note" }
            saved.put("description", saved.str("description") + "\n[${LocalDate.now(ZoneId.of(state.workspace.str("timezone")))}] Basis changed: $basisNote")
        }
        if (table == "categories" && old != null && old.str("entryType") != saved.str("entryType")) require(state.rows("transactions").none { it.str("categoryId") == old.str("recordId") }) { "Referenced category type cannot change" }
        if (table == "transactions") {
            val p = state.rows("projects").find { it.str("recordId") == saved.str("projectId") } ?: error("Project required")
            require(p.str("deletedAt").isEmpty() && (old != null || p.str("archivedAt").isEmpty())) { "New entries require a live, unarchived project" }
            val c = state.rows("categories").find { it.str("recordId") == saved.str("categoryId") } ?: error("Category required")
            require(c.getBoolean("active") || old?.str("categoryId") == saved.str("categoryId")) { "Choose an active category" }
            val date = LocalDate.parse(saved.str("transactionDate"))
            require(confirmOutside || (!date.isBefore(LocalDate.parse(p.str("startDate"))) && (p.str("endDate").isEmpty() || !date.isAfter(LocalDate.parse(p.str("endDate")))))) { "Confirm entry outside project operating dates" }
        }
        replace(state.copy(entities = state.entities + (table to (state.rows(table).filterNot { it.str("recordId") == saved.str("recordId") } + saved))))
    }
    @Synchronized fun delete(table: String, id: String, revision: Long) {
        val state = snapshot(); val old = state.rows(table).first { it.str("recordId") == id }; require(old.getLong("revision") == revision) { "Revision conflict" }
        if(table == "projects") require(state.rows("transactions").none { it.str("projectId") == id }) { "Projects with linked records must be archived" }
        require(table != "categories") { "Deactivate categories rather than delete" }
        val deleted = old.copy().apply { put("deletedAt", Instant.now().toString()) }; save(table, deleted, revision, confirmOutside = true)
    }
    @Synchronized fun replace(state: Snapshot) {
        validate(state)
        writableDatabase.beginTransaction()
        try { fields.keys.forEach { table -> writableDatabase.delete(table, null, null); state.rows(table).forEach { row -> writableDatabase.insertOrThrow(table, null, ContentValues().apply { put("recordId", row.str("recordId")); put("payload", row.toString()) }) } }; setting("workspace", state.workspace.toString()); writableDatabase.setTransactionSuccessful() } finally { writableDatabase.endTransaction() }
    }
}
