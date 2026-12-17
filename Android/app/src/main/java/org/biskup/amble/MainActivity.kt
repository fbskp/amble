package org.biskup.amble

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.health.connect.client.PermissionController
import android.os.Bundle
import kotlinx.coroutines.launch
import org.biskup.amble.ble.Alert
import org.biskup.amble.data.ImportException
import org.biskup.amble.data.tr
import org.biskup.amble.ui.Actions
import org.biskup.amble.ui.AmbleRoot
import java.io.File
import java.time.LocalDate

class MainActivity : ComponentActivity(), Actions {
    private val app get() = application as AmbleApp

    private var notificationCallback: ((Boolean) -> Unit)? = null
    // Steps of the startup permission chain that are still to do.
    private val startupSteps = ArrayDeque<() -> Unit>()

    private val bluetoothLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        app.pad.permissionsChanged()
        nextStartupStep()
    }
    private val notificationLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notificationCallback?.invoke(granted)
        notificationCallback = null
        nextStartupStep()
    }
    private val healthLauncher = registerForActivityResult(PermissionController.createRequestPermissionResultContract()) {
        app.healthTick++
        app.syncPendingHealth()
        app.scope.launch { app.stride.refreshFromHealth() }
        nextStartupStep()
    }
    private val exportJsonLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) write(uri) { app.transfer.exportJson() }
    }
    private val exportCsvLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) write(uri) { app.transfer.exportCsv() }
    }
    private val importLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) read(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { AmbleRoot(app, this) }
    }

    override fun onResume() {
        super.onResume()
        // The user may have changed permissions in the system settings.
        if (app.settings.isOnboarded) app.pad.permissionsChanged()
        app.healthTick++
    }

    // region Permissions

    override fun requestBluetooth() = bluetoothLauncher.launch(app.pad.requiredPermissions)

    override fun requestNotifications(onResult: (Boolean) -> Unit) {
        if (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            onResult(true)
        } else {
            notificationCallback = onResult
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun requestHealth() {
        val health = app.health
        if (health.isAvailable) healthLauncher.launch(health.permissions)
        else if (health.needsInstall) openUrl("market://details?id=com.google.android.apps.healthdata")
    }

    override fun requestStartupPermissions() {
        startupSteps.clear()
        if (app.health.isAvailable) startupSteps += { requestHealth() }
        if (!app.pad.hasPermission) startupSteps += { requestBluetooth() }
        if (Build.VERSION.SDK_INT >= 33) startupSteps += {
            // Notifications are only needed for the walk notification; no reminder is scheduled yet.
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) nextStartupStep()
            else { notificationCallback = null; notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
        nextStartupStep()
    }

    private fun nextStartupStep() { startupSteps.removeFirstOrNull()?.invoke() }

    // endregion

    // region Files

    private fun stamp() = LocalDate.now().toString()

    override fun exportJson() = exportJsonLauncher.launch("amble-progress-${stamp()}.json")
    override fun exportCsv() = exportCsvLauncher.launch("amble-walks-${stamp()}.csv")
    override fun importFile() = importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*"))

    private fun write(uri: Uri, text: () -> String) {
        try {
            contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text().toByteArray(Charsets.UTF_8)) }
        } catch (e: Exception) {
            app.notice = Alert(tr("Export failed"), e.message ?: "")
        }
    }

    private fun read(uri: Uri) {
        try {
            val text = contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
            val (result, fresh) = app.transfer.import(text)
            app.addImported(fresh)
            app.notice = Alert(tr("Imported"), tr("%d of %d walks in the file were new and have been added.", result.walksAdded, result.walksInFile))
        } catch (e: ImportException) {
            app.notice = Alert(tr("Import failed"), tr(e.message ?: ""))
        } catch (e: Exception) {
            app.notice = Alert(tr("Import failed"), e.message ?: "")
        }
    }

    // endregion

    override fun openAppSettings() {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    }

    override fun openUrl(url: String) {
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (e: ActivityNotFoundException) { /* no browser */ }
    }

    override fun copyText(text: String) {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Amble", text))
    }

    override fun shareImage(png: ByteArray, text: String) {
        val dir = File(cacheDir, "share").apply { mkdirs() }
        val file = File(dir, "amble-walk.png").apply { writeBytes(png) }
        val uri = FileProvider.getUriForFile(this, "$packageName.files", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, text)
            clipData = ClipData.newRawUri("", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(send, null))
    }
}
