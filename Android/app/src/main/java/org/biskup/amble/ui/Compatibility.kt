package org.biskup.amble.ui

import org.biskup.amble.data.tr

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.biskup.amble.AmbleApp
import org.biskup.amble.ble.PadConnection
import org.biskup.amble.data.Units

/** Shows what the connected pad supports, and lets users copy a report to share compatibility results. */
@Composable
fun CompatibilityScreen(app: AmbleApp, actions: Actions) {
    val pad = app.pad
    var copied by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (pad.isDemo) {
            Note(tr("Demo mode uses a simulated pad, so there is nothing to report. Connect a real pad to see what it supports."))
        } else if (pad.state == PadConnection.State.Connected) {
            Group(tr("Pad")) {
                RowItem(tr("Name")) { Text(pad.deviceName ?: tr("Unknown"), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                pad.speedRange?.let { r ->
                    Divider()
                    RowItem(tr("Speed range"), subtitle = tr("%@ to %@ km/h, step %@", Units.number(r.min, 1), Units.number(r.max, 1), Units.number(r.step, 1)))
                }
            }
            Group(
                tr("What this pad reports"),
                footer = tr("Amble works with pads that follow the standard Bluetooth fitness protocol (FTMS). It has only been verified with one pad model, so others may work only partly. Pads without a step count are normal: Amble estimates steps from distance."),
            ) {
                val f = pad.features
                Result(tr("Set speed"), f?.canSetSpeed); Divider()
                Result(tr("Pause"), if (pad.pauseSupported) (if (pad.pauseConfirmed) true else null) else false, unknown = tr("Not tried yet")); Divider()
                Result(tr("Distance"), f?.reportsTotalDistance); Divider()
                Result(tr("Energy"), f?.reportsEnergy); Divider()
                Result(tr("Elapsed time"), f?.reportsElapsedTime); Divider()
                Result(tr("Step count"), f?.reportsStepCount)
            }
            Group(null, footer = tr("The report contains the pad's name and capabilities, your iOS version and the app version. Nothing else.")) {
                RowItem(if (copied) tr("Copied") else tr("Copy report"), onClick = { actions.copyText(pad.compatibilityReport()); copied = true })
                Divider()
                RowItem(tr("Share your result on GitHub"), onClick = { actions.openUrl(Links.REPOSITORY + "/issues/new?template=compatibility.md") })
            }
        } else {
            Column(Modifier.fillMaxSize().padding(top = 80.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(tr("No pad connected"), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.size(4.dp))
                Text(tr("Connect a pad to see what it supports."), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun Result(title: String, value: Boolean?, unknown: String = tr("Not reported")) = RowItem(title) {
    when (value) {
        true -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.CheckCircle, null, tint = Color(0xFF2E9E50)); Text(tr("Yes"), color = Color(0xFF2E9E50))
        }
        false -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Cancel, null, tint = MaterialTheme.colorScheme.error); Text(tr("No"), color = MaterialTheme.colorScheme.error)
        }
        null -> Text(unknown, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
