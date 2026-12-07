package ir.soheilaghayani.blunotifications

internal data class BankSmsNotificationSource(
    val profileId: String,
    val name: String
)

/** Filters SMS-app notification previews before any message text is retained. */
internal object BankSmsNotificationClassifier {
    private val supportedPackages = setOf(
        "com.google.android.apps.messaging",
        "com.samsung.android.messaging",
        "org.fossify.messages",
        "com.android.messaging"
    )

    private data class BankMarker(val profileId: String, val name: String, val markers: List<String>)

    private val banks = listOf(
        BankMarker("eghtesad", "اقتصادنوین", listOf("اقتصادنوین", "اقتصاد نوین", "eghtesad novin", "enbank")),
        BankMarker("parsian", "بانک پارسیان", listOf("پارسیان", "parsian")),
        BankMarker("blu", "بلو بانک", listOf("بلو بانک", "بلوبانک", "blu bank", "blu")),
        BankMarker("melli", "بانک ملی", listOf("بانک ملی", "بانک ملي", "بانک ملّی", "bank melli", "melli")),
        BankMarker("resalat", "بانک رسالت", listOf("بانک رسالت", "قرض الحسنه رسالت", "قرض‌الحسنه رسالت", "resalat")),
        BankMarker("ayandeh", "بانک آینده", listOf("بانک آینده", "بانک آينده", "ayandeh"))
    )

    private val cardNumber = Regex("(?<![0-9])(?:[0-9][\\s-]?){15,18}[0-9](?![0-9])")
    private val iban = Regex("(?i)(?<![A-Z0-9])I\\s*R(?:[\\s-]*[0-9]){24}(?![A-Z0-9])")
    private val url = Regex("(?i)(?:https?://|www\\.)\\S+")
    private val mobileNumber = Regex("(?<![0-9])(?:\\+?98|0098|0)?9[0-9]{9}(?![0-9])")
    private val referenceCode = Regex("(?i)(?:code|کد|شماره\\s*پیگیری)\\s*[:：]?\\s*[0-9]{4,16}")
    private val moneyUnits = Regex("(?i)(?:ریال|تومان|تومن|rial|toman)")
    private val balanceTerms = listOf("مانده", "موجودی", "اعتبار باقی", "اعتبار قابل", "available balance", "remaining credit")

    fun supportsPackage(packageName: String, defaultSmsPackageName: String? = null): Boolean =
        packageName in supportedPackages || packageName == defaultSmsPackageName

    fun classify(
        packageName: String,
        title: String,
        text: String,
        defaultSmsPackageName: String? = null
    ): BankSmsNotificationSource? {
        if (!supportsPackage(packageName, defaultSmsPackageName)) return null
        val sanitizedText = sanitize(text)
        val content = "$title $sanitizedText".trim()
        if (!FinancialNotificationClassifier.isFinancialNotice(content)) return null

        val normalizedTitle = normalize(title)
        // Message bodies may mention a bank or a brand without coming from that bank.
        val bank = banks.firstOrNull { candidate -> candidate.markers.any { normalize(it) in normalizedTitle } }
        val normalizedContent = normalize(content)
        val hasMoneyContext = moneyUnits.containsMatchIn(normalizedContent)
            || balanceTerms.any { normalizedContent.contains(it) }
        if (bank == null && !hasMoneyContext) return null

        return bank?.let { BankSmsNotificationSource(it.profileId, it.name) }
            ?: BankSmsNotificationSource("unassigned", title.trim().take(80).ifBlank { "پیامک بانکی" })
    }

    fun sanitize(text: String): String = normalizeDigits(text)
        .replace(iban, "[شماره شبا حذف شد]")
        .replace(cardNumber, "[شماره کارت حذف شد]")
        .replace(url, "[پیوند حذف شد]")
        .replace(mobileNumber, "[شماره تماس حذف شد]")
        .replace(referenceCode, "[کد پیگیری حذف شد]")
        .take(1200)

    private fun normalize(value: String): String = normalizeDigits(value)
        .replace("\u200c", "")
        .replace("\u200f", "")
        .replace("\u200e", "")
        .replace("ك", "ک")
        .replace("ي", "ی")
        .replace("ى", "ی")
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
