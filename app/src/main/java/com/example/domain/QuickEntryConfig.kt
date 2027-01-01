package com.example.domain

import android.content.Context
import com.example.data.local.AccountEntity
import com.example.domain.catalog.CatalogCategoryItem
import com.example.domain.catalog.CatalogPreferencesStore
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Persistent on-device settings for Quick Entry & Home Screen Widget
 * (Settings -> Data Entry Settings -> Quick Entry).
 *
 * Hiding or reordering an item here affects ONLY Quick Entry and the widget,
 * never the normal entry form or main Accounts & Categories catalog.
 */
data class QuickEntryConfig(
    val autoIncludeNewItems: Boolean = true,
    val hiddenAccountKeys: Set<String> = emptySet(),
    val knownAccountKeys: Set<String> = emptySet(),
    val hiddenExpenseCategories: Set<String> = emptySet(),
    val knownExpenseCategories: Set<String> = emptySet(),
    val hiddenIncomeCategories: Set<String> = emptySet(),
    val knownIncomeCategories: Set<String> = emptySet(),
    val hiddenSubcategories: Set<String> = emptySet(), // key: "TYPE|parent|sub"
    val knownSubcategories: Set<String> = emptySet(),
    val hasCustomAccountOrder: Boolean = false,
    val accountOrderKeys: List<String> = emptyList(),
    val expenseCategoryOrder: List<String> = emptyList(),
    val incomeCategoryOrder: List<String> = emptyList(),
    val subcategoryOrders: Map<String, List<String>> = emptyMap(), // key: "TYPE|parent"
    val defaultAccountKey: String = "",
    val defaultToAccountKey: String = "",
    val defaultExpenseCategory: String = "",
    val defaultExpenseSubcategory: String = "",
    val defaultIncomeCategory: String = "",
    val defaultIncomeSubcategory: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("autoIncludeNewItems", autoIncludeNewItems)
        put("hiddenAccountKeys", JSONArray(hiddenAccountKeys.toList()))
        put("knownAccountKeys", JSONArray(knownAccountKeys.toList()))
        put("hiddenExpenseCategories", JSONArray(hiddenExpenseCategories.toList()))
        put("knownExpenseCategories", JSONArray(knownExpenseCategories.toList()))
        put("hiddenIncomeCategories", JSONArray(hiddenIncomeCategories.toList()))
        put("knownIncomeCategories", JSONArray(knownIncomeCategories.toList()))
        put("hiddenSubcategories", JSONArray(hiddenSubcategories.toList()))
        put("knownSubcategories", JSONArray(knownSubcategories.toList()))
        put("hasCustomAccountOrder", hasCustomAccountOrder)
        put("accountOrderKeys", JSONArray(accountOrderKeys))
        put("expenseCategoryOrder", JSONArray(expenseCategoryOrder))
        put("incomeCategoryOrder", JSONArray(incomeCategoryOrder))
        val subObj = JSONObject()
        subcategoryOrders.forEach { (k, v) -> subObj.put(k, JSONArray(v)) }
        put("subcategoryOrders", subObj)
        put("defaultAccountKey", defaultAccountKey)
        put("defaultToAccountKey", defaultToAccountKey)
        put("defaultExpenseCategory", defaultExpenseCategory)
        put("defaultExpenseSubcategory", defaultExpenseSubcategory)
        put("defaultIncomeCategory", defaultIncomeCategory)
        put("defaultIncomeSubcategory", defaultIncomeSubcategory)
    }

    companion object {
        fun accountStableKey(account: AccountEntity): String {
            val src = account.sourceId?.trim()
            return if (!src.isNullOrBlank()) "src:$src"
            else "name:${CatalogPreferencesStore.normalizeKey(account.name)}"
        }

        fun categoryKey(name: String): String = CatalogPreferencesStore.normalizeKey(name)

        fun subcategoryKey(type: String, parent: String, sub: String): String =
            CatalogPreferencesStore.subcategoryKey(type, parent, sub)

        fun parentSubOrderKey(type: String, parent: String): String =
            CatalogPreferencesStore.categoryKey(type, parent)

        fun fromJson(obj: JSONObject?): QuickEntryConfig {
            if (obj == null) return QuickEntryConfig()

            fun readStrings(arr: JSONArray?): List<String> {
                if (arr == null) return emptyList()
                return (0 until arr.length()).mapNotNull { i ->
                    arr.optString(i)?.takeIf { it.isNotBlank() }
                }
            }

            val subOrders = linkedMapOf<String, List<String>>()
            obj.optJSONObject("subcategoryOrders")?.let { subObj ->
                val keys = subObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    subOrders[k] = readStrings(subObj.optJSONArray(k))
                }
            }

            return QuickEntryConfig(
                autoIncludeNewItems = obj.optBoolean("autoIncludeNewItems", true),
                hiddenAccountKeys = readStrings(obj.optJSONArray("hiddenAccountKeys")).toSet(),
                knownAccountKeys = readStrings(obj.optJSONArray("knownAccountKeys")).toSet(),
                hiddenExpenseCategories = readStrings(obj.optJSONArray("hiddenExpenseCategories")).toSet(),
                knownExpenseCategories = readStrings(obj.optJSONArray("knownExpenseCategories")).toSet(),
                hiddenIncomeCategories = readStrings(obj.optJSONArray("hiddenIncomeCategories")).toSet(),
                knownIncomeCategories = readStrings(obj.optJSONArray("knownIncomeCategories")).toSet(),
                hiddenSubcategories = readStrings(obj.optJSONArray("hiddenSubcategories")).toSet(),
                knownSubcategories = readStrings(obj.optJSONArray("knownSubcategories")).toSet(),
                hasCustomAccountOrder = obj.optBoolean("hasCustomAccountOrder", false),
                accountOrderKeys = readStrings(obj.optJSONArray("accountOrderKeys")),
                expenseCategoryOrder = readStrings(obj.optJSONArray("expenseCategoryOrder")),
                incomeCategoryOrder = readStrings(obj.optJSONArray("incomeCategoryOrder")),
                subcategoryOrders = subOrders,
                defaultAccountKey = obj.optString("defaultAccountKey", ""),
                defaultToAccountKey = obj.optString("defaultToAccountKey", ""),
                defaultExpenseCategory = obj.optString("defaultExpenseCategory", ""),
                defaultExpenseSubcategory = obj.optString("defaultExpenseSubcategory", ""),
                defaultIncomeCategory = obj.optString("defaultIncomeCategory", ""),
                defaultIncomeSubcategory = obj.optString("defaultIncomeSubcategory", "")
            )
        }
    }
}

/**
 * Pure filtering, ordering, and safety enforcement helpers for Quick Entry & Widget.
 */
object QuickEntryFilterEngine {

    fun isAccountAllowed(account: AccountEntity, config: QuickEntryConfig): Boolean {
        if (account.isHidden) return false
        val key = QuickEntryConfig.accountStableKey(account)
        if (key in config.hiddenAccountKeys) return false
        if (!config.autoIncludeNewItems && config.knownAccountKeys.isNotEmpty() && key !in config.knownAccountKeys) {
            return false
        }
        return true
    }

    /**
     * Filters and orders accounts for Quick Entry & Widget.
     * - Globally hidden accounts are always excluded.
     * - Enforces at least one visible account if any active account exists.
     * - Uses Quick Entry's custom drag order when [QuickEntryConfig.hasCustomAccountOrder] is true;
     *   otherwise preserves [sortedGlobalAccounts]'s order (which already applies global AccountSortMode).
     */
    fun resolveQuickEntryAccounts(
        sortedGlobalAccounts: List<AccountEntity>,
        config: QuickEntryConfig
    ): List<AccountEntity> {
        val visibleGlobal = sortedGlobalAccounts.filter { !it.isHidden }
        if (visibleGlobal.isEmpty()) return emptyList()

        val allowed = visibleGlobal.filter { isAccountAllowed(it, config) }
            .ifEmpty { listOf(visibleGlobal.first()) }

        if (!config.hasCustomAccountOrder || config.accountOrderKeys.isEmpty()) {
            return allowed
        }

        val indexByKey = config.accountOrderKeys.withIndex().associate { (idx, k) -> k to idx }
        return allowed.sortedWith(
            compareBy<AccountEntity> { indexByKey[QuickEntryConfig.accountStableKey(it)] ?: Int.MAX_VALUE }
                .thenBy { visibleGlobal.indexOf(it) }
        )
    }

    fun isCategoryAllowed(type: String, category: CatalogCategoryItem, config: QuickEntryConfig): Boolean {
        if (category.isHidden) return false
        val isIncome = type.equals("INCOME", ignoreCase = true)
        val key = QuickEntryConfig.categoryKey(category.name)
        val hiddenSet = if (isIncome) config.hiddenIncomeCategories else config.hiddenExpenseCategories
        val knownSet = if (isIncome) config.knownIncomeCategories else config.knownExpenseCategories
        if (key in hiddenSet) return false
        if (!config.autoIncludeNewItems && knownSet.isNotEmpty() && key !in knownSet) return false
        return true
    }

    fun isSubcategoryAllowed(type: String, parentName: String, subName: String, isGloballyHidden: Boolean, config: QuickEntryConfig): Boolean {
        if (isGloballyHidden) return false
        val key = QuickEntryConfig.subcategoryKey(type, parentName, subName)
        if (key in config.hiddenSubcategories) return false
        if (!config.autoIncludeNewItems && config.knownSubcategories.isNotEmpty() && key !in config.knownSubcategories) {
            return false
        }
        return true
    }

    /**
     * Filters and orders categories & their sub-categories for Quick Entry & Widget.
     * - Expense entries receive only EXPENSE categories; income entries receive only INCOME categories.
     * - Sub-categories appear strictly under their parent category.
     * - Always keeps at least one category of the requested type.
     */
    fun resolveQuickEntryCategories(
        type: String,
        globalCategories: List<CatalogCategoryItem>,
        config: QuickEntryConfig
    ): List<CatalogCategoryItem> {
        val upper = type.trim().uppercase(Locale.ROOT)
        val isIncome = upper == "INCOME"
        val visibleGlobal = globalCategories.filter { !it.isHidden && it.type.equals(upper, ignoreCase = true) }
        if (visibleGlobal.isEmpty()) return emptyList()

        val allowed = visibleGlobal.filter { isCategoryAllowed(upper, it, config) }
            .ifEmpty { listOf(visibleGlobal.first()) }

        val customOrder = if (isIncome) config.incomeCategoryOrder else config.expenseCategoryOrder
        val orderIdx = customOrder.withIndex().associate { (i, name) -> QuickEntryConfig.categoryKey(name) to i }

        val orderedCats = if (orderIdx.isEmpty()) {
            allowed
        } else {
            allowed.sortedWith(
                compareBy<CatalogCategoryItem> { orderIdx[QuickEntryConfig.categoryKey(it.name)] ?: Int.MAX_VALUE }
                    .thenBy { visibleGlobal.indexOf(it) }
            )
        }

        return orderedCats.map { cat ->
            val allowedSubs = cat.subcategories.filter { sub ->
                isSubcategoryAllowed(upper, cat.name, sub.name, sub.isHidden, config)
            }
            val subOrderKey = QuickEntryConfig.parentSubOrderKey(upper, cat.name)
            val subOrder = config.subcategoryOrders[subOrderKey].orEmpty()
            val subIdx = subOrder.withIndex().associate { (i, s) -> QuickEntryConfig.categoryKey(s) to i }
            val orderedSubs = if (subIdx.isEmpty()) {
                allowedSubs
            } else {
                allowedSubs.sortedWith(
                    compareBy { subIdx[QuickEntryConfig.categoryKey(it.name)] ?: Int.MAX_VALUE }
                )
            }
            cat.copy(subcategories = orderedSubs)
        }
    }

    /**
     * Checks whether toggling an account off would leave zero accounts enabled in Quick Entry.
     */
    fun canHideAccount(
        account: AccountEntity,
        visibleGlobalAccounts: List<AccountEntity>,
        config: QuickEntryConfig
    ): Boolean {
        val currentAllowed = visibleGlobalAccounts.filter { isAccountAllowed(it, config) }
        val key = QuickEntryConfig.accountStableKey(account)
        return currentAllowed.any { QuickEntryConfig.accountStableKey(it) != key }
    }

    /**
     * Checks whether toggling a category off would leave zero categories of that type enabled in Quick Entry.
     */
    fun canHideCategory(
        type: String,
        category: CatalogCategoryItem,
        visibleGlobalCategories: List<CatalogCategoryItem>,
        config: QuickEntryConfig
    ): Boolean {
        val currentAllowed = visibleGlobalCategories.filter { isCategoryAllowed(type, it, config) }
        val key = QuickEntryConfig.categoryKey(category.name)
        return currentAllowed.any { QuickEntryConfig.categoryKey(it.name) != key }
    }

    fun selectAll(
        accounts: List<AccountEntity>,
        expenseCategories: List<CatalogCategoryItem>,
        incomeCategories: List<CatalogCategoryItem>,
        current: QuickEntryConfig
    ): QuickEntryConfig {
        val accKeys = accounts.filter { !it.isHidden }.map { QuickEntryConfig.accountStableKey(it) }.toSet()
        val expKeys = expenseCategories.filter { !it.isHidden }.map { QuickEntryConfig.categoryKey(it.name) }.toSet()
        val incKeys = incomeCategories.filter { !it.isHidden }.map { QuickEntryConfig.categoryKey(it.name) }.toSet()
        val subKeys = buildSet {
            expenseCategories.filter { !it.isHidden }.forEach { c ->
                c.subcategories.filter { !it.isHidden }.forEach { s ->
                    add(QuickEntryConfig.subcategoryKey("EXPENSE", c.name, s.name))
                }
            }
            incomeCategories.filter { !it.isHidden }.forEach { c ->
                c.subcategories.filter { !it.isHidden }.forEach { s ->
                    add(QuickEntryConfig.subcategoryKey("INCOME", c.name, s.name))
                }
            }
        }
        return current.copy(
            hiddenAccountKeys = emptySet(),
            knownAccountKeys = accKeys,
            hiddenExpenseCategories = emptySet(),
            knownExpenseCategories = expKeys,
            hiddenIncomeCategories = emptySet(),
            knownIncomeCategories = incKeys,
            hiddenSubcategories = emptySet(),
            knownSubcategories = subKeys
        )
    }

    fun snapshotKnownItems(
        accounts: List<AccountEntity>,
        expenseCategories: List<CatalogCategoryItem>,
        incomeCategories: List<CatalogCategoryItem>,
        current: QuickEntryConfig
    ): QuickEntryConfig {
        val accKeys = accounts.filter { !it.isHidden }.map { QuickEntryConfig.accountStableKey(it) }.toSet()
        val expKeys = expenseCategories.filter { !it.isHidden }.map { QuickEntryConfig.categoryKey(it.name) }.toSet()
        val incKeys = incomeCategories.filter { !it.isHidden }.map { QuickEntryConfig.categoryKey(it.name) }.toSet()
        val subKeys = buildSet {
            expenseCategories.filter { !it.isHidden }.forEach { c ->
                c.subcategories.filter { !it.isHidden }.forEach { s ->
                    add(QuickEntryConfig.subcategoryKey("EXPENSE", c.name, s.name))
                }
            }
            incomeCategories.filter { !it.isHidden }.forEach { c ->
                c.subcategories.filter { !it.isHidden }.forEach { s ->
                    add(QuickEntryConfig.subcategoryKey("INCOME", c.name, s.name))
                }
            }
        }
        return current.copy(
            knownAccountKeys = accKeys,
            knownExpenseCategories = expKeys,
            knownIncomeCategories = incKeys,
            knownSubcategories = subKeys
        )
    }
}

/**
 * SharedPreferences store for [QuickEntryConfig]. Participates in full JSON backup & restore.
 */
object QuickEntryPreferences {
    private const val PREFS_NAME = "quick_entry_settings_prefs_v1"
    private const val KEY_JSON = "quick_entry_config_json"

    @Synchronized
    fun load(context: Context): QuickEntryConfig {
        return try {
            val prefs = (context.applicationContext ?: context).getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val raw = prefs.getString(KEY_JSON, null)
            if (raw.isNullOrBlank()) QuickEntryConfig()
            else QuickEntryConfig.fromJson(JSONObject(raw))
        } catch (_: Exception) {
            QuickEntryConfig()
        }
    }

    @Synchronized
    fun save(context: Context, config: QuickEntryConfig) {
        val prefs = (context.applicationContext ?: context).getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_JSON, config.toJson().toString()).apply()
    }

    @Synchronized
    fun reset(context: Context): QuickEntryConfig {
        val fresh = QuickEntryConfig()
        save(context, fresh)
        return fresh
    }

    @Synchronized
    fun exportJson(context: Context): JSONObject = load(context).toJson()

    @Synchronized
    fun importJson(context: Context, json: JSONObject?): QuickEntryConfig {
        val parsed = QuickEntryConfig.fromJson(json)
        save(context, parsed)
        return parsed
    }
}
