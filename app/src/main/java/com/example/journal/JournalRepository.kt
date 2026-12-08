package com.example.journal

import com.example.database.JournalDao
import com.example.database.JournalEntryEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class JournalStatistics(
    val totalEntries: Int,
    val closedTrades: Int,
    val winRatePct: Double,
    val averageR: Double,
    val totalRealizedPnl: Double,
    val averageRuleCompliancePct: Int
)

class JournalRepository(
    private val dao: JournalDao
) {
    val entriesFlow: Flow<List<JournalEntryEntity>> = dao.observeAll()

    val statisticsFlow: Flow<JournalStatistics> = entriesFlow.map { list ->
        val closed = list.filter { it.resultStatus != "OPEN" }
        val wins = closed.count { it.resultStatus == "WIN" }
        val rVals = closed.mapNotNull { it.realizedR }
        JournalStatistics(
            totalEntries = list.size,
            closedTrades = closed.size,
            winRatePct = if (closed.isNotEmpty()) (wins * 100.0) / closed.size else 0.0,
            averageR = if (rVals.isNotEmpty()) rVals.average() else 0.0,
            totalRealizedPnl = closed.sumOf { it.realizedPnl ?: 0.0 },
            averageRuleCompliancePct = if (list.isNotEmpty()) list.map { it.ruleCompliancePct }.average().toInt() else 0
        )
    }

    suspend fun saveEntry(entry: JournalEntryEntity): Long = dao.upsert(entry)

    suspend fun deleteEntry(id: Long) = dao.deleteById(id)
}
