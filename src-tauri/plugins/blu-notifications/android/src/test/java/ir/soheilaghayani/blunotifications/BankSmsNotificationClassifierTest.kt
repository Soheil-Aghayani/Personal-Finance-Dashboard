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
    fun doesNotAssignPromotionsThatMentionAParsianCoinAsBankTransactions() {
        val source = BankSmsNotificationClassifier.classify(
            "com.samsung.android.messaging",
            "Ewano",
            "اعتبار اونو رو فعال کردی؛ حالا وقت خرید طلاست! امروز سکه پارسیان بخر و در ۴ قسط بده"
        )

        assertNull(source)
    }

    @Test
    fun rejectsCarrierPackagePromotionsWithPercentAndPaymentWords() {
        val source = BankSmsNotificationClassifier.classify(
            "com.samsung.android.messaging",
            "MCI Package",
            "تا ۸۰ درصد تخفیف در هزینه مکالمه! بسته‌های مکالمه را با هزینه کمتر پرداخت کن"
        )

        assertNull(source)
    }

    @Test
    fun recognizesKnownBankSenderAndRedactsLinksPhonesAndReferenceCodes() {
        val source = BankSmsNotificationClassifier.classify(
            "com.samsung.android.messaging",
            "PARSIANBANK",
            "خرید اسنپ‌پی مبلغ ۶٬۷۳۰٬۰۰۰ Code:64276870 https://example.com 09123456789"
        )

        assertEquals("parsian", source?.profileId)
        val sanitized = BankSmsNotificationClassifier.sanitize(
            "Code:64276870 https://example.com 09123456789"
        )
        assertFalse(sanitized.contains("64276870"))
        assertFalse(sanitized.contains("example.com"))
        assertFalse(sanitized.contains("09123456789"))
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
