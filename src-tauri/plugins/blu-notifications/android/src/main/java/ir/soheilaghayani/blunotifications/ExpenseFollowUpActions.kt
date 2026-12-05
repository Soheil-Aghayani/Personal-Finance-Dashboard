package ir.soheilaghayani.blunotifications

internal data class ExpenseFollowUpChoice(val value: String, val label: String)

internal object ExpenseFollowUpActions {
    const val EXTRA_NOTIFICATION_ID = "ir.soheilaghayani.personalfinance.EXPENSE_FOLLOW_UP_ID"
    const val EXTRA_CHOICE = "ir.soheilaghayani.personalfinance.EXPENSE_FOLLOW_UP_CHOICE"

    val choices = listOf(
        ExpenseFollowUpChoice("no", "خرج قطعی"),
        ExpenseFollowUpChoice("refund", "منتظر برگشت"),
        ExpenseFollowUpChoice("debt", "تسویه بدهی")
    )

    fun choiceFor(value: String): ExpenseFollowUpChoice? = choices.firstOrNull { it.value == value }
}
