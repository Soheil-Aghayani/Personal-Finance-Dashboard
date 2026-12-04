package ir.soheilaghayani.blunotifications

/** Keeps available-credit readings distinct from payment amounts due. */
internal object BalanceLabelClassifier {
    private val bankBalance = Regex("(?:مانده|موجودی|available\\s+balance|current\\s+balance|balance)")
    private val creditBalance = Regex("(?:اعتبار\\s*(?:باقی\\s*مانده|باقیمانده|قابل\\s*استفاده)|مانده\\s*اعتبار|موجودی\\s*اعتبار|available\\s+credit|remaining\\s+credit|credit\\s+balance)")
    private val sensitive = Regex("(?:رمز|کد\\s*(?:پویا|تایید|تأیید)|شماره\\s*(?:کارت|حساب|شبا)|cvv|password|one.?time|otp)")

    fun matches(isCreditSource: Boolean, label: String): Boolean {
        val normalized = normalizeText(label)
        val pattern = if (isCreditSource) creditBalance else bankBalance
        return pattern.containsMatchIn(normalized)
    }

    fun isSensitive(label: String): Boolean = sensitive.containsMatchIn(normalizeText(label))

    private fun normalizeText(value: String): String = value
        .replace('\u200c', ' ')
        .replace('\u200f', ' ')
        .replace('ك', 'ک')
        .replace('ي', 'ی')
        .lowercase()
}
