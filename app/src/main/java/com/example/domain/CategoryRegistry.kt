package com.example.domain

import android.content.Context

object CategoryRegistry {
    const val TRANSACTION_FEE_CATEGORY = "Transaction Fees"

    // Categories for EXPENSES
    val expenseCategories = mapOf(
        "Food & Beverages" to listOf("Groceries", "Restaurants & Dining", "Coffee & Snacks", "Takeout & Delivery"),
        "Home Utilities" to listOf("Rent & Housing", "Electricity & Gas", "Water & Trash", "Internet & Mobile", "Home Maintenance"),
        "Personal Care" to listOf("Health & Fitness", "Salon & Grooming", "Apparel & Clothes", "Cosmetics & Skincare"),
        "Transportation" to listOf("Fuel & Gas", "Public Transit", "Rideshare & Taxis", "Parking & Tolls", "Auto Maintenance"),
        "Entertainment & Leisure" to listOf("Streaming & Digital", "Movies & Events", "Hobbies & Gaming", "Outings & Travel"),
        TRANSACTION_FEE_CATEGORY to listOf("Transfer Fee", "Payment Fee", "ATM & Cash Out Fee", "Government Levy", "Bank Charge"),
        "Other Expenses" to listOf("Education & Books", "Gifts & Charity", "Medical & Pharmacy", "General Miscellaneous")
    )

    // Categories for INCOME
    val incomeCategories = mapOf(
        "Primary Salary" to listOf("Base Salary", "Overtime Pay", "Commissions"),
        "Bonuses" to listOf("Annual Bonus", "Performance Incentive", "Holiday Stipend"),
        "Side Hustle" to listOf("Freelance Work", "Consulting", "Online Sales & Creator", "Gig Economy"),
        "Other Income" to listOf("Dividends & Interest", "Rental Returns", "Cashback & Rebates", "Gifts & Grants")
    )

    // Categories for OTHER (Investments, Goals, Savings & Debt)
    val otherCategories = mapOf(
        "Investments" to listOf("Index Funds & ETFs", "Equities & Stocks", "Cryptocurrency", "Real Estate"),
        "Goals & Milestones" to listOf("Emergency Reserve", "House Downpayment", "Travel Vault", "Life Milestones"),
        "Debt & Transfers" to listOf("Credit Card Payment", "Student Loan", "Savings Transfer", "Loan Repayment")
    )

    private const val PREFS_NAME = "category_rearrange_prefs"
    private const val KEY_EXPENSE_ORDER = "custom_expense_category_order"
    private const val KEY_INCOME_ORDER = "custom_income_category_order"
    private const val PREFIX_SUB_ORDER = "custom_sub_order_"

    fun getOrderedExpenseCategories(context: Context? = null): List<String> {
        val baseList = expenseCategories.keys.toList()
        if (context == null) return baseList
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_EXPENSE_ORDER, null) ?: return baseList
        val customOrder = saved.split(",").map { it.trim() }.filter { it.isNotBlank() }
        val matchedCustom = customOrder.filter { savedName ->
            baseList.any { it.equals(savedName, ignoreCase = true) }
        }
        val remaining = baseList.filter { base -> !matchedCustom.any { it.equals(base, ignoreCase = true) } }
        return matchedCustom + remaining
    }

    fun getOrderedIncomeCategories(context: Context? = null): List<String> {
        val baseList = incomeCategories.keys.toList()
        if (context == null) return baseList
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_INCOME_ORDER, null) ?: return baseList
        val customOrder = saved.split(",").map { it.trim() }.filter { it.isNotBlank() }
        val matchedCustom = customOrder.filter { savedName ->
            baseList.any { it.equals(savedName, ignoreCase = true) }
        }
        val remaining = baseList.filter { base -> !matchedCustom.any { it.equals(base, ignoreCase = true) } }
        return matchedCustom + remaining
    }

    fun getOrderedSubcategories(category: String, context: Context? = null): List<String> {
        val baseSubs = getDefaultSubcategories(category)
        if (context == null) return baseSubs
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getString(PREFIX_SUB_ORDER + category.trim().lowercase(), null) ?: return baseSubs
        val customOrder = saved.split(",").map { it.trim() }.filter { it.isNotBlank() }
        val matchedCustom = customOrder.filter { savedSub ->
            baseSubs.any { it.equals(savedSub, ignoreCase = true) }
        }
        val remaining = baseSubs.filter { base -> !matchedCustom.any { it.equals(base, ignoreCase = true) } }
        return matchedCustom + remaining
    }

    fun saveCategoryOrder(context: Context, isExpense: Boolean, order: List<String>) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val key = if (isExpense) KEY_EXPENSE_ORDER else KEY_INCOME_ORDER
        prefs.edit().putString(key, order.joinToString(",")).apply()
    }

    fun saveSubcategoryOrder(context: Context, category: String, order: List<String>) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val key = PREFIX_SUB_ORDER + category.trim().lowercase()
        prefs.edit().putString(key, order.joinToString(",")).apply()
    }

    fun moveCategory(context: Context, isExpense: Boolean, categoryName: String, moveUp: Boolean, currentOrder: List<String>): List<String> {
        val list = currentOrder.toMutableList()
        val index = list.indexOfFirst { it.equals(categoryName, ignoreCase = true) }
        if (index == -1) return list
        val targetIndex = if (moveUp) index - 1 else index + 1
        if (targetIndex in 0 until list.size) {
            val item = list.removeAt(index)
            list.add(targetIndex, item)
            saveCategoryOrder(context, isExpense, list)
        }
        return list
    }

    fun moveSubcategory(context: Context, categoryName: String, subName: String, moveUp: Boolean, currentSubs: List<String>): List<String> {
        val list = currentSubs.toMutableList()
        val index = list.indexOfFirst { it.equals(subName, ignoreCase = true) }
        if (index == -1) return list
        val targetIndex = if (moveUp) index - 1 else index + 1
        if (targetIndex in 0 until list.size) {
            val item = list.removeAt(index)
            list.add(targetIndex, item)
            saveSubcategoryOrder(context, categoryName, list)
        }
        return list
    }

    fun resetCategoryOrder(context: Context, isExpense: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val key = if (isExpense) KEY_EXPENSE_ORDER else KEY_INCOME_ORDER
        prefs.edit().remove(key).apply()
    }

    fun resetSubcategoryOrder(context: Context, category: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val key = PREFIX_SUB_ORDER + category.trim().lowercase()
        prefs.edit().remove(key).apply()
    }

    fun getCategoriesForTab(tab: String): Map<String, List<String>> {
        return when (tab) {
            "EXPENSES" -> expenseCategories
            "INCOME" -> incomeCategories
            "OTHER" -> otherCategories
            else -> expenseCategories + incomeCategories + otherCategories
        }
    }

    fun getDefaultSubcategories(category: String): List<String> {
        val trimmed = category.trim()
        val matchKey = expenseCategories.keys.firstOrNull {
            it.equals(trimmed, ignoreCase = true) ||
            it.replace("&", "and").equals(trimmed.replace("&", "and"), ignoreCase = true)
        }
        if (matchKey != null) return expenseCategories[matchKey] ?: listOf("General")

        val incKey = incomeCategories.keys.firstOrNull {
            it.equals(trimmed, ignoreCase = true) ||
            it.replace("&", "and").equals(trimmed.replace("&", "and"), ignoreCase = true)
        }
        if (incKey != null) return incomeCategories[incKey] ?: listOf("General")

        val otherKey = otherCategories.keys.firstOrNull {
            it.equals(trimmed, ignoreCase = true) ||
            it.replace("&", "and").equals(trimmed.replace("&", "and"), ignoreCase = true)
        }
        if (otherKey != null) return otherCategories[otherKey] ?: listOf("General")

        return listOf("General")
    }
}
