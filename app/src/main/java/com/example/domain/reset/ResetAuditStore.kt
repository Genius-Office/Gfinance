package com.example.domain.reset

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Lightweight, privacy-safe Reset Activity Audit Log.
 *
 * Records ONLY date/time, selected department names, aggregate deleted record counts,
 * and completion status. Never stores deleted financial descriptions, notes, or amounts.
 */
class ResetAuditStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    companion object {
        private const val PREFS_NAME = "gfinance_reset_audit_prefs"
        private const val KEY_ENTRIES = "reset_audit_entries_v1"
        private const val MAX_ENTRIES = 50
    }

    fun loadEntries(): List<ResetAuditEntry> {
        val raw = prefs.getString(KEY_ENTRIES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                val deptArr = obj.optJSONArray("departmentTitles") ?: JSONArray()
                val depts = (0 until deptArr.length()).map { deptArr.optString(it) }.filter { it.isNotBlank() }
                ResetAuditEntry(
                    id = obj.optString("id"),
                    timestampMillis = obj.optLong("timestampMillis", 0L),
                    isFullReset = obj.optBoolean("isFullReset", false),
                    departmentTitles = depts,
                    totalRecordsAffected = obj.optInt("totalRecordsAffected", 0),
                    status = obj.optString("status", "COMPLETED"),
                    note = obj.optString("note", "")
                )
            }.sortedByDescending { it.timestampMillis }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun recordEntry(entry: ResetAuditEntry) {
        val updated = (listOf(entry) + loadEntries()).take(MAX_ENTRIES)
        saveEntries(updated)
    }

    fun clearHistory() {
        prefs.edit().remove(KEY_ENTRIES).apply()
    }

    private fun saveEntries(entries: List<ResetAuditEntry>) {
        val arr = JSONArray()
        entries.forEach { e ->
            arr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("timestampMillis", e.timestampMillis)
                    put("isFullReset", e.isFullReset)
                    put("departmentTitles", JSONArray(e.departmentTitles))
                    put("totalRecordsAffected", e.totalRecordsAffected)
                    put("status", e.status)
                    put("note", e.note)
                }
            )
        }
        prefs.edit().putString(KEY_ENTRIES, arr.toString()).apply()
    }
}
