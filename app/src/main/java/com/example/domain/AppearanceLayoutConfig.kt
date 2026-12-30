package com.example.domain

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * Stable identifiers for every customizable dashboard card and feature shortcut.
 */
enum class DashboardItemId(
    val id: String,
    val label: String,
    val description: String,
    val isShortcut: Boolean = false,
    val defaultVisible: Boolean = true
) {
    EXECUTIVE_SUMMARY(
        id = "executive_summary",
        label = "Summary & Balance",
        description = "Total balance, income, expenses and quick actions",
        isShortcut = false,
        defaultVisible = true
    ),
    BUDGET_ALERTS(
        id = "budget_alerts",
        label = "Budget Alerts",
        description = "Active overspend and pacing warnings",
        isShortcut = false,
        defaultVisible = true
    ),
    SPENDING_CHART(
        id = "spending_chart",
        label = "Spending Chart & Breakdown",
        description = "Weekly trend line and category breakdown",
        isShortcut = false,
        defaultVisible = true
    ),
    INCOME_EVALUATOR(
        id = "income_evaluator",
        label = "Income Frameworks",
        description = "Track spending targets against income rules",
        isShortcut = false,
        defaultVisible = true
    ),
    HABITS(
        id = "habits",
        label = "Daily Habits",
        description = "Streak summary and today's money habits",
        isShortcut = false,
        defaultVisible = true
    ),
    GOALS(
        id = "goals",
        label = "Savings Goals",
        description = "Progress cards for active savings targets",
        isShortcut = false,
        defaultVisible = true
    ),
    REMINDERS(
        id = "reminders",
        label = "Reminders & Progress",
        description = "Upcoming bills, scheduled items and monthly progress",
        isShortcut = false,
        defaultVisible = true
    ),
    SHORTCUT_PLANNER(
        id = "shortcut_planner",
        label = "Planner Shortcut",
        description = "Quick jump card to Planner & Journal",
        isShortcut = true,
        defaultVisible = false
    ),
    SHORTCUT_ADVISORY(
        id = "shortcut_advisory",
        label = "AI Advisory Shortcut",
        description = "Quick jump card to AI Advisory",
        isShortcut = true,
        defaultVisible = false
    ),
    SHORTCUT_RECORDS(
        id = "shortcut_records",
        label = "Records Shortcut",
        description = "Quick jump card to transaction records",
        isShortcut = true,
        defaultVisible = false
    ),
    SHORTCUT_BUDGETS(
        id = "shortcut_budgets",
        label = "Budgets Shortcut",
        description = "Quick jump card to monthly budgets",
        isShortcut = true,
        defaultVisible = false
    );

    companion object {
        val defaultOrderIds: List<String> = entries.map { it.id }

        fun fromId(id: String): DashboardItemId? =
            entries.firstOrNull { it.id == id }

        fun normalizeOrder(rawOrder: List<String>): List<String> {
            val valid = rawOrder.filter { fromId(it) != null }.distinct()
            val missing = defaultOrderIds.filter { it !in valid }
            return valid + missing
        }
    }
}

/**
 * Persisted settings for bottom navigation layout (5, 6, or 7 tabs).
 * Default is 5 tabs, keeping Planner and AI Advisory in the top bar.
 */
data class AppearanceLayoutConfig(
    val bottomTabCount: Int = DEFAULT_TAB_COUNT
) {
    val normalizedTabCount: Int
        get() = bottomTabCount.coerceIn(5, 7)

    val showPlannerTab: Boolean
        get() = normalizedTabCount >= 6

    val showAdvisoryTab: Boolean
        get() = normalizedTabCount >= 7

    fun toJson(): JSONObject = JSONObject().apply {
        put("bottomTabCount", normalizedTabCount)
    }

    companion object {
        const val DEFAULT_TAB_COUNT = 5
        const val MIN_TAB_COUNT = 5
        const val MAX_TAB_COUNT = 7

        fun fromJson(obj: JSONObject?): AppearanceLayoutConfig {
            if (obj == null) return AppearanceLayoutConfig()
            val count = obj.optInt("bottomTabCount", DEFAULT_TAB_COUNT).coerceIn(MIN_TAB_COUNT, MAX_TAB_COUNT)
            return AppearanceLayoutConfig(bottomTabCount = count)
        }
    }
}

class AppearanceLayoutPreferences(context: Context) {

    private val appContext: Context = context.applicationContext ?: context
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): AppearanceLayoutConfig {
        val count = prefs.getInt(KEY_BOTTOM_TAB_COUNT, AppearanceLayoutConfig.DEFAULT_TAB_COUNT)
            .coerceIn(AppearanceLayoutConfig.MIN_TAB_COUNT, AppearanceLayoutConfig.MAX_TAB_COUNT)
        return AppearanceLayoutConfig(bottomTabCount = count)
    }

    fun save(config: AppearanceLayoutConfig) {
        prefs.edit()
            .putInt(KEY_BOTTOM_TAB_COUNT, config.normalizedTabCount)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "appearance_layout_prefs"
        private const val KEY_BOTTOM_TAB_COUNT = "bottom_tab_count"
    }
}

fun JSONArray?.toStringList(): List<String> {
    if (this == null) return emptyList()
    val out = mutableListOf<String>()
    for (i in 0 until length()) {
        val value = optString(i)
        if (value.isNotBlank()) out.add(value)
    }
    return out
}

fun List<String>.toJsonArray(): JSONArray {
    val arr = JSONArray()
    forEach { arr.put(it) }
    return arr
}
