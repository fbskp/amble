package org.biskup.amble

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.biskup.amble.ble.Alert
import org.biskup.amble.ble.PadConnection
import org.biskup.amble.core.WalkSession
import org.biskup.amble.data.GoalsStore
import org.biskup.amble.data.HealthConnectWriter
import org.biskup.amble.data.ManualWalk
import org.biskup.amble.data.Reminder
import org.biskup.amble.data.Settings
import org.biskup.amble.data.StrideSettings
import org.biskup.amble.data.Transfer
import org.biskup.amble.data.WalkRepository
import org.biskup.amble.service.WalkNotifier

/** The app's long-lived objects: one of each, shared by every screen, the service and the widget. */
class AmbleApp : Application() {
    /** Work that outlives a screen. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    lateinit var settings: Settings
        private set
    lateinit var repo: WalkRepository
        private set
    lateinit var goals: GoalsStore
        private set
    lateinit var health: HealthConnectWriter
        private set
    lateinit var stride: StrideSettings
        private set
    lateinit var transfer: Transfer
        private set
    lateinit var manual: ManualWalk
        private set
    lateinit var notifier: WalkNotifier
        private set

    /** The connection to the pad. Created on first use, so no Bluetooth is touched before the safety notice is accepted. */
    val pad: PadConnection by lazy { PadConnection(this) }

    /** Something worth telling the user after a manual walk (the pad has its own, see [PadConnection.alert]). */
    var manualAlert by androidx.compose.runtime.mutableStateOf<Alert?>(null)

    /** Outcome of an import or export, and other short notices. */
    var notice by androidx.compose.runtime.mutableStateOf<Alert?>(null)

    /** Raised when Health Connect permissions may have changed, so screens read them again. */
    var healthTick by androidx.compose.runtime.mutableIntStateOf(0)

    override fun onCreate() {
        super.onCreate()
        instance = this
        settings = Settings(this)
        repo = WalkRepository(this)
        goals = GoalsStore(this, settings, repo)
        health = HealthConnectWriter(this)
        stride = StrideSettings(settings, health)
        transfer = Transfer(settings, repo, goals, stride)
        notifier = WalkNotifier(this)
        manual = ManualWalk(settings) { notifier }

        Reminder.createChannel(this)
        notifier.createChannel()
        goals.refresh()

        // Create the connection right away when the safety notice was accepted, so a walk in progress is picked up again.
        if (settings.isOnboarded) pad.begin()

        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                if (settings.isOnboarded) pad.appBecameActive()
                goals.refresh()
                scope.launch { stride.refreshFromHealth() }
            }

            override fun onStop(owner: LifecycleOwner) {
                if (settings.isOnboarded) pad.appEnteredBackground()
            }
        })
    }

    /** A walk is open, on the pad or timed by hand; it is not in the history yet. */
    val isWalking: Boolean
        get() = manual.isRunning || manual.isAwaitingDetails || (settings.isOnboarded && pad.hasWalk && !pad.isDemo)

    /** Keeps a finished walk: in the history first, then in Health Connect. */
    fun saveWalk(walk: WalkSession) {
        if (!repo.add(walk)) return
        goals.noteWalkSaved()
        goals.refresh()
        markForHealth(listOf(walk))
        syncPendingHealth()
    }

    /** Walks that came from an import. They are not announced as achievements. */
    fun addImported(walks: List<WalkSession>) {
        markForHealth(walks)
        syncPendingHealth()
    }

    private fun markForHealth(walks: List<WalkSession>) {
        val pending = settings.sp.getStringSet(PENDING_HEALTH_KEY, emptySet())!!.toMutableSet()
        walks.forEach { pending += it.start.epochSecond.toString() }
        settings.sp.edit().putStringSet(PENDING_HEALTH_KEY, pending).apply()
    }

    /** Writes the walks Health Connect has not got yet. Quietly does nothing while it is not allowed or not there. */
    fun syncPendingHealth() {
        scope.launch {
            val pending = settings.sp.getStringSet(PENDING_HEALTH_KEY, emptySet())!!.toMutableSet()
            if (pending.isEmpty() || !health.canWrite()) return@launch
            val toWrite = repo.walks.filter { it.start.epochSecond.toString() in pending }
            for (walk in toWrite) {
                val saved = withContext(Dispatchers.IO) { health.save(walk) }
                if (saved) pending.remove(walk.start.epochSecond.toString())
            }
            // Walks that are gone from the history have nothing left to write.
            val known = repo.walks.map { it.start.epochSecond.toString() }.toSet()
            pending.retainAll(known)
            settings.sp.edit().putStringSet(PENDING_HEALTH_KEY, pending).apply()
        }
    }

    /** The pause button of the walk notification. */
    fun togglePause() {
        if (manual.isRunning) {
            if (manual.isPaused) manual.resume() else manual.pause()
        } else if (settings.isOnboarded) {
            if (pad.isPaused) pad.resume() else pad.pause()
        }
    }

    companion object {
        lateinit var instance: AmbleApp
            private set
        private const val PENDING_HEALTH_KEY = "healthPending"
    }
}

val android.content.Context.app: AmbleApp get() = applicationContext as AmbleApp
