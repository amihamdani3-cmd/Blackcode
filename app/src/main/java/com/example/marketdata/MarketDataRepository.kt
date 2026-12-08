package com.example.marketdata

import com.example.core.Candle
import com.example.core.DeltaRegion
import com.example.core.ExchangeStatus
import com.example.core.MarketDataBatch
import com.example.core.Product
import com.example.core.Ticker
import com.example.core.TimeUtils
import com.example.core.Timeframe
import com.example.database.CachedCandleEntity
import com.example.database.CandleCacheDao
import com.example.exchange.ExchangeMarketDataProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class MarketDataRepository(
    private val provider: ExchangeMarketDataProvider,
    private val candleCacheDao: CandleCacheDao
) {
    private val productMutex = Mutex()
    private var cachedProducts: List<Product> = emptyList()
    private var lastProductsFetchUtc: Long = 0L

    val exchangeStatus: StateFlow<ExchangeStatus> get() = provider.getExchangeStatus()

    suspend fun setRegion(region: DeltaRegion) {
        provider.setRegion(region)
        productMutex.withLock {
            cachedProducts = emptyList()
            lastProductsFetchUtc = 0L
        }
    }

    suspend fun getProducts(forceRefresh: Boolean = false): Result<List<Product>> {
        val now = TimeUtils.nowUtcSec()
        productMutex.withLock {
            if (!forceRefresh && cachedProducts.isNotEmpty() && (now - lastProductsFetchUtc) < 120L) {
                return Result.success(cachedProducts)
            }
        }
        val res = provider.getProducts()
        res.onSuccess { list ->
            productMutex.withLock {
                cachedProducts = list
                lastProductsFetchUtc = TimeUtils.nowUtcSec()
            }
        }
        return res
    }

    suspend fun getAllTickers(): Result<List<Ticker>> = provider.getAllTickers()

    suspend fun getTicker(symbol: String): Result<Ticker> = provider.getTicker(symbol)

    /**
     * Fetches validated OHLCV candles from exchange, falling back to smaller-timeframe aggregation
     * if needed, and persists valid candles to Room for offline/historical inspection.
     * Never fabricates candles; if network is unavailable and cache exists, returns cached batch flagged isFromCache = true.
     */
    suspend fun getCandles(
        symbol: String,
        timeframe: Timeframe,
        candleCount: Int = 250,
        endUtcSec: Long = TimeUtils.nowUtcSec()
    ): Result<MarketDataBatch> {
        val startUtcSec = endUtcSec - (timeframe.seconds * candleCount.toLong())
        return getCandlesInRange(symbol, timeframe, startUtcSec, endUtcSec)
    }

    suspend fun getCandlesInRange(
        symbol: String,
        timeframe: Timeframe,
        startUtcSec: Long,
        endUtcSec: Long
    ): Result<MarketDataBatch> {
        val liveResult = provider.getCandles(symbol, timeframe, startUtcSec, endUtcSec)
        liveResult.onSuccess { batch ->
            if (batch.candles.isNotEmpty()) {
                cacheCandles(symbol, timeframe, batch.candles)
                return Result.success(batch)
            }
        }

        // If requested timeframe returned empty/unsupported, try aggregating from a smaller supported timeframe
        val fallbackSmaller = when (timeframe) {
            Timeframe.M3 -> Timeframe.M1
            Timeframe.H4 -> Timeframe.H1
            Timeframe.W1 -> Timeframe.D1
            else -> null
        }
        if (fallbackSmaller != null) {
            val smallerRes = provider.getCandles(symbol, fallbackSmaller, startUtcSec, endUtcSec)
            smallerRes.onSuccess { smallBatch ->
                val aggregated = CandleValidator.aggregateCandles(smallBatch.candles, timeframe)
                if (aggregated.isNotEmpty()) {
                    val aggBatch = CandleValidator.buildBatch(
                        exchangeId = provider.exchangeId,
                        symbol = symbol,
                        timeframe = timeframe,
                        rawCandles = aggregated,
                        fetchedAtUtcSec = TimeUtils.nowUtcSec(),
                        isFromCache = false
                    )
                    cacheCandles(symbol, timeframe, aggBatch.candles)
                    return Result.success(aggBatch)
                }
            }
        }

        // Offline / error fallback: check Room historical cache
        val cached = candleCacheDao.getCandles(provider.exchangeId, symbol, timeframe.apiCode)
            .filter { it.timestampEpochSec in startUtcSec..endUtcSec || cachedOnlyRangeFallback(startUtcSec, endUtcSec) }
            .map {
                Candle(
                    timestampEpochSec = it.timestampEpochSec,
                    open = it.open,
                    high = it.high,
                    low = it.low,
                    close = it.close,
                    volume = it.volume,
                    isClosed = true,
                    isAggregated = it.isAggregated
                )
            }
        if (cached.isNotEmpty()) {
            val cachedBatch = CandleValidator.buildBatch(
                exchangeId = provider.exchangeId,
                symbol = symbol,
                timeframe = timeframe,
                rawCandles = cached,
                fetchedAtUtcSec = TimeUtils.nowUtcSec(),
                isFromCache = true
            )
            return Result.success(
                cachedBatch.copy(
                    validationWarnings = listOf("Live feed unavailable; displaying locally cached historical candles.") + cachedBatch.validationWarnings
                )
            )
        }

        return liveResult
    }

    private fun cachedOnlyRangeFallback(start: Long, end: Long): Boolean = end - start <= 86_400L * 365L

    private suspend fun cacheCandles(symbol: String, timeframe: Timeframe, candles: List<Candle>) {
        val now = TimeUtils.nowUtcSec()
        val entities = candles.takeLast(1500).map { c ->
            CachedCandleEntity(
                exchangeId = provider.exchangeId,
                symbol = symbol,
                timeframeCode = timeframe.apiCode,
                timestampEpochSec = c.timestampEpochSec,
                open = c.open,
                high = c.high,
                low = c.low,
                close = c.close,
                volume = c.volume,
                isAggregated = c.isAggregated,
                cachedAtUtcSec = now
            )
        }
        candleCacheDao.upsertCandles(entities)
    }

    fun subscribeTicker(symbol: String): Flow<Ticker> = provider.subscribeTicker(symbol)

    fun subscribeCandles(symbol: String, timeframe: Timeframe): Flow<Candle> =
        provider.subscribeCandles(symbol, timeframe)
}
