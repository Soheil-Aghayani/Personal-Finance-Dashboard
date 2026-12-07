package ir.soheilaghayani.blunotifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CardVerificationCodeVaultTest {
    @Test
    fun normalizesPersianAndArabicIndicDigits() {
        assertEquals("123", CardVerificationCodeVault.normalizeCode("۱۲۳"))
        assertEquals("4567", CardVerificationCodeVault.normalizeCode("٤٥٦٧"))
    }

    @Test
    fun rejectsInvalidLengthsAndNonDigits() {
        assertNull(CardVerificationCodeVault.normalizeCode("12"))
        assertNull(CardVerificationCodeVault.normalizeCode("12345"))
        assertNull(CardVerificationCodeVault.normalizeCode("12A"))
    }
}
