package com.example.domain

enum class SmsParseAction {
    ADD,
    MERGE,
    IGNORE
}

data class SmsOwnAccount(
    val id: Long,
    val name: String,
    val type: String = "",
    val group: String = "",
    val currency: String = "TZS",
    val phoneNumbers: List<String> = emptyList(),
    val accountNumbers: List<String> = emptyList(),
    val senderIds: List<String> = emptyList(),
    val currentBalance: Double = 0.0,
    val sourceId: String? = null
)

enum class SmsExpenseClassificationKey(
    val id: String,
    val label: String,
    val defaultCategory: String,
    val defaultSubcategory: String
) {
    ELECTRICITY("ELECTRICITY", "Electricity (LUKU)", "Home & Utilities", "Electricity"),
    INTERNET_BUNDLES("INTERNET_BUNDLES", "Internet bundles", "Airtime & Internet", "Internet Bundles"),
    AIRTIME("AIRTIME", "Airtime", "Airtime & Internet", "Airtime"),
    WATER("WATER", "Water", "Home & Utilities", "Water"),
    GOVERNMENT_PAYMENTS("GOVERNMENT_PAYMENTS", "Government payments", "Government", ""),
    LOAN_CHARGES("LOAN_CHARGES", "Loan charges", "Debt Repayment", "");

    companion object {
        fun fromId(raw: String?): SmsExpenseClassificationKey? =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) }
    }
}

data class SmsExpenseClassification(
    val category: String,
    val subcategory: String = ""
)

data class SmsRecentTransaction(
    val id: Long,
    val type: String,
    val amount: Double,
    val fee: Double = 0.0,
    val currency: String = "TZS",
    val dateMillis: Long,
    val referenceCode: String = "",
    val provider: String = "",
    val fromAccountId: Long? = null,
    val toAccountId: Long? = null,
    val counterpartyName: String = "",
    val counterpartyNumber: String = "",
    val balanceAfter: Double? = null,
    val rawText: String = "",
    val isPendingReview: Boolean = false,
    val title: String = "",
    val notes: String = "",
    val groupId: String? = null,
    val category: String = "",
    val subcategory: String = ""
)

data class SmsCategoryCatalog(
    val expenseGroups: Map<String, List<String>> = emptyMap(),
    val incomeGroups: Map<String, List<String>> = emptyMap()
)

data class PendingSmsReview(
    val id: Long,
    val senderAddress: String,
    val rawSmsBody: String,
    val type: String,
    val amount: Double,
    val fee: Double = 0.0,
    val currency: String = "TZS",
    val category: String = "Others",
    val subcategory: String = "",
    val referenceCode: String = "",
    val provider: String = "",
    val counterpartyName: String = "",
    val counterpartyNumber: String = "",
    val fromAccountId: Long? = null,
    val toAccountId: Long? = null,
    val balanceAfter: Double? = null,
    val balanceGap: Double? = null,
    val dateMillis: Long = System.currentTimeMillis(),
    val needsCheck: Boolean = false,
    val checkNote: String = "",
    val note: String = "",
    val title: String = "",
    val confidence: Double = 0.9
)

data class SmsSensorConfig(
    val isEnabled: Boolean = true,
    val directAutoAdd: Boolean = true, // Directly add to ledger vs pending notification
    val filterBySenders: Boolean = true, // Whether to filter by allowed senders or parse all SMS
    val allowedSenders: List<String> = defaultPresetSenders,
    val filterByKeywords: Boolean = true,
    val incomeKeywords: List<String> = defaultIncomeKeywords,
    val expenseKeywords: List<String> = defaultExpenseKeywords,
    val customRequiredKeywords: List<String> = emptyList(), // Optional words that MUST be in the SMS
    val userNames: List<String> = emptyList(), // USER_NAMES for own-account transfer detection
    val incomeSources: List<String> = emptyList(), // INCOME_SOURCES for green-flagged income detection
    val incomeSourceGroups: Map<String, String> = emptyMap(), // optional source -> income category mapping
    val merchantMemory: Map<String, String> = emptyMap(), // normalized merchant/payee -> category saved from user corrections
    val defaultAccountId: Long = 0L,
    val defaultAccountName: String = "Auto Detect / Default",
    val autoMatchSenderToAccount: Boolean = true, // If true, matches e.g. "M-PESA" to an account named M-Pesa
    val minAmountThreshold: Double = 0.0,
    val notifyOnDetection: Boolean = true,
    val estimateFeesFromTariffs: Boolean = false, // Add tariffs: estimate missing fees from Transfer Tariffs when ON
    val expenseClassifications: Map<String, SmsExpenseClassification> = emptyMap() // User overrides for electricity, bundles, airtime, water, government, loan charges
) {
    companion object {
        val defaultPresetSenders = listOf(
            "MPESA", "M-PESA", "SONGESHA",
            "TIGOPESA", "TIGO PESA", "TIGO-PESA",
            "MIXX", "MIXX BY YAS", "MIXXBYYAS", "YAS",
            "AIRTELMONEY", "AIRTEL MONEY", "AIRTEL",
            "HALOPESA", "HALO PESA",
            "SELCOM", "SELCOMPAY", "SELCOMPESA", "SELCOM PESA", "SELCOM LIPA",
            "LUKU", "TANESCO", "DAWASA", "GEPG",
            "AZAMPESA", "TTCL PESA", "EZY PESA", "M-KOBA",
            "CRDB", "CRDB BANK", "NMB", "NMB BANK", "NBC", "NBC BANK",
            "EQUITY", "KCB", "STANBIC", "ABSA", "TPB", "DTB", "EXIM", "BOA",
            "CHASE", "BANK", "CITI", "BARCLAYS", "WELLSFARGO",
            "APPLE", "PAYPAL", "STRIPE", "VENMO", "CASHAPP"
        )

        val defaultIncomeKeywords = listOf(
            "received", "has received", "credited", "deposit", "deposited", "cash in",
            "salary", "refund", "paid by", "transferred from", "cashback",
            "ingizo", "umepokea", "umewekewa", "umeweka", "kuweka",
            "kimewekwa", "imewekwa", "wekwa", "mkopo", "songesha"
        )

        val defaultExpenseKeywords = listOf(
            "sent to", "sent", "paid to", "paid", "debited", "withdrawn", "withdrew", "withdraw", "cash out",
            "purchase", "transferred to", "spent", "bought", "charge",
            "kutoa", "umetoa", "umetuma", "ulizotuma", "umelipa", "umenunua",
            "kwenda", "malipo", "luku", "buy bundle", "kifurushi", "deni"
        )
    }
}

data class SmsDetectionResult(
    val isMatched: Boolean,
    val reason: String,
    val senderAddress: String,
    val action: SmsParseAction = if (isMatched) SmsParseAction.ADD else SmsParseAction.IGNORE,
    val mergeWithId: Long? = null,
    val possibleDuplicateOf: Long? = null,
    val type: String = "EXPENSE", // "INCOME", "EXPENSE", or "TRANSFER"
    val amount: Double = 0.0,
    val fee: Double = 0.0,
    val currency: String = "TZS",
    val balanceAfter: Double? = null,
    val balanceGap: Double? = null,
    val counterpartyName: String = "", // Receiver for Expense, Sender for Income, Other party for Transfer
    val counterpartyNumber: String = "",
    val category: String = "Others",
    val subcategory: String = "",
    val note: String = "",
    val referenceCode: String = "",
    val provider: String = "",
    val fromAccountId: Long? = null,
    val toAccountId: Long? = null,
    val cleanTitle: String = "",
    val dateMillis: Long = System.currentTimeMillis(),
    val confidence: Double = 0.9,
    val needsCheck: Boolean = false,
    val checkNote: String = "",
    val isFeeEstimated: Boolean = false,
    val feeExplicitlyStated: Boolean = false,
    val loanPrincipalAmount: Double = 0.0,
    val loanChargeAmount: Double = 0.0,
    val loanRepaymentDueAmount: Double = 0.0,
    val isUnknownFormatForReview: Boolean = false
) {
    val reference: String get() = referenceCode
    val dateTime: Long get() = dateMillis
}
