package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.analysis.MtfAlignment
import com.example.charts.ChartOverlayToggles
import com.example.charts.InteractiveCandlestickChart
import com.example.core.PriceFormatter
import com.example.core.TimeUtils
import com.example.core.Timeframe
import com.example.core.TradeDecision
import com.example.database.JournalEntryEntity
import com.example.ict.ConfirmationState
import com.example.settings.TerminalSettings
import com.example.ui.ChartAndAnalysisState
import com.example.ui.GeminiUiState
import com.example.ui.components.BiasPill
import com.example.ui.components.DecisionPill
import com.example.ui.components.MetricCell
import com.example.ui.components.RuleRow
import com.example.ui.components.SetupStatusPill
import com.example.ui.components.StatusPill
import com.example.ui.components.TerminalCard
import com.example.ui.components.WarningBanner
import com.example.ui.navigation.AppRoutes
import com.example.ui.theme.AccentBlue
import com.example.ui.theme.BearishRed
import com.example.ui.theme.BearishRedContainer
import com.example.ui.theme.BullishGreen
import com.example.ui.theme.BullishGreenContainer
import com.example.ui.theme.TerminalBackground
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.WarningAmberContainer

@Composable
fun AdvancedChartScreen(
    settings: TerminalSettings,
    state: ChartAndAnalysisState,
    tickSize: Double,
    onSelectTimeframe: (Timeframe) -> Unit,
    onUpdateOverlays: (ChartOverlayToggles) -> Unit,
    onReload: () -> Unit,
    onNavigate: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TerminalBackground)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "${settings.selectedSymbol} · ${settings.selectedTimeframe.label}",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
                Text(
                    text = "Price: ${PriceFormatter.formatPrice(state.liveTicker?.lastPrice ?: state.snapshot?.latestClose, tickSize)} · Pinch zoom & drag pan",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
            }
            Row {
                OutlinedButton(onClick = { onNavigate(AppRoutes.MARKETS) }) {
                    Text("Symbol")
                }
                IconButton(onClick = onReload) {
                    Icon(Icons.Default.Refresh, contentDescription = "Reload chart", tint = TextPrimary)
                }
            }
        }

        // Timeframe selector strip
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Timeframe.entries.forEach { tf ->
                FilterChip(
                    selected = settings.selectedTimeframe == tf,
                    onClick = { onSelectTimeframe(tf) },
                    label = { Text(tf.label, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }

        // Overlay toggle chips
        val ov = state.overlays
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OverlayChip("FVG/IFVG", ov.showFvgs) { onUpdateOverlays(ov.copy(showFvgs = !ov.showFvgs)) }
            OverlayChip("OB/Breaker", ov.showOrderBlocks) { onUpdateOverlays(ov.copy(showOrderBlocks = !ov.showOrderBlocks)) }
            OverlayChip("BSL/SSL/EQ", ov.showLiquidity) { onUpdateOverlays(ov.copy(showLiquidity = !ov.showLiquidity)) }
            OverlayChip("MSS/CHOCH", ov.showStructureShifts) { onUpdateOverlays(ov.copy(showStructureShifts = !ov.showStructureShifts)) }
            OverlayChip("Swings", ov.showSwings) { onUpdateOverlays(ov.copy(showSwings = !ov.showSwings)) }
            OverlayChip("P/D Range", ov.showDealingRange) { onUpdateOverlays(ov.copy(showDealingRange = !ov.showDealingRange)) }
            OverlayChip("PDH/PWH", ov.showDailyWeeklyLevels) { onUpdateOverlays(ov.copy(showDailyWeeklyLevels = !ov.showDailyWeeklyLevels)) }
            OverlayChip("Sessions", ov.showSessions) { onUpdateOverlays(ov.copy(showSessions = !ov.showSessions)) }
            OverlayChip("Trade Plan", ov.showTradePlan) { onUpdateOverlays(ov.copy(showTradePlan = !ov.showTradePlan)) }
            OverlayChip("Volume", ov.showVolume) { onUpdateOverlays(ov.copy(showVolume = !ov.showVolume)) }
        }

        Spacer(modifier = Modifier.height(6.dp))
        if (state.isLoadingCandles && state.candleBatch == null) {
            TerminalCard(modifier = Modifier.weight(1f)) {
                CircularProgressIndicator(color = AccentBlue)
                Spacer(modifier = Modifier.height(8.dp))
                Text("Fetching Delta Exchange OHLCV...", color = TextSecondary)
            }
        } else {
            InteractiveCandlestickChart(
                candles = state.candleBatch?.candles.orEmpty(),
                timeframe = settings.selectedTimeframe,
                tickSize = tickSize,
                timeZoneId = settings.ictConfig.displayTimeZoneId,
                snapshot = state.snapshot,
                tradePlan = state.editablePlan,
                overlays = ov,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            )
        }

        state.candleBatch?.validationWarnings?.firstOrNull()?.let { warn ->
            Spacer(modifier = Modifier.height(6.dp))
            WarningBanner(message = warn, isError = false)
        }
    }
}

@Composable
private fun OverlayChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelSmall) }
    )
}

@Composable
fun IctAnalysisScreen(
    settings: TerminalSettings,
    state: ChartAndAnalysisState,
    geminiState: GeminiUiState,
    onRunGemini: () -> Unit,
    onUpdateEditablePlan: (Double?, Double?, Double?, Double?, Double?) -> Unit,
    onOpenPaperTrade: (String, TradeDecision, Double, Double, Double, Double?, Double?) -> Unit,
    onSaveToJournal: (JournalEntryEntity) -> Unit,
    onNavigate: (String) -> Unit
) {
    val snapshot = state.snapshot
    val decision = state.decisionReport
    val plan = state.editablePlan

    var editEntry by remember(plan) { mutableStateOf(plan?.entryMid?.toString().orEmpty()) }
    var editSl by remember(plan) { mutableStateOf(plan?.stopLoss?.toString().orEmpty()) }
    var editTp1 by remember(plan) { mutableStateOf(plan?.tp1?.toString().orEmpty()) }
    var editTp2 by remember(plan) { mutableStateOf(plan?.tp2?.toString().orEmpty()) }
    var editTp3 by remember(plan) { mutableStateOf(plan?.tp3?.toString().orEmpty()) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(TerminalBackground),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("ICT & Gemini Analysis", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                    Text(
                        "${settings.selectedSymbol} (${settings.selectedTimeframe.label}) · ${settings.strategyMode.label}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { onNavigate(AppRoutes.MTF) }) { Text("MTF") }
                    OutlinedButton(onClick = { onNavigate(AppRoutes.CHART) }) { Text("Chart") }
                }
            }
        }

        if (state.errorMessage != null) {
            item { WarningBanner(state.errorMessage, isError = true) }
        }

        // Deterministic Decision Engine Card
        item {
            TerminalCard(
                title = "DETERMINISTIC RULE ENGINE",
                trailing = { if (decision != null) DecisionPill(decision.decision) }
            ) {
                if (decision == null) {
                    Text("Waiting for market candles...", color = TextSecondary)
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        BiasPill(decision.bias)
                        SetupStatusPill(decision.setupStatus)
                        Text(
                            text = "Heuristic Score: ${decision.heuristicScore}/100",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextPrimary
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = decision.heuristicFormula,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    decision.ruleChecks.forEach { rule ->
                        RuleRow(title = rule.title, detail = rule.detail, passed = rule.passed)
                    }
                }
            }
        }

        // Editable Trade Levels + Simulated Paper Trade / Journal Actions
        if (plan != null) {
            item {
                TerminalCard(title = "ENTRY, STOP LOSS & TARGETS (EDITABLE)") {
                    Text(
                        text = plan.invalidationReason,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = editEntry,
                            onValueChange = { editEntry = it },
                            label = { Text("Entry") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = editSl,
                            onValueChange = { editSl = it },
                            label = { Text("Stop Loss") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = editTp1,
                            onValueChange = { editTp1 = it },
                            label = { Text("TP1") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = editTp2,
                            onValueChange = { editTp2 = it },
                            label = { Text("TP2") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = editTp3,
                            onValueChange = { editTp3 = it },
                            label = { Text("TP3") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Partial Split: ${plan.partialTakeProfitSplit} · R:R = ${plan.riskRewardTp1?.let { "${"%.2f".format(it)}R" } ?: "--"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                onUpdateEditablePlan(
                                    editEntry.toDoubleOrNull(),
                                    editSl.toDoubleOrNull(),
                                    editTp1.toDoubleOrNull(),
                                    editTp2.toDoubleOrNull(),
                                    editTp3.toDoubleOrNull()
                                )
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Apply Levels") }

                        Button(
                            onClick = {
                                val e = editEntry.toDoubleOrNull() ?: return@Button
                                val s = editSl.toDoubleOrNull() ?: return@Button
                                val t1 = editTp1.toDoubleOrNull() ?: return@Button
                                val side = if (e > s) TradeDecision.BUY else TradeDecision.SELL
                                onOpenPaperTrade(
                                    settings.selectedSymbol,
                                    side,
                                    e,
                                    s,
                                    t1,
                                    editTp2.toDoubleOrNull(),
                                    plan.trailingStopDistance
                                )
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                            enabled = editEntry.toDoubleOrNull() != null && editSl.toDoubleOrNull() != null && editTp1.toDoubleOrNull() != null,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Sim Trade")
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = {
                            onSaveToJournal(
                                JournalEntryEntity(
                                    symbol = settings.selectedSymbol,
                                    dateUtcSec = TimeUtils.nowUtcSec(),
                                    timeframeCode = settings.selectedTimeframe.apiCode,
                                    bias = plan.bias.name,
                                    setupType = plan.setupType,
                                    entryPrice = editEntry.toDoubleOrNull() ?: (snapshot?.latestClose ?: 0.0),
                                    stopLoss = editSl.toDoubleOrNull() ?: 0.0,
                                    targetsText = listOf(editTp1, editTp2, editTp3).filter { it.isNotBlank() }.joinToString(", "),
                                    exitPrice = null,
                                    resultStatus = "OPEN",
                                    realizedR = null,
                                    realizedPnl = null,
                                    screenshotUri = null,
                                    userNotes = "Logged from ICT Analysis (${decision?.heuristicScore ?: 0}/100 heuristic score).",
                                    mistakes = "",
                                    ruleCompliancePct = decision?.heuristicScore ?: 0,
                                    emotionalState = "Neutral / Objective",
                                    strategyVersion = settings.strategyMode.label,
                                    postTradeAnalysis = ""
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Log Setup to Trade Journal")
                    }
                }
            }
        }

        // Gemini AI Structured Interpretation Card
        item {
            TerminalCard(
                title = "GEMINI AI INTERPRETATION (FIREBASE AI LOGIC)",
                trailing = {
                    Button(
                        onClick = onRunGemini,
                        enabled = snapshot != null && geminiState !is GeminiUiState.Loading,
                        colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                        modifier = Modifier.testTag("run_gemini_button")
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (geminiState is GeminiUiState.Loading) "Analyzing..." else "Ask Gemini")
                    }
                }
            ) {
                when (geminiState) {
                    is GeminiUiState.Idle -> {
                        Text(
                            text = "Gemini receives ONLY verified OHLCV candles, deterministic ICT detection IDs, MTF alignment, and session ranges. It cannot invent prices or patterns.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    is GeminiUiState.Loading -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = AccentBlue)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("Streaming structured ICT schema from Gemini...", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                        }
                    }
                    is GeminiUiState.Error -> {
                        WarningBanner(message = geminiState.message, isError = true)
                    }
                    is GeminiUiState.Success -> {
                        val ai = geminiState.analysis
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusPill(ai.decision, AccentBlue, TerminalBackground)
                            StatusPill(ai.bias, TextPrimary, TerminalBackground)
                            StatusPill(ai.setupStatus, WarningAmber, WarningAmberContainer)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("Setup: ${ai.setupType} · UTC: ${ai.time}", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        if (ai.evidence.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text("Cited Evidence:", style = MaterialTheme.typography.titleSmall, color = BullishGreen)
                            ai.evidence.forEach { ev ->
                                Text("• $ev", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                            }
                        }
                        if (ai.conflictingEvidence.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text("Conflicting Evidence:", style = MaterialTheme.typography.titleSmall, color = WarningAmber)
                            ai.conflictingEvidence.forEach { c ->
                                Text("• $c", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        val sections = listOf(
                            "1. Higher-Timeframe Bias" to ai.htfBiasExplanation,
                            "2. Market Structure" to ai.marketStructureExplanation,
                            "3. Liquidity Situation" to ai.liquidityExplanation,
                            "4. Potential Setup" to ai.potentialSetupExplanation,
                            "5. Confirmation Requirements" to ai.confirmationRequirements,
                            "6. Entry Conditions" to ai.entryConditions,
                            "7. Stop-Loss Logic" to ai.stopLossLogic,
                            "8. Target Logic" to ai.targetLogic,
                            "9. Invalidation" to ai.invalidationExplanation,
                            "10. Reasons Not To Trade" to ai.reasonsNotToTradeExplanation,
                            "11. Uncertainty" to ai.uncertaintyExplanation,
                            "12. Alternative Scenarios" to ai.alternativeScenarios
                        )
                        sections.forEach { (heading, body) ->
                            if (body.isNotBlank()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(heading, style = MaterialTheme.typography.titleSmall, color = AccentBlue)
                                Text(body, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                            }
                        }
                    }
                }
            }
        }

        // Session Liquidity & Dealing Range Card
        if (snapshot != null) {
            item {
                TerminalCard(title = "PREMIUM / DISCOUNT & SESSIONS (${settings.ictConfig.displayTimeZoneId})") {
                    snapshot.dealingRange?.let { dr ->
                        Text(dr.anchorExplanation, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "Zone: ${dr.currentPriceZone} (${"%.1f".format(dr.currentPositionPct)}%) · EQ=${PriceFormatter.formatPrice(dr.equilibrium)} · OTE=[${PriceFormatter.formatPrice(dr.oteLow)}..${PriceFormatter.formatPrice(dr.oteHigh)}]",
                            style = MaterialTheme.typography.labelSmall,
                            color = AccentBlue
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    snapshot.sessionRanges.forEach { ses ->
                        Text(
                            text = "${ses.sessionName}${if (ses.isCurrentlyActive) " [ACTIVE]" else ""}: H=${PriceFormatter.formatPrice(ses.high)} L=${PriceFormatter.formatPrice(ses.low)} · MidnightOpen=${PriceFormatter.formatPrice(ses.midnightOpen)} (DST=${ses.isDstActive})",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        ses.judasSwingNote?.let { note ->
                            Text("  ↳ $note", style = MaterialTheme.typography.labelSmall, color = WarningAmber)
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "Note: Crypto trades 24/7; session killzones track liquidity concentration and do not guarantee profitable moves.",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
            }

            item {
                Text(
                    "DETECTED ICT STRUCTURES (${snapshot.allDetections.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
            }

            items(snapshot.allDetections.takeLast(25).reversed(), key = { it.id }) { det ->
                TerminalCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(det.label, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        StatusPill(
                            text = det.confirmationState.name,
                            textColor = if (det.confirmationState == ConfirmationState.CONFIRMED) BullishGreen else WarningAmber,
                            containerColor = TerminalBackground
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "ID: ${det.id} · ${TimeUtils.formatUtc(det.timestampUtcSec)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = AccentBlue
                    )
                    Text(
                        "Zone [${PriceFormatter.formatPrice(det.priceLow)} .. ${PriceFormatter.formatPrice(det.priceHigh)}] · Invalidation: ${PriceFormatter.formatPrice(det.invalidationLevel)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(det.detectionRule, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
            }
        }
    }
}

@Composable
fun MultiTimeframeScreen(
    settings: TerminalSettings,
    state: ChartAndAnalysisState,
    onNavigate: (String) -> Unit
) {
    val mtf = state.mtfReport
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(TerminalBackground),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Multi-Timeframe Analysis", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                    Text("Top-Down Alignment · ${settings.selectedSymbol}", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
                OutlinedButton(onClick = { onNavigate(AppRoutes.STRATEGY_SETTINGS) }) {
                    Text("TF Config")
                }
            }
        }

        if (mtf == null) {
            item {
                TerminalCard {
                    Text("Loading HTF / MTF / LTF snapshots...", color = TextSecondary)
                }
            }
        } else {
            item {
                TerminalCard(
                    title = "TOP-DOWN CONFLUENCE",
                    trailing = { SetupStatusPill(mtf.setupStatus) }
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        BiasPill(mtf.overallBias)
                        StatusPill(
                            text = mtf.alignment.name,
                            textColor = when (mtf.alignment) {
                                MtfAlignment.ALIGNED_BULLISH -> BullishGreen
                                MtfAlignment.ALIGNED_BEARISH -> BearishRed
                                else -> WarningAmber
                            },
                            containerColor = when (mtf.alignment) {
                                MtfAlignment.ALIGNED_BULLISH -> BullishGreenContainer
                                MtfAlignment.ALIGNED_BEARISH -> BearishRedContainer
                                else -> WarningAmberContainer
                            }
                        )
                        Text("Evidence: ${mtf.evidenceQuality}", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MetricCell("HTF (${mtf.htfTimeframe.label})", mtf.htfBias.name, modifier = Modifier.weight(1f))
                        MetricCell("MTF (${mtf.mtfTimeframe.label})", mtf.mtfStructureBias.name, modifier = Modifier.weight(1f))
                        MetricCell("LTF (${mtf.ltfTimeframe.label})", mtf.ltfTriggerBias.name, modifier = Modifier.weight(1f))
                    }
                }
            }

            item {
                TerminalCard(title = "TIMEFRAME BREAKDOWN") {
                    Text("HTF Context", style = MaterialTheme.typography.titleSmall, color = AccentBlue)
                    Text(mtf.htfContextSummary, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("MTF Structure", style = MaterialTheme.typography.titleSmall, color = AccentBlue)
                    Text(mtf.mtfStructureSummary, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("LTF Entry Trigger", style = MaterialTheme.typography.titleSmall, color = AccentBlue)
                    Text(mtf.ltfTriggerSummary, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                }
            }

            if (mtf.conflicts.isNotEmpty()) {
                item {
                    TerminalCard(title = "DETECTED CONFLICTS (NO FORCED BIAS)") {
                        mtf.conflicts.forEach { conflict ->
                            WarningBanner(message = conflict, isError = false)
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                    }
                }
            }

            if (mtf.invalidations.isNotEmpty()) {
                item {
                    TerminalCard(title = "STRUCTURE INVALIDATION LEVELS") {
                        mtf.invalidations.forEach { inv ->
                            Text("• $inv", style = MaterialTheme.typography.bodySmall, color = BearishRed)
                        }
                    }
                }
            }
        }
    }
}
