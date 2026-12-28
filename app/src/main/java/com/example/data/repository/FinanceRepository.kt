package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.local.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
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
        accountDao.deleteAccount(account)
    }

    suspend fun updateAccountHidden(id: Long, hidden: Boolean) {
        accountDao.updateAccountHidden(id, hidden)
    }

    suspend fun updateAccountExcludedFromWealth(id: Long, excluded: Boolean) {
        accountDao.updateAccountExcludedFromWealth(id, excluded)
    }

    suspend fun transferBetweenAccounts(
        fromAccountId: Long,
        toAccountId: Long,
        amount: Double,
        transferFee: Double = 0.0,
        notes: String = "",
        dateMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val fromAccount = accountDao.getAccountById(fromAccountId) ?: return false
        val toAccount = accountDao.getAccountById(toAccountId) ?: return false

        val totalDebit = amount + transferFee
        accountDao.updateBalance(fromAccountId, fromAccount.currentBalance - totalDebit)
        accountDao.updateBalance(toAccountId, toAccount.currentBalance + amount)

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
                transferRateOrFee = transferFee
            )
        )

        // Record trend & update linked goals for destination account
        val toGoals = goalDao.getGoalsByAccountId(toAccountId)
        toGoals.forEach { g ->
            val newAmount = g.currentAmount + amount
            goalDao.updateGoal(g.copy(currentAmount = newAmount, isAchieved = newAmount >= g.targetAmount))
            goalTrendDao.insertTrend(
                GoalTrendEntity(
                    goalId = g.id,
                    amountChange = amount,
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

        return true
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
        allocationBucketDao.clearAll()
        allocationBucketDao.insertBuckets(buckets)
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
        allocationSubdivisionDao.deleteSubdivisionsByGroupId(group.id)
        allocationGroupDao.deleteGroup(group)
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
        allocationSubdivisionDao.deleteAllSubdivisions()
        allocationGroupDao.deleteAllGroups()
    }

    suspend fun replaceAllAllocationGroups(groups: List<AllocationGroupEntity>) {
        allocationSubdivisionDao.deleteAllSubdivisions()
        allocationGroupDao.deleteAllGroups()
        allocationGroupDao.insertGroups(groups)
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

    suspend fun insertTransaction(transaction: TransactionEntity): Long {
        return transactionDao.insertTransaction(transaction)
    }

    suspend fun updateTransaction(transaction: TransactionEntity) {
        transactionDao.updateTransaction(transaction)
    }

    suspend fun deleteTransaction(transaction: TransactionEntity) {
        transactionDao.deleteTransaction(transaction)
    }

    suspend fun clearTransactions() {
        transactionDao.clearAll()
    }

    suspend fun clearAllFinancialData() {
        database.clearAllTables()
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
        goalDao.deleteGoal(goal)
        goalSubTaskDao.deleteSubTasksForGoal(goal.id)
        goalTrendDao.deleteTrendsForGoal(goal.id)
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
    fun generateTransactionsCsv(transactions: List<TransactionEntity>): String {
        val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        val sb = StringBuilder()
        sb.append("ID,Date,Title,Type,Category,Amount,Currency,Notes,IsAutoParsed\n")
        transactions.forEach { t ->
            val dateStr = dateFormat.format(Date(t.dateMillis))
            val cleanTitle = t.title.replace(",", ";").replace("\"", "'")
            val cleanNotes = t.notes.replace(",", ";").replace("\"", "'")
            sb.append("${t.id},\"$dateStr\",\"$cleanTitle\",\"${t.type}\",\"${t.category}\",${t.amount},\"${t.currency}\",\"$cleanNotes\",${t.isAutoParsed}\n")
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
        val totalIncome = transactions.filter { it.type == "INCOME" }.sumOf { it.amount }
        val totalExpense = transactions.filter { it.type == "EXPENSE" }.sumOf { it.amount }
        val totalInvest = transactions.filter { it.type in listOf("INVESTMENT", "SAVINGS_TRANSFER") }.sumOf { it.amount }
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
            val spent = transactions.filter { it.type == "EXPENSE" && it.category == b.category }.sumOf { it.amount }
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
    suspend fun importCsvRecords(csvContent: String): Int {
        val lines = csvContent.lines().filter { it.isNotBlank() }
        if (lines.isEmpty()) return 0

        var importedCount = 0
        val header = lines.first().lowercase(Locale.ROOT)
        val dataLines = if (header.contains("title") || header.contains("amount") || header.contains("date")) {
            lines.drop(1)
        } else {
            lines
        }

        val parsedEntities = mutableListOf<TransactionEntity>()
        val defaultDateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)

        for (line in dataLines) {
            val tokens = line.split(",(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)".toRegex())
                .map { it.trim().trim('\"') }
            if (tokens.size >= 2) {
                try {
                    // Try to guess columns based on content
                    var title = "Imported Transaction"
                    var amount = 0.0
                    var type = "EXPENSE"
                    var category = "Other"
                    var currency = "USD"
                    var dateMillis = System.currentTimeMillis()

                    for (token in tokens) {
                        val num = token.replace("$", "").replace("€", "").replace("£", "").toDoubleOrNull()
                        if (num != null && amount == 0.0) {
                            amount = Math.abs(num)
                            if (num < 0) type = "EXPENSE"
                        } else if (token.equals("income", ignoreCase = true) || token.equals("credit", ignoreCase = true)) {
                            type = "INCOME"
                        } else if (token.equals("expense", ignoreCase = true) || token.equals("debit", ignoreCase = true)) {
                            type = "EXPENSE"
                        } else if (token.matches("""\d{4}-\d{2}-\d{2}.*""".toRegex())) {
                            try {
                                dateMillis = defaultDateFormat.parse(token.substring(0, 10))?.time ?: dateMillis
                            } catch (_: Exception) {}
                        } else if (token.length in 3..40 && title == "Imported Transaction") {
                            title = token
                        }
                    }

                    if (amount > 0) {
                        parsedEntities.add(
                            TransactionEntity(
                                title = title,
                                amount = amount,
                                currency = currency,
                                type = type,
                                category = category,
                                dateMillis = dateMillis,
                                notes = "Imported from external CSV",
                                isAutoParsed = true
                            )
                        )
                        importedCount++
                    }
                } catch (_: Exception) {}
            }
        }

        if (parsedEntities.isNotEmpty()) {
            transactionDao.insertTransactions(parsedEntities)
        }
        return importedCount
    }

    // Cloud Backup Snapshot & Restore
    suspend fun createCloudBackupSnapshot(): String {
        val root = JSONObject()
        root.put("app", "GFinance")
        root.put("version", "1.0")
        root.put("timestamp", System.currentTimeMillis())
        root.put("signature", "#GRACED")
        root.put("status", "SECURE_CLOUD_ENCRYPTED_BACKUP")
        return root.toString(2)
    }

    suspend fun exportFullDatabaseFromDb(): String {
        return exportFullDatabaseJson(
            transactions = allTransactions.firstOrNull() ?: emptyList(),
            accounts = allAccounts.firstOrNull() ?: emptyList(),
            budgets = allBudgets.firstOrNull() ?: emptyList(),
            goals = allGoals.firstOrNull() ?: emptyList(),
            habits = allHabits.firstOrNull() ?: emptyList(),
            notes = allNotes.firstOrNull() ?: emptyList(),
            categories = allCustomCategories.firstOrNull() ?: emptyList(),
            allocationGroups = allAllocationGroups.firstOrNull() ?: emptyList(),
            rateGuides = allTransferRateGuides.firstOrNull() ?: emptyList(),
            nextExpenses = allNextExpenses.firstOrNull() ?: emptyList(),
            allocationBuckets = allAllocationBuckets.firstOrNull() ?: emptyList(),
            allocationSubdivisions = allAllocationSubdivisions.firstOrNull() ?: emptyList()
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
        allocationSubdivisions: List<AllocationSubdivisionEntity> = emptyList()
    ): String {
        val root = JSONObject()
        root.put("app", "GFinance")
        root.put("version", 2)
        root.put("backupDateMillis", System.currentTimeMillis())
        root.put("signature", "#GFINANCE_BACKUP_SIG")
        root.put("description", "Complete Financial Database GFinance Backup")

        // Transactions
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
            obj.put("isAutoParsed", t.isAutoParsed)
            obj.put("fromAccountId", t.fromAccountId ?: JSONObject.NULL)
            obj.put("toAccountId", t.toAccountId ?: JSONObject.NULL)
            obj.put("transferRateOrFee", t.transferRateOrFee)
            txArray.put(obj)
        }
        root.put("transactions", txArray)

        // Accounts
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
            accArray.put(obj)
        }
        root.put("accounts", accArray)

        // Budgets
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

        // Goals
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
            obj.put("linkedAccountId", g.linkedAccountId ?: JSONObject.NULL)
            goalArray.put(obj)
        }
        root.put("goals", goalArray)

        // Habits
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
            habitArray.put(obj)
        }
        root.put("habits", habitArray)

        // Journal Notes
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

        // Custom Categories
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

        // Allocation Groups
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

        // Allocation Subdivisions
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

        // Allocation Buckets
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

        // Transfer Rate Guides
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

        // Next Expenses
        val nextExpArray = JSONArray()
        nextExpenses.forEach { exp ->
            val obj = JSONObject()
            obj.put("id", exp.id)
            obj.put("title", exp.title)
            obj.put("amount", exp.amount)
            obj.put("currency", exp.currency)
            obj.put("category", exp.category)
            obj.put("subcategory", exp.subcategory)
            obj.put("expenseGroup", exp.expenseGroup)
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

        return root.toString(2)
    }

    suspend fun importFullDatabaseJson(jsonString: String): Int {
        val root = JSONObject(jsonString)
        var totalRestored = 0

        // Import Accounts
        if (root.has("accounts")) {
            val accArray = root.getJSONArray("accounts")
            for (i in 0 until accArray.length()) {
                val obj = accArray.getJSONObject(i)
                val account = AccountEntity(
                    id = if (obj.has("id")) obj.optLong("id", 0) else 0,
                    name = obj.getString("name"),
                    type = obj.optString("type", "CHECKING"),
                    group = obj.optString("group", "Banks"),
                    currency = obj.optString("currency", "TZS"),
                    initialBalance = obj.optDouble("initialBalance", 0.0),
                    currentBalance = obj.optDouble("currentBalance", 0.0),
                    colorHex = obj.optString("colorHex", "#1E3A8A"),
                    isHidden = obj.optBoolean("isHidden", false),
                    isExcludedFromWealth = obj.optBoolean("isExcludedFromWealth", false)
                )
                accountDao.insertAccount(account)
                totalRestored++
            }
        }

        // Import Transactions
        if (root.has("transactions")) {
            val txArray = root.getJSONArray("transactions")
            val txList = mutableListOf<TransactionEntity>()
            for (i in 0 until txArray.length()) {
                val obj = txArray.getJSONObject(i)
                val fromAcc = if (obj.isNull("fromAccountId")) null else obj.optLong("fromAccountId")
                val toAcc = if (obj.isNull("toAccountId")) null else obj.optLong("toAccountId")
                txList.add(
                    TransactionEntity(
                        id = if (obj.has("id")) obj.optLong("id", 0) else 0,
                        title = obj.getString("title"),
                        amount = obj.getDouble("amount"),
                        currency = obj.optString("currency", "USD"),
                        type = obj.optString("type", "EXPENSE"),
                        category = obj.optString("category", "Other"),
                        subcategory = obj.optString("subcategory", ""),
                        dateMillis = obj.optLong("dateMillis", System.currentTimeMillis()),
                        notes = obj.optString("notes", ""),
                        isAutoParsed = obj.optBoolean("isAutoParsed", false),
                        fromAccountId = fromAcc,
                        toAccountId = toAcc,
                        transferRateOrFee = obj.optDouble("transferRateOrFee", 0.0)
                    )
                )
                totalRestored++
            }
            if (txList.isNotEmpty()) {
                transactionDao.insertTransactions(txList)
            }
        }

        // Import Budgets
        if (root.has("budgets")) {
            val budgetArray = root.getJSONArray("budgets")
            for (i in 0 until budgetArray.length()) {
                val obj = budgetArray.getJSONObject(i)
                budgetDao.insertBudget(
                    BudgetEntity(
                        id = if (obj.has("id")) obj.optLong("id", 0) else 0,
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

        // Import Goals
        if (root.has("goals")) {
            val goalArray = root.getJSONArray("goals")
            for (i in 0 until goalArray.length()) {
                val obj = goalArray.getJSONObject(i)
                val linkedAcc = if (obj.isNull("linkedAccountId")) null else obj.optLong("linkedAccountId")
                goalDao.insertGoal(
                    GoalEntity(
                        id = if (obj.has("id")) obj.optLong("id", 0) else 0,
                        title = obj.getString("title"),
                        targetAmount = obj.getDouble("targetAmount"),
                        currentAmount = obj.optDouble("currentAmount", 0.0),
                        targetDateMillis = obj.optLong("targetDateMillis", System.currentTimeMillis() + 86400000L * 180),
                        type = obj.optString("type", "SAVINGS"),
                        period = obj.optString("period", "MONTHLY"),
                        notes = obj.optString("notes", ""),
                        isAchieved = obj.optBoolean("isAchieved", false),
                        linkedAccountId = linkedAcc
                    )
                )
                totalRestored++
            }
        }

        // Import Habits
        if (root.has("habits")) {
            val habitArray = root.getJSONArray("habits")
            for (i in 0 until habitArray.length()) {
                val obj = habitArray.getJSONObject(i)
                habitDao.insertHabit(
                    HabitEntity(
                        id = if (obj.has("id")) obj.optLong("id", 0) else 0,
                        title = obj.getString("title"),
                        category = obj.optString("category", "FINANCIAL"),
                        targetDaysPerWeek = obj.optInt("targetDaysPerWeek", 5),
                        currentStreak = obj.optInt("currentStreak", 0),
                        bestStreak = obj.optInt("bestStreak", 0),
                        historyDates = obj.optString("historyDates", ""),
                        lastCompletedDate = if (obj.isNull("lastCompletedDate")) null else obj.optString("lastCompletedDate")
                    )
                )
                totalRestored++
            }
        }

        // Import Notes
        if (root.has("notes")) {
            val noteArray = root.getJSONArray("notes")
            for (i in 0 until noteArray.length()) {
                val obj = noteArray.getJSONObject(i)
                val dueDate = if (obj.isNull("dueDateMillis")) null else obj.optLong("dueDateMillis")
                val reminderAmt = if (obj.isNull("reminderAmount")) null else obj.optDouble("reminderAmount")
                val linkedGoal = if (obj.isNull("linkedGoalId")) null else obj.optLong("linkedGoalId")
                noteDao.insertNote(
                    JournalNoteEntity(
                        id = if (obj.has("id")) obj.optLong("id", 0) else 0,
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
                totalRestored++
            }
        }

        // Import Custom Categories
        if (root.has("customCategories")) {
            val catArray = root.getJSONArray("customCategories")
            for (i in 0 until catArray.length()) {
                val obj = catArray.getJSONObject(i)
                customCategoryDao.insertCategory(
                    CustomCategoryEntity(
                        id = if (obj.has("id")) obj.optLong("id", 0) else 0,
                        name = obj.getString("name"),
                        type = obj.optString("type", "EXPENSE"),
                        subcategoriesCsv = obj.optString("subcategoriesCsv", "")
                    )
                )
                totalRestored++
            }
        }

        // Import Allocation Groups
        if (root.has("allocationGroups")) {
            val groupArray = root.getJSONArray("allocationGroups")
            for (i in 0 until groupArray.length()) {
                val obj = groupArray.getJSONObject(i)
                allocationGroupDao.insertGroup(
                    AllocationGroupEntity(
                        id = if (obj.has("id")) obj.optLong("id", 0) else 0,
                        name = obj.getString("name"),
                        targetPercentage = obj.optDouble("targetPercentage", 0.0),
                        colorHex = obj.optString("colorHex", "#047857"),
                        notes = obj.optString("notes", "")
                    )
                )
                totalRestored++
            }
        }

        // Import Allocation Subdivisions
        if (root.has("allocationSubdivisions")) {
            val subArray = root.getJSONArray("allocationSubdivisions")
            for (i in 0 until subArray.length()) {
                val obj = subArray.getJSONObject(i)
                allocationSubdivisionDao.insertSubdivision(
                    AllocationSubdivisionEntity(
                        id = if (obj.has("id")) obj.optLong("id", 0) else 0,
                        groupId = obj.optLong("groupId", 1),
                        name = obj.getString("name"),
                        percentageOfGroup = obj.optDouble("percentageOfGroup", 0.0),
                        flatAmount = obj.optDouble("flatAmount", 0.0),
                        notes = obj.optString("notes", "")
                    )
                )
                totalRestored++
            }
        }

        // Import Allocation Buckets
        if (root.has("allocationBuckets")) {
            val buckArray = root.getJSONArray("allocationBuckets")
            for (i in 0 until buckArray.length()) {
                val obj = buckArray.getJSONObject(i)
                allocationBucketDao.insertBucket(
                    AllocationBucketEntity(
                        id = if (obj.has("id")) obj.optLong("id", 0) else 0,
                        name = obj.getString("name"),
                        mode = obj.optString("mode", "PERCENTAGE"),
                        value = obj.optDouble("value", 0.0),
                        notes = obj.optString("notes", "")
                    )
                )
                totalRestored++
            }
        }

        // Import Transfer Rate Guides
        if (root.has("transferRateGuides")) {
            val guideArray = root.getJSONArray("transferRateGuides")
            for (i in 0 until guideArray.length()) {
                val obj = guideArray.getJSONObject(i)
                transferRateGuideDao.insertGuide(
                    TransferRateGuideEntity(
                        id = if (obj.has("id")) obj.optLong("id", 0) else 0,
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

        // Import Next Expenses
        if (root.has("nextExpenses")) {
            val nextExpArray = root.getJSONArray("nextExpenses")
            for (i in 0 until nextExpArray.length()) {
                val obj = nextExpArray.getJSONObject(i)
                nextExpenseDao.insertNextExpense(
                    NextExpenseEntity(
                        id = if (obj.has("id")) obj.optLong("id", 0) else 0,
                        title = obj.getString("title"),
                        amount = obj.optDouble("amount", 0.0),
                        currency = obj.optString("currency", "TZS"),
                        category = obj.optString("category", "General"),
                        subcategory = obj.optString("subcategory", ""),
                        expenseGroup = obj.optString("expenseGroup", "Family").ifBlank { "Family" },
                        recurrenceType = obj.optString("recurrenceType", "MONTHLY"),
                        customIntervalDays = obj.optInt("customIntervalDays", 30),
                        nextDueDateMillis = obj.optLong("nextDueDateMillis", System.currentTimeMillis()),
                        lastPaymentDateMillis = if (obj.isNull("lastPaymentDateMillis")) null else obj.optLong("lastPaymentDateMillis"),
                        lastPaymentAmount = if (obj.isNull("lastPaymentAmount")) null else obj.optDouble("lastPaymentAmount"),
                        isAddedToReminders = obj.optBoolean("isAddedToReminders", false),
                        linkedReminderId = if (obj.isNull("linkedReminderId")) null else obj.optLong("linkedReminderId"),
                        notes = obj.optString("notes", ""),
                        isPaid = obj.optBoolean("isPaid", false),
                        createdAtMillis = obj.optLong("createdAtMillis", System.currentTimeMillis())
                    )
                )
                totalRestored++
            }
        }

        return totalRestored
    }

    /**
     * Executes atomic, transactional import of an external .mmbak file.
     * Maps accounts and categories without importing external application settings or metadata.
     */
    suspend fun executeMmbakImport(
        parsedData: com.example.domain.MmbakImportService.MmbakParsedData,
        accountMappings: List<com.example.domain.MmbakImportService.AccountMappingItem>,
        strategy: com.example.domain.MmbakImportService.DuplicateStrategy
    ): com.example.domain.MmbakImportService.MmbakImportReport {
        var report: com.example.domain.MmbakImportService.MmbakImportReport? = null

        database.withTransaction {
            val existingAccounts = accountDao.getAllAccountsList().toMutableList()
            val existingTransactions = transactionDao.getAllTransactionsList()
            val existingCustomCats = customCategoryDao.getAllCategoriesList().toMutableList()

            // 1. Resolve Account Mappings: Source Account ID -> Destination Account ID
            val accountIdMap = mutableMapOf<Long, Long>()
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
                        existingAccounts.add(newAcc.copy(id = newId))
                        accountsCreated++
                    }
                }
            }

            val defaultDestAccountId = existingAccounts.firstOrNull()?.id

            // 2. Resolve Categories & Subcategories
            var categoriesLinked = 0
            var categoriesCreated = 0
            var subcategoriesCreated = 0

            parsedData.categories.forEach { srcCat ->
                val catName = srcCat.name.trim()
                val isExpense = srcCat.type == "EXPENSE"
                val builtInCats = if (isExpense) com.example.domain.CategoryRegistry.expenseCategories else com.example.domain.CategoryRegistry.incomeCategories
                val inBuiltIn = builtInCats.keys.any { it.equals(catName, ignoreCase = true) }
                val matchCustom = existingCustomCats.find { it.name.equals(catName, ignoreCase = true) }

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
                            customCategoryDao.updateCategory(matchCustom.copy(subcategoriesCsv = combined))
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

                val entity = TransactionEntity(
                    title = tx.title,
                    amount = tx.amount,
                    currency = tx.currency,
                    type = finalType,
                    category = tx.categoryName,
                    subcategory = tx.subcategoryName,
                    dateMillis = tx.dateMillis,
                    notes = tx.memo,
                    fromAccountId = mappedFromId,
                    toAccountId = if (finalType == "TRANSFER") mappedToId else null,
                    transferRateOrFee = tx.fee,
                    isAutoParsed = false,
                    rawSharedText = "Imported from MMBAK (${parsedData.fileName})"
                )

                transactionDao.insertTransaction(entity)

                if (tx.memo.isNotBlank()) notesImported++

                when (finalType) {
                    "INCOME" -> {
                        incomeImported++
                        if (mappedFromId != null) {
                            accountBalanceDeltas[mappedFromId] = accountBalanceDeltas.getOrDefault(mappedFromId, 0.0) + tx.amount
                        }
                    }
                    "TRANSFER" -> {
                        transfersImported++
                        if (mappedFromId != null) {
                            accountBalanceDeltas[mappedFromId] = accountBalanceDeltas.getOrDefault(mappedFromId, 0.0) - (tx.amount + tx.fee)
                        }
                        if (mappedToId != null) {
                            accountBalanceDeltas[mappedToId] = accountBalanceDeltas.getOrDefault(mappedToId, 0.0) + tx.amount
                        }
                    }
                    else -> {
                        expensesImported++
                        if (mappedFromId != null) {
                            accountBalanceDeltas[mappedFromId] = accountBalanceDeltas.getOrDefault(mappedFromId, 0.0) - tx.amount
                        }
                    }
                }
            }

            // Apply account balance changes
            accountBalanceDeltas.forEach { (accId, delta) ->
                val acc = accountDao.getAccountById(accId)
                if (acc != null) {
                    accountDao.updateBalance(accId, acc.currentBalance + delta)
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

        return report ?: com.example.domain.MmbakImportService.MmbakImportReport(
            0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, listOf("Import failed.")
        )
    }

    /**
     * Creates a complete, versioned local backup of OUR application data and settings.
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
        customFrameworksJson: JSONArray? = null
    ): String {
        val root = JSONObject()
        root.put("app", "GFinance")
        root.put("app_version", "1.0.0")
        root.put("backup_format", com.example.domain.LocalBackupService.BACKUP_FORMAT_TAG)
        root.put("backup_version", com.example.domain.LocalBackupService.CURRENT_BACKUP_VERSION)
        root.put("signature", com.example.domain.LocalBackupService.BACKUP_SIGNATURE)
        val now = System.currentTimeMillis()
        root.put("created_at_millis", now)
        root.put("created_at_formatted", SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(now)))

        // 1. Data object with all financial data
        val dataObj = JSONObject(dataJsonString)
        root.put("data", dataObj)

        // 2. Settings object with complete application configuration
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
        root.put("settings", settingsObj)

        return root.toString(2)
    }

    /**
     * Restores complete local backup of our application with Replace or Merge option.
     */
    suspend fun restoreCompleteLocalBackup(
        backupJson: String,
        replaceMode: Boolean
    ): Pair<Int, JSONObject> {
        val root = JSONObject(backupJson)
        val dataObj = if (root.has("data")) root.getJSONObject("data") else root
        val settingsObj = root.optJSONObject("settings") ?: JSONObject()

        if (replaceMode) {
            database.clearAllTables()
        }

        val restoredCount = importFullDatabaseJson(dataObj.toString())
        return Pair(restoredCount, settingsObj)
    }
}
