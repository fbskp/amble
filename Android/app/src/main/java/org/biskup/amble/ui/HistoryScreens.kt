package org.biskup.amble.ui

import org.biskup.amble.data.tr

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.biskup.amble.AmbleApp
import org.biskup.amble.core.WalkSegment
import org.biskup.amble.core.WalkSession
import org.biskup.amble.core.secondsUntil
import org.biskup.amble.data.Units
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Every walk, grouped by month, newest first. */
@Composable
fun AllWalksScreen(app: AmbleApp, units: Units, onOpen: (WalkSession) -> Unit) {
    val zone = ZoneId.systemDefault()
    val monthFormat = remember { DateTimeFormatter.ofPattern("LLLL yyyy", Locale.getDefault()) }
    val months = app.goals.walks.groupBy { it.start.atZone(zone).toLocalDate().withDayOfMonth(1) }.toSortedMap(compareByDescending { it })
    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for ((month, walks) in months) {
            item(key = month.toString()) {
                Text(month.format(monthFormat), Modifier.padding(top = 12.dp, bottom = 4.dp, start = 4.dp), style = MaterialTheme.typography.titleSmall, color = Brand.accent)
            }
            items(walks.sortedByDescending { it.start }, key = { it.start.toEpochMilli() }) { walk ->
                Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) { WalkRow(walk, units, { onOpen(walk) }) }
            }
        }
    }
}

/** One walk: its numbers and how the speed changed along the way. */
@Composable
fun WalkDetailScreen(app: AmbleApp, walk: WalkSession, units: Units) {
    val context = LocalContext.current
    val zone = ZoneId.systemDefault()
    val time = remember { DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(Locale.getDefault()) }
    val pauses = walk.pauses ?: emptyList()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Text(
            "${walk.start.atZone(zone).format(time)} – ${walk.end.atZone(zone).format(time)}",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // A manual walk only has the totals the user entered, so there is no speed curve to show.
        if (walk.isManual == true) {
            Text(tr("Entered by hand"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else SpeedCard(walk, units)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MetricTile(tr("Time"), WalkFormat.clock(walk.activeSeconds), Modifier.weight(1f))
                MetricTile(tr("Distance"), units.distance(walk.distanceMeters), Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MetricTile(if (walk.stepsEstimated == false) tr("Steps") else tr("Steps (est.)"), String.format(Locale.getDefault(), "%,d", walk.steps), Modifier.weight(1f))
                MetricTile(tr("Energy"), "${Math.round(walk.energyKcal)} kcal", Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MetricTile(tr("Average speed"), units.speedText(walk.averageSpeedKmh), Modifier.weight(1f))
                MetricTile(
                    tr("Pauses"),
                    if (pauses.isEmpty()) "–" else "${pauses.size} · ${WalkFormat.duration(context, pauses.sumOf { it.start.secondsUntil(it.end) })}",
                    Modifier.weight(1f),
                )
            }
        }
    }
}

private class SpeedPoint(val time: Instant, val kmh: Double, val stretch: Int)

private fun points(segments: List<WalkSegment>): List<SpeedPoint> {
    var stretch = 0
    var previousEnd: Instant? = null
    val out = mutableListOf<SpeedPoint>()
    for (s in segments) {
        if (s.seconds < 10) continue   // a few seconds at the end say little about the pace
        val prev = previousEnd
        if (prev != null && prev.secondsUntil(s.start) > 1) stretch += 1
        previousEnd = s.end
        out += SpeedPoint(s.start.plusMillis((s.seconds * 500).toLong()), s.speedKmh, stretch)
    }
    return out
}

@Composable
private fun SpeedCard(walk: WalkSession, units: Units) {
    val points = remember(walk) { walk.segments?.let(::points) ?: emptyList() }
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle(tr("Speed"))
            if (points.size >= 2) SpeedChart(walk, points, units)
            else Text(
                tr("The speed curve is shown for walks recorded with this version of Amble or later."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SpeedChart(walk: WalkSession, points: List<SpeedPoint>, units: Units) {
    val label = MaterialTheme.colorScheme.onSurfaceVariant
    val zone = ZoneId.systemDefault()
    val clock = remember { DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(Locale.getDefault()) }
    val top = maxOf(units.speed(4.0), (points.maxOf { units.speed(it.kmh) }) + 0.5)
    val t0 = points.first().time.toEpochMilli()
    val t1 = points.last().time.toEpochMilli()
    Column {
        Text(units.speedSymbol, style = MaterialTheme.typography.labelSmall, color = label)
        Canvas(Modifier.fillMaxWidth().height(170.dp)) {
            val axis = 20.dp.toPx()
            val plotH = size.height - axis
            fun x(t: Instant) = if (t1 > t0) ((t.toEpochMilli() - t0).toFloat() / (t1 - t0)) * size.width else 0f
            fun y(kmh: Double) = (plotH - plotH * (units.speed(kmh) / top)).toFloat()
            // grid and axis labels
            for (i in 0..3) {
                val gx = size.width * i / 3
                drawLine(label.copy(alpha = 0.2f), Offset(gx, 0f), Offset(gx, plotH), 1.dp.toPx())
                val t = Instant.ofEpochMilli(t0 + (t1 - t0) * i / 3)
                drawIntoCanvas { c ->
                    val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        color = label.toArgb(); textSize = 11.sp.toPx()
                        textAlign = when (i) { 0 -> android.graphics.Paint.Align.LEFT; 3 -> android.graphics.Paint.Align.RIGHT; else -> android.graphics.Paint.Align.CENTER }
                    }
                    c.nativeCanvas.drawText(t.atZone(zone).format(clock), gx, size.height - 3.dp.toPx(), p)
                }
            }
            for (stretch in points.groupBy { it.stretch }.values) {
                if (stretch.size < 2) continue
                val line = Path(); val area = Path()
                // smooth curve through the points (monotone-ish: control points at the midpoint in x)
                stretch.forEachIndexed { i, p ->
                    val px = x(p.time); val py = y(p.kmh)
                    if (i == 0) { line.moveTo(px, py); area.moveTo(px, plotH); area.lineTo(px, py) }
                    else {
                        val q = stretch[i - 1]; val qx = x(q.time); val qy = y(q.kmh); val mx = (qx + px) / 2
                        line.cubicTo(mx, qy, mx, py, px, py); area.cubicTo(mx, qy, mx, py, px, py)
                    }
                }
                area.lineTo(x(stretch.last().time), plotH); area.close()
                drawPath(area, Brush.verticalGradient(listOf(Brand.green.copy(alpha = 0.35f), Brand.green.copy(alpha = 0.02f)), 0f, plotH))
                drawPath(line, Brand.accent, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
            }
            val avg = y(walk.averageSpeedKmh)
            drawLine(label, Offset(0f, avg), Offset(size.width, avg), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
        }
    }
}
