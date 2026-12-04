package com.mibateria.app.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class GaugeFlow { None, Charging, Discharging }

private const val START_ANGLE = 150f
private const val SWEEP_ANGLE = 240f
private const val ASPECT = 1.25f // width / height of the visible part of the arc
private val MaxGaugeWidth = 320.dp
private const val TRAIL_SEGMENTS = 14
private const val TRAIL_DEGREES = 55f

/**
 * Arc gauge for the state of charge with the state, percentage and time estimate centred inside it.
 *
 *  - the arc and the number ease to each new reading;
 *  - while [flow] is charging a bright pulse runs along the filled part from the start towards the
 *    tip, while discharging it runs back from the tip to the start.
 *
 * It sizes itself to the largest gauge that fits the space it is given, so it works in portrait and
 * in the half-screen pane used in landscape.
 */
@Composable
fun SocGauge(
    soc: Int?,
    stateText: String,
    timeLabel: String,
    timeValue: String,
    flow: GaugeFlow,
    modifier: Modifier = Modifier,
) {
    val content = MaterialTheme.colorScheme.onPrimary
    val progress by animateFloatAsState(
        targetValue = (soc ?: 0).coerceIn(0, 100) / 100f,
        animationSpec = tween(durationMillis = 900, easing = FastOutSlowInEasing),
        label = "soc",
    )

    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val width: Dp = minOf(maxWidth, maxHeight * ASPECT, MaxGaugeWidth)
        val height = width / ASPECT
        val strokeDp = width * 0.06f
        val diameterDp = width - strokeDp
        val centerY = strokeDp / 2 + diameterDp / 2

        Box(Modifier.size(width, height)) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = strokeDp.toPx()
                val diameter = diameterDp.toPx()
                val topLeft = Offset((size.width - diameter) / 2, stroke / 2)
                val arcSize = Size(diameter, diameter)
                val style = Stroke(stroke, cap = StrokeCap.Round)
                drawArc(content.copy(alpha = 0.25f), START_ANGLE, SWEEP_ANGLE, false, topLeft, arcSize, style = style)
                if (soc != null && progress > 0f) {
                    drawArc(content.copy(alpha = if (flow == GaugeFlow.None) 1f else 0.7f), START_ANGLE, SWEEP_ANGLE * progress, false, topLeft, arcSize, style = style)
                }
            }
            if (soc != null && flow != GaugeFlow.None) {
                FlowPulse(progress, flow, content, strokeDp, diameterDp)
            }
            Column(
                Modifier.fillMaxSize().centeredAt(centerY),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(stateText, color = content.copy(alpha = 0.9f), fontSize = (width.value * 0.058f).coerceIn(11f, 18f).sp, maxLines = 1)
                Text(
                    soc?.let { "${(progress * 100).roundToInt()}%" } ?: "--",
                    color = content,
                    fontSize = (width.value * 0.2f).sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                Text(timeLabel, color = content.copy(alpha = 0.85f), fontSize = (width.value * 0.05f).coerceIn(10f, 16f).sp, maxLines = 1, textAlign = TextAlign.Center)
                Text(timeValue, color = content, fontSize = (width.value * 0.09f).coerceIn(14f, 30f).sp, fontWeight = FontWeight.Medium, maxLines = 1)
            }
        }
    }
}

/** The moving highlight. Kept in its own composable so the idle gauge does not run an animation. */
@Composable
private fun FlowPulse(progress: Float, flow: GaugeFlow, color: Color, strokeDp: Dp, diameterDp: Dp) {
    val transition = rememberInfiniteTransition(label = "flow")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 2400, easing = LinearEasing), RepeatMode.Restart),
        label = "phase",
    )
    Canvas(Modifier.fillMaxSize()) {
        val stroke = strokeDp.toPx()
        val diameter = diameterDp.toPx()
        drawPulse(
            progressSweep = SWEEP_ANGLE * progress,
            phase = phase,
            charging = flow == GaugeFlow.Charging,
            color = color,
            topLeft = Offset((size.width - diameter) / 2, stroke / 2),
            arcSize = Size(diameter, diameter),
            stroke = stroke,
        )
    }
}

private fun DrawScope.drawPulse(
    progressSweep: Float,
    phase: Float,
    charging: Boolean,
    color: Color,
    topLeft: Offset,
    arcSize: Size,
    stroke: Float,
) {
    if (progressSweep < 1f) return
    val trail = min(TRAIL_DEGREES, progressSweep)
    val segment = trail / TRAIL_SEGMENTS
    val head = START_ANGLE + progressSweep * (if (charging) phase else 1f - phase)
    val lowest = START_ANGLE
    val highest = START_ANGLE + progressSweep
    for (i in 0 until TRAIL_SEGMENTS) {
        // i = 0 is the tail (faintest), i = last is the head (brightest).
        val from = if (charging) head - trail + i * segment else head + (TRAIL_SEGMENTS - 1 - i) * segment
        val lo = max(from, lowest)
        val hi = min(from + segment, highest)
        if (hi > lo) {
            drawArc(
                color = color.copy(alpha = (i + 1f) / TRAIL_SEGMENTS),
                startAngle = lo,
                sweepAngle = hi - lo,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(stroke, cap = StrokeCap.Butt),
            )
        }
    }
}

/** Centres the content on a given y (from the top) instead of the middle of the available space. */
private fun Modifier.centeredAt(centerY: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    layout(constraints.maxWidth, constraints.maxHeight) {
        placeable.place((constraints.maxWidth - placeable.width) / 2, centerY.roundToPx() - placeable.height / 2)
    }
}
