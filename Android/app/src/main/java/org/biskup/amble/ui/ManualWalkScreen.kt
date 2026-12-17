package org.biskup.amble.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.biskup.amble.AmbleApp
import org.biskup.amble.ble.Alert
import org.biskup.amble.core.WalkRecorder
import org.biskup.amble.data.Units
import org.biskup.amble.data.tr
import java.util.Locale

/** The Walk tab for pads without Bluetooth: a timer, and a form for the numbers when the walk ends. */
@Composable
fun ManualWalkScreen(app: AmbleApp, units: Units) {
    val walk = app.manual
    // The timer works from dates, so a locked phone loses nothing; this only redraws the clock.
    var tick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(walk.isRunning, walk.isPaused) {
        while (true) { tick = System.currentTimeMillis(); delay(1000) }
    }
    val seconds = remember(tick, walk.isRunning, walk.isPaused, walk.isAwaitingDetails) { walk.activeSeconds().toInt() }

    val nudgeContext = when {
        walk.isPaused -> NudgeContext.Paused
        walk.isRunning -> NudgeContext.Walking(NudgeContext.Pace.Medium)   // the speed is unknown, so a walk counts as medium
        else -> NudgeContext.Idle(app.goals.isCurrentWeekComplete)
    }
    val bubble = rememberNudge(nudgeContext, { app.goals.companion }, app.settings.bubblesOn)

    Column(
        Modifier.fillMaxSize().padding(horizontal = 16.dp).padding(bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Spacer(Modifier.weight(1f))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            AnimalView(app.goals.companion, 1.2, walk.isRunning && !walk.isPaused, Modifier.heightIn(max = 220.dp).aspectRatio(ANIMAL_ASPECT))
            androidx.compose.animation.AnimatedVisibility(
                visible = bubble != null, modifier = Modifier.align(Alignment.TopStart),
                enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut(),
            ) {
                var last by remember { mutableStateOf("") }
                if (bubble != null) last = bubble
                SpeechBubble(last, Modifier.widthIn(max = 230.dp))
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(clock(seconds), style = speedStyle(72.dp), maxLines = 1)
            if (walk.isPaused) Text(tr("paused"), style = MaterialTheme.typography.titleMedium, color = Brand.accent)
        }
        Text(
            if (walk.isRunning) tr("Walking on your pad. Press Stop when you are done, then enter what its display shows.")
            else tr("Start the timer when you start your pad. Afterwards you enter the distance from its display."),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (walk.isRunning) {
                if (walk.isPaused) BigButton(tr("Resume"), Brand.gradient, Modifier.weight(1f)) { walk.resume() }
                else BigButton(tr("Pause"), solid(Brand.teal), Modifier.weight(1f)) { walk.pause() }
                BigButton(tr("Stop"), solid(Color(0xFFD93025)), Modifier.weight(1f)) {
                    if (!walk.stop()) {
                        app.manualAlert = Alert(
                            app.tr("Walk too short"),
                            app.tr("That walk lasted less than %lld seconds, so it was not saved to Health.", WalkRecorder.MINIMUM_WALK_SECONDS.toInt()),
                        )
                    }
                }
            } else {
                BigButton(tr("Start"), Brand.gradient, Modifier.fillMaxWidth()) { walk.begin() }
            }
        }
    }

    if (walk.isAwaitingDetails) ManualWalkDetails(app, units)
}

private fun clock(s: Int) = if (s >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s % 3600 / 60, s % 60)
else String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60)

private fun parseNumber(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()

/** Asks for what the pad's display showed. Only the distance is required. */
@Composable
private fun ManualWalkDetails(app: AmbleApp, units: Units) {
    val walk = app.manual
    var distance by remember { mutableStateOf("") }
    var steps by remember { mutableStateOf("") }
    var energy by remember { mutableStateOf("") }
    val meters = (parseNumber(distance) ?: 0.0) * 1000 * units.kmPerSpeedUnit
    val tooFar = meters > walk.plausibleMaxMeters
    val canSave = meters > 0 && !tooFar
    val unit = if (units.isMetric) "km" else "mi"

    AlertDialog(
        onDismissRequest = {},   // the walk has to be saved or discarded
        title = { Text(tr("Save walk")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${tr("Time")}: ${WalkFormat.clock(walk.activeSeconds())}", style = MaterialTheme.typography.bodyLarge)
                OutlinedTextField(
                    distance, { distance = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(tr("Distance")) }, placeholder = { Text(tr("Required")) }, suffix = { Text(unit) },
                    isError = tooFar, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    supportingText = {
                        if (tooFar) Text(tr("That is further than anyone walks in this time. Please check the distance."))
                        else Text(tr("Required. Use the distance shown on your pad."))
                    },
                )
                OutlinedTextField(
                    steps, { steps = it.filter(Char::isDigit) }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(tr("Steps")) }, placeholder = { Text(tr("Optional")) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                OutlinedTextField(
                    energy, { energy = it.filter(Char::isDigit) }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(tr("Energy")) }, placeholder = { Text(tr("Optional")) }, suffix = { Text("kcal") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    supportingText = { Text(tr("Optional. Without steps or energy, Amble estimates them from the distance and your average speed.")) },
                )
            }
        },
        confirmButton = {
            TextButton(enabled = canSave, onClick = {
                val session = walk.finish(
                    meters, steps.toIntOrNull()?.takeIf { it > 0 }, energy.toIntOrNull()?.takeIf { it > 0 }, app.stride.stepModel,
                )
                if (session != null) app.saveWalk(session)
            }) { Text(tr("Save")) }
        },
        dismissButton = {
            TextButton(onClick = { walk.discard() }) { Text(tr("Discard"), color = MaterialTheme.colorScheme.error) }
        },
    )
}
