package com.example.domain

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

class SmsSensorPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("sms_sensor_config_prefs", Context.MODE_PRIVATE)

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

        val sendersJson = prefs.getString("sms_allowed_senders", null)
        val allowedSenders = if (sendersJson != null) {
            try {
                val array = JSONArray(sendersJson)
                (0 until array.length()).map { array.getString(it) }
            } catch (_: Exception) {
                SmsSensorConfig.defaultPresetSenders
            }
        } else {
            SmsSensorConfig.defaultPresetSenders
        }

        val incomeJson = prefs.getString("sms_income_keywords", null)
        val incomeKeywords = if (incomeJson != null) {
            try {
                val array = JSONArray(incomeJson)
                (0 until array.length()).map { array.getString(it) }
            } catch (_: Exception) {
                SmsSensorConfig.defaultIncomeKeywords
            }
        } else {
            SmsSensorConfig.defaultIncomeKeywords
        }

        val expenseJson = prefs.getString("sms_expense_keywords", null)
        val expenseKeywords = if (expenseJson != null) {
            try {
                val array = JSONArray(expenseJson)
                (0 until array.length()).map { array.getString(it) }
            } catch (_: Exception) {
                SmsSensorConfig.defaultExpenseKeywords
            }
        } else {
            SmsSensorConfig.defaultExpenseKeywords
        }

        val customReqJson = prefs.getString("sms_custom_required_keywords", null)
        val customRequired = if (customReqJson != null) {
            try {
                val array = JSONArray(customReqJson)
                (0 until array.length()).map { array.getString(it) }
            } catch (_: Exception) {
                emptyList()
            }
        } else {
            emptyList()
        }

        return SmsSensorConfig(
            isEnabled = isEnabled,
            directAutoAdd = directAutoAdd,
            filterBySenders = filterBySenders,
            allowedSenders = allowedSenders,
            filterByKeywords = filterByKeywords,
            incomeKeywords = incomeKeywords,
            expenseKeywords = expenseKeywords,
            customRequiredKeywords = customRequired,
            defaultAccountId = defaultAccountId,
            defaultAccountName = defaultAccountName,
            autoMatchSenderToAccount = autoMatchSender,
            minAmountThreshold = minAmount,
            notifyOnDetection = notify
        )
    }

    fun saveConfig(config: SmsSensorConfig) {
        val sendersArray = JSONArray(config.allowedSenders)
        val incomeArray = JSONArray(config.incomeKeywords)
        val expenseArray = JSONArray(config.expenseKeywords)
        val customReqArray = JSONArray(config.customRequiredKeywords)

        prefs.edit()
            .putBoolean("sms_sensor_enabled", config.isEnabled)
            .putBoolean("sms_direct_auto_add", config.directAutoAdd)
            .putBoolean("sms_filter_by_senders", config.filterBySenders)
            .putString("sms_allowed_senders", sendersArray.toString())
            .putBoolean("sms_filter_by_keywords", config.filterByKeywords)
            .putString("sms_income_keywords", incomeArray.toString())
            .putString("sms_expense_keywords", expenseArray.toString())
            .putString("sms_custom_required_keywords", customReqArray.toString())
            .putLong("sms_default_account_id", config.defaultAccountId)
            .putString("sms_default_account_name", config.defaultAccountName)
            .putBoolean("sms_auto_match_sender", config.autoMatchSenderToAccount)
            .putFloat("sms_min_amount", config.minAmountThreshold.toFloat())
            .putBoolean("sms_notify_on_detection", config.notifyOnDetection)
            .apply()
    }
}
