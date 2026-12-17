package org.biskup.amble.ui

import org.biskup.amble.data.tr

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.biskup.amble.AmbleApp
import org.biskup.amble.data.Reminder
import org.biskup.amble.data.StrideSettings
import org.biskup.amble.data.StrideSource
import org.biskup.amble.data.UnitChoice
import org.biskup.amble.data.Units
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(app: AmbleApp, actions: Actions, onCompatibility: () -> Unit, onSafety: () -> Unit) {
    val settings = app.settings
    val stride = app.stride
    val pad = app.pad
    val context = LocalContext.current
    val units = Units(settings.unitChoice)
    var showNotificationsOff by remember { mutableStateOf(false) }
    var showTime by remember { mutableStateOf(false) }

    // Health Connect: look again whenever its permissions may have changed.
    var healthAllowed by remember { mutableStateOf(false) }
    LaunchedEffect(app.healthTick) { healthAllowed = app.health.canWrite() }

    fun goalsChanged() { app.goals.refresh() }
    fun reminderChanged() = Reminder.reschedule(context, settings, app.goals.walkedToday)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        Group(
            tr("Weekly goals"),
            footer = tr("A week runs from %@ to %@. Both goals must be reached to complete it.", weekdayName(0), weekdayName(6)),
        ) {
            StepperRow(
                tr("Walks per week: %lld", settings.goalWalks), settings.goalWalks > WALKS.first, settings.goalWalks < WALKS.last,
                { settings.goalWalks -= 1; goalsChanged() }, { settings.goalWalks += 1; goalsChanged() },
            )
            Divider()
            StepperRow(
                tr("Minutes per week: %lld", settings.goalMinutes), settings.goalMinutes > MINUTES.first, settings.goalMinutes < MINUTES.last,
                { settings.goalMinutes = maxOf(MINUTES.first, settings.goalMinutes - 10); goalsChanged() },
                { settings.goalMinutes = minOf(MINUTES.last, settings.goalMinutes + 10); goalsChanged() },
            )
        }

        Group(
            tr("Step length"),
            footer = tr("The pad does not count steps, so Amble estimates them from distance and belt speed: the slower you walk, the shorter and more frequent your steps are. Enter your step length at normal walking pace. Counts stay approximate."),
        ) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    val sources = listOf(StrideSource.Height to tr("My height"), StrideSource.Manual to tr("Enter step length"))
                    sources.forEachIndexed { i, (source, title) ->
                        SegmentedButton(
                            selected = settings.strideSource == source, onClick = { settings.strideSource = source; stride.confirm() },
                            shape = SegmentedButtonDefaults.itemShape(i, sources.size),
                        ) { Text(title, maxLines = 1) }
                    }
                }
            }
            Divider()
            when (settings.strideSource) {
                StrideSource.Height -> {
                    val step = units.lengthStepCm
                    StepperRow(
                        tr("Height: %@", units.height(settings.heightCm)),
                        settings.heightCm - step >= StrideSettings.HEIGHT_RANGE.start, settings.heightCm + step <= StrideSettings.HEIGHT_RANGE.endInclusive,
                        { settings.heightCm -= step; stride.confirm() }, { settings.heightCm += step; stride.confirm() },
                    )
                    stride.healthHeightCm?.let { h ->
                        Divider()
                        RowItem(tr("Use height from Health (%@)", units.height(h)), onClick = { settings.heightCm = Math.round(h).toDouble(); stride.confirm() })
                    }
                    Note(tr("Suggested: about 41% of your height."))
                }
                StrideSource.Manual -> {
                    val step = units.lengthStepCm
                    StepperRow(
                        tr("Step length: %@", units.stepLength(settings.manualStrideCm)),
                        settings.manualStrideCm - step >= StrideSettings.STRIDE_RANGE.start, settings.manualStrideCm + step <= StrideSettings.STRIDE_RANGE.endInclusive,
                        { settings.manualStrideCm -= step; stride.confirm() }, { settings.manualStrideCm += step; stride.confirm() },
                    )
                    Note(
                        if (units.isMetric) tr("Typical adults: 60 to 80 cm at normal walking pace. Walk a known distance at that pace and divide it by your steps.")
                        else tr("Typical adults: 24 to 31 inches at normal walking pace. Walk a known distance at that pace and divide it by your steps."),
                    )
                }
            }
        }

        Group(
            tr("Display"),
            footer = tr("Automatic follows your region. The pad itself always works in km/h; Amble only converts what it shows."),
        ) {
            val choices = listOf(UnitChoice.Automatic to tr("Automatic"), UnitChoice.Metric to tr("Metric (km, km/h)"), UnitChoice.Imperial to tr("Imperial (mi, mph)"))
            choices.forEachIndexed { i, (choice, title) ->
                if (i > 0) Divider()
                RowItem(title, onClick = { settings.unitChoice = choice }) { RadioButton(settings.unitChoice == choice, { settings.unitChoice = choice }) }
            }
        }

        Group(
            tr("Companion"),
            footer = tr("Your companion sometimes says something on the Walk screen. The reminder is optional: one short message a day, skipped on days you have already walked. It is scheduled on this phone only."),
        ) {
            SwitchRow(tr("Speech bubbles"), settings.bubblesOn) { settings.bubblesOn = it }
            Divider()
            SwitchRow(tr("Daily reminder"), settings.reminderOn) { on ->
                if (!on) { settings.reminderOn = false; reminderChanged() }
                else actions.requestNotifications { allowed ->
                    if (allowed) { settings.reminderOn = true; reminderChanged() } else { settings.reminderOn = false; showNotificationsOff = true }
                }
            }
            if (settings.reminderOn) {
                Divider()
                RowItem(
                    tr("Remind me at"), onClick = { showTime = true },
                ) { Text(String.format(Locale.getDefault(), "%02d:%02d", settings.reminderMinutes / 60, settings.reminderMinutes % 60), color = Brand.accent, style = MaterialTheme.typography.titleMedium) }
            }
        }

        Group(
            tr("Pad"),
            footer = tr("Some pads accept only one Bluetooth connection. With this option, Amble disconnects from the pad automatically while in the background, as soon as the pad is switched off or nothing has happened for 10 minutes. Then another device can connect. Opening Amble reconnects."),
        ) {
            SwitchRow(tr("Disconnect automatically"), pad.disconnectsWhenIdle) { pad.disconnectsWhenIdle = it }
            Divider()
            RowItem(tr("Pad compatibility"), onClick = onCompatibility)
        }

        Group(
            tr("Health Connect"),
            footer = when {
                healthAllowed -> tr("Health Connect is allowed. Every walk is saved there too.")
                app.health.isAvailable -> tr("Walks are kept in Amble. Allow Health Connect to save them there as well, so other fitness apps can see them.")
                else -> tr("Health Connect is not installed on this phone.")
            },
            hasRows = !healthAllowed,
        ) {
            if (!healthAllowed) RowItem(tr("Save walks to Health Connect"), onClick = { actions.requestHealth() }, enabled = app.health.isAvailable || app.health.needsInstall)
        }

        Group(tr("Your data"), footer = tr("Moves your walks, achievements, companions and goals to another phone, also between Android and iPhone. Import adds what is missing and never removes anything. The CSV file has one line per walk, for a spreadsheet.")) {
            RowItem(tr("Export progress"), onClick = actions::exportJson); Divider()
            RowItem(tr("Import progress"), onClick = actions::importFile); Divider()
            RowItem(tr("Export walks as CSV"), onClick = actions::exportCsv)
        }

        Group(tr("About")) {
            RowItem(tr("Read the safety notice"), onClick = onSafety); Divider()
            RowItem(tr("Privacy policy"), onClick = { actions.openUrl(Links.privacyPolicy(Locale.getDefault().language == "de")) })
        }
    }

    if (showNotificationsOff) AlertDialog(
        onDismissRequest = { showNotificationsOff = false },
        title = { Text(tr("Notifications are off")) },
        text = { Text(tr("To get a daily reminder, allow notifications for Amble in the iOS Settings.")) },
        confirmButton = { TextButton({ showNotificationsOff = false; actions.openAppSettings() }) { Text(tr("Open Settings")) } },
        dismissButton = { TextButton({ showNotificationsOff = false }) { Text(tr("Not now")) } },
    )

    if (showTime) {
        val state = rememberTimePickerState(settings.reminderMinutes / 60, settings.reminderMinutes % 60, android.text.format.DateFormat.is24HourFormat(context))
        AlertDialog(
            onDismissRequest = { showTime = false },
            title = { Text(tr("Remind me at")) },
            text = { TimePicker(state) },
            confirmButton = { TextButton({ settings.reminderMinutes = state.hour * 60 + state.minute; showTime = false; reminderChanged() }) { Text(tr("Done")) } },
            dismissButton = { TextButton({ showTime = false }) { Text(tr("Cancel")) } },
        )
    }
}

private val WALKS = org.biskup.amble.data.GoalsStore.WALK_RANGE
private val MINUTES = org.biskup.amble.data.GoalsStore.MINUTE_RANGE

/** The name of the first (offset 0) or last (offset 6) day of the week in the user's region. */
private fun weekdayName(offset: Int): String {
    val first = java.time.temporal.WeekFields.of(Locale.getDefault()).firstDayOfWeek
    return first.plus(offset.toLong()).getDisplayName(TextStyle.FULL, Locale.getDefault())
}
