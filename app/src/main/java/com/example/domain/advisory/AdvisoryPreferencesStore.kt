package com.example.domain.advisory

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Local on-device persistence for AI Advisory consent, privacy exclusions, model config,
 * remembered user preferences, daily request budget tracking, and chat conversation history.
 */
class AdvisoryPreferencesStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    companion object {
        private const val PREFS_NAME = "gfinance_ai_advisory_prefs_v2"
        private const val KEY_SETTINGS = "settings_json"
        private const val KEY_CONVERSATIONS = "conversations_json"
        private const val KEY_REQ_DAY = "rate_limit_day"
        private const val KEY_REQ_COUNT = "rate_limit_count"
        private const val MAX_REMEMBERED_PREFERENCES = 50
        private const val MAX_PREFERENCE_SUMMARY_CHARS = 200
        private const val MAX_EVIDENCE_TX_IDS = 100
        private const val MAX_MESSAGE_TEXT_CHARS = 4000
        private const val MAX_COACHING_TIP_CHARS = 500
    }

    fun loadSettings(): AdvisoryConsentAndSettings {
        val raw = prefs.getString(KEY_SETTINGS, null) ?: return AdvisoryConsentAndSettings()
        return try {
            val o = JSONObject(raw)
            val excludedAccs = mutableSetOf<Long>()
            o.optJSONArray("excludedAccountIds")?.let { arr ->
                for (i in 0 until arr.length()) excludedAccs.add(arr.optLong(i))
            }
            val excludedCats = mutableSetOf<String>()
            o.optJSONArray("excludedCategories")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i)
                    if (v.isNotBlank()) excludedCats.add(v)
                }
            }
            val memories = mutableListOf<AdvisorMemoryItem>()
            o.optJSONArray("rememberedPreferences")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val m = arr.optJSONObject(i) ?: continue
                    val summary = m.optString("summary").trim().take(MAX_PREFERENCE_SUMMARY_CHARS)
                    if (summary.isNotBlank()) {
                        memories.add(
                            AdvisorMemoryItem(
                                id = m.optString("id"),
                                summary = summary,
                                createdAtMillis = m.optLong("createdAtMillis", System.currentTimeMillis())
                            )
                        )
                    }
                }
            }
            val cappedMemories = memories.takeLast(MAX_REMEMBERED_PREFERENCES)

            AdvisoryConsentAndSettings(
                hasConsentedToCloudAi = o.optBoolean("hasConsentedToCloudAi", false),
                aiEnabled = o.optBoolean("aiEnabled", true),
                autoAddWithoutConfirmation = o.optBoolean("autoAddWithoutConfirmation", false),
                answerStyle = runCatching { AnswerStyle.valueOf(o.optString("answerStyle", "SIMPLE")) }
                    .getOrDefault(AnswerStyle.SIMPLE),
                toneMode = runCatching { AdvisorToneMode.valueOf(o.optString("toneMode", "FORMAL")) }
                    .getOrDefault(AdvisorToneMode.FORMAL),
                informalToneDeclined = o.optBoolean("informalToneDeclined", false),
                coachingTipsEnabled = o.optBoolean("coachingTipsEnabled", true),
                alertsEnabled = o.optBoolean("alertsEnabled", false),
                excludedAccountIds = excludedAccs,
                excludedCategories = excludedCats,
                flashModelName = o.optString("flashModelName", "gemini-2.5-flash").ifBlank { "gemini-2.5-flash" },
                deepReviewModelName = o.optString("deepReviewModelName", "gemini-2.5-pro").ifBlank { "gemini-2.5-pro" },
                userRegion = o.optString("userRegion", ""),
                dailyRequestLimit = o.optInt("dailyRequestLimit", 60).coerceIn(5, 500),
                rememberedPreferences = cappedMemories
            )
        } catch (_: Exception) {
            AdvisoryConsentAndSettings()
        }
    }

    fun saveSettings(settings: AdvisoryConsentAndSettings) {
        val obj = JSONObject().apply {
            put("hasConsentedToCloudAi", settings.hasConsentedToCloudAi)
            put("aiEnabled", settings.aiEnabled)
            put("autoAddWithoutConfirmation", settings.autoAddWithoutConfirmation)
            put("answerStyle", settings.answerStyle.name)
            put("toneMode", settings.toneMode.name)
            put("informalToneDeclined", settings.informalToneDeclined)
            put("coachingTipsEnabled", settings.coachingTipsEnabled)
            put("alertsEnabled", settings.alertsEnabled)
            put("excludedAccountIds", JSONArray(settings.excludedAccountIds.toList()))
            put("excludedCategories", JSONArray(settings.excludedCategories.toList()))
            put("flashModelName", settings.flashModelName)
            put("deepReviewModelName", settings.deepReviewModelName)
            put("userRegion", settings.userRegion)
            put("dailyRequestLimit", settings.dailyRequestLimit)
            val memArr = JSONArray()
            settings.rememberedPreferences
                .filter { it.summary.isNotBlank() }
                .takeLast(MAX_REMEMBERED_PREFERENCES)
                .forEach { m ->
                    memArr.put(JSONObject().apply {
                        put("id", m.id)
                        put("summary", m.summary.trim().take(MAX_PREFERENCE_SUMMARY_CHARS))
                        put("createdAtMillis", m.createdAtMillis)
                    })
                }
            put("rememberedPreferences", memArr)
        }
        prefs.edit().putString(KEY_SETTINGS, obj.toString()).apply()
    }

    /**
     * Daily cloud request budget tracker (Section 8: Limit requests per user & monitor cost).
     */
    fun getTodayCloudRequestCount(): Int {
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val savedDay = prefs.getString(KEY_REQ_DAY, "")
        return if (savedDay == today) prefs.getInt(KEY_REQ_COUNT, 0) else 0
    }

    fun incrementTodayCloudRequestCount(): Int {
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val next = getTodayCloudRequestCount() + 1
        prefs.edit().putString(KEY_REQ_DAY, today).putInt(KEY_REQ_COUNT, next).apply()
        return next
    }

    fun loadConversations(): List<AdvisoryConversation> {
        val raw = prefs.getString(KEY_CONVERSATIONS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val msgs = mutableListOf<AdvisoryChatMessage>()
                o.optJSONArray("messages")?.let { mArr ->
                    for (j in 0 until mArr.length()) {
                        val m = mArr.optJSONObject(j) ?: continue
                        val role = runCatching { ChatRole.valueOf(m.optString("role", "USER")) }.getOrDefault(ChatRole.USER)
                        val evObj = m.optJSONObject("evidence")
                        val evidence = if (evObj != null) {
                            val ids = mutableListOf<Long>()
                            evObj.optJSONArray("transactionIds")?.let { a ->
                                val limit = minOf(a.length(), MAX_EVIDENCE_TX_IDS)
                                for (k in 0 until limit) ids.add(a.optLong(k))
                            }
                            EvidenceSummary(
                                periodLabel = evObj.optString("periodLabel", ""),
                                entryCount = evObj.optInt("entryCount", ids.size),
                                transactionIds = ids,
                                description = evObj.optString("description", "")
                            )
                        } else null
                        msgs.add(
                            AdvisoryChatMessage(
                                id = m.optString("id"),
                                role = role,
                                text = m.optString("text", "").take(MAX_MESSAGE_TEXT_CHARS),
                                timestampMillis = m.optLong("timestampMillis", System.currentTimeMillis()),
                                isDeepReview = m.optBoolean("isDeepReview", false),
                                isDietAnalysis = m.optBoolean("isDietAnalysis", false),
                                poweredByCloudGemini = m.optBoolean("poweredByCloudGemini", false),
                                evidence = evidence,
                                coachingTip = m.optString("coachingTip", "").take(MAX_COACHING_TIP_CHARS).ifBlank { null },
                                feedbackRating = if (m.has("feedbackRating") && !m.isNull("feedbackRating")) m.optInt("feedbackRating") else null
                            )
                        )
                    }
                }
                AdvisoryConversation(
                    id = o.optString("id"),
                    title = o.optString("title", "Financial Chat"),
                    createdAtMillis = o.optLong("createdAtMillis", System.currentTimeMillis()),
                    updatedAtMillis = o.optLong("updatedAtMillis", System.currentTimeMillis()),
                    messages = msgs,
                    coachingTipShown = o.optBoolean("coachingTipShown", false)
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveConversations(conversations: List<AdvisoryConversation>) {
        val trimmed = conversations.sortedByDescending { it.updatedAtMillis }.take(20)
        val arr = JSONArray()
        trimmed.forEach { conv ->
            val obj = JSONObject().apply {
                put("id", conv.id)
                put("title", conv.title)
                put("createdAtMillis", conv.createdAtMillis)
                put("updatedAtMillis", conv.updatedAtMillis)
                put("coachingTipShown", conv.coachingTipShown)
                val mArr = JSONArray()
                conv.messages.takeLast(60).forEach { m ->
                    mArr.put(JSONObject().apply {
                        put("id", m.id)
                        put("role", m.role.name)
                        put("text", m.text.take(MAX_MESSAGE_TEXT_CHARS))
                        put("timestampMillis", m.timestampMillis)
                        put("isDeepReview", m.isDeepReview)
                        put("isDietAnalysis", m.isDietAnalysis)
                        put("poweredByCloudGemini", m.poweredByCloudGemini)
                        if (m.coachingTip != null) put("coachingTip", m.coachingTip.take(MAX_COACHING_TIP_CHARS))
                        if (m.feedbackRating != null) put("feedbackRating", m.feedbackRating)
                        m.evidence?.let { ev ->
                            put("evidence", JSONObject().apply {
                                put("periodLabel", ev.periodLabel)
                                put("entryCount", ev.entryCount)
                                put("transactionIds", JSONArray(ev.transactionIds.take(MAX_EVIDENCE_TX_IDS)))
                                put("description", ev.description.take(300))
                            })
                        }
                    })
                }
                put("messages", mArr)
            }
            arr.put(obj)
        }
        prefs.edit().putString(KEY_CONVERSATIONS, arr.toString()).apply()
    }

    fun clearAllConversations() {
        prefs.edit().remove(KEY_CONVERSATIONS).apply()
    }
}
