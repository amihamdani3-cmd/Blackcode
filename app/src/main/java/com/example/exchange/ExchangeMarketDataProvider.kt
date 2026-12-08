package com.example.exchange

import com.example.core.Candle
import com.example.core.DeltaRegion
import com.example.core.ExchangeStatus
import com.example.core.MarketDataBatch
import com.example.core.Product
import com.example.core.Ticker
import com.example.core.Timeframe
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Exchange-agnostic market data contract.
 * New exchanges (e.g., Binance, Bybit, OKX, CME data bridges) implement this interface
 * without touching ICT algorithms, backtesting, or UI modules.
 */
interface ExchangeMarketDataProvider {
    val exchangeId: String
    val exchangeName: String

    fun getExchangeStatus(): StateFlow<ExchangeStatus>
    suspend fun setRegion(region: DeltaRegion)
    suspend fun getProducts(): Result<List<Product>>
    suspend fun getAllTickers(): Result<List<Ticker>>
    suspend fun getTicker(symbol: String): Result<Ticker>
    suspend fun getCandles(
        symbol: String,
        timeframe: Timeframe,
        startUtcSec: Long,
        endUtcSec: Long
    ): Result<MarketDataBatch>

    fun subscribeTicker(symbol: String): Flow<Ticker>
    fun subscribeCandles(symbol: String, timeframe: Timeframe): Flow<Candle>
    fun supportedTimeframes(): List<Timeframe>
}
