package com.example.domain.backup

import com.example.domain.BackupFrequency
import org.json.JSONObject
import java.security.MessageDigest

/**
 * Unified metadata and payload models for GFinance Backup & Restore Architecture.
 *
 * Architecture:
 *   App Data -> Unified Backup Engine -> Backup Package -> Local Storage / Google Drive
 */

enum class BackupDestination(val displayName: String, val description: String) {
    LOCAL("Local Device", "Store on phone's internal and external local storage"),
    GOOGLE_DRIVE("Google Drive", "Sync and store on user's secure Google Drive account"),
    BOTH("Both (Local & Google Drive)", "Simultaneously protect data locally and in Google Drive cloud")
}

data class BackupManifest(
    val app: String = "GFinance",
    val appVersion: String = "1.0.0",
    val backupVersion: Int = 3,
    val backupFormat: String = "GFINANCE_BACKUP_V3",
    val timestamp: Long = System.currentTimeMillis(),
    val formattedDate: String = "",
    val sourceDevice: String = android.os.Build.MODEL ?: "Android Device",
    val targetDestination: BackupDestination = BackupDestination.LOCAL,
    val targetGoogleEmail: String = "",
    val checksumSha256: String = "",
    val dataCounts: BackupDataCounts = BackupDataCounts()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("app", app)
        put("appVersion", appVersion)
        put("backupVersion", backupVersion)
        put("backupFormat", backupFormat)
        put("timestamp", timestamp)
        put("formattedDate", formattedDate)
        put("sourceDevice", sourceDevice)
        put("destination", targetDestination.name)
        put("targetGoogleEmail", targetGoogleEmail)
        put("checksumSha256", checksumSha256)
        put("counts", dataCounts.toJson())
    }

    companion object {
        fun fromJson(json: JSONObject): BackupManifest {
            return BackupManifest(
                app = json.optString("app", "GFinance"),
                appVersion = json.optString("appVersion", "1.0.0"),
                backupVersion = json.optInt("backupVersion", json.optInt("version", 3)),
                backupFormat = json.optString("backupFormat", json.optString("backup_format", "GFINANCE_BACKUP_V3")),
                timestamp = json.optLong("timestamp", json.optLong("created_at_millis", System.currentTimeMillis())),
                formattedDate = json.optString("formattedDate", json.optString("created_at_formatted", "")),
                sourceDevice = json.optString("sourceDevice", "Android Device"),
                targetDestination = try {
                    BackupDestination.valueOf(json.optString("destination", "LOCAL"))
                } catch (_: Exception) {
                    BackupDestination.LOCAL
                },
                targetGoogleEmail = json.optString("targetGoogleEmail", json.optString("email", "")),
                checksumSha256 = json.optString("checksumSha256", ""),
                dataCounts = if (json.has("counts")) BackupDataCounts.fromJson(json.getJSONObject("counts")) else BackupDataCounts()
            )
        }
    }
}

data class BackupDataCounts(
    val transactionsCount: Int = 0,
    val accountsCount: Int = 0,
    val categoriesCount: Int = 0,
    val budgetsCount: Int = 0,
    val goalsCount: Int = 0,
    val habitsCount: Int = 0,
    val notesCount: Int = 0,
    val nextExpensesCount: Int = 0,
    val allocationGroupsCount: Int = 0,
    val allocationSubdivisionsCount: Int = 0,
    val allocationBucketsCount: Int = 0,
    val rateGuidesCount: Int = 0,
    val settingsCount: Int = 0
) {
    val totalRecordsCount: Int
        get() = transactionsCount + accountsCount + categoriesCount + budgetsCount +
                goalsCount + habitsCount + notesCount + nextExpensesCount +
                allocationGroupsCount + allocationSubdivisionsCount + allocationBucketsCount + rateGuidesCount

    fun toJson(): JSONObject = JSONObject().apply {
        put("transactions", transactionsCount)
        put("accounts", accountsCount)
        put("categories", categoriesCount)
        put("budgets", budgetsCount)
        put("goals", goalsCount)
        put("habits", habitsCount)
        put("notes", notesCount)
        put("nextExpenses", nextExpensesCount)
        put("allocationGroups", allocationGroupsCount)
        put("allocationSubdivisions", allocationSubdivisionsCount)
        put("allocationBuckets", allocationBucketsCount)
        put("rateGuides", rateGuidesCount)
        put("settings", settingsCount)
        put("totalRecords", totalRecordsCount)
    }

    companion object {
        fun fromJson(json: JSONObject): BackupDataCounts {
            return BackupDataCounts(
                transactionsCount = json.optInt("transactions", 0),
                accountsCount = json.optInt("accounts", 0),
                categoriesCount = json.optInt("categories", 0),
                budgetsCount = json.optInt("budgets", 0),
                goalsCount = json.optInt("goals", 0),
                habitsCount = json.optInt("habits", 0),
                notesCount = json.optInt("notes", 0),
                nextExpensesCount = json.optInt("nextExpenses", 0),
                allocationGroupsCount = json.optInt("allocationGroups", 0),
                allocationSubdivisionsCount = json.optInt("allocationSubdivisions", 0),
                allocationBucketsCount = json.optInt("allocationBuckets", 0),
                rateGuidesCount = json.optInt("rateGuides", 0),
                settingsCount = json.optInt("settings", 0)
            )
        }
    }
}

/**
 * Represents an inspectable/restorable backup item regardless of origin.
 */
data class BackupItem(
    val id: String,
    val fileName: String,
    val destination: BackupDestination,
    val timestamp: Long,
    val formattedDateTime: String,
    val fileSizeBytes: Long,
    val counts: BackupDataCounts,
    val baseCurrency: String,
    val appMode: String,
    val targetEmail: String = "",
    val folderName: String = "",
    val isValid: Boolean = true,
    val integrityVerified: Boolean = true,
    val isLatest: Boolean = false,
    val isEncrypted: Boolean = false,
    val isSafetySnapshot: Boolean = false,
    val customNote: String = "",
    val rawJson: String = "",
    val sourceFilePath: String? = null
)

/**
 * Selective Restore Options allowing fine-grained data recovery.
 */
data class SelectiveRestoreOptions(
    val restoreTransactions: Boolean = true,
    val restoreAccounts: Boolean = true,
    val restoreBudgets: Boolean = true,
    val restoreGoals: Boolean = true,
    val restoreHabits: Boolean = true,
    val restoreNotes: Boolean = true,
    val restoreSettings: Boolean = true
)

/**
 * Result of creating a backup operation.
 */
data class BackupOperationResult(
    val success: Boolean,
    val message: String,
    val timestamp: Long = System.currentTimeMillis(),
    val fileName: String = "",
    val fileSizeBytes: Long = 0L,
    val counts: BackupDataCounts = BackupDataCounts(),
    val destination: BackupDestination = BackupDestination.LOCAL,
    val checksumSha256: String = "",
    val errorMessage: String? = null
)

/**
 * Result of validating a backup prior to restoration.
 */
data class BackupValidationResult(
    val isValid: Boolean,
    val backupVersion: Int = 3,
    val appVersion: String = "1.0.0",
    val formattedDate: String = "",
    val timestamp: Long = 0L,
    val baseCurrency: String = "TZS",
    val appMode: String = "LEARNER",
    val counts: BackupDataCounts = BackupDataCounts(),
    val integrityVerified: Boolean = false,
    val checksum: String = "",
    val manifest: BackupManifest? = null,
    val rawJson: String = "",
    val errorMessage: String? = null
)

/**
 * Result of executing a restore.
 */
data class RestoreOperationResult(
    val success: Boolean,
    val message: String,
    val restoredRecordsCount: Int = 0,
    val restoredSettingsCount: Int = 0,
    val safetyBackupFile: String? = null,
    val errorMessage: String? = null
)

/**
 * Global Backup & Restore Configuration State.
 */
data class BackupSystemConfig(
    val preferredDestination: BackupDestination = BackupDestination.LOCAL,
    val isAutoBackupEnabled: Boolean = true,
    val autoFrequency: BackupFrequency = BackupFrequency.DAILY,
    val googleAccountEmail: String = "",
    val isGoogleAccountConnected: Boolean = false,
    val driveFolderName: String = "GFinance_Backups",
    val maxRetentionCount: Int = 10,
    val lastBackupTimestamp: Long = 0L,
    val lastBackupFormatted: String = "Never",
    val lastBackupDestination: BackupDestination = BackupDestination.LOCAL,
    val lastBackupSizeBytes: Long = 0L,
    val lastBackupFileName: String = "",
    val lastStatusMessage: String = "Ready for manual or automatic backup.",
    val lastStatusIsError: Boolean = false,
    val lastSafetySnapshotFile: String? = null,
    val lastRestoredBackupName: String? = null,
    val canRollback: Boolean = false
)

object BackupIntegrity {
    fun computeSha256(content: String): String {
        return try {
            val md = MessageDigest.getInstance("SHA-256")
            val digest = md.digest(content.toByteArray(Charsets.UTF_8))
            digest.joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            ""
        }
    }
}

/**
 * UI State for SAF Custom File Location Export.
 */
sealed interface BackupExportState {
    data object Idle : BackupExportState
    data object Preparing : BackupExportState
    data object Saving : BackupExportState
    data class Success(
        val fileName: String,
        val bytesWritten: Long,
        val formattedDate: String,
        val recordsCount: Int
    ) : BackupExportState
    data class Error(val message: String) : BackupExportState
    data object Cancelled : BackupExportState
}

