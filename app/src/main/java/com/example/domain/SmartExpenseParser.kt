package com.example.domain

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.regex.Pattern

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
        "$" to "USD",
        "USD" to "USD",
        "€" to "EUR",
        "EUR" to "EUR",
        "£" to "GBP",
        "GBP" to "GBP",
        "¥" to "JPY",
        "JPY" to "JPY",
        "KSH" to "KES",
        "KES" to "KES",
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

    private val categoryRules = listOf(
        "Food & Dining" to listOf(
            "starbucks", "coffee", "cafe", "restaurant", "mcdonald", "subway", "chipotle",
            "pizza", "burger", "diner", "bakery", "grocery", "groceries", "supermarket",
            "whole foods", "trader joe", "kroger", "walmart food", "uber eats", "doordash",
            "grubhub", "bistro", "bar & grill", "food"
        ),
        "Housing & Rent" to listOf(
            "rent", "lease", "mortgage", "landlord", "apartment", "realty", "hoa",
            "property", "building maintenance"
        ),
        "Transportation" to listOf(
            "uber", "lyft", "taxi", "cab", "petrol", "gas", "shell", "chevron", "bp", "exxon",
            "fuel", "metro", "subway", "transit", "train", "parking", "toll", "airline", "flight"
        ),
        "Utilities" to listOf(
            "electric", "electricity", "water", "internet", "wifi", "broadband", "power",
            "utility", "at&t", "verizon", "t-mobile", "vodafone", "comcast", "spectrum"
        ),
        "Shopping" to listOf(
            "amazon", "ebay", "target", "walmart", "best buy", "apple store", "nike",
            "zara", "clothing", "electronics", "retail", "mall", "ikea"
        ),
        "Entertainment" to listOf(
            "netflix", "spotify", "hulu", "disney", "cinema", "movie", "theater", "concert",
            "steam", "playstation", "xbox", "nintendo", "bar", "pub", "club", "bowling"
        ),
        "Healthcare" to listOf(
            "pharmacy", "cvs", "walgreens", "hospital", "clinic", "doctor", "dentist",
            "dental", "optometry", "medicine", "rx", "health", "physio"
        ),
        "Investment" to listOf(
            "vanguard", "fidelity", "schwab", "robinhood", "etrade", "index fund",
            "s&p", "portfolio", "crypto", "bitcoin", "stocks", "etf", "invest"
        ),
        "Salary & Bonus" to listOf(
            "salary", "payroll", "stipend", "bonus", "direct deposit", "wage", "commission",
            "compensation", "consulting client"
        )
    )

    fun parse(rawText: String): ParsedTransactionResult {
        val trimmed = rawText.trim()
        val lower = trimmed.lowercase(Locale.ROOT)

        // 1. Determine Type
        val isIncome = lower.contains("received") || lower.contains("credited") ||
                lower.contains("deposit") || lower.contains("salary") ||
                lower.contains("refund") || lower.contains("bonus") ||
                lower.contains("cashback")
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

        // 2. Extract Amount & Currency
        var detectedCurrency = "USD"
        var detectedAmount = 0.0

        // Regex patterns for amounts with currencies
        // Matches: $45.50, USD 45.50, 45.50 USD, € 120.00, KSh 3,500, etc.
        val amountPattern = Pattern.compile(
            """(?i)([\$€£¥₹₦]|USD|EUR|GBP|JPY|CAD|AUD|INR|KES|NGN|CHF|ZAR|KSH)\s*([0-9]{1,3}(?:,[0-9]{3})*(?:\.[0-9]{1,2})?|[0-9]+(?:\.[0-9]{1,2})?)"""
        )
        val amountMatcher = amountPattern.matcher(trimmed)

        if (amountMatcher.find()) {
            val currToken = amountMatcher.group(1)?.uppercase(Locale.ROOT)?.trim() ?: "$"
            detectedCurrency = currencyMap[currToken] ?: "USD"
            val rawNum = amountMatcher.group(2)?.replace(",", "") ?: "0"
            detectedAmount = rawNum.toDoubleOrNull() ?: 0.0
        } else {
            // Alternative: number followed by currency or bare decimal number
            val altPattern = Pattern.compile(
                """([0-9]{1,3}(?:,[0-9]{3})*(?:\.[0-9]{1,2})?|[0-9]+(?:\.[0-9]{1,2})?)\s*([\$€£¥₹₦]|USD|EUR|GBP|JPY|CAD|AUD|INR|KES|NGN|CHF|ZAR|KSH)?"""
            )
            val altMatcher = altPattern.matcher(trimmed)
            if (altMatcher.find()) {
                val rawNum = altMatcher.group(1)?.replace(",", "") ?: "0"
                detectedAmount = rawNum.toDoubleOrNull() ?: 0.0
                val currToken = altMatcher.group(2)?.uppercase(Locale.ROOT)?.trim()
                if (currToken != null && currencyMap.containsKey(currToken)) {
                    detectedCurrency = currencyMap[currToken]!!
                }
            }
        }

        // 3. Extract Category
        var detectedCategory = if (transactionType == "INCOME") "Salary & Bonus"
        else if (transactionType == "INVESTMENT") "Investment"
        else "Other"

        for ((category, keywords) in categoryRules) {
            if (keywords.any { lower.contains(it) }) {
                detectedCategory = category
                break
            }
        }

        // 4. Extract Merchant / Title
        var detectedTitle = extractMerchantName(trimmed, detectedCategory, transactionType)

        // 5. Check for Date in text or default to now
        val detectedDate = extractDate(trimmed) ?: System.currentTimeMillis()

        val confidence = "Auto-extracted with high confidence from text. Recognized currency $detectedCurrency and categorized under $detectedCategory."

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
        // Look for patterns like "at [Merchant]", "to [Merchant]", "from [Merchant]", "paid [Merchant]"
        val prepPattern = Pattern.compile(
            """(?i)(?:at|to|from|for|paid to|payment to|spent at)\s+([A-Za-z0-9\s&'.\-]+?)(?:\s+(?:on|via|ref|bal|card|date|\.|\$|[0-9]|$))"""
        )
        val matcher = prepPattern.matcher(rawText)
        if (matcher.find()) {
            val merchant = matcher.group(1)?.trim()
            if (!merchant.isNullOrBlank() && merchant.length in 3..40) {
                return capitalizeWords(merchant)
            }
        }

        // Fallback: If category is known, synthesize a clean title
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
        val dateFormats = listOf(
            SimpleDateFormat("yyyy-MM-dd", Locale.US),
            SimpleDateFormat("MM/dd/yyyy", Locale.US),
            SimpleDateFormat("dd/MM/yyyy", Locale.US),
            SimpleDateFormat("MMM dd, yyyy", Locale.US),
            SimpleDateFormat("dd MMM yyyy", Locale.US)
        )
        val dateRegex = Pattern.compile("""\b(\d{4}-\d{2}-\d{2}|\d{1,2}/\d{1,2}/\d{2,4}|[A-Za-z]{3}\s+\d{1,2},\s*\d{4})\b""")
        val matcher = dateRegex.matcher(text)
        if (matcher.find()) {
            val match = matcher.group(1) ?: return null
            for (fmt in dateFormats) {
                try {
                    return fmt.parse(match)?.time
                } catch (_: Exception) {}
            }
        }
        return null
    }

    private fun capitalizeWords(str: String): String {
        return str.split(" ").joinToString(" ") { word ->
            word.lowercase(Locale.ROOT).replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
        }
    }
}
