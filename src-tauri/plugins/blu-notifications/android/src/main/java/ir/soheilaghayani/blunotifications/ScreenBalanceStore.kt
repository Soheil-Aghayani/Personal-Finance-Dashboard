package ir.soheilaghayani.blunotifications

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

internal object ScreenBalanceStore {
    private const val FILE_NAME = "screen-balance-snapshots.json"
    private const val MAX_AGE_MS = 5 * 60 * 1000L
    private const val MIN_REFRESH_MS = 30 * 1000L
    private val lock = Any()

    fun read(context: Context): JSONArray = synchronized(lock) {
        val now = System.currentTimeMillis()
        val kept = JSONArray()
        readUnlocked(context).let { current ->
            for (index in 0 until current.length()) {
                val item = current.optJSONObject(index) ?: continue
                if (now - item.optLong("detectedAt") <= MAX_AGE_MS) kept.put(item)
            }
        }
        writeUnlocked(context, kept)
        kept
    }

    fun put(context: Context, snapshot: JSONObject) = synchronized(lock) {
        val current = readUnlocked(context)
        val sourceId = snapshot.optString("sourceId")
        val now = snapshot.optLong("detectedAt", System.currentTimeMillis())
        var previous: JSONObject? = null
        for (index in 0 until current.length()) {
            val item = current.optJSONObject(index) ?: continue
            if (item.optString("sourceId") == sourceId) previous = item
        }

        if (previous != null &&
            previous.optString("amount") == snapshot.optString("amount") &&
            previous.optString("unit") == snapshot.optString("unit") &&
            previous.opt("targetProfiles")?.toString() == snapshot.opt("targetProfiles")?.toString() &&
            now - previous.optLong("detectedAt") < MIN_REFRESH_MS
        ) return@synchronized

        val updated = JSONArray().put(snapshot)
        for (index in 0 until current.length()) {
            val item = current.optJSONObject(index) ?: continue
            if (item.optString("sourceId") != sourceId && now - item.optLong("detectedAt") <= MAX_AGE_MS) {
                updated.put(item)
            }
        }
        writeUnlocked(context, updated)
    }

    fun dismiss(context: Context, sourceId: String) = synchronized(lock) {
        val current = readUnlocked(context)
        val updated = JSONArray()
        for (index in 0 until current.length()) {
            val item = current.optJSONObject(index) ?: continue
            if (item.optString("sourceId") != sourceId) updated.put(item)
        }
        writeUnlocked(context, updated)
    }

    private fun readUnlocked(context: Context): JSONArray {
        val file = File(context.noBackupFilesDir, FILE_NAME)
        if (!file.isFile) return JSONArray()
        return runCatching { JSONArray(file.readText(Charsets.UTF_8)) }.getOrElse { JSONArray() }
    }

    private fun writeUnlocked(context: Context, items: JSONArray) {
        runCatching {
            val file = File(context.noBackupFilesDir, FILE_NAME)
            file.parentFile?.mkdirs()
            file.writeText(items.toString(), Charsets.UTF_8)
        }
    }
}
