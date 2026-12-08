package com.example.ui.navigation

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.MainViewModel
import com.example.ui.screens.AboutLimitationsScreen
import com.example.ui.screens.AdvancedChartScreen
import com.example.ui.screens.AnalysisHistoryScreen
import com.example.ui.screens.ApiSecuritySettingsScreen
import com.example.ui.screens.BacktestingScreen
import com.example.ui.screens.ExchangeConnectionScreen
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.IctAnalysisScreen
import com.example.ui.screens.MarketSelectorScreen
import com.example.ui.screens.MultiTimeframeScreen
import com.example.ui.screens.PaperTradingScreen
import com.example.ui.screens.RiskCalculatorScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.screens.StrategySettingsScreen
import com.example.ui.screens.TradeJournalScreen
import com.example.ui.theme.AccentBlue
import com.example.ui.theme.TerminalBackground
import com.example.ui.theme.TerminalSurface
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

object AppRoutes {
    const val SPLASH = "splash"
    const val HOME = "home"
    const val MARKETS = "markets"
    const val ANALYZE = "analyze"
    const val BACKTEST = "backtest"
    const val JOURNAL = "journal"
    const val EXCHANGE = "exchange"
    const val CHART = "chart"
    const val MTF = "mtf"
    const val RISK = "risk"
    const val PAPER_TRADING = "paper_trading"
    const val STRATEGY_SETTINGS = "strategy_settings"
    const val SECURITY_SETTINGS = "security_settings"
    const val HISTORY = "history"
    const val ABOUT = "about"
}

private data class BottomNavTab(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val testTag: String
)

private val bottomTabs = listOf(
    BottomNavTab(AppRoutes.HOME, "Home", Icons.Default.Home, "nav_home"),
    BottomNavTab(AppRoutes.MARKETS, "Markets", Icons.Default.Public, "nav_markets"),
    BottomNavTab(AppRoutes.ANALYZE, "Analyze", Icons.Default.Analytics, "nav_analyze"),
    BottomNavTab(AppRoutes.BACKTEST, "Backtest", Icons.AutoMirrored.Filled.ShowChart, "nav_backtest"),
    BottomNavTab(AppRoutes.JOURNAL, "Journal", Icons.Default.Book, "nav_journal")
)

private val topLevelRoutes = bottomTabs.map { it.route }.toSet()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlaakSeekTerminalApp(viewModel: MainViewModel) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: AppRoutes.SPLASH

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val exchangeStatus by viewModel.exchangeStatus.collectAsStateWithLifecycle()
    val marketsState by viewModel.marketsState.collectAsStateWithLifecycle()
    val analysisState by viewModel.analysisState.collectAsStateWithLifecycle()
    val geminiState by viewModel.geminiState.collectAsStateWithLifecycle()
    val backtestState by viewModel.backtestState.collectAsStateWithLifecycle()
    val riskResult by viewModel.riskResult.collectAsStateWithLifecycle()
    val paperAccount by viewModel.paperAccount.collectAsStateWithLifecycle()
    val paperPositions by viewModel.paperPositions.collectAsStateWithLifecycle()
    val paperTrades by viewModel.paperTrades.collectAsStateWithLifecycle()
    val journalEntries by viewModel.journalEntries.collectAsStateWithLifecycle()
    val journalStats by viewModel.journalStats.collectAsStateWithLifecycle()
    val history by viewModel.analysisHistory.collectAsStateWithLifecycle()
    val backtestRuns by viewModel.backtestRuns.collectAsStateWithLifecycle()
    val bannerMessage by viewModel.statusBanner.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(bannerMessage) {
        bannerMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearBanner()
        }
    }

    val activeProduct = remember(marketsState.products, settings.selectedSymbol) {
        marketsState.products.firstOrNull { it.symbol == settings.selectedSymbol }
    }

    fun navigateTo(route: String) {
        if (route in topLevelRoutes) {
            navController.navigate(route) {
                popUpTo(AppRoutes.HOME) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        } else {
            navController.navigate(route) {
                launchSingleTop = true
            }
        }
    }

    val showBottomBar = currentRoute != AppRoutes.SPLASH
    val showBackTopBar = currentRoute != AppRoutes.SPLASH && currentRoute !in topLevelRoutes

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = TerminalBackground,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (showBackTopBar) {
                TopAppBar(
                    title = {
                        Text(
                            text = screenTitle(currentRoute),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = { navController.popBackStack() }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Navigate back",
                                tint = TextPrimary
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = TerminalSurface,
                        titleContentColor = TextPrimary
                    )
                )
            }
        },
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(containerColor = TerminalSurface) {
                    bottomTabs.forEach { tab ->
                        val selected = currentRoute == tab.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = { navigateTo(tab.route) },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = AccentBlue,
                                selectedTextColor = AccentBlue,
                                unselectedIconColor = TextSecondary,
                                unselectedTextColor = TextSecondary
                            ),
                            modifier = Modifier.testTag(tab.testTag)
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = AppRoutes.SPLASH,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            composable(AppRoutes.SPLASH) {
                SplashScreen(onFinished = {
                    navController.navigate(AppRoutes.HOME) {
                        popUpTo(AppRoutes.SPLASH) { inclusive = true }
                    }
                })
            }

            composable(AppRoutes.HOME) {
                HomeDashboardScreen(
                    settings = settings,
                    exchangeStatus = exchangeStatus,
                    analysisState = analysisState,
                    paperAccount = paperAccount,
                    onRefreshMarket = viewModel::reloadCurrentMarket,
                    onNavigate = ::navigateTo
                )
            }

            composable(AppRoutes.EXCHANGE) {
                ExchangeConnectionScreen(
                    settings = settings,
                    exchangeStatus = exchangeStatus,
                    onUpdateConnection = viewModel::updateExchangeConnection,
                    onTestConnection = {
                        viewModel.refreshMarkets(forceRefresh = true)
                        viewModel.reloadCurrentMarket()
                    }
                )
            }

            composable(AppRoutes.MARKETS) {
                MarketSelectorScreen(
                    state = marketsState,
                    selectedSymbol = settings.selectedSymbol,
                    onQueryChange = { viewModel.updateMarketFilters(query = it) },
                    onCategoryChange = { viewModel.updateMarketFilters(category = it) },
                    onQuoteChange = { viewModel.updateMarketFilters(quote = it) },
                    onRefresh = { viewModel.refreshMarkets(forceRefresh = true) },
                    onSelectProduct = { prod ->
                        viewModel.selectSymbol(prod.symbol)
                        navigateTo(AppRoutes.CHART)
                    }
                )
            }

            composable(AppRoutes.CHART) {
                AdvancedChartScreen(
                    settings = settings,
                    state = analysisState,
                    tickSize = activeProduct?.tickSize ?: 0.5,
                    onSelectTimeframe = viewModel::selectTimeframe,
                    onUpdateOverlays = viewModel::updateOverlays,
                    onReload = viewModel::reloadCurrentMarket,
                    onNavigate = ::navigateTo
                )
            }

            composable(AppRoutes.ANALYZE) {
                IctAnalysisScreen(
                    settings = settings,
                    state = analysisState,
                    geminiState = geminiState,
                    onRunGemini = viewModel::runGeminiInterpretation,
                    onUpdateEditablePlan = viewModel::updateEditableTradePlan,
                    onOpenPaperTrade = viewModel::openSimulatedTrade,
                    onSaveToJournal = viewModel::saveJournalEntry,
                    onNavigate = ::navigateTo
                )
            }

            composable(AppRoutes.MTF) {
                MultiTimeframeScreen(
                    settings = settings,
                    state = analysisState,
                    onNavigate = ::navigateTo
                )
            }

            composable(AppRoutes.RISK) {
                RiskCalculatorScreen(
                    settings = settings,
                    product = activeProduct,
                    plan = analysisState.editablePlan,
                    result = riskResult,
                    onCalculate = viewModel::computeRisk
                )
            }

            composable(AppRoutes.BACKTEST) {
                BacktestingScreen(
                    settings = settings,
                    state = backtestState,
                    pastRuns = backtestRuns,
                    onRunBacktest = viewModel::runBacktest,
                    onNavigate = ::navigateTo
                )
            }

            composable(AppRoutes.PAPER_TRADING) {
                PaperTradingScreen(
                    settings = settings,
                    account = paperAccount,
                    openPositions = paperPositions,
                    closedTrades = paperTrades,
                    tickersBySymbol = marketsState.tickersBySymbol,
                    latestActivePrice = analysisState.liveTicker?.lastPrice ?: analysisState.snapshot?.latestClose,
                    onOpenSimulatedOrder = viewModel::openSimulatedTrade,
                    onClosePosition = viewModel::closePaperPosition,
                    onResetAccount = viewModel::resetPaperAccount
                )
            }

            composable(AppRoutes.JOURNAL) {
                TradeJournalScreen(
                    settings = settings,
                    entries = journalEntries,
                    stats = journalStats,
                    onSaveEntry = viewModel::saveJournalEntry,
                    onDeleteEntry = viewModel::deleteJournalEntry,
                    onNavigate = ::navigateTo
                )
            }

            composable(AppRoutes.STRATEGY_SETTINGS) {
                StrategySettingsScreen(
                    settings = settings,
                    onSave = viewModel::updateStrategyConfig
                )
            }

            composable(AppRoutes.SECURITY_SETTINGS) {
                ApiSecuritySettingsScreen(
                    settings = settings,
                    initialBackendUrl = viewModel.getStoredBackendUrl(),
                    onSaveSecurityConfig = viewModel::saveBackendConfig
                )
            }

            composable(AppRoutes.HISTORY) {
                AnalysisHistoryScreen(
                    history = history,
                    onDeleteItem = viewModel::deleteAnalysisHistoryItem
                )
            }

            composable(AppRoutes.ABOUT) {
                AboutLimitationsScreen()
            }
        }
    }
}

private fun screenTitle(route: String): String = when (route) {
    AppRoutes.EXCHANGE -> "Exchange Connection"
    AppRoutes.CHART -> "Advanced Chart"
    AppRoutes.MTF -> "Multi-Timeframe Analysis"
    AppRoutes.RISK -> "Risk Calculator"
    AppRoutes.PAPER_TRADING -> "Paper Trading (Simulated)"
    AppRoutes.STRATEGY_SETTINGS -> "Strategy Settings"
    AppRoutes.SECURITY_SETTINGS -> "API & Security"
    AppRoutes.HISTORY -> "Analysis History"
    AppRoutes.ABOUT -> "About & Limitations"
    else -> "Blaak Seek AI"
}
