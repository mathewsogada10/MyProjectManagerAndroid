package com.projectfinance

import com.projectfinance.domain.*
import com.projectfinance.utilities.Csv
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.*
import java.util.UUID

fun fixture(): Snapshot {
    val ws = fresh().apply { put("workspaceId",UUID.randomUUID().toString()); put("name","Test"); put("currency","KES"); put("timezone","Africa/Nairobi") }
    val p = fresh().apply { put("projectType","EQUIPMENT_SERVICES"); put("title","Tractor"); put("description", "line 1\r\nline, \"2\""); put("reference",JSONObject.NULL); put("startDate","2024-01-01"); put("endDate",JSONObject.NULL); put("archivedAt",JSONObject.NULL); put("transportRecordingBasis",JSONObject.NULL) }
    val c = fresh().apply { put("name","Tilling"); put("entryType","REVENUE"); put("active",true) }
    val t = fresh().apply { put("projectId",p.str("recordId")); put("type","REVENUE"); put("transactionDate","2024-01-15"); put("title","Field, \"one\""); put("categoryId",c.str("recordId")); put("amount","12.35"); put("currency","KES"); put("reference",JSONObject.NULL); put("notes","two\nlines"); put("quantity","1.2345"); put("unit","ACRE"); put("unitRate","10.00") }
    return Snapshot(ws,mapOf("projects" to listOf(p),"categories" to listOf(c),"transactions" to listOf(t)))
}
class LedgerTest {
    @Test fun halfUpAndExactDecimals() { assertEquals("12.35",product("1.2345","10.00","KES")); assertEquals("0.30",checkedSum(listOf("0.10","0.20").map { java.math.BigDecimal(it) }).toPlainString()) }
    @Test fun rejectInvalidAmountsAndOverflow() { listOf("0","-1","1e3","1.12345","1000000000000000").forEach { assertThrows(IllegalArgumentException::class.java) { decimal(it) } }; assertThrows(IllegalArgumentException::class.java) { checkedSum(listOf(maxDecimal,java.math.BigDecimal.ONE)) } }
    @Test fun filtersCombineAndDoNotClipOperatingDates() {
        val state = fixture(); state.rows("projects").first().put("startDate","2024-02-01").put("archivedAt",Instant.now().toString())
        assertEquals(1,report(state,Filter(),LocalDate.parse("2024-03-01")).transactions.size)
        assertEquals(0,report(state,Filter(archive = "UNARCHIVED")).transactions.size)
        assertEquals(1,report(state,Filter(search = "LINES",status = "ONGOING",archive = "ARCHIVED"),LocalDate.parse("2024-03-01")).transactions.size)
        assertEquals(0,report(state,Filter(search = "LINES",type = "EXPENSE")).transactions.size)
    }
    @Test fun zeroMonthsAndInclusiveBoundaries() { val r = report(fixture(),Filter("2023-12-01","2024-03-02")); assertEquals(listOf("2023-12","2024-01","2024-02","2024-03"),r.months.map { it.month }); assertEquals("0",r.months[0].revenue.toPlainString()); assertEquals(1,report(fixture(),Filter("2024-01-15","2024-01-15")).transactions.size) }
    @Test fun rangeLimitAndBadDates() { assertThrows(IllegalArgumentException::class.java) { report(fixture(),Filter("1900-01-01","2024-01-01")) }; assertThrows(IllegalArgumentException::class.java) { report(fixture(),Filter("2024-02-01","2024-01-01")) } }
    @Test fun calculatedMismatchAndFutureRejected() { val state = fixture(); validate(state); state.rows("transactions")[0].put("amount","12.34"); assertThrows(IllegalArgumentException::class.java) { validate(state) }; state.rows("transactions")[0].put("amount","12.35").put("transactionDate","2999-01-01"); assertThrows(IllegalArgumentException::class.java) { validate(state) } }
    @Test fun csvRoundTripAndInvalidQuotes() { val rows = listOf(listOf("title","notes","empty"),listOf("a,b","\"quote\"\r\nnext","")); assertEquals(rows,Csv.decode(Csv.encode(rows))); assertThrows(IllegalArgumentException::class.java) { Csv.decode("\"unterminated") } }
    @Test fun identicalIndependentOfJsonKeyOrder() { val state = fixture(); val row = state.rows("transactions")[0]; val reversed = JSONObject(); row.keys().asSequence().toList().reversed().forEach { reversed.put(it,row.get(it)) }; assertEquals(canonical(row,"transactions"),canonical(reversed,"transactions")); assertTrue(changes(state,state).all { it.action == "IDENTICAL" }) }
    @Test fun conflictNeedsChoiceAndCopiesExactly() { val local = fixture(); val incoming = local.copy(entities = local.entities + ("transactions" to local.rows("transactions").map { it.copy().put("notes","changed") })); assertThrows(IllegalArgumentException::class.java) { merge(local,incoming,emptyMap(),false) }; val key = "transactions:${incoming.rows("transactions")[0].str("recordId")}"; assertEquals("changed",merge(local,incoming,mapOf(key to "INCOMING"),false).rows("transactions")[0].str("notes")); assertEquals("two\nlines",merge(local,incoming,mapOf(key to "KEEP"),false).rows("transactions")[0].str("notes")) }
    @Test fun deletionExplicitAndNoResurrection() {
        val local = fixture(); val t = local.rows("transactions")[0].copy().put("deletedAt",Instant.now().toString()); val deleted = local.copy(entities = local.entities + ("transactions" to listOf(t))); val key = "transactions:${t.str("recordId")}"; assertEquals("DELETE",changes(local,deleted).last().action)
        val result = merge(local,deleted,mapOf(key to "INCOMING"),false); assertEquals(0,report(result,Filter()).transactions.size); assertThrows(IllegalArgumentException::class.java) { merge(result,local,emptyMap(),false) }; assertTrue(changes(result,result).all { it.action == "IDENTICAL" })
    }
    @Test fun absentRowsNeverDeleteAndOwnershipProtected() { val local = fixture(); val incoming = local.copy(entities = local.entities + ("transactions" to emptyList())); assertEquals(1,merge(local,incoming,emptyMap(),false).rows("transactions").size); val other = fixture(); assertThrows(IllegalArgumentException::class.java) { merge(local,other,emptyMap(),true) }; val empty = local.copy(entities = local.entities.mapValues { emptyList<JSONObject>() }); assertThrows(IllegalArgumentException::class.java) { merge(empty,other,emptyMap(),false) }; assertEquals(other.workspace.str("workspaceId"),merge(empty,other,emptyMap(),true).workspace.str("workspaceId")) }
    @Test fun previewAllowsFixableMixedStateButCommitValidatesChosenLinks() {
        val local = fixture(); val project = local.rows("projects")[0].copy().put("deletedAt",Instant.now().toString()); val incoming = local.copy(entities = local.entities + ("projects" to listOf(project)) + ("transactions" to emptyList()))
        val preview = preview(local,incoming); assertEquals("DELETE",preview.rows.first().action); assertNull(preview.projected); assertFalse(preview.projectedWarning.isNullOrBlank()); val key = "projects:${project.str("recordId")}"
        assertThrows(IllegalArgumentException::class.java) { merge(local,incoming,mapOf(key to "INCOMING"),false) }; assertEquals(1,report(merge(local,incoming,mapOf(key to "KEEP"),false),Filter()).transactions.size)
    }
    @Test fun sameOwnerPreservesDestinationMetadataAcrossTimezoneChangesButRejectsCurrencyMismatch() {
        val local = fixture(); val incoming = local.copy(workspace = local.workspace.copy().put("name","Older backup name").put("timezone","America/New_York"))
        val preview = preview(local,incoming); assertFalse(preview.workspaceConflict)
        val result = merge(local,incoming,emptyMap(),false); assertEquals("Africa/Nairobi",result.workspace.str("timezone")); assertEquals("Test",result.workspace.str("name")); assertTrue(changes(local,result).all { it.action == "IDENTICAL" })
        assertThrows(IllegalArgumentException::class.java) { merge(local,incoming.copy(workspace = incoming.workspace.copy().put("currency","USD")),emptyMap(),false) }
    }
    @Test fun fullTransferProjectionIsNotLimitedByChartMonthAllocation() {
        val state = fixture(); val old = state.rows("transactions")[0].copy().put("recordId",UUID.randomUUID().toString()).put("transactionDate","1900-01-01")
        val history = state.copy(entities = state.entities + ("transactions" to (state.rows("transactions") + old)))
        val projection = preview(history,history); assertNull(projection.projectedWarning); assertEquals("24.70",projection.projected!!.revenue.toPlainString())
    }
}
