package org.biskup.amble.ui

import org.biskup.amble.data.tr

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.biskup.amble.core.AnimalId

private val Orange = Color(0xFFF57C00)

/** The safety notice: Amble controls a physical machine, so users must know what that means. */
@Composable
fun SafetyNoticeCard(modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Orange.copy(alpha = 0.12f))
            .border(1.dp, Orange.copy(alpha = 0.4f), RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Filled.Warning, null, tint = Orange)
            Text(tr("Amble controls your pad"), style = MaterialTheme.typography.titleMedium, color = Orange)
        }
        for (line in listOf(
            "Amble can start and stop the belt and change its speed.",
            "Verified only with the Sportstech WalkMate. Other pads that use the standard Bluetooth fitness protocol (FTMS) may work, but can behave unexpectedly, for example by changing the speed on its own.",
            "Stay close, keep the belt clear when you start, and know how to stop the pad without the app: its remote or its power switch.",
            "Use Amble at your own risk.",
        )) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("•", color = Orange)
            Text(tr(line), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Single welcome page, shown once (and again when the notice changes). */
@Composable
fun OnboardingScreen(onContinue: (demo: Boolean) -> Unit) {
    var understood by remember { mutableStateOf(false) }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize()) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).statusBarsPadding().padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                AnimalView(AnimalId.Sloth, 1.2, true, Modifier.heightIn(max = 130.dp).aspectRatio(ANIMAL_ASPECT))
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(tr("Welcome to Amble"), style = speedStyle(34.dp), textAlign = TextAlign.Center)
                    Text(tr("A calm companion for your walking pad."), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                }
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Feature(Icons.AutoMirrored.Filled.DirectionsWalk, tr("Control your pad"), tr("Start, stop, pause and set the speed over Bluetooth."))
                    Feature(Icons.Filled.Favorite, tr("Keep your walks"), tr("Saves each walk to Apple Health, with distance and estimated steps."))
                    Feature(Icons.Filled.TrackChanges, tr("Reach your goals"), tr("Set weekly goals and watch the sloth cheer you on."))
                }
                SafetyNoticeCard()
                Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Checkbox) { understood = !understood },
                    verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Checkbox(understood, { understood = it })
                    Text(tr("I understand and will stay in control of my pad."), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyMedium)
                }
                Text(tr("Next, iOS asks for Apple Health access, then for Bluetooth."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
            Surface(tonalElevation = 3.dp) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    BigButton(tr("Get started"), Brand.gradient, Modifier.fillMaxWidth(), understood) { onContinue(false) }
                    TextButton({ onContinue(true) }, enabled = understood) { Text(tr("No pad at hand? Look around in demo mode")) }
                }
            }
        }
    }
}

@Composable
private fun Feature(icon: ImageVector, title: String, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
        Icon(icon, null, Modifier.width(30.dp), tint = Brand.accent)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
