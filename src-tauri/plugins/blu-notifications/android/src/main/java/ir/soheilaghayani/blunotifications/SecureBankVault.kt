package ir.soheilaghayani.blunotifications

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.system.Os
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal object SecureBankVault {
    private const val KEY_ALIAS = "personal-finance-bank-vault-v1"
    private const val FILE_NAME = "bank-vault-v1.bin"
    private const val TEMP_FILE_NAME = "bank-vault-v1.tmp"
    private const val VERSION: Byte = 1
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val MAX_PLAINTEXT_BYTES = 128 * 1024
    private const val MAX_PENDING_IMPORTS = 20
    private const val MAX_PENDING_IMPORT_AGE_MS = 14 * 24 * 60 * 60 * 1000L
    private val visibleDetailFields = setOf("accountHolder", "accountNumber", "iban", "cardHolder", "cardNumber", "expiry")
    private val prohibitedCardValueKeys = setOf(
        "cvv", "cvv2", "cvc", "cvc2", "csc", "cid", "cav2",
        "cardverificationcode", "cardverificationvalue", "cardverificationnumber",
        "cardsecuritycode", "cardsecurityvalue", "securitycode", "securitynumber"
    )
    private val associatedData = "ir.soheilaghayani.personalfinance.bank-vault.v1".toByteArray(StandardCharsets.UTF_8)
    @Volatile private var visibleDetailsCaptureEnabled: Boolean? = null

    @Synchronized
    fun read(context: Context): String {
        val file = File(context.noBackupFilesDir, FILE_NAME)
        if (!file.isFile) {
            visibleDetailsCaptureEnabled = false
            return "{}"
        }
        require(file.length() <= MAX_PLAINTEXT_BYTES + 1 + IV_BYTES + 16) { "Encrypted bank vault is too large" }
        val stored = file.readBytes()
        try {
            require(stored.size > 1 + IV_BYTES) { "Encrypted bank vault is incomplete" }
            require(stored[0] == VERSION) { "Encrypted bank vault version is not supported" }

            val iv = stored.copyOfRange(1, 1 + IV_BYTES)
            val encrypted = stored.copyOfRange(1 + IV_BYTES, stored.size)
            val plaintext = try {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, iv))
                cipher.updateAAD(associatedData)
                cipher.doFinal(encrypted)
            } finally {
                iv.fill(0)
                encrypted.fill(0)
            }
            try {
                require(plaintext.size <= MAX_PLAINTEXT_BYTES) { "Encrypted bank vault is too large" }
                val json = String(plaintext, StandardCharsets.UTF_8)
                val parsed = JSONObject(json)
                visibleDetailsCaptureEnabled = parsed.optBoolean("captureVisibleDetails", false)
                if (stripSensitiveCardValues(parsed)) {
                    val sanitized = parsed.toString()
                    write(context, sanitized)
                    return sanitized
                }
                return json
            } finally {
                plaintext.fill(0)
            }
        } finally {
            stored.fill(0)
        }
    }

    @Synchronized
    fun write(context: Context, json: String) {
        val parsed = JSONObject(json)
        stripSensitiveCardValues(parsed)
        val plaintext = parsed.toString().toByteArray(StandardCharsets.UTF_8)
        try {
            require(plaintext.size <= MAX_PLAINTEXT_BYTES) { "Bank vault exceeds the local size limit" }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key())
            cipher.updateAAD(associatedData)
            val encrypted = cipher.doFinal(plaintext)
            val iv = cipher.iv
            try {
                require(iv.size == IV_BYTES) { "Android Keystore returned an unexpected IV size" }
                val output = ByteBuffer.allocate(1 + iv.size + encrypted.size)
                    .put(VERSION)
                    .put(iv)
                    .put(encrypted)
                    .array()
                try {
                    val directory = context.noBackupFilesDir
                    val tempFile = File(directory, TEMP_FILE_NAME)
                    val targetFile = File(directory, FILE_NAME)
                    tempFile.writeBytes(output)
                    Os.rename(tempFile.absolutePath, targetFile.absolutePath)
                    visibleDetailsCaptureEnabled = parsed.optBoolean("captureVisibleDetails", false)
                } finally {
                    output.fill(0)
                }
            } finally {
                encrypted.fill(0)
                iv.fill(0)
            }
        } finally {
            plaintext.fill(0)
        }
    }

    @Synchronized
    fun isVisibleDetailsCaptureEnabled(context: Context): Boolean {
        visibleDetailsCaptureEnabled?.let { return it }
        runCatching { read(context) }
        return visibleDetailsCaptureEnabled ?: false
    }

    @Synchronized
    fun storeVisibleDetailsImport(
        context: Context,
        sourceId: String,
        sourceName: String,
        detectedAt: Long,
        fields: JSONObject
    ): Boolean {
        if (sourceId.isBlank() || fields.length() == 0) return false
        val safeFields = JSONObject()
        visibleDetailFields.forEach { key ->
            val value = fields.optString(key).trim().take(100)
            if (value.isNotEmpty()) safeFields.put(key, value)
        }
        if (safeFields.length() == 0) return false

        val vault = JSONObject(read(context))
        if (!vault.optBoolean("captureVisibleDetails", false)) return false

        val now = System.currentTimeMillis()
        val current = vault.optJSONArray("pendingImports") ?: org.json.JSONArray()
        val updated = org.json.JSONArray()
        var duplicate = false
        for (index in 0 until current.length()) {
            val candidate = current.optJSONObject(index) ?: continue
            if (now - candidate.optLong("detectedAt", 0L) > MAX_PENDING_IMPORT_AGE_MS) continue
            val candidateFields = candidate.optJSONObject("fields")
            if (candidate.optString("sourceId") == sourceId && candidateFields?.toString() == safeFields.toString()) {
                duplicate = true
            }
            updated.put(candidate)
        }
        if (duplicate) return false

        updated.put(
            JSONObject()
                .put("id", UUID.randomUUID().toString())
                .put("sourceId", sourceId)
                .put("sourceName", sourceName.take(80))
                .put("detectedAt", detectedAt.coerceAtLeast(now))
                .put("fields", safeFields)
        )
        val trimmed = org.json.JSONArray()
        val start = (updated.length() - MAX_PENDING_IMPORTS).coerceAtLeast(0)
        for (index in start until updated.length()) trimmed.put(updated.getJSONObject(index))
        vault.put("pendingImports", trimmed)
        write(context, vault.toString())
        return true
    }

    private fun stripSensitiveCardValues(value: Any?): Boolean = when (value) {
        is JSONObject -> {
            var removed = false
            value.keys().asSequence().toList().forEach { key ->
                if (isProhibitedCardValueKey(key)) {
                    value.remove(key)
                    removed = true
                } else if (stripSensitiveCardValues(value.opt(key))) {
                    removed = true
                }
            }
            removed
        }
        is org.json.JSONArray -> {
            var removed = false
            for (index in 0 until value.length()) {
                if (stripSensitiveCardValues(value.opt(index))) removed = true
            }
            removed
        }
        else -> false
    }

    internal fun isProhibitedCardValueKey(key: String): Boolean {
        val normalized = buildString(key.length) {
            key.lowercase().forEach { character ->
                when (character) {
                    in '۰'..'۹' -> append(('0'.code + character.code - '۰'.code).toChar())
                    in '٠'..'٩' -> append(('0'.code + character.code - '٠'.code).toChar())
                    in 'a'..'z', in '0'..'9' -> append(character)
                }
            }
        }
        return normalized in prohibitedCardValueKeys
    }

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }
}
