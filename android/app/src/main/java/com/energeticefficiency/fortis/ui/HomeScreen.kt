package com.energeticefficiency.fortis.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ElectricalServices
import androidx.compose.material.icons.filled.EnergySavingsLeaf
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.SolarPower
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.energeticefficiency.fortis.ConnState
import com.energeticefficiency.fortis.Format
import com.energeticefficiency.fortis.Labels
import com.energeticefficiency.fortis.UiState
import java.time.LocalTime
import kotlin.math.abs
import kotlin.math.roundToInt

private fun Map<String, Any?>.n(key: String): Double? = (this[key] as? Number)?.toDouble()

private const val NOMINAL_BATTERY_VOLTAGE = 51.2

/** Summary screen: the house with live power values and the key figures of the day. */
@Composable
fun HomeScreen(state: UiState, modifier: Modifier = Modifier) {
    val d = state.data
    if (d.isEmpty()) {
        EmptyState(state, modifier)
        return
    }
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        HouseScene(d)
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (state.config.demo) DemoBanner()
            (state.conn as? ConnState.Error)?.let { ErrorBanner(it.message) }
            SummaryCards(d)
        }
    }
}

// ---------------------------------------------------------------- illustrated house

private class Iso(val s: Float, val cx: Float, val cy: Float) {
    fun p(x: Float, y: Float, z: Float) = Offset(cx + (x - y) * 0.866f * s, cy + (x + y) * 0.5f * s - z * s)
}

private const val W = 6f // house length
private const val D = 4f // house depth
private const val H = 2.6f // wall height
private const val R = 1.7f // roof rise

private fun DrawScope.poly(iso: Iso, color: Color, vararg pts: Triple<Float, Float, Float>, stroke: Color? = null) {
    val path = Path()
    pts.forEachIndexed { i, (x, y, z) ->
        val o = iso.p(x, y, z)
        if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
    }
    path.close()
    drawPath(path, color)
    if (stroke != null) drawPath(path, stroke, style = Stroke(width = 1.dp.toPx()))
}

private fun t(x: Float, y: Float, z: Float) = Triple(x, y, z)

/** A box seen from +x/+y: draws top, front (y = y1) and side (x = x1) faces. */
private fun DrawScope.box(iso: Iso, x0: Float, x1: Float, y0: Float, y1: Float, z0: Float, z1: Float, front: Color, side: Color, top: Color) {
    val edge = Color(0x22000000)
    poly(iso, side, t(x1, y0, z0), t(x1, y1, z0), t(x1, y1, z1), t(x1, y0, z1), stroke = edge)
    poly(iso, front, t(x0, y1, z0), t(x1, y1, z0), t(x1, y1, z1), t(x0, y1, z1), stroke = edge)
    poly(iso, top, t(x0, y0, z1), t(x1, y0, z1), t(x1, y1, z1), t(x0, y1, z1), stroke = edge)
}

private data class Wire(val points: List<Triple<Float, Float, Float>>, val direction: Int, val color: Color)

private fun DrawScope.wire(iso: Iso, wire: Wire, phase: Float, base: Color) {
    val pts = wire.points.map { (x, y, z) -> iso.p(x, y, z) }
    for (i in 0 until pts.size - 1) drawLine(base, pts[i], pts[i + 1], strokeWidth = 2.5.dp.toPx(), cap = StrokeCap.Round)
    if (wire.direction == 0) return
    val lengths = (0 until pts.size - 1).map { (pts[it + 1] - pts[it]).getDistance() }
    val total = lengths.sum()
    for (k in 0 until 3) {
        var f = (phase + k / 3f) % 1f
        if (wire.direction < 0) f = 1f - f
        var dist = f * total
        var seg = 0
        while (seg < lengths.size - 1 && dist > lengths[seg]) {
            dist -= lengths[seg]; seg++
        }
        val a = pts[seg]
        val b = pts[seg + 1]
        val r = if (lengths[seg] > 0) dist / lengths[seg] else 0f
        drawCircle(wire.color, radius = 3.5.dp.toPx(), center = Offset(a.x + (b.x - a.x) * r, a.y + (b.y - a.y) * r))
    }
}

private fun flow(watts: Double?, positiveForward: Boolean): Int {
    if (watts == null || abs(watts) < 10) return 0
    return if ((watts > 0) == positiveForward) 1 else -1
}

@Composable
private fun HouseScene(d: Map<String, Any?>) {
    val pv = d.n("pv_power")
    val load = d.n("load_power")
    val battery = d.n("battery_power") // > 0 discharging
    val grid = d.n("grid_power") // > 0 export
    val soc = d.n("battery_soc")
    val hour = LocalTime.now().hour
    val night = (pv ?: 0.0) < 20 && (hour >= 17 || hour < 7)

    val sky = if (night) listOf(Color(0xFF1C2742), Color(0xFF34466B), Color(0xFF55688F))
    else listOf(Color(0xFFB9D5F0), Color(0xFFDCEAF7), Color(0xFFF3F7FB))
    val ink = if (night) Color.White else Color(0xFF1D2A3A)
    val subInk = if (night) Color(0xFFD5DEEE) else Color(0xFF55657A)

    val transition = rememberInfiniteTransition(label = "house")
    val phase by transition.animateFloat(
        0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart), label = "phase",
    )

    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(maxWidthFor())
            .background(Brush.verticalGradient(sky)),
    ) {
        val w = maxWidth
        val density = LocalDensity.current
        val wPx = with(density) { w.toPx() }
        val iso = Iso(s = wPx / 11.5f, cx = wPx * 0.42f, cy = wPx * 0.50f)
        fun dp(o: Offset): Pair<Dp, Dp> = with(density) { o.x.toDp() to o.y.toDp() }

        val wires = listOf(
            Wire(listOf(t(2.2f, 3.8f, 2.75f), t(2.2f, 4.15f, 2.55f), t(2.2f, 4.15f, 1.8f)), flow(pv, true), SolarColor),
            Wire(listOf(t(1.8f, 4.15f, 1.3f), t(1.2f, 4.3f, 1.3f)), flow(battery, false), BatteryColor),
            Wire(listOf(t(2.6f, 4.15f, 1.4f), t(3.1f, 4.0f, 1.4f)), flow(load, true), HomeColor),
            Wire(listOf(t(W, 3.2f, 2.1f), t(8.8f, 1.6f, 3.0f)), flow(grid, true), GridColor),
        )

        Canvas(Modifier.fillMaxSize()) {
            // sun or moon
            val orb = Offset(size.width * 0.12f, size.width * 0.12f)
            if (night) {
                drawCircle(Color(0xFFF4F1DE), radius = size.width * 0.04f, center = orb)
                drawCircle(sky[0], radius = size.width * 0.035f, center = orb + Offset(size.width * 0.018f, -size.width * 0.01f))
            } else {
                drawCircle(Color(0x55FFD54F), radius = size.width * 0.075f, center = orb)
                drawCircle(Color(0xFFFFC93C), radius = size.width * 0.045f, center = orb)
            }
            // soft clouds
            if (!night) {
                val c = Color(0x88FFFFFF)
                listOf(0.62f to 0.09f, 0.70f to 0.07f, 0.78f to 0.095f).forEach { (x, y) ->
                    drawCircle(c, radius = size.width * 0.05f, center = Offset(size.width * x, size.width * y))
                }
            }

            // ground plate
            poly(iso, if (night) Color(0xFF46587C) else Color(0xFFE2E9F1),
                t(-0.6f, -0.6f, 0f), t(9.4f, -0.6f, 0f), t(9.4f, 5.0f, 0f), t(-0.6f, 5.0f, 0f))

            val wallFront = if (night) Color(0xFFD9E0EC) else Color(0xFFF8FAFD)
            val wallSide = if (night) Color(0xFFB9C3D6) else Color(0xFFE2E8F0)
            val roof = if (night) Color(0xFFA9B5CA) else Color(0xFFD6DEE8)
            val edge = Color(0x1F000000)
            // side wall + gable (x = W)
            poly(iso, wallSide, t(W, 0f, 0f), t(W, D, 0f), t(W, D, H), t(W, D / 2, H + R), t(W, 0f, H), stroke = edge)
            // front wall (y = D)
            poly(iso, wallFront, t(0f, D, 0f), t(W, D, 0f), t(W, D, H), t(0f, D, H), stroke = edge)
            // windows (lit at night)
            val glass = if (night) Color(0xFFFFE08A) else Color(0xFFB8CDEA)
            listOf(3.5f to 4.3f, 4.7f to 5.5f).forEach { (a, b) ->
                poly(iso, glass, t(a, D, 0.9f), t(b, D, 0.9f), t(b, D, 2.0f), t(a, D, 2.0f), stroke = Color.White)
            }
            poly(iso, glass, t(W, 1.2f, 0.9f), t(W, 2.6f, 0.9f), t(W, 2.6f, 2.0f), t(W, 1.2f, 2.0f), stroke = Color.White)
            // door
            poly(iso, if (night) Color(0xFF8C98AE) else Color(0xFFCBD5E1), t(2.85f, D, 0f), t(3.25f, D, 0f), t(3.25f, D, 1.7f), t(2.85f, D, 1.7f))
            // roof (front plane, with a small overhang)
            poly(iso, roof, t(-0.2f, D + 0.25f, H - 0.2f), t(W + 0.2f, D + 0.25f, H - 0.2f), t(W + 0.2f, D / 2, H + R), t(-0.2f, D / 2, H + R), stroke = edge)
            // solar panels: 4 x 2 on the front roof plane
            for (col in 0 until 4) for (row in 0 until 2) {
                val u0 = 1.0f + col * 1.05f
                val u1 = u0 + 0.95f
                val v0 = 0.12f + row * 0.4f
                val v1 = v0 + 0.36f
                fun rp(u: Float, v: Float) = t(u, D + 0.25f - v * (D / 2 + 0.25f), H - 0.2f + v * (R + 0.2f))
                val (ax, ay, az) = rp(u0, v0)
                val (bx, by, bz) = rp(u1, v0)
                val (cx, cy, cz) = rp(u1, v1)
                val (dx, dy, dz) = rp(u0, v1)
                val path = Path().apply {
                    val a = iso.p(ax, ay, az); val b = iso.p(bx, by, bz); val c = iso.p(cx, cy, cz); val e = iso.p(dx, dy, dz)
                    moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c.x, c.y); lineTo(e.x, e.y); close()
                }
                drawPath(path, Brush.linearGradient(listOf(Color(0xFF2F4FC9), Color(0xFF6E8CF2))))
                drawPath(path, Color(0x66FFFFFF), style = Stroke(width = 1.dp.toPx()))
            }
            // battery and inverter boxes against the front wall
            box(iso, 0.3f, 1.2f, D, D + 0.6f, 0f, 1.9f, Color(0xFFF4F6F9), Color(0xFFDDE3EB), Color.White)
            box(iso, 1.8f, 2.6f, D, D + 0.3f, 1.0f, 1.8f, Color(0xFFF4F6F9), Color(0xFFDDE3EB), Color.White)
            // battery level strip on the battery front
            val lvl = ((soc ?: 0.0) / 100).toFloat().coerceIn(0f, 1f)
            poly(iso, Color(0xFFD5DCE5), t(0.45f, D + 0.6f, 0.3f), t(0.6f, D + 0.6f, 0.3f), t(0.6f, D + 0.6f, 1.6f), t(0.45f, D + 0.6f, 1.6f))
            poly(iso, BatteryColor, t(0.45f, D + 0.6f, 0.3f), t(0.6f, D + 0.6f, 0.3f), t(0.6f, D + 0.6f, 0.3f + 1.3f * lvl), t(0.45f, D + 0.6f, 0.3f + 1.3f * lvl))
            // grid pole
            val poleColor = if (night) Color(0xFFC9D2E3) else Color(0xFF8592A6)
            drawLine(poleColor, iso.p(8.8f, 1.6f, 0f), iso.p(8.8f, 1.6f, 3.3f), strokeWidth = 3.dp.toPx())
            drawLine(poleColor, iso.p(8.4f, 2.0f, 3.0f), iso.p(9.2f, 1.2f, 3.0f), strokeWidth = 2.5.dp.toPx())

            val wireBase = if (night) Color(0x88FFFFFF) else Color(0x66FFFFFF)
            wires.forEach { wire(iso, it, phase, wireBase) }
        }

        // ---- labels: Solare, Casa, Rete in a row at the top, Batteria at the bottom, joined by elbow lines
        val labelTop = w * 0.03f
        val labelLine = labelTop + 52.dp
        val columns = listOf(w * 0.04f, w * 0.37f, w * 0.70f)
        val anchors = listOf(
            iso.p(2.6f, 3.0f, 3.5f), // panels
            iso.p(W, D / 2, H + R), // gable
            iso.p(8.8f, 1.6f, 3.3f), // grid pole
        )
        val batteryAnchor = iso.p(0.75f, D + 0.6f, 0f)
        val lineColor = ink.copy(alpha = 0.45f)
        Canvas(Modifier.fillMaxSize()) {
            val y = labelLine.toPx()
            anchors.forEachIndexed { i, a ->
                val x = columns[i].toPx()
                drawLine(lineColor, a, Offset(a.x, y), strokeWidth = 1.dp.toPx())
                drawLine(lineColor, Offset(a.x, y), Offset(x, y), strokeWidth = 1.dp.toPx())
            }
            drawLine(lineColor, batteryAnchor, Offset(batteryAnchor.x, size.height - 66.dp.toPx()), strokeWidth = 1.dp.toPx())
        }
        val gridStatus = when {
            grid == null || abs(grid) < 10 -> "Nessuno scambio"
            grid > 0 -> "Immissione"
            else -> "Prelievo"
        }
        SceneLabel(Format.power(pv), "SOLARE", null, ink, subInk, Modifier.offset(x = columns[0], y = labelTop))
        SceneLabel(Format.power(load), "CASA", null, ink, subInk, Modifier.offset(x = columns[1], y = labelTop))
        SceneLabel(Format.power(grid?.let(::abs)), "RETE", null, ink, subInk, Modifier.offset(x = columns[2], y = labelTop))
        Text(
            gridStatus, color = Color(0xFF14A3A0), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
            modifier = Modifier.offset(x = columns[2], y = labelLine + 4.dp),
        )
        val batteryStatus = when {
            battery == null || abs(battery) < 10 -> "In attesa"
            battery > 0 -> "In scarica"
            else -> "In carica"
        }
        val (bx, _) = dp(batteryAnchor)
        SceneLabel(
            "${Format.power(battery?.let(::abs))} · ${soc?.roundToInt() ?: "—"}%", "BATTERIA", batteryStatus, ink, subInk,
            Modifier.align(Alignment.BottomStart).offset(x = bx - 4.dp, y = (-6).dp),
        )
    }
}

@Composable
private fun maxWidthFor(): Dp {
    // the scene is drawn in a square-ish box proportional to the screen width
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    return (config.screenWidthDp * 1.18f).dp
}

@Composable
private fun SceneLabel(value: String, title: String, status: String?, ink: Color, subInk: Color, modifier: Modifier) {
    Column(modifier.widthIn(max = 200.dp)) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = ink, maxLines = 1)
        Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = subInk, maxLines = 1)
        if (status != null) {
            Text(status, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Color(0xFF14A3A0), maxLines = 1)
        }
    }
}

// ---------------------------------------------------------------- summary cards

@Composable
private fun SummaryCards(d: Map<String, Any?>) {
    val soc = d.n("battery_soc")
    val capacityAh = d.n("battery_capacity")
    val storedKwh = if (soc != null && capacityAh != null && capacityAh > 0) capacityAh * NOMINAL_BATTERY_VOLTAGE * soc / 100 / 1000 else null
    val todayPv = d.n("today_production")
    val todayLoad = d.n("today_load")
    val todayImport = d.n("today_import")
    val todayExport = d.n("today_export")
    val selfSufficiency = if (todayLoad != null && todayImport != null && todayLoad > 0) {
        ((1 - todayImport / todayLoad) * 100).coerceIn(0.0, 100.0)
    } else null

    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SummaryCard(Modifier.weight(1f), Icons.Filled.Bolt, "Stato inverter",
            (d["running_state"] as? String)?.let(Labels::value) ?: "—", null)
        Card(
            Modifier.weight(1f),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(storedKwh?.let { String.format(java.util.Locale.ITALY, "%.2f", it) } ?: "${soc?.roundToInt() ?: "—"}",
                        style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(4.dp))
                    Text(if (storedKwh != null) "kWh" else "%", style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(bottom = 4.dp))
                }
                Text("Energia in batteria", color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                BatterySegments(soc)
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SummaryCard(Modifier.weight(1f), Icons.Filled.SolarPower, "Prodotta oggi", Format.energy(todayPv), null, SolarColor)
        SummaryCard(Modifier.weight(1f), Icons.Filled.Home, "Consumata oggi", Format.energy(todayLoad), null, HomeColor)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SummaryCard(Modifier.weight(1f), Icons.Filled.EnergySavingsLeaf, "Autosufficienza oggi",
            selfSufficiency?.let { "${it.roundToInt()}%" } ?: "—", "quota dei consumi non presa dalla rete", BatteryColor)
        SummaryCard(Modifier.weight(1f), Icons.Filled.ElectricalServices, "Rete oggi",
            "↓ ${Format.energy(todayImport)}", "↑ ${Format.energy(todayExport)} immessa", GridColor)
    }
}

@Composable
private fun SummaryCard(modifier: Modifier, icon: ImageVector, title: String, value: String, note: String?, tint: Color = MaterialTheme.colorScheme.primary) {
    Card(
        modifier,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(32.dp).clip(CircleShape).background(tint.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            }
            Text(title, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
        }
    }
}

@Composable
private fun BatterySegments(soc: Double?) {
    val filled = ((soc ?: 0.0) / 10).roundToInt().coerceIn(0, 10)
    val low = (soc ?: 0.0) <= 20
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.fillMaxWidth()) {
        for (i in 0 until 10) {
            val color = when {
                i >= filled -> MaterialTheme.colorScheme.surfaceContainerHighest
                low -> Color(0xFFE8C547)
                else -> HomeColor
            }
            Box(Modifier.weight(1f).height(16.dp).clip(RoundedCornerShape(5.dp)).background(color))
        }
    }
}
