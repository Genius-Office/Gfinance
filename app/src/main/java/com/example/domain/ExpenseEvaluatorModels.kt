package com.example.domain

import org.json.JSONArray
import org.json.JSONObject

/**
 * Data models for Visual Evaluator grouping:
 * Groups expenses into "Necessity", "Essentials", "Investments" or user-defined custom groups,
 * and maintains the mapping of expense categories to their designated groups.
 */
data class ExpenseGroup(
    val name: String,
    val colorHex: String,
    val isDefault: Boolean = false,
    val description: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("name", name)
        put("colorHex", colorHex)
        put("isDefault", isDefault)
        put("description", description)
    }

    companion object {
        fun fromJson(obj: JSONObject): ExpenseGroup {
            return ExpenseGroup(
                name = obj.getString("name"),
                colorHex = obj.optString("colorHex", "#FB8C00"),
                isDefault = obj.optBoolean("isDefault", false),
                description = obj.optString("description", "")
            )
        }

        fun defaultGroups(): List<ExpenseGroup> = listOf(
            ExpenseGroup(
                name = "Necessity",
                colorHex = "#E53935", // Coral Red
                isDefault = true,
                description = "Critical survival & living needs (Housing, Groceries, Healthcare, Utilities, Debt)"
            ),
            ExpenseGroup(
                name = "Essentials",
                colorHex = "#FB8C00", // Autumn Orange/Amber
                isDefault = true,
                description = "Important recurring operational expenses (Transport, Education, Data, Work, Maintenance)"
            ),
            ExpenseGroup(
                name = "Investments",
                colorHex = "#00897B", // Deep Emerald Teal
                isDefault = true,
                description = "Wealth acceleration, capital assets, reserves, and compounding funds"
            )
        )

        fun defaultCategoryMapping(): Map<String, String> = mapOf(
            // Necessity mappings
            "Rent & Housing" to "Necessity",
            "Housing" to "Necessity",
            "Rent" to "Necessity",
            "Groceries" to "Necessity",
            "Food" to "Necessity",
            "Food & Beverages" to "Necessity",
            "Electricity & Gas" to "Necessity",
            "Electricity & Utility" to "Necessity",
            "Utility" to "Necessity",
            "Utilities" to "Necessity",
            "Home Utilities" to "Necessity",
            "Water & Trash" to "Necessity",
            "Medical & Pharmacy" to "Necessity",
            "Health & Fitness" to "Necessity",
            "Healthcare" to "Necessity",
            "Medical" to "Necessity",
            "Loan Repayment" to "Necessity",
            "Debt" to "Necessity",
            "Debt & Transfers" to "Necessity",
            "Credit Card Payment" to "Necessity",
            "Domestic Help" to "Necessity",

            // Essentials mappings
            "Transportation" to "Essentials",
            "Public Transit" to "Essentials",
            "Fuel & Gas" to "Essentials",
            "Fuel & Commute" to "Essentials",
            "Rideshare & Taxis" to "Essentials",
            "Internet & Mobile" to "Essentials",
            "Internet Data" to "Essentials",
            "Airtime" to "Essentials",
            "Education & Books" to "Essentials",
            "Books & Learning" to "Essentials",
            "Personal Care" to "Essentials",
            "Apparel & Clothes" to "Essentials",
            "Salon & Grooming" to "Essentials",
            "Entertainment & Leisure" to "Essentials",
            "Dining Out" to "Essentials",
            "Restaurants & Dining" to "Essentials",
            "Coffee & Snacks" to "Essentials",
            "Leisure" to "Essentials",
            "General" to "Essentials",
            "Other Expenses" to "Essentials",
            "Godly staffs" to "Essentials",
            "College & Workplace" to "Essentials",

            // Investments mappings
            "Investments" to "Investments",
            "Index Funds & ETFs" to "Investments",
            "Emergency Reserve" to "Investments",
            "Savings" to "Investments",
            "Equities & Stocks" to "Investments",
            "Cryptocurrency" to "Investments",
            "Real Estate" to "Investments",
            "Goals & Milestones" to "Investments"
        )

        fun encodeGroups(list: List<ExpenseGroup>): String {
            val array = JSONArray()
            list.forEach { array.put(it.toJson()) }
            return array.toString()
        }

        fun decodeGroups(json: String?): List<ExpenseGroup> {
            if (json.isNullOrBlank()) return defaultGroups()
            return try {
                val array = JSONArray(json)
                val list = mutableListOf<ExpenseGroup>()
                for (i in 0 until array.length()) {
                    list.add(fromJson(array.getJSONObject(i)))
                }
                if (list.isEmpty()) defaultGroups() else list
            } catch (e: Exception) {
                defaultGroups()
            }
        }

        fun encodeCategoryMap(map: Map<String, String>): String {
            val obj = JSONObject()
            map.forEach { (k, v) -> obj.put(k, v) }
            return obj.toString()
        }

        fun decodeCategoryMap(json: String?): Map<String, String> {
            val defaults = defaultCategoryMapping().toMutableMap()
            if (json.isNullOrBlank()) return defaults
            return try {
                val obj = JSONObject(json)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    defaults[key] = obj.getString(key)
                }
                defaults
            } catch (e: Exception) {
                defaults
            }
        }
    }
}

/**
 * Represents the computed visual evaluation for an individual expense within a group.
 */
data class GroupExpenseItem(
    val category: String,
    val amount: Double,
    val percentageOfGroup: Float,
    val percentageOfTotalExpenses: Float,
    val transactionCount: Int
)

/**
 * Represents the computed visual evaluation for a whole group.
 */
data class EvaluatedGroupData(
    val group: ExpenseGroup,
    val totalAmount: Double,
    val percentageOfTotalExpenses: Float,
    val expenses: List<GroupExpenseItem>
)
