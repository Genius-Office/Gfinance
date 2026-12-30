package com.example.domain

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class PastEntryRecord(
    val title: String,
    val notes: String = "",
    val category: String = "",
    val subcategory: String = "",
    val timestamp: Long = 0L
)

object DescriptionWordService {
    private const val PREFS_NAME = "description_words_prefs"
    private const val KEY_CUSTOM_WORDS_JSON = "custom_words_by_category"
    private const val MAX_CUSTOM_WORDS_PER_CATEGORY = 60

    // Default curated words & phrases grouped by canonical category
    val defaultCategoryWords: Map<String, List<String>> = mapOf(
        "Food & Beverages" to listOf(
            "Supermarket Groceries",
            "Weekly Pantry Restock",
            "Fresh Vegetables & Fruits",
            "Morning Coffee & Pastry",
            "Executive Lunch Takeout",
            "Family Dinner Restaurant",
            "Bakery Bread & Milk",
            "Meat, Poultry & Fish",
            "Office Snacks & Beverages",
            "Fast Food Delivery"
        ),
        "Transportation" to listOf(
            "Fuel Tank Refill",
            "Uber / Taxi Ride",
            "City Bus / Commuter Fare",
            "Monthly Transit Pass",
            "Downtown Parking Ticket",
            "Car Wash & Detailing",
            "Routine Vehicle Maintenance",
            "Expressway Toll Gate",
            "Motorbike Courier Bodaboda",
            "Flight / Train Ticket"
        ),
        "Home Utilities" to listOf(
            "LUKU Electricity Tokens",
            "Monthly Water Utility Bill",
            "Fiber Broadband WiFi Package",
            "Monthly Apartment Rent",
            "Cooking Gas Cylinder Refill",
            "Residential Trash Collection",
            "Plumbing & Home Repair",
            "Security / Neighborhood Dues",
            "Appliance Maintenance"
        ),
        "Personal Care" to listOf(
            "Pharmacy Prescription Drugs",
            "Monthly Fitness Gym Fee",
            "Salon / Barber Grooming",
            "Work Clothing & Apparel",
            "Skincare & Toiletries",
            "Medical Clinic Consultation",
            "Dental Cleaning & Care",
            "Vitamins & Supplements"
        ),
        "Entertainment & Leisure" to listOf(
            "Streaming Service Renewal",
            "Cinema Movie Tickets",
            "Weekend Family Recreation",
            "Hobbies & Video Gaming",
            "Books & Learning Materials",
            "Concert & Event Pass",
            "Sports Club Entrance"
        ),
        "Primary Salary" to listOf(
            "Monthly Direct Deposit Salary",
            "Bi-Weekly Payroll Wage",
            "Overtime Work Allowance",
            "Project Completion Bonus"
        ),
        "Bonuses" to listOf(
            "Annual Performance Bonus",
            "Holiday Staff Stipend",
            "Sales Target Incentive",
            "Special Achievement Award"
        ),
        "Side Hustle" to listOf(
            "Client Consulting Retainer",
            "Freelance Project Payout",
            "Digital Content Royalties",
            "E-Commerce Product Sales",
            "Weekend Delivery Earnings"
        ),
        "Investments & Dividends" to listOf(
            "Treasury Bond Coupon Interest",
            "Stock Dividend Yield Payout",
            "Real Estate Rental Inflow",
            "Index Fund Yield Distribution"
        ),
        "Other Expenses" to listOf(
            "School Tuition & Supplies",
            "Church Tithe & Offering",
            "Charity Donation & Support",
            "Birthday Gift for Family",
            "Government License Renewal",
            "Unplanned Emergency Expense",
            "Bank Monthly Service Fee"
        )
    )

    // Load custom words added by user from SharedPreferences
    fun getCustomWords(context: Context): Map<String, List<String>> {
        val appCtx = context.applicationContext ?: context
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val jsonStr = prefs.getString(KEY_CUSTOM_WORDS_JSON, null) ?: return emptyMap()
        val result = mutableMapOf<String, List<String>>()
        try {
            val json = JSONObject(jsonStr)
            val keys = json.keys()
            while (keys.hasNext()) {
                val cat = keys.next()
                val arr = json.optJSONArray(cat) ?: continue
                val list = mutableListOf<String>()
                val limit = minOf(arr.length(), MAX_CUSTOM_WORDS_PER_CATEGORY)
                for (i in 0 until limit) {
                    val word = arr.optString(i, "")
                    if (word.isNotBlank()) list.add(word)
                }
                result[cat] = list
            }
        } catch (_: Exception) {}
        return result
    }

    // Save custom words (capped per category to prevent SharedPreferences bloat)
    fun saveCustomWords(context: Context, customWords: Map<String, List<String>>) {
        val appCtx = context.applicationContext ?: context
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = JSONObject()
        customWords.forEach { (cat, words) ->
            val arr = JSONArray()
            words.map { it.trim() }
                .filter { it.isNotBlank() }
                .distinct()
                .takeLast(MAX_CUSTOM_WORDS_PER_CATEGORY)
                .forEach { arr.put(it) }
            json.put(cat, arr)
        }
        prefs.edit().putString(KEY_CUSTOM_WORDS_JSON, json.toString()).apply()
    }

    // Add a single custom word to a category
    fun addCustomWord(context: Context, category: String, word: String) {
        val trimmedWord = word.trim()
        val trimmedCat = category.trim().ifBlank { "General" }
        if (trimmedWord.isBlank()) return

        val current = getCustomWords(context).toMutableMap()
        val list = current[trimmedCat]?.toMutableList() ?: mutableListOf()
        if (!list.contains(trimmedWord)) {
            list.add(trimmedWord)
            current[trimmedCat] = list.takeLast(MAX_CUSTOM_WORDS_PER_CATEGORY)
            saveCustomWords(context, current)
        }
    }

    // Add a new custom category grouping
    fun addCategoryGroup(context: Context, groupName: String) {
        val trimmed = groupName.trim()
        if (trimmed.isBlank()) return
        val current = getCustomWords(context).toMutableMap()
        if (!current.containsKey(trimmed)) {
            current[trimmed] = emptyList()
            saveCustomWords(context, current)
        }
    }

    // Remove a custom word
    fun removeCustomWord(context: Context, category: String, word: String) {
        val current = getCustomWords(context).toMutableMap()
        val list = current[category]?.toMutableList() ?: return
        list.remove(word)
        if (list.isEmpty()) {
            current.remove(category)
        } else {
            current[category] = list
        }
        saveCustomWords(context, current)
    }

    // Combined words for a specific category (Defaults + Custom + dynamically mined from transactions)
    fun getWordsForCategory(
        context: Context,
        category: String,
        pastFeedEntries: List<PastEntryRecord> = emptyList()
    ): List<String> {
        val trimmed = category.trim()
        val matchKey = defaultCategoryWords.keys.firstOrNull {
            it.equals(trimmed, ignoreCase = true) ||
            it.replace("&", "and").equals(trimmed.replace("&", "and"), ignoreCase = true)
        }
        val defaults = if (matchKey != null) defaultCategoryWords[matchKey].orEmpty() else defaultCategoryWords["Other Expenses"].orEmpty()
        val custom = getCustomWords(context)[trimmed].orEmpty()

        // Mined words/titles from past transactions matching this category
        val mined = if (trimmed.isNotBlank()) {
            pastFeedEntries.filter { it.category.equals(trimmed, ignoreCase = true) }
                .map { it.title.trim() }
                .filter { it.isNotBlank() }
        } else emptyList()

        return (custom + mined + defaults).distinct()
    }

    // All available category groups
    fun getAllCategoryGroups(context: Context): List<String> {
        val customCats = getCustomWords(context).keys
        return (defaultCategoryWords.keys + customCats).distinct()
    }
}
