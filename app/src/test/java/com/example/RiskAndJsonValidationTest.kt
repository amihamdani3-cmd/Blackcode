package com.example

import com.example.gemini.GeminiResponseValidator
import com.example.gemini.GeminiValidationResult
import com.example.risk.RiskCalculator
import com.example.risk.RiskInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RiskAndJsonValidationTest {

    @Test
    fun `risk calculator computes contracts margin notional fees and liquidation accurately`() {
        val input = RiskInput(
            accountBalance = 10_000.0,
            currency = "USD",
            riskPercentage = 1.0,       // $100 risk budget
            entryPrice = 50_000.0,
            stopLossPrice = 49_000.0,   // $1,000 stop distance
            takeProfitPrice = 53_000.0, // $3,000 target distance (3R gross)
            leverage = 10.0,
            takerFeeRate = 0.0005,
            slippageRate = 0.0,
            contractMultiplier = 0.001, // 1 contract = 0.001 BTC -> $1 per $1000 move
            quantityStep = 1.0,
            minOrderContracts = 1.0
        )

        val res = RiskCalculator.calculate(input)

        assertTrue(res.isValid)
        assertEquals(100.0, res.riskBudgetAmount, 1e-6)
        assertTrue(res.positionContracts in 90.0..100.0)
        assertTrue(res.notionalExposure > 0.0)
        assertEquals(res.notionalExposure / 10.0, res.estimatedInitialMargin, 1e-4)
        assertTrue(res.stopLossNetLoss <= 100.0 + 1.0)
        assertNotNull(res.targetNetProfit)
        assertTrue(res.targetNetProfit!! > 200.0)
        assertNotNull(res.approximateLiquidationPrice)
        assertTrue(res.approximateLiquidationPrice!! < input.entryPrice)
    }

    @Test
    fun `risk calculator rejects invalid zero or equal entry stop`() {
        val invalid = RiskCalculator.calculate(
            RiskInput(
                accountBalance = 10_000.0,
                riskPercentage = 1.0,
                entryPrice = 50_000.0,
                stopLossPrice = 50_000.0,
                takeProfitPrice = 52_000.0,
                leverage = 5.0
            )
        )
        assertFalse(invalid.isValid)
        assertNotNull(invalid.validationError)
    }

    @Test
    fun `gemini validator rejects BUY signal missing stop loss or evidence`() {
        val malformedJson = """
            {
              "symbol": "BTCUSD",
              "time": "2026-12-06T12:00:00Z",
              "bias": "BULLISH",
              "decision": "BUY",
              "setup_type": "LIQUIDITY_SWEEP_MSS",
              "setup_status": "CONFIRMED",
              "evidence": [],
              "entry_zone": {"low": 90000.0, "high": 90200.0},
              "stop_loss": null,
              "targets": [91500.0],
              "invalidation": 89500.0,
              "risk_reward": 2.5,
              "confidence_explanation": "Test",
              "conflicting_evidence": [],
              "reasons_to_skip": [],
              "warnings": []
            }
        """.trimIndent()

        val result = GeminiResponseValidator.validate(malformedJson, "BTCUSD", setOf("FVG_BULL_1"))
        assertTrue(result is GeminiValidationResult.Invalid)
    }

    @Test
    fun `gemini validator accepts valid NO_TRADE JSON with null trade levels`() {
        val validNoTrade = """
            {
              "symbol": "BTCUSD",
              "time": "2026-12-06T12:00:00Z",
              "bias": "NEUTRAL",
              "decision": "NO_TRADE",
              "setup_type": "NONE",
              "setup_status": "NO_CLEAR_SETUP",
              "evidence": ["MSS_EXT_15m_1700000000"],
              "entry_zone": {"low": null, "high": null},
              "stop_loss": null,
              "targets": [],
              "invalidation": null,
              "risk_reward": null,
              "confidence_explanation": "HTF and LTF conflict.",
              "conflicting_evidence": ["HTF bearish vs LTF bullish"],
              "reasons_to_skip": ["No MTF alignment"],
              "warnings": [],
              "htf_bias_explanation": "4H external structure remains bearish.",
              "market_structure_explanation": "15m printed counter-trend CHOCH.",
              "liquidity_explanation": "PDH remains unswept.",
              "potential_setup_explanation": "Wait for alignment.",
              "confirmation_requirements": "Require 1H MSS.",
              "entry_conditions": "None active.",
              "stop_loss_logic": "Null while NO_TRADE.",
              "target_logic": "Null while NO_TRADE.",
              "invalidation_explanation": "N/A",
              "reasons_not_to_trade_explanation": "Conflicting timeframes.",
              "uncertainty_explanation": "Choppy range.",
              "alternative_scenarios": "Break above PDH invalidates bearish view."
            }
        """.trimIndent()

        val result = GeminiResponseValidator.validate(
            validNoTrade,
            "BTCUSD",
            setOf("MSS_EXT_15m_1700000000")
        )
        assertTrue(result is GeminiValidationResult.Valid)
        val valid = (result as GeminiValidationResult.Valid).analysis
        assertEquals("NO_TRADE", valid.decision)
        assertEquals(null, valid.stopLoss)
    }
}
