package ir.soheilaghayani.blunotifications

/** Validates explicitly labeled, visible bank details before they enter the review queue. */
internal object BankDetailValueParser {
    private val maskMarker = Regex("[*•●…xX]")
    internal val labels = listOf(
        FieldLabel("accountHolder", Regex("(?:نام\\s*(?:دارنده|صاحب)\\s*حساب|صاحب\\s*حساب|account\\s*holder)")),
        FieldLabel("accountNumber", Regex("(?:شماره\\s*(?:حساب|سپرده)|account\\s*(?:number|no))")),
        FieldLabel("iban", Regex("(?:شماره\\s*شبا|\\biban\\b|international\\s*account)")),
        FieldLabel("cardHolder", Regex("(?:نام\\s*(?:دارنده|صاحب)\\s*کارت|صاحب\\s*کارت|card\\s*holder)")),
        FieldLabel("cardNumber", Regex("(?:شماره\\s*کارت|card\\s*(?:number|no))")),
        FieldLabel("expiry", Regex("(?:تاریخ\\s*(?:انقضا|اعتبار)|اعتبار\\s*تا|valid\\s*thru|expiry|expiration)"))
    )

    fun fieldKeyForLabel(label: String): String? {
        val normalized = normalizeText(label)
        return labels.firstOrNull { it.pattern.containsMatchIn(normalized) }?.key
    }

    fun normalize(key: String, raw: String): String? {
        if (raw.isBlank() || maskMarker.containsMatchIn(raw)) return null
        val normalizedDigits = normalizeDigits(raw)
        val number = normalizedDigits.filter(Char::isDigit)
        return when (key) {
            "iban" -> normalizedDigits
                .filter(Char::isLetterOrDigit)
                .uppercase()
                .takeIf { it.matches(Regex("IR[0-9]{24}")) && passesIbanChecksum(it) }
            "accountNumber" -> number.takeIf { it.length in 4..64 }
            "cardNumber" -> number.takeIf { it.length in 12..19 && passesLuhn(it) }
            "expiry" -> normalizeExpiry(normalizedDigits)
            "accountHolder", "cardHolder" -> raw
                .replace(Regex("[<>]"), "")
                .trim()
                .take(80)
                .takeIf { it.length >= 2 && it.any(Char::isLetter) }
            else -> null
        }
    }

    private fun normalizeExpiry(value: String): String? {
        // Preserve the displayed year: Iranian banking apps can show YY or YYYY.
        val digits = value.filter(Char::isDigit)
        if (digits.length !in setOf(4, 6)) return null
        val month = digits.take(2).toIntOrNull() ?: return null
        if (month !in 1..12) return null
        return "${digits.take(2)}/${digits.drop(2)}"
    }

    private fun passesLuhn(value: String): Boolean {
        var sum = 0
        var doubleDigit = false
        for (index in value.indices.reversed()) {
            var digit = value[index].digitToInt()
            if (doubleDigit) {
                digit *= 2
                if (digit > 9) digit -= 9
            }
            sum += digit
            doubleDigit = !doubleDigit
        }
        return sum % 10 == 0
    }

    private fun passesIbanChecksum(value: String): Boolean {
        val rearranged = value.drop(4) + value.take(4)
        var remainder = 0
        rearranged.forEach { character ->
            val expanded = if (character.isLetter()) (character.code - 'A'.code + 10).toString() else character.toString()
            expanded.forEach { digit ->
                remainder = (remainder * 10 + digit.digitToInt()) % 97
            }
        }
        return remainder == 1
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

    internal data class FieldLabel(val key: String, val pattern: Regex)
}
