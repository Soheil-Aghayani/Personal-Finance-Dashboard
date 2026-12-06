package ir.soheilaghayani.blunotifications

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FinancialNotificationClassifierTest {
    @Test
    fun acceptsAmountBearingFinancialNoticesWithPersianDigits() {
        assertTrue(FinancialNotificationClassifier.isFinancialNotice("برداشت ۱٬۲۰۰٬۰۰۰ ریال انجام شد"))
        assertTrue(FinancialNotificationClassifier.isFinancialNotice("واریز: ۳۰۰۰۰۰ تومان"))
        assertTrue(FinancialNotificationClassifier.isFinancialNotice("موجودی حساب ۱۲٬۰۰۰ تومان"))
    }

    @Test
    fun rejectsNonfinancialAndUnamountedNotifications() {
        assertFalse(FinancialNotificationClassifier.isFinancialNotice("خرید اینترنتی تکمیل شد"))
        assertFalse(FinancialNotificationClassifier.isFinancialNotice("قیمت بلیت ۲٬۰۰۰٬۰۰۰ تومان"))
        assertFalse(FinancialNotificationClassifier.isFinancialNotice("تراکنش با موفقیت انجام شد"))
    }

    @Test
    fun excludesOneTimeCodesEvenWhenTheyMentionAAmountAndTransaction() {
        assertTrue(FinancialNotificationClassifier.containsOneTimeCode("رمز پویا ۱۲۳۴۵۶ برای خرید ۱٬۰۰۰ تومان"))
        assertFalse(FinancialNotificationClassifier.isFinancialNotice("رمز پویا ۱۲۳۴۵۶ برای خرید ۱٬۰۰۰ تومان"))
        assertTrue(FinancialNotificationClassifier.containsOneTimeCode("Verification code 123456"))
    }
}
