package com.example.exchange.delta

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

@JsonClass(generateAdapter = true)
data class DeltaProductsResponse(
    @Json(name = "success") val success: Boolean = false,
    @Json(name = "result") val result: List<DeltaProductDto>? = null
)

@JsonClass(generateAdapter = true)
data class DeltaAssetDto(
    @Json(name = "id") val id: Long? = null,
    @Json(name = "symbol") val symbol: String? = null,
    @Json(name = "precision") val precision: Int? = null
)

@JsonClass(generateAdapter = true)
data class DeltaProductDto(
    @Json(name = "id") val id: Long = 0L,
    @Json(name = "symbol") val symbol: String = "",
    @Json(name = "description") val description: String? = null,
    @Json(name = "contract_type") val contractType: String? = null,
    @Json(name = "state") val state: String? = null,
    @Json(name = "trading_status") val tradingStatus: String? = null,
    @Json(name = "contract_value") val contractValue: String? = null,
    @Json(name = "tick_size") val tickSize: String? = null,
    @Json(name = "initial_margin") val initialMargin: String? = null,
    @Json(name = "taker_commission_rate") val takerCommissionRate: String? = null,
    @Json(name = "maker_commission_rate") val makerCommissionRate: String? = null,
    @Json(name = "default_leverage") val defaultLeverage: String? = null,
    @Json(name = "underlying_asset") val underlyingAsset: DeltaAssetDto? = null,
    @Json(name = "quoting_asset") val quotingAsset: DeltaAssetDto? = null,
    @Json(name = "settling_asset") val settlingAsset: DeltaAssetDto? = null
)

@JsonClass(generateAdapter = true)
data class DeltaTickersResponse(
    @Json(name = "success") val success: Boolean = false,
    @Json(name = "result") val result: List<DeltaTickerDto>? = null
)

@JsonClass(generateAdapter = true)
data class DeltaSingleTickerResponse(
    @Json(name = "success") val success: Boolean = false,
    @Json(name = "result") val result: DeltaTickerDto? = null
)

@JsonClass(generateAdapter = true)
data class DeltaTickerDto(
    @Json(name = "symbol") val symbol: String? = null,
    @Json(name = "product_id") val productId: Long? = null,
    @Json(name = "contract_type") val contractType: String? = null,
    @Json(name = "open") val open: Double? = null,
    @Json(name = "high") val high: Double? = null,
    @Json(name = "low") val low: Double? = null,
    @Json(name = "close") val close: Double? = null,
    @Json(name = "mark_price") val markPrice: String? = null,
    @Json(name = "spot_price") val spotPrice: String? = null,
    @Json(name = "volume") val volume: Double? = null,
    @Json(name = "turnover") val turnover: Double? = null,
    @Json(name = "turnover_usd") val turnoverUsd: Double? = null,
    @Json(name = "oi") val oi: String? = null,
    @Json(name = "timestamp") val timestamp: Long? = null
)

@JsonClass(generateAdapter = true)
data class DeltaCandlesResponse(
    @Json(name = "success") val success: Boolean = false,
    @Json(name = "result") val result: List<DeltaCandleDto>? = null
)

@JsonClass(generateAdapter = true)
data class DeltaCandleDto(
    @Json(name = "time") val time: Long = 0L,
    @Json(name = "open") val open: Double = 0.0,
    @Json(name = "high") val high: Double = 0.0,
    @Json(name = "low") val low: Double = 0.0,
    @Json(name = "close") val close: Double = 0.0,
    @Json(name = "volume") val volume: Double = 0.0
)

interface DeltaApiService {
    @GET("v2/products")
    suspend fun getProducts(): Response<DeltaProductsResponse>

    @GET("v2/tickers")
    suspend fun getAllTickers(): Response<DeltaTickersResponse>

    @GET("v2/tickers/{symbol}")
    suspend fun getTicker(@Path("symbol") symbol: String): Response<DeltaSingleTickerResponse>

    @GET("v2/history/candles")
    suspend fun getHistoryCandles(
        @Query("symbol") symbol: String,
        @Query("resolution") resolution: String,
        @Query("start") start: Long,
        @Query("end") end: Long
    ): Response<DeltaCandlesResponse>
}
