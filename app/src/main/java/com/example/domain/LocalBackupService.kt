package com.example.domain

import android.content.Context
import android.net.Uri
import com.example.domain.backup.BackupEngine
import com.example.domain.backup.BackupValidationResult
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Service for inspecting, validating, and managing local backups.
 * Delegates to the unified [BackupEngine] while preserving backwards compatibility.
 */
object LocalBackupService {

    const val CURRENT_BACKUP_VERSION = BackupEngine.CURRENT_BACKUP_VERSION
    const val BACKUP_FORMAT_TAG = BackupEngine.BACKUP_FORMAT_TAG
    const val LEGACY_BACKUP_FORMAT_TAG = BackupEngine.LEGACY_V2_TAG
    const val BACKUP_SIGNATURE = BackupEngine.BACKUP_SIGNATURE

    data class BackupInspectionResult(
        val isValid: Boolean,
        val backupVersion: Int = 3,
        val appVersion: String = "1.0.0",
        val formattedDate: String = "",
        val timestamp: Long = 0L,
        val totalRecordsCount: Int = 0,
        val transactionsCount: Int = 0,
        val accountsCount: Int = 0,
        val categoriesCount: Int = 0,
        val budgetsCount: Int = 0,
        val goalsCount: Int = 0,
        val habitsCount: Int = 0,
        val notesCount: Int = 0,
        val nextExpensesCount: Int = 0,
        val settingsCount: Int = 0,
        val baseCurrency: String = "TZS",
        val rawJson: String = "",
        val errorMessage: String? = null
    )

    /**
     * Inspects a local backup file from a Uri and extracts summary information.
     */
    fun inspectBackupFile(context: Context, uri: Uri): BackupInspectionResult {
        val result = BackupEngine.validateBackupFile(context, uri)
        return fromValidationResult(result)
    }

    /**
     * Validates and inspects raw backup JSON text.
     */
    fun inspectBackupJson(jsonString: String): BackupInspectionResult {
        val result = BackupEngine.validateBackupJson(jsonString)
        return fromValidationResult(result)
    }

    private fun fromValidationResult(res: BackupValidationResult): BackupInspectionResult {
        return BackupInspectionResult(
            isValid = res.isValid,
            backupVersion = res.backupVersion,
            appVersion = res.appVersion,
            formattedDate = res.formattedDate,
            timestamp = res.timestamp,
            totalRecordsCount = res.counts.totalRecordsCount,
            transactionsCount = res.counts.transactionsCount,
            accountsCount = res.counts.accountsCount,
            categoriesCount = res.counts.categoriesCount,
            budgetsCount = res.counts.budgetsCount,
            goalsCount = res.counts.goalsCount,
            habitsCount = res.counts.habitsCount,
            notesCount = res.counts.notesCount,
            nextExpensesCount = res.counts.nextExpensesCount,
            settingsCount = res.counts.settingsCount,
            baseCurrency = res.baseCurrency,
            rawJson = res.rawJson,
            errorMessage = res.errorMessage
        )
    }

    /**
     * Creates an automated safety backup file in internal storage before a destructive restore or reset.
     */
    fun createSafetyBackup(context: Context, backupContent: String): File? {
        return try {
            val dir = File(context.filesDir, "safety_backups").apply { if (!exists()) mkdirs() }
            val fileName = "Safety_Backup_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.json"
            val file = File(dir, fileName)
            file.writeText(backupContent)
            file
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Cleans up safety backups older than 7 days to free storage.
     */
    fun cleanupOldSafetyBackups(context: Context): Int {
        var count = 0
        try {
            val dir = File(context.filesDir, "safety_backups")
            if (dir.exists()) {
                val sevenDaysAgo = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000L
                dir.listFiles()?.forEach { f ->
                    if (f.isFile && f.lastModified() < sevenDaysAgo) {
                        if (f.delete()) count++
                    }
                }
            }
        } catch (_: Exception) {}
        return count
    }

    /**
     * Generates standard file name for complete local backup.
     */
    fun generateBackupFileName(): String {
        return BackupEngine.generateFileName("GFinance_Backup")
    }

    /**
     * Generates standard file name for MMBAK compatible export.
     */
    fun generateMmbakExportFileName(): String {
        val dateStr = SimpleDateFormat("yyyy-MM-dd_HHmmss", Locale.US).format(Date())
        return "GFinance_MMBAK_Export_$dateStr.mmbak"
    }
}
