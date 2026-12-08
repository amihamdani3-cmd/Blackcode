package com.example.marketdata

import com.example.core.Candle
import com.example.core.MarketDataBatch
import com.example.core.TimeUtils
import com.example.core.Timeframe
import kotlin.math.abs

data class ValidationOutcome(
    val candles: List<Candle>,
    val warnings: List<String>,
    val missingGapCount: Int,
    val duplicateCount: Int,
    val invalidCount: Int
)

object CandleValidator {

    /**
     * Validates, deduplicates, sorts ascending by UTC timestamp, and detects gaps.
     * Never fabricates missing candles.
     */
    fun validateAndNormalize(
        rawCandles: List<Candle>,
        timeframe: Timeframe,
        nowUtcSec: Long = TimeUtils.nowUtcSec(),
        maxStaleSeconds: Long = 900L
    ): ValidationOutcome {
        val warnings = mutableListOf<String>()
        var invalidCount = 0
        var outOfOrderDetected = false
        var prevRawTs = Long.MIN_VALUE

        val validMap = LinkedHashMap<Long, Candle>(rawCandles.size)
        var duplicateCount = 0

        for (c in rawCandles) {
            if (!isValidOhlcv(c)) {
                invalidCount++
                continue
            }
            if (c.timestampEpochSec < prevRawTs) {
                outOfOrderDetected = true
            }
            prevRawTs = c.timestampEpochSec
            if (validMap.containsKey(c.timestampEpochSec)) {
                duplicateCount++
            }
            validMap[c.timestampEpochSec] = c
        }

        val sorted = validMap.values.sortedBy { it.timestampEpochSec }
        if (sorted.isEmpty()) {
            warnings.add("No valid OHLCV candles returned.")
            return ValidationOutcome(emptyList(), warnings, 0, duplicateCount, invalidCount)
        }

        if (invalidCount > 0) {
            warnings.add("Filtered $invalidCount invalid OHLCV candle(s).")
        }
        if (duplicateCount > 0) {
            warnings.add("Deduplicated $duplicateCount overlapping candle record(s).")
        }
        if (outOfOrderDetected && rawCandles.size > 1) {
            // Note: Delta returns newest-first; sorting normalizes to ascending chronological order.
        }

        var gapCount = 0
        val step = timeframe.seconds
        for (i in 1 until sorted.size) {
            val delta = sorted[i].timestampEpochSec - sorted[i - 1].timestampEpochSec
            if (delta > step) {
                val missingBars = ((delta / step) - 1).toInt().coerceAtLeast(1)
                gapCount += missingBars
            }
        }
        if (gapCount > 0) {
            warnings.add("Detected $gapCount missing candle interval(s) in feed; missing bars are NOT fabricated.")
        }

        val latestTs = sorted.last().timestampEpochSec
        if (nowUtcSec - latestTs > maxOf(maxStaleSeconds, step * 3)) {
            warnings.add("Latest candle (${TimeUtils.formatUtc(latestTs)}) may be stale relative to current UTC time.")
        }

        return ValidationOutcome(
            candles = sorted,
            warnings = warnings,
            missingGapCount = gapCount,
            duplicateCount = duplicateCount,
            invalidCount = invalidCount
        )
    }

    fun isValidOhlcv(candle: Candle): Boolean {
        if (candle.timestampEpochSec <= 0L) return false
        if (!candle.open.isFinite() || !candle.high.isFinite() || !candle.low.isFinite() || !candle.close.isFinite()) {
            return false
        }
        if (candle.open <= 0.0 || candle.high <= 0.0 || candle.low <= 0.0 || candle.close <= 0.0) {
            return false
        }
        if (!candle.volume.isFinite() || candle.volume < 0.0) return false
        val maxOc = maxOf(candle.open, candle.close)
        val minOc = minOf(candle.open, candle.close)
        if (candle.high + 1e-9 < maxOc) return false
        if (candle.low - 1e-9 > minOc) return false
        if (candle.high < candle.low) return false
        return true
    }

    /**
     * Aggregates smaller-timeframe candles into a larger target timeframe cleanly without lookahead.
     */
    fun aggregateCandles(
        sourceCandles: List<Candle>,
        targetTimeframe: Timeframe
    ): List<Candle> {
        if (sourceCandles.isEmpty()) return emptyList()
        val bucketSec = targetTimeframe.seconds
        val sorted = sourceCandles.filter(::isValidOhlcv).sortedBy { it.timestampEpochSec }
        if (sorted.isEmpty()) return emptyList()

        val grouped = sorted.groupBy { (it.timestampEpochSec / bucketSec) * bucketSec }
        return grouped.entries
            .sortedBy { it.key }
            .map { (bucketStart, bars) ->
                Candle(
                    timestampEpochSec = bucketStart,
                    open = bars.first().open,
                    high = bars.maxOf { it.high },
                    low = bars.minOf { it.low },
                    close = bars.last().close,
                    volume = bars.sumOf { it.volume },
                    isClosed = bars.all { it.isClosed },
                    isAggregated = true
                )
            }
    }

    fun buildBatch(
        exchangeId: String,
        symbol: String,
        timeframe: Timeframe,
        rawCandles: List<Candle>,
        fetchedAtUtcSec: Long = TimeUtils.nowUtcSec(),
        isFromCache: Boolean = false
    ): MarketDataBatch {
        val outcome = validateAndNormalize(rawCandles, timeframe, fetchedAtUtcSec)
        return MarketDataBatch(
            exchangeId = exchangeId,
            symbol = symbol,
            timeframe = timeframe,
            candles = outcome.candles,
            fetchedAtUtcSec = fetchedAtUtcSec,
            validationWarnings = outcome.warnings,
            missingGapCount = outcome.missingGapCount,
            duplicateCount = outcome.duplicateCount,
            invalidCount = outcome.invalidCount,
            isFromCache = isFromCache
        )
    }

    /**
     * Computes Wilder / SMA Average True Range series aligned 1-to-1 with candles.
     */
    fun computeAtrSeries(candles: List<Candle>, period: Int = 14): List<Double> {
        if (candles.isEmpty()) return emptyList()
        val tr = DoubleArray(candles.size)
        for (i in candles.indices) {
            val c = candles[i]
            tr[i] = if (i == 0) {
                c.high - c.low
            } else {
                val prevClose = candles[i - 1].close
                maxOf(
                    c.high - c.low,
                    abs(c.high - prevClose),
                    abs(c.low - prevClose)
                )
            }
        }
        val atr = MutableList(candles.size) { 0.0 }
        var sum = 0.0
        for (i in candles.indices) {
            sum += tr[i]
            if (i < period) {
                atr[i] = sum / (i + 1)
            } else {
                atr[i] = ((atr[i - 1] * (period - 1)) + tr[i]) / period
            }
        }
        return atr
    }
}
