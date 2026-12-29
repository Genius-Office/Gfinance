package com.example.domain.importer

import com.example.data.local.ImportBatchEntity
import java.util.UUID

enum class ImportFormat(val displayName: String, val extensions: List<String>) {
    MMBAK("Money Manager (.mmbak)", listOf("mmbak", "db", "sqlite")),
    XLSX("Excel Workbook (.xlsx)", listOf("xlsx")),
    XLS_XML("Excel XML (.xls)", listOf("xls", "xml")),
    CSV("CSV / Delimited (.csv)", listOf("csv", "tsv", "txt")),
    JSON("JSON Backup (.json)", listOf("json", "gfenc")),
    UNKNOWN("Unsupported File", emptyList())
}

enum class ImportStage(val stepIndex: Int, val shortLabel: String, val title: String) {
    UPLOAD(0, "Upload", "Choose Financial File"),
    ANALYSE(1, "Analyse", "Inspect Detected Data"),
    MAP_FIELDS(2, "Map", "Map & Confirm Fields"),
    RECONCILE(3, "Reconcile", "Match Accounts & Categories"),
    VALIDATE(4, "Validate", "Validate & Deduplicate"),
    PREVIEW(5, "Preview", "Review & Edit Records"),
    CONFIRM(6, "Confirm", "Final Import Summary"),
    COMPLETE(7, "Done", "Import Complete")
}

data class ImportFileMetadata(
    val fileName: String,
    val fileSizeBytes: Long,
    val sha256: String,
    val detectedFormat: ImportFormat,
    val previouslyImportedBatch: ImportBatchEntity? = null
)

data class DatasetSheet(
    val id: String,
    val name: String,
    val headers: List<String>,
    val rows: List<List<String>>,
    val isStructuredNative: Boolean = false,
    val summaryStats: Map<String, Int> = emptyMap()
) {
    val totalRowCount: Int get() = rows.size
    val sampleRows: List<List<String>> get() = rows.take(5)
}

enum class CanonicalField(val displayName: String, val isRequired: Boolean = false) {
    DATE("Date / Time", true),
    AMOUNT("Amount", true),
    DEBIT("Debit (Outflow)"),
    CREDIT("Credit (Inflow)"),
    TYPE("Transaction Type"),
    ACCOUNT("Account"),
    TO_ACCOUNT("Destination Account (Transfer)"),
    CATEGORY("Category"),
    SUBCATEGORY("Subcategory"),
    TITLE("Title / Description"),
    NOTES("Notes / Memo"),
    CURRENCY("Currency"),
    FEE("Fee / Charge"),
    REFERENCE("Reference / ID"),
    TAGS("Tags / Status"),
    IGNORE("Ignore Column")
}

enum class MappingConfidence(val label: String) {
    HIGH("High"),
    NEEDS_CONFIRMATION("Confirm"),
    UNCERTAIN("Uncertain")
}

data class ColumnMappingEntry(
    val columnIndex: Int,
    val headerName: String,
    val mappedField: CanonicalField,
    val confidence: MappingConfidence,
    val sampleValues: List<String> = emptyList(),
    val reason: String = ""
)

enum class DateOrderPreference(val label: String, val example: String) {
    AUTO("Auto-detect", "Infer from values"),
    DMY("Day / Month / Year", "31/12/2025"),
    MDY("Month / Day / Year", "12/31/2025"),
    YMD("Year / Month / Day", "2025-12-31")
}

data class ImportMappingProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val format: ImportFormat,
    val headerSignature: List<String>,
    val fieldByColumnIndex: Map<Int, CanonicalField>,
    val dateOrder: DateOrderPreference = DateOrderPreference.AUTO,
    val defaultCurrency: String = "TZS",
    val createdAtMillis: Long = System.currentTimeMillis()
)

enum class ValidationSeverity {
    BLOCKING_ERROR,
    WARNING,
    INFO
}

data class ValidationIssue(
    val severity: ValidationSeverity,
    val code: String,
    val message: String
)

enum class DuplicateStatus(val label: String) {
    NEW("New"),
    POSSIBLE_DUPLICATE("Possible Duplicate"),
    CONFIRMED_DUPLICATE("Duplicate")
}

data class SourceAccountHint(
    val sourceId: String,
    val name: String,
    val type: String = "CHECKING",
    val group: String = "Banks",
    val currency: String = "TZS",
    val initialBalance: Double = 0.0,
    val currentBalance: Double = 0.0,
    val description: String = ""
)

data class SourceCategoryHint(
    val sourceId: String,
    val name: String,
    val type: String = "EXPENSE", // "EXPENSE" or "INCOME"
    val parentName: String? = null,
    val subcategories: List<String> = emptyList()
)

data class ImportTransactionDraft(
    val draftId: String = UUID.randomUUID().toString(),
    val sourceRowNumber: Int,
    val sourceUid: String? = null,
    val dateMillis: Long,
    val rawDateText: String = "",
    val hasValidDate: Boolean = true,
    val type: String, // "EXPENSE", "INCOME", "TRANSFER", "ADJUSTMENT"
    val amount: Double,
    val currency: String = "TZS",
    val sourceAccountName: String = "",
    val sourceToAccountName: String = "",
    val sourceCategoryName: String = "",
    val sourceSubcategoryName: String = "",
    val title: String = "",
    val notes: String = "",
    val fee: Double = 0.0,
    val referenceCode: String = "",
    val tags: String = "",
    val isSampleRow: Boolean = false,
    val issues: List<ValidationIssue> = emptyList(),
    val duplicateStatus: DuplicateStatus = DuplicateStatus.NEW,
    val duplicateMatchSummary: String? = null,
    val isIncluded: Boolean = true,
    // Optional per-row inline overrides from Stage 6
    val overrideAccountId: Long? = null,
    val overrideToAccountId: Long? = null,
    val overrideCategoryName: String? = null,
    val overrideSubcategoryName: String? = null
) {
    val hasBlockingError: Boolean
        get() = issues.any { it.severity == ValidationSeverity.BLOCKING_ERROR }

    val hasWarning: Boolean
        get() = issues.any { it.severity == ValidationSeverity.WARNING }
}

enum class AccountReconciliationAction(val label: String) {
    USE_EXISTING("Use Existing"),
    CREATE_NEW("Create New"),
    SKIP("Skip Rows")
}

data class AccountReconciliationItem(
    val sourceKey: String,
    val sourceName: String,
    val sourceCurrency: String,
    val inferredType: String,
    val inferredGroup: String,
    val sourceDescription: String = "",
    val transactionCount: Int,
    val suggestedExistingAccountId: Long? = null,
    val suggestedExistingAccountName: String? = null,
    val matchConfidence: Int = 0, // 0..100
    val matchReason: String = "",
    val action: AccountReconciliationAction = AccountReconciliationAction.CREATE_NEW,
    val selectedExistingAccountId: Long? = null,
    val newAccountName: String = sourceName,
    val newAccountType: String = inferredType,
    val newAccountGroup: String = inferredGroup,
    val newAccountCurrency: String = sourceCurrency,
    val newAccountOpeningBalance: Double = 0.0
)

enum class CategoryReconciliationAction(val label: String) {
    USE_EXISTING("Use Existing"),
    CREATE_NEW("Create New"),
    UNASSIGNED("Uncategorized"),
    SKIP("Skip Rows")
}

data class CategoryReconciliationItem(
    val sourceKey: String,
    val sourceName: String,
    val categoryType: String, // Strictly "EXPENSE" or "INCOME"
    val transactionCount: Int,
    val suggestedExistingCategoryName: String? = null,
    val matchConfidence: Int = 0,
    val matchReason: String = "",
    val action: CategoryReconciliationAction = CategoryReconciliationAction.CREATE_NEW,
    val selectedExistingCategoryName: String? = null,
    val newCategoryName: String = sourceName
)

data class SubcategoryReconciliationItem(
    val sourceKey: String, // "$categoryType|$parentSourceKey|$subSourceKey"
    val sourceName: String,
    val parentSourceKey: String,
    val parentSourceName: String,
    val categoryType: String, // "EXPENSE" or "INCOME"
    val transactionCount: Int,
    val suggestedExistingSubcategoryName: String? = null,
    val matchConfidence: Int = 0,
    val action: CategoryReconciliationAction = CategoryReconciliationAction.CREATE_NEW,
    val selectedExistingSubcategoryName: String? = null,
    val newSubcategoryName: String = sourceName
)

data class CurrencyReconciliationItem(
    val sourceCode: String,
    val normalizedCode: String,
    val transactionCount: Int,
    val wasAliased: Boolean
)

data class ReconciliationState(
    val accounts: List<AccountReconciliationItem> = emptyList(),
    val expenseCategories: List<CategoryReconciliationItem> = emptyList(),
    val incomeCategories: List<CategoryReconciliationItem> = emptyList(),
    val expenseSubcategories: List<SubcategoryReconciliationItem> = emptyList(),
    val incomeSubcategories: List<SubcategoryReconciliationItem> = emptyList(),
    val currencies: List<CurrencyReconciliationItem> = emptyList()
)

data class ParsedImportDocument(
    val metadata: ImportFileMetadata,
    val sheets: List<DatasetSheet>,
    val selectedSheetId: String,
    val isStructuredNative: Boolean,
    val requiresPassphrase: Boolean = false,
    val dateAmbiguityDetected: Boolean = false,
    val detectedDateOrder: DateOrderPreference = DateOrderPreference.AUTO,
    val columnMappings: List<ColumnMappingEntry> = emptyList(),
    val sourceAccounts: List<SourceAccountHint> = emptyList(),
    val sourceCategories: List<SourceCategoryHint> = emptyList(),
    val drafts: List<ImportTransactionDraft> = emptyList(),
    val parserWarnings: List<String> = emptyList()
)

data class ImportCommitPreview(
    val totalRead: Int,
    val totalIncluded: Int,
    val expenseCount: Int,
    val incomeCount: Int,
    val transferCount: Int,
    val adjustmentCount: Int,
    val skippedCount: Int,
    val duplicatesSkippedCount: Int,
    val blockingErrorCount: Int,
    val warningCount: Int,
    val accountsToLink: Int,
    val accountsToCreate: List<AccountReconciliationItem>,
    val categoriesToCreate: List<CategoryReconciliationItem>,
    val subcategoriesToCreate: List<SubcategoryReconciliationItem>,
    val netBalanceImpactByAccount: Map<String, Pair<Double, String>>
)

data class ImportExecutionReport(
    val batchUuid: String,
    val fileName: String,
    val fileFormat: ImportFormat,
    val totalRowsRead: Int,
    val importedCount: Int,
    val expensesCount: Int,
    val incomeCount: Int,
    val transfersCount: Int,
    val skippedCount: Int,
    val duplicatesSkippedCount: Int,
    val accountsLinked: Int,
    val accountsCreated: Int,
    val categoriesLinked: Int,
    val categoriesCreated: Int,
    val subcategoriesCreated: Int,
    val balanceDeltaByAccount: Map<String, Pair<Double, String>>,
    val warnings: List<String> = emptyList()
)
