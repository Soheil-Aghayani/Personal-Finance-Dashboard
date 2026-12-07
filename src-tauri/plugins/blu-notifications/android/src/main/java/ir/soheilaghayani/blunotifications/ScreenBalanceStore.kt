package ir.soheilaghayani.blunotifications

import android.content.Context
import android.system.Os
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets

internal object ScreenBalanceStore {
    private const val LEGACY_FILE_NAME = "screen-balance-snapshots.json"
    private const val FILE_NAME = "screen-balance-snapshots-v1.bin"
    private const val TEMP_FILE_NAME = "screen-balance-snapshots-v1.tmp"
    private const val KEY_ALIAS = "personal-finance-screen-balances-v1"
    private const val MAX_AGE_MS = 5 * 60 * 1000L
    private const val MIN_REFRESH_MS = 30 * 1000L
    private const val MAX_PLAINTEXT_BYTES = 64 * 1024
    private val associatedData = "ir.soheilaghayani.personalfinance.screen-balances.v1".toByteArray(StandardCharsets.UTF_8)
    private val lock = Any()

    fun read(context: Context): JSONArray = synchronized(lock) {
        val now = System.currentTimeMillis()
        val current = readUnlocked(context)
        val kept = JSONArray()
        for (index in 0 until current.length()) {
            val item = current.optJSONObject(index) ?: continue
            if (now - item.optLong("detectedAt") <= MAX_AGE_MS) kept.put(item)
        }
        if (kept.length() != current.length()) writeUnlocked(context, kept)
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
        val directory = context.noBackupFilesDir
        val encryptedFile = File(directory, FILE_NAME)
        if (encryptedFile.isFile) {
            require(encryptedFile.length() <= MAX_PLAINTEXT_BYTES + AndroidKeystoreCrypto.ENVELOPE_OVERHEAD_BYTES) {
                "Encrypted screen-balance cache is too large"
            }
            val stored = encryptedFile.readBytes()
            try {
                val plaintext = AndroidKeystoreCrypto.decrypt(KEY_ALIAS, associatedData, stored)
                try {
                    require(plaintext.size <= MAX_PLAINTEXT_BYTES) { "Encrypted screen-balance cache is too large" }
                    val snapshots = JSONArray(String(plaintext, StandardCharsets.UTF_8))
                    deleteLegacyFile(directory)
                    return snapshots
                } finally {
                    plaintext.fill(0)
                }
            } finally {
                stored.fill(0)
            }
        }

        val legacyFile = File(directory, LEGACY_FILE_NAME)
        if (!legacyFile.isFile) return JSONArray()
        require(legacyFile.length() <= MAX_PLAINTEXT_BYTES) { "Legacy screen-balance cache is too large to migrate" }
        val legacyBytes = legacyFile.readBytes()
        try {
            val snapshots = JSONArray(String(legacyBytes, StandardCharsets.UTF_8))
            writeUnlocked(context, snapshots)
            return snapshots
        } finally {
            legacyBytes.fill(0)
        }
    }

    private fun writeUnlocked(context: Context, items: JSONArray) {
        val plaintext = items.toString().toByteArray(StandardCharsets.UTF_8)
        try {
            require(plaintext.size <= MAX_PLAINTEXT_BYTES) { "Screen-balance cache exceeds the local size limit" }
            val encrypted = AndroidKeystoreCrypto.encrypt(KEY_ALIAS, associatedData, plaintext)
            try {
                val directory = context.noBackupFilesDir
                directory.mkdirs()
                val tempFile = File(directory, TEMP_FILE_NAME)
                val targetFile = File(directory, FILE_NAME)
                tempFile.writeBytes(encrypted)
                Os.rename(tempFile.absolutePath, targetFile.absolutePath)
                deleteLegacyFile(directory)
            } finally {
                encrypted.fill(0)
            }
        } finally {
            plaintext.fill(0)
        }
    }

    private fun deleteLegacyFile(directory: File) {
        val legacyFile = File(directory, LEGACY_FILE_NAME)
        if (legacyFile.exists() && !legacyFile.delete() && legacyFile.exists()) {
            throw IllegalStateException("Could not remove the plaintext screen-balance cache after encryption")
        }
    }
}
