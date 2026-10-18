package com.mibateria.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight

/** Arc gauge for the state of charge. [soc] is 0..100, or null while there is no data yet. */
@Composable
fun SocGauge(soc: Int?, label: String, modifier: Modifier = Modifier) {
    val content = HeaderText
    Box(modifier.fillMaxWidth().aspectRatio(1.6f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxWidth().aspectRatio(1.6f).padding(horizontal = 40.dp)) {
            val strokeWidth = 18.dp.toPx()
            val diameter = minOf(size.width, size.height * 2) - strokeWidth
            val topLeft = Offset((size.width - diameter) / 2, strokeWidth / 2)
            val arcSize = Size(diameter, diameter)
            val start = 150f
            val sweep = 240f
            drawArc(content.copy(alpha = 0.28f), start, sweep, false, topLeft, arcSize, style = Stroke(strokeWidth, cap = StrokeCap.Round))
            if (soc != null) {
                drawArc(content, start, sweep * soc.coerceIn(0, 100) / 100f, false, topLeft, arcSize, style = Stroke(strokeWidth, cap = StrokeCap.Round))
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, color = content.copy(alpha = 0.85f), style = MaterialTheme.typography.titleMedium)
            Text(
                soc?.let { "$it%" } ?: "--",
                color = content,
                fontSize = 64.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}
