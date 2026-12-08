package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.DeltaRegion
import com.example.core.ExchangeStatus
import com.example.core.PriceFormatter
import com.example.core.Product
import com.example.core.Ticker
import com.example.core.TimeUtils
import com.example.settings.TerminalSettings
import com.example.ui.MarketsUiState
import com.example.ui.components.ConnectionIndicator
import com.example.ui.components.MetricCell
import com.example.ui.components.StatusPill
import com.example.ui.components.TerminalCard
import com.example.ui.components.WarningBanner
import com.example.ui.theme.AccentBlue
import com.example.ui.theme.BearishRed
import com.example.ui.theme.BullishGreen
import com.example.ui.theme.BullishGreenContainer
import com.example.ui.theme.TerminalBackground
import com.example.ui.theme.TerminalBorder
import com.example.ui.theme.TerminalSurface
import com.example.ui.theme.TerminalSurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.WarningAmberContainer

@Composable
fun ExchangeConnectionScreen(
    settings: TerminalSettings,
    exchangeStatus: ExchangeStatus,
    onUpdateConnection: (DeltaRegion, Boolean) -> Unit,
    onTestConnection: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(TerminalBackground),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "Exchange Connection",
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary
            )
            Text(
                text = "Universal ExchangeMarketDataProvider · Primary Adapter: Delta Exchange v2",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }

        item {
            TerminalCard(
                title = "LIVE TELEMETRY",
                trailing = {
                    ConnectionIndicator(
                        state = exchangeStatus.connectionState,
                        label = exchangeStatus.connectionState.name
                    )
                }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MetricCell(
                        label = "Endpoint",
                        value = exchangeStatus.region.label,
                        modifier = Modifier.weight(1f)
                    )
                    MetricCell(
                        label = "REST Latency",
                        value = exchangeStatus.latencyMs?.let { "${it}ms" } ?: "--",
                        modifier = Modifier.weight(1f)
                    )
                    MetricCell(
                        label = "Rate Limit Rem.",
                        value = exchangeStatus.rateLimitRemaining?.toString() ?: "--",
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Last Sync: ${exchangeStatus.lastSyncUtcSec?.let { TimeUtils.formatUtc(it) } ?: "Not synced yet"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = exchangeStatus.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onTestConnection,
                    colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                    modifier = Modifier.fillMaxWidth().testTag("reconnect_exchange_button")
                ) {
                    Text("Sync Products & Test Connection")
                }
            }
        }

        item {
            TerminalCard(title = "DELTA EXCHANGE REGION") {
                DeltaRegion.entries.forEach { region ->
                    val selected = settings.deltaRegion == region
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) TerminalSurfaceElevated else TerminalBackground)
                            .border(1.dp, if (selected) AccentBlue else TerminalBorder, RoundedCornerShape(8.dp))
                            .clickable { onUpdateConnection(region, settings.webSocketStreamingEnabled) }
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(region.label, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                            Text(region.restBaseUrl, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            Text(region.wsUrl, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        }
                        if (selected) {
                            StatusPill("ACTIVE", BullishGreen, BullishGreenContainer)
                        }
                    }
                }
            }
        }

        item {
            TerminalCard(title = "STREAMING & ARCHITECTURE") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Live WebSocket Feed", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        Text(
                            "Streams real-time candlesticks and v2/ticker updates with exponential backoff.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    Switch(
                        checked = settings.webSocketStreamingEnabled,
                        onCheckedChange = { onUpdateConnection(settings.deltaRegion, it) }
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Future Exchanges: New adapters (Binance, Bybit, CME/FX feeds) implement ExchangeMarketDataProvider without modifying ICT, Decision, or Backtesting engines.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }
    }
}

@Composable
fun MarketSelectorScreen(
    state: MarketsUiState,
    selectedSymbol: String,
    onQueryChange: (String) -> Unit,
    onCategoryChange: (String) -> Unit,
    onQuoteChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onSelectProduct: (Product) -> Unit
) {
    val categories = remember(state.products) {
        listOf("ALL") + state.products.map { it.categoryLabel }.distinct().sorted()
    }
    val quotes = remember(state.products) {
        listOf("ALL") + state.products.map { it.quoteAsset }.distinct().sorted()
    }
    val filtered = remember(state.products, state.searchQuery, state.selectedCategory, state.quoteFilter) {
        val q = state.searchQuery.trim().lowercase()
        state.products.filter { p ->
            val matchSearch = q.isEmpty() ||
                p.symbol.lowercase().contains(q) ||
                p.description.lowercase().contains(q) ||
                p.baseAsset.lowercase().contains(q)
            val matchCat = state.selectedCategory == "ALL" || p.categoryLabel == state.selectedCategory
            val matchQuote = state.quoteFilter == "ALL" || p.quoteAsset == state.quoteFilter
            matchSearch && matchCat && matchQuote
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TerminalBackground)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Markets", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                Text(
                    "${filtered.size} of ${state.products.size} dynamic Delta products",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
            IconButton(onClick = onRefresh, modifier = Modifier.testTag("refresh_markets_button")) {
                if (state.isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = AccentBlue)
                } else {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh markets", tint = TextPrimary)
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = state.searchQuery,
            onValueChange = onQueryChange,
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            placeholder = { Text("Search any symbol, asset, or contract...") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("market_search_input")
        )

        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            categories.forEach { cat ->
                FilterChip(
                    selected = state.selectedCategory == cat,
                    onClick = { onCategoryChange(cat) },
                    label = { Text(cat, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            quotes.take(8).forEach { quote ->
                FilterChip(
                    selected = state.quoteFilter == quote,
                    onClick = { onQuoteChange(quote) },
                    label = { Text("Quote: $quote", style = MaterialTheme.typography.labelSmall) }
                )
            }
        }

        if (state.errorMessage != null) {
            Spacer(modifier = Modifier.height(8.dp))
            WarningBanner(message = state.errorMessage, isError = true)
        }

        Spacer(modifier = Modifier.height(8.dp))
        if (filtered.isEmpty() && !state.isLoading) {
            TerminalCard {
                Text(
                    "No instruments match your filter. Tap refresh to query live Delta Exchange /v2/products.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(onClick = onRefresh) { Text("Reload Products") }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(filtered, key = { it.symbol }) { product ->
                    val ticker: Ticker? = state.tickersBySymbol[product.symbol]
                    val isSelected = product.symbol == selectedSymbol
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSelected) TerminalSurfaceElevated else TerminalSurface)
                            .border(
                                width = 1.dp,
                                color = if (isSelected) AccentBlue else TerminalBorder,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable { onSelectProduct(product) }
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(product.symbol, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                StatusPill(
                                    text = product.categoryLabel,
                                    textColor = TextSecondary,
                                    containerColor = TerminalSurfaceElevated
                                )
                                if (!product.isAvailable) {
                                    StatusPill(product.state.uppercase(), WarningAmber, WarningAmberContainer)
                                }
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = "${product.baseAsset}/${product.quoteAsset} · Tick ${product.tickSize} · Mult ${product.contractValue}",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = PriceFormatter.formatPrice(ticker?.lastPrice, product.tickSize),
                                style = MaterialTheme.typography.labelLarge,
                                color = TextPrimary
                            )
                            val chg = ticker?.change24hPct
                            Text(
                                text = PriceFormatter.formatPct(chg),
                                style = MaterialTheme.typography.labelSmall,
                                color = when {
                                    chg == null -> TextSecondary
                                    chg >= 0.0 -> BullishGreen
                                    else -> BearishRed
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
