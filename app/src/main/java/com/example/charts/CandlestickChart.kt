package com.example.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.analysis.ProposedTradePlan
import com.example.core.Bias
import com.example.core.Candle
import com.example.core.PriceFormatter
import com.example.core.TimeUtils
import com.example.core.Timeframe
import com.example.ict.ConfirmationState
import com.example.ict.IctAnalysisSnapshot
import com.example.ict.IctPatternCategory
import com.example.ui.theme.AccentBlue
import com.example.ui.theme.BearishRed
import com.example.ui.theme.BullishGreen
import com.example.ui.theme.ChartCrosshair
import com.example.ui.theme.ChartGridLine
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.TerminalBackground
import com.example.ui.theme.TerminalBorder
import com.example.ui.theme.TerminalSurface
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.WarningAmber
import kotlin.math.roundToInt

data class ChartOverlayToggles(
    val showVolume: Boolean = true,
    val showSwings: Boolean = true,
    val showStructureShifts: Boolean = true,
    val showLiquidity: Boolean = true,
    val showFvgs: Boolean = true,
    val showOrderBlocks: Boolean = true,
    val showDealingRange: Boolean = true,
    val showDailyWeeklyLevels: Boolean = true,
    val showSessions: Boolean = false,
    val showTradePlan: Boolean = true
)

@Composable
fun InteractiveCandlestickChart(
    candles: List<Candle>,
    timeframe: Timeframe,
    tickSize: Double,
    timeZoneId: String,
    snapshot: IctAnalysisSnapshot?,
    tradePlan: ProposedTradePlan?,
    overlays: ChartOverlayToggles,
    modifier: Modifier = Modifier
) {
    if (candles.isEmpty()) {
        Box(
            modifier = modifier
                .background(TerminalBackground, RoundedCornerShape(10.dp))
                .border(1.dp, TerminalBorder, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "No OHLCV candles loaded for selected market/timeframe.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
        }
        return
    }

    var visibleCount by remember(candles.size) { mutableIntStateOf(minOf(70, candles.size).coerceAtLeast(15)) }
    var scrollOffsetFromRight by remember(candles.size) { mutableFloatStateOf(0f) }
    var crosshairIdx by remember(candles.size) { mutableStateOf<Int?>(null) }
    var crosshairYRatio by remember { mutableFloatStateOf(0.5f) }

    val textMeasurer = rememberTextMeasurer()
    val axisTextStyle = remember {
        TextStyle(
            fontFamily = MonoFontFamily,
            fontSize = 9.sp,
            color = TextTertiary
        )
    }
    val tagTextStyle = remember {
        TextStyle(
            fontFamily = MonoFontFamily,
            fontSize = 8.sp,
            color = TextPrimary
        )
    }

    val safeVisibleCount = visibleCount.coerceIn(12, candles.size.coerceAtLeast(12))
    val maxOffset = (candles.size - safeVisibleCount).coerceAtLeast(0).toFloat()
    val clampedOffset = scrollOffsetFromRight.coerceIn(0f, maxOffset)
    val endIdx = (candles.size - clampedOffset.roundToInt()).coerceIn(safeVisibleCount.coerceAtMost(candles.size), candles.size)
    val startIdx = (endIdx - safeVisibleCount).coerceAtLeast(0)
    val visibleCandles = candles.subList(startIdx, endIdx)

    val hoveredCandle = crosshairIdx?.let { candles.getOrNull(it) } ?: visibleCandles.lastOrNull()

    Column(
        modifier = modifier
            .background(TerminalBackground, RoundedCornerShape(10.dp))
            .border(1.dp, TerminalBorder, RoundedCornerShape(10.dp))
    ) {
        // Live OHLCV Crosshair HUD Bar
        hoveredCandle?.let { c ->
            val changeColor = if (c.isBullish) BullishGreen else BearishRed
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(TerminalSurface)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "O ${PriceFormatter.formatPrice(c.open, tickSize)}  H ${PriceFormatter.formatPrice(c.high, tickSize)}  L ${PriceFormatter.formatPrice(c.low, tickSize)}  C ${PriceFormatter.formatPrice(c.close, tickSize)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = changeColor
                )
                Text(
                    text = "V ${PriceFormatter.formatCompact(c.volume)} · ${TimeUtils.formatShortAxis(c.timestampEpochSec, timeframe, timeZoneId)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(candles.size) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            if (zoom != 1f) {
                                val nextCount = (visibleCount / zoom).roundToInt().coerceIn(14, candles.size.coerceAtLeast(14))
                                visibleCount = nextCount
                            }
                            if (pan.x != 0f) {
                                val barsPerPx = safeVisibleCount / size.width.coerceAtLeast(1).toFloat()
                                scrollOffsetFromRight = (scrollOffsetFromRight + pan.x * barsPerPx).coerceIn(0f, maxOffset)
                            }
                        }
                    }
                    .pointerInput(candles.size, startIdx, endIdx) {
                        detectTapGestures(
                            onTap = { pos ->
                                val chartWidth = (size.width - 72.dp.toPx()).coerceAtLeast(1f)
                                val frac = (pos.x / chartWidth).coerceIn(0f, 1f)
                                val idx = (startIdx + (frac * (visibleCandles.size - 1)).roundToInt())
                                    .coerceIn(0, candles.lastIndex)
                                crosshairIdx = if (crosshairIdx == idx) null else idx
                                crosshairYRatio = (pos.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                            },
                            onDoubleTap = {
                                crosshairIdx = null
                                scrollOffsetFromRight = 0f
                                visibleCount = minOf(70, candles.size).coerceAtLeast(15)
                            }
                        )
                    }
                    .pointerInput(candles.size) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            val chartWidth = (size.width - 72.dp.toPx()).coerceAtLeast(1f)
                            val barsPerPx = safeVisibleCount / chartWidth
                            scrollOffsetFromRight = (scrollOffsetFromRight + dragAmount.x * barsPerPx)
                                .coerceIn(0f, maxOffset)
                        }
                    }
            ) {
                val priceAxisWidth = 62.dp.toPx()
                val timeAxisHeight = 22.dp.toPx()
                val plotWidth = (size.width - priceAxisWidth).coerceAtLeast(1f)
                val plotHeight = (size.height - timeAxisHeight).coerceAtLeast(1f)
                val volHeight = if (overlays.showVolume) plotHeight * 0.16f else 0f
                val pricePlotHeight = (plotHeight - volHeight).coerceAtLeast(1f)

                var minPrice = visibleCandles.minOf { it.low }
                var maxPrice = visibleCandles.maxOf { it.high }

                if (overlays.showTradePlan && tradePlan != null) {
                    listOfNotNull(tradePlan.stopLoss, tradePlan.tp1, tradePlan.entryLow, tradePlan.entryHigh).forEach { lvl ->
                        if (lvl in (minPrice * 0.85)..(maxPrice * 1.15)) {
                            minPrice = minOf(minPrice, lvl)
                            maxPrice = maxOf(maxPrice, lvl)
                        }
                    }
                }

                val pad = ((maxPrice - minPrice) * 0.08).coerceAtLeast(tickSize * 2)
                val yMin = minPrice - pad
                val yMax = maxPrice + pad
                val ySpan = (yMax - yMin).coerceAtLeast(1e-9)

                fun priceToY(p: Double): Float {
                    val norm = ((p - yMin) / ySpan).toFloat()
                    return pricePlotHeight * (1f - norm)
                }

                fun indexToX(globalIdx: Int): Float {
                    val rel = globalIdx - startIdx
                    val step = plotWidth / visibleCandles.size.coerceAtLeast(1)
                    return rel * step + step * 0.5f
                }

                // Grid lines & right price axis
                val gridRows = 5
                for (r in 0..gridRows) {
                    val frac = r / gridRows.toFloat()
                    val y = pricePlotHeight * frac
                    val priceAtLine = yMax - ySpan * frac
                    drawLine(
                        color = ChartGridLine,
                        start = Offset(0f, y),
                        end = Offset(plotWidth, y),
                        strokeWidth = 1f
                    )
                    drawText(
                        textMeasurer = textMeasurer,
                        text = PriceFormatter.formatPrice(priceAtLine, tickSize),
                        topLeft = Offset(plotWidth + 4.dp.toPx(), (y - 6.dp.toPx()).coerceIn(0f, plotHeight - 14.dp.toPx())),
                        style = axisTextStyle
                    )
                }

                // Vertical time axis labels
                val timeStep = (visibleCandles.size / 4).coerceAtLeast(1)
                for (idx in visibleCandles.indices step timeStep) {
                    val x = indexToX(startIdx + idx)
                    drawLine(
                        color = ChartGridLine,
                        start = Offset(x, 0f),
                        end = Offset(x, plotHeight),
                        strokeWidth = 1f
                    )
                    val label = TimeUtils.formatShortAxis(visibleCandles[idx].timestampEpochSec, timeframe, timeZoneId)
                    drawText(
                        textMeasurer = textMeasurer,
                        text = label,
                        topLeft = Offset((x - 16.dp.toPx()).coerceIn(0f, plotWidth - 36.dp.toPx()), plotHeight + 4.dp.toPx()),
                        style = axisTextStyle
                    )
                }

                // Dealing Range (Premium / Equilibrium / Discount)
                if (overlays.showDealingRange && snapshot?.dealingRange != null) {
                    val dr = snapshot.dealingRange
                    val yHigh = priceToY(dr.highPrice).coerceIn(0f, pricePlotHeight)
                    val yEq = priceToY(dr.equilibrium).coerceIn(0f, pricePlotHeight)
                    val yLow = priceToY(dr.lowPrice).coerceIn(0f, pricePlotHeight)
                    drawRect(
                        color = BearishRed.copy(alpha = 0.05f),
                        topLeft = Offset(0f, yHigh),
                        size = Size(plotWidth, (yEq - yHigh).coerceAtLeast(0f))
                    )
                    drawRect(
                        color = BullishGreen.copy(alpha = 0.05f),
                        topLeft = Offset(0f, yEq),
                        size = Size(plotWidth, (yLow - yEq).coerceAtLeast(0f))
                    )
                    drawDashedLevel(plotWidth, yEq, WarningAmber.copy(alpha = 0.65f), "EQ", textMeasurer, tagTextStyle)
                }

                // Session High/Low boxes
                if (overlays.showSessions && snapshot != null) {
                    snapshot.sessionRanges.forEach { ses ->
                        val sHigh = ses.high ?: return@forEach
                        val sLow = ses.low ?: return@forEach
                        val sIdx = candles.indexOfFirst { it.timestampEpochSec >= ses.startUtcSec }.coerceAtLeast(startIdx)
                        val eIdx = candles.indexOfLast { it.timestampEpochSec <= ses.endUtcSec }.let {
                            if (it < 0) endIdx - 1 else it
                        }
                        if (eIdx >= startIdx && sIdx < endIdx) {
                            val x1 = indexToX(maxOf(sIdx, startIdx))
                            val x2 = indexToX(minOf(eIdx, endIdx - 1))
                            val y1 = priceToY(sHigh).coerceIn(0f, pricePlotHeight)
                            val y2 = priceToY(sLow).coerceIn(0f, pricePlotHeight)
                            drawRect(
                                color = AccentBlue.copy(alpha = 0.08f),
                                topLeft = Offset(x1, y1),
                                size = Size((x2 - x1).coerceAtLeast(6f), (y2 - y1).coerceAtLeast(4f))
                            )
                        }
                    }
                }

                // Order Blocks & Breakers
                if (overlays.showOrderBlocks && snapshot != null) {
                    snapshot.orderBlocks
                        .filter { it.state != ConfirmationState.INVALIDATED }
                        .takeLast(8)
                        .forEach { ob ->
                            if (ob.candleIndex < endIdx) {
                                val xStart = if (ob.candleIndex >= startIdx) indexToX(ob.candleIndex) else 0f
                                val yTop = priceToY(ob.high).coerceIn(0f, pricePlotHeight)
                                val yBot = priceToY(ob.low).coerceIn(0f, pricePlotHeight)
                                val baseColor = when (ob.kind) {
                                    IctPatternCategory.BREAKER_BLOCK -> WarningAmber
                                    else -> if (ob.direction == Bias.BULLISH) BullishGreen else BearishRed
                                }
                                drawRect(
                                    color = baseColor.copy(alpha = 0.14f),
                                    topLeft = Offset(xStart, yTop),
                                    size = Size((plotWidth - xStart).coerceAtLeast(4f), (yBot - yTop).coerceAtLeast(3f))
                                )
                                drawRect(
                                    color = baseColor.copy(alpha = 0.45f),
                                    topLeft = Offset(xStart, yTop),
                                    size = Size((plotWidth - xStart).coerceAtLeast(4f), (yBot - yTop).coerceAtLeast(3f)),
                                    style = Stroke(width = 1f)
                                )
                            }
                        }
                }

                // Fair Value Gaps & Inverse FVGs
                if (overlays.showFvgs && snapshot != null) {
                    snapshot.fvgs
                        .filter { it.state != ConfirmationState.INVALIDATED && it.state != ConfirmationState.MITIGATED }
                        .takeLast(10)
                        .forEach { fvg ->
                            if (fvg.candleIndex < endIdx) {
                                val xStart = if (fvg.candleIndex >= startIdx) indexToX(fvg.candleIndex) else 0f
                                val yTop = priceToY(fvg.high).coerceIn(0f, pricePlotHeight)
                                val yBot = priceToY(fvg.low).coerceIn(0f, pricePlotHeight)
                                val col = if (fvg.isInverseFvg) AccentBlue else if (fvg.direction == Bias.BULLISH) BullishGreen else BearishRed
                                drawRect(
                                    color = col.copy(alpha = 0.18f),
                                    topLeft = Offset(xStart, yTop),
                                    size = Size((plotWidth - xStart).coerceAtLeast(4f), (yBot - yTop).coerceAtLeast(3f))
                                )
                                val yMid = priceToY(fvg.midpoint).coerceIn(0f, pricePlotHeight)
                                drawLine(
                                    color = col.copy(alpha = 0.55f),
                                    start = Offset(xStart, yMid),
                                    end = Offset(plotWidth, yMid),
                                    strokeWidth = 1f,
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
                                )
                            }
                        }
                }

                // Daily / Weekly Levels (PDH/PDL/PWH/PWL)
                if (overlays.showDailyWeeklyLevels && snapshot != null) {
                    snapshot.dailyWeeklyLevels.forEach { lv ->
                        if (lv.midpoint in yMin..yMax) {
                            val y = priceToY(lv.midpoint)
                            drawDashedLevel(plotWidth, y, AccentBlue.copy(alpha = 0.7f), lv.label, textMeasurer, tagTextStyle)
                        }
                    }
                }

                // Liquidity Pools & Equal Highs / Lows
                if (overlays.showLiquidity && snapshot != null) {
                    snapshot.liquidityPools
                        .filter { it.confirmationState != ConfirmationState.MITIGATED }
                        .takeLast(8)
                        .forEach { pool ->
                            if (pool.midpoint in yMin..yMax) {
                                val xStart = if (pool.candleIndex >= startIdx) indexToX(pool.candleIndex) else 0f
                                val y = priceToY(pool.midpoint)
                                val col = if (pool.label.startsWith("EQ")) WarningAmber else TextSecondary
                                drawLine(
                                    color = col.copy(alpha = 0.75f),
                                    start = Offset(xStart, y),
                                    end = Offset(plotWidth, y),
                                    strokeWidth = 1.2f,
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 4f))
                                )
                                drawText(
                                    textMeasurer = textMeasurer,
                                    text = pool.label,
                                    topLeft = Offset((plotWidth - 32.dp.toPx()).coerceAtLeast(4f), (y - 11.dp.toPx()).coerceAtLeast(0f)),
                                    style = tagTextStyle.copy(color = col)
                                )
                            }
                        }
                }

                // Volume Bars
                if (overlays.showVolume) {
                    val maxVol = visibleCandles.maxOf { it.volume }.coerceAtLeast(1e-9)
                    val barSlot = plotWidth / visibleCandles.size.coerceAtLeast(1)
                    val barW = (barSlot * 0.65f).coerceIn(2f, 16f)
                    visibleCandles.forEachIndexed { idx, c ->
                        val hFrac = (c.volume / maxVol).toFloat().coerceIn(0.02f, 1f)
                        val barH = volHeight * hFrac * 0.9f
                        val x = idx * barSlot + (barSlot - barW) / 2f
                        val col = if (c.isBullish) BullishGreen.copy(alpha = 0.35f) else BearishRed.copy(alpha = 0.35f)
                        drawRect(
                            color = col,
                            topLeft = Offset(x, plotHeight - barH),
                            size = Size(barW, barH)
                        )
                    }
                }

                // Candlesticks
                val slotWidth = plotWidth / visibleCandles.size.coerceAtLeast(1)
                val candleBodyWidth = (slotWidth * 0.68f).coerceIn(2.5f, 18f)
                visibleCandles.forEachIndexed { idx, c ->
                    val centerX = idx * slotWidth + slotWidth * 0.5f
                    val col = if (c.isBullish) BullishGreen else BearishRed
                    val yHigh = priceToY(c.high)
                    val yLow = priceToY(c.low)
                    val yOpen = priceToY(c.open)
                    val yClose = priceToY(c.close)

                    drawLine(
                        color = col,
                        start = Offset(centerX, yHigh),
                        end = Offset(centerX, yLow),
                        strokeWidth = 1.5f
                    )
                    val top = minOf(yOpen, yClose)
                    val bodyH = kotlin.math.abs(yOpen - yClose).coerceAtLeast(2f)
                    drawRect(
                        color = col,
                        topLeft = Offset(centerX - candleBodyWidth * 0.5f, top),
                        size = Size(candleBodyWidth, bodyH)
                    )
                }

                // Swing High/Low markers (confirmed vs unconfirmed)
                if (overlays.showSwings && snapshot != null) {
                    snapshot.swings
                        .filter { it.index in startIdx until endIdx }
                        .forEach { sw ->
                            val x = indexToX(sw.index)
                            val y = priceToY(sw.price)
                            val col = when {
                                !sw.isConfirmed -> WarningAmber
                                sw.isHigh -> BearishRed
                                else -> BullishGreen
                            }
                            drawCircle(
                                color = col,
                                radius = if (sw.isConfirmed) 3.5f else 2.5f,
                                center = Offset(x, if (sw.isHigh) (y - 6f).coerceAtLeast(3f) else (y + 6f).coerceAtMost(pricePlotHeight - 3f))
                            )
                        }
                }

                // Structure Shift (MSS / CHOCH / BOS) markers
                if (overlays.showStructureShifts && snapshot != null) {
                    snapshot.structureEvents
                        .filter { it.candleIndex in startIdx until endIdx }
                        .takeLast(6)
                        .forEach { ev ->
                            val x = indexToX(ev.candleIndex)
                            val y = priceToY(ev.midpoint).coerceIn(10f, pricePlotHeight - 10f)
                            val col = if (ev.direction == Bias.BULLISH) BullishGreen else BearishRed
                            drawLine(
                                color = col,
                                start = Offset((x - 24f).coerceAtLeast(0f), y),
                                end = Offset((x + 12f).coerceAtMost(plotWidth), y),
                                strokeWidth = 1.8f
                            )
                            val shortTag = ev.label.substringBefore(" ")
                            drawText(
                                textMeasurer = textMeasurer,
                                text = shortTag,
                                topLeft = Offset((x - 12f).coerceIn(0f, plotWidth - 32f), (y - 12.dp.toPx()).coerceAtLeast(0f)),
                                style = tagTextStyle.copy(color = col)
                            )
                        }
                }

                // Proposed Entry / SL / TP1-3 Trade Plan lines
                if (overlays.showTradePlan && tradePlan != null) {
                    tradePlan.entryMid?.takeIf { it in yMin..yMax }?.let {
                        drawDashedLevel(plotWidth, priceToY(it), AccentBlue, "ENTRY", textMeasurer, tagTextStyle)
                    }
                    tradePlan.stopLoss?.takeIf { it in yMin..yMax }?.let {
                        drawDashedLevel(plotWidth, priceToY(it), BearishRed, "SL", textMeasurer, tagTextStyle)
                    }
                    tradePlan.tp1?.takeIf { it in yMin..yMax }?.let {
                        drawDashedLevel(plotWidth, priceToY(it), BullishGreen, "TP1", textMeasurer, tagTextStyle)
                    }
                    tradePlan.tp2?.takeIf { it in yMin..yMax }?.let {
                        drawDashedLevel(plotWidth, priceToY(it), BullishGreen.copy(alpha = 0.7f), "TP2", textMeasurer, tagTextStyle)
                    }
                }

                // Current Market Price horizontal marker
                val lastClose = candles.last().close
                if (lastClose in yMin..yMax) {
                    val lastY = priceToY(lastClose)
                    val lastCol = if (candles.last().isBullish) BullishGreen else BearishRed
                    drawLine(
                        color = lastCol.copy(alpha = 0.85f),
                        start = Offset(0f, lastY),
                        end = Offset(plotWidth, lastY),
                        strokeWidth = 1.2f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f))
                    )
                    drawRect(
                        color = lastCol,
                        topLeft = Offset(plotWidth + 1.dp.toPx(), (lastY - 7.dp.toPx()).coerceIn(0f, plotHeight - 14.dp.toPx())),
                        size = Size(priceAxisWidth - 2.dp.toPx(), 14.dp.toPx())
                    )
                    drawText(
                        textMeasurer = textMeasurer,
                        text = PriceFormatter.formatPrice(lastClose, tickSize),
                        topLeft = Offset(plotWidth + 4.dp.toPx(), (lastY - 6.dp.toPx()).coerceIn(0f, plotHeight - 13.dp.toPx())),
                        style = tagTextStyle.copy(color = TerminalBackground)
                    )
                }

                // Interactive Crosshair
                crosshairIdx?.let { idx ->
                    if (idx in startIdx until endIdx) {
                        val cx = indexToX(idx)
                        val cy = (pricePlotHeight * crosshairYRatio).coerceIn(0f, pricePlotHeight)
                        drawLine(
                            color = ChartCrosshair,
                            start = Offset(cx, 0f),
                            end = Offset(cx, plotHeight),
                            strokeWidth = 1f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 5f))
                        )
                        drawLine(
                            color = ChartCrosshair,
                            start = Offset(0f, cy),
                            end = Offset(plotWidth, cy),
                            strokeWidth = 1f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 5f))
                        )
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawDashedLevel(
    plotWidth: Float,
    y: Float,
    color: Color,
    label: String,
    textMeasurer: TextMeasurer,
    style: TextStyle
) {
    drawLine(
        color = color,
        start = Offset(0f, y),
        end = Offset(plotWidth, y),
        strokeWidth = 1.3f,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 5f))
    )
    drawText(
        textMeasurer = textMeasurer,
        text = label,
        topLeft = Offset(6.dp.toPx(), (y - 11.dp.toPx()).coerceAtLeast(0f)),
        style = style.copy(color = color)
    )
}

@Composable
fun EquityCurveChart(
    equityPoints: List<Double>,
    modifier: Modifier = Modifier
) {
    if (equityPoints.size < 2) {
        Box(
            modifier = modifier
                .background(TerminalBackground, RoundedCornerShape(8.dp))
                .border(1.dp, TerminalBorder, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text("Run backtest to plot equity curve", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
        return
    }
    val initial = equityPoints.first()
    val latest = equityPoints.last()
    val lineColor = if (latest >= initial) BullishGreen else BearishRed

    Canvas(
        modifier = modifier
            .background(TerminalBackground, RoundedCornerShape(8.dp))
            .border(1.dp, TerminalBorder, RoundedCornerShape(8.dp))
            .padding(10.dp)
    ) {
        val minE = equityPoints.minOrNull() ?: 0.0
        val maxE = equityPoints.maxOrNull() ?: 1.0
        val span = (maxE - minE).coerceAtLeast(1.0)
        val path = Path()
        equityPoints.forEachIndexed { idx, value ->
            val x = (idx / (equityPoints.size - 1).coerceAtLeast(1).toFloat()) * size.width
            val y = size.height * (1f - ((value - minE) / span).toFloat())
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        // Baseline for starting capital
        val baseY = size.height * (1f - ((initial - minE) / span).toFloat())
        drawLine(
            color = TextTertiary.copy(alpha = 0.4f),
            start = Offset(0f, baseY),
            end = Offset(size.width, baseY),
            strokeWidth = 1f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
        )
        drawPath(path = path, color = lineColor, style = Stroke(width = 3f))
    }
}
