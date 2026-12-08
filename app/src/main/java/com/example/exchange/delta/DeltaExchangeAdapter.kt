package com.example.exchange.delta

import android.util.Log
import com.example.core.Candle
import com.example.core.ConnectionState
import com.example.core.DeltaRegion
import com.example.core.ExchangeStatus
import com.example.core.MarketDataBatch
import com.example.core.Product
import com.example.core.Ticker
import com.example.core.TimeUtils
import com.example.core.Timeframe
import com.example.exchange.ExchangeMarketDataProvider
import com.example.marketdata.CandleValidator
import com.example.security.LogSanitizer
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.math.min

private const val TAG = "DeltaExchangeAdapter"
private const val MAX_CANDLES_PER_REQUEST = 1800L

class DeltaExchangeAdapter(
    initialRegion: DeltaRegion = DeltaRegion.INDIA
) : ExchangeMarketDataProvider {

    override val exchangeId: String = "delta_exchange"
    override val exchangeName: String = "Delta Exchange"

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    @Volatile
    private var currentRegion: DeltaRegion = initialRegion

    @Volatile
    private var apiService: DeltaApiService = buildService(initialRegion)

    private val _status = MutableStateFlow(
        ExchangeStatus(
            exchangeId = exchangeId,
            exchangeName = exchangeName,
            region = initialRegion,
            connectionState = ConnectionState.DISCONNECTED,
            lastSyncUtcSec = null,
            latencyMs = null,
            rateLimitRemaining = null,
            message = "Initialized in public market-data mode",
            isStale = true
        )
    )

    override fun getExchangeStatus(): StateFlow<ExchangeStatus> = _status.asStateFlow()

    override suspend fun setRegion(region: DeltaRegion) {
        if (region != currentRegion) {
            currentRegion = region
            apiService = buildService(region)
            updateStatus(
                state = ConnectionState.DISCONNECTED,
                message = "Switched endpoint to ${region.label}",
                isStale = true
            )
        }
    }

    private fun buildService(region: DeltaRegion): DeltaApiService =
        Retrofit.Builder()
            .baseUrl(region.restBaseUrl)
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(DeltaApiService::class.java)

    override fun supportedTimeframes(): List<Timeframe> = Timeframe.entries

    override suspend fun getProducts(): Result<List<Product>> = executeWithRetry {
        val started = System.currentTimeMillis()
        val response = apiService.getProducts()
        val latency = System.currentTimeMillis() - started
        val remaining = response.headers()["X-RateLimit-Remaining"]?.toIntOrNull()
        val body = response.body()
        if (!response.isSuccessful || body == null || !body.success) {
            val errMsg = "Delta products API error HTTP ${response.code()}"
            updateStatus(ConnectionState.ERROR, errMsg, latency, remaining, isStale = true)
            throw IOException(errMsg)
        }
        val products = body.result.orEmpty()
            .filter { it.symbol.isNotBlank() }
            .map { dto ->
                val initialMargin = dto.initialMargin?.toDoubleOrNull() ?: 10.0
                val maxLev = if (initialMargin > 0.0) (100.0 / initialMargin) else (dto.defaultLeverage?.toDoubleOrNull() ?: 10.0)
                Product(
                    id = dto.id,
                    symbol = dto.symbol,
                    description = dto.description ?: dto.symbol,
                    contractType = dto.contractType ?: "perpetual_futures",
                    state = dto.state ?: "unknown",
                    tradingStatus = dto.tradingStatus ?: "unknown",
                    baseAsset = dto.underlyingAsset?.symbol ?: dto.symbol.take(3),
                    quoteAsset = dto.quotingAsset?.symbol ?: "USD",
                    settlingAsset = dto.settlingAsset?.symbol ?: "USD",
                    contractValue = dto.contractValue?.toDoubleOrNull() ?: 0.001,
                    tickSize = dto.tickSize?.toDoubleOrNull() ?: 0.5,
                    initialMarginPct = initialMargin,
                    maxLeverage = maxLev,
                    takerFeePct = dto.takerCommissionRate?.toDoubleOrNull() ?: 0.0005,
                    makerFeePct = dto.makerCommissionRate?.toDoubleOrNull() ?: 0.0002
                )
            }
            .sortedWith(compareByDescending<Product> { it.isAvailable }.thenBy { it.symbol })

        updateStatus(
            state = ConnectionState.CONNECTED_REST,
            message = "Loaded ${products.size} products from ${currentRegion.label}",
            latencyMs = latency,
            rateLimitRemaining = remaining,
            isStale = false
        )
        products
    }

    override suspend fun getAllTickers(): Result<List<Ticker>> = executeWithRetry {
        val started = System.currentTimeMillis()
        val response = apiService.getAllTickers()
        val latency = System.currentTimeMillis() - started
        val remaining = response.headers()["X-RateLimit-Remaining"]?.toIntOrNull()
        val body = response.body()
        if (!response.isSuccessful || body == null || !body.success) {
            val errMsg = "Delta tickers API error HTTP ${response.code()}"
            updateStatus(ConnectionState.ERROR, errMsg, latency, remaining, isStale = true)
            throw IOException(errMsg)
        }
        val tickers = body.result.orEmpty().mapNotNull { it.toDomain(currentRegion) }
        updateStatus(
            state = ConnectionState.CONNECTED_REST,
            message = "Synced ${tickers.size} live tickers",
            latencyMs = latency,
            rateLimitRemaining = remaining,
            isStale = false
        )
        tickers
    }

    override suspend fun getTicker(symbol: String): Result<Ticker> = executeWithRetry {
        val started = System.currentTimeMillis()
        val response = apiService.getTicker(symbol)
        val latency = System.currentTimeMillis() - started
        val remaining = response.headers()["X-RateLimit-Remaining"]?.toIntOrNull()
        val body = response.body()
        if (!response.isSuccessful || body == null || !body.success || body.result == null) {
            val errMsg = "Delta ticker API error for $symbol (HTTP ${response.code()})"
            updateStatus(ConnectionState.DEGRADED, errMsg, latency, remaining, isStale = true)
            throw IOException(errMsg)
        }
        val ticker = body.result.toDomain(currentRegion)
            ?: throw IOException("Malformed ticker payload for $symbol")
        updateStatus(
            state = ConnectionState.CONNECTED_REST,
            message = "Synced $symbol ticker",
            latencyMs = latency,
            rateLimitRemaining = remaining,
            isStale = false
        )
        ticker
    }

    override suspend fun getCandles(
        symbol: String,
        timeframe: Timeframe,
        startUtcSec: Long,
        endUtcSec: Long
    ): Result<MarketDataBatch> = executeWithRetry {
        val started = System.currentTimeMillis()
        val safeEnd = maxOf(endUtcSec, startUtcSec + timeframe.seconds)
        val totalWindowSec = safeEnd - startUtcSec
        val maxWindowPerCall = timeframe.seconds * MAX_CANDLES_PER_REQUEST

        val collected = mutableListOf<Candle>()
        var cursorStart = startUtcSec
        var lastRemaining: Int? = null

        while (cursorStart < safeEnd) {
            val cursorEnd = min(safeEnd, cursorStart + maxWindowPerCall)
            val response = apiService.getHistoryCandles(
                symbol = symbol,
                resolution = timeframe.apiCode,
                start = cursorStart,
                end = cursorEnd
            )
            lastRemaining = response.headers()["X-RateLimit-Remaining"]?.toIntOrNull()

            if (response.code() == 429) {
                throw RateLimitException("Delta rate limit exceeded (HTTP 429)")
            }
            val body = response.body()
            if (!response.isSuccessful || body == null || !body.success) {
                throw IOException("Delta candles HTTP ${response.code()} for $symbol ${timeframe.apiCode}")
            }
            val chunk = body.result.orEmpty().map { dto ->
                Candle(
                    timestampEpochSec = normalizeEpochSeconds(dto.time),
                    open = dto.open,
                    high = dto.high,
                    low = dto.low,
                    close = dto.close,
                    volume = dto.volume,
                    isClosed = true,
                    isAggregated = false
                )
            }
            collected.addAll(chunk)
            if (cursorEnd >= safeEnd || totalWindowSec <= maxWindowPerCall) break
            cursorStart = cursorEnd
        }

        val latency = System.currentTimeMillis() - started
        val batch = CandleValidator.buildBatch(
            exchangeId = exchangeId,
            symbol = symbol,
            timeframe = timeframe,
            rawCandles = collected,
            fetchedAtUtcSec = TimeUtils.nowUtcSec(),
            isFromCache = false
        )

        updateStatus(
            state = ConnectionState.CONNECTED_REST,
            message = "Loaded ${batch.candles.size} ${timeframe.label} candles for $symbol",
            latencyMs = latency,
            rateLimitRemaining = lastRemaining,
            isStale = false
        )
        batch
    }

    override fun subscribeTicker(symbol: String): Flow<Ticker> = callbackFlow {
        var closedByCollector = false
        var activeSocket: WebSocket? = null
        val job = launch {
            var attempt = 0
            while (isActive && !closedByCollector) {
                val connected = awaitWebSocketSession(
                    channelName = "v2/ticker",
                    symbol = symbol,
                    onOpenSocket = { ws ->
                        activeSocket = ws
                        attempt = 0
                        val sub = JSONObject().apply {
                            put("type", "subscribe")
                            put("payload", JSONObject().apply {
                                put("channels", JSONArray().apply {
                                    put(JSONObject().apply {
                                        put("name", "v2/ticker")
                                        put("symbols", JSONArray().put(symbol))
                                    })
                                })
                            })
                        }
                        ws.send(sub.toString())
                        updateStatus(ConnectionState.CONNECTED_WS_LIVE, "Live WS ticker: $symbol", isStale = false)
                    },
                    onJsonMessage = { json ->
                        if (json.optString("type") == "v2/ticker" && json.optString("symbol") == symbol) {
                            val closePx = json.optDouble("close", Double.NaN)
                            val markPx = json.optString("mark_price").toDoubleOrNull() ?: closePx
                            if (closePx.isFinite() && closePx > 0.0) {
                                val ticker = Ticker(
                                    symbol = symbol,
                                    lastPrice = closePx,
                                    markPrice = markPx,
                                    spotPrice = json.optString("spot_price").toDoubleOrNull(),
                                    open24h = json.optDouble("open", Double.NaN).takeIf { it.isFinite() },
                                    high24h = json.optDouble("high", Double.NaN).takeIf { it.isFinite() },
                                    low24h = json.optDouble("low", Double.NaN).takeIf { it.isFinite() },
                                    volume24h = json.optDouble("volume", 0.0),
                                    turnoverUsd = json.optDouble("turnover_usd", Double.NaN).takeIf { it.isFinite() },
                                    openInterest = json.optString("oi").toDoubleOrNull(),
                                    timestampEpochSec = normalizeEpochSeconds(json.optLong("timestamp", TimeUtils.nowUtcSec())),
                                    source = "${currentRegion.label} WS"
                                )
                                trySend(ticker)
                            }
                        }
                    }
                )
                if (!connected && isActive && !closedByCollector) {
                    attempt++
                    val backoffMs = min(30_000L, 1_000L * (1L shl min(attempt, 5)))
                    updateStatus(ConnectionState.DEGRADED, "WS reconnecting in ${backoffMs / 1000}s...", isStale = false)
                    delay(backoffMs)
                }
            }
        }
        awaitClose {
            closedByCollector = true
            activeSocket?.close(1000, "Collector cancelled")
            job.cancel()
        }
    }

    override fun subscribeCandles(symbol: String, timeframe: Timeframe): Flow<Candle> = callbackFlow {
        var closedByCollector = false
        var activeSocket: WebSocket? = null
        val channelName = "candlestick_${timeframe.apiCode}"

        val job = launch {
            var attempt = 0
            while (isActive && !closedByCollector) {
                val connected = awaitWebSocketSession(
                    channelName = channelName,
                    symbol = symbol,
                    onOpenSocket = { ws ->
                        activeSocket = ws
                        attempt = 0
                        val sub = JSONObject().apply {
                            put("type", "subscribe")
                            put("payload", JSONObject().apply {
                                put("channels", JSONArray().apply {
                                    put(JSONObject().apply {
                                        put("name", channelName)
                                        put("symbols", JSONArray().put(symbol))
                                    })
                                })
                            })
                        }
                        ws.send(sub.toString())
                        updateStatus(
                            ConnectionState.CONNECTED_WS_LIVE,
                            "Live WS $symbol ${timeframe.label}",
                            isStale = false
                        )
                    },
                    onJsonMessage = { json ->
                        if (json.optString("type") == channelName && json.optString("sy") == symbol) {
                            val o = json.optDouble("o", Double.NaN)
                            val h = json.optDouble("h", Double.NaN)
                            val l = json.optDouble("l", Double.NaN)
                            val c = json.optDouble("c", Double.NaN)
                            val v = json.optDouble("v", 0.0)
                            val cst = json.optLong("cst", 0L)
                            val candle = Candle(
                                timestampEpochSec = normalizeEpochSeconds(cst),
                                open = o,
                                high = h,
                                low = l,
                                close = c,
                                volume = v,
                                isClosed = false,
                                isAggregated = false
                            )
                            if (CandleValidator.isValidOhlcv(candle)) {
                                trySend(candle)
                            }
                        }
                    }
                )
                if (!connected && isActive && !closedByCollector) {
                    attempt++
                    val backoffMs = min(30_000L, 1_000L * (1L shl min(attempt, 5)))
                    updateStatus(ConnectionState.DEGRADED, "WS candle stream retry in ${backoffMs / 1000}s...", isStale = false)
                    delay(backoffMs)
                }
            }
        }
        awaitClose {
            closedByCollector = true
            activeSocket?.close(1000, "Collector cancelled")
            job.cancel()
        }
    }

    private suspend fun awaitWebSocketSession(
        channelName: String,
        symbol: String,
        onOpenSocket: (WebSocket) -> Unit,
        onJsonMessage: (JSONObject) -> Unit
    ): Boolean = kotlinx.coroutines.suspendCancellableCoroutine { cont ->
        val request = Request.Builder().url(currentRegion.wsUrl).build()
        val ws = okHttpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: okhttp3.Response) {
                onOpenSocket(webSocket)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                runCatching { JSONObject(text) }.onSuccess(onJsonMessage)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (cont.isActive) cont.resumeWith(Result.success(false))
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: okhttp3.Response?) {
                Log.w(TAG, "WS failure ($channelName $symbol): ${LogSanitizer.redact(t.message.orEmpty())}")
                if (cont.isActive) cont.resumeWith(Result.success(false))
            }
        })
        cont.invokeOnCancellation {
            ws.close(1000, "Coroutine cancelled")
        }
    }

    private suspend fun <T> executeWithRetry(
        maxAttempts: Int = 3,
        block: suspend () -> T
    ): Result<T> {
        var attempt = 0
        var lastError: Throwable? = null
        while (attempt < maxAttempts) {
            try {
                return Result.success(block())
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: RateLimitException) {
                lastError = e
                attempt++
                val delayMs = 1_500L * (1L shl attempt)
                Log.w(TAG, "Rate limited, backing off ${delayMs}ms")
                delay(delayMs)
            } catch (e: Exception) {
                lastError = e
                attempt++
                if (attempt >= maxAttempts) break
                val delayMs = 600L * (1L shl attempt)
                Log.w(TAG, "Delta request attempt $attempt failed: ${LogSanitizer.redact(e.message.orEmpty())}")
                delay(delayMs)
            }
        }
        val safeMsg = LogSanitizer.redact(lastError?.message ?: "Delta Exchange request failed")
        updateStatus(ConnectionState.ERROR, safeMsg, isStale = true)
        return Result.failure(lastError ?: IOException(safeMsg))
    }

    private fun updateStatus(
        state: ConnectionState,
        message: String,
        latencyMs: Long? = _status.value.latencyMs,
        rateLimitRemaining: Int? = _status.value.rateLimitRemaining,
        isStale: Boolean
    ) {
        _status.value = ExchangeStatus(
            exchangeId = exchangeId,
            exchangeName = exchangeName,
            region = currentRegion,
            connectionState = state,
            lastSyncUtcSec = if (!isStale) TimeUtils.nowUtcSec() else _status.value.lastSyncUtcSec,
            latencyMs = latencyMs,
            rateLimitRemaining = rateLimitRemaining,
            message = message,
            isStale = isStale
        )
    }

    private fun DeltaTickerDto.toDomain(region: DeltaRegion): Ticker? {
        val sym = symbol?.takeIf { it.isNotBlank() } ?: return null
        val last = close ?: markPrice?.toDoubleOrNull() ?: return null
        val mark = markPrice?.toDoubleOrNull() ?: last
        return Ticker(
            symbol = sym,
            lastPrice = last,
            markPrice = mark,
            spotPrice = spotPrice?.toDoubleOrNull(),
            open24h = open,
            high24h = high,
            low24h = low,
            volume24h = volume ?: 0.0,
            turnoverUsd = turnoverUsd ?: turnover,
            openInterest = oi?.toDoubleOrNull(),
            timestampEpochSec = normalizeEpochSeconds(timestamp ?: TimeUtils.nowUtcSec()),
            source = "${region.label} REST"
        )
    }

    companion object {
        fun normalizeEpochSeconds(rawTimestamp: Long): Long = when {
            rawTimestamp > 10_000_000_000_000L -> rawTimestamp / 1_000_000L // microseconds
            rawTimestamp > 10_000_000_000L -> rawTimestamp / 1_000L        // milliseconds
            else -> rawTimestamp                                           // seconds
        }
    }
}

private class RateLimitException(message: String) : IOException(message)
