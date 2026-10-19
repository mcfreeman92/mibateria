package com.mibateria.app.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mibateria.app.alerts.AlertKind
import com.mibateria.app.alerts.AlertMeter

/** What the little level meter inside a limit field shows. */
data class MeterState(
    val kind: AlertKind,
    /** Live reading on the bar's scale, 0..1, or null when there is nothing live to show. */
    val fill: Float?,
    /** Where the limit sits on the bar, 0..1. */
    val limitFraction: Float,
    /** The reading is past the limit right now: the red part pulses. */
    val alarming: Boolean,
    val active: Boolean,
)

/**
 * Numeric field for an alert limit with a segmented level meter inside it. The number and unit sit on
 * top; underneath, a row of segments lights up in proportion to the live reading, coloured from green
 * to red towards the limit.
 */
@Composable
fun AlertValueField(
    text: String,
    onTextChange: (String) -> Unit,
    suffix: String,
    enabled: Boolean,
    isError: Boolean,
    meter: MeterState,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val colors = MaterialTheme.colorScheme
    val borderColor = when {
        isError -> colors.error
        focused -> colors.primary
        else -> colors.outline
    }
    val shape = RoundedCornerShape(10.dp)
    val textColor = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.38f)

    Column(modifier) {
        Column(
            Modifier
                .fillMaxWidth()
                .border(if (focused || isError) 2.dp else 1.dp, borderColor, shape)
                .background(colors.surfaceVariant.copy(alpha = if (enabled) 0.3f else 0.15f), shape)
                .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 9.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicTextField(
                    value = text,
                    onValueChange = onTextChange,
                    modifier = Modifier.weight(1f),
                    enabled = enabled,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = textColor),
                    cursorBrush = SolidColor(colors.primary),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    interactionSource = interaction,
                )
                Text(suffix, color = colors.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.5f), style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(6.dp))
            LevelMeter(meter, Modifier.fillMaxWidth().height(8.dp))
        }
        if (supportingText != null) {
            Text(
                supportingText,
                Modifier.padding(start = 4.dp, top = 2.dp),
                style = MaterialTheme.typography.bodySmall,
                color = if (isError) colors.error else colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LevelMeter(meter: MeterState, modifier: Modifier = Modifier) {
    val target = if (meter.active) meter.fill ?: 0f else 0f
    val fill by animateFloatAsState(target, tween(durationMillis = 700, easing = FastOutSlowInEasing), label = "meter")
    val pulse by rememberPulse(meter.alarming && meter.active)
    val track = MaterialTheme.colorScheme.outline.copy(alpha = if (meter.active) 0.35f else 0.2f)

    Canvas(
        modifier.semantics {
            progressBarRangeInfo = ProgressBarRangeInfo(fill, 0f..1f)
        },
    ) {
        val count = AlertMeter.SEGMENTS
        val gap = 3.dp.toPx()
        val segmentWidth = (size.width - gap * (count - 1)) / count
        val corner = CornerRadius(2.dp.toPx())
        for (i in 0 until count) {
            val x = i * (segmentWidth + gap)
            val rect = Size(segmentWidth, size.height)
            drawRoundRect(track, Offset(x, 0f), rect, corner)

            val lit = (fill * count - i).coerceIn(0f, 1f)
            if (lit > 0f) {
                val danger = AlertMeter.danger(meter.kind, (i + 0.5f) / count, meter.limitFraction)
                val pulsing = danger >= 0.999f
                drawRoundRect(
                    color = dangerColor(danger).copy(alpha = lit * if (pulsing) pulse else 1f),
                    topLeft = Offset(x, 0f),
                    size = rect,
                    cornerRadius = corner,
                )
            }
        }
    }
}

/** Green (0) through yellow to red (1). */
private fun dangerColor(danger: Float): Color = Color.hsv(hue = 125f * (1f - danger), saturation = 0.72f, value = 0.88f)

/** 1 when idle; eases between 0.45 and 1 while [active]. */
@Composable
private fun rememberPulse(active: Boolean): State<Float> {
    if (!active) return remember { mutableStateOf(1f) }
    val transition = rememberInfiniteTransition(label = "alarm")
    return transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.45f,
        animationSpec = infiniteRepeatable(tween(650, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "alarmPulse",
    )
}
