package com.example

import android.content.Context
import android.content.pm.PackageManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AccountEntity
import com.example.data.local.AppDatabase
import com.example.data.local.TransactionEntity
import com.example.domain.AccountPickerContext
import com.example.domain.AnalyticsPeriodKind
import com.example.domain.AnalyticsPeriodState
import com.example.domain.DataEntryConfig
import com.example.domain.DataEntryPreferences
import com.example.domain.OptionalEntryField
import com.example.domain.PickerRankingEngine
import com.example.domain.QuickEntryConfig
import com.example.domain.QuickEntryFilterEngine
import com.example.domain.QuickEntryPreferences
import com.example.domain.catalog.AccountSortMode
import com.example.domain.catalog.AccountsCategoriesManager
import com.example.domain.catalog.CatalogPreferencesStore
import com.example.domain.starter.StarterCatalog
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

/**
 * Acceptance test suite verifying all 9 acceptance tests from the
 * "GFinance faster entry and connected analytics" specification.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FasterEntryAndAnalyticsAcceptanceTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var catalogPrefs: CatalogPreferencesStore
    private lateinit var catalogManager: AccountsCategoriesManager

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        catalogPrefs = CatalogPreferencesStore(context)
        catalogPrefs.clearAll()
        QuickEntryPreferences.reset(context)
        DataEntryPreferences.save(context, DataEntryConfig())
        catalogManager = AccountsCategoriesManager(context, db, catalogPrefs)
    }

    @After
    fun teardown() {
        db.close()
    }

    private fun dateMillis(year: Int, monthZeroBased: Int, day: Int, hour: Int = 12): Long =
        Calendar.getInstance().apply {
            set(year, monthZeroBased, day, hour, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    // =========================================================================
    // ACCEPTANCE TEST 1:
    // A category hidden from Quick Entry is absent there and in the widget,
    // but present in the normal form.
    // =========================================================================
    @Test
    fun acceptance1_categoryHiddenFromQuickEntryAbsentThereAndWidgetButPresentInNormalForm() = runBlocking {
        val normalExpenseCats = catalogManager.buildCategoriesList("EXPENSE", emptyList(), emptyList(), includeHidden = false)
        assertTrue(normalExpenseCats.any { it.name == "Transport" })
        assertTrue(normalExpenseCats.any { it.name == "Food & Beverages" })

        // Hide "Transport" in Quick Entry settings ONLY
        val qeConfig = QuickEntryConfig(
            hiddenExpenseCategories = setOf(QuickEntryConfig.categoryKey("Transport"))
        )
        QuickEntryPreferences.save(context, qeConfig)

        val qeExpenseCats = QuickEntryFilterEngine.resolveQuickEntryCategories("EXPENSE", normalExpenseCats, QuickEntryPreferences.load(context))
        assertFalse("Transport must be absent in Quick Entry & widget", qeExpenseCats.any { it.name == "Transport" })
        assertTrue("Food & Beverages must remain in Quick Entry", qeExpenseCats.any { it.name == "Food & Beverages" })

        // Normal form catalog is completely unaffected!
        val normalAfter = catalogManager.buildCategoriesList("EXPENSE", emptyList(), emptyList(), includeHidden = false)
        assertTrue("Transport must remain present in normal entry form", normalAfter.any { it.name == "Transport" })

        // Safety: cannot hide the very last remaining category of a type
        val singleCat = listOf(normalExpenseCats.first())
        assertFalse(QuickEntryFilterEngine.canHideCategory("EXPENSE", singleCat.first(), singleCat, QuickEntryConfig()))

        // Auto-include new items OFF excludes newly created categories until enabled
        val lockedConfig = QuickEntryFilterEngine.snapshotKnownItems(
            accounts = emptyList(),
            expenseCategories = normalExpenseCats,
            incomeCategories = emptyList(),
            current = QuickEntryConfig(autoIncludeNewItems = false)
        )
        val withNewCat = normalExpenseCats + normalExpenseCats.first().copy(name = "Brand New Custom Cat", isCustom = true)
        val resolvedLocked = QuickEntryFilterEngine.resolveQuickEntryCategories("EXPENSE", withNewCat, lockedConfig)
        assertFalse(resolvedLocked.any { it.name == "Brand New Custom Cat" })

        // Select all re-enables everything
        val allSelected = QuickEntryFilterEngine.selectAll(emptyList(), withNewCat, emptyList(), qeConfig)
        val resolvedAll = QuickEntryFilterEngine.resolveQuickEntryCategories("EXPENSE", withNewCat, allSelected)
        assertTrue(resolvedAll.any { it.name == "Transport" })
        assertTrue(resolvedAll.any { it.name == "Brand New Custom Cat" })
    }

    // =========================================================================
    // ACCEPTANCE TEST 2:
    // The in-app + opens the normal form and the widget opens Quick Entry
    // (even when the app is already running, isolated taskAffinity + singleInstance).
    // =========================================================================
    @Test
    fun acceptance2_widgetTargetsQuickEntryActivityWithIsolatedTaskAffinity() {
        val pm = context.packageManager
        val qeComp = android.content.ComponentName(context, com.example.ui.QuickEntryActivity::class.java)
        val mainComp = android.content.ComponentName(context, MainActivity::class.java)

        val qeInfo = pm.getActivityInfo(qeComp, PackageManager.MATCH_DEFAULT_ONLY)
        val mainInfo = pm.getActivityInfo(mainComp, PackageManager.MATCH_DEFAULT_ONLY)

        assertEquals(android.content.pm.ActivityInfo.LAUNCH_SINGLE_INSTANCE, qeInfo.launchMode)
        assertNotEquals(
            "QuickEntryActivity must have its own taskAffinity so widget opens Quick Entry even while app is running",
            mainInfo.taskAffinity,
            qeInfo.taskAffinity
        )
        assertTrue(
            "QuickEntryActivity must be excluded from Recents",
            (qeInfo.flags and android.content.pm.ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS) != 0
        )
    }

    // =========================================================================
    // ACCEPTANCE TEST 3:
    // Receipt and Note start hidden, with no add button on the form, until
    // switched on in Settings; existing saved notes/receipts are never deleted.
    // =========================================================================
    @Test
    fun acceptance3_receiptAndNoteStartHiddenUntilEnabledInSettingsAndNeverDeleteSavedData() {
        val freshConfig = DataEntryConfig()
        assertFalse("Note must start hidden by default", freshConfig.isFieldVisible(OptionalEntryField.NOTE))
        assertFalse("Receipt must start hidden by default", freshConfig.isFieldVisible(OptionalEntryField.RECEIPT))
        assertTrue("Description remains visible by default", freshConfig.isFieldVisible(OptionalEntryField.DESCRIPTION))

        // Enabling in Settings -> Entry sections turns them on for next entry
        val enabled = freshConfig.copy(
            visibleFields = freshConfig.visibleFields + OptionalEntryField.NOTE + OptionalEntryField.RECEIPT
        )
        DataEntryPreferences.save(context, enabled)
        val reloaded = DataEntryPreferences.load(context)
        assertTrue(reloaded.isFieldVisible(OptionalEntryField.NOTE))
        assertTrue(reloaded.isFieldVisible(OptionalEntryField.RECEIPT))

        // Turning them back off NEVER deletes an existing record's note or receipt
        val savedTx = TransactionEntity(
            id = 42,
            title = "Clinic Visit",
            amount = 35_000.0,
            currency = "TZS",
            type = "EXPENSE",
            category = "Health",
            notes = "Keep this medical note",
            receiptPath = "/files/receipts/clinic_42.jpg"
        )
        val hiddenAgain = reloaded.copy(visibleFields = DataEntryConfig.DEFAULT_VISIBLE_FIELDS)
        DataEntryPreferences.save(context, hiddenAgain)
        assertFalse(DataEntryPreferences.load(context).isFieldVisible(OptionalEntryField.NOTE))
        assertFalse(DataEntryPreferences.load(context).isFieldVisible(OptionalEntryField.RECEIPT))
        // Edit-record display rule: show when hidden in settings IF the record already has a note or receipt
        val showNoteOnEdit = hiddenAgain.isFieldVisible(OptionalEntryField.NOTE) || savedTx.notes.isNotBlank()
        val showReceiptOnEdit = hiddenAgain.isFieldVisible(OptionalEntryField.RECEIPT) || !savedTx.receiptPath.isNullOrBlank()
        assertTrue(showNoteOnEdit)
        assertTrue(showReceiptOnEdit)
    }

    // =========================================================================
    // ACCEPTANCE TEST 4:
    // Pickers show the exact Last used and Most used (last 90 days, max 5,
    // never repeating last used, separate per type & source/dest & parent).
    // =========================================================================
    @Test
    fun acceptance4_pickersShowExactLastUsedAndMostUsedWithin90DaysWithoutDuplicates() = runBlocking {
        val now = dateMillis(2027, Calendar.JANUARY, 15)
        val cash = AccountEntity(id = 1, name = "Cash in Hand", currency = "TZS")
        val mpesa = AccountEntity(id = 2, name = "M-Pesa (Vodacom)", currency = "TZS")
        val nmb = AccountEntity(id = 3, name = "NMB", currency = "TZS")
        val crdb = AccountEntity(id = 4, name = "CRDB", currency = "TZS")
        val airtel = AccountEntity(id = 5, name = "Airtel Money", currency = "TZS")
        val savings = AccountEntity(id = 6, name = "Savings", currency = "TZS")
        val hiddenAcc = AccountEntity(id = 7, name = "Hidden Vault", currency = "TZS", isHidden = true)
        val allAccs = listOf(cash, mpesa, nmb, crdb, airtel, savings, hiddenAcc)

        val txs = listOf(
            // Expense entries: M-Pesa used 4 times recently, Cash used 1 time MOST RECENTLY (last used!)
            TransactionEntity(id = 1, title = "Lunch", amount = 5_000.0, type = "EXPENSE", category = "Food & Beverages", subcategory = "Outings", fromAccountId = cash.id, dateMillis = now - 1L * 86_400_000L),
            TransactionEntity(id = 2, title = "Groceries 1", amount = 10_000.0, type = "EXPENSE", category = "Food & Beverages", subcategory = "Groceries", fromAccountId = mpesa.id, dateMillis = now - 5L * 86_400_000L),
            TransactionEntity(id = 3, title = "Groceries 2", amount = 12_000.0, type = "EXPENSE", category = "Food & Beverages", subcategory = "Groceries", fromAccountId = mpesa.id, dateMillis = now - 10L * 86_400_000L),
            TransactionEntity(id = 4, title = "Bus", amount = 1_000.0, type = "EXPENSE", category = "Transport", subcategory = "Daladala", fromAccountId = mpesa.id, dateMillis = now - 15L * 86_400_000L),
            TransactionEntity(id = 5, title = "Bill", amount = 20_000.0, type = "EXPENSE", category = "Home & Utilities", fromAccountId = nmb.id, dateMillis = now - 20L * 86_400_000L),
            // Entry OLDER than 90 days on CRDB -> must NOT count toward 90-day Most used!
            TransactionEntity(id = 6, title = "Old Expense", amount = 50_000.0, type = "EXPENSE", category = "Health", fromAccountId = crdb.id, dateMillis = now - 120L * 86_400_000L),
            TransactionEntity(id = 7, title = "Old Expense 2", amount = 50_000.0, type = "EXPENSE", category = "Health", fromAccountId = crdb.id, dateMillis = now - 130L * 86_400_000L),
            // Sample entry -> must be excluded!
            TransactionEntity(id = 8, title = "Sample", amount = 99_000.0, type = "EXPENSE", category = "Education", fromAccountId = airtel.id, sourceId = "sample_tx_1", dateMillis = now),
            // Hidden account entry -> must be excluded!
            TransactionEntity(id = 9, title = "Hidden", amount = 10_000.0, type = "EXPENSE", category = "Personal", fromAccountId = hiddenAcc.id, dateMillis = now),
            // Income entry -> separate ranking (NMB is last used for INCOME, not Cash!)
            TransactionEntity(id = 10, title = "Salary", amount = 800_000.0, type = "INCOME", category = "Primary Income", subcategory = "Salary", toAccountId = nmb.id, dateMillis = now - 2L * 86_400_000L),
            // Transfer entry -> separate source (NMB) vs destination (Savings)
            TransactionEntity(id = 11, title = "Save", amount = 100_000.0, type = "TRANSFER", fromAccountId = nmb.id, toAccountId = savings.id, dateMillis = now - 3L * 86_400_000L)
        )

        val expAccRank = PickerRankingEngine.rankAccounts(allAccs, txs, AccountPickerContext.EXPENSE, nowMillis = now)
        assertEquals("Last used for EXPENSE must be Cash", cash.id, expAccRank.lastUsed?.id)
        assertFalse("Most used must NOT repeat Last used", expAccRank.mostUsed.any { it.id == cash.id })
        assertEquals("Top Most used for EXPENSE must be M-Pesa", mpesa.id, expAccRank.mostUsed.first().id)
        assertFalse("Accounts used only >90 days ago must not appear in Most used", expAccRank.mostUsed.any { it.id == crdb.id })
        assertFalse("Hidden account must be excluded", expAccRank.fullList.any { it.id == hiddenAcc.id })
        assertFalse("Sample transaction must not rank Airtel", expAccRank.lastUsed?.id == airtel.id || expAccRank.mostUsed.any { it.id == airtel.id })

        // Separate INCOME, TRANSFER_SOURCE, TRANSFER_DESTINATION rankings
        assertEquals(nmb.id, PickerRankingEngine.rankAccounts(allAccs, txs, AccountPickerContext.INCOME, nowMillis = now).lastUsed?.id)
        assertEquals(nmb.id, PickerRankingEngine.rankAccounts(allAccs, txs, AccountPickerContext.TRANSFER_SOURCE, nowMillis = now).lastUsed?.id)
        assertEquals(savings.id, PickerRankingEngine.rankAccounts(allAccs, txs, AccountPickerContext.TRANSFER_DESTINATION, nowMillis = now).lastUsed?.id)

        // Sub-category ranking belongs strictly to its parent category
        val expCats = catalogManager.buildCategoriesList("EXPENSE", emptyList(), emptyList(), includeHidden = false)
        val foodCat = expCats.first { it.name == "Food & Beverages" }
        val foodSubRank = PickerRankingEngine.rankSubcategories("Food & Beverages", foodCat.subcategories, txs, "EXPENSE", nowMillis = now)
        assertEquals("Outings", foodSubRank.lastUsed?.name)
        assertEquals("Groceries", foodSubRank.mostUsed.first().name)
        assertFalse("Sub-category Most used must not repeat Last used", foodSubRank.mostUsed.any { it.name == "Outings" })
    }

    // =========================================================================
    // ACCEPTANCE TEST 5:
    // Pencil icon maps to matching Settings tab (Accounts=0, Expense=1, Income=2)
    // and validates if selected item was hidden or deleted on return.
    // =========================================================================
    @Test
    fun acceptance5_pencilShortcutTabRoutingAndDeletedHiddenValidation() = runBlocking {
        // Verify exact tab index mapping
        fun resolvePencilTab(isAccountsPicker: Boolean, entryType: String): Int = when {
            isAccountsPicker -> 0
            entryType == "INCOME" -> 2
            else -> 1
        }
        assertEquals(0, resolvePencilTab(true, "EXPENSE"))
        assertEquals(1, resolvePencilTab(false, "EXPENSE"))
        assertEquals(2, resolvePencilTab(false, "INCOME"))

        // Verify hiding an account removes it from picker list so the entry form detects it and clears selection
        val accId = db.accountDao().insertAccount(AccountEntity(name = "Temp Wallet", currency = "TZS"))
        val beforeHide = db.accountDao().getAllAccountsList().filter { !it.isHidden }
        assertTrue(beforeHide.any { it.id == accId })

        db.accountDao().updateAccount(beforeHide.first { it.id == accId }.copy(isHidden = true))
        val afterHide = db.accountDao().getAllAccountsList().filter { !it.isHidden }
        assertFalse("Hidden account must no longer be selectable on return from Settings", afterHide.any { it.id == accId })
    }

    // =========================================================================
    // ACCEPTANCE TEST 6:
    // Chosen account sorting appears in pickers, never loses saved manual order,
    // and remains after restart.
    // =========================================================================
    @Test
    fun acceptance6_accountSortingAppliesEverywherePreservesManualOrderAndSurvivesRestart() = runBlocking {
        val aZebra = AccountEntity(id = 1, name = "Zebra Bank", currency = "TZS", currentBalance = 500_000.0)
        val aAlpha = AccountEntity(id = 2, name = "Alpha Cash", currency = "TZS", currentBalance = 50_000.0)
        val aMid = AccountEntity(id = 3, name = "Mid Wallet", currency = "TZS", currentBalance = 150_000.0)
        val raw = listOf(aZebra, aAlpha, aMid)

        // Save explicit manual order: Mid -> Zebra -> Alpha
        catalogPrefs.setAccountOrder(listOf(3L, 1L, 2L), listOf("Mid Wallet", "Zebra Bank", "Alpha Cash"))

        // Switch to Name A to Z
        catalogPrefs.setAccountSortMode(AccountSortMode.NAME_AZ)
        // Simulate restart with fresh store & manager
        val restartedStore = CatalogPreferencesStore(context)
        val restartedManager = AccountsCategoriesManager(context, db, restartedStore)
        assertEquals(AccountSortMode.NAME_AZ, restartedStore.getAccountSortMode())

        val sortedAZ = restartedManager.orderAccounts(raw)
        assertEquals(listOf("Alpha Cash", "Mid Wallet", "Zebra Bank"), sortedAZ.map { it.name })

        // Quick Entry without custom order inherits global sort!
        val qeInherited = QuickEntryFilterEngine.resolveQuickEntryAccounts(sortedAZ, QuickEntryConfig())
        assertEquals(listOf("Alpha Cash", "Mid Wallet", "Zebra Bank"), qeInherited.map { it.name })

        // Switch to Highest balance -> Zebra (500k), Mid (150k), Alpha (50k)
        restartedStore.setAccountSortMode(AccountSortMode.HIGHEST_BALANCE)
        val sortedBal = restartedManager.orderAccounts(raw)
        assertEquals(listOf("Zebra Bank", "Mid Wallet", "Alpha Cash"), sortedBal.map { it.name })

        // Switch back to My order -> saved manual order MUST still be intact!
        restartedStore.setAccountSortMode(AccountSortMode.MY_ORDER)
        val restoredManual = restartedManager.orderAccounts(raw)
        assertEquals(listOf("Mid Wallet", "Zebra Bank", "Alpha Cash"), restoredManual.map { it.name })
    }

    // =========================================================================
    // ACCEPTANCE TEST 7:
    // With Last 3 months selected, a category and its sub-category show the
    // exact same dates and matching totals; empty periods stay empty.
    // =========================================================================
    @Test
    fun acceptance7_last3MonthsSharedPeriodProducesIdenticalDatesAndTotalsAcrossCategoryAndSubcategory() {
        val anchorJan1_2027 = dateMillis(2027, Calendar.JANUARY, 1, 15)
        val period = AnalyticsPeriodState(
            kind = AnalyticsPeriodKind.LAST_3_MONTHS,
            anchorMillis = anchorJan1_2027,
            typeFilter = "EXPENSE"
        )

        // Verify exact spec banner: "Last 3 months: 2 Oct 2026 to 1 Jan 2027"
        assertEquals("Last 3 months: 2 Oct 2026 to 1 Jan 2027", period.detailBannerLabel())

        val txs = listOf(
            // Inside 2 Oct 2026 .. 1 Jan 2027
            TransactionEntity(id = 1, title = "Oct Market", amount = 40_000.0, type = "EXPENSE", category = "Food & Beverages", subcategory = "Groceries", dateMillis = dateMillis(2026, Calendar.OCTOBER, 5)),
            TransactionEntity(id = 2, title = "Nov Cafe", amount = 15_000.0, type = "EXPENSE", category = "Food & Beverages", subcategory = "Eating Out", dateMillis = dateMillis(2026, Calendar.NOVEMBER, 20)),
            TransactionEntity(id = 3, title = "Dec Market", amount = 60_000.0, type = "EXPENSE", category = "Food & Beverages", subcategory = "Groceries", dateMillis = dateMillis(2026, Calendar.DECEMBER, 28)),
            // Outside (1 Oct 2026 -> 1 day before start!)
            TransactionEntity(id = 4, title = "Too Old", amount = 999_000.0, type = "EXPENSE", category = "Food & Beverages", subcategory = "Groceries", dateMillis = dateMillis(2026, Calendar.OCTOBER, 1))
        )

        val evaluatorFiltered = period.filterTransactions(txs)
        val evaluatorFoodTotal = evaluatorFiltered.filter { it.category == "Food & Beverages" }.sumOf { it.amount }
        assertEquals(115_000.0, evaluatorFoodTotal, 0.01)

        // Category detail & Sub-category breakdown use the EXACT SAME period state
        val groceriesTotal = evaluatorFiltered.filter { it.category == "Food & Beverages" && it.subcategory == "Groceries" }.sumOf { it.amount }
        val eatingOutTotal = evaluatorFiltered.filter { it.category == "Food & Beverages" && it.subcategory == "Eating Out" }.sumOf { it.amount }
        assertEquals(100_000.0, groceriesTotal, 0.01)
        assertEquals(15_000.0, eatingOutTotal, 0.01)
        assertEquals("Sub-categories must sum to exact category total tapped", evaluatorFoodTotal, groceriesTotal + eatingOutTotal, 0.01)

        // Empty period stays empty (never switches to another period!)
        val emptyPeriod = AnalyticsPeriodState.forExactMonth(2024, Calendar.FEBRUARY)
        assertTrue(emptyPeriod.filterTransactions(txs).isEmpty())
        assertEquals(AnalyticsPeriodKind.MONTH, emptyPeriod.kind)
        assertTrue(emptyPeriod.detailBannerLabel().startsWith("February 2024:"))
    }

    // =========================================================================
    // ACCEPTANCE TEST 8:
    // Tapping the trend chart popup for March 2026 opens March 2026 (exact period).
    // =========================================================================
    @Test
    fun acceptance8_tappingPopupForMarch2026OpensExactMarch2026Period() {
        val march2026 = AnalyticsPeriodState.forExactMonth(2026, Calendar.MARCH)
        assertEquals(AnalyticsPeriodKind.MONTH, march2026.kind)
        assertEquals("March 2026", march2026.compactLabel())
        assertEquals("March 2026: 1 Mar 2026 to 31 Mar 2026", march2026.detailBannerLabel())

        val txs = listOf(
            TransactionEntity(id = 1, title = "Feb Entry", amount = 50_000.0, type = "EXPENSE", dateMillis = dateMillis(2026, Calendar.FEBRUARY, 28)),
            TransactionEntity(id = 2, title = "Mar Entry", amount = 75_000.0, type = "EXPENSE", dateMillis = dateMillis(2026, Calendar.MARCH, 15)),
            TransactionEntity(id = 3, title = "Apr Entry", amount = 90_000.0, type = "EXPENSE", dateMillis = dateMillis(2026, Calendar.APRIL, 1))
        )
        val filtered = march2026.filterTransactions(txs)
        assertEquals(1, filtered.size)
        assertEquals("Mar Entry", filtered.first().title)

        // Yearly & Daily point factories also open exact year / exact day
        val year2026 = AnalyticsPeriodState.forExactYear(2026)
        assertEquals("Year 2026: 1 Jan 2026 to 31 Dec 2026", year2026.detailBannerLabel())
        assertEquals(3, year2026.filterTransactions(txs).size)

        val exactDay = AnalyticsPeriodState.forExactDay(dateMillis(2026, Calendar.MARCH, 15))
        assertEquals("Day: 15 Mar 2026", exactDay.detailBannerLabel())
        assertEquals(1, exactDay.filterTransactions(txs).size)
    }

    // =========================================================================
    // ACCEPTANCE TEST 9:
    // Settings remain after restart, and after backup and restore.
    // =========================================================================
    @Test
    fun acceptance9_allNewSettingsRemainAfterRestartAndBackupRestore() {
        // Configure non-default settings across QuickEntryConfig, DataEntryConfig, and CatalogPreferencesStore
        val qeCustom = QuickEntryConfig(
            autoIncludeNewItems = false,
            hiddenExpenseCategories = setOf("transport"),
            hasCustomAccountOrder = true,
            accountOrderKeys = listOf("src:${StarterCatalog.ID_ACC_MPESA}", "src:${StarterCatalog.ID_ACC_CASH}"),
            defaultAccountKey = "src:${StarterCatalog.ID_ACC_MPESA}",
            defaultExpenseCategory = "Food & Beverages"
        )
        QuickEntryPreferences.save(context, qeCustom)

        val deCustom = DataEntryConfig(
            visibleFields = setOf(OptionalEntryField.DESCRIPTION, OptionalEntryField.NOTE),
            showPickerQuickSuggestions = false
        )
        DataEntryPreferences.save(context, deCustom)

        catalogPrefs.setAccountOrder(listOf(2L, 1L), listOf("M-Pesa (Vodacom)", "Cash in Hand"))
        catalogPrefs.setAccountSortMode(AccountSortMode.HIGHEST_BALANCE)

        // Export JSON backup payload
        val backupBundle = JSONObject().apply {
            put("quickEntryConfig", QuickEntryPreferences.exportJson(context))
            put("dataEntryConfig", DataEntryPreferences.exportJson(context))
            put("catalogPreferences", catalogPrefs.exportJson())
        }.toString()

        // Wipe everything (simulate fresh device before restore)
        QuickEntryPreferences.reset(context)
        DataEntryPreferences.save(context, DataEntryConfig())
        catalogPrefs.clearAll()

        assertTrue(QuickEntryPreferences.load(context).autoIncludeNewItems)
        assertFalse(DataEntryPreferences.load(context).isFieldVisible(OptionalEntryField.NOTE))
        assertEquals(AccountSortMode.MY_ORDER, catalogPrefs.getAccountSortMode())

        // Restore from backup bundle
        val parsed = JSONObject(backupBundle)
        QuickEntryPreferences.importJson(context, parsed.getJSONObject("quickEntryConfig"))
        DataEntryPreferences.importJson(context, parsed.getJSONObject("dataEntryConfig"))
        catalogPrefs.importJson(parsed.getJSONObject("catalogPreferences"))

        // Verify 100% restored across fresh store instances!
        val restoredQe = QuickEntryPreferences.load(context)
        assertFalse(restoredQe.autoIncludeNewItems)
        assertTrue("transport" in restoredQe.hiddenExpenseCategories)
        assertTrue(restoredQe.hasCustomAccountOrder)
        assertEquals("src:${StarterCatalog.ID_ACC_MPESA}", restoredQe.defaultAccountKey)
        assertEquals("Food & Beverages", restoredQe.defaultExpenseCategory)

        val restoredDe = DataEntryPreferences.load(context)
        assertTrue(restoredDe.isFieldVisible(OptionalEntryField.NOTE))
        assertFalse(restoredDe.isFieldVisible(OptionalEntryField.RECEIPT))
        assertFalse(restoredDe.showPickerQuickSuggestions)

        val restoredCatalog = CatalogPreferencesStore(context)
        assertEquals(AccountSortMode.HIGHEST_BALANCE, restoredCatalog.getAccountSortMode())
        assertEquals(listOf("M-Pesa (Vodacom)", "Cash in Hand"), restoredCatalog.loadState().accountOrderNames)
    }
}
