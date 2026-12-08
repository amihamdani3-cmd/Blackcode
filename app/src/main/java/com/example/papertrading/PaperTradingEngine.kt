package com.example.papertrading

import com.example.core.TimeUtils
import com.example.database.PaperAccountEntity
import com.example.database.PaperPositionEntity
import com.example.database.PaperTradeEntity
import com.example.database.PaperTradingDao
import kotlinx.coroutines.flow.Flow
import kotlin.math.abs

class PaperTradingRepository(
    private val dao: PaperTradingDao
) {
    val accountFlow: Flow<PaperAccountEntity?> = dao.observeAccount()
    val openPositionsFlow: Flow<List<PaperPositionEntity>> = dao.observeOpenPositions()
    val closedTradesFlow: Flow<List<PaperTradeEntity>> = dao.observeClosedTrades()

    suspend fun ensureAccountInitialized(initialBalance: Double = 10_000.0) {
        if (dao.getAccount() == null) {
            dao.upsertAccount(
                PaperAccountEntity(
                    id = 1,
                    currency = "USD",
                    initialBalance = initialBalance,
                    currentBalance = initialBalance,
                    peakEquity = initialBalance,
                    maxDrawdownPct = 0.0,
                    updatedAtUtcSec = TimeUtils.nowUtcSec()
                )
            )
        }
    }

    suspend fun openSimulatedPosition(
        symbol: String,
        side: String,
        entryPrice: Double,
        quantityContracts: Double,
        contractValue: Double,
        leverage: Double,
        stopLoss: Double,
        takeProfit1: Double,
        takeProfit2: Double?,
        trailingStopDistance: Double?,
        feeRate: Double = 0.0005,
        setupType: String,
        timeframeCode: String
    ): Result<Long> {
        if (entryPrice <= 0.0 || quantityContracts <= 0.0 || stopLoss <= 0.0) {
            return Result.failure(IllegalArgumentException("Invalid simulated order parameters."))
        }
        ensureAccountInitialized()
        val entryFee = entryPrice * quantityContracts * contractValue * feeRate
        val position = PaperPositionEntity(
            symbol = symbol,
            side = side.uppercase(),
            entryPrice = entryPrice,
            quantity = quantityContracts,
            contractValue = contractValue,
            leverage = leverage,
            stopLoss = stopLoss,
            takeProfit1 = takeProfit1,
            takeProfit2 = takeProfit2,
            trailingStopDistance = trailingStopDistance,
            highestOrLowestSeen = entryPrice,
            entryFee = entryFee,
            openedAtUtcSec = TimeUtils.nowUtcSec(),
            setupType = setupType,
            timeframeCode = timeframeCode
        )
        val id = dao.upsertPosition(position)
        return Result.success(id)
    }

    /**
     * Evaluates live/latest market prices against open simulated positions and triggers SL/TP/Trailing exits.
     */
    suspend fun evaluateLivePrices(
        latestPrices: Map<String, Double>,
        feeRate: Double = 0.0005
    ) {
        val openPositions = dao.getOpenPositions()
        for (pos in openPositions) {
            val price = latestPrices[pos.symbol] ?: continue
            val isLong = pos.side == "BUY"
            var updatedPos = pos

            if (pos.trailingStopDistance != null && pos.trailingStopDistance > 0.0) {
                if (isLong && price > pos.highestOrLowestSeen) {
                    val trailedSl = maxOf(pos.stopLoss, price - pos.trailingStopDistance)
                    updatedPos = pos.copy(highestOrLowestSeen = price, stopLoss = trailedSl)
                    dao.upsertPosition(updatedPos)
                } else if (!isLong && price < pos.highestOrLowestSeen) {
                    val trailedSl = minOf(pos.stopLoss, price + pos.trailingStopDistance)
                    updatedPos = pos.copy(highestOrLowestSeen = price, stopLoss = trailedSl)
                    dao.upsertPosition(updatedPos)
                }
            }

            val hitSl = if (isLong) price <= updatedPos.stopLoss else price >= updatedPos.stopLoss
            val hitTp = if (isLong) price >= updatedPos.takeProfit1 else price <= updatedPos.takeProfit1

            if (hitSl) {
                closePosition(updatedPos, updatedPos.stopLoss, "SIM_STOP_LOSS", feeRate)
            } else if (hitTp) {
                closePosition(updatedPos, updatedPos.takeProfit1, "SIM_TAKE_PROFIT", feeRate)
            }
        }
    }

    suspend fun closePositionManually(
        position: PaperPositionEntity,
        marketPrice: Double,
        feeRate: Double = 0.0005
    ) {
        closePosition(position, marketPrice, "SIM_MANUAL_CLOSE", feeRate)
    }

    private suspend fun closePosition(
        position: PaperPositionEntity,
        exitPrice: Double,
        reason: String,
        feeRate: Double
    ) {
        val isLong = position.side == "BUY"
        val priceDiff = if (isLong) (exitPrice - position.entryPrice) else (position.entryPrice - exitPrice)
        val grossPnl = priceDiff * position.quantity * position.contractValue
        val exitFee = exitPrice * position.quantity * position.contractValue * feeRate
        val totalFees = position.entryFee + exitFee
        val netPnl = grossPnl - totalFees

        val riskPerTrade = abs(position.entryPrice - position.stopLoss) * position.quantity * position.contractValue
        val rMultiple = if (riskPerTrade > 0.0) netPnl / riskPerTrade else 0.0

        dao.insertTrade(
            PaperTradeEntity(
                symbol = position.symbol,
                side = position.side,
                entryPrice = position.entryPrice,
                exitPrice = exitPrice,
                quantity = position.quantity,
                contractValue = position.contractValue,
                grossPnl = grossPnl,
                feesPaid = totalFees,
                netPnl = netPnl,
                rMultiple = rMultiple,
                exitReason = reason,
                openedAtUtcSec = position.openedAtUtcSec,
                closedAtUtcSec = TimeUtils.nowUtcSec(),
                setupType = position.setupType,
                timeframeCode = position.timeframeCode
            )
        )
        dao.deletePosition(position.id)

        val account = dao.getAccount() ?: PaperAccountEntity(updatedAtUtcSec = TimeUtils.nowUtcSec())
        val newBalance = (account.currentBalance + netPnl).coerceAtLeast(0.0)
        val newPeak = maxOf(account.peakEquity, newBalance)
        val ddPct = if (newPeak > 0.0) ((newPeak - newBalance) / newPeak) * 100.0 else 0.0
        dao.upsertAccount(
            account.copy(
                currentBalance = newBalance,
                peakEquity = newPeak,
                maxDrawdownPct = maxOf(account.maxDrawdownPct, ddPct),
                updatedAtUtcSec = TimeUtils.nowUtcSec()
            )
        )
    }

    suspend fun resetAccount(initialBalance: Double = 10_000.0) {
        dao.clearPositions()
        dao.clearTrades()
        dao.upsertAccount(
            PaperAccountEntity(
                id = 1,
                currency = "USD",
                initialBalance = initialBalance,
                currentBalance = initialBalance,
                peakEquity = initialBalance,
                maxDrawdownPct = 0.0,
                updatedAtUtcSec = TimeUtils.nowUtcSec()
            )
        )
    }

    fun calculateUnrealizedPnl(position: PaperPositionEntity, currentPrice: Double): Double {
        val diff = if (position.side == "BUY") (currentPrice - position.entryPrice) else (position.entryPrice - currentPrice)
        return diff * position.quantity * position.contractValue
    }
}
