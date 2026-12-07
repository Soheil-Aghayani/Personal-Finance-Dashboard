package ir.soheilaghayani.blunotifications

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.system.Os
import android.hardware.biometrics.BiometricManager
import android.hardware.fingerprint.FingerprintManager
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.MessageDigest
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal object CardVerificationCodeVault {
    private const val KEY_ALIAS = "personal-finance-card-codes-v1"
    private const val FILE_PREFIX = "card-cvv2-"
    private const val FILE_SUFFIX = ".bin"
    private const val TEMP_SUFFIX = ".tmp"
    private const val VERSION: Byte = 1
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val CLIP_LABEL_PREFIX = "CVV2 · موقت:"
    private const val CLIP_CLEAR_DELAY_MS = 30_000L

    internal class DecryptionOperation(
        val cipher: Cipher,
        private val encrypted: ByteArray
    ) : AutoCloseable {
        fun decrypt(): ByteArray = cipher.doFinal(encrypted)

        override fun close() {
            encrypted.fill(0)
        }
    }

    @Suppress("DEPRECATION")
    fun canAuthenticate(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val biometric = context.getSystemService(BiometricManager::class.java)
            return biometric?.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
                BiometricManager.BIOMETRIC_SUCCESS
        }
        val fingerprint = context.getSystemService(Context.FINGERPRINT_SERVICE) as? FingerprintManager
        return fingerprint?.isHardwareDetected == true && fingerprint.hasEnrolledFingerprints()
    }

    fun normalizeCode(value: String): String? {
        val digits = buildString(value.length) {
            value.forEach { character ->
                when (character) {
                    in '۰'..'۹' -> append(('0'.code + character.code - '۰'.code).toChar())
                    in '٠'..'٩' -> append(('0'.code + character.code - '٠'.code).toChar())
                    else -> append(character)
                }
            }
        }
        return digits.takeIf { it.matches(Regex("[0-9]{3,4}")) }
    }

    fun hasCode(context: Context, cardId: String): Boolean = cardFile(context, cardId).isFile

    @Synchronized
    fun prepareEncryption(cardId: String): Cipher {
        validateCardId(cardId)
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, key())
            val aad = associatedData(cardId)
            try {
                updateAAD(aad)
            } finally {
                aad.fill(0)
            }
        }
    }

    @Synchronized
    fun save(context: Context, cardId: String, cipher: Cipher, value: String) {
        validateCardId(cardId)
        val normalized = normalizeCode(value) ?: throw IllegalArgumentException("CVV2 must contain three or four digits")
        val plaintext = normalized.toByteArray(StandardCharsets.UTF_8)
        try {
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
                    val target = cardFile(context, cardId)
                    val temp = File(target.parentFile, target.name + TEMP_SUFFIX)
                    temp.parentFile?.mkdirs()
                    temp.writeBytes(output)
                    Os.rename(temp.absolutePath, target.absolutePath)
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
    fun prepareDecryption(context: Context, cardId: String): DecryptionOperation {
        validateCardId(cardId)
        val stored = cardFile(context, cardId).readBytes()
        try {
            require(stored.size in (1 + IV_BYTES + 19)..(1 + IV_BYTES + 20)) { "Stored CVV2 is incomplete" }
            require(stored[0] == VERSION) { "Stored CVV2 version is not supported" }
            val iv = stored.copyOfRange(1, 1 + IV_BYTES)
            val encrypted = stored.copyOfRange(1 + IV_BYTES, stored.size)
            try {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, iv))
                val aad = associatedData(cardId)
                try {
                    cipher.updateAAD(aad)
                } finally {
                    aad.fill(0)
                }
                return DecryptionOperation(cipher, encrypted)
            } catch (error: Throwable) {
                encrypted.fill(0)
                throw error
            } finally {
                iv.fill(0)
            }
        } finally {
            stored.fill(0)
        }
    }

    fun copyToClipboard(context: Context, operation: DecryptionOperation) {
        val plaintext = operation.decrypt()
        try {
            val code = String(plaintext, StandardCharsets.UTF_8)
            require(normalizeCode(code) == code) { "Stored CVV2 is invalid" }
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: throw IllegalStateException("Clipboard is unavailable")
            val clipLabel = CLIP_LABEL_PREFIX + UUID.randomUUID().toString()
            clipboard.setPrimaryClip(ClipData.newPlainText(clipLabel, code))
            Handler(Looper.getMainLooper()).postDelayed({
                val current = clipboard.primaryClip
                val currentLabel = current?.description?.label?.toString()
                if (currentLabel == clipLabel) {
                    clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
                }
            }, CLIP_CLEAR_DELAY_MS)
        } finally {
            plaintext.fill(0)
        }
    }

    @Synchronized
    fun delete(context: Context, cardId: String): Boolean {
        validateCardId(cardId)
        val target = cardFile(context, cardId)
        target.delete()
        if (target.exists()) return false
        val directory = context.noBackupFilesDir
        val otherCodesRemain = directory.listFiles()?.any { file ->
            file.name.startsWith(FILE_PREFIX) && file.name.endsWith(FILE_SUFFIX)
        } == true
        if (!otherCodesRemain) {
            val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (keyStore.containsAlias(KEY_ALIAS)) keyStore.deleteEntry(KEY_ALIAS)
        }
        return true
    }

    private fun cardFile(context: Context, cardId: String): File {
        validateCardId(cardId)
        val digest = MessageDigest.getInstance("SHA-256").digest(cardId.toByteArray(StandardCharsets.UTF_8))
        val hash = try {
            digest.joinToString("") { byte -> (byte.toInt() and 0xff).toString(16).padStart(2, '0') }
        } finally {
            digest.fill(0)
        }
        return File(context.noBackupFilesDir, "$FILE_PREFIX$hash$FILE_SUFFIX")
    }

    private fun associatedData(cardId: String): ByteArray =
        "ir.soheilaghayani.personalfinance.card-cvv2.v1:$cardId".toByteArray(StandardCharsets.UTF_8)

    private fun validateCardId(cardId: String) {
        require(cardId.length in 8..100 && cardId.all { it.isLetterOrDigit() || it == '-' || it == '.' }) {
            "Invalid card reference"
        }
    }

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val parameters = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            parameters.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        } else {
            @Suppress("DEPRECATION")
            parameters.setUserAuthenticationValidityDurationSeconds(-1)
        }
        generator.init(parameters.build())
        return generator.generateKey()
    }
}
