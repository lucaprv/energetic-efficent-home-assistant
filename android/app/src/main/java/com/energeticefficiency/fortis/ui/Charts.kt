package com.energeticefficiency.fortis.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** One line of a line chart: x in hours (0..24), y in the chart unit. */
data class LineSeries(val name: String, val color: Color, val points: List<Pair<Float, Float>>, val fill: Boolean = false)

/** One series of a bar chart, one value per label. */
data class BarSeries(val name: String, val color: Color, val values: List<Float>)

/** A round step for the axis (1, 2, 5 x 10^n). */
private fun niceStep(range: Float, ticks: Int = 4): Float {
    if (range <= 0f) return 1f
    val raw = range / ticks
    val mag = 10f.pow(floor(log10(raw)))
    val norm = raw / mag
    val step = when {
        norm <= 1f -> 1f
        norm <= 2f -> 2f
        norm <= 5f -> 5f
        else -> 10f
    }
    return step * mag
}

private fun axisLabel(v: Float, unit: String): String {
    val a = abs(v)
    return when {
        unit == "W" && a >= 1000 -> "${trim(v / 1000)} kW"
        unit == "W" -> "${v.toInt()} W"
        else -> "${trim(v)}${if (unit.isEmpty()) "" else " $unit"}"
    }
}

private fun trim(v: Float): String =
    if (abs(v - Math.round(v)) < 0.01f) Math.round(v).toString() else String.format(java.util.Locale.ITALY, "%.1f", v)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Legend(items: List<Pair<String, Color>>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items.forEach { (name, color) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).background(color, CircleShape))
                Spacer(Modifier.width(4.dp))
                Text(name, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

/**
 * Line chart for a day: x axis 0..24 h. [yMin]/[yMax] fix the scale (for example 0..100 % for the SOC),
 * otherwise it fits the data (always including 0).
 */
@Composable
fun LineChart(
    series: List<LineSeries>,
    unit: String,
    modifier: Modifier = Modifier,
    height: Dp = 200.dp,
    yMin: Float? = null,
    yMax: Float? = null,
) {
    val measurer = rememberTextMeasurer()
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val style = TextStyle(fontSize = 10.sp, color = labelColor)
    Canvas(modifier.fillMaxWidth().height(height)) {
        val all = series.flatMap { s -> s.points.map { it.second } }
        var lo = yMin ?: min(0f, all.minOrNull() ?: 0f)
        var hi = yMax ?: max(0f, all.maxOrNull() ?: 0f)
        if (hi - lo < 1e-3f) hi = lo + 1f
        val step = niceStep(hi - lo)
        if (yMin == null) lo = floor(lo / step) * step
        if (yMax == null) hi = ceil(hi / step) * step

        val left = 44.dp.toPx()
        val bottom = 18.dp.toPx()
        val top = 6.dp.toPx()
        val w = size.width - left - 4.dp.toPx()
        val h = size.height - bottom - top
        fun x(hour: Float) = left + w * (hour / 24f)
        fun y(v: Float) = top + h * (1 - (v - lo) / (hi - lo))

        // grid + y labels
        var v = lo
        while (v <= hi + step / 2) {
            val yy = y(v)
            drawLine(gridColor, Offset(left, yy), Offset(left + w, yy), strokeWidth = if (abs(v) < 1e-3f) 1.5f else 1f,
                pathEffect = if (abs(v) < 1e-3f) null else PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
            val text = measurer.measure(axisLabel(v, unit), style)
            drawText(text, topLeft = Offset(left - text.size.width - 4.dp.toPx(), yy - text.size.height / 2))
            v += step
        }
        // x labels every 6 hours
        for (hour in 0..24 step 6) {
            val text = measurer.measure("%02d:00".format(hour % 24), style)
            val xx = x(hour.toFloat())
            drawText(text, topLeft = Offset((xx - text.size.width / 2).coerceIn(left, size.width - text.size.width), size.height - text.size.height))
        }
        val zero = y(if (lo <= 0f && hi >= 0f) 0f else lo)
        series.forEach { s ->
            if (s.points.size < 2) return@forEach
            val path = Path()
            s.points.forEachIndexed { i, (px, py) -> if (i == 0) path.moveTo(x(px), y(py)) else path.lineTo(x(px), y(py)) }
            if (s.fill) {
                val area = Path()
                area.addPath(path)
                area.lineTo(x(s.points.last().first), zero)
                area.lineTo(x(s.points.first().first), zero)
                area.close()
                drawPath(area, s.color.copy(alpha = 0.18f))
            }
            drawPath(path, s.color, style = Stroke(width = 2.dp.toPx()))
        }
    }
}

/** Grouped bar chart. Values can be negative (drawn below the zero line). */
@Composable
fun BarChart(
    labels: List<String>,
    series: List<BarSeries>,
    unit: String,
    modifier: Modifier = Modifier,
    height: Dp = 200.dp,
    labelEvery: Int = 1,
) {
    val measurer = rememberTextMeasurer()
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val style = TextStyle(fontSize = 10.sp, color = labelColor)
    Canvas(modifier.fillMaxWidth().height(height)) {
        val all = series.flatMap { it.values }
        var lo = min(0f, all.minOrNull() ?: 0f)
        var hi = max(0f, all.maxOrNull() ?: 0f)
        if (hi - lo < 1e-3f) hi = lo + 1f
        val step = niceStep(hi - lo)
        lo = floor(lo / step) * step
        hi = ceil(hi / step) * step

        val left = 44.dp.toPx()
        val bottom = 18.dp.toPx()
        val top = 6.dp.toPx()
        val w = size.width - left - 4.dp.toPx()
        val h = size.height - bottom - top
        fun y(v: Float) = top + h * (1 - (v - lo) / (hi - lo))

        var v = lo
        while (v <= hi + step / 2) {
            val yy = y(v)
            drawLine(gridColor, Offset(left, yy), Offset(left + w, yy), strokeWidth = if (abs(v) < 1e-3f) 1.5f else 1f,
                pathEffect = if (abs(v) < 1e-3f) null else PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
            val text = measurer.measure(axisLabel(v, unit), style)
            drawText(text, topLeft = Offset(left - text.size.width - 4.dp.toPx(), yy - text.size.height / 2))
            v += step
        }
        if (labels.isEmpty()) return@Canvas
        val slot = w / labels.size
        val groupW = slot * 0.8f
        val barW = groupW / max(1, series.size)
        labels.forEachIndexed { i, label ->
            val x0 = left + slot * i + (slot - groupW) / 2
            series.forEachIndexed { si, s ->
                val value = s.values.getOrNull(i) ?: return@forEachIndexed
                val y0 = y(0f)
                val y1 = y(value)
                drawBar(s.color, Offset(x0 + barW * si + barW * 0.08f, min(y0, y1)), Size(barW * 0.84f, abs(y1 - y0)))
            }
            if (i % labelEvery == 0) {
                val text = measurer.measure(label, style)
                val cx = left + slot * i + slot / 2
                drawText(text, topLeft = Offset((cx - text.size.width / 2).coerceIn(0f, size.width - text.size.width), size.height - text.size.height))
            }
        }
    }
}

private fun DrawScope.drawBar(color: Color, topLeft: Offset, size: Size) {
    if (size.height < 0.5f) return
    drawRect(color, topLeft, size)
}
