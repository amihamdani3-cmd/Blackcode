package com.example.risk

import com.example.core.Product
import kotlin.math.abs
import kotlin.math.floor

data class RiskInput(
    val accountBalance: Double,
    val currency: String = "USD",
    val riskPercentage: Double,
    val entryPrice: Double,
    val stopLossPrice: Double,
    val takeProfitPrice: Double?,
    val leverage: Double,
    val takerFeeRate: Double = 0.0005, // 0.05%
    val slippageRate: Double = 0.0002, // 0.02%
    val contractType: String = "perpetual_futures",
    val contractMultiplier: Double = 0.001,
    val quantityStep: Double = 1.0,
    val minOrderContracts: Double = 1.0
)

data class RiskCalculationResult(
    val isValid: Boolean,
    val validationError: String?,
    val riskBudgetAmount: Double,
    val effectiveEntryPrice: Double,
    val stopDistancePerUnit: Double,
    val rawContracts: Double,
    val positionContracts: Double,
    val baseAssetQuantity: Double,
    val notionalExposure: Double,
    val estimatedInitialMargin: Double,
    val estimatedFeesRoundTrip: Double,
    val stopLossGrossLoss: Double,
    val stopLossNetLoss: Double,
    val targetGrossProfit: Double?,
    val targetNetProfit: Double?,
    val rewardToRiskNet: Double?,
    val pnlPctOnMarginAtTarget: Double?,
    val pnlPctOnEquityAtTarget: Double?,
    val lossPctOnEquityAtStop: Double,
    val approximateLiquidationPrice: Double?,
    val warnings: List<String>
)

object RiskCalculator {

    fun fromProductDefaults(
        product: Product?,
        balance: Double,
        riskPct: Double,
        entry: Double,
        stopLoss: Double,
        takeProfit: Double?,
        leverage: Double,
        slippageRate: Double = 0.0002
    ): RiskInput {
        val contractMult = product?.contractValue ?: 0.001
        val maxLev = product?.maxLeverage ?: 50.0
        return RiskInput(
            accountBalance = balance,
            currency = product?.settlingAsset ?: "USD",
            riskPercentage = riskPct,
            entryPrice = entry,
            stopLossPrice = stopLoss,
            takeProfitPrice = takeProfit,
            leverage = leverage.coerceIn(1.0, maxLev),
            takerFeeRate = product?.takerFeePct ?: 0.0005,
            slippageRate = slippageRate,
            contractType = product?.contractType ?: "perpetual_futures",
            contractMultiplier = contractMult,
            quantityStep = 1.0,
            minOrderContracts = 1.0
        )
    }

    fun calculate(input: RiskInput): RiskCalculationResult {
        if (input.accountBalance <= 0.0 || input.entryPrice <= 0.0 || input.stopLossPrice <= 0.0) {
            return invalidResult("Account balance, entry price, and stop loss must be positive numbers.")
        }
        if (input.riskPercentage <= 0.0 || input.riskPercentage > 100.0) {
            return invalidResult("Risk percentage must be between 0% and 100%.")
        }
        if (input.leverage < 1.0) {
            return invalidResult("Leverage must be at least 1.0x.")
        }
        if (input.contractMultiplier <= 0.0) {
            return invalidResult("Contract multiplier must be positive.")
        }

        val isLong = input.entryPrice > input.stopLossPrice
        if (abs(input.entryPrice - input.stopLossPrice) < 1e-9) {
            return invalidResult("Entry price and stop-loss price cannot be equal.")
        }

        val warnings = mutableListOf<String>()
        if (input.riskPercentage > 2.0) {
            warnings.add("Risk per trade (${input.riskPercentage}%) exceeds standard 1%-2% institutional threshold.")
        }
        if (input.leverage > 20.0) {
            warnings.add("High leverage (${input.leverage}x) increases liquidation proximity; leverage does not improve expectancy.")
        }

        val effectiveEntry = if (isLong) {
            input.entryPrice * (1.0 + input.slippageRate)
        } else {
            input.entryPrice * (1.0 - input.slippageRate)
        }
        val effectiveStop = if (isLong) {
            input.stopLossPrice * (1.0 - input.slippageRate)
        } else {
            input.stopLossPrice * (1.0 + input.slippageRate)
        }

        val stopDistance = abs(effectiveEntry - effectiveStop)
        val riskBudget = input.accountBalance * (input.riskPercentage / 100.0)

        // Risk per 1 contract = stopDistance * contractMultiplier + roundTripFeePerContract
        val roundTripFeePerContract = (effectiveEntry + effectiveStop) * input.contractMultiplier * input.takerFeeRate
        val lossPerContract = (stopDistance * input.contractMultiplier) + roundTripFeePerContract
        val rawContracts = if (lossPerContract > 0.0) riskBudget / lossPerContract else 0.0

        val step = input.quantityStep.coerceAtLeast(1e-6)
        val flooredContracts = floor(rawContracts / step) * step
        val contracts = if (flooredContracts < input.minOrderContracts) 0.0 else flooredContracts

        if (contracts <= 0.0) {
            warnings.add("Calculated size ($rawContracts) is below minimum order size (${input.minOrderContracts} contracts) for current risk budget.")
        }

        val baseQty = contracts * input.contractMultiplier
        val notional = baseQty * effectiveEntry
        val marginEstimate = notional / input.leverage

        if (marginEstimate > input.accountBalance) {
            warnings.add("Estimated initial margin (${"%.2f".format(marginEstimate)}) exceeds available account balance (${"%.2f".format(input.accountBalance)}).")
        }

        val stopGrossLoss = contracts * input.contractMultiplier * stopDistance
        val feesAtStop = contracts * roundTripFeePerContract
        val stopNetLoss = stopGrossLoss + feesAtStop

        var targetGross: Double? = null
        var targetNet: Double? = null
        var rrNet: Double? = null
        var pnlMarginPct: Double? = null
        var pnlEquityPct: Double? = null

        val tp = input.takeProfitPrice
        if (tp != null && tp > 0.0) {
            val favorable = if (isLong) tp > effectiveEntry else tp < effectiveEntry
            if (!favorable) {
                warnings.add("Take profit ($tp) is on the wrong side of entry (${input.entryPrice}).")
            } else {
                val tpDist = abs(tp - effectiveEntry)
                targetGross = contracts * input.contractMultiplier * tpDist
                val feesAtTp = contracts * (effectiveEntry + tp) * input.contractMultiplier * input.takerFeeRate
                targetNet = targetGross - feesAtTp
                rrNet = if (stopNetLoss > 0.0) targetNet / stopNetLoss else null
                pnlMarginPct = if (marginEstimate > 0.0) (targetNet / marginEstimate) * 100.0 else null
                pnlEquityPct = (targetNet / input.accountBalance) * 100.0
            }
        }

        // Approximate isolated liquidation price (ignoring tiered maintenance margin schedules)
        val maintMarginBuffer = 0.005 // 0.5% approx maintenance buffer
        val liqDistanceFactor = ((1.0 / input.leverage) - maintMarginBuffer).coerceAtLeast(0.001)
        val approxLiq = if (input.contractType.contains("spot", ignoreCase = true)) {
            null
        } else if (isLong) {
            effectiveEntry * (1.0 - liqDistanceFactor)
        } else {
            effectiveEntry * (1.0 + liqDistanceFactor)
        }

        if (approxLiq != null) {
            val slBeyondLiq = if (isLong) input.stopLossPrice <= approxLiq else input.stopLossPrice >= approxLiq
            if (slBeyondLiq) {
                warnings.add("Stop loss ($effectiveStop) lies beyond approximate liquidation price ($approxLiq); reduce leverage or widen margin.")
            }
        }

        val lossEquityPct = (stopNetLoss / input.accountBalance) * 100.0

        return RiskCalculationResult(
            isValid = true,
            validationError = null,
            riskBudgetAmount = riskBudget,
            effectiveEntryPrice = effectiveEntry,
            stopDistancePerUnit = stopDistance,
            rawContracts = rawContracts,
            positionContracts = contracts,
            baseAssetQuantity = baseQty,
            notionalExposure = notional,
            estimatedInitialMargin = marginEstimate,
            estimatedFeesRoundTrip = feesAtStop,
            stopLossGrossLoss = stopGrossLoss,
            stopLossNetLoss = stopNetLoss,
            targetGrossProfit = targetGross,
            targetNetProfit = targetNet,
            rewardToRiskNet = rrNet,
            pnlPctOnMarginAtTarget = pnlMarginPct,
            pnlPctOnEquityAtTarget = pnlEquityPct,
            lossPctOnEquityAtStop = lossEquityPct,
            approximateLiquidationPrice = approxLiq,
            warnings = warnings
        )
    }

    private fun invalidResult(error: String) = RiskCalculationResult(
        isValid = false,
        validationError = error,
        riskBudgetAmount = 0.0,
        effectiveEntryPrice = 0.0,
        stopDistancePerUnit = 0.0,
        rawContracts = 0.0,
        positionContracts = 0.0,
        baseAssetQuantity = 0.0,
        notionalExposure = 0.0,
        estimatedInitialMargin = 0.0,
        estimatedFeesRoundTrip = 0.0,
        stopLossGrossLoss = 0.0,
        stopLossNetLoss = 0.0,
        targetGrossProfit = null,
        targetNetProfit = null,
        rewardToRiskNet = null,
        pnlPctOnMarginAtTarget = null,
        pnlPctOnEquityAtTarget = null,
        lossPctOnEquityAtStop = 0.0,
        approximateLiquidationPrice = null,
        warnings = emptyList()
    )
}
