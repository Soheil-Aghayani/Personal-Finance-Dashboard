package ir.soheilaghayani.blunotifications

/** Limits notifications from user-mapped apps to amount-bearing financial messages. */
internal object FinancialNotificationClassifier {
    private val amount = Regex("(?<![\\p{L}\\p{N}])\\d[\\d,٬،. ]{0,24}(?![\\p{L}\\p{N}])")
    private val transactionTerms = listOf(
        "واریز", "دریافت", "برداشت", "خرید", "پرداخت", "انتقال", "تراکنش", "قبض", "تسویه",
        "بازگشت وجه", "برگشت وجه", "deposit", "withdrawal", "purchase", "payment", "transfer", "transaction", "refund", "bill"
    )
    private val balanceTerms = listOf("مانده", "موجودی", "اعتبار باقی", "اعتبار قابل", "available balance", "available credit", "remaining credit")
    private val oneTimeCodeTerms = listOf(
        "رمز پویا", "رمزیکبارمصرف", "رمز یکبارمصرف", "رمز یکبار مصرف", "کد تأیید", "کد تایید", "otp", "one time code", "verification code"
    )
    private val sensitiveAuthenticationData = Regex("(?:رمز|cvv|cvc|password|one.?time|otp|verification\\s*code|security\\s*code)")

    fun isFinancialNotice(value: String): Boolean {
        val normalized = normalize(value)
        if (normalized.isBlank() || containsOneTimeCode(normalized) || sensitiveAuthenticationData.containsMatchIn(normalized)) return false
        if (!amount.containsMatchIn(normalized)) return false
        return (transactionTerms + balanceTerms).any(normalized::contains)
    }

    fun containsOneTimeCode(value: String): Boolean {
        val normalized = normalize(value)
        return oneTimeCodeTerms.any(normalized::contains)
    }

    private fun normalize(value: String): String = buildString(value.length) {
        value.forEach { character ->
            when (character) {
                '\u200c', '\u200f', '\u200e' -> Unit
                'ك' -> append('ک')
                'ي', 'ى' -> append('ی')
                in '۰'..'۹' -> append(('0'.code + character.code - '۰'.code).toChar())
                in '٠'..'٩' -> append(('0'.code + character.code - '٠'.code).toChar())
                else -> append(character)
            }
        }
    }.lowercase()
}
