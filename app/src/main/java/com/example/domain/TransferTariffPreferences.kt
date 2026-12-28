package com.example.domain

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

class TransferTariffPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("transfer_tariff_prefs", Context.MODE_PRIVATE)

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
            val obj = arr.getJSONObject(i)
            val rail = runCatching { TransferRail.valueOf(obj.getString("rail")) }.getOrNull() ?: continue
            val provider = runCatching { TariffProvider.valueOf(obj.getString("provider")) }.getOrElse { rail.provider }
            val tiersArr = obj.optJSONArray("tiers") ?: JSONArray()
            val tiers = mutableListOf<TariffTier>()
            for (j in 0 until tiersArr.length()) {
                val tObj = tiersArr.getJSONObject(j)
                val toAmount = if (tObj.isNull("toAmount")) null else tObj.optDouble("toAmount", 0.0)
                val maxFee = if (tObj.isNull("maxFee")) null else tObj.optDouble("maxFee", 0.0)
                tiers.add(
                    TariffTier(
                        id = tObj.optString("id", "tier_${i}_$j"),
                        fromAmount = tObj.optDouble("fromAmount", 0.0),
                        toAmount = toAmount,
                        fee = tObj.optDouble("fee", 0.0),
                        governmentLevy = tObj.optDouble("governmentLevy", 0.0),
                        percentageRate = tObj.optDouble("percentageRate", 0.0),
                        maxFee = maxFee
                    )
                )
            }
            out.add(
                TariffSchedule(
                    id = obj.optString("id", rail.id),
                    provider = provider,
                    rail = rail,
                    title = obj.optString("title", rail.title),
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
    }
}
