package com.projectfinance.utilities

object Csv {
    fun encode(rows: List<List<String>>): String = rows.joinToString("\r\n", postfix = "\r\n") { row -> row.joinToString(",") { "\"${it.replace("\"", "\"\"")}\"" } }
    fun decode(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>(); var row = mutableListOf<String>(); val cell = StringBuilder(); var quoted = false; var closed = false; var i = 0
        fun endCell() { row.add(cell.toString()); cell.setLength(0); closed = false }
        fun endRow() { endCell(); rows.add(row); row = mutableListOf(); require(rows.size <= 100004) { "Too many CSV rows" } }
        while(i < text.length) { val c = text[i]
            if(quoted) { if(c == '"') { if(i + 1 < text.length && text[i + 1] == '"') { cell.append('"'); i++ } else { quoted = false; closed = true } } else cell.append(c) }
            else when(c) {
                '"' -> { require(cell.isEmpty() && !closed) { "Invalid CSV quote" }; quoted = true }
                ',' -> endCell()
                '\r', '\n' -> { if(c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++; endRow() }
                else -> { require(!closed) { "Unexpected data after closing quote" }; cell.append(c) }
            }; i++
        }
        require(!quoted) { "Unterminated CSV quote" }; if(cell.isNotEmpty() || row.isNotEmpty() || closed) endRow()
        return rows
    }
}
