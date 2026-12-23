package com.fraudstrike.app.data

import android.content.Context
import android.os.Build
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.util.UUID

@Serializable
data class HistoryItem(
    val id: String,
    val kind: String, // message | link | upi
    val label: String,
    val at: Long,
    val verdict: Verdict,
    /** Kept only for links and payments so they can be re-checked/opened; message text is never stored. */
    val target: String? = null,
)

/** Small local store: settings + the last checks. Lives only on this phone. */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("fraudstrike", Context.MODE_PRIVATE)

    var apiBase: String
        get() = prefs.getString("api_base", null) ?: defaultApi
        set(v) = prefs.edit().putString("api_base", v).apply()

    var deepByDefault: Boolean
        get() = prefs.getBoolean("deep", true)
        set(v) = prefs.edit().putBoolean("deep", v).apply()

    /** One id per install, so the server can link a message -> link -> payment chain (30 min window). */
    val sessionId: String
        get() = prefs.getString("session", null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString("session", it).apply()
        }

    fun history(): List<HistoryItem> = runCatching {
        json.decodeFromString<List<HistoryItem>>(prefs.getString("history", "[]")!!)
    }.getOrDefault(emptyList())

    fun add(item: HistoryItem) {
        val list = (listOf(item) + history()).take(MAX_HISTORY)
        prefs.edit().putString("history", json.encodeToString(list)).apply()
    }

    fun remove(id: String) {
        prefs.edit().putString("history", json.encodeToString(history().filterNot { it.id == id })).apply()
    }

    fun clearHistory() = prefs.edit().remove("history").apply()

    companion object {
        const val EMULATOR_API = "http://10.0.2.2:8077" // Android emulator -> this computer
        val isEmulator = Build.HARDWARE in setOf("ranchu", "goldfish")

        /** A real phone has no useful default: the user must enter their computer's address. */
        val defaultApi = if (isEmulator) EMULATOR_API else ""
        const val MAX_HISTORY = 40
    }
}
