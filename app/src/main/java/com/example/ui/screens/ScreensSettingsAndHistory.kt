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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.core.PriceFormatter
import com.example.core.TimeUtils
import com.example.core.Timeframe
import com.example.database.AnalysisHistoryEntity
import com.example.ict.IctConfig
import com.example.ict.StrategyMode
import com.example.settings.TerminalSettings
import com.example.ui.components.StatusPill
import com.example.ui.components.TerminalCard
import com.example.ui.components.WarningBanner
import com.example.ui.theme.AccentBlue
import com.example.ui.theme.BullishGreen
import com.example.ui.theme.TerminalBackground
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarningAmber

@Composable
fun StrategySettingsScreen(
    settings: TerminalSettings,
    onSave: (StrategyMode, IctConfig) -> Unit
) {
    var mode by remember(settings) { mutableStateOf(settings.strategyMode) }
    var swingText by remember(settings) { mutableStateOf(settings.ictConfig.swingSensitivity.toString()) }
    var dispText by remember(settings) { mutableStateOf(settings.ictConfig.minDisplacementAtrMultiple.toString()) }
    var eqTolText by remember(settings) { mutableStateOf((settings.ictConfig.equalLevelTolerancePct * 100.0).toString()) }
    var fvgMinText by remember(settings) { mutableStateOf(settings.ictConfig.minFvgSizeAtrRatio.toString()) }
    var lookbackText by remember(settings) { mutableStateOf(settings.ictConfig.structureLookbackCandles.toString()) }
    var minRrText by remember(settings) { mutableStateOf(settings.ictConfig.minRiskReward.toString()) }
    var bosClose by remember(settings) { mutableStateOf(settings.ictConfig.requireBodyCloseForBos) }
    var sweepReject by remember(settings) { mutableStateOf(settings.ictConfig.requireSweepRejectionClose) }
    var internalStruct by remember(settings) { mutableStateOf(settings.ictConfig.useInternalStructure) }
    var htf by remember(settings) { mutableStateOf(settings.ictConfig.htfTimeframe) }
    var mtf by remember(settings) { mutableStateOf(settings.ictConfig.mtfTimeframe) }
    var ltf by remember(settings) { mutableStateOf(settings.ictConfig.ltfTimeframe) }
    var tzId by remember(settings) { mutableStateOf(settings.ictConfig.displayTimeZoneId) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(TerminalBackground),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Strategy & ICT Rules", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
            Text("Configure deterministic pattern thresholds, MTF hierarchy, and IANA session timezone", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }

        item {
            TerminalCard(title = "STRATEGY PRESET") {
                StrategyMode.entries.forEach { m ->
                    FilterChip(
                        selected = mode == m,
                        onClick = { mode = m },
                        label = { Text(m.label) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(m.description, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    Spacer(modifier = Modifier.height(6.dp))
                }
            }
        }

        item {
            TerminalCard(title = "ICT PATTERN THRESHOLDS") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = swingText, onValueChange = { swingText = it }, label = { Text("Swing Bars (1-5)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = dispText, onValueChange = { dispText = it }, label = { Text("Disp ATR Mult") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = eqTolText, onValueChange = { eqTolText = it }, label = { Text("EQH/EQL Tol %") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = fvgMinText, onValueChange = { fvgMinText = it }, label = { Text("Min FVG ATR") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = lookbackText, onValueChange = { lookbackText = it }, label = { Text("Lookback Bars") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = minRrText, onValueChange = { minRrText = it }, label = { Text("Min R:R") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(8.dp))
                ToggleSettingRow("Require Body Close for BOS/MSS", bosClose) { bosClose = it }
                ToggleSettingRow("Require Sweep Rejection Close", sweepReject) { sweepReject = it }
                ToggleSettingRow("Detect Internal Structure", internalStruct) { internalStruct = it }
            }
        }

        item {
            TerminalCard(title = "MULTI-TIMEFRAME & IANA TIMEZONE") {
                Text("HTF: ${htf.label}", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(Timeframe.H1, Timeframe.H4, Timeframe.D1, Timeframe.W1).forEach { tf ->
                        FilterChip(selected = htf == tf, onClick = { htf = tf }, label = { Text(tf.label) })
                    }
                }
                Text("MTF: ${mtf.label}", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(Timeframe.M15, Timeframe.M30, Timeframe.H1, Timeframe.H4).forEach { tf ->
                        FilterChip(selected = mtf == tf, onClick = { mtf = tf }, label = { Text(tf.label) })
                    }
                }
                Text("LTF: ${ltf.label}", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(Timeframe.M1, Timeframe.M3, Timeframe.M5, Timeframe.M15).forEach { tf ->
                        FilterChip(selected = ltf == tf, onClick = { ltf = tf }, label = { Text(tf.label) })
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text("Session Timezone (DST-Aware IANA)", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("America/New_York", "Europe/London", "Asia/Kolkata", "Asia/Tokyo", "UTC").forEach { z ->
                        FilterChip(selected = tzId == z, onClick = { tzId = z }, label = { Text(z) })
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = {
                        onSave(
                            mode,
                            settings.ictConfig.copy(
                                swingSensitivity = (swingText.toIntOrNull() ?: 2).coerceIn(1, 5),
                                minDisplacementAtrMultiple = (dispText.toDoubleOrNull() ?: 1.35).coerceIn(0.5, 4.0),
                                equalLevelTolerancePct = ((eqTolText.toDoubleOrNull() ?: 0.15) / 100.0).coerceIn(0.0002, 0.01),
                                minFvgSizeAtrRatio = (fvgMinText.toDoubleOrNull() ?: 0.15).coerceIn(0.05, 1.0),
                                structureLookbackCandles = (lookbackText.toIntOrNull() ?: 250).coerceIn(80, 1000),
                                minRiskReward = (minRrText.toDoubleOrNull() ?: 2.0).coerceIn(1.0, 10.0),
                                requireBodyCloseForBos = bosClose,
                                requireSweepRejectionClose = sweepReject,
                                useInternalStructure = internalStruct,
                                htfTimeframe = htf,
                                mtfTimeframe = mtf,
                                ltfTimeframe = ltf,
                                displayTimeZoneId = tzId
                            )
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Save Rules & Re-Analyze")
                }
            }
        }
    }
}

@Composable
private fun ToggleSettingRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = TextPrimary, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun ApiSecuritySettingsScreen(
    settings: TerminalSettings,
    initialBackendUrl: String,
    onSaveSecurityConfig: (Boolean, String, String) -> Unit
) {
    var publicOnly by remember(settings.publicMarketDataOnlyMode) { mutableStateOf(settings.publicMarketDataOnlyMode) }
    var backendUrl by remember { mutableStateOf(initialBackendUrl) }
    var sessionToken by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(TerminalBackground),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("API & Security Settings", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
            Text("Zero-trust credential hygiene · Public Market-Data Mode default", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }

        item {
            WarningBanner(
                message = "Delta Exchange API secrets are NEVER stored in this APK, source code, or Room DB. Gemini AI runs securely through Firebase AI Logic + App Check.",
                isError = false
            )
        }

        item {
            TerminalCard(title = "ACCESS MODE") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Public Market-Data Mode (Default)", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        Text(
                            "Uses official public Delta REST/WS endpoints without any account credentials or trading permissions.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    Switch(checked = publicOnly, onCheckedChange = { publicOnly = it })
                }

                if (!publicOnly) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        "Optional Private Backend Mode: Connect to your self-hosted Cloud Run backend (see /backend). Credentials stay encrypted on the server; Android only stores an AES-256-GCM encrypted session token in AndroidKeyStore.",
                        style = MaterialTheme.typography.bodySmall,
                        color = WarningAmber
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = backendUrl,
                        onValueChange = { backendUrl = it },
                        label = { Text("HTTPS Backend Base URL") },
                        placeholder = { Text("https://blaakseek-backend-xxx.run.app") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = sessionToken,
                        onValueChange = { sessionToken = it },
                        label = { Text("Authenticated Session Token") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = { onSaveSecurityConfig(publicOnly, backendUrl, sessionToken) },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (publicOnly) "Enforce Public Mode & Clear Vault" else "Encrypt & Save Session")
                }
            }
        }
    }
}

@Composable
fun AnalysisHistoryScreen(
    history: List<AnalysisHistoryEntity>,
    onDeleteItem: (Long) -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(TerminalBackground),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("Analysis History", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
            Text("Offline-accessible Room archive (${history.size} snapshots)", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }

        if (history.isEmpty()) {
            item {
                TerminalCard {
                    Text("No analysis snapshots recorded yet.", color = TextSecondary)
                }
            }
        } else {
            items(history, key = { it.id }) { item ->
                TerminalCard {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("${item.symbol} (${item.timeframeCode}) · ${item.decision}", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StatusPill("${item.heuristicScore}/100", BullishGreen, TerminalBackground)
                            IconButton(onClick = { onDeleteItem(item.id) }) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Delete history", tint = TextSecondary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    Text(
                        "Price ${PriceFormatter.formatPrice(item.marketPrice)} · Bias ${item.bias} · Status ${item.setupStatus}",
                        style = MaterialTheme.typography.labelSmall,
                        color = AccentBlue
                    )
                    Text(item.decisionSummary, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    if (!item.geminiJson.isNullOrBlank()) {
                        Text("Includes validated Gemini AI structured JSON report.", style = MaterialTheme.typography.labelSmall, color = BullishGreen)
                    }
                    Text(TimeUtils.formatUtc(item.timestampUtcSec), style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                }
            }
        }
    }
}

@Composable
fun AboutLimitationsScreen() {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(TerminalBackground),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("About & Limitations", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
            Text("BLAAK SEEK AI · Institutional ICT Analysis Terminal", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }

        item {
            TerminalCard(title = "ANALYSIS-ONLY & NON-REPAINTING GUARANTEES") {
                val points = listOf(
                    "1. Analysis-Only System: Blaak Seek AI never executes live exchange orders, never guarantees profits, and defaults to public market-data access.",
                    "2. Causal Non-Repainting Detection: Swing pivots record their confirmation timestamp (pivot + sensitivity bars). Backtesting evaluates strictly on historical bars available at decision time.",
                    "3. Conservative Backtest Fills: When both Stop Loss and Take Profit occur within the same historical candle, the simulator assumes Stop Loss is hit first.",
                    "4. Heuristic Score Disclaimer: Deterministic rule scores measure alignment against user-configured criteria — NOT win probability.",
                    "5. AI Grounding: Gemini receives structured OHLCV + deterministic IDs via Firebase AI Logic (App Check protected) and rejects malformed or ungrounded trade outputs.",
                    "6. 24/7 Crypto Markets: Session killzones (Asia, London, NY) use DST-aware IANA timezones to measure liquidity concentration and do not imply guaranteed reversals."
                )
                points.forEach { pt ->
                    Text(pt, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                    Spacer(modifier = Modifier.height(6.dp))
                }
            }
        }
    }
}
