package org.biskup.amble.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.biskup.amble.core.WalkSession
import java.io.File

/**
 * Every finished walk, kept in one JSON file in the app's private storage (included in Android's automatic backup).
 * Walks are also written to Health Connect, but this file is the history the app reads back.
 */
class WalkRepository(context: Context) {
    private val file = File(context.filesDir, "walks.json")
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    /** Newest first. */
    var walks by mutableStateOf<List<WalkSession>>(load())
        private set

    private fun load(): List<WalkSession> {
        if (!file.exists()) return emptyList()
        return try {
            json.decodeFromString<List<WalkSession>>(file.readText()).sortedByDescending { it.start }
        } catch (e: Exception) {
            // A damaged file must not take the app down; keep it aside so it can still be looked at.
            file.renameTo(File(file.parentFile, "walks.damaged.json"))
            emptyList()
        }
    }

    private fun save(list: List<WalkSession>) {
        val tmp = File(file.parentFile, "walks.json.tmp")
        tmp.writeText(json.encodeToString(list))
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }

    /** The same walk is recognised by its start, to the second. */
    private fun key(w: WalkSession) = w.start.epochSecond

    /** Adds a walk. Returns false when a walk with the same start is already there. */
    fun add(walk: WalkSession): Boolean = addAll(listOf(walk)) > 0

    /** Adds the walks that are not there yet and returns how many that were. */
    @Synchronized
    fun addAll(new: List<WalkSession>): Int {
        val known = walks.map(::key).toHashSet()
        val fresh = new.filter { known.add(key(it)) }
        if (fresh.isEmpty()) return 0
        val merged = (walks + fresh).sortedByDescending { it.start }
        save(merged)
        walks = merged
        return fresh.size
    }

    fun contains(walk: WalkSession): Boolean = walks.any { key(it) == key(walk) }
}
