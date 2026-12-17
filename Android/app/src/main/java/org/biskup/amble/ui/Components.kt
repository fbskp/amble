package org.biskup.amble.ui

import android.provider.Settings as AndroidSettings
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.biskup.amble.core.AnimalId
import org.biskup.amble.ui.art.DESIGN_HEIGHT
import org.biskup.amble.ui.art.DESIGN_WIDTH
import org.biskup.amble.ui.art.Gfx
import org.biskup.amble.ui.art.Rings
import org.biskup.amble.ui.art.SlothPose
import org.biskup.amble.ui.art.draw
import org.biskup.amble.ui.art.drawFace

/** Large filled button used for Start, Stop and the like. */
@Composable
fun BigButton(text: String, fill: Brush, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier
            .heightIn(min = 56.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(RoundedCornerShape(16.dp))
            .background(fill)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
}

fun solid(color: Color) = Brush.linearGradient(listOf(color, color))

/** A figure with a caption under it, on a tinted tile. */
@Composable
fun MetricTile(title: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Brand.accent.copy(alpha = 0.10f))
            .padding(vertical = 10.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A pill with a short hint. */
@Composable
fun HintPill(text: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Box(
        modifier
            .clip(CircleShape)
            .background(Brand.accent.copy(alpha = 0.12f))
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) { Text(text, color = Brand.accent, style = MaterialTheme.typography.labelLarge) }
}

/** The companion's remark. */
@Composable
fun SpeechBubble(text: String, modifier: Modifier = Modifier) {
    val fill = MaterialTheme.colorScheme.surfaceContainerHigh
    Box(
        modifier
            .semantics { contentDescription = "" }   // decorative and short-lived: not read aloud
            .clip(RoundedCornerShape(16.dp))
            .background(fill)
            .border(1.dp, Brand.accent.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) { Text(text, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium) }
}

/** A round button that fires once on tap and keeps firing while it is held down. */
@Composable
fun RepeatButton(
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    enabled: Boolean = true,
    description: String,
    onRepeat: () -> Unit,
    content: @Composable () -> Unit,
) {
    var held by remember { mutableStateOf(false) }
    val action by rememberUpdatedState(onRepeat)
    val isEnabled by rememberUpdatedState(enabled)
    val color = if (enabled) Brand.accent else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    LaunchedEffect(held, enabled) {
        if (!held || !enabled) return@LaunchedEffect
        action()
        delay(450)
        while (isActive && isEnabled) { action(); delay(150) }
    }
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(Brand.accent.copy(alpha = if (held && enabled) 0.30f else 0.15f))
            .semantics { role = Role.Button; contentDescription = description }
            .pointerInput(Unit) {
                // `held` ends when the finger lifts or the gesture is cancelled, so the repeat can never run on.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    held = true
                    try {
                        do {
                            val event = awaitPointerEvent()
                        } while (event.changes.any { it.pressed })
                    } finally { held = false }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides color) { content() }
    }
}

/** Whether the user has turned animations off in the system settings. */
@Composable
fun reduceMotion(): Boolean {
    val context = LocalContext.current
    return remember { AndroidSettings.Global.getFloat(context.contentResolver, AndroidSettings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
}

/** Holds the animation state between frames. */
class SlothKeeper {
    private var last = 0L
    private var phase = 0.0
    private var walk = 0.0
    private var awake = 0.0

    fun advance(nanos: Long, speed: Double, wantsAwake: Boolean): SlothPose {
        val dt = if (last == 0L) 0.0 else ((nanos - last) / 1e9).coerceIn(0.0, 0.1)
        last = nanos
        val moving = speed > 0.2
        walk = approach(walk, if (moving) 1.0 else 0.0, 2.5, dt)          // legs ease in and out
        awake = approach(awake, if (wantsAwake) 1.0 else 0.0, 1.8, dt)    // falls asleep / wakes up gradually
        // Walk cycles per second grow with belt speed: about 0.5 Hz at 1 km/h and 1.4 Hz at 4 km/h.
        phase += (if (moving) 0.25 + 0.28 * speed else 0.0) * dt
        return SlothPose(phase = phase, walk = walk, awake = awake, time = System.currentTimeMillis() / 1000.0 % 86400)
    }

    private fun approach(value: Double, target: Double, rate: Double, dt: Double): Double {
        val step = rate * dt
        return if (value < target) minOf(target, value + step) else maxOf(target, value - step)
    }
}

/** The animated companion: sleeps while the belt is stopped, wakes when it starts, walks at the belt's pace. */
@Composable
fun AnimalView(animal: AnimalId, speedKmh: Double, isAwake: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val keeper = remember { SlothKeeper() }
    var frame by remember { mutableLongStateOf(0L) }
    val still = reduceMotion()
    LaunchedEffect(still) {
        if (still) return@LaunchedEffect
        while (isActive) androidx.compose.runtime.withFrameNanos { frame = it }
    }
    val label = if (isAwake) animal.walkingLabel(context) else animal.sleepingLabel(context)
    Canvas(modifier.semantics { contentDescription = label }) {
        val pose = if (still) SlothPose(0.0, 0.0, if (isAwake) 1.0 else 0.0, 0.0) else keeper.advance(frame, speedKmh, isAwake)
        drawIntoCanvas { c -> animal.draw(Gfx(c.nativeCanvas), size.width.toDouble(), size.height.toDouble(), pose) }
    }
}

/** The design's aspect ratio, for sizing an [AnimalView]. */
const val ANIMAL_ASPECT = (DESIGN_WIDTH / DESIGN_HEIGHT).toFloat()

/** The companion's face as a small icon. */
@Composable
fun FaceIcon(animal: AnimalId, modifier: Modifier = Modifier, grey: Boolean = false) {
    Canvas(modifier) {
        drawIntoCanvas { c ->
            val canvas = c.nativeCanvas
            if (grey) {
                // Drawn into a layer that is painted without colour, for animals that are not earned yet.
                val paint = android.graphics.Paint().apply { colorFilter = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setSaturation(0f) }) }
                canvas.saveLayer(0f, 0f, size.width, size.height, paint)
                animal.drawFace(Gfx(canvas), size.width.toDouble(), size.height.toDouble())
                canvas.restore()
            } else animal.drawFace(Gfx(canvas), size.width.toDouble(), size.height.toDouble())
        }
    }
}

@Composable
fun GoalRings(walkProgress: Double, minuteProgress: Double, animal: AnimalId, modifier: Modifier = Modifier, diameter: Dp = 150.dp) {
    val walk by animateFloatAsState(walkProgress.toFloat(), tween(600), label = "walks")
    val minutes by animateFloatAsState(minuteProgress.toFloat(), tween(600), label = "minutes")
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f).toArgb()
    Canvas(modifier.size(diameter * 1.1f)) {
        drawIntoCanvas { c -> Rings.draw(c.nativeCanvas, size.minDimension, walk.toDouble(), minutes.toDouble(), animal, track) }
    }
}

/** A coloured dot with a figure and its caption. */
@Composable
fun Legend(title: String, value: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Column {
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
}

/** Rounded surface for grouped content. */
@Composable
fun Card(modifier: Modifier = Modifier, tint: Color = Brand.accent.copy(alpha = 0.08f), shape: Shape = RoundedCornerShape(24.dp), content: @Composable () -> Unit) {
    Box(modifier.clip(shape).background(tint)) { content() }
}
