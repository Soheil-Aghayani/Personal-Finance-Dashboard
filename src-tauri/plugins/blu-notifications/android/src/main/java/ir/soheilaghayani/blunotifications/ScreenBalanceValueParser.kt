package ir.soheilaghayani.blunotifications

/** Parses a labeled balance from visible bank text without mistaking account details for balances. */
internal object ScreenBalanceValueParser {
    private const val MAX_AMOUNT_DIGITS = 14
    private val amountPattern = Regex("(?<![\\p{L}\\p{N}])\\d[\\d,٬،. ]{0,24}")

    fun parse(label: String, isCredit: Boolean): ScreenBalanceValue? = parse(label, "", isCredit)

    fun parse(label: String, adjacentValue: String, isCredit: Boolean): ScreenBalanceValue? {
        if (!BalanceLabelClassifier.matches(isCredit, label) || BalanceLabelClassifier.isSensitive(label)) return null
        val combined = "$label $adjacentValue"
        if (BalanceLabelClassifier.isSensitive(combined)) return null

        val candidates = amountPattern.findAll(normalizeDigits(combined))
            .map { it.value.filter(Char::isDigit) }
            .filter { it.isNotEmpty() && it.length <= MAX_AMOUNT_DIGITS }
            .distinct()
            .toList()
        val amount = candidates.singleOrNull() ?: return null
        val normalized = normalizeText(combined)
        val unit = when {
            normalized.contains("ریال") || normalized.contains("rial") -> "rial"
            normalized.contains("تومان") || normalized.contains("تومن") || normalized.contains("toman") -> "toman"
            else -> "unknown"
        }
        return ScreenBalanceValue(amount, unit)
    }

    private fun normalizeText(value: String): String = value
        .replace('\u200c', ' ')
        .replace('\u200f', ' ')
        .replace('ك', 'ک')
        .replace('ي', 'ی')
        .lowercase()

    private fun normalizeDigits(value: String): String = buildString(value.length) {
        value.forEach { character ->
            when (character) {
                in '۰'..'۹' -> append(('0'.code + character.code - '۰'.code).toChar())
                in '٠'..'٩' -> append(('0'.code + character.code - '٠'.code).toChar())
                else -> append(character)
            }
        }
    }
}

internal data class ScreenBalanceValue(val amount: String, val unit: String)
