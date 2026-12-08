package com.example.ict

import com.example.core.Bias
import com.example.core.Timeframe

enum class ConfirmationState {
    CONFIRMED,
    DEVELOPING,
    UNCONFIRMED_CANDIDATE,
    MITIGATED,
    INVALIDATED
}

enum class StructureScope { EXTERNAL, INTERNAL }

enum class StructureLabel { HH, HL, LH, LL, BOS, MSS, CHOCH }

enum class IctPatternCategory {
    SWING,
    MARKET_STRUCTURE,
    DISPLACEMENT,
    LIQUIDITY_POOL,
    EQUAL_LEVELS,
    LIQUIDITY_SWEEP,
    FVG,
    IFVG,
    ORDER_BLOCK,
    BREAKER_BLOCK,
    MITIGATION_BLOCK,
    REJECTION_BLOCK,
    JUDAS_SWING,
    DAILY_WEEKLY_LEVEL,
    SESSION_LEVEL
}

data class IctDetection(
    val id: String,
    val category: IctPatternCategory,
    val label: String,
    val direction: Bias,
    val timeframe: Timeframe,
    val timestampUtcSec: Long,
    val confirmationTimeUtcSec: Long?,
    val candleIndex: Int,
    val confirmationIndex: Int?,
    val priceLow: Double,
    val priceHigh: Double,
    val midpoint: Double,
    val detectionRule: String,
    val confirmationState: ConfirmationState,
    val invalidationLevel: Double?,
    val dataSource: String,
    val confidenceExplanation: String,
    val structureScope: StructureScope = StructureScope.EXTERNAL,
    val fillPercent: Double = 0.0,
    val strengthScore: Int? = null
)

data class SwingPoint(
    val id: String,
    val index: Int,
    val confirmationIndex: Int,
    val timestampUtcSec: Long,
    val confirmationTimeUtcSec: Long,
    val price: Double,
    val isHigh: Boolean,
    val structureTag: StructureLabel?,
    val scope: StructureScope,
    val isConfirmed: Boolean
)

data class FairValueGap(
    val id: String,
    val direction: Bias,
    val candleIndex: Int,
    val timestampUtcSec: Long,
    val confirmationTimeUtcSec: Long,
    val low: Double,
    val high: Double,
    val midpoint: Double, // Consequent Encroachment (50%)
    val gapSize: Double,
    val atrRatio: Double,
    val fillPercent: Double,
    val state: ConfirmationState,
    val isInverseFvg: Boolean,
    val ifvgConfirmedAtUtcSec: Long?,
    val invalidationLevel: Double,
    val ruleExplanation: String
)

data class OrderBlockZone(
    val id: String,
    val kind: IctPatternCategory, // ORDER_BLOCK, BREAKER_BLOCK, MITIGATION_BLOCK, REJECTION_BLOCK
    val direction: Bias,
    val candleIndex: Int,
    val confirmationIndex: Int,
    val timestampUtcSec: Long,
    val confirmationTimeUtcSec: Long,
    val low: Double,
    val high: Double,
    val meanThreshold: Double,
    val strengthScore: Int,
    val strengthBreakdown: String,
    val state: ConfirmationState,
    val invalidationLevel: Double,
    val hasDisplacement: Boolean,
    val hasStructureBreak: Boolean
)

data class LiquiditySweepEvent(
    val id: String,
    val direction: Bias, // BULLISH sweep = swept SSL then reversed up; BEARISH sweep = swept BSL then reversed down
    val sweptLevelPrice: Double,
    val sweptLevelLabel: String,
    val sweepExtremePrice: Double,
    val candleIndex: Int,
    val timestampUtcSec: Long,
    val confirmationTimeUtcSec: Long?,
    val hasRejectionClose: Boolean,
    val state: ConfirmationState,
    val invalidationLevel: Double,
    val ruleExplanation: String
)

data class DealingRange(
    val lowPrice: Double,
    val highPrice: Double,
    val equilibrium: Double,
    val oteLow: Double,   // 0.618 retracement for bullish discount or bearish premium
    val oteHigh: Double,  // 0.786 retracement
    val currentPriceZone: String, // PREMIUM, DISCOUNT, EQUILIBRIUM
    val currentPositionPct: Double, // 0% = low, 100% = high
    val anchorLowTimeUtcSec: Long,
    val anchorHighTimeUtcSec: Long,
    val anchorExplanation: String,
    val isValid: Boolean,
    val invalidationNote: String
)

data class SessionRangeInfo(
    val sessionName: String,
    val timeZoneId: String,
    val isDstActive: Boolean,
    val startUtcSec: Long,
    val endUtcSec: Long,
    val high: Double?,
    val low: Double?,
    val midnightOpen: Double?,
    val isCurrentlyActive: Boolean,
    val judasSwingNote: String?
)

data class IctAnalysisSnapshot(
    val symbol: String,
    val exchangeId: String,
    val timeframe: Timeframe,
    val asOfUtcSec: Long,
    val latestClose: Double,
    val latestAtr: Double,
    val externalBias: Bias,
    val internalBias: Bias,
    val swings: List<SwingPoint>,
    val structureEvents: List<IctDetection>,
    val displacements: List<IctDetection>,
    val liquidityPools: List<IctDetection>,
    val sweeps: List<LiquiditySweepEvent>,
    val fvgs: List<FairValueGap>,
    val orderBlocks: List<OrderBlockZone>,
    val dealingRange: DealingRange?,
    val dailyWeeklyLevels: List<IctDetection>,
    val sessionRanges: List<SessionRangeInfo>,
    val allDetections: List<IctDetection>,
    val warnings: List<String>
)
