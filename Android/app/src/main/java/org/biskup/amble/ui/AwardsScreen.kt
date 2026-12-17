package org.biskup.amble.ui

import org.biskup.amble.data.tr

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.biskup.amble.AmbleApp
import org.biskup.amble.core.AchievementId
import org.biskup.amble.core.AnimalId
import org.biskup.amble.data.GoalsStore
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

fun AchievementId.icon(): ImageVector = when (this) {
    AchievementId.FirstSteps -> Icons.AutoMirrored.Filled.DirectionsWalk
    AchievementId.SlowAndSteady -> Icons.Filled.SlowMotionVideo
    AchievementId.BranchToBranch -> Icons.Filled.Schedule
    AchievementId.ThreeToed -> Icons.Filled.Looks3
    AchievementId.LeafEater -> Icons.Filled.Eco
    AchievementId.HangingOn -> Icons.Filled.CalendarMonth
    AchievementId.TreetopHabit -> Icons.Filled.Star
    AchievementId.AroundTheTree -> Icons.Filled.Map
    AchievementId.SlothMarathon -> Icons.Filled.EmojiEvents
    AchievementId.CanopyCrossing -> Icons.Filled.Public
    AchievementId.Unhurried -> Icons.Filled.HourglassBottom
    AchievementId.NightShift -> Icons.Filled.NightsStay
    AchievementId.EarlySloth -> Icons.Filled.WbTwilight
    AchievementId.FarFromTrunk -> Icons.Filled.Hiking
    AchievementId.EndlessBranch -> Icons.Filled.AllInclusive
    AchievementId.RegularVisitor -> Icons.Filled.Repeat
    AchievementId.TreeDweller -> Icons.Filled.Home
    AchievementId.OldGrowth -> Icons.Filled.WorkspacePremium
    AchievementId.LazySunday -> Icons.Filled.LightMode
    AchievementId.Evergreen -> Icons.Filled.Autorenew
    AchievementId.DeepRoots -> Icons.Filled.Park
    AchievementId.LongSiesta -> Icons.Filled.Hotel
    AchievementId.RiverCrossing -> Icons.Filled.Waves
    AchievementId.JungleTrek -> Icons.Filled.Explore
    AchievementId.GrandTour -> Icons.Filled.Flight
}

/** A round badge: filled with the theme gradient when earned, grey with a progress ring while locked. */
@Composable
fun AchievementBadge(id: AchievementId, progress: Double, size: androidx.compose.ui.unit.Dp = 64.dp) {
    val earned = progress >= 1
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    Box(
        Modifier.size(size).let { if (earned) it.shadow(6.dp, CircleShape, ambientColor = Brand.teal, spotColor = Brand.teal) else it }
            .clip(CircleShape).background(if (earned) Brand.gradient else Brush.linearGradient(listOf(track, track))),
        contentAlignment = Alignment.Center,
    ) {
        if (!earned && progress > 0) Canvas(Modifier.fillMaxSize().padding(2.dp)) {
            drawArc(Brand.accent.copy(alpha = 0.7f), -90f, (360 * progress).toFloat(), false, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
        }
        Icon(id.icon(), null, Modifier.size(size * 0.46f), tint = if (earned) Color.White else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f))
    }
}

@Composable
fun AwardsScreen(app: AmbleApp) {
    val store = app.goals
    val context = LocalContext.current
    val earned = AchievementId.entries.filter { store.unlocked[it] != null }.sortedByDescending { store.unlocked[it] }
    // Started ones by progress, highest first; the rest in the order of the enum, which runs from easy to hard.
    val open = AchievementId.entries.filter { store.unlocked[it] == null }
        .sortedWith(compareByDescending<AchievementId> { store.progress(it) }.thenBy { it.ordinal })

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Column(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(tr("%lld of %lld", store.unlocked.size, AchievementId.entries.size), style = speedStyle(44.dp))
            Text(tr("achievements earned"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle(tr("Companions"), Modifier.padding(horizontal = 16.dp))
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp).height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for (animal in AnimalId.entries) {
                    val isEarned = animal in store.unlockedAnimals
                    AnimalCard(animal, store.progress(animal), store.companion == animal, store.lifetimeDistanceMeters) {
                        if (isEarned) store.companion = animal
                    }
                }
            }
        }
        if (earned.isNotEmpty()) Section(tr("Earned"), earned, store)
        if (open.isNotEmpty()) Section(tr("Still to earn"), open, store)
    }
}

@Composable
private fun Section(title: String, ids: List<AchievementId>, store: GoalsStore) {
    Column(Modifier.padding(horizontal = 16.dp).padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle(title)
        // Two cards per row; both are as tall as the taller one.
        for (pair in ids.chunked(2)) {
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (id in pair) AchievementCard(id, store.progress(id), store.unlocked[id], Modifier.weight(1f).fillMaxHeight())
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** One companion in the collection: tap an unlocked animal to let it walk with you; locked ones show a distance. */
@Composable
private fun AnimalCard(animal: AnimalId, progress: Double, selected: Boolean, distanceMeters: Double, onClick: () -> Unit) {
    val context = LocalContext.current
    val earned = progress >= 1
    Column(
        Modifier.width(104.dp).fillMaxHeight().clip(RoundedCornerShape(16.dp))
            .background(Brand.accent.copy(alpha = if (earned) 0.10f else 0.04f))
            .clickable(enabled = earned, onClick = onClick).padding(horizontal = 6.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier.size(64.dp).clip(CircleShape).background(if (earned) Brand.accent.copy(alpha = 0.12f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                .let { if (selected) it.border(3.dp, Brand.accent, CircleShape) else it },
            contentAlignment = Alignment.Center,
        ) {
            FaceIcon(
                animal, Modifier.size(44.dp).alpha(if (earned) 1f else 0.35f),
                grey = !earned,
            )
            if (!earned) Icon(Icons.Filled.Lock, null, Modifier.align(Alignment.BottomEnd).padding(6.dp).size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(animal.title(context), style = MaterialTheme.typography.titleSmall)
        if (earned) {
            Text(
                if (selected) tr("Walking with you") else tr("Tap to choose"),
                style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
                color = if (selected) Brand.accent else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            val left = maxOf(0.0, animal.unlockDistanceMeters - distanceMeters) / 1000
            Text(
                tr("%@ km to go", String.format(Locale.getDefault(), "%.1f", left)),
                style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** One achievement as a card in the grid. */
@Composable
private fun AchievementCard(id: AchievementId, progress: Double, date: java.time.Instant?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val format = remember { DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault()) }
    Column(
        modifier.heightIn(min = 176.dp).alpha(if (date == null) 0.85f else 1f).clip(RoundedCornerShape(16.dp))
            .background(Brand.accent.copy(alpha = if (date == null) 0.04f else 0.10f))
            .padding(top = 14.dp, bottom = 12.dp, start = 8.dp, end = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        AchievementBadge(id, progress, 56.dp)
        Text(id.title(context), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
        Text(id.detail(context), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.weight(1f))
        if (date != null) {
            Text(date.atZone(ZoneId.systemDefault()).format(format), style = MaterialTheme.typography.labelSmall, color = Brand.accent, fontWeight = FontWeight.Medium)
        } else if (progress > 0) {
            Text("${(progress * 100).toInt()} %", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Medium)
        }
    }
}

/** Shown after a walk when something new was earned: a companion gets the whole sheet, achievements a short list. */
@Composable
fun UnlockContent(app: AmbleApp, ids: List<AchievementId>, animals: List<AnimalId>, onDone: () -> Unit) {
    val animal = animals.lastOrNull()
    if (animal != null) NewCompanion(app, animal, ids, onDone)
    else Column(
        Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        FaceIcon(app.goals.companion, Modifier.size(64.dp))
        Text(if (ids.size == 1) tr("Achievement unlocked") else tr("Achievements unlocked"), style = speedStyle(26.dp).copy(fontSize = 24.sp))
        Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            ids.forEach { EarnedRow(it) }
        }
        BigButton(tr("Nice"), Brand.gradient, Modifier.fillMaxWidth(), onClick = onDone)
    }
}

/** A new animal joins: it walks in on its belt, with its name, why it came, and a button to take it along at once. */
@Composable
private fun NewCompanion(app: AmbleApp, animal: AnimalId, ids: List<AchievementId>, onDone: () -> Unit) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var arrived by remember { mutableStateOf(false) }
    val reduce = reduceMotion()
    LaunchedEffect(Unit) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); arrived = true }
    val grow by animateFloatAsState(if (arrived) 1f else 0.8f, if (reduce) androidx.compose.animation.core.snap() else spring(0.68f, Spring.StiffnessLow), label = "grow")
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 16.dp).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.padding(top = 8.dp), contentAlignment = Alignment.Center) {
            // A soft glow behind the animal instead of confetti: this is a calm app.
            Canvas(Modifier.size(340.dp).scale(grow * 1.1f)) {
                drawCircle(Brush.radialGradient(listOf(Brand.green.copy(alpha = 0.32f), Brand.green.copy(alpha = 0f)), center, size.minDimension / 2))
            }
            AnimalView(animal, 2.5, true, Modifier.padding(horizontal = 12.dp).height(190.dp).scale(grow).alpha(if (arrived) 1f else 0f))
        }
        Column(Modifier.padding(top = 20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(tr("New companion").uppercase(), style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.4.sp), color = Brand.accent, fontWeight = FontWeight.SemiBold)
            Text(animal.title(context), style = speedStyle(42.dp))
            Text(
                tr("Your reward for walking %lld km in total.", (animal.unlockDistanceMeters / 1000).toInt()),
                style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
            )
        }
        if (ids.isNotEmpty()) Column(
            Modifier.padding(top = 22.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.accent.copy(alpha = 0.08f)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) { ids.forEach { EarnedRow(it, 44.dp) } }
        Column(Modifier.padding(top = 16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            BigButton(tr("Walk together"), Brand.gradient, Modifier.fillMaxWidth()) { app.goals.companion = animal; onDone() }
            TextButton(onDone, Modifier.fillMaxWidth().heightIn(min = 44.dp)) { Text(tr("Not now")) }
            Text(tr("You can change companions on the Awards tab."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun EarnedRow(id: AchievementId, badge: androidx.compose.ui.unit.Dp = 56.dp) {
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        AchievementBadge(id, 1.0, badge)
        Column(Modifier.weight(1f)) {
            Text(id.title(context), style = MaterialTheme.typography.titleMedium)
            Text(id.detail(context), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
