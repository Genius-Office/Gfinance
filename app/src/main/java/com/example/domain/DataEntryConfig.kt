package com.example.domain

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Optional fields on transaction entry screens whose visibility and order
 * can be customized from Settings → Data Entry Settings.
 *
 * Amount, Account, and Category are required and always remain visible.
 */
enum class OptionalEntryField(
    val id: String,
    val label: String,
    val description: String
) {
    DESCRIPTION(
        id = "DESCRIPTION",
        label = "Description",
        description = "Short item name or merchant label"
    ),
    NOTE(
        id = "NOTE",
        label = "Note",
        description = "Extra details or memo for the entry"
    ),
    RECURRENCE(
        id = "RECURRENCE",
        label = "Recurrence",
        description = "Repeat schedule for regular entries"
    ),
    RECEIPT(
        id = "RECEIPT",
        label = "Receipt photo",
        description = "Attach a receipt image from camera or gallery"
    );

    companion object {
        val defaultOrder: List<OptionalEntryField> = listOf(
            DESCRIPTION,
            NOTE,
            RECEIPT,
            RECURRENCE
        )

        fun fromId(raw: String): OptionalEntryField? =
            entries.firstOrNull { it.id.equals(raw.trim(), ignoreCase = true) }
    }
}

/**
 * Persistent on-device configuration for faster transaction entry and Group Recording.
 * All data stays strictly on the device and is included in settings backup/restore.
 */
data class DataEntryConfig(
    val fieldOrder: List<OptionalEntryField> = OptionalEntryField.defaultOrder,
    val visibleFields: Set<OptionalEntryField> = DEFAULT_VISIBLE_FIELDS,
    val defaultAccountId: Long = 0L,
    val defaultCategory: String = "",
    val defaultEntryType: String = "EXPENSE", // "EXPENSE", "INCOME", "TRANSFER"
    val suggestionsEnabled: Boolean = true,
    val suggestDescriptions: Boolean = true,
    val suggestCategories: Boolean = true,
    val suggestAccounts: Boolean = true,
    val suggestAmounts: Boolean = true,
    val showPickerQuickSuggestions: Boolean = true, // Last used & Most used sections in pickers
    val quickAmounts: List<Long> = DEFAULT_QUICK_AMOUNTS,
    val groupRecordingEnabled: Boolean = false, // OFF by default
    val lastUsedAccountId: Long = 0L,
    val lastUsedCategory: String = "",
    val lastUsedSubcategory: String = "",
    val suggestionHistoryClearedAtMillis: Long = 0L,
    val defaultRecordsView: String = "TODAY" // "TODAY", "DAILY", "MONTHLY", "CALENDAR"
) {
    fun isFieldVisible(field: OptionalEntryField): Boolean = visibleFields.contains(field)

    fun orderedVisibleFields(): List<OptionalEntryField> {
        val normalized = normalizedOrder()
        return normalized.filter { visibleFields.contains(it) }
    }

    fun normalizedOrder(): List<OptionalEntryField> {
        val seen = LinkedHashSet<OptionalEntryField>()
        fieldOrder.forEach { seen.add(it) }
        OptionalEntryField.defaultOrder.forEach { seen.add(it) }
        return seen.toList()
    }

    fun canSuggestDescriptions(): Boolean = suggestionsEnabled && suggestDescriptions
    fun canSuggestCategories(): Boolean = suggestionsEnabled && suggestCategories
    fun canSuggestAccounts(): Boolean = suggestionsEnabled && suggestAccounts
    fun canSuggestAmounts(): Boolean = suggestionsEnabled && suggestAmounts

    fun resolvedInitialAccountId(): Long = when {
        lastUsedAccountId > 0L -> lastUsedAccountId
        defaultAccountId > 0L -> defaultAccountId
        else -> 0L
    }

    fun resolvedInitialCategory(): String = when {
        lastUsedCategory.isNotBlank() -> lastUsedCategory
        defaultCategory.isNotBlank() -> defaultCategory
        else -> ""
    }

    fun toJson(): JSONObject {
        return JSONObject().apply {
            put("fieldOrder", JSONArray(normalizedOrder().map { it.id }))
            put("visibleFields", JSONArray(visibleFields.map { it.id }))
            put("defaultAccountId", defaultAccountId)
            put("defaultCategory", defaultCategory)
            put("defaultEntryType", defaultEntryType)
            put("suggestionsEnabled", suggestionsEnabled)
            put("suggestDescriptions", suggestDescriptions)
            put("suggestCategories", suggestCategories)
            put("suggestAccounts", suggestAccounts)
            put("suggestAmounts", suggestAmounts)
            put("showPickerQuickSuggestions", showPickerQuickSuggestions)
            put("quickAmounts", JSONArray(quickAmounts.filter { it > 0L }))
            put("groupRecordingEnabled", groupRecordingEnabled)
            put("lastUsedAccountId", lastUsedAccountId)
            put("lastUsedCategory", lastUsedCategory)
            put("lastUsedSubcategory", lastUsedSubcategory)
            put("suggestionHistoryClearedAtMillis", suggestionHistoryClearedAtMillis)
            put("defaultRecordsView", defaultRecordsView)
        }
    }

    companion object {
        val DEFAULT_QUICK_AMOUNTS: List<Long> = listOf(1000L, 5000L, 10000L, 20000L, 50000L)
        // Receipt and Note start hidden on the normal entry form; shown only via Settings -> Data Entry Settings -> Entry sections
        val DEFAULT_VISIBLE_FIELDS: Set<OptionalEntryField> = setOf(
            OptionalEntryField.DESCRIPTION,
            OptionalEntryField.RECURRENCE
        )

        fun fromJson(obj: JSONObject?): DataEntryConfig {
            if (obj == null) return DataEntryConfig()

            val order = mutableListOf<OptionalEntryField>()
            val orderArr = obj.optJSONArray("fieldOrder")
            if (orderArr != null) {
                for (i in 0 until orderArr.length()) {
                    OptionalEntryField.fromId(orderArr.optString(i))?.let { field ->
                        if (field !in order) order.add(field)
                    }
                }
            }
            OptionalEntryField.defaultOrder.forEach { if (it !in order) order.add(it) }

            val visible = mutableSetOf<OptionalEntryField>()
            if (obj.has("visibleFields")) {
                val visArr = obj.optJSONArray("visibleFields")
                if (visArr != null) {
                    for (i in 0 until visArr.length()) {
                        OptionalEntryField.fromId(visArr.optString(i))?.let { visible.add(it) }
                    }
                }
            } else {
                visible.addAll(DEFAULT_VISIBLE_FIELDS)
            }

            val amounts = mutableListOf<Long>()
            val amountsArr = obj.optJSONArray("quickAmounts")
            if (amountsArr != null) {
                for (i in 0 until amountsArr.length()) {
                    val v = amountsArr.optLong(i, 0L)
                    if (v > 0L && v !in amounts) amounts.add(v)
                }
            }
            val safeAmounts = if (amounts.isNotEmpty()) amounts else DEFAULT_QUICK_AMOUNTS

            val entryType = obj.optString("defaultEntryType", "EXPENSE")
                .uppercase(Locale.ROOT)
                .takeIf { it == "EXPENSE" || it == "INCOME" || it == "TRANSFER" }
                ?: "EXPENSE"

            val recordsView = obj.optString("defaultRecordsView", "TODAY")
                .uppercase(Locale.ROOT)
                .takeIf { it == "TODAY" || it == "DAILY" || it == "MONTHLY" || it == "CALENDAR" }
                ?: "TODAY"

            return DataEntryConfig(
                fieldOrder = order,
                visibleFields = visible,
                defaultAccountId = obj.optLong("defaultAccountId", 0L).coerceAtLeast(0L),
                defaultCategory = obj.optString("defaultCategory", ""),
                defaultEntryType = entryType,
                suggestionsEnabled = obj.optBoolean("suggestionsEnabled", true),
                suggestDescriptions = obj.optBoolean("suggestDescriptions", true),
                suggestCategories = obj.optBoolean("suggestCategories", true),
                suggestAccounts = obj.optBoolean("suggestAccounts", true),
                suggestAmounts = obj.optBoolean("suggestAmounts", true),
                showPickerQuickSuggestions = obj.optBoolean("showPickerQuickSuggestions", true),
                quickAmounts = safeAmounts,
                groupRecordingEnabled = obj.optBoolean("groupRecordingEnabled", false),
                lastUsedAccountId = obj.optLong("lastUsedAccountId", 0L).coerceAtLeast(0L),
                lastUsedCategory = obj.optString("lastUsedCategory", ""),
                lastUsedSubcategory = obj.optString("lastUsedSubcategory", ""),
                suggestionHistoryClearedAtMillis = obj.optLong("suggestionHistoryClearedAtMillis", 0L).coerceAtLeast(0L),
                defaultRecordsView = recordsView
            )
        }
    }
}

/**
 * SharedPreferences store for [DataEntryConfig].
 */
object DataEntryPreferences {
    private const val PREFS_NAME = "data_entry_prefs"
    private const val KEY_CONFIG_JSON = "data_entry_config_json"

    fun load(context: Context): DataEntryConfig {
        return try {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val raw = prefs.getString(KEY_CONFIG_JSON, null)
            if (raw.isNullOrBlank()) DataEntryConfig()
            else DataEntryConfig.fromJson(JSONObject(raw))
        } catch (_: Exception) {
            DataEntryConfig()
        }
    }

    fun save(context: Context, config: DataEntryConfig) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_CONFIG_JSON, config.toJson().toString()).apply()
    }

    fun exportJson(context: Context): JSONObject = load(context).toJson()

    fun importJson(context: Context, json: JSONObject): DataEntryConfig {
        val parsed = DataEntryConfig.fromJson(json)
        save(context, parsed)
        return parsed
    }
}
