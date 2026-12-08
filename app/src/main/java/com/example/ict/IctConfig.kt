package com.example.ict

import com.example.core.Timeframe

/**
 * Configurable rules for deterministic ICT pattern detection and session windows.
 */
data class IctConfig(
    val swingSensitivity: Int = 2,                  // Pivot bars left/right (1..5)
    val minDisplacementAtrMultiple: Double = 1.35,  // Minimum body range vs ATR(14)
    val atrPeriod: Int = 14,
    val equalLevelTolerancePct: Double = 0.0015,    // 0.15% tolerance for EQH / EQL
    val minFvgSizeAtrRatio: Double = 0.15,          // Minimum gap vs ATR(14)
    val structureLookbackCandles: Int = 250,
    val requireBodyCloseForBos: Boolean = true,
    val requireSweepRejectionClose: Boolean = true,
    val useInternalStructure: Boolean = true,
    val displayTimeZoneId: String = "America/New_York",
    val asiaStartHourLocal: Int = 20,               // 20:00 NYT
    val asiaEndHourLocal: Int = 0,                  // 00:00 NYT
    val londonStartHourLocal: Int = 2,              // 02:00 NYT
    val londonEndHourLocal: Int = 5,                // 05:00 NYT
    val nyStartHourLocal: Int = 7,                  // 07:00 NYT
    val nyEndHourLocal: Int = 10,                   // 10:00 NYT
    val londonOpenKillzoneEnabled: Boolean = true,
    val nyOpenKillzoneEnabled: Boolean = true,
    val htfTimeframe: Timeframe = Timeframe.H4,
    val mtfTimeframe: Timeframe = Timeframe.H1,
    val ltfTimeframe: Timeframe = Timeframe.M15,
    val minRiskReward: Double = 2.0,
    val maxDataStaleSeconds: Long = 900L            // 15 minutes
)

enum class StrategyMode(val label: String, val description: String) {
    ICT_SWEEP_MSS("Liquidity Sweep + MSS", "Requires confirmed BSL/SSL sweep followed by displacement MSS and FVG/OB entry."),
    ICT_OB_CONTINUATION("HTF OB + FVG Continuation", "Follows HTF trend bias into unmitigated discount/premium Order Block + FVG."),
    ICT_IFVG_REVERSAL("Inverse FVG Reversal", "Detects failed FVG flipped to IFVG after sweep of session/daily liquidity.")
}
