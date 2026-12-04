package ir.soheilaghayani.blunotifications

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BalanceLabelClassifierTest {
    @Test
    fun bankBalancesMatchBankBalanceLabels() {
        assertTrue(BalanceLabelClassifier.matches(false, "موجودی حساب: ۱۲۳۴۵"))
        assertTrue(BalanceLabelClassifier.matches(false, "Available balance 123"))
    }

    @Test
    fun creditAppsRequireAnAvailableCreditLabel() {
        assertTrue(BalanceLabelClassifier.matches(true, "اعتبار باقی‌مانده: ۱۰۰٬۰۰۰"))
        assertTrue(BalanceLabelClassifier.matches(true, "موجودی اعتبار ۱۰۰٬۰۰۰ تومان"))
        assertTrue(BalanceLabelClassifier.matches(true, "Available credit 100000"))
        assertFalse(BalanceLabelClassifier.matches(true, "Balance due 100000"))
        assertFalse(BalanceLabelClassifier.matches(true, "مبلغ قابل پرداخت ۱۰۰٬۰۰۰"))
        assertFalse(BalanceLabelClassifier.matches(true, "مانده پرداخت ۱۰۰٬۰۰۰"))
    }

    @Test
    fun sensitiveLabelsAreRejected() {
        assertTrue(BalanceLabelClassifier.isSensitive("شماره حساب: 1234"))
        assertTrue(BalanceLabelClassifier.isSensitive("رمز پویا: 123456"))
        assertFalse(BalanceLabelClassifier.isSensitive("اعتبار باقی مانده: 1000"))
    }
}
