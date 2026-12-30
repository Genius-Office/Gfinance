package com.example.data.local

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions ORDER BY dateMillis DESC")
    fun getAllTransactions(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE dateMillis >= :startMillis AND dateMillis <= :endMillis ORDER BY dateMillis DESC")
    fun getTransactionsBetween(startMillis: Long, endMillis: Long): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE id = :id LIMIT 1")
    suspend fun getTransactionById(id: Long): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE sourceId = :sourceId LIMIT 1")
    suspend fun getTransactionBySourceId(sourceId: String): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE groupId = :groupId ORDER BY id ASC")
    suspend fun getTransactionsByGroupId(groupId: String): List<TransactionEntity>

    @Query("DELETE FROM transactions WHERE groupId = :groupId")
    suspend fun deleteTransactionsByGroupId(groupId: String)

    @Query("SELECT * FROM transactions WHERE importBatchId = :batchId ORDER BY id ASC")
    suspend fun getTransactionsByImportBatchId(batchId: String): List<TransactionEntity>

    @Query("DELETE FROM transactions WHERE importBatchId = :batchId")
    suspend fun deleteTransactionsByImportBatchId(batchId: String)

    @Query("SELECT COUNT(*) FROM transactions WHERE receiptPath = :receiptPath")
    suspend fun countTransactionsWithReceipt(receiptPath: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransaction(transaction: TransactionEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransactions(transactions: List<TransactionEntity>)

    @Update
    suspend fun updateTransaction(transaction: TransactionEntity)

    @Delete
    suspend fun deleteTransaction(transaction: TransactionEntity)

    @Query("SELECT * FROM transactions")
    suspend fun getAllTransactionsList(): List<TransactionEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM transactions WHERE dateMillis >= :startMillis)")
    suspend fun hasTransactionSince(startMillis: Long): Boolean

    @Query("SELECT * FROM transactions WHERE dateMillis >= :sinceMillis ORDER BY dateMillis DESC")
    suspend fun getTransactionsSince(sinceMillis: Long): List<TransactionEntity>

    @Query("SELECT * FROM transactions ORDER BY dateMillis DESC LIMIT :limit OFFSET :offset")
    suspend fun getTransactionsPaged(limit: Int, offset: Int): List<TransactionEntity>

    @Query("SELECT COUNT(*) FROM transactions")
    suspend fun getTransactionCount(): Int

    @Query("SELECT SUM(amount) FROM transactions WHERE type = :type AND dateMillis >= :startMillis AND dateMillis <= :endMillis")
    suspend fun sumAmountByTypeBetween(type: String, startMillis: Long, endMillis: Long): Double?

    @Query("DELETE FROM transactions")
    suspend fun clearAll()
}

@Dao
interface BudgetDao {
    @Query("SELECT * FROM budgets WHERE monthYearKey = :monthYearKey")
    fun getBudgetsForMonth(monthYearKey: String): Flow<List<BudgetEntity>>

    @Query("SELECT * FROM budgets")
    fun getAllBudgets(): Flow<List<BudgetEntity>>

    @Query("SELECT * FROM budgets")
    suspend fun getAllBudgetsList(): List<BudgetEntity>

    @Query("DELETE FROM budgets")
    suspend fun clearAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBudget(budget: BudgetEntity): Long

    @Update
    suspend fun updateBudget(budget: BudgetEntity)

    @Delete
    suspend fun deleteBudget(budget: BudgetEntity)
}

@Dao
interface GoalDao {
    @Query("SELECT * FROM goals ORDER BY isAchieved ASC, targetDateMillis ASC")
    fun getAllGoals(): Flow<List<GoalEntity>>

    @Query("SELECT * FROM goals ORDER BY id ASC")
    suspend fun getAllGoalsList(): List<GoalEntity>

    @Query("DELETE FROM goals WHERE type IN (:types)")
    suspend fun deleteGoalsByTypes(types: List<String>)

    @Query("DELETE FROM goals WHERE type NOT IN (:types)")
    suspend fun deleteGoalsNotInTypes(types: List<String>)

    @Query("UPDATE goals SET linkedAccountId = NULL WHERE linkedAccountId IN (:accountIds)")
    suspend fun clearLinkedAccountIds(accountIds: List<Long>)

    @Query("UPDATE goals SET currentAmount = 0.0, isAchieved = 0")
    suspend fun resetAllGoalProgress()

    @Query("DELETE FROM goals")
    suspend fun clearAll()

    @Query("SELECT * FROM goals WHERE id = :id")
    suspend fun getGoalById(id: Long): GoalEntity?

    @Query("SELECT * FROM goals WHERE linkedAccountId = :accountId")
    suspend fun getGoalsByAccountId(accountId: Long): List<GoalEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGoal(goal: GoalEntity): Long

    @Update
    suspend fun updateGoal(goal: GoalEntity)

    @Delete
    suspend fun deleteGoal(goal: GoalEntity)
}

@Dao
interface GoalSubTaskDao {
    @Query("SELECT * FROM goal_subtasks WHERE goalId = :goalId ORDER BY isCompleted ASC, createdAtMillis ASC")
    fun getSubTasksForGoal(goalId: Long): Flow<List<GoalSubTaskEntity>>

    @Query("SELECT * FROM goal_subtasks ORDER BY id ASC")
    suspend fun getAllSubTasksList(): List<GoalSubTaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSubTask(subTask: GoalSubTaskEntity): Long

    @Update
    suspend fun updateSubTask(subTask: GoalSubTaskEntity)

    @Delete
    suspend fun deleteSubTask(subTask: GoalSubTaskEntity)

    @Query("DELETE FROM goal_subtasks WHERE goalId = :goalId")
    suspend fun deleteSubTasksForGoal(goalId: Long)

    @Query("DELETE FROM goal_subtasks")
    suspend fun clearAll()
}

@Dao
interface GoalTrendDao {
    @Query("SELECT * FROM goal_trends WHERE goalId = :goalId ORDER BY timestampMillis ASC")
    fun getTrendsForGoal(goalId: Long): Flow<List<GoalTrendEntity>>

    @Query("SELECT * FROM goal_trends ORDER BY id ASC")
    suspend fun getAllTrendsList(): List<GoalTrendEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrend(trend: GoalTrendEntity): Long

    @Delete
    suspend fun deleteTrend(trend: GoalTrendEntity)

    @Query("DELETE FROM goal_trends WHERE goalId = :goalId")
    suspend fun deleteTrendsForGoal(goalId: Long)

    @Query("DELETE FROM goal_trends")
    suspend fun clearAll()
}

@Dao
interface HabitDao {
    @Query("SELECT * FROM habits ORDER BY currentStreak DESC, id ASC")
    fun getAllHabits(): Flow<List<HabitEntity>>

    @Query("SELECT * FROM habits ORDER BY id ASC")
    suspend fun getAllHabitsList(): List<HabitEntity>

    @Query("DELETE FROM habits")
    suspend fun clearAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHabit(habit: HabitEntity): Long

    @Update
    suspend fun updateHabit(habit: HabitEntity)

    @Delete
    suspend fun deleteHabit(habit: HabitEntity)
}

@Dao
interface JournalNoteDao {
    @Query("SELECT * FROM journal_notes ORDER BY timestampMillis DESC")
    fun getAllNotes(): Flow<List<JournalNoteEntity>>

    @Query("SELECT * FROM journal_notes ORDER BY id ASC")
    suspend fun getAllNotesList(): List<JournalNoteEntity>

    @Query("UPDATE journal_notes SET linkedGoalId = NULL WHERE linkedGoalId IN (:goalIds)")
    suspend fun clearLinkedGoalIds(goalIds: List<Long>)

    @Query("UPDATE journal_notes SET linkedGoalId = NULL")
    suspend fun clearAllLinkedGoalIds()

    @Query("DELETE FROM journal_notes")
    suspend fun clearAll()

    @Query("SELECT * FROM journal_notes WHERE tag = 'REMINDER' AND isCompleted = 0 ORDER BY dueDateMillis ASC")
    fun getPendingReminders(): Flow<List<JournalNoteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNote(note: JournalNoteEntity): Long

    @Update
    suspend fun updateNote(note: JournalNoteEntity)

    @Delete
    suspend fun deleteNote(note: JournalNoteEntity)
}

@Dao
interface NextExpenseDao {
    @Query("SELECT * FROM next_expenses ORDER BY nextDueDateMillis ASC")
    fun getAllNextExpenses(): Flow<List<NextExpenseEntity>>

    @Query("SELECT * FROM next_expenses ORDER BY id ASC")
    suspend fun getAllNextExpensesList(): List<NextExpenseEntity>

    @Query("DELETE FROM next_expenses")
    suspend fun clearAll()

    @Query("SELECT * FROM next_expenses WHERE id = :id LIMIT 1")
    suspend fun getNextExpenseById(id: Long): NextExpenseEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNextExpense(expense: NextExpenseEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNextExpenses(expenses: List<NextExpenseEntity>)

    @Update
    suspend fun updateNextExpense(expense: NextExpenseEntity)

    @Delete
    suspend fun deleteNextExpense(expense: NextExpenseEntity)

    @Query("DELETE FROM next_expenses WHERE id = :id")
    suspend fun deleteNextExpenseById(id: Long)
}

@Dao
interface UserFeedbackDao {
    @Query("SELECT * FROM user_feedback ORDER BY timestampMillis DESC")
    fun getAllFeedback(): Flow<List<UserFeedbackEntity>>

    @Query("SELECT * FROM user_feedback ORDER BY id ASC")
    suspend fun getAllFeedbackList(): List<UserFeedbackEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFeedback(feedback: UserFeedbackEntity): Long

    @Query("DELETE FROM user_feedback")
    suspend fun clearAll()
}

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts ORDER BY id ASC")
    fun getAllAccounts(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts ORDER BY id ASC")
    suspend fun getAllAccountsList(): List<AccountEntity>

    @Query("SELECT * FROM accounts WHERE id = :id LIMIT 1")
    suspend fun getAccountById(id: Long): AccountEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAccount(account: AccountEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAccounts(accounts: List<AccountEntity>)

    @Update
    suspend fun updateAccount(account: AccountEntity)

    @Delete
    suspend fun deleteAccount(account: AccountEntity)

    @Query("UPDATE accounts SET currentBalance = :newBalance WHERE id = :id")
    suspend fun updateBalance(id: Long, newBalance: Double)

    @Query("UPDATE accounts SET isHidden = :hidden WHERE id = :id")
    suspend fun updateAccountHidden(id: Long, hidden: Boolean)

    @Query("UPDATE accounts SET isExcludedFromWealth = :excluded WHERE id = :id")
    suspend fun updateAccountExcludedFromWealth(id: Long, excluded: Boolean)

    @Query("SELECT COUNT(*) FROM accounts")
    suspend fun getCount(): Int

    @Query("UPDATE accounts SET currentBalance = initialBalance")
    suspend fun resetAllBalancesToInitial()

    @Query("UPDATE accounts SET phoneNumbersCsv = '', accountNumbersCsv = '', smsSenderIdsCsv = ''")
    suspend fun clearSmsMappings()

    @Query("DELETE FROM accounts")
    suspend fun clearAll()
}

@Dao
interface CustomCategoryDao {
    @Query("SELECT * FROM custom_categories ORDER BY type ASC, name ASC")
    fun getAllCategories(): Flow<List<CustomCategoryEntity>>

    @Query("SELECT * FROM custom_categories")
    suspend fun getAllCategoriesList(): List<CustomCategoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategory(category: CustomCategoryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategories(categories: List<CustomCategoryEntity>)

    @Update
    suspend fun updateCategory(category: CustomCategoryEntity)

    @Delete
    suspend fun deleteCategory(category: CustomCategoryEntity)

    @Query("DELETE FROM custom_categories")
    suspend fun clearAll()
}

@Dao
interface AllocationBucketDao {
    @Query("SELECT * FROM allocation_buckets ORDER BY id ASC")
    fun getAllBuckets(): Flow<List<AllocationBucketEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBucket(bucket: AllocationBucketEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBuckets(buckets: List<AllocationBucketEntity>)

    @Update
    suspend fun updateBucket(bucket: AllocationBucketEntity)

    @Delete
    suspend fun deleteBucket(bucket: AllocationBucketEntity)

    @Query("DELETE FROM allocation_buckets")
    suspend fun clearAll()
}

@Dao
interface TransferRateGuideDao {
    @Query("SELECT * FROM transfer_rate_guides ORDER BY id DESC")
    fun getAllGuides(): Flow<List<TransferRateGuideEntity>>

    @Query("SELECT * FROM transfer_rate_guides ORDER BY id ASC")
    suspend fun getAllGuidesList(): List<TransferRateGuideEntity>

    @Query("DELETE FROM transfer_rate_guides")
    suspend fun clearAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGuide(guide: TransferRateGuideEntity): Long

    @Update
    suspend fun updateGuide(guide: TransferRateGuideEntity)

    @Delete
    suspend fun deleteGuide(guide: TransferRateGuideEntity)
}

@Dao
interface AllocationGroupDao {
    @Query("SELECT * FROM allocation_groups ORDER BY id ASC")
    fun getAllGroups(): Flow<List<AllocationGroupEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGroup(group: AllocationGroupEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGroups(groups: List<AllocationGroupEntity>)

    @Update
    suspend fun updateGroup(group: AllocationGroupEntity)

    @Delete
    suspend fun deleteGroup(group: AllocationGroupEntity)

    @Query("SELECT COUNT(*) FROM allocation_groups")
    suspend fun getCount(): Int

    @Query("DELETE FROM allocation_groups WHERE id = :id")
    suspend fun deleteGroupById(id: Long)

    @Query("DELETE FROM allocation_groups")
    suspend fun deleteAllGroups()
}

@Dao
interface AllocationSubdivisionDao {
    @Query("SELECT * FROM allocation_subdivisions ORDER BY id ASC")
    fun getAllSubdivisions(): Flow<List<AllocationSubdivisionEntity>>

    @Query("SELECT * FROM allocation_subdivisions WHERE groupId = :groupId ORDER BY id ASC")
    fun getSubdivisionsForGroup(groupId: Long): Flow<List<AllocationSubdivisionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSubdivision(subdivision: AllocationSubdivisionEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSubdivisions(subdivisions: List<AllocationSubdivisionEntity>)

    @Update
    suspend fun updateSubdivision(subdivision: AllocationSubdivisionEntity)

    @Delete
    suspend fun deleteSubdivision(subdivision: AllocationSubdivisionEntity)

    @Query("DELETE FROM allocation_subdivisions WHERE groupId = :groupId")
    suspend fun deleteSubdivisionsByGroupId(groupId: Long)

    @Query("DELETE FROM allocation_subdivisions")
    suspend fun deleteAllSubdivisions()
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY type ASC, parentId ASC, name ASC")
    fun getAllCategories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY type ASC, parentId ASC, name ASC")
    suspend fun getAllCategoriesList(): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE type = :type ORDER BY parentId ASC, name ASC")
    fun getCategoriesByType(type: String): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE parentId IS NULL AND type = :type ORDER BY name ASC")
    fun getParentCategories(type: String): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE parentId = :parentId ORDER BY name ASC")
    fun getSubcategories(parentId: Long): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE parentId = :parentId ORDER BY name ASC")
    suspend fun getSubcategoriesList(parentId: Long): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE id = :id LIMIT 1")
    suspend fun getCategoryById(id: Long): CategoryEntity?

    @Query("SELECT * FROM categories WHERE LOWER(name) = LOWER(:name) AND type = :type AND ((parentId IS NULL AND :parentId IS NULL) OR parentId = :parentId) LIMIT 1")
    suspend fun findCategory(name: String, type: String, parentId: Long?): CategoryEntity?

    @Query("SELECT * FROM categories WHERE LOWER(name) = LOWER(:name) AND type = :type LIMIT 1")
    suspend fun findCategoryByNameAndType(name: String, type: String): CategoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategory(category: CategoryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategories(categories: List<CategoryEntity>)

    @Update
    suspend fun updateCategory(category: CategoryEntity)

    @Delete
    suspend fun deleteCategory(category: CategoryEntity)

    @Query("DELETE FROM categories")
    suspend fun clearAll()
}

@Dao
interface AccountGroupDao {
    @Query("SELECT * FROM account_groups ORDER BY name ASC")
    fun getAllGroups(): Flow<List<AccountGroupEntity>>

    @Query("SELECT * FROM account_groups ORDER BY name ASC")
    suspend fun getAllGroupsList(): List<AccountGroupEntity>

    @Query("SELECT * FROM account_groups WHERE id = :id LIMIT 1")
    suspend fun getGroupById(id: Long): AccountGroupEntity?

    @Query("SELECT * FROM account_groups WHERE LOWER(name) = LOWER(:name) LIMIT 1")
    suspend fun findByName(name: String): AccountGroupEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGroup(group: AccountGroupEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGroups(groups: List<AccountGroupEntity>)

    @Update
    suspend fun updateGroup(group: AccountGroupEntity)

    @Delete
    suspend fun deleteGroup(group: AccountGroupEntity)
}

@Dao
interface CurrencyDao {
    @Query("SELECT * FROM currencies ORDER BY isDefault DESC, code ASC")
    fun getAllCurrencies(): Flow<List<CurrencyEntity>>

    @Query("SELECT * FROM currencies ORDER BY isDefault DESC, code ASC")
    suspend fun getAllCurrenciesList(): List<CurrencyEntity>

    @Query("SELECT * FROM currencies WHERE code = :code LIMIT 1")
    suspend fun getCurrencyByCode(code: String): CurrencyEntity?

    @Query("SELECT * FROM currencies WHERE isDefault = 1 LIMIT 1")
    suspend fun getDefaultCurrency(): CurrencyEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCurrency(currency: CurrencyEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCurrencies(currencies: List<CurrencyEntity>)

    @Update
    suspend fun updateCurrency(currency: CurrencyEntity)

    @Query("UPDATE currencies SET isDefault = CASE WHEN code = :code THEN 1 ELSE 0 END")
    suspend fun setDefaultCurrency(code: String)
}

@Dao
interface TransferDao {
    @Query("SELECT * FROM transfers ORDER BY dateMillis DESC")
    fun getAllTransfers(): Flow<List<TransferEntity>>

    @Query("SELECT * FROM transfers ORDER BY dateMillis DESC")
    suspend fun getAllTransfersList(): List<TransferEntity>

    @Query("SELECT * FROM transfers WHERE id = :id LIMIT 1")
    suspend fun getTransferById(id: Long): TransferEntity?

    @Query("SELECT * FROM transfers WHERE fromAccountId = :accountId OR toAccountId = :accountId ORDER BY dateMillis DESC")
    fun getTransfersForAccount(accountId: Long): Flow<List<TransferEntity>>

    @Query("SELECT * FROM transfers WHERE dateMillis >= :startMillis AND dateMillis <= :endMillis ORDER BY dateMillis DESC")
    fun getTransfersBetween(startMillis: Long, endMillis: Long): Flow<List<TransferEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransfer(transfer: TransferEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransfers(transfers: List<TransferEntity>)

    @Update
    suspend fun updateTransfer(transfer: TransferEntity)

    @Delete
    suspend fun deleteTransfer(transfer: TransferEntity)

    @Query("DELETE FROM transfers")
    suspend fun clearAll()
}

@Dao
interface SettingsDao {
    @Query("SELECT * FROM app_settings")
    fun getAllSettings(): Flow<List<AppSettingEntity>>

    @Query("SELECT * FROM app_settings")
    suspend fun getAllSettingsList(): List<AppSettingEntity>

    @Query("SELECT * FROM app_settings WHERE `key` = :key LIMIT 1")
    suspend fun getSettingByKey(key: String): AppSettingEntity?

    @Query("SELECT value FROM app_settings WHERE `key` = :key LIMIT 1")
    suspend fun getSettingValue(key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSetting(setting: AppSettingEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSettings(settings: List<AppSettingEntity>)

    @Update
    suspend fun updateSetting(setting: AppSettingEntity)

    @Query("DELETE FROM app_settings WHERE `key` = :key")
    suspend fun deleteSetting(key: String)
}

@Dao
interface ImportBatchDao {
    @Query("SELECT * FROM import_batches ORDER BY importedAtMillis DESC")
    fun getAllBatches(): Flow<List<ImportBatchEntity>>

    @Query("SELECT * FROM import_batches ORDER BY importedAtMillis DESC")
    suspend fun getAllBatchesList(): List<ImportBatchEntity>

    @Query("SELECT * FROM import_batches WHERE batchUuid = :batchUuid LIMIT 1")
    suspend fun getBatchByUuid(batchUuid: String): ImportBatchEntity?

    @Query("SELECT * FROM import_batches WHERE fileSha256 = :sha256 AND status = 'COMPLETED' ORDER BY importedAtMillis DESC LIMIT 1")
    suspend fun findCompletedBatchBySha256(sha256: String): ImportBatchEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBatch(batch: ImportBatchEntity): Long

    @Query("UPDATE import_batches SET status = :status, notes = :notes WHERE batchUuid = :batchUuid")
    suspend fun updateBatchStatus(batchUuid: String, status: String, notes: String)

    @Delete
    suspend fun deleteBatch(batch: ImportBatchEntity)

    @Query("DELETE FROM import_batches")
    suspend fun clearAll()
}


