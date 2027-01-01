package com.example.data.local

import android.content.Context
import android.util.Log
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [
        TransactionEntity::class,
        BudgetEntity::class,
        GoalEntity::class,
        GoalSubTaskEntity::class,
        GoalTrendEntity::class,
        HabitEntity::class,
        JournalNoteEntity::class,
        UserFeedbackEntity::class,
        AccountEntity::class,
        CustomCategoryEntity::class,
        AllocationBucketEntity::class,
        AllocationGroupEntity::class,
        AllocationSubdivisionEntity::class,
        TransferRateGuideEntity::class,
        NextExpenseEntity::class,
        ImportBatchEntity::class
    ],
    version = 17,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun transactionDao(): TransactionDao
    abstract fun budgetDao(): BudgetDao
    abstract fun goalDao(): GoalDao
    abstract fun goalSubTaskDao(): GoalSubTaskDao
    abstract fun goalTrendDao(): GoalTrendDao
    abstract fun habitDao(): HabitDao
    abstract fun journalNoteDao(): JournalNoteDao
    abstract fun nextExpenseDao(): NextExpenseDao
    abstract fun userFeedbackDao(): UserFeedbackDao
    abstract fun accountDao(): AccountDao
    abstract fun customCategoryDao(): CustomCategoryDao
    abstract fun allocationBucketDao(): AllocationBucketDao
    abstract fun allocationGroupDao(): AllocationGroupDao
    abstract fun allocationSubdivisionDao(): AllocationSubdivisionDao
    abstract fun transferRateGuideDao(): TransferRateGuideDao
    abstract fun importBatchDao(): ImportBatchDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val databaseExceptionHandler = CoroutineExceptionHandler { _, throwable ->
            Log.e("AppDatabase", "Uncaught coroutine exception in databaseScope", throwable)
        }
        private val databaseScope = CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + Dispatchers.IO + databaseExceptionHandler
        )
        private const val DB_META_PREFS = "gfinance_db_meta_prefs"
        private const val KEY_INITIAL_SEED_COMPLETED = "db_initial_seed_completed"
        private val seedInProgress = AtomicBoolean(false)

        private fun ensureAllTablesExist(db: SupportSQLiteDatabase) {
            fun tableExists(tableName: String): Boolean {
                return try {
                    val cursor = db.query("SELECT name FROM sqlite_master WHERE type='table' AND name='$tableName'")
                    cursor.use { it.moveToFirst() }
                } catch (_: Exception) {
                    false
                }
            }

            fun getTableColumns(tableName: String): Set<String> {
                val cols = mutableSetOf<String>()
                try {
                    db.query("PRAGMA table_info(`$tableName`)").use { cursor ->
                        val nameIndex = cursor.getColumnIndex("name")
                        while (cursor.moveToNext()) {
                            if (nameIndex != -1) cols.add(cursor.getString(nameIndex).lowercase())
                        }
                    }
                } catch (_: Exception) {}
                return cols
            }

            if (!tableExists("transactions")) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `transactions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `amount` REAL NOT NULL, `currency` TEXT NOT NULL, `type` TEXT NOT NULL, `category` TEXT NOT NULL, `subcategory` TEXT NOT NULL, `dateMillis` INTEGER NOT NULL, `notes` TEXT NOT NULL, `rawSharedText` TEXT, `isAutoParsed` INTEGER NOT NULL, `fromAccountId` INTEGER, `toAccountId` INTEGER, `transferRateOrFee` REAL NOT NULL, `accountId` INTEGER, `categoryId` INTEGER, `status` TEXT NOT NULL, `sourceId` TEXT, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `receiptPath` TEXT, `needsCheck` INTEGER NOT NULL, `checkNote` TEXT NOT NULL, `referenceCode` TEXT NOT NULL, `provider` TEXT NOT NULL, `balanceAfter` REAL, `balanceGap` REAL, `counterpartyName` TEXT NOT NULL, `counterpartyNumber` TEXT NOT NULL, `possibleDuplicateOf` INTEGER, `confidence` REAL NOT NULL, `groupId` TEXT, `importBatchId` TEXT)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_dateMillis` ON `transactions` (`dateMillis`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_fromAccountId` ON `transactions` (`fromAccountId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_toAccountId` ON `transactions` (`toAccountId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_accountId` ON `transactions` (`accountId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_categoryId` ON `transactions` (`categoryId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_category` ON `transactions` (`category`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_type` ON `transactions` (`type`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_groupId` ON `transactions` (`groupId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_importBatchId` ON `transactions` (`importBatchId`)")
            } else {
                val existingCols = getTableColumns("transactions")
                val requiredCols = setOf("accountid", "categoryid", "status", "sourceid", "createdat", "updatedat", "transferrateorfee", "isautoparsed", "fromaccountid", "toaccountid", "rawsharedtext", "subcategory")
                if (!existingCols.containsAll(requiredCols)) {
                    // Recreate transactions table to match Room schema exactly without unwanted default constraints
                    db.execSQL("DROP TABLE IF EXISTS `transactions_temp_upgrade`")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `transactions_temp_upgrade` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `amount` REAL NOT NULL, `currency` TEXT NOT NULL, `type` TEXT NOT NULL, `category` TEXT NOT NULL, `subcategory` TEXT NOT NULL, `dateMillis` INTEGER NOT NULL, `notes` TEXT NOT NULL, `rawSharedText` TEXT, `isAutoParsed` INTEGER NOT NULL, `fromAccountId` INTEGER, `toAccountId` INTEGER, `transferRateOrFee` REAL NOT NULL, `accountId` INTEGER, `categoryId` INTEGER, `status` TEXT NOT NULL, `sourceId` TEXT, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `receiptPath` TEXT, `needsCheck` INTEGER NOT NULL, `checkNote` TEXT NOT NULL, `referenceCode` TEXT NOT NULL, `provider` TEXT NOT NULL, `balanceAfter` REAL, `balanceGap` REAL, `counterpartyName` TEXT NOT NULL, `counterpartyNumber` TEXT NOT NULL, `possibleDuplicateOf` INTEGER, `confidence` REAL NOT NULL, `groupId` TEXT, `importBatchId` TEXT)")

                    val idCol = if (existingCols.contains("id")) "`id`" else "NULL"
                    val titleCol = if (existingCols.contains("title")) "COALESCE(`title`, '')" else "''"
                    val amountCol = if (existingCols.contains("amount")) "COALESCE(`amount`, 0.0)" else "0.0"
                    val currencyCol = if (existingCols.contains("currency")) "COALESCE(`currency`, 'USD')" else "'USD'"
                    val typeCol = if (existingCols.contains("type")) "COALESCE(`type`, 'EXPENSE')" else "'EXPENSE'"
                    val categoryCol = if (existingCols.contains("category")) "COALESCE(`category`, 'Other')" else "'Other'"
                    val subcategoryCol = if (existingCols.contains("subcategory")) "COALESCE(`subcategory`, '')" else "''"
                    val dateMillisCol = if (existingCols.contains("datemillis")) "COALESCE(`dateMillis`, 0)" else "0"
                    val notesCol = if (existingCols.contains("notes")) "COALESCE(`notes`, '')" else "''"
                    val rawSharedTextCol = if (existingCols.contains("rawsharedtext")) "`rawSharedText`" else "NULL"
                    val isAutoParsedCol = if (existingCols.contains("isautoparsed")) "COALESCE(`isAutoParsed`, 0)" else "0"
                    val fromAccountIdCol = if (existingCols.contains("fromaccountid")) "`fromAccountId`" else "NULL"
                    val toAccountIdCol = if (existingCols.contains("toaccountid")) "`toAccountId`" else "NULL"
                    val transferRateOrFeeCol = if (existingCols.contains("transferrateorfee")) "COALESCE(`transferRateOrFee`, 0.0)" else "0.0"
                    val accountIdCol = if (existingCols.contains("accountid")) "`accountId`" else if (existingCols.contains("fromaccountid")) "`fromAccountId`" else "NULL"
                    val categoryIdCol = if (existingCols.contains("categoryid")) "`categoryId`" else "NULL"
                    val statusCol = if (existingCols.contains("status")) "COALESCE(`status`, 'COMPLETED')" else "'COMPLETED'"
                    val sourceIdCol = if (existingCols.contains("sourceid")) "`sourceId`" else "NULL"
                    val createdAtCol = if (existingCols.contains("createdat")) "COALESCE(`createdAt`, COALESCE(`dateMillis`, 0))" else if (existingCols.contains("datemillis")) "COALESCE(`dateMillis`, 0)" else "0"
                    val updatedAtCol = if (existingCols.contains("updatedat")) "COALESCE(`updatedAt`, COALESCE(`dateMillis`, 0))" else if (existingCols.contains("datemillis")) "COALESCE(`dateMillis`, 0)" else "0"
                    val receiptPathCol = if (existingCols.contains("receiptpath")) "`receiptPath`" else "NULL"
                    val needsCheckCol = if (existingCols.contains("needscheck")) "COALESCE(`needsCheck`, 0)" else "0"
                    val checkNoteCol = if (existingCols.contains("checknote")) "COALESCE(`checkNote`, '')" else "''"
                    val referenceCodeCol = if (existingCols.contains("referencecode")) "COALESCE(`referenceCode`, '')" else "''"
                    val providerCol = if (existingCols.contains("provider")) "COALESCE(`provider`, '')" else "''"
                    val balanceAfterCol = if (existingCols.contains("balanceafter")) "`balanceAfter`" else "NULL"
                    val balanceGapCol = if (existingCols.contains("balancegap")) "`balanceGap`" else "NULL"
                    val counterpartyNameCol = if (existingCols.contains("counterpartyname")) "COALESCE(`counterpartyName`, '')" else "''"
                    val counterpartyNumberCol = if (existingCols.contains("counterpartynumber")) "COALESCE(`counterpartyNumber`, '')" else "''"
                    val possibleDuplicateOfCol = if (existingCols.contains("possibleduplicateof")) "`possibleDuplicateOf`" else "NULL"
                    val confidenceCol = if (existingCols.contains("confidence")) "COALESCE(`confidence`, 1.0)" else "1.0"
                    val groupIdCol = if (existingCols.contains("groupid")) "`groupId`" else "NULL"
                    val importBatchIdCol = if (existingCols.contains("importbatchid")) "`importBatchId`" else "NULL"

                    try {
                        db.execSQL("""
                            INSERT INTO `transactions_temp_upgrade` (
                                `id`, `title`, `amount`, `currency`, `type`, `category`, `subcategory`,
                                `dateMillis`, `notes`, `rawSharedText`, `isAutoParsed`, `fromAccountId`,
                                `toAccountId`, `transferRateOrFee`, `accountId`, `categoryId`, `status`,
                                `sourceId`, `createdAt`, `updatedAt`, `receiptPath`,
                                `needsCheck`, `checkNote`, `referenceCode`, `provider`,
                                `balanceAfter`, `balanceGap`, `counterpartyName`, `counterpartyNumber`,
                                `possibleDuplicateOf`, `confidence`, `groupId`, `importBatchId`
                            )
                            SELECT $idCol, $titleCol, $amountCol, $currencyCol, $typeCol, $categoryCol, $subcategoryCol,
                                   $dateMillisCol, $notesCol, $rawSharedTextCol, $isAutoParsedCol, $fromAccountIdCol,
                                   $toAccountIdCol, $transferRateOrFeeCol, $accountIdCol, $categoryIdCol, $statusCol,
                                   $sourceIdCol, $createdAtCol, $updatedAtCol, $receiptPathCol,
                                   $needsCheckCol, $checkNoteCol, $referenceCodeCol, $providerCol,
                                   $balanceAfterCol, $balanceGapCol, $counterpartyNameCol, $counterpartyNumberCol,
                                   $possibleDuplicateOfCol, $confidenceCol, $groupIdCol, $importBatchIdCol
                            FROM `transactions`
                        """.trimIndent())
                        db.execSQL("DROP TABLE `transactions`")
                        db.execSQL("ALTER TABLE `transactions_temp_upgrade` RENAME TO `transactions`")
                    } catch (e: Exception) {
                        Log.e("AppDatabase", "Fatal error rebuilding transactions table during migration", e)
                        throw e
                    }
                } else {
                    if (!existingCols.contains("receiptpath")) {
                        db.execSQL("ALTER TABLE `transactions` ADD COLUMN `receiptPath` TEXT")
                    }
                    if (!existingCols.contains("groupid")) {
                        db.execSQL("ALTER TABLE `transactions` ADD COLUMN `groupId` TEXT")
                    }
                    if (!existingCols.contains("importbatchid")) {
                        db.execSQL("ALTER TABLE `transactions` ADD COLUMN `importBatchId` TEXT")
                    }
                }
                // Ensure all expected indices exist
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_dateMillis` ON `transactions` (`dateMillis`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_fromAccountId` ON `transactions` (`fromAccountId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_toAccountId` ON `transactions` (`toAccountId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_accountId` ON `transactions` (`accountId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_categoryId` ON `transactions` (`categoryId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_category` ON `transactions` (`category`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_type` ON `transactions` (`type`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_groupId` ON `transactions` (`groupId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_importBatchId` ON `transactions` (`importBatchId`)")
            }

            if (!tableExists("accounts")) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `accounts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `type` TEXT NOT NULL, `group` TEXT NOT NULL, `currency` TEXT NOT NULL, `initialBalance` REAL NOT NULL, `currentBalance` REAL NOT NULL, `colorHex` TEXT NOT NULL, `isHidden` INTEGER NOT NULL, `isExcludedFromWealth` INTEGER NOT NULL, `groupId` INTEGER, `currencyId` TEXT NOT NULL, `openingBalance` REAL NOT NULL, `isActive` INTEGER NOT NULL, `icon` TEXT NOT NULL, `description` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `sourceId` TEXT, `phoneNumbersCsv` TEXT NOT NULL, `accountNumbersCsv` TEXT NOT NULL, `smsSenderIdsCsv` TEXT NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_accounts_name` ON `accounts` (`name`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_accounts_group` ON `accounts` (`group`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_accounts_groupId` ON `accounts` (`groupId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_accounts_currency` ON `accounts` (`currency`)")
            } else {
                val existingCols = getTableColumns("accounts")
                val requiredCols = setOf("groupid", "currencyid", "openingbalance", "isactive", "icon", "description", "createdat", "updatedat", "sourceid", "ishidden", "isexcludedfromwealth")
                if (!existingCols.containsAll(requiredCols)) {
                    db.execSQL("DROP TABLE IF EXISTS `accounts_temp_upgrade`")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `accounts_temp_upgrade` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `type` TEXT NOT NULL, `group` TEXT NOT NULL, `currency` TEXT NOT NULL, `initialBalance` REAL NOT NULL, `currentBalance` REAL NOT NULL, `colorHex` TEXT NOT NULL, `isHidden` INTEGER NOT NULL, `isExcludedFromWealth` INTEGER NOT NULL, `groupId` INTEGER, `currencyId` TEXT NOT NULL, `openingBalance` REAL NOT NULL, `isActive` INTEGER NOT NULL, `icon` TEXT NOT NULL, `description` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `sourceId` TEXT, `phoneNumbersCsv` TEXT NOT NULL, `accountNumbersCsv` TEXT NOT NULL, `smsSenderIdsCsv` TEXT NOT NULL)")

                    val idCol = if (existingCols.contains("id")) "`id`" else "NULL"
                    val nameCol = if (existingCols.contains("name")) "COALESCE(`name`, '')" else "''"
                    val typeCol = if (existingCols.contains("type")) "COALESCE(`type`, 'CHECKING')" else "'CHECKING'"
                    val groupCol = if (existingCols.contains("group")) "COALESCE(`group`, 'Banks')" else "'Banks'"
                    val currencyCol = if (existingCols.contains("currency")) "COALESCE(`currency`, 'TZS')" else "'TZS'"
                    val initialBalanceCol = if (existingCols.contains("initialbalance")) "COALESCE(`initialBalance`, 0.0)" else "0.0"
                    val currentBalanceCol = if (existingCols.contains("currentbalance")) "COALESCE(`currentBalance`, 0.0)" else "0.0"
                    val colorHexCol = if (existingCols.contains("colorhex")) "COALESCE(`colorHex`, '#1E3A8A')" else "'#1E3A8A'"
                    val isHiddenCol = if (existingCols.contains("ishidden")) "COALESCE(`isHidden`, 0)" else "0"
                    val isExcludedFromWealthCol = if (existingCols.contains("isexcludedfromwealth")) "COALESCE(`isExcludedFromWealth`, 0)" else "0"
                    val groupIdCol = if (existingCols.contains("groupid")) "`groupId`" else "NULL"
                    val currencyIdCol = if (existingCols.contains("currencyid")) "COALESCE(`currencyId`, 'TZS')" else if (existingCols.contains("currency")) "COALESCE(`currency`, 'TZS')" else "'TZS'"
                    val openingBalanceCol = if (existingCols.contains("openingbalance")) "COALESCE(`openingBalance`, 0.0)" else if (existingCols.contains("initialbalance")) "COALESCE(`initialBalance`, 0.0)" else "0.0"
                    val isActiveCol = if (existingCols.contains("isactive")) "COALESCE(`isActive`, 1)" else if (existingCols.contains("ishidden")) "CASE WHEN COALESCE(`isHidden`, 0) = 1 THEN 0 ELSE 1 END" else "1"
                    val iconCol = if (existingCols.contains("icon")) "COALESCE(`icon`, '')" else "''"
                    val descriptionCol = if (existingCols.contains("description")) "COALESCE(`description`, '')" else "''"
                    val createdAtCol = if (existingCols.contains("createdat")) "COALESCE(`createdAt`, 0)" else "0"
                    val updatedAtCol = if (existingCols.contains("updatedat")) "COALESCE(`updatedAt`, 0)" else "0"
                    val sourceIdCol = if (existingCols.contains("sourceid")) "`sourceId`" else "NULL"
                    val phoneNumbersCsvCol = if (existingCols.contains("phonenumberscsv")) "COALESCE(`phoneNumbersCsv`, '')" else "''"
                    val accountNumbersCsvCol = if (existingCols.contains("accountnumberscsv")) "COALESCE(`accountNumbersCsv`, '')" else "''"
                    val smsSenderIdsCsvCol = if (existingCols.contains("smssenderidscsv")) "COALESCE(`smsSenderIdsCsv`, '')" else "''"

                    try {
                        db.execSQL("""
                            INSERT INTO `accounts_temp_upgrade` (
                                `id`, `name`, `type`, `group`, `currency`, `initialBalance`, `currentBalance`,
                                `colorHex`, `isHidden`, `isExcludedFromWealth`, `groupId`, `currencyId`,
                                `openingBalance`, `isActive`, `icon`, `description`, `createdAt`, `updatedAt`, `sourceId`,
                                `phoneNumbersCsv`, `accountNumbersCsv`, `smsSenderIdsCsv`
                            )
                            SELECT $idCol, $nameCol, $typeCol, $groupCol, $currencyCol, $initialBalanceCol, $currentBalanceCol,
                                   $colorHexCol, $isHiddenCol, $isExcludedFromWealthCol, $groupIdCol, $currencyIdCol,
                                   $openingBalanceCol, $isActiveCol, $iconCol, $descriptionCol, $createdAtCol, $updatedAtCol, $sourceIdCol,
                                   $phoneNumbersCsvCol, $accountNumbersCsvCol, $smsSenderIdsCsvCol
                            FROM `accounts`
                        """.trimIndent())
                        db.execSQL("DROP TABLE `accounts`")
                        db.execSQL("ALTER TABLE `accounts_temp_upgrade` RENAME TO `accounts`")
                    } catch (e: Exception) {
                        Log.e("AppDatabase", "Fatal error rebuilding accounts table during migration", e)
                        throw e
                    }
                }
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_accounts_name` ON `accounts` (`name`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_accounts_group` ON `accounts` (`group`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_accounts_groupId` ON `accounts` (`groupId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_accounts_currency` ON `accounts` (`currency`)")
            }

            db.execSQL("CREATE TABLE IF NOT EXISTS `budgets` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `category` TEXT NOT NULL, `subcategory` TEXT NOT NULL, `monthlyLimit` REAL NOT NULL, `monthYearKey` TEXT NOT NULL, `alertThresholdPercent` INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `goals` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `targetAmount` REAL NOT NULL, `currentAmount` REAL NOT NULL, `targetDateMillis` INTEGER NOT NULL, `type` TEXT NOT NULL, `period` TEXT NOT NULL, `notes` TEXT NOT NULL, `isAchieved` INTEGER NOT NULL, `createdAtMillis` INTEGER NOT NULL, `linkedAccountId` INTEGER)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `habits` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `category` TEXT NOT NULL, `targetDaysPerWeek` INTEGER NOT NULL, `currentStreak` INTEGER NOT NULL, `bestStreak` INTEGER NOT NULL, `historyDates` TEXT NOT NULL, `lastCompletedDate` TEXT, `description` TEXT NOT NULL, `colorHex` TEXT NOT NULL, `timeOfDay` TEXT NOT NULL, `frequency` TEXT NOT NULL, `repsLabel` TEXT NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `journal_notes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `content` TEXT NOT NULL, `tag` TEXT NOT NULL, `dueDateMillis` INTEGER, `reminderAmount` REAL, `isCompleted` INTEGER NOT NULL, `linkedGoalId` INTEGER, `activityType` TEXT NOT NULL, `timestampMillis` INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `user_feedback` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `feedbackType` TEXT NOT NULL, `rating` INTEGER NOT NULL, `message` TEXT NOT NULL, `timestampMillis` INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `custom_categories` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `type` TEXT NOT NULL, `subcategoriesCsv` TEXT NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `allocation_buckets` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `mode` TEXT NOT NULL, `value` REAL NOT NULL, `notes` TEXT NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `allocation_groups` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `targetPercentage` REAL NOT NULL, `colorHex` TEXT NOT NULL, `notes` TEXT NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `allocation_subdivisions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `groupId` INTEGER NOT NULL, `name` TEXT NOT NULL, `percentageOfGroup` REAL NOT NULL, `flatAmount` REAL NOT NULL, `notes` TEXT NOT NULL, FOREIGN KEY(`groupId`) REFERENCES `allocation_groups`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `transfer_rate_guides` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `rawContent` TEXT NOT NULL, `aiSummary` TEXT NOT NULL, `defaultFee` REAL NOT NULL, `percentageRate` REAL NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `goal_subtasks` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `goalId` INTEGER NOT NULL, `title` TEXT NOT NULL, `isCompleted` INTEGER NOT NULL, `targetAmount` REAL NOT NULL, `createdAtMillis` INTEGER NOT NULL, FOREIGN KEY(`goalId`) REFERENCES `goals`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `goal_trends` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `goalId` INTEGER NOT NULL, `amountChange` REAL NOT NULL, `resultingAmount` REAL NOT NULL, `note` TEXT NOT NULL, `timestampMillis` INTEGER NOT NULL, FOREIGN KEY(`goalId`) REFERENCES `goals`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
            if (!tableExists("next_expenses")) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `next_expenses` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `amount` REAL NOT NULL, `currency` TEXT NOT NULL, `category` TEXT NOT NULL, `subcategory` TEXT NOT NULL, `recurrenceType` TEXT NOT NULL, `customIntervalDays` INTEGER NOT NULL, `nextDueDateMillis` INTEGER NOT NULL, `lastPaymentDateMillis` INTEGER, `lastPaymentAmount` REAL, `isAddedToReminders` INTEGER NOT NULL, `linkedReminderId` INTEGER, `notes` TEXT NOT NULL, `isPaid` INTEGER NOT NULL, `createdAtMillis` INTEGER NOT NULL)")
            } else {
                val existingNextExpenseCols = getTableColumns("next_expenses")
                val expectedNextExpenseCols = setOf(
                    "id", "title", "amount", "currency", "category", "subcategory",
                    "recurrencetype", "customintervaldays", "nextduedatemillis",
                    "lastpaymentdatemillis", "lastpaymentamount", "isaddedtoreminders",
                    "linkedreminderid", "notes", "ispaid", "createdatmillis"
                )
                if (existingNextExpenseCols != expectedNextExpenseCols) {
                    db.execSQL("DROP TABLE IF EXISTS `next_expenses_v14_new`")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `next_expenses_v14_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `amount` REAL NOT NULL, `currency` TEXT NOT NULL, `category` TEXT NOT NULL, `subcategory` TEXT NOT NULL, `recurrenceType` TEXT NOT NULL, `customIntervalDays` INTEGER NOT NULL, `nextDueDateMillis` INTEGER NOT NULL, `lastPaymentDateMillis` INTEGER, `lastPaymentAmount` REAL, `isAddedToReminders` INTEGER NOT NULL, `linkedReminderId` INTEGER, `notes` TEXT NOT NULL, `isPaid` INTEGER NOT NULL, `createdAtMillis` INTEGER NOT NULL)")

                    val idCol = if (existingNextExpenseCols.contains("id")) "`id`" else "NULL"
                    val titleCol = if (existingNextExpenseCols.contains("title")) "COALESCE(`title`, '')" else "''"
                    val amountCol = if (existingNextExpenseCols.contains("amount")) "COALESCE(`amount`, 0.0)" else "0.0"
                    val currencyCol = if (existingNextExpenseCols.contains("currency")) "COALESCE(`currency`, 'TZS')" else "'TZS'"
                    val categoryCol = if (existingNextExpenseCols.contains("category")) "COALESCE(`category`, 'Home Utilities')" else "'Home Utilities'"
                    val subcategoryCol = if (existingNextExpenseCols.contains("subcategory")) "COALESCE(`subcategory`, '')" else "''"
                    val recurrenceTypeCol = if (existingNextExpenseCols.contains("recurrencetype")) "COALESCE(`recurrenceType`, 'MONTHLY')" else "'MONTHLY'"
                    val customIntervalDaysCol = if (existingNextExpenseCols.contains("customintervaldays")) "COALESCE(`customIntervalDays`, 30)" else "30"
                    val nextDueDateMillisCol = if (existingNextExpenseCols.contains("nextduedatemillis")) "COALESCE(`nextDueDateMillis`, 0)" else "0"
                    val lastPaymentDateMillisCol = if (existingNextExpenseCols.contains("lastpaymentdatemillis")) "`lastPaymentDateMillis`" else "NULL"
                    val lastPaymentAmountCol = if (existingNextExpenseCols.contains("lastpaymentamount")) "`lastPaymentAmount`" else "NULL"
                    val isAddedToRemindersCol = if (existingNextExpenseCols.contains("isaddedtoreminders")) "COALESCE(`isAddedToReminders`, 0)" else "0"
                    val linkedReminderIdCol = if (existingNextExpenseCols.contains("linkedreminderid")) "`linkedReminderId`" else "NULL"
                    val notesCol = if (existingNextExpenseCols.contains("notes")) "COALESCE(`notes`, '')" else "''"
                    val isPaidCol = if (existingNextExpenseCols.contains("ispaid")) "COALESCE(`isPaid`, 0)" else "0"
                    val createdAtMillisCol = if (existingNextExpenseCols.contains("createdatmillis")) "COALESCE(`createdAtMillis`, 0)" else "0"

                    db.execSQL("""
                        INSERT INTO `next_expenses_v14_new` (
                            `id`, `title`, `amount`, `currency`, `category`, `subcategory`,
                            `recurrenceType`, `customIntervalDays`, `nextDueDateMillis`,
                            `lastPaymentDateMillis`, `lastPaymentAmount`, `isAddedToReminders`,
                            `linkedReminderId`, `notes`, `isPaid`, `createdAtMillis`
                        )
                        SELECT $idCol, $titleCol, $amountCol, $currencyCol, $categoryCol, $subcategoryCol,
                               $recurrenceTypeCol, $customIntervalDaysCol, $nextDueDateMillisCol,
                               $lastPaymentDateMillisCol, $lastPaymentAmountCol, $isAddedToRemindersCol,
                               $linkedReminderIdCol, $notesCol, $isPaidCol, $createdAtMillisCol
                        FROM `next_expenses`
                    """.trimIndent())
                    db.execSQL("DROP TABLE `next_expenses`")
                    db.execSQL("ALTER TABLE `next_expenses_v14_new` RENAME TO `next_expenses`")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_next_expenses_nextDueDateMillis` ON `next_expenses` (`nextDueDateMillis`)")
                }
            }

            fun columnExists(tableName: String, columnName: String): Boolean {
                return try {
                    val cursor = db.query("PRAGMA table_info(`$tableName`)")
                    cursor.use {
                        val nameIndex = it.getColumnIndex("name")
                        while (it.moveToNext()) {
                            if (nameIndex != -1 && it.getString(nameIndex).equals(columnName, ignoreCase = true)) {
                                return true
                            }
                        }
                    }
                    false
                } catch (_: Exception) {
                    false
                }
            }

            fun addColumnIfNotExists(tableName: String, columnName: String, columnDefinition: String) {
                if (!columnExists(tableName, columnName)) {
                    try {
                        db.execSQL("ALTER TABLE `$tableName` ADD COLUMN `$columnName` $columnDefinition")
                    } catch (_: Exception) {}
                }
            }

            addColumnIfNotExists("budgets", "subcategory", "TEXT NOT NULL DEFAULT ''")
            addColumnIfNotExists("journal_notes", "activityType", "TEXT NOT NULL DEFAULT 'EXPENSE'")
            addColumnIfNotExists("journal_notes", "linkedGoalId", "INTEGER DEFAULT NULL")
            addColumnIfNotExists("goals", "createdAtMillis", "INTEGER NOT NULL DEFAULT 0")
            addColumnIfNotExists("goals", "linkedAccountId", "INTEGER DEFAULT NULL")
            addColumnIfNotExists("habits", "description", "TEXT NOT NULL DEFAULT ''")
            addColumnIfNotExists("habits", "colorHex", "TEXT NOT NULL DEFAULT '#1E78FF'")
            addColumnIfNotExists("habits", "timeOfDay", "TEXT NOT NULL DEFAULT 'ANYTIME'")
            addColumnIfNotExists("habits", "frequency", "TEXT NOT NULL DEFAULT 'EVERYDAY'")
            addColumnIfNotExists("habits", "repsLabel", "TEXT NOT NULL DEFAULT '1 REP'")

            // v15 SMS parser columns on accounts (preserves all existing rows)
            addColumnIfNotExists("accounts", "phoneNumbersCsv", "TEXT NOT NULL DEFAULT ''")
            addColumnIfNotExists("accounts", "accountNumbersCsv", "TEXT NOT NULL DEFAULT ''")
            addColumnIfNotExists("accounts", "smsSenderIdsCsv", "TEXT NOT NULL DEFAULT ''")

            // v15 SMS parser columns on transactions (preserves all existing rows)
            addColumnIfNotExists("transactions", "receiptPath", "TEXT DEFAULT NULL")
            addColumnIfNotExists("transactions", "needsCheck", "INTEGER NOT NULL DEFAULT 0")
            addColumnIfNotExists("transactions", "checkNote", "TEXT NOT NULL DEFAULT ''")
            addColumnIfNotExists("transactions", "referenceCode", "TEXT NOT NULL DEFAULT ''")
            addColumnIfNotExists("transactions", "provider", "TEXT NOT NULL DEFAULT ''")
            addColumnIfNotExists("transactions", "balanceAfter", "REAL DEFAULT NULL")
            addColumnIfNotExists("transactions", "balanceGap", "REAL DEFAULT NULL")
            addColumnIfNotExists("transactions", "counterpartyName", "TEXT NOT NULL DEFAULT ''")
            addColumnIfNotExists("transactions", "counterpartyNumber", "TEXT NOT NULL DEFAULT ''")
            addColumnIfNotExists("transactions", "possibleDuplicateOf", "INTEGER DEFAULT NULL")
            addColumnIfNotExists("transactions", "confidence", "REAL NOT NULL DEFAULT 1.0")

            // Ensure child tables carry exact CASCADE foreign keys matching Room's v14 schema
            ensureCascadeForeignKeys(db)

            // Ensure all required Room performance indices exist with exact Room-generated names
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_budgets_monthYearKey` ON `budgets` (`monthYearKey`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_goals_linkedAccountId_isAchieved` ON `goals` (`linkedAccountId`, `isAchieved`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_goal_subtasks_goalId` ON `goal_subtasks` (`goalId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_goal_trends_goalId` ON `goal_trends` (`goalId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_allocation_subdivisions_groupId` ON `allocation_subdivisions` (`groupId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_journal_notes_tag_dueDateMillis` ON `journal_notes` (`tag`, `dueDateMillis`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_next_expenses_nextDueDateMillis` ON `next_expenses` (`nextDueDateMillis`)")

            // v17: import_batches table & indices for Intelligent Import History & Batch Rollback
            db.execSQL("CREATE TABLE IF NOT EXISTS `import_batches` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `batchUuid` TEXT NOT NULL, `fileName` TEXT NOT NULL, `fileFormat` TEXT NOT NULL, `fileSizeBytes` INTEGER NOT NULL, `fileSha256` TEXT NOT NULL, `importedAtMillis` INTEGER NOT NULL, `totalRowsRead` INTEGER NOT NULL, `importedCount` INTEGER NOT NULL, `expensesCount` INTEGER NOT NULL, `incomeCount` INTEGER NOT NULL, `transfersCount` INTEGER NOT NULL, `skippedCount` INTEGER NOT NULL, `duplicatesSkippedCount` INTEGER NOT NULL, `accountsCreatedCount` INTEGER NOT NULL, `categoriesCreatedCount` INTEGER NOT NULL, `subcategoriesCreatedCount` INTEGER NOT NULL, `status` TEXT NOT NULL, `notes` TEXT NOT NULL)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_import_batches_batchUuid` ON `import_batches` (`batchUuid`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_import_batches_fileSha256` ON `import_batches` (`fileSha256`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_import_batches_importedAtMillis` ON `import_batches` (`importedAtMillis`)")
        }

        private fun hasCascadeForeignKey(
            db: SupportSQLiteDatabase,
            tableName: String,
            parentTable: String,
            childColumn: String
        ): Boolean {
            return try {
                db.query("PRAGMA foreign_key_list(`$tableName`)").use { cursor ->
                    val tableIdx = cursor.getColumnIndex("table")
                    val fromIdx = cursor.getColumnIndex("from")
                    val onDeleteIdx = cursor.getColumnIndex("on_delete")
                    while (cursor.moveToNext()) {
                        val refTable = if (tableIdx != -1) cursor.getString(tableIdx) else ""
                        val fromCol = if (fromIdx != -1) cursor.getString(fromIdx) else ""
                        val onDelete = if (onDeleteIdx != -1) cursor.getString(onDeleteIdx) else ""
                        if (refTable.equals(parentTable, ignoreCase = true) &&
                            fromCol.equals(childColumn, ignoreCase = true) &&
                            onDelete.equals("CASCADE", ignoreCase = true)
                        ) {
                            return true
                        }
                    }
                }
                false
            } catch (_: Exception) {
                false
            }
        }

        private fun ensureCascadeForeignKeys(db: SupportSQLiteDatabase) {
            if (!hasCascadeForeignKey(db, "goal_subtasks", "goals", "goalId")) {
                db.execSQL("DELETE FROM `goal_subtasks` WHERE `goalId` NOT IN (SELECT `id` FROM `goals`)")
                db.execSQL("DROP TABLE IF EXISTS `goal_subtasks_v14_new`")
                db.execSQL("CREATE TABLE IF NOT EXISTS `goal_subtasks_v14_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `goalId` INTEGER NOT NULL, `title` TEXT NOT NULL, `isCompleted` INTEGER NOT NULL, `targetAmount` REAL NOT NULL, `createdAtMillis` INTEGER NOT NULL, FOREIGN KEY(`goalId`) REFERENCES `goals`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("INSERT INTO `goal_subtasks_v14_new` (`id`, `goalId`, `title`, `isCompleted`, `targetAmount`, `createdAtMillis`) SELECT `id`, `goalId`, COALESCE(`title`, ''), COALESCE(`isCompleted`, 0), COALESCE(`targetAmount`, 0.0), COALESCE(`createdAtMillis`, 0) FROM `goal_subtasks`")
                db.execSQL("DROP TABLE `goal_subtasks`")
                db.execSQL("ALTER TABLE `goal_subtasks_v14_new` RENAME TO `goal_subtasks`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_goal_subtasks_goalId` ON `goal_subtasks` (`goalId`)")
            }

            if (!hasCascadeForeignKey(db, "goal_trends", "goals", "goalId")) {
                db.execSQL("DELETE FROM `goal_trends` WHERE `goalId` NOT IN (SELECT `id` FROM `goals`)")
                db.execSQL("DROP TABLE IF EXISTS `goal_trends_v14_new`")
                db.execSQL("CREATE TABLE IF NOT EXISTS `goal_trends_v14_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `goalId` INTEGER NOT NULL, `amountChange` REAL NOT NULL, `resultingAmount` REAL NOT NULL, `note` TEXT NOT NULL, `timestampMillis` INTEGER NOT NULL, FOREIGN KEY(`goalId`) REFERENCES `goals`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("INSERT INTO `goal_trends_v14_new` (`id`, `goalId`, `amountChange`, `resultingAmount`, `note`, `timestampMillis`) SELECT `id`, `goalId`, COALESCE(`amountChange`, 0.0), COALESCE(`resultingAmount`, 0.0), COALESCE(`note`, ''), COALESCE(`timestampMillis`, 0) FROM `goal_trends`")
                db.execSQL("DROP TABLE `goal_trends`")
                db.execSQL("ALTER TABLE `goal_trends_v14_new` RENAME TO `goal_trends`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_goal_trends_goalId` ON `goal_trends` (`goalId`)")
            }

            if (!hasCascadeForeignKey(db, "allocation_subdivisions", "allocation_groups", "groupId")) {
                db.execSQL("DELETE FROM `allocation_subdivisions` WHERE `groupId` NOT IN (SELECT `id` FROM `allocation_groups`)")
                db.execSQL("DROP TABLE IF EXISTS `allocation_subdivisions_v14_new`")
                db.execSQL("CREATE TABLE IF NOT EXISTS `allocation_subdivisions_v14_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `groupId` INTEGER NOT NULL, `name` TEXT NOT NULL, `percentageOfGroup` REAL NOT NULL, `flatAmount` REAL NOT NULL, `notes` TEXT NOT NULL, FOREIGN KEY(`groupId`) REFERENCES `allocation_groups`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("INSERT INTO `allocation_subdivisions_v14_new` (`id`, `groupId`, `name`, `percentageOfGroup`, `flatAmount`, `notes`) SELECT `id`, `groupId`, COALESCE(`name`, ''), COALESCE(`percentageOfGroup`, 0.0), COALESCE(`flatAmount`, 0.0), COALESCE(`notes`, '') FROM `allocation_subdivisions`")
                db.execSQL("DROP TABLE `allocation_subdivisions`")
                db.execSQL("ALTER TABLE `allocation_subdivisions_v14_new` RENAME TO `allocation_subdivisions`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_allocation_subdivisions_groupId` ON `allocation_subdivisions` (`groupId`)")
            }
        }

        internal val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                ensureAllTablesExist(db)
            }
        }
        private val MIGRATION_15_17 = object : Migration(15, 17) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_14_17 = object : Migration(14, 17) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_13_17 = object : Migration(13, 17) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_12_17 = object : Migration(12, 17) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_1_17 = object : Migration(1, 17) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }

        internal val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                ensureAllTablesExist(db)
            }
        }
        private val MIGRATION_14_16 = object : Migration(14, 16) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_13_16 = object : Migration(13, 16) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_12_16 = object : Migration(12, 16) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_1_16 = object : Migration(1, 16) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }

        internal val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                ensureAllTablesExist(db)
            }
        }
        private val MIGRATION_13_15 = object : Migration(13, 15) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_12_15 = object : Migration(12, 15) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_1_15 = object : Migration(1, 15) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }

        internal val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                ensureAllTablesExist(db)
            }
        }
        private val MIGRATION_12_14 = object : Migration(12, 14) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_1_14 = object : Migration(1, 14) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }

        private val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_11_13 = object : Migration(11, 13) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_10_13 = object : Migration(10, 13) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_9_13 = object : Migration(9, 13) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_8_13 = object : Migration(8, 13) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_1_13 = object : Migration(1, 13) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_10_12 = object : Migration(10, 12) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_9_12 = object : Migration(9, 12) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_8_12 = object : Migration(8, 12) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_1_12 = object : Migration(1, 12) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_9_11 = object : Migration(9, 11) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_8_11 = object : Migration(8, 11) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_1_11 = object : Migration(1, 11) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_8_10 = object : Migration(8, 10) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_1_10 = object : Migration(1, 10) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_1_8 = object : Migration(1, 8) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_6_8 = object : Migration(6, 8) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_1_5 = object : Migration(1, 5) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_2_5 = object : Migration(2, 5) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_3_5 = object : Migration(3, 5) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_1_6 = object : Migration(1, 6) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_1_7 = object : Migration(1, 7) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_2_7 = object : Migration(2, 7) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_3_7 = object : Migration(3, 7) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_4_7 = object : Migration(4, 7) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }
        private val MIGRATION_5_7 = object : Migration(5, 7) {
            override fun migrate(db: SupportSQLiteDatabase) { ensureAllTablesExist(db) }
        }

        fun getDatabase(context: Context, scope: CoroutineScope? = null): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(context.applicationContext)
            }
        }

        private fun buildDatabase(appContext: Context): AppDatabase {
            val instance = Room.databaseBuilder(
                appContext,
                AppDatabase::class.java,
                "gen_stop_centre.db"
            )
                .addMigrations(
                    MIGRATION_1_2,
                    MIGRATION_2_3,
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                    MIGRATION_6_7,
                    MIGRATION_1_5,
                    MIGRATION_2_5,
                    MIGRATION_3_5,
                    MIGRATION_1_6,
                    MIGRATION_1_7,
                    MIGRATION_2_7,
                    MIGRATION_3_7,
                    MIGRATION_4_7,
                    MIGRATION_5_7,
                    MIGRATION_7_8,
                    MIGRATION_8_9,
                    MIGRATION_9_10,
                    MIGRATION_8_10,
                    MIGRATION_1_10,
                    MIGRATION_1_8,
                    MIGRATION_6_8,
                    MIGRATION_10_11,
                    MIGRATION_9_11,
                    MIGRATION_8_11,
                    MIGRATION_1_11,
                    MIGRATION_11_12,
                    MIGRATION_10_12,
                    MIGRATION_9_12,
                    MIGRATION_8_12,
                    MIGRATION_1_12,
                    MIGRATION_12_13,
                    MIGRATION_11_13,
                    MIGRATION_10_13,
                    MIGRATION_9_13,
                    MIGRATION_8_13,
                    MIGRATION_1_13,
                    MIGRATION_13_14,
                    MIGRATION_12_14,
                    MIGRATION_1_14,
                    MIGRATION_14_15,
                    MIGRATION_13_15,
                    MIGRATION_12_15,
                    MIGRATION_1_15,
                    MIGRATION_15_16,
                    MIGRATION_14_16,
                    MIGRATION_13_16,
                    MIGRATION_12_16,
                    MIGRATION_1_16,
                    MIGRATION_16_17,
                    MIGRATION_15_17,
                    MIGRATION_14_17,
                    MIGRATION_13_17,
                    MIGRATION_12_17,
                    MIGRATION_1_17
                )
                .addCallback(DatabaseCallback(appContext))
                .build()
            INSTANCE = instance
            return instance
        }

        private class DatabaseCallback(private val appContext: Context) : RoomDatabase.Callback() {
            private val metaPrefs = appContext.getSharedPreferences(DB_META_PREFS, Context.MODE_PRIVATE)

            override fun onCreate(db: SupportSQLiteDatabase) {
                super.onCreate(db)
                INSTANCE?.let { database ->
                    databaseScope.launch {
                        if (metaPrefs.getBoolean(KEY_INITIAL_SEED_COMPLETED, false)) return@launch
                        if (!seedInProgress.compareAndSet(false, true)) return@launch
                        try {
                            if (database.accountDao().getCount() == 0 && database.transactionDao().getTransactionCount() == 0) {
                                com.example.domain.starter.StarterSetupManager(appContext, database)
                                    .seedOnFreshInstallIfEmpty()
                            }
                            metaPrefs.edit().putBoolean(KEY_INITIAL_SEED_COMPLETED, true).apply()
                        } catch (e: Exception) {
                            e.printStackTrace()
                        } finally {
                            seedInProgress.set(false)
                        }
                    }
                }
            }

            override fun onOpen(db: SupportSQLiteDatabase) {
                super.onOpen(db)
                INSTANCE?.let { database ->
                    databaseScope.launch {
                        if (metaPrefs.getBoolean(KEY_INITIAL_SEED_COMPLETED, false)) return@launch
                        if (!seedInProgress.compareAndSet(false, true)) return@launch
                        try {
                            val existingAccounts = database.accountDao().getCount()
                            val existingTxs = database.transactionDao().getTransactionCount()
                            val existingGroups = database.allocationGroupDao().getCount()
                            if (existingAccounts == 0 && existingTxs == 0 && existingGroups == 0) {
                                com.example.domain.starter.StarterSetupManager(appContext, database)
                                    .seedOnFreshInstallIfEmpty()
                            } else if (existingGroups == 0) {
                                populateDefaultAllocationGroups(database)
                            }
                            metaPrefs.edit().putBoolean(KEY_INITIAL_SEED_COMPLETED, true).apply()
                        } catch (e: Exception) {
                            e.printStackTrace()
                        } finally {
                            seedInProgress.set(false)
                        }
                    }
                }
            }
        }

        private suspend fun populateInitialData(database: AppDatabase) = database.withTransaction {
            val now = System.currentTimeMillis()
            val dayMillis = 86_400_000L
            val monthKeyFmt = SimpleDateFormat("yyyy-MM", Locale.US)
            val dayFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val currentMonthKey = monthKeyFmt.format(Date(now))
            fun daysAgoStr(daysAgo: Int): String = dayFmt.format(Date(now - (daysAgo * dayMillis)))

            // 1. Insert Initial Accounts FIRST and capture real generated IDs for FK references
            val crdbAccountId = database.accountDao().insertAccount(
                AccountEntity(
                    name = "CRDB Main Checking",
                    type = "CHECKING",
                    group = "Banks",
                    currency = "TZS",
                    initialBalance = 3450000.0,
                    currentBalance = 3450000.0,
                    colorHex = "#1E3A8A"
                )
            )
            val nmbSavingsAccountId = database.accountDao().insertAccount(
                AccountEntity(
                    name = "NMB Savings Vault",
                    type = "SAVINGS",
                    group = "Savings",
                    currency = "TZS",
                    initialBalance = 12800000.0,
                    currentBalance = 12800000.0,
                    colorHex = "#047857"
                )
            )
            database.accountDao().insertAccount(
                AccountEntity(
                    name = "M-Pesa / Tigo Pesa Wallet",
                    type = "CASH",
                    group = "Mobile Money",
                    currency = "TZS",
                    initialBalance = 750000.0,
                    currentBalance = 750000.0,
                    colorHex = "#D97706"
                )
            )
            val dseInvestmentAccountId = database.accountDao().insertAccount(
                AccountEntity(
                    name = "DSE Index Investment Portfolio",
                    type = "INVESTMENT",
                    group = "Investments",
                    currency = "TZS",
                    initialBalance = 8500000.0,
                    currentBalance = 8500000.0,
                    colorHex = "#3B82F6"
                )
            )
            database.accountDao().insertAccount(
                AccountEntity(
                    name = "Physical Cash Wallet",
                    type = "CASH",
                    group = "Cash",
                    currency = "TZS",
                    initialBalance = 320000.0,
                    currentBalance = 320000.0,
                    colorHex = "#475569"
                )
            )

            // 2. Initial Transactions with Categories & Subcategories
            val transactions = listOf(
                TransactionEntity(
                    title = "Primary Salary Deposit",
                    amount = 4500.0,
                    currency = "USD",
                    type = "INCOME",
                    category = "Primary Salary",
                    subcategory = "Base Salary",
                    dateMillis = now - (2 * dayMillis),
                    notes = "Direct deposit from employer"
                ),
                TransactionEntity(
                    title = "Q3 Performance Bonus",
                    amount = 1200.0,
                    currency = "USD",
                    type = "INCOME",
                    category = "Bonuses",
                    subcategory = "Performance Incentive",
                    dateMillis = now - (4 * dayMillis),
                    notes = "Quarterly target bonus"
                ),
                TransactionEntity(
                    title = "Freelance Consulting Project",
                    amount = 850.0,
                    currency = "USD",
                    type = "INCOME",
                    category = "Side Hustle",
                    subcategory = "Freelance Work",
                    dateMillis = now - (7 * dayMillis),
                    notes = "Client milestone payment"
                ),
                TransactionEntity(
                    title = "Apartment Rent & Housing",
                    amount = 1450.0,
                    currency = "USD",
                    type = "EXPENSE",
                    category = "Home Utilities",
                    subcategory = "Rent & Housing",
                    dateMillis = now - (1 * dayMillis),
                    notes = "Monthly lease payment"
                ),
                TransactionEntity(
                    title = "Whole Foods Organic Market",
                    amount = 135.50,
                    currency = "USD",
                    type = "EXPENSE",
                    category = "Food & Beverages",
                    subcategory = "Groceries",
                    dateMillis = now - (3 * dayMillis),
                    notes = "Weekly grocery staples"
                ),
                TransactionEntity(
                    title = "Blue Bottle Specialty Coffee",
                    amount = 18.75,
                    currency = "USD",
                    type = "EXPENSE",
                    category = "Food & Beverages",
                    subcategory = "Coffee & Snacks",
                    dateMillis = now - (5 * dayMillis),
                    notes = "Auto-parsed receipt text",
                    isAutoParsed = true
                ),
                TransactionEntity(
                    title = "Electricity & High-speed Wifi",
                    amount = 110.0,
                    currency = "USD",
                    type = "EXPENSE",
                    category = "Home Utilities",
                    subcategory = "Electricity & Gas",
                    dateMillis = now - (6 * dayMillis),
                    notes = "Power and internet bill"
                ),
                TransactionEntity(
                    title = "Equinox Gym & Personal Care",
                    amount = 85.0,
                    currency = "USD",
                    type = "EXPENSE",
                    category = "Personal Care",
                    subcategory = "Health & Fitness",
                    dateMillis = now - (8 * dayMillis),
                    notes = "Wellness & training membership"
                ),
                TransactionEntity(
                    title = "Metro Transit Pass & Uber",
                    amount = 64.20,
                    currency = "USD",
                    type = "EXPENSE",
                    category = "Transportation",
                    subcategory = "Public Transit",
                    dateMillis = now - (2 * dayMillis),
                    notes = "Commuting trips"
                ),
                TransactionEntity(
                    title = "Index Fund S&P500 Auto-DCA",
                    amount = 500.0,
                    currency = "USD",
                    type = "INVESTMENT",
                    category = "Investments",
                    subcategory = "Index Funds & ETFs",
                    dateMillis = now - (5 * dayMillis),
                    notes = "Automated dollar-cost averaging"
                ),
                TransactionEntity(
                    title = "Emergency Vault Savings Transfer",
                    amount = 350.0,
                    currency = "USD",
                    type = "SAVINGS_TRANSFER",
                    category = "Goals & Milestones",
                    subcategory = "Emergency Reserve",
                    dateMillis = now - (9 * dayMillis),
                    notes = "Compounding safety vault"
                )
            )
            database.transactionDao().insertTransactions(transactions)

            // 3. Initial Budgets (relative to current month)
            val budgets = listOf(
                BudgetEntity(
                    category = "Food & Beverages",
                    subcategory = "",
                    monthlyLimit = 600.0,
                    monthYearKey = currentMonthKey,
                    alertThresholdPercent = 80
                ),
                BudgetEntity(
                    category = "Home Utilities",
                    subcategory = "",
                    monthlyLimit = 1500.0,
                    monthYearKey = currentMonthKey,
                    alertThresholdPercent = 90
                ),
                BudgetEntity(
                    category = "Transportation",
                    subcategory = "",
                    monthlyLimit = 250.0,
                    monthYearKey = currentMonthKey,
                    alertThresholdPercent = 75
                ),
                BudgetEntity(
                    category = "Personal Care",
                    subcategory = "",
                    monthlyLimit = 200.0,
                    monthYearKey = currentMonthKey,
                    alertThresholdPercent = 80
                ),
                BudgetEntity(
                    category = "Entertainment & Leisure",
                    subcategory = "",
                    monthlyLimit = 300.0,
                    monthYearKey = currentMonthKey,
                    alertThresholdPercent = 80
                )
            )
            budgets.forEach { database.budgetDao().insertBudget(it) }

            // 4. Initial Goals & Financial Plans (using real generated account & goal IDs)
            val emergencyGoalId = database.goalDao().insertGoal(
                GoalEntity(
                    title = "6-Month Emergency Safety Fund",
                    targetAmount = 15000.0,
                    currentAmount = 9800.0,
                    targetDateMillis = now + (180 * dayMillis),
                    type = "SAVINGS",
                    period = "YEARLY",
                    notes = "High yield savings vault with liquid access",
                    createdAtMillis = now - (45 * dayMillis),
                    linkedAccountId = nmbSavingsAccountId
                )
            )
            val portfolioGoalId = database.goalDao().insertGoal(
                GoalEntity(
                    title = "Dividend & Growth Stock Portfolio",
                    targetAmount = 25000.0,
                    currentAmount = 14200.0,
                    targetDateMillis = now + (365 * dayMillis),
                    type = "INVESTMENT",
                    period = "LONG_TERM",
                    notes = "Monthly DCA compounding strategy",
                    createdAtMillis = now - (60 * dayMillis),
                    linkedAccountId = dseInvestmentAccountId
                )
            )
            val certGoalId = database.goalDao().insertGoal(
                GoalEntity(
                    title = "Annual Professional Certification & Travel",
                    targetAmount = 3000.0,
                    currentAmount = 1950.0,
                    targetDateMillis = now + (90 * dayMillis),
                    type = "LIFE_GOAL",
                    period = "MONTHLY",
                    notes = "Advance tech career & reset retreat",
                    createdAtMillis = now - (20 * dayMillis),
                    linkedAccountId = crdbAccountId
                )
            )

            // Sub-tasks for goals (linked via real inserted goal IDs)
            val subtasks = listOf(
                GoalSubTaskEntity(goalId = emergencyGoalId, title = "Set up auto-sweep 50,000 every Friday", isCompleted = true, targetAmount = 50000.0, createdAtMillis = now - 40 * dayMillis),
                GoalSubTaskEntity(goalId = emergencyGoalId, title = "Reach 10,000 TZS buffer milestone", isCompleted = false, targetAmount = 10000.0, createdAtMillis = now - 30 * dayMillis),
                GoalSubTaskEntity(goalId = emergencyGoalId, title = "Review high-yield savings interest compounding", isCompleted = false, targetAmount = 0.0, createdAtMillis = now - 15 * dayMillis),
                GoalSubTaskEntity(goalId = portfolioGoalId, title = "Research top dividend growth stocks", isCompleted = true, targetAmount = 0.0, createdAtMillis = now - 55 * dayMillis),
                GoalSubTaskEntity(goalId = portfolioGoalId, title = "Automate 1st of month index buy order", isCompleted = true, targetAmount = 200000.0, createdAtMillis = now - 45 * dayMillis),
                GoalSubTaskEntity(goalId = portfolioGoalId, title = "Quarterly portfolio rebalancing check", isCompleted = false, targetAmount = 0.0, createdAtMillis = now - 20 * dayMillis),
                GoalSubTaskEntity(goalId = certGoalId, title = "Complete Module 1 & 2 preparation tests", isCompleted = true, targetAmount = 0.0, createdAtMillis = now - 18 * dayMillis),
                GoalSubTaskEntity(goalId = certGoalId, title = "Purchase official exam certification voucher", isCompleted = false, targetAmount = 1200.0, createdAtMillis = now - 10 * dayMillis)
            )
            subtasks.forEach { database.goalSubTaskDao().insertSubTask(it) }

            // Trend logs for goals (linked via real inserted goal IDs)
            val initialTrends = listOf(
                GoalTrendEntity(goalId = emergencyGoalId, amountChange = 5000.0, resultingAmount = 5000.0, note = "Goal established & initial reserve fund", timestampMillis = now - 45 * dayMillis),
                GoalTrendEntity(goalId = emergencyGoalId, amountChange = 3000.0, resultingAmount = 8000.0, note = "Monthly savings deposit", timestampMillis = now - 25 * dayMillis),
                GoalTrendEntity(goalId = emergencyGoalId, amountChange = 1800.0, resultingAmount = 9800.0, note = "Linked NMB Savings Vault deposit", timestampMillis = now - 5 * dayMillis),
                GoalTrendEntity(goalId = portfolioGoalId, amountChange = 10000.0, resultingAmount = 10000.0, note = "Initial DCA investment tranche", timestampMillis = now - 60 * dayMillis),
                GoalTrendEntity(goalId = portfolioGoalId, amountChange = 4200.0, resultingAmount = 14200.0, note = "Dividend reinvestment & monthly deposit", timestampMillis = now - 15 * dayMillis),
                GoalTrendEntity(goalId = certGoalId, amountChange = 1000.0, resultingAmount = 1000.0, note = "Goal established & initial deposit", timestampMillis = now - 20 * dayMillis),
                GoalTrendEntity(goalId = certGoalId, amountChange = 950.0, resultingAmount = 1950.0, note = "Course study deposit", timestampMillis = now - 7 * dayMillis)
            )
            initialTrends.forEach { database.goalTrendDao().insertTrend(it) }

            // 5. Initial Habits (relative to now)
            val habits = listOf(
                HabitEntity(
                    title = "Bible Study",
                    category = "SPIRITUAL",
                    targetDaysPerWeek = 7,
                    currentStreak = 0,
                    bestStreak = 5,
                    historyDates = listOf(25, 24, 23, 22, 21, 20, 19, 18, 17, 16, 11, 10, 8, 1).joinToString(",") { daysAgoStr(it) },
                    lastCompletedDate = daysAgoStr(1),
                    description = "Daily scripture reading, devotional contemplation, chapter verse analysis, and mindful prayer for purposeful living and spiritual strength.",
                    colorHex = "#1E78FF",
                    timeOfDay = "ANYTIME",
                    frequency = "EVERYDAY",
                    repsLabel = "2 REPS"
                ),
                HabitEntity(
                    title = "Zero Unplanned Spending Day",
                    category = "FINANCIAL",
                    targetDaysPerWeek = 4,
                    currentStreak = 3,
                    bestStreak = 9,
                    historyDates = listOf(6, 5, 4).joinToString(",") { daysAgoStr(it) },
                    lastCompletedDate = daysAgoStr(4),
                    description = "Stay within budget with no impulse micro-purchases or non-essential discretionary card swipes.",
                    colorHex = "#E53935",
                    timeOfDay = "ALL DAY",
                    frequency = "WEEKDAYS",
                    repsLabel = "1 GOAL"
                ),
                HabitEntity(
                    title = "Log All Transactions Daily",
                    category = "FINANCIAL",
                    targetDaysPerWeek = 7,
                    currentStreak = 12,
                    bestStreak = 24,
                    historyDates = listOf(8, 7, 6, 5, 4, 0).joinToString(",") { daysAgoStr(it) },
                    lastCompletedDate = daysAgoStr(0),
                    description = "Ensure every cash outlay, bank transfer, and mobile wallet expense is recorded with notes and proper categories.",
                    colorHex = "#10B981",
                    timeOfDay = "EVENING",
                    frequency = "EVERYDAY",
                    repsLabel = "1 ENTRY"
                ),
                HabitEntity(
                    title = "Home-Prepared Nutrient Meals",
                    category = "LIFESTYLE",
                    targetDaysPerWeek = 5,
                    currentStreak = 5,
                    bestStreak = 14,
                    historyDates = listOf(7, 6, 5, 4, 1).joinToString(",") { daysAgoStr(it) },
                    lastCompletedDate = daysAgoStr(1),
                    description = "Cook balanced wholesome meals at home rather than ordering food delivery, preserving culinary health and wealth.",
                    colorHex = "#F59E0B",
                    timeOfDay = "AFTERNOON",
                    frequency = "5x A WEEK",
                    repsLabel = "2 MEALS"
                ),
                HabitEntity(
                    title = "30-Min Focused Deep Work",
                    category = "PRODUCTIVITY",
                    targetDaysPerWeek = 6,
                    currentStreak = 7,
                    bestStreak = 18,
                    historyDates = listOf(9, 8, 7, 6, 5, 0).joinToString(",") { daysAgoStr(it) },
                    lastCompletedDate = daysAgoStr(0),
                    description = "Uninterrupted strategic work block free from social media and smartphone distractions.",
                    colorHex = "#8B5CF6",
                    timeOfDay = "MORNING",
                    frequency = "WEEKDAYS",
                    repsLabel = "30 MINS"
                )
            )
            habits.forEach { database.habitDao().insertHabit(it) }

            // 6. Initial Notes, Bookmarks & Reminders
            val notes = listOf(
                JournalNoteEntity(
                    title = "Electric & Internet Fiber Bill",
                    content = "Autopay scheduled on 28th. Verify kilowatt consumption drop.",
                    tag = "REMINDER",
                    dueDateMillis = now + (5 * dayMillis),
                    reminderAmount = 94.50,
                    isCompleted = false
                ),
                JournalNoteEntity(
                    title = "Quarterly Tax Estimation & Savings Reserve",
                    content = "Set aside 25% of all side freelance income immediately into reserve.",
                    tag = "RULE",
                    dueDateMillis = null,
                    reminderAmount = null,
                    isCompleted = false
                ),
                JournalNoteEntity(
                    title = "Warren Buffett's Rule #1: Never Lose Capital",
                    content = "Rule #1: Never lose money. Rule #2: Never forget rule #1. Invest in what you understand.",
                    tag = "BOOKMARK",
                    dueDateMillis = null,
                    reminderAmount = null,
                    isCompleted = false
                ),
                JournalNoteEntity(
                    title = "Mid-Month Budget Reflection",
                    content = "Food spending was slightly higher due to team dinner, but transportation came in 30% below budget.",
                    tag = "NOTE",
                    dueDateMillis = null,
                    reminderAmount = null,
                    isCompleted = false
                )
            )
            notes.forEach { database.journalNoteDao().insertNote(it) }

            // 7. Initial User Feedback
            val feedback = UserFeedbackEntity(
                feedbackType = "SATISFACTION",
                rating = 5,
                message = "The automatic text parsing and budget distribution feature saves so much time!"
            )
            database.userFeedbackDao().insertFeedback(feedback)

            // 8. Initial Allocation Framework Buckets
            val buckets = listOf(
                AllocationBucketEntity(
                    name = "Living Needs & Essentials",
                    mode = "PERCENTAGE",
                    value = 50.0,
                    notes = "Rent, groceries, utilities, transit"
                ),
                AllocationBucketEntity(
                    name = "Personal & Lifestyle Wants",
                    mode = "PERCENTAGE",
                    value = 30.0,
                    notes = "Dining, leisure, apparel, self-care"
                ),
                AllocationBucketEntity(
                    name = "Wealth & Savings Acceleration",
                    mode = "PERCENTAGE",
                    value = 20.0,
                    notes = "Investments, emergency vault, goals"
                )
            )
            database.allocationBucketDao().insertBuckets(buckets)

            // 8b. Initial Allocation Groups & Subdivisions
            populateDefaultAllocationGroups(database)

            // 9. Initial Transfer Rate Guides
            val guides = listOf(
                TransferRateGuideEntity(
                    title = "Inter-Bank ACH & Domestic Wire Schedule",
                    rawContent = "Standard ACH Transfer: FREE ($0.00)\nSame-Day ACH: $1.00 flat\nDomestic Fedwire Transfer: $15.00 flat fee\nOvernight Settlement: $10.00 flat fee",
                    aiSummary = "Standard ACH is fee-free. Domestic wires require a \$15 flat settlement fee.",
                    defaultFee = 15.0,
                    percentageRate = 0.0
                ),
                TransferRateGuideEntity(
                    title = "International SWIFT & Cross-Border Forex",
                    rawContent = "International Outgoing SWIFT: $25.00 flat fee\nForeign Currency Conversion Markup: 1.50% of transferred principal\nIntermediary Correspondent Bank Fee: $10.00 - $20.00",
                    aiSummary = "Cross-border transfers incur \$25 base fee + 1.5% currency exchange spread.",
                    defaultFee = 25.0,
                    percentageRate = 1.5
                ),
                TransferRateGuideEntity(
                    title = "Crypto Network Gas & Stablecoins Guide",
                    rawContent = "Ethereum ERC-20 Network Gas: $3.50 base\nPolygon / Arbitrum L2 Settlement: $0.10 flat\nOn-Ramp / Off-Ramp Service Fee: 0.50% of volume",
                    aiSummary = "L2 transfers are negligible (\$0.10), while mainnet transfers estimate at \$3.50.",
                    defaultFee = 3.50,
                    percentageRate = 0.5
                )
            )
            guides.forEach { database.transferRateGuideDao().insertGuide(it) }

            // 10. Initial Next Expenses (Upcoming Expenses — relative to now)
            val internetDue = now + (5 * dayMillis)
            val rentDue = now + (7 * dayMillis)
            val waterDue = now + (2 * dayMillis)
            val lastInternetPay = now - (25 * dayMillis)
            val lastRentPay = now - (23 * dayMillis)
            val lastWaterPay = now - (28 * dayMillis)

            val initialNextExpenses = listOf(
                NextExpenseEntity(
                    title = "Internet Payment",
                    amount = 50000.0,
                    currency = "TZS",
                    category = "Home Utilities",
                    subcategory = "Internet & Mobile",
                    recurrenceType = "MONTHLY",
                    customIntervalDays = 30,
                    nextDueDateMillis = internetDue,
                    lastPaymentDateMillis = lastInternetPay,
                    lastPaymentAmount = 50000.0,
                    isAddedToReminders = false,
                    notes = "High-speed fiber optical package autopay due monthly",
                    isPaid = false
                ),
                NextExpenseEntity(
                    title = "Rent",
                    amount = 800000.0,
                    currency = "TZS",
                    category = "Home Utilities",
                    subcategory = "Rent & Housing",
                    recurrenceType = "MONTHLY",
                    customIntervalDays = 30,
                    nextDueDateMillis = rentDue,
                    lastPaymentDateMillis = lastRentPay,
                    lastPaymentAmount = 800000.0,
                    isAddedToReminders = false,
                    notes = "Apartment monthly lease payable directly via CRDB Bank",
                    isPaid = false
                ),
                NextExpenseEntity(
                    title = "Water Bill",
                    amount = 15000.0,
                    currency = "TZS",
                    category = "Home Utilities",
                    subcategory = "Water & Trash",
                    recurrenceType = "MONTHLY",
                    customIntervalDays = 30,
                    nextDueDateMillis = waterDue,
                    lastPaymentDateMillis = lastWaterPay,
                    lastPaymentAmount = 15000.0,
                    isAddedToReminders = false,
                    notes = "DAWASA municipal water meter billing invoice",
                    isPaid = false
                )
            )
            initialNextExpenses.forEach { database.nextExpenseDao().insertNextExpense(it) }
        }

        private suspend fun populateDefaultAllocationGroups(database: AppDatabase) {
            val groupNeedsId = database.allocationGroupDao().insertGroup(
                AllocationGroupEntity(
                    name = "Living Needs & Essentials",
                    targetPercentage = 50.0,
                    colorHex = "#047857",
                    notes = "Fixed essentials, housing, nutrition & transit"
                )
            )
            val groupWantsId = database.allocationGroupDao().insertGroup(
                AllocationGroupEntity(
                    name = "Personal & Lifestyle Wants",
                    targetPercentage = 30.0,
                    colorHex = "#1E3A8A",
                    notes = "Discretionary lifestyle, dining & recreation"
                )
            )

            val subdivisions = listOf(
                // Needs subdivisions
                AllocationSubdivisionEntity(
                    groupId = groupNeedsId,
                    name = "Rent & Housing",
                    percentageOfGroup = 50.0, // 25% of total income
                    notes = "Primary residence lease & insurance"
                ),
                AllocationSubdivisionEntity(
                    groupId = groupNeedsId,
                    name = "Groceries & Supermarket",
                    percentageOfGroup = 30.0, // 15% of total income
                    notes = "Weekly fresh food & household essentials"
                ),
                AllocationSubdivisionEntity(
                    groupId = groupNeedsId,
                    name = "Utilities, Transit & Healthcare",
                    percentageOfGroup = 20.0, // 10% of total income
                    notes = "Electricity, internet, fuel & medicine"
                ),
                // Wants subdivisions
                AllocationSubdivisionEntity(
                    groupId = groupWantsId,
                    name = "Dining Out & Coffee",
                    percentageOfGroup = 40.0, // 12% of total income
                    notes = "Social dining, specialty cafes & treats"
                ),
                AllocationSubdivisionEntity(
                    groupId = groupWantsId,
                    name = "Entertainment & Subscriptions",
                    percentageOfGroup = 30.0, // 9% of total income
                    notes = "Cinema, streaming platforms & events"
                ),
                AllocationSubdivisionEntity(
                    groupId = groupWantsId,
                    name = "Shopping & Personal Care",
                    percentageOfGroup = 30.0, // 9% of total income
                    notes = "Wardrobe, grooming & wellness"
                )
            )
            database.allocationSubdivisionDao().insertSubdivisions(subdivisions)
        }
    }
}
