package ir.soheilaghayani.blunotifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BankDetailValueParserTest {
    @Test
    fun parsesCompletePersianAndLatinIbans() {
        val iban = "IR820540102680020817909002"
        assertEquals(iban, BankDetailValueParser.normalize("iban", iban))
        assertEquals(iban, BankDetailValueParser.normalize("iban", "IR ۸۲۰۵۴۰۱۰۲۶۸۰۰۲۰۸۱۷۹۰۹۰۰۲"))
        assertNull(BankDetailValueParser.normalize("iban", "IR830540102680020817909002"))
        assertNull(BankDetailValueParser.normalize("iban", "IR82054010268002081790900"))
        assertNull(BankDetailValueParser.normalize("iban", "IR8205401026800208179090020"))
        assertNull(BankDetailValueParser.normalize("iban", "IR**********************02"))
    }

    @Test
    fun rejectsMaskedAccountNumbersSoOnlyCompleteValuesAreImported() {
        assertEquals("123456789012", BankDetailValueParser.normalize("accountNumber", "۱۲۳۴۵۶۷۸۹۰۱۲"))
        assertNull(BankDetailValueParser.normalize("accountNumber", "****9012"))
        assertNull(BankDetailValueParser.normalize("accountNumber", "XXXX9012"))
    }

    @Test
    fun acceptsOnlyCompleteUnmaskedLuhnCardNumbers() {
        assertEquals("4111111111111111", BankDetailValueParser.normalize("cardNumber", "۴۱۱۱ ۱۱۱۱ ۱۱۱۱ ۱۱۱۱"))
        assertNull(BankDetailValueParser.normalize("cardNumber", "4111111111111112"))
        assertNull(BankDetailValueParser.normalize("cardNumber", "411111111111111*"))
        assertNull(BankDetailValueParser.normalize("cardNumber", "4111111111111XXXX"))
        assertNull(BankDetailValueParser.normalize("cardNumber", "411111111111"))
    }

    @Test
    fun acceptsMonthAndDisplayedYearAndRejectsInvalidExpiry() {
        assertEquals("09/28", BankDetailValueParser.normalize("expiry", "۰۹/۲۸"))
        assertEquals("09/1405", BankDetailValueParser.normalize("expiry", "۰۹/۱۴۰۵"))
        assertNull(BankDetailValueParser.normalize("expiry", "13/28"))
        assertNull(BankDetailValueParser.normalize("expiry", "09/202"))
        assertNull(BankDetailValueParser.normalize("expiry", "09/28*"))
    }

    @Test
    fun neverCapturesCardVerificationCodes() {
        assertNull(BankDetailValueParser.fieldKeyForLabel("CVV2"))
        assertNull(BankDetailValueParser.fieldKeyForLabel("CVC"))
        assertNull(BankDetailValueParser.fieldKeyForLabel("Security code"))
        assertNull(BankDetailValueParser.fieldKeyForLabel("One-time code"))
        assertNull(BankDetailValueParser.normalize("cvv2", "۱۲۳"))
    }
}
