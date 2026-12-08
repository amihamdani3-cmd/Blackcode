package com.example.ict

import com.example.core.Candle
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

object SessionAnalyzer {

    /**
     * Computes DST-aware session liquidity ranges using IANA ZoneId (default America/New_York).
     * Explicitly treats 24/7 crypto markets neutrally without assuming traditional market closures.
     */
    fun analyzeSessions(
        candles: List<Candle>,
        config: IctConfig,
        asOfUtcSec: Long
    ): Pair<List<SessionRangeInfo>, List<IctDetection>> {
        if (candles.isEmpty()) return emptyList<SessionRangeInfo>() to emptyList()

        val zone = runCatching { ZoneId.of(config.displayTimeZoneId) }
            .getOrElse { ZoneId.of("America/New_York") }
        val nowZdt = ZonedDateTime.ofInstant(Instant.ofEpochSecond(asOfUtcSec), zone)
        val isDst = zone.rules.isDaylightSavings(Instant.ofEpochSecond(asOfUtcSec))

        val dayStart = nowZdt.toLocalDate().atStartOfDay(zone)
        val midnightOpenUtc = dayStart.toEpochSecond()
        val midnightCandle = candles.firstOrNull { it.timestampEpochSec >= midnightOpenUtc }
        val midnightOpenPrice = midnightCandle?.open

        val sessionDefs = buildList {
            // Asian Session typically spans previous evening 20:00 to 00:00 in NYT
            val asiaStart = dayStart.minusDays(1).withHour(config.asiaStartHourLocal)
            val asiaEnd = dayStart.withHour(config.asiaEndHourLocal).let {
                if (config.asiaEndHourLocal <= config.asiaStartHourLocal) it else asiaStart.plusHours((config.asiaEndHourLocal - config.asiaStartHourLocal).toLong())
            }
            add(Triple("Asian Session", asiaStart.toEpochSecond(), asiaEnd.toEpochSecond()))

            if (config.londonOpenKillzoneEnabled) {
                val lonStart = dayStart.withHour(config.londonStartHourLocal)
                val lonEnd = dayStart.withHour(config.londonEndHourLocal)
                add(Triple("London Open Killzone", lonStart.toEpochSecond(), lonEnd.toEpochSecond()))
            }

            if (config.nyOpenKillzoneEnabled) {
                val nyStart = dayStart.withHour(config.nyStartHourLocal)
                val nyEnd = dayStart.withHour(config.nyEndHourLocal)
                add(Triple("NY Open Killzone", nyStart.toEpochSecond(), nyEnd.toEpochSecond()))
            }
        }

        val sessionInfos = mutableListOf<SessionRangeInfo>()
        val detections = mutableListOf<IctDetection>()

        for ((name, startSec, endSec) in sessionDefs) {
            val inSession = candles.filter { it.timestampEpochSec in startSec until endSec }
            val high = inSession.maxOfOrNull { it.high }
            val low = inSession.minOfOrNull { it.low }
            val active = asOfUtcSec in startSec until endSec

            var judasNote: String? = null
            if (name.contains("London") || name.contains("NY")) {
                if (midnightOpenPrice != null && inSession.size >= 3 && high != null && low != null) {
                    val firstHalf = inSession.take(inSession.size / 2)
                    val secondHalf = inSession.drop(inSession.size / 2)
                    val pokedAboveMidnight = firstHalf.any { it.high > midnightOpenPrice }
                    val closedBelowMidnight = secondHalf.last().close < midnightOpenPrice
                    val pokedBelowMidnight = firstHalf.any { it.low < midnightOpenPrice }
                    val closedAboveMidnight = secondHalf.last().close > midnightOpenPrice
                    judasNote = when {
                        pokedAboveMidnight && closedBelowMidnight ->
                            "Potential bearish Judas swing: early push above Midnight Open reversed below."
                        pokedBelowMidnight && closedAboveMidnight ->
                            "Potential bullish Judas swing: early sweep below Midnight Open reclaimed above."
                        else -> null
                    }
                }
            }

            sessionInfos.add(
                SessionRangeInfo(
                    sessionName = name,
                    timeZoneId = zone.id,
                    isDstActive = isDst,
                    startUtcSec = startSec,
                    endUtcSec = endSec,
                    high = high,
                    low = low,
                    midnightOpen = midnightOpenPrice,
                    isCurrentlyActive = active,
                    judasSwingNote = judasNote
                )
            )

            if (high != null && low != null) {
                detections.add(
                    IctDetection(
                        id = "SES_${name.replace(" ", "_").uppercase()}_$startSec",
                        category = IctPatternCategory.SESSION_LEVEL,
                        label = "$name High/Low",
                        direction = com.example.core.Bias.NEUTRAL,
                        timeframe = com.example.core.Timeframe.M15,
                        timestampUtcSec = startSec,
                        confirmationTimeUtcSec = minOf(asOfUtcSec, endSec),
                        candleIndex = candles.indexOfFirst { it.timestampEpochSec >= startSec }.coerceAtLeast(0),
                        confirmationIndex = null,
                        priceLow = low,
                        priceHigh = high,
                        midpoint = (high + low) / 2.0,
                        detectionRule = "Session high/low computed in ${zone.id} (DST=$isDst) across ${inSession.size} bars.",
                        confirmationState = if (active) ConfirmationState.DEVELOPING else ConfirmationState.CONFIRMED,
                        invalidationLevel = null,
                        dataSource = "OHLCV UTC->${zone.id}",
                        confidenceExplanation = "Statistical liquidity reference window; crypto markets trade 24/7 so session windows do not guarantee reversal."
                    )
                )
            }
        }

        return sessionInfos to detections
    }
}
