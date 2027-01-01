package com.example.domain.catalog

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Persistent on-device store for Accounts & Categories visual metadata (icon, colour, hidden state),
 * sort orders (accounts, expense categories, income categories, and sub-categories per parent),
 * and suppressed built-in defaults (when a user deletes or renames a standard category/sub-category).
 *
 * Uses JSON serialization (safe for names containing commas) and participates in full backup & restore.
 */
class CatalogPreferencesStore(context: Context) {

    private val appContext: Context = context.applicationContext ?: context
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    companion object {
        private const val PREFS_NAME = "gfinance_catalog_prefs_v1"
        private const val KEY_STATE_JSON = "catalog_state_json"

        fun normalizeKey(raw: String): String =
            raw.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)

        fun cleanDisplayName(raw: String): String =
            raw.trim().replace(Regex("\\s+"), " ")

        fun categoryKey(type: String, categoryName: String): String =
            "${type.trim().uppercase(Locale.ROOT)}|${normalizeKey(categoryName)}"

        fun subcategoryKey(type: String, parentCategory: String, subcategoryName: String): String =
            "${type.trim().uppercase(Locale.ROOT)}|${normalizeKey(parentCategory)}|${normalizeKey(subcategoryName)}"
    }

    data class CatalogPreferencesState(
        val accountOrderIds: List<Long> = emptyList(),
        val accountOrderNames: List<String> = emptyList(),
        val accountSortMode: AccountSortMode = AccountSortMode.MY_ORDER,
        val expenseCategoryOrder: List<String> = emptyList(),
        val incomeCategoryOrder: List<String> = emptyList(),
        val subcategoryOrders: Map<String, List<String>> = emptyMap(), // key: categoryKey(type, parent)
        val categoryMeta: Map<String, CatalogVisualMetadata> = emptyMap(), // key: categoryKey(type, name)
        val subcategoryMeta: Map<String, CatalogVisualMetadata> = emptyMap(), // key: subcategoryKey(type, parent, sub)
        val deletedStandardCategories: Set<String> = emptySet(), // key: categoryKey(type, name)
        val deletedStandardSubcategories: Set<String> = emptySet(), // key: subcategoryKey(type, parent, sub)
        val userRenamedStarterIds: Set<String> = emptySet() // fixed starter IDs renamed by user (never overwritten on language switch)
    ) {
        fun toJson(): JSONObject = JSONObject().apply {
            put("accountOrderIds", JSONArray(accountOrderIds))
            put("accountOrderNames", JSONArray(accountOrderNames))
            put("accountSortMode", accountSortMode.id)
            put("expenseCategoryOrder", JSONArray(expenseCategoryOrder))
            put("incomeCategoryOrder", JSONArray(incomeCategoryOrder))

            val subOrderObj = JSONObject()
            subcategoryOrders.forEach { (k, list) ->
                subOrderObj.put(k, JSONArray(list))
            }
            put("subcategoryOrders", subOrderObj)

            val catMetaObj = JSONObject()
            categoryMeta.forEach { (k, m) ->
                catMetaObj.put(k, JSONObject().apply {
                    put("iconKey", m.iconKey)
                    put("colorHex", m.colorHex)
                    put("isHidden", m.isHidden)
                })
            }
            put("categoryMeta", catMetaObj)

            val subMetaObj = JSONObject()
            subcategoryMeta.forEach { (k, m) ->
                subMetaObj.put(k, JSONObject().apply {
                    put("iconKey", m.iconKey)
                    put("colorHex", m.colorHex)
                    put("isHidden", m.isHidden)
                })
            }
            put("subcategoryMeta", subMetaObj)

            put("deletedStandardCategories", JSONArray(deletedStandardCategories.toList()))
            put("deletedStandardSubcategories", JSONArray(deletedStandardSubcategories.toList()))
            put("userRenamedStarterIds", JSONArray(userRenamedStarterIds.toList()))
        }

        companion object {
            fun fromJson(obj: JSONObject?): CatalogPreferencesState {
                if (obj == null) return CatalogPreferencesState()

                fun readStringList(arr: JSONArray?): List<String> {
                    if (arr == null) return emptyList()
                    return (0 until arr.length()).mapNotNull { i ->
                        arr.optString(i)?.takeIf { it.isNotBlank() }
                    }
                }

                fun readLongList(arr: JSONArray?): List<Long> {
                    if (arr == null) return emptyList()
                    return (0 until arr.length()).mapNotNull { i ->
                        val v = arr.optLong(i, Long.MIN_VALUE)
                        if (v != Long.MIN_VALUE && v > 0L) v else null
                    }
                }

                val subOrders = linkedMapOf<String, List<String>>()
                obj.optJSONObject("subcategoryOrders")?.let { subObj ->
                    val keys = subObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        subOrders[k] = readStringList(subObj.optJSONArray(k))
                    }
                }

                fun readMetaMap(metaObj: JSONObject?): Map<String, CatalogVisualMetadata> {
                    if (metaObj == null) return emptyMap()
                    val map = linkedMapOf<String, CatalogVisualMetadata>()
                    val keys = metaObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val item = metaObj.optJSONObject(k) ?: continue
                        map[k] = CatalogVisualMetadata(
                            iconKey = item.optString("iconKey", ""),
                            colorHex = item.optString("colorHex", ""),
                            isHidden = item.optBoolean("isHidden", false)
                        )
                    }
                    return map
                }

                return CatalogPreferencesState(
                    accountOrderIds = readLongList(obj.optJSONArray("accountOrderIds")),
                    accountOrderNames = readStringList(obj.optJSONArray("accountOrderNames")),
                    accountSortMode = AccountSortMode.fromId(obj.optString("accountSortMode", AccountSortMode.MY_ORDER.id)),
                    expenseCategoryOrder = readStringList(obj.optJSONArray("expenseCategoryOrder")),
                    incomeCategoryOrder = readStringList(obj.optJSONArray("incomeCategoryOrder")),
                    subcategoryOrders = subOrders,
                    categoryMeta = readMetaMap(obj.optJSONObject("categoryMeta")),
                    subcategoryMeta = readMetaMap(obj.optJSONObject("subcategoryMeta")),
                    deletedStandardCategories = readStringList(obj.optJSONArray("deletedStandardCategories")).toSet(),
                    deletedStandardSubcategories = readStringList(obj.optJSONArray("deletedStandardSubcategories")).toSet(),
                    userRenamedStarterIds = readStringList(obj.optJSONArray("userRenamedStarterIds")).toSet()
                )
            }
        }
    }

    @Synchronized
    fun loadState(): CatalogPreferencesState {
        val raw = prefs.getString(KEY_STATE_JSON, null) ?: return CatalogPreferencesState()
        return runCatching { CatalogPreferencesState.fromJson(JSONObject(raw)) }
            .getOrDefault(CatalogPreferencesState())
    }

    @Synchronized
    fun saveState(state: CatalogPreferencesState) {
        prefs.edit().putString(KEY_STATE_JSON, state.toJson().toString()).apply()
    }

    @Synchronized
    fun updateState(transform: CatalogPreferencesState.() -> CatalogPreferencesState): CatalogPreferencesState {
        val updated = loadState().transform()
        saveState(updated)
        return updated
    }

    @Synchronized
    fun exportJson(): JSONObject = loadState().toJson()

    @Synchronized
    fun importJson(json: JSONObject?): CatalogPreferencesState {
        val parsed = CatalogPreferencesState.fromJson(json)
        saveState(parsed)
        return parsed
    }

    @Synchronized
    fun exportJsonString(): String = exportJson().toString()

    @Synchronized
    fun restoreJsonString(raw: String?) {
        if (raw.isNullOrBlank()) {
            saveState(CatalogPreferencesState())
            return
        }
        runCatching { importJson(JSONObject(raw)) }
    }

    fun getCategoryMeta(type: String, name: String): CatalogVisualMetadata {
        val state = loadState()
        return state.categoryMeta[categoryKey(type, name)] ?: CatalogVisualMetadata()
    }

    fun getSubcategoryMeta(type: String, parent: String, sub: String): CatalogVisualMetadata {
        val state = loadState()
        return state.subcategoryMeta[subcategoryKey(type, parent, sub)] ?: CatalogVisualMetadata()
    }

    fun setAccountOrder(ids: List<Long>, names: List<String>) {
        updateState {
            copy(accountOrderIds = ids, accountOrderNames = names)
        }
    }

    fun setAccountSortMode(mode: AccountSortMode) {
        updateState {
            copy(accountSortMode = mode)
        }
    }

    fun getAccountSortMode(): AccountSortMode = loadState().accountSortMode

    fun saveCategoryOrder(type: String, order: List<String>) {
        val upper = type.trim().uppercase(Locale.ROOT)
        updateState {
            if (upper == "INCOME") copy(incomeCategoryOrder = order)
            else copy(expenseCategoryOrder = order)
        }
    }

    fun saveSubcategoryOrder(type: String, parentCategory: String, order: List<String>) {
        val key = categoryKey(type, parentCategory)
        updateState {
            copy(subcategoryOrders = subcategoryOrders + (key to order))
        }
    }

    fun setCategoryHidden(type: String, name: String, hidden: Boolean) {
        val key = categoryKey(type, name)
        updateState {
            val current = categoryMeta[key] ?: CatalogVisualMetadata()
            copy(categoryMeta = categoryMeta + (key to current.copy(isHidden = hidden)))
        }
    }

    fun setSubcategoryHidden(type: String, parent: String, sub: String, hidden: Boolean) {
        val key = subcategoryKey(type, parent, sub)
        updateState {
            val current = subcategoryMeta[key] ?: CatalogVisualMetadata()
            copy(subcategoryMeta = subcategoryMeta + (key to current.copy(isHidden = hidden)))
        }
    }

    fun setCategoryVisuals(type: String, name: String, iconKey: String, colorHex: String) {
        val key = categoryKey(type, name)
        updateState {
            val current = categoryMeta[key] ?: CatalogVisualMetadata()
            copy(categoryMeta = categoryMeta + (key to current.copy(iconKey = iconKey, colorHex = colorHex)))
        }
    }

    fun setSubcategoryVisuals(type: String, parent: String, sub: String, iconKey: String, colorHex: String) {
        val key = subcategoryKey(type, parent, sub)
        updateState {
            val current = subcategoryMeta[key] ?: CatalogVisualMetadata()
            copy(subcategoryMeta = subcategoryMeta + (key to current.copy(iconKey = iconKey, colorHex = colorHex)))
        }
    }

    fun markStarterIdUserRenamed(starterId: String) {
        if (starterId.isBlank()) return
        updateState {
            copy(userRenamedStarterIds = userRenamedStarterIds + starterId)
        }
    }

    fun clearAll() {
        saveState(CatalogPreferencesState())
    }
}
