package com.example.domain.starter

import android.content.Context
import androidx.room.withTransaction
import com.example.data.local.AppDatabase
import com.example.data.local.BudgetEntity
import com.example.data.local.GoalEntity
import com.example.data.local.HabitEntity
import com.example.data.local.JournalNoteEntity
import com.example.data.local.NextExpenseEntity
import com.example.domain.AppLanguage
import com.example.domain.EntryReminderPreferences
import com.example.domain.LanguageService
import com.example.domain.ReminderFrequency
import com.example.domain.catalog.CatalogPreferencesStore
import com.example.domain.reset.DefaultWorkspaceCatalog
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Coordinates fresh-install seeding, bilingual translation of untouched defaults,
 * and "Use this" conversion from isolated sample items into real Room records.
 */
class StarterSetupManager(
    context: Context,
    private val database: AppDatabase,
    val sampleStore: SamplePlanStore = SamplePlanStore(context),
    val catalogPrefsStore: CatalogPreferencesStore = CatalogPreferencesStore(context)
) {
    private val appContext = context.applicationContext ?: context

    /**
     * Seeds the 13 zero-balance Tanzanian starter accounts and default allocation templates
     * ONLY on a brand-new installation (empty accounts AND empty transactions).
     * Never overwrites existing or restored data and never creates duplicate defaults.
     *
     * Returns true if fresh starter seeding ran, false if skipped because data already exists.
     */
    suspend fun seedOnFreshInstallIfEmpty(
        language: AppLanguage = LanguageService.currentLanguage.value,
        baseCurrency: String = "TZS",
        activateSamples: Boolean = true
    ): Boolean {
        val seeded = database.withTransaction {
            val accCount = database.accountDao().getCount()
            val txCount = database.transactionDao().getTransactionCount()
            if (accCount > 0 || txCount > 0) {
                return@withTransaction false
            }

            val accounts = StarterCatalog.createInitialAccountEntities(
                language = language,
                currency = baseCurrency
            )
            database.accountDao().insertAccounts(accounts)

            if (database.allocationGroupDao().getCount() == 0) {
                DefaultWorkspaceCatalog.restoreDefaultAllocationTemplates(
                    bucketDao = database.allocationBucketDao(),
                    groupDao = database.allocationGroupDao(),
                    subdivisionDao = database.allocationSubdivisionDao()
                )
            }
            true
        }

        if (seeded && activateSamples) {
            sampleStore.activateFreshStarterSamples(resetTour = true)
        }
        return seeded
    }

    /**
     * Translates untouched default accounts (and their group labels) to [targetLanguage].
     *
     * Strictly preserves:
     * - Any account created by the user (no starter sourceId).
     * - Any starter account the user renamed (tracked in `userRenamedStarterIds` OR whose
     *   current name no longer matches a built-in English/Swahili default name).
     * - All IDs, balances, `sourceId`, `smsSenderIdsCsv`, phone numbers, and account numbers.
     */
    suspend fun applyLanguageToStarterAccounts(targetLanguage: AppLanguage): Int {
        val state = catalogPrefsStore.loadState()
        val renamedIds = state.userRenamedStarterIds
        var updatedCount = 0

        database.withTransaction {
            val allAccounts = database.accountDao().getAllAccountsList()
            for (acc in allAccounts) {
                val spec = StarterCatalog.findAccountSpec(acc) ?: continue
                val fixedId = spec.id
                // Never overwrite user-renamed accounts!
                if (fixedId in renamedIds) continue
                if (!spec.isDefaultName(acc.name)) continue

                val desiredName = spec.nameFor(targetLanguage)
                val desiredGroup = spec.groupFor(targetLanguage)
                val needsSourceIdBackfill = acc.sourceId.isNullOrBlank()
                if (acc.name != desiredName || acc.group != desiredGroup || needsSourceIdBackfill) {
                    database.accountDao().updateAccount(
                        acc.copy(
                            name = desiredName,
                            group = desiredGroup,
                            sourceId = acc.sourceId ?: fixedId,
                            smsSenderIdsCsv = acc.smsSenderIdsCsv.ifBlank { spec.smsSenderIdsCsv },
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                    updatedCount++
                }
            }
        }
        return updatedCount
    }

    // =========================================================================
    // "USE THIS" CONVERSION FROM ISOLATED SAMPLES TO REAL ITEMS
    // =========================================================================

    suspend fun convertSampleBudgetToReal(
        sample: SamplePlanCatalog.SampleBudget,
        reviewedAmount: Double = sample.amountTzs,
        monthYearKey: String = SimpleDateFormat("yyyy-MM", Locale.US).format(Date())
    ): Long {
        val id = database.budgetDao().insertBudget(
            BudgetEntity(
                category = sample.categoryEn,
                subcategory = sample.subcategoryEn,
                monthlyLimit = reviewedAmount.coerceAtLeast(1.0),
                monthYearKey = monthYearKey,
                alertThresholdPercent = 80
            )
        )
        sampleStore.dismissSampleItem(sample.id)
        return id
    }

    suspend fun convertSampleGoalToReal(
        sample: SamplePlanCatalog.SampleGoal,
        language: AppLanguage,
        reviewedTargetAmount: Double = sample.targetAmountTzs,
        reviewedTargetDateMillis: Long? = null
    ): Long {
        val now = System.currentTimeMillis()
        val targetMillis = reviewedTargetDateMillis ?: Calendar.getInstance().apply {
            timeInMillis = now
            add(Calendar.MONTH, sample.durationMonths)
        }.timeInMillis

        val linkedAccId = database.accountDao().getAllAccountsList()
            .firstOrNull { it.sourceId == sample.linkedStarterAccountId }
            ?.id

        val id = database.goalDao().insertGoal(
            GoalEntity(
                title = sample.titleFor(language),
                targetAmount = reviewedTargetAmount.coerceAtLeast(1.0),
                currentAmount = 0.0,
                targetDateMillis = targetMillis,
                type = sample.goalType,
                period = if (sample.durationMonths >= 18) "LONG_TERM" else "YEARLY",
                notes = "Target monthly contribution: TZS ${String.format(Locale.US, "%,.0f", sample.monthlyAmountTzs)}",
                createdAtMillis = now,
                linkedAccountId = linkedAccId
            )
        )
        sampleStore.dismissSampleItem(sample.id)
        return id
    }

    suspend fun convertSampleMilestoneToReal(
        sample: SamplePlanCatalog.SampleMilestone,
        language: AppLanguage,
        reviewedTargetAmount: Double = sample.targetAmountTzs
    ): Long {
        val now = System.currentTimeMillis()
        val targetMillis = Calendar.getInstance().apply {
            timeInMillis = now
            add(Calendar.MONTH, 6)
        }.timeInMillis
        val id = database.goalDao().insertGoal(
            GoalEntity(
                title = sample.titleFor(language),
                targetAmount = reviewedTargetAmount.coerceAtLeast(1.0),
                currentAmount = 0.0,
                targetDateMillis = targetMillis,
                type = "LIFE_GOAL",
                period = "MONTHLY",
                notes = sample.subtitleFor(language),
                createdAtMillis = now
            )
        )
        sampleStore.dismissSampleItem(sample.id)
        return id
    }

    suspend fun convertSampleHabitToReal(
        sample: SamplePlanCatalog.SampleHabit,
        language: AppLanguage
    ): Long {
        val id = database.habitDao().insertHabit(
            HabitEntity(
                title = sample.titleFor(language),
                category = "FINANCIAL",
                targetDaysPerWeek = sample.targetDaysPerWeek,
                currentStreak = 0,
                bestStreak = 0,
                description = sample.frequencyFor(language),
                colorHex = "#047857",
                timeOfDay = sample.timeOfDay,
                frequency = sample.frequencyCode,
                repsLabel = "1 ENTRY"
            )
        )
        sampleStore.dismissSampleItem(sample.id)
        return id
    }

    suspend fun convertSampleReminderToReal(
        sample: SamplePlanCatalog.SampleReminder,
        language: AppLanguage,
        reviewedAmount: Double? = sample.amountTzs,
        reviewedDueDateMillis: Long? = null
    ): Long {
        if (sample.isDailyEntryReminder) {
            val remPrefs = EntryReminderPreferences(appContext)
            val current = remPrefs.loadConfig()
            remPrefs.saveConfig(
                current.copy(
                    isEnabled = true,
                    hour = 20,
                    minute = 0,
                    frequency = ReminderFrequency.DAILY,
                    remindOnlyIfNoEntriesToday = true
                )
            )
            sampleStore.dismissSampleItem(sample.id)
            return 0L
        }

        val dueMillis = reviewedDueDateMillis ?: computeNextMonthlyDueMillis(sample.dayOfMonth ?: 1)
        val amount = reviewedAmount ?: sample.amountTzs

        val insertedId = if (amount != null && amount > 0.0) {
            database.nextExpenseDao().insertNextExpense(
                NextExpenseEntity(
                    title = sample.titleFor(language),
                    amount = amount,
                    currency = "TZS",
                    category = sample.categoryEn,
                    subcategory = sample.subcategoryEn,
                    recurrenceType = "MONTHLY",
                    customIntervalDays = 30,
                    nextDueDateMillis = dueMillis,
                    notes = sample.scheduleFor(language)
                )
            )
        } else {
            database.journalNoteDao().insertNote(
                JournalNoteEntity(
                    title = sample.titleFor(language),
                    content = sample.scheduleFor(language),
                    tag = "REMINDER",
                    dueDateMillis = dueMillis,
                    reminderAmount = amount
                )
            )
        }
        sampleStore.dismissSampleItem(sample.id)
        return insertedId
    }

    private fun computeNextMonthlyDueMillis(dayOfMonth: Int): Long {
        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 9)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            val maxDay = getActualMaximum(Calendar.DAY_OF_MONTH)
            val desiredDay = if (dayOfMonth < 0) maxDay else dayOfMonth.coerceIn(1, maxDay)
            set(Calendar.DAY_OF_MONTH, desiredDay)
            if (timeInMillis <= now.timeInMillis) {
                add(Calendar.MONTH, 1)
                val nextMax = getActualMaximum(Calendar.DAY_OF_MONTH)
                set(Calendar.DAY_OF_MONTH, if (dayOfMonth < 0) nextMax else dayOfMonth.coerceIn(1, nextMax))
            }
        }
        return target.timeInMillis
    }
}
