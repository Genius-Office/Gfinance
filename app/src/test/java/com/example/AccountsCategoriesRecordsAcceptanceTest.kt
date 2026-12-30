package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AccountEntity
import com.example.data.local.AppDatabase
import com.example.data.local.BudgetEntity
import com.example.data.local.CustomCategoryEntity
import com.example.data.local.GoalEntity
import com.example.data.local.NextExpenseEntity
import com.example.data.local.TransactionEntity
import com.example.domain.CategoryRegistry
import com.example.domain.DataEntryConfig
import com.example.domain.DataEntryPreferences
import com.example.domain.RecordsViewHelper
import com.example.domain.SmsSensorPreferences
import com.example.domain.TransactionFeeHelper
import com.example.domain.catalog.AccountsCategoriesManager
import com.example.domain.catalog.AffectedLinkPolicy
import com.example.domain.catalog.CatalogPreferencesStore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

/**
 * End-to-end acceptance test suite covering all 6 acceptance tests from the
 * GFinance Accounts, Categories & Records Views specification, plus Merge,
 * Move sub-category, Protected items, and Fee sub-category sync.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AccountsCategoriesRecordsAcceptanceTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var prefsStore: CatalogPreferencesStore
    private lateinit var manager: AccountsCategoriesManager

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefsStore = CatalogPreferencesStore(context)
        prefsStore.clearAll()
        manager = AccountsCategoriesManager(context, db, prefsStore)
    }

    @After
    fun teardown() {
        db.close()
    }

    // =========================================================================
    // ACCEPTANCE TEST 1:
    // A new order stays after restart, and after backup and restore.
    // =========================================================================
    @Test
    fun acceptance1_orderPersistsAfterRestartAndAfterBackupRestore() = runBlocking {
        val acc1 = db.accountDao().insertAccount(AccountEntity(name = "CRDB Bank", currency = "TZS"))
        val acc2 = db.accountDao().insertAccount(AccountEntity(name = "M-Pesa", currency = "TZS"))
        val acc3 = db.accountDao().insertAccount(AccountEntity(name = "Cash Wallet", currency = "TZS"))

        // Reorder accounts: Cash Wallet, M-Pesa, CRDB Bank
        prefsStore.setAccountOrder(
            ids = listOf(acc3, acc2, acc1),
            names = listOf("Cash Wallet", "M-Pesa", "CRDB Bank")
        )
        // Reorder expense categories & subcategories
        CategoryRegistry.saveCategoryOrder(
            context,
            isExpense = true,
            order = listOf("Transportation", "Food & Beverages", "Home Utilities")
        )
        CategoryRegistry.saveSubcategoryOrder(
            context,
            category = "Food & Beverages",
            order = listOf("Coffee & Snacks", "Groceries", "Restaurants & Dining"),
            type = "EXPENSE"
        )

        // 1. Simulate app restart (brand-new store & manager instances)
        val restartedStore = CatalogPreferencesStore(context)
        val restartedManager = AccountsCategoriesManager(context, db, restartedStore)
        val orderedAfterRestart = restartedManager.orderAccounts(db.accountDao().getAllAccountsList())
        assertEquals(listOf("Cash Wallet", "M-Pesa", "CRDB Bank"), orderedAfterRestart.map { it.name })

        val catsAfterRestart = restartedManager.buildCategoriesList("EXPENSE", emptyList(), emptyList())
        assertEquals("Transportation", catsAfterRestart[0].name)
        assertEquals("Food & Beverages", catsAfterRestart[1].name)
        assertEquals("Home Utilities", catsAfterRestart[2].name)
        val foodSubsAfterRestart = catsAfterRestart[1].subcategories.map { it.name }
        assertEquals("Coffee & Snacks", foodSubsAfterRestart[0])
        assertEquals("Groceries", foodSubsAfterRestart[1])

        // 2. Simulate full backup export -> wipe device -> restore onto new Room IDs
        val exportedJson = restartedStore.exportJson()
        restartedStore.clearAll()

        // Verify wiped
        assertTrue(restartedStore.loadState().accountOrderNames.isEmpty())

        // Restore JSON and test against accounts with DIFFERENT Room IDs (simulating fresh DB restore)
        restartedStore.importJson(exportedJson)
        val remappedAccounts = listOf(
            AccountEntity(id = 101, name = "CRDB Bank", currency = "TZS"),
            AccountEntity(id = 102, name = "M-Pesa", currency = "TZS"),
            AccountEntity(id = 103, name = "Cash Wallet", currency = "TZS")
        )
        val orderedAfterRestore = restartedManager.orderAccounts(remappedAccounts)
        assertEquals(listOf("Cash Wallet", "M-Pesa", "CRDB Bank"), orderedAfterRestore.map { it.name })

        val catsAfterRestore = restartedManager.buildCategoriesList("EXPENSE", emptyList(), emptyList())
        assertEquals("Transportation", catsAfterRestore[0].name)
        assertEquals("Food & Beverages", catsAfterRestore[1].name)
        assertEquals("Coffee & Snacks", catsAfterRestore[1].subcategories.first().name)
    }

    // =========================================================================
    // ACCEPTANCE TEST 2:
    // A rename shows on old entries, blocks empty/duplicates (case & spaces),
    // and renaming an account also renames its "<Account> Fees" sub-category
    // while keeping SMS/import links intact.
    // =========================================================================
    @Test
    fun acceptance2_renameShowsOnOldEntriesAndUpdatesAccountFeeSubcategory() = runBlocking {
        val vodacomId = db.accountDao().insertAccount(
            AccountEntity(
                name = "Vodacom",
                currency = "TZS",
                phoneNumbersCsv = "0754000111",
                smsSenderIdsCsv = "M-PESA",
                sourceId = "import_acc_vodacom"
            )
        )
        db.accountDao().insertAccount(AccountEntity(name = "CRDB Bank", currency = "TZS"))

        // Configure SMS default account link
        val smsPrefs = SmsSensorPreferences(context)
        smsPrefs.saveConfig(smsPrefs.loadConfig().copy(defaultAccountId = vodacomId, defaultAccountName = "Vodacom"))

        // Existing fee category & old transactions
        db.customCategoryDao().insertCategory(
            CustomCategoryEntity(
                name = CategoryRegistry.TRANSACTION_FEE_CATEGORY,
                type = "EXPENSE",
                subcategoriesCsv = "Vodacom Fees, Transfer Fee"
            )
        )
        val oldExpenseId = db.transactionDao().insertTransaction(
            TransactionEntity(
                title = "Lunch",
                amount = 10_000.0,
                currency = "TZS",
                type = "EXPENSE",
                category = "Food & Beverages",
                subcategory = "Groceries",
                fromAccountId = vodacomId
            )
        )
        val oldFeeId = db.transactionDao().insertTransaction(
            TransactionEntity(
                title = "Fee: Send money",
                amount = 1_500.0,
                currency = "TZS",
                type = "EXPENSE",
                category = CategoryRegistry.TRANSACTION_FEE_CATEGORY,
                subcategory = TransactionFeeHelper.feeSubcategoryForAccount("Vodacom"),
                fromAccountId = vodacomId
            )
        )

        // Duplicate & empty checks (ignoring case & extra spaces)
        val emptyErr = manager.editAccount(vodacomId, "   ", "mobile", "#DC2626")
        assertFalse(emptyErr.success)
        val dupErr = manager.editAccount(vodacomId, "  crdb   bank  ", "mobile", "#DC2626")
        assertFalse(dupErr.success)

        // Valid account rename: "Vodacom" -> "Vodacom M-Pesa"
        val renameAcc = manager.editAccount(vodacomId, "Vodacom M-Pesa", "mobile", "#DC2626")
        assertTrue(renameAcc.success)

        val updatedAcc = db.accountDao().getAccountById(vodacomId)!!
        assertEquals("Vodacom M-Pesa", updatedAcc.name)
        assertEquals("mobile", updatedAcc.icon)
        assertEquals("#DC2626", updatedAcc.colorHex)
        // SMS & import links preserved
        assertEquals("0754000111", updatedAcc.phoneNumbersCsv)
        assertEquals("M-PESA", updatedAcc.smsSenderIdsCsv)
        assertEquals("import_acc_vodacom", updatedAcc.sourceId)
        assertEquals("Vodacom M-Pesa", smsPrefs.loadConfig().defaultAccountName)

        // Linked fee sub-category renamed on BOTH custom_categories and old fee transaction!
        val updatedFeeTx = db.transactionDao().getTransactionById(oldFeeId)!!
        assertEquals("Vodacom M-Pesa Fees", updatedFeeTx.subcategory)
        val feeCat = db.customCategoryDao().getAllCategoriesList()
            .first { it.name.equals(CategoryRegistry.TRANSACTION_FEE_CATEGORY, ignoreCase = true) }
        assertTrue(feeCat.subcategoriesCsv.contains("Vodacom M-Pesa Fees"))
        assertFalse(feeCat.subcategoriesCsv.contains("Vodacom Fees"))

        // Rename category "Food & Beverages" -> "Meals & Groceries" and verify old entry updates
        val catDup = manager.editCategory("Food & Beverages", "EXPENSE", "  home   utilities ", "food", "#EA580C")
        assertFalse(catDup.success)
        val renameCat = manager.editCategory("Food & Beverages", "EXPENSE", "Meals & Groceries", "food", "#EA580C")
        assertTrue(renameCat.success)
        assertEquals("Meals & Groceries", db.transactionDao().getTransactionById(oldExpenseId)!!.category)

        // Rename sub-category "Groceries" -> "Market Produce" and verify old entry updates
        val renameSub = manager.editSubcategory("Meals & Groceries", "EXPENSE", "Groceries", "Market Produce", "food", "#EA580C")
        assertTrue(renameSub.success)
        assertEquals("Market Produce", db.transactionDao().getTransactionById(oldExpenseId)!!.subcategory)
    }

    // =========================================================================
    // ACCEPTANCE TEST 3:
    // Deleting an account moves every entry to Others (including transfers
    // between deleted account & Others) and leaves overall balance unchanged.
    // =========================================================================
    @Test
    fun acceptance3_deleteAccountMovesEntriesToOthersAndPreservesTotalBalance() = runBlocking {
        val othersId = db.accountDao().insertAccount(
            AccountEntity(name = "Others", currency = "TZS", initialBalance = 50_000.0, currentBalance = 80_000.0)
        )
        val airtelId = db.accountDao().insertAccount(
            AccountEntity(name = "Airtel Money", currency = "TZS", initialBalance = 100_000.0, currentBalance = 55_000.0)
        )

        // Entries on Airtel Money:
        // Opening 100,000 - Expense 15,000 - Transfer to Others 30,000 = 55,000
        // Others: Opening 50,000 + Transfer from Airtel 30,000 = 80,000
        // Overall Total Wealth = 55,000 + 80,000 = 135,000
        val expId = db.transactionDao().insertTransaction(
            TransactionEntity(
                title = "Data Bundle",
                amount = 15_000.0,
                currency = "TZS",
                type = "EXPENSE",
                category = "Home Utilities",
                fromAccountId = airtelId,
                accountId = airtelId
            )
        )
        val transferId = db.transactionDao().insertTransaction(
            TransactionEntity(
                title = "Transfer Airtel -> Others",
                amount = 30_000.0,
                currency = "TZS",
                type = "TRANSFER",
                category = "Transfers & Movements",
                fromAccountId = airtelId,
                toAccountId = othersId,
                accountId = airtelId
            )
        )
        val goalId = db.goalDao().insertGoal(
            GoalEntity(title = "Emergency Vault", targetAmount = 500_000.0, linkedAccountId = airtelId)
        )

        val totalWealthBefore = db.accountDao().getAllAccountsList().sumOf { it.currentBalance }
        assertEquals(135_000.0, totalWealthBefore, 0.01)

        // Preview impact counts
        val preview = manager.previewAccountDeletion(airtelId)!!
        assertEquals(2, preview.entriesCount)
        assertEquals(1, preview.transfersCount)
        assertEquals(1, preview.selfTransfersWithDestinationCount)
        assertEquals(1, preview.goalsCount)

        // Others is protected from deletion & renaming
        assertFalse(manager.deleteAccountAtomically(othersId).success)
        assertFalse(manager.editAccount(othersId, "My Wallet", "wallet", "#1E3A8A").success)

        // Delete Airtel Money
        val delRes = manager.deleteAccountAtomically(airtelId, AffectedLinkPolicy.REASSIGN)
        assertTrue(delRes.success)
        assertNotNull(delRes.undoSnapshot)

        // Verify Airtel removed, Others remains with EXACT total wealth (135,000)
        assertNull(db.accountDao().getAccountById(airtelId))
        val othersAfter = db.accountDao().getAccountById(othersId)!!
        assertEquals(135_000.0, othersAfter.currentBalance, 0.01)
        assertEquals(150_000.0, othersAfter.initialBalance, 0.01)

        val totalWealthAfter = db.accountDao().getAllAccountsList().sumOf { it.currentBalance }
        assertEquals(totalWealthBefore, totalWealthAfter, 0.01)

        // Expense moved to Others; Transfer kept in history as Others -> Others with zero net effect
        val expAfter = db.transactionDao().getTransactionById(expId)!!
        assertEquals(othersId, expAfter.fromAccountId)
        val transferAfter = db.transactionDao().getTransactionById(transferId)!!
        assertEquals(othersId, transferAfter.fromAccountId)
        assertEquals(othersId, transferAfter.toAccountId)
        assertEquals(30_000.0, transferAfter.amount, 0.01)

        // Goal reassigned to Others
        assertEquals(othersId, db.goalDao().getGoalById(goalId)!!.linkedAccountId)
    }

    // =========================================================================
    // ACCEPTANCE TEST 4:
    // Deleting a category moves its entries to matching Others category;
    // deleting a sub-category moves its entries to parent with empty sub-category;
    // Others & Transaction Fees are protected.
    // =========================================================================
    @Test
    fun acceptance4_deleteCategoryMovesEntriesToOthersAndSubcategoryToParent() = runBlocking {
        // Protected checks
        assertFalse(manager.deleteCategoryAtomically("Others", "EXPENSE").success)
        assertFalse(manager.deleteCategoryAtomically("Others", "INCOME").success)
        assertFalse(manager.deleteCategoryAtomically(CategoryRegistry.TRANSACTION_FEE_CATEGORY, "EXPENSE").success)

        // Create custom expense category + income category with entries
        assertTrue(manager.createCategory("Subscriptions", "EXPENSE", "subscriptions", "#7C3AED", listOf("Cloud", "Music")).success)
        assertTrue(manager.createCategory("Royalties", "INCOME", "bonus", "#059669", listOf("Books")).success)

        val cloudTxId = db.transactionDao().insertTransaction(
            TransactionEntity(title = "Drive 100GB", amount = 5_000.0, currency = "TZS", type = "EXPENSE", category = "Subscriptions", subcategory = "Cloud")
        )
        val musicTxId = db.transactionDao().insertTransaction(
            TransactionEntity(title = "Music Plan", amount = 8_000.0, currency = "TZS", type = "EXPENSE", category = "Subscriptions", subcategory = "Music")
        )
        val royaltyTxId = db.transactionDao().insertTransaction(
            TransactionEntity(title = "Ebook Payout", amount = 40_000.0, currency = "TZS", type = "INCOME", category = "Royalties", subcategory = "Books")
        )
        val budgetId = db.budgetDao().insertBudget(
            BudgetEntity(category = "Subscriptions", subcategory = "Cloud", monthlyLimit = 20_000.0, monthYearKey = "2026-12")
        )
        val recurringId = db.nextExpenseDao().insertNextExpense(
            NextExpenseEntity(title = "Monthly Cloud", amount = 5_000.0, category = "Subscriptions", subcategory = "Cloud")
        )

        // 1. Delete sub-category "Cloud" -> entry stays under "Subscriptions" with empty subcategory
        val delSubRes = manager.deleteSubcategoryAtomically("Subscriptions", "EXPENSE", "Cloud", AffectedLinkPolicy.REASSIGN)
        assertTrue(delSubRes.success)
        val cloudTxAfterSubDel = db.transactionDao().getTransactionById(cloudTxId)!!
        assertEquals("Subscriptions", cloudTxAfterSubDel.category)
        assertEquals("", cloudTxAfterSubDel.subcategory)
        assertEquals("", db.budgetDao().getAllBudgetsList().first { it.id == budgetId }.subcategory)
        assertEquals("", db.nextExpenseDao().getNextExpenseById(recurringId)!!.subcategory)

        // 2. Delete expense category "Subscriptions" -> ALL its entries move to Others (EXPENSE) with empty sub
        val delExpCatRes = manager.deleteCategoryAtomically("Subscriptions", "EXPENSE", AffectedLinkPolicy.REASSIGN)
        assertTrue(delExpCatRes.success)
        assertEquals("Others", db.transactionDao().getTransactionById(cloudTxId)!!.category)
        assertEquals("", db.transactionDao().getTransactionById(cloudTxId)!!.subcategory)
        assertEquals("Others", db.transactionDao().getTransactionById(musicTxId)!!.category)
        assertEquals("", db.transactionDao().getTransactionById(musicTxId)!!.subcategory)
        assertEquals("Others", db.budgetDao().getAllBudgetsList().first { it.id == budgetId }.category)
        assertEquals("Others", db.nextExpenseDao().getNextExpenseById(recurringId)!!.category)

        // 3. Delete income category "Royalties" -> entry moves to Others (INCOME) with empty sub
        val delIncCatRes = manager.deleteCategoryAtomically("Royalties", "INCOME", AffectedLinkPolicy.REASSIGN)
        assertTrue(delIncCatRes.success)
        val royaltyAfter = db.transactionDao().getTransactionById(royaltyTxId)!!
        assertEquals("Others", royaltyAfter.category)
        assertEquals("", royaltyAfter.subcategory)
    }

    // =========================================================================
    // ACCEPTANCE TEST 5:
    // Undo restores deleted/merged items, entries, budgets, goals, and balances.
    // =========================================================================
    @Test
    fun acceptance5_undoRestoresDeletedAccountAndCategoryAndBalances() = runBlocking {
        val accA = db.accountDao().insertAccount(
            AccountEntity(name = "NMB Bank", currency = "TZS", initialBalance = 200_000.0, currentBalance = 180_000.0)
        )
        val expId = db.transactionDao().insertTransaction(
            TransactionEntity(
                title = "Groceries",
                amount = 20_000.0,
                currency = "TZS",
                type = "EXPENSE",
                category = "Food & Beverages",
                subcategory = "Groceries",
                fromAccountId = accA,
                accountId = accA
            )
        )
        val goalId = db.goalDao().insertGoal(
            GoalEntity(title = "Laptop", targetAmount = 1_500_000.0, linkedAccountId = accA)
        )

        // Delete account (auto-creates Others since missing)
        val delAcc = manager.deleteAccountAtomically(accA, AffectedLinkPolicy.REMOVE)
        assertTrue(delAcc.success)
        assertNull(db.accountDao().getAccountById(accA))
        assertNull(db.goalDao().getGoalById(goalId)!!.linkedAccountId)
        val othersAuto = db.accountDao().getAllAccountsList().first { it.name == "Others" }
        assertEquals(180_000.0, othersAuto.currentBalance, 0.01)

        // UNDO account delete -> NMB Bank restored with exact balance, auto-created Others removed, tx & goal restored!
        val undoAcc = manager.undoCatalogOperation(delAcc.undoSnapshot!!)
        assertTrue(undoAcc.success)
        val restoredAcc = db.accountDao().getAccountById(accA)
        assertNotNull(restoredAcc)
        assertEquals("NMB Bank", restoredAcc!!.name)
        assertEquals(180_000.0, restoredAcc.currentBalance, 0.01)
        assertEquals(accA, db.transactionDao().getTransactionById(expId)!!.fromAccountId)
        assertEquals(accA, db.goalDao().getGoalById(goalId)!!.linkedAccountId)
        assertTrue("Auto-created Others should be removed on Undo", db.accountDao().getAllAccountsList().none { it.name == "Others" })

        // Now test Category Delete + Undo (with REMOVE policy on budgets)
        val budgetId = db.budgetDao().insertBudget(
            BudgetEntity(category = "Food & Beverages", subcategory = "Groceries", monthlyLimit = 100_000.0, monthYearKey = "2026-12")
        )
        val delCat = manager.deleteCategoryAtomically("Food & Beverages", "EXPENSE", AffectedLinkPolicy.REMOVE)
        assertTrue(delCat.success)
        assertEquals("Others", db.transactionDao().getTransactionById(expId)!!.category)
        assertTrue(db.budgetDao().getAllBudgetsList().none { it.id == budgetId })

        val undoCat = manager.undoCatalogOperation(delCat.undoSnapshot!!)
        assertTrue(undoCat.success)
        assertEquals("Food & Beverages", db.transactionDao().getTransactionById(expId)!!.category)
        assertEquals("Groceries", db.transactionDao().getTransactionById(expId)!!.subcategory)
        assertTrue(db.budgetDao().getAllBudgetsList().any { it.id == budgetId })
    }

    // =========================================================================
    // ACCEPTANCE TEST 6:
    // Today shows only today's entries (transfers excluded from totals);
    // Daily shows the whole month newest-day-first with weekly summaries;
    // Default Records view defaults to TODAY and persists cleanly.
    // =========================================================================
    @Test
    fun acceptance6_todayShowsOnlyTodaysEntriesAndDailyShowsWholeMonthWithWeeklyTotals() {
        val baseCal = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 20, 15, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val todayNoon = baseCal.timeInMillis
        val todayMorning = (baseCal.clone() as Calendar).apply { set(Calendar.HOUR_OF_DAY, 8) }.timeInMillis
        val yesterdayMillis = (baseCal.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, 19) }.timeInMillis
        val earlierInMonthMillis = (baseCal.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, 5) }.timeInMillis
        val prevMonthMillis = (baseCal.clone() as Calendar).apply { set(Calendar.MONTH, Calendar.NOVEMBER); set(Calendar.DAY_OF_MONTH, 28) }.timeInMillis

        val allTxs = listOf(
            TransactionEntity(id = 1, title = "Morning Coffee", amount = 5_000.0, currency = "TZS", type = "EXPENSE", dateMillis = todayMorning),
            TransactionEntity(id = 2, title = "Client Payment", amount = 100_000.0, currency = "TZS", type = "INCOME", dateMillis = todayNoon),
            TransactionEntity(id = 3, title = "Wallet Transfer", amount = 40_000.0, currency = "TZS", type = "TRANSFER", dateMillis = todayNoon + 60_000L),
            TransactionEntity(id = 4, title = "Yesterday Dinner", amount = 18_000.0, currency = "TZS", type = "EXPENSE", dateMillis = yesterdayMillis),
            TransactionEntity(id = 5, title = "Early Month Rent", amount = 250_000.0, currency = "TZS", type = "EXPENSE", dateMillis = earlierInMonthMillis),
            TransactionEntity(id = 6, title = "Last Month Entry", amount = 99_000.0, currency = "TZS", type = "EXPENSE", dateMillis = prevMonthMillis)
        )

        // 1. Today view: strictly today's 3 entries, newest first, transfer excluded from totals
        val todayEntries = RecordsViewHelper.filterForToday(allTxs, todayNoon)
        assertEquals(listOf(3L, 2L, 1L), todayEntries.map { it.id })
        val todayTotals = RecordsViewHelper.computeTotals(todayEntries, "TZS")
        assertEquals(100_000.0, todayTotals.income, 0.01)
        assertEquals(5_000.0, todayTotals.expense, 0.01)
        assertEquals(95_000.0, todayTotals.net, 0.01)

        // Midnight rollover check: delay until next midnight is strictly positive and <= 24h + 1s
        val untilMidnight = RecordsViewHelper.millisUntilNextMidnight(todayNoon)
        assertTrue(untilMidnight in 1_000L..(24L * 60 * 60 * 1000 + 2_000L))

        // 2. Daily view: entire December 2026 (5 entries, excluding Nov entry), newest day first + weekly sections
        val decEntries = RecordsViewHelper.filterForMonth(allTxs, 2026, Calendar.DECEMBER)
        assertEquals(5, decEntries.size)
        assertTrue(decEntries.none { it.id == 6L })

        val weekSections = RecordsViewHelper.buildDailyMonthSections(decEntries, "TZS")
        assertTrue("Expected at least 2 weekly summary headings for Dec 5 vs Dec 19-20", weekSections.size >= 2)
        val orderedDays = weekSections.flatMap { it.days }.map { it.dayOfMonth }
        assertEquals(listOf(20, 19, 5), orderedDays)

        // Month totals stay exact across all entries in month (transfer excluded)
        val monthTotals = RecordsViewHelper.computeTotals(decEntries, "TZS")
        assertEquals(100_000.0, monthTotals.income, 0.01)
        assertEquals(273_000.0, monthTotals.expense, 0.01)
        assertEquals(-173_000.0, monthTotals.net, 0.01)

        // 3. Default Records view defaults to TODAY and round-trips through DataEntryConfig JSON
        val defaultCfg = DataEntryConfig()
        assertEquals("TODAY", defaultCfg.defaultRecordsView)
        val savedCustom = defaultCfg.copy(defaultRecordsView = "DAILY")
        DataEntryPreferences.save(context, savedCustom)
        val reloaded = DataEntryPreferences.load(context)
        assertEquals("DAILY", reloaded.defaultRecordsView)
    }

    // =========================================================================
    // BONUS: Move Sub-category & Merge Accounts with Undo
    // =========================================================================
    @Test
    fun bonus_moveSubcategoryAndMergeAccountsPreserveAllDataAndSupportUndo() = runBlocking {
        // Move sub-category "Coffee & Snacks" from "Food & Beverages" to "Entertainment & Leisure"
        val txId = db.transactionDao().insertTransaction(
            TransactionEntity(title = "Latte", amount = 6_000.0, currency = "TZS", type = "EXPENSE", category = "Food & Beverages", subcategory = "Coffee & Snacks")
        )
        val moveRes = manager.moveSubcategoryToCategory("Food & Beverages", "Entertainment & Leisure", "EXPENSE", "Coffee & Snacks")
        assertTrue(moveRes.success)
        assertEquals("Entertainment & Leisure", db.transactionDao().getTransactionById(txId)!!.category)
        assertEquals("Coffee & Snacks", db.transactionDao().getTransactionById(txId)!!.subcategory)

        // Merge two duplicate accounts -> total balance stays unchanged, Undo restores both!
        val a1 = db.accountDao().insertAccount(AccountEntity(name = "M-Pesa Old", currency = "TZS", initialBalance = 30_000.0, currentBalance = 30_000.0))
        val a2 = db.accountDao().insertAccount(AccountEntity(name = "M-Pesa Main", currency = "TZS", initialBalance = 70_000.0, currentBalance = 70_000.0))
        val mergeRes = manager.mergeAccountsAtomically(a1, a2)
        assertTrue(mergeRes.success)
        assertNull(db.accountDao().getAccountById(a1))
        assertEquals(100_000.0, db.accountDao().getAccountById(a2)!!.currentBalance, 0.01)

        val undoMerge = manager.undoCatalogOperation(mergeRes.undoSnapshot!!)
        assertTrue(undoMerge.success)
        assertEquals(30_000.0, db.accountDao().getAccountById(a1)!!.currentBalance, 0.01)
        assertEquals(70_000.0, db.accountDao().getAccountById(a2)!!.currentBalance, 0.01)
    }
}
