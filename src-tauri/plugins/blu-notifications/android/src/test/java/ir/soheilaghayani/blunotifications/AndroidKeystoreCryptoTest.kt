package ir.soheilaghayani.blunotifications

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.nio.charset.StandardCharsets
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class AndroidKeystoreCryptoTest {
    @Test
    fun encryptsAndAuthenticatesLocalStorePayloads() {
        val key = testKey()
        val aad = "notification queue v1".toByteArray(StandardCharsets.UTF_8)
        val plaintext = "financial notification preview".toByteArray(StandardCharsets.UTF_8)
        val encrypted = AndroidKeystoreCrypto.encrypt(key, aad, plaintext)

        assertFalse(String(encrypted, StandardCharsets.ISO_8859_1).contains(String(plaintext, StandardCharsets.UTF_8)))
        val decrypted = AndroidKeystoreCrypto.decrypt(key, aad, encrypted)
        assertArrayEquals(plaintext, decrypted)
    }

    @Test
    fun rejectsModifiedCiphertextAndDifferentStoreContext() {
        val key = testKey()
        val aad = "notification queue v1".toByteArray(StandardCharsets.UTF_8)
        val plaintext = "sensitive balance".toByteArray(StandardCharsets.UTF_8)
        val encrypted = AndroidKeystoreCrypto.encrypt(key, aad, plaintext)
        val modified = encrypted.copyOf().apply { this[lastIndex] = (this[lastIndex].toInt() xor 1).toByte() }

        assertFalse(runCatching { AndroidKeystoreCrypto.decrypt(key, aad, modified) }.isSuccess)
        assertFalse(runCatching {
            AndroidKeystoreCrypto.decrypt(key, "different store".toByteArray(StandardCharsets.UTF_8), encrypted)
        }.isSuccess)
    }

    private fun testKey(): SecretKey = KeyGenerator.getInstance("AES").apply { init(128) }.generateKey()
}
