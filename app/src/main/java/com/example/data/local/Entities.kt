package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "account_groups",
    indices = [Index(value = ["name"])]
)
data class AccountGroupEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val description: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "currencies",
    indices = [Index(value = ["code"], unique = true)]
)
data class CurrencyEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val code: String, // e.g. "TZS", "USD", "EUR"
    val name: String, // e.g. "Tanzanian Shilling"
    val symbol: String = "/=",
    val decimalPlaces: Int = 2,
    val isDefault: Boolean = false,
    val exchangeRateToBase: Double = 1.0,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "categories",
    indices = [
        Index(value = ["name", "type", "parentId"]),
        Index(value = ["parentId"]),
        Index(value = ["type"])
    ]
)
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val type: String = "EXPENSE", // "EXPENSE", "INCOME"
    val parentId: Long? = null, // null for top-level, or parent category ID
    val isActive: Boolean = true,
    val icon: String = "",
    val colorHex: String = "#60B410",
    val description: String = "",
    val sourceId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "accounts",
    indices = [
        Index(value = ["name"]),
        Index(value = ["group"]),
        Index(value = ["groupId"]),
        Index(value = ["currency"])
    ]
)
data class AccountEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val type: String = "CHECKING", // "CHECKING", "SAVINGS", "INVESTMENT", "CASH", "CREDIT"
    val group: String = "Banks", // "Network", "Banks", "Investments", "Cash", "Mobile Money", "Savings"
    val currency: String = "TZS",
    val initialBalance: Double = 0.0,
    val currentBalance: Double = 0.0,
    val colorHex: String = "#1E3A8A",
    val isHidden: Boolean = false, // Hide account from normal view
    val isExcludedFromWealth: Boolean = false, // Exclude amount from total wealth fund
    val groupId: Long? = null,
    val currencyId: String = currency,
    val openingBalance: Double = initialBalance,
    val isActive: Boolean = !isHidden,
    val icon: String = "",
    val description: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val sourceId: String? = null,
    val phoneNumbersCsv: String = "",
    val accountNumbersCsv: String = "",
    val smsSenderIdsCsv: String = ""
)

@Entity(
    tableName = "transactions",
    indices = [
        Index(value = ["dateMillis"]),
        Index(value = ["fromAccountId"]),
        Index(value = ["toAccountId"]),
        Index(value = ["accountId"]),
        Index(value = ["categoryId"]),
        Index(value = ["category"]),
        Index(value = ["type"]),
        Index(value = ["groupId"]),
        Index(value = ["importBatchId"])
    ]
)
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String,
    val amount: Double,
    val currency: String = "USD",
    val type: String = "EXPENSE", // "EXPENSE", "INCOME", "TRANSFER", "ADJUSTMENT"
    val category: String = "Other",
    val subcategory: String = "",
    val dateMillis: Long = System.currentTimeMillis(),
    val notes: String = "",
    val rawSharedText: String? = null,
    val isAutoParsed: Boolean = false,
    val fromAccountId: Long? = null,
    val toAccountId: Long? = null,
    val transferRateOrFee: Double = 0.0,
    val accountId: Long? = fromAccountId,
    val categoryId: Long? = null,
    val status: String = "COMPLETED",
    val sourceId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val receiptPath: String? = null,
    val needsCheck: Boolean = false,
    val checkNote: String = "",
    val referenceCode: String = "",
    val provider: String = "",
    val balanceAfter: Double? = null,
    val balanceGap: Double? = null,
    val counterpartyName: String = "",
    val counterpartyNumber: String = "",
    val possibleDuplicateOf: Long? = null,
    val confidence: Double = 1.0,
    val groupId: String? = null,
    val importBatchId: String? = null
)

@Entity(
    tableName = "import_batches",
    indices = [
        Index(value = ["batchUuid"], unique = true),
        Index(value = ["fileSha256"]),
        Index(value = ["importedAtMillis"])
    ]
)
data class ImportBatchEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val batchUuid: String,
    val fileName: String,
    val fileFormat: String,
    val fileSizeBytes: Long = 0L,
    val fileSha256: String = "",
    val importedAtMillis: Long = System.currentTimeMillis(),
    val totalRowsRead: Int = 0,
    val importedCount: Int = 0,
    val expensesCount: Int = 0,
    val incomeCount: Int = 0,
    val transfersCount: Int = 0,
    val skippedCount: Int = 0,
    val duplicatesSkippedCount: Int = 0,
    val accountsCreatedCount: Int = 0,
    val categoriesCreatedCount: Int = 0,
    val subcategoriesCreatedCount: Int = 0,
    val status: String = "COMPLETED", // "COMPLETED", "ROLLED_BACK"
    val notes: String = ""
)

@Entity(
    tableName = "transfers",
    indices = [
        Index(value = ["fromAccountId"]),
        Index(value = ["toAccountId"]),
        Index(value = ["dateMillis"])
    ]
)
data class TransferEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val fromAccountId: Long,
    val toAccountId: Long,
    val amount: Double,
    val currencyId: String = "TZS",
    val dateMillis: Long = System.currentTimeMillis(),
    val description: String = "",
    val notes: String = "",
    val transferFee: Double = 0.0,
    val status: String = "COMPLETED", // "COMPLETED", "PENDING", "CANCELLED"
    val sourceId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "app_settings",
    indices = [Index(value = ["key"], unique = true)]
)
data class AppSettingEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val key: String,
    val value: String,
    val valueType: String = "STRING", // "STRING", "BOOLEAN", "INT", "DOUBLE", "JSON"
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "custom_categories")
data class CustomCategoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val type: String = "EXPENSE", // "EXPENSE", "INCOME"
    val subcategoriesCsv: String = "" // Comma-separated subcategories
)

@Entity(tableName = "allocation_buckets")
data class AllocationBucketEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val mode: String = "PERCENTAGE", // "PERCENTAGE" or "FLAT_AMOUNT"
    val value: Double = 0.0, // e.g. 50.0 for 50%, or 500.0 for $500 flat
    val notes: String = ""
)

@Entity(tableName = "allocation_groups")
data class AllocationGroupEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val targetPercentage: Double = 0.0, // e.g. 50.0 for 50%
    val colorHex: String = "#047857",
    val notes: String = ""
)

@Entity(
    tableName = "allocation_subdivisions",
    foreignKeys = [
        ForeignKey(
            entity = AllocationGroupEntity::class,
            parentColumns = ["id"],
            childColumns = ["groupId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["groupId"])]
)
data class AllocationSubdivisionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val groupId: Long,
    val name: String,
    val percentageOfGroup: Double = 0.0, // e.g. 50.0% of this parent group
    val flatAmount: Double = 0.0,
    val notes: String = ""
)

@Entity(tableName = "transfer_rate_guides")
data class TransferRateGuideEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String,
    val rawContent: String,
    val aiSummary: String = "",
    val defaultFee: Double = 0.0,
    val percentageRate: Double = 0.0
)

@Entity(
    tableName = "budgets",
    indices = [Index(value = ["monthYearKey"])]
)
data class BudgetEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val category: String, // e.g. "Food & Beverages", "Transportation", etc.
    val subcategory: String = "", // e.g. "Groceries", or "" for entire category
    val monthlyLimit: Double,
    val monthYearKey: String, // e.g. "2026-09"
    val alertThresholdPercent: Int = 80 // alert at 80%
)

@Entity(
    tableName = "goals",
    indices = [Index(value = ["linkedAccountId", "isAchieved"])]
)
data class GoalEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String,
    val targetAmount: Double,
    val currentAmount: Double = 0.0,
    val targetDateMillis: Long = System.currentTimeMillis() + 180L * 24 * 60 * 60 * 1000,
    val type: String = "SAVINGS", // "SAVINGS", "INVESTMENT", "LIFE_GOAL"
    val period: String = "MONTHLY", // "MONTHLY", "YEARLY", "LONG_TERM"
    val notes: String = "",
    val isAchieved: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val linkedAccountId: Long? = null
)

@Entity(
    tableName = "goal_subtasks",
    foreignKeys = [
        ForeignKey(
            entity = GoalEntity::class,
            parentColumns = ["id"],
            childColumns = ["goalId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["goalId"])]
)
data class GoalSubTaskEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val goalId: Long,
    val title: String,
    val isCompleted: Boolean = false,
    val targetAmount: Double = 0.0,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "goal_trends",
    foreignKeys = [
        ForeignKey(
            entity = GoalEntity::class,
            parentColumns = ["id"],
            childColumns = ["goalId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["goalId"])]
)
data class GoalTrendEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val goalId: Long,
    val amountChange: Double,
    val resultingAmount: Double,
    val note: String,
    val timestampMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "habits")
data class HabitEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String,
    val category: String = "FINANCIAL", // "FINANCIAL", "LIFESTYLE", "PRODUCTIVITY", "SPIRITUAL", "HEALTH"
    val targetDaysPerWeek: Int = 5,
    val currentStreak: Int = 0,
    val bestStreak: Int = 0,
    val historyDates: String = "", // Comma-separated YYYY-MM-DD
    val lastCompletedDate: String? = null,
    val description: String = "",
    val colorHex: String = "#1E78FF",
    val timeOfDay: String = "ANYTIME", // "ANYTIME", "MORNING", "AFTERNOON", "EVENING"
    val frequency: String = "EVERYDAY", // "EVERYDAY", "WEEKDAYS", "WEEKENDS", "3x A WEEK"
    val repsLabel: String = "1 REP" // "1 REP", "2 REPS", "30 MINS", etc.
)

@Entity(
    tableName = "journal_notes",
    indices = [Index(value = ["tag", "dueDateMillis"])]
)
data class JournalNoteEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String,
    val content: String,
    val tag: String = "NOTE", // "NOTE", "BOOKMARK", "REMINDER", "RULE"
    val dueDateMillis: Long? = null,
    val reminderAmount: Double? = null,
    val isCompleted: Boolean = false,
    val linkedGoalId: Long? = null,
    val activityType: String = "EXPENSE", // "EXPENSE" or "INCOME"
    val timestampMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "user_feedback")
data class UserFeedbackEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val feedbackType: String = "FEATURE_REQUEST", // "FEATURE_REQUEST", "BUG_REPORT", "GENERAL_FEEDBACK", "SATISFACTION"
    val rating: Int = 5,
    val message: String,
    val timestampMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "next_expenses",
    indices = [Index(value = ["nextDueDateMillis"])]
)
data class NextExpenseEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String,
    val amount: Double,
    val currency: String = "TZS",
    val category: String = "Home Utilities",
    val subcategory: String = "",
    val recurrenceType: String = "MONTHLY", // "MONTHLY", "NO_MONTHS", "CUSTOMIZABLE"
    val customIntervalDays: Int = 30, // For customizable frequency
    val nextDueDateMillis: Long = System.currentTimeMillis(),
    val lastPaymentDateMillis: Long? = null,
    val lastPaymentAmount: Double? = null,
    val isAddedToReminders: Boolean = false,
    val linkedReminderId: Long? = null,
    val notes: String = "",
    val isPaid: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis()
)
