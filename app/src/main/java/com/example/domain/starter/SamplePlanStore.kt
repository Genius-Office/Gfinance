package com.example.domain.starter

import android.content.Context
import android.content.SharedPreferences
import com.example.domain.AppLanguage
import org.json.JSONArray
import org.json.JSONObject

/**
 * Completely isolated on-device sample plan for first-time Tanzanian users (TZS 800,000 persona).
 *
 * Guarantees:
 * - Stored in its own SharedPreferences state — NEVER inserted into real Room tables.
 * - Never changes account balances, reports, totals, AI advice, or SMS duplicate checks,
 *   and never triggers real system notifications.
 * - Every item displays a "Sample" / "Mfano" badge and translates automatically when
 *   switching English <-> Kiswahili.
 * - Budgets, goals, milestones, habits, and reminders can be turned into real items via "Use this"
 *   after user review; sample records are strictly read-only examples (cannot be converted).
 * - "Remove all samples" clears ONLY this store, leaving all real user data 100% untouched.
 */
object SamplePlanCatalog {

    data class SampleBudget(
        val id: String,
        val titleEn: String,
        val titleSw: String,
        val categoryEn: String,
        val subcategoryEn: String,
        val amountTzs: Double,
        val isSavingsTransferTarget: Boolean = false
    ) {
        fun titleFor(lang: AppLanguage): String = if (lang == AppLanguage.SWAHILI) titleSw else titleEn
    }

    data class SampleGoal(
        val id: String,
        val titleEn: String,
        val titleSw: String,
        val linkedStarterAccountId: String,
        val targetAmountTzs: Double,
        val monthlyAmountTzs: Double,
        val durationMonths: Int,
        val goalType: String // "SAVINGS" or "INVESTMENT"
    ) {
        fun titleFor(lang: AppLanguage): String = if (lang == AppLanguage.SWAHILI) titleSw else titleEn
    }

    data class SampleMilestone(
        val id: String,
        val titleEn: String,
        val titleSw: String,
        val subtitleEn: String,
        val subtitleSw: String,
        val targetAmountTzs: Double
    ) {
        fun titleFor(lang: AppLanguage): String = if (lang == AppLanguage.SWAHILI) titleSw else titleEn
        fun subtitleFor(lang: AppLanguage): String = if (lang == AppLanguage.SWAHILI) subtitleSw else subtitleEn
    }

    data class SampleHabit(
        val id: String,
        val titleEn: String,
        val titleSw: String,
        val frequencyEn: String,
        val frequencySw: String,
        val frequencyCode: String,
        val targetDaysPerWeek: Int,
        val timeOfDay: String
    ) {
        fun titleFor(lang: AppLanguage): String = if (lang == AppLanguage.SWAHILI) titleSw else titleEn
        fun frequencyFor(lang: AppLanguage): String = if (lang == AppLanguage.SWAHILI) frequencySw else frequencyEn
    }

    data class SampleReminder(
        val id: String,
        val titleEn: String,
        val titleSw: String,
        val amountTzs: Double?,
        val scheduleEn: String,
        val scheduleSw: String,
        val dayOfMonth: Int?, // 1..28, or -1 for last day of month, or null for daily 20:00
        val isDailyEntryReminder: Boolean = false,
        val categoryEn: String = "Home & Utilities",
        val subcategoryEn: String = ""
    ) {
        fun titleFor(lang: AppLanguage): String = if (lang == AppLanguage.SWAHILI) titleSw else titleEn
        fun scheduleFor(lang: AppLanguage): String = if (lang == AppLanguage.SWAHILI) scheduleSw else scheduleEn
    }

    /**
     * Read-only example records — NEVER convertible via "Use this", NEVER affect balances/totals.
     */
    data class SampleRecord(
        val id: String,
        val titleEn: String,
        val titleSw: String,
        val amountTzs: Double,
        val type: String, // "INCOME", "EXPENSE", "TRANSFER"
        val categoryEn: String,
        val categorySw: String,
        val subcategoryEn: String,
        val subcategorySw: String,
        val fromAccountId: String?,
        val toAccountId: String?,
        val accountLabelEn: String,
        val accountLabelSw: String
    ) {
        fun titleFor(lang: AppLanguage): String = if (lang == AppLanguage.SWAHILI) titleSw else titleEn
        fun categoryFor(lang: AppLanguage): String = if (lang == AppLanguage.SWAHILI) categorySw else categoryEn
        fun subcategoryFor(lang: AppLanguage): String = if (lang == AppLanguage.SWAHILI) subcategorySw else subcategoryEn
        fun accountLabelFor(lang: AppLanguage): String = if (lang == AppLanguage.SWAHILI) accountLabelSw else accountLabelEn
    }

    const val SAMPLE_MONTHLY_TAKE_HOME_TZS = 800_000.0

    val sampleBudgets: List<SampleBudget> = listOf(
        SampleBudget("sample_b_food", "Food & Beverages", "Chakula na Vinywaji", "Food & Beverages", "", 250_000.0),
        SampleBudget("sample_b_rent", "Rent", "Kodi ya Nyumba", "Home & Utilities", "Rent", 200_000.0),
        SampleBudget("sample_b_transport", "Transport", "Usafiri", "Transport", "", 80_000.0),
        SampleBudget("sample_b_utilities", "LUKU, water and gas", "LUKU, maji na gesi", "Home & Utilities", "", 60_000.0),
        SampleBudget("sample_b_airtime", "Airtime & Internet", "Vocha na Intaneti", "Airtime & Internet", "", 30_000.0),
        SampleBudget("sample_b_health", "Health", "Afya", "Health", "", 20_000.0),
        SampleBudget("sample_b_family", "Family & Friends", "Familia na Marafiki", "Family & Friends", "", 40_000.0),
        SampleBudget("sample_b_offerings", "Offerings", "Sadaka", "Offerings", "", 20_000.0),
        SampleBudget("sample_b_personal", "Personal", "Binafsi", "Personal", "", 20_000.0),
        SampleBudget("sample_b_savings", "Savings transfers", "Uhamisho wa Akiba", "Others", "", 80_000.0, isSavingsTransferTarget = true)
    )

    val sampleGoals: List<SampleGoal> = listOf(
        SampleGoal(
            id = "sample_g_emergency",
            titleEn = "Emergency fund",
            titleSw = "Akiba ya dharura",
            linkedStarterAccountId = StarterCatalog.ID_ACC_SAVINGS,
            targetAmountTzs = 1_200_000.0,
            monthlyAmountTzs = 50_000.0,
            durationMonths = 24,
            goalType = "SAVINGS"
        ),
        SampleGoal(
            id = "sample_g_phone",
            titleEn = "New phone",
            titleSw = "Simu mpya",
            linkedStarterAccountId = StarterCatalog.ID_ACC_KIBUBU,
            targetAmountTzs = 300_000.0,
            monthlyAmountTzs = 15_000.0,
            durationMonths = 20,
            goalType = "SAVINGS"
        ),
        SampleGoal(
            id = "sample_g_investment",
            titleEn = "First investment",
            titleSw = "Uwekezaji wa kwanza",
            linkedStarterAccountId = StarterCatalog.ID_ACC_UTT,
            targetAmountTzs = 180_000.0,
            monthlyAmountTzs = 15_000.0,
            durationMonths = 12,
            goalType = "INVESTMENT"
        )
    )

    val sampleMilestones: List<SampleMilestone> = listOf(
        SampleMilestone(
            id = "sample_m_ef_100k",
            titleEn = "Emergency fund: TZS 100,000",
            titleSw = "Akiba ya dharura: TZS 100,000",
            subtitleEn = "Step 1 of 4 (100k → 300k → 600k → 1.2M)",
            subtitleSw = "Hatua ya 1 kati ya 4 (100k → 300k → 600k → 1.2M)",
            targetAmountTzs = 100_000.0
        ),
        SampleMilestone(
            id = "sample_m_ef_300k",
            titleEn = "Emergency fund: TZS 300,000",
            titleSw = "Akiba ya dharura: TZS 300,000",
            subtitleEn = "Step 2 of 4 — builds a solid safety cushion",
            subtitleSw = "Hatua ya 2 kati ya 4 — hujenga kinga imara",
            targetAmountTzs = 300_000.0
        ),
        SampleMilestone(
            id = "sample_m_ef_600k",
            titleEn = "Emergency fund: TZS 600,000",
            titleSw = "Akiba ya dharura: TZS 600,000",
            subtitleEn = "Step 3 of 4 — halfway to your emergency goal",
            subtitleSw = "Hatua ya 3 kati ya 4 — nusu ya lengo la dharura",
            targetAmountTzs = 600_000.0
        ),
        SampleMilestone(
            id = "sample_m_ef_1200k",
            titleEn = "Emergency fund: TZS 1,200,000",
            titleSw = "Akiba ya dharura: TZS 1,200,000",
            subtitleEn = "Step 4 of 4 — full emergency fund milestone",
            subtitleSw = "Hatua ya 4 kati ya 4 — lengo kamili la akiba ya dharura",
            targetAmountTzs = 1_200_000.0
        ),
        SampleMilestone(
            id = "sample_m_7days",
            titleEn = "First 7 days of recording",
            titleSw = "Siku 7 za kwanza za kurekodi",
            subtitleEn = "Log your spending every day for 1 week",
            subtitleSw = "Rekodi matumizi yako kila siku kwa wiki 1",
            targetAmountTzs = 7.0
        ),
        SampleMilestone(
            id = "sample_m_30days",
            titleEn = "First 30 days of recording",
            titleSw = "Siku 30 za kwanza za kurekodi",
            subtitleEn = "Complete a full month of financial clarity",
            subtitleSw = "Kamilisha mwezi mzima wa ufuatiliaji wa fedha",
            targetAmountTzs = 30.0
        )
    )

    val sampleHabits: List<SampleHabit> = listOf(
        SampleHabit(
            id = "sample_h_record",
            titleEn = "Record today's spending",
            titleSw = "Rekodi matumizi ya leo",
            frequencyEn = "Daily",
            frequencySw = "Kila siku",
            frequencyCode = "EVERYDAY",
            targetDaysPerWeek = 7,
            timeOfDay = "EVENING"
        ),
        SampleHabit(
            id = "sample_h_savings",
            titleEn = "Put money into savings",
            titleSw = "Weka pesa kwenye akiba",
            frequencyEn = "Weekly",
            frequencySw = "Kila wiki",
            frequencyCode = "WEEKLY",
            targetDaysPerWeek = 1,
            timeOfDay = "ANYTIME"
        ),
        SampleHabit(
            id = "sample_h_budgets",
            titleEn = "Check budgets",
            titleSw = "Kagua bajeti",
            frequencyEn = "Sunday",
            frequencySw = "Jumapili",
            frequencyCode = "SUNDAY",
            targetDaysPerWeek = 1,
            timeOfDay = "EVENING"
        )
    )

    val sampleReminders: List<SampleReminder> = listOf(
        SampleReminder("sample_r_rent", "Rent", "Kodi ya nyumba", 200_000.0, "Monthly, day 1", "Kila mwezi, tarehe 1", 1, false, "Home & Utilities", "Rent"),
        SampleReminder("sample_r_luku", "LUKU", "LUKU", 30_000.0, "Monthly, day 5", "Kila mwezi, tarehe 5", 5, false, "Home & Utilities", "LUKU"),
        SampleReminder("sample_r_water", "Water", "Maji", 15_000.0, "Monthly, day 10", "Kila mwezi, tarehe 10", 10, false, "Home & Utilities", "Water"),
        SampleReminder("sample_r_gas", "Cooking gas", "Gesi", 15_000.0, "Monthly, day 15", "Kila mwezi, tarehe 15", 15, false, "Home & Utilities", "Cooking Gas"),
        SampleReminder("sample_r_internet", "Internet bundle", "Kifurushi", 30_000.0, "Monthly, day 1", "Kila mwezi, tarehe 1", 1, false, "Airtime & Internet", "Internet Bundles"),
        SampleReminder("sample_r_daily", "Record today's entries", "Rekodi miamala ya leo", null, "Daily, 20:00, only if none recorded", "Kila siku, saa 2:00 usiku kama hujarekodi", null, isDailyEntryReminder = true),
        SampleReminder("sample_r_monthly", "Monthly review", "Tathmini ya mwezi", null, "Last day of the month", "Siku ya mwisho ya mwezi", -1, false)
    )

    val sampleRecords: List<SampleRecord> = listOf(
        SampleRecord(
            id = "sample_tx_salary",
            titleEn = "Salary into NMB",
            titleSw = "Mshahara kwenda NMB",
            amountTzs = 800_000.0,
            type = "INCOME",
            categoryEn = "Primary Income",
            categorySw = "Kipato Kikuu",
            subcategoryEn = "Salary",
            subcategorySw = "Mshahara",
            fromAccountId = null,
            toAccountId = StarterCatalog.ID_ACC_NMB,
            accountLabelEn = "NMB",
            accountLabelSw = "NMB"
        ),
        SampleRecord(
            id = "sample_tx_transfer",
            titleEn = "NMB to M-Pesa transfer",
            titleSw = "Uhamisho NMB kwenda M-Pesa",
            amountTzs = 100_000.0,
            type = "TRANSFER",
            categoryEn = "Transfer",
            categorySw = "Uhamisho",
            subcategoryEn = "",
            subcategorySw = "",
            fromAccountId = StarterCatalog.ID_ACC_NMB,
            toAccountId = StarterCatalog.ID_ACC_MPESA,
            accountLabelEn = "NMB → M-Pesa (Vodacom)",
            accountLabelSw = "NMB → M-Pesa (Vodacom)"
        ),
        SampleRecord(
            id = "sample_tx_daladala",
            titleEn = "Daladala",
            titleSw = "Daladala",
            amountTzs = 1_000.0,
            type = "EXPENSE",
            categoryEn = "Transport",
            categorySw = "Usafiri",
            subcategoryEn = "Daladala",
            subcategorySw = "Daladala",
            fromAccountId = StarterCatalog.ID_ACC_CASH,
            toAccountId = null,
            accountLabelEn = "Cash in Hand",
            accountLabelSw = "Fedha Mkononi"
        ),
        SampleRecord(
            id = "sample_tx_groceries",
            titleEn = "Groceries",
            titleSw = "Mahitaji ya Nyumbani",
            amountTzs = 15_000.0,
            type = "EXPENSE",
            categoryEn = "Food & Beverages",
            categorySw = "Chakula na Vinywaji",
            subcategoryEn = "Groceries",
            subcategorySw = "Mahitaji ya Nyumbani",
            fromAccountId = StarterCatalog.ID_ACC_MPESA,
            toAccountId = null,
            accountLabelEn = "M-Pesa (Vodacom)",
            accountLabelSw = "M-Pesa (Vodacom)"
        ),
        SampleRecord(
            id = "sample_tx_luku",
            titleEn = "LUKU",
            titleSw = "Umeme (LUKU)",
            amountTzs = 10_000.0,
            type = "EXPENSE",
            categoryEn = "Home & Utilities",
            categorySw = "Nyumba na Huduma",
            subcategoryEn = "LUKU",
            subcategorySw = "Umeme",
            fromAccountId = StarterCatalog.ID_ACC_MPESA,
            toAccountId = null,
            accountLabelEn = "M-Pesa (Vodacom)",
            accountLabelSw = "M-Pesa (Vodacom)"
        )
    )

    fun badgeLabel(language: AppLanguage): String =
        if (language == AppLanguage.SWAHILI) "Mfano" else "Sample"
}

data class StarterSampleState(
    val samplesActive: Boolean = false,
    val dismissedSampleIds: Set<String> = emptySet(),
    val tourCompleted: Boolean = false
) {
    fun visibleBudgets(): List<SamplePlanCatalog.SampleBudget> =
        if (!samplesActive) emptyList() else SamplePlanCatalog.sampleBudgets.filterNot { it.id in dismissedSampleIds }

    fun visibleGoals(): List<SamplePlanCatalog.SampleGoal> =
        if (!samplesActive) emptyList() else SamplePlanCatalog.sampleGoals.filterNot { it.id in dismissedSampleIds }

    fun visibleMilestones(): List<SamplePlanCatalog.SampleMilestone> =
        if (!samplesActive) emptyList() else SamplePlanCatalog.sampleMilestones.filterNot { it.id in dismissedSampleIds }

    fun visibleHabits(): List<SamplePlanCatalog.SampleHabit> =
        if (!samplesActive) emptyList() else SamplePlanCatalog.sampleHabits.filterNot { it.id in dismissedSampleIds }

    fun visibleReminders(): List<SamplePlanCatalog.SampleReminder> =
        if (!samplesActive) emptyList() else SamplePlanCatalog.sampleReminders.filterNot { it.id in dismissedSampleIds }

    fun visibleRecords(): List<SamplePlanCatalog.SampleRecord> =
        if (!samplesActive) emptyList() else SamplePlanCatalog.sampleRecords.filterNot { it.id in dismissedSampleIds }

    val totalVisibleSampleCount: Int
        get() = visibleBudgets().size +
            visibleGoals().size +
            visibleMilestones().size +
            visibleHabits().size +
            visibleReminders().size +
            visibleRecords().size

    val hasAnyVisibleSamples: Boolean
        get() = totalVisibleSampleCount > 0
}

class SamplePlanStore(context: Context) {
    private val appContext = context.applicationContext ?: context
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    companion object {
        private const val PREFS_NAME = "gfinance_starter_samples_v1"
        private const val KEY_SAMPLES_ACTIVE = "samples_active"
        private const val KEY_DISMISSED_IDS = "dismissed_sample_ids_json"
        private const val KEY_TOUR_COMPLETED = "first_time_tour_completed"
    }

    @Synchronized
    fun loadState(): StarterSampleState {
        val active = prefs.getBoolean(KEY_SAMPLES_ACTIVE, false)
        val tourDone = prefs.getBoolean(KEY_TOUR_COMPLETED, false)
        val rawDismissed = prefs.getString(KEY_DISMISSED_IDS, null)
        val dismissed = runCatching {
            if (rawDismissed.isNullOrBlank()) emptySet()
            else {
                val arr = JSONArray(rawDismissed)
                (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }.toSet()
            }
        }.getOrDefault(emptySet())
        return StarterSampleState(
            samplesActive = active,
            dismissedSampleIds = dismissed,
            tourCompleted = tourDone
        )
    }

    @Synchronized
    fun activateFreshStarterSamples(resetTour: Boolean = false): StarterSampleState {
        val editor = prefs.edit()
            .putBoolean(KEY_SAMPLES_ACTIVE, true)
            .putString(KEY_DISMISSED_IDS, "[]")
        if (resetTour) {
            editor.putBoolean(KEY_TOUR_COMPLETED, false)
        }
        editor.apply()
        return loadState()
    }

    @Synchronized
    fun dismissSampleItem(sampleId: String): StarterSampleState {
        val current = loadState()
        val updated = current.dismissedSampleIds + sampleId
        val next = current.copy(dismissedSampleIds = updated)
        val stillHasAny = next.hasAnyVisibleSamples
        prefs.edit()
            .putBoolean(KEY_SAMPLES_ACTIVE, stillHasAny)
            .putString(KEY_DISMISSED_IDS, JSONArray(updated.toList()).toString())
            .apply()
        return loadState()
    }

    @Synchronized
    fun removeAllSamples(): StarterSampleState {
        prefs.edit()
            .putBoolean(KEY_SAMPLES_ACTIVE, false)
            .putString(KEY_DISMISSED_IDS, "[]")
            .apply()
        return loadState()
    }

    @Synchronized
    fun markTourCompleted(completed: Boolean = true): StarterSampleState {
        prefs.edit().putBoolean(KEY_TOUR_COMPLETED, completed).apply()
        return loadState()
    }

    @Synchronized
    fun exportJson(): JSONObject {
        val st = loadState()
        return JSONObject().apply {
            put("samplesActive", st.samplesActive)
            put("dismissedSampleIds", JSONArray(st.dismissedSampleIds.toList()))
            put("tourCompleted", st.tourCompleted)
        }
    }

    @Synchronized
    fun importJson(obj: JSONObject?): StarterSampleState {
        if (obj == null) return loadState()
        val dismissed = mutableListOf<String>()
        obj.optJSONArray("dismissedSampleIds")?.let { arr ->
            for (i in 0 until arr.length()) {
                arr.optString(i)?.takeIf { it.isNotBlank() }?.let { dismissed.add(it) }
            }
        }
        prefs.edit()
            .putBoolean(KEY_SAMPLES_ACTIVE, obj.optBoolean("samplesActive", false))
            .putString(KEY_DISMISSED_IDS, JSONArray(dismissed).toString())
            .putBoolean(KEY_TOUR_COMPLETED, obj.optBoolean("tourCompleted", true))
            .apply()
        return loadState()
    }
}
