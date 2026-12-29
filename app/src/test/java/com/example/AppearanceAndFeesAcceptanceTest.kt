package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AccountEntity
import com.example.data.local.AppDatabase
import com.example.data.local.TransactionEntity
import com.example.data.repository.FinanceRepository
import com.example.domain.AppearanceLayoutConfig
import com.example.domain.AppearanceLayoutPreferences
import com.example.domain.CategoryRegistry
import com.example.domain.DashboardItemId
import com.example.domain.TariffFeeSettings
import com.example.domain.TariffProvider
import com.example.domain.TariffSchedule
import com.example.domain.TariffTier
import com.example.domain.TransactionFeeHelper
import com.example.domain.TransferRail
import com.example.domain.TransferTariffMatcher
import com.example.domain.TransferTariffPreferences
import com.example.ui.DashboardPreferences
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppearanceAndFeesAcceptanceTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repository: FinanceRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("appearance_layout_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("transfer_tariff_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = FinanceRepository(db)
    }

    @After
    fun teardown() {
        db.close()
    }

    private fun customVodacomToOtherSchedule(feeForTenThousand: Double = 400.0): List<TariffSchedule> {
        return listOf(
            TariffSchedule(
                id = TransferRail.VODACOM_OTHER_NETWORK.id,
                provider = TariffProvider.VODACOM,
                rail = TransferRail.VODACOM_OTHER_NETWORK,
                title = "M-Pesa → Other Networks",
                effectiveNote = "Test schedule",
                tiers = listOf(
                    TariffTier(
                        id = "t_10k",
                        fromAmount = 10_000.0,
                        toAmount = 14_999.0,
                        fee = feeForTenThousand,
                        governmentLevy = 0.0
                    )
                )
            )
        )
    }

    private fun vodacomAccount(id: Long = 1L, balance: Double = 50_000.0) = AccountEntity(
        id = id,
        name = "Vodacom",
        type = "MOBILE_MONEY",
        group = "Mobile Money",
        currency = "TZS",
        initialBalance = balance,
        currentBalance = balance
    )

    private fun tigoAccount(id: Long = 2L, balance: Double = 20_000.0) = AccountEntity(
        id = id,
        name = "Tigo",
        type = "MOBILE_MONEY",
        group = "Mobile Money",
        currency = "TZS",
        initialBalance = balance,
        currentBalance = balance
    )

    // Acceptance Test 1: 5 / 6 / 7 bottom tabs + top bar return + restart persistence
    @Test
    fun test1_bottomTabCountTogglesPlannerAndAdvisoryAndPersists() {
        val prefs = AppearanceLayoutPreferences(context)

        // Default is 5 tabs: neither Planner nor AI Advisory is in bottom bar (both stay in top bar)
        val initial = prefs.load()
        assertEquals(5, initial.normalizedTabCount)
        assertFalse(initial.showPlannerTab)
        assertFalse(initial.showAdvisoryTab)

        // Choose 6 tabs: Planner moves to bottom bar, AI Advisory stays in top bar
        prefs.save(AppearanceLayoutConfig(bottomTabCount = 6))
        val six = AppearanceLayoutPreferences(context).load()
        assertEquals(6, six.normalizedTabCount)
        assertTrue(six.showPlannerTab)
        assertFalse(six.showAdvisoryTab)

        // Choose 7 tabs: both Planner and AI Advisory move to bottom bar
        prefs.save(AppearanceLayoutConfig(bottomTabCount = 7))
        val seven = AppearanceLayoutPreferences(context).load()
        assertEquals(7, seven.normalizedTabCount)
        assertTrue(seven.showPlannerTab)
        assertTrue(seven.showAdvisoryTab)

        // Return to 5 tabs: both return to top bar
        prefs.save(AppearanceLayoutConfig(bottomTabCount = 5))
        val backToFive = AppearanceLayoutPreferences(context).load()
        assertEquals(5, backToFive.normalizedTabCount)
        assertFalse(backToFive.showPlannerTab)
        assertFalse(backToFive.showAdvisoryTab)
    }

    // Acceptance Test 2: Dashboard card order and hidden state persist via JSON and full backup
    @Test
    fun test2_dashboardOrderAndHiddenCardsSurviveBackupAndRestore() = runBlocking {
        val customizedOrder = listOf(
            DashboardItemId.GOALS.id,
            DashboardItemId.SHORTCUT_PLANNER.id,
            DashboardItemId.EXECUTIVE_SUMMARY.id,
            DashboardItemId.SPENDING_CHART.id
        )
        val original = DashboardPreferences(
            showExecutiveSummary = true,
            showBudgetAlerts = false,
            showCharts = false,
            showIncomeEvaluator = false,
            showHabits = false,
            showGoals = true,
            showReminders = false,
            showShortcutPlanner = true,
            showShortcutAdvisory = false,
            showShortcutRecords = false,
            showShortcutBudgets = false,
            itemOrder = customizedOrder
        )

        val layoutConfig = AppearanceLayoutConfig(bottomTabCount = 7)
        val feeSettings = TariffFeeSettings(autoFillFees = true, expenseEntryFeesEnabled = true)
        val tariffPrefs = TransferTariffPreferences(context)
        tariffPrefs.saveSchedules(customVodacomToOtherSchedule(400.0))

        // Export via DashboardPreferences JSON & complete local backup JSON
        val exportedPrefsJson = original.toJson()
        val backupJsonStr = repository.createCompleteLocalBackup(
            dataJsonString = "{}",
            baseCurrency = "TZS",
            appMode = "PRO",
            languageCode = "en",
            evaluatorIncome = 1_000_000.0,
            isManualEvaluator = false,
            dashboardPrefsJson = exportedPrefsJson,
            appearanceLayoutJson = layoutConfig.toJson(),
            tariffFeeSettingsJson = feeSettings.toJson(),
            tariffSchedulesJson = tariffPrefs.exportSchedulesJson()
        )

        // Simulate restore from backup
        val backupJson = org.json.JSONObject(backupJsonStr)
        val settingsObj = backupJson.getJSONObject("settings")
        val restoredPrefs = DashboardPreferences.fromJson(settingsObj.getJSONObject("dashboardPreferences"))
        val restoredLayout = AppearanceLayoutConfig.fromJson(settingsObj.getJSONObject("appearanceLayoutConfig"))
        val restoredFees = TariffFeeSettings.fromJson(settingsObj.getJSONObject("tariffFeeSettings"))

        assertEquals(DashboardItemId.GOALS.id, restoredPrefs.normalizedOrder()[0])
        assertEquals(DashboardItemId.SHORTCUT_PLANNER.id, restoredPrefs.normalizedOrder()[1])
        assertFalse(restoredPrefs.isVisible(DashboardItemId.SPENDING_CHART))
        assertFalse(restoredPrefs.isVisible(DashboardItemId.BUDGET_ALERTS))
        assertTrue(restoredPrefs.isVisible(DashboardItemId.GOALS))
        assertTrue(restoredPrefs.isVisible(DashboardItemId.SHORTCUT_PLANNER))
        assertEquals(7, restoredLayout.normalizedTabCount)
        assertTrue(restoredFees.autoFillFees)
        assertTrue(restoredFees.expenseEntryFeesEnabled)

        // All-hidden check triggers empty-state customize prompt
        val allHidden = DashboardPreferences(
            showExecutiveSummary = false,
            showBudgetAlerts = false,
            showCharts = false,
            showIncomeEvaluator = false,
            showHabits = false,
            showGoals = false,
            showReminders = false,
            showShortcutPlanner = false,
            showShortcutAdvisory = false,
            showShortcutRecords = false,
            showShortcutBudgets = false
        )
        assertTrue(allHidden.areAllHidden())

        // Reset restores defaults
        val reset = DashboardPreferences.defaultPreferences()
        assertFalse(reset.areAllHidden())
        assertEquals(DashboardItemId.defaultOrderIds, reset.normalizedOrder())
    }

    // Acceptance Test 3: Matching tariff 400 fills 400; atomic save updates balances & creates unique category/sub
    @Test
    fun test3_matchingTariff400SplitsTransferAndFeeExpenseAtomically() = runBlocking {
        val vodacomId = repository.insertAccount(vodacomAccount(id = 0L, balance = 50_000.0))
        val tigoId = repository.insertAccount(tigoAccount(id = 0L, balance = 20_000.0))
        val vodacom = repository.getAccountById(vodacomId)!!
        val tigo = repository.getAccountById(tigoId)!!

        val match = TransferTariffMatcher.findBestTariffMatch(
            schedules = customVodacomToOtherSchedule(400.0),
            fromAccount = vodacom,
            toAccount = tigo,
            amount = 10_000.0
        )
        assertNotNull(match)
        assertEquals(400.0, match!!.totalFee, 0.001)

        val now = 1_760_000_000_000L
        val parent = TransactionEntity(
            title = "Transfer: Vodacom → Tigo",
            amount = 10_000.0,
            currency = "TZS",
            type = "TRANSFER",
            category = "Transfers & Movements",
            subcategory = "Internal Account Transfer",
            dateMillis = now,
            fromAccountId = vodacomId,
            toAccountId = tigoId
        )

        val result = repository.recordTransactionWithFeeAtomically(parent, feeAmount = match.totalFee)
        assertNotNull(result.feeTransactionId)

        val savedParent = repository.getTransactionById(result.parentId)!!
        val savedFee = repository.getTransactionById(result.feeTransactionId!!)!!

        assertEquals(10_000.0, savedParent.amount, 0.001)
        assertEquals(0.0, savedParent.transferRateOrFee, 0.001)
        assertEquals("EXPENSE", savedFee.type)
        assertEquals(400.0, savedFee.amount, 0.001)
        assertEquals(CategoryRegistry.TRANSACTION_FEE_CATEGORY, savedFee.category)
        assertEquals("Vodacom Fees", savedFee.subcategory)
        assertEquals(vodacomId, savedFee.fromAccountId)
        assertEquals(now, savedFee.dateMillis)
        assertEquals("tx_fee:${savedParent.id}", savedFee.sourceId)

        // Vodacom drops by 10,400; Tigo rises by 10,000
        assertEquals(39_600.0, repository.getAccountById(vodacomId)!!.currentBalance, 0.001)
        assertEquals(30_000.0, repository.getAccountById(tigoId)!!.currentBalance, 0.001)

        // Repeat save with same account: category and subcategory must NOT duplicate
        repository.recordTransactionWithFeeAtomically(parent, feeAmount = 400.0)
        val feeCats = repository.allCustomCategories.first().filter {
            it.type.equals("EXPENSE", true) &&
                it.name.equals(CategoryRegistry.TRANSACTION_FEE_CATEGORY, true)
        }
        assertEquals(1, feeCats.size)
        val subs = feeCats.first().subcategoriesCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
        assertEquals(1, subs.count { it.equals("Vodacom Fees", true) })
    }

    // Acceptance Test 4: Editing an old transfer preserves its saved fee even after Tariff changes
    @Test
    fun test4_editWithoutTouchingFeePreservesSavedFeeEvenIfTariffChanges() = runBlocking {
        val vodacomId = repository.insertAccount(vodacomAccount(id = 0L, balance = 50_000.0))
        val tigoId = repository.insertAccount(tigoAccount(id = 0L, balance = 20_000.0))

        val parent = TransactionEntity(
            title = "Transfer: Vodacom → Tigo",
            amount = 10_000.0,
            currency = "TZS",
            type = "TRANSFER",
            category = "Transfers & Movements",
            dateMillis = 1_760_000_000_000L,
            fromAccountId = vodacomId,
            toAccountId = tigoId
        )
        val rec = repository.recordTransactionWithFeeAtomically(parent, feeAmount = 400.0)
        val savedParent = repository.getTransactionById(rec.parentId)!!

        // Tariff later changes from 400 to 900, user edits only note/title and passes feeUpdate = null
        repository.updateTransactionWithFeeAtomically(
            updatedParent = savedParent.copy(title = "Updated note transfer", transferRateOrFee = 0.0),
            feeUpdate = null
        )

        val feeAfterEdit = db.transactionDao().getTransactionBySourceId(TransactionFeeHelper.linkedSourceId(savedParent.id))
        assertNotNull(feeAfterEdit)
        assertEquals(400.0, feeAfterEdit!!.amount, 0.001)
        assertEquals(39_600.0, repository.getAccountById(vodacomId)!!.currentBalance, 0.001)
        assertEquals(30_000.0, repository.getAccountById(tigoId)!!.currentBalance, 0.001)

        // Explicit fee update to 0 removes linked fee and refunds 400
        repository.updateTransactionWithFeeAtomically(
            updatedParent = savedParent.copy(title = "Zero fee transfer", transferRateOrFee = 0.0),
            feeUpdate = 0.0
        )
        assertNull(db.transactionDao().getTransactionBySourceId(TransactionFeeHelper.linkedSourceId(savedParent.id)))
        assertEquals(40_000.0, repository.getAccountById(vodacomId)!!.currentBalance, 0.001)
    }

    // Acceptance Test 5 & 6: Default Tariff fee switches are both OFF
    @Test
    fun test5And6_tariffFeeSwitchesDefaultToOffAndPersist() {
        val prefs = TransferTariffPreferences(context)
        val defaults = prefs.loadFeeSettings()
        assertFalse(defaults.autoFillFees)
        assertFalse(defaults.expenseEntryFeesEnabled)

        prefs.saveFeeSettings(TariffFeeSettings(autoFillFees = true, expenseEntryFeesEnabled = false))
        val updated = TransferTariffPreferences(context).loadFeeSettings()
        assertTrue(updated.autoFillFees)
        assertFalse(updated.expenseEntryFeesEnabled)
    }

    // Acceptance Test 7: Deleting transfer atomically removes linked fee & restores both balances (+ Undo)
    @Test
    fun test7_deleteTransferRemovesLinkedFeeAndRestoresBothBalancesWithUndo() = runBlocking {
        val vodacomId = repository.insertAccount(vodacomAccount(id = 0L, balance = 50_000.0))
        val tigoId = repository.insertAccount(tigoAccount(id = 0L, balance = 20_000.0))

        val parent = TransactionEntity(
            title = "Transfer: Vodacom → Tigo",
            amount = 10_000.0,
            currency = "TZS",
            type = "TRANSFER",
            category = "Transfers & Movements",
            dateMillis = 1_760_000_000_000L,
            fromAccountId = vodacomId,
            toAccountId = tigoId
        )
        val rec = repository.recordTransactionWithFeeAtomically(parent, feeAmount = 400.0)
        val savedParent = repository.getTransactionById(rec.parentId)!!

        // Confirm pre-delete balances
        assertEquals(39_600.0, repository.getAccountById(vodacomId)!!.currentBalance, 0.001)
        assertEquals(30_000.0, repository.getAccountById(tigoId)!!.currentBalance, 0.001)

        // Delete parent atomically -> both deleted, both balances restored
        val deleted = repository.deleteTransactionWithFeeAtomically(savedParent)
        assertNotNull(deleted.deletedFee)
        assertNull(repository.getTransactionById(savedParent.id))
        assertNull(db.transactionDao().getTransactionBySourceId(TransactionFeeHelper.linkedSourceId(savedParent.id)))
        assertEquals(50_000.0, repository.getAccountById(vodacomId)!!.currentBalance, 0.001)
        assertEquals(20_000.0, repository.getAccountById(tigoId)!!.currentBalance, 0.001)

        // Undo -> restores both records and re-applies both balances
        repository.restoreTransactionWithFeeAtomically(deleted.deletedParent, deleted.deletedFee)
        assertNotNull(repository.getTransactionById(savedParent.id))
        assertNotNull(db.transactionDao().getTransactionBySourceId(TransactionFeeHelper.linkedSourceId(savedParent.id)))
        assertEquals(39_600.0, repository.getAccountById(vodacomId)!!.currentBalance, 0.001)
        assertEquals(30_000.0, repository.getAccountById(tigoId)!!.currentBalance, 0.001)
    }

    // Extra: Strict no-guess tariff matching returns null when out of range or unmapped
    @Test
    fun strictTariffMatcherNeverGuessesForUnmatchedAmountOrAccount() {
        val vodacom = vodacomAccount()
        val unknown = AccountEntity(
            id = 99L,
            name = "My Secret Jar",
            type = "OTHER",
            group = "Other",
            currency = "TZS",
            initialBalance = 0.0,
            currentBalance = 0.0
        )
        // Amount outside configured tier returns null
        assertNull(
            TransferTariffMatcher.findBestTariffMatch(
                schedules = customVodacomToOtherSchedule(400.0),
                fromAccount = vodacom,
                toAccount = tigoAccount(),
                amount = 2_000.0
            )
        )
        // Unknown accounts without explicit rail return null
        assertNull(
            TransferTariffMatcher.findBestTariffMatch(
                schedules = customVodacomToOtherSchedule(400.0),
                fromAccount = unknown,
                toAccount = tigoAccount(),
                amount = 10_000.0
            )
        )
    }

    // Extra: Group Recording saves one single fee for the whole group and Undo removes items + fee
    @Test
    fun groupRecordingSavesOneSingleFeeAndUndoRemovesAll() = runBlocking {
        val vodacomId = repository.insertAccount(vodacomAccount(id = 0L, balance = 50_000.0))
        val groupId = "grp_test_1"
        val now = 1_760_000_000_000L
        val entries = listOf(
            TransactionEntity(title = "Vegetables", amount = 4_000.0, currency = "TZS", type = "EXPENSE", category = "Food & Beverages", dateMillis = now, fromAccountId = vodacomId, accountId = vodacomId, groupId = groupId),
            TransactionEntity(title = "Cooking Oil", amount = 5_000.0, currency = "TZS", type = "EXPENSE", category = "Food & Beverages", dateMillis = now, fromAccountId = vodacomId, accountId = vodacomId, groupId = groupId)
        )
        val groupFee = TransactionFeeHelper.createLinkedGroupFeeExpense(
            groupId = groupId,
            itemCount = entries.size,
            feeAmount = 350.0,
            currency = "TZS",
            fromAccountId = vodacomId,
            fromAccountName = "Vodacom",
            dateMillis = now
        )

        repository.recordGroupExpensesAtomically(entries, vodacomId, groupFee)

        val stored = db.transactionDao().getTransactionsByGroupId(groupId)
        assertEquals(3, stored.size) // 2 items + 1 single fee
        assertEquals(1, stored.count { TransactionFeeHelper.isLinkedFeeExpense(it) })
        assertEquals(40_650.0, repository.getAccountById(vodacomId)!!.currentBalance, 0.001)

        repository.undoGroupExpensesAtomically(groupId)
        assertTrue(db.transactionDao().getTransactionsByGroupId(groupId).isEmpty())
        assertEquals(50_000.0, repository.getAccountById(vodacomId)!!.currentBalance, 0.001)
    }
}
