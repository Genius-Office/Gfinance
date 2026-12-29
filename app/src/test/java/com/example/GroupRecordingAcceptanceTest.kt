package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AccountEntity
import com.example.data.local.AppDatabase
import com.example.data.local.TransactionEntity
import com.example.data.repository.FinanceRepository
import com.example.domain.DataEntryConfig
import com.example.domain.DataEntryPreferences
import com.example.domain.OptionalEntryField
import com.example.domain.SmsCategoryCatalog
import com.example.domain.SmsOwnAccount
import com.example.domain.SmsParseAction
import com.example.domain.SmsRecentTransaction
import com.example.domain.SmsSensorConfig
import com.example.domain.SmsTransactionParser
import com.example.ui.components.GroupRowDraft
import com.example.ui.components.validateGroupRows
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
class GroupRecordingAcceptanceTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repository: FinanceRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("data_entry_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = FinanceRepository(db)
    }

    @After
    fun teardown() {
        db.close()
    }

    private suspend fun seedCashAccount(initialBalance: Double = 50000.0): Long {
        return repository.insertAccount(
            AccountEntity(
                name = "Cash Wallet",
                type = "CASH",
                group = "Cash",
                currency = "TZS",
                initialBalance = initialBalance,
                currentBalance = initialBalance
            )
        )
    }

    private fun shoppingGroupEntries(accountId: Long, groupId: String, receiptPath: String? = null): List<TransactionEntity> {
        val now = 1_760_000_000_000L
        return listOf(
            TransactionEntity(
                title = "Vegetables",
                amount = 4000.0,
                currency = "TZS",
                type = "EXPENSE",
                category = "Food & Beverages",
                subcategory = "Groceries",
                dateMillis = now,
                notes = "Market run",
                fromAccountId = accountId,
                accountId = accountId,
                receiptPath = receiptPath,
                groupId = groupId
            ),
            TransactionEntity(
                title = "Cooking Oil",
                amount = 5000.0,
                currency = "TZS",
                type = "EXPENSE",
                category = "Food & Beverages",
                subcategory = "Groceries",
                dateMillis = now,
                notes = "Market run",
                fromAccountId = accountId,
                accountId = accountId,
                receiptPath = receiptPath,
                groupId = groupId
            ),
            TransactionEntity(
                title = "Drinks",
                amount = 2000.0,
                currency = "TZS",
                type = "EXPENSE",
                category = "Food & Beverages",
                subcategory = "Groceries",
                dateMillis = now,
                notes = "Market run",
                fromAccountId = accountId,
                accountId = accountId,
                receiptPath = receiptPath,
                groupId = groupId
            ),
            TransactionEntity(
                title = "Salt",
                amount = 1000.0,
                currency = "TZS",
                type = "EXPENSE",
                category = "Food & Beverages",
                subcategory = "Groceries",
                dateMillis = now,
                notes = "Market run",
                fromAccountId = accountId,
                accountId = accountId,
                receiptPath = receiptPath,
                groupId = groupId
            )
        )
    }

    // Acceptance Test 1: Setting OFF by default -> no group icon; persistence & JSON round-trip
    @Test
    fun test1_groupRecordingOffByDefault_andSettingsPersist() {
        val defaults = DataEntryPreferences.load(context)
        assertFalse("Group Recording must be OFF by default", defaults.groupRecordingEnabled)

        val customized = defaults.copy(
            groupRecordingEnabled = true,
            fieldOrder = listOf(
                OptionalEntryField.NOTE,
                OptionalEntryField.DESCRIPTION,
                OptionalEntryField.RECURRENCE,
                OptionalEntryField.RECEIPT
            ),
            visibleFields = setOf(OptionalEntryField.DESCRIPTION, OptionalEntryField.NOTE),
            defaultAccountId = 7L,
            defaultCategory = "Food & Beverages",
            defaultEntryType = "EXPENSE",
            suggestionsEnabled = true,
            suggestAmounts = false,
            quickAmounts = listOf(500L, 2500L, 10000L)
        )
        DataEntryPreferences.save(context, customized)
        val reloaded = DataEntryPreferences.load(context)
        assertEquals(customized.groupRecordingEnabled, reloaded.groupRecordingEnabled)
        assertEquals(customized.fieldOrder, reloaded.fieldOrder)
        assertEquals(customized.visibleFields, reloaded.visibleFields)
        assertEquals(7L, reloaded.defaultAccountId)
        assertEquals("Food & Beverages", reloaded.defaultCategory)
        assertFalse(reloaded.suggestAmounts)
        assertEquals(listOf(500L, 2500L, 10000L), reloaded.quickAmounts)

        val fromJson = DataEntryConfig.fromJson(reloaded.toJson())
        assertEquals(reloaded, fromJson)
    }

    // Acceptance Test 2: Shopping example saves 4 separate entries totaling 12,000 and drops balance by 12,000
    @Test
    fun test2_shoppingExampleSavesFourSeparateEntriesAndDeducts12000() = runBlocking {
        val accountId = seedCashAccount(50000.0)
        val groupId = "grp_market_01"
        val entries = shoppingGroupEntries(accountId, groupId)

        val ids = repository.recordGroupExpensesAtomically(entries, accountId)
        assertEquals(4, ids.size)

        val stored = repository.getAllTransactionsList()
        assertEquals(4, stored.size)
        assertEquals(12000.0, stored.sumOf { it.amount }, 0.01)
        assertTrue(stored.all { it.groupId == groupId })

        val updatedAcc = repository.getAccountById(accountId)!!
        assertEquals(38000.0, updatedAcc.currentBalance, 0.01)
    }

    // Acceptance Test 3: Changing Salt from 1,000 to 1,500 changes only Salt and lowers balance by 500
    @Test
    fun test3_editSingleGroupedItemAmount_onlyChangesThatEntryAndBalanceDelta() = runBlocking {
        val accountId = seedCashAccount(50000.0)
        val groupId = "grp_market_02"
        repository.recordGroupExpensesAtomically(shoppingGroupEntries(accountId, groupId), accountId)

        val salt = repository.getTransactionsByGroupId(groupId).first { it.title == "Salt" }
        val delta = 1500.0 - salt.amount // +500 expense
        repository.updateTransaction(salt.copy(amount = 1500.0))
        val accBefore = repository.getAccountById(accountId)!!
        repository.updateBalance(accountId, accBefore.currentBalance - delta)

        val after = repository.getTransactionsByGroupId(groupId)
        assertEquals(1500.0, after.first { it.title == "Salt" }.amount, 0.01)
        assertEquals(4000.0, after.first { it.title == "Vegetables" }.amount, 0.01)
        assertEquals(5000.0, after.first { it.title == "Cooking Oil" }.amount, 0.01)
        assertEquals(2000.0, after.first { it.title == "Drinks" }.amount, 0.01)
        assertEquals(12500.0, after.sumOf { it.amount }, 0.01)
        assertEquals(37500.0, repository.getAccountById(accountId)!!.currentBalance, 0.01)
    }

    // Acceptance Test 4: Deleting Drinks removes only Drinks; remaining 3 total 10,500 (after Salt=1,500)
    @Test
    fun test4_deleteSingleGroupedItem_leavesOthersIntact() = runBlocking {
        val accountId = seedCashAccount(50000.0)
        val groupId = "grp_market_03"
        repository.recordGroupExpensesAtomically(shoppingGroupEntries(accountId, groupId), accountId)

        val salt = repository.getTransactionsByGroupId(groupId).first { it.title == "Salt" }
        repository.updateTransaction(salt.copy(amount = 1500.0))
        repository.updateBalance(accountId, repository.getAccountById(accountId)!!.currentBalance - 500.0)

        val drinks = repository.getTransactionsByGroupId(groupId).first { it.title == "Drinks" }
        repository.deleteTransaction(drinks)
        repository.updateBalance(accountId, repository.getAccountById(accountId)!!.currentBalance + drinks.amount)

        val remaining = repository.getTransactionsByGroupId(groupId)
        assertEquals(3, remaining.size)
        assertNull(remaining.find { it.title == "Drinks" })
        assertEquals(10500.0, remaining.sumOf { it.amount }, 0.01)
        assertEquals(39500.0, repository.getAccountById(accountId)!!.currentBalance, 0.01)
    }

    // Acceptance Test 5: Changing Vegetables' category leaves other entries unchanged
    @Test
    fun test5_changeSingleGroupedItemCategory_leavesOthersUnchanged() = runBlocking {
        val accountId = seedCashAccount(50000.0)
        val groupId = "grp_market_04"
        repository.recordGroupExpensesAtomically(shoppingGroupEntries(accountId, groupId), accountId)

        val veg = repository.getTransactionsByGroupId(groupId).first { it.title == "Vegetables" }
        repository.updateTransaction(veg.copy(category = "Health & Nutrition"))

        val after = repository.getTransactionsByGroupId(groupId)
        assertEquals("Health & Nutrition", after.first { it.title == "Vegetables" }.category)
        assertTrue(after.filter { it.title != "Vegetables" }.all { it.category == "Food & Beverages" })
    }

    // Acceptance Test 6: Undo straight after saving removes all 4 and restores full balance
    @Test
    fun test6_undoGroupSave_removesAllFourAndRestoresBalance() = runBlocking {
        val accountId = seedCashAccount(50000.0)
        val groupId = "grp_market_05"
        repository.recordGroupExpensesAtomically(shoppingGroupEntries(accountId, groupId), accountId)
        assertEquals(38000.0, repository.getAccountById(accountId)!!.currentBalance, 0.01)

        val removed = repository.undoGroupExpensesAtomically(groupId)
        assertEquals(4, removed.size)
        assertTrue(repository.getAllTransactionsList().isEmpty())
        assertEquals(50000.0, repository.getAccountById(accountId)!!.currentBalance, 0.01)
    }

    // Acceptance Test 7: Backup and restore keep all entries including groupId
    @Test
    fun test7_backupAndRestorePreservesAllEntriesAndGroupId() = runBlocking {
        val accountId = seedCashAccount(50000.0)
        val groupId = "grp_backup_01"
        repository.recordGroupExpensesAtomically(shoppingGroupEntries(accountId, groupId), accountId)

        val backupJson = repository.exportFullDatabaseJson(
            transactions = repository.getAllTransactionsList(),
            accounts = repository.getAllAccountsList(),
            budgets = emptyList(),
            goals = emptyList(),
            habits = emptyList(),
            notes = emptyList(),
            categories = emptyList(),
            allocationGroups = emptyList(),
            rateGuides = emptyList()
        )
        assertTrue(backupJson.contains(groupId))

        val restoredCount = repository.importFullDatabaseJson(backupJson, replaceMode = true)
        assertEquals(5, restoredCount) // 1 account + 4 transactions

        val restoredTx = repository.getAllTransactionsList()
        assertEquals(4, restoredTx.size)
        assertEquals(12000.0, restoredTx.sumOf { it.amount }, 0.01)
        assertTrue(restoredTx.all { it.groupId == groupId })
    }

    // Bonus Test: validateGroupRows rules
    @Test
    fun validateGroupRows_ignoresEmpty_blocksMissingAmount_allowsBlankDescription() {
        val badRows = listOf(
            GroupRowDraft(amountStr = "", description = ""),
            GroupRowDraft(amountStr = "", description = "Tomatoes"),
            GroupRowDraft(amountStr = "2,500", description = "")
        )
        val (markedBad, validBad) = validateGroupRows(badRows)
        assertNull("Row with description but no amount must block save", validBad)
        assertTrue(markedBad[1].hasAmountError)
        assertFalse(markedBad[0].hasAmountError)
        assertFalse(markedBad[2].hasAmountError)

        val goodRows = listOf(
            GroupRowDraft(amountStr = "", description = ""),
            GroupRowDraft(amountStr = "4,000", description = "Vegetables"),
            GroupRowDraft(amountStr = "1,000", description = "")
        )
        val (markedGood, validGood) = validateGroupRows(goodRows)
        assertNotNull(validGood)
        assertEquals(2, validGood!!.size)
        assertEquals(5000.0, validGood.sumOf { it.amount }, 0.01)
        assertTrue(markedGood.none { it.hasAmountError })
    }

    // Bonus Test: SMS outgoing payment matching total of grouped entries flags duplicate/needsCheck
    @Test
    fun smsParser_flagsDuplicateWhenTotalMatchesGroupedEntriesWithin60Minutes() {
        val eatTz = java.util.TimeZone.getTimeZone("Africa/Dar_es_Salaam")
        val now = java.util.Calendar.getInstance(eatTz).apply {
            set(2025, 10 - 1, 9, 12, 0, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        val mpesaAccount = SmsOwnAccount(
            id = 1L,
            name = "M-Pesa",
            type = "CHECKING",
            group = "Mobile Money",
            currency = "TZS",
            phoneNumbers = listOf("0755000111"),
            senderIds = listOf("M-PESA"),
            currentBalance = 100000.0
        )
        val catalog = SmsCategoryCatalog(
            expenseGroups = mapOf("Food & Beverages" to listOf("Groceries"), "Others" to emptyList()),
            incomeGroups = emptyMap()
        )
        val recent = listOf(
            SmsRecentTransaction(101L, "EXPENSE", 4000.0, currency = "TZS", dateMillis = now - 5 * 60_000L, fromAccountId = 1L, groupId = "grp_shop"),
            SmsRecentTransaction(102L, "EXPENSE", 5000.0, currency = "TZS", dateMillis = now - 5 * 60_000L, fromAccountId = 1L, groupId = "grp_shop"),
            SmsRecentTransaction(103L, "EXPENSE", 2000.0, currency = "TZS", dateMillis = now - 5 * 60_000L, fromAccountId = 1L, groupId = "grp_shop"),
            SmsRecentTransaction(104L, "EXPENSE", 1000.0, currency = "TZS", dateMillis = now - 5 * 60_000L, fromAccountId = 1L, groupId = "grp_shop")
        )
        val sms = "ABC998877 Imethibitishwa. Umelipa Tsh12,000.00 kwa SUPERMARKET mnamo 09/10/25 saa 12:00. Salio lako jipya ni Tsh88,000.00."
        val res = SmsTransactionParser.parseSms(
            senderAddress = "M-PESA",
            smsBody = sms,
            config = SmsSensorConfig(isEnabled = true, filterBySenders = true, filterByKeywords = false),
            fallbackCurrency = "TZS",
            ownAccounts = listOf(mpesaAccount),
            categoryCatalog = catalog,
            recentTransactions = recent,
            receivedAtMillis = now
        )
        assertEquals(SmsParseAction.ADD, res.action)
        assertTrue("Expected red flag for SMS matching grouped total (reason=${res.reason})", res.needsCheck)
        assertNotNull("Expected possibleDuplicateOf pointing to anchor entry", res.possibleDuplicateOf)
        assertTrue(res.possibleDuplicateOf in setOf(101L, 102L, 103L, 104L))
    }

    // Bonus Test: Split detected expense keeps linked fee untouched
    @Test
    fun splitDetectedExpense_replacesOriginalAndKeepsLinkedFeeSeparate() = runBlocking {
        val accountId = seedCashAccount(50000.0)
        val now = System.currentTimeMillis()
        val originalId = repository.insertTransaction(
            TransactionEntity(
                title = "Supermarket",
                amount = 10000.0,
                currency = "TZS",
                type = "EXPENSE",
                category = "Others",
                dateMillis = now,
                isAutoParsed = true,
                fromAccountId = accountId,
                accountId = accountId,
                referenceCode = "REF123"
            )
        )
        val feeId = repository.insertTransaction(
            TransactionEntity(
                title = "Transaction Fee (Supermarket)",
                amount = 500.0,
                currency = "TZS",
                type = "EXPENSE",
                category = "Transaction Fee",
                dateMillis = now,
                isAutoParsed = true,
                fromAccountId = accountId,
                accountId = accountId,
                sourceId = "fee_of_$originalId"
            )
        )

        val original = repository.getTransactionById(originalId)!!
        val splitEntries = listOf(
            TransactionEntity(
                title = "Milk & Bread",
                amount = 6000.0,
                currency = "TZS",
                type = "EXPENSE",
                category = "Food & Beverages",
                dateMillis = now,
                fromAccountId = accountId,
                accountId = accountId,
                groupId = "split_ref123"
            ),
            TransactionEntity(
                title = "Soap",
                amount = 4000.0,
                currency = "TZS",
                type = "EXPENSE",
                category = "Personal Care",
                dateMillis = now,
                fromAccountId = accountId,
                accountId = accountId,
                groupId = "split_ref123"
            )
        )

        repository.splitDetectedExpenseAtomically(original, splitEntries)
        assertNull(repository.getTransactionById(originalId))
        val feeStillThere = repository.getTransactionById(feeId)
        assertNotNull("Linked fee entry must stay separate and untouched", feeStillThere)
        assertEquals(500.0, feeStillThere!!.amount, 0.01)

        val splits = repository.getTransactionsByGroupId("split_ref123")
        assertEquals(2, splits.size)
        assertEquals(10000.0, splits.sumOf { it.amount }, 0.01)
    }

    // Bonus Test: Receipt reference counting keeps shared file safe until last row removed
    @Test
    fun receiptReferenceCounting_tracksSharedReceiptAcrossGroup() = runBlocking {
        val accountId = seedCashAccount(50000.0)
        val receipt = "/data/user/0/com.example/files/receipt_shared_1.jpg"
        repository.recordGroupExpensesAtomically(shoppingGroupEntries(accountId, "grp_rcpt", receiptPath = receipt), accountId)
        assertEquals(4, repository.countTransactionsWithReceipt(receipt))

        val items = repository.getTransactionsByGroupId("grp_rcpt")
        repository.deleteTransaction(items[0])
        assertEquals(3, repository.countTransactionsWithReceipt(receipt))

        items.drop(1).forEach { repository.deleteTransaction(it) }
        assertEquals(0, repository.countTransactionsWithReceipt(receipt))
    }

    // Bonus Test: Room MIGRATION_15_16 adds nullable groupId column + index without losing rows
    @Test
    fun migration15to16_preservesRowsAndAddsGroupIdColumnAndIndex() {
        val dbName = "migration_15_16_test.db"
        context.deleteDatabase(dbName)
        val helperFactory = FrameworkSQLiteOpenHelperFactory()
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(15) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `transactions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `amount` REAL NOT NULL, `currency` TEXT NOT NULL, `type` TEXT NOT NULL, `category` TEXT NOT NULL, `subcategory` TEXT NOT NULL, `dateMillis` INTEGER NOT NULL, `notes` TEXT NOT NULL, `rawSharedText` TEXT, `isAutoParsed` INTEGER NOT NULL, `fromAccountId` INTEGER, `toAccountId` INTEGER, `transferRateOrFee` REAL NOT NULL, `accountId` INTEGER, `categoryId` INTEGER, `status` TEXT NOT NULL, `sourceId` TEXT, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `receiptPath` TEXT, `needsCheck` INTEGER NOT NULL, `checkNote` TEXT NOT NULL, `referenceCode` TEXT NOT NULL, `provider` TEXT NOT NULL, `balanceAfter` REAL, `balanceGap` REAL, `counterpartyName` TEXT NOT NULL, `counterpartyNumber` TEXT NOT NULL, `possibleDuplicateOf` INTEGER, `confidence` REAL NOT NULL)"
                    )
                    db.execSQL(
                        "INSERT INTO `transactions` (`title`,`amount`,`currency`,`type`,`category`,`subcategory`,`dateMillis`,`notes`,`isAutoParsed`,`transferRateOrFee`,`status`,`createdAt`,`updatedAt`,`needsCheck`,`checkNote`,`referenceCode`,`provider`,`counterpartyName`,`counterpartyNumber`,`confidence`) VALUES ('Legacy Coffee',3500.0,'TZS','EXPENSE','Food & Beverages','',1000,'',0,0.0,'COMPLETED',1000,1000,0,'','','','','',1.0)"
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
            })
            .build()

        val rawDb = helperFactory.create(config).writableDatabase
        AppDatabase.MIGRATION_15_16.migrate(rawDb)

        rawDb.query("SELECT `title`, `amount`, `groupId` FROM `transactions`").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("Legacy Coffee", cursor.getString(0))
            assertEquals(3500.0, cursor.getDouble(1), 0.01)
            assertTrue(cursor.isNull(2))
        }

        rawDb.query("SELECT name FROM sqlite_master WHERE type='index' AND name='index_transactions_groupId'").use { cursor ->
            assertTrue("index_transactions_groupId must exist after migration", cursor.moveToFirst())
        }
        rawDb.close()
        context.deleteDatabase(dbName)
    }
}
