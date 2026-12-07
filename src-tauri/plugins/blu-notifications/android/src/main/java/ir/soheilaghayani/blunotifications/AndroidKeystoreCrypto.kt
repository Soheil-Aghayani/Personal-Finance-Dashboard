package ir.soheilaghayani.blunotifications

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** AES-GCM envelopes backed by a distinct Android Keystore key per local data store. */
internal object AndroidKeystoreCrypto {
    private const val VERSION: Byte = 1
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    internal const val ENVELOPE_OVERHEAD_BYTES = 1 + IV_BYTES + TAG_BITS / 8

    fun encrypt(keyAlias: String, associatedData: ByteArray, plaintext: ByteArray): ByteArray =
        encrypt(key(keyAlias), associatedData, plaintext)

    fun decrypt(keyAlias: String, associatedData: ByteArray, envelope: ByteArray): ByteArray =
        decrypt(key(keyAlias), associatedData, envelope)

    internal fun encrypt(key: SecretKey, associatedData: ByteArray, plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(associatedData)
        val encrypted = cipher.doFinal(plaintext)
        val iv = cipher.iv
        try {
            require(iv.size == IV_BYTES) { "Android Keystore returned an unexpected IV size" }
            return ByteBuffer.allocate(1 + iv.size + encrypted.size)
                .put(VERSION)
                .put(iv)
                .put(encrypted)
                .array()
        } finally {
            encrypted.fill(0)
            iv.fill(0)
        }
    }

    internal fun decrypt(key: SecretKey, associatedData: ByteArray, envelope: ByteArray): ByteArray {
        require(envelope.size > ENVELOPE_OVERHEAD_BYTES) { "Encrypted data is incomplete" }
        require(envelope[0] == VERSION) { "Encrypted data version is not supported" }

        val iv = envelope.copyOfRange(1, 1 + IV_BYTES)
        val encrypted = envelope.copyOfRange(1 + IV_BYTES, envelope.size)
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            cipher.updateAAD(associatedData)
            return cipher.doFinal(encrypted)
        } finally {
            iv.fill(0)
            encrypted.fill(0)
        }
    }

    @Synchronized
    private fun key(alias: String): SecretKey {
        require(alias.isNotBlank()) { "An Android Keystore alias is required" }
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = keyStore.getKey(alias, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                alias,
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
