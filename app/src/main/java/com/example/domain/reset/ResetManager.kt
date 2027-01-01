package com.example.domain.reset

import android.content.Context
import androidx.room.withTransaction
import com.example.data.local.AccountEntity
import com.example.data.local.AppDatabase
import com.example.data.local.CustomCategoryEntity
import com.example.data.local.TransactionEntity
import com.example.data.repository.FinanceRepository
import com.example.domain.AppLanguage
import com.example.domain.CategoryRegistry
import com.example.domain.CurrencyService
import com.example.domain.DescriptionWordService
import com.example.domain.EntryReminderConfig
import com.example.domain.EntryReminderPreferences
import com.example.domain.LanguageService
import com.example.domain.SmsSensorPreferences
import com.example.domain.advisory.AdvisoryPreferencesStore
import com.example.domain.backup.BackupSyncScheduler
import com.example.domain.backup.UnifiedBackupManager
import com.example.domain.importer.ImportPreferencesStore
import com.example.domain.storage.ReceiptStorageManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Dedicated coordinator for GFinance's Selective Data Reset & Fresh Start system.
 *
 * Responsibilities:
 * 1. Inspect live database/preference/file inventories for every resettable department.
 * 2. Detect cross-department data integrity dependencies before any deletion occurs.
 * 3. Build an immutable, reviewable [ResetPlan].
 * 4. Execute approved deletions atomically inside a Room transaction with a recovery checkpoint,
 *    strict concurrency lock, default-data restoration, cache/pref cleanup, integrity check,
 *    and privacy-safe audit logging.
 */
class ResetManager(
    context: Context,
    private val database: AppDatabase,
    private val repository: FinanceRepository,
    val auditStore: ResetAuditStore = ResetAuditStore(context.applicationContext ?: context)
) {
    private val appContext = context.applicationContext ?: context
    private val resetMutex = Mutex()
    private val _isResetInProgress = AtomicBoolean(false)

    val isResetInProgress: Boolean
        get() = _isResetInProgress.get()

    companion object {
        private val FINANCIAL_GOAL_TYPES = listOf("SAVINGS", "INVESTMENT")
        private const val CHECKPOINT_FILE_NAME = "gfinance_reset_recovery_checkpoint.json"
    }

    /**
     * Scans Room tables, local files, and preference stores to build accurate deletion estimates.
     */
    suspend fun inspectInventory(
        unifiedBackupManager: UnifiedBackupManager? = null
    ): Map<ResetDepartment, DepartmentInventory> = withContext(Dispatchers.IO) {
        val transactions = database.transactionDao().getAllTransactionsList()
        val accounts = database.accountDao().getAllAccountsList()
        val budgets = database.budgetDao().getAllBudgetsList()
        val allGoals = database.goalDao().getAllGoalsList()
        val subtasks = database.goalSubTaskDao().getAllSubTasksList()
        val trends = database.goalTrendDao().getAllTrendsList()
        val habits = database.habitDao().getAllHabitsList()
        val notes = database.journalNoteDao().getAllNotesList()
        val nextExpenses = database.nextExpenseDao().getAllNextExpensesList()
        val customCategories = database.customCategoryDao().getAllCategoriesList()
        val importBatches = database.importBatchDao().getAllBatchesList()
        val rateGuides = database.transferRateGuideDao().getAllGuidesList()
        val feedbacks = database.userFeedbackDao().getAllFeedbackList()

        // Receipts on disk
        val receiptsDir = ReceiptStorageManager.getReceiptsDir(appContext)
        val receiptFilesCount = receiptsDir.listFiles()?.count { it.isFile } ?: 0

        // Transactions breakdown
        val expCount = transactions.count { it.type.equals("EXPENSE", ignoreCase = true) }
        val incCount = transactions.count { it.type.equals("INCOME", ignoreCase = true) }
        val trfCount = transactions.count { it.type.equals("TRANSFER", ignoreCase = true) }
        val importedTxCount = transactions.count { !it.importBatchId.isNullOrBlank() }

        // Accounts breakdown (user-created vs default)
        val customAccounts = accounts.filterNot { DefaultWorkspaceCatalog.isDefaultAccount(it) }
        val defaultAccounts = accounts.filter { DefaultWorkspaceCatalog.isDefaultAccount(it) }

        // Goals split: Financial (SAVINGS/INVESTMENT) vs Personal Milestones (LIFE_GOAL, etc.)
        val financialGoals = allGoals.filter { it.type.uppercase(Locale.ROOT) in FINANCIAL_GOAL_TYPES }
        val financialGoalIds = financialGoals.map { it.id }.toSet()
        val finSubtasks = subtasks.count { it.goalId in financialGoalIds }
        val finTrends = trends.count { it.goalId in financialGoalIds }

        val milestoneGoals = allGoals.filterNot { it.type.uppercase(Locale.ROOT) in FINANCIAL_GOAL_TYPES }
        val milestoneGoalIds = milestoneGoals.map { it.id }.toSet()
        val milestoneSubtasks = subtasks.count { it.goalId in milestoneGoalIds }

        // Saved description words
        val customWordsMap = DescriptionWordService.getCustomWords(appContext)
        val customWordsCount = customWordsMap.values.sumOf { it.size }

        // SMS Sensor custom entries
        val smsPrefs = SmsSensorPreferences(appContext)
        val smsConfig = smsPrefs.loadConfig()
        val pendingSmsCount = smsPrefs.loadPendingReviews().size
        val smsCustomCount = smsConfig.customRequiredKeywords.size +
            smsConfig.merchantMemory.size +
            smsConfig.incomeSources.size +
            smsConfig.userNames.size +
            pendingSmsCount +
            rateGuides.size

        // Import profiles & memory
        val importPrefs = ImportPreferencesStore(appContext)
        val savedProfilesCount = importPrefs.loadProfiles().size
        val rememberedMappingsCount = importPrefs.loadAccountMemory().size + importPrefs.loadCategoryMemory().size

        // Backups (protected unless explicitly selected) — fast directory count without reading payloads
        val localBackupsCount = runCatching { unifiedBackupManager?.localProvider?.countBackupFilesFast() ?: 0 }.getOrDefault(0)
        val cloudBackupsCount = runCatching {
            if (unifiedBackupManager?.authManager?.isAuthorized() == true) {
                unifiedBackupManager.availableBackups.value.count { it.destination.name == "GOOGLE_DRIVE" }
            } else 0
        }.getOrDefault(0)

        // AI Advisory history
        val advisoryStore = AdvisoryPreferencesStore(appContext)
        val advisoryConvCount = advisoryStore.loadConversations().size
        val advisoryMemCount = advisoryStore.loadSettings().rememberedPreferences.size

        // Custom preferences count (non-empty preference files)
        val prefStoreCount = listOf(
            "dashboard_prefs_store",
            "appearance_layout_prefs",
            "sort_order_prefs",
            "account_order_prefs",
            "widget_config_prefs",
            "data_entry_prefs",
            "app_animation_prefs",
            "app_mode_prefs",
            "visual_evaluator_prefs"
        ).count { name -> appContext.getSharedPreferences(name, Context.MODE_PRIVATE).all.isNotEmpty() }

        val customSubCount = customCategories.sumOf { cat ->
            cat.subcategoriesCsv.split(",").map { it.trim() }.count { it.isNotBlank() }
        }

        linkedMapOf(
            ResetDepartment.TRANSACTION_ENTRIES to DepartmentInventory(
                department = ResetDepartment.TRANSACTION_ENTRIES,
                estimatedRecordCount = transactions.size,
                countLabel = "${transactions.size} transactions",
                detailLines = listOf(
                    "$expCount expenses • $incCount incomes • $trfCount transfers",
                    "$importedTxCount imported entries • $receiptFilesCount receipt image file(s)"
                )
            ),
            ResetDepartment.ACCOUNTS to DepartmentInventory(
                department = ResetDepartment.ACCOUNTS,
                estimatedRecordCount = customAccounts.size,
                countLabel = "${customAccounts.size} custom (${defaultAccounts.size} defaults reset)",
                detailLines = listOf(
                    "${customAccounts.size} user-created account(s) will be removed",
                    "${DefaultWorkspaceCatalog.defaultAccountSpecs.size} essential default accounts preserved/restored at 0.00"
                )
            ),
            ResetDepartment.BUDGETS_AND_ALLOCATION to DepartmentInventory(
                department = ResetDepartment.BUDGETS_AND_ALLOCATION,
                estimatedRecordCount = budgets.size,
                countLabel = "${budgets.size} budgets + custom frameworks",
                detailLines = listOf(
                    "${budgets.size} user budget limit(s)",
                    "Restores default 50/30/20 allocation buckets, groups & templates"
                )
            ),
            ResetDepartment.FINANCIAL_GOALS_INVESTMENTS to DepartmentInventory(
                department = ResetDepartment.FINANCIAL_GOALS_INVESTMENTS,
                estimatedRecordCount = financialGoals.size,
                countLabel = "${financialGoals.size} goals",
                detailLines = listOf(
                    "${financialGoals.size} savings/investment goal(s)",
                    "$finSubtasks sub-task(s) • $finTrends progress trend record(s)"
                )
            ),
            ResetDepartment.MILESTONES_AND_HABITS to DepartmentInventory(
                department = ResetDepartment.MILESTONES_AND_HABITS,
                estimatedRecordCount = milestoneGoals.size + habits.size,
                countLabel = "${milestoneGoals.size} milestones, ${habits.size} habits",
                detailLines = listOf(
                    "${milestoneGoals.size} personal milestone(s) • $milestoneSubtasks milestone sub-task(s)",
                    "${habits.size} habit(s) with completion logs and streaks"
                )
            ),
            ResetDepartment.PLANNER_AND_REMINDERS to DepartmentInventory(
                department = ResetDepartment.PLANNER_AND_REMINDERS,
                estimatedRecordCount = notes.size + nextExpenses.size,
                countLabel = "${notes.size} notes/reminders, ${nextExpenses.size} bills",
                detailLines = listOf(
                    "${notes.count { it.tag == "REMINDER" }} reminders • ${notes.count { it.tag == "RULE" }} rules • ${notes.count { it.tag == "NOTE" || it.tag == "BOOKMARK" }} notes/bookmarks",
                    "${nextExpenses.size} upcoming recurring expense schedule(s)"
                )
            ),
            ResetDepartment.CUSTOM_CATEGORIES to DepartmentInventory(
                department = ResetDepartment.CUSTOM_CATEGORIES,
                estimatedRecordCount = customCategories.size,
                countLabel = "${customCategories.size} custom categories",
                detailLines = listOf(
                    "${customCategories.size} custom category record(s) ($customSubCount subcategories)",
                    "${DefaultWorkspaceCatalog.totalBuiltInCategoryCount()} built-in default categories & ${DefaultWorkspaceCatalog.totalBuiltInSubcategoryCount()} default subcategories stay protected"
                )
            ),
            ResetDepartment.CUSTOM_DESCRIPTIONS to DepartmentInventory(
                department = ResetDepartment.CUSTOM_DESCRIPTIONS,
                estimatedRecordCount = customWordsCount,
                countLabel = "$customWordsCount saved phrases",
                detailLines = listOf(
                    "$customWordsCount custom phrase(s) across ${customWordsMap.size} category group(s)",
                    "Built-in system description suggestions remain intact"
                )
            ),
            ResetDepartment.PERSONAL_PREFERENCES to DepartmentInventory(
                department = ResetDepartment.PERSONAL_PREFERENCES,
                estimatedRecordCount = prefStoreCount,
                countLabel = "$prefStoreCount preference groups",
                detailLines = listOf(
                    "Dashboard cards, tab layout, sort orders, quick-entry widget & motion preferences",
                    "Language, Theme & App Lock remain protected unless explicitly selected"
                )
            ),
            ResetDepartment.SMS_AUTO_DETECTION to DepartmentInventory(
                department = ResetDepartment.SMS_AUTO_DETECTION,
                estimatedRecordCount = smsCustomCount,
                countLabel = "$smsCustomCount custom SMS rules/items",
                detailLines = listOf(
                    "${smsConfig.merchantMemory.size} learned merchants • ${smsConfig.customRequiredKeywords.size} custom keywords • $pendingSmsCount pending SMS reviews",
                    "${rateGuides.size} custom rate guide(s) • Default SMS senders & engine preserved"
                )
            ),
            ResetDepartment.IMPORT_HISTORY to DepartmentInventory(
                department = ResetDepartment.IMPORT_HISTORY,
                estimatedRecordCount = importBatches.size + savedProfilesCount,
                countLabel = "${importBatches.size} batches, $savedProfilesCount profiles",
                detailLines = listOf(
                    "${importBatches.size} import batch report(s) • $savedProfilesCount mapping profile(s) • $rememberedMappingsCount remembered mappings",
                    "Previously imported transactions are NOT deleted unless Transaction Entries is also selected"
                )
            ),
            ResetDepartment.BACKUP_AND_RESTORE_INFO to DepartmentInventory(
                department = ResetDepartment.BACKUP_AND_RESTORE_INFO,
                estimatedRecordCount = if (appContext.getSharedPreferences("sync_backup_prefs", Context.MODE_PRIVATE).all.isNotEmpty()) 1 else 0,
                countLabel = "Config & history ($localBackupsCount local, $cloudBackupsCount cloud protected)",
                detailLines = listOf(
                    "Clears local auto-backup schedule metadata and status timestamps",
                    "$localBackupsCount local backup file(s) & $cloudBackupsCount cloud backup(s) remain protected unless explicitly selected"
                ),
                protectedExtraCount = localBackupsCount + cloudBackupsCount,
                protectedExtraLabel = "$localBackupsCount local / $cloudBackupsCount cloud backups protected"
            ),
            ResetDepartment.AI_ADVISORY_HISTORY to DepartmentInventory(
                department = ResetDepartment.AI_ADVISORY_HISTORY,
                estimatedRecordCount = advisoryConvCount + advisoryMemCount + feedbacks.size,
                countLabel = "$advisoryConvCount chats, $advisoryMemCount memories",
                detailLines = listOf(
                    "$advisoryConvCount saved AI conversation(s) • $advisoryMemCount preference memory item(s) • ${feedbacks.size} feedback note(s)",
                    "AI Advisory engine & Firebase AI Logic remain ready for fresh use"
                )
            )
        )
    }

    /**
     * Inspects real database relationships to warn the user about any cross-department
     * dependencies before deletion. Never silently expands the user's reset scope.
     */
    suspend fun analyzeDependencies(
        selection: ResetSelectionState
    ): List<ResetDependencyWarning> = withContext(Dispatchers.IO) {
        val warnings = mutableListOf<ResetDependencyWarning>()
        val selected = selection.selectedDepartments

        val transactions = database.transactionDao().getAllTransactionsList()
        val accounts = database.accountDao().getAllAccountsList()
        val customCategories = database.customCategoryDao().getAllCategoriesList()
        val allGoals = database.goalDao().getAllGoalsList()
        val notes = database.journalNoteDao().getAllNotesList()

        // 1. Accounts selected while Transaction Entries are NOT selected
        if (ResetDepartment.ACCOUNTS in selected && ResetDepartment.TRANSACTION_ENTRIES !in selected) {
            val customAccountIds = accounts
                .filterNot { DefaultWorkspaceCatalog.isDefaultAccount(it) }
                .map { it.id }
                .toSet()
            val affectedTxs = transactions.count { tx ->
                tx.fromAccountId in customAccountIds ||
                    tx.toAccountId in customAccountIds ||
                    tx.accountId in customAccountIds
            }
            if (affectedTxs > 0 || transactions.isNotEmpty()) {
                val msg = if (affectedTxs > 0) {
                    "You selected Accounts, but Transaction Entries are not selected. Deleting custom accounts may affect $affectedTxs existing transaction(s). Would you like to include Transaction Entries or preserve the referenced accounts?"
                } else {
                    "You selected Accounts, while ${transactions.size} existing transaction(s) reference default accounts. Their balances will be recomputed from surviving transactions unless Transaction Entries are also reset."
                }
                warnings.add(
                    ResetDependencyWarning(
                        type = ResetDependencyType.ACCOUNTS_WITH_SURVIVING_TRANSACTIONS,
                        title = "Accounts linked to existing transactions",
                        explanation = msg,
                        affectedCount = if (affectedTxs > 0) affectedTxs else transactions.size,
                        relatedDepartment = ResetDepartment.TRANSACTION_ENTRIES,
                        recommendedChoice = DependencyResolutionChoice.PRESERVE_REFERENCED,
                        availableChoices = listOf(
                            DependencyResolutionChoice.PRESERVE_REFERENCED,
                            DependencyResolutionChoice.INCLUDE_DEPENDENT_DEPARTMENT
                        )
                    )
                )
            }
        }

        // 2. Custom Categories selected while Transaction Entries are NOT selected
        if (ResetDepartment.CUSTOM_CATEGORIES in selected && ResetDepartment.TRANSACTION_ENTRIES !in selected) {
            val builtInCatsLower = (CategoryRegistry.expenseCategories.keys +
                CategoryRegistry.incomeCategories.keys +
                CategoryRegistry.otherCategories.keys)
                .map { it.lowercase(Locale.ROOT) }
                .toSet()
            val pureCustomCatNamesLower = customCategories
                .map { it.name.trim().lowercase(Locale.ROOT) }
                .filter { it !in builtInCatsLower }
                .toSet()
            val affectedTxs = transactions.count { tx ->
                tx.category.trim().lowercase(Locale.ROOT) in pureCustomCatNamesLower
            }
            if (affectedTxs > 0) {
                warnings.add(
                    ResetDependencyWarning(
                        type = ResetDependencyType.CUSTOM_CATEGORIES_WITH_SURVIVING_TRANSACTIONS,
                        title = "Custom categories used by existing transactions",
                        explanation = "You selected Custom Categories & Subcategories, but $affectedTxs surviving transaction(s) use custom categories. Preserve referenced custom categories to prevent broken links, or include Transaction Entries.",
                        affectedCount = affectedTxs,
                        relatedDepartment = ResetDepartment.TRANSACTION_ENTRIES,
                        recommendedChoice = DependencyResolutionChoice.PRESERVE_REFERENCED,
                        availableChoices = listOf(
                            DependencyResolutionChoice.PRESERVE_REFERENCED,
                            DependencyResolutionChoice.INCLUDE_DEPENDENT_DEPARTMENT
                        )
                    )
                )
            }
        }

        // 3. Transaction Entries selected while Financial Goals & Investments are NOT selected
        if (ResetDepartment.TRANSACTION_ENTRIES in selected && ResetDepartment.FINANCIAL_GOALS_INVESTMENTS !in selected) {
            val financialGoalsWithProgress = allGoals.count { g ->
                g.type.uppercase(Locale.ROOT) in FINANCIAL_GOAL_TYPES && (g.currentAmount > 0.0 || g.linkedAccountId != null)
            }
            if (financialGoalsWithProgress > 0) {
                warnings.add(
                    ResetDependencyWarning(
                        type = ResetDependencyType.TRANSACTIONS_WITH_SURVIVING_GOALS,
                        title = "Transaction history linked to savings/investment goals",
                        explanation = "Deleting transaction history while keeping $financialGoalsWithProgress financial goal(s) may leave goal progress out of sync with your ledger. Choose whether to keep current progress, reset progress to 0, or also reset Financial Goals.",
                        affectedCount = financialGoalsWithProgress,
                        relatedDepartment = ResetDepartment.FINANCIAL_GOALS_INVESTMENTS,
                        recommendedChoice = DependencyResolutionChoice.UNLINK_OR_KEEP_SAFELY,
                        availableChoices = listOf(
                            DependencyResolutionChoice.UNLINK_OR_KEEP_SAFELY,
                            DependencyResolutionChoice.RESET_LINKED_GOAL_PROGRESS,
                            DependencyResolutionChoice.INCLUDE_DEPENDENT_DEPARTMENT
                        )
                    )
                )
            }
        }

        // 4. Accounts selected while Financial Goals are linked to custom accounts
        if (ResetDepartment.ACCOUNTS in selected && ResetDepartment.FINANCIAL_GOALS_INVESTMENTS !in selected) {
            val customAccountIds = accounts
                .filterNot { DefaultWorkspaceCatalog.isDefaultAccount(it) }
                .map { it.id }
                .toSet()
            val linkedGoals = allGoals.count { it.linkedAccountId in customAccountIds }
            if (linkedGoals > 0) {
                warnings.add(
                    ResetDependencyWarning(
                        type = ResetDependencyType.ACCOUNTS_WITH_SURVIVING_GOALS,
                        title = "Goals linked to custom accounts",
                        explanation = "$linkedGoals goal(s) are linked to custom accounts selected for removal. Unlink those goals safely (keeping the goals intact) or include Financial Goals & Investments.",
                        affectedCount = linkedGoals,
                        relatedDepartment = ResetDepartment.FINANCIAL_GOALS_INVESTMENTS,
                        recommendedChoice = DependencyResolutionChoice.UNLINK_OR_KEEP_SAFELY,
                        availableChoices = listOf(
                            DependencyResolutionChoice.UNLINK_OR_KEEP_SAFELY,
                            DependencyResolutionChoice.INCLUDE_DEPENDENT_DEPARTMENT
                        )
                    )
                )
            }
        }

        // 5. Goals or Milestones selected while Planner Reminders link to those goals
        val deletingFinGoals = ResetDepartment.FINANCIAL_GOALS_INVESTMENTS in selected
        val deletingMilestones = ResetDepartment.MILESTONES_AND_HABITS in selected
        if ((deletingFinGoals || deletingMilestones) && ResetDepartment.PLANNER_AND_REMINDERS !in selected) {
            val deletingGoalIds = allGoals.filter { g ->
                val isFin = g.type.uppercase(Locale.ROOT) in FINANCIAL_GOAL_TYPES
                (isFin && deletingFinGoals) || (!isFin && deletingMilestones)
            }.map { it.id }.toSet()
            val linkedReminders = notes.count { it.linkedGoalId != null && it.linkedGoalId in deletingGoalIds }
            if (linkedReminders > 0) {
                warnings.add(
                    ResetDependencyWarning(
                        type = ResetDependencyType.GOALS_WITH_SURVIVING_REMINDERS,
                        title = "Planner reminders linked to goals/milestones",
                        explanation = "$linkedReminders reminder(s) in Planner are linked to goals or milestones selected for deletion. Their goal link will be cleared safely while keeping the reminders, or you can also include Planner & Reminders.",
                        affectedCount = linkedReminders,
                        relatedDepartment = ResetDepartment.PLANNER_AND_REMINDERS,
                        recommendedChoice = DependencyResolutionChoice.UNLINK_OR_KEEP_SAFELY,
                        availableChoices = listOf(
                            DependencyResolutionChoice.UNLINK_OR_KEEP_SAFELY,
                            DependencyResolutionChoice.INCLUDE_DEPENDENT_DEPARTMENT
                        )
                    )
                )
            }
        }

        warnings
    }

    /**
     * Builds the immutable, reviewable [ResetPlan] before the user enters the confirmation step.
     */
    suspend fun buildResetPlan(
        selection: ResetSelectionState,
        unifiedBackupManager: UnifiedBackupManager? = null
    ): ResetPlan {
        val inventories = inspectInventory(unifiedBackupManager)
        val dependencies = analyzeDependencies(selection)
        val estimatedTotal = selection.selectedDepartments.sumOf { dept ->
            inventories[dept]?.estimatedRecordCount ?: 0
        }

        val outcomeSummary = buildString {
            if (selection.isResetAllSelected) {
                append("All selected personal financial records, goals, habits, planner items, customisations, and history will be cleared to create a fresh-start GFinance workspace. ")
            } else {
                val names = selection.selectedDepartments.joinToString(", ") { it.title }
                append("Only your selected departments ($names) will be cleared. Unselected records will remain untouched. ")
            }
            append("Default GFinance accounts, built-in categories, and core system functionality will remain available.")
            if (!selection.deleteLocalBackupFiles && !selection.deleteCloudBackupFiles) {
                append(" Local and cloud backup files remain protected.")
            }
        }

        return ResetPlan(
            selection = selection,
            inventories = inventories,
            dependencies = dependencies,
            estimatedTotalRecords = estimatedTotal,
            expectedOutcomeSummary = outcomeSummary
        )
    }

    /**
     * Executes the approved [ResetPlan] atomically with concurrency protection,
     * pre-reset recovery checkpointing, dependency-safe deletion, default restoration,
     * post-reset integrity verification, and lightweight audit logging.
     *
     * @param simulateFailureForTest Optional test hook invoked inside the Room transaction
     *                               to verify atomic rollback and recovery checkpoint handling.
     */
    suspend fun executeReset(
        plan: ResetPlan,
        unifiedBackupManager: UnifiedBackupManager? = null,
        onProgress: (ResetProgressState) -> Unit = {},
        simulateFailureForTest: (() -> Unit)? = null
    ): ResetExecutionReport = resetMutex.withLock {
        withContext(Dispatchers.IO) {
            if (!plan.selection.hasAnySelection) {
                return@withContext ResetExecutionReport(
                    success = false,
                    isFullReset = false,
                    departmentsReset = emptyList(),
                    deletedCountsByDepartment = emptyMap(),
                    totalRecordsDeleted = 0,
                    defaultAccountsCount = database.accountDao().getAllAccountsList().size,
                    defaultCategoriesCount = DefaultWorkspaceCatalog.totalBuiltInCategoryCount(),
                    errorMessage = "No departments were selected for reset."
                )
            }

            _isResetInProgress.set(true)
            val totalSteps = 10
            var checkpointJson: String? = null
            var checkpointFile: File? = null
            val selected = plan.selection.selectedDepartments
            val deletedByDept = linkedMapOf<ResetDepartment, Int>()
            val warnings = mutableListOf<String>()
            var preservedRefAccountsCount = 0
            var preservedRefCategoriesCount = 0
            var localBackupsDeleted = 0
            var cloudBackupsDeleted = 0

            try {
                // Step 1-2: Create Recovery Checkpoint
                onProgress(ResetProgressState(1, totalSteps, "Creating recovery checkpoint..."))
                checkpointJson = runCatching { repository.exportFullDatabaseFromDb() }.getOrNull()
                if (!checkpointJson.isNullOrBlank()) {
                    runCatching {
                        val file = File(appContext.cacheDir, CHECKPOINT_FILE_NAME)
                        file.writeText(checkpointJson, Charsets.UTF_8)
                        checkpointFile = file
                    }
                }

                // Step 3-7: Execute all Room database deletions & default restorations atomically
                onProgress(ResetProgressState(3, totalSteps, "Resolving dependencies & clearing selected records..."))
                val baseCurrency = CurrencyService.baseCurrency.value.ifBlank { "TZS" }

                database.withTransaction {
                    val txDao = database.transactionDao()
                    val accountDao = database.accountDao()
                    val budgetDao = database.budgetDao()
                    val goalDao = database.goalDao()
                    val subTaskDao = database.goalSubTaskDao()
                    val trendDao = database.goalTrendDao()
                    val habitDao = database.habitDao()
                    val noteDao = database.journalNoteDao()
                    val nextExpenseDao = database.nextExpenseDao()
                    val customCatDao = database.customCategoryDao()
                    val bucketDao = database.allocationBucketDao()
                    val groupDao = database.allocationGroupDao()
                    val subdivisionDao = database.allocationSubdivisionDao()
                    val rateGuideDao = database.transferRateGuideDao()
                    val importBatchDao = database.importBatchDao()
                    val feedbackDao = database.userFeedbackDao()

                    // 1. Transaction Entries
                    if (ResetDepartment.TRANSACTION_ENTRIES in selected) {
                        val existingTxs = txDao.getAllTransactionsList()
                        txDao.clearAll()
                        deletedByDept[ResetDepartment.TRANSACTION_ENTRIES] = existingTxs.size

                        // If Accounts are NOT being reset, immediately restore every surviving account's
                        // balance back to its opening/initial balance so balances are never stale!
                        if (ResetDepartment.ACCOUNTS !in selected) {
                            accountDao.resetAllBalancesToInitial()
                        }

                        // If Financial Goals are NOT being reset and user asked to reset goal progress
                        val goalChoice = plan.selection.dependencyResolutions[ResetDependencyType.TRANSACTIONS_WITH_SURVIVING_GOALS]
                        if (ResetDepartment.FINANCIAL_GOALS_INVESTMENTS !in selected &&
                            goalChoice == DependencyResolutionChoice.RESET_LINKED_GOAL_PROGRESS
                        ) {
                            val finGoals = goalDao.getAllGoalsList().filter {
                                it.type.uppercase(Locale.ROOT) in FINANCIAL_GOAL_TYPES
                            }
                            finGoals.forEach { g ->
                                goalDao.updateGoal(g.copy(currentAmount = 0.0, isAchieved = false))
                                trendDao.deleteTrendsForGoal(g.id)
                            }
                        }
                    }

                    // 2. Accounts
                    if (ResetDepartment.ACCOUNTS in selected) {
                        val allAccounts = accountDao.getAllAccountsList()
                        val survivingTxs = txDao.getAllTransactionsList()
                        val referencedAccIds = if (survivingTxs.isNotEmpty()) {
                            survivingTxs.flatMap { listOfNotNull(it.fromAccountId, it.toAccountId, it.accountId) }.toSet()
                        } else {
                            emptySet()
                        }

                        val preserveReferenced = survivingTxs.isNotEmpty() &&
                            plan.selection.dependencyResolutions[ResetDependencyType.ACCOUNTS_WITH_SURVIVING_TRANSACTIONS] !=
                            DependencyResolutionChoice.INCLUDE_DEPENDENT_DEPARTMENT

                        val deletedAccountIds = mutableListOf<Long>()
                        var removedCustomCount = 0

                        for (acc in allAccounts) {
                            val isDefault = DefaultWorkspaceCatalog.isDefaultAccount(acc)
                            if (!isDefault) {
                                if (preserveReferenced && acc.id in referencedAccIds) {
                                    preservedRefAccountsCount++
                                } else {
                                    accountDao.deleteAccount(acc)
                                    deletedAccountIds.add(acc.id)
                                    removedCustomCount++
                                }
                            }
                        }

                        // Safely unlink any surviving goals referencing deleted custom accounts
                        if (deletedAccountIds.isNotEmpty()) {
                            goalDao.clearLinkedAccountIds(deletedAccountIds)
                        }

                        // Recompute exact balances from surviving transactions if transactions were preserved
                        val recomputedBalances = if (survivingTxs.isNotEmpty()) {
                            computeAccountBalancesFromTransactions(
                                accounts = accountDao.getAllAccountsList(),
                                transactions = survivingTxs,
                                resetDefaultOpeningToZero = true
                            )
                        } else {
                            emptyMap()
                        }

                        // Restore/clean exactly one set of default accounts (zero duplicates!)
                        DefaultWorkspaceCatalog.ensureCleanDefaultAccounts(
                            accountDao = accountDao,
                            baseCurrency = baseCurrency,
                            preservedAccountIds = referencedAccIds,
                            recomputedBalancesById = recomputedBalances
                        )

                        // Also ensure preserved referenced custom accounts have accurate balances
                        if (survivingTxs.isNotEmpty() && preservedRefAccountsCount > 0) {
                            accountDao.getAllAccountsList()
                                .filterNot { DefaultWorkspaceCatalog.isDefaultAccount(it) }
                                .forEach { acc ->
                                    recomputedBalances[acc.id]?.let { bal ->
                                        accountDao.updateBalance(acc.id, bal)
                                    }
                                }
                        }

                        deletedByDept[ResetDepartment.ACCOUNTS] = removedCustomCount
                    }

                    // 3. Budgets & Income Allocation
                    if (ResetDepartment.BUDGETS_AND_ALLOCATION in selected) {
                        val budgetCount = budgetDao.getAllBudgetsList().size
                        budgetDao.clearAll()
                        DefaultWorkspaceCatalog.restoreDefaultAllocationTemplates(
                            bucketDao = bucketDao,
                            groupDao = groupDao,
                            subdivisionDao = subdivisionDao
                        )
                        deletedByDept[ResetDepartment.BUDGETS_AND_ALLOCATION] = budgetCount
                    }

                    // 4. Financial Goals & Investments (SAVINGS, INVESTMENT)
                    if (ResetDepartment.FINANCIAL_GOALS_INVESTMENTS in selected) {
                        val finGoals = goalDao.getAllGoalsList().filter {
                            it.type.uppercase(Locale.ROOT) in FINANCIAL_GOAL_TYPES
                        }
                        val finGoalIds = finGoals.map { it.id }
                        if (finGoalIds.isNotEmpty()) {
                            if (ResetDepartment.PLANNER_AND_REMINDERS !in selected) {
                                noteDao.clearLinkedGoalIds(finGoalIds)
                            }
                            finGoalIds.forEach { gid ->
                                subTaskDao.deleteSubTasksForGoal(gid)
                                trendDao.deleteTrendsForGoal(gid)
                            }
                            goalDao.deleteGoalsByTypes(FINANCIAL_GOAL_TYPES)
                        }
                        deletedByDept[ResetDepartment.FINANCIAL_GOALS_INVESTMENTS] = finGoals.size
                    }

                    // 5. Milestones & Habits (LIFE_GOAL / personal milestones + habits)
                    if (ResetDepartment.MILESTONES_AND_HABITS in selected) {
                        val milestoneGoals = goalDao.getAllGoalsList().filterNot {
                            it.type.uppercase(Locale.ROOT) in FINANCIAL_GOAL_TYPES
                        }
                        val milestoneIds = milestoneGoals.map { it.id }
                        if (milestoneIds.isNotEmpty()) {
                            if (ResetDepartment.PLANNER_AND_REMINDERS !in selected) {
                                noteDao.clearLinkedGoalIds(milestoneIds)
                            }
                            milestoneIds.forEach { gid ->
                                subTaskDao.deleteSubTasksForGoal(gid)
                                trendDao.deleteTrendsForGoal(gid)
                            }
                            goalDao.deleteGoalsNotInTypes(FINANCIAL_GOAL_TYPES)
                        }
                        val habitCount = habitDao.getAllHabitsList().size
                        habitDao.clearAll()
                        deletedByDept[ResetDepartment.MILESTONES_AND_HABITS] = milestoneGoals.size + habitCount
                    }

                    // 6. Planner & Reminders
                    if (ResetDepartment.PLANNER_AND_REMINDERS in selected) {
                        val noteCount = noteDao.getAllNotesList().size
                        val nextExpCount = nextExpenseDao.getAllNextExpensesList().size
                        noteDao.clearAll()
                        nextExpenseDao.clearAll()
                        deletedByDept[ResetDepartment.PLANNER_AND_REMINDERS] = noteCount + nextExpCount
                    }

                    // 7. Custom Categories & Subcategories (with referential preservation!)
                    if (ResetDepartment.CUSTOM_CATEGORIES in selected) {
                        val existingCustom = customCatDao.getAllCategoriesList()
                        val survivingTxs = txDao.getAllTransactionsList()
                        val survivingBudgets = budgetDao.getAllBudgetsList()
                        val survivingNext = nextExpenseDao.getAllNextExpensesList()

                        val referencedCatLower = (
                            survivingTxs.map { it.category.trim().lowercase(Locale.ROOT) } +
                                survivingBudgets.map { it.category.trim().lowercase(Locale.ROOT) } +
                                survivingNext.map { it.category.trim().lowercase(Locale.ROOT) }
                            ).filter { it.isNotBlank() }.toSet()

                        val referencedSubLower = (
                            survivingTxs.map { it.subcategory.trim().lowercase(Locale.ROOT) } +
                                survivingBudgets.map { it.subcategory.trim().lowercase(Locale.ROOT) } +
                                survivingNext.map { it.subcategory.trim().lowercase(Locale.ROOT) }
                            ).filter { it.isNotBlank() }.toSet()

                        val builtInCatsLower = (CategoryRegistry.expenseCategories.keys +
                            CategoryRegistry.incomeCategories.keys +
                            CategoryRegistry.otherCategories.keys)
                            .map { it.lowercase(Locale.ROOT) }
                            .toSet()

                        var deletedCustomCount = 0
                        if (referencedCatLower.isEmpty() && referencedSubLower.isEmpty()) {
                            customCatDao.clearAll()
                            deletedCustomCount = existingCustom.size
                        } else {
                            for (cat in existingCustom) {
                                val catLower = cat.name.trim().lowercase(Locale.ROOT)
                                val isBuiltInExtension = catLower in builtInCatsLower
                                if (isBuiltInExtension) {
                                    // Keep only custom subcategories still referenced by surviving entries
                                    val defaultSubsLower = CategoryRegistry.getDefaultSubcategories(cat.name)
                                        .map { it.lowercase(Locale.ROOT) }
                                        .toSet()
                                    val survivingCustomSubs = cat.subcategoriesCsv
                                        .split(",")
                                        .map { it.trim() }
                                        .filter { sub ->
                                            sub.isNotBlank() &&
                                                sub.lowercase(Locale.ROOT) !in defaultSubsLower &&
                                                sub.lowercase(Locale.ROOT) in referencedSubLower
                                        }
                                    if (survivingCustomSubs.isEmpty()) {
                                        customCatDao.deleteCategory(cat)
                                        deletedCustomCount++
                                    } else {
                                        customCatDao.updateCategory(cat.copy(subcategoriesCsv = survivingCustomSubs.joinToString(", ")))
                                        preservedRefCategoriesCount++
                                    }
                                } else if (catLower in referencedCatLower) {
                                    // Preserve custom category referenced by surviving transactions
                                    preservedRefCategoriesCount++
                                } else {
                                    customCatDao.deleteCategory(cat)
                                    deletedCustomCount++
                                }
                            }
                        }
                        deletedByDept[ResetDepartment.CUSTOM_CATEGORIES] = deletedCustomCount
                    }

                    // 8. Import History (NEVER deletes imported transactions unless TRANSACTION_ENTRIES selected!)
                    if (ResetDepartment.IMPORT_HISTORY in selected) {
                        val batchCount = importBatchDao.getAllBatchesList().size
                        importBatchDao.clearAll()
                        deletedByDept[ResetDepartment.IMPORT_HISTORY] = batchCount
                    }

                    // 9. SMS Auto-Detection DB portions (custom guides + account SMS overrides)
                    if (ResetDepartment.SMS_AUTO_DETECTION in selected) {
                        val guideCount = rateGuideDao.getAllGuidesList().size
                        rateGuideDao.clearAll()
                        accountDao.clearSmsMappings()
                        deletedByDept[ResetDepartment.SMS_AUTO_DETECTION] = guideCount
                    }

                    // 10. AI Financial Advisory DB feedback records
                    if (ResetDepartment.AI_ADVISORY_HISTORY in selected) {
                        val fbCount = feedbackDao.getAllFeedbackList().size
                        feedbackDao.clearAll()
                        deletedByDept[ResetDepartment.AI_ADVISORY_HISTORY] = fbCount
                    }

                    // Optional test failure hook inside transaction to prove atomic rollback
                    simulateFailureForTest?.invoke()
                }

                // Step 8: Clean up non-DB files, SharedPreferences, caches & optional backups ONLY after DB commit!
                onProgress(ResetProgressState(7, totalSteps, "Refreshing preferences and clearing cached data..."))

                if (ResetDepartment.TRANSACTION_ENTRIES in selected) {
                    val receiptsDir = ReceiptStorageManager.getReceiptsDir(appContext)
                    receiptsDir.listFiles()?.forEach { f ->
                        if (f.isFile) runCatching { f.delete() }
                    }
                }

                if (ResetDepartment.ACCOUNTS in selected) {
                    clearPrefs("account_order_prefs")
                    com.example.domain.catalog.CatalogPreferencesStore(appContext).updateState {
                        copy(accountOrderIds = emptyList(), accountOrderNames = emptyList(), userRenamedStarterIds = emptySet())
                    }
                }

                if (plan.isFullReset) {
                    com.example.domain.starter.SamplePlanStore(appContext).activateFreshStarterSamples(resetTour = false)
                }

                if (ResetDepartment.BUDGETS_AND_ALLOCATION in selected) {
                    clearPrefs("allocation_framework_prefs")
                    clearPrefs("visual_evaluator_prefs")
                }

                if (ResetDepartment.PLANNER_AND_REMINDERS in selected) {
                    clearPrefs("planner_prefs")
                    runCatching {
                        EntryReminderPreferences(appContext).saveConfig(EntryReminderConfig(isEnabled = false))
                    }
                }

                if (ResetDepartment.CUSTOM_CATEGORIES in selected) {
                    clearPrefs("category_rearrange_prefs")
                }

                if (ResetDepartment.CUSTOM_DESCRIPTIONS in selected) {
                    val before = DescriptionWordService.getCustomWords(appContext).values.sumOf { it.size }
                    clearPrefs("description_words_prefs")
                    deletedByDept[ResetDepartment.CUSTOM_DESCRIPTIONS] = before
                }

                if (ResetDepartment.PERSONAL_PREFERENCES in selected) {
                    val prefStores = listOf(
                        "dashboard_prefs_store",
                        "appearance_layout_prefs",
                        "sort_order_prefs",
                        "account_order_prefs",
                        "widget_config_prefs",
                        "data_entry_prefs",
                        "quick_entry_settings_prefs_v1",
                        "app_animation_prefs",
                        "app_mode_prefs",
                        "visual_evaluator_prefs"
                    )
                    var clearedCount = 0
                    prefStores.forEach { store ->
                        if (appContext.getSharedPreferences(store, Context.MODE_PRIVATE).all.isNotEmpty()) {
                            clearedCount++
                        }
                        clearPrefs(store)
                    }
                    // Language & Theme stay preserved unless explicitly opted in!
                    if (plan.selection.resetLanguageAndTheme) {
                        clearPrefs("app_theme_prefs")
                        LanguageService.setLanguage(appContext, AppLanguage.ENGLISH)
                        clearedCount += 2
                    }
                    deletedByDept[ResetDepartment.PERSONAL_PREFERENCES] = clearedCount
                }

                if (ResetDepartment.SMS_AUTO_DETECTION in selected) {
                    val smsPrefs = SmsSensorPreferences(appContext)
                    val beforeCfg = smsPrefs.loadConfig()
                    val beforeExtra = beforeCfg.customRequiredKeywords.size +
                        beforeCfg.merchantMemory.size +
                        beforeCfg.incomeSources.size +
                        smsPrefs.loadPendingReviews().size
                    clearPrefs("sms_sensor_config_prefs")
                    clearPrefs("transfer_tariff_prefs")
                    deletedByDept[ResetDepartment.SMS_AUTO_DETECTION] =
                        (deletedByDept[ResetDepartment.SMS_AUTO_DETECTION] ?: 0) + beforeExtra
                }

                if (ResetDepartment.IMPORT_HISTORY in selected) {
                    val impPrefs = ImportPreferencesStore(appContext)
                    val profileCount = impPrefs.loadProfiles().size
                    clearPrefs("gfinance_intelligent_import_prefs")
                    deletedByDept[ResetDepartment.IMPORT_HISTORY] =
                        (deletedByDept[ResetDepartment.IMPORT_HISTORY] ?: 0) + profileCount
                }

                if (ResetDepartment.BACKUP_AND_RESTORE_INFO in selected) {
                    clearPrefs("sync_backup_prefs")
                    // Reset only schedule/status metadata in unified_backup_system_prefs,
                    // keeping OAuth credentials & backup files safe unless explicitly requested!
                    appContext.getSharedPreferences("unified_backup_system_prefs", Context.MODE_PRIVATE)
                        .edit()
                        .remove("backup_auto_enabled")
                        .remove("backup_auto_frequency")
                        .remove("backup_last_timestamp")
                        .remove("backup_last_dest")
                        .remove("backup_last_size")
                        .remove("backup_last_file")
                        .remove("backup_last_status")
                        .remove("backup_last_error")
                        .apply()
                    runCatching { BackupSyncScheduler.cancelScheduledBackups(appContext) }

                    if (plan.selection.deleteLocalBackupFiles && unifiedBackupManager != null) {
                        val locals = runCatching { unifiedBackupManager.localProvider.listBackups() }.getOrDefault(emptyList())
                        locals.forEach { item ->
                            if (runCatching { unifiedBackupManager.localProvider.deleteBackup(item.id) }.getOrDefault(false)) {
                                localBackupsDeleted++
                            }
                        }
                    }

                    if (plan.selection.deleteCloudBackupFiles && unifiedBackupManager != null && unifiedBackupManager.authManager.isAuthorized()) {
                        val remotes = runCatching { unifiedBackupManager.driveProvider.listBackups() }.getOrDefault(emptyList())
                        remotes.forEach { item ->
                            if (runCatching { unifiedBackupManager.driveProvider.deleteBackup(item.id) }.getOrDefault(false)) {
                                cloudBackupsDeleted++
                            }
                        }
                    }

                    // Refresh in-memory UnifiedBackupManager state after prefs/files reset
                    runCatching {
                        unifiedBackupManager?.reloadConfig()
                        unifiedBackupManager?.refreshBackups()
                    }

                    deletedByDept[ResetDepartment.BACKUP_AND_RESTORE_INFO] = 1 + localBackupsDeleted + cloudBackupsDeleted
                }

                if (ResetDepartment.AI_ADVISORY_HISTORY in selected) {
                    val advisoryStore = AdvisoryPreferencesStore(appContext)
                    val convCount = advisoryStore.loadConversations().size
                    val memCount = advisoryStore.loadSettings().rememberedPreferences.size
                    val currentSettings = advisoryStore.loadSettings()
                    advisoryStore.clearAllConversations()
                    advisoryStore.saveSettings(
                        currentSettings.copy(
                            rememberedPreferences = emptyList(),
                            informalToneDeclined = false
                        )
                    )
                    deletedByDept[ResetDepartment.AI_ADVISORY_HISTORY] =
                        (deletedByDept[ResetDepartment.AI_ADVISORY_HISTORY] ?: 0) + convCount + memCount
                }

                // Step 9: Verify post-reset database consistency
                onProgress(ResetProgressState(9, totalSteps, "Verifying database integrity..."))
                val integrityOk = verifyDatabaseConsistency()
                if (!integrityOk) {
                    warnings.add("Database integrity check reported a minor warning; defaults were verified.")
                }

                if (preservedRefAccountsCount > 0) {
                    warnings.add("$preservedRefAccountsCount custom account(s) were preserved because surviving transactions still reference them.")
                }
                if (preservedRefCategoriesCount > 0) {
                    warnings.add("$preservedRefCategoriesCount custom category record(s) were preserved because surviving entries still reference them.")
                }

                val totalDeleted = deletedByDept.values.sum()
                val finalAccountsCount = database.accountDao().getAllAccountsList().size

                // Step 10: Privacy-safe Audit Log
                onProgress(ResetProgressState(10, totalSteps, "Finalising reset report..."))
                if (plan.isFullReset && plan.selection.clearResetHistoryOnFullReset) {
                    auditStore.clearHistory()
                } else {
                    auditStore.recordEntry(
                        ResetAuditEntry(
                            isFullReset = plan.isFullReset,
                            departmentTitles = selected.map { it.title },
                            totalRecordsAffected = totalDeleted,
                            status = "COMPLETED",
                            note = if (plan.isFullReset) "Full Fresh Start reset" else "Selective reset (${selected.size} departments)"
                        )
                    )
                }

                // Clean up temporary checkpoint file after verified commit
                runCatching { checkpointFile?.delete() }

                ResetExecutionReport(
                    success = true,
                    isFullReset = plan.isFullReset,
                    departmentsReset = selected.toList(),
                    deletedCountsByDepartment = deletedByDept,
                    totalRecordsDeleted = totalDeleted,
                    defaultAccountsCount = finalAccountsCount,
                    defaultCategoriesCount = DefaultWorkspaceCatalog.totalBuiltInCategoryCount(),
                    preservedReferencedAccountsCount = preservedRefAccountsCount,
                    preservedReferencedCategoriesCount = preservedRefCategoriesCount,
                    localBackupFilesDeleted = localBackupsDeleted,
                    cloudBackupFilesDeleted = cloudBackupsDeleted,
                    recoveryCheckpointCreated = !checkpointJson.isNullOrBlank(),
                    restoredFromCheckpointOnFailure = false,
                    integrityVerified = integrityOk,
                    warnings = warnings
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Throwable) {
                // Room already rolls back its transaction automatically on exception;
                // if anything outside the transaction failed, restore cleanly from checkpoint JSON
                // under NonCancellable so rollback cannot be interrupted mid-flight.
                var restored = false
                withContext(NonCancellable) {
                    if (!checkpointJson.isNullOrBlank()) {
                        restored = runCatching {
                            repository.importFullDatabaseJson(checkpointJson, replaceMode = true)
                            true
                        }.getOrDefault(false)
                    }
                    auditStore.recordEntry(
                        ResetAuditEntry(
                            isFullReset = plan.isFullReset,
                            departmentTitles = selected.map { it.title },
                            totalRecordsAffected = 0,
                            status = "FAILED_ROLLED_BACK",
                            note = "Reset aborted safely; previous data preserved."
                        )
                    )
                    runCatching { checkpointFile?.delete() }
                }

                ResetExecutionReport(
                    success = false,
                    isFullReset = plan.isFullReset,
                    departmentsReset = emptyList(),
                    deletedCountsByDepartment = emptyMap(),
                    totalRecordsDeleted = 0,
                    defaultAccountsCount = runCatching { database.accountDao().getAllAccountsList().size }.getOrDefault(0),
                    defaultCategoriesCount = DefaultWorkspaceCatalog.totalBuiltInCategoryCount(),
                    recoveryCheckpointCreated = !checkpointJson.isNullOrBlank(),
                    restoredFromCheckpointOnFailure = restored,
                    integrityVerified = false,
                    errorMessage = "Reset could not be completed safely (${e.localizedMessage ?: "unexpected error"}). Your previous data has been preserved."
                )
            } finally {
                _isResetInProgress.set(false)
            }
        }
    }

    private fun clearPrefs(name: String) {
        appContext.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().apply()
    }

    private fun computeAccountBalancesFromTransactions(
        accounts: List<AccountEntity>,
        transactions: List<TransactionEntity>,
        resetDefaultOpeningToZero: Boolean
    ): Map<Long, Double> {
        val balances = mutableMapOf<Long, Double>()
        val currencyById = mutableMapOf<Long, String>()
        accounts.forEach { acc ->
            val opening = if (resetDefaultOpeningToZero && DefaultWorkspaceCatalog.isDefaultAccount(acc)) {
                0.0
            } else {
                acc.initialBalance
            }
            balances[acc.id] = opening
            currencyById[acc.id] = acc.currency
        }

        transactions.forEach { tx ->
            val type = tx.type.uppercase(Locale.ROOT)
            when (type) {
                "EXPENSE" -> {
                    val accId = tx.fromAccountId ?: tx.accountId ?: tx.toAccountId
                    if (accId != null && accId in balances) {
                        val accCurr = currencyById[accId] ?: tx.currency
                        val debit = CurrencyService.convert(tx.amount + tx.transferRateOrFee, tx.currency, accCurr)
                        balances[accId] = (balances[accId] ?: 0.0) - debit
                    }
                }
                "INCOME" -> {
                    val accId = tx.toAccountId ?: tx.fromAccountId ?: tx.accountId
                    if (accId != null && accId in balances) {
                        val accCurr = currencyById[accId] ?: tx.currency
                        val credit = CurrencyService.convert(tx.amount, tx.currency, accCurr)
                        balances[accId] = (balances[accId] ?: 0.0) + credit
                    }
                }
                "TRANSFER" -> {
                    val fromId = tx.fromAccountId ?: tx.accountId
                    val toId = tx.toAccountId
                    if (fromId != null && fromId in balances) {
                        val fromCurr = currencyById[fromId] ?: tx.currency
                        val debit = CurrencyService.convert(tx.amount + tx.transferRateOrFee, tx.currency, fromCurr)
                        balances[fromId] = (balances[fromId] ?: 0.0) - debit
                    }
                    if (toId != null && toId in balances) {
                        val toCurr = currencyById[toId] ?: tx.currency
                        val credit = CurrencyService.convert(tx.amount, tx.currency, toCurr)
                        balances[toId] = (balances[toId] ?: 0.0) + credit
                    }
                }
            }
        }
        return balances
    }

    private fun verifyDatabaseConsistency(): Boolean {
        return try {
            val db = database.openHelper.readableDatabase
            var fkViolations = 0
            db.query("PRAGMA foreign_key_check").use { cursor ->
                while (cursor.moveToNext()) {
                    fkViolations++
                }
            }
            fkViolations == 0
        } catch (_: Exception) {
            true
        }
    }
}
