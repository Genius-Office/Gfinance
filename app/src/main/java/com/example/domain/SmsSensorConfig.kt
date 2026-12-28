package com.example.domain

data class SmsSensorConfig(
    val isEnabled: Boolean = true,
    val directAutoAdd: Boolean = true, // Directly add to ledger vs pending notification
    val filterBySenders: Boolean = true, // Whether to filter by allowed senders or parse all SMS
    val allowedSenders: List<String> = defaultPresetSenders,
    val filterByKeywords: Boolean = true,
    val incomeKeywords: List<String> = defaultIncomeKeywords,
    val expenseKeywords: List<String> = defaultExpenseKeywords,
    val customRequiredKeywords: List<String> = emptyList(), // Optional words that MUST be in the SMS
    val defaultAccountId: Long = 0L,
    val defaultAccountName: String = "Auto Detect / Default",
    val autoMatchSenderToAccount: Boolean = true, // If true, matches e.g. "M-PESA" to an account named M-Pesa
    val minAmountThreshold: Double = 0.0,
    val notifyOnDetection: Boolean = true
) {
    companion object {
        val defaultPresetSenders = listOf(
            "MPESA", "M-PESA", "TIGOPESA", "AIRTELMONEY", "HALOPESA",
            "CRDB", "NMB", "EQUITY", "KCB", "STANBIC", "ABSA", "NBC",
            "CHASE", "BANK", "CITI", "BARCLAYS", "WELLSFARGO",
            "APPLE", "PAYPAL", "STRIPE", "VENMO", "CASHAPP"
        )

        val defaultIncomeKeywords = listOf(
            "received", "credited", "deposit", "salary", "refund",
            "paid by", "transferred from", "cashback", "ingizo", "umepokea"
        )

        val defaultExpenseKeywords = listOf(
            "sent to", "sent", "paid to", "paid", "debited", "withdrawn",
            "purchase", "transferred to", "spent", "bought", "charge",
            "kutoa", "umetuma", "umelipa"
        )
    }
}

data class SmsDetectionResult(
    val isMatched: Boolean,
    val reason: String,
    val senderAddress: String,
    val type: String = "EXPENSE", // "INCOME" or "EXPENSE"
    val amount: Double = 0.0,
    val currency: String = "TZS",
    val counterpartyName: String = "", // Receiver for Expense, Sender for Income
    val category: String = "Other Expenses",
    val referenceCode: String = "",
    val cleanTitle: String = "",
    val dateMillis: Long = System.currentTimeMillis()
)
