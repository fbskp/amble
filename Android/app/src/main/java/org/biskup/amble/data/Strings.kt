package org.biskup.amble.data

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/**
 * Text lookup by the English wording, which is how the iOS app writes its texts. The Android resources
 * (English and German) are generated from the iOS String Catalogs by `Android/tools/gen_strings.py`.
 * A text that has no resource is shown as it is written, so a missing translation never crashes.
 */
fun Context.tr(key: String, vararg args: Any): String {
    val id = StringIds.strings[key]
    if (id == null) {
        Log.w("Amble.Strings", "no resource for \"$key\"")
        return if (args.isEmpty()) key else try { String.format(key, *args) } catch (e: Exception) { key }
    }
    return getString(id, *args)
}

/** A text that depends on a count ("1 more walk", "3 more walks"). */
fun Context.trPlural(key: String, count: Int): String =
    resources.getQuantityString(StringIds.plurals.getValue(key), count, count)

@Composable
fun tr(key: String, vararg args: Any): String = LocalContext.current.tr(key, *args)

@Composable
fun trPlural(key: String, count: Int): String = LocalContext.current.trPlural(key, count)
