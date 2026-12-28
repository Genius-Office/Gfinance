package com.example.domain

import java.util.Locale
import java.util.regex.Pattern

object SmsTransactionParser {

    private val currencyMap = mapOf(
        "TSH" to "TZS",
        "TZS" to "TZS",
        "KSH" to "KES",
        "KES" to "KES",
        "UGX" to "UGX",
        "USH" to "UGX",
        "RWF" to "RWF",
        "$" to "USD",
        "USD" to "USD",
        "€" to "EUR",
        "EUR" to "EUR",
        "£" to "GBP",
        "GBP" to "GBP",
        "CAD" to "CAD",
        "AUD" to "AUD",
        "INR" to "INR",
        "₹" to "INR",
        "ZAR" to "ZAR",
        "R" to "ZAR",
        "NGN" to "NGN",
        "₦" to "NGN"
    )

    private val categoryRules = listOf(
        "Food & Dining" to listOf(
            "starbucks", "coffee", "cafe", "restaurant", "mcdonald", "subway", "chipotle",
            "pizza", "burger", "diner", "bakery", "grocery", "groceries", "supermarket",
            "shoppers", "simba supermarket", "target food", "uber eats", "doordash", "kfc",
            "bistro", "bar & grill", "food", "chakula", "mgahawa", "butcher"
        ),
        "Housing & Rent" to listOf(
            "rent", "lease", "mortgage", "landlord", "apartment", "kodi", "nyumba",
            "property", "building maintenance"
        ),
        "Transportation" to listOf(
            "uber", "lyft", "bolt", "taxi", "petrol", "gas", "shell", "total", "puma",
            "fuel", "mafuta", "nauli", "parking", "toll", "airline", "flight", "airways"
        ),
        "Utilities" to listOf(
            "luku", "tanesco", "dawasa", "electric", "water", "maji", "umeme", "internet",
            "wifi", "dstv", "azam", "startimes", "airtime", "bundle", "vodacom", "airtel",
            "tigo", "halotel", "broadband", "power"
        ),
        "Shopping" to listOf(
            "amazon", "ebay", "aliexpress", "jumia", "kariakoo", "mall", "clothing",
            "electronics", "store", "supermarket", "retail", "pharmacy", "duka"
        ),
        "Healthcare" to listOf(
            "pharmacy", "hospital", "dispensary", "clinic", "doctor", "medicine", "dawa",
            "afya", "dr.", "medical", "dentist"
        ),
        "Salary & Bonus" to listOf(
            "salary", "mshahara", "payroll", "stipend", "bonus", "posho", "direct deposit",
            "wage", "allowance", "commission"
        ),
        "Mobile Money Transfer" to listOf(
            "m-pesa", "mpesa", "tigopesa", "airtel money", "halopesa", "wakala", "cash out",
            "cash in", "kutuma", "kupokea", "transfer"
        )
    )

    /**
     * Parses an SMS message against user's sensor configuration.
     * Extracts Income/Expense, Sender or Receiver name, Amount, Currency, Category, and Ref Code.
     */
    fun parseSms(
        senderAddress: String,
        smsBody: String,
        config: SmsSensorConfig,
        fallbackCurrency: String = "TZS"
    ): SmsDetectionResult {
        val cleanSender = senderAddress.trim()
        val text = smsBody.trim()
        val lowerText = text.lowercase(Locale.ROOT)
        val lowerSender = cleanSender.lowercase(Locale.ROOT)

        // 1. Check if sensor is enabled
        if (!config.isEnabled) {
            return SmsDetectionResult(
                isMatched = false,
                reason = "SMS sensor is currently deactivated in Settings",
                senderAddress = cleanSender
            )
        }

        // 2. Sender Whitelist Filter (if enabled)
        if (config.filterBySenders) {
            val isSenderAllowed = config.allowedSenders.any { allowed ->
                val cleanAllowed = allowed.trim().lowercase(Locale.ROOT)
                lowerSender.contains(cleanAllowed) || cleanAllowed.contains(lowerSender)
            }
            if (!isSenderAllowed) {
                return SmsDetectionResult(
                    isMatched = false,
                    reason = "Sender '$cleanSender' is not in the allowed trusted senders list",
                    senderAddress = cleanSender
                )
            }
        }

        // 3. Custom Required Keywords check (if user configured any)
        if (config.customRequiredKeywords.isNotEmpty()) {
            val matchesRequired = config.customRequiredKeywords.any { kw ->
                lowerText.contains(kw.trim().lowercase(Locale.ROOT))
            }
            if (!matchesRequired) {
                return SmsDetectionResult(
                    isMatched = false,
                    reason = "Message does not contain any of the required trigger keywords",
                    senderAddress = cleanSender
                )
            }
        }

        // 4. Detect Transaction Type: INCOME vs EXPENSE
        val hasIncomeKeyword = config.incomeKeywords.any { lowerText.contains(it.trim().lowercase(Locale.ROOT)) }
        val hasExpenseKeyword = config.expenseKeywords.any { lowerText.contains(it.trim().lowercase(Locale.ROOT)) }

        val type: String
        if (hasIncomeKeyword && !hasExpenseKeyword) {
            type = "INCOME"
        } else if (hasExpenseKeyword && !hasIncomeKeyword) {
            type = "EXPENSE"
        } else if (hasIncomeKeyword && hasExpenseKeyword) {
            // Tie breaker: Check explicit prefixes like "received from" vs "sent to"
            type = when {
                lowerText.contains("umepokea") || lowerText.contains("received") || lowerText.contains("credited") -> "INCOME"
                lowerText.contains("umetuma") || lowerText.contains("sent") || lowerText.contains("paid") || lowerText.contains("debited") -> "EXPENSE"
                else -> "EXPENSE"
            }
        } else {
            if (config.filterByKeywords) {
                return SmsDetectionResult(
                    isMatched = false,
                    reason = "Message does not match any transaction action keywords (income or expense)",
                    senderAddress = cleanSender
                )
            }
            type = "EXPENSE"
        }

        // 5. Extract Amount & Currency
        val amountPair = extractAmountAndCurrency(text, fallbackCurrency)
        val detectedAmount = amountPair.first
        val detectedCurrency = amountPair.second

        if (detectedAmount <= 0.0) {
            return SmsDetectionResult(
                isMatched = false,
                reason = "Could not identify a valid transaction monetary amount in SMS",
                senderAddress = cleanSender
            )
        }

        if (config.minAmountThreshold > 0.0 && detectedAmount < config.minAmountThreshold) {
            return SmsDetectionResult(
                isMatched = false,
                reason = "Amount $detectedAmount is below configured threshold of ${config.minAmountThreshold}",
                senderAddress = cleanSender
            )
        }

        // 6. Extract Counterparty Name (Receiver for Expense, Sender for Income)
        val counterparty = extractCounterparty(text, type, cleanSender)

        // 7. Extract Reference Code
        val refCode = extractReferenceCode(text)

        // 8. Determine Category
        val category = determineCategory(text, type, counterparty)

        val cleanTitle = if (counterparty.isNotBlank()) {
            if (type == "INCOME") "From: $counterparty" else "To: $counterparty"
        } else {
            if (type == "INCOME") "Received via $cleanSender" else "Paid via $cleanSender"
        }

        return SmsDetectionResult(
            isMatched = true,
            reason = "Successfully parsed $type transaction from $cleanSender",
            senderAddress = cleanSender,
            type = type,
            amount = detectedAmount,
            currency = detectedCurrency,
            counterpartyName = counterparty,
            category = category,
            referenceCode = refCode,
            cleanTitle = cleanTitle,
            dateMillis = System.currentTimeMillis()
        )
    }

    private fun extractAmountAndCurrency(rawText: String, fallbackCurrency: String): Pair<Double, String> {
        // Regex 1: Matches currency followed by amount:
        // Examples: "TSh 50,000", "TZS 120000.00", "Ksh1,500.00", "USD 45.50", "$45.50", "EUR 25.00"
        val p1 = Pattern.compile(
            """(?i)([\$€£¥₹₦]|TZS|TSH|KES|KSH|UGX|USH|RWF|USD|EUR|GBP|CAD|AUD|INR|ZAR|NGN)\s*([0-9]{1,3}(?:,[0-9]{3})*(?:\.[0-9]{1,2})?|[0-9]+(?:\.[0-9]{1,2})?)"""
        )
        val m1 = p1.matcher(rawText)
        if (m1.find()) {
            val currStr = m1.group(1)?.uppercase(Locale.ROOT)?.trim() ?: fallbackCurrency
            val standardizedCurr = currencyMap[currStr] ?: fallbackCurrency
            val amountStr = m1.group(2)?.replace(",", "") ?: "0"
            val amount = amountStr.toDoubleOrNull() ?: 0.0
            if (amount > 0) {
                return Pair(amount, standardizedCurr)
            }
        }

        // Regex 2: Amount followed by currency:
        // Examples: "50,000.00 TZS", "1,500 KSh", "45.00 USD", "100,000/="
        val p2 = Pattern.compile(
            """([0-9]{1,3}(?:,[0-9]{3})*(?:\.[0-9]{1,2})?|[0-9]+(?:\.[0-9]{1,2})?)\s*(/=|[\$€£¥₹₦]|TZS|TSH|KES|KSH|UGX|USH|RWF|USD|EUR|GBP|CAD|AUD|INR|ZAR|NGN)"""
        )
        val m2 = p2.matcher(rawText)
        if (m2.find()) {
            val amountStr = m2.group(1)?.replace(",", "") ?: "0"
            val amount = amountStr.toDoubleOrNull() ?: 0.0
            val token = m2.group(2)?.uppercase(Locale.ROOT)?.trim() ?: ""
            val curr = if (token == "/=") "TZS" else (currencyMap[token] ?: fallbackCurrency)
            if (amount > 0) {
                return Pair(amount, curr)
            }
        }

        // Regex 3: Fallback bare number pattern if currency symbol is elsewhere
        val p3 = Pattern.compile("""(?i)(?:amount|kiasi|balance|kwa)\s*[:]?\s*([0-9]{1,3}(?:,[0-9]{3})*(?:\.[0-9]{1,2})?|[0-9]+(?:\.[0-9]{1,2})?)""")
        val m3 = p3.matcher(rawText)
        if (m3.find()) {
            val amount = m3.group(1)?.replace(",", "")?.toDoubleOrNull() ?: 0.0
            if (amount > 0) {
                return Pair(amount, fallbackCurrency)
            }
        }

        return Pair(0.0, fallbackCurrency)
    }

    private fun extractCounterparty(text: String, type: String, senderAddress: String): String {
        // Expense: look for receiver (e.g. "sent to [Name]", "paid to [Name]", "spent at [Name]", "at [Name] on", "kwenda [Name]")
        if (type == "EXPENSE") {
            val expensePatterns = listOf(
                Pattern.compile("""(?i)(?:sent to|sent|paid to|paid|transfer to|transferred to|umetuma kwa|kwa|spent at|at|charge at)\s+([A-Za-z0-9\s&'.\-]+?)(?:\s+(?:on|via|ref|bal|balance|acc|acct|kwa|tarehe|\.|\$|[0-9]{8,}|$))"""),
                Pattern.compile("""(?i)(?:to|kwa)\s+([A-Za-z\s]+?)(?:\s+[0-9]{9,}|\s+on|\s+tarehe|\.)""")
            )
            for (p in expensePatterns) {
                val m = p.matcher(text)
                if (m.find()) {
                    val name = cleanName(m.group(1))
                    if (name.isNotBlank() && name.length in 3..40) {
                        return name
                    }
                }
            }
        } else {
            // Income: look for sender (e.g. "received from [Name]", "from [Name] on", "kutoka kwa [Name]", "paid by [Name]")
            val incomePatterns = listOf(
                Pattern.compile("""(?i)(?:received from|received|from|kutoka kwa|kutoka|deposit from|paid by)\s+([A-Za-z0-9\s&'.\-]+?)(?:\s+(?:on|via|ref|bal|balance|acc|acct|tarehe|\.|\$|[0-9]{8,}|$))"""),
                Pattern.compile("""(?i)(?:from|kutoka)\s+([A-Za-z\s]+?)(?:\s+[0-9]{9,}|\s+on|\s+tarehe|\.)""")
            )
            for (p in incomePatterns) {
                val m = p.matcher(text)
                if (m.find()) {
                    val name = cleanName(m.group(1))
                    if (name.isNotBlank() && name.length in 3..40) {
                        return name
                    }
                }
            }
        }

        // Fallback: If not found, use sender bank/telecom service name if distinct
        return if (senderAddress.isNotBlank() && senderAddress.matches(Regex("^[A-Za-z0-9_-]+$"))) {
            cleanName(senderAddress)
        } else {
            if (type == "INCOME") "Incoming Transfer" else "Outgoing Payment"
        }
    }

    private fun extractReferenceCode(text: String): String {
        // Matches e.g. "Ref: 9A8D76", "Reference: MP234", or leading M-Pesa ID "QA45TR789 Confirmed."
        val p1 = Pattern.compile("""(?i)(?:ref|reference|kumbukumbu|trans id|txnid|id)\s*[:#]?\s*([A-Za-z0-9]{6,16})""")
        val m1 = p1.matcher(text)
        if (m1.find()) {
            return m1.group(1) ?: ""
        }

        val p2 = Pattern.compile("""^([A-Z0-9]{8,12})\s+(?:Confirmed|Imethibitishwa)""")
        val m2 = p2.matcher(text)
        if (m2.find()) {
            return m2.group(1) ?: ""
        }

        return ""
    }

    private fun determineCategory(text: String, type: String, counterparty: String): String {
        val lowerCombined = "${text.lowercase(Locale.ROOT)} ${counterparty.lowercase(Locale.ROOT)}"

        for ((category, keywords) in categoryRules) {
            if (keywords.any { lowerCombined.contains(it) }) {
                return category
            }
        }

        return if (type == "INCOME") "Salary & Bonus" else "Other Expenses"
    }

    private fun cleanName(raw: String?): String {
        if (raw == null) return ""
        val cleaned = raw.replace(Regex("""(?i)\b(ksh|tzs|tsh|usd|eur|bal|balance|on|at|ref|acc|account|confirmed)\b.*"""), "")
            .trim()
            .trimEnd('.', ',', '-', ':')
        return cleaned.split(" ")
            .filter { it.isNotBlank() }
            .joinToString(" ") { word ->
                word.lowercase(Locale.ROOT).replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
            }
    }
}
