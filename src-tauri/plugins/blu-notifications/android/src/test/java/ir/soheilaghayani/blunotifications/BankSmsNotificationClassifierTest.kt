package ir.soheilaghayani.blunotifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class BankSmsNotificationClassifierTest {
    @Test
    fun recognizesNamedBankAndPersianAmount() {
        val source = BankSmsNotificationClassifier.classify(
            "com.google.android.apps.messaging",
            "بانک ملی",
            "برداشت: ۲٬۷۰۰٬۰۰۰ ریال · مانده: ۱۶٬۷۸۶٬۹۴۰ ریال"
        )

        assertEquals("melli", source?.profileId)
    }

    @Test
    fun keepsUnknownFinancialSenderUnassigned() {
        val source = BankSmsNotificationClassifier.classify(
            "com.samsung.android.messaging",
            "30001234",
            "خرید ۱٬۲۵۰٬۰۰۰ ریال · مانده ۴٬۸۰۰٬۰۰۰ ریال"
        )

        assertEquals("unassigned", source?.profileId)
        assertEquals("30001234", source?.name)
    }

    @Test
    fun acceptsTheUsersDefaultSmsAppWithoutReadingItsInbox() {
        val source = BankSmsNotificationClassifier.classify(
            "com.example.custommessages",
            "30001234",
            "خرید ۱٬۲۵۰٬۰۰۰ ریال · مانده ۴٬۸۰۰٬۰۰۰ ریال",
            defaultSmsPackageName = "com.example.custommessages"
        )

        assertEquals("unassigned", source?.profileId)
        assertEquals("30001234", source?.name)
    }

    @Test
    fun rejectsOneTimeCodesAndOrdinaryMessages() {
        assertNull(
            BankSmsNotificationClassifier.classify(
                "com.google.android.apps.messaging",
                "بانک ملی",
                "رمز پویا برای خرید ۲٬۰۰۰٬۰۰۰ ریال: ۱۲۳۴۵۶"
            )
        )
        assertNull(
            BankSmsNotificationClassifier.classify(
                "com.google.android.apps.messaging",
                "دوست",
                "امروز ساعت ۵ می‌بینمت"
            )
        )
    }

    @Test
    fun rejectsUnsupportedPackagesAndRemovesFullCardAndIban() {
        assertNull(
            BankSmsNotificationClassifier.classify(
                "com.example.messaging",
                "بانک ملی",
                "برداشت ۱٬۰۰۰٬۰۰۰ ریال"
            )
        )
        assertNull(
            BankSmsNotificationClassifier.classify(
                "com.google.android.apps.messaging",
                "بانک ملی",
                "خرید کارت ۶۰۳۷۹۹۱۲۳۴۵۶۷۸۹۰"
            )
        )

        val sanitized = BankSmsNotificationClassifier.sanitize(
            "خرید ۱٬۰۰۰٬۰۰۰ ریال کارت 6037991234567890 IR820540102680020817909002"
        )
        assertFalse(sanitized.contains("6037991234567890"))
        assertFalse(sanitized.contains("IR820540102680020817909002"))
    }
}
