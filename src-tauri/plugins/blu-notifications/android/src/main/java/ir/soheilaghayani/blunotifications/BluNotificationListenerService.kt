package ir.soheilaghayani.blunotifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import org.json.JSONObject
import java.security.MessageDigest

class BluNotificationListenerService : NotificationListenerService() {
    override fun onListenerConnected() {
        super.onListenerConnected()
        runCatching {
            activeNotifications?.sortedBy { it.postTime }?.forEach(::processNotification)
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        processNotification(sbn)
    }

    private fun processNotification(sbn: StatusBarNotification) {
        val mappings = BankAppMappingStore.forPackageMappings(this, sbn.packageName)
        val extras = sbn.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = listOf(
            extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
            extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()
        ).filterNotNull().map(String::trim).filter(String::isNotEmpty).distinct().joinToString(" · ")
        val content = "$title $text".trim()
        if (content.isBlank() || FinancialNotificationClassifier.containsOneTimeCode(content)) return
        val smsSource = if (BankSmsNotificationPreferences.isEnabled(this)) {
            BankSmsNotificationClassifier.classify(
                sbn.packageName,
                title,
                text,
                Telephony.Sms.getDefaultSmsPackage(this)
            )
        } else {
            null
        }
        val source = SOURCES[sbn.packageName]
            ?: smsSource?.let { Source(it.profileId, it.name, userMapped = true) }
            ?: when {
                mappings.isEmpty() -> return
                mappings.size == 1 -> mappings.single().let {
                    Source(it.profileId, it.profileName, userMapped = true, isCredit = it.isCredit)
                }
                mappings.map(BankAppMapping::isCredit).distinct().size != 1 -> return
                else -> Source("unassigned", mappings.first().appName, userMapped = true, isCredit = mappings.first().isCredit)
            }
        val financialNotice = if (source.userMapped) {
            FinancialNotificationClassifier.isFinancialNotice(content)
        } else {
            looksFinancial(source, content)
        }
        if (!financialNotice) return

        val id = fingerprint(sbn.key + ":" + sbn.postTime)
        val added = runCatching {
            BluNotificationStore.add(this, JSONObject().apply {
                put("id", id)
                put("sourceId", source.id)
                put("sourceName", source.name)
                put("sourcePackage", sbn.packageName)
                put("sourceType", if (smsSource != null) "sms" else "app")
                put("title", title.ifBlank { "اعلان مالی" })
                put("text", if (smsSource != null) BankSmsNotificationClassifier.sanitize(text) else text)
                put("postedAt", sbn.postTime)
            })
        }.getOrElse { error ->
            Log.e(TAG, "Could not securely store a financial notification", error)
            false
        }
        if (added && isExpenseNotification(source, content)) {
            runCatching { postExpenseReminder(id) }
        }
    }

    private fun isExpenseNotification(source: Source, value: String): Boolean {
        if (source.isCredit || source.id in CREDIT_SOURCE_IDS || source.id == "torobpay") return false
        val normalized = value
            .replace("\u200c", "")
            .replace("\u200f", "")
            .replace("ك", "ک")
            .replace("ي", "ی")
            .lowercase()
        val reportsExpense = EXPENSE_TERMS.any(normalized::contains)
        val reportsIncome = INCOME_TERMS.any(normalized::contains)
        return reportsExpense && !reportsIncome
    }

    private fun postExpenseReminder(id: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val notifications = NotificationManagerCompat.from(this)
        if (!notifications.areNotificationsEnabled()) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(EXPENSE_CHANNEL_ID) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(
                        EXPENSE_CHANNEL_ID,
                        "یادآوری خرج",
                        NotificationManager.IMPORTANCE_HIGH
                    ).apply {
                        description = "یادآوری بعد از اعلان خرید یا برداشت بانکی"
                        enableVibration(true)
                    }
                )
            }
        }

        val intent = packageManager.getLaunchIntentForPackage(packageName)
        val pendingIntent = intent?.let {
            PendingIntent.getActivity(
                this,
                id.hashCode(),
                it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
        val followUpActions = ExpenseFollowUpActions.choices.mapNotNull { choice ->
            val actionIntent = packageManager.getLaunchIntentForPackage(packageName) ?: return@mapNotNull null
            actionIntent.addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)
            actionIntent.putExtra(ExpenseFollowUpActions.EXTRA_NOTIFICATION_ID, id)
            actionIntent.putExtra(ExpenseFollowUpActions.EXTRA_CHOICE, choice.value)
            val actionPendingIntent = PendingIntent.getActivity(
                this,
                id.hashCode() xor choice.value.hashCode(),
                actionIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            NotificationCompat.Action.Builder(
                R.drawable.ic_notification_wallet,
                choice.label,
                actionPendingIntent
            ).build()
        }
        val message = "برای چی داری کارت می‌کشی؟ قراره پولش رو پس بدی یا نه؟ جواب بده!"
        val reminder = NotificationCompat.Builder(this, EXPENSE_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_wallet)
            .setContentTitle("اوی بیشعور!")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .apply { if (pendingIntent != null) setContentIntent(pendingIntent) }
            .also { builder -> followUpActions.forEach(builder::addAction) }
            .build()
        notifications.notify(id.hashCode(), reminder)
    }

    private fun looksFinancial(source: Source, value: String): Boolean {
        val terms = when {
            source.id == "torobpay" -> TOROB_CREDIT_TERMS
            source.isCredit || source.id in CREDIT_SOURCE_IDS -> CREDIT_TERMS
            else -> TRANSACTION_TERMS
        }
        return terms.any { value.contains(it, ignoreCase = true) }
    }

    private fun fingerprint(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8))
        .take(16)
        .joinToString("") { byte -> "%02x".format(byte) }

    companion object {
        private data class Source(
            val id: String,
            val name: String,
            val userMapped: Boolean = false,
            val isCredit: Boolean = false
        )
        private val SOURCES = mapOf(
            "com.samanpr.blu" to Source("blu", "بلو بانک"),
            "com.parsmobapp" to Source("parsian", "پارسیان"),
            "com.farazpardazan.enbank" to Source("eghtesad", "اقتصادنوین"),
            "ir.bmi.bam.nativeweb" to Source("melli", "بانک ملی"),
            "mob.banking.android.resalat" to Source("resalat", "بانک قرض‌الحسنه رسالت"),
            "ir.torob" to Source("torobpay", "ترب‌پی"),
            "com.digikala" to Source("digikala", "اعتبار دیجی‌کالا"),
            "cab.snapp.passenger" to Source("snappay", "اسنپ‌پی (داخل اسنپ)")
        )
        private val CREDIT_SOURCE_IDS = setOf("digikala", "snappay")
        private const val EXPENSE_CHANNEL_ID = "expense-reminders"
        private const val TAG = "BluNotificationListener"
        private val EXPENSE_TERMS = listOf("برداشت", "خرید", "پرداخت", "withdrawal", "purchase", "payment", "debit")
        private val INCOME_TERMS = listOf("واریز", "دریافت", "برگشت وجه", "بازگشت وجه", "refund", "deposit", "credit")
        private val TRANSACTION_TERMS = listOf(
            "واریز", "برداشت", "خرید", "پرداخت", "انتقال", "تراکنش", "قبض", "تسویه", "بازگشت وجه", "مانده", "موجودی",
            "deposit", "withdrawal", "purchase", "payment", "transfer", "transaction", "refund"
        )
        private val CREDIT_TERMS = listOf("قسط", "سررسید", "اعتبار", "بازپرداخت", "installment", "payment due")
        private val TOROB_CREDIT_TERMS = listOf("ترب‌پی", "ترب پی", "اعتبار باقی‌مانده", "اعتبار باقیمانده", "مانده اعتبار", "موجودی اعتبار", "اعتبار قابل استفاده", "available credit", "remaining credit", "credit balance")
    }
}
