package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.local.*
import com.example.domain.CategoryRegistry
import com.example.domain.CurrencyService
import com.example.domain.TransactionFeeHelper
import com.example.domain.storage.ReceiptStorageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class FinanceRepository(
    private val database: AppDatabase
) {
    private val transactionDao = database.transactionDao()
    private val budgetDao = database.budgetDao()
    private val goalDao = database.goalDao()
    private val habitDao = database.habitDao()
    private val noteDao = database.journalNoteDao()
    private val feedbackDao = database.userFeedbackDao()
    private val accountDao = database.accountDao()
    private val customCategoryDao = database.customCategoryDao()
    private val allocationBucketDao = database.allocationBucketDao()
    private val allocationGroupDao = database.allocationGroupDao()
    private val allocationSubdivisionDao = database.allocationSubdivisionDao()
    private val transferRateGuideDao = database.transferRateGuideDao()
    private val goalSubTaskDao = database.goalSubTaskDao()
    private val goalTrendDao = database.goalTrendDao()
    private val nextExpenseDao = database.nextExpenseDao()
    private val importBatchDao = database.importBatchDao()

    // Import History Batches
    val allImportBatches: Flow<List<ImportBatchEntity>> = importBatchDao.getAllBatches()

    suspend fun getAllImportBatchesList(): List<ImportBatchEntity> = importBatchDao.getAllBatchesList()

    suspend fun findCompletedImportBatchBySha256(sha256: String): ImportBatchEntity? =
        importBatchDao.findCompletedBatchBySha256(sha256)

    // Accounts
    val allAccounts: Flow<List<AccountEntity>> = accountDao.getAllAccounts()

    suspend fun getAccountById(id: Long): AccountEntity? {
        return accountDao.getAccountById(id)
    }

    suspend fun getAllAccountsList(): List<AccountEntity> {
        return accountDao.getAllAccountsList()
    }

    suspend fun updateBalance(id: Long, newBalance: Double) {
        accountDao.updateBalance(id, newBalance)
    }

    suspend fun insertAccount(account: AccountEntity): Long {
        return accountDao.insertAccount(account)
    }

    suspend fun updateAccount(account: AccountEntity) {
        accountDao.updateAccount(account)
    }

    suspend fun deleteAccount(account: AccountEntity) {
        database.withTransaction {
            goalDao.clearLinkedAccountIds(listOf(account.id))
            accountDao.deleteAccount(account)
        }
    }

    suspend fun updateAccountHidden(id: Long, hidden: Boolean) {
        accountDao.updateAccountHidden(id, hidden)
    }

    suspend fun updateAccountExcludedFromWealth(id: Long, excluded: Boolean) {
        accountDao.updateAccountExcludedFromWealth(id, excluded)
    }

    suspend fun getTransactionsSince(sinceMillis: Long): List<TransactionEntity> {
        return transactionDao.getTransactionsSince(sinceMillis)
    }

    suspend fun transferBetweenAccounts(
        fromAccountId: Long,
        toAccountId: Long,
        amount: Double,
        transferFee: Double = 0.0,
        notes: String = "",
        dateMillis: Long = System.currentTimeMillis()
    ): Boolean {
        return database.withTransaction {
            if (fromAccountId == toAccountId) return@withTransaction false
            val fromAccount = accountDao.getAccountById(fromAccountId) ?: return@withTransaction false
            val toAccount = accountDao.getAccountById(toAccountId) ?: return@withTransaction false

            val totalDebit = amount + transferFee
            val creditAmount = convertAmount(amount, fromAccount.currency, toAccount.currency)
            accountDao.updateBalance(fromAccountId, fromAccount.currentBalance - totalDebit)
            accountDao.updateBalance(toAccountId, toAccount.currentBalance + creditAmount)

            // Record transaction
            transactionDao.insertTransaction(
                TransactionEntity(
                    title = "Transfer: ${fromAccount.name} → ${toAccount.name}",
                    amount = amount,
                    currency = fromAccount.currency,
                    type = "TRANSFER",
                    category = "Transfers & Movements",
                    subcategory = "Internal Account Transfer",
                    dateMillis = dateMillis,
                    notes = if (transferFee > 0) "$notes (Fee: ${fromAccount.currency}$transferFee)".trim() else notes,
                    fromAccountId = fromAccountId,
                    toAccountId = toAccountId,
                    accountId = fromAccountId,
                    transferRateOrFee = transferFee
                )
            )

            // Record trend & update linked goals for destination account
            val toGoals = goalDao.getGoalsByAccountId(toAccountId)
            toGoals.forEach { g ->
                val newAmount = g.currentAmount + creditAmount
                goalDao.updateGoal(g.copy(currentAmount = newAmount, isAchieved = newAmount >= g.targetAmount))
                goalTrendDao.insertTrend(
                    GoalTrendEntity(
                        goalId = g.id,
                        amountChange = creditAmount,
                        resultingAmount = newAmount,
                        note = "Transfer into ${toAccount.name}",
                        timestampMillis = dateMillis
                    )
                )
            }

            // Record trend & update linked goals for source account
            val fromGoals = goalDao.getGoalsByAccountId(fromAccountId)
            fromGoals.forEach { g ->
                val deduct = amount + transferFee
                val newAmount = (g.currentAmount - deduct).coerceAtLeast(0.0)
                goalDao.updateGoal(g.copy(currentAmount = newAmount, isAchieved = newAmount >= g.targetAmount))
                goalTrendDao.insertTrend(
                    GoalTrendEntity(
                        goalId = g.id,
                        amountChange = -deduct,
                        resultingAmount = newAmount,
                        note = "Transfer out of ${fromAccount.name}",
                        timestampMillis = dateMillis
                    )
                )
            }

            true
        }
    }

    // Custom Categories
    val allCustomCategories: Flow<List<CustomCategoryEntity>> = customCategoryDao.getAllCategories()

    suspend fun insertCustomCategory(category: CustomCategoryEntity): Long {
        return customCategoryDao.insertCategory(category)
    }

    suspend fun updateCustomCategory(category: CustomCategoryEntity) {
        customCategoryDao.updateCategory(category)
    }

    suspend fun deleteCustomCategory(category: CustomCategoryEntity) {
        customCategoryDao.deleteCategory(category)
    }

    /**
     * Ensures the "Transaction Fees" expense category and its "<Source Account> Fees"
     * subcategory exist in custom_categories without ever creating duplicates.
     * Also migrates/recognizes the exact name case-insensitively.
     */
    suspend fun ensureTransactionFeeCategory(subcategory: String): CustomCategoryEntity {
        val catName = CategoryRegistry.TRANSACTION_FEE_CATEGORY
        val cleanedSub = subcategory.trim()
        val allCats = customCategoryDao.getAllCategoriesList()
        val existing = allCats.firstOrNull {
            it.type.equals("EXPENSE", ignoreCase = true) &&
                it.name.equals(catName, ignoreCase = true)
        }
        return if (existing == null) {
            val initialSubs = listOfNotNull(cleanedSub.takeIf { it.isNotBlank() })
            val entity = CustomCategoryEntity(
                name = catName,
                type = "EXPENSE",
                subcategoriesCsv = initialSubs.joinToString(", ")
            )
            val newId = customCategoryDao.insertCategory(entity)
            entity.copy(id = newId)
        } else {
            val currentSubs = existing.subcategoriesCsv
                .split(",")
                .map { it.trim() }
                .filter { it.isNotBlank() }
            if (cleanedSub.isNotBlank() && currentSubs.none { it.equals(cleanedSub, ignoreCase = true) }) {
                val updated = existing.copy(subcategoriesCsv = (currentSubs + cleanedSub).joinToString(", "))
                customCategoryDao.updateCategory(updated)
                updated
            } else {
                existing
            }
        }
    }

    // Allocation Buckets
    val allAllocationBuckets: Flow<List<AllocationBucketEntity>> = allocationBucketDao.getAllBuckets()

    suspend fun insertAllocationBucket(bucket: AllocationBucketEntity): Long {
        return allocationBucketDao.insertBucket(bucket)
    }

    suspend fun updateAllocationBucket(bucket: AllocationBucketEntity) {
        allocationBucketDao.updateBucket(bucket)
    }

    suspend fun deleteAllocationBucket(bucket: AllocationBucketEntity) {
        allocationBucketDao.deleteBucket(bucket)
    }

    suspend fun saveAllocationBuckets(buckets: List<AllocationBucketEntity>) {
        database.withTransaction {
            allocationBucketDao.clearAll()
            allocationBucketDao.insertBuckets(buckets)
        }
    }

    // Allocation Groups & Subdivisions
    val allAllocationGroups: Flow<List<AllocationGroupEntity>> = allocationGroupDao.getAllGroups()
    val allAllocationSubdivisions: Flow<List<AllocationSubdivisionEntity>> = allocationSubdivisionDao.getAllSubdivisions()

    suspend fun insertAllocationGroup(group: AllocationGroupEntity): Long {
        return allocationGroupDao.insertGroup(group)
    }

    suspend fun updateAllocationGroup(group: AllocationGroupEntity) {
        allocationGroupDao.updateGroup(group)
    }

    suspend fun deleteAllocationGroup(group: AllocationGroupEntity) {
        database.withTransaction {
            allocationSubdivisionDao.deleteSubdivisionsByGroupId(group.id)
            allocationGroupDao.deleteGroup(group)
        }
    }

    suspend fun insertAllocationSubdivision(subdivision: AllocationSubdivisionEntity): Long {
        return allocationSubdivisionDao.insertSubdivision(subdivision)
    }

    suspend fun updateAllocationSubdivision(subdivision: AllocationSubdivisionEntity) {
        allocationSubdivisionDao.updateSubdivision(subdivision)
    }

    suspend fun deleteAllocationSubdivision(subdivision: AllocationSubdivisionEntity) {
        allocationSubdivisionDao.deleteSubdivision(subdivision)
    }

    suspend fun clearAllAllocationGroups() {
        database.withTransaction {
            allocationSubdivisionDao.deleteAllSubdivisions()
            allocationGroupDao.deleteAllGroups()
        }
    }

    suspend fun replaceAllAllocationGroups(groups: List<AllocationGroupEntity>) {
        database.withTransaction {
            allocationSubdivisionDao.deleteAllSubdivisions()
            allocationGroupDao.deleteAllGroups()
            allocationGroupDao.insertGroups(groups)
        }
    }

    // Transfer Rate Guides
    val allTransferRateGuides: Flow<List<TransferRateGuideEntity>> = transferRateGuideDao.getAllGuides()

    suspend fun insertTransferRateGuide(guide: TransferRateGuideEntity): Long {
        return transferRateGuideDao.insertGuide(guide)
    }

    suspend fun updateTransferRateGuide(guide: TransferRateGuideEntity) {
        transferRateGuideDao.updateGuide(guide)
    }

    suspend fun deleteTransferRateGuide(guide: TransferRateGuideEntity) {
        transferRateGuideDao.deleteGuide(guide)
    }

    // Transactions
    val allTransactions: Flow<List<TransactionEntity>> = transactionDao.getAllTransactions()

    suspend fun getAllTransactionsList(): List<TransactionEntity> {
        return transactionDao.getAllTransactionsList()
    }

    suspend fun getTransactionById(id: Long): TransactionEntity? {
        return transactionDao.getTransactionById(id)
    }

    suspend fun getTransactionBySourceId(sourceId: String): TransactionEntity? {
        return transactionDao.getTransactionBySourceId(sourceId)
    }

    suspend fun insertTransaction(transaction: TransactionEntity): Long {
        return transactionDao.insertTransaction(transaction)
    }

    suspend fun updateTransaction(transaction: TransactionEntity) {
        transactionDao.updateTransaction(transaction)
    }

    suspend fun deleteTransaction(transaction: TransactionEntity) {
        transactionDao.deleteTransaction(transaction)
    }

    suspend fun getTransactionsByGroupId(groupId: String): List<TransactionEntity> {
        return transactionDao.getTransactionsByGroupId(groupId)
    }

    suspend fun countTransactionsWithReceipt(receiptPath: String): Int {
        return transactionDao.countTransactionsWithReceipt(receiptPath)
    }

    data class AtomicBalanceDelta(val accountId: Long, val delta: Double, val note: String)

    data class AtomicRecordResult(
        val parentId: Long,
        val feeTransactionId: Long?,
        val balanceDeltas: List<AtomicBalanceDelta>
    )

    data class AtomicDeleteResult(
        val deletedParent: TransactionEntity,
        val deletedFee: TransactionEntity?,
        val balanceDeltas: List<AtomicBalanceDelta>
    )

    private fun convertAmount(amount: Double, fromCurrency: String, toCurrency: String): Double =
        if (fromCurrency.equals(toCurrency, ignoreCase = true)) amount
        else CurrencyService.convert(amount, fromCurrency, toCurrency)

    /**
     * Records a parent transaction (TRANSFER, EXPENSE, or INCOME) and any linked fee
     * expense inside a single Room database transaction, updating balances once and
     * auto-creating "Transaction Fees / <Account> Fees" without duplicates.
     */
    suspend fun recordTransactionWithFeeAtomically(
        parent: TransactionEntity,
        feeAmount: Double = 0.0
    ): AtomicRecordResult = database.withTransaction {
        val deltas = mutableListOf<AtomicBalanceDelta>()
        val typeUpper = parent.type.uppercase(Locale.ROOT)
        if (typeUpper == "TRANSFER" && parent.fromAccountId != null && parent.fromAccountId == parent.toAccountId) {
            return@withTransaction AtomicRecordResult(
                parentId = -1L,
                feeTransactionId = null,
                balanceDeltas = emptyList()
            )
        }
        val feeAccountId = parent.fromAccountId ?: parent.toAccountId
        val shouldSplitFee = feeAmount > 0.0 &&
            feeAccountId != null &&
            (typeUpper == "TRANSFER" || typeUpper == "EXPENSE")

        val sanitizedParent = if (shouldSplitFee) {
            parent.copy(transferRateOrFee = 0.0)
        } else {
            parent
        }

        val fromAcc = sanitizedParent.fromAccountId?.let { accountDao.getAccountById(it) }
        val toAcc = sanitizedParent.toAccountId?.let { accountDao.getAccountById(it) }

        val parentId = transactionDao.insertTransaction(sanitizedParent)
        var insertedFeeId: Long? = null

        when (typeUpper) {
            "TRANSFER" -> {
                if (fromAcc != null) {
                    val principalDebit = convertAmount(sanitizedParent.amount, sanitizedParent.currency, fromAcc.currency)
                    val feeDebit = if (shouldSplitFee) convertAmount(feeAmount, sanitizedParent.currency, fromAcc.currency) else convertAmount(sanitizedParent.transferRateOrFee, sanitizedParent.currency, fromAcc.currency)
                    val totalDebit = principalDebit + feeDebit
                    accountDao.updateBalance(fromAcc.id, fromAcc.currentBalance - totalDebit)
                    deltas.add(AtomicBalanceDelta(fromAcc.id, -totalDebit, "Transfer out to ${toAcc?.name ?: "account"}"))
                }
                if (toAcc != null) {
                    val credit = convertAmount(sanitizedParent.amount, sanitizedParent.currency, toAcc.currency)
                    accountDao.updateBalance(toAcc.id, toAcc.currentBalance + credit)
                    deltas.add(AtomicBalanceDelta(toAcc.id, credit, "Transfer in from ${fromAcc?.name ?: "account"}"))
                }
            }
            "EXPENSE" -> {
                val payingAcc = fromAcc ?: toAcc
                if (payingAcc != null) {
                    val principalDebit = convertAmount(sanitizedParent.amount, sanitizedParent.currency, payingAcc.currency)
                    val feeDebit = if (shouldSplitFee) convertAmount(feeAmount, sanitizedParent.currency, payingAcc.currency) else convertAmount(sanitizedParent.transferRateOrFee, sanitizedParent.currency, payingAcc.currency)
                    val totalDebit = principalDebit + feeDebit
                    accountDao.updateBalance(payingAcc.id, payingAcc.currentBalance - totalDebit)
                    deltas.add(AtomicBalanceDelta(payingAcc.id, -totalDebit, "Expense debit: ${sanitizedParent.title}"))
                }
            }
            "INCOME" -> {
                val receivingAcc = toAcc ?: fromAcc
                if (receivingAcc != null) {
                    val credit = convertAmount(sanitizedParent.amount, sanitizedParent.currency, receivingAcc.currency)
                    accountDao.updateBalance(receivingAcc.id, receivingAcc.currentBalance + credit)
                    deltas.add(AtomicBalanceDelta(receivingAcc.id, credit, "Income deposit: ${sanitizedParent.title}"))
                }
            }
        }

        val splitFeeAccountId = if (shouldSplitFee) feeAccountId else null
        if (splitFeeAccountId != null) {
            val sourceAccName = (if (splitFeeAccountId == fromAcc?.id) fromAcc.name else toAcc?.name).orEmpty()
            val feeSub = TransactionFeeHelper.feeSubcategoryForAccount(sourceAccName)
            ensureTransactionFeeCategory(feeSub)
            val feeTx = TransactionFeeHelper.createLinkedFeeExpense(
                parentId = parentId,
                parentTitle = sanitizedParent.title,
                parentType = sanitizedParent.type,
                feeAmount = feeAmount,
                currency = sanitizedParent.currency,
                fromAccountId = splitFeeAccountId,
                fromAccountName = sourceAccName,
                toAccountName = toAcc?.name,
                dateMillis = sanitizedParent.dateMillis,
                isAutoParsed = sanitizedParent.isAutoParsed
            )
            insertedFeeId = transactionDao.insertTransaction(feeTx)
        }

        AtomicRecordResult(
            parentId = parentId,
            feeTransactionId = insertedFeeId,
            balanceDeltas = deltas
        )
    }

    /**
     * Updates a transaction and its linked fee expense inside a single Room database
     * transaction, keeping balances and "Transaction Fees / <Account> Fees" synchronized.
     */
    suspend fun updateTransactionWithFeeAtomically(
        updatedParent: TransactionEntity,
        feeUpdate: Double? = null
    ): List<AtomicBalanceDelta> = database.withTransaction {
        val deltas = mutableListOf<AtomicBalanceDelta>()
        val oldTx = transactionDao.getTransactionById(updatedParent.id)
        val existingFeeTx = transactionDao.getTransactionBySourceId(TransactionFeeHelper.linkedSourceId(updatedParent.id))
        val newTypeUpper = updatedParent.type.uppercase(Locale.ROOT)
        val newFeeAccountId = updatedParent.fromAccountId ?: updatedParent.toAccountId
        val requestedFee = when {
            newTypeUpper == "INCOME" -> 0.0
            feeUpdate != null -> feeUpdate.coerceAtLeast(0.0)
            updatedParent.transferRateOrFee > 0.0 -> updatedParent.transferRateOrFee
            existingFeeTx != null -> existingFeeTx.amount
            else -> 0.0
        }
        val shouldSplitFee = requestedFee > 0.0 &&
            newFeeAccountId != null &&
            (newTypeUpper == "TRANSFER" || newTypeUpper == "EXPENSE")
        val parentToSave = if (shouldSplitFee || newTypeUpper == "INCOME") {
            updatedParent.copy(transferRateOrFee = 0.0)
        } else {
            updatedParent.copy(transferRateOrFee = requestedFee)
        }

        // 1. Revert old parent balance effects
        if (oldTx != null) {
            when (oldTx.type.uppercase(Locale.ROOT)) {
                "EXPENSE" -> {
                    val accId = oldTx.fromAccountId ?: oldTx.toAccountId
                    accId?.let { id ->
                        accountDao.getAccountById(id)?.let { acc ->
                            val restore = convertAmount(oldTx.amount + oldTx.transferRateOrFee, oldTx.currency, acc.currency)
                            accountDao.updateBalance(id, acc.currentBalance + restore)
                            deltas.add(AtomicBalanceDelta(id, restore, "Revert previous expense: ${oldTx.title}"))
                        }
                    }
                }
                "INCOME" -> {
                    val accId = oldTx.toAccountId ?: oldTx.fromAccountId
                    accId?.let { id ->
                        accountDao.getAccountById(id)?.let { acc ->
                            val revert = convertAmount(oldTx.amount, oldTx.currency, acc.currency)
                            accountDao.updateBalance(id, acc.currentBalance - revert)
                            deltas.add(AtomicBalanceDelta(id, -revert, "Revert previous income: ${oldTx.title}"))
                        }
                    }
                }
                "TRANSFER" -> {
                    oldTx.fromAccountId?.let { id ->
                        accountDao.getAccountById(id)?.let { acc ->
                            val restore = convertAmount(oldTx.amount + oldTx.transferRateOrFee, oldTx.currency, acc.currency)
                            accountDao.updateBalance(id, acc.currentBalance + restore)
                            deltas.add(AtomicBalanceDelta(id, restore, "Revert previous transfer from ${acc.name}"))
                        }
                    }
                    oldTx.toAccountId?.let { id ->
                        accountDao.getAccountById(id)?.let { acc ->
                            val revert = convertAmount(oldTx.amount, oldTx.currency, acc.currency)
                            accountDao.updateBalance(id, acc.currentBalance - revert)
                            deltas.add(AtomicBalanceDelta(id, -revert, "Revert previous transfer to ${acc.name}"))
                        }
                    }
                }
            }
        }

        // 2. Revert existing linked fee balance effect
        if (existingFeeTx != null) {
            val oldFeeAccId = existingFeeTx.fromAccountId ?: existingFeeTx.toAccountId
            oldFeeAccId?.let { id ->
                accountDao.getAccountById(id)?.let { acc ->
                    val restoreFee = convertAmount(existingFeeTx.amount, existingFeeTx.currency, acc.currency)
                    accountDao.updateBalance(id, acc.currentBalance + restoreFee)
                    deltas.add(AtomicBalanceDelta(id, restoreFee, "Revert previous fee: ${existingFeeTx.title}"))
                }
            }
        }

        // 3. Persist updated parent
        transactionDao.updateTransaction(parentToSave)

        // 4. Apply new parent balance effects
        when (newTypeUpper) {
            "EXPENSE" -> {
                val accId = parentToSave.fromAccountId ?: parentToSave.toAccountId
                accId?.let { id ->
                    accountDao.getAccountById(id)?.let { acc ->
                        val deduct = convertAmount(parentToSave.amount + parentToSave.transferRateOrFee, parentToSave.currency, acc.currency)
                        accountDao.updateBalance(id, acc.currentBalance - deduct)
                        deltas.add(AtomicBalanceDelta(id, -deduct, "Updated expense: ${parentToSave.title}"))
                    }
                }
            }
            "INCOME" -> {
                val accId = parentToSave.toAccountId ?: parentToSave.fromAccountId
                accId?.let { id ->
                    accountDao.getAccountById(id)?.let { acc ->
                        val add = convertAmount(parentToSave.amount, parentToSave.currency, acc.currency)
                        accountDao.updateBalance(id, acc.currentBalance + add)
                        deltas.add(AtomicBalanceDelta(id, add, "Updated income: ${parentToSave.title}"))
                    }
                }
            }
            "TRANSFER" -> {
                parentToSave.fromAccountId?.let { id ->
                    accountDao.getAccountById(id)?.let { acc ->
                        val deduct = convertAmount(parentToSave.amount + parentToSave.transferRateOrFee, parentToSave.currency, acc.currency)
                        accountDao.updateBalance(id, acc.currentBalance - deduct)
                        deltas.add(AtomicBalanceDelta(id, -deduct, "Updated transfer from ${acc.name}"))
                    }
                }
                parentToSave.toAccountId?.let { id ->
                    accountDao.getAccountById(id)?.let { acc ->
                        val add = convertAmount(parentToSave.amount, parentToSave.currency, acc.currency)
                        accountDao.updateBalance(id, acc.currentBalance + add)
                        deltas.add(AtomicBalanceDelta(id, add, "Updated transfer to ${acc.name}"))
                    }
                }
            }
        }

        // 5. Synchronize linked fee expense
        val splitNewFeeAccountId = if (shouldSplitFee) newFeeAccountId else null
        if (splitNewFeeAccountId != null) {
            val feeAcc = accountDao.getAccountById(splitNewFeeAccountId)
            val fromName = feeAcc?.name.orEmpty()
            val toAccName = parentToSave.toAccountId?.let { accountDao.getAccountById(it)?.name }
            ensureTransactionFeeCategory(TransactionFeeHelper.feeSubcategoryForAccount(fromName))

            val feeEntity = TransactionFeeHelper.createLinkedFeeExpense(
                parentId = parentToSave.id,
                parentTitle = parentToSave.title,
                parentType = parentToSave.type,
                feeAmount = requestedFee,
                currency = parentToSave.currency,
                fromAccountId = splitNewFeeAccountId,
                fromAccountName = fromName,
                toAccountName = toAccName,
                dateMillis = parentToSave.dateMillis,
                isAutoParsed = parentToSave.isAutoParsed
            )
            if (existingFeeTx != null) {
                transactionDao.updateTransaction(feeEntity.copy(id = existingFeeTx.id, updatedAt = System.currentTimeMillis()))
            } else {
                transactionDao.insertTransaction(feeEntity)
            }
            if (feeAcc != null) {
                val deductFee = convertAmount(requestedFee, parentToSave.currency, feeAcc.currency)
                accountDao.updateBalance(splitNewFeeAccountId, feeAcc.currentBalance - deductFee)
                deltas.add(AtomicBalanceDelta(splitNewFeeAccountId, -deductFee, "Transaction fee: ${parentToSave.title}"))
            }
        } else if (existingFeeTx != null) {
            // Fee was explicitly cleared to 0 or changed to INCOME -> remove linked fee
            transactionDao.deleteTransaction(existingFeeTx)
        }

        deltas
    }

    /**
     * Deletes a transaction and any linked fee expense inside a single Room database
     * transaction, restoring both account balances. Returns the deleted rows so the
     * caller can offer Undo.
     */
    suspend fun deleteTransactionWithFeeAtomically(
        transaction: TransactionEntity
    ): AtomicDeleteResult {
        val result = database.withTransaction {
            val deltas = mutableListOf<AtomicBalanceDelta>()
            val freshParent = transactionDao.getTransactionById(transaction.id) ?: transaction
            val linkedFee = transactionDao.getTransactionBySourceId(TransactionFeeHelper.linkedSourceId(freshParent.id))

            when (freshParent.type.uppercase(Locale.ROOT)) {
                "EXPENSE" -> {
                    val accId = freshParent.fromAccountId ?: freshParent.toAccountId
                    accId?.let { id ->
                        accountDao.getAccountById(id)?.let { acc ->
                            val restore = convertAmount(freshParent.amount + freshParent.transferRateOrFee, freshParent.currency, acc.currency)
                            accountDao.updateBalance(id, acc.currentBalance + restore)
                            deltas.add(AtomicBalanceDelta(id, restore, "Revert deleted expense: ${freshParent.title}"))
                        }
                    }
                }
                "INCOME" -> {
                    val accId = freshParent.toAccountId ?: freshParent.fromAccountId
                    accId?.let { id ->
                        accountDao.getAccountById(id)?.let { acc ->
                            val revert = convertAmount(freshParent.amount, freshParent.currency, acc.currency)
                            accountDao.updateBalance(id, acc.currentBalance - revert)
                            deltas.add(AtomicBalanceDelta(id, -revert, "Revert deleted income: ${freshParent.title}"))
                        }
                    }
                }
                "TRANSFER" -> {
                    freshParent.fromAccountId?.let { id ->
                        accountDao.getAccountById(id)?.let { acc ->
                            val restore = convertAmount(freshParent.amount + freshParent.transferRateOrFee, freshParent.currency, acc.currency)
                            accountDao.updateBalance(id, acc.currentBalance + restore)
                            deltas.add(AtomicBalanceDelta(id, restore, "Revert deleted transfer from ${acc.name}"))
                        }
                    }
                    freshParent.toAccountId?.let { id ->
                        accountDao.getAccountById(id)?.let { acc ->
                            val revert = convertAmount(freshParent.amount, freshParent.currency, acc.currency)
                            accountDao.updateBalance(id, acc.currentBalance - revert)
                            deltas.add(AtomicBalanceDelta(id, -revert, "Revert deleted transfer to ${acc.name}"))
                        }
                    }
                }
            }

            if (linkedFee != null) {
                val feeAccId = linkedFee.fromAccountId ?: linkedFee.toAccountId
                feeAccId?.let { id ->
                    accountDao.getAccountById(id)?.let { acc ->
                        val restoreFee = convertAmount(linkedFee.amount, linkedFee.currency, acc.currency)
                        accountDao.updateBalance(id, acc.currentBalance + restoreFee)
                        deltas.add(AtomicBalanceDelta(id, restoreFee, "Revert deleted transaction fee: ${linkedFee.title}"))
                    }
                }
                transactionDao.deleteTransaction(linkedFee)
            }

            transactionDao.deleteTransaction(freshParent)

            AtomicDeleteResult(
                deletedParent = freshParent,
                deletedFee = linkedFee,
                balanceDeltas = deltas
            )
        }

        val receiptPaths = listOfNotNull(
            result.deletedParent.receiptPath?.takeIf { it.isNotBlank() },
            result.deletedFee?.receiptPath?.takeIf { it.isNotBlank() }
        ).distinct()
        if (receiptPaths.isNotEmpty()) {
            withContext(Dispatchers.IO) {
                receiptPaths.forEach { path ->
                    if (transactionDao.countTransactionsWithReceipt(path) == 0) {
                        ReceiptStorageManager.deleteReceipt(path)
                    }
                }
            }
        }

        return result
    }

    /**
     * Re-inserts a previously deleted transaction (and its optional linked fee) inside
     * a single Room database transaction and re-applies both balance changes. Used for Undo.
     */
    suspend fun restoreTransactionWithFeeAtomically(
        parent: TransactionEntity,
        linkedFee: TransactionEntity?
    ): List<AtomicBalanceDelta> = database.withTransaction {
        val deltas = mutableListOf<AtomicBalanceDelta>()
        transactionDao.insertTransaction(parent)

        when (parent.type.uppercase(Locale.ROOT)) {
            "EXPENSE" -> {
                val accId = parent.fromAccountId ?: parent.toAccountId
                accId?.let { id ->
                    accountDao.getAccountById(id)?.let { acc ->
                        val deduct = convertAmount(parent.amount + parent.transferRateOrFee, parent.currency, acc.currency)
                        accountDao.updateBalance(id, acc.currentBalance - deduct)
                        deltas.add(AtomicBalanceDelta(id, -deduct, "Restored expense: ${parent.title}"))
                    }
                }
            }
            "INCOME" -> {
                val accId = parent.toAccountId ?: parent.fromAccountId
                accId?.let { id ->
                    accountDao.getAccountById(id)?.let { acc ->
                        val add = convertAmount(parent.amount, parent.currency, acc.currency)
                        accountDao.updateBalance(id, acc.currentBalance + add)
                        deltas.add(AtomicBalanceDelta(id, add, "Restored income: ${parent.title}"))
                    }
                }
            }
            "TRANSFER" -> {
                parent.fromAccountId?.let { id ->
                    accountDao.getAccountById(id)?.let { acc ->
                        val deduct = convertAmount(parent.amount + parent.transferRateOrFee, parent.currency, acc.currency)
                        accountDao.updateBalance(id, acc.currentBalance - deduct)
                        deltas.add(AtomicBalanceDelta(id, -deduct, "Restored transfer from ${acc.name}"))
                    }
                }
                parent.toAccountId?.let { id ->
                    accountDao.getAccountById(id)?.let { acc ->
                        val add = convertAmount(parent.amount, parent.currency, acc.currency)
                        accountDao.updateBalance(id, acc.currentBalance + add)
                        deltas.add(AtomicBalanceDelta(id, add, "Restored transfer to ${acc.name}"))
                    }
                }
            }
        }

        if (linkedFee != null) {
            ensureTransactionFeeCategory(linkedFee.subcategory)
            transactionDao.insertTransaction(linkedFee)
            val feeAccId = linkedFee.fromAccountId ?: linkedFee.toAccountId
            feeAccId?.let { id ->
                accountDao.getAccountById(id)?.let { acc ->
                    val deductFee = convertAmount(linkedFee.amount, linkedFee.currency, acc.currency)
                    accountDao.updateBalance(id, acc.currentBalance - deductFee)
                    deltas.add(AtomicBalanceDelta(id, -deductFee, "Restored transaction fee: ${linkedFee.title}"))
                }
            }
        }

        deltas
    }

    /**
     * Inserts each expense item as its own independent TransactionEntity inside one
     * Room database transaction, plus an optional single fee expense for the whole group.
     * Deducts each amount once from [accountId] so all rows succeed together or none do.
     */
    suspend fun recordGroupExpensesAtomically(
        entries: List<TransactionEntity>,
        accountId: Long?,
        groupFeeEntry: TransactionEntity? = null
    ): List<Long> = database.withTransaction {
        val insertedIds = mutableListOf<Long>()
        val account = if (accountId != null && accountId > 0L) accountDao.getAccountById(accountId) else null
        var totalDeducted = 0.0
        for (entry in entries) {
            val id = transactionDao.insertTransaction(entry)
            insertedIds.add(id)
            totalDeducted += if (account != null) {
                convertAmount(entry.amount, entry.currency, account.currency)
            } else {
                entry.amount
            }
        }
        if (groupFeeEntry != null && groupFeeEntry.amount > 0.0) {
            ensureTransactionFeeCategory(groupFeeEntry.subcategory)
            transactionDao.insertTransaction(groupFeeEntry)
            totalDeducted += if (account != null) {
                convertAmount(groupFeeEntry.amount, groupFeeEntry.currency, account.currency)
            } else {
                groupFeeEntry.amount
            }
        }
        if (account != null && totalDeducted > 0.0) {
            accountDao.updateBalance(account.id, account.currentBalance - totalDeducted)
        }
        insertedIds
    }

    /**
     * Removes every entry sharing [groupId] inside a single transaction and restores
     * each entry's amount to its source account. Returns removed entries so callers
     * can safely clean up unreferenced receipt files outside the transaction.
     */
    suspend fun undoGroupExpensesAtomically(groupId: String): List<TransactionEntity> = database.withTransaction {
        val items = transactionDao.getTransactionsByGroupId(groupId)
        if (items.isEmpty()) return@withTransaction emptyList()

        // Refund per account in case user edited one item's account before undo (defensive)
        val accountsById = mutableMapOf<Long, AccountEntity>()
        val refundByAccount = mutableMapOf<Long, Double>()
        items.forEach { item ->
            val accId = item.fromAccountId ?: item.accountId
            if (accId != null && accId > 0L && item.type == "EXPENSE") {
                val account = accountsById[accId] ?: accountDao.getAccountById(accId)?.also { accountsById[accId] = it }
                val converted = if (account != null) {
                    convertAmount(item.amount, item.currency, account.currency)
                } else {
                    item.amount
                }
                refundByAccount[accId] = (refundByAccount[accId] ?: 0.0) + converted
            }
        }
        transactionDao.deleteTransactionsByGroupId(groupId)
        refundByAccount.forEach { (accId, refund) ->
            val account = accountsById[accId] ?: accountDao.getAccountById(accId)
            if (account != null) {
                accountDao.updateBalance(accId, account.currentBalance + refund)
            }
        }
        items
    }

    /**
     * Replaces an existing auto-detected expense with separate split entries inside a
     * single database transaction. Total split amounts must match [original.amount];
     * linked fee entries remain separate and untouched.
     */
    suspend fun splitDetectedExpenseAtomically(
        original: TransactionEntity,
        splitEntries: List<TransactionEntity>
    ): List<Long> = database.withTransaction {
        transactionDao.deleteTransaction(original)
        val insertedIds = mutableListOf<Long>()
        splitEntries.forEach { entry ->
            insertedIds.add(transactionDao.insertTransaction(entry))
        }
        insertedIds
    }

    suspend fun clearTransactions() = withContext(Dispatchers.IO) {
        val receiptPaths = transactionDao.getAllTransactionsList()
            .mapNotNull { it.receiptPath?.takeIf { p -> p.isNotBlank() } }
            .distinct()
        transactionDao.clearAll()
        receiptPaths.forEach { ReceiptStorageManager.deleteReceipt(it) }
    }

    suspend fun clearAllFinancialData() = withContext(Dispatchers.IO) {
        val receiptPaths = transactionDao.getAllTransactionsList()
            .mapNotNull { it.receiptPath?.takeIf { p -> p.isNotBlank() } }
            .distinct()
        database.clearAllTables()
        receiptPaths.forEach { ReceiptStorageManager.deleteReceipt(it) }
    }

    // Budgets
    fun getBudgets(monthYearKey: String): Flow<List<BudgetEntity>> {
        return budgetDao.getBudgetsForMonth(monthYearKey)
    }

    val allBudgets: Flow<List<BudgetEntity>> = budgetDao.getAllBudgets()

    suspend fun insertBudget(budget: BudgetEntity): Long {
        return budgetDao.insertBudget(budget)
    }

    suspend fun updateBudget(budget: BudgetEntity) {
        budgetDao.updateBudget(budget)
    }

    suspend fun deleteBudget(budget: BudgetEntity) {
        budgetDao.deleteBudget(budget)
    }

    // Goals
    val allGoals: Flow<List<GoalEntity>> = goalDao.getAllGoals()

    suspend fun getGoalById(id: Long): GoalEntity? {
        return goalDao.getGoalById(id)
    }

    suspend fun getGoalsByAccountId(accountId: Long): List<GoalEntity> {
        return goalDao.getGoalsByAccountId(accountId)
    }

    suspend fun insertGoal(goal: GoalEntity): Long {
        return goalDao.insertGoal(goal)
    }

    suspend fun updateGoal(goal: GoalEntity) {
        goalDao.updateGoal(goal)
    }

    suspend fun deleteGoal(goal: GoalEntity) {
        database.withTransaction {
            goalDao.deleteGoal(goal)
            goalSubTaskDao.deleteSubTasksForGoal(goal.id)
            goalTrendDao.deleteTrendsForGoal(goal.id)
        }
    }

    // Goal Sub-Tasks
    fun getSubTasksForGoal(goalId: Long): Flow<List<GoalSubTaskEntity>> {
        return goalSubTaskDao.getSubTasksForGoal(goalId)
    }

    suspend fun insertSubTask(subTask: GoalSubTaskEntity): Long {
        return goalSubTaskDao.insertSubTask(subTask)
    }

    suspend fun updateSubTask(subTask: GoalSubTaskEntity) {
        goalSubTaskDao.updateSubTask(subTask)
    }

    suspend fun deleteSubTask(subTask: GoalSubTaskEntity) {
        goalSubTaskDao.deleteSubTask(subTask)
    }

    // Goal Trends
    fun getTrendsForGoal(goalId: Long): Flow<List<GoalTrendEntity>> {
        return goalTrendDao.getTrendsForGoal(goalId)
    }

    suspend fun insertGoalTrend(trend: GoalTrendEntity): Long {
        return goalTrendDao.insertTrend(trend)
    }

    suspend fun deleteGoalTrend(trend: GoalTrendEntity) {
        goalTrendDao.deleteTrend(trend)
    }

    // Habits
    val allHabits: Flow<List<HabitEntity>> = habitDao.getAllHabits()

    suspend fun insertHabit(habit: HabitEntity): Long {
        return habitDao.insertHabit(habit)
    }

    suspend fun updateHabit(habit: HabitEntity) {
        habitDao.updateHabit(habit)
    }

    suspend fun deleteHabit(habit: HabitEntity) {
        habitDao.deleteHabit(habit)
    }

    // Notes & Reminders
    val allNotes: Flow<List<JournalNoteEntity>> = noteDao.getAllNotes()

    suspend fun insertNote(note: JournalNoteEntity): Long {
        return noteDao.insertNote(note)
    }

    suspend fun updateNote(note: JournalNoteEntity) {
        noteDao.updateNote(note)
    }

    suspend fun deleteNote(note: JournalNoteEntity) {
        noteDao.deleteNote(note)
    }

    // Next Expenses (Upcoming Expenses)
    val allNextExpenses: Flow<List<NextExpenseEntity>> = nextExpenseDao.getAllNextExpenses()

    suspend fun getNextExpenseById(id: Long): NextExpenseEntity? {
        return nextExpenseDao.getNextExpenseById(id)
    }

    suspend fun insertNextExpense(expense: NextExpenseEntity): Long {
        return nextExpenseDao.insertNextExpense(expense)
    }

    suspend fun updateNextExpense(expense: NextExpenseEntity) {
        nextExpenseDao.updateNextExpense(expense)
    }

    suspend fun deleteNextExpense(expense: NextExpenseEntity) {
        nextExpenseDao.deleteNextExpense(expense)
    }

    suspend fun deleteNextExpenseById(id: Long) {
        nextExpenseDao.deleteNextExpenseById(id)
    }

    // User Feedback
    val allFeedback: Flow<List<UserFeedbackEntity>> = feedbackDao.getAllFeedback()

    suspend fun insertFeedback(feedback: UserFeedbackEntity): Long {
        return feedbackDao.insertFeedback(feedback)
    }

    // CSV & Report Exporters
    private fun escapeCsvField(raw: String): String {
        val normalized = raw.replace("\r\n", " ").replace("\n", " ").replace("\r", " ")
        return "\"" + normalized.replace("\"", "\"\"") + "\""
    }

    fun generateTransactionsCsv(transactions: List<TransactionEntity>): String {
        val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        val sb = StringBuilder()
        sb.append("ID,Date,Title,Type,Category,Subcategory,Amount,Currency,Notes,IsAutoParsed\n")
        transactions.forEach { t ->
            val dateStr = dateFormat.format(Date(t.dateMillis))
            sb.append(
                listOf(
                    t.id.toString(),
                    escapeCsvField(dateStr),
                    escapeCsvField(t.title),
                    escapeCsvField(t.type),
                    escapeCsvField(t.category),
                    escapeCsvField(t.subcategory),
                    String.format(Locale.US, "%.2f", t.amount),
                    escapeCsvField(t.currency),
                    escapeCsvField(t.notes),
                    t.isAutoParsed.toString()
                ).joinToString(",")
            ).append("\n")
        }
        return sb.toString()
    }

    fun generateFormattedFinancialReport(
        transactions: List<TransactionEntity>,
        budgets: List<BudgetEntity>,
        goals: List<GoalEntity>,
        baseCurrency: String,
        monthYear: String
    ): String {
        val dateFormat = SimpleDateFormat("MMM dd, yyyy", Locale.US)
        var totalIncome = 0.0
        var totalExpense = 0.0
        var totalInvest = 0.0
        val expenseByCategory = HashMap<String, Double>()
        val expenseByCategorySub = HashMap<Pair<String, String>, Double>()

        for (tx in transactions) {
            val converted = convertAmount(tx.amount, tx.currency, baseCurrency)
            when (tx.type) {
                "INCOME" -> totalIncome += converted
                "EXPENSE" -> {
                    totalExpense += converted
                    expenseByCategory[tx.category] = (expenseByCategory[tx.category] ?: 0.0) + converted
                    if (tx.subcategory.isNotBlank()) {
                        val key = tx.category to tx.subcategory
                        expenseByCategorySub[key] = (expenseByCategorySub[key] ?: 0.0) + converted
                    }
                }
                "INVESTMENT", "SAVINGS_TRANSFER" -> totalInvest += converted
            }
        }
        val netBalance = totalIncome - totalExpense

        val sb = StringBuilder()
        sb.append("====================================================\n")
        sb.append("             GFINANCE - FINANCIAL STATEMENT         \n")
        sb.append("====================================================\n")
        sb.append("Period: $monthYear\n")
        sb.append("Generated On: ${dateFormat.format(Date())}\n")
        sb.append("Base Currency: $baseCurrency\n\n")

        sb.append("--- EXECUTIVE CASH FLOW SUMMARY ---\n")
        sb.append(String.format(Locale.US, "Total Incoming Revenue: %s %,.2f\n", baseCurrency, totalIncome))
        sb.append(String.format(Locale.US, "Total Operating Expenses: %s %,.2f\n", baseCurrency, totalExpense))
        sb.append(String.format(Locale.US, "Allocated to Investments/Savings: %s %,.2f\n", baseCurrency, totalInvest))
        sb.append(String.format(Locale.US, "Net Monthly Surplus: %s %,.2f\n\n", baseCurrency, netBalance))

        sb.append("--- BUDGET STATUS & LIMITS ---\n")
        budgets.forEach { b ->
            val spent = if (b.subcategory.isNotBlank()) {
                expenseByCategorySub[b.category to b.subcategory] ?: 0.0
            } else {
                expenseByCategory[b.category] ?: 0.0
            }
            val pct = if (b.monthlyLimit > 0) (spent / b.monthlyLimit * 100).toInt() else 0
            val status = if (spent > b.monthlyLimit) "EXCEEDED!" else if (pct >= b.alertThresholdPercent) "ALERT WARNING" else "ON TRACK"
            sb.append(String.format(Locale.US, "- %-18s: Spent %s%,.2f of %s%,.2f (%d%%) -> %s\n", b.category, baseCurrency, spent, baseCurrency, b.monthlyLimit, pct, status))
        }

        sb.append("\n--- ACTIVE GOALS & MILESTONES ---\n")
        goals.forEach { g ->
            val pct = if (g.targetAmount > 0) (g.currentAmount / g.targetAmount * 100).toInt() else 0
            sb.append(String.format(Locale.US, "- %s: %s%,.2f / %s%,.2f (%d%%) [%s]\n", g.title, baseCurrency, g.currentAmount, baseCurrency, g.targetAmount, pct, g.type))
        }

        sb.append("\n====================================================\n")
        sb.append("                #GRACED                             \n")
        sb.append("====================================================\n")
        return sb.toString()
    }

    // CSV & External Data Importer
    private fun parseCsvRowLine(line: String, delimiter: Char = ','): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '\"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '\"') {
                        current.append('\"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                c == delimiter && !inQuotes -> {
                    result.add(current.toString().trim())
                    current.setLength(0)
                }
                else -> current.append(c)
            }
            i++
        }
        result.add(current.toString().trim())
        return result
    }

    suspend fun importCsvRecords(csvContent: String): Int {
        val lines = csvContent.lines().filter { it.isNotBlank() }
        if (lines.isEmpty()) return 0

        val firstLine = lines.first()
        val delimiter = when {
            firstLine.contains('\t') -> '\t'
            firstLine.contains(';') && !firstLine.contains(',') -> ';'
            else -> ','
        }

        val headerTokens = parseCsvRowLine(firstLine, delimiter).map { it.trim().lowercase(Locale.ROOT) }
        val idIdx = headerTokens.indexOfFirst { it == "id" || it == "tx id" || it == "transaction id" }
        val dateIdx = headerTokens.indexOfFirst { it.contains("date") || it.contains("time") }
        val titleIdx = headerTokens.indexOfFirst { it.contains("title") || it.contains("desc") || it.contains("merchant") || it.contains("name") || it.contains("payee") }
        val typeIdx = headerTokens.indexOfFirst { it == "type" || it.contains("transaction type") }
        val categoryIdx = headerTokens.indexOfFirst { it.contains("category") && !it.contains("sub") }
        val subcategoryIdx = headerTokens.indexOfFirst { it.contains("subcategory") || it.contains("sub-category") || it.contains("sub category") }
        val amountIdx = headerTokens.indexOfFirst { it.contains("amount") || it.contains("total") || it.contains("value") || it.contains("sum") }
        val currencyIdx = headerTokens.indexOfFirst { it.contains("currency") || it == "curr" }
        val notesIdx = headerTokens.indexOfFirst { it.contains("note") || it.contains("memo") || it.contains("remark") }
        val autoParsedIdx = headerTokens.indexOfFirst { it.contains("autoparsed") || it.contains("auto_parsed") || it.contains("auto parsed") }

        val hasHeader = amountIdx >= 0 || titleIdx >= 0 || dateIdx >= 0 || typeIdx >= 0 || categoryIdx >= 0
        val dataLines = if (hasHeader) lines.drop(1) else lines

        val parsedEntities = mutableListOf<TransactionEntity>()
        val fullDateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        val isoDateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)

        for (line in dataLines) {
            val tokens = parseCsvRowLine(line, delimiter)
            if (tokens.size < 2) continue
            try {
                var title = "Imported Transaction"
                var amount = 0.0
                var type = "EXPENSE"
                var category = "Other"
                var subcategory = ""
                var currency = "USD"
                var notes = "Imported from external CSV"
                var isAutoParsed = true
                var dateMillis = System.currentTimeMillis()

                if (hasHeader) {
                    if (titleIdx in tokens.indices && tokens[titleIdx].isNotBlank()) {
                        title = tokens[titleIdx]
                    }
                    if (amountIdx in tokens.indices) {
                        val cleaned = tokens[amountIdx].replace(Regex("[^0-9.-]"), "")
                        val parsed = cleaned.toDoubleOrNull()
                        if (parsed != null) {
                            amount = kotlin.math.abs(parsed)
                            if (parsed < 0) type = "EXPENSE"
                        }
                    }
                    if (typeIdx in tokens.indices && tokens[typeIdx].isNotBlank()) {
                        val rawType = tokens[typeIdx].uppercase(Locale.ROOT)
                        type = when {
                            rawType.contains("INC") || rawType == "CREDIT" -> "INCOME"
                            rawType.contains("TRANS") -> "TRANSFER"
                            rawType.contains("INVEST") -> "INVESTMENT"
                            rawType.contains("SAV") -> "SAVINGS_TRANSFER"
                            else -> "EXPENSE"
                        }
                    }
                    if (categoryIdx in tokens.indices && tokens[categoryIdx].isNotBlank()) {
                        category = tokens[categoryIdx]
                    }
                    if (subcategoryIdx in tokens.indices && tokens[subcategoryIdx].isNotBlank()) {
                        subcategory = tokens[subcategoryIdx]
                    }
                    if (currencyIdx in tokens.indices && tokens[currencyIdx].isNotBlank()) {
                        currency = tokens[currencyIdx].uppercase(Locale.ROOT)
                    }
                    if (notesIdx in tokens.indices && tokens[notesIdx].isNotBlank()) {
                        notes = tokens[notesIdx]
                    }
                    if (autoParsedIdx in tokens.indices) {
                        val v = tokens[autoParsedIdx].trim().lowercase(Locale.ROOT)
                        isAutoParsed = v == "true" || v == "yes" || v == "1"
                    }
                    if (dateIdx in tokens.indices && tokens[dateIdx].isNotBlank()) {
                        val dStr = tokens[dateIdx].trim()
                        dateMillis = try {
                            fullDateFormat.parse(dStr)?.time
                                ?: isoDateFormat.parse(dStr.take(10))?.time
                                ?: dateMillis
                        } catch (_: Exception) {
                            dateMillis
                        }
                    }
                } else {
                    // Headerless fallback: explicitly ignore index 0 if it looks like an ID and a later numeric token exists
                    for ((idx, token) in tokens.withIndex()) {
                        if (idx == idIdx) continue
                        val cleanedNum = token.replace("$", "").replace("€", "").replace("£", "").replace(",", "")
                        val num = cleanedNum.toDoubleOrNull()
                        if (num != null && amount == 0.0) {
                            val isLikelyLeadingId = idx == 0 && token.all { it.isDigit() } &&
                                tokens.drop(1).any { it.replace(Regex("[^0-9.-]"), "").toDoubleOrNull() != null }
                            if (!isLikelyLeadingId) {
                                amount = kotlin.math.abs(num)
                                if (num < 0) type = "EXPENSE"
                            }
                        } else if (token.equals("income", ignoreCase = true) || token.equals("credit", ignoreCase = true)) {
                            type = "INCOME"
                        } else if (token.equals("expense", ignoreCase = true) || token.equals("debit", ignoreCase = true)) {
                            type = "EXPENSE"
                        } else if (token.matches("""\d{4}-\d{2}-\d{2}.*""".toRegex())) {
                            try {
                                dateMillis = fullDateFormat.parse(token)?.time
                                    ?: isoDateFormat.parse(token.substring(0, 10))?.time
                                    ?: dateMillis
                            } catch (_: Exception) {}
                        } else if (token.length in 3..60 && title == "Imported Transaction") {
                            title = token
                        }
                    }
                }

                if (amount > 0.0) {
                    parsedEntities.add(
                        TransactionEntity(
                            title = title,
                            amount = amount,
                            currency = currency,
                            type = type,
                            category = category,
                            subcategory = subcategory,
                            dateMillis = dateMillis,
                            notes = notes,
                            isAutoParsed = isAutoParsed
                        )
                    )
                }
            } catch (_: Exception) {}
        }

        if (parsedEntities.isNotEmpty()) {
            parsedEntities.chunked(500).forEach { chunk ->
                transactionDao.insertTransactions(chunk)
            }
        }
        return parsedEntities.size
    }

    // Cloud Backup Snapshot & Restore
    suspend fun createCloudBackupSnapshot(): String {
        val root = JSONObject()
        root.put("app", "GFinance")
        root.put("version", "1.0")
        root.put("timestamp", System.currentTimeMillis())
        root.put("signature", "#GRACED")
        root.put("status", "SECURE_CLOUD_ENCRYPTED_BACKUP")
        return root.toString()
    }

    suspend fun exportFullDatabaseFromDb(): String = withContext(Dispatchers.IO) {
        exportFullDatabaseJson(
            transactions = transactionDao.getAllTransactionsList(),
            accounts = accountDao.getAllAccountsList(),
            budgets = budgetDao.getAllBudgetsList(),
            goals = goalDao.getAllGoalsList(),
            habits = habitDao.getAllHabitsList(),
            notes = noteDao.getAllNotesList(),
            categories = customCategoryDao.getAllCategoriesList(),
            allocationGroups = allAllocationGroups.firstOrNull() ?: emptyList(),
            rateGuides = transferRateGuideDao.getAllGuidesList(),
            nextExpenses = nextExpenseDao.getAllNextExpensesList(),
            allocationBuckets = allAllocationBuckets.firstOrNull() ?: emptyList(),
            allocationSubdivisions = allAllocationSubdivisions.firstOrNull() ?: emptyList(),
            goalSubTasks = goalSubTaskDao.getAllSubTasksList(),
            goalTrends = goalTrendDao.getAllTrendsList(),
            userFeedback = feedbackDao.getAllFeedbackList(),
            importBatches = importBatchDao.getAllBatchesList()
        )
    }

    fun exportFullDatabaseJson(
        transactions: List<TransactionEntity>,
        accounts: List<AccountEntity>,
        budgets: List<BudgetEntity>,
        goals: List<GoalEntity>,
        habits: List<HabitEntity>,
        notes: List<JournalNoteEntity>,
        categories: List<CustomCategoryEntity>,
        allocationGroups: List<AllocationGroupEntity>,
        rateGuides: List<TransferRateGuideEntity>,
        nextExpenses: List<NextExpenseEntity> = emptyList(),
        allocationBuckets: List<AllocationBucketEntity> = emptyList(),
        allocationSubdivisions: List<AllocationSubdivisionEntity> = emptyList(),
        goalSubTasks: List<GoalSubTaskEntity> = emptyList(),
        goalTrends: List<GoalTrendEntity> = emptyList(),
        userFeedback: List<UserFeedbackEntity> = emptyList(),
        importBatches: List<ImportBatchEntity> = emptyList()
    ): String {
        val root = JSONObject()
        root.put("app", "GFinance")
        root.put("version", 4)
        root.put("backupDateMillis", System.currentTimeMillis())
        root.put("signature", "#GFINANCE_BACKUP_SIG")
        root.put("description", "Complete 16-Table Financial Database GFinance Backup")

        // 1. Transactions (all columns)
        val txArray = JSONArray()
        transactions.forEach { t ->
            val obj = JSONObject()
            obj.put("id", t.id)
            obj.put("title", t.title)
            obj.put("amount", t.amount)
            obj.put("currency", t.currency)
            obj.put("type", t.type)
            obj.put("category", t.category)
            obj.put("subcategory", t.subcategory)
            obj.put("dateMillis", t.dateMillis)
            obj.put("notes", t.notes)
            obj.put("rawSharedText", t.rawSharedText ?: JSONObject.NULL)
            obj.put("isAutoParsed", t.isAutoParsed)
            obj.put("fromAccountId", t.fromAccountId ?: JSONObject.NULL)
            obj.put("toAccountId", t.toAccountId ?: JSONObject.NULL)
            obj.put("transferRateOrFee", t.transferRateOrFee)
            obj.put("accountId", t.accountId ?: JSONObject.NULL)
            obj.put("categoryId", t.categoryId ?: JSONObject.NULL)
            obj.put("status", t.status)
            obj.put("sourceId", t.sourceId ?: JSONObject.NULL)
            obj.put("createdAt", t.createdAt)
            obj.put("updatedAt", t.updatedAt)
            obj.put("receiptPath", t.receiptPath ?: JSONObject.NULL)
            obj.put("needsCheck", t.needsCheck)
            obj.put("checkNote", t.checkNote)
            obj.put("referenceCode", t.referenceCode)
            obj.put("provider", t.provider)
            obj.put("balanceAfter", t.balanceAfter ?: JSONObject.NULL)
            obj.put("balanceGap", t.balanceGap ?: JSONObject.NULL)
            obj.put("counterpartyName", t.counterpartyName)
            obj.put("counterpartyNumber", t.counterpartyNumber)
            obj.put("possibleDuplicateOf", t.possibleDuplicateOf ?: JSONObject.NULL)
            obj.put("confidence", t.confidence)
            obj.put("groupId", t.groupId ?: JSONObject.NULL)
            obj.put("importBatchId", t.importBatchId ?: JSONObject.NULL)
            txArray.put(obj)
        }
        root.put("transactions", txArray)

        // 2. Accounts (all columns)
        val accArray = JSONArray()
        accounts.forEach { a ->
            val obj = JSONObject()
            obj.put("id", a.id)
            obj.put("name", a.name)
            obj.put("type", a.type)
            obj.put("group", a.group)
            obj.put("currency", a.currency)
            obj.put("initialBalance", a.initialBalance)
            obj.put("currentBalance", a.currentBalance)
            obj.put("colorHex", a.colorHex)
            obj.put("isHidden", a.isHidden)
            obj.put("isExcludedFromWealth", a.isExcludedFromWealth)
            obj.put("groupId", a.groupId ?: JSONObject.NULL)
            obj.put("currencyId", a.currencyId)
            obj.put("openingBalance", a.openingBalance)
            obj.put("isActive", a.isActive)
            obj.put("icon", a.icon)
            obj.put("description", a.description)
            obj.put("createdAt", a.createdAt)
            obj.put("updatedAt", a.updatedAt)
            obj.put("sourceId", a.sourceId ?: JSONObject.NULL)
            obj.put("phoneNumbersCsv", a.phoneNumbersCsv)
            obj.put("accountNumbersCsv", a.accountNumbersCsv)
            obj.put("smsSenderIdsCsv", a.smsSenderIdsCsv)
            accArray.put(obj)
        }
        root.put("accounts", accArray)

        // 3. Budgets
        val budgetArray = JSONArray()
        budgets.forEach { b ->
            val obj = JSONObject()
            obj.put("id", b.id)
            obj.put("category", b.category)
            obj.put("subcategory", b.subcategory)
            obj.put("monthlyLimit", b.monthlyLimit)
            obj.put("monthYearKey", b.monthYearKey)
            obj.put("alertThresholdPercent", b.alertThresholdPercent)
            budgetArray.put(obj)
        }
        root.put("budgets", budgetArray)

        // 4. Goals (all columns)
        val goalArray = JSONArray()
        goals.forEach { g ->
            val obj = JSONObject()
            obj.put("id", g.id)
            obj.put("title", g.title)
            obj.put("targetAmount", g.targetAmount)
            obj.put("currentAmount", g.currentAmount)
            obj.put("targetDateMillis", g.targetDateMillis)
            obj.put("type", g.type)
            obj.put("period", g.period)
            obj.put("notes", g.notes)
            obj.put("isAchieved", g.isAchieved)
            obj.put("createdAtMillis", g.createdAtMillis)
            obj.put("linkedAccountId", g.linkedAccountId ?: JSONObject.NULL)
            goalArray.put(obj)
        }
        root.put("goals", goalArray)

        // 5. Goal Sub-Tasks
        val goalSubTaskArray = JSONArray()
        goalSubTasks.forEach { st ->
            val obj = JSONObject()
            obj.put("id", st.id)
            obj.put("goalId", st.goalId)
            obj.put("title", st.title)
            obj.put("isCompleted", st.isCompleted)
            obj.put("targetAmount", st.targetAmount)
            obj.put("createdAtMillis", st.createdAtMillis)
            goalSubTaskArray.put(obj)
        }
        root.put("goalSubTasks", goalSubTaskArray)

        // 6. Goal Trends
        val goalTrendArray = JSONArray()
        goalTrends.forEach { tr ->
            val obj = JSONObject()
            obj.put("id", tr.id)
            obj.put("goalId", tr.goalId)
            obj.put("amountChange", tr.amountChange)
            obj.put("resultingAmount", tr.resultingAmount)
            obj.put("note", tr.note)
            obj.put("timestampMillis", tr.timestampMillis)
            goalTrendArray.put(obj)
        }
        root.put("goalTrends", goalTrendArray)

        // 7. Habits (all columns)
        val habitArray = JSONArray()
        habits.forEach { h ->
            val obj = JSONObject()
            obj.put("id", h.id)
            obj.put("title", h.title)
            obj.put("category", h.category)
            obj.put("targetDaysPerWeek", h.targetDaysPerWeek)
            obj.put("currentStreak", h.currentStreak)
            obj.put("bestStreak", h.bestStreak)
            obj.put("historyDates", h.historyDates)
            obj.put("lastCompletedDate", h.lastCompletedDate ?: JSONObject.NULL)
            obj.put("description", h.description)
            obj.put("colorHex", h.colorHex)
            obj.put("timeOfDay", h.timeOfDay)
            obj.put("frequency", h.frequency)
            obj.put("repsLabel", h.repsLabel)
            habitArray.put(obj)
        }
        root.put("habits", habitArray)

        // 8. Journal Notes
        val noteArray = JSONArray()
        notes.forEach { n ->
            val obj = JSONObject()
            obj.put("id", n.id)
            obj.put("title", n.title)
            obj.put("content", n.content)
            obj.put("tag", n.tag)
            obj.put("dueDateMillis", n.dueDateMillis ?: JSONObject.NULL)
            obj.put("reminderAmount", n.reminderAmount ?: JSONObject.NULL)
            obj.put("isCompleted", n.isCompleted)
            obj.put("linkedGoalId", n.linkedGoalId ?: JSONObject.NULL)
            obj.put("activityType", n.activityType)
            obj.put("timestampMillis", n.timestampMillis)
            noteArray.put(obj)
        }
        root.put("notes", noteArray)

        // 9. User Feedback
        val feedbackArray = JSONArray()
        userFeedback.forEach { fb ->
            val obj = JSONObject()
            obj.put("id", fb.id)
            obj.put("feedbackType", fb.feedbackType)
            obj.put("rating", fb.rating)
            obj.put("message", fb.message)
            obj.put("timestampMillis", fb.timestampMillis)
            feedbackArray.put(obj)
        }
        root.put("userFeedback", feedbackArray)

        // 10. Custom Categories
        val catArray = JSONArray()
        categories.forEach { c ->
            val obj = JSONObject()
            obj.put("id", c.id)
            obj.put("name", c.name)
            obj.put("type", c.type)
            obj.put("subcategoriesCsv", c.subcategoriesCsv)
            catArray.put(obj)
        }
        root.put("customCategories", catArray)

        // 11. Allocation Groups
        val groupArray = JSONArray()
        allocationGroups.forEach { grp ->
            val obj = JSONObject()
            obj.put("id", grp.id)
            obj.put("name", grp.name)
            obj.put("targetPercentage", grp.targetPercentage)
            obj.put("colorHex", grp.colorHex)
            obj.put("notes", grp.notes)
            groupArray.put(obj)
        }
        root.put("allocationGroups", groupArray)

        // 12. Allocation Subdivisions
        val subArray = JSONArray()
        allocationSubdivisions.forEach { sub ->
            val obj = JSONObject()
            obj.put("id", sub.id)
            obj.put("groupId", sub.groupId)
            obj.put("name", sub.name)
            obj.put("percentageOfGroup", sub.percentageOfGroup)
            obj.put("flatAmount", sub.flatAmount)
            obj.put("notes", sub.notes)
            subArray.put(obj)
        }
        root.put("allocationSubdivisions", subArray)

        // 13. Allocation Buckets
        val bucketArray = JSONArray()
        allocationBuckets.forEach { buck ->
            val obj = JSONObject()
            obj.put("id", buck.id)
            obj.put("name", buck.name)
            obj.put("mode", buck.mode)
            obj.put("value", buck.value)
            obj.put("notes", buck.notes)
            bucketArray.put(obj)
        }
        root.put("allocationBuckets", bucketArray)

        // 14. Transfer Rate Guides
        val guideArray = JSONArray()
        rateGuides.forEach { g ->
            val obj = JSONObject()
            obj.put("id", g.id)
            obj.put("title", g.title)
            obj.put("rawContent", g.rawContent)
            obj.put("aiSummary", g.aiSummary)
            obj.put("defaultFee", g.defaultFee)
            obj.put("percentageRate", g.percentageRate)
            guideArray.put(obj)
        }
        root.put("transferRateGuides", guideArray)

        // 15. Next Expenses
        val nextExpArray = JSONArray()
        nextExpenses.forEach { exp ->
            val obj = JSONObject()
            obj.put("id", exp.id)
            obj.put("title", exp.title)
            obj.put("amount", exp.amount)
            obj.put("currency", exp.currency)
            obj.put("category", exp.category)
            obj.put("subcategory", exp.subcategory)
            obj.put("recurrenceType", exp.recurrenceType)
            obj.put("customIntervalDays", exp.customIntervalDays)
            obj.put("nextDueDateMillis", exp.nextDueDateMillis)
            obj.put("lastPaymentDateMillis", exp.lastPaymentDateMillis ?: JSONObject.NULL)
            obj.put("lastPaymentAmount", exp.lastPaymentAmount ?: JSONObject.NULL)
            obj.put("isAddedToReminders", exp.isAddedToReminders)
            obj.put("linkedReminderId", exp.linkedReminderId ?: JSONObject.NULL)
            obj.put("notes", exp.notes)
            obj.put("isPaid", exp.isPaid)
            obj.put("createdAtMillis", exp.createdAtMillis)
            nextExpArray.put(obj)
        }
        root.put("nextExpenses", nextExpArray)

        // 16. Import Batches
        val importBatchArray = JSONArray()
        importBatches.forEach { batch ->
            val obj = JSONObject()
            obj.put("id", batch.id)
            obj.put("batchUuid", batch.batchUuid)
            obj.put("fileName", batch.fileName)
            obj.put("fileFormat", batch.fileFormat)
            obj.put("fileSizeBytes", batch.fileSizeBytes)
            obj.put("fileSha256", batch.fileSha256)
            obj.put("importedAtMillis", batch.importedAtMillis)
            obj.put("totalRowsRead", batch.totalRowsRead)
            obj.put("importedCount", batch.importedCount)
            obj.put("expensesCount", batch.expensesCount)
            obj.put("incomeCount", batch.incomeCount)
            obj.put("transfersCount", batch.transfersCount)
            obj.put("skippedCount", batch.skippedCount)
            obj.put("duplicatesSkippedCount", batch.duplicatesSkippedCount)
            obj.put("accountsCreatedCount", batch.accountsCreatedCount)
            obj.put("categoriesCreatedCount", batch.categoriesCreatedCount)
            obj.put("subcategoriesCreatedCount", batch.subcategoriesCreatedCount)
            obj.put("status", batch.status)
            obj.put("notes", batch.notes)
            importBatchArray.put(obj)
        }
        root.put("importBatches", importBatchArray)

        return root.toString()
    }

    /**
     * Atomically imports all 16 Room tables inside a single database transaction.
     *
     * - [replaceMode] = true: clears existing tables inside the transaction (so any parse/insert
     *   failure rolls back atomically) and restores exact primary keys & relationships.
     * - [replaceMode] = false (Merge mode): inserts with `id = 0` and remaps foreign keys across
     *   accounts, goals, allocation groups, and notes so existing local rows are never overwritten.
     */
    suspend fun importFullDatabaseJson(jsonString: String, replaceMode: Boolean = false): Int =
        withContext(Dispatchers.IO) {
            importFullDatabaseJsonObject(JSONObject(jsonString), replaceMode)
        }

    private suspend fun importFullDatabaseJsonObject(root: JSONObject, replaceMode: Boolean): Int {
        return database.withTransaction {
            if (replaceMode) {
                database.clearAllTables()
            }

            var totalRestored = 0
            val accountIdMap = mutableMapOf<Long, Long>()
            val goalIdMap = mutableMapOf<Long, Long>()
            val allocationGroupIdMap = mutableMapOf<Long, Long>()
            val noteIdMap = mutableMapOf<Long, Long>()

            // Track valid parent IDs to avoid FK constraint crashes on orphaned child rows
            val validGoalIds = mutableSetOf<Long>()
            val validAllocationGroupIds = mutableSetOf<Long>()
            if (!replaceMode) {
                goalDao.getAllGoalsList().forEach { validGoalIds.add(it.id) }
                (allocationGroupDao.getAllGroups().firstOrNull() ?: emptyList()).forEach {
                    validAllocationGroupIds.add(it.id)
                }
            }

            fun optNullableLong(obj: JSONObject, key: String): Long? {
                return if (!obj.has(key) || obj.isNull(key)) null else obj.optLong(key)
            }

            fun optNullableString(obj: JSONObject, key: String): String? {
                return if (!obj.has(key) || obj.isNull(key)) null else obj.optString(key)
            }

            fun remapId(original: Long?, map: Map<Long, Long>): Long? {
                if (original == null) return null
                return if (replaceMode) original else map[original] ?: original
            }

            // 1. Import Accounts
            if (root.has("accounts")) {
                val accArray = root.getJSONArray("accounts")
                for (i in 0 until accArray.length()) {
                    val obj = accArray.getJSONObject(i)
                    val oldId = obj.optLong("id", 0L)
                    val currency = obj.optString("currency", "TZS")
                    val initialBal = obj.optDouble("initialBalance", 0.0)
                    val isHidden = obj.optBoolean("isHidden", false)
                    val now = System.currentTimeMillis()
                    val account = AccountEntity(
                        id = if (replaceMode) oldId else 0L,
                        name = obj.getString("name"),
                        type = obj.optString("type", "CHECKING"),
                        group = obj.optString("group", "Banks"),
                        currency = currency,
                        initialBalance = initialBal,
                        currentBalance = obj.optDouble("currentBalance", initialBal),
                        colorHex = obj.optString("colorHex", "#1E3A8A"),
                        isHidden = isHidden,
                        isExcludedFromWealth = obj.optBoolean("isExcludedFromWealth", false),
                        groupId = optNullableLong(obj, "groupId"),
                        currencyId = obj.optString("currencyId", currency),
                        openingBalance = obj.optDouble("openingBalance", initialBal),
                        isActive = obj.optBoolean("isActive", !isHidden),
                        icon = obj.optString("icon", ""),
                        description = obj.optString("description", ""),
                        createdAt = obj.optLong("createdAt", now),
                        updatedAt = obj.optLong("updatedAt", now),
                        sourceId = optNullableString(obj, "sourceId"),
                        phoneNumbersCsv = obj.optString("phoneNumbersCsv", ""),
                        accountNumbersCsv = obj.optString("accountNumbersCsv", ""),
                        smsSenderIdsCsv = obj.optString("smsSenderIdsCsv", "")
                    )
                    val insertedId = accountDao.insertAccount(account)
                    if (oldId > 0L) accountIdMap[oldId] = insertedId
                    totalRestored++
                }
            }

            // 2. Import Transactions
            if (root.has("transactions")) {
                val txArray = root.getJSONArray("transactions")
                val txList = mutableListOf<TransactionEntity>()
                for (i in 0 until txArray.length()) {
                    val obj = txArray.getJSONObject(i)
                    val oldId = obj.optLong("id", 0L)
                    val fromAcc = remapId(optNullableLong(obj, "fromAccountId"), accountIdMap)
                    val toAcc = remapId(optNullableLong(obj, "toAccountId"), accountIdMap)
                    val accId = remapId(optNullableLong(obj, "accountId"), accountIdMap) ?: fromAcc
                    val dateMillis = obj.optLong("dateMillis", System.currentTimeMillis())
                    txList.add(
                        TransactionEntity(
                            id = if (replaceMode) oldId else 0L,
                            title = obj.getString("title"),
                            amount = obj.getDouble("amount"),
                            currency = obj.optString("currency", "USD"),
                            type = obj.optString("type", "EXPENSE"),
                            category = obj.optString("category", "Other"),
                            subcategory = obj.optString("subcategory", ""),
                            dateMillis = dateMillis,
                            notes = obj.optString("notes", ""),
                            rawSharedText = optNullableString(obj, "rawSharedText"),
                            isAutoParsed = obj.optBoolean("isAutoParsed", false),
                            fromAccountId = fromAcc,
                            toAccountId = toAcc,
                            transferRateOrFee = obj.optDouble("transferRateOrFee", 0.0),
                            accountId = accId,
                            categoryId = optNullableLong(obj, "categoryId"),
                            status = obj.optString("status", "COMPLETED"),
                            sourceId = optNullableString(obj, "sourceId"),
                            createdAt = obj.optLong("createdAt", dateMillis),
                            updatedAt = obj.optLong("updatedAt", dateMillis),
                            receiptPath = optNullableString(obj, "receiptPath")?.ifBlank { null },
                            needsCheck = obj.optBoolean("needsCheck", false),
                            checkNote = obj.optString("checkNote", ""),
                            referenceCode = obj.optString("referenceCode", ""),
                            provider = obj.optString("provider", ""),
                            balanceAfter = if (!obj.has("balanceAfter") || obj.isNull("balanceAfter")) null else obj.optDouble("balanceAfter"),
                            balanceGap = if (!obj.has("balanceGap") || obj.isNull("balanceGap")) null else obj.optDouble("balanceGap"),
                            counterpartyName = obj.optString("counterpartyName", ""),
                            counterpartyNumber = obj.optString("counterpartyNumber", ""),
                            possibleDuplicateOf = optNullableLong(obj, "possibleDuplicateOf"),
                            confidence = obj.optDouble("confidence", 1.0),
                            groupId = optNullableString(obj, "groupId")?.ifBlank { null },
                            importBatchId = optNullableString(obj, "importBatchId")?.ifBlank { null }
                        )
                    )
                    totalRestored++
                }
                if (txList.isNotEmpty()) {
                    txList.chunked(500).forEach { chunk ->
                        transactionDao.insertTransactions(chunk)
                    }
                }
            }

            // 3. Import Budgets
            if (root.has("budgets")) {
                val budgetArray = root.getJSONArray("budgets")
                for (i in 0 until budgetArray.length()) {
                    val obj = budgetArray.getJSONObject(i)
                    budgetDao.insertBudget(
                        BudgetEntity(
                            id = if (replaceMode) obj.optLong("id", 0L) else 0L,
                            category = obj.getString("category"),
                            subcategory = obj.optString("subcategory", ""),
                            monthlyLimit = obj.getDouble("monthlyLimit"),
                            monthYearKey = obj.optString("monthYearKey", "2026-09"),
                            alertThresholdPercent = obj.optInt("alertThresholdPercent", 80)
                        )
                    )
                    totalRestored++
                }
            }

            // 4. Import Goals
            if (root.has("goals")) {
                val goalArray = root.getJSONArray("goals")
                for (i in 0 until goalArray.length()) {
                    val obj = goalArray.getJSONObject(i)
                    val oldId = obj.optLong("id", 0L)
                    val linkedAcc = remapId(optNullableLong(obj, "linkedAccountId"), accountIdMap)
                    val insertedId = goalDao.insertGoal(
                        GoalEntity(
                            id = if (replaceMode) oldId else 0L,
                            title = obj.getString("title"),
                            targetAmount = obj.getDouble("targetAmount"),
                            currentAmount = obj.optDouble("currentAmount", 0.0),
                            targetDateMillis = obj.optLong("targetDateMillis", System.currentTimeMillis() + 86400000L * 180),
                            type = obj.optString("type", "SAVINGS"),
                            period = obj.optString("period", "MONTHLY"),
                            notes = obj.optString("notes", ""),
                            isAchieved = obj.optBoolean("isAchieved", false),
                            createdAtMillis = obj.optLong("createdAtMillis", System.currentTimeMillis()),
                            linkedAccountId = linkedAcc
                        )
                    )
                    if (oldId > 0L) goalIdMap[oldId] = insertedId
                    validGoalIds.add(insertedId)
                    totalRestored++
                }
            }

            // 5. Import Goal Sub-Tasks (skip orphaned rows whose parent goal does not exist)
            if (root.has("goalSubTasks")) {
                val subTaskArray = root.getJSONArray("goalSubTasks")
                for (i in 0 until subTaskArray.length()) {
                    val obj = subTaskArray.getJSONObject(i)
                    val mappedGoalId = remapId(obj.optLong("goalId", 0L), goalIdMap) ?: obj.optLong("goalId", 0L)
                    if (mappedGoalId !in validGoalIds) continue
                    goalSubTaskDao.insertSubTask(
                        GoalSubTaskEntity(
                            id = if (replaceMode) obj.optLong("id", 0L) else 0L,
                            goalId = mappedGoalId,
                            title = obj.getString("title"),
                            isCompleted = obj.optBoolean("isCompleted", false),
                            targetAmount = obj.optDouble("targetAmount", 0.0),
                            createdAtMillis = obj.optLong("createdAtMillis", System.currentTimeMillis())
                        )
                    )
                    totalRestored++
                }
            }

            // 6. Import Goal Trends (skip orphaned rows whose parent goal does not exist)
            if (root.has("goalTrends")) {
                val trendArray = root.getJSONArray("goalTrends")
                for (i in 0 until trendArray.length()) {
                    val obj = trendArray.getJSONObject(i)
                    val mappedGoalId = remapId(obj.optLong("goalId", 0L), goalIdMap) ?: obj.optLong("goalId", 0L)
                    if (mappedGoalId !in validGoalIds) continue
                    goalTrendDao.insertTrend(
                        GoalTrendEntity(
                            id = if (replaceMode) obj.optLong("id", 0L) else 0L,
                            goalId = mappedGoalId,
                            amountChange = obj.optDouble("amountChange", 0.0),
                            resultingAmount = obj.optDouble("resultingAmount", 0.0),
                            note = obj.optString("note", ""),
                            timestampMillis = obj.optLong("timestampMillis", System.currentTimeMillis())
                        )
                    )
                    totalRestored++
                }
            }

            // 7. Import Habits
            if (root.has("habits")) {
                val habitArray = root.getJSONArray("habits")
                for (i in 0 until habitArray.length()) {
                    val obj = habitArray.getJSONObject(i)
                    habitDao.insertHabit(
                        HabitEntity(
                            id = if (replaceMode) obj.optLong("id", 0L) else 0L,
                            title = obj.getString("title"),
                            category = obj.optString("category", "FINANCIAL"),
                            targetDaysPerWeek = obj.optInt("targetDaysPerWeek", 5),
                            currentStreak = obj.optInt("currentStreak", 0),
                            bestStreak = obj.optInt("bestStreak", 0),
                            historyDates = obj.optString("historyDates", ""),
                            lastCompletedDate = optNullableString(obj, "lastCompletedDate"),
                            description = obj.optString("description", ""),
                            colorHex = obj.optString("colorHex", "#1E78FF"),
                            timeOfDay = obj.optString("timeOfDay", "ANYTIME"),
                            frequency = obj.optString("frequency", "EVERYDAY"),
                            repsLabel = obj.optString("repsLabel", "1 REP")
                        )
                    )
                    totalRestored++
                }
            }

            // 8. Import Notes
            val notesKey = when {
                root.has("notes") -> "notes"
                root.has("journalNotes") -> "journalNotes"
                else -> null
            }
            if (notesKey != null) {
                val noteArray = root.getJSONArray(notesKey)
                for (i in 0 until noteArray.length()) {
                    val obj = noteArray.getJSONObject(i)
                    val oldId = obj.optLong("id", 0L)
                    val dueDate = optNullableLong(obj, "dueDateMillis")
                    val reminderAmt = if (!obj.has("reminderAmount") || obj.isNull("reminderAmount")) null else obj.optDouble("reminderAmount")
                    val linkedGoal = remapId(optNullableLong(obj, "linkedGoalId"), goalIdMap)
                    val insertedId = noteDao.insertNote(
                        JournalNoteEntity(
                            id = if (replaceMode) oldId else 0L,
                            title = obj.getString("title"),
                            content = obj.optString("content", ""),
                            tag = obj.optString("tag", "NOTE"),
                            dueDateMillis = dueDate,
                            reminderAmount = reminderAmt,
                            isCompleted = obj.optBoolean("isCompleted", false),
                            linkedGoalId = linkedGoal,
                            activityType = obj.optString("activityType", "EXPENSE"),
                            timestampMillis = obj.optLong("timestampMillis", System.currentTimeMillis())
                        )
                    )
                    if (oldId > 0L) noteIdMap[oldId] = insertedId
                    totalRestored++
                }
            }

            // 9. Import User Feedback
            if (root.has("userFeedback")) {
                val feedbackArray = root.getJSONArray("userFeedback")
                for (i in 0 until feedbackArray.length()) {
                    val obj = feedbackArray.getJSONObject(i)
                    feedbackDao.insertFeedback(
                        UserFeedbackEntity(
                            id = if (replaceMode) obj.optLong("id", 0L) else 0L,
                            feedbackType = obj.optString("feedbackType", "FEATURE_REQUEST"),
                            rating = obj.optInt("rating", 5),
                            message = obj.optString("message", ""),
                            timestampMillis = obj.optLong("timestampMillis", System.currentTimeMillis())
                        )
                    )
                    totalRestored++
                }
            }

            // 10. Import Custom Categories
            if (root.has("customCategories")) {
                val catArray = root.getJSONArray("customCategories")
                for (i in 0 until catArray.length()) {
                    val obj = catArray.getJSONObject(i)
                    customCategoryDao.insertCategory(
                        CustomCategoryEntity(
                            id = if (replaceMode) obj.optLong("id", 0L) else 0L,
                            name = obj.getString("name"),
                            type = obj.optString("type", "EXPENSE"),
                            subcategoriesCsv = obj.optString("subcategoriesCsv", "")
                        )
                    )
                    totalRestored++
                }
            }

            // 11. Import Allocation Groups
            if (root.has("allocationGroups")) {
                val groupArray = root.getJSONArray("allocationGroups")
                for (i in 0 until groupArray.length()) {
                    val obj = groupArray.getJSONObject(i)
                    val oldId = obj.optLong("id", 0L)
                    val insertedId = allocationGroupDao.insertGroup(
                        AllocationGroupEntity(
                            id = if (replaceMode) oldId else 0L,
                            name = obj.getString("name"),
                            targetPercentage = obj.optDouble("targetPercentage", 0.0),
                            colorHex = obj.optString("colorHex", "#047857"),
                            notes = obj.optString("notes", "")
                        )
                    )
                    if (oldId > 0L) allocationGroupIdMap[oldId] = insertedId
                    validAllocationGroupIds.add(insertedId)
                    totalRestored++
                }
            }

            // 12. Import Allocation Subdivisions (skip orphaned rows whose parent group does not exist)
            if (root.has("allocationSubdivisions")) {
                val subArray = root.getJSONArray("allocationSubdivisions")
                for (i in 0 until subArray.length()) {
                    val obj = subArray.getJSONObject(i)
                    val oldGroupId = obj.optLong("groupId", 1L)
                    val mappedGroupId = remapId(oldGroupId, allocationGroupIdMap) ?: oldGroupId
                    if (mappedGroupId !in validAllocationGroupIds) continue
                    allocationSubdivisionDao.insertSubdivision(
                        AllocationSubdivisionEntity(
                            id = if (replaceMode) obj.optLong("id", 0L) else 0L,
                            groupId = mappedGroupId,
                            name = obj.getString("name"),
                            percentageOfGroup = obj.optDouble("percentageOfGroup", 0.0),
                            flatAmount = obj.optDouble("flatAmount", 0.0),
                            notes = obj.optString("notes", "")
                        )
                    )
                    totalRestored++
                }
            }

            // 13. Import Allocation Buckets
            if (root.has("allocationBuckets")) {
                val buckArray = root.getJSONArray("allocationBuckets")
                for (i in 0 until buckArray.length()) {
                    val obj = buckArray.getJSONObject(i)
                    allocationBucketDao.insertBucket(
                        AllocationBucketEntity(
                            id = if (replaceMode) obj.optLong("id", 0L) else 0L,
                            name = obj.getString("name"),
                            mode = obj.optString("mode", "PERCENTAGE"),
                            value = obj.optDouble("value", 0.0),
                            notes = obj.optString("notes", "")
                        )
                    )
                    totalRestored++
                }
            }

            // 14. Import Transfer Rate Guides
            if (root.has("transferRateGuides")) {
                val guideArray = root.getJSONArray("transferRateGuides")
                for (i in 0 until guideArray.length()) {
                    val obj = guideArray.getJSONObject(i)
                    transferRateGuideDao.insertGuide(
                        TransferRateGuideEntity(
                            id = if (replaceMode) obj.optLong("id", 0L) else 0L,
                            title = obj.getString("title"),
                            rawContent = obj.optString("rawContent", ""),
                            aiSummary = obj.optString("aiSummary", ""),
                            defaultFee = obj.optDouble("defaultFee", 0.0),
                            percentageRate = obj.optDouble("percentageRate", 0.0)
                        )
                    )
                    totalRestored++
                }
            }

            // 15. Import Next Expenses
            if (root.has("nextExpenses")) {
                val nextExpArray = root.getJSONArray("nextExpenses")
                for (i in 0 until nextExpArray.length()) {
                    val obj = nextExpArray.getJSONObject(i)
                    nextExpenseDao.insertNextExpense(
                        NextExpenseEntity(
                            id = if (replaceMode) obj.optLong("id", 0L) else 0L,
                            title = obj.getString("title"),
                            amount = obj.optDouble("amount", 0.0),
                            currency = obj.optString("currency", "TZS"),
                            category = obj.optString("category", "General"),
                            subcategory = obj.optString("subcategory", ""),
                            recurrenceType = obj.optString("recurrenceType", "MONTHLY"),
                            customIntervalDays = obj.optInt("customIntervalDays", 30),
                            nextDueDateMillis = obj.optLong("nextDueDateMillis", System.currentTimeMillis()),
                            lastPaymentDateMillis = optNullableLong(obj, "lastPaymentDateMillis"),
                            lastPaymentAmount = if (!obj.has("lastPaymentAmount") || obj.isNull("lastPaymentAmount")) null else obj.optDouble("lastPaymentAmount"),
                            isAddedToReminders = obj.optBoolean("isAddedToReminders", false),
                            linkedReminderId = remapId(optNullableLong(obj, "linkedReminderId"), noteIdMap),
                            notes = obj.optString("notes", ""),
                            isPaid = obj.optBoolean("isPaid", false),
                            createdAtMillis = obj.optLong("createdAtMillis", System.currentTimeMillis())
                        )
                    )
                    totalRestored++
                }
            }

            // 16. Import Batches
            val batchesKey = when {
                root.has("importBatches") -> "importBatches"
                root.has("import_batches") -> "import_batches"
                else -> null
            }
            if (batchesKey != null) {
                val batchArray = root.getJSONArray(batchesKey)
                for (i in 0 until batchArray.length()) {
                    val obj = batchArray.getJSONObject(i)
                    val batchUuid = obj.optString("batchUuid", "")
                    if (batchUuid.isBlank()) continue
                    importBatchDao.insertBatch(
                        ImportBatchEntity(
                            id = if (replaceMode) obj.optLong("id", 0L) else 0L,
                            batchUuid = batchUuid,
                            fileName = obj.optString("fileName", ""),
                            fileFormat = obj.optString("fileFormat", ""),
                            fileSizeBytes = obj.optLong("fileSizeBytes", 0L),
                            fileSha256 = obj.optString("fileSha256", ""),
                            importedAtMillis = obj.optLong("importedAtMillis", System.currentTimeMillis()),
                            totalRowsRead = obj.optInt("totalRowsRead", 0),
                            importedCount = obj.optInt("importedCount", 0),
                            expensesCount = obj.optInt("expensesCount", 0),
                            incomeCount = obj.optInt("incomeCount", 0),
                            transfersCount = obj.optInt("transfersCount", 0),
                            skippedCount = obj.optInt("skippedCount", 0),
                            duplicatesSkippedCount = obj.optInt("duplicatesSkippedCount", 0),
                            accountsCreatedCount = obj.optInt("accountsCreatedCount", 0),
                            categoriesCreatedCount = obj.optInt("categoriesCreatedCount", 0),
                            subcategoriesCreatedCount = obj.optInt("subcategoriesCreatedCount", 0),
                            status = obj.optString("status", "COMPLETED"),
                            notes = obj.optString("notes", "")
                        )
                    )
                    totalRestored++
                }
            }

            totalRestored
        }
    }

    /**
     * Executes atomic, transactional import of an external .mmbak file.
     * Maps accounts and categories without importing external application settings or metadata.
     */
    suspend fun executeMmbakImport(
        parsedData: com.example.domain.MmbakImportService.MmbakParsedData,
        accountMappings: List<com.example.domain.MmbakImportService.AccountMappingItem>,
        strategy: com.example.domain.MmbakImportService.DuplicateStrategy
    ): com.example.domain.MmbakImportService.MmbakImportReport = withContext(Dispatchers.IO) {
        var report: com.example.domain.MmbakImportService.MmbakImportReport? = null

        database.withTransaction {
            val existingAccounts = accountDao.getAllAccountsList().toMutableList()
            val existingTransactions = transactionDao.getAllTransactionsList()
            val existingCustomCats = customCategoryDao.getAllCategoriesList().toMutableList()

            // 1. Resolve Account Mappings: Source Account ID -> Destination Account ID
            val accountIdMap = mutableMapOf<Long, Long>()
            val newlyCreatedAccountSourceBalances = mutableMapOf<Long, Double>()
            var accountsLinked = 0
            var accountsCreated = 0

            accountMappings.forEach { mapping ->
                if (mapping.action == com.example.domain.MmbakImportService.AccountMappingAction.LINK_EXISTING && mapping.targetAccountId != null) {
                    accountIdMap[mapping.sourceAccount.sourceId] = mapping.targetAccountId!!
                    accountsLinked++
                } else {
                    // Create new account
                    val group = when {
                        mapping.sourceAccount.type == "CASH" -> "Cash"
                        mapping.sourceAccount.type == "SAVINGS" -> "Savings"
                        mapping.sourceAccount.type == "INVESTMENT" -> "Investments"
                        mapping.sourceAccount.name.contains("mpesa", ignoreCase = true) ||
                                mapping.sourceAccount.name.contains("airtel", ignoreCase = true) ||
                                mapping.sourceAccount.name.contains("tigo", ignoreCase = true) -> "Mobile Money"
                        else -> "Banks"
                    }
                    val newAcc = AccountEntity(
                        name = mapping.targetAccountName.ifBlank { mapping.sourceAccount.name },
                        type = mapping.sourceAccount.type,
                        group = group,
                        currency = mapping.sourceAccount.currency,
                        initialBalance = mapping.sourceAccount.balance,
                        currentBalance = mapping.sourceAccount.balance,
                        colorHex = when (group) {
                            "Cash" -> "#16A34A"
                            "Savings" -> "#0D9488"
                            "Investments" -> "#7C3AED"
                            "Mobile Money" -> "#D97706"
                            else -> "#1E3A8A"
                        }
                    )
                    val newId = accountDao.insertAccount(newAcc)
                    accountIdMap[mapping.sourceAccount.sourceId] = newId
                    newlyCreatedAccountSourceBalances[newId] = mapping.sourceAccount.balance
                    existingAccounts.add(newAcc.copy(id = newId))
                    accountsCreated++
                }
            }

            // Fallback for any source accounts not explicitly in mappings
            parsedData.accounts.forEach { src ->
                if (!accountIdMap.containsKey(src.sourceId)) {
                    val match = existingAccounts.find { it.name.trim().equals(src.name.trim(), ignoreCase = true) }
                    if (match != null) {
                        accountIdMap[src.sourceId] = match.id
                        accountsLinked++
                    } else {
                        val newAcc = AccountEntity(
                            name = src.name,
                            type = src.type,
                            group = "Banks",
                            currency = src.currency,
                            initialBalance = src.balance,
                            currentBalance = src.balance,
                            colorHex = "#1E3A8A"
                        )
                        val newId = accountDao.insertAccount(newAcc)
                        accountIdMap[src.sourceId] = newId
                        newlyCreatedAccountSourceBalances[newId] = src.balance
                        existingAccounts.add(newAcc.copy(id = newId))
                        accountsCreated++
                    }
                }
            }

            val accountsById = existingAccounts.associateBy { it.id }
            val defaultDestAccountId = existingAccounts.firstOrNull()?.id

            // 2. Resolve Categories & Subcategories (match by BOTH name and type)
            var categoriesLinked = 0
            var categoriesCreated = 0
            var subcategoriesCreated = 0

            parsedData.categories.forEach { srcCat ->
                val catName = srcCat.name.trim()
                val isExpense = srcCat.type.equals("EXPENSE", ignoreCase = true)
                val builtInCats = if (isExpense) com.example.domain.CategoryRegistry.expenseCategories else com.example.domain.CategoryRegistry.incomeCategories
                val inBuiltIn = builtInCats.keys.any { it.equals(catName, ignoreCase = true) }
                val matchCustom = existingCustomCats.find {
                    it.name.equals(catName, ignoreCase = true) && it.type.equals(srcCat.type, ignoreCase = true)
                }

                if (inBuiltIn || matchCustom != null) {
                    categoriesLinked++
                    val existingSubs = if (matchCustom != null) {
                        matchCustom.subcategoriesCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
                    } else {
                        com.example.domain.CategoryRegistry.getDefaultSubcategories(catName)
                    }

                    val missingSubs = srcCat.subcategories.filter { sub ->
                        !existingSubs.any { it.equals(sub, ignoreCase = true) }
                    }

                    if (missingSubs.isNotEmpty()) {
                        if (matchCustom != null) {
                            val combined = (existingSubs + missingSubs).distinct().joinToString(", ")
                            val updatedCustom = matchCustom.copy(subcategoriesCsv = combined)
                            customCategoryDao.updateCategory(updatedCustom)
                            val idx = existingCustomCats.indexOfFirst { it.id == matchCustom.id }
                            if (idx >= 0) existingCustomCats[idx] = updatedCustom
                        } else {
                            val newCustom = CustomCategoryEntity(
                                name = catName,
                                type = srcCat.type,
                                subcategoriesCsv = missingSubs.distinct().joinToString(", ")
                            )
                            val id = customCategoryDao.insertCategory(newCustom)
                            existingCustomCats.add(newCustom.copy(id = id))
                        }
                        subcategoriesCreated += missingSubs.size
                    }
                } else {
                    // Create new category
                    val newCustom = CustomCategoryEntity(
                        name = catName,
                        type = srcCat.type,
                        subcategoriesCsv = srcCat.subcategories.distinct().joinToString(", ")
                    )
                    val id = customCategoryDao.insertCategory(newCustom)
                    existingCustomCats.add(newCustom.copy(id = id))
                    categoriesCreated++
                    subcategoriesCreated += srcCat.subcategories.size
                }
            }

            // 3. Process Transactions & Reconstruct Transfers
            var incomeImported = 0
            var expensesImported = 0
            var transfersImported = 0
            var duplicatesSkipped = 0
            var notesImported = 0

            val existingDayBuckets = existingTransactions.groupBy { it.dateMillis / (1000 * 60 * 60 * 24) }
            val accountBalanceDeltas = mutableMapOf<Long, Double>()
            val toInsert = ArrayList<TransactionEntity>(parsedData.transactions.size)

            parsedData.transactions.forEach { tx ->
                // Duplicate check if strategy is SKIP_DUPLICATES or IMPORT_ONLY_NEW
                if (strategy != com.example.domain.MmbakImportService.DuplicateStrategy.IMPORT_ALL) {
                    val dayBucket = tx.dateMillis / (1000 * 60 * 60 * 24)
                    val candidates = existingDayBuckets[dayBucket]
                    val isDuplicate = candidates?.any { ex ->
                        kotlin.math.abs(ex.amount - tx.amount) < 0.01 &&
                                ex.type.equals(tx.type, ignoreCase = true) &&
                                (ex.category.equals(tx.categoryName, ignoreCase = true) ||
                                        ex.title.equals(tx.title, ignoreCase = true))
                    } ?: false

                    if (isDuplicate) {
                        duplicatesSkipped++
                        return@forEach
                    }
                }

                val mappedFromId = if (tx.sourceAccountId != null) accountIdMap[tx.sourceAccountId] ?: defaultDestAccountId else defaultDestAccountId
                val mappedToId = if (tx.targetAccountId != null) accountIdMap[tx.targetAccountId] else null

                val finalType = if (tx.isTransfer || tx.type == "TRANSFER" || mappedToId != null) "TRANSFER" else tx.type

                if (finalType == "TRANSFER" && mappedFromId != null && mappedFromId == mappedToId) {
                    return@forEach
                }

                val txFromId: Long?
                val txToId: Long?
                when (finalType) {
                    "INCOME" -> {
                        txFromId = null
                        txToId = mappedFromId
                    }
                    "TRANSFER" -> {
                        txFromId = mappedFromId
                        txToId = mappedToId
                    }
                    else -> {
                        txFromId = mappedFromId
                        txToId = null
                    }
                }

                val entity = TransactionEntity(
                    title = tx.title,
                    amount = tx.amount,
                    currency = tx.currency,
                    type = finalType,
                    category = tx.categoryName,
                    subcategory = tx.subcategoryName,
                    dateMillis = tx.dateMillis,
                    notes = tx.memo,
                    fromAccountId = txFromId,
                    toAccountId = txToId,
                    accountId = txFromId ?: txToId,
                    transferRateOrFee = tx.fee,
                    isAutoParsed = false,
                    rawSharedText = "Imported from MMBAK (${parsedData.fileName})"
                )

                toInsert.add(entity)

                if (tx.memo.isNotBlank()) notesImported++

                when (finalType) {
                    "INCOME" -> {
                        incomeImported++
                        if (txToId != null) {
                            val acc = accountsById[txToId]
                            val delta = if (acc != null) convertAmount(tx.amount, tx.currency, acc.currency) else tx.amount
                            accountBalanceDeltas[txToId] = accountBalanceDeltas.getOrDefault(txToId, 0.0) + delta
                        }
                    }
                    "TRANSFER" -> {
                        transfersImported++
                        if (txFromId != null) {
                            val fromAcc = accountsById[txFromId]
                            val debit = if (fromAcc != null) convertAmount(tx.amount + tx.fee, tx.currency, fromAcc.currency) else (tx.amount + tx.fee)
                            accountBalanceDeltas[txFromId] = accountBalanceDeltas.getOrDefault(txFromId, 0.0) - debit
                        }
                        if (txToId != null) {
                            val toAcc = accountsById[txToId]
                            val credit = if (toAcc != null) convertAmount(tx.amount, tx.currency, toAcc.currency) else tx.amount
                            accountBalanceDeltas[txToId] = accountBalanceDeltas.getOrDefault(txToId, 0.0) + credit
                        }
                    }
                    else -> {
                        expensesImported++
                        if (txFromId != null) {
                            val acc = accountsById[txFromId]
                            val debit = if (acc != null) convertAmount(tx.amount + tx.fee, tx.currency, acc.currency) else (tx.amount + tx.fee)
                            accountBalanceDeltas[txFromId] = accountBalanceDeltas.getOrDefault(txFromId, 0.0) - debit
                        }
                    }
                }
            }

            if (toInsert.isNotEmpty()) {
                toInsert.chunked(500).forEach { chunk ->
                    transactionDao.insertTransactions(chunk)
                }
            }

            // Apply account balance changes without double-counting newly created accounts:
            // Newly created accounts already reflect imported transactions in src.balance,
            // so set initialBalance = src.balance - delta and keep currentBalance = src.balance.
            newlyCreatedAccountSourceBalances.forEach { (accId, srcBalance) ->
                val delta = accountBalanceDeltas.getOrDefault(accId, 0.0)
                val acc = accountDao.getAccountById(accId)
                if (acc != null) {
                    val adjustedInitial = srcBalance - delta
                    accountDao.updateAccount(
                        acc.copy(
                            initialBalance = adjustedInitial,
                            openingBalance = adjustedInitial,
                            currentBalance = srcBalance
                        )
                    )
                }
            }
            accountBalanceDeltas.forEach { (accId, delta) ->
                if (!newlyCreatedAccountSourceBalances.containsKey(accId)) {
                    val acc = accountDao.getAccountById(accId)
                    if (acc != null) {
                        accountDao.updateBalance(accId, acc.currentBalance + delta)
                    }
                }
            }

            report = com.example.domain.MmbakImportService.MmbakImportReport(
                accountsLinked = accountsLinked,
                accountsCreated = accountsCreated,
                categoriesLinked = categoriesLinked,
                categoriesCreated = categoriesCreated,
                subcategoriesCreated = subcategoriesCreated,
                incomeImported = incomeImported,
                expensesImported = expensesImported,
                transfersImported = transfersImported,
                duplicatesSkipped = duplicatesSkipped,
                notesImported = notesImported
            )
        }

        report ?: com.example.domain.MmbakImportService.MmbakImportReport(
            0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, listOf("Import failed.")
        )
    }

    /**
     * Creates a complete, versioned local backup of OUR application data and settings.
     * Avoids double-parsing [dataJsonString] and emits compact JSON to prevent heap spikes.
     */
    suspend fun createCompleteLocalBackup(
        dataJsonString: String,
        baseCurrency: String,
        appMode: String,
        languageCode: String,
        evaluatorIncome: Double,
        isManualEvaluator: Boolean,
        dashboardPrefsJson: JSONObject? = null,
        driveConfigJson: JSONObject? = null,
        pinnedRuleId: Long? = null,
        customFrameworksJson: JSONArray? = null,
        appearanceLayoutJson: JSONObject? = null,
        tariffFeeSettingsJson: JSONObject? = null,
        tariffSchedulesJson: JSONArray? = null
    ): String = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val settingsObj = JSONObject()
        settingsObj.put("baseCurrency", baseCurrency)
        settingsObj.put("appMode", appMode)
        settingsObj.put("selectedLanguageCode", languageCode)
        settingsObj.put("incomeEvaluatorAmount", evaluatorIncome)
        settingsObj.put("isUserCustomEvaluatorIncome", isManualEvaluator)
        if (dashboardPrefsJson != null) settingsObj.put("dashboardPreferences", dashboardPrefsJson)
        if (driveConfigJson != null) settingsObj.put("googleDriveConfig", driveConfigJson)
        if (pinnedRuleId != null && pinnedRuleId > 0) settingsObj.put("pinnedRuleId", pinnedRuleId)
        if (customFrameworksJson != null) settingsObj.put("customFrameworks", customFrameworksJson)
        if (appearanceLayoutJson != null) settingsObj.put("appearanceLayoutConfig", appearanceLayoutJson)
        if (tariffFeeSettingsJson != null) settingsObj.put("tariffFeeSettings", tariffFeeSettingsJson)
        if (tariffSchedulesJson != null) settingsObj.put("tariffSchedules", tariffSchedulesJson)

        val metaObj = JSONObject()
        metaObj.put("app", "GFinance")
        metaObj.put("app_version", "1.0.0")
        metaObj.put("backup_format", com.example.domain.LocalBackupService.BACKUP_FORMAT_TAG)
        metaObj.put("backup_version", com.example.domain.LocalBackupService.CURRENT_BACKUP_VERSION)
        metaObj.put("signature", com.example.domain.LocalBackupService.BACKUP_SIGNATURE)
        metaObj.put("created_at_millis", now)
        metaObj.put("created_at_formatted", SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(now)))
        metaObj.put("settings", settingsObj)

        val trimmedData = dataJsonString.trim()
        if (trimmedData.startsWith("{") && trimmedData.endsWith("}")) {
            val metaStr = metaObj.toString()
            val sb = StringBuilder(metaStr.length + trimmedData.length + 12)
            sb.append(metaStr, 0, metaStr.length - 1)
            sb.append(",\"data\":")
            sb.append(trimmedData)
            sb.append('}')
            sb.toString()
        } else {
            metaObj.put("data", JSONObject(dataJsonString))
            metaObj.toString()
        }
    }

    /**
     * Restores complete local backup of our application with Replace or Merge option atomically.
     * Passes parsed JSONObject directly without re-serializing and re-parsing.
     */
    suspend fun restoreCompleteLocalBackup(
        backupJson: String,
        replaceMode: Boolean
    ): Pair<Int, JSONObject> = withContext(Dispatchers.IO) {
        val root = JSONObject(backupJson)
        val dataObj = if (root.has("data")) root.getJSONObject("data") else root
        val settingsObj = root.optJSONObject("settings") ?: JSONObject()

        val restoredCount = importFullDatabaseJsonObject(dataObj, replaceMode = replaceMode)
        Pair(restoredCount, settingsObj)
    }

    // =========================================================================
    // INTELLIGENT 8-STAGE FINANCIAL DATA IMPORT & ATOMIC COMMIT / ROLLBACK
    // =========================================================================

    data class IntelligentImportCommitOutput(
        val report: com.example.domain.importer.ImportExecutionReport,
        val learnedAccountMappings: Map<String, Long>,
        val learnedCategoryMappings: Map<String, String>
    )

    /**
     * Atomically commits all user-approved drafts and reconciliation decisions in a single
     * Room transaction. If any error occurs, all database changes roll back completely.
     */
    suspend fun executeIntelligentImport(
        metadata: com.example.domain.importer.ImportFileMetadata,
        drafts: List<com.example.domain.importer.ImportTransactionDraft>,
        reconciliation: com.example.domain.importer.ReconciliationState,
        defaultCurrency: String = "TZS"
    ): IntelligentImportCommitOutput = withContext(Dispatchers.IO) {
        val batchUuid = "imp_${java.util.UUID.randomUUID().toString().take(12)}"
        val learnedAccounts = mutableMapOf<String, Long>()
        val learnedCategories = mutableMapOf<String, String>()

        val report = database.withTransaction {
            val existingAccounts = accountDao.getAllAccountsList().toMutableList()
            val accountsById = existingAccounts.associateBy { it.id }.toMutableMap()
            val existingCustomCats = customCategoryDao.getAllCategoriesList().toMutableList()

            // 1. Resolve & create accounts
            val sourceKeyToAccountId = mutableMapOf<String, Long>()
            var accountsLinked = 0
            var accountsCreated = 0

            for (item in reconciliation.accounts) {
                when (item.action) {
                    com.example.domain.importer.AccountReconciliationAction.USE_EXISTING -> {
                        val targetId = item.selectedExistingAccountId
                        if (targetId != null && accountsById.containsKey(targetId)) {
                            sourceKeyToAccountId[item.sourceKey] = targetId
                            learnedAccounts[item.sourceKey] = targetId
                            accountsLinked++
                        }
                    }
                    com.example.domain.importer.AccountReconciliationAction.CREATE_NEW -> {
                        val cleanName = com.example.domain.importer.ImportNormalizer.cleanDisplayName(item.newAccountName)
                            .ifBlank { item.sourceName }
                        // Prevent accidental duplicate creation if user entered an existing name
                        val alreadyExists = existingAccounts.firstOrNull {
                            it.name.trim().equals(cleanName, ignoreCase = true) &&
                                it.currency.equals(item.newAccountCurrency, ignoreCase = true)
                        }
                        if (alreadyExists != null) {
                            sourceKeyToAccountId[item.sourceKey] = alreadyExists.id
                            learnedAccounts[item.sourceKey] = alreadyExists.id
                            accountsLinked++
                        } else {
                            val colorHex = when (item.newAccountGroup) {
                                "Cash" -> "#16A34A"
                                "Savings" -> "#0D9488"
                                "Investments" -> "#7C3AED"
                                "Mobile Money" -> "#D97706"
                                else -> "#1E3A8A"
                            }
                            val newEntity = AccountEntity(
                                name = cleanName,
                                type = item.newAccountType.ifBlank { "CHECKING" },
                                group = item.newAccountGroup.ifBlank { "Banks" },
                                currency = item.newAccountCurrency.ifBlank { defaultCurrency },
                                initialBalance = item.newAccountOpeningBalance,
                                openingBalance = item.newAccountOpeningBalance,
                                currentBalance = item.newAccountOpeningBalance,
                                colorHex = colorHex,
                                description = item.sourceDescription,
                                sourceId = "import:$batchUuid:${item.sourceKey}"
                            )
                            val newId = accountDao.insertAccount(newEntity)
                            val persisted = newEntity.copy(id = newId)
                            existingAccounts.add(persisted)
                            accountsById[newId] = persisted
                            sourceKeyToAccountId[item.sourceKey] = newId
                            learnedAccounts[item.sourceKey] = newId
                            accountsCreated++
                        }
                    }
                    com.example.domain.importer.AccountReconciliationAction.SKIP -> {
                        // Rows tied to skipped accounts are excluded
                    }
                }
            }

            // 2. Resolve & create categories and subcategories (keeping EXPENSE & INCOME strictly separate!)
            var categoriesLinked = 0
            var categoriesCreated = 0
            var subcategoriesCreated = 0

            suspend fun ensureCategoryAndSubcategory(type: String, catName: String, subName: String) {
                val cleanCat = com.example.domain.importer.ImportNormalizer.cleanDisplayName(catName)
                val cleanSub = com.example.domain.importer.ImportNormalizer.cleanDisplayName(subName)
                if (cleanCat.isBlank()) return
                val normType = if (type.equals("INCOME", ignoreCase = true)) "INCOME" else "EXPENSE"
                val builtInMap = if (normType == "INCOME") CategoryRegistry.incomeCategories else CategoryRegistry.expenseCategories
                val builtInMatchKey = builtInMap.keys.firstOrNull { it.equals(cleanCat, ignoreCase = true) }
                val existingCustom = existingCustomCats.firstOrNull {
                    it.type.equals(normType, ignoreCase = true) && it.name.equals(cleanCat, ignoreCase = true)
                }

                if (builtInMatchKey == null && existingCustom == null) {
                    val entity = CustomCategoryEntity(
                        name = cleanCat,
                        type = normType,
                        subcategoriesCsv = cleanSub
                    )
                    val id = customCategoryDao.insertCategory(entity)
                    existingCustomCats.add(entity.copy(id = id))
                    categoriesCreated++
                    if (cleanSub.isNotBlank()) subcategoriesCreated++
                } else if (cleanSub.isNotBlank()) {
                    val builtInSubs = if (builtInMatchKey != null) builtInMap[builtInMatchKey].orEmpty() else emptyList()
                    val alreadyInBuiltIn = builtInSubs.any { it.equals(cleanSub, ignoreCase = true) }
                    if (!alreadyInBuiltIn) {
                        if (existingCustom != null) {
                            val currentSubs = existingCustom.subcategoriesCsv
                                .split(",")
                                .map { it.trim() }
                                .filter { it.isNotBlank() }
                            if (currentSubs.none { it.equals(cleanSub, ignoreCase = true) }) {
                                val updated = existingCustom.copy(
                                    subcategoriesCsv = (currentSubs + cleanSub).joinToString(", ")
                                )
                                customCategoryDao.updateCategory(updated)
                                val idx = existingCustomCats.indexOfFirst { it.id == existingCustom.id }
                                if (idx >= 0) existingCustomCats[idx] = updated
                                subcategoriesCreated++
                            }
                        } else {
                            val entity = CustomCategoryEntity(
                                name = builtInMatchKey ?: cleanCat,
                                type = normType,
                                subcategoriesCsv = cleanSub
                            )
                            val id = customCategoryDao.insertCategory(entity)
                            existingCustomCats.add(entity.copy(id = id))
                            subcategoriesCreated++
                        }
                    }
                }
            }

            (reconciliation.expenseCategories + reconciliation.incomeCategories).forEach { catItem ->
                when (catItem.action) {
                    com.example.domain.importer.CategoryReconciliationAction.USE_EXISTING -> {
                        val target = catItem.selectedExistingCategoryName
                        if (!target.isNullOrBlank()) {
                            learnedCategories["${catItem.categoryType}|${catItem.sourceKey}"] = target
                            categoriesLinked++
                        }
                    }
                    com.example.domain.importer.CategoryReconciliationAction.CREATE_NEW -> {
                        val target = catItem.newCategoryName.ifBlank { catItem.sourceName }
                        ensureCategoryAndSubcategory(catItem.categoryType, target, "")
                        learnedCategories["${catItem.categoryType}|${catItem.sourceKey}"] = target
                    }
                    else -> {}
                }
            }

            val allCatByKey = (reconciliation.expenseCategories + reconciliation.incomeCategories)
                .associateBy { "${it.categoryType}|${it.sourceKey}" }

            (reconciliation.expenseSubcategories + reconciliation.incomeSubcategories).forEach { subItem ->
                val parentItem = allCatByKey["${subItem.categoryType}|${subItem.parentSourceKey}"]
                val resolvedParent = when (parentItem?.action) {
                    com.example.domain.importer.CategoryReconciliationAction.USE_EXISTING ->
                        parentItem.selectedExistingCategoryName ?: subItem.parentSourceName
                    com.example.domain.importer.CategoryReconciliationAction.CREATE_NEW ->
                        parentItem.newCategoryName.ifBlank { subItem.parentSourceName }
                    else -> subItem.parentSourceName
                }
                if (subItem.action == com.example.domain.importer.CategoryReconciliationAction.CREATE_NEW) {
                    val targetSub = subItem.newSubcategoryName.ifBlank { subItem.sourceName }
                    ensureCategoryAndSubcategory(subItem.categoryType, resolvedParent, targetSub)
                }
            }

            // 3. Build & batch-insert TransactionEntity rows
            val fallbackAccountId = existingAccounts.firstOrNull()?.id
            val toInsert = ArrayList<TransactionEntity>(drafts.size)
            val balanceDeltaByAccId = mutableMapOf<Long, Double>()

            var expensesCount = 0
            var incomeCount = 0
            var transfersCount = 0
            var skippedCount = 0
            var duplicatesSkippedCount = 0

            val now = System.currentTimeMillis()

            for (draft in drafts) {
                if (!draft.isIncluded || draft.hasBlockingError) {
                    skippedCount++
                    if (draft.duplicateStatus != com.example.domain.importer.DuplicateStatus.NEW) {
                        duplicatesSkippedCount++
                    }
                    continue
                }

                val srcKey = com.example.domain.importer.ImportNormalizer.canonicalKey(draft.sourceAccountName)
                val dstKey = com.example.domain.importer.ImportNormalizer.canonicalKey(draft.sourceToAccountName)

                val resolvedFromId = draft.overrideAccountId ?: sourceKeyToAccountId[srcKey] ?: fallbackAccountId
                val resolvedToId = if (draft.type == "TRANSFER") {
                    draft.overrideToAccountId ?: sourceKeyToAccountId[dstKey]
                } else null

                // Safety check: if a transfer still lacks distinct endpoints, skip gracefully rather than corrupting
                if (draft.type == "TRANSFER" && (resolvedFromId == null || resolvedToId == null || resolvedFromId == resolvedToId)) {
                    skippedCount++
                    continue
                }

                val (finalCat, finalSub) = com.example.domain.importer.ImportReconciliationEngine
                    .resolveFinalCategoryAndSubcategory(draft, reconciliation)

                if (draft.type == "EXPENSE" || draft.type == "INCOME") {
                    ensureCategoryAndSubcategory(draft.type, finalCat, finalSub)
                }

                val txFromId: Long?
                val txToId: Long?
                when (draft.type) {
                    "INCOME" -> {
                        txFromId = null
                        txToId = resolvedFromId
                        incomeCount++
                    }
                    "TRANSFER" -> {
                        txFromId = resolvedFromId
                        txToId = resolvedToId
                        transfersCount++
                    }
                    "ADJUSTMENT" -> {
                        txFromId = null
                        txToId = resolvedFromId
                        incomeCount++
                    }
                    else -> {
                        txFromId = resolvedFromId
                        txToId = null
                        expensesCount++
                    }
                }

                val notesWithTags = buildString {
                    if (draft.notes.isNotBlank()) append(draft.notes)
                    if (draft.tags.isNotBlank() && !draft.tags.equals("SAMPLE", ignoreCase = true)) {
                        if (isNotEmpty()) append(" ")
                        append("[${draft.tags}]")
                    }
                }

                val entity = TransactionEntity(
                    title = draft.title.ifBlank { finalCat.ifBlank { "Imported Record" } },
                    amount = draft.amount,
                    currency = draft.currency,
                    type = if (draft.type == "ADJUSTMENT") "INCOME" else draft.type,
                    category = finalCat.ifBlank { if (draft.type == "INCOME") "Other Income" else "Other Expenses" },
                    subcategory = finalSub,
                    dateMillis = draft.dateMillis,
                    notes = notesWithTags,
                    rawSharedText = "Imported via ${metadata.detectedFormat.displayName} (${metadata.fileName})",
                    isAutoParsed = false,
                    fromAccountId = txFromId,
                    toAccountId = txToId,
                    transferRateOrFee = draft.fee,
                    accountId = txFromId ?: txToId,
                    status = "COMPLETED",
                    sourceId = draft.sourceUid ?: "import:$batchUuid:row_${draft.sourceRowNumber}",
                    createdAt = now,
                    updatedAt = now,
                    referenceCode = draft.referenceCode,
                    importBatchId = batchUuid
                )
                toInsert.add(entity)

                // Accumulate account balance deltas (converted to each account's native currency)
                when (draft.type) {
                    "INCOME", "ADJUSTMENT" -> {
                        if (txToId != null) {
                            val acc = accountsById[txToId]
                            val delta = if (acc != null) convertAmount(draft.amount, draft.currency, acc.currency) else draft.amount
                            balanceDeltaByAccId[txToId] = (balanceDeltaByAccId[txToId] ?: 0.0) + delta
                        }
                    }
                    "TRANSFER" -> {
                        if (txFromId != null) {
                            val fromAcc = accountsById[txFromId]
                            val debit = if (fromAcc != null) convertAmount(draft.amount + draft.fee, draft.currency, fromAcc.currency) else (draft.amount + draft.fee)
                            balanceDeltaByAccId[txFromId] = (balanceDeltaByAccId[txFromId] ?: 0.0) - debit
                        }
                        if (txToId != null) {
                            val toAcc = accountsById[txToId]
                            val credit = if (toAcc != null) convertAmount(draft.amount, draft.currency, toAcc.currency) else draft.amount
                            balanceDeltaByAccId[txToId] = (balanceDeltaByAccId[txToId] ?: 0.0) + credit
                        }
                    }
                    else -> {
                        if (txFromId != null) {
                            val acc = accountsById[txFromId]
                            val debit = if (acc != null) convertAmount(draft.amount + draft.fee, draft.currency, acc.currency) else (draft.amount + draft.fee)
                            balanceDeltaByAccId[txFromId] = (balanceDeltaByAccId[txFromId] ?: 0.0) - debit
                        }
                    }
                }
            }

            // Chunked batch inserts (500 rows per chunk) for fast performance even on 15,000+ rows
            toInsert.chunked(500).forEach { chunk ->
                transactionDao.insertTransactions(chunk)
            }

            // 4. Apply accumulated balance deltas and sync linked goals once per account
            val balanceDeltaByName = linkedMapOf<String, Pair<Double, String>>()
            balanceDeltaByAccId.forEach { (accId, delta) ->
                val acc = accountDao.getAccountById(accId) ?: accountsById[accId]
                if (acc != null) {
                    accountDao.updateBalance(accId, acc.currentBalance + delta)
                    balanceDeltaByName[acc.name] = delta to acc.currency

                    val linkedGoals = goalDao.getGoalsByAccountId(accId)
                    linkedGoals.forEach { g ->
                        val newAmt = (g.currentAmount + delta).coerceAtLeast(0.0)
                        goalDao.updateGoal(g.copy(currentAmount = newAmt, isAchieved = newAmt >= g.targetAmount))
                        goalTrendDao.insertTrend(
                            GoalTrendEntity(
                                goalId = g.id,
                                amountChange = delta,
                                resultingAmount = newAmt,
                                note = "Imported batch: ${metadata.fileName}",
                                timestampMillis = now
                            )
                        )
                    }
                }
            }

            // 5. Persist ImportBatchEntity audit record
            importBatchDao.insertBatch(
                ImportBatchEntity(
                    batchUuid = batchUuid,
                    fileName = metadata.fileName,
                    fileFormat = metadata.detectedFormat.name,
                    fileSizeBytes = metadata.fileSizeBytes,
                    fileSha256 = metadata.sha256,
                    importedAtMillis = now,
                    totalRowsRead = drafts.size,
                    importedCount = toInsert.size,
                    expensesCount = expensesCount,
                    incomeCount = incomeCount,
                    transfersCount = transfersCount,
                    skippedCount = skippedCount,
                    duplicatesSkippedCount = duplicatesSkippedCount,
                    accountsCreatedCount = accountsCreated,
                    categoriesCreatedCount = categoriesCreated,
                    subcategoriesCreatedCount = subcategoriesCreated,
                    status = "COMPLETED",
                    notes = "Imported ${toInsert.size} entries ($accountsCreated new accounts, $categoriesCreated new categories)"
                )
            )

            com.example.domain.importer.ImportExecutionReport(
                batchUuid = batchUuid,
                fileName = metadata.fileName,
                fileFormat = metadata.detectedFormat,
                totalRowsRead = drafts.size,
                importedCount = toInsert.size,
                expensesCount = expensesCount,
                incomeCount = incomeCount,
                transfersCount = transfersCount,
                skippedCount = skippedCount,
                duplicatesSkippedCount = duplicatesSkippedCount,
                accountsLinked = accountsLinked,
                accountsCreated = accountsCreated,
                categoriesLinked = categoriesLinked,
                categoriesCreated = categoriesCreated,
                subcategoriesCreated = subcategoriesCreated,
                balanceDeltaByAccount = balanceDeltaByName
            )
        }

        IntelligentImportCommitOutput(
            report = report,
            learnedAccountMappings = learnedAccounts,
            learnedCategoryMappings = learnedCategories
        )
    }

    /**
     * Safely rolls back a previously imported batch by deleting all transactions tagged with
     * [batchUuid], reverting their exact account balance & linked goal effects, and marking
     * the batch ROLLED_BACK.
     */
    suspend fun rollbackImportBatch(batchUuid: String): Int = withContext(Dispatchers.IO) {
        database.withTransaction {
            val batchTxs = transactionDao.getTransactionsByImportBatchId(batchUuid)
            if (batchTxs.isEmpty()) {
                importBatchDao.updateBatchStatus(batchUuid, "ROLLED_BACK", "Rolled back (0 transactions remained)")
                return@withTransaction 0
            }

            val reverseDeltas = mutableMapOf<Long, Double>()
            val accountsById = accountDao.getAllAccountsList().associateBy { it.id }

            batchTxs.forEach { tx ->
                when (tx.type.uppercase(Locale.ROOT)) {
                    "INCOME" -> {
                        val accId = tx.toAccountId ?: tx.fromAccountId
                        if (accId != null) {
                            val acc = accountsById[accId]
                            val amt = if (acc != null) convertAmount(tx.amount, tx.currency, acc.currency) else tx.amount
                            reverseDeltas[accId] = (reverseDeltas[accId] ?: 0.0) - amt
                        }
                    }
                    "TRANSFER" -> {
                        tx.fromAccountId?.let { id ->
                            val acc = accountsById[id]
                            val amt = if (acc != null) convertAmount(tx.amount + tx.transferRateOrFee, tx.currency, acc.currency) else (tx.amount + tx.transferRateOrFee)
                            reverseDeltas[id] = (reverseDeltas[id] ?: 0.0) + amt
                        }
                        tx.toAccountId?.let { id ->
                            val acc = accountsById[id]
                            val amt = if (acc != null) convertAmount(tx.amount, tx.currency, acc.currency) else tx.amount
                            reverseDeltas[id] = (reverseDeltas[id] ?: 0.0) - amt
                        }
                    }
                    else -> {
                        val accId = tx.fromAccountId ?: tx.toAccountId
                        if (accId != null) {
                            val acc = accountsById[accId]
                            val amt = if (acc != null) convertAmount(tx.amount + tx.transferRateOrFee, tx.currency, acc.currency) else (tx.amount + tx.transferRateOrFee)
                            reverseDeltas[accId] = (reverseDeltas[accId] ?: 0.0) + amt
                        }
                    }
                }
            }

            val now = System.currentTimeMillis()
            transactionDao.deleteTransactionsByImportBatchId(batchUuid)
            reverseDeltas.forEach { (accId, delta) ->
                val acc = accountDao.getAccountById(accId)
                if (acc != null) {
                    accountDao.updateBalance(accId, acc.currentBalance + delta)
                    val linkedGoals = goalDao.getGoalsByAccountId(accId)
                    linkedGoals.forEach { g ->
                        val newAmt = (g.currentAmount + delta).coerceAtLeast(0.0)
                        goalDao.updateGoal(g.copy(currentAmount = newAmt, isAchieved = newAmt >= g.targetAmount))
                        goalTrendDao.insertTrend(
                            GoalTrendEntity(
                                goalId = g.id,
                                amountChange = delta,
                                resultingAmount = newAmt,
                                note = "Rolled back import batch: $batchUuid",
                                timestampMillis = now
                            )
                        )
                    }
                }
            }
            importBatchDao.updateBatchStatus(
                batchUuid,
                "ROLLED_BACK",
                "Rolled back ${batchTxs.size} imported transactions on ${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(now))}"
            )
            batchTxs.size
        }
    }
}
