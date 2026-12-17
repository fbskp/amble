package org.biskup.amble.ble

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.biskup.amble.AmbleApp
import org.biskup.amble.core.ControlPointResponse
import org.biskup.amble.core.FtmsCommand
import org.biskup.amble.core.FtmsFeatures
import org.biskup.amble.core.FtmsUuid
import org.biskup.amble.core.MachineStatus
import org.biskup.amble.core.MemoryWalkStateStore
import org.biskup.amble.core.SpeedRange
import org.biskup.amble.core.StepModel
import org.biskup.amble.core.TrainingStatus
import org.biskup.amble.core.TreadmillData
import org.biskup.amble.core.WalkRecorder
import org.biskup.amble.core.WalkStateStore
import org.biskup.amble.data.tr
import java.time.Instant
import java.util.UUID
import kotlin.math.abs

/** Something the user needs to know after a walk. Successful saves are silent. */
data class Alert(val title: String, val message: String)

/** Scans for the pad, connects, publishes decoded FTMS data, sends commands and records walks. */
@SuppressLint("MissingPermission")
class PadConnection(private val app: AmbleApp) {
    sealed class State {
        data class BluetoothUnavailable(val why: String) : State()
        data object Idle : State()           // no pad selected yet
        data object Connecting : State()
        data object Connected : State()
        data object Disconnected : State()   // lost; reconnects automatically while the pad is in range
    }

    /** A nearby Bluetooth device shown in the picker. */
    data class DiscoveredDevice(val address: String, val name: String, val rssi: Int, val advertisesFtms: Boolean) {
        /** Pads often do not advertise FTMS, so fall back to common name hints. */
        val looksLikePad: Boolean
            get() = advertisesFtms || (!name.lowercase().contains("ipad") &&   // "pad" would otherwise match every iPad
                listOf("walk", "pad", "tread", "run", "fit").any { name.lowercase().contains(it) })
    }

    data class SavedDevice(val address: String, val name: String)

    /** Whether Amble has let go of the pad, on purpose by the user or automatically in share mode. */
    enum class ReleaseReason { User, Auto }

    var state by mutableStateOf<State>(State.Idle)
        private set
    val discovered = mutableStateListOf<DiscoveredDevice>()
    var isScanning by mutableStateOf(false)
        private set
    var savedDevice by mutableStateOf(loadSaved())
        private set
    var connectionError by mutableStateOf<String?>(null)
        private set
    var deviceName by mutableStateOf<String?>(null)
        private set
    var data by mutableStateOf(TreadmillData())
        private set
    var trainingStatus by mutableStateOf<TrainingStatus?>(null)
        private set
    var machineStatus by mutableStateOf<MachineStatus?>(null)
        private set
    var speedRange by mutableStateOf<SpeedRange?>(null)
        private set

    /** What the pad says it supports (FTMS Feature characteristic), read after connecting. */
    var features by mutableStateOf<FtmsFeatures?>(null)
        private set

    /** Learned at runtime: the pad answered "not supported" to the pause command. */
    var pauseSupported by mutableStateOf(true)
        private set

    /** Learned at runtime: the pad accepted a pause on this connection. */
    var pauseConfirmed by mutableStateOf(false)
        private set

    /** Demo mode: a simulated pad. Nothing is sent over Bluetooth and walks are not saved. */
    var isDemo by mutableStateOf(false)
        private set

    /** Nil: Amble holds or seeks the pad. User: disconnected on purpose, waits for Connect. Auto: let go for other phones. */
    var releaseReason by mutableStateOf<ReleaseReason?>(null)
        private set
    val isReleased: Boolean get() = releaseReason != null

    var lastError by mutableStateOf<String?>(null)
        private set
    var alert by mutableStateOf<Alert?>(null)

    /** Whether the Bluetooth permissions are granted (the UI asks when they are not). */
    var hasPermission by mutableStateOf(checkPermission())

    private val recorder = WalkRecorder(PrefsWalkStore(app))
    private val main = Handler(Looper.getMainLooper())
    private val log = "Amble.BLE"

    private val adapter: BluetoothAdapter? get() = app.getSystemService(BluetoothManager::class.java)?.adapter

    // Session values, measured from the connection or the start of the walk.
    val sessionDistanceMeters: Int get() = recorder.distanceMeters(data)
    val sessionSeconds: Int get() = recorder.seconds(data)
    val sessionSteps: Int get() = recorder.steps
    val sessionEnergyKcal: Int get() = recorder.energyKcal(data)
    val stepModel: StepModel get() = app.stride.stepModel

    val isPaused: Boolean get() = recorder.isPaused
    val pausedAt: Instant? get() = recorder.pausedAt
    val walkStart: Instant? get() = recorder.walkStart

    // region State derived from what the pad reports

    val canControl: Boolean get() = state == State.Connected && (controlPoint != null || isDemo)
    val isBeltActive: Boolean
        get() = trainingStatus == TrainingStatus.PreWorkout || trainingStatus == TrainingStatus.ManualMode ||
            (trainingStatus == null && (data.speedKmh ?: 0.0) > 0.1)   // status not known yet, but the belt is moving
    val isStopping: Boolean get() = trainingStatus == TrainingStatus.PostWorkout

    /** A real belt is in use. The link must not be dropped now: the belt would keep running without the app. */
    val isWalkInProgress: Boolean get() = !isDemo && state == State.Connected && (isBeltActive || isStopping || isPaused)

    /** Only while the belt runs and the link is up; a lost connection must not keep the screen on forever. */
    val keepScreenOn: Boolean get() = isBeltActive && state == State.Connected

    /** A walk is open (also a demo walk): the walk notification shows it. */
    val hasWalk: Boolean get() = recorder.hasWalk

    // endregion

    private var gatt: BluetoothGatt? = null
    private var currentDevice: BluetoothDevice? = null
    private var userDisconnected = false
    private var wantsScan = false
    private var demo: DemoPad? = null
    // Not assumed: Android also starts the process for a reminder, the widget or after a reboot, with no screen.
    private var isForeground = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
    private var idleWatch: Job? = null
    private var idleSince: Instant? = null
    private var dataCharacteristic: BluetoothGattCharacteristic? = null
    private var controlPoint: BluetoothGattCharacteristic? = null
    private var dataSubscribed = false
    private var controlGranted = false

    // The pad handles one command at a time; the next goes out when its indication arrives.
    private val queue = ArrayDeque<FtmsCommand>()
    private var inFlight: FtmsCommand? = null
    private var commandToken = 0
    private var lastSpeedCommand: Pair<Double, Instant>? = null

    /** The speed chosen with + and -, shown until the belt has reached it. Sent once the taps stop, because the pad
     *  beeps at every command. */
    var targetSpeedKmh by mutableStateOf<Double?>(null)
        private set
    private var targetSpeedSent = false
    private var speedJob: Job? = null
    /** What the speed read-out shows. */
    val shownSpeedKmh: Double get() = targetSpeedKmh ?: data.speedKmh ?: 0.0

    /** For pads used by more than one phone: Amble lets go of an idle pad while in the background. */
    var disconnectsWhenIdle: Boolean
        get() = app.settings.disconnectWhenIdle
        set(value) { app.settings.disconnectWhenIdle = value; updateDataSubscription() }

    /** Share mode keeps data on while connected, so the idle check in ingest() can run in the background. */
    private val wantsLiveData: Boolean
        get() = isForeground || isBeltActive || isStopping || recorder.hasWalk || disconnectsWhenIdle

    init {
        ContextCompat.registerReceiver(app, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { bluetoothStateChanged() }
        }, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    private fun checkPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= 31) {
            has(Manifest.permission.BLUETOOTH_SCAN) && has(Manifest.permission.BLUETOOTH_CONNECT)
        } else has(Manifest.permission.ACCESS_FINE_LOCATION)

    private fun has(p: String) = ContextCompat.checkSelfPermission(app, p) == PackageManager.PERMISSION_GRANTED

    /** The permissions the picker asks for. */
    val requiredPermissions: Array<String>
        get() = if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

    fun permissionsChanged() {
        hasPermission = checkPermission()
        bluetoothStateChanged()
        if (hasPermission && wantsScan) startScan()
    }

    // region Walk recording

    private fun trainingStatusChanged(status: TrainingStatus?) {
        when (status) {
            TrainingStatus.ManualMode -> {
                if (!recorder.hasWalk) {
                    // The app was restarted during this walk: carry on with the saved start and counters.
                    if (!recorder.restore()) {
                        // A new walk: close an older one the app never got to finish, so the two are not merged.
                        finishSession()
                        // Measure the displayed values from here, not from when the app connected.
                        recorder.begin(data)
                    }
                    notifyWalk(true)
                } else {
                    closePause()   // not every pad reports "started" when it resumes, but the belt is running again
                }
            }
            TrainingStatus.PostWorkout -> finishSession()   // belt ramping down after Stop
            TrainingStatus.Idle -> {
                // A pause also reports idle, but its Machine Status (paused) arrives at the same moment.
                // Wait a little so a pause is not mistaken for the end of the walk.
                app.scope.launch {
                    delay(800)
                    if (trainingStatus == TrainingStatus.Idle && !isPaused) finishSession()
                    updateDataSubscription()
                }
            }
            else -> {}
        }
        updateDataSubscription()
    }

    private fun closePause() {
        if (recorder.resume()) notifyWalk(true)
    }

    private fun machineStatusChanged(status: MachineStatus?) {
        when (status) {
            MachineStatus.Paused -> {
                if (recorder.hasWalk) {
                    if (recorder.pause()) notifyWalk(true)
                } else if (recorder.restore(onlyIfPaused = true)) {
                    // The app was restarted while the walk was paused: pick it up again.
                    notifyWalk(true)
                }
            }
            MachineStatus.Started -> closePause()
            MachineStatus.Stopped, MachineStatus.SafetyKeyStop -> if (recorder.hasWalk) finishSession()   // e.g. stopped at the pad while paused
            else -> {}
        }
        updateDataSubscription()
    }

    private var lastNotified = 0L

    private fun notifyWalk(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastNotified < 5000) return
        lastNotified = now
        app.notifier.refresh()
    }

    /** Called when the app comes to the foreground. */
    fun appBecameActive() {
        isForeground = true
        if (releaseReason == ReleaseReason.Auto) reconnect()
        updateDataSubscription()
        app.syncPendingHealth()
        idleWatch?.cancel()
        notifyWalk(true)
    }

    fun appEnteredBackground() {
        isForeground = false
        // The connection was lost in the foreground and a reconnect is pending: do not let it grab the pad later.
        if (disconnectsWhenIdle && state != State.Connected && currentDevice != null && releaseReason == null) {
            releaseForOthers("pending reconnect on entering background")
        }
        updateDataSubscription()
        watchForIdle()
    }

    /** The idle check in [ingest] needs data packets; this one also works for a pad that goes quiet. */
    private fun watchForIdle() {
        idleWatch?.cancel()
        idleWatch = app.scope.launch {
            while (!isForeground && releaseReason == null) {
                delay(30_000)
                releaseIfIdle()
            }
        }
    }

    private fun releaseIfIdle() {
        val since = idleSince ?: return
        if (isForeground || recorder.hasWalk || (data.speedKmh ?: 0.0) > 0.1) return
        if (since.plusSeconds(IDLE_RELEASE_SECONDS).isBefore(Instant.now())) releaseForOthers("idle in background")
    }

    /** Ends the open walk, if any, and hands it to the history. */
    private fun finishSession() {
        when (val outcome = recorder.finish(data, stepModel)) {
            is WalkRecorder.Outcome.Walk -> app.saveWalk(outcome.session)
            WalkRecorder.Outcome.TooShort -> alert = Alert(
                app.tr("Walk too short"),
                app.tr("That walk lasted less than %lld seconds, so it was not saved to Health.", WalkRecorder.MINIMUM_WALK_SECONDS.toInt()),
            )
            null -> {}
        }
        updateDataSubscription()
        notifyWalk(true)
    }

    // endregion

    // region Control

    fun start() {
        if (!canControl) return
        lastError = null
        enqueue(if (controlGranted) listOf(FtmsCommand.Start) else listOf(FtmsCommand.RequestControl, FtmsCommand.Start), replacing = false)
    }

    /** Stop jumps the queue, survives failures of other commands, and only briefly waits for a command in flight. */
    fun stop() {
        if (!canControl) return
        cancelSpeedChange()
        lastError = null
        enqueue(if (controlGranted) listOf(FtmsCommand.Stop) else listOf(FtmsCommand.RequestControl, FtmsCommand.Stop), replacing = true)
        expediteStop()
        // While paused the belt is already still and the pad may report nothing, so end the walk here.
        if (isPaused) finishSession()
    }

    /** The pad handles one command at a time, so Stop waits for the answer to the one in flight, but not for long. */
    private fun expediteStop() {
        if (inFlight == null || inFlight == FtmsCommand.Stop) return
        val token = commandToken
        app.scope.launch {
            delay(500)
            if (commandToken == token && inFlight != null) {
                inFlight = null
                pump()
            }
        }
    }

    /** Pauses the belt without ending the walk. */
    fun pause() {
        if (!canControl || !isBeltActive) return
        cancelSpeedChange()
        lastError = null
        enqueue(if (controlGranted) listOf(FtmsCommand.Pause) else listOf(FtmsCommand.RequestControl, FtmsCommand.Pause), replacing = true)
    }

    /** Continues a paused walk (the pad counts down for a few seconds first). */
    fun resume() {
        if (!canControl || !isPaused) return
        lastError = null
        enqueue(if (controlGranted) listOf(FtmsCommand.Start) else listOf(FtmsCommand.RequestControl, FtmsCommand.Start), replacing = false)
    }

    /** Speeds offered when the speed is tapped, taken from what the pad supports. In the unit shown. */
    fun quickSpeeds(kmPerUnit: Double): List<Double> = (speedRange ?: SpeedRange.SportstechPad).quickSpeeds(kmPerUnit = kmPerUnit)

    fun setSpeed(kmh: Double) {
        cancelSpeedChange()
        sendSpeed(kmh)
    }

    private fun sendSpeed(kmh: Double) {
        if (!canControl || queue.contains(FtmsCommand.Stop) || inFlight == FtmsCommand.Stop) return
        val v = (speedRange ?: SpeedRange.SportstechPad).normalized(kmh)
        lastSpeedCommand = v to Instant.now()
        lastError = null
        // While a button is held, newer speed targets replace older queued ones instead of piling up.
        queue.removeAll { it is FtmsCommand.SetTargetSpeed }
        enqueue(
            if (controlGranted) listOf(FtmsCommand.SetTargetSpeed(v)) else listOf(FtmsCommand.RequestControl, FtmsCommand.SetTargetSpeed(v)),
            replacing = false,
        )
    }

    /** [delta] is in the unit shown: 0.1 is a tenth of a km/h, or of a mph with [kmPerUnit] a mile. */
    fun changeSpeed(delta: Double, kmPerUnit: Double = 1.0) {
        if (!canControl || queue.contains(FtmsCommand.Stop) || inFlight == FtmsCommand.Stop) return
        // Base on the pending or a very recent speed so quick repeated taps add up before the belt catches up.
        val last = lastSpeedCommand
        val base = targetSpeedKmh
            ?: if (last != null && last.second.plusSeconds(2).isAfter(Instant.now())) last.first else (data.speedKmh ?: 0.0)
        val target = (speedRange ?: SpeedRange.SportstechPad).stepped(base, delta, kmPerUnit)
        speedJob?.cancel()
        targetSpeedKmh = target
        targetSpeedSent = false
        speedJob = app.scope.launch {
            delay(SPEED_SEND_DELAY_MS)
            // The belt may have been stopped at the pad in the meantime.
            if (!isBeltActive || isPaused) { targetSpeedKmh = null; return@launch }
            targetSpeedSent = true
            sendSpeed(target)
            delay(4000)   // show the real speed again, also if the belt never gets exactly there
            targetSpeedKmh = null
        }
    }

    private fun cancelSpeedChange() {
        speedJob?.cancel()
        speedJob = null
        targetSpeedKmh = null
    }

    private fun enqueue(commands: List<FtmsCommand>, replacing: Boolean) {
        if (replacing) queue.clear()
        queue.addAll(commands)
        pump()
    }

    private fun pump() {
        if (inFlight != null || queue.isEmpty()) return
        val d = demo
        if (isDemo && d != null) {
            val cmd = queue.removeFirst()
            inFlight = cmd
            val result = d.handle(cmd)
            app.scope.launch {
                delay(150)
                handleControlResponse(ControlPointResponse(cmd.opcode, result.code))
            }
            return
        }
        val cp = controlPoint ?: return
        val g = gatt ?: return
        val cmd = queue.removeFirst()
        inFlight = cmd
        commandToken += 1
        val token = commandToken
        Log.i(log, "send $cmd")
        enqueueOp { writeCharacteristic(g, cp, cmd.encoded) }
        app.scope.launch {
            delay(3000)
            if (commandToken == token && inFlight != null) {
                lastError = app.tr("The pad did not answer.")
                inFlight = null
                pump()
            }
        }
    }

    private fun handleControlResponse(r: ControlPointResponse) {
        val cmd = inFlight ?: return
        if (cmd.opcode != r.requestOpcode) return
        inFlight = null
        if (r.result == ControlPointResponse.Result.SUCCESS) {
            if (cmd == FtmsCommand.RequestControl) controlGranted = true
            if (cmd == FtmsCommand.Pause) pauseConfirmed = true
        } else {
            if (cmd == FtmsCommand.Pause && r.result == ControlPointResponse.Result.NOT_SUPPORTED) pauseSupported = false
            lastError = if (cmd == FtmsCommand.Pause && r.result == ControlPointResponse.Result.NOT_SUPPORTED) {
                app.tr("This pad does not support pause.")
            } else app.tr("The pad rejected the command (code %u).", r.rawResult)
            if (r.result == ControlPointResponse.Result.CONTROL_NOT_PERMITTED) controlGranted = false
            queue.removeAll { it != FtmsCommand.Stop }   // a failed command must never cancel a Stop waiting behind it
            cancelSpeedChange()
        }
        pump()
    }

    // endregion

    // region Device selection

    /** Scans for nearby devices (the picker calls this while it is open). */
    fun startScan() {
        wantsScan = true
        val a = adapter
        if (!hasPermission || a == null || !a.isEnabled) return   // starts when Bluetooth and the permission are ready
        discovered.clear()
        isScanning = true
        try {
            a.bluetoothLeScanner?.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), scanCallback)
        } catch (e: Exception) {
            Log.w(log, "scan failed: ${e.message}")
            isScanning = false
        }
    }

    fun stopScan() {
        wantsScan = false
        isScanning = false
        try { adapter?.bluetoothLeScanner?.stopScan(scanCallback) } catch (e: Exception) { /* Bluetooth switched off */ }
    }

    private val knownDevices = HashMap<String, BluetoothDevice>()

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device
            val name = result.scanRecord?.deviceName ?: try { device.name } catch (e: SecurityException) { null } ?: ""
            val ftms = result.scanRecord?.serviceUuids?.contains(ParcelUuid(UUID.fromString(FtmsUuid.SERVICE))) == true
            val rssi = result.rssi
            main.post {
                if (name.isEmpty() || rssi == 127) return@post   // ignore unnamed devices and invalid readings
                knownDevices[device.address] = device
                upsert(DiscoveredDevice(device.address, name, rssi, ftms))
            }
        }

        override fun onScanFailed(errorCode: Int) {
            main.post { isScanning = false }
        }
    }

    private fun upsert(d: DiscoveredDevice) {
        val i = discovered.indexOfFirst { it.address == d.address }
        if (i >= 0) {
            val merged = d.copy(advertisesFtms = d.advertisesFtms || discovered[i].advertisesFtms)
            // Signal strength flickers; only a changed name or capability is worth redrawing the list for.
            if (discovered[i].name == d.name && discovered[i].advertisesFtms == merged.advertisesFtms) return
            discovered[i] = merged
        } else {
            discovered.add(d)
        }
        // Stable order (likely pads first, then by name) so rows do not jump around while scanning.
        discovered.sortWith(compareByDescending<DiscoveredDevice> { it.looksLikePad }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }

    /** Connects to a device picked from the list. It is saved as the last pad once it proves to be a compatible pad. */
    fun connect(device: DiscoveredDevice) {
        val d = knownDevices[device.address] ?: return
        if (isWalkInProgress) return
        leaveDemo(reconnect = false)
        stopScan()
        if (currentDevice != null && currentDevice?.address != d.address) {
            userDisconnected = true
            closeGatt()
        }
        open(d, device.name, autoConnect = false)
    }

    /** Reconnects to the last pad; Android keeps the connection pending until the pad is in range. */
    private fun connectSaved() {
        val saved = savedDevice
        val a = adapter
        if (saved == null || a == null || !a.isEnabled || !hasPermission) { state = State.Idle; return }
        val device = try { a.getRemoteDevice(saved.address) } catch (e: IllegalArgumentException) { state = State.Idle; return }
        knownDevices[saved.address] = device
        open(device, saved.name, autoConnect = true)
    }

    private fun open(device: BluetoothDevice, name: String, autoConnect: Boolean) {
        userDisconnected = false
        releaseReason = null
        connectionError = null
        deviceName = name
        currentDevice = device
        state = State.Connecting
        closeGatt()
        userDisconnected = false
        gatt = device.connectGatt(app, autoConnect, gattCallback, BluetoothDevice.TRANSPORT_LE)
        app.notifier.refresh()
    }

    private fun closeGatt() {
        val g = gatt
        gatt = null
        ops.clear(); opBusy = false
        if (g != null) { try { g.disconnect() } catch (e: Exception) { }; try { g.close() } catch (e: Exception) { } }
    }

    // endregion

    // region Demo mode

    fun startDemo() {
        if (isDemo || isWalkInProgress) return
        finishSession()   // a walk the app never got to close is saved first
        stopScan()
        userDisconnected = true
        closeGatt()
        currentDevice = null
        resetSession()
        isDemo = true
        recorder.isDemo = true
        connectionError = null
        deviceName = app.tr("Demo pad")
        // Distance, energy and elapsed time, and setting the speed: what the real pad offers.
        features = FtmsFeatures(0x1204, 0x1)
        speedRange = SpeedRange.SportstechPad
        pauseSupported = true
        val pad = DemoPad(app.scope)
        pad.onData = { ingest(it) }
        pad.onTraining = { trainingStatus = it; trainingStatusChanged(it) }
        pad.onMachine = { machineStatus = it; machineStatusChanged(it) }
        demo = pad
        state = State.Connected
        pad.begin()
        app.notifier.refresh()
    }

    /** Leaves demo mode. Unless the caller is about to connect somewhere else, the saved pad is reconnected. */
    fun leaveDemo(reconnect: Boolean = true) {
        if (!isDemo) return
        finishSession()
        demo?.end()
        demo = null
        isDemo = false
        recorder.isDemo = false
        resetSession()
        deviceName = null
        features = null
        speedRange = null
        userDisconnected = false
        state = State.Idle
        if (reconnect) bluetoothStateChanged()
        app.notifier.refresh()
    }

    // endregion

    // region Letting go

    /** Lets go of the pad so other phones and apps can connect (a pad accepts only one connection). */
    fun disconnect() {
        if (isDemo || isWalkInProgress) return
        release(ReleaseReason.User)
    }

    /** Share mode: lets go of the pad so another phone can take it. Reconnects when the app is opened. */
    private fun releaseForOthers(why: String) {
        if (!disconnectsWhenIdle || isDemo || isWalkInProgress || releaseReason != null) return
        Log.i(log, "released pad for other phones: $why")
        release(ReleaseReason.Auto)
    }

    private fun release(reason: ReleaseReason) {
        userDisconnected = true
        releaseReason = reason
        finishSession()
        closeGatt()
        resetSession()
        connectionError = null
        state = State.Idle
        app.notifier.refresh()
    }

    /** Connects to the saved pad again after [disconnect]. */
    fun reconnect() {
        if (!isReleased) return
        releaseReason = null
        connectSaved()
    }

    /** Disconnects and forgets the saved pad. */
    fun forgetDevice() {
        if (isWalkInProgress) return
        userDisconnected = true
        releaseReason = null
        finishSession()
        closeGatt()
        currentDevice = null
        deviceName = null
        savedDevice = null
        app.settings.sp.edit().remove(SAVED_ADDRESS_KEY).remove(SAVED_NAME_KEY).apply()
        resetSession()
        state = State.Idle
        app.notifier.refresh()
    }

    private fun loadSaved(): SavedDevice? {
        val sp = app.getSharedPreferences("amble", Context.MODE_PRIVATE)
        val address = sp.getString(SAVED_ADDRESS_KEY, null) ?: return null
        return SavedDevice(address, sp.getString(SAVED_NAME_KEY, null) ?: app.tr("Walking pad"))
    }

    private fun save(address: String, name: String) {
        savedDevice = SavedDevice(address, name)
        app.settings.sp.edit().putString(SAVED_ADDRESS_KEY, address).putString(SAVED_NAME_KEY, name).apply()
    }

    /** The device connected but does not speak the standard treadmill profile. */
    private fun reject(message: String) {
        val rejected = currentDevice
        userDisconnected = true
        connectionError = message
        closeGatt()
        currentDevice = null
        deviceName = null
        // A wrong device was picked: go back to waiting for the saved pad instead of waiting for nothing.
        val saved = savedDevice
        if (saved != null && saved.address != rejected?.address) {
            connectSaved()
            connectionError = message   // connecting clears it
        } else {
            state = if (saved == null) State.Idle else State.Disconnected
        }
    }

    private fun resetSession() {
        recorder.resetCounters()
        data = TreadmillData()
        trainingStatus = null
        machineStatus = null
        controlPoint = null
        dataCharacteristic = null
        dataSubscribed = false
        controlGranted = false
        queue.clear()
        inFlight = null
        lastError = null
        lastSpeedCommand = null
        cancelSpeedChange()
        idleSince = null
    }

    // endregion

    private fun ingest(packet: TreadmillData) {
        val d = packet.mergedOver(data)
        data = d
        val target = targetSpeedKmh
        if (targetSpeedSent && target != null && abs((d.speedKmh ?: 0.0) - target) < 0.05) cancelSpeedChange()
        recorder.ingest(d, stepModel)
        notifyWalk()
        // Forgotten pause: close the walk after 30 minutes, ending where the pause began.
        if (recorder.pauseIsForgotten) finishSession()
        // Share mode: an idle pad is let go in the background so another phone can use it.
        val inUse = recorder.hasWalk || (d.speedKmh ?: 0.0) > 0.1
        if (inUse || idleSince == null) idleSince = Instant.now()
        releaseIfIdle()
    }

    private fun updateDataSubscription() {
        val g = gatt ?: return
        val c = dataCharacteristic ?: return
        if (isDemo || state != State.Connected) return
        val want = wantsLiveData
        if (want == dataSubscribed) return
        dataSubscribed = want
        Log.i(log, "live data ${if (want) "on" else "off"}")
        enqueueOp { setNotify(g, c, want, indicate = false) }
    }

    private fun bluetoothStateChanged() {
        val a = adapter
        hasPermission = checkPermission()
        if (a == null) { state = State.BluetoothUnavailable(app.tr("Bluetooth not supported")); return }
        if (isDemo || isReleased) return   // a deliberate disconnect must not be undone by a Bluetooth toggle
        when {
            !hasPermission -> state = State.BluetoothUnavailable(app.tr("Bluetooth permission denied (Settings > Amble)"))
            !a.isEnabled -> {
                isScanning = false
                closeGatt()
                resetSession()
                state = State.BluetoothUnavailable(app.tr("Bluetooth is off"))
            }
            else -> {
                if (wantsScan && !isScanning) startScan()
                if (state is State.BluetoothUnavailable) {
                    if (disconnectsWhenIdle && !isForeground) {
                        // Share mode: never grab the pad from the background; reconnect when the app is opened.
                        releaseReason = ReleaseReason.Auto
                        state = State.Idle
                    } else connectSaved()
                }
            }
        }
    }

    /** Called once when the app starts, after the safety notice was accepted. */
    fun begin() {
        bluetoothStateChanged()
        if (state is State.Idle && savedDevice != null && releaseReason == null) {
            // Share mode without a screen: leave the pad alone until the app is opened, unless a walk is still open.
            if (disconnectsWhenIdle && !isForeground && !app.settings.sp.contains("activeSession")) {
                releaseReason = ReleaseReason.Auto
            } else connectSaved()
        }
        if (adapter?.isEnabled == true && !hasPermission && savedDevice != null) {
            state = State.BluetoothUnavailable(app.tr("Bluetooth permission denied (Settings > Amble)"))
        }
    }

    // region GATT

    private val ops = ArrayDeque<() -> Boolean>()
    private var opBusy = false
    private var opToken = 0

    /** GATT does one thing at a time: reads, writes and subscriptions wait their turn. */
    private fun enqueueOp(op: () -> Boolean) {
        ops.addLast(op)
        pumpOps()
    }

    private fun pumpOps() {
        if (opBusy) return
        while (true) {
            val op = ops.removeFirstOrNull() ?: return
            opBusy = true
            val started = try { op() } catch (e: Exception) { Log.w(log, "gatt op failed: ${e.message}"); false }
            if (started) {
                val token = ++opToken
                main.postDelayed({ if (opToken == token && opBusy) { opBusy = false; pumpOps() } }, 4000)   // never stay stuck
                return
            }
            opBusy = false
        }
    }

    private fun opDone() {
        opToken++
        opBusy = false
        pumpOps()
    }

    private fun setNotify(g: BluetoothGatt, c: BluetoothGattCharacteristic, on: Boolean, indicate: Boolean): Boolean {
        g.setCharacteristicNotification(c, on)
        val cccd = c.getDescriptor(UUID.fromString(FtmsUuid.CCCD)) ?: return false
        val value = when {
            !on -> BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE
            indicate -> BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
            else -> BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        }
        return if (Build.VERSION.SDK_INT >= 33) {
            g.writeDescriptor(cccd, value) == BluetoothGatt.GATT_SUCCESS
        } else {
            @Suppress("DEPRECATION")
            run { cccd.value = value; g.writeDescriptor(cccd) }
        }
    }

    private fun writeCharacteristic(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray): Boolean =
        if (Build.VERSION.SDK_INT >= 33) {
            g.writeCharacteristic(c, value, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == BluetoothGatt.GATT_SUCCESS
        } else {
            @Suppress("DEPRECATION")
            run { c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT; c.value = value; g.writeCharacteristic(c) }
        }

    private fun readCharacteristic(g: BluetoothGatt, c: BluetoothGattCharacteristic): Boolean = g.readCharacteristic(c)

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            main.post { connectionStateChanged(g, status, newState) }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            main.post { servicesDiscovered(g, status) }
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            val uuid = c.uuid
            main.post { valueReceived(g, uuid, value) }
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT >= 33) return   // the version with the value is called instead
            @Suppress("DEPRECATION")
            val value = c.value?.copyOf() ?: return
            val uuid = c.uuid
            main.post { valueReceived(g, uuid, value) }
        }

        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
            val uuid = c.uuid
            main.post {
                opDone()
                if (status == BluetoothGatt.GATT_SUCCESS) valueReceived(g, uuid, value)
            }
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            if (Build.VERSION.SDK_INT >= 33) return
            @Suppress("DEPRECATION")
            val value = c.value?.copyOf()
            val uuid = c.uuid
            main.post {
                opDone()
                if (status == BluetoothGatt.GATT_SUCCESS && value != null) valueReceived(g, uuid, value)
            }
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            main.post {
                opDone()
                if (status != BluetoothGatt.GATT_SUCCESS && g == gatt) {
                    lastError = app.tr("Command failed: %@", "GATT $status")
                    inFlight = null
                    queue.removeAll { it != FtmsCommand.Stop }   // a failed command must never cancel a Stop waiting behind it
                    pump()
                }
            }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            main.post { opDone() }
        }
    }

    private fun connectionStateChanged(g: BluetoothGatt, status: Int, newState: Int) {
        if (g != gatt) {   // an old connection that is being closed
            if (newState == BluetoothProfile.STATE_DISCONNECTED) try { g.close() } catch (e: Exception) { }
            return
        }
        if (newState == BluetoothProfile.STATE_CONNECTED) {
            Log.i(log, "connected, checking services")
            resetSession()
            main.postDelayed({ if (g == gatt) try { g.discoverServices() } catch (e: Exception) { } }, 300)
            return
        }
        if (newState != BluetoothProfile.STATE_DISCONNECTED || isDemo) return
        Log.i(log, "disconnected: status $status")
        val wasWalking = isWalkInProgress   // read before anything changes: it depends on state == Connected
        val wasConnected = state == State.Connected
        finishSession()
        resetSession()
        if (userDisconnected) { closeGatt(); return }
        val device = currentDevice ?: return
        // Share mode: a pad switched off while we are in the background must not be grabbed again when it comes back.
        if (disconnectsWhenIdle && !isForeground && !wasWalking) {
            releaseForOthers("pad gone while in background")
            return
        }
        if (!wasConnected && status != BluetoothGatt.GATT_SUCCESS) {
            connectionError = app.tr("Could not connect: %@", "status $status")
            state = State.Disconnected
            closeGatt()
            // Try again shortly while the pad is still the selected one.
            app.scope.launch {
                delay(3000)
                if (!userDisconnected && currentDevice?.address == device.address && gatt == null && releaseReason == null) {
                    open(device, deviceName ?: device.address, autoConnect = false)
                }
            }
            return
        }
        // Connection lost: ask Android to reconnect as soon as the pad is back in range.
        state = State.Connecting
        closeGatt()
        userDisconnected = false
        gatt = device.connectGatt(app, true, gattCallback, BluetoothDevice.TRANSPORT_LE)
        app.notifier.refresh()
    }

    private fun servicesDiscovered(g: BluetoothGatt, status: Int) {
        if (g != gatt) return
        val service = g.getService(UUID.fromString(FtmsUuid.SERVICE))
        if (service == null) {
            reject(app.tr("This device does not offer the standard fitness machine service (FTMS), so Amble cannot control it."))
            return
        }
        val data = service.getCharacteristic(UUID.fromString(FtmsUuid.TREADMILL_DATA))
        if (data == null) {
            reject(app.tr("This device has no treadmill data, so Amble cannot use it."))
            return
        }
        // Verified: remember it as the last pad.
        val device = currentDevice
        if (device != null) save(device.address, deviceName ?: try { device.name } catch (e: SecurityException) { null } ?: app.tr("Walking pad"))
        state = State.Connected
        idleSince = Instant.now()
        features = null
        pauseSupported = true
        pauseConfirmed = false
        dataCharacteristic = data
        service.getCharacteristic(UUID.fromString(FtmsUuid.TRAINING_STATUS))?.let { c ->
            enqueueOp { setNotify(g, c, true, indicate = false) }
            enqueueOp { readCharacteristic(g, c) }   // the pad only notifies on changes, so ask for the current state once
        }
        service.getCharacteristic(UUID.fromString(FtmsUuid.MACHINE_STATUS))?.let { c -> enqueueOp { setNotify(g, c, true, indicate = false) } }
        service.getCharacteristic(UUID.fromString(FtmsUuid.SUPPORTED_SPEED_RANGE))?.let { c -> enqueueOp { readCharacteristic(g, c) } }
        service.getCharacteristic(UUID.fromString(FtmsUuid.FEATURE))?.let { c -> enqueueOp { readCharacteristic(g, c) } }
        service.getCharacteristic(UUID.fromString(FtmsUuid.CONTROL_POINT))?.let { c ->
            controlPoint = c
            enqueueOp { setNotify(g, c, true, indicate = true) }   // responses arrive as indications
        }
        updateDataSubscription()
        app.notifier.refresh()
    }

    private fun valueReceived(g: BluetoothGatt, uuid: UUID, value: ByteArray) {
        if (g != gatt) return
        when (uuid.toString().lowercase()) {
            FtmsUuid.TREADMILL_DATA -> TreadmillData.parse(value)?.let { ingest(it) }
            FtmsUuid.TRAINING_STATUS -> { trainingStatus = TrainingStatus.parse(value); trainingStatusChanged(trainingStatus) }
            FtmsUuid.MACHINE_STATUS -> { machineStatus = MachineStatus.parse(value); machineStatusChanged(machineStatus) }
            FtmsUuid.SUPPORTED_SPEED_RANGE -> speedRange = SpeedRange.parse(value)
            FtmsUuid.FEATURE -> features = FtmsFeatures.parse(value)
            FtmsUuid.CONTROL_POINT -> ControlPointResponse.parse(value)?.let { handleControlResponse(it) }
        }
    }

    // endregion

    /** Markdown for a GitHub issue or COMPATIBILITY.md row. Contains no identifiers. */
    fun compatibilityReport(): String {
        fun yesNo(v: Boolean?) = v?.let { if (it) "yes" else "no" } ?: "not reported"
        val version = org.biskup.amble.BuildConfig.VERSION_NAME
        val lines = mutableListOf(
            "Pad: ${deviceName ?: "unknown"}",
            "Amble: $version (${org.biskup.amble.BuildConfig.VERSION_CODE}, Android)",
            "Android: ${Build.VERSION.RELEASE}",
            "Set speed: ${yesNo(features?.canSetSpeed)}",
            "Pause: ${if (pauseSupported) (if (pauseConfirmed) "works" else "not tried") else "rejected by the pad"}",
            "Distance: ${yesNo(features?.reportsTotalDistance)}",
            "Energy: ${yesNo(features?.reportsEnergy)}",
            "Elapsed time: ${yesNo(features?.reportsElapsedTime)}",
            "Step count: ${yesNo(features?.reportsStepCount)}",
        )
        speedRange?.let { lines += String.format(java.util.Locale.ROOT, "Speed range: %.1f to %.1f km/h, step %.1f", it.min, it.max, it.step) }
        return lines.joinToString("\n")
    }

    companion object {
        private const val SAVED_ADDRESS_KEY = "padAddress"
        private const val SAVED_NAME_KEY = "padName"
        private const val IDLE_RELEASE_SECONDS = 10L * 60
        /** Longer than the pause before a held button starts repeating, so holding it sends only one command. */
        private const val SPEED_SEND_DELAY_MS = 700L
    }
}

/** The open walk, kept in SharedPreferences so it survives a restart of the app. */
class PrefsWalkStore(context: Context) : WalkStateStore {
    private val sp = context.getSharedPreferences("amble", Context.MODE_PRIVATE)
    override fun read(): String? = sp.getString("activeSession", null)
    override fun write(value: String?) {
        sp.edit().apply { if (value != null) putString("activeSession", value) else remove("activeSession") }.apply()
    }
}
