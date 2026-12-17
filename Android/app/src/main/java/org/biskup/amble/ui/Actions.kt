package org.biskup.amble.ui

/** What the screens ask the activity to do (permission dialogs, file pickers, other apps). */
interface Actions {
    fun requestBluetooth()
    /** Asks for the notification permission; [onResult] gets whether it is allowed. */
    fun requestNotifications(onResult: (Boolean) -> Unit)
    fun requestHealth()
    /** After the welcome page: Health Connect, nearby devices and notifications, one after the other. */
    fun requestStartupPermissions()
    fun exportJson()
    fun exportCsv()
    fun importFile()
    fun openAppSettings()
    fun openUrl(url: String)
    fun copyText(text: String)
    /** Shares an image (PNG bytes) with a text through the share sheet. */
    fun shareImage(png: ByteArray, text: String)
}

object Links {
    const val REPOSITORY = "https://github.com/fbskp/amble"
    fun privacyPolicy(german: Boolean) = "$REPOSITORY/blob/main/" + (if (german) "PRIVACY.de.md" else "PRIVACY.md")
}
