package com.projectfinance.utilities

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import com.projectfinance.domain.*
import org.json.JSONObject
import java.io.*
import java.nio.charset.CodingErrorAction
import java.time.Instant
import java.util.UUID
import java.util.zip.*

class Transfer(private val directory: File) {
    companion object { const val MAX_FILE = 25 * 1024 * 1024; const val MAX_EXPANDED = 100 * 1024 * 1024 }
    private fun manifest(state: Snapshot): JSONObject = json("schemaVersion" to 1, "exportId" to UUID.randomUUID().toString(), "workspaceId" to state.workspace.str("workspaceId"), "name" to state.workspace.str("name"), "currency" to state.workspace.str("currency"), "timezone" to state.workspace.str("timezone"), "exportedAt" to Instant.now().toString(), "platform" to "android", "amountRepresentation" to "decimal-string", "counts" to JSONObject().apply { fields.keys.forEach { put(it, state.rows(it).size) } })
    fun export(state: Snapshot, sqlite: Boolean, output: OutputStream) {
        validate(state)
        require(state.entities.values.sumOf { it.size } <= 100000) { "Transfer exceeds 100,000 rows" }
        if(!sqlite) ZipOutputStream(output).use { zip ->
            fun add(name: String, data: String) { zip.putNextEntry(ZipEntry(name)); zip.write(data.toByteArray(Charsets.UTF_8)); zip.closeEntry() }
            add("manifest.json", manifest(state).toString())
            fields.forEach { (table, headers) -> add("$table.csv", Csv.encode(listOf(headers) + state.rows(table).map { r -> headers.map { r.str(it) } })) }
        } else {
            val file = File(directory, "transfer-${UUID.randomUUID()}.db")
            try {
                SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.CREATE_IF_NECESSARY or SQLiteDatabase.NO_LOCALIZED_COLLATORS).use { db ->
                    db.disableWriteAheadLogging()
                    db.rawQuery("PRAGMA journal_mode=DELETE",null).use { require(it.moveToFirst() && it.getString(0).equals("delete",true)) { "Cannot create a self-contained SQLite transfer" } }
                    db.version = 1; db.execSQL("CREATE TABLE metadata(key TEXT PRIMARY KEY,value TEXT NOT NULL)")
                    db.insertOrThrow("metadata", null, ContentValues().apply { put("key", "manifest"); put("value", manifest(state).toString()) })
                    fields.keys.forEach { table -> db.execSQL("CREATE TABLE $table(recordId TEXT PRIMARY KEY,payload TEXT NOT NULL)"); state.rows(table).forEach { row -> db.insertOrThrow(table, null, ContentValues().apply { put("recordId", row.str("recordId")); put("payload", row.toString()) }) } }
                }; file.inputStream().use { it.copyTo(output) }; output.close()
            } finally { file.delete() }
        }
    }
    fun read(input: InputStream): Snapshot {
        val file = File(directory, "incoming-${UUID.randomUUID()}.bin")
        try {
            input.use { source -> file.outputStream().use { dest -> val buffer = ByteArray(8192); var size = 0; while(true) { val n = source.read(buffer); if(n < 0) break; size += n; require(size <= MAX_FILE) { "Transfer exceeds 25 MiB" }; dest.write(buffer, 0, n) } } }
            val magic = file.inputStream().use { source -> val bytes = ByteArray(16); bytes.copyOf(source.read(bytes).coerceAtLeast(0)) }
            return if(String(magic, Charsets.US_ASCII).startsWith("SQLite format 3")) readSqlite(file) else readZip(file)
        } finally { file.delete(); File(file.path + "-journal").delete(); File(file.path + "-wal").delete(); File(file.path + "-shm").delete() }
    }
    private fun utf8(bytes: ByteArray): String = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(java.nio.ByteBuffer.wrap(bytes)).toString()
    private fun readZip(file: File): Snapshot {
        ZipFile(file).use { zip ->
            val entries = zip.entries().asSequence().toList()
            require(entries.size == 4 && entries.map { it.name }.toSet() == setOf("manifest.json","projects.csv","categories.csv","transactions.csv")) { "Missing, duplicate or unsafe ZIP entries" }
            require(entries.all { it.size >= 0 } && entries.sumOf { it.size } <= MAX_EXPANDED) { "Expanded transfer exceeds 100 MiB" }
        }
        val content = mutableMapOf<String, ByteArray>(); var expanded = 0
        ZipInputStream(file.inputStream()).use { zip -> while(true) { val entry = zip.nextEntry ?: break
            require(entry.name in listOf("manifest.json", "projects.csv", "categories.csv", "transactions.csv") && !entry.isDirectory && !content.containsKey(entry.name)) { "Unknown, duplicate or unsafe ZIP path" }
            val out = ByteArrayOutputStream(); val buf = ByteArray(8192); while(true) { val n = zip.read(buf); if(n < 0) break; expanded += n; require(expanded <= MAX_EXPANDED) { "Expanded transfer exceeds 100 MiB" }; out.write(buf, 0, n) }; content[entry.name] = out.toByteArray(); zip.closeEntry()
        } }
        require(content.keys == setOf("manifest.json", "projects.csv", "categories.csv", "transactions.csv")) { "Missing ZIP files" }
        val manifest = JSONObject(utf8(content.getValue("manifest.json")))
        val entities = fields.mapValues { (table, headers) ->
            val rows = Csv.decode(utf8(content.getValue("$table.csv"))); require(rows.firstOrNull() == headers) { "Invalid $table headers" }
            rows.drop(1).map { row -> require(row.size == headers.size) { "Invalid $table column count" }; JSONObject().apply { headers.zip(row).forEach { (key, value) ->
                put(key, when { key == "revision" -> { require(Regex("[1-9][0-9]*").matches(value)); value.toLong() }; key == "active" -> { require(value in listOf("true", "false")); value == "true" }; value.isEmpty() && key in nullable -> JSONObject.NULL; else -> value })
            } } }
        }
        return finish(manifest, entities)
    }
    private val nullable = setOf("deletedAt", "reference", "endDate", "archivedAt", "transportRecordingBasis", "notes", "quantity", "unit", "unitRate")
    private fun readSqlite(file: File): Snapshot = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS).use { db ->
        db.execSQL("PRAGMA trusted_schema=OFF")
        require(db.version == 1) { "Unsupported SQLite schema version" }
        val tables = mutableSetOf<String>()
        db.rawQuery("SELECT type,name,sql FROM sqlite_master", null).use { c -> while(c.moveToNext()) {
            val name = c.getString(1)
            if(c.getString(0) == "index" && c.isNull(2) && Regex("sqlite_autoindex_(metadata|projects|categories|transactions)_[1-9][0-9]*").matches(name)) continue
            require(c.getString(0) == "table" && name in fields.keys + "metadata") { "Views, triggers, indexes, virtual or unknown tables are forbidden" }
            val sql = c.getString(2).replace(Regex("[\"`\\[\\]]"), "").replace(Regex("\\s+"), " ").trim().trimEnd(';').lowercase()
            val columns = if(name == "metadata") "key text(?: not null)? primary key\\s*,\\s*value text not null" else "recordid text(?: not null)? primary key\\s*,\\s*payload text not null"
            require(Regex("create table(?: if not exists)? $name\\s*\\(\\s*$columns\\s*\\)").matches(sql)) { "Unexpected SQLite table definition: $name" }
            tables.add(name)
        } }
        require(tables == fields.keys + "metadata") { "Missing SQLite tables" }
        tables.forEach { table -> val expected = if(table == "metadata") listOf("key", "value") else listOf("recordId", "payload")
            val names = mutableListOf<String>(); db.rawQuery("PRAGMA table_info($table)", null).use { c -> while(c.moveToNext()) { names.add(c.getString(1)); require(c.getString(2).equals("TEXT", true) && c.getInt(5) == (if(names.size == 1) 1 else 0) && (names.size == 1 || c.getInt(3) == 1)) { "Unexpected SQLite structure" } } }; require(names == expected) { "Unexpected SQLite columns" }
        }
        db.rawQuery("PRAGMA quick_check", null).use { require(it.moveToFirst() && it.getString(0) == "ok") { "Corrupt SQLite database" } }
        val manifest = db.rawQuery("SELECT key,value FROM metadata", null).use { require(it.moveToFirst() && it.getString(0) == "manifest") { "Manifest missing" }; val value = JSONObject(it.getString(1)); require(!it.moveToNext()) { "Unexpected metadata" }; value }
        var count = 0; var bytes = 0L
        val entities = fields.keys.associateWith { table -> db.rawQuery("SELECT recordId,payload FROM $table", null).use { c -> buildList { while(c.moveToNext()) { count++; require(count <= 100000) { "Too many records" }; val payload = c.getString(1); bytes += payload.toByteArray().size; require(bytes <= MAX_EXPANDED) { "Expanded transfer exceeds 100 MiB" }; val row = JSONObject(payload); require(row.str("recordId") == c.getString(0)); add(row) } } } }
        finish(manifest, entities)
    }
    private fun finish(manifest: JSONObject, entities: Map<String, List<JSONObject>>): Snapshot {
        require(manifest.keys().asSequence().toSet() == setOf("schemaVersion","exportId","workspaceId","name","currency","timezone","exportedAt","platform","amountRepresentation","counts")) { "Missing or unknown manifest fields" }
        listOf("exportId","workspaceId","name","currency","timezone","exportedAt","platform","amountRepresentation").forEach { require(manifest.get(it) is String) { "Manifest $it must be text" } }
        require(manifest.get("schemaVersion") is Int && manifest.getInt("schemaVersion") == 1 && manifest.getString("amountRepresentation") == "decimal-string") { "Unsupported transfer representation/version" }
        require(manifest.getJSONObject("counts").keys().asSequence().toSet() == fields.keys) { "Invalid manifest counts" }
        require(UUID.fromString(manifest.getString("exportId")).toString().equals(manifest.getString("exportId"), true)) { "Invalid export UUID" }; UUID.fromString(manifest.getString("workspaceId")); require(manifest.getString("exportedAt").endsWith("Z")) { "Export timestamp must be UTC" }; Instant.parse(manifest.getString("exportedAt")); require(manifest.getString("platform").isNotBlank())
        require(entities.values.sumOf { it.size } <= 100000) { "More than 100,000 records" }
        entities.forEach { (table, rows) -> val count = manifest.getJSONObject("counts").get(table); require((count is Int || count is Long) && manifest.getJSONObject("counts").getLong(table) == rows.size.toLong()) { "Manifest count mismatch" }; rows.forEach { row -> nullable.forEach { key -> if(row.has(key) && row.str(key).isEmpty()) row.put(key, JSONObject.NULL) } } }
        val ws = fresh().apply { put("recordId", manifest.getString("workspaceId")); listOf("workspaceId", "name", "currency", "timezone").forEach { put(it, manifest.getString(it)) } }
        return Snapshot(ws, entities).also(::validate)
    }
}
