package com.example.app

import android.content.Context
import com.example.analysis.AnalysisDecisionEngine
import com.example.analysis.MultiTimeframeEngine
import com.example.backtesting.BacktestingEngine
import com.example.database.AppDatabase
import com.example.exchange.ExchangeMarketDataProvider
import com.example.exchange.delta.DeltaExchangeAdapter
import com.example.gemini.GeminiAnalysisService
import com.example.ict.IctEngine
import com.example.journal.JournalRepository
import com.example.marketdata.MarketDataRepository
import com.example.papertrading.PaperTradingRepository
import com.example.security.KeystoreSecretVault
import com.example.settings.SettingsRepository

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: AppDatabase by lazy { AppDatabase.getInstance(appContext) }
    val secretVault: KeystoreSecretVault by lazy { KeystoreSecretVault(appContext) }
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(appContext, secretVault) }

    val exchangeProvider: ExchangeMarketDataProvider by lazy { DeltaExchangeAdapter() }
    val marketDataRepository: MarketDataRepository by lazy {
        MarketDataRepository(exchangeProvider, database.candleCacheDao())
    }

    val ictEngine: IctEngine by lazy { IctEngine() }
    val mtfEngine: MultiTimeframeEngine by lazy { MultiTimeframeEngine() }
    val decisionEngine: AnalysisDecisionEngine by lazy { AnalysisDecisionEngine() }
    val geminiService: GeminiAnalysisService by lazy { GeminiAnalysisService() }
    val backtestingEngine: BacktestingEngine by lazy { BacktestingEngine(ictEngine, decisionEngine) }

    val paperTradingRepository: PaperTradingRepository by lazy {
        PaperTradingRepository(database.paperTradingDao())
    }
    val journalRepository: JournalRepository by lazy {
        JournalRepository(database.journalDao())
    }
}
