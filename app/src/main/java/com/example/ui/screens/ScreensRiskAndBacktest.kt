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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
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
import com.example.analysis.ProposedTradePlan
import com.example.analysis.StopLossMode
import com.example.analysis.TargetMode
import com.example.backtesting.BacktestSessionFilter
import com.example.charts.EquityCurveChart
import com.example.core.PriceFormatter
import com.example.core.Product
import com.example.core.TimeUtils
import com.example.core.Timeframe
import com.example.database.BacktestRunEntity
import com.example.ict.StrategyMode
import com.example.risk.RiskCalculationResult
import com.example.settings.TerminalSettings
import com.example.ui.BacktestUiState
import com.example.ui.components.MetricCell
import com.example.ui.components.TerminalCard
import com.example.ui.components.WarningBanner
import com.example.ui.navigation.AppRoutes
import com.example.ui.theme.AccentBlue
import com.example.ui.theme.BearishRed
import com.example.ui.theme.BullishGreen
import com.example.ui.theme.TerminalBackground
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarningAmber

@Composable
fun RiskCalculatorScreen(
    settings: TerminalSettings,
    product: Product?,
    plan: ProposedTradePlan?,
    result: RiskCalculationResult?,
    onCalculate: (Double, Double, Double, Double, Double?, Double, Double) -> Unit
) {
    var balanceText by remember { mutableStateOf(settings.defaultAccountBalance.toString()) }
    var riskPctText by remember { mutableStateOf(settings.defaultRiskPct.toString()) }
    var entryText by remember(plan) { mutableStateOf(plan?.entryMid?.toString() ?: "") }
    var slText by remember(plan) { mutableStateOf(plan?.stopLoss?.toString() ?: "") }
    var tpText by remember(plan) { mutableStateOf(plan?.tp1?.toString() ?: "") }
    var leverageText by remember { mutableStateOf(settings.defaultLeverage.toString()) }
    var slippagePctText by remember { mutableStateOf("0.02") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(TerminalBackground),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Risk & Position Engine", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
            Text(
                "${settings.selectedSymbol} · Contract Mult=${product?.contractValue ?: 0.001} · Tick=${product?.tickSize ?: 0.5} · MaxLev=${product?.maxLeverage?.toInt() ?: 50}x",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }

        item {
            TerminalCard(title = "PARAMETERS") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = balanceText,
                        onValueChange = { balanceText = it },
                        label = { Text("Balance (${product?.settlingAsset ?: "USD"})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = riskPctText,
                        onValueChange = { riskPctText = it },
                        label = { Text("Risk %") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = entryText,
                        onValueChange = { entryText = it },
                        label = { Text("Entry Price") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = slText,
                        onValueChange = { slText = it },
                        label = { Text("Stop Loss") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = tpText,
                        onValueChange = { tpText = it },
                        label = { Text("Target (Optional)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = leverageText,
                        onValueChange = { leverageText = it },
                        label = { Text("Leverage (x)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = slippagePctText,
                        onValueChange = { slippagePctText = it },
                        label = { Text("Slip %") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(0.8f)
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = {
                        onCalculate(
                            balanceText.toDoubleOrNull() ?: 0.0,
                            riskPctText.toDoubleOrNull() ?: 0.0,
                            entryText.toDoubleOrNull() ?: 0.0,
                            slText.toDoubleOrNull() ?: 0.0,
                            tpText.toDoubleOrNull(),
                            leverageText.toDoubleOrNull() ?: 1.0,
                            (slippagePctText.toDoubleOrNull() ?: 0.02) / 100.0
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                    modifier = Modifier.fillMaxWidth().testTag("calculate_risk_button")
                ) {
                    Text("Compute Position Size & Margin")
                }
            }
        }

        if (result != null) {
            if (!result.isValid && result.validationError != null) {
                item { WarningBanner(result.validationError, isError = true) }
            } else {
                result.warnings.forEach { w ->
                    item { WarningBanner(w, isError = false) }
                }

                item {
                    TerminalCard(title = "EXPOSURE, MARGIN & FEE-ADJUSTED PNL") {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            MetricCell("Contracts", "${result.positionContracts.toInt()}", modifier = Modifier.weight(1f))
                            MetricCell("Base Qty", "${"%.4f".format(result.baseAssetQuantity)} ${product?.baseAsset ?: ""}", modifier = Modifier.weight(1f))
                            MetricCell("Risk Budget", "$${PriceFormatter.formatPrice(result.riskBudgetAmount)}", modifier = Modifier.weight(1f))
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            MetricCell("Notional Exposure", "$${PriceFormatter.formatPrice(result.notionalExposure)}", modifier = Modifier.weight(1f))
                            MetricCell("Est. Margin", "$${PriceFormatter.formatPrice(result.estimatedInitialMargin)}", modifier = Modifier.weight(1f))
                            MetricCell("Est. Fees (RT)", "$${PriceFormatter.formatPrice(result.estimatedFeesRoundTrip)}", modifier = Modifier.weight(1f))
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            MetricCell("Net Loss @ SL", "-$${PriceFormatter.formatPrice(result.stopLossNetLoss)} (${"%.2f".format(result.lossPctOnEquityAtStop)}% Eq)", BearishRed, Modifier.weight(1f))
                            MetricCell(
                                "Net Profit @ TP",
                                result.targetNetProfit?.let { "+$${PriceFormatter.formatPrice(it)}" } ?: "--",
                                BullishGreen,
                                Modifier.weight(1f)
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            MetricCell("PnL % on Margin", result.pnlPctOnMarginAtTarget?.let { "${"%.1f".format(it)}%" } ?: "--", modifier = Modifier.weight(1f))
                            MetricCell("PnL % on Equity", result.pnlPctOnEquityAtTarget?.let { "${"%.2f".format(it)}%" } ?: "--", modifier = Modifier.weight(1f))
                            MetricCell("Approx. Liq", PriceFormatter.formatPrice(result.approximateLiquidationPrice), WarningAmber, Modifier.weight(1f))
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            "Note: Leverage controls margin efficiency and liquidation proximity; it never increases expectancy or guarantees profit.",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun BacktestingScreen(
    settings: TerminalSettings,
    state: BacktestUiState,
    pastRuns: List<BacktestRunEntity>,
    onRunBacktest: (String, Timeframe, StrategyMode, Int, Double, Double, Double, Double, Double, StopLossMode, TargetMode, BacktestSessionFilter) -> Unit,
    onNavigate: (String) -> Unit
) {
    var selectedTf by remember { mutableStateOf(settings.selectedTimeframe) }
    var selectedMode by remember { mutableStateOf(settings.strategyMode) }
    var selectedSession by remember { mutableStateOf(BacktestSessionFilter.ALL_24_7) }
    var slMode by remember { mutableStateOf(StopLossMode.STRUCTURE) }
    var targetMode by remember { mutableStateOf(TargetMode.LIQUIDITY_AND_R) }
    var candleCountText by remember { mutableStateOf("400") }
    var riskPctText by remember { mutableStateOf(settings.defaultRiskPct.toString()) }
    var feeBpsText by remember { mutableStateOf("5.0") } // 5 bps = 0.05%
    var slipBpsText by remember { mutableStateOf("2.0") }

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
                    Text("Backtesting Lab", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                    Text("${settings.selectedSymbol} · Non-Repainting Chronological Sim", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
                OutlinedButton(onClick = { onNavigate(AppRoutes.PAPER_TRADING) }) {
                    Text("Paper Trade")
                }
            }
        }

        item {
            TerminalCard(title = "BACKTEST CONFIGURATION") {
                Text("Timeframe", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(Timeframe.M5, Timeframe.M15, Timeframe.H1, Timeframe.H4, Timeframe.D1).forEach { tf ->
                        FilterChip(selected = selectedTf == tf, onClick = { selectedTf = tf }, label = { Text(tf.label) })
                    }
                }
                Text("ICT Strategy", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StrategyMode.entries.forEach { mode ->
                        FilterChip(selected = selectedMode == mode, onClick = { selectedMode = mode }, label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) })
                    }
                }
                Text("Session Filter", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BacktestSessionFilter.entries.forEach { sf ->
                        FilterChip(selected = selectedSession == sf, onClick = { selectedSession = sf }, label = { Text(sf.label, style = MaterialTheme.typography.labelSmall) })
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = candleCountText,
                        onValueChange = { candleCountText = it },
                        label = { Text("Bars (max 1500)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = riskPctText,
                        onValueChange = { riskPctText = it },
                        label = { Text("Risk %") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(0.8f)
                    )
                    OutlinedTextField(
                        value = feeBpsText,
                        onValueChange = { feeBpsText = it },
                        label = { Text("Fee bps") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(0.8f)
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = {
                        onRunBacktest(
                            settings.selectedSymbol,
                            selectedTf,
                            selectedMode,
                            (candleCountText.toIntOrNull() ?: 400).coerceIn(80, 1500),
                            settings.defaultAccountBalance,
                            riskPctText.toDoubleOrNull() ?: 1.0,
                            (feeBpsText.toDoubleOrNull() ?: 5.0) / 10_000.0,
                            (slipBpsText.toDoubleOrNull() ?: 2.0) / 10_000.0,
                            0.0001,
                            slMode,
                            targetMode,
                            selectedSession
                        )
                    },
                    enabled = !state.isRunning,
                    colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                    modifier = Modifier.fillMaxWidth().testTag("run_backtest_button")
                ) {
                    if (state.isRunning) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = TextPrimary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Simulating Chronologically...")
                    } else {
                        Text("Run Historical Backtest")
                    }
                }
            }
        }

        if (state.errorMessage != null) {
            item { WarningBanner(state.errorMessage, isError = true) }
        }

        state.report?.let { r ->
            r.dataLimitations.forEach { lim ->
                item { WarningBanner(lim, isError = false) }
            }

            item {
                TerminalCard(title = "EQUITY CURVE (${r.candleCount} BARS)") {
                    EquityCurveChart(
                        equityPoints = r.equityCurve,
                        modifier = Modifier.fillMaxWidth().height(150.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricCell("Trades", "${r.totalTrades}", modifier = Modifier.weight(1f))
                        MetricCell("Win Rate", "${"%.1f".format(r.winRatePct)}%", modifier = Modifier.weight(1f))
                        MetricCell("Profit Factor", "${"%.2f".format(r.profitFactor)}", modifier = Modifier.weight(1f))
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricCell(
                            "Net PnL",
                            "$${PriceFormatter.formatPrice(r.netPnl)}",
                            if (r.netPnl >= 0) BullishGreen else BearishRed,
                            Modifier.weight(1f)
                        )
                        MetricCell("Max DD", "${"%.2f".format(r.maxDrawdownPct)}%", BearishRed, Modifier.weight(1f))
                        MetricCell("Avg R", "${"%.2f".format(r.averageR)}R", modifier = Modifier.weight(1f))
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricCell("Expectancy", "$${PriceFormatter.formatPrice(r.expectancyPerTrade)}", modifier = Modifier.weight(1f))
                        MetricCell("Fee+Fund", "$${PriceFormatter.formatPrice(r.totalFeesAndFunding)}", modifier = Modifier.weight(1f))
                        MetricCell("Max Consec L", "${r.maxConsecutiveLosses}", modifier = Modifier.weight(1f))
                    }
                }
            }

            item {
                TerminalCard(title = "IN-SAMPLE / OUT-OF-SAMPLE / WALK-FORWARD") {
                    val splits = listOf(r.longStats, r.shortStats, r.inSampleStats, r.outOfSampleStats) + r.walkForwardFolds
                    splits.forEach { sp ->
                        Text(
                            "${sp.label}: ${sp.trades} trades · WR=${"%.1f".format(sp.winRatePct)}% · PF=${"%.2f".format(sp.profitFactor)} · Net=$${PriceFormatter.formatPrice(sp.netPnl)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                    }
                }
            }

            if (r.strategyComparison.isNotEmpty()) {
                item {
                    TerminalCard(title = "STRATEGY COMPARISON & SENSITIVITY") {
                        r.strategyComparison.forEach { sc ->
                            Text(
                                "${sc.label}: ${sc.trades}T · WR=${"%.1f".format(sc.winRatePct)}% · Net=$${PriceFormatter.formatPrice(sc.netPnl)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextPrimary
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        r.parameterSensitivity.forEach { row ->
                            Text(
                                "${row.paramLabel}: ${row.trades}T · WR=${"%.1f".format(row.winRatePct)}% · PF=${"%.2f".format(row.profitFactor)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                    }
                }
            }

            if (r.trades.isNotEmpty()) {
                item {
                    Text("SIMULATED HISTORICAL TRADES (${r.trades.size})", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                }
                items(r.trades.takeLast(20).reversed(), key = { it.id }) { t ->
                    TerminalCard {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("#${t.id} ${t.side} · ${t.sessionName}", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                            Text(
                                "${if (t.netPnl >= 0) "+" else ""}$${PriceFormatter.formatPrice(t.netPnl)} (${"%.2f".format(t.rMultiple)}R)",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (t.netPnl >= 0) BullishGreen else BearishRed
                            )
                        }
                        Text(
                            "Entry ${PriceFormatter.formatPrice(t.entryPrice)} -> Exit ${PriceFormatter.formatPrice(t.exitPrice)} (${t.exitReason})",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                        Text(TimeUtils.formatUtc(t.entryTimeUtcSec), style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    }
                }
            }
        }

        if (pastRuns.isNotEmpty()) {
            item {
                Text("SAVED BACKTEST RUNS (${pastRuns.size})", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
            }
            items(pastRuns.take(5), key = { it.id }) { run ->
                TerminalCard {
                    Text("${run.symbol} (${run.timeframeCode}) · ${run.strategyMode}", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                    Text(
                        "${run.totalTrades} trades · WR=${"%.1f".format(run.winRatePct)}% · PF=${"%.2f".format(run.profitFactor)} · Net=$${PriceFormatter.formatPrice(run.netPnl)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
            }
        }
    }
}
