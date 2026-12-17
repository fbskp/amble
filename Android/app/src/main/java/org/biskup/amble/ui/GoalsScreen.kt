package org.biskup.amble.ui

import org.biskup.amble.data.tr

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.biskup.amble.AmbleApp
import org.biskup.amble.core.WeekSummary
import org.biskup.amble.core.WalkSession
import org.biskup.amble.data.GoalsStore
import org.biskup.amble.data.Units
import org.biskup.amble.data.trPlural
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@Composable
fun GoalsScreen(app: AmbleApp, units: Units, onOpenWalk: (WalkSession) -> Unit, onAllWalks: () -> Unit) {
    val store = app.goals
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        WeekCard(store.currentWeek, store.goals.let { it }, store.streak, store.hasLoaded, store.companion)
        History(store, units)
        if (store.walks.isNotEmpty()) RecentWalks(store.walks, units, onOpenWalk, onAllWalks)
        if (store.hasLoaded && store.report.totals.walks > 0) TotalLabel(store, units)
    }
}

/** The "this week" card: two rings (walks, minutes), the companion, a short message and the streak. */
@Composable
private fun WeekCard(week: WeekSummary, goals: org.biskup.amble.core.WeeklyGoals, streak: Int, loaded: Boolean, animal: org.biskup.amble.core.AnimalId) {
    val context = LocalContext.current
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                GoalRings(goals.walkProgress(week), goals.minuteProgress(week), animal, diameter = 140.dp)
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Legend(tr("Walks"), "${week.walks} / ${goals.walks}", Brand.green)
                    Legend(tr("Minutes"), "${week.minutes} / ${goals.minutes}", Brand.mint)
                }
            }
            Text(
                if (loaded) GoalMessage.text(context, week.walks, week.minutes, goals.walks, goals.minutes) else tr("Loading..."),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
            )
            if (streak > 0) Row(
                Modifier.clip(CircleShape).background(Brand.accent.copy(alpha = 0.12f)).padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Filled.Eco, null, Modifier.height(18.dp), tint = Brand.accent)
                Text(context.trPlural("%lld weeks in a row", streak), color = Brand.accent, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** Minutes per week as bars, with the goal as a dashed line. */
@Composable
private fun History(store: GoalsStore, units: Units) {
    val weeks = store.weeks
    val goal = store.goals
    val label = MaterialTheme.colorScheme.onSurfaceVariant
    val dayMonth = remember(Locale.getDefault()) { DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(tr("Minutes per week"))
        Canvas(Modifier.fillMaxWidth().height(170.dp)) {
            val labelHeight = 22.dp.toPx()
            val plotHeight = size.height - labelHeight
            val top = maxOf(goal.minutes, weeks.maxOfOrNull { it.minutes } ?: 0, 10) * 1.15f
            fun y(minutes: Int) = plotHeight - plotHeight * minutes / top
            if (weeks.isEmpty()) return@Canvas
            val slot = size.width / weeks.size
            val bar = slot * 0.62f
            weeks.forEachIndexed { i, w ->
                val x = i * slot + (slot - bar) / 2
                val met = goal.isMet(w)
                val h = maxOf(plotHeight - y(w.minutes), if (w.minutes > 0) 3.dp.toPx() else 0f)
                drawRoundRect(
                    if (met) Brush.linearGradient(listOf(Brand.teal, Brand.green), Offset(x, plotHeight - h), Offset(x + bar, plotHeight))
                    else Brush.linearGradient(listOf(Brand.accent.copy(alpha = 0.45f), Brand.accent.copy(alpha = 0.45f))),
                    Offset(x, plotHeight - h), Size(bar, h), CornerRadius(5.dp.toPx()),
                )
                if (i % 2 == (weeks.size - 1) % 2) drawIntoCanvas { c ->
                    val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        color = label.toArgb(); textSize = 11.sp.toPx(); textAlign = android.graphics.Paint.Align.CENTER
                    }
                    c.nativeCanvas.drawText(w.start.format(dayMonth), x + bar / 2, size.height - 4.dp.toPx(), p)
                }
            }
            drawLine(label, Offset(0f, y(goal.minutes)), Offset(size.width, y(goal.minutes)), 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
        }
        if (store.hasLoaded && weeks.all { it.walks == 0 }) {
            Text(
                tr("No walks found yet. Amble reads the walks it saved to Apple Health. If you have walked before, allow Amble to read workouts in Settings > Health > Data Access & Devices > Amble."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TotalLabel(store: GoalsStore, units: Units) {
    val t = store.report.totals
    Column(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val style = MaterialTheme.typography.bodySmall
        val color = MaterialTheme.colorScheme.onSurfaceVariant
        Text(tr("%@ walked in total", units.totalDistance(t.distanceMeters)), style = style, color = color, textAlign = TextAlign.Center)
        Text(
            "${WalkFormat.durationMinutes(t.seconds)} · ${String.format(Locale.getDefault(), "%,d", Math.round(t.energyKcal))} kcal · ${tr("avg. %@", units.speedText(t.averageSpeedKmh))}",
            style = style, color = color, textAlign = TextAlign.Center,
        )
    }
}

private val dateFormat get() = DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())
private val timeFormat get() = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(Locale.getDefault())

/** One walk in a list: when on the left, how far and how long on the right. */
@Composable
fun WalkRow(walk: WalkSession, units: Units, onClick: () -> Unit, modifier: Modifier = Modifier, chevron: Boolean = true) {
    val zone = java.time.ZoneId.systemDefault()
    val context = LocalContext.current
    Row(
        modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(walk.start.atZone(zone).format(dateFormat), style = MaterialTheme.typography.titleSmall)
            Text(walk.start.atZone(zone).format(timeFormat), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(units.distance(walk.distanceMeters), style = MaterialTheme.typography.titleSmall)
            Text(WalkFormat.duration(context, walk.activeSeconds), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (chevron) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The newest walks on the Goals tab, with a link to all of them. */
@Composable
private fun RecentWalks(walks: List<WalkSession>, units: Units, onOpen: (WalkSession) -> Unit, onAll: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SectionTitle(tr("Walks"), Modifier.weight(1f))
            if (walks.size > SHOWN) TextButton(onAll) { Text(tr("All walks")) }
        }
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
            Column {
                walks.take(SHOWN).forEachIndexed { i, w ->
                    if (i > 0) Divider()
                    WalkRow(w, units, { onOpen(w) })
                }
            }
        }
    }
}

private const val SHOWN = 5
