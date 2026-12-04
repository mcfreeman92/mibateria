package com.mibateria.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/** One curve: points are (epoch millis, value). */
data class ChartSeries(val label: String, val color: Color, val points: List<Pair<Long, Double>>)

private const val Y_DIVISIONS = 4
private const val X_DIVISIONS = 4
private const val MAX_POINTS = 500
private const val ONE_DAY_MS = 24 * 3_600_000L
private val timeFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault())
private val dateFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM").withZone(ZoneId.systemDefault())

/**
 * Time-series chart with an optional second (right-hand) value axis, mirroring the original
 * app's "value vs. current" history plots. The x axis spans [windowMillis] ending at [endMillis].
 */
@Composable
fun LineChart(
    title: String,
    leftSeries: List<ChartSeries>,
    rightTitle: String?,
    rightSeries: List<ChartSeries>,
    endMillis: Long,
    windowMillis: Long,
    emptyText: String,
    modifier: Modifier = Modifier,
    fixedLeftRange: ClosedFloatingPointRange<Double>? = null,
) {
    val startMillis = endMillis - windowMillis
    val left = leftSeries.map { it.copy(points = it.points.window(startMillis, endMillis)) }
    val right = rightSeries.map { it.copy(points = it.points.window(startMillis, endMillis)) }
    val hasData = (left + right).any { it.points.isNotEmpty() }

    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth()) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            if (rightTitle != null) {
                Text(rightTitle, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().height(180.dp)) {
            val leftRange = fixedLeftRange ?: niceRange(left)
            val rightRange = niceRange(right)
            Plot(left, right, leftRange, rightRange, startMillis, endMillis)
            if (!hasData) {
                Text(emptyText, Modifier.align(Alignment.Center), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
            (leftSeries + rightSeries).forEach { s ->
                Box(Modifier.padding(top = 7.dp).size(width = 14.dp, height = 3.dp).background(s.color))
                Text(s.label, Modifier.padding(start = 4.dp, end = 12.dp), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun Plot(
    left: List<ChartSeries>,
    right: List<ChartSeries>,
    leftRange: ClosedFloatingPointRange<Double>,
    rightRange: ClosedFloatingPointRange<Double>,
    startMillis: Long,
    endMillis: Long,
) {
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val grid = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
    val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))

    Canvas(Modifier.fillMaxWidth().height(180.dp)) {
        val padLeft = 40.dp.toPx()
        val padRight = if (right.isNotEmpty()) 40.dp.toPx() else 8.dp.toPx()
        val padBottom = 18.dp.toPx()
        val padTop = 6.dp.toPx()
        val plotW = size.width - padLeft - padRight
        val plotH = size.height - padBottom - padTop

        fun x(t: Long) = padLeft + plotW * (t - startMillis).toFloat() / (endMillis - startMillis).toFloat()
        fun y(v: Double, r: ClosedFloatingPointRange<Double>) =
            padTop + plotH * (1f - ((v - r.start) / (r.endInclusive - r.start)).toFloat())

        for (i in 0..Y_DIVISIONS) {
            val yy = padTop + plotH * i / Y_DIVISIONS
            drawLine(grid, Offset(padLeft, yy), Offset(padLeft + plotW, yy), strokeWidth = 1f, pathEffect = dash)
            val lv = leftRange.endInclusive - (leftRange.endInclusive - leftRange.start) * i / Y_DIVISIONS
            val lText = measurer.measure(formatTick(lv, leftRange), labelStyle)
            drawText(lText, topLeft = Offset(padLeft - lText.size.width - 4.dp.toPx(), yy - lText.size.height / 2f))
            if (right.isNotEmpty()) {
                val rv = rightRange.endInclusive - (rightRange.endInclusive - rightRange.start) * i / Y_DIVISIONS
                val rText = measurer.measure(formatTick(rv, rightRange), labelStyle)
                drawText(rText, topLeft = Offset(padLeft + plotW + 4.dp.toPx(), yy - rText.size.height / 2f))
            }
        }
        for (i in 0..X_DIVISIONS) {
            val xx = padLeft + plotW * i / X_DIVISIONS
            drawLine(grid, Offset(xx, padTop), Offset(xx, padTop + plotH), strokeWidth = 1f, pathEffect = dash)
            val format = if (endMillis - startMillis > ONE_DAY_MS) dateFormat else timeFormat
            val label = measurer.measure(format.format(Instant.ofEpochMilli(startMillis + (endMillis - startMillis) * i / X_DIVISIONS)), labelStyle)
            val lx = (xx - label.size.width / 2f).coerceIn(0f, size.width - label.size.width)
            drawText(label, topLeft = Offset(lx, padTop + plotH + 3.dp.toPx()))
        }

        fun drawSeries(s: ChartSeries, range: ClosedFloatingPointRange<Double>) {
            val pts = s.points.downsample()
            if (pts.isEmpty()) return
            if (pts.size == 1) {
                drawCircle(s.color, 3.dp.toPx(), Offset(x(pts[0].first), y(pts[0].second, range)))
                return
            }
            val path = Path()
            pts.forEachIndexed { i, (t, v) ->
                if (i == 0) path.moveTo(x(t), y(v, range)) else path.lineTo(x(t), y(v, range))
            }
            drawPath(path, s.color, style = Stroke(width = 2.dp.toPx()))
        }
        left.forEach { drawSeries(it, leftRange) }
        right.forEach { drawSeries(it, rightRange) }
    }
}

private fun List<Pair<Long, Double>>.window(start: Long, end: Long) = filter { it.first in start..end }

private fun List<Pair<Long, Double>>.downsample(): List<Pair<Long, Double>> {
    if (size <= MAX_POINTS) return this
    val stride = ceil(size / MAX_POINTS.toDouble()).toInt()
    return filterIndexed { i, _ -> i % stride == 0 || i == lastIndex }
}

/** Axis range padded to round numbers; never degenerate even for a flat line. */
private fun niceRange(series: List<ChartSeries>): ClosedFloatingPointRange<Double> {
    val values = series.flatMap { s -> s.points.map { it.second } }
    if (values.isEmpty()) return 0.0..1.0
    var lo = values.min()
    var hi = values.max()
    if (hi - lo < 1e-6) {
        lo -= 0.5
        hi += 0.5
    }
    val step = niceStep((hi - lo) / Y_DIVISIONS)
    return (floor(lo / step) * step)..(ceil(hi / step) * step).let { if (it <= floor(lo / step) * step) it + step else it }
}

private fun niceStep(raw: Double): Double {
    val magnitude = 10.0.pow(floor(log10(raw)))
    val norm = raw / magnitude
    val nice = when {
        norm <= 1 -> 1.0
        norm <= 2 -> 2.0
        norm <= 5 -> 5.0
        else -> 10.0
    }
    return nice * magnitude
}

private fun formatTick(v: Double, range: ClosedFloatingPointRange<Double>): String {
    val span = abs(range.endInclusive - range.start)
    return when {
        span >= 20 -> "%.0f".format(v)
        span >= 2 -> "%.1f".format(v)
        else -> "%.2f".format(v)
    }
}
