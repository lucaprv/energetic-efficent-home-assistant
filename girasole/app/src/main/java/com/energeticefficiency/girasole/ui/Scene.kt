package com.energeticefficiency.girasole.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.energeticefficiency.fortis.Format
import kotlin.math.abs
import kotlin.math.hypot

/** Below this power (W) a flow counts as stopped. */
private const val IDLE = 15.0

/** Power of each part, W. grid > 0 = export, battery > 0 = discharge. */
class Flows(val pv: Double, val load: Double, val grid: Double, val battery: Double, val soc: Double?)

/**
 * The plant as a small landscape: panels, house, battery and grid pole above the ground, the inverter below,
 * joined by lines whose dots run in the direction of the energy. Everything is drawn here, no image files.
 */
@Composable
fun PlantScene(f: Flows, day: Boolean) {
    val phase by rememberInfiniteTransition(label = "flow").animateFloat(
        0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing)), label = "phase",
    )
    val measurer = rememberTextMeasurer()
    val gridWord = if (f.grid > IDLE) "Immissione" else if (f.grid < -IDLE) "Prelievo" else "Rete"
    val batteryWord = "Batteria" + (f.soc?.let { " ${it.toInt()}%" } ?: "")
    val description = "Sole ${Format.power(f.pv)}, Casa ${Format.power(f.load)}, " +
        "$batteryWord ${Format.power(abs(f.battery))}, $gridWord ${Format.power(abs(f.grid))}"
    Canvas(
        Modifier.fillMaxWidth().height(310.dp).clip(RoundedCornerShape(16.dp)).semantics { contentDescription = description },
    ) {
        val w = size.width
        val u = w / 360f // drawing unit: the scene is 360 wide
        val ground = size.height * 0.66f
        val ink = if (day) Color(0xFF16302E) else Color(0xFFE6F1EF)
        val soil = if (day) Color(0xFFDCEBDD) else Color(0xFF14231F)
        drawRect(Brush.verticalGradient(if (day) listOf(Color(0xFFBFE3EE), Color(0xFFFFF3D2)) else listOf(Color(0xFF0B1B33), Color(0xFF29425A)), endY = ground))
        sky(day, u)
        hills(day, ground, u)
        drawRect(soil, Offset(0f, ground), Size(w, size.height - ground))

        val xSun = 48 * u
        val xHome = 152 * u
        val xBattery = 244 * u
        val xGrid = 318 * u
        panels(xSun, ground, u)
        house(xHome, ground, u, lit = !day)
        battery(xBattery, ground, u, f.soc)
        pole(xGrid, ground, u, ink)

        val hub = Offset(xHome, size.height - 34 * u)
        val low = hub.y
        fun side(x: Float) = listOf(Offset(x, ground), Offset(x, low), hub)
        cable(side(xSun), f.pv, SunColor, ink, phase, u)
        cable(listOf(hub, Offset(xHome, ground)), f.load, HouseColor, ink, phase, u)
        cable(side(xGrid), -f.grid, PylonColor, ink, phase, u)
        cable(side(xBattery), f.battery, AccuColor, ink, phase, u, corner = low - 18 * u)
        inverter(hub, u, day)

        label(measurer, Format.power(f.pv), "Sole", xSun, ground - 88 * u, ink)
        label(measurer, Format.power(f.load), "Casa", xHome, ground - 138 * u, ink)
        label(measurer, Format.power(abs(f.battery)), batteryWord, xBattery, ground - 84 * u, ink)
        label(measurer, Format.power(abs(f.grid)), gridWord, xGrid, ground - 128 * u, ink)
    }
}

private fun DrawScope.label(m: TextMeasurer, value: String, name: String, x: Float, y: Float, color: Color) {
    val v = m.measure(value, TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold, color = color))
    val n = m.measure(name, TextStyle(fontSize = 11.sp, color = color))
    fun left(width: Int) = (x - width / 2f).coerceIn(4.dp.toPx(), size.width - width - 4.dp.toPx())
    drawText(v, topLeft = Offset(left(v.size.width), y))
    drawText(n, topLeft = Offset(left(n.size.width), y + v.size.height))
}

private fun DrawScope.sky(day: Boolean, u: Float) {
    if (day) {
        val c = Offset(300 * u, 34 * u)
        for (i in 0 until 12) rotate(i * 30f, c) { drawOval(Color(0xFFFFC531), Offset(c.x - 3 * u, c.y - 25 * u), Size(6 * u, 12 * u)) }
        drawCircle(Color(0xFFF5A300), 12 * u, c)
    } else {
        drawCircle(Color(0xFFF4EBC4), 13 * u, Offset(300 * u, 34 * u))
        drawCircle(Color(0xFF0F2039), 12 * u, Offset(306 * u, 30 * u))
        for ((x, y) in listOf(30 to 20, 84 to 44, 226 to 22, 262 to 52, 200 to 60)) drawCircle(Color.White.copy(alpha = 0.7f), 1.3f * u, Offset(x * u, y * u))
    }
}

private fun DrawScope.hills(day: Boolean, ground: Float, u: Float) {
    val far = if (day) Color(0xFFA9D3BE) else Color(0xFF1D3B3A)
    val near = if (day) Color(0xFF7FBF9E) else Color(0xFF18302E)
    fun hill(color: Color, from: Float, top: Float, to: Float) = drawPath(
        Path().apply { moveTo(from * u, ground); quadraticTo((from + to) / 2 * u, ground - top * 2 * u, to * u, ground); close() }, color,
    )
    hill(far, -60f, 46f, 190f)
    hill(far, 130f, 56f, 420f)
    hill(near, 190f, 22f, 400f)
    hill(near, -80f, 18f, 110f)
}

private fun DrawScope.panels(x: Float, ground: Float, u: Float) {
    drawLine(Color(0xFF6C7C85), Offset(x, ground), Offset(x, ground - 24 * u), 4 * u)
    fun p(a: Float, b: Float) = Offset(x + (-32 + 48 * a + 16 * b) * u, ground - (14 + 34 * b) * u)
    val panel = Path().apply {
        moveTo(p(0f, 0f).x, p(0f, 0f).y); lineTo(p(1f, 0f).x, p(1f, 0f).y); lineTo(p(1f, 1f).x, p(1f, 1f).y); lineTo(p(0f, 1f).x, p(0f, 1f).y); close()
    }
    drawPath(panel, Color(0xFF1D4377))
    val line = Color(0xFF9CC4EC)
    for (i in 0..4) drawLine(line, p(i / 4f, 0f), p(i / 4f, 1f), 1.2f * u)
    for (i in 0..3) drawLine(line, p(0f, i / 3f), p(1f, i / 3f), 1.2f * u)
}

private fun DrawScope.house(x: Float, ground: Float, u: Float, lit: Boolean) {
    val wall = if (lit) Color(0xFFCFC7B4) else Color(0xFFFFFAEE)
    drawRect(Color(0xFF8C4A3C), Offset(x + 20 * u, ground - 88 * u), Size(9 * u, 26 * u))
    drawRect(wall, Offset(x - 42 * u, ground - 54 * u), Size(84 * u, 54 * u))
    drawPath(
        Path().apply { moveTo(x - 52 * u, ground - 52 * u); lineTo(x, ground - 94 * u); lineTo(x + 52 * u, ground - 52 * u); close() },
        Color(0xFFB9604B),
    )
    val glass = if (lit) Color(0xFFFFD56B) else Color(0xFF9CCBE0)
    for (dx in listOf(-32f, 14f)) {
        drawRect(glass, Offset(x + dx * u, ground - 42 * u), Size(18 * u, 18 * u))
        drawLine(wall, Offset(x + (dx + 9) * u, ground - 42 * u), Offset(x + (dx + 9) * u, ground - 24 * u), 1.5f * u)
    }
    drawRoundRect(Color(0xFF0F5F5C), Offset(x - 8 * u, ground - 32 * u), Size(16 * u, 32 * u), CornerRadius(2 * u))
}

private fun DrawScope.battery(x: Float, ground: Float, u: Float, soc: Double?) {
    drawRoundRect(Color(0xFF38504E), Offset(x - 7 * u, ground - 50 * u), Size(14 * u, 6 * u), CornerRadius(2 * u))
    drawRoundRect(Color(0xFF38504E), Offset(x - 17 * u, ground - 46 * u), Size(34 * u, 46 * u), CornerRadius(5 * u))
    drawRoundRect(Color(0xFF223331), Offset(x - 13 * u, ground - 42 * u), Size(26 * u, 38 * u), CornerRadius(3 * u))
    val level = ((soc ?: 0.0) / 100).coerceIn(0.0, 1.0).toFloat()
    val h = 36 * u * level
    drawRoundRect(if (level <= 0.2f) PylonColor else Color(0xFF43C98A), Offset(x - 12 * u, ground - 5 * u - h), Size(24 * u, h), CornerRadius(2 * u))
}

private fun DrawScope.pole(x: Float, ground: Float, u: Float, ink: Color) {
    val s = 2.4f * u
    val c = ink.copy(alpha = 0.75f)
    drawLine(c, Offset(x - 13 * u, ground), Offset(x, ground - 90 * u), s)
    drawLine(c, Offset(x + 13 * u, ground), Offset(x, ground - 90 * u), s)
    for ((y, half) in listOf(62f to 20f, 76f to 14f)) drawLine(c, Offset(x - half * u, ground - y * u), Offset(x + half * u, ground - y * u), s)
    drawLine(c, Offset(x - 9 * u, ground - 26 * u), Offset(x + 5 * u, ground - 52 * u), 1.4f * u)
    drawLine(c, Offset(x + 9 * u, ground - 26 * u), Offset(x - 5 * u, ground - 52 * u), 1.4f * u)
}

private fun DrawScope.inverter(c: Offset, u: Float, day: Boolean) {
    drawCircle(if (day) Color.White else Color(0xFF20302D), 24 * u, c)
    drawCircle(Color(0xFF0F5F5C), 24 * u, c, style = Stroke(3 * u))
    drawRoundRect(Color(0xFF0F5F5C), Offset(c.x - 11 * u, c.y - 13 * u), Size(22 * u, 26 * u), CornerRadius(3 * u))
    drawRect(Color(0xFFFFC531), Offset(c.x - 7 * u, c.y - 9 * u), Size(14 * u, 8 * u))
    for (i in -1..1) drawCircle(Color.White, 1.5f * u, Offset(c.x + i * 5 * u, c.y + 6 * u))
}

/** [points] go from the element to the inverter; positive [watts] move that way, negative ones the other way. */
private fun DrawScope.cable(points: List<Offset>, watts: Double, color: Color, ink: Color, phase: Float, u: Float, corner: Float? = null) {
    val pts = if (corner == null) points else points.map { if (it == points.first()) it else Offset(it.x, corner) }
    val active = abs(watts) > IDLE
    val path = Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) } }
    drawPath(path, if (active) color.copy(alpha = 0.55f) else ink.copy(alpha = 0.2f), style = Stroke(3 * u))
    if (!active) return
    val lengths = pts.zipWithNext { a, b -> hypot(b.x - a.x, b.y - a.y) }
    val total = lengths.sum()
    for (i in 0 until 3) {
        val t = (phase + i / 3f) % 1f
        var left = total * if (watts > 0) t else 1 - t
        var k = 0
        while (k < lengths.lastIndex && left > lengths[k]) left -= lengths[k++]
        val a = pts[k]
        val b = pts[k + 1]
        val s = if (lengths[k] > 0) (left / lengths[k]).coerceIn(0f, 1f) else 0f
        drawCircle(color, 4.5f * u, Offset(a.x + (b.x - a.x) * s, a.y + (b.y - a.y) * s))
    }
}
