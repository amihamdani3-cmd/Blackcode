package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.core.PriceFormatter
import com.example.core.Ticker
import com.example.core.TimeUtils
import com.example.core.TradeDecision
import com.example.database.JournalEntryEntity
import com.example.database.PaperAccountEntity
import com.example.database.PaperPositionEntity
import com.example.database.PaperTradeEntity
import com.example.journal.JournalStatistics
import com.example.settings.TerminalSettings
import com.example.ui.components.MetricCell
import com.example.ui.components.StatusPill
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
import com.example.ui.theme.WarningAmberContainer
import kotlin.math.roundToInt

@Composable
fun PaperTradingScreen(
    settings: TerminalSettings,
    account: PaperAccountEntity?,
    openPositions: List<PaperPositionEntity>,
    closedTrades: List<PaperTradeEntity>,
    tickersBySymbol: Map<String, Ticker>,
    latestActivePrice: Double?,
    onOpenSimulatedOrder: (String, TradeDecision, Double, Double, Double, Double?, Double?) -> Unit,
    onClosePosition: (PaperPositionEntity) -> Unit,
    onResetAccount: () -> Unit
) {
    var showNewOrderDialog by remember { mutableStateOf(false) }

    val unrealizedTotal = openPositions.sumOf { pos ->
        val px = tickersBySymbol[pos.symbol]?.lastPrice
            ?: latestActivePrice?.takeIf { pos.symbol == settings.selectedSymbol }
            ?: pos.entryPrice
        val diff = if (pos.side == "BUY") (px - pos.entryPrice) else (pos.entryPrice - px)
        diff * pos.quantity * pos.contractValue
    }
    val balance = account?.currentBalance ?: 10_000.0
    val equity = balance + unrealizedTotal

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(TerminalBackground),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            WarningBanner(
                message = "SIMULATED PAPER TRADING MODULE — All balances, fills, and positions are virtual. No live exchange orders are placed.",
                isError = false
            )
        }

        item {
            TerminalCard(
                title = "VIRTUAL ACCOUNT",
                trailing = {
                    StatusPill("SIMULATED", WarningAmber, WarningAmberContainer)
                }
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricCell("Balance", "$${PriceFormatter.formatPrice(balance)}", modifier = Modifier.weight(1f))
                    MetricCell(
                        "Live Equity",
                        "$${PriceFormatter.formatPrice(equity)}",
                        if (equity >= (account?.initialBalance ?: 10_000.0)) BullishGreen else BearishRed,
                        Modifier.weight(1f)
                    )
                    MetricCell("Max DD", "${"%.2f".format(account?.maxDrawdownPct ?: 0.0)}%", BearishRed, Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { showNewOrderDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                        modifier = Modifier.weight(1f).testTag("open_paper_order_dialog")
                    ) { Text("New Sim Order") }
                    OutlinedButton(onClick = onResetAccount, modifier = Modifier.weight(1f)) {
                        Text("Reset $10K")
                    }
                }
            }
        }

        item {
            Text("OPEN SIMULATED POSITIONS (${openPositions.size})", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
        }
        if (openPositions.isEmpty()) {
            item {
                TerminalCard {
                    Text("No open simulated positions.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
            }
        } else {
            items(openPositions, key = { it.id }) { pos ->
                val markPx = tickersBySymbol[pos.symbol]?.lastPrice
                    ?: latestActivePrice?.takeIf { pos.symbol == settings.selectedSymbol }
                    ?: pos.entryPrice
                val diff = if (pos.side == "BUY") (markPx - pos.entryPrice) else (pos.entryPrice - markPx)
                val upnl = diff * pos.quantity * pos.contractValue
                TerminalCard {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("${pos.symbol} · SIM ${pos.side} (${pos.quantity.toInt()} cts)", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        Text(
                            "${if (upnl >= 0) "+" else ""}$${PriceFormatter.formatPrice(upnl)}",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (upnl >= 0) BullishGreen else BearishRed
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "Entry ${PriceFormatter.formatPrice(pos.entryPrice)} · Mark ${PriceFormatter.formatPrice(markPx)} · SL ${PriceFormatter.formatPrice(pos.stopLoss)} · TP ${PriceFormatter.formatPrice(pos.takeProfit1)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedButton(onClick = { onClosePosition(pos) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Close Simulated Position")
                    }
                }
            }
        }

        item {
            Text("SIMULATED TRADE HISTORY (${closedTrades.size})", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
        }
        items(closedTrades.take(25), key = { it.id }) { tr ->
            TerminalCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${tr.symbol} ${tr.side} · ${tr.exitReason}", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                    Text(
                        "${if (tr.netPnl >= 0) "+" else ""}$${PriceFormatter.formatPrice(tr.netPnl)} (${"%.2f".format(tr.rMultiple)}R)",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (tr.netPnl >= 0) BullishGreen else BearishRed
                    )
                }
                Text(
                    "Entry ${PriceFormatter.formatPrice(tr.entryPrice)} -> Exit ${PriceFormatter.formatPrice(tr.exitPrice)} · Fees $${PriceFormatter.formatPrice(tr.feesPaid)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
            }
        }
    }

    if (showNewOrderDialog) {
        var side by remember { mutableStateOf(TradeDecision.BUY) }
        var entryTxt by remember { mutableStateOf(latestActivePrice?.toString() ?: "") }
        var slTxt by remember { mutableStateOf("") }
        var tpTxt by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showNewOrderDialog = false },
            title = { Text("New Simulated Position (${settings.selectedSymbol})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = side == TradeDecision.BUY, onClick = { side = TradeDecision.BUY }, label = { Text("SIM BUY") })
                        FilterChip(selected = side == TradeDecision.SELL, onClick = { side = TradeDecision.SELL }, label = { Text("SIM SELL") })
                    }
                    OutlinedTextField(value = entryTxt, onValueChange = { entryTxt = it }, label = { Text("Entry Price") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    OutlinedTextField(value = slTxt, onValueChange = { slTxt = it }, label = { Text("Stop Loss") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    OutlinedTextField(value = tpTxt, onValueChange = { tpTxt = it }, label = { Text("Take Profit") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val e = entryTxt.toDoubleOrNull()
                    val s = slTxt.toDoubleOrNull()
                    val t = tpTxt.toDoubleOrNull()
                    if (e != null && s != null && t != null) {
                        onOpenSimulatedOrder(settings.selectedSymbol, side, e, s, t, null, null)
                        showNewOrderDialog = false
                    }
                }) { Text("Place Sim Order") }
            },
            dismissButton = {
                TextButton(onClick = { showNewOrderDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun TradeJournalScreen(
    settings: TerminalSettings,
    entries: List<JournalEntryEntity>,
    stats: JournalStatistics,
    onSaveEntry: (JournalEntryEntity) -> Unit,
    onDeleteEntry: (Long) -> Unit,
    onNavigate: (String) -> Unit
) {
    var filterStatus by remember { mutableStateOf("ALL") }
    var showEditor by remember { mutableStateOf(false) }

    val filtered = remember(entries, filterStatus) {
        if (filterStatus == "ALL") entries else entries.filter { it.resultStatus == filterStatus }
    }

    Scaffold(
        containerColor = TerminalBackground,
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showEditor = true },
                containerColor = AccentBlue,
                modifier = Modifier.testTag("add_journal_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = "Log trade journal entry", tint = TextPrimary)
            }
        }
    ) { inner ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner),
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
                        Text("Trade Journal", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                        Text("${stats.totalEntries} logged setups · Post-trade analytics", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    }
                    OutlinedButton(onClick = { onNavigate(AppRoutes.HISTORY) }) {
                        Text("AI History")
                    }
                }
            }

            item {
                TerminalCard(title = "JOURNAL STATISTICS") {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricCell("Closed", "${stats.closedTrades}", modifier = Modifier.weight(1f))
                        MetricCell("Win Rate", "${"%.1f".format(stats.winRatePct)}%", modifier = Modifier.weight(1f))
                        MetricCell("Avg R", "${"%.2f".format(stats.averageR)}R", modifier = Modifier.weight(1f))
                        MetricCell("Compliance", "${stats.averageRuleCompliancePct}%", modifier = Modifier.weight(1f))
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("ALL", "OPEN", "WIN", "LOSS", "BREAKEVEN").forEach { st ->
                        FilterChip(selected = filterStatus == st, onClick = { filterStatus = st }, label = { Text(st) })
                    }
                }
            }

            if (filtered.isEmpty()) {
                item {
                    TerminalCard {
                        Text("No journal entries yet. Tap + to record an ICT trade setup, notes, compliance, and screenshot.", color = TextSecondary)
                    }
                }
            } else {
                items(filtered, key = { it.id }) { item ->
                    TerminalCard {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("${item.symbol} (${item.timeframeCode}) · ${item.bias}", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                StatusPill(
                                    text = item.resultStatus,
                                    textColor = when (item.resultStatus) {
                                        "WIN" -> BullishGreen
                                        "LOSS" -> BearishRed
                                        else -> WarningAmber
                                    },
                                    containerColor = TerminalBackground
                                )
                                IconButton(onClick = { onDeleteEntry(item.id) }) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete entry", tint = TextSecondary, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        Text(
                            "Setup: ${item.setupType} · Entry ${PriceFormatter.formatPrice(item.entryPrice)} · SL ${PriceFormatter.formatPrice(item.stopLoss)} · Compliance ${item.ruleCompliancePct}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                        if (item.userNotes.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(item.userNotes, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                        }
                        if (item.mistakes.isNotBlank()) {
                            Text("Mistakes: ${item.mistakes}", style = MaterialTheme.typography.bodySmall, color = WarningAmber)
                        }
                        if (item.postTradeAnalysis.isNotBlank()) {
                            Text("Post-Trade: ${item.postTradeAnalysis}", style = MaterialTheme.typography.bodySmall, color = AccentBlue)
                        }
                        Text("Emotion: ${item.emotionalState} · ${TimeUtils.formatUtc(item.dateUtcSec)}", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        if (!item.screenshotUri.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            AsyncImage(
                                model = item.screenshotUri,
                                contentDescription = "Trade chart screenshot",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(120.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                        }
                    }
                }
            }
        }
    }

    if (showEditor) {
        JournalEntryDialog(
            defaultSymbol = settings.selectedSymbol,
            defaultTf = settings.selectedTimeframe.apiCode,
            defaultStrategy = settings.strategyMode.label,
            onDismiss = { showEditor = false },
            onSave = { entry ->
                onSaveEntry(entry)
                showEditor = false
            }
        )
    }
}

@Composable
private fun JournalEntryDialog(
    defaultSymbol: String,
    defaultTf: String,
    defaultStrategy: String,
    onDismiss: () -> Unit,
    onSave: (JournalEntryEntity) -> Unit
) {
    var symbol by remember { mutableStateOf(defaultSymbol) }
    var setup by remember { mutableStateOf("LIQUIDITY_SWEEP_MSS") }
    var entryPx by remember { mutableStateOf("") }
    var slPx by remember { mutableStateOf("") }
    var exitPx by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("WIN") }
    var realizedR by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var mistakes by remember { mutableStateOf("") }
    var emotion by remember { mutableStateOf("Disciplined") }
    var postTrade by remember { mutableStateOf("") }
    var compliance by remember { mutableFloatStateOf(80f) }
    var screenshotUri by remember { mutableStateOf<String?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        screenshotUri = uri?.toString()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Trade Journal Entry") },
        text = {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                item {
                    OutlinedTextField(value = symbol, onValueChange = { symbol = it }, label = { Text("Symbol") }, singleLine = true)
                }
                item {
                    OutlinedTextField(value = setup, onValueChange = { setup = it }, label = { Text("Setup Type") }, singleLine = true)
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(value = entryPx, onValueChange = { entryPx = it }, label = { Text("Entry") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = slPx, onValueChange = { slPx = it }, label = { Text("SL") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = exitPx, onValueChange = { exitPx = it }, label = { Text("Exit") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                    }
                }
                item {
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("WIN", "LOSS", "BREAKEVEN", "OPEN").forEach { st ->
                            FilterChip(selected = status == st, onClick = { status = st }, label = { Text(st) })
                        }
                    }
                }
                item {
                    OutlinedTextField(value = realizedR, onValueChange = { realizedR = it }, label = { Text("Realized R (e.g. 2.4)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                }
                item {
                    Text("Rule Compliance: ${compliance.roundToInt()}%", style = MaterialTheme.typography.labelSmall)
                    Slider(value = compliance, onValueChange = { compliance = it }, valueRange = 0f..100f)
                }
                item {
                    OutlinedTextField(value = emotion, onValueChange = { emotion = it }, label = { Text("Emotional State") }, singleLine = true)
                }
                item {
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") })
                }
                item {
                    OutlinedTextField(value = mistakes, onValueChange = { mistakes = it }, label = { Text("Mistakes") })
                }
                item {
                    OutlinedTextField(value = postTrade, onValueChange = { postTrade = it }, label = { Text("Post-Trade Analysis") })
                }
                item {
                    OutlinedButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (screenshotUri == null) "Attach Chart Screenshot (Photo Picker)" else "Screenshot Attached")
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(
                    JournalEntryEntity(
                        symbol = symbol.ifBlank { defaultSymbol },
                        dateUtcSec = TimeUtils.nowUtcSec(),
                        timeframeCode = defaultTf,
                        bias = "NEUTRAL",
                        setupType = setup,
                        entryPrice = entryPx.toDoubleOrNull() ?: 0.0,
                        stopLoss = slPx.toDoubleOrNull() ?: 0.0,
                        targetsText = "",
                        exitPrice = exitPx.toDoubleOrNull(),
                        resultStatus = status,
                        realizedR = realizedR.toDoubleOrNull(),
                        realizedPnl = null,
                        screenshotUri = screenshotUri,
                        userNotes = notes,
                        mistakes = mistakes,
                        ruleCompliancePct = compliance.roundToInt(),
                        emotionalState = emotion,
                        strategyVersion = defaultStrategy,
                        postTradeAnalysis = postTrade
                    )
                )
            }) { Text("Save Entry") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
