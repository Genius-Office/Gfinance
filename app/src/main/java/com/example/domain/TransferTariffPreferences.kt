package com.example.domain

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

data class TariffFeeSettings(
    val autoFillFees: Boolean = false,
    val expenseEntryFeesEnabled: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("autoFillFees", autoFillFees)
        put("expenseEntryFeesEnabled", expenseEntryFeesEnabled)
    }

    companion object {
        fun fromJson(obj: JSONObject?): TariffFeeSettings {
            if (obj == null) return TariffFeeSettings()
            return TariffFeeSettings(
                autoFillFees = obj.optBoolean("autoFillFees", false),
                expenseEntryFeesEnabled = obj.optBoolean("expenseEntryFeesEnabled", false)
            )
        }
    }
}

class TransferTariffPreferences(context: Context) {

    private val appContext: Context = context.applicationContext ?: context
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences("transfer_tariff_prefs", Context.MODE_PRIVATE)

    fun loadFeeSettings(): TariffFeeSettings {
        val autoFill = prefs.getBoolean(KEY_AUTO_FILL_FEES, false)
        val expenseFees = prefs.getBoolean(KEY_EXPENSE_ENTRY_FEES, false)
        return TariffFeeSettings(
            autoFillFees = autoFill,
            expenseEntryFeesEnabled = expenseFees
        )
    }

    fun saveFeeSettings(settings: TariffFeeSettings) {
        prefs.edit()
            .putBoolean(KEY_AUTO_FILL_FEES, settings.autoFillFees)
            .putBoolean(KEY_EXPENSE_ENTRY_FEES, settings.expenseEntryFeesEnabled)
            .apply()
    }

    fun loadSchedules(): List<TariffSchedule> {
        val raw = prefs.getString(KEY_SCHEDULES, null)
        if (raw.isNullOrBlank()) {
            val defaults = DefaultTransferTariffs.allSchedules()
            saveSchedules(defaults)
            return defaults
        }
        return try {
            val parsed = decodeSchedules(raw)
            if (parsed.isEmpty()) {
                val defaults = DefaultTransferTariffs.allSchedules()
                saveSchedules(defaults)
                defaults
            } else {
                // Ensure newly introduced default rails are appended without overwriting user edits
                val defaults = DefaultTransferTariffs.allSchedules()
                val existingIds = parsed.map { it.id }.toSet()
                val merged = parsed + defaults.filter { it.id !in existingIds }
                if (merged.size != parsed.size) saveSchedules(merged)
                merged
            }
        } catch (_: Exception) {
            val defaults = DefaultTransferTariffs.allSchedules()
            saveSchedules(defaults)
            defaults
        }
    }

    fun saveSchedules(schedules: List<TariffSchedule>) {
        prefs.edit().putString(KEY_SCHEDULES, encodeSchedules(schedules)).apply()
    }

    fun exportSchedulesJson(): JSONArray = JSONArray(encodeSchedules(loadSchedules()))

    fun importSchedulesJson(arr: JSONArray?) {
        if (arr == null) return
        val parsed = runCatching { decodeSchedules(arr.toString()) }.getOrNull()
        if (!parsed.isNullOrEmpty()) {
            saveSchedules(parsed)
        }
    }

    fun resetToDefaults(): List<TariffSchedule> {
        val defaults = DefaultTransferTariffs.allSchedules()
        saveSchedules(defaults)
        return defaults
    }

    private fun encodeSchedules(schedules: List<TariffSchedule>): String {
        val arr = JSONArray()
        schedules.forEach { s ->
            val obj = JSONObject().apply {
                put("id", s.id)
                put("provider", s.provider.name)
                put("rail", s.rail.name)
                put("title", s.title)
                put("effectiveNote", s.effectiveNote)
                put("extraNotes", s.extraNotes)
                val tiersArr = JSONArray()
                s.tiers.forEach { t ->
                    val tObj = JSONObject().apply {
                        put("id", t.id)
                        put("fromAmount", t.fromAmount)
                        if (t.toAmount != null) put("toAmount", t.toAmount) else put("toAmount", JSONObject.NULL)
                        put("fee", t.fee)
                        put("governmentLevy", t.governmentLevy)
                        put("percentageRate", t.percentageRate)
                        if (t.maxFee != null) put("maxFee", t.maxFee) else put("maxFee", JSONObject.NULL)
                    }
                    tiersArr.put(tObj)
                }
                put("tiers", tiersArr)
            }
            arr.put(obj)
        }
        return arr.toString()
    }

    private fun decodeSchedules(json: String): List<TariffSchedule> {
        val arr = JSONArray(json)
        val out = mutableListOf<TariffSchedule>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val railName = obj.optString("rail", "")
            val rail = runCatching { TransferRail.valueOf(railName) }.getOrNull() ?: continue
            val providerName = obj.optString("provider", "")
            val provider = runCatching { TariffProvider.valueOf(providerName) }.getOrElse { rail.provider }
            val tiersArr = obj.optJSONArray("tiers") ?: JSONArray()
            val tiers = mutableListOf<TariffTier>()
            for (j in 0 until tiersArr.length()) {
                val tObj = tiersArr.optJSONObject(j) ?: continue
                val tier = runCatching {
                    val fromAmount = tObj.optDouble("fromAmount", 0.0).takeIf { !it.isNaN() && !it.isInfinite() } ?: return@runCatching null
                    val toAmount = if (tObj.isNull("toAmount")) null else tObj.optDouble("toAmount", Double.NaN).takeIf { !it.isNaN() && !it.isInfinite() }
                    val fee = tObj.optDouble("fee", 0.0).takeIf { !it.isNaN() && !it.isInfinite() } ?: 0.0
                    val govLevy = tObj.optDouble("governmentLevy", 0.0).takeIf { !it.isNaN() && !it.isInfinite() } ?: 0.0
                    val pctRate = tObj.optDouble("percentageRate", 0.0).takeIf { !it.isNaN() && !it.isInfinite() } ?: 0.0
                    val maxFee = if (tObj.isNull("maxFee")) null else tObj.optDouble("maxFee", Double.NaN).takeIf { !it.isNaN() && !it.isInfinite() }
                    TariffTier(
                        id = tObj.optString("id", "tier_${i}_$j").ifBlank { "tier_${i}_$j" },
                        fromAmount = fromAmount,
                        toAmount = toAmount,
                        fee = fee,
                        governmentLevy = govLevy,
                        percentageRate = pctRate,
                        maxFee = maxFee
                    )
                }.getOrNull()
                if (tier != null) tiers.add(tier)
            }
            out.add(
                TariffSchedule(
                    id = obj.optString("id", rail.id).ifBlank { rail.id },
                    provider = provider,
                    rail = rail,
                    title = obj.optString("title", rail.title).ifBlank { rail.title },
                    effectiveNote = obj.optString("effectiveNote", ""),
                    tiers = tiers.sortedBy { it.fromAmount },
                    extraNotes = obj.optString("extraNotes", "")
                )
            )
        }
        return out
    }

    companion object {
        private const val KEY_SCHEDULES = "tariff_schedules_json_v1"
        private const val KEY_AUTO_FILL_FEES = "tariff_auto_fill_fees"
        private const val KEY_EXPENSE_ENTRY_FEES = "tariff_expense_entry_fees"
    }
}
