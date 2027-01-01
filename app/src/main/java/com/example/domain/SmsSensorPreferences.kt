package com.example.domain

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

class SmsSensorPreferences(context: Context) {

    companion object {
        private val lock = Any()
        private const val MAX_MERCHANT_MEMORY_ENTRIES = 250
    }

    private val appContext: Context = context.applicationContext ?: context

    private val prefs: SharedPreferences =
        appContext.getSharedPreferences("sms_sensor_config_prefs", Context.MODE_PRIVATE)

    fun loadConfig(): SmsSensorConfig {
        val isEnabled = prefs.getBoolean("sms_sensor_enabled", true)
        val directAutoAdd = prefs.getBoolean("sms_direct_auto_add", true)
        val filterBySenders = prefs.getBoolean("sms_filter_by_senders", true)
        val filterByKeywords = prefs.getBoolean("sms_filter_by_keywords", true)
        val defaultAccountId = prefs.getLong("sms_default_account_id", 0L)
        val defaultAccountName = prefs.getString("sms_default_account_name", "Auto Detect / Default") ?: "Auto Detect / Default"
        val autoMatchSender = prefs.getBoolean("sms_auto_match_sender", true)
        val minAmount = prefs.getFloat("sms_min_amount", 0.0f).toDouble()
        val notify = prefs.getBoolean("sms_notify_on_detection", true)
        val estimateFeesFromTariffs = prefs.getBoolean("sms_estimate_fees_from_tariffs", false)
        val expenseClassifications = loadExpenseClassifications()

        val allowedSenders = loadStringList("sms_allowed_senders", SmsSensorConfig.defaultPresetSenders)
        val incomeKeywords = loadStringList("sms_income_keywords", SmsSensorConfig.defaultIncomeKeywords)
        val expenseKeywords = loadStringList("sms_expense_keywords", SmsSensorConfig.defaultExpenseKeywords)
        val customRequired = loadStringList("sms_custom_required_keywords", emptyList())
        val userNames = loadStringList("sms_user_names", emptyList())
        val incomeSources = loadStringList("sms_income_sources", emptyList())
        val incomeSourceGroups = loadStringMap("sms_income_source_groups")
        val merchantMemory = loadStringMap("sms_merchant_memory")

        // Ensure newly added official Tanzania senders (SELCOM, Mixx by Yas, LUKU, Songesha, etc.) exist
        val mergedSenders = if (!prefs.getBoolean("sms_tz_senders_v3_migrated", false)) {
            val base = allowedSenders.toMutableList()
            listOf("SELCOM", "SELCOMPAY", "SELCOMPESA", "SELCOM PESA", "MIXX", "MIXX BY YAS", "YAS", "TIGO PESA", "SONGESHA", "LUKU", "TANESCO", "DAWASA", "GEPG").forEach { sid ->
                if (base.none { it.equals(sid, ignoreCase = true) }) base.add(sid)
            }
            prefs.edit()
                .putString("sms_allowed_senders", JSONArray(base).toString())
                .putBoolean("sms_tz_senders_v3_migrated", true)
                .apply()
            base
        } else {
            allowedSenders
        }

        return SmsSensorConfig(
            isEnabled = isEnabled,
            directAutoAdd = directAutoAdd,
            filterBySenders = filterBySenders,
            allowedSenders = mergedSenders,
            filterByKeywords = filterByKeywords,
            incomeKeywords = incomeKeywords,
            expenseKeywords = expenseKeywords,
            customRequiredKeywords = customRequired,
            userNames = userNames,
            incomeSources = incomeSources,
            incomeSourceGroups = incomeSourceGroups,
            merchantMemory = merchantMemory,
            defaultAccountId = defaultAccountId,
            defaultAccountName = defaultAccountName,
            autoMatchSenderToAccount = autoMatchSender,
            minAmountThreshold = minAmount,
            notifyOnDetection = notify,
            estimateFeesFromTariffs = estimateFeesFromTariffs,
            expenseClassifications = expenseClassifications
        )
    }

    fun saveConfig(config: SmsSensorConfig) {
        synchronized(lock) {
            val cappedMemory = trimMerchantMemory(config.merchantMemory)
            prefs.edit()
                .putBoolean("sms_sensor_enabled", config.isEnabled)
                .putBoolean("sms_direct_auto_add", config.directAutoAdd)
                .putBoolean("sms_filter_by_senders", config.filterBySenders)
                .putString("sms_allowed_senders", JSONArray(config.allowedSenders).toString())
                .putBoolean("sms_filter_by_keywords", config.filterByKeywords)
                .putString("sms_income_keywords", JSONArray(config.incomeKeywords).toString())
                .putString("sms_expense_keywords", JSONArray(config.expenseKeywords).toString())
                .putString("sms_custom_required_keywords", JSONArray(config.customRequiredKeywords).toString())
                .putString("sms_user_names", JSONArray(config.userNames).toString())
                .putString("sms_income_sources", JSONArray(config.incomeSources).toString())
                .putString("sms_income_source_groups", JSONObject(config.incomeSourceGroups).toString())
                .putString("sms_merchant_memory", JSONObject(cappedMemory).toString())
                .putLong("sms_default_account_id", config.defaultAccountId)
                .putString("sms_default_account_name", config.defaultAccountName)
                .putBoolean("sms_auto_match_sender", config.autoMatchSenderToAccount)
                .putFloat("sms_min_amount", config.minAmountThreshold.toFloat())
                .putBoolean("sms_notify_on_detection", config.notifyOnDetection)
                .putBoolean("sms_estimate_fees_from_tariffs", config.estimateFeesFromTariffs)
                .putString("sms_expense_classifications", encodeExpenseClassifications(config.expenseClassifications).toString())
                .putBoolean("sms_tz_senders_v3_migrated", true)
                .apply()
        }
    }

    fun saveMerchantMemory(merchantKey: String, category: String) {
        val cleanKey = SmsTransactionParser.normalizeMerchantKey(merchantKey)
        if (cleanKey.isBlank() || category.isBlank()) return
        synchronized(lock) {
            val map = LinkedHashMap(loadStringMap("sms_merchant_memory"))
            map.remove(cleanKey)
            map[cleanKey] = category.trim()
            val trimmed = trimMerchantMemory(map)
            prefs.edit().putString("sms_merchant_memory", JSONObject(trimmed).toString()).apply()
        }
    }

    private fun trimMerchantMemory(source: Map<String, String>): Map<String, String> {
        if (source.size <= MAX_MERCHANT_MEMORY_ENTRIES) return source
        val entries = source.entries.toList()
        val kept = entries.takeLast(MAX_MERCHANT_MEMORY_ENTRIES)
        return LinkedHashMap<String, String>(kept.size).apply {
            kept.forEach { (k, v) -> put(k, v) }
        }
    }

    fun loadPendingReviews(maxAgeMillis: Long = 72L * 60L * 60L * 1000L): List<PendingSmsReview> {
        val raw = prefs.getString("sms_pending_reviews", null) ?: return emptyList()
        val cutoff = System.currentTimeMillis() - maxAgeMillis
        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<PendingSmsReview>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val ts = obj.optLong("dateMillis", 0L)
                if (ts < cutoff) continue
                list.add(
                    PendingSmsReview(
                        id = obj.optLong("id", 0L),
                        senderAddress = obj.optString("senderAddress", ""),
                        rawSmsBody = obj.optString("rawSmsBody", ""),
                        type = obj.optString("type", "EXPENSE"),
                        amount = obj.optDouble("amount", 0.0),
                        fee = obj.optDouble("fee", 0.0),
                        currency = obj.optString("currency", "TZS"),
                        category = obj.optString("category", "Others"),
                        subcategory = obj.optString("subcategory", ""),
                        referenceCode = obj.optString("referenceCode", ""),
                        provider = obj.optString("provider", ""),
                        counterpartyName = obj.optString("counterpartyName", ""),
                        counterpartyNumber = obj.optString("counterpartyNumber", ""),
                        fromAccountId = if (obj.isNull("fromAccountId")) null else obj.optLong("fromAccountId"),
                        toAccountId = if (obj.isNull("toAccountId")) null else obj.optLong("toAccountId"),
                        balanceAfter = if (obj.isNull("balanceAfter")) null else obj.optDouble("balanceAfter"),
                        balanceGap = if (obj.isNull("balanceGap")) null else obj.optDouble("balanceGap"),
                        dateMillis = ts,
                        needsCheck = obj.optBoolean("needsCheck", false),
                        checkNote = obj.optString("checkNote", ""),
                        note = obj.optString("note", ""),
                        title = obj.optString("title", ""),
                        confidence = obj.optDouble("confidence", 0.9)
                    )
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun upsertPendingReview(review: PendingSmsReview) {
        synchronized(lock) {
            val existing = loadPendingReviews().toMutableList()
            val idx = existing.indexOfFirst { it.id == review.id }
            if (idx >= 0) existing[idx] = review else existing.add(0, review)
            savePendingReviews(existing.take(100))
        }
    }

    fun removePendingReview(id: Long) {
        synchronized(lock) {
            val remaining = loadPendingReviews().filterNot { it.id == id }
            savePendingReviews(remaining)
        }
    }

    fun removePendingReviewByRawText(rawText: String) {
        val trimmed = rawText.trim()
        if (trimmed.isBlank()) return
        synchronized(lock) {
            val remaining = loadPendingReviews().filterNot { it.rawSmsBody.trim() == trimmed }
            savePendingReviews(remaining)
        }
    }

    private fun savePendingReviews(list: List<PendingSmsReview>) {
        val arr = JSONArray()
        list.forEach { r ->
            arr.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("senderAddress", r.senderAddress)
                    put("rawSmsBody", r.rawSmsBody)
                    put("type", r.type)
                    put("amount", r.amount)
                    put("fee", r.fee)
                    put("currency", r.currency)
                    put("category", r.category)
                    put("subcategory", r.subcategory)
                    put("referenceCode", r.referenceCode)
                    put("provider", r.provider)
                    put("counterpartyName", r.counterpartyName)
                    put("counterpartyNumber", r.counterpartyNumber)
                    put("fromAccountId", r.fromAccountId ?: JSONObject.NULL)
                    put("toAccountId", r.toAccountId ?: JSONObject.NULL)
                    put("balanceAfter", r.balanceAfter ?: JSONObject.NULL)
                    put("balanceGap", r.balanceGap ?: JSONObject.NULL)
                    put("dateMillis", r.dateMillis)
                    put("needsCheck", r.needsCheck)
                    put("checkNote", r.checkNote)
                    put("note", r.note)
                    put("title", r.title)
                    put("confidence", r.confidence)
                }
            )
        }
        prefs.edit().putString("sms_pending_reviews", arr.toString()).apply()
    }

    private fun loadStringList(key: String, fallback: List<String>): List<String> {
        val json = prefs.getString(key, null) ?: return fallback
        return try {
            val array = JSONArray(json)
            (0 until array.length()).mapNotNull { array.optString(it)?.takeIf { s -> s.isNotBlank() } }
        } catch (_: Exception) {
            fallback
        }
    }

    private fun encodeExpenseClassifications(map: Map<String, SmsExpenseClassification>): JSONObject {
        val root = JSONObject()
        map.forEach { (key, value) ->
            if (key.isNotBlank() && value.category.isNotBlank()) {
                root.put(key, JSONObject().apply {
                    put("category", value.category.trim())
                    put("subcategory", value.subcategory.trim())
                })
            }
        }
        return root
    }

    private fun loadExpenseClassifications(): Map<String, SmsExpenseClassification> {
        val raw = prefs.getString("sms_expense_classifications", null) ?: return emptyMap()
        return try {
            val root = JSONObject(raw)
            val result = linkedMapOf<String, SmsExpenseClassification>()
            val iter = root.keys()
            while (iter.hasNext()) {
                val k = iter.next()
                val obj = root.optJSONObject(k) ?: continue
                val cat = obj.optString("category", "").trim()
                val sub = obj.optString("subcategory", "").trim()
                if (k.isNotBlank() && cat.isNotBlank()) {
                    result[k] = SmsExpenseClassification(cat, sub)
                }
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun loadStringMap(key: String): Map<String, String> {
        val json = prefs.getString(key, null) ?: return emptyMap()
        return try {
            val obj = JSONObject(json)
            val result = linkedMapOf<String, String>()
            val iter = obj.keys()
            while (iter.hasNext()) {
                val k = iter.next()
                val v = obj.optString(k, "")
                if (k.isNotBlank() && v.isNotBlank()) result[k] = v
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }
}
