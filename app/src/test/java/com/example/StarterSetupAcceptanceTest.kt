package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AccountEntity
import com.example.data.local.AppDatabase
import com.example.data.local.BudgetEntity
import com.example.data.local.TransactionEntity
import com.example.domain.AllocationStrategyFramework
import com.example.domain.AppLanguage
import com.example.domain.LanguageService
import com.example.domain.SmsCategoryCatalog
import com.example.domain.SmsOwnAccount
import com.example.domain.SmsParseAction
import com.example.domain.SmsSensorConfig
import com.example.domain.SmsTransactionParser
import com.example.domain.advisory.AdvisoryConsentAndSettings
import com.example.domain.advisory.AdvisoryDataTools
import com.example.domain.advisory.AdvisoryPeriod
import com.example.domain.catalog.AccountsCategoriesManager
import com.example.domain.catalog.CatalogPreferencesStore
import com.example.domain.importer.ImportFileMetadata
import com.example.domain.importer.ImportFormat
import com.example.domain.importer.ImportReconciliationEngine
import com.example.domain.importer.ImportTransactionDraft
import com.example.domain.importer.ParsedImportDocument
import com.example.domain.importer.SourceAccountHint
import com.example.domain.reset.DefaultWorkspaceCatalog
import com.example.domain.starter.SamplePlanCatalog
import com.example.domain.starter.SamplePlanStore
import com.example.domain.starter.StarterCatalog
import com.example.domain.starter.StarterSetupManager
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Acceptance test suite covering all 6 acceptance tests from the
 * GFinance Tanzanian Starter Setup specification, plus non-earnings income rules
 * and Sample Plan TZS 800,000 / 80-10-10 math verification.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StarterSetupAcceptanceTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var catalogPrefs: CatalogPreferencesStore
    private lateinit var sampleStore: SamplePlanStore
    private lateinit var starterManager: StarterSetupManager
    private lateinit var catalogManager: AccountsCategoriesManager

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        LanguageService.setLanguage(context, AppLanguage.ENGLISH)
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        catalogPrefs = CatalogPreferencesStore(context)
        catalogPrefs.clearAll()
        sampleStore = SamplePlanStore(context)
        sampleStore.removeAllSamples()
        starterManager = StarterSetupManager(context, db, sampleStore, catalogPrefs)
        catalogManager = AccountsCategoriesManager(context, db, catalogPrefs)
    }

    @After
    fun teardown() {
        LanguageService.setLanguage(context, AppLanguage.ENGLISH)
        db.close()
    }

    // =========================================================================
    // ACCEPTANCE TEST 1:
    // A new installation shows the defaults with zero balances and zero totals.
    // =========================================================================
    @Test
    fun acceptance1_newInstallationShowsStarterDefaultsWithZeroBalancesAndZeroTotals() = runBlocking {
        val didSeed = starterManager.seedOnFreshInstallIfEmpty(language = AppLanguage.ENGLISH)
        assertTrue(didSeed)

        val accounts = db.accountDao().getAllAccountsList()
        assertEquals(13, accounts.size)
        assertTrue("Every starter account must start at 0.0 initial balance", accounts.all { it.initialBalance == 0.0 })
        assertTrue("Every starter account must start at 0.0 current balance", accounts.all { it.currentBalance == 0.0 })
        assertTrue("Every starter account must carry a fixed starter sourceId", accounts.all { !it.sourceId.isNullOrBlank() })

        val names = accounts.map { it.name }.toSet()
        assertTrue("Cash in Hand" in names)
        assertTrue("M-Pesa (Vodacom)" in names)
        assertTrue("Mixx by Yas" in names)
        assertTrue("Airtel Money" in names)
        assertTrue("HaloPesa" in names)
        assertTrue("NMB" in names)
        assertTrue("CRDB" in names)
        assertTrue("Savings" in names)
        assertTrue("Kibubu" in names)
        assertTrue("UTT" in names)
        assertTrue("DSE (Soko la Hisa)" in names)
        assertTrue("Mgodi" in names)
        assertTrue("Others" in names)

        // Real ledger totals are strictly ZERO (samples live separately, never in Room tables)
        assertEquals(0, db.transactionDao().getTransactionCount())
        assertEquals(0, db.budgetDao().getAllBudgetsList().size)
        assertEquals(0, db.goalDao().getAllGoalsList().size)
        assertEquals(0, db.habitDao().getAllHabitsList().size)
        assertEquals(0, db.journalNoteDao().getAllNotesList().size)
        assertEquals(0.0, accounts.sumOf { it.currentBalance }, 0.001)

        // Samples are active in isolated store
        val sampleState = sampleStore.loadState()
        assertTrue(sampleState.samplesActive)
        assertEquals(10, sampleState.visibleBudgets().size)
        assertEquals(3, sampleState.visibleGoals().size)
        assertEquals(6, sampleState.visibleMilestones().size)
        assertEquals(3, sampleState.visibleHabits().size)
        assertEquals(7, sampleState.visibleReminders().size)
        assertEquals(5, sampleState.visibleRecords().size)
    }

    // =========================================================================
    // ACCEPTANCE TEST 2:
    // Choosing Kiswahili shows Swahili default names; switching back restores English.
    // =========================================================================
    @Test
    fun acceptance2_kiswahiliTranslatesDefaultsAndSwitchingBackRestoresEnglish() = runBlocking {
        starterManager.seedOnFreshInstallIfEmpty(language = AppLanguage.ENGLISH)

        // Switch to Kiswahili
        LanguageService.setLanguage(context, AppLanguage.SWAHILI)
        starterManager.applyLanguageToStarterAccounts(AppLanguage.SWAHILI)

        val swAccounts = db.accountDao().getAllAccountsList()
        val swBySourceId = swAccounts.associateBy { it.sourceId }
        assertEquals("Fedha Mkononi", swBySourceId[StarterCatalog.ID_ACC_CASH]!!.name)
        assertEquals("Taslimu", swBySourceId[StarterCatalog.ID_ACC_CASH]!!.group)
        assertEquals("Pesa za Simu", swBySourceId[StarterCatalog.ID_ACC_MPESA]!!.group)
        assertEquals("Benki", swBySourceId[StarterCatalog.ID_ACC_NMB]!!.group)
        assertEquals("Akiba", swBySourceId[StarterCatalog.ID_ACC_SAVINGS]!!.name)
        assertEquals("Akiba na Uwekezaji", swBySourceId[StarterCatalog.ID_ACC_SAVINGS]!!.group)
        assertEquals("Nyingine", swBySourceId[StarterCatalog.ID_ACC_OTHERS]!!.name)

        val swExpCats = catalogManager.buildCategoriesList("EXPENSE", emptyList(), emptyList(), language = AppLanguage.SWAHILI)
        assertEquals("Chakula na Vinywaji", swExpCats[0].name)
        assertEquals("Usafiri", swExpCats[1].name)
        assertEquals("Vocha na Intaneti", swExpCats[2].name)
        assertEquals("Nyumba na Huduma", swExpCats[3].name)
        assertEquals("Makato ya Miamala", swExpCats.first { it.isProtectedFees }.name)
        assertEquals("Nyingine", swExpCats.first { it.isProtectedOthers }.name)

        val swIncCats = catalogManager.buildCategoriesList("INCOME", emptyList(), emptyList(), language = AppLanguage.SWAHILI)
        assertEquals("Kipato Kikuu", swIncCats[0].name)
        assertEquals("Mkopo", swIncCats.first { it.name == "Mkopo" }.name)
        assertEquals("Mfano", SamplePlanCatalog.badgeLabel(AppLanguage.SWAHILI))

        // Switch back to English -> restores English default names
        LanguageService.setLanguage(context, AppLanguage.ENGLISH)
        starterManager.applyLanguageToStarterAccounts(AppLanguage.ENGLISH)

        val enAccounts = db.accountDao().getAllAccountsList().associateBy { it.sourceId }
        assertEquals("Cash in Hand", enAccounts[StarterCatalog.ID_ACC_CASH]!!.name)
        assertEquals("Cash", enAccounts[StarterCatalog.ID_ACC_CASH]!!.group)
        assertEquals("Savings", enAccounts[StarterCatalog.ID_ACC_SAVINGS]!!.name)
        assertEquals("Others", enAccounts[StarterCatalog.ID_ACC_OTHERS]!!.name)

        val enExpCats = catalogManager.buildCategoriesList("EXPENSE", emptyList(), emptyList(), language = AppLanguage.ENGLISH)
        assertEquals("Food & Beverages", enExpCats[0].name)
        assertEquals("Transport", enExpCats[1].name)
        assertEquals("Sample", SamplePlanCatalog.badgeLabel(AppLanguage.ENGLISH))
    }

    // =========================================================================
    // ACCEPTANCE TEST 3:
    // A renamed account keeps its name after a language change.
    // =========================================================================
    @Test
    fun acceptance3_renamedAccountKeepsItsCustomNameAfterLanguageChange() = runBlocking {
        starterManager.seedOnFreshInstallIfEmpty(language = AppLanguage.ENGLISH)

        val cashAcc = db.accountDao().getAllAccountsList().first { it.sourceId == StarterCatalog.ID_ACC_CASH }
        val userCreatedId = db.accountDao().insertAccount(
            AccountEntity(name = "Shop Float", type = "CASH", group = "Cash", currency = "TZS")
        )

        // User renames Cash in Hand -> "Pocket Cash"
        val renameRes = catalogManager.editAccount(cashAcc.id, "Pocket Cash", "cash", "#475569")
        assertTrue(renameRes.success)

        // Switch English -> Kiswahili -> English
        starterManager.applyLanguageToStarterAccounts(AppLanguage.SWAHILI)
        assertEquals("Pocket Cash", db.accountDao().getAccountById(cashAcc.id)!!.name)
        assertEquals("Shop Float", db.accountDao().getAccountById(userCreatedId)!!.name)
        // Meanwhile untouched Savings DID translate to Akiba!
        val savingsAcc = db.accountDao().getAllAccountsList().first { it.sourceId == StarterCatalog.ID_ACC_SAVINGS }
        assertEquals("Akiba", savingsAcc.name)

        starterManager.applyLanguageToStarterAccounts(AppLanguage.ENGLISH)
        assertEquals("Pocket Cash", db.accountDao().getAccountById(cashAcc.id)!!.name)
        assertEquals("Shop Float", db.accountDao().getAccountById(userCreatedId)!!.name)
        assertEquals("Savings", db.accountDao().getAccountById(savingsAcc.id)!!.name)
    }

    // =========================================================================
    // ACCEPTANCE TEST 4:
    // Updating or restoring the app adds no duplicate defaults.
    // =========================================================================
    @Test
    fun acceptance4_updatingOrRestoringAddsNoDuplicateDefaults() = runBlocking {
        // 1. Fresh install seeds once
        assertTrue(starterManager.seedOnFreshInstallIfEmpty())
        assertEquals(13, db.accountDao().getAllAccountsList().size)

        // 2. Subsequent app update / reopen never seeds again
        assertFalse(starterManager.seedOnFreshInstallIfEmpty())
        assertEquals(13, db.accountDao().getAllAccountsList().size)

        // 3. Restored user database (even with only 1 user account) never gets overwritten by starter seeding
        db.accountDao().clearAll()
        db.accountDao().insertAccount(AccountEntity(name = "Restored Custom Vault", currency = "TZS", currentBalance = 500_000.0))
        assertFalse(starterManager.seedOnFreshInstallIfEmpty())
        val afterRestoreCheck = db.accountDao().getAllAccountsList()
        assertEquals(1, afterRestoreCheck.size)
        assertEquals("Restored Custom Vault", afterRestoreCheck.first().name)

        // 4. Fresh-start reset deduplicates cleanly to exact 13 starter accounts
        DefaultWorkspaceCatalog.ensureCleanDefaultAccounts(db.accountDao())
        DefaultWorkspaceCatalog.ensureCleanDefaultAccounts(db.accountDao())
        val afterResetDefaults = db.accountDao().getAllAccountsList().filter { StarterCatalog.isStarterAccount(it) }
        assertEquals(13, afterResetDefaults.size)
        assertEquals(13, afterResetDefaults.map { it.sourceId }.distinct().size)
    }

    // =========================================================================
    // ACCEPTANCE TEST 5:
    // Removing samples leaves real data untouched (and "Use this" creates real data).
    // =========================================================================
    @Test
    fun acceptance5_removingSamplesLeavesRealDataUntouched() = runBlocking {
        starterManager.seedOnFreshInstallIfEmpty()

        val cashId = db.accountDao().getAllAccountsList().first { it.sourceId == StarterCatalog.ID_ACC_CASH }.id
        val realTxId = db.transactionDao().insertTransaction(
            TransactionEntity(title = "Real Lunch", amount = 7_500.0, currency = "TZS", type = "EXPENSE", category = "Food & Beverages", fromAccountId = cashId)
        )
        val realBudgetId = db.budgetDao().insertBudget(
            BudgetEntity(category = "Transport", monthlyLimit = 60_000.0, monthYearKey = "2027-01")
        )

        // Convert one sample budget & one sample goal via "Use this"
        val sampleFoodBudget = SamplePlanCatalog.sampleBudgets.first { it.id == "sample_b_food" }
        val convertedBudgetId = starterManager.convertSampleBudgetToReal(sampleFoodBudget, reviewedAmount = 220_000.0)
        val sampleEmergencyGoal = SamplePlanCatalog.sampleGoals.first { it.id == "sample_g_emergency" }
        val convertedGoalId = starterManager.convertSampleGoalToReal(sampleEmergencyGoal, AppLanguage.ENGLISH, reviewedTargetAmount = 1_500_000.0)

        assertFalse(sampleStore.loadState().visibleBudgets().any { it.id == "sample_b_food" })
        assertFalse(sampleStore.loadState().visibleGoals().any { it.id == "sample_g_emergency" })

        // Now Remove all samples
        val afterRemove = sampleStore.removeAllSamples()
        assertFalse(afterRemove.samplesActive)
        assertFalse(afterRemove.hasAnyVisibleSamples)

        // Verify ALL real data (pre-existing + converted via "Use this") is 100% untouched!
        assertNotNull(db.transactionDao().getTransactionById(realTxId))
        val budgets = db.budgetDao().getAllBudgetsList()
        assertTrue(budgets.any { it.id == realBudgetId })
        assertTrue(budgets.any { it.id == convertedBudgetId && it.monthlyLimit == 220_000.0 })
        val convertedGoal = db.goalDao().getGoalById(convertedGoalId)
        assertNotNull(convertedGoal)
        assertEquals(1_500_000.0, convertedGoal!!.targetAmount, 0.01)
    }

    // =========================================================================
    // ACCEPTANCE TEST 6:
    // SMS detection and import still match accounts after renaming or translation.
    // =========================================================================
    @Test
    fun acceptance6_smsDetectionAndImportStillMatchAccountsAfterRenamingOrTranslation() = runBlocking {
        starterManager.seedOnFreshInstallIfEmpty(language = AppLanguage.ENGLISH)

        // Translate to Kiswahili ("Cash in Hand" -> "Fedha Mkononi") AND rename M-Pesa -> "Simu Yangu"
        starterManager.applyLanguageToStarterAccounts(AppLanguage.SWAHILI)
        val mpesaAcc = db.accountDao().getAllAccountsList().first { it.sourceId == StarterCatalog.ID_ACC_MPESA }
        assertTrue(catalogManager.editAccount(mpesaAcc.id, "Simu Yangu", "mobile", "#DC2626").success)

        val currentAccounts = db.accountDao().getAllAccountsList()
        val renamedMpesa = currentAccounts.first { it.id == mpesaAcc.id }
        val translatedCash = currentAccounts.first { it.sourceId == StarterCatalog.ID_ACC_CASH }
        assertEquals("Simu Yangu", renamedMpesa.name)
        assertEquals("Fedha Mkononi", translatedCash.name)

        // 1. SMS detection still matches renamed "Simu Yangu" via fixed sourceId & senderIds!
        val ownSmsAccounts = currentAccounts.map { acc ->
            SmsOwnAccount(
                id = acc.id,
                name = acc.name,
                type = acc.type,
                group = acc.group,
                currency = acc.currency,
                senderIds = acc.smsSenderIdsCsv.split(",").map { it.trim() }.filter { it.isNotBlank() },
                sourceId = acc.sourceId
            )
        }
        val smsBody = "XYZ123456 Imethibitishwa. Umelipa Tsh15,000.00 kwa DUKA LA CHAKULA mnamo 01/01/27 saa 11:00. Salio lako jipya ni Tsh85,000.00."
        val smsResult = SmsTransactionParser.parseSms(
            senderAddress = "M-PESA",
            smsBody = smsBody,
            config = SmsSensorConfig(isEnabled = true, filterBySenders = true, filterByKeywords = false),
            fallbackCurrency = "TZS",
            ownAccounts = ownSmsAccounts,
            categoryCatalog = SmsCategoryCatalog(expenseGroups = mapOf("Food & Beverages" to listOf("Groceries"))),
            receivedAtMillis = System.currentTimeMillis()
        )
        assertEquals(SmsParseAction.ADD, smsResult.action)
        assertEquals("SMS must still resolve renamed M-Pesa account!", renamedMpesa.id, smsResult.fromAccountId)

        // 2. Intelligent Import still matches renamed "Simu Yangu" (from "M-Pesa") AND translated "Fedha Mkononi" (from "Cash in Hand")!
        val parsedDoc = ParsedImportDocument(
            metadata = ImportFileMetadata(
                fileName = "backup.xlsx",
                fileSizeBytes = 1024L,
                sha256 = "abc123",
                detectedFormat = ImportFormat.XLSX
            ),
            sheets = emptyList(),
            selectedSheetId = "sheet1",
            isStructuredNative = true,
            sourceAccounts = listOf(
                SourceAccountHint(sourceId = "src_mpesa", name = "M-Pesa", currency = "TZS"),
                SourceAccountHint(sourceId = "src_cash", name = "Cash in Hand", currency = "TZS")
            ),
            drafts = listOf(
                ImportTransactionDraft(
                    sourceRowNumber = 1,
                    dateMillis = System.currentTimeMillis(),
                    type = "EXPENSE",
                    amount = 15_000.0,
                    currency = "TZS",
                    title = "Groceries",
                    sourceAccountName = "M-Pesa",
                    sourceCategoryName = "Food & Beverages"
                ),
                ImportTransactionDraft(
                    sourceRowNumber = 2,
                    dateMillis = System.currentTimeMillis(),
                    type = "EXPENSE",
                    amount = 1_000.0,
                    currency = "TZS",
                    title = "Daladala",
                    sourceAccountName = "Cash in Hand",
                    sourceCategoryName = "Transport"
                )
            )
        )
        val reconciled = ImportReconciliationEngine.buildReconciliationState(
            document = parsedDoc,
            existingAccounts = currentAccounts,
            existingCustomCategories = emptyList(),
            defaultCurrency = "TZS"
        )
        val mpesaMatch = reconciled.accounts.first { it.sourceName == "M-Pesa" }
        val cashMatch = reconciled.accounts.first { it.sourceName == "Cash in Hand" }
        assertEquals("Import 'M-Pesa' must match renamed account", renamedMpesa.id, mpesaMatch.selectedExistingAccountId)
        assertEquals("Import 'Cash in Hand' must match translated 'Fedha Mkononi'", translatedCash.id, cashMatch.selectedExistingAccountId)
    }

    // =========================================================================
    // BONUS: Non-earnings income exclusion & TZS 800,000 / 80-10-10 Sample Plan math
    // =========================================================================
    @Test
    fun bonus_nonEarningsExcludedFromEarningsAndSamplePlanTotalsMatch800k() {
        val now = System.currentTimeMillis()
        val txs = listOf(
            TransactionEntity(id = 1, title = "Salary", amount = 800_000.0, currency = "TZS", type = "INCOME", category = "Primary Income", subcategory = "Salary", dateMillis = now),
            TransactionEntity(id = 2, title = "Bank Loan", amount = 500_000.0, currency = "TZS", type = "INCOME", category = "Loan", subcategory = "Bank", dateMillis = now),
            TransactionEntity(id = 3, title = "Mkopo wa Simu", amount = 100_000.0, currency = "TZS", type = "INCOME", category = "Mkopo", subcategory = "Mkopo wa Simu", dateMillis = now),
            TransactionEntity(id = 4, title = "Friend Repaid Loan", amount = 50_000.0, currency = "TZS", type = "INCOME", category = "Other Income", subcategory = "Loan Repaid to Me", dateMillis = now),
            TransactionEntity(id = 5, title = "Groceries", amount = 200_000.0, currency = "TZS", type = "EXPENSE", category = "Food & Beverages", subcategory = "Groceries", dateMillis = now)
        )
        val snap = AdvisoryDataTools.computePeriodSnapshot(
            allTransactions = txs,
            settings = AdvisoryConsentAndSettings(),
            period = AdvisoryPeriod.THIS_MONTH,
            baseCurrency = "TZS",
            nowMillis = now
        )
        assertEquals("Only real salary (800k) counts as earnings, excluding Loan & Loan Repaid to Me", 800_000.0, snap.totalIncome, 0.01)

        // Verify Sample Plan totals exact TZS 800,000 and 80/10/10 starter framework is present
        assertEquals(800_000.0, SamplePlanCatalog.sampleBudgets.sumOf { it.amountTzs }, 0.01)
        val starterFw = AllocationStrategyFramework.defaultFrameworks().first { it.id == "rule_tz_80_10_10" }
        assertEquals(100.0, starterFw.totalPercentage, 0.01)
        assertEquals("80/10/10", starterFw.formulaString)
    }
}
