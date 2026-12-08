package com.example.backtesting

import com.example.analysis.AnalysisDecisionEngine
import com.example.analysis.StopLossMode
import com.example.analysis.TargetMode
import com.example.core.Bias
import com.example.core.Candle
import com.example.core.Product
import com.example.core.TimeUtils
import com.example.core.Timeframe
import com.example.core.TradeDecision
import com.example.ict.IctConfig
import com.example.ict.IctEngine
import com.example.ict.StrategyMode
import com.example.marketdata.CandleValidator
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs

enum class BacktestSessionFilter(val label: String) {
    ALL_24_7("All Hours (24/7)"),
    LONDON_OR_NY("London & NY Killzones"),
    LONDON_ONLY("London Open Only"),
    NY_ONLY("NY Open Only")
}

data class BacktestConfig(
    val symbol: String,
    val timeframe: Timeframe,
    val strategyMode: StrategyMode = StrategyMode.ICT_SWEEP_MSS,
    val initialBalance: Double = 10_000.0,
    val riskPctPerTrade: Double = 1.0,
    val feeRatePerSide: Double = 0.0005,
    val slippageRate: Double = 0.0002,
    val fundingRatePer8h: Double = 0.0001,
    val stopLossMode: StopLossMode = StopLossMode.STRUCTURE,
    val atrStopMultiple: Double = 1.5,
    val targetMode: TargetMode = TargetMode.LIQUIDITY_AND_R,
    val sessionFilter: BacktestSessionFilter = BacktestSessionFilter.ALL_24_7,
    val requireConfirmationCandle: Boolean = true,
    val inSampleRatio: Double = 0.70,
    val ictConfig: IctConfig = IctConfig()
)

data class SimulatedBacktestTrade(
    val id: Int,
    val side: TradeDecision,
    val setupType: String,
    val sessionName: String,
    val signalTimeUtcSec: Long,
    val entryTimeUtcSec: Long,
    val exitTimeUtcSec: Long,
    val entryPrice: Double,
    val stopLoss: Double,
    val targetPrice: Double,
    val exitPrice: Double,
    val positionContracts: Double,
    val grossPnl: Double,
    val feesAndFunding: Double,
    val netPnl: Double,
    val rMultiple: Double,
    val exitReason: String
)

data class SplitPerformance(
    val label: String,
    val trades: Int,
    val winRatePct: Double,
    val profitFactor: Double,
    val netPnl: Double,
    val avgR: Double
)

data class SensitivityRow(
    val paramLabel: String,
    val trades: Int,
    val winRatePct: Double,
    val profitFactor: Double,
    val netPnl: Double
)

data class BacktestReport(
    val symbol: String,
    val timeframe: Timeframe,
    val strategyMode: StrategyMode,
    val startUtcSec: Long,
    val endUtcSec: Long,
    val candleCount: Int,
    val totalTrades: Int,
    val wins: Int,
    val losses: Int,
    val winRatePct: Double,
    val lossRatePct: Double,
    val profitFactor: Double,
    val grossPnl: Double,
    val netPnl: Double,
    val totalFeesAndFunding: Double,
    val maxDrawdownPct: Double,
    val averageR: Double,
    val expectancyPerTrade: Double,
    val averageWin: Double,
    val averageLoss: Double,
    val maxConsecutiveLosses: Int,
    val equityCurve: List<Double>,
    val trades: List<SimulatedBacktestTrade>,
    val longStats: SplitPerformance,
    val shortStats: SplitPerformance,
    val sessionStats: List<SplitPerformance>,
    val setupStats: List<SplitPerformance>,
    val inSampleStats: SplitPerformance,
    val outOfSampleStats: SplitPerformance,
    val walkForwardFolds: List<SplitPerformance>,
    val parameterSensitivity: List<SensitivityRow>,
    val strategyComparison: List<SplitPerformance>,
    val dataLimitations: List<String>
)

class BacktestingEngine(
    private val ictEngine: IctEngine = IctEngine(),
    private val decisionEngine: AnalysisDecisionEngine = AnalysisDecisionEngine()
) {

    fun run(
        candles: List<Candle>,
        config: BacktestConfig,
        product: Product? = null,
        includeExtraDiagnostics: Boolean = true
    ): BacktestReport {
        val outcome = CandleValidator.validateAndNormalize(
            rawCandles = candles,
            timeframe = config.timeframe,
            maxStaleSeconds = Long.MAX_VALUE / 2
        )
        val sorted = outcome.candles
        val limitations = mutableListOf<String>()
        if (outcome.missingGapCount > 0) {
            limitations.add("Dataset contains ${outcome.missingGapCount} missing candle interval(s); gaps were not interpolated.")
        }
        if (sorted.size < 60) {
            limitations.add("Historical sample has only ${sorted.size} bars; statistical reliability is low.")
            return emptyReport(config, sorted, limitations)
        }

        val coreResult = simulateChronological(sorted, config, product)
        if (coreResult.totalTrades < 30) {
            limitations.add("Sample size is ${coreResult.totalTrades} trades (< 30). Do NOT infer statistical profitability from a small sample.")
        }
        limitations.add("Conservative intra-candle fill rule active: if a single candle touches both SL and TP, SL is executed first.")

        val splitIdx = (sorted.size * config.inSampleRatio).toInt().coerceIn(30, sorted.size - 15)
        val inSampleCutoffUtc = sorted[splitIdx].timestampEpochSec
        val inSampleTrades = coreResult.trades.filter { it.entryTimeUtcSec < inSampleCutoffUtc }
        val oosTrades = coreResult.trades.filter { it.entryTimeUtcSec >= inSampleCutoffUtc }

        val walkForward = if (includeExtraDiagnostics && sorted.size >= 120) {
            computeWalkForward(sorted, config, product)
        } else emptyList()

        val sensitivity = if (includeExtraDiagnostics) {
            listOf(1.1, 1.35, 1.7).map { dispMult ->
                val tweaked = config.copy(ictConfig = config.ictConfig.copy(minDisplacementAtrMultiple = dispMult))
                val sim = simulateChronological(sorted, tweaked, product)
                SensitivityRow(
                    paramLabel = "Disp ${dispMult}x ATR",
                    trades = sim.totalTrades,
                    winRatePct = sim.winRatePct,
                    profitFactor = sim.profitFactor,
                    netPnl = sim.netPnl
                )
            }
        } else emptyList()

        val comparison = if (includeExtraDiagnostics) {
            StrategyMode.entries.map { mode ->
                val sim = simulateChronological(sorted, config.copy(strategyMode = mode), product)
                summarizeTrades(mode.label, sim.trades)
            }
        } else emptyList()

        return coreResult.copy(
            inSampleStats = summarizeTrades("In-Sample (${(config.inSampleRatio * 100).toInt()}%)", inSampleTrades),
            outOfSampleStats = summarizeTrades("Out-of-Sample (${((1.0 - config.inSampleRatio) * 100).toInt()}%)", oosTrades),
            walkForwardFolds = walkForward,
            parameterSensitivity = sensitivity,
            strategyComparison = comparison,
            dataLimitations = limitations
        )
    }

    private fun simulateChronological(
        sorted: List<Candle>,
        config: BacktestConfig,
        product: Product?
    ): BacktestReport {
        val trades = mutableListOf<SimulatedBacktestTrade>()
        val equityCurve = mutableListOf(config.initialBalance)
        var equity = config.initialBalance
        var peakEquity = equity
        var maxDdPct = 0.0

        val contractValue = product?.contractValue ?: 0.001
        val warmup = 45
        val zoneId = runCatching { ZoneId.of(config.ictConfig.displayTimeZoneId) }
            .getOrElse { ZoneId.of("America/New_York") }

        var openTrade: ActiveSimTrade? = null
        var pendingOrder: PendingSimOrder? = null
        var nextTradeId = 1

        // Strictly chronological loop: at index i, engine only sees sorted[0..i]
        for (i in warmup until sorted.size) {
            val bar = sorted[i]

            // 1. Manage open trade on current bar
            openTrade?.let { active ->
                val isLong = active.side == TradeDecision.BUY
                val hitSl = if (isLong) bar.low <= active.stopLoss else bar.high >= active.stopLoss
                val hitTp = if (isLong) bar.high >= active.targetPrice else bar.low <= active.targetPrice

                val exitOutcome: Pair<Double, String>? = when {
                    // Conservative rule: SL assumed hit first when both SL and TP are inside same bar range
                    hitSl && hitTp -> active.stopLoss to "SL_CONSERVATIVE_BOTH_TOUCHED"
                    hitSl -> active.stopLoss to "STOP_LOSS"
                    hitTp -> active.targetPrice to "TAKE_PROFIT"
                    i == sorted.lastIndex -> bar.close to "END_OF_RANGE"
                    else -> null
                }

                if (exitOutcome != null) {
                    val (rawExit, reason) = exitOutcome
                    val slippedExit = if (isLong) {
                        rawExit * (1.0 - config.slippageRate)
                    } else {
                        rawExit * (1.0 + config.slippageRate)
                    }
                    val priceDiff = if (isLong) (slippedExit - active.entryPrice) else (active.entryPrice - slippedExit)
                    val gross = priceDiff * active.contracts * contractValue
                    val entryFee = active.entryPrice * active.contracts * contractValue * config.feeRatePerSide
                    val exitFee = slippedExit * active.contracts * contractValue * config.feeRatePerSide
                    val heldHours = ((bar.timestampEpochSec - active.entryTimeUtcSec) / 3600.0).coerceAtLeast(0.0)
                    val fundingPeriods = (heldHours / 8.0)
                    val fundingFee = active.entryPrice * active.contracts * contractValue * config.fundingRatePer8h * fundingPeriods
                    val totalCost = entryFee + exitFee + fundingFee
                    val net = gross - totalCost
                    val rMult = if (active.riskDollars > 0.0) net / active.riskDollars else 0.0

                    equity += net
                    if (equity > peakEquity) peakEquity = equity
                    val dd = if (peakEquity > 0.0) ((peakEquity - equity) / peakEquity) * 100.0 else 0.0
                    if (dd > maxDdPct) maxDdPct = dd
                    equityCurve.add(equity)

                    trades.add(
                        SimulatedBacktestTrade(
                            id = nextTradeId++,
                            side = active.side,
                            setupType = active.setupType,
                            sessionName = active.sessionName,
                            signalTimeUtcSec = active.signalTimeUtcSec,
                            entryTimeUtcSec = active.entryTimeUtcSec,
                            exitTimeUtcSec = bar.timestampEpochSec,
                            entryPrice = active.entryPrice,
                            stopLoss = active.stopLoss,
                            targetPrice = active.targetPrice,
                            exitPrice = slippedExit,
                            positionContracts = active.contracts,
                            grossPnl = gross,
                            feesAndFunding = totalCost,
                            netPnl = net,
                            rMultiple = rMult,
                            exitReason = reason
                        )
                    )
                    openTrade = null
                }
            }

            // 2. Check pending limit order entry on current bar (only if no open trade)
            if (openTrade == null && pendingOrder != null) {
                val po = pendingOrder!!
                if (i - po.createdBarIndex > 8) {
                    pendingOrder = null // Expired setup
                } else {
                    val touchedEntry = bar.low <= po.entryHigh && bar.high >= po.entryLow
                    if (touchedEntry) {
                        val rawFill = po.entryMid.coerceIn(bar.low, bar.high)
                        val slippedEntry = if (po.side == TradeDecision.BUY) {
                            rawFill * (1.0 + config.slippageRate)
                        } else {
                            rawFill * (1.0 - config.slippageRate)
                        }
                        val validStop = if (po.side == TradeDecision.BUY) slippedEntry > po.stopLoss else slippedEntry < po.stopLoss
                        if (validStop && equity > 0.0) {
                            val riskDollars = equity * (config.riskPctPerTrade / 100.0)
                            val stopDist = abs(slippedEntry - po.stopLoss)
                            val contracts = if (stopDist * contractValue > 0.0) {
                                (riskDollars / (stopDist * contractValue)).coerceAtLeast(1.0)
                            } else 1.0
                            openTrade = ActiveSimTrade(
                                side = po.side,
                                setupType = po.setupType,
                                sessionName = po.sessionName,
                                signalTimeUtcSec = po.signalTimeUtcSec,
                                entryTimeUtcSec = bar.timestampEpochSec,
                                entryPrice = slippedEntry,
                                stopLoss = po.stopLoss,
                                targetPrice = po.targetPrice,
                                contracts = contracts,
                                riskDollars = riskDollars
                            )
                        }
                        pendingOrder = null
                    }
                }
            }

            // 3. Evaluate causal ICT signal at closed bar i (only when flat & no pending order)
            if (openTrade == null && pendingOrder == null && i < sorted.lastIndex - 1) {
                val sessionName = classifySession(bar.timestampEpochSec, zoneId)
                if (!passesSessionFilter(sessionName, config.sessionFilter)) continue

                // Evaluate at regular intervals or after strong candles to keep mobile CPU responsive
                val windowStart = (i - config.ictConfig.structureLookbackCandles + 1).coerceAtLeast(0)
                val causalSlice = sorted.subList(windowStart, i + 1)
                val snapshot = ictEngine.analyze(
                    symbol = config.symbol,
                    exchangeId = "backtest",
                    timeframe = config.timeframe,
                    candles = causalSlice,
                    config = config.ictConfig
                )
                val decision = decisionEngine.evaluate(
                    snapshot = snapshot,
                    mtfReport = null,
                    config = config.ictConfig,
                    strategyMode = config.strategyMode,
                    product = product,
                    isDataFresh = true,
                    stopLossMode = config.stopLossMode,
                    atrStopMultiple = config.atrStopMultiple,
                    targetMode = config.targetMode
                )

                val plan = decision.tradePlan
                if ((decision.decision == TradeDecision.BUY || decision.decision == TradeDecision.SELL) &&
                    plan.entryLow != null && plan.entryHigh != null && plan.entryMid != null &&
                    plan.stopLoss != null && plan.tp1 != null
                ) {
                    pendingOrder = PendingSimOrder(
                        side = decision.decision,
                        setupType = decision.setupType,
                        sessionName = sessionName,
                        signalTimeUtcSec = bar.timestampEpochSec,
                        createdBarIndex = i,
                        entryLow = plan.entryLow,
                        entryHigh = plan.entryHigh,
                        entryMid = plan.entryMid,
                        stopLoss = plan.stopLoss,
                        targetPrice = plan.tp1
                    )
                }
            }
        }

        val summary = summarizeTrades("All", trades)
        val wins = trades.count { it.netPnl > 0.0 }
        val losses = trades.count { it.netPnl <= 0.0 }
        val grossPnl = trades.sumOf { it.grossPnl }
        val fees = trades.sumOf { it.feesAndFunding }
        val avgWin = trades.filter { it.netPnl > 0.0 }.map { it.netPnl }.average().takeIf { !it.isNaN() } ?: 0.0
        val avgLoss = trades.filter { it.netPnl <= 0.0 }.map { it.netPnl }.average().takeIf { !it.isNaN() } ?: 0.0

        var maxConsecLoss = 0
        var curConsec = 0
        for (t in trades) {
            if (t.netPnl <= 0.0) {
                curConsec++
                if (curConsec > maxConsecLoss) maxConsecLoss = curConsec
            } else {
                curConsec = 0
            }
        }

        val longStats = summarizeTrades("Long", trades.filter { it.side == TradeDecision.BUY })
        val shortStats = summarizeTrades("Short", trades.filter { it.side == TradeDecision.SELL })
        val sessionStats = trades.groupBy { it.sessionName }.map { (k, v) -> summarizeTrades(k, v) }
        val setupStats = trades.groupBy { it.setupType }.map { (k, v) -> summarizeTrades(k, v) }

        return BacktestReport(
            symbol = config.symbol,
            timeframe = config.timeframe,
            strategyMode = config.strategyMode,
            startUtcSec = sorted.first().timestampEpochSec,
            endUtcSec = sorted.last().timestampEpochSec,
            candleCount = sorted.size,
            totalTrades = trades.size,
            wins = wins,
            losses = losses,
            winRatePct = summary.winRatePct,
            lossRatePct = if (trades.isNotEmpty()) (losses * 100.0) / trades.size else 0.0,
            profitFactor = summary.profitFactor,
            grossPnl = grossPnl,
            netPnl = summary.netPnl,
            totalFeesAndFunding = fees,
            maxDrawdownPct = maxDdPct,
            averageR = summary.avgR,
            expectancyPerTrade = if (trades.isNotEmpty()) summary.netPnl / trades.size else 0.0,
            averageWin = avgWin,
            averageLoss = avgLoss,
            maxConsecutiveLosses = maxConsecLoss,
            equityCurve = equityCurve,
            trades = trades,
            longStats = longStats,
            shortStats = shortStats,
            sessionStats = sessionStats,
            setupStats = setupStats,
            inSampleStats = summary,
            outOfSampleStats = summary,
            walkForwardFolds = emptyList(),
            parameterSensitivity = emptyList(),
            strategyComparison = emptyList(),
            dataLimitations = emptyList()
        )
    }

    private fun computeWalkForward(
        sorted: List<Candle>,
        config: BacktestConfig,
        product: Product?
    ): List<SplitPerformance> {
        val folds = 3
        val foldSize = sorted.size / folds
        return (0 until folds).mapNotNull { idx ->
            val start = idx * foldSize
            val end = if (idx == folds - 1) sorted.size else (idx + 1) * foldSize
            val slice = sorted.subList(start, end)
            if (slice.size < 50) return@mapNotNull null
            val res = simulateChronological(slice, config, product)
            summarizeTrades("WF Fold ${idx + 1}", res.trades)
        }
    }

    private fun summarizeTrades(label: String, trades: List<SimulatedBacktestTrade>): SplitPerformance {
        if (trades.isEmpty()) {
            return SplitPerformance(label, 0, 0.0, 0.0, 0.0, 0.0)
        }
        val wins = trades.count { it.netPnl > 0.0 }
        val grossWins = trades.filter { it.netPnl > 0.0 }.sumOf { it.netPnl }
        val grossLossesAbs = abs(trades.filter { it.netPnl <= 0.0 }.sumOf { it.netPnl })
        val pf = when {
            grossLossesAbs > 0.0 -> grossWins / grossLossesAbs
            grossWins > 0.0 -> 99.0
            else -> 0.0
        }
        return SplitPerformance(
            label = label,
            trades = trades.size,
            winRatePct = (wins * 100.0) / trades.size,
            profitFactor = pf,
            netPnl = trades.sumOf { it.netPnl },
            avgR = trades.map { it.rMultiple }.average()
        )
    }

    private fun classifySession(epochSec: Long, zoneId: ZoneId): String {
        val zdt = ZonedDateTime.ofInstant(Instant.ofEpochSecond(epochSec), zoneId)
        return when (zdt.hour) {
            in 2..5 -> "London Killzone"
            in 7..10 -> "NY Killzone"
            in 20..23 -> "Asian Session"
            else -> "Off-Session"
        }
    }

    private fun passesSessionFilter(sessionName: String, filter: BacktestSessionFilter): Boolean =
        when (filter) {
            BacktestSessionFilter.ALL_24_7 -> true
            BacktestSessionFilter.LONDON_OR_NY -> sessionName == "London Killzone" || sessionName == "NY Killzone"
            BacktestSessionFilter.LONDON_ONLY -> sessionName == "London Killzone"
            BacktestSessionFilter.NY_ONLY -> sessionName == "NY Killzone"
        }

    private fun emptyReport(
        config: BacktestConfig,
        candles: List<Candle>,
        limitations: List<String>
    ) = BacktestReport(
        symbol = config.symbol,
        timeframe = config.timeframe,
        strategyMode = config.strategyMode,
        startUtcSec = candles.firstOrNull()?.timestampEpochSec ?: TimeUtils.nowUtcSec(),
        endUtcSec = candles.lastOrNull()?.timestampEpochSec ?: TimeUtils.nowUtcSec(),
        candleCount = candles.size,
        totalTrades = 0,
        wins = 0,
        losses = 0,
        winRatePct = 0.0,
        lossRatePct = 0.0,
        profitFactor = 0.0,
        grossPnl = 0.0,
        netPnl = 0.0,
        totalFeesAndFunding = 0.0,
        maxDrawdownPct = 0.0,
        averageR = 0.0,
        expectancyPerTrade = 0.0,
        averageWin = 0.0,
        averageLoss = 0.0,
        maxConsecutiveLosses = 0,
        equityCurve = listOf(config.initialBalance),
        trades = emptyList(),
        longStats = SplitPerformance("Long", 0, 0.0, 0.0, 0.0, 0.0),
        shortStats = SplitPerformance("Short", 0, 0.0, 0.0, 0.0, 0.0),
        sessionStats = emptyList(),
        setupStats = emptyList(),
        inSampleStats = SplitPerformance("In-Sample", 0, 0.0, 0.0, 0.0, 0.0),
        outOfSampleStats = SplitPerformance("Out-of-Sample", 0, 0.0, 0.0, 0.0, 0.0),
        walkForwardFolds = emptyList(),
        parameterSensitivity = emptyList(),
        strategyComparison = emptyList(),
        dataLimitations = limitations
    )

    private data class PendingSimOrder(
        val side: TradeDecision,
        val setupType: String,
        val sessionName: String,
        val signalTimeUtcSec: Long,
        val createdBarIndex: Int,
        val entryLow: Double,
        val entryHigh: Double,
        val entryMid: Double,
        val stopLoss: Double,
        val targetPrice: Double
    )

    private data class ActiveSimTrade(
        val side: TradeDecision,
        val setupType: String,
        val sessionName: String,
        val signalTimeUtcSec: Long,
        val entryTimeUtcSec: Long,
        val entryPrice: Double,
        val stopLoss: Double,
        val targetPrice: Double,
        val contracts: Double,
        val riskDollars: Double
    )
}
