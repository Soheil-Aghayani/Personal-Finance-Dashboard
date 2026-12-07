package ir.soheilaghayani.blunotifications

import android.content.Context
import android.provider.Telephony
import android.system.Os
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets

internal object BluNotificationStore {
    private const val LEGACY_FILE_NAME = "blu-notification-queue.json"
    private const val FILE_NAME = "blu-notification-queue-v1.bin"
    private const val TEMP_FILE_NAME = "blu-notification-queue-v1.tmp"
    private const val KEY_ALIAS = "personal-finance-notification-queue-v1"
    private const val MAX_RECORDS = 100
    private const val MAX_PLAINTEXT_BYTES = 512 * 1024
    private val associatedData = "ir.soheilaghayani.personalfinance.notification-queue.v1".toByteArray(StandardCharsets.UTF_8)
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
        val directory = context.noBackupFilesDir
        val encryptedFile = File(directory, FILE_NAME)
        if (encryptedFile.isFile) {
            require(encryptedFile.length() <= MAX_PLAINTEXT_BYTES + AndroidKeystoreCrypto.ENVELOPE_OVERHEAD_BYTES) {
                "Encrypted notification queue is too large"
            }
            val stored = encryptedFile.readBytes()
            try {
                val plaintext = AndroidKeystoreCrypto.decrypt(KEY_ALIAS, associatedData, stored)
                try {
                    require(plaintext.size <= MAX_PLAINTEXT_BYTES) { "Encrypted notification queue is too large" }
                    val notifications = JSONArray(String(plaintext, StandardCharsets.UTF_8))
                    if (normalizeSmsEntries(context, notifications)) {
                        writeUnlocked(context, notifications)
                    } else {
                        deleteLegacyFile(directory)
                    }
                    return notifications
                } finally {
                    plaintext.fill(0)
                }
            } finally {
                stored.fill(0)
            }
        }

        val legacyFile = File(directory, LEGACY_FILE_NAME)
        if (!legacyFile.isFile) return JSONArray()
        require(legacyFile.length() <= MAX_PLAINTEXT_BYTES) { "Legacy notification queue is too large to migrate" }
        val legacyBytes = legacyFile.readBytes()
        try {
            val notifications = JSONArray(String(legacyBytes, StandardCharsets.UTF_8))
            normalizeSmsEntries(context, notifications)
            writeUnlocked(context, notifications)
            return notifications
        } finally {
            legacyBytes.fill(0)
        }
    }

    private fun writeUnlocked(context: Context, items: JSONArray) {
        val plaintext = items.toString().toByteArray(StandardCharsets.UTF_8)
        try {
            require(plaintext.size <= MAX_PLAINTEXT_BYTES) { "Notification queue exceeds the local size limit" }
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
            throw IllegalStateException("Could not remove the plaintext notification queue after encryption")
        }
    }

    private fun normalizeSmsEntries(context: Context, items: JSONArray): Boolean {
        val defaultSmsPackage = Telephony.Sms.getDefaultSmsPackage(context)
        var changed = false
        for (index in 0 until items.length()) {
            val item = items.optJSONObject(index) ?: continue
            val sourcePackage = item.optString("sourcePackage")
            val isSms = item.optString("sourceType") == "sms"
                || BankSmsNotificationClassifier.supportsPackage(sourcePackage, defaultSmsPackage)
            if (!isSms) continue

            val title = item.optString("title").trim().take(120)
            val originalText = item.optString("text")
            val safeText = BankSmsNotificationClassifier.sanitize(originalText)
            val classified = BankSmsNotificationClassifier.classify(
                sourcePackage,
                title,
                safeText,
                defaultSmsPackage
            )
            val sourceId = classified?.profileId ?: "unassigned"
            val sourceName = classified?.name ?: title.ifBlank { "پیامک بانکی" }
            if (safeText != originalText) {
                item.put("text", safeText)
                changed = true
            }
            if (item.optString("sourceId") != sourceId) {
                item.put("sourceId", sourceId)
                changed = true
            }
            if (item.optString("sourceName") != sourceName) {
                item.put("sourceName", sourceName)
                changed = true
            }
        }
        return changed
    }
}
