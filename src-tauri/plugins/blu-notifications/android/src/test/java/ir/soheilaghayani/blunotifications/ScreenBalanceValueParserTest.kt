package ir.soheilaghayani.blunotifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScreenBalanceValueParserTest {
    @Test
    fun parsesEghtesadNovinDashboardRialBalance() {
        assertEquals(
            ScreenBalanceValue("16592150", "rial"),
            ScreenBalanceValueParser.parse("موجودی  : 16,592,150 ریال", isCredit = false)
        )
    }

    @Test
    fun combinesBalanceLabelWithAdjacentValue() {
        assertEquals(
            ScreenBalanceValue("16592150", "rial"),
            ScreenBalanceValueParser.parse("موجودی", "16,592,150 ریال", isCredit = false)
        )
    }

    @Test
    fun doesNotTreatAccountNumberAsBalance() {
        assertNull(ScreenBalanceValueParser.parse("شماره حساب", "16,592,150 ریال", isCredit = false))
    }
}
