package com.example.data.migration

/**
 * Intermediate normalized data representation for the financial persistence architecture.
 * Decouples external formats (.mmbak, JSON, CSV, Legacy DB) from the live Room database.
 */
data class NormalizedAccount(
    val sourceId: String,
    val name: String,
    val type: String = "CHECKING",
    val groupName: String = "Banks",
    val currency: String = "TZS",
    val openingBalance: Double = 0.0,
    val currentBalance: Double = 0.0,
    val colorHex: String = "#1E3A8A",
    val isHidden: Boolean = false,
    val isExcludedFromWealth: Boolean = false,
    val description: String = ""
)

data class NormalizedCategory(
    val sourceId: String,
    val name: String,
    val type: String = "EXPENSE", // "EXPENSE" or "INCOME"
    val parentName: String? = null,
    val parentSourceId: String? = null,
    val subcategories: List<String> = emptyList(),
    val icon: String = "",
    val colorHex: String = "#60B410"
)

data class NormalizedTransaction(
    val sourceId: String,
    val title: String,
    val amount: Double,
    val currency: String = "TZS",
    val type: String = "EXPENSE", // "EXPENSE", "INCOME", "TRANSFER", "ADJUSTMENT"
    val accountSourceId: String? = null,
    val accountName: String? = null,
    val categorySourceId: String? = null,
    val categoryName: String? = null,
    val subcategoryName: String? = null,
    val dateMillis: Long = System.currentTimeMillis(),
    val notes: String = "",
    val isTransfer: Boolean = false,
    val transferPairSourceId: String? = null,
    val targetAccountSourceId: String? = null,
    val targetAccountName: String? = null,
    val transferFee: Double = 0.0
)

data class NormalizedTransfer(
    val sourceId: String,
    val fromAccountSourceId: String? = null,
    val fromAccountName: String,
    val toAccountSourceId: String? = null,
    val toAccountName: String,
    val amount: Double,
    val currency: String = "TZS",
    val dateMillis: Long = System.currentTimeMillis(),
    val description: String = "",
    val notes: String = "",
    val transferFee: Double = 0.0,
    val status: String = "COMPLETED"
)

data class NormalizedCurrency(
    val code: String,
    val name: String,
    val symbol: String = "/=",
    val decimalPlaces: Int = 2,
    val isDefault: Boolean = false
)

data class NormalizedSetting(
    val key: String,
    val value: String,
    val valueType: String = "STRING"
)

data class BackupManifest(
    val backupFormat: String = "MMBAK",
    val backupVersion: Int = 2,
    val appVersion: String = "1.0.0",
    val databaseVersion: Int = 11,
    val createdAt: Long = System.currentTimeMillis(),
    val currency: String = "TZS",
    val totalTransactions: Int = 0,
    val totalAccounts: Int = 0,
    val totalCategories: Int = 0,
    val totalTransfers: Int = 0
)

data class NormalizedFinancialPackage(
    val manifest: BackupManifest = BackupManifest(),
    val currencies: List<NormalizedCurrency> = emptyList(),
    val accountGroups: List<String> = emptyList(),
    val accounts: List<NormalizedAccount> = emptyList(),
    val categories: List<NormalizedCategory> = emptyList(),
    val transactions: List<NormalizedTransaction> = emptyList(),
    val transfers: List<NormalizedTransfer> = emptyList(),
    val settings: List<NormalizedSetting> = emptyList(),
    val warnings: List<String> = emptyList()
)
