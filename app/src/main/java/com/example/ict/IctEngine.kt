package com.example.ict

import com.example.core.Bias
import com.example.core.Candle
import com.example.core.TimeUtils
import com.example.core.Timeframe
import com.example.marketdata.CandleValidator
import java.time.Instant
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/**
 * Deterministic, causal, non-repainting ICT pattern detection engine.
 * Every pivot and structure break records both event timestamp and confirmation timestamp
 * so backtests and live scans never suffer from lookahead bias.
 */
class IctEngine {

    fun analyze(
        symbol: String,
        exchangeId: String,
        timeframe: Timeframe,
        candles: List<Candle>,
        config: IctConfig = IctConfig()
    ): IctAnalysisSnapshot {
        val cleanCandles = candles
            .filter(CandleValidator::isValidOhlcv)
            .sortedBy { it.timestampEpochSec }
            .takeLast(config.structureLookbackCandles.coerceAtLeast(30))

        if (cleanCandles.size < 10) {
            return IctAnalysisSnapshot(
                symbol = symbol,
                exchangeId = exchangeId,
                timeframe = timeframe,
                asOfUtcSec = cleanCandles.lastOrNull()?.timestampEpochSec ?: TimeUtils.nowUtcSec(),
                latestClose = cleanCandles.lastOrNull()?.close ?: 0.0,
                latestAtr = 0.0,
                externalBias = Bias.NEUTRAL,
                internalBias = Bias.NEUTRAL,
                swings = emptyList(),
                structureEvents = emptyList(),
                displacements = emptyList(),
                liquidityPools = emptyList(),
                sweeps = emptyList(),
                fvgs = emptyList(),
                orderBlocks = emptyList(),
                dealingRange = null,
                dailyWeeklyLevels = emptyList(),
                sessionRanges = emptyList(),
                allDetections = emptyList(),
                warnings = listOf("Insufficient candles (${cleanCandles.size}) for deterministic ICT detection.")
            )
        }

        val asOfUtc = cleanCandles.last().timestampEpochSec
        val latestClose = cleanCandles.last().close
        val atrSeries = CandleValidator.computeAtrSeries(cleanCandles, config.atrPeriod)
        val latestAtr = atrSeries.lastOrNull() ?: 0.0
        val warnings = mutableListOf<String>()
        val sourceLabel = "$exchangeId:${timeframe.apiCode}"

        // 1. Swing Highs & Swing Lows (External & Internal)
        val extSwings = detectSwings(
            candles = cleanCandles,
            sensitivity = config.swingSensitivity.coerceIn(1, 5),
            scope = StructureScope.EXTERNAL
        )
        val intSwings = if (config.useInternalStructure && config.swingSensitivity > 1) {
            detectSwings(cleanCandles, sensitivity = 1, scope = StructureScope.INTERNAL)
        } else {
            emptyList()
        }

        val labeledExtSwings = labelSwingSequence(extSwings)
        val labeledIntSwings = labelSwingSequence(intSwings)
        val allSwings = (labeledExtSwings + labeledIntSwings).sortedBy { it.index }

        // 2. Displacement candles
        val displacements = detectDisplacements(
            candles = cleanCandles,
            atrSeries = atrSeries,
            timeframe = timeframe,
            config = config,
            source = sourceLabel
        )

        // 3. Structure Events: BOS, MSS, CHOCH (External & Internal)
        val (extEvents, extBias) = detectStructureShifts(
            candles = cleanCandles,
            swings = labeledExtSwings.filter { it.isConfirmed },
            displacements = displacements,
            timeframe = timeframe,
            config = config,
            scope = StructureScope.EXTERNAL,
            source = sourceLabel
        )
        val (intEvents, intBias) = detectStructureShifts(
            candles = cleanCandles,
            swings = labeledIntSwings.filter { it.isConfirmed },
            displacements = displacements,
            timeframe = timeframe,
            config = config,
            scope = StructureScope.INTERNAL,
            source = sourceLabel
        )
        val structureEvents = (extEvents + intEvents).sortedBy { it.candleIndex }

        // 4. Daily & Weekly Levels (PDH/PDL, PWH/PWL)
        val dailyWeeklyLevels = detectDailyWeeklyLevels(cleanCandles, timeframe, sourceLabel)

        // 5. Liquidity Pools & Equal Highs / Equal Lows
        val liquidityPools = detectLiquidityPoolsAndEquals(
            candles = cleanCandles,
            swings = labeledExtSwings.filter { it.isConfirmed },
            timeframe = timeframe,
            config = config,
            source = sourceLabel
        )

        // 6. Liquidity Sweeps + Rejection Confirmation
        val sweeps = detectLiquiditySweeps(
            candles = cleanCandles,
            swings = labeledExtSwings.filter { it.isConfirmed },
            dailyWeekly = dailyWeeklyLevels,
            config = config
        )

        // 7. Fair Value Gaps & Inverse FVGs
        val fvgs = detectFvgsAndIfvgs(
            candles = cleanCandles,
            atrSeries = atrSeries,
            config = config
        )

        // 8. Order Blocks, Breaker Blocks, Mitigation Blocks, Rejection Blocks
        val orderBlocks = detectOrderAndInstitutionalBlocks(
            candles = cleanCandles,
            atrSeries = atrSeries,
            structureEvents = structureEvents,
            displacements = displacements,
            sweeps = sweeps
        )

        // 9. Dealing Range (Premium / Discount / Equilibrium / OTE)
        val dealingRange = computeDealingRange(
            swings = labeledExtSwings.filter { it.isConfirmed },
            latestClose = latestClose
        )

        // 10. Sessions & Killzones
        val (sessionRanges, sessionDetections) = SessionAnalyzer.analyzeSessions(
            candles = cleanCandles,
            config = config,
            asOfUtcSec = asOfUtc
        )

        // Aggregate all detections into unified explainable list
        val allDetections = buildList {
            addAll(structureEvents)
            addAll(displacements)
            addAll(liquidityPools)
            addAll(dailyWeeklyLevels)
            addAll(sessionDetections)
            sweeps.forEach { sw ->
                add(
                    IctDetection(
                        id = sw.id,
                        category = IctPatternCategory.LIQUIDITY_SWEEP,
                        label = "${if (sw.direction == Bias.BULLISH) "Bullish" else "Bearish"} Sweep (${sw.sweptLevelLabel})",
                        direction = sw.direction,
                        timeframe = timeframe,
                        timestampUtcSec = sw.timestampUtcSec,
                        confirmationTimeUtcSec = sw.confirmationTimeUtcSec,
                        candleIndex = sw.candleIndex,
                        confirmationIndex = sw.candleIndex,
                        priceLow = minOf(sw.sweptLevelPrice, sw.sweepExtremePrice),
                        priceHigh = maxOf(sw.sweptLevelPrice, sw.sweepExtremePrice),
                        midpoint = sw.sweptLevelPrice,
                        detectionRule = sw.ruleExplanation,
                        confirmationState = sw.state,
                        invalidationLevel = sw.invalidationLevel,
                        dataSource = sourceLabel,
                        confidenceExplanation = if (sw.hasRejectionClose) {
                            "Candle wicked beyond liquidity and closed back inside range."
                        } else {
                            "Liquidity pierced without confirmed rejection close."
                        }
                    )
                )
            }
            fvgs.forEach { fvg ->
                add(
                    IctDetection(
                        id = fvg.id,
                        category = if (fvg.isInverseFvg) IctPatternCategory.IFVG else IctPatternCategory.FVG,
                        label = "${if (fvg.isInverseFvg) "IFVG" else "FVG"} (${fvg.direction.name})",
                        direction = fvg.direction,
                        timeframe = timeframe,
                        timestampUtcSec = fvg.timestampUtcSec,
                        confirmationTimeUtcSec = fvg.ifvgConfirmedAtUtcSec ?: fvg.confirmationTimeUtcSec,
                        candleIndex = fvg.candleIndex,
                        confirmationIndex = fvg.candleIndex,
                        priceLow = fvg.low,
                        priceHigh = fvg.high,
                        midpoint = fvg.midpoint,
                        detectionRule = fvg.ruleExplanation,
                        confirmationState = fvg.state,
                        invalidationLevel = fvg.invalidationLevel,
                        dataSource = sourceLabel,
                        confidenceExplanation = "Gap fill=${"%.1f".format(fvg.fillPercent)}%, ATR ratio=${"%.2f".format(fvg.atrRatio)}x",
                        fillPercent = fvg.fillPercent
                    )
                )
            }
            orderBlocks.forEach { ob ->
                add(
                    IctDetection(
                        id = ob.id,
                        category = ob.kind,
                        label = "${ob.kind.name.replace('_', ' ')} (${ob.direction.name})",
                        direction = ob.direction,
                        timeframe = timeframe,
                        timestampUtcSec = ob.timestampUtcSec,
                        confirmationTimeUtcSec = ob.confirmationTimeUtcSec,
                        candleIndex = ob.candleIndex,
                        confirmationIndex = ob.confirmationIndex,
                        priceLow = ob.low,
                        priceHigh = ob.high,
                        midpoint = ob.meanThreshold,
                        detectionRule = ob.strengthBreakdown,
                        confirmationState = ob.state,
                        invalidationLevel = ob.invalidationLevel,
                        dataSource = sourceLabel,
                        confidenceExplanation = "Rule score=${ob.strengthScore}/100 (displacement=${ob.hasDisplacement}, BOS=${ob.hasStructureBreak})",
                        strengthScore = ob.strengthScore
                    )
                )
            }
        }

        return IctAnalysisSnapshot(
            symbol = symbol,
            exchangeId = exchangeId,
            timeframe = timeframe,
            asOfUtcSec = asOfUtc,
            latestClose = latestClose,
            latestAtr = latestAtr,
            externalBias = extBias,
            internalBias = intBias,
            swings = allSwings,
            structureEvents = structureEvents,
            displacements = displacements,
            liquidityPools = liquidityPools,
            sweeps = sweeps,
            fvgs = fvgs,
            orderBlocks = orderBlocks,
            dealingRange = dealingRange,
            dailyWeeklyLevels = dailyWeeklyLevels,
            sessionRanges = sessionRanges,
            allDetections = allDetections,
            warnings = warnings
        )
    }

    /**
     * Causal swing detection: a pivot at index i is ONLY confirmed at i + sensitivity.
     * Pivots inside the trailing [size - sensitivity .. size - 1] window are marked UNCONFIRMED.
     */
    internal fun detectSwings(
        candles: List<Candle>,
        sensitivity: Int,
        scope: StructureScope
    ): List<SwingPoint> {
        val result = mutableListOf<SwingPoint>()
        if (candles.size < sensitivity * 2 + 1) return result

        for (i in sensitivity until candles.size) {
            val c = candles[i]
            val rightLimit = minOf(candles.size - 1, i + sensitivity)
            val isConfirmed = (i + sensitivity) < candles.size

            // Swing High check
            var isPivotHigh = true
            for (j in (i - sensitivity) until i) {
                if (candles[j].high >= c.high) {
                    isPivotHigh = false
                    break
                }
            }
            if (isPivotHigh) {
                for (j in (i + 1)..rightLimit) {
                    if (candles[j].high > c.high) {
                        isPivotHigh = false
                        break
                    }
                }
            }
            if (isPivotHigh) {
                val confIdx = minOf(candles.size - 1, i + sensitivity)
                result.add(
                    SwingPoint(
                        id = "SW_H_${scope.name}_${c.timestampEpochSec}",
                        index = i,
                        confirmationIndex = confIdx,
                        timestampUtcSec = c.timestampEpochSec,
                        confirmationTimeUtcSec = candles[confIdx].timestampEpochSec,
                        price = c.high,
                        isHigh = true,
                        structureTag = null,
                        scope = scope,
                        isConfirmed = isConfirmed
                    )
                )
            }

            // Swing Low check
            var isPivotLow = true
            for (j in (i - sensitivity) until i) {
                if (candles[j].low <= c.low) {
                    isPivotLow = false
                    break
                }
            }
            if (isPivotLow) {
                for (j in (i + 1)..rightLimit) {
                    if (candles[j].low < c.low) {
                        isPivotLow = false
                        break
                    }
                }
            }
            if (isPivotLow) {
                val confIdx = minOf(candles.size - 1, i + sensitivity)
                result.add(
                    SwingPoint(
                        id = "SW_L_${scope.name}_${c.timestampEpochSec}",
                        index = i,
                        confirmationIndex = confIdx,
                        timestampUtcSec = c.timestampEpochSec,
                        confirmationTimeUtcSec = candles[confIdx].timestampEpochSec,
                        price = c.low,
                        isHigh = false,
                        structureTag = null,
                        scope = scope,
                        isConfirmed = isConfirmed
                    )
                )
            }
        }
        return result
    }

    private fun labelSwingSequence(swings: List<SwingPoint>): List<SwingPoint> {
        var lastHigh: Double? = null
        var lastLow: Double? = null
        return swings.map { sw ->
            if (!sw.isConfirmed) {
                sw
            } else if (sw.isHigh) {
                val tag = when {
                    lastHigh == null -> null
                    sw.price > lastHigh!! -> StructureLabel.HH
                    else -> StructureLabel.LH
                }
                lastHigh = sw.price
                sw.copy(structureTag = tag)
            } else {
                val tag = when {
                    lastLow == null -> null
                    sw.price > lastLow!! -> StructureLabel.HL
                    else -> StructureLabel.LL
                }
                lastLow = sw.price
                sw.copy(structureTag = tag)
            }
        }
    }

    internal fun detectDisplacements(
        candles: List<Candle>,
        atrSeries: List<Double>,
        timeframe: Timeframe,
        config: IctConfig,
        source: String
    ): List<IctDetection> {
        val list = mutableListOf<IctDetection>()
        for (i in candles.indices) {
            val c = candles[i]
            val atr = atrSeries.getOrNull(i) ?: continue
            if (atr <= 0.0) continue
            val bodyRatio = c.bodySize / atr
            val bodyShare = if (c.range > 0.0) c.bodySize / c.range else 0.0
            if (bodyRatio >= config.minDisplacementAtrMultiple && bodyShare >= 0.55) {
                val dir = if (c.isBullish) Bias.BULLISH else Bias.BEARISH
                list.add(
                    IctDetection(
                        id = "DISP_${timeframe.apiCode}_${c.timestampEpochSec}",
                        category = IctPatternCategory.DISPLACEMENT,
                        label = "${if (dir == Bias.BULLISH) "Bullish" else "Bearish"} Displacement",
                        direction = dir,
                        timeframe = timeframe,
                        timestampUtcSec = c.timestampEpochSec,
                        confirmationTimeUtcSec = c.timestampEpochSec,
                        candleIndex = i,
                        confirmationIndex = i,
                        priceLow = c.bodyLow,
                        priceHigh = c.bodyHigh,
                        midpoint = (c.bodyLow + c.bodyHigh) / 2.0,
                        detectionRule = "Body=${"%.2f".format(bodyRatio)}x ATR (>= ${config.minDisplacementAtrMultiple}x), body/range=${"%.0f".format(bodyShare * 100)}%.",
                        confirmationState = ConfirmationState.CONFIRMED,
                        invalidationLevel = if (dir == Bias.BULLISH) c.low else c.high,
                        dataSource = source,
                        confidenceExplanation = "Strong impulsive expansion candle exceeding ATR displacement threshold."
                    )
                )
            }
        }
        return list
    }

    internal fun detectStructureShifts(
        candles: List<Candle>,
        swings: List<SwingPoint>,
        displacements: List<IctDetection>,
        timeframe: Timeframe,
        config: IctConfig,
        scope: StructureScope,
        source: String
    ): Pair<List<IctDetection>, Bias> {
        val events = mutableListOf<IctDetection>()
        var currentTrend = Bias.NEUTRAL
        val highs = swings.filter { it.isHigh }
        val lows = swings.filter { !it.isHigh }

        val brokenHighIds = HashSet<String>()
        val brokenLowIds = HashSet<String>()

        for (i in candles.indices) {
            val c = candles[i]
            // Causal: only reference swings already confirmed at or before candle i
            val activeHigh = highs.lastOrNull { it.confirmationIndex <= i && it.id !in brokenHighIds }
            val activeLow = lows.lastOrNull { it.confirmationIndex <= i && it.id !in brokenLowIds }

            val brokeHigh = activeHigh != null && if (config.requireBodyCloseForBos) {
                c.close > activeHigh.price
            } else {
                c.high > activeHigh.price
            }

            if (brokeHigh && activeHigh != null) {
                brokenHighIds.add(activeHigh.id)
                val hasDisp = displacements.any { it.candleIndex in (i - 1)..i && it.direction == Bias.BULLISH }
                val label = when {
                    currentTrend == Bias.BEARISH && hasDisp -> "MSS"
                    currentTrend == Bias.BEARISH -> "CHOCH"
                    else -> "BOS"
                }
                val prevTrend = currentTrend
                currentTrend = Bias.BULLISH
                val invalidatedLater = activeLow != null && candles.drop(i + 1).any { it.close < activeLow.price }
                events.add(
                    IctDetection(
                        id = "${label}_${scope.name}_${timeframe.apiCode}_${c.timestampEpochSec}",
                        category = IctPatternCategory.MARKET_STRUCTURE,
                        label = "$label (${scope.name.take(3)} BULL)",
                        direction = Bias.BULLISH,
                        timeframe = timeframe,
                        timestampUtcSec = c.timestampEpochSec,
                        confirmationTimeUtcSec = c.timestampEpochSec,
                        candleIndex = i,
                        confirmationIndex = i,
                        priceLow = activeHigh.price,
                        priceHigh = c.close,
                        midpoint = activeHigh.price,
                        detectionRule = "Closed above ${scope.name.lowercase()} swing high ${activeHigh.price} (confirmed at ${TimeUtils.formatUtc(activeHigh.confirmationTimeUtcSec)}). Prev trend=$prevTrend, disp=$hasDisp.",
                        confirmationState = if (invalidatedLater) ConfirmationState.INVALIDATED else ConfirmationState.CONFIRMED,
                        invalidationLevel = activeLow?.price,
                        dataSource = source,
                        confidenceExplanation = if (hasDisp) "Structure break backed by impulsive displacement." else "Structure break without displacement filter.",
                        structureScope = scope
                    )
                )
            }

            val brokeLow = activeLow != null && if (config.requireBodyCloseForBos) {
                c.close < activeLow.price
            } else {
                c.low < activeLow.price
            }

            if (brokeLow && activeLow != null) {
                brokenLowIds.add(activeLow.id)
                val hasDisp = displacements.any { it.candleIndex in (i - 1)..i && it.direction == Bias.BEARISH }
                val label = when {
                    currentTrend == Bias.BULLISH && hasDisp -> "MSS"
                    currentTrend == Bias.BULLISH -> "CHOCH"
                    else -> "BOS"
                }
                val prevTrend = currentTrend
                currentTrend = Bias.BEARISH
                val invalidatedLater = activeHigh != null && candles.drop(i + 1).any { it.close > activeHigh.price }
                events.add(
                    IctDetection(
                        id = "${label}_${scope.name}_${timeframe.apiCode}_${c.timestampEpochSec}",
                        category = IctPatternCategory.MARKET_STRUCTURE,
                        label = "$label (${scope.name.take(3)} BEAR)",
                        direction = Bias.BEARISH,
                        timeframe = timeframe,
                        timestampUtcSec = c.timestampEpochSec,
                        confirmationTimeUtcSec = c.timestampEpochSec,
                        candleIndex = i,
                        confirmationIndex = i,
                        priceLow = c.close,
                        priceHigh = activeLow.price,
                        midpoint = activeLow.price,
                        detectionRule = "Closed below ${scope.name.lowercase()} swing low ${activeLow.price} (confirmed at ${TimeUtils.formatUtc(activeLow.confirmationTimeUtcSec)}). Prev trend=$prevTrend, disp=$hasDisp.",
                        confirmationState = if (invalidatedLater) ConfirmationState.INVALIDATED else ConfirmationState.CONFIRMED,
                        invalidationLevel = activeHigh?.price,
                        dataSource = source,
                        confidenceExplanation = if (hasDisp) "Structure break backed by impulsive bearish displacement." else "Structure break without displacement filter.",
                        structureScope = scope
                    )
                )
            }
        }
        return events to currentTrend
    }

    private fun detectDailyWeeklyLevels(
        candles: List<Candle>,
        timeframe: Timeframe,
        source: String
    ): List<IctDetection> {
        val list = mutableListOf<IctDetection>()
        val groupedByDay = candles.groupBy {
            Instant.ofEpochSecond(it.timestampEpochSec).atOffset(ZoneOffset.UTC).toLocalDate()
        }
        val days = groupedByDay.keys.sorted()
        if (days.size >= 2) {
            val prevDay = days[days.size - 2]
            val prevCandles = groupedByDay[prevDay].orEmpty()
            if (prevCandles.isNotEmpty()) {
                val pdh = prevCandles.maxOf { it.high }
                val pdl = prevCandles.minOf { it.low }
                val ts = prevCandles.last().timestampEpochSec
                list.add(
                    IctDetection(
                        id = "PDH_$prevDay",
                        category = IctPatternCategory.DAILY_WEEKLY_LEVEL,
                        label = "PDH",
                        direction = Bias.BEARISH,
                        timeframe = timeframe,
                        timestampUtcSec = ts,
                        confirmationTimeUtcSec = ts,
                        candleIndex = candles.indexOfFirst { it.timestampEpochSec == ts }.coerceAtLeast(0),
                        confirmationIndex = null,
                        priceLow = pdh,
                        priceHigh = pdh,
                        midpoint = pdh,
                        detectionRule = "Previous UTC day ($prevDay) high liquidity level.",
                        confirmationState = ConfirmationState.CONFIRMED,
                        invalidationLevel = null,
                        dataSource = source,
                        confidenceExplanation = "Objective prior-day BSL draw on liquidity."
                    )
                )
                list.add(
                    IctDetection(
                        id = "PDL_$prevDay",
                        category = IctPatternCategory.DAILY_WEEKLY_LEVEL,
                        label = "PDL",
                        direction = Bias.BULLISH,
                        timeframe = timeframe,
                        timestampUtcSec = ts,
                        confirmationTimeUtcSec = ts,
                        candleIndex = candles.indexOfFirst { it.timestampEpochSec == ts }.coerceAtLeast(0),
                        confirmationIndex = null,
                        priceLow = pdl,
                        priceHigh = pdl,
                        midpoint = pdl,
                        detectionRule = "Previous UTC day ($prevDay) low liquidity level.",
                        confirmationState = ConfirmationState.CONFIRMED,
                        invalidationLevel = null,
                        dataSource = source,
                        confidenceExplanation = "Objective prior-day SSL draw on liquidity."
                    )
                )
            }
        }

        // Previous week high / low if candle span covers >= 2 UTC weeks
        val groupedByWeek = candles.groupBy {
            val d = Instant.ofEpochSecond(it.timestampEpochSec).atOffset(ZoneOffset.UTC).toLocalDate()
            d.minusDays((d.dayOfWeek.value - 1).toLong())
        }
        val weeks = groupedByWeek.keys.sorted()
        if (weeks.size >= 2) {
            val prevWeek = weeks[weeks.size - 2]
            val prevWeekCandles = groupedByWeek[prevWeek].orEmpty()
            if (prevWeekCandles.isNotEmpty()) {
                val pwh = prevWeekCandles.maxOf { it.high }
                val pwl = prevWeekCandles.minOf { it.low }
                val ts = prevWeekCandles.last().timestampEpochSec
                list.add(
                    IctDetection(
                        id = "PWH_$prevWeek",
                        category = IctPatternCategory.DAILY_WEEKLY_LEVEL,
                        label = "PWH",
                        direction = Bias.BEARISH,
                        timeframe = timeframe,
                        timestampUtcSec = ts,
                        confirmationTimeUtcSec = ts,
                        candleIndex = candles.indexOfFirst { it.timestampEpochSec == ts }.coerceAtLeast(0),
                        confirmationIndex = null,
                        priceLow = pwh,
                        priceHigh = pwh,
                        midpoint = pwh,
                        detectionRule = "Previous UTC week ($prevWeek) high liquidity level.",
                        confirmationState = ConfirmationState.CONFIRMED,
                        invalidationLevel = null,
                        dataSource = source,
                        confidenceExplanation = "Higher-timeframe weekly BSL target."
                    )
                )
                list.add(
                    IctDetection(
                        id = "PWL_$prevWeek",
                        category = IctPatternCategory.DAILY_WEEKLY_LEVEL,
                        label = "PWL",
                        direction = Bias.BULLISH,
                        timeframe = timeframe,
                        timestampUtcSec = ts,
                        confirmationTimeUtcSec = ts,
                        candleIndex = candles.indexOfFirst { it.timestampEpochSec == ts }.coerceAtLeast(0),
                        confirmationIndex = null,
                        priceLow = pwl,
                        priceHigh = pwl,
                        midpoint = pwl,
                        detectionRule = "Previous UTC week ($prevWeek) low liquidity level.",
                        confirmationState = ConfirmationState.CONFIRMED,
                        invalidationLevel = null,
                        dataSource = source,
                        confidenceExplanation = "Higher-timeframe weekly SSL target."
                    )
                )
            }
        }
        return list
    }

    private fun detectLiquidityPoolsAndEquals(
        candles: List<Candle>,
        swings: List<SwingPoint>,
        timeframe: Timeframe,
        config: IctConfig,
        source: String
    ): List<IctDetection> {
        val pools = mutableListOf<IctDetection>()
        val highs = swings.filter { it.isHigh }
        val lows = swings.filter { !it.isHigh }

        // Unswept swing BSL/SSL
        highs.takeLast(6).forEach { sw ->
            val sweptAfter = candles.drop(sw.confirmationIndex + 1).any { it.high > sw.price }
            pools.add(
                IctDetection(
                    id = "BSL_${sw.timestampUtcSec}",
                    category = IctPatternCategory.LIQUIDITY_POOL,
                    label = "BSL",
                    direction = Bias.BEARISH,
                    timeframe = timeframe,
                    timestampUtcSec = sw.timestampUtcSec,
                    confirmationTimeUtcSec = sw.confirmationTimeUtcSec,
                    candleIndex = sw.index,
                    confirmationIndex = sw.confirmationIndex,
                    priceLow = sw.price,
                    priceHigh = sw.price,
                    midpoint = sw.price,
                    detectionRule = "Confirmed swing high resting buy-side stops.",
                    confirmationState = if (sweptAfter) ConfirmationState.MITIGATED else ConfirmationState.CONFIRMED,
                    invalidationLevel = null,
                    dataSource = source,
                    confidenceExplanation = if (sweptAfter) "Already raided after confirmation." else "Intact BSL resting above swing high."
                )
            )
        }

        lows.takeLast(6).forEach { sw ->
            val sweptAfter = candles.drop(sw.confirmationIndex + 1).any { it.low < sw.price }
            pools.add(
                IctDetection(
                    id = "SSL_${sw.timestampUtcSec}",
                    category = IctPatternCategory.LIQUIDITY_POOL,
                    label = "SSL",
                    direction = Bias.BULLISH,
                    timeframe = timeframe,
                    timestampUtcSec = sw.timestampUtcSec,
                    confirmationTimeUtcSec = sw.confirmationTimeUtcSec,
                    candleIndex = sw.index,
                    confirmationIndex = sw.confirmationIndex,
                    priceLow = sw.price,
                    priceHigh = sw.price,
                    midpoint = sw.price,
                    detectionRule = "Confirmed swing low resting sell-side stops.",
                    confirmationState = if (sweptAfter) ConfirmationState.MITIGATED else ConfirmationState.CONFIRMED,
                    invalidationLevel = null,
                    dataSource = source,
                    confidenceExplanation = if (sweptAfter) "Already raided after confirmation." else "Intact SSL resting below swing low."
                )
            )
        }

        // Equal Highs (EQH) & Equal Lows (EQL)
        for (i in 0 until highs.size - 1) {
            val a = highs[i]
            val b = highs[i + 1]
            val diffPct = abs(a.price - b.price) / maxOf(a.price, 1e-9)
            if (diffPct <= config.equalLevelTolerancePct) {
                val avgPrice = (a.price + b.price) / 2.0
                val raided = candles.drop(b.confirmationIndex + 1).any { it.high > maxOf(a.price, b.price) }
                pools.add(
                    IctDetection(
                        id = "EQH_${b.timestampUtcSec}",
                        category = IctPatternCategory.EQUAL_LEVELS,
                        label = "EQH",
                        direction = Bias.BEARISH,
                        timeframe = timeframe,
                        timestampUtcSec = b.timestampUtcSec,
                        confirmationTimeUtcSec = b.confirmationTimeUtcSec,
                        candleIndex = b.index,
                        confirmationIndex = b.confirmationIndex,
                        priceLow = minOf(a.price, b.price),
                        priceHigh = maxOf(a.price, b.price),
                        midpoint = avgPrice,
                        detectionRule = "Two swing highs within ${"%.3f".format(diffPct * 100)}% tolerance (<= ${"%.3f".format(config.equalLevelTolerancePct * 100)}%).",
                        confirmationState = if (raided) ConfirmationState.MITIGATED else ConfirmationState.CONFIRMED,
                        invalidationLevel = null,
                        dataSource = source,
                        confidenceExplanation = "Clustered retail resistance / buy-stop liquidity target."
                    )
                )
            }
        }

        for (i in 0 until lows.size - 1) {
            val a = lows[i]
            val b = lows[i + 1]
            val diffPct = abs(a.price - b.price) / maxOf(a.price, 1e-9)
            if (diffPct <= config.equalLevelTolerancePct) {
                val avgPrice = (a.price + b.price) / 2.0
                val raided = candles.drop(b.confirmationIndex + 1).any { it.low < minOf(a.price, b.price) }
                pools.add(
                    IctDetection(
                        id = "EQL_${b.timestampUtcSec}",
                        category = IctPatternCategory.EQUAL_LEVELS,
                        label = "EQL",
                        direction = Bias.BULLISH,
                        timeframe = timeframe,
                        timestampUtcSec = b.timestampUtcSec,
                        confirmationTimeUtcSec = b.confirmationTimeUtcSec,
                        candleIndex = b.index,
                        confirmationIndex = b.confirmationIndex,
                        priceLow = minOf(a.price, b.price),
                        priceHigh = maxOf(a.price, b.price),
                        midpoint = avgPrice,
                        detectionRule = "Two swing lows within ${"%.3f".format(diffPct * 100)}% tolerance (<= ${"%.3f".format(config.equalLevelTolerancePct * 100)}%).",
                        confirmationState = if (raided) ConfirmationState.MITIGATED else ConfirmationState.CONFIRMED,
                        invalidationLevel = null,
                        dataSource = source,
                        confidenceExplanation = "Clustered retail support / sell-stop liquidity target."
                    )
                )
            }
        }
        return pools
    }

    internal fun detectLiquiditySweeps(
        candles: List<Candle>,
        swings: List<SwingPoint>,
        dailyWeekly: List<IctDetection>,
        config: IctConfig
    ): List<LiquiditySweepEvent> {
        val events = mutableListOf<LiquiditySweepEvent>()
        val targets = mutableListOf<Triple<Double, Int, String>>() // price, minCandleIdx, label

        swings.forEach { sw ->
            val lbl = if (sw.isHigh) "Swing High BSL" else "Swing Low SSL"
            targets.add(Triple(sw.price, sw.confirmationIndex + 1, lbl))
        }
        dailyWeekly.forEach { lv ->
            targets.add(Triple(lv.midpoint, lv.candleIndex + 1, lv.label))
        }

        val usedKeys = HashSet<String>()
        for (i in candles.indices) {
            val c = candles[i]
            for ((lvlPrice, minIdx, lbl) in targets) {
                if (i < minIdx) continue
                val key = "${lbl}_$lvlPrice"
                if (key in usedKeys) continue

                if (lbl.contains("BSL") || lbl == "PDH" || lbl == "PWH") {
                    if (c.high > lvlPrice) {
                        val rejected = c.close < lvlPrice
                        val nextRejected = candles.getOrNull(i + 1)?.let { it.close < lvlPrice } == true
                        val confirmed = rejected || (!config.requireSweepRejectionClose && nextRejected)
                        usedKeys.add(key)
                        events.add(
                            LiquiditySweepEvent(
                                id = "SWEEP_BSL_${c.timestampEpochSec}",
                                direction = Bias.BEARISH,
                                sweptLevelPrice = lvlPrice,
                                sweptLevelLabel = lbl,
                                sweepExtremePrice = c.high,
                                candleIndex = i,
                                timestampUtcSec = c.timestampEpochSec,
                                confirmationTimeUtcSec = if (rejected) c.timestampEpochSec else if (nextRejected) candles[i + 1].timestampEpochSec else null,
                                hasRejectionClose = rejected || nextRejected,
                                state = if (confirmed) ConfirmationState.CONFIRMED else ConfirmationState.UNCONFIRMED_CANDIDATE,
                                invalidationLevel = c.high,
                                ruleExplanation = "Price raided $lbl ($lvlPrice) to ${c.high}; close=${c.close}."
                            )
                        )
                    }
                } else {
                    if (c.low < lvlPrice) {
                        val rejected = c.close > lvlPrice
                        val nextRejected = candles.getOrNull(i + 1)?.let { it.close > lvlPrice } == true
                        val confirmed = rejected || (!config.requireSweepRejectionClose && nextRejected)
                        usedKeys.add(key)
                        events.add(
                            LiquiditySweepEvent(
                                id = "SWEEP_SSL_${c.timestampEpochSec}",
                                direction = Bias.BULLISH,
                                sweptLevelPrice = lvlPrice,
                                sweptLevelLabel = lbl,
                                sweepExtremePrice = c.low,
                                candleIndex = i,
                                timestampUtcSec = c.timestampEpochSec,
                                confirmationTimeUtcSec = if (rejected) c.timestampEpochSec else if (nextRejected) candles[i + 1].timestampEpochSec else null,
                                hasRejectionClose = rejected || nextRejected,
                                state = if (confirmed) ConfirmationState.CONFIRMED else ConfirmationState.UNCONFIRMED_CANDIDATE,
                                invalidationLevel = c.low,
                                ruleExplanation = "Price raided $lbl ($lvlPrice) to ${c.low}; close=${c.close}."
                            )
                        )
                    }
                }
            }
        }
        return events.sortedBy { it.candleIndex }
    }

    internal fun detectFvgsAndIfvgs(
        candles: List<Candle>,
        atrSeries: List<Double>,
        config: IctConfig
    ): List<FairValueGap> {
        val list = mutableListOf<FairValueGap>()
        if (candles.size < 3) return list

        for (i in 2 until candles.size) {
            val c1 = candles[i - 2]
            val c2 = candles[i - 1]
            val c3 = candles[i]
            val atr = (atrSeries.getOrNull(i - 1) ?: 0.0).coerceAtLeast(1e-9)

            // Bullish FVG: c3.low > c1.high
            if (c3.low > c1.high) {
                val gapSize = c3.low - c1.high
                val atrRatio = gapSize / atr
                if (atrRatio >= config.minFvgSizeAtrRatio) {
                    val gapLow = c1.high
                    val gapHigh = c3.low
                    val midpoint = (gapLow + gapHigh) / 2.0
                    var minPenetration = gapHigh
                    var inverseConfirmedUtc: Long? = null
                    var invalidated = false

                    for (k in (i + 1) until candles.size) {
                        val ck = candles[k]
                        if (ck.low < minPenetration) {
                            minPenetration = maxOf(gapLow, ck.low)
                        }
                        // Inverse FVG confirmation: candle closes decisively below FVG low
                        if (ck.close < gapLow && inverseConfirmedUtc == null) {
                            inverseConfirmedUtc = ck.timestampEpochSec
                            invalidated = true
                        }
                    }

                    val fillPct = (((gapHigh - minPenetration) / gapSize) * 100.0).coerceIn(0.0, 100.0)
                    val isIfvg = inverseConfirmedUtc != null
                    val state = when {
                        isIfvg -> {
                            // Check if new bearish IFVG has been invalidated by closing back above gapHigh
                            val ifvgInvalidated = candles.any { it.timestampEpochSec > inverseConfirmedUtc!! && it.close > gapHigh }
                            if (ifvgInvalidated) ConfirmationState.INVALIDATED else ConfirmationState.CONFIRMED
                        }
                        fillPct >= 99.0 -> ConfirmationState.MITIGATED
                        fillPct > 0.0 -> ConfirmationState.DEVELOPING
                        else -> ConfirmationState.CONFIRMED
                    }

                    list.add(
                        FairValueGap(
                            id = "${if (isIfvg) "IFVG" else "FVG"}_BULL_${c2.timestampEpochSec}",
                            direction = if (isIfvg) Bias.BEARISH else Bias.BULLISH,
                            candleIndex = i - 1,
                            timestampUtcSec = c2.timestampEpochSec,
                            confirmationTimeUtcSec = c3.timestampEpochSec,
                            low = gapLow,
                            high = gapHigh,
                            midpoint = midpoint,
                            gapSize = gapSize,
                            atrRatio = atrRatio,
                            fillPercent = fillPct,
                            state = state,
                            isInverseFvg = isIfvg,
                            ifvgConfirmedAtUtcSec = inverseConfirmedUtc,
                            invalidationLevel = if (isIfvg) gapHigh else gapLow,
                            ruleExplanation = if (isIfvg) {
                                "Bullish FVG [$gapLow..$gapHigh] failed via close below $gapLow; flipped to bearish IFVG."
                            } else {
                                "3-candle bullish imbalance: C1.high ($gapLow) < C3.low ($gapHigh); CE=$midpoint."
                            }
                        )
                    )
                }
            }

            // Bearish FVG: c3.high < c1.low
            if (c3.high < c1.low) {
                val gapSize = c1.low - c3.high
                val atrRatio = gapSize / atr
                if (atrRatio >= config.minFvgSizeAtrRatio) {
                    val gapLow = c3.high
                    val gapHigh = c1.low
                    val midpoint = (gapLow + gapHigh) / 2.0
                    var maxPenetration = gapLow
                    var inverseConfirmedUtc: Long? = null

                    for (k in (i + 1) until candles.size) {
                        val ck = candles[k]
                        if (ck.high > maxPenetration) {
                            maxPenetration = minOf(gapHigh, ck.high)
                        }
                        if (ck.close > gapHigh && inverseConfirmedUtc == null) {
                            inverseConfirmedUtc = ck.timestampEpochSec
                        }
                    }

                    val fillPct = (((maxPenetration - gapLow) / gapSize) * 100.0).coerceIn(0.0, 100.0)
                    val isIfvg = inverseConfirmedUtc != null
                    val state = when {
                        isIfvg -> {
                            val ifvgInvalidated = candles.any { it.timestampEpochSec > inverseConfirmedUtc!! && it.close < gapLow }
                            if (ifvgInvalidated) ConfirmationState.INVALIDATED else ConfirmationState.CONFIRMED
                        }
                        fillPct >= 99.0 -> ConfirmationState.MITIGATED
                        fillPct > 0.0 -> ConfirmationState.DEVELOPING
                        else -> ConfirmationState.CONFIRMED
                    }

                    list.add(
                        FairValueGap(
                            id = "${if (isIfvg) "IFVG" else "FVG"}_BEAR_${c2.timestampEpochSec}",
                            direction = if (isIfvg) Bias.BULLISH else Bias.BEARISH,
                            candleIndex = i - 1,
                            timestampUtcSec = c2.timestampEpochSec,
                            confirmationTimeUtcSec = c3.timestampEpochSec,
                            low = gapLow,
                            high = gapHigh,
                            midpoint = midpoint,
                            gapSize = gapSize,
                            atrRatio = atrRatio,
                            fillPercent = fillPct,
                            state = state,
                            isInverseFvg = isIfvg,
                            ifvgConfirmedAtUtcSec = inverseConfirmedUtc,
                            invalidationLevel = if (isIfvg) gapLow else gapHigh,
                            ruleExplanation = if (isIfvg) {
                                "Bearish FVG [$gapLow..$gapHigh] failed via close above $gapHigh; flipped to bullish IFVG."
                            } else {
                                "3-candle bearish imbalance: C3.high ($gapLow) < C1.low ($gapHigh); CE=$midpoint."
                            }
                        )
                    )
                }
            }
        }
        return list
    }

    internal fun detectOrderAndInstitutionalBlocks(
        candles: List<Candle>,
        atrSeries: List<Double>,
        structureEvents: List<IctDetection>,
        displacements: List<IctDetection>,
        sweeps: List<LiquiditySweepEvent>
    ): List<OrderBlockZone> {
        val zones = mutableListOf<OrderBlockZone>()
        val usedIndices = HashSet<Int>()

        for (event in structureEvents) {
            val eventIdx = event.candleIndex
            val lookbackStart = (eventIdx - 12).coerceAtLeast(0)
            // Find the last opposite-colored origin candle prior to displacement/BOS
            val originIdx = (eventIdx - 1 downTo lookbackStart).firstOrNull { idx ->
                val c = candles[idx]
                if (event.direction == Bias.BULLISH) !c.isBullish else c.isBullish
            } ?: continue

            if (!usedIndices.add(originIdx)) continue
            val origin = candles[originIdx]
            val hasDisp = displacements.any { it.candleIndex in (originIdx + 1)..eventIdx && it.direction == event.direction }
            val hasBos = true
            val hasSweep = sweeps.any { it.candleIndex in (originIdx - 2)..(originIdx + 1) && it.direction == event.direction }

            val atr = (atrSeries.getOrNull(originIdx) ?: 0.0).coerceAtLeast(1e-9)
            val obRangeRatio = origin.range / atr
            val score = (35 +
                (if (hasDisp) 30 else 0) +
                (if (hasSweep) 25 else 0) +
                (if (obRangeRatio in 0.4..2.0) 10 else 0)).coerceIn(0, 100)

            val obLow = origin.low
            val obHigh = origin.high
            val meanThreshold = (obLow + obHigh) / 2.0

            // Check subsequent mitigation or invalidation (breaker)
            var mitigated = false
            var breakerIndex: Int? = null
            for (k in (eventIdx + 1) until candles.size) {
                val ck = candles[k]
                if (event.direction == Bias.BULLISH) {
                    if (ck.low <= obHigh && ck.high >= obLow) mitigated = true
                    if (ck.close < obLow) {
                        breakerIndex = k
                        break
                    }
                } else {
                    if (ck.high >= obLow && ck.low <= obHigh) mitigated = true
                    if (ck.close > obHigh) {
                        breakerIndex = k
                        break
                    }
                }
            }

            if (breakerIndex != null) {
                // Failed OB becomes Breaker Block if it swept liquidity or Mitigation Block otherwise
                val kind = if (hasSweep) IctPatternCategory.BREAKER_BLOCK else IctPatternCategory.MITIGATION_BLOCK
                val flippedDir = if (event.direction == Bias.BULLISH) Bias.BEARISH else Bias.BULLISH
                val breakerConfTime = candles[breakerIndex].timestampEpochSec
                val breakerInvalidated = candles.drop(breakerIndex + 1).any { ck ->
                    if (flippedDir == Bias.BEARISH) ck.close > obHigh else ck.close < obLow
                }
                zones.add(
                    OrderBlockZone(
                        id = "${kind.name}_${origin.timestampEpochSec}",
                        kind = kind,
                        direction = flippedDir,
                        candleIndex = originIdx,
                        confirmationIndex = breakerIndex,
                        timestampUtcSec = origin.timestampEpochSec,
                        confirmationTimeUtcSec = breakerConfTime,
                        low = obLow,
                        high = obHigh,
                        meanThreshold = meanThreshold,
                        strengthScore = (score - 10).coerceAtLeast(25),
                        strengthBreakdown = "${kind.name.replace('_', ' ')}: prior ${event.direction} OB closed through at ${TimeUtils.formatUtc(breakerConfTime)}.",
                        state = if (breakerInvalidated) ConfirmationState.INVALIDATED else ConfirmationState.CONFIRMED,
                        invalidationLevel = if (flippedDir == Bias.BEARISH) obHigh else obLow,
                        hasDisplacement = hasDisp,
                        hasStructureBreak = hasBos
                    )
                )
            } else {
                zones.add(
                    OrderBlockZone(
                        id = "OB_${event.direction.name}_${origin.timestampEpochSec}",
                        kind = IctPatternCategory.ORDER_BLOCK,
                        direction = event.direction,
                        candleIndex = originIdx,
                        confirmationIndex = eventIdx,
                        timestampUtcSec = origin.timestampEpochSec,
                        confirmationTimeUtcSec = event.confirmationTimeUtcSec ?: origin.timestampEpochSec,
                        low = obLow,
                        high = obHigh,
                        meanThreshold = meanThreshold,
                        strengthScore = score,
                        strengthBreakdown = "Origin candle before ${event.label}: BOS(+35), Disp=${if (hasDisp) "+30" else "0"}, Sweep=${if (hasSweep) "+25" else "0"}, Size=${if (obRangeRatio in 0.4..2.0) "+10" else "0"}.",
                        state = if (mitigated) ConfirmationState.MITIGATED else ConfirmationState.CONFIRMED,
                        invalidationLevel = if (event.direction == Bias.BULLISH) obLow else obHigh,
                        hasDisplacement = hasDisp,
                        hasStructureBreak = hasBos
                    )
                )
            }
        }

        // Rejection Blocks: prominent wicks (>= 55% of candle range) rejecting sweep extremes
        for (sw in sweeps) {
            val c = candles[sw.candleIndex]
            if (c.range <= 0.0) continue
            val wickSize = if (sw.direction == Bias.BULLISH) (c.bodyLow - c.low) else (c.high - c.bodyHigh)
            if (wickSize / c.range >= 0.45) {
                val rbLow = if (sw.direction == Bias.BULLISH) c.low else c.bodyHigh
                val rbHigh = if (sw.direction == Bias.BULLISH) c.bodyLow else c.high
                val invalidated = candles.drop(sw.candleIndex + 1).any { ck ->
                    if (sw.direction == Bias.BULLISH) ck.close < rbLow else ck.close > rbHigh
                }
                zones.add(
                    OrderBlockZone(
                        id = "RB_${sw.direction.name}_${c.timestampEpochSec}",
                        kind = IctPatternCategory.REJECTION_BLOCK,
                        direction = sw.direction,
                        candleIndex = sw.candleIndex,
                        confirmationIndex = sw.candleIndex,
                        timestampUtcSec = c.timestampEpochSec,
                        confirmationTimeUtcSec = c.timestampEpochSec,
                        low = rbLow,
                        high = rbHigh,
                        meanThreshold = (rbLow + rbHigh) / 2.0,
                        strengthScore = 70,
                        strengthBreakdown = "Rejection wick >=45% of candle range following ${sw.sweptLevelLabel} sweep.",
                        state = if (invalidated) ConfirmationState.INVALIDATED else ConfirmationState.CONFIRMED,
                        invalidationLevel = if (sw.direction == Bias.BULLISH) rbLow else rbHigh,
                        hasDisplacement = false,
                        hasStructureBreak = false
                    )
                )
            }
        }
        return zones.sortedBy { it.candleIndex }
    }

    internal fun computeDealingRange(
        swings: List<SwingPoint>,
        latestClose: Double
    ): DealingRange? {
        val lastHigh = swings.lastOrNull { it.isHigh } ?: return null
        val lastLow = swings.lastOrNull { !it.isHigh } ?: return null
        val high = lastHigh.price
        val low = lastLow.price
        if (high <= low) return null

        val span = high - low
        val eq = low + span * 0.5
        val pct = ((latestClose - low) / span).coerceIn(-0.5, 1.5) * 100.0
        val zone = when {
            latestClose > eq * 1.0005 -> "PREMIUM"
            latestClose < eq * 0.9995 -> "DISCOUNT"
            else -> "EQUILIBRIUM"
        }

        // Optimal Trade Entry (0.618 - 0.786 retracement)
        val bullishImpulse = lastHigh.index > lastLow.index
        val oteLow = if (bullishImpulse) high - span * 0.786 else low + span * 0.618
        val oteHigh = if (bullishImpulse) high - span * 0.618 else low + span * 0.786
        val valid = latestClose in low..high

        return DealingRange(
            lowPrice = low,
            highPrice = high,
            equilibrium = eq,
            oteLow = oteLow,
            oteHigh = oteHigh,
            currentPriceZone = zone,
            currentPositionPct = pct,
            anchorLowTimeUtcSec = lastLow.timestampUtcSec,
            anchorHighTimeUtcSec = lastHigh.timestampUtcSec,
            anchorExplanation = "Anchored between confirmed external swing low (${TimeUtils.formatUtc(lastLow.timestampUtcSec)} @ $low) and swing high (${TimeUtils.formatUtc(lastHigh.timestampUtcSec)} @ $high).",
            isValid = valid,
            invalidationNote = if (valid) {
                "Range remains valid while price respects [$low .. $high]."
            } else {
                "Current price ($latestClose) breached range boundary; awaiting new confirmed swing anchor."
            }
        )
    }
}
