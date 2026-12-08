package com.example.database

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "cached_candles",
    primaryKeys = ["exchangeId", "symbol", "timeframeCode", "timestampEpochSec"]
)
data class CachedCandleEntity(
    val exchangeId: String,
    val symbol: String,
    val timeframeCode: String,
    val timestampEpochSec: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Double,
    val isAggregated: Boolean,
    val cachedAtUtcSec: Long
)

@Entity(tableName = "analysis_history")
data class AnalysisHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val exchangeId: String,
    val symbol: String,
    val timeframeCode: String,
    val htfCode: String,
    val mtfCode: String,
    val ltfCode: String,
    val timestampUtcSec: Long,
    val marketPrice: Double,
    val bias: String,
    val decision: String,
    val setupType: String,
    val setupStatus: String,
    val entryLow: Double?,
    val entryHigh: Double?,
    val stopLoss: Double?,
    val targetsCsv: String,
    val invalidation: Double?,
    val riskReward: Double?,
    val heuristicScore: Int,
    val heuristicFormula: String,
    val decisionSummary: String,
    val geminiJson: String?,
    val dataSource: String
)

@Entity(tableName = "paper_accounts")
data class PaperAccountEntity(
    @PrimaryKey val id: Int = 1,
    val currency: String = "USD",
    val initialBalance: Double = 10_000.0,
    val currentBalance: Double = 10_000.0,
    val peakEquity: Double = 10_000.0,
    val maxDrawdownPct: Double = 0.0,
    val updatedAtUtcSec: Long
)

@Entity(tableName = "paper_positions")
data class PaperPositionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val symbol: String,
    val side: String, // BUY or SELL
    val entryPrice: Double,
    val quantity: Double,
    val contractValue: Double,
    val leverage: Double,
    val stopLoss: Double,
    val takeProfit1: Double,
    val takeProfit2: Double?,
    val trailingStopDistance: Double?,
    val highestOrLowestSeen: Double,
    val entryFee: Double,
    val openedAtUtcSec: Long,
    val setupType: String,
    val timeframeCode: String
)

@Entity(tableName = "paper_trades")
data class PaperTradeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val symbol: String,
    val side: String,
    val entryPrice: Double,
    val exitPrice: Double,
    val quantity: Double,
    val contractValue: Double,
    val grossPnl: Double,
    val feesPaid: Double,
    val netPnl: Double,
    val rMultiple: Double,
    val exitReason: String,
    val openedAtUtcSec: Long,
    val closedAtUtcSec: Long,
    val setupType: String,
    val timeframeCode: String
)

@Entity(tableName = "journal_entries")
data class JournalEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val symbol: String,
    val dateUtcSec: Long,
    val timeframeCode: String,
    val bias: String,
    val setupType: String,
    val entryPrice: Double,
    val stopLoss: Double,
    val targetsText: String,
    val exitPrice: Double?,
    val resultStatus: String, // WIN, LOSS, BREAKEVEN, OPEN
    val realizedR: Double?,
    val realizedPnl: Double?,
    val screenshotUri: String?,
    val userNotes: String,
    val mistakes: String,
    val ruleCompliancePct: Int,
    val emotionalState: String,
    val strategyVersion: String,
    val postTradeAnalysis: String
)

@Entity(tableName = "backtest_runs")
data class BacktestRunEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val symbol: String,
    val timeframeCode: String,
    val strategyMode: String,
    val startUtcSec: Long,
    val endUtcSec: Long,
    val totalTrades: Int,
    val winRatePct: Double,
    val profitFactor: Double,
    val netPnl: Double,
    val maxDrawdownPct: Double,
    val avgR: Double,
    val expectancy: Double,
    val runAtUtcSec: Long,
    val summaryJson: String
)

@Dao
interface CandleCacheDao {
    @Query(
        "SELECT * FROM cached_candles WHERE exchangeId = :exchangeId AND symbol = :symbol AND timeframeCode = :timeframeCode ORDER BY timestampEpochSec ASC"
    )
    suspend fun getCandles(exchangeId: String, symbol: String, timeframeCode: String): List<CachedCandleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCandles(candles: List<CachedCandleEntity>)

    @Query("DELETE FROM cached_candles WHERE exchangeId = :exchangeId AND symbol = :symbol AND timeframeCode = :timeframeCode")
    suspend fun clearCandles(exchangeId: String, symbol: String, timeframeCode: String)
}

@Dao
interface AnalysisHistoryDao {
    @Query("SELECT * FROM analysis_history ORDER BY timestampUtcSec DESC")
    fun observeAll(): Flow<List<AnalysisHistoryEntity>>

    @Query("SELECT * FROM analysis_history WHERE id = :id")
    suspend fun getById(id: Long): AnalysisHistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: AnalysisHistoryEntity): Long

    @Query("DELETE FROM analysis_history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM analysis_history")
    suspend fun clearAll()
}

@Dao
interface PaperTradingDao {
    @Query("SELECT * FROM paper_accounts WHERE id = 1")
    fun observeAccount(): Flow<PaperAccountEntity?>

    @Query("SELECT * FROM paper_accounts WHERE id = 1")
    suspend fun getAccount(): PaperAccountEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAccount(account: PaperAccountEntity)

    @Query("SELECT * FROM paper_positions ORDER BY openedAtUtcSec DESC")
    fun observeOpenPositions(): Flow<List<PaperPositionEntity>>

    @Query("SELECT * FROM paper_positions ORDER BY openedAtUtcSec DESC")
    suspend fun getOpenPositions(): List<PaperPositionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPosition(position: PaperPositionEntity): Long

    @Query("DELETE FROM paper_positions WHERE id = :id")
    suspend fun deletePosition(id: Long)

    @Query("DELETE FROM paper_positions")
    suspend fun clearPositions()

    @Query("SELECT * FROM paper_trades ORDER BY closedAtUtcSec DESC")
    fun observeClosedTrades(): Flow<List<PaperTradeEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrade(trade: PaperTradeEntity): Long

    @Query("DELETE FROM paper_trades")
    suspend fun clearTrades()
}

@Dao
interface JournalDao {
    @Query("SELECT * FROM journal_entries ORDER BY dateUtcSec DESC")
    fun observeAll(): Flow<List<JournalEntryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: JournalEntryEntity): Long

    @Query("DELETE FROM journal_entries WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface BacktestRunDao {
    @Query("SELECT * FROM backtest_runs ORDER BY runAtUtcSec DESC")
    fun observeAll(): Flow<List<BacktestRunEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(run: BacktestRunEntity): Long
}
