package com.example.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.CandlestickChart
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SettingsEthernet
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.ExchangeStatus
import com.example.core.PriceFormatter
import com.example.core.TimeUtils
import com.example.database.PaperAccountEntity
import com.example.settings.TerminalSettings
import com.example.ui.ChartAndAnalysisState
import com.example.ui.components.BiasPill
import com.example.ui.components.ConnectionIndicator
import com.example.ui.components.DecisionPill
import com.example.ui.components.MetricCell
import com.example.ui.components.SetupStatusPill
import com.example.ui.components.TerminalCard
import com.example.ui.components.WarningBanner
import com.example.ui.navigation.AppRoutes
import com.example.ui.theme.AccentBlue
import com.example.ui.theme.BearishRed
import com.example.ui.theme.BullishGreen
import com.example.ui.theme.TerminalBackground
import com.example.ui.theme.TerminalBorder
import com.example.ui.theme.TerminalSurface
import com.example.ui.theme.TerminalSurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarningAmber
import kotlinx.coroutines.delay

@Composable
fun SplashScreen(onFinished: () -> Unit) {
    var visible by remember { mutableStateOf(false) }
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(450),
        label = "splash_alpha"
    )

    LaunchedEffect(Unit) {
        visible = true
        delay(950)
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TerminalBackground),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_terminal_hero_1796601822096),
            contentDescription = "Blaak Seek AI institutional terminal backdrop",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .alpha(0.28f)
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .padding(32.dp)
                .alpha(alpha)
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_launcher_art_1796601821450),
                contentDescription = "Blaak Seek AI emblem",
                modifier = Modifier
                    .size(84.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .border(1.dp, TerminalBorder, RoundedCornerShape(18.dp))
            )
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = "BLAAK SEEK AI",
                style = MaterialTheme.typography.displaySmall,
                color = TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "UNIVERSAL ICT MARKET STRUCTURE TERMINAL",
                style = MaterialTheme.typography.labelMedium,
                color = BullishGreen
            )
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = "Analysis-Only · Real OHLCV · Deterministic Rules · Gemini AI",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }
    }
}

@Composable
fun HomeDashboardScreen(
    settings: TerminalSettings,
    exchangeStatus: ExchangeStatus,
    analysisState: ChartAndAnalysisState,
    paperAccount: PaperAccountEntity?,
    onRefreshMarket: () -> Unit,
    onNavigate: (String) -> Unit
) {
    val ticker = analysisState.liveTicker
    val snapshot = analysisState.snapshot
    val decision = analysisState.decisionReport
    val mtf = analysisState.mtfReport
    val latestPrice = ticker?.lastPrice ?: snapshot?.latestClose

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(TerminalBackground),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            // Institutional Header Banner
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(TerminalSurface)
                    .border(1.dp, TerminalBorder, RoundedCornerShape(12.dp))
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_terminal_hero_1796601822096),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .matchParentSize()
                        .alpha(0.22f)
                )
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "BLAAK SEEK AI",
                                style = MaterialTheme.typography.titleLarge,
                                color = TextPrimary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            ConnectionIndicator(
                                state = exchangeStatus.connectionState,
                                label = "${exchangeStatus.region.label} · ${exchangeStatus.connectionState.name}"
                            )
                        }
                        IconButton(
                            onClick = onRefreshMarket,
                            modifier = Modifier.testTag("refresh_dashboard_button")
                        ) {
                            if (analysisState.isLoadingCandles) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = AccentBlue)
                            } else {
                                Icon(Icons.Default.Refresh, contentDescription = "Refresh market data", tint = TextPrimary)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Column {
                            Text(
                                text = "${settings.selectedSymbol} · ${settings.selectedTimeframe.label}",
                                style = MaterialTheme.typography.headlineMedium,
                                color = TextPrimary
                            )
                            Text(
                                text = TimeUtils.formatLocal(
                                    snapshot?.asOfUtcSec ?: TimeUtils.nowUtcSec(),
                                    settings.ictConfig.displayTimeZoneId
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = PriceFormatter.formatPrice(latestPrice),
                                style = MaterialTheme.typography.headlineMedium,
                                color = TextPrimary
                            )
                            ticker?.change24hPct?.let { chg ->
                                Text(
                                    text = "24h ${PriceFormatter.formatPct(chg)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (chg >= 0) BullishGreen else BearishRed
                                )
                            }
                        }
                    }
                }
            }
        }

        if (analysisState.errorMessage != null) {
            item {
                WarningBanner(message = analysisState.errorMessage, isError = true)
            }
        }
        if (analysisState.candleBatch?.isFromCache == true) {
            item {
                WarningBanner(
                    message = "Offline / Historical Cache Mode: live exchange connection failed, showing cached Room candles.",
                    isError = false
                )
            }
        }

        // Deterministic ICT & Decision Summary Card
        item {
            TerminalCard(
                title = "ACTIVE ICT DECISION SUMMARY",
                trailing = {
                    if (decision != null) DecisionPill(decision.decision)
                }
            ) {
                if (decision == null || snapshot == null) {
                    Text(
                        text = "Loading market candles and running deterministic ICT rules...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                } else {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BiasPill(decision.bias)
                        SetupStatusPill(decision.setupStatus)
                        Text(
                            text = "Heuristic Score: ${decision.heuristicScore}/100",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (decision.heuristicScore >= 75) BullishGreen else WarningAmber
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        MetricCell(
                            label = "HTF (${settings.ictConfig.htfTimeframe.label})",
                            value = mtf?.htfBias?.name ?: snapshot.externalBias.name,
                            modifier = Modifier.weight(1f)
                        )
                        MetricCell(
                            label = "Dealing Zone",
                            value = snapshot.dealingRange?.currentPriceZone ?: "--",
                            modifier = Modifier.weight(1f)
                        )
                        MetricCell(
                            label = "R:R (TP1)",
                            value = decision.tradePlan.riskRewardTp1?.let { "${"%.2f".format(it)}R" } ?: "--",
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = decision.reasonsToSkip.firstOrNull()
                            ?: "All configured deterministic rules passed for ${decision.setupType}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onNavigate(AppRoutes.CHART) },
                            colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                            modifier = Modifier.weight(1f).testTag("open_chart_button")
                        ) {
                            Icon(Icons.Default.CandlestickChart, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Chart")
                        }
                        OutlinedButton(
                            onClick = { onNavigate(AppRoutes.ANALYZE) },
                            modifier = Modifier.weight(1f).testTag("open_analyze_button")
                        ) {
                            Icon(Icons.Default.Analytics, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("ICT + AI")
                        }
                    }
                }
            }
        }

        // Paper Account Quick Telemetry
        item {
            TerminalCard(
                title = "SIMULATED PAPER ACCOUNT",
                trailing = {
                    Text(
                        text = "SIMULATED ONLY",
                        style = MaterialTheme.typography.labelSmall,
                        color = WarningAmber
                    )
                }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MetricCell(
                        label = "Virtual Balance",
                        value = "$${PriceFormatter.formatPrice(paperAccount?.currentBalance ?: 10_000.0)}"
                    )
                    MetricCell(
                        label = "Max Drawdown",
                        value = "${"%.2f".format(paperAccount?.maxDrawdownPct ?: 0.0)}%",
                        valueColor = BearishRed
                    )
                    OutlinedButton(onClick = { onNavigate(AppRoutes.PAPER_TRADING) }) {
                        Text("Open")
                    }
                }
            }
        }

        // Terminal Modules Grid (links to all 15 dedicated screens)
        item {
            Text(
                text = "TERMINAL MODULES",
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        item {
            val modules = listOf(
                Triple("Advanced Chart", Icons.Default.CandlestickChart, AppRoutes.CHART),
                Triple("Multi-Timeframe", Icons.Default.Layers, AppRoutes.MTF),
                Triple("Risk Calculator", Icons.Default.Calculate, AppRoutes.RISK),
                Triple("Paper Trading", Icons.Default.AccountBalanceWallet, AppRoutes.PAPER_TRADING),
                Triple("Exchange Link", Icons.Default.SettingsEthernet, AppRoutes.EXCHANGE),
                Triple("Strategy Rules", Icons.Default.Tune, AppRoutes.STRATEGY_SETTINGS),
                Triple("API & Security", Icons.Default.Security, AppRoutes.SECURITY_SETTINGS),
                Triple("Analysis History", Icons.Default.History, AppRoutes.HISTORY),
                Triple("Backtesting Lab", Icons.AutoMirrored.Filled.ShowChart, AppRoutes.BACKTEST),
                Triple("About & Limits", Icons.Default.Info, AppRoutes.ABOUT)
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                modules.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pair.forEach { (title, icon, route) ->
                            ModuleTile(
                                title = title,
                                icon = icon,
                                onClick = { onNavigate(route) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (pair.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModuleTile(
    title: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(TerminalSurfaceElevated)
            .border(1.dp, TerminalBorder, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = title, tint = AccentBlue, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = TextPrimary,
            maxLines = 1
        )
    }
}
