package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.Bias
import com.example.core.ConnectionState
import com.example.core.SetupStatus
import com.example.core.TradeDecision
import com.example.ui.theme.AccentBlue
import com.example.ui.theme.AccentBlueContainer
import com.example.ui.theme.BearishRed
import com.example.ui.theme.BearishRedContainer
import com.example.ui.theme.BullishGreen
import com.example.ui.theme.BullishGreenContainer
import com.example.ui.theme.NeutralGray
import com.example.ui.theme.TerminalBorder
import com.example.ui.theme.TerminalSurface
import com.example.ui.theme.TerminalSurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.WarningAmberContainer

@Composable
fun TerminalCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(TerminalSurface, RoundedCornerShape(10.dp))
            .border(1.dp, TerminalBorder, RoundedCornerShape(10.dp))
            .padding(14.dp)
    ) {
        if (title != null || trailing != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (title != null) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = TextSecondary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
                trailing?.invoke()
            }
            Spacer(modifier = Modifier.height(10.dp))
        }
        content()
    }
}

@Composable
fun StatusPill(
    text: String,
    textColor: Color,
    containerColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(6.dp),
        modifier = modifier
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = textColor,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun BiasPill(bias: Bias) {
    when (bias) {
        Bias.BULLISH -> StatusPill("BULLISH", BullishGreen, BullishGreenContainer)
        Bias.BEARISH -> StatusPill("BEARISH", BearishRed, BearishRedContainer)
        Bias.NEUTRAL -> StatusPill("NEUTRAL", TextSecondary, TerminalSurfaceElevated)
    }
}

@Composable
fun DecisionPill(decision: TradeDecision) {
    when (decision) {
        TradeDecision.BUY -> StatusPill("BUY SETUP", BullishGreen, BullishGreenContainer)
        TradeDecision.SELL -> StatusPill("SELL SETUP", BearishRed, BearishRedContainer)
        TradeDecision.NO_TRADE -> StatusPill("NO TRADE", WarningAmber, WarningAmberContainer)
    }
}

@Composable
fun SetupStatusPill(status: SetupStatus) {
    when (status) {
        SetupStatus.CONFIRMED -> StatusPill("CONFIRMED", BullishGreen, BullishGreenContainer)
        SetupStatus.FORMING -> StatusPill("FORMING", AccentBlue, AccentBlueContainer)
        SetupStatus.INVALIDATED -> StatusPill("INVALIDATED", BearishRed, BearishRedContainer)
        SetupStatus.NO_CLEAR_SETUP -> StatusPill("NO CLEAR SETUP", WarningAmber, WarningAmberContainer)
    }
}

@Composable
fun ConnectionIndicator(state: ConnectionState, label: String) {
    val dotColor = when (state) {
        ConnectionState.CONNECTED_WS_LIVE -> BullishGreen
        ConnectionState.CONNECTED_REST -> AccentBlue
        ConnectionState.CONNECTING, ConnectionState.DEGRADED -> WarningAmber
        ConnectionState.ERROR, ConnectionState.DISCONNECTED -> BearishRed
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(dotColor, CircleShape)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun MetricCell(
    label: String,
    value: String,
    valueColor: Color = TextPrimary,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun WarningBanner(
    message: String,
    isError: Boolean = false,
    modifier: Modifier = Modifier
) {
    val bg = if (isError) BearishRedContainer else WarningAmberContainer
    val fg = if (isError) BearishRed else WarningAmber
    val icon = if (isError) Icons.Default.ErrorOutline else Icons.Default.WarningAmber
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(bg, RoundedCornerShape(8.dp))
            .border(1.dp, fg.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(text = message, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
    }
}

@Composable
fun RuleRow(
    title: String,
    detail: String,
    passed: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = if (passed) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
            contentDescription = if (passed) "Rule passed" else "Rule failed",
            tint = if (passed) BullishGreen else NeutralGray,
            modifier = Modifier.size(16.dp).padding(top = 2.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = if (passed) TextPrimary else TextSecondary
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }
    }
}
