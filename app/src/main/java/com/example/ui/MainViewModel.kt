package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.analysis.DecisionEngineReport
import com.example.analysis.MultiTimeframeReport
import com.example.analysis.ProposedTradePlan
import com.example.analysis.StopLossMode
import com.example.analysis.TargetMode
import com.example.app.AppContainer
import com.example.backtesting.BacktestConfig
import com.example.backtesting.BacktestReport
import com.example.backtesting.BacktestSessionFilter
import com.example.charts.ChartOverlayToggles
import com.example.core.Candle
import com.example.core.DeltaRegion
import com.example.core.ExchangeStatus
import com.example.core.MarketDataBatch
import com.example.core.Product
import com.example.core.Ticker
import com.example.core.TimeUtils
import com.example.core.Timeframe
import com.example.core.TradeDecision
import com.example.database.AnalysisHistoryEntity
import com.example.database.BacktestRunEntity
import com.example.database.JournalEntryEntity
import com.example.database.PaperAccountEntity
import com.example.database.PaperPositionEntity
import com.example.database.PaperTradeEntity
import com.example.gemini.GeminiPayloadBuilder
import com.example.gemini.StructuredGeminiAnalysis
import com.example.ict.IctAnalysisSnapshot
import com.example.ict.IctConfig
import com.example.ict.StrategyMode
import com.example.journal.JournalStatistics
import com.example.risk.RiskCalculationResult
import com.example.risk.RiskCalculator
import com.example.settings.TerminalSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface GeminiUiState {
    data object Idle : GeminiUiState
    data object Loading : GeminiUiState
    data class Success(val analysis: StructuredGeminiAnalysis) : GeminiUiState
    data class Error(val message: String) : GeminiUiState
}

data class MarketsUiState(
    val isLoading: Boolean = false,
    val products: List<Product> = emptyList(),
    val tickersBySymbol: Map<String, Ticker> = emptyMap(),
    val searchQuery: String = "",
    val selectedCategory: String = "ALL",
    val quoteFilter: String = "ALL",
    val errorMessage: String? = null
)

data class ChartAndAnalysisState(
    val isLoadingCandles: Boolean = false,
    val isAnalyzing: Boolean = false,
    val candleBatch: MarketDataBatch? = null,
    val liveTicker: Ticker? = null,
    val snapshot: IctAnalysisSnapshot? = null,
    val mtfReport: MultiTimeframeReport? = null,
    val decisionReport: DecisionEngineReport? = null,
    val editablePlan: ProposedTradePlan? = null,
    val overlays: ChartOverlayToggles = ChartOverlayToggles(),
    val errorMessage: String? = null
)

data class BacktestUiState(
    val isRunning: Boolean = false,
    val report: BacktestReport? = null,
    val errorMessage: String? = null
)

class MainViewModel(
    private val container: AppContainer
) : ViewModel() {

    val settings: StateFlow<TerminalSettings> = container.settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), TerminalSettings())

    val exchangeStatus: StateFlow<ExchangeStatus> = container.marketDataRepository.exchangeStatus

    val analysisHistory: StateFlow<List<AnalysisHistoryEntity>> =
        container.database.analysisHistoryDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val paperAccount: StateFlow<PaperAccountEntity?> = container.paperTradingRepository.accountFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val paperPositions: StateFlow<List<PaperPositionEntity>> = container.paperTradingRepository.openPositionsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val paperTrades: StateFlow<List<PaperTradeEntity>> = container.paperTradingRepository.closedTradesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val journalEntries: StateFlow<List<JournalEntryEntity>> = container.journalRepository.entriesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val journalStats: StateFlow<JournalStatistics> = container.journalRepository.statisticsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), JournalStatistics(0, 0, 0.0, 0.0, 0.0, 0))

    val backtestRuns: StateFlow<List<BacktestRunEntity>> = container.database.backtestRunDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _marketsState = MutableStateFlow(MarketsUiState())
    val marketsState: StateFlow<MarketsUiState> = _marketsState.asStateFlow()

    private val _analysisState = MutableStateFlow(ChartAndAnalysisState())
    val analysisState: StateFlow<ChartAndAnalysisState> = _analysisState.asStateFlow()

    private val _geminiState = MutableStateFlow<GeminiUiState>(GeminiUiState.Idle)
    val geminiState: StateFlow<GeminiUiState> = _geminiState.asStateFlow()

    private val _backtestState = MutableStateFlow(BacktestUiState())
    val backtestState: StateFlow<BacktestUiState> = _backtestState.asStateFlow()

    private val _riskResult = MutableStateFlow<RiskCalculationResult?>(null)
    val riskResult: StateFlow<RiskCalculationResult?> = _riskResult.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private var streamJob: Job? = null
    private var analysisJob: Job? = null

    init {
        viewModelScope.launch {
            container.paperTradingRepository.ensureAccountInitialized()
            val initial = container.settingsRepository.settingsFlow.first()
            container.marketDataRepository.setRegion(initial.deltaRegion)
            refreshMarkets()
            loadSymbolAndAnalyze(initial.selectedSymbol, initial.selectedTimeframe)
        }
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun refreshMarkets(forceRefresh: Boolean = false) {
        viewModelScope.launch {
            _marketsState.update { it.copy(isLoading = true, errorMessage = null) }
            val productsRes = container.marketDataRepository.getProducts(forceRefresh)
            val tickersRes = container.marketDataRepository.getAllTickers()

            val products = productsRes.getOrElse { err ->
                _marketsState.update {
                    it.copy(isLoading = false, errorMessage = err.message ?: "Failed to load Delta Exchange products.")
                }
                return@launch
            }
            val tickersMap = tickersRes.getOrDefault(emptyList()).associateBy { it.symbol }
            _marketsState.update {
                it.copy(
                    isLoading = false,
                    products = products,
                    tickersBySymbol = tickersMap,
                    errorMessage = tickersRes.exceptionOrNull()?.message
                )
            }
        }
    }

    fun updateMarketFilters(query: String? = null, category: String? = null, quote: String? = null) {
        _marketsState.update {
            it.copy(
                searchQuery = query ?: it.searchQuery,
                selectedCategory = category ?: it.selectedCategory,
                quoteFilter = quote ?: it.quoteFilter
            )
        }
    }

    fun selectSymbol(symbol: String, timeframe: Timeframe = settings.value.selectedTimeframe) {
        viewModelScope.launch {
            container.settingsRepository.updateSelectedSymbol(symbol)
            container.settingsRepository.updateSelectedTimeframe(timeframe)
            loadSymbolAndAnalyze(symbol, timeframe)
        }
    }

    fun selectTimeframe(timeframe: Timeframe) {
        viewModelScope.launch {
            container.settingsRepository.updateSelectedTimeframe(timeframe)
            loadSymbolAndAnalyze(settings.value.selectedSymbol, timeframe)
        }
    }

    fun reloadCurrentMarket() {
        val current = settings.value
        loadSymbolAndAnalyze(current.selectedSymbol, current.selectedTimeframe)
    }

    fun loadSymbolAndAnalyze(symbol: String, timeframe: Timeframe) {
        analysisJob?.cancel()
        analysisJob = viewModelScope.launch {
            _analysisState.update { it.copy(isLoadingCandles = true, isAnalyzing = true, errorMessage = null) }
            _geminiState.value = GeminiUiState.Idle

            val currentSettings = settings.value
            val config = currentSettings.ictConfig
            val strategyMode = currentSettings.strategyMode
            val product = _marketsState.value.products.firstOrNull { it.symbol == symbol }

            try {
                // Parallel fetch: primary chart candles + ticker + HTF/MTF/LTF candles
                val (primaryBatchRes, tickerRes, mtfTriple) = coroutineScope {
                    val primaryDef = async(Dispatchers.IO) {
                        container.marketDataRepository.getCandles(symbol, timeframe, config.structureLookbackCandles)
                    }
                    val tickerDef = async(Dispatchers.IO) {
                        container.marketDataRepository.getTicker(symbol)
                    }
                    val htfDef = async(Dispatchers.IO) {
                        if (config.htfTimeframe == timeframe) null
                        else container.marketDataRepository.getCandles(symbol, config.htfTimeframe, 180)
                    }
                    val mtfDef = async(Dispatchers.IO) {
                        if (config.mtfTimeframe == timeframe) null
                        else container.marketDataRepository.getCandles(symbol, config.mtfTimeframe, 200)
                    }
                    val ltfDef = async(Dispatchers.IO) {
                        if (config.ltfTimeframe == timeframe) null
                        else container.marketDataRepository.getCandles(symbol, config.ltfTimeframe, 220)
                    }
                    Triple(
                        primaryDef.await(),
                        tickerDef.await(),
                        Triple(htfDef.await(), mtfDef.await(), ltfDef.await())
                    )
                }

                val primaryBatch = primaryBatchRes.getOrElse { err ->
                    _analysisState.update {
                        it.copy(
                            isLoadingCandles = false,
                            isAnalyzing = false,
                            errorMessage = err.message ?: "Unable to fetch OHLCV data for $symbol."
                        )
                    }
                    return@launch
                }

                val ticker = tickerRes.getOrNull() ?: _marketsState.value.tickersBySymbol[symbol]
                val latestPrice = ticker?.lastPrice ?: primaryBatch.candles.lastOrNull()?.close ?: 0.0

                // Run deterministic ICT & MTF engines off main thread
                val (snapshot, mtfReport, decisionReport) = withContext(Dispatchers.Default) {
                    val primarySnap = container.ictEngine.analyze(
                        symbol = symbol,
                        exchangeId = primaryBatch.exchangeId,
                        timeframe = timeframe,
                        candles = primaryBatch.candles,
                        config = config
                    )

                    val htfSnap = mtfTriple.first?.getOrNull()?.let { b ->
                        container.ictEngine.analyze(symbol, b.exchangeId, config.htfTimeframe, b.candles, config)
                    } ?: if (config.htfTimeframe == timeframe) primarySnap else null

                    val mtfSnap = mtfTriple.second?.getOrNull()?.let { b ->
                        container.ictEngine.analyze(symbol, b.exchangeId, config.mtfTimeframe, b.candles, config)
                    } ?: if (config.mtfTimeframe == timeframe) primarySnap else null

                    val ltfSnap = mtfTriple.third?.getOrNull()?.let { b ->
                        container.ictEngine.analyze(symbol, b.exchangeId, config.ltfTimeframe, b.candles, config)
                    } ?: if (config.ltfTimeframe == timeframe) primarySnap else null

                    val mtf = container.mtfEngine.evaluate(
                        htf = htfSnap,
                        mtf = mtfSnap,
                        ltf = ltfSnap,
                        htfTf = config.htfTimeframe,
                        mtfTf = config.mtfTimeframe,
                        ltfTf = config.ltfTimeframe
                    )

                    val isFresh = !primaryBatch.isFromCache &&
                        (TimeUtils.nowUtcSec() - (primaryBatch.candles.lastOrNull()?.timestampEpochSec ?: 0L)) <= maxOf(config.maxDataStaleSeconds, timeframe.seconds * 3)

                    val dec = container.decisionEngine.evaluate(
                        snapshot = primarySnap,
                        mtfReport = mtf,
                        config = config,
                        strategyMode = strategyMode,
                        product = product,
                        isDataFresh = isFresh
                    )
                    Triple(primarySnap, mtf, dec)
                }

                _analysisState.update {
                    it.copy(
                        isLoadingCandles = false,
                        isAnalyzing = false,
                        candleBatch = primaryBatch,
                        liveTicker = ticker,
                        snapshot = snapshot,
                        mtfReport = mtfReport,
                        decisionReport = decisionReport,
                        editablePlan = decisionReport.tradePlan,
                        errorMessage = null
                    )
                }

                // Update risk calculator with current plan if available
                val plan = decisionReport.tradePlan
                if (plan.entryMid != null && plan.stopLoss != null) {
                    computeRisk(
                        balance = currentSettings.defaultAccountBalance,
                        riskPct = currentSettings.defaultRiskPct,
                        entry = plan.entryMid,
                        stopLoss = plan.stopLoss,
                        takeProfit = plan.tp1,
                        leverage = currentSettings.defaultLeverage
                    )
                } else if (latestPrice > 0.0 && snapshot.latestAtr > 0.0) {
                    computeRisk(
                        balance = currentSettings.defaultAccountBalance,
                        riskPct = currentSettings.defaultRiskPct,
                        entry = latestPrice,
                        stopLoss = latestPrice - snapshot.latestAtr * 1.5,
                        takeProfit = latestPrice + snapshot.latestAtr * 3.0,
                        leverage = currentSettings.defaultLeverage
                    )
                }

                // Persist deterministic snapshot to Analysis History
                saveAnalysisToHistory(decisionReport, mtfReport, latestPrice, null)

                // Start live WebSocket stream for ticker & latest candle updates
                if (currentSettings.webSocketStreamingEnabled && !primaryBatch.isFromCache) {
                    startLiveStreams(symbol, timeframe)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _analysisState.update {
                    it.copy(
                        isLoadingCandles = false,
                        isAnalyzing = false,
                        errorMessage = e.message ?: "Analysis failed."
                    )
                }
            }
        }
    }

    private fun startLiveStreams(symbol: String, timeframe: Timeframe) {
        streamJob?.cancel()
        streamJob = viewModelScope.launch {
            launch {
                container.marketDataRepository.subscribeTicker(symbol).collectLatest { ticker ->
                    _analysisState.update { it.copy(liveTicker = ticker) }
                    _marketsState.update { ms ->
                        ms.copy(tickersBySymbol = ms.tickersBySymbol + (ticker.symbol to ticker))
                    }
                    // Update simulated paper positions against live price
                    container.paperTradingRepository.evaluateLivePrices(mapOf(symbol to ticker.lastPrice))
                }
            }
            launch {
                container.marketDataRepository.subscribeCandles(symbol, timeframe).collectLatest { liveCandle ->
                    _analysisState.update { state ->
                        val batch = state.candleBatch ?: return@update state
                        val existing = batch.candles.toMutableList()
                        val idx = existing.indexOfFirst { it.timestampEpochSec == liveCandle.timestampEpochSec }
                        if (idx >= 0) {
                            existing[idx] = liveCandle
                        } else if (existing.isEmpty() || liveCandle.timestampEpochSec > existing.last().timestampEpochSec) {
                            existing.add(liveCandle)
                        }
                        state.copy(candleBatch = batch.copy(candles = existing, fetchedAtUtcSec = TimeUtils.nowUtcSec()))
                    }
                }
            }
        }
    }

    fun runGeminiInterpretation() {
        val state = _analysisState.value
        val snapshot = state.snapshot ?: return
        val decisionReport = state.decisionReport ?: return
        val candles = state.candleBatch?.candles.orEmpty()
        val livePrice = state.liveTicker?.lastPrice ?: snapshot.latestClose

        viewModelScope.launch {
            _geminiState.value = GeminiUiState.Loading
            val (payloadJson, knownIds) = withContext(Dispatchers.Default) {
                GeminiPayloadBuilder.buildStructuredPayload(
                    exchange = container.exchangeProvider.exchangeName,
                    symbol = snapshot.symbol,
                    currentPrice = livePrice,
                    candles = candles,
                    snapshot = snapshot,
                    mtfReport = state.mtfReport,
                    decisionReport = decisionReport
                )
            }

            val res = container.geminiService.analyzeMarketPayload(snapshot.symbol, payloadJson, knownIds)
            res.onSuccess { analysis ->
                _geminiState.value = GeminiUiState.Success(analysis)
                saveAnalysisToHistory(decisionReport, state.mtfReport, livePrice, analysis.rawJson)
            }.onFailure { err ->
                _geminiState.value = GeminiUiState.Error(err.message ?: "Gemini AI failed.")
            }
        }
    }

    fun updateOverlays(overlays: ChartOverlayToggles) {
        _analysisState.update { it.copy(overlays = overlays) }
    }

    fun updateEditableTradePlan(entry: Double?, stopLoss: Double?, tp1: Double?, tp2: Double?, tp3: Double?) {
        _analysisState.update { state ->
            val current = state.editablePlan ?: return@update state
            val rr1 = if (entry != null && stopLoss != null && tp1 != null && kotlin.math.abs(entry - stopLoss) > 0.0) {
                kotlin.math.abs(tp1 - entry) / kotlin.math.abs(entry - stopLoss)
            } else current.riskRewardTp1
            state.copy(
                editablePlan = current.copy(
                    entryMid = entry,
                    entryLow = entry,
                    entryHigh = entry,
                    stopLoss = stopLoss,
                    tp1 = tp1,
                    tp2 = tp2,
                    tp3 = tp3,
                    riskRewardTp1 = rr1
                )
            )
        }
    }

    fun computeRisk(
        balance: Double,
        riskPct: Double,
        entry: Double,
        stopLoss: Double,
        takeProfit: Double?,
        leverage: Double,
        slippageRate: Double = 0.0002
    ) {
        val symbol = settings.value.selectedSymbol
        val product = _marketsState.value.products.firstOrNull { it.symbol == symbol }
        val input = RiskCalculator.fromProductDefaults(
            product = product,
            balance = balance,
            riskPct = riskPct,
            entry = entry,
            stopLoss = stopLoss,
            takeProfit = takeProfit,
            leverage = leverage,
            slippageRate = slippageRate
        )
        _riskResult.value = RiskCalculator.calculate(input)
    }

    fun runBacktest(
        symbol: String,
        timeframe: Timeframe,
        strategyMode: StrategyMode,
        candleCount: Int,
        initialBalance: Double,
        riskPct: Double,
        feeRate: Double,
        slippageRate: Double,
        fundingRate: Double,
        stopLossMode: StopLossMode,
        targetMode: TargetMode,
        sessionFilter: BacktestSessionFilter
    ) {
        viewModelScope.launch {
            _backtestState.update { it.copy(isRunning = true, errorMessage = null) }
            try {
                val batchRes = withContext(Dispatchers.IO) {
                    container.marketDataRepository.getCandles(symbol, timeframe, candleCount)
                }
                val batch = batchRes.getOrElse { err ->
                    _backtestState.update {
                        it.copy(isRunning = false, errorMessage = err.message ?: "Failed to load historical candles for backtest.")
                    }
                    return@launch
                }
                val product = _marketsState.value.products.firstOrNull { it.symbol == symbol }
                val config = BacktestConfig(
                    symbol = symbol,
                    timeframe = timeframe,
                    strategyMode = strategyMode,
                    initialBalance = initialBalance,
                    riskPctPerTrade = riskPct,
                    feeRatePerSide = feeRate,
                    slippageRate = slippageRate,
                    fundingRatePer8h = fundingRate,
                    stopLossMode = stopLossMode,
                    targetMode = targetMode,
                    sessionFilter = sessionFilter,
                    ictConfig = settings.value.ictConfig
                )
                val report = withContext(Dispatchers.Default) {
                    container.backtestingEngine.run(batch.candles, config, product)
                }
                container.database.backtestRunDao().insert(
                    BacktestRunEntity(
                        symbol = symbol,
                        timeframeCode = timeframe.apiCode,
                        strategyMode = strategyMode.label,
                        startUtcSec = report.startUtcSec,
                        endUtcSec = report.endUtcSec,
                        totalTrades = report.totalTrades,
                        winRatePct = report.winRatePct,
                        profitFactor = report.profitFactor,
                        netPnl = report.netPnl,
                        maxDrawdownPct = report.maxDrawdownPct,
                        avgR = report.averageR,
                        expectancy = report.expectancyPerTrade,
                        runAtUtcSec = TimeUtils.nowUtcSec(),
                        summaryJson = "trades=${report.totalTrades}, pf=${report.profitFactor}"
                    )
                )
                _backtestState.update { it.copy(isRunning = false, report = report, errorMessage = null) }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _backtestState.update { it.copy(isRunning = false, errorMessage = e.message ?: "Backtest failed.") }
            }
        }
    }

    fun openSimulatedTrade(
        symbol: String,
        side: TradeDecision,
        entryPrice: Double,
        stopLoss: Double,
        tp1: Double,
        tp2: Double?,
        trailingDistance: Double?
    ) {
        if (side == TradeDecision.NO_TRADE) {
            _statusBanner.value = "Cannot open simulated trade on NO_TRADE decision."
            return
        }
        viewModelScope.launch {
            val product = _marketsState.value.products.firstOrNull { it.symbol == symbol }
            val currentSettings = settings.value
            val balance = paperAccount.value?.currentBalance ?: currentSettings.defaultAccountBalance
            val riskCalc = RiskCalculator.calculate(
                RiskCalculator.fromProductDefaults(
                    product = product,
                    balance = balance,
                    riskPct = currentSettings.defaultRiskPct,
                    entry = entryPrice,
                    stopLoss = stopLoss,
                    takeProfit = tp1,
                    leverage = currentSettings.defaultLeverage
                )
            )
            val qty = riskCalc.positionContracts.coerceAtLeast(1.0)
            container.paperTradingRepository.openSimulatedPosition(
                symbol = symbol,
                side = side.name,
                entryPrice = entryPrice,
                quantityContracts = qty,
                contractValue = product?.contractValue ?: 0.001,
                leverage = currentSettings.defaultLeverage,
                stopLoss = stopLoss,
                takeProfit1 = tp1,
                takeProfit2 = tp2,
                trailingStopDistance = trailingDistance,
                feeRate = product?.takerFeePct ?: 0.0005,
                setupType = _analysisState.value.decisionReport?.setupType ?: "MANUAL_SIM",
                timeframeCode = currentSettings.selectedTimeframe.apiCode
            ).onSuccess {
                _statusBanner.value = "Opened SIMULATED $side $symbol ($qty contracts)."
            }.onFailure {
                _statusBanner.value = it.message ?: "Failed to open simulated position."
            }
        }
    }

    fun closePaperPosition(position: PaperPositionEntity) {
        viewModelScope.launch {
            val price = _analysisState.value.liveTicker?.takeIf { it.symbol == position.symbol }?.lastPrice
                ?: _marketsState.value.tickersBySymbol[position.symbol]?.lastPrice
                ?: position.entryPrice
            container.paperTradingRepository.closePositionManually(position, price)
            _statusBanner.value = "Closed simulated ${position.symbol} position at $price."
        }
    }

    fun resetPaperAccount() {
        viewModelScope.launch {
            container.paperTradingRepository.resetAccount(settings.value.defaultAccountBalance)
            _statusBanner.value = "Paper trading account reset."
        }
    }

    fun saveJournalEntry(entry: JournalEntryEntity) {
        viewModelScope.launch {
            container.journalRepository.saveEntry(entry)
            _statusBanner.value = "Saved trade journal entry for ${entry.symbol}."
        }
    }

    fun deleteJournalEntry(id: Long) {
        viewModelScope.launch {
            container.journalRepository.deleteEntry(id)
        }
    }

    fun deleteAnalysisHistoryItem(id: Long) {
        viewModelScope.launch {
            container.database.analysisHistoryDao().deleteById(id)
        }
    }

    fun updateStrategyConfig(mode: StrategyMode, config: IctConfig) {
        viewModelScope.launch {
            container.settingsRepository.updateStrategySettings(mode, config)
            _statusBanner.value = "Strategy & ICT rules saved."
            reloadCurrentMarket()
        }
    }

    fun updateExchangeConnection(region: DeltaRegion, wsEnabled: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.updateRegion(region)
            container.settingsRepository.updateWebSocketEnabled(wsEnabled)
            container.marketDataRepository.setRegion(region)
            refreshMarkets(forceRefresh = true)
            reloadCurrentMarket()
        }
    }

    fun saveBackendConfig(publicOnly: Boolean, backendUrl: String, sessionToken: String) {
        viewModelScope.launch {
            container.settingsRepository.updatePublicMode(publicOnly)
            if (publicOnly) {
                container.settingsRepository.clearBackendCredentials()
                _statusBanner.value = "Public Market-Data Mode active; local vault cleared."
            } else {
                container.settingsRepository.saveBackendCredentials(backendUrl, sessionToken)
                _statusBanner.value = "Backend session credentials encrypted in AndroidKeyStore."
            }
        }
    }

    fun getStoredBackendUrl(): String = container.settingsRepository.getBackendUrl().orEmpty()

    private suspend fun saveAnalysisToHistory(
        report: DecisionEngineReport,
        mtf: MultiTimeframeReport?,
        marketPrice: Double,
        geminiJson: String?
    ) {
        val plan = report.tradePlan
        val targetsCsv = listOfNotNull(plan.tp1, plan.tp2, plan.tp3).joinToString(",")
        container.database.analysisHistoryDao().insert(
            AnalysisHistoryEntity(
                exchangeId = report.exchangeId,
                symbol = report.symbol,
                timeframeCode = settings.value.selectedTimeframe.apiCode,
                htfCode = mtf?.htfTimeframe?.apiCode ?: settings.value.ictConfig.htfTimeframe.apiCode,
                mtfCode = mtf?.mtfTimeframe?.apiCode ?: settings.value.ictConfig.mtfTimeframe.apiCode,
                ltfCode = mtf?.ltfTimeframe?.apiCode ?: settings.value.ictConfig.ltfTimeframe.apiCode,
                timestampUtcSec = report.evaluatedAtUtcSec,
                marketPrice = marketPrice,
                bias = report.bias.name,
                decision = report.decision.name,
                setupType = report.setupType,
                setupStatus = report.setupStatus.name,
                entryLow = plan.entryLow,
                entryHigh = plan.entryHigh,
                stopLoss = plan.stopLoss,
                targetsCsv = targetsCsv,
                invalidation = plan.invalidationLevel,
                riskReward = plan.riskRewardTp1,
                heuristicScore = report.heuristicScore,
                heuristicFormula = report.heuristicFormula,
                decisionSummary = report.reasonsToSkip.firstOrNull() ?: "All configured rules passed.",
                geminiJson = geminiJson,
                dataSource = container.exchangeProvider.exchangeName
            )
        )
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(container) as T
        }
    }
}
