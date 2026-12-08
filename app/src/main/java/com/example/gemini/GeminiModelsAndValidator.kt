package com.example.gemini

import org.json.JSONArray
import org.json.JSONObject

data class EntryZoneJson(
    val low: Double?,
    val high: Double?
)

data class StructuredGeminiAnalysis(
    val symbol: String,
    val time: String,
    val bias: String,
    val decision: String,
    val setupType: String,
    val setupStatus: String,
    val evidence: List<String>,
    val entryZone: EntryZoneJson,
    val stopLoss: Double?,
    val targets: List<Double>,
    val invalidation: Double?,
    val riskReward: Double?,
    val confidenceExplanation: String,
    val conflictingEvidence: List<String>,
    val reasonsToSkip: List<String>,
    val warnings: List<String>,
    val htfBiasExplanation: String,
    val marketStructureExplanation: String,
    val liquidityExplanation: String,
    val potentialSetupExplanation: String,
    val confirmationRequirements: String,
    val entryConditions: String,
    val stopLossLogic: String,
    val targetLogic: String,
    val invalidationExplanation: String,
    val reasonsNotToTradeExplanation: String,
    val uncertaintyExplanation: String,
    val alternativeScenarios: String,
    val rawJson: String
)

sealed class GeminiValidationResult {
    data class Valid(val analysis: StructuredGeminiAnalysis) : GeminiValidationResult()
    data class Invalid(val errorReason: String, val rawJson: String) : GeminiValidationResult()
}

object GeminiResponseValidator {

    private val allowedBias = setOf("BULLISH", "BEARISH", "NEUTRAL")
    private val allowedDecision = setOf("BUY", "SELL", "NO_TRADE")
    private val allowedStatus = setOf("FORMING", "CONFIRMED", "INVALIDATED", "NO_CLEAR_SETUP")

    fun validate(
        rawJson: String,
        expectedSymbol: String,
        knownDetectionIds: Set<String>
    ): GeminiValidationResult {
        if (rawJson.isBlank()) {
            return GeminiValidationResult.Invalid("Gemini returned an empty response.", rawJson)
        }
        val json = runCatching { JSONObject(rawJson) }.getOrElse {
            return GeminiValidationResult.Invalid("Malformed JSON from Gemini: ${it.message}", rawJson)
        }

        val symbol = json.optString("symbol", "")
        val time = json.optString("time", "")
        val bias = json.optString("bias", "").uppercase()
        val decision = json.optString("decision", "").uppercase()
        val setupType = json.optString("setup_type", "")
        val setupStatus = json.optString("setup_status", "").uppercase()

        if (symbol.isBlank() || time.isBlank()) {
            return GeminiValidationResult.Invalid("Missing required symbol or UTC timestamp in AI schema.", rawJson)
        }
        if (!symbol.equals(expectedSymbol, ignoreCase = true)) {
            return GeminiValidationResult.Invalid("AI response symbol '$symbol' does not match requested '$expectedSymbol'.", rawJson)
        }
        if (bias !in allowedBias) {
            return GeminiValidationResult.Invalid("Invalid bias enum '$bias'.", rawJson)
        }
        if (decision !in allowedDecision) {
            return GeminiValidationResult.Invalid("Invalid decision enum '$decision'.", rawJson)
        }
        if (setupStatus !in allowedStatus) {
            return GeminiValidationResult.Invalid("Invalid setup_status enum '$setupStatus'.", rawJson)
        }

        val evidence = json.optJSONArray("evidence").toStringList()
        val entryObj = json.optJSONObject("entry_zone")
        val entryLow = entryObj?.optNullableDouble("low")
        val entryHigh = entryObj?.optNullableDouble("high")
        val stopLoss = json.optNullableDouble("stop_loss")
        val targets = json.optJSONArray("targets").toDoubleList()
        val invalidation = json.optNullableDouble("invalidation")
        val riskReward = json.optNullableDouble("risk_reward")

        val confidenceExplanation = json.optString("confidence_explanation", "")
        val conflictingEvidence = json.optJSONArray("conflicting_evidence").toStringList()
        val reasonsToSkip = json.optJSONArray("reasons_to_skip").toStringList()
        val warnings = json.optJSONArray("warnings").toStringList().toMutableList()

        // Anti-hallucination guard: trade setups MUST carry concrete evidence, entry zone, and stop loss
        if (decision == "BUY" || decision == "SELL") {
            if (evidence.isEmpty()) {
                return GeminiValidationResult.Invalid("AI returned $decision without citing deterministic evidence.", rawJson)
            }
            if (entryLow == null || entryHigh == null || stopLoss == null) {
                return GeminiValidationResult.Invalid("AI returned $decision with missing/null entry_zone or stop_loss.", rawJson)
            }
            if (entryLow > entryHigh) {
                return GeminiValidationResult.Invalid("Invalid entry_zone: low ($entryLow) > high ($entryHigh).", rawJson)
            }
        }

        // Verify whether cited detection IDs match supplied deterministic detections
        if (knownDetectionIds.isNotEmpty() && evidence.isNotEmpty()) {
            val unverified = evidence.filter { ev ->
                val token = ev.substringBefore(" ").trim()
                token.contains("_") && knownDetectionIds.none { id -> ev.contains(id) }
            }
            if (unverified.isNotEmpty()) {
                warnings.add("Unmatched citation check flagged: ${unverified.joinToString(", ")}")
            }
        }

        val analysis = StructuredGeminiAnalysis(
            symbol = symbol,
            time = time,
            bias = bias,
            decision = decision,
            setupType = setupType.ifBlank { "NONE" },
            setupStatus = setupStatus,
            evidence = evidence,
            entryZone = EntryZoneJson(entryLow, entryHigh),
            stopLoss = stopLoss,
            targets = targets,
            invalidation = invalidation,
            riskReward = riskReward,
            confidenceExplanation = confidenceExplanation,
            conflictingEvidence = conflictingEvidence,
            reasonsToSkip = reasonsToSkip,
            warnings = warnings,
            htfBiasExplanation = json.optString("htf_bias_explanation", ""),
            marketStructureExplanation = json.optString("market_structure_explanation", ""),
            liquidityExplanation = json.optString("liquidity_explanation", ""),
            potentialSetupExplanation = json.optString("potential_setup_explanation", ""),
            confirmationRequirements = json.optString("confirmation_requirements", ""),
            entryConditions = json.optString("entry_conditions", ""),
            stopLossLogic = json.optString("stop_loss_logic", ""),
            targetLogic = json.optString("target_logic", ""),
            invalidationExplanation = json.optString("invalidation_explanation", ""),
            reasonsNotToTradeExplanation = json.optString("reasons_not_to_trade_explanation", ""),
            uncertaintyExplanation = json.optString("uncertainty_explanation", ""),
            alternativeScenarios = json.optString("alternative_scenarios", ""),
            rawJson = rawJson
        )
        return GeminiValidationResult.Valid(analysis)
    }

    private fun JSONObject.optNullableDouble(key: String): Double? {
        if (!has(key) || isNull(key)) return null
        val d = optDouble(key, Double.NaN)
        return if (d.isFinite()) d else null
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return (0 until length()).mapNotNull { idx ->
            optString(idx).takeIf { it.isNotBlank() && it != "null" }
        }
    }

    private fun JSONArray?.toDoubleList(): List<Double> {
        if (this == null) return emptyList()
        return (0 until length()).mapNotNull { idx ->
            if (isNull(idx)) null else optDouble(idx, Double.NaN).takeIf { it.isFinite() }
        }
    }
}
