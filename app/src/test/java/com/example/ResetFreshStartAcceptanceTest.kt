package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.*
import com.example.data.repository.FinanceRepository
import com.example.domain.AppLanguage
import com.example.domain.CategoryRegistry
import com.example.domain.DescriptionWordService
import com.example.domain.LanguageService
import com.example.domain.SmsSensorPreferences
import com.example.domain.advisory.AdvisoryConversation
import com.example.domain.advisory.AdvisoryPreferencesStore
import com.example.domain.advisory.AdvisorMemoryItem
import com.example.domain.backup.UnifiedBackupManager
import com.example.domain.importer.ImportFormat
import com.example.domain.importer.ImportMappingProfile
import com.example.domain.importer.ImportPreferencesStore
import com.example.domain.reset.*
import com.example.domain.starter.StarterCatalog
import com.example.domain.storage.ReceiptStorageManager
import com.example.ui.screens.settings.SettingsSection
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ResetFreshStartAcceptanceTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repo: FinanceRepository
    private lateinit var resetManager: ResetManager

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = FinanceRepository(db)
        resetManager = ResetManager(context, db, repo)
        resetManager.auditStore.clearHistory()
    }

    @After
    fun teardown() {
        db.close()
    }

    // AC #1, #2, #3, #4, #8: Settings entry exists & Reset All master checkbox stays synchronized
    @Test
    fun ac1to4_settingsEntryAndResetAllMasterCheckboxSynchronization() {
        val section = SettingsSection.RESET_AND_FRESH_START
        assertEquals("Reset & Fresh Start", section.title)
        assertTrue(section.subtitle.contains("start afresh", ignoreCase = true))

        var state = ResetSelectionState()
        assertFalse(state.isResetAllSelected)
        assertFalse(state.hasAnySelection)

        // Toggle Master RESET ALL -> selects every department, keeps backup file deletion protected OFF
        state = state.toggleResetAll(true)
        assertTrue(state.isResetAllSelected)
        assertEquals(ResetDepartment.entries.size, state.selectedDepartments.size)
        assertFalse("Local backup files must stay protected by default", state.deleteLocalBackupFiles)
        assertFalse("Cloud backup files must stay protected by default", state.deleteCloudBackupFiles)

        // Deselect any one department -> RESET ALL automatically unchecks
        state = state.toggleDepartment(ResetDepartment.IMPORT_HISTORY, false)
        assertFalse(state.isResetAllSelected)
        assertEquals(ResetDepartment.entries.size - 1, state.selectedDepartments.size)

        // Manually re-selecting the last remaining department -> RESET ALL automatically re-checks
        state = state.toggleDepartment(ResetDepartment.IMPORT_HISTORY, true)
        assertTrue(state.isResetAllSelected)

        // Confirmation phrase requires RESET ALL vs RESET
        val fullPlan = ResetPlan(
            selection = state,
            inventories = emptyMap(),
            dependencies = emptyList(),
            estimatedTotalRecords = 10,
            expectedOutcomeSummary = "Full"
        )
        assertEquals("RESET ALL", fullPlan.requiredConfirmationPhrase)

        val partialPlan = fullPlan.copy(selection = state.toggleDepartment(ResetDepartment.ACCOUNTS, false))
        assertEquals("RESET", partialPlan.requiredConfirmationPhrase)
    }

    // AC #7, #9, #13: Selective Transaction reset updates balances, deletes receipts, keeps other departments intact
    @Test
    fun ac7_9_13_selectiveTransactionResetRecalculatesBalancesAndPreservesOtherDepartments() = runBlocking {
        val accId = db.accountDao().insertAccount(
            AccountEntity(
                name = "CRDB",
                type = "BANK",
                group = "Banks",
                currency = "TZS",
                initialBalance = 500_000.0,
                currentBalance = 420_000.0,
                sourceId = StarterCatalog.ID_ACC_CRDB
            )
        )

        // Create a dummy receipt file on disk
        val receiptFile = File(ReceiptStorageManager.getReceiptsDir(context), "receipt_test_reset.jpg")
        receiptFile.writeText("fake-jpeg-bytes")
        assertTrue(receiptFile.exists())

        // Insert ordinary + imported transactions
        db.transactionDao().insertTransaction(
            TransactionEntity(
                title = "Groceries",
                amount = 50_000.0,
                currency = "TZS",
                type = "EXPENSE",
                category = "Food & Beverages",
                fromAccountId = accId,
                receiptPath = receiptFile.absolutePath
            )
        )
        db.transactionDao().insertTransaction(
            TransactionEntity(
                title = "Imported Salary",
                amount = 30_000.0,
                currency = "TZS",
                type = "EXPENSE",
                category = "Transportation",
                fromAccountId = accId,
                importBatchId = "batch-001"
            )
        )
        db.importBatchDao().insertBatch(
            ImportBatchEntity(batchUuid = "batch-001", fileName = "sample.xlsx", fileFormat = "EXCEL", importedCount = 1)
        )
        db.budgetDao().insertBudget(BudgetEntity(category = "Food & Beverages", monthlyLimit = 200_000.0, monthYearKey = "2026-12"))
        db.habitDao().insertHabit(HabitEntity(title = "Daily Walk", currentStreak = 5))

        val selection = ResetSelectionState(selectedDepartments = setOf(ResetDepartment.TRANSACTION_ENTRIES))
        val plan = resetManager.buildResetPlan(selection)
        val report = resetManager.executeReset(plan)

        assertTrue(report.success)
        assertEquals(0, db.transactionDao().getAllTransactionsList().size)
        assertFalse("Receipt file should be deleted when transactions are reset", receiptFile.exists())

        // Account balance must be cleanly reset to opening/initial balance (500,000), NOT left stale at 420,000!
        val updatedAcc = db.accountDao().getAccountById(accId)!!
        assertEquals(500_000.0, updatedAcc.currentBalance, 0.01)

        // Unselected departments must remain 100% untouched!
        assertEquals(1, db.budgetDao().getAllBudgetsList().size)
        assertEquals(1, db.habitDao().getAllHabitsList().size)
        assertEquals(1, db.importBatchDao().getAllBatchesList().size)
    }

    // AC #7, #13: Deleting Import History must NOT delete previously imported transactions
    @Test
    fun ac13_resettingImportHistoryNeverDeletesImportedTransactions() = runBlocking {
        db.importBatchDao().insertBatch(
            ImportBatchEntity(batchUuid = "batch-keep-tx", fileName = "history.mmbak", fileFormat = "MMBAK", importedCount = 1)
        )
        db.transactionDao().insertTransaction(
            TransactionEntity(
                title = "Imported Bus Ticket",
                amount = 15_000.0,
                currency = "TZS",
                type = "EXPENSE",
                category = "Transportation",
                importBatchId = "batch-keep-tx"
            )
        )
        val impStore = ImportPreferencesStore(context)
        impStore.saveProfile(
            ImportMappingProfile(
                name = "Bank CSV",
                format = ImportFormat.CSV,
                headerSignature = listOf("Date", "Amount"),
                fieldByColumnIndex = emptyMap()
            )
        )

        val plan = resetManager.buildResetPlan(
            ResetSelectionState(selectedDepartments = setOf(ResetDepartment.IMPORT_HISTORY))
        )
        val report = resetManager.executeReset(plan)

        assertTrue(report.success)
        assertEquals(0, db.importBatchDao().getAllBatchesList().size)
        assertEquals(0, impStore.loadProfiles().size)
        // Imported transaction MUST survive because TRANSACTION_ENTRIES was NOT selected!
        assertEquals(1, db.transactionDao().getAllTransactionsList().size)
        assertEquals("Imported Bus Ticket", db.transactionDao().getAllTransactionsList().first().title)
    }

    // AC #5, #6, #7, #10, #11: Dependency detection & safe preservation of referenced accounts/categories
    @Test
    fun ac5_6_10_11_dependencyDetectionAndSafePreservationOfReferencedRecords() = runBlocking {
        val usedCustomAccId = db.accountDao().insertAccount(
            AccountEntity(name = "Airtel Money Business", type = "CASH", group = "Mobile Money", currency = "TZS", initialBalance = 100_000.0, currentBalance = 80_000.0)
        )
        db.accountDao().insertAccount(
            AccountEntity(name = "Unused Side Account", type = "CHECKING", group = "Banks", currency = "TZS", initialBalance = 50_000.0, currentBalance = 50_000.0)
        )
        db.customCategoryDao().insertCategory(CustomCategoryEntity(name = "Farm Supplies", type = "EXPENSE", subcategoriesCsv = "Seeds"))
        db.customCategoryDao().insertCategory(CustomCategoryEntity(name = "Unused Hobby", type = "EXPENSE", subcategoriesCsv = "Paints"))

        db.transactionDao().insertTransaction(
            TransactionEntity(
                title = "Maize Seeds",
                amount = 20_000.0,
                currency = "TZS",
                type = "EXPENSE",
                category = "Farm Supplies",
                subcategory = "Seeds",
                fromAccountId = usedCustomAccId
            )
        )

        val selection = ResetSelectionState(
            selectedDepartments = setOf(ResetDepartment.ACCOUNTS, ResetDepartment.CUSTOM_CATEGORIES)
        )
        val deps = resetManager.analyzeDependencies(selection)
        assertTrue(
            "Must detect Accounts dependency on surviving transactions",
            deps.any { it.type == ResetDependencyType.ACCOUNTS_WITH_SURVIVING_TRANSACTIONS && it.affectedCount == 1 }
        )
        assertTrue(
            "Must detect Custom Categories dependency on surviving transactions",
            deps.any { it.type == ResetDependencyType.CUSTOM_CATEGORIES_WITH_SURVIVING_TRANSACTIONS && it.affectedCount == 1 }
        )

        val plan = resetManager.buildResetPlan(selection)
        val report = resetManager.executeReset(plan)

        assertTrue(report.success)
        assertEquals(1, report.preservedReferencedAccountsCount)
        assertEquals(1, report.preservedReferencedCategoriesCount)

        // Unused custom account deleted, referenced custom account preserved with accurate balance (100k - 20k = 80k),
        // AND all 5 default accounts present with zero duplicates!
        val finalAccounts = db.accountDao().getAllAccountsList()
        assertTrue(finalAccounts.any { it.name == "Airtel Money Business" })
        assertFalse(finalAccounts.any { it.name == "Unused Side Account" })
        val defaultCount = finalAccounts.count { DefaultWorkspaceCatalog.isDefaultAccount(it) }
        assertEquals(DefaultWorkspaceCatalog.defaultAccountSpecs.size, defaultCount)
        assertEquals(80_000.0, finalAccounts.first { it.id == usedCustomAccId }.currentBalance, 0.01)

        // Unused custom category deleted, referenced custom category preserved, built-in defaults preserved
        val finalCustomCats = db.customCategoryDao().getAllCategoriesList()
        assertEquals(1, finalCustomCats.size)
        assertEquals("Farm Supplies", finalCustomCats.first().name)
        assertTrue(CategoryRegistry.expenseCategories.containsKey("Food & Beverages"))

        // Transaction itself was never silently deleted!
        assertEquals(1, db.transactionDao().getAllTransactionsList().size)
    }

    // AC #12: Goals vs Milestones/Habits separation & safe unlinking of Planner reminders
    @Test
    fun ac12_goalsAndMilestonesResetSeparatelyWithSafeReminderUnlinking() = runBlocking {
        val finGoalId = db.goalDao().insertGoal(
            GoalEntity(title = "Emergency Fund", targetAmount = 1_000_000.0, currentAmount = 250_000.0, type = "SAVINGS")
        )
        val milestoneId = db.goalDao().insertGoal(
            GoalEntity(title = "Complete Master's Degree", targetAmount = 500_000.0, currentAmount = 100_000.0, type = "LIFE_GOAL")
        )
        db.goalSubTaskDao().insertSubTask(GoalSubTaskEntity(goalId = finGoalId, title = "First 100k"))
        db.goalTrendDao().insertTrend(GoalTrendEntity(goalId = finGoalId, amountChange = 250_000.0, resultingAmount = 250_000.0, note = "Deposit"))
        db.habitDao().insertHabit(HabitEntity(title = "Morning Reading", currentStreak = 9))
        db.journalNoteDao().insertNote(
            JournalNoteEntity(title = "Top up Emergency Fund", content = "Monthly transfer", tag = "REMINDER", linkedGoalId = finGoalId)
        )

        // Reset ONLY Financial Goals & Investments
        val report1 = resetManager.executeReset(
            resetManager.buildResetPlan(ResetSelectionState(selectedDepartments = setOf(ResetDepartment.FINANCIAL_GOALS_INVESTMENTS)))
        )
        assertTrue(report1.success)

        val remainingGoals = db.goalDao().getAllGoalsList()
        assertEquals(1, remainingGoals.size)
        assertEquals(milestoneId, remainingGoals.first().id)
        assertEquals(0, db.goalSubTaskDao().getAllSubTasksList().size)
        assertEquals(0, db.goalTrendDao().getAllTrendsList().size)
        assertEquals(1, db.habitDao().getAllHabitsList().size)

        // Surviving reminder must have linkedGoalId safely cleared to null (zero orphaned references!)
        val survivingNote = db.journalNoteDao().getAllNotesList().first()
        assertNull(survivingNote.linkedGoalId)

        // Now reset Milestones & Habits
        val report2 = resetManager.executeReset(
            resetManager.buildResetPlan(ResetSelectionState(selectedDepartments = setOf(ResetDepartment.MILESTONES_AND_HABITS)))
        )
        assertTrue(report2.success)
        assertEquals(0, db.goalDao().getAllGoalsList().size)
        assertEquals(0, db.habitDao().getAllHabitsList().size)
    }

    // AC #14 & Section 11: Backups protected unless explicitly selected, and audit log stores zero PII
    @Test
    fun ac14_localBackupsProtectedByDefaultAndAuditLogContainsNoSensitiveData() = runBlocking {
        val backupManager = UnifiedBackupManager(context)
        val saveResult = backupManager.localProvider.saveBackup(
            fileName = "test_guard_backup.json",
            backupPackageJson = """{"version":1,"data":{"transactions":[]}}"""
        )
        assertTrue(saveResult.success)
        assertTrue(backupManager.localProvider.listBackups().isNotEmpty())

        db.transactionDao().insertTransaction(
            TransactionEntity(title = "SECRET_SALARY_999999", amount = 999_999.0, currency = "TZS", type = "INCOME", category = "Primary Salary")
        )

        // 1. Reset Backup Info WITHOUT enabling deleteLocalBackupFiles -> backup file stays SAFE!
        val planProtected = resetManager.buildResetPlan(
            ResetSelectionState(
                selectedDepartments = setOf(ResetDepartment.BACKUP_AND_RESTORE_INFO, ResetDepartment.TRANSACTION_ENTRIES),
                deleteLocalBackupFiles = false
            ),
            backupManager
        )
        val reportProtected = resetManager.executeReset(planProtected, backupManager)
        assertTrue(reportProtected.success)
        assertEquals(0, reportProtected.localBackupFilesDeleted)
        assertTrue("Local backup file must remain protected!", backupManager.localProvider.listBackups().isNotEmpty())

        // Verify privacy-safe audit log contains NO sensitive transaction title or amount
        val auditEntries = resetManager.auditStore.loadEntries()
        assertTrue(auditEntries.isNotEmpty())
        val auditSerialized = auditEntries.joinToString(" ") { "${it.departmentTitles} ${it.note} ${it.status}" }
        assertFalse(auditSerialized.contains("SECRET_SALARY"))
        assertFalse(auditSerialized.contains("999999"))

        // 2. Now explicitly opt in to delete local backup files -> file gets deleted cleanly!
        val planDeleteLocal = resetManager.buildResetPlan(
            ResetSelectionState(
                selectedDepartments = setOf(ResetDepartment.BACKUP_AND_RESTORE_INFO),
                deleteLocalBackupFiles = true
            ),
            backupManager
        )
        val reportDeleteLocal = resetManager.executeReset(planDeleteLocal, backupManager)
        assertTrue(reportDeleteLocal.success)
        assertTrue(reportDeleteLocal.localBackupFilesDeleted >= 1)
        assertTrue(backupManager.localProvider.listBackups().isEmpty())
    }

    // AC #16: Failed reset rolls back atomically and leaves zero inconsistent records
    @Test
    fun ac16_failedResetRollsBackAtomicallyLeavingDataIntact() = runBlocking {
        db.accountDao().insertAccount(AccountEntity(name = "Custom Vault", initialBalance = 100_000.0, currentBalance = 100_000.0))
        db.transactionDao().insertTransaction(TransactionEntity(title = "Must Survive Failure", amount = 25_000.0, currency = "TZS"))
        db.budgetDao().insertBudget(BudgetEntity(category = "Food & Beverages", monthlyLimit = 100_000.0, monthYearKey = "2026-12"))
        db.habitDao().insertHabit(HabitEntity(title = "Surviving Habit", currentStreak = 4))

        val plan = resetManager.buildResetPlan(ResetSelectionState().toggleResetAll(true))
        val report = resetManager.executeReset(
            plan = plan,
            simulateFailureForTest = { throw IllegalStateException("Simulated I/O failure mid-reset") }
        )

        assertFalse(report.success)
        assertNotNull(report.errorMessage)
        // Everything must be 100% preserved by atomic rollback / checkpoint!
        assertEquals(1, db.transactionDao().getAllTransactionsList().size)
        assertEquals("Must Survive Failure", db.transactionDao().getAllTransactionsList().first().title)
        assertEquals(1, db.budgetDao().getAllBudgetsList().size)
        assertEquals(1, db.habitDao().getAllHabitsList().size)
        assertEquals("FAILED_ROLLED_BACK", resetManager.auditStore.loadEntries().first().status)
    }

    // AC #10, #15, #17, #18: Full RESET ALL produces a clean fresh-start environment ready for normal use
    @Test
    fun ac10_15_17_18_resetAllProducesCleanFreshStartAndWorksNormallyAfterwards() = runBlocking {
        // Seed user data across every single department
        val customAccId = db.accountDao().insertAccount(
            AccountEntity(name = "My Old Wallet", initialBalance = 400_000.0, currentBalance = 350_000.0)
        )
        db.transactionDao().insertTransaction(
            TransactionEntity(title = "Old Lunch", amount = 50_000.0, currency = "TZS", type = "EXPENSE", fromAccountId = customAccId)
        )
        db.budgetDao().insertBudget(BudgetEntity(category = "Food & Beverages", monthlyLimit = 300_000.0, monthYearKey = "2026-12"))
        db.goalDao().insertGoal(GoalEntity(title = "Old Savings", targetAmount = 1_000_000.0, currentAmount = 200_000.0, type = "SAVINGS"))
        db.goalDao().insertGoal(GoalEntity(title = "Old Milestone", targetAmount = 500_000.0, currentAmount = 100_000.0, type = "LIFE_GOAL"))
        db.habitDao().insertHabit(HabitEntity(title = "Old Habit", currentStreak = 15))
        db.journalNoteDao().insertNote(JournalNoteEntity(title = "Old Note", content = "Old", tag = "NOTE"))
        db.nextExpenseDao().insertNextExpense(NextExpenseEntity(title = "Old Bill", amount = 60_000.0))
        db.customCategoryDao().insertCategory(CustomCategoryEntity(name = "Old Custom Cat", type = "EXPENSE", subcategoriesCsv = "Sub1"))
        db.importBatchDao().insertBatch(ImportBatchEntity(batchUuid = "old-batch", fileName = "old.json", fileFormat = "JSON"))
        db.userFeedbackDao().insertFeedback(UserFeedbackEntity(message = "Old feedback"))

        DescriptionWordService.addCustomWord(context, "Food & Beverages", "My Special Cafe")
        LanguageService.setLanguage(context, AppLanguage.SWAHILI)
        val advisoryStore = AdvisoryPreferencesStore(context)
        advisoryStore.saveConversations(listOf(AdvisoryConversation(title = "Old Chat")))
        advisoryStore.saveSettings(
            advisoryStore.loadSettings().copy(rememberedPreferences = listOf(AdvisorMemoryItem(summary = "Old memory")))
        )
        val smsPrefs = SmsSensorPreferences(context)
        smsPrefs.saveMerchantMemory("old_shop", "Food & Beverages")

        // Execute RESET ALL (with resetLanguageAndTheme = false -> Language must stay preserved!)
        val selection = ResetSelectionState().toggleResetAll(true)
        val plan = resetManager.buildResetPlan(selection)
        val report = resetManager.executeReset(plan)

        assertTrue(report.success)
        assertTrue(report.isFullReset)
        assertTrue(report.integrityVerified)

        // All user-generated records cleared
        assertEquals(0, db.transactionDao().getAllTransactionsList().size)
        assertEquals(0, db.budgetDao().getAllBudgetsList().size)
        assertEquals(0, db.goalDao().getAllGoalsList().size)
        assertEquals(0, db.habitDao().getAllHabitsList().size)
        assertEquals(0, db.journalNoteDao().getAllNotesList().size)
        assertEquals(0, db.nextExpenseDao().getAllNextExpensesList().size)
        assertEquals(0, db.customCategoryDao().getAllCategoriesList().size)
        assertEquals(0, db.importBatchDao().getAllBatchesList().size)
        assertEquals(0, db.userFeedbackDao().getAllFeedbackList().size)
        assertTrue(DescriptionWordService.getCustomWords(context).isEmpty())
        assertTrue(advisoryStore.loadConversations().isEmpty())
        assertTrue(advisoryStore.loadSettings().rememberedPreferences.isEmpty())
        assertTrue(smsPrefs.loadConfig().merchantMemory.isEmpty())

        // Default accounts restored cleanly (all 13 Tanzanian starter defaults, zero duplicates, all at 0.0 balance)
        val finalAccounts = db.accountDao().getAllAccountsList()
        assertEquals(DefaultWorkspaceCatalog.defaultAccountSpecs.size, finalAccounts.size)
        assertTrue(finalAccounts.all { DefaultWorkspaceCatalog.isDefaultAccount(it) })
        assertTrue(finalAccounts.all { it.currentBalance == 0.0 && it.initialBalance == 0.0 })

        // Default 50/30/20 allocation templates restored cleanly
        assertEquals(2, db.allocationGroupDao().getCount())

        // Built-in default categories & current Language preserved
        assertTrue(CategoryRegistry.expenseCategories.isNotEmpty())
        assertTrue(CategoryRegistry.incomeCategories.isNotEmpty())
        assertEquals(AppLanguage.SWAHILI, LanguageService.currentLanguage.value)

        // Post-reset normal app operation works seamlessly!
        val cashAccount = finalAccounts.first { it.sourceId == StarterCatalog.ID_ACC_CASH }
        val newEntry = repo.recordTransactionWithFeeAtomically(
            TransactionEntity(
                title = "Fresh Start Income",
                amount = 150_000.0,
                currency = "TZS",
                type = "INCOME",
                category = "Primary Salary",
                toAccountId = cashAccount.id
            )
        )
        assertTrue(newEntry.parentId > 0L)
        assertEquals(150_000.0, db.accountDao().getAccountById(cashAccount.id)!!.currentBalance, 0.01)

        // Restore English language for clean test teardown
        LanguageService.setLanguage(context, AppLanguage.ENGLISH)
    }
}
