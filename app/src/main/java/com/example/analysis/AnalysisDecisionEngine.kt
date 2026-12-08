package com.example.analysis

import com.example.core.Bias
import com.example.core.Product
import com.example.core.SetupStatus
import com.example.core.TimeUtils
import com.example.core.TradeDecision
import com.example.ict.ConfirmationState
import com.example.ict.IctAnalysisSnapshot
import com.example.ict.IctConfig
import com.example.ict.StrategyMode
import kotlin.math.abs
import kotlin.math.max

enum class StopLossMode(val label: String) {
    STRUCTURE("Structure Swing / Sweep"),
    ATR_MULTIPLE("ATR Volatility Stop")
}

enum class TargetMode(val label: String) {
    LIQUIDITY_AND_R("Liquidity Pools + R-Multiples"),
    FIXED_R("Fixed R-Multiples (1R / 2R / 3R)")
}

data class RuleCheckResult(
    val id: String,
    val title: String,
    val passed: Boolean,
    val weight: Int,
    val detail: String
)

data class ProposedTradePlan(
    val decision: TradeDecision,
    val bias: Bias,
    val setupType: String,
    val setupStatus: SetupStatus,
    val entryLow: Double?,
    val entryHigh: Double?,
    val entryMid: Double?,
    val stopLoss: Double?,
    val tp1: Double?,
    val tp2: Double?,
    val tp3: Double?,
    val invalidationLevel: Double?,
    val invalidationReason: String,
    val riskRewardTp1: Double?,
    val riskRewardTp2: Double?,
    val trailingStopDistance: Double?,
    val partialTakeProfitSplit: String = "40% TP1 / 40% TP2 / 20% TP3 (Trail)"
)

data class DecisionEngineReport(
    val symbol: String,
    val exchangeId: String,
    val evaluatedAtUtcSec: Long,
    val strategyMode: StrategyMode,
    val decision: TradeDecision,
    val bias: Bias,
    val setupType: String,
    val setupStatus: SetupStatus,
    val heuristicScore: Int,
    val heuristicFormula: String,
    val ruleChecks: List<RuleCheckResult>,
    val tradePlan: ProposedTradePlan,
    val reasonsToSkip: List<String>,
    val warnings: List<String>
)

class AnalysisDecisionEngine {

    fun evaluate(
        snapshot: IctAnalysisSnapshot,
        mtfReport: MultiTimeframeReport?,
        config: IctConfig,
        strategyMode: StrategyMode,
        product: Product?,
        isDataFresh: Boolean,
        stopLossMode: StopLossMode = StopLossMode.STRUCTURE,
        atrStopMultiple: Double = 1.5,
        targetMode: TargetMode = TargetMode.LIQUIDITY_AND_R
    ): DecisionEngineReport {
        val checks = mutableListOf<RuleCheckResult>()
        val skipReasons = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        val htfBias = mtfReport?.htfBias ?: snapshot.externalBias
        val activeBias = when {
            mtfReport != null && mtfReport.overallBias != Bias.NEUTRAL -> mtfReport.overallBias
            mtfReport == null && snapshot.externalBias != Bias.NEUTRAL -> snapshot.externalBias
            else -> Bias.NEUTRAL
        }

        // 1. HTF Context Established
        val htfPassed = htfBias != Bias.NEUTRAL && (mtfReport == null || mtfReport.conflicts.isEmpty())
        checks.add(
            RuleCheckResult(
                id = "RULE_HTF",
                title = "Higher-Timeframe Context",
                passed = htfPassed,
                weight = 20,
                detail = if (htfPassed) "HTF bias is $htfBias without MTF conflict."
                else mtfReport?.conflicts?.firstOrNull() ?: "HTF bias is neutral or conflicting."
            )
        )
        if (!htfPassed) skipReasons.add("Higher-timeframe bias is neutral or conflicts with lower timeframes.")

        // 2. Liquidity Sweep Identified
        val matchingSweep = snapshot.sweeps.lastOrNull {
            it.state == ConfirmationState.CONFIRMED &&
                (activeBias == Bias.NEUTRAL || it.direction == activeBias)
        }
        val sweepRequired = strategyMode == StrategyMode.ICT_SWEEP_MSS || strategyMode == StrategyMode.ICT_IFVG_REVERSAL
        val sweepPassed = matchingSweep != null
        checks.add(
            RuleCheckResult(
                id = "RULE_SWEEP",
                title = "Confirmed Liquidity Sweep",
                passed = sweepPassed,
                weight = 15,
                detail = matchingSweep?.let {
                    "Swept ${it.sweptLevelLabel} at ${it.sweptLevelPrice} (${TimeUtils.formatUtc(it.timestampUtcSec)})."
                } ?: "No confirmed liquidity sweep aligned with direction."
            )
        )
        if (sweepRequired && !sweepPassed) {
            skipReasons.add("${strategyMode.label} requires a confirmed liquidity sweep.")
        }

        // 3. Displacement Confirmed
        val matchingDisp = snapshot.displacements.lastOrNull {
            activeBias == Bias.NEUTRAL || it.direction == activeBias
        }
        val dispPassed = matchingDisp != null
        checks.add(
            RuleCheckResult(
                id = "RULE_DISP",
                title = "Impulsive Displacement",
                passed = dispPassed,
                weight = 15,
                detail = matchingDisp?.detectionRule ?: "No recent candle exceeded ${config.minDisplacementAtrMultiple}x ATR."
            )
        )
        if (!dispPassed) skipReasons.add("Displacement threshold (${config.minDisplacementAtrMultiple}x ATR) not confirmed.")

        // 4. Structure Shift (MSS / CHOCH / BOS)
        val matchingShift = snapshot.structureEvents.lastOrNull {
            it.confirmationState == ConfirmationState.CONFIRMED &&
                (activeBias == Bias.NEUTRAL || it.direction == activeBias) &&
                (it.label.startsWith("MSS") || it.label.startsWith("CHOCH") || it.label.startsWith("BOS"))
        }
        val shiftPassed = matchingShift != null
        checks.add(
            RuleCheckResult(
                id = "RULE_MSS",
                title = "Market Structure Shift / BOS",
                passed = shiftPassed,
                weight = 20,
                detail = matchingShift?.let { "${it.label} at ${TimeUtils.formatUtc(it.timestampUtcSec)}" }
                    ?: "No confirmed structure shift aligned with bias."
            )
        )
        if (!shiftPassed) skipReasons.add("No confirmed MSS/CHOCH/BOS aligned with trade direction.")

        // 5. Entry Zone Defined (FVG, IFVG, or OB)
        val candidateBias = if (activeBias != Bias.NEUTRAL) activeBias else (matchingShift?.direction ?: Bias.NEUTRAL)
        val matchingIfvg = snapshot.fvgs.lastOrNull {
            it.isInverseFvg && it.state == ConfirmationState.CONFIRMED && it.direction == candidateBias
        }
        val matchingFvg = snapshot.fvgs.lastOrNull {
            !it.isInverseFvg && (it.state == ConfirmationState.CONFIRMED || it.state == ConfirmationState.DEVELOPING) && it.direction == candidateBias
        }
        val matchingOb = snapshot.orderBlocks.lastOrNull {
            it.state == ConfirmationState.CONFIRMED && it.direction == candidateBias
        }

        val entryZonePair: Pair<Double, Double>? = when (strategyMode) {
            StrategyMode.ICT_IFVG_REVERSAL -> matchingIfvg?.let { it.low to it.high } ?: matchingFvg?.let { it.low to it.high }
            StrategyMode.ICT_OB_CONTINUATION -> matchingOb?.let { it.low to it.high } ?: matchingFvg?.let { it.low to it.high }
            StrategyMode.ICT_SWEEP_MSS -> matchingFvg?.let { it.low to it.high } ?: matchingOb?.let { it.low to it.high }
        }
        val entryPassed = entryZonePair != null && candidateBias != Bias.NEUTRAL
        checks.add(
            RuleCheckResult(
                id = "RULE_ENTRY_ZONE",
                title = "Unmitigated Entry Zone",
                passed = entryPassed,
                weight = 10,
                detail = if (entryZonePair != null) {
                    "Entry zone [${entryZonePair.first} .. ${entryZonePair.second}]"
                } else {
                    "No unmitigated FVG, IFVG, or Order Block in direction."
                }
            )
        )
        if (!entryPassed) skipReasons.add("No valid unmitigated entry zone (FVG/OB/IFVG) found.")

        // 6. Stop Loss & Invalidation Defined
        val entryMid = entryZonePair?.let { (it.first + it.second) / 2.0 }
        val atr = snapshot.latestAtr.coerceAtLeast(snapshot.latestClose * 0.002)
        val tick = product?.tickSize ?: 0.5
        val structureInvalidation = when (candidateBias) {
            Bias.BULLISH -> matchingSweep?.sweepExtremePrice
                ?: matchingOb?.low
                ?: snapshot.swings.lastOrNull { !it.isHigh && it.isConfirmed }?.price
            Bias.BEARISH -> matchingSweep?.sweepExtremePrice
                ?: matchingOb?.high
                ?: snapshot.swings.lastOrNull { it.isHigh && it.isConfirmed }?.price
            Bias.NEUTRAL -> null
        }

        val proposedStopLoss = if (entryMid != null && candidateBias != Bias.NEUTRAL) {
            when (stopLossMode) {
                StopLossMode.STRUCTURE -> {
                    val baseSl = structureInvalidation
                    if (baseSl != null) {
                        if (candidateBias == Bias.BULLISH && baseSl < entryMid) baseSl - tick
                        else if (candidateBias == Bias.BEARISH && baseSl > entryMid) baseSl + tick
                        else null
                    } else null
                }
                StopLossMode.ATR_MULTIPLE -> {
                    if (candidateBias == Bias.BULLISH) entryMid - atr * atrStopMultiple
                    else entryMid + atr * atrStopMultiple
                }
            }
        } else null

        val slPassed = proposedStopLoss != null && entryMid != null && abs(entryMid - proposedStopLoss) > 0.0
        checks.add(
            RuleCheckResult(
                id = "RULE_SL",
                title = "Invalidation & Stop Loss",
                passed = slPassed,
                weight = 10,
                detail = if (slPassed) {
                    "Stop loss at $proposedStopLoss (${stopLossMode.label})"
                } else {
                    "Could not place valid structural/ATR stop loss beyond entry."
                }
            )
        )
        if (!slPassed) skipReasons.add("Valid stop-loss / invalidation boundary could not be determined.")

        // 7. Targets & Risk/Reward Check
        val riskDist = if (entryMid != null && proposedStopLoss != null) abs(entryMid - proposedStopLoss) else null
        var tp1: Double? = null
        var tp2: Double? = null
        var tp3: Double? = null

        if (entryMid != null && riskDist != null && riskDist > 0.0 && candidateBias != Bias.NEUTRAL) {
            val liquidityTargets = if (targetMode == TargetMode.LIQUIDITY_AND_R) {
                snapshot.liquidityPools
                    .filter { it.confirmationState != ConfirmationState.INVALIDATED }
                    .map { it.midpoint }
                    .filter { px ->
                        if (candidateBias == Bias.BULLISH) px > entryMid + riskDist * 1.2
                        else px < entryMid - riskDist * 1.2
                    }
                    .let { list -> if (candidateBias == Bias.BULLISH) list.sorted() else list.sortedDescending() }
            } else {
                emptyList()
            }

            val sign = if (candidateBias == Bias.BULLISH) 1.0 else -1.0
            tp1 = liquidityTargets.getOrNull(0) ?: (entryMid + sign * riskDist * max(1.5, config.minRiskReward))
            tp2 = liquidityTargets.getOrNull(1) ?: (entryMid + sign * riskDist * max(2.5, config.minRiskReward + 1.0))
            tp3 = liquidityTargets.getOrNull(2) ?: (entryMid + sign * riskDist * max(3.5, config.minRiskReward + 2.0))
        }

        val rrTp1 = if (entryMid != null && riskDist != null && riskDist > 0.0 && tp1 != null) {
            abs(tp1 - entryMid) / riskDist
        } else null
        val rrTp2 = if (entryMid != null && riskDist != null && riskDist > 0.0 && tp2 != null) {
            abs(tp2 - entryMid) / riskDist
        } else null

        val rrPassed = rrTp1 != null && rrTp1 >= config.minRiskReward
        checks.add(
            RuleCheckResult(
                id = "RULE_RR",
                title = "Minimum Risk/Reward (>= ${config.minRiskReward}R)",
                passed = rrPassed,
                weight = 5,
                detail = if (rrTp1 != null) "TP1 R:R = ${"%.2f".format(rrTp1)}R (min ${config.minRiskReward}R)" else "R:R unavailable"
            )
        )
        if (!rrPassed) skipReasons.add("Calculated R:R is below configured minimum (${config.minRiskReward}R).")

        // 8. Data Freshness
        checks.add(
            RuleCheckResult(
                id = "RULE_FRESHNESS",
                title = "Data Freshness & Integrity",
                passed = isDataFresh,
                weight = 5,
                detail = if (isDataFresh) "Market candles validated and within freshness window."
                else "Market data is stale or cached offline; live confirmation blocked."
            )
        )
        if (!isDataFresh) skipReasons.add("Market data is stale or offline.")

        val totalWeight = checks.sumOf { it.weight }.coerceAtLeast(1)
        val passedWeight = checks.filter { it.passed }.sumOf { it.weight }
        val heuristicScore = ((passedWeight * 100.0) / totalWeight).toInt()
        val formula = "Heuristic Score = sum(passed rule weights) / $totalWeight * 100 (NOT win probability)"

        val mandatoryPassed = htfPassed && shiftPassed && entryPassed && slPassed && rrPassed && isDataFresh &&
            (!sweepRequired || sweepPassed)

        val finalDecision = when {
            !mandatoryPassed -> TradeDecision.NO_TRADE
            candidateBias == Bias.BULLISH -> TradeDecision.BUY
            candidateBias == Bias.BEARISH -> TradeDecision.SELL
            else -> TradeDecision.NO_TRADE
        }

        val setupStatus = when {
            finalDecision != TradeDecision.NO_TRADE -> SetupStatus.CONFIRMED
            entryPassed && shiftPassed -> SetupStatus.FORMING
            else -> SetupStatus.NO_CLEAR_SETUP
        }

        val setupType = when (strategyMode) {
            StrategyMode.ICT_SWEEP_MSS -> "LIQUIDITY_SWEEP_MSS"
            StrategyMode.ICT_OB_CONTINUATION -> "HTF_OB_CONTINUATION"
            StrategyMode.ICT_IFVG_REVERSAL -> "INVERSE_FVG_REVERSAL"
        }

        if (snapshot.warnings.isNotEmpty()) warnings.addAll(snapshot.warnings)
        if (mtfReport != null && mtfReport.conflicts.isNotEmpty()) warnings.addAll(mtfReport.conflicts)

        val tradePlan = ProposedTradePlan(
            decision = finalDecision,
            bias = activeBias,
            setupType = setupType,
            setupStatus = setupStatus,
            entryLow = entryZonePair?.first,
            entryHigh = entryZonePair?.second,
            entryMid = entryMid,
            stopLoss = proposedStopLoss,
            tp1 = tp1,
            tp2 = tp2,
            tp3 = tp3,
            invalidationLevel = structureInvalidation ?: proposedStopLoss,
            invalidationReason = if (candidateBias == Bias.BULLISH) {
                "Invalidated on candle close below structural low / stop loss ($proposedStopLoss)."
            } else if (candidateBias == Bias.BEARISH) {
                "Invalidated on candle close above structural high / stop loss ($proposedStopLoss)."
            } else {
                "No active directional invalidation."
            },
            riskRewardTp1 = rrTp1,
            riskRewardTp2 = rrTp2,
            trailingStopDistance = atr * 1.2
        )

        return DecisionEngineReport(
            symbol = snapshot.symbol,
            exchangeId = snapshot.exchangeId,
            evaluatedAtUtcSec = snapshot.asOfUtcSec,
            strategyMode = strategyMode,
            decision = finalDecision,
            bias = activeBias,
            setupType = setupType,
            setupStatus = setupStatus,
            heuristicScore = heuristicScore,
            heuristicFormula = formula,
            ruleChecks = checks,
            tradePlan = tradePlan,
            reasonsToSkip = skipReasons,
            warnings = warnings
        )
    }
}
