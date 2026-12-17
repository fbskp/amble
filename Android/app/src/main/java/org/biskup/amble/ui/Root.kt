package org.biskup.amble.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import org.biskup.amble.AmbleApp
import org.biskup.amble.ble.PadConnection
import org.biskup.amble.core.WalkSession
import org.biskup.amble.data.Settings
import org.biskup.amble.data.Units
import org.biskup.amble.data.tr

/** A screen that covers the tabs. */
private sealed interface Route {
    data object Settings : Route
    data object Compatibility : Route
    data object Safety : Route
    data object AllWalks : Route
    data class Walk(val walk: WalkSession) : Route
}

@Composable
fun AmbleRoot(app: AmbleApp, actions: Actions) {
    AmbleTheme {
        // Nothing but the welcome page exists before the notice is accepted, so no prompts appear before it.
        if (app.settings.onboardingVersion < Settings.ONBOARDING_VERSION) {
            OnboardingScreen { demo ->
                app.settings.onboardingVersion = Settings.ONBOARDING_VERSION
                app.pad.begin()
                if (demo) app.pad.startDemo()
                actions.requestStartupPermissions()
            }
        } else {
            MainScreen(app, actions)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainScreen(app: AmbleApp, actions: Actions) {
    val pad = app.pad
    val store = app.goals
    val units = Units(app.settings.unitChoice)
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val stack = remember { mutableStateListOf<Route>() }
    var showPicker by remember { mutableStateOf(false) }
    val context = LocalContext.current

    // Keep the screen on while the belt runs; the phone may otherwise lock mid-walk.
    val keepOn = pad.keepScreenOn || app.manual.isRunning
    val view = LocalView.current
    androidx.compose.runtime.SideEffect { view.keepScreenOn = keepOn }

    BackHandler(stack.isNotEmpty()) { stack.removeAt(stack.lastIndex) }
    BackHandler(stack.isEmpty() && tab != 0) { tab = 0 }

    val route = stack.lastOrNull()
    AnimatedContent(
        targetState = route,
        transitionSpec = {
            if (targetState != null && initialState == null) slideInHorizontally { it / 4 } + fadeIn() togetherWith fadeOut()
            else if (targetState == null) fadeIn() togetherWith slideOutHorizontally { it / 4 } + fadeOut()
            else slideInHorizontally { it / 4 } + fadeIn() togetherWith slideOutHorizontally { -it / 4 } + fadeOut()
        },
        label = "route",
    ) { r ->
        if (r == null) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    when (tab) {
                        0 -> CenterAlignedTopAppBar(
                            title = {},
                            navigationIcon = { SettingsButton { stack += Route.Settings } },
                            actions = {
                                if (app.settings.manualMode) ManualModeMenu(app) else ConnectionPill(pad) { showPicker = true }
                            },
                        )
                        1 -> TopAppBar(title = { Text(tr("Goals")) }, actions = { SettingsButton { stack += Route.Settings } })
                        else -> TopAppBar(title = { Text(tr("Awards")) })
                    }
                },
                bottomBar = {
                    NavigationBar {
                        val items = listOf(
                            Triple(tr("Walk"), Icons.AutoMirrored.Filled.DirectionsWalk, 0),
                            Triple(tr("Goals"), Icons.Filled.TrackChanges, 1),
                            Triple(tr("Awards"), Icons.Filled.EmojiEvents, 2),
                        )
                        for ((title, icon, index) in items) NavigationBarItem(
                            selected = tab == index, onClick = { tab = index },
                            icon = { Icon(icon, null) }, label = { Text(title) },
                        )
                    }
                },
            ) { padding ->
                Box(Modifier.padding(padding)) {
                    when (tab) {
                        0 -> if (app.settings.manualMode) ManualWalkScreen(app, units) else WalkScreen(app, units) { stack += Route.Settings }
                        1 -> GoalsScreen(app, units, onOpenWalk = { stack += Route.Walk(it) }, onAllWalks = { stack += Route.AllWalks })
                        else -> AwardsScreen(app)
                    }
                }
            }
        } else {
            val title = when (r) {
                Route.Settings -> tr("Settings")
                Route.Compatibility -> tr("Pad compatibility")
                Route.Safety -> tr("Safety")
                Route.AllWalks -> tr("All walks")
                is Route.Walk -> r.walk.start.atZone(java.time.ZoneId.systemDefault())
                    .format(java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM", java.util.Locale.getDefault()))
            }
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    TopAppBar(
                        title = { Text(title) },
                        navigationIcon = { IconButton({ stack.removeAt(stack.lastIndex) }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Back")) } },
                        actions = {
                            if (r is Route.Walk) IconButton({
                                val animal = store.companion
                                actions.shareImage(WalkShare.png(context, r.walk, units, animal), WalkShare.text(context, r.walk, units, animal))
                            }) { Icon(Icons.Filled.Share, tr("Share walk")) }
                        },
                    )
                },
            ) { padding ->
                Box(Modifier.padding(padding)) {
                    when (r) {
                        Route.Settings -> SettingsScreen(app, actions, { stack += Route.Compatibility }, { stack += Route.Safety })
                        Route.Compatibility -> CompatibilityScreen(app, actions)
                        Route.Safety -> androidx.compose.foundation.layout.Column(
                            Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
                        ) { SafetyNoticeCard() }
                        Route.AllWalks -> AllWalksScreen(app, units) { stack += Route.Walk(it) }
                        is Route.Walk -> WalkDetailScreen(app, r.walk, units)
                    }
                }
            }
        }
    }

    if (showPicker) DevicePickerSheet(app, actions) { showPicker = false }

    // What was earned: the popup stays up until it has been seen.
    if (store.celebrate.isNotEmpty() || store.celebrateAnimals.isNotEmpty()) {
        ModalBottomSheet(
            onDismissRequest = { store.clearCelebration() },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = store.celebrateAnimals.isNotEmpty()),
        ) { UnlockContent(app, store.celebrate, store.celebrateAnimals) { store.clearCelebration() } }
    }

    // Alerts: something the user needs to know after a walk or an import.
    pad.alert?.let { AlertBox(it) { pad.alert = null } }
    app.manualAlert?.let { AlertBox(it) { app.manualAlert = null } }
    app.notice?.let { AlertBox(it) { app.notice = null } }
}

@Composable
private fun AlertBox(alert: org.biskup.amble.ble.Alert, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(alert.title) }, text = { Text(alert.message) },
        confirmButton = { TextButton(onDismiss) { Text(tr("OK")) } },
    )
}

@Composable
private fun SettingsButton(onClick: () -> Unit) =
    IconButton(onClick) { Icon(Icons.Filled.Settings, tr("Settings")) }

/** Kept short on purpose. Device name and details are shown in the picker. */
@Composable
private fun ConnectionPill(pad: PadConnection, onClick: () -> Unit) {
    val (text, color) = when (val s = pad.state) {
        is PadConnection.State.BluetoothUnavailable -> tr("No Bluetooth") to Color(0xFFD93025)
        PadConnection.State.Idle -> (if (pad.releaseReason != null) tr("Disconnected") else tr("Select a pad")) to Color(0xFFD93025)
        PadConnection.State.Connecting -> tr("Connecting...") to Color(0xFFF57C00)
        PadConnection.State.Connected -> if (pad.isDemo) tr("Demo") to Brand.accent else tr("Connected") to Color(0xFF2E9E50)
        PadConnection.State.Disconnected -> tr("Not in range") to Color(0xFFD93025)
    }
    Row(
        Modifier.clip(CircleShape).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(text, Modifier.padding(start = 6.dp), color = color, style = MaterialTheme.typography.labelLarge)
        Icon(Icons.Filled.ArrowDropDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ManualModeMenu(app: AmbleApp) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.clip(CircleShape).clickable { open = true }.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.TouchApp, null, Modifier.size(16.dp), tint = Brand.accent)
            Text(tr("Manual"), Modifier.padding(start = 6.dp), color = Brand.accent, style = MaterialTheme.typography.labelLarge)
            Icon(Icons.Filled.ArrowDropDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem(
                text = { Text(tr("Use a Bluetooth pad")) },
                enabled = !(app.manual.isRunning || app.manual.isAwaitingDetails),
                onClick = { app.settings.manualMode = false; open = false },
            )
        }
    }
}
