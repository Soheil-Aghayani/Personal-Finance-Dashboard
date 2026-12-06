package ir.soheilaghayani.blunotifications

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecureBankVaultKeyTest {
    @Test
    fun recognizesSensitiveCardValueKeysWithLocalizedDigitsAndAliases() {
        assertTrue(SecureBankVault.isProhibitedCardValueKey("CVV2"))
        assertTrue(SecureBankVault.isProhibitedCardValueKey("cvv۲"))
        assertTrue(SecureBankVault.isProhibitedCardValueKey("cvc_2"))
        assertTrue(SecureBankVault.isProhibitedCardValueKey("cardVerificationValue"))
        assertTrue(SecureBankVault.isProhibitedCardValueKey("security-code"))
        assertFalse(SecureBankVault.isProhibitedCardValueKey("cardNumber"))
    }
}
