package com.example.domain

import android.content.Context
import com.example.domain.catalog.CatalogPreferencesStore
import java.util.Locale

object CategoryRegistry {
    const val TRANSACTION_FEE_CATEGORY = "Transaction Fees"
    const val OTHERS_CATEGORY = "Others"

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
        val store = CatalogPreferencesStore(context)
        val state = store.loadState()
        val deleted = state.deletedStandardCategories
        val filteredBase = baseList.filter { name ->
            val key = CatalogPreferencesStore.categoryKey("EXPENSE", name)
            key !in deleted || name.equals(TRANSACTION_FEE_CATEGORY, ignoreCase = true)
        }
        val savedList = state.expenseCategoryOrder.ifEmpty {
            val prefs = (context.applicationContext ?: context).getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.getString(KEY_EXPENSE_ORDER, null)
                ?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() }
                .orEmpty()
        }
        if (savedList.isEmpty()) return filteredBase
        val matchedCustom = savedList.filter { savedName ->
            filteredBase.any { it.equals(savedName, ignoreCase = true) }
        }
        val remaining = filteredBase.filter { base -> !matchedCustom.any { it.equals(base, ignoreCase = true) } }
        return matchedCustom + remaining
    }

    fun getOrderedIncomeCategories(context: Context? = null): List<String> {
        val baseList = incomeCategories.keys.toList()
        if (context == null) return baseList
        val store = CatalogPreferencesStore(context)
        val state = store.loadState()
        val deleted = state.deletedStandardCategories
        val filteredBase = baseList.filter { name ->
            val key = CatalogPreferencesStore.categoryKey("INCOME", name)
            key !in deleted
        }
        val savedList = state.incomeCategoryOrder.ifEmpty {
            val prefs = (context.applicationContext ?: context).getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.getString(KEY_INCOME_ORDER, null)
                ?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() }
                .orEmpty()
        }
        if (savedList.isEmpty()) return filteredBase
        val matchedCustom = savedList.filter { savedName ->
            filteredBase.any { it.equals(savedName, ignoreCase = true) }
        }
        val remaining = filteredBase.filter { base -> !matchedCustom.any { it.equals(base, ignoreCase = true) } }
        return matchedCustom + remaining
    }

    fun getOrderedSubcategories(category: String, context: Context? = null, type: String = "EXPENSE"): List<String> {
        val baseSubs = getDefaultSubcategories(category)
        if (context == null) return baseSubs
        val store = CatalogPreferencesStore(context)
        val state = store.loadState()
        val catKey = CatalogPreferencesStore.categoryKey(type, category)
        val filteredBase = baseSubs.filter { sub ->
            val subKey = CatalogPreferencesStore.subcategoryKey(type, category, sub)
            subKey !in state.deletedStandardSubcategories
        }
        val savedList = state.subcategoryOrders[catKey].orEmpty().ifEmpty {
            val prefs = (context.applicationContext ?: context).getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.getString(PREFIX_SUB_ORDER + category.trim().lowercase(Locale.ROOT), null)
                ?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() }
                .orEmpty()
        }
        if (savedList.isEmpty()) return filteredBase
        val matchedCustom = savedList.filter { savedSub ->
            filteredBase.any { it.equals(savedSub, ignoreCase = true) }
        }
        val remaining = filteredBase.filter { base -> !matchedCustom.any { it.equals(base, ignoreCase = true) } }
        return matchedCustom + remaining
    }

    fun saveCategoryOrder(context: Context, isExpense: Boolean, order: List<String>) {
        CatalogPreferencesStore(context).saveCategoryOrder(if (isExpense) "EXPENSE" else "INCOME", order)
        val prefs = (context.applicationContext ?: context).getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val key = if (isExpense) KEY_EXPENSE_ORDER else KEY_INCOME_ORDER
        prefs.edit().putString(key, order.joinToString(",")).apply()
    }

    fun saveSubcategoryOrder(context: Context, category: String, order: List<String>, type: String = "EXPENSE") {
        CatalogPreferencesStore(context).saveSubcategoryOrder(type, category, order)
        val prefs = (context.applicationContext ?: context).getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val key = PREFIX_SUB_ORDER + category.trim().lowercase(Locale.ROOT)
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
        val prefs = (context.applicationContext ?: context).getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val key = if (isExpense) KEY_EXPENSE_ORDER else KEY_INCOME_ORDER
        prefs.edit().remove(key).apply()
    }

    fun resetSubcategoryOrder(context: Context, category: String) {
        val prefs = (context.applicationContext ?: context).getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val key = PREFIX_SUB_ORDER + category.trim().lowercase(Locale.ROOT)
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
