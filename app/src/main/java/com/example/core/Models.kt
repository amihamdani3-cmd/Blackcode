package com.example.core

import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

enum class Timeframe(
    val apiCode: String,
    val label: String,
    val seconds: Long
) {
    M1("1m", "1m", 60L),
    M3("3m", "3m", 180L),
    M5("5m", "5m", 300L),
    M15("15m", "15m", 900L),
    M30("30m", "30m", 1800L),
    H1("1h", "1H", 3600L),
    H4("4h", "4H", 14_400L),
    D1("1d", "1D", 86_400L),
    W1("1w", "1W", 604_800L);

    companion object {
        fun fromCode(code: String): Timeframe =
            entries.firstOrNull { it.apiCode.equals(code, ignoreCase = true) || it.label.equals(code, ignoreCase = true) }
                ?: M15
    }
}

enum class ConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED_REST,
    CONNECTED_WS_LIVE,
    DEGRADED,
    ERROR
}

enum class DeltaRegion(val label: String, val restBaseUrl: String, val wsUrl: String) {
    INDIA("Delta Exchange India", "https://api.india.delta.exchange/", "wss://socket.india.delta.exchange"),
    GLOBAL("Delta Exchange Global", "https://api.delta.exchange/", "wss://socket.delta.exchange")
}

data class Product(
    val id: Long,
    val symbol: String,
    val description: String,
    val contractType: String,
    val state: String,
    val tradingStatus: String,
    val baseAsset: String,
    val quoteAsset: String,
    val settlingAsset: String,
    val contractValue: Double,
    val tickSize: Double,
    val initialMarginPct: Double,
    val maxLeverage: Double,
    val takerFeePct: Double = 0.0005,
    val makerFeePct: Double = 0.0002
) {
    val isAvailable: Boolean
        get() = state.equals("live", ignoreCase = true) || tradingStatus.equals("operational", ignoreCase = true)

    val categoryLabel: String
        get() = when {
            contractType.contains("perpetual", ignoreCase = true) -> "Perpetual"
            contractType.contains("future", ignoreCase = true) -> "Futures"
            contractType.contains("call", ignoreCase = true) -> "Call Option"
            contractType.contains("put", ignoreCase = true) -> "Put Option"
            contractType.contains("spot", ignoreCase = true) -> "Spot"
            else -> contractType.replace('_', ' ').replaceFirstChar { it.uppercase() }
        }
}

data class Ticker(
    val symbol: String,
    val lastPrice: Double,
    val markPrice: Double,
    val spotPrice: Double?,
    val open24h: Double?,
    val high24h: Double?,
    val low24h: Double?,
    val volume24h: Double,
    val turnoverUsd: Double?,
    val openInterest: Double?,
    val timestampEpochSec: Long,
    val source: String
) {
    val change24hPct: Double?
        get() = open24h?.takeIf { it > 0.0 }?.let { ((lastPrice - it) / it) * 100.0 }
}

data class Candle(
    val timestampEpochSec: Long, // UTC epoch seconds (candle open time)
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Double,
    val isClosed: Boolean = true,
    val isAggregated: Boolean = false
) {
    val isBullish: Boolean get() = close >= open
    val bodyHigh: Double get() = maxOf(open, close)
    val bodyLow: Double get() = minOf(open, close)
    val range: Double get() = (high - low).coerceAtLeast(0.0)
    val bodySize: Double get() = abs(close - open)
}

data class ExchangeStatus(
    val exchangeId: String,
    val exchangeName: String,
    val region: DeltaRegion,
    val connectionState: ConnectionState,
    val lastSyncUtcSec: Long?,
    val latencyMs: Long?,
    val rateLimitRemaining: Int?,
    val message: String,
    val isStale: Boolean
)

data class MarketDataBatch(
    val exchangeId: String,
    val symbol: String,
    val timeframe: Timeframe,
    val candles: List<Candle>,
    val fetchedAtUtcSec: Long,
    val validationWarnings: List<String>,
    val missingGapCount: Int,
    val duplicateCount: Int,
    val invalidCount: Int,
    val isFromCache: Boolean = false
)

enum class Bias { BULLISH, BEARISH, NEUTRAL }
enum class TradeDecision { BUY, SELL, NO_TRADE }
enum class SetupStatus { FORMING, CONFIRMED, INVALIDATED, NO_CLEAR_SETUP }

object TimeUtils {
    private val utcFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'", Locale.US)
        .withZone(ZoneOffset.UTC)
    private val isoUtcFormatter = DateTimeFormatter.ISO_INSTANT

    fun formatUtc(epochSec: Long): String =
        utcFormatter.format(Instant.ofEpochSecond(epochSec))

    fun formatIsoUtc(epochSec: Long): String =
        isoUtcFormatter.format(Instant.ofEpochSecond(epochSec))

    fun formatLocal(epochSec: Long, zoneIdStr: String? = null): String {
        val zone = runCatching {
            if (zoneIdStr.isNullOrBlank()) ZoneId.systemDefault() else ZoneId.of(zoneIdStr)
        }.getOrElse { ZoneId.systemDefault() }
        val zdt = ZonedDateTime.ofInstant(Instant.ofEpochSecond(epochSec), zone)
        val abbr = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm z", Locale.US)
        return abbr.format(zdt)
    }

    fun formatShortAxis(epochSec: Long, timeframe: Timeframe, zoneIdStr: String? = null): String {
        val zone = runCatching {
            if (zoneIdStr.isNullOrBlank()) ZoneId.systemDefault() else ZoneId.of(zoneIdStr)
        }.getOrElse { ZoneId.systemDefault() }
        val zdt = ZonedDateTime.ofInstant(Instant.ofEpochSecond(epochSec), zone)
        val pattern = when (timeframe) {
            Timeframe.D1, Timeframe.W1 -> "MM/dd"
            Timeframe.H4, Timeframe.H1 -> "MM/dd HH:mm"
            else -> "HH:mm"
        }
        return DateTimeFormatter.ofPattern(pattern, Locale.US).format(zdt)
    }

    fun nowUtcSec(): Long = Instant.now().epochSecond
}

object PriceFormatter {
    fun formatPrice(price: Double?, tickSize: Double = 0.01): String {
        if (price == null || !price.isFinite()) return "--"
        val decimals = when {
            tickSize >= 1.0 -> 1
            tickSize >= 0.1 -> 2
            tickSize >= 0.01 -> 2
            tickSize >= 0.001 -> 3
            tickSize >= 0.0001 -> 4
            else -> 5
        }
        return String.format(Locale.US, "%.${decimals}f", price)
    }

    fun formatCompact(value: Double): String {
        val absV = abs(value)
        return when {
            absV >= 1_000_000_000 -> String.format(Locale.US, "%.2fB", value / 1_000_000_000)
            absV >= 1_000_000 -> String.format(Locale.US, "%.2fM", value / 1_000_000)
            absV >= 1_000 -> String.format(Locale.US, "%.2fK", value / 1_000)
            else -> String.format(Locale.US, "%.2f", value)
        }
    }

    fun formatPct(pct: Double?): String {
        if (pct == null || !pct.isFinite()) return "--"
        val sign = if (pct > 0) "+" else ""
        return "$sign${String.format(Locale.US, "%.2f", pct)}%"
    }
}
