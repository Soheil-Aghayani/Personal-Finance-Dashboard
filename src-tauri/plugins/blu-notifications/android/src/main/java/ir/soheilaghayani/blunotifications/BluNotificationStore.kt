package ir.soheilaghayani.blunotifications

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

internal object BluNotificationStore {
    private const val FILE_NAME = "blu-notification-queue.json"
    private const val MAX_RECORDS = 100
    private val lock = Any()

    fun read(context: Context): JSONArray = synchronized(lock) {
        readUnlocked(context)
    }

    fun add(context: Context, notification: JSONObject): Boolean = synchronized(lock) {
        val current = readUnlocked(context)
        val id = notification.optString("id")
        if ((0 until current.length()).any { current.optJSONObject(it)?.optString("id") == id }) {
            return@synchronized false
        }

        val updated = JSONArray().put(notification)
        for (index in 0 until minOf(current.length(), MAX_RECORDS - 1)) {
            current.optJSONObject(index)?.let(updated::put)
        }
        writeUnlocked(context, updated)
        true
    }

    fun dismiss(context: Context, id: String) = synchronized(lock) {
        val current = readUnlocked(context)
        val updated = JSONArray()
        for (index in 0 until current.length()) {
            val item = current.optJSONObject(index) ?: continue
            if (item.optString("id") != id) updated.put(item)
        }
        writeUnlocked(context, updated)
    }

    fun setExpenseFollowUpChoice(context: Context, id: String, choice: String): Boolean = synchronized(lock) {
        if (id.isBlank() || ExpenseFollowUpActions.choiceFor(choice) == null) return@synchronized false
        val current = readUnlocked(context)
        var found = false
        for (index in 0 until current.length()) {
            val item = current.optJSONObject(index) ?: continue
            if (item.optString("id") == id) {
                item.put("followUpChoice", choice)
                found = true
                break
            }
        }
        if (found) writeUnlocked(context, current)
        found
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
