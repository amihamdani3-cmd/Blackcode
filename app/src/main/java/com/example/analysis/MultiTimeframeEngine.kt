package com.example.analysis

import com.example.core.Bias
import com.example.core.SetupStatus
import com.example.core.Timeframe
import com.example.ict.ConfirmationState
import com.example.ict.IctAnalysisSnapshot

enum class MtfAlignment {
    ALIGNED_BULLISH,
    ALIGNED_BEARISH,
    CONFLICTING,
    INSUFFICIENT_DATA
}

data class MultiTimeframeReport(
    val htfTimeframe: Timeframe,
    val mtfTimeframe: Timeframe,
    val ltfTimeframe: Timeframe,
    val htfBias: Bias,
    val mtfStructureBias: Bias,
    val ltfTriggerBias: Bias,
    val alignment: MtfAlignment,
    val overallBias: Bias,
    val setupStatus: SetupStatus,
    val evidenceQuality: String, // HIGH, MEDIUM, LOW
    val htfContextSummary: String,
    val mtfStructureSummary: String,
    val ltfTriggerSummary: String,
    val conflicts: List<String>,
    val invalidations: List<String>,
    val htfSnapshot: IctAnalysisSnapshot?,
    val mtfSnapshot: IctAnalysisSnapshot?,
    val ltfSnapshot: IctAnalysisSnapshot?
)

class MultiTimeframeEngine {

    fun evaluate(
        htf: IctAnalysisSnapshot?,
        mtf: IctAnalysisSnapshot?,
        ltf: IctAnalysisSnapshot?,
        htfTf: Timeframe,
        mtfTf: Timeframe,
        ltfTf: Timeframe
    ): MultiTimeframeReport {
        if (htf == null || mtf == null || ltf == null ||
            htf.latestClose <= 0.0 || mtf.latestClose <= 0.0 || ltf.latestClose <= 0.0
        ) {
            return MultiTimeframeReport(
                htfTimeframe = htfTf,
                mtfTimeframe = mtfTf,
                ltfTimeframe = ltfTf,
                htfBias = Bias.NEUTRAL,
                mtfStructureBias = Bias.NEUTRAL,
                ltfTriggerBias = Bias.NEUTRAL,
                alignment = MtfAlignment.INSUFFICIENT_DATA,
                overallBias = Bias.NEUTRAL,
                setupStatus = SetupStatus.NO_CLEAR_SETUP,
                evidenceQuality = "LOW",
                htfContextSummary = "Missing HTF candle history.",
                mtfStructureSummary = "Missing MTF candle history.",
                ltfTriggerSummary = "Missing LTF candle history.",
                conflicts = listOf("One or more timeframes failed to load sufficient OHLCV candles."),
                invalidations = emptyList(),
                htfSnapshot = htf,
                mtfSnapshot = mtf,
                ltfSnapshot = ltf
            )
        }

        val conflicts = mutableListOf<String>()
        val invalidations = mutableListOf<String>()

        val htfBias = htf.externalBias
        val mtfBias = mtf.externalBias
        val recentLtfSweep = ltf.sweeps.lastOrNull { it.state == ConfirmationState.CONFIRMED }
        val recentLtfShift = ltf.structureEvents.lastOrNull {
            it.confirmationState == ConfirmationState.CONFIRMED &&
                (it.label.startsWith("MSS") || it.label.startsWith("CHOCH") || it.label.startsWith("BOS"))
        }
        val ltfBias = recentLtfShift?.direction ?: ltf.externalBias

        // Dealing range alignment checks
        val htfRange = htf.dealingRange
        if (htfBias == Bias.BULLISH && htfRange?.currentPriceZone == "PREMIUM") {
            conflicts.add("HTF bias is bullish, but price is currently in HTF Premium (${"%.0f".format(htfRange.currentPositionPct)}%).")
        }
        if (htfBias == Bias.BEARISH && htfRange?.currentPriceZone == "DISCOUNT") {
            conflicts.add("HTF bias is bearish, but price is currently in HTF Discount (${"%.0f".format(htfRange.currentPositionPct)}%).")
        }

        if (htfBias != Bias.NEUTRAL && mtfBias != Bias.NEUTRAL && htfBias != mtfBias) {
            conflicts.add("HTF (${htfTf.label} $htfBias) conflicts with MTF (${mtfTf.label} $mtfBias).")
        }
        if (htfBias != Bias.NEUTRAL && ltfBias != Bias.NEUTRAL && htfBias != ltfBias) {
            conflicts.add("LTF (${ltfTf.label} $ltfBias) has not aligned with HTF (${htfTf.label} $htfBias).")
        }
        if (recentLtfSweep != null && htfBias != Bias.NEUTRAL && recentLtfSweep.direction != htfBias) {
            conflicts.add("Latest LTF liquidity sweep favors ${recentLtfSweep.direction}, opposing HTF $htfBias.")
        }

        htf.structureEvents.lastOrNull()?.invalidationLevel?.let {
            invalidations.add("HTF (${htfTf.label}) structure invalidation at $it")
        }
        mtf.structureEvents.lastOrNull()?.invalidationLevel?.let {
            invalidations.add("MTF (${mtfTf.label}) structure invalidation at $it")
        }
        ltf.structureEvents.lastOrNull()?.invalidationLevel?.let {
            invalidations.add("LTF (${ltfTf.label}) trigger invalidation at $it")
        }

        val alignment = when {
            htfBias == Bias.NEUTRAL -> MtfAlignment.CONFLICTING
            htfBias == Bias.BULLISH && mtfBias == Bias.BULLISH && ltfBias == Bias.BULLISH && conflicts.isEmpty() ->
                MtfAlignment.ALIGNED_BULLISH
            htfBias == Bias.BEARISH && mtfBias == Bias.BEARISH && ltfBias == Bias.BEARISH && conflicts.isEmpty() ->
                MtfAlignment.ALIGNED_BEARISH
            else -> MtfAlignment.CONFLICTING
        }

        val overallBias = when (alignment) {
            MtfAlignment.ALIGNED_BULLISH -> Bias.BULLISH
            MtfAlignment.ALIGNED_BEARISH -> Bias.BEARISH
            else -> Bias.NEUTRAL
        }

        val activeLtfZoneCount = ltf.fvgs.count { it.state == ConfirmationState.CONFIRMED } +
            ltf.orderBlocks.count { it.state == ConfirmationState.CONFIRMED }

        val setupStatus = when {
            alignment == MtfAlignment.CONFLICTING || alignment == MtfAlignment.INSUFFICIENT_DATA ->
                SetupStatus.NO_CLEAR_SETUP
            recentLtfShift != null && activeLtfZoneCount > 0 ->
                SetupStatus.CONFIRMED
            else -> SetupStatus.FORMING
        }

        val evidenceQuality = when {
            alignment != MtfAlignment.CONFLICTING && recentLtfSweep != null && recentLtfShift != null && activeLtfZoneCount > 0 ->
                "HIGH"
            alignment != MtfAlignment.CONFLICTING && activeLtfZoneCount > 0 ->
                "MEDIUM"
            else -> "LOW"
        }

        val htfSummary = buildString {
            append("${htfTf.label} external=$htfBias")
            htfRange?.let { append(" | Zone=${it.currentPriceZone} (${"%.0f".format(it.currentPositionPct)}%)") }
        }
        val mtfSummary = buildString {
            append("${mtfTf.label} structure=$mtfBias")
            append(" | Sweeps=${mtf.sweeps.count { it.state == ConfirmationState.CONFIRMED }}")
            append(" | Active OBs=${mtf.orderBlocks.count { it.state == ConfirmationState.CONFIRMED }}")
        }
        val ltfSummary = buildString {
            append("${ltfTf.label} trigger=$ltfBias")
            recentLtfShift?.let { append(" | ${it.label}") }
            recentLtfSweep?.let { append(" | Swept ${it.sweptLevelLabel}") }
        }

        return MultiTimeframeReport(
            htfTimeframe = htfTf,
            mtfTimeframe = mtfTf,
            ltfTimeframe = ltfTf,
            htfBias = htfBias,
            mtfStructureBias = mtfBias,
            ltfTriggerBias = ltfBias,
            alignment = alignment,
            overallBias = overallBias,
            setupStatus = setupStatus,
            evidenceQuality = evidenceQuality,
            htfContextSummary = htfSummary,
            mtfStructureSummary = mtfSummary,
            ltfTriggerSummary = ltfSummary,
            conflicts = conflicts,
            invalidations = invalidations,
            htfSnapshot = htf,
            mtfSnapshot = mtf,
            ltfSnapshot = ltf
        )
    }
}
