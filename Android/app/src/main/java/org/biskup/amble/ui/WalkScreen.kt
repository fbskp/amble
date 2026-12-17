package org.biskup.amble.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.biskup.amble.AmbleApp
import org.biskup.amble.ble.PadConnection
import org.biskup.amble.core.AnimalId
import org.biskup.amble.data.Units
import org.biskup.amble.data.tr

/** The speed read-out's text style: bold, rounded, with the brand gradient. */
@Composable
fun speedStyle(size: Dp): TextStyle = TextStyle(
    fontSize = with(androidx.compose.ui.platform.LocalDensity.current) { size.toSp() },
    fontWeight = FontWeight.Bold, fontFamily = FontFamily.SansSerif,
    brush = Brand.textGradient, fontFeatureSettings = "tnum",
)

@Composable
fun WalkScreen(app: AmbleApp, units: Units, onOpenSettings: () -> Unit) {
    val pad = app.pad
    val context = LocalContext.current
    var showPresets by remember { mutableStateOf(false) }
    val companion = app.goals.companion
    val speed = pad.data.speedKmh ?: 0.0
    val awake = pad.isBeltActive || pad.isStopping || speed > 0.1
    val canPickSpeed = pad.canControl && pad.isBeltActive

    val nudgeContext = when {
        pad.isPaused -> NudgeContext.Paused
        pad.isBeltActive -> NudgeContext.walking(speed)
        else -> NudgeContext.Idle(app.goals.isCurrentWeekComplete)
    }
    val bubble = rememberNudge(nudgeContext, { app.goals.companion }, app.settings.bubblesOn)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = maxHeight < 480.dp
        val availableHeight = maxHeight
        fun share(fraction: Float) = availableHeight * fraction
        val slothMaxHeight = share(if (compact) 0.45f else 0.36f)
        val speedSize = share(if (compact) 0.17f else 0.12f).coerceIn(60.dp, if (compact) 90.dp else 120.dp)

        @Composable
        fun Hero(modifier: Modifier = Modifier) {
            Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                // Slower and faster flank the companion, far from Pause and Stop, so a tap while walking cannot hit those.
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    AnimalView(
                        companion, speed, awake,
                        Modifier
                            .padding(horizontal = if (companion == AnimalId.Snail) 36.dp else 0.dp)
                            .heightIn(min = 70.dp, max = maxOf(70.dp, slothMaxHeight))
                            .aspectRatio(ANIMAL_ASPECT),
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        val enabled = pad.canControl && pad.isBeltActive
                        RepeatButton(enabled = enabled, description = tr("Slower"), onRepeat = { pad.changeSpeed(-0.1, units.kmPerSpeedUnit) }) {
                            Icon(Icons.Filled.Remove, null, Modifier.padding(0.dp))
                        }
                        RepeatButton(enabled = enabled, description = tr("Faster"), onRepeat = { pad.changeSpeed(0.1, units.kmPerSpeedUnit) }) {
                            Icon(Icons.Filled.Add, null)
                        }
                    }
                    // The companion's remark floats over the empty space above its back, clear of the speed buttons.
                    androidx.compose.animation.AnimatedVisibility(
                        visible = bubble != null,
                        modifier = Modifier.align(Alignment.TopStart).padding(start = 64.dp),
                        enter = fadeIn() + scaleIn(initialScale = 0.9f), exit = fadeOut() + scaleOut(targetScale = 0.9f),
                    ) {
                        var last by remember { mutableStateOf("") }
                        if (bubble != null) last = bubble
                        SpeechBubble(last, Modifier.widthIn(max = 230.dp))
                    }
                }
                Box {
                    Row(
                        Modifier.clickable(enabled = canPickSpeed, role = Role.Button) { showPresets = true },
                        verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(units.speedValue(pad.shownSpeedKmh), style = speedStyle(speedSize), maxLines = 1)
                        Text(
                            if (pad.isPaused) tr("paused") else units.speedSymbol,
                            Modifier.padding(bottom = speedSize * 0.14f),
                            style = MaterialTheme.typography.titleMedium,
                            color = if (pad.isPaused) Brand.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (canPickSpeed) Icon(
                            Icons.Filled.KeyboardArrowDown, null, Modifier.padding(bottom = speedSize * 0.14f),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    // Tapping the speed opens the quick-pick speeds, so they take no room on the screen.
                    DropdownMenu(expanded = showPresets && canPickSpeed, onDismissRequest = { showPresets = false }) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (value in pad.quickSpeeds(units.kmPerSpeedUnit)) {
                                OutlinedButton(onClick = { pad.setSpeed(value * units.kmPerSpeedUnit); showPresets = false }) {
                                    Text(Units.number(value, 1).trimEnd('0').trimEnd('.', ',').ifEmpty { "0" }, style = MaterialTheme.typography.titleMedium)
                                }
                            }
                        }
                    }
                }
            }
        }

        @Composable
        fun Metrics() {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MetricTile(tr("Steps (est.)"), "${pad.sessionSteps}", Modifier.weight(1f))
                    MetricTile(tr("Distance"), units.distance(pad.sessionDistanceMeters.toDouble()), Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MetricTile(tr("Time"), WalkFormat.clockShort(pad.sessionSeconds), Modifier.weight(1f))
                    MetricTile(tr("Energy"), "${pad.sessionEnergyKcal} kcal", Modifier.weight(1f))
                }
            }
        }

        @Composable
        fun Controls() {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                pad.lastError?.let {
                    Text(it, Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                }
                if (pad.isPaused) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        BigButton(tr("Resume"), Brand.gradient, Modifier.weight(1f), pad.canControl) { pad.resume() }
                        BigButton(tr("Finish"), solid(Color(0xFFD93025)), Modifier.weight(1f), pad.canControl) { pad.stop() }
                    }
                } else if (pad.isBeltActive) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        // A pad that rejected pause only gets Stop, instead of a button that never works.
                        if (pad.pauseSupported) BigButton(tr("Pause"), solid(Brand.teal), Modifier.weight(1f)) { pad.pause() }
                        BigButton(tr("Stop"), solid(Color(0xFFD93025)), Modifier.weight(1f)) { pad.stop() }
                    }
                } else {
                    BigButton(if (pad.isStopping) tr("Stopping...") else tr("Start"), Brand.gradient, Modifier.fillMaxWidth(), pad.canControl && !pad.isStopping) { pad.start() }
                }
            }
        }

        Column(
            Modifier.fillMaxSize().padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // No step length: a quiet hint instead of a dialog; the step estimate needs it.
            if (app.stride.needsSetup) HintPill(tr("Set your step length for better step counts"), onClick = onOpenSettings)
            Spacer(Modifier.heightIn(max = share(0.025f)))
            if (compact) {
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(32.dp), verticalAlignment = Alignment.CenterVertically) {
                    Hero(Modifier.weight(1f).offset(y = -slothMaxHeight * 0.1f))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) { Metrics(); Controls() }
                }
            } else {
                Hero()
                Metrics()
                Spacer(Modifier.weight(1f))
                Controls()
            }
        }
    }
}
