package com.example.domain

import java.text.SimpleDateFormat
import java.util.Locale

data class ParsedTransactionResult(
    val title: String,
    val amount: Double,
    val currency: String,
    val type: String, // "EXPENSE", "INCOME", "SAVINGS_TRANSFER", "INVESTMENT"
    val category: String,
    val dateMillis: Long,
    val confidenceNotes: String
)

object SmartExpenseParser {

    private val currencyMap = mapOf(
        "TZS" to "TZS",
        "TSH" to "TZS",
        "/=" to "TZS",
        "UGX" to "UGX",
        "USH" to "UGX",
        "RWF" to "RWF",
        "KES" to "KES",
        "KSH" to "KES",
        "$" to "USD",
        "USD" to "USD",
        "€" to "EUR",
        "EUR" to "EUR",
        "£" to "GBP",
        "GBP" to "GBP",
        "¥" to "JPY",
        "JPY" to "JPY",
        "₦" to "NGN",
        "NGN" to "NGN",
        "CA$" to "CAD",
        "CAD" to "CAD",
        "AU$" to "AUD",
        "AUD" to "AUD",
        "₹" to "INR",
        "INR" to "INR",
        "CHF" to "CHF",
        "R" to "ZAR",
        "ZAR" to "ZAR"
    )

    // Pre-compiled Regex constants (zero per-call compilation overhead)
    private val AMOUNT_PREFIX_REGEX = Regex(
        """(?i)(CA\$|AU\$|[\$€£¥₹₦]|TZS|TSH|UGX|USH|RWF|KES|KSH|USD|EUR|GBP|JPY|CAD|AUD|INR|NGN|CHF|ZAR)\s*([0-9]{1,3}(?:,[0-9]{3})*(?:\.[0-9]{1,2})?|[0-9]+(?:\.[0-9]{1,2})?)"""
    )

    private val AMOUNT_SUFFIX_OR_BARE_REGEX = Regex(
        """(?i)([0-9]{1,3}(?:,[0-9]{3})*(?:\.[0-9]{1,2})?|[0-9]+(?:\.[0-9]{1,2})?)\s*(/=|CA\$|AU\$|[\$€£¥₹₦]|TZS|TSH|UGX|USH|RWF|KES|KSH|USD|EUR|GBP|JPY|CAD|AUD|INR|NGN|CHF|ZAR)?"""
    )

    private val MERCHANT_PREP_REGEX = Regex(
        """(?i)(?:at|to|from|for|paid to|payment to|spent at)\s+([A-Za-z0-9\s&'.\-]+?)(?:\s+(?:on|via|ref|bal|card|date|\.|\$|[0-9]|$))"""
    )

    private val DATE_TOKEN_REGEX = Regex(
        """\b(\d{4}-\d{2}-\d{2}|\d{1,2}/\d{1,2}/\d{2,4}|[A-Za-z]{3}\s+\d{1,2},\s*\d{4}|\d{1,2}\s+[A-Za-z]{3}\s+\d{4})\b"""
    )

    private val dateFormatters = object : ThreadLocal<List<SimpleDateFormat>>() {
        override fun initialValue(): List<SimpleDateFormat> = listOf(
            SimpleDateFormat("yyyy-MM-dd", Locale.US),
            SimpleDateFormat("MM/dd/yyyy", Locale.US),
            SimpleDateFormat("dd/MM/yyyy", Locale.US),
            SimpleDateFormat("MMM dd, yyyy", Locale.US),
            SimpleDateFormat("dd MMM yyyy", Locale.US)
        )
    }

    private val categoryRules = listOf(
        "Food & Dining" to listOf(
            "starbucks", "coffee", "cafe", "restaurant", "mcdonald", "subway", "chipotle",
            "pizza", "burger", "diner", "bakery", "grocery", "groceries", "supermarket",
            "whole foods", "trader joe", "kroger", "walmart food", "uber eats", "doordash",
            "grubhub", "bistro", "bar & grill", "food", "chakula", "mgahawa"
        ),
        "Housing & Rent" to listOf(
            "rent", "lease", "mortgage", "landlord", "apartment", "realty", "hoa",
            "property", "building maintenance", "kodi", "nyumba"
        ),
        "Transportation" to listOf(
            "uber", "lyft", "bolt", "taxi", "cab", "petrol", "gas", "shell", "chevron", "bp", "exxon",
            "fuel", "mafuta", "nauli", "metro", "subway", "transit", "train", "parking", "toll", "airline", "flight"
        ),
        "Utilities" to listOf(
            "electric", "electricity", "water", "internet", "wifi", "broadband", "power",
            "utility", "luku", "tanesco", "dawasa", "umeme", "maji", "at&t", "verizon",
            "t-mobile", "vodafone", "vodacom", "airtel", "tigo", "halotel", "comcast", "spectrum"
        ),
        "Shopping" to listOf(
            "amazon", "ebay", "target", "walmart", "best buy", "apple store", "nike",
            "zara", "clothing", "electronics", "retail", "mall", "ikea", "jumia", "kariakoo"
        ),
        "Entertainment" to listOf(
            "netflix", "spotify", "hulu", "disney", "cinema", "movie", "theater", "concert",
            "steam", "playstation", "xbox", "nintendo", "bar", "pub", "club", "bowling", "dstv", "azam"
        ),
        "Healthcare" to listOf(
            "pharmacy", "cvs", "walgreens", "hospital", "clinic", "doctor", "dentist",
            "dental", "optometry", "medicine", "rx", "health", "physio", "dawa", "afya"
        ),
        "Investment" to listOf(
            "vanguard", "fidelity", "schwab", "robinhood", "etrade", "index fund",
            "s&p", "portfolio", "crypto", "bitcoin", "stocks", "etf", "invest"
        ),
        "Salary & Bonus" to listOf(
            "salary", "mshahara", "payroll", "stipend", "bonus", "direct deposit", "wage",
            "commission", "compensation", "consulting client"
        )
    )

    fun parse(rawText: String): ParsedTransactionResult {
        val trimmed = rawText.trim()
        val lower = trimmed.lowercase(Locale.ROOT)

        // 1. Determine Type
        val isIncome = lower.contains("received") || lower.contains("credited") ||
                lower.contains("deposit") || lower.contains("salary") ||
                lower.contains("refund") || lower.contains("bonus") ||
                lower.contains("cashback") || lower.contains("umepokea")
        val isInvestment = lower.contains("invest") || lower.contains("index fund") ||
                lower.contains("vanguard") || lower.contains("fidelity") || lower.contains("crypto") ||
                lower.contains("etf") || lower.contains("shares")
        val isSavings = lower.contains("savings") || lower.contains("vault") || lower.contains("stash")

        val transactionType = when {
            isInvestment -> "INVESTMENT"
            isSavings -> "SAVINGS_TRANSFER"
            isIncome -> "INCOME"
            else -> "EXPENSE"
        }

        // 2. Extract Amount & Currency (defaults to user's configured base currency)
        val fallbackCurrency = CurrencyService.baseCurrency.value.ifBlank { "TZS" }
        var detectedCurrency = fallbackCurrency
        var detectedAmount = 0.0

        val prefixMatch = AMOUNT_PREFIX_REGEX.find(trimmed)
        if (prefixMatch != null) {
            val currToken = prefixMatch.groupValues[1].uppercase(Locale.ROOT).trim()
            detectedCurrency = currencyMap[currToken] ?: fallbackCurrency
            val rawNum = prefixMatch.groupValues[2].replace(",", "")
            detectedAmount = rawNum.toDoubleOrNull() ?: 0.0
        } else {
            val altMatch = AMOUNT_SUFFIX_OR_BARE_REGEX.find(trimmed)
            if (altMatch != null) {
                val rawNum = altMatch.groupValues[1].replace(",", "")
                detectedAmount = rawNum.toDoubleOrNull() ?: 0.0
                val currToken = altMatch.groupValues[2].uppercase(Locale.ROOT).trim()
                if (currToken.isNotEmpty() && currencyMap.containsKey(currToken)) {
                    detectedCurrency = currencyMap[currToken]!!
                }
            }
        }

        // 3. Extract Category
        var detectedCategory = when (transactionType) {
            "INCOME" -> "Salary & Bonus"
            "INVESTMENT" -> "Investment"
            else -> "Other"
        }

        for ((category, keywords) in categoryRules) {
            if (keywords.any { lower.contains(it) }) {
                detectedCategory = category
                break
            }
        }

        // 4. Extract Merchant / Title
        val detectedTitle = extractMerchantName(trimmed, detectedCategory, transactionType)

        // 5. Check for Date in text or default to now
        val detectedDate = extractDate(trimmed) ?: System.currentTimeMillis()

        val confidence =
            "Auto-extracted from text. Recognized currency $detectedCurrency and categorized under $detectedCategory."

        return ParsedTransactionResult(
            title = detectedTitle,
            amount = detectedAmount,
            currency = detectedCurrency,
            type = transactionType,
            category = detectedCategory,
            dateMillis = detectedDate,
            confidenceNotes = confidence
        )
    }

    private fun extractMerchantName(rawText: String, category: String, type: String): String {
        val match = MERCHANT_PREP_REGEX.find(rawText)
        if (match != null) {
            val merchant = match.groupValues[1].trim()
            if (merchant.length in 3..40) {
                return capitalizeWords(merchant)
            }
        }

        return when (category) {
            "Food & Dining" -> "Food & Dining Expense"
            "Housing & Rent" -> "Housing / Rent Payment"
            "Transportation" -> "Transit & Commute"
            "Utilities" -> "Utility Bill Payment"
            "Shopping" -> "Retail / Online Purchase"
            "Healthcare" -> "Healthcare & Pharmacy"
            "Investment" -> "Investment Portfolio Deposit"
            "Salary & Bonus" -> "Revenue / Income Credit"
            else -> if (type == "INCOME") "Incoming Revenue" else "General Expense"
        }
    }

    private fun extractDate(text: String): Long? {
        val match = DATE_TOKEN_REGEX.find(text)?.groupValues?.getOrNull(1) ?: return null
        val formats = dateFormatters.get() ?: return null
        for (fmt in formats) {
            try {
                val parsed = fmt.parse(match)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {}
        }
        return null
    }

    private fun capitalizeWords(str: String): String {
        return str.split(" ").filter { it.isNotBlank() }.joinToString(" ") { word ->
            word.lowercase(Locale.ROOT).replaceFirstChar {
                if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString()
            }
        }
    }
}
