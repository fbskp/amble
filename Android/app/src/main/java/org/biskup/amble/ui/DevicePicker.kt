package org.biskup.amble.ui

import org.biskup.amble.data.tr

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.SignalWifi0Bar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.biskup.amble.AmbleApp
import org.biskup.amble.ble.PadConnection

/** Lists nearby Bluetooth devices so any user can pick their own walking pad. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DevicePickerSheet(app: AmbleApp, actions: Actions, onDismiss: () -> Unit) {
    val pad = app.pad
    val connectedText = tr("Connected")
    var showHint by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(8000); showHint = true }
    DisposableEffect(Unit) {
        pad.startScan()
        onDispose { pad.stopScan() }
    }
    // Ask for the nearby-devices permission when the picker opens without it.
    LaunchedEffect(pad.hasPermission) { if (!pad.hasPermission) actions.requestBluetooth() }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(tr("Connect a pad"), style = MaterialTheme.typography.titleLarge)

            if (pad.isDemo) {
                Group(tr("Demo mode is on"), footer = tr("You are using a simulated pad. Walks are not saved to Apple Health.")) {
                    RowItem(tr("Leave demo mode"), titleColor = MaterialTheme.colorScheme.error, onClick = { pad.leaveDemo(); onDismiss() })
                }
            }

            (pad.state as? PadConnection.State.BluetoothUnavailable)?.let { s ->
                Group(null) {
                    RowItem(s.why) { Icon(Icons.Filled.Warning, null, tint = MaterialTheme.colorScheme.error) }
                    if (!pad.hasPermission) {
                        Row(Modifier.padding(horizontal = 8.dp)) {
                            LinkButton(tr("Allow"), { actions.requestBluetooth() })
                            LinkButton(tr("Open app settings"), { actions.openAppSettings() })
                        }
                    }
                }
            }

            if (pad.isWalkInProgress) Note(tr("Stop the belt before changing the connection."))

            val saved = pad.savedDevice
            if (saved != null && !pad.isDemo) {
                Group(tr("Last pad")) {
                    val status = when {
                        pad.releaseReason == PadConnection.ReleaseReason.Auto -> tr("Disconnected, pad is free")
                        pad.isReleased -> tr("Disconnected")
                        pad.state == PadConnection.State.Connected -> connectedText
                        pad.state == PadConnection.State.Connecting -> tr("Connecting...")
                        pad.state == PadConnection.State.Disconnected -> tr("Not in range")
                        else -> tr("Saved")
                    }
                    RowItem(saved.name, subtitle = status)
                    Row(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.End) {
                        if (pad.isReleased) {
                            LinkButton(tr("Connect"), { pad.reconnect(); onDismiss() })
                        } else if (pad.state == PadConnection.State.Connected || pad.state == PadConnection.State.Connecting || pad.state == PadConnection.State.Disconnected) {
                            // Not during a walk: the belt would keep running without the app.
                            LinkButton(tr("Disconnect"), { pad.disconnect() }, enabled = !pad.isWalkInProgress)
                        }
                        LinkButton(tr("Forget"), { pad.forgetDevice() }, enabled = !pad.isWalkInProgress, color = MaterialTheme.colorScheme.error)
                    }
                }
            }

            pad.connectionError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

            // The most common reason for a pad that "cannot be found": something else holds its only connection.
            if (showHint && pad.isScanning && !pad.isDemo && pad.state != PadConnection.State.Connected && pad.discovered.none { it.looksLikePad }) {
                Note(tr("No walking pad found yet. A pad accepts only one connection, so make sure no other phone or app is connected to it, including Amble on another device. If you use the pad with several phones, turn on “Disconnect automatically” in Settings on each one."))
            }

            Group(
                tr("Nearby devices"),
                footer = tr("Switch the pad on and close other apps that may be connected to it; a pad accepts only one connection. Only pads with the standard Bluetooth fitness machine profile (FTMS) work with Amble."),
            ) {
                for (device in pad.discovered.sortedByDescending { it.rssi }) {
                    RowItem(
                        device.name, enabled = !pad.isWalkInProgress,
                        subtitle = if (device.looksLikePad) tr("Possible walking pad") else null,
                        onClick = { pad.connect(device); onDismiss() },
                    ) {
                        Icon(
                            if (device.rssi < -85) Icons.Filled.SignalWifi0Bar else Icons.Filled.Wifi, null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (pad.discovered.isEmpty()) {
                    if (pad.isScanning) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text(tr("Searching..."), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else Text(tr("Waiting for Bluetooth..."), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Group(
                tr("No Bluetooth on your pad?"),
                footer = tr("Time your walk in Amble and enter the distance from your pad's display afterwards. The walk is saved to Apple Health."),
            ) {
                RowItem(tr("Track walks manually"), enabled = !pad.isWalkInProgress, onClick = { app.settings.manualMode = true; onDismiss() })
            }

            if (!pad.isDemo) Group(
                tr("No pad at hand?"),
                footer = tr("The demo uses a simulated pad so you can look around. Demo walks are not saved to Apple Health."),
            ) {
                RowItem(tr("Try the demo"), enabled = !pad.isWalkInProgress, onClick = { pad.startDemo(); onDismiss() })
            }
        }
    }
}
