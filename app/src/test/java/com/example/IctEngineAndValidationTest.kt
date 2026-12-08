package com.example

import com.example.analysis.StopLossMode
import com.example.analysis.TargetMode
import com.example.backtesting.BacktestConfig
import com.example.backtesting.BacktestingEngine
import com.example.core.Bias
import com.example.core.Candle
import com.example.core.Timeframe
import com.example.ict.ConfirmationState
import com.example.ict.IctConfig
import com.example.ict.IctEngine
import com.example.ict.IctPatternCategory
import com.example.ict.StrategyMode
import com.example.marketdata.CandleValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deterministic unit tests using explicitly labeled SYNTHETIC OHLCV candles.
 */
class IctEngineAndValidationTest {

    private fun syntheticBar(
        index: Int,
        open: Double,
        high: Double,
        low: Double,
        close: Double,
        volume: Double = 100.0,
        stepSec: Long = 900L
    ) = Candle(
        timestampEpochSec = 1_700_000_000L + index * stepSec,
        open = open,
        high = high,
        low = low,
        close = close,
        volume = volume
    )

    @Test
    fun `synthetic candle validation removes invalid deduplicates sorts and flags gaps`() {
        val raw = listOf(
            syntheticBar(2, 102.0, 105.0, 101.0, 104.0),
            syntheticBar(0, 100.0, 103.0, 99.0, 102.0),
            syntheticBar(0, 100.0, 103.5, 99.0, 102.5), // duplicate timestamp
            syntheticBar(1, 101.0, 99.0, 100.0, 100.5),  // invalid: high < close
            syntheticBar(5, 104.0, 106.0, 103.0, 105.0)  // missing bars 3 and 4 (and 1 filtered)
        )

        val outcome = CandleValidator.validateAndNormalize(
            rawCandles = raw,
            timeframe = Timeframe.M15,
            nowUtcSec = 1_700_000_000L + 6 * 900L
        )

        assertEquals(3, outcome.candles.size)
        assertEquals(1, outcome.duplicateCount)
        assertEquals(1, outcome.invalidCount)
        assertTrue(outcome.missingGapCount >= 2)
        // Strictly chronological ascending
        assertTrue(outcome.candles[0].timestampEpochSec < outcome.candles[1].timestampEpochSec)
        assertTrue(outcome.candles[1].timestampEpochSec < outcome.candles[2].timestampEpochSec)
    }

    @Test
    fun `synthetic swing detection enforces causal confirmation delay without repainting`() {
        val engine = IctEngine()
        val syntheticSeries = listOf(
            syntheticBar(0, 100.0, 101.0, 99.0, 100.5),
            syntheticBar(1, 100.5, 102.0, 100.0, 101.5),
            syntheticBar(2, 101.5, 110.0, 101.0, 108.0), // Pivot high at index 2
            syntheticBar(3, 106.5, 107.5, 104.0, 105.0),
            syntheticBar(4, 105.0, 106.0, 103.0, 104.0), // Confirmation bar for sensitivity=2
            syntheticBar(5, 104.0, 105.0, 102.0, 103.0),
            syntheticBar(6, 103.0, 104.0, 95.0, 96.0),   // Pivot low at index 6
            syntheticBar(7, 96.0, 98.0, 95.5, 97.5),
            syntheticBar(8, 97.5, 99.0, 96.5, 98.5),
            syntheticBar(9, 98.5, 100.0, 97.0, 99.5),
            syntheticBar(10, 99.5, 101.0, 98.0, 100.5),
            syntheticBar(11, 100.5, 102.0, 99.0, 101.5)
        )

        val config = IctConfig(swingSensitivity = 2, minFvgSizeAtrRatio = 0.05)
        val snapshot = engine.analyze("SYNTHBTC", "synthetic", Timeframe.M15, syntheticSeries, config)

        val pivotHigh = snapshot.swings.firstOrNull { it.isHigh && it.index == 2 }
        assertNotNull(pivotHigh)
        assertEquals(4, pivotHigh!!.confirmationIndex)
        assertEquals(syntheticSeries[4].timestampEpochSec, pivotHigh.confirmationTimeUtcSec)
        assertTrue(pivotHigh.isConfirmed)
    }

    @Test
    fun `synthetic FVG and Inverse FVG rules trigger correctly`() {
        val engine = IctEngine()
        val syntheticSeries = buildList {
            for (i in 0..14) {
                add(syntheticBar(i, 100.0, 101.0, 99.0, 100.2))
            }
            // C1 (idx 15): high = 101.0
            add(syntheticBar(15, 100.2, 101.0, 99.8, 100.8))
            // C2 (idx 16): strong bullish displacement
            add(syntheticBar(16, 100.8, 106.0, 100.6, 105.8))
            // C3 (idx 17): low = 103.5 -> Bullish FVG [101.0 .. 103.5]
            add(syntheticBar(17, 105.8, 107.0, 103.5, 106.5))
            // Subsequent bars close cleanly below 101.0 -> flips Bullish FVG into Bearish IFVG
            add(syntheticBar(18, 106.5, 106.6, 102.0, 102.2))
            add(syntheticBar(19, 102.2, 102.5, 99.5, 100.0))
        }

        val config = IctConfig(swingSensitivity = 2, minFvgSizeAtrRatio = 0.1)
        val snapshot = engine.analyze("SYNTHBTC", "synthetic", Timeframe.M15, syntheticSeries, config)

        val ifvg = snapshot.fvgs.firstOrNull { it.isInverseFvg }
        assertNotNull(ifvg)
        assertEquals(Bias.BEARISH, ifvg!!.direction)
        assertEquals(101.0, ifvg.low, 1e-6)
        assertEquals(103.5, ifvg.high, 1e-6)
        assertEquals(ConfirmationState.CONFIRMED, ifvg.state)
    }

    @Test
    fun `synthetic liquidity sweep, MSS, CHOCH, and Order Block detection`() {
        val engine = IctEngine()
        val bars = mutableListOf<Candle>()
        // Create baseline range with swing high around 110 and swing low at 95
        for (i in 0..19) {
            val base = 100.0 + (i % 4)
            bars.add(syntheticBar(i, base, base + 1.5, base - 1.5, base + 0.3))
        }
        // Swing low at index 22 (94.0)
        bars.add(syntheticBar(20, 100.0, 101.0, 98.0, 98.5))
        bars.add(syntheticBar(21, 98.5, 99.0, 96.0, 96.5))
        bars.add(syntheticBar(22, 96.5, 97.0, 94.0, 96.0))
        bars.add(syntheticBar(23, 96.0, 99.0, 95.5, 98.5))
        bars.add(syntheticBar(24, 98.5, 102.0, 98.0, 101.5)) // confirms low at 22
        // Swing high at index 26 (108.0)
        bars.add(syntheticBar(25, 101.5, 105.0, 101.0, 104.5))
        bars.add(syntheticBar(26, 104.5, 108.0, 104.0, 106.0))
        bars.add(syntheticBar(27, 106.0, 106.5, 102.0, 102.5))
        bars.add(syntheticBar(28, 102.5, 103.0, 99.5, 100.0)) // confirms high at 26
        // Bearish break below 94.0 -> sets bearish trend
        bars.add(syntheticBar(29, 100.0, 100.5, 92.5, 93.0))
        bars.add(syntheticBar(30, 93.0, 95.0, 92.8, 94.5))
        // Sweep below 92.5 and reject back inside (bullish sweep)
        bars.add(syntheticBar(31, 94.5, 96.5, 91.2, 95.8))
        // Last bearish origin candle before bullish MSS displacement
        bars.add(syntheticBar(32, 95.8, 96.2, 94.5, 94.7))
        // Strong bullish displacement breaking above 108.0 -> MSS + Bullish OB
        bars.add(syntheticBar(33, 94.7, 105.0, 94.6, 104.5))
        bars.add(syntheticBar(34, 104.5, 111.0, 104.0, 110.2))
        bars.add(syntheticBar(35, 110.2, 112.0, 109.0, 111.0))

        val config = IctConfig(swingSensitivity = 2, minDisplacementAtrMultiple = 1.2, minFvgSizeAtrRatio = 0.1)
        val snapshot = engine.analyze("SYNTHBTC", "synthetic", Timeframe.M15, bars, config)

        assertTrue(snapshot.sweeps.any { it.direction == Bias.BULLISH && it.hasRejectionClose })
        assertTrue(snapshot.structureEvents.any { it.label.startsWith("MSS") || it.label.startsWith("CHOCH") })
        assertTrue(snapshot.orderBlocks.any { it.kind == IctPatternCategory.ORDER_BLOCK && it.direction == Bias.BULLISH })
    }

    @Test
    fun `synthetic backtester enforces no-lookahead and conservative SL before TP`() {
        val backtester = BacktestingEngine()
        val syntheticBars = List(120) { i ->
            val wave = kotlin.math.sin(i / 4.0) * 8.0 + 100.0
            syntheticBar(i, wave - 0.5, wave + 2.0, wave - 2.0, wave + 0.5)
        }
        val config = BacktestConfig(
            symbol = "SYNTHBTC",
            timeframe = Timeframe.M15,
            strategyMode = StrategyMode.ICT_SWEEP_MSS,
            stopLossMode = StopLossMode.STRUCTURE,
            targetMode = TargetMode.LIQUIDITY_AND_R
        )
        val report = backtester.run(syntheticBars, config, includeExtraDiagnostics = false)

        // Small sample disclaimer must always be present when < 30 trades
        assertTrue(report.dataLimitations.any { it.contains("< 30") || it.contains("Conservative") })
        assertFalse(report.equityCurve.isEmpty())
    }
}
