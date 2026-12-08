package com.example.gemini

import android.util.Log
import com.example.analysis.DecisionEngineReport
import com.example.analysis.MultiTimeframeReport
import com.example.core.Candle
import com.example.core.TimeUtils
import com.example.ict.IctAnalysisSnapshot
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "GeminiAnalysisService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

object GeminiPayloadBuilder {
    fun buildStructuredPayload(
        exchange: String,
        symbol: String,
        currentPrice: Double,
        candles: List<Candle>,
        snapshot: IctAnalysisSnapshot,
        mtfReport: MultiTimeframeReport?,
        decisionReport: DecisionEngineReport
    ): Pair<String, Set<String>> {
        val knownIds = LinkedHashSet<String>()
        val root = JSONObject()
        root.put("exchange", exchange)
        root.put("symbol", symbol)
        root.put("current_price", currentPrice)
        root.put("data_timestamp_utc", TimeUtils.formatIsoUtc(snapshot.asOfUtcSec))
        root.put("timeframe", snapshot.timeframe.apiCode)
        root.put("atr_volatility", snapshot.latestAtr)
        root.put("deterministic_decision", decisionReport.decision.name)
        root.put("deterministic_heuristic_score", decisionReport.heuristicScore)

        val recentCandles = JSONArray()
        candles.takeLast(20).forEach { c ->
            recentCandles.put(
                JSONObject().apply {
                    put("t", TimeUtils.formatIsoUtc(c.timestampEpochSec))
                    put("o", c.open)
                    put("h", c.high)
                    put("l", c.low)
                    put("c", c.close)
                    put("v", c.volume)
                }
            )
        }
        root.put("recent_candles", recentCandles)

        if (mtfReport != null) {
            root.put("mtf", JSONObject().apply {
                put("htf", "${mtfReport.htfTimeframe.label}:${mtfReport.htfBias}")
                put("mtf", "${mtfReport.mtfTimeframe.label}:${mtfReport.mtfStructureBias}")
                put("ltf", "${mtfReport.ltfTimeframe.label}:${mtfReport.ltfTriggerBias}")
                put("alignment", mtfReport.alignment.name)
                put("evidence_quality", mtfReport.evidenceQuality)
                put("conflicts", JSONArray(mtfReport.conflicts))
                put("invalidations", JSONArray(mtfReport.invalidations))
            })
        }

        snapshot.dealingRange?.let { dr ->
            root.put("dealing_range", JSONObject().apply {
                put("low", dr.lowPrice)
                put("high", dr.highPrice)
                put("equilibrium", dr.equilibrium)
                put("ote_low", dr.oteLow)
                put("ote_high", dr.oteHigh)
                put("current_zone", dr.currentPriceZone)
                put("position_pct", dr.currentPositionPct)
                put("anchor_explanation", dr.anchorExplanation)
            })
        }

        val detectionsArr = JSONArray()
        snapshot.allDetections.takeLast(35).forEach { d ->
            knownIds.add(d.id)
            detectionsArr.put(
                JSONObject().apply {
                    put("id", d.id)
                    put("category", d.category.name)
                    put("label", d.label)
                    put("direction", d.direction.name)
                    put("state", d.confirmationState.name)
                    put("timestamp_utc", TimeUtils.formatIsoUtc(d.timestampUtcSec))
                    put("low", d.priceLow)
                    put("high", d.priceHigh)
                    put("invalidation", d.invalidationLevel)
                    put("rule", d.detectionRule)
                }
            )
        }
        root.put("detected_ict_structures", detectionsArr)

        val sessionsArr = JSONArray()
        snapshot.sessionRanges.forEach { s ->
            sessionsArr.put(
                JSONObject().apply {
                    put("name", s.sessionName)
                    put("tz", s.timeZoneId)
                    put("dst", s.isDstActive)
                    put("high", s.high)
                    put("low", s.low)
                    put("midnight_open", s.midnightOpen)
                    put("active", s.isCurrentlyActive)
                    put("judas_note", s.judasSwingNote)
                }
            )
        }
        root.put("sessions", sessionsArr)

        root.put("proposed_plan", JSONObject().apply {
            put("decision", decisionReport.tradePlan.decision.name)
            put("entry_low", decisionReport.tradePlan.entryLow)
            put("entry_high", decisionReport.tradePlan.entryHigh)
            put("stop_loss", decisionReport.tradePlan.stopLoss)
            put("tp1", decisionReport.tradePlan.tp1)
            put("tp2", decisionReport.tradePlan.tp2)
            put("tp3", decisionReport.tradePlan.tp3)
            put("invalidation", decisionReport.tradePlan.invalidationLevel)
            put("rr_tp1", decisionReport.tradePlan.riskRewardTp1)
            put("reasons_to_skip", JSONArray(decisionReport.reasonsToSkip))
        })

        return root.toString() to knownIds
    }
}

class GeminiAnalysisService {

    private val analysisSchema = Schema.obj(
        properties = mapOf(
            "symbol" to Schema.string("Exact instrument symbol from input"),
            "time" to Schema.string("Exact UTC timestamp from input"),
            "bias" to Schema.enumeration(listOf("BULLISH", "BEARISH", "NEUTRAL")),
            "decision" to Schema.enumeration(listOf("BUY", "SELL", "NO_TRADE")),
            "setup_type" to Schema.string("Setup pattern identifier or NONE"),
            "setup_status" to Schema.enumeration(listOf("FORMING", "CONFIRMED", "INVALIDATED", "NO_CLEAR_SETUP")),
            "evidence" to Schema.array(Schema.string(), "Cite exact detection IDs and UTC timestamps from input"),
            "entry_zone" to Schema.obj(
                properties = mapOf(
                    "low" to Schema.double(nullable = true),
                    "high" to Schema.double(nullable = true)
                ),
                optionalProperties = listOf("low", "high")
            ),
            "stop_loss" to Schema.double(nullable = true),
            "targets" to Schema.array(Schema.double()),
            "invalidation" to Schema.double(nullable = true),
            "risk_reward" to Schema.double(nullable = true),
            "confidence_explanation" to Schema.string(),
            "conflicting_evidence" to Schema.array(Schema.string()),
            "reasons_to_skip" to Schema.array(Schema.string()),
            "warnings" to Schema.array(Schema.string()),
            "htf_bias_explanation" to Schema.string(),
            "market_structure_explanation" to Schema.string(),
            "liquidity_explanation" to Schema.string(),
            "potential_setup_explanation" to Schema.string(),
            "confirmation_requirements" to Schema.string(),
            "entry_conditions" to Schema.string(),
            "stop_loss_logic" to Schema.string(),
            "target_logic" to Schema.string(),
            "invalidation_explanation" to Schema.string(),
            "reasons_not_to_trade_explanation" to Schema.string(),
            "uncertainty_explanation" to Schema.string(),
            "alternative_scenarios" to Schema.string()
        ),
        optionalProperties = listOf("stop_loss", "invalidation", "risk_reward")
    )

    private val systemPrompt = content {
        text(
            """
            You are BLAAK SEEK AI, an institutional ICT (Inner Circle Trader) quantitative market structure analyst.
            STRICT GROUNDING RULES:
            1. You MUST ONLY cite candle timestamps, prices, and detection IDs explicitly present in the provided JSON payload.
            2. NEVER invent, guess, or fabricate an FVG, liquidity sweep, price, candle, or order block.
            3. If deterministic_decision is NO_TRADE or evidence conflicts / is incomplete, return decision = "NO_TRADE" with null entry_zone/stop_loss if not strictly grounded.
            4. NEVER convert null values into invented numbers.
            5. Explain all 12 institutional sections clearly, referencing exact detection IDs (e.g. FVG_BULL_..., OB_..., SWEEP_..., MSS_...).
            """.trimIndent()
        )
    }

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = analysisSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt
        )
    }

    suspend fun analyzeMarketPayload(
        symbol: String,
        payloadJson: String,
        knownDetectionIds: Set<String>
    ): Result<StructuredGeminiAnalysis> {
        val prompt = "Analyze this deterministic ICT market payload for $symbol and return strict JSON:\n$payloadJson"
        return try {
            val rawJson = runWithFallback { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val text = chunk.text
                    if (!text.isNullOrEmpty()) {
                        buffer.append(text)
                    }
                }
                buffer.toString()
            }

            when (val validation = GeminiResponseValidator.validate(rawJson, symbol, knownDetectionIds)) {
                is GeminiValidationResult.Valid -> Result.success(validation.analysis)
                is GeminiValidationResult.Invalid -> {
                    Log.e(TAG, "Gemini JSON validation rejected: ${validation.errorReason}")
                    Result.failure(IllegalStateException(validation.errorReason))
                }
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Gemini analysis timed out after failover", e)
            Result.failure(IllegalStateException("Gemini AI timed out. Please retry."))
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e(TAG, "Gemini AI analysis failed", e)
            Result.failure(e)
        }
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary Gemini model timed out; failing over to flash-lite", e)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary Gemini model hit transient error; failing over to flash-lite", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }
}
