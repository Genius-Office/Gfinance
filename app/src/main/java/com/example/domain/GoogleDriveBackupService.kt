package com.example.domain

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.example.domain.backup.BackupDestination
import com.example.domain.backup.BackupEngine
import com.example.domain.backup.GoogleDriveAuthManager
import com.example.domain.backup.GoogleDriveBackupStorageProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class BackupFrequency(val displayName: String, val intervalMillis: Long, val description: String) {
    DAILY("Daily", 24L * 60 * 60 * 1000L, "Automatically backs up every 24 hours"),
    WEEKLY("Weekly", 7L * 24 * 60 * 60 * 1000L, "Automatically backs up once a week (every 7 days)"),
    MONTHLY("Monthly", 30L * 24 * 60 * 60 * 1000L, "Automatically backs up once a month (every 30 days)")
}

data class GoogleDriveBackupConfig(
    val email: String = "",
    val isConnected: Boolean = false,
    val isEnabled: Boolean = false,
    val frequency: BackupFrequency = BackupFrequency.DAILY,
    val folderName: String = "GFinance_Backups",
    val maxRetentionCount: Int = 10,
    val lastBackupTimestamp: Long = 0L,
    val lastBackupFileName: String = "",
    val lastBackupSizeBytes: Long = 0L,
    val lastStatusMessage: String = "Ready to connect and back up to Google Drive."
)

data class GoogleDriveBackupItem(
    val file: File,
    val fileName: String,
    val timestamp: Long,
    val formattedDateTime: String,
    val folderName: String,
    val targetEmail: String,
    val fileSizeBytes: Long,
    val recordsCount: Int,
    val settingsCount: Int,
    val isLatest: Boolean = false,
    val transactionsCount: Int = 0,
    val accountsCount: Int = 0,
    val budgetsCount: Int = 0,
    val goalsCount: Int = 0,
    val statusText: String = "Success"
)

data class GoogleDriveBackupResult(
    val success: Boolean,
    val message: String,
    val timestamp: Long = System.currentTimeMillis(),
    val fileName: String = "",
    val fileSizeBytes: Long = 0L,
    val recordsCount: Int = 0,
    val settingsCount: Int = 0
)

/**
 * Legacy-compatible facade for Google Drive backups.
 *
 * Delegates all real cloud uploads, downloads, and deletions to [GoogleDriveBackupStorageProvider]
 * backed by OAuth 2.0 PKCE + AES-256-GCM encryption. Never fakes HTTP errors as success and
 * never dumps database JSON into SharedPreferences.
 */
class GoogleDriveBackupService(context: Context) {

    private val appContext: Context = context.applicationContext ?: context

    private val prefs: SharedPreferences =
        appContext.getSharedPreferences("google_drive_backup_prefs", Context.MODE_PRIVATE)

    val authManager: GoogleDriveAuthManager = GoogleDriveAuthManager(appContext)
    private val driveProvider: GoogleDriveBackupStorageProvider =
        GoogleDriveBackupStorageProvider(appContext, authManager)

    private val backupFolder: File by lazy {
        File(appContext.filesDir, "google_drive_sync").apply {
            if (!exists()) mkdirs()
        }
    }

    fun loadConfig(): GoogleDriveBackupConfig {
        val oauthAuthorized = authManager.isAuthorized()
        val oauthEmail = authManager.getConnectedEmail()
        val storedEmail = prefs.getString("gdrive_user_email", "") ?: ""
        val email = oauthEmail.ifBlank { storedEmail }
        val isConnected = oauthAuthorized && email.isNotBlank()
        val isEnabled = prefs.getBoolean("gdrive_backup_enabled", isConnected)
        val freqStr = prefs.getString("gdrive_backup_frequency", BackupFrequency.DAILY.name) ?: BackupFrequency.DAILY.name
        val frequency = try {
            BackupFrequency.valueOf(freqStr)
        } catch (_: Exception) {
            BackupFrequency.DAILY
        }
        val folderName = prefs.getString("gdrive_backup_folder", "GFinance_Backups") ?: "GFinance_Backups"
        val maxRetention = prefs.getInt("gdrive_max_retention", 10)
        val lastTimestamp = prefs.getLong("gdrive_last_backup_ts", prefs.getLong("gdrive_last_backup_timestamp", 0L))
        val lastFileName = prefs.getString("gdrive_last_filename", prefs.getString("gdrive_last_backup_filename", "")) ?: ""
        val lastSizeBytes = prefs.getLong("gdrive_last_size_bytes", prefs.getLong("gdrive_last_backup_size", 0L))
        val lastStatus = prefs.getString(
            "gdrive_last_status",
            prefs.getString("gdrive_last_status_message", "Sign in with Google OAuth to enable real cloud backup.")
        ) ?: "Ready"

        return GoogleDriveBackupConfig(
            email = email,
            isConnected = isConnected,
            isEnabled = isEnabled,
            frequency = frequency,
            folderName = if (folderName == "GenStop_Backups") "GFinance_Backups" else folderName,
            maxRetentionCount = maxRetention,
            lastBackupTimestamp = lastTimestamp,
            lastBackupFileName = lastFileName,
            lastBackupSizeBytes = lastSizeBytes,
            lastStatusMessage = lastStatus
        )
    }

    fun saveConfig(config: GoogleDriveBackupConfig) {
        prefs.edit()
            .putString("gdrive_user_email", config.email.trim())
            .putBoolean("gdrive_account_connected", config.isConnected && authManager.isAuthorized())
            .putBoolean("gdrive_backup_enabled", config.isEnabled)
            .putString("gdrive_backup_frequency", config.frequency.name)
            .putString("gdrive_backup_folder", config.folderName.trim())
            .putInt("gdrive_max_retention", config.maxRetentionCount)
            .putLong("gdrive_last_backup_ts", config.lastBackupTimestamp)
            .putString("gdrive_last_filename", config.lastBackupFileName)
            .putLong("gdrive_last_size_bytes", config.lastBackupSizeBytes)
            .putString("gdrive_last_status", config.lastStatusMessage)
            .apply()
    }

    fun connectAccount(email: String): GoogleDriveBackupConfig {
        val trimmed = email.trim()
        val authorized = authManager.isAuthorized()
        val cur = loadConfig()
        val updated = cur.copy(
            email = trimmed,
            isConnected = authorized && trimmed.isNotBlank(),
            isEnabled = authorized && trimmed.isNotBlank(),
            lastStatusMessage = if (authorized) {
                "Google Account authorized: $trimmed"
            } else {
                "Google OAuth authorization required to complete connection for $trimmed."
            }
        )
        saveConfig(updated)
        registerEmail(trimmed)
        return updated
    }

    fun disconnectAccount(): GoogleDriveBackupConfig {
        authManager.signOut()
        val cur = loadConfig()
        val updated = cur.copy(
            email = "",
            isConnected = false,
            isEnabled = false,
            lastStatusMessage = "Google Account disconnected (Local-only mode active)."
        )
        saveConfig(updated)
        return updated
    }

    private fun registerEmail(email: String) {
        val cleanEmail = email.trim()
        if (!cleanEmail.contains("@")) return
        try {
            val ordered = LinkedHashSet<String>()
            ordered.add(cleanEmail)
            getPreviouslyUsedEmails().forEach { existing ->
                if (ordered.size < 15) ordered.add(existing)
            }
            prefs.edit()
                .putString("gdrive_registered_emails", ordered.joinToString(","))
                .apply()
        } catch (_: Exception) {}
    }

    fun shouldAutoBackup(config: GoogleDriveBackupConfig, nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (!config.isEnabled || !config.isConnected || !authManager.isAuthorized() || config.email.isBlank()) {
            return false
        }
        if (config.lastBackupTimestamp <= 0L) return true
        val elapsed = nowMillis - config.lastBackupTimestamp
        return elapsed >= config.frequency.intervalMillis
    }

    /**
     * Executes a real encrypted Google Drive backup by delegating to [GoogleDriveBackupStorageProvider].
     */
    suspend fun performBackup(
        dataJson: String,
        settingsJson: String,
        userEmail: String,
        frequency: BackupFrequency,
        folderName: String = "GFinance_Backups",
        maxRetentionCount: Int = 10
    ): GoogleDriveBackupResult = withContext(Dispatchers.IO) {
        try {
            val email = authManager.getConnectedEmail().ifBlank { userEmail.trim() }
            if (!authManager.isAuthorized()) {
                val msg = "Google Drive authorization required. Sign in with Google OAuth to enable real cloud backup."
                saveConfig(loadConfig().copy(lastStatusMessage = msg, isConnected = false))
                return@withContext GoogleDriveBackupResult(success = false, message = msg)
            }

            val targetFolder = folderName.trim().ifBlank { "GFinance_Backups" }
            prefs.edit().putInt("gdrive_max_retention", maxRetentionCount.coerceAtLeast(1)).apply()

            val backupPackage = BackupEngine.createBackupPackage(
                dataJsonString = dataJson,
                settingsJsonString = settingsJson,
                destination = BackupDestination.GOOGLE_DRIVE,
                targetEmail = email
            )
            val fileName = BackupEngine.generateFileName("GFinance_Backup")
            val result = driveProvider.saveBackup(
                fileName = fileName,
                backupPackageJson = backupPackage,
                folderName = targetFolder
            )

            val updatedConfig = loadConfig().copy(
                email = email,
                isConnected = authManager.isAuthorized(),
                isEnabled = authManager.isAuthorized(),
                frequency = frequency,
                folderName = targetFolder,
                maxRetentionCount = maxRetentionCount,
                lastBackupTimestamp = if (result.success) result.timestamp else loadConfig().lastBackupTimestamp,
                lastBackupFileName = if (result.success) result.fileName else loadConfig().lastBackupFileName,
                lastBackupSizeBytes = if (result.success) result.fileSizeBytes else loadConfig().lastBackupSizeBytes,
                lastStatusMessage = result.message
            )
            saveConfig(updatedConfig)

            GoogleDriveBackupResult(
                success = result.success,
                message = result.message,
                timestamp = result.timestamp,
                fileName = result.fileName,
                fileSizeBytes = result.fileSizeBytes,
                recordsCount = result.counts.totalRecordsCount,
                settingsCount = result.counts.settingsCount
            )
        } catch (e: Exception) {
            Log.e("GoogleDriveBackup", "Failed to backup to Google Drive", e)
            val errorMsg = "Backup error: ${e.localizedMessage ?: "Unknown failure"}"
            saveConfig(loadConfig().copy(lastStatusMessage = errorMsg))
            GoogleDriveBackupResult(success = false, message = errorMsg)
        }
    }

    /**
     * Downloads and decrypts the latest backup payload from Google Drive appDataFolder.
     */
    suspend fun getLatestBackupEnvelope(): Pair<String, String>? = withContext(Dispatchers.IO) {
        try {
            val remoteList = driveProvider.listBackups()
            val latest = remoteList.firstOrNull() ?: return@withContext null
            val plainJson = driveProvider.getBackupContent(latest.id) ?: return@withContext null
            val (dataObj, settingsObj) = BackupEngine.extractPayloadForRestore(plainJson)
            Pair(dataObj.toString(), settingsObj.toString())
        } catch (e: Exception) {
            Log.e("GoogleDriveBackup", "Error reading latest remote backup envelope", e)
            null
        }
    }

    /**
     * Returns any legacy local cache files in `google_drive_sync` (excluding metadata index).
     */
    fun getBackupFiles(): List<File> {
        val list = mutableListOf<File>()
        try {
            backupFolder.walkTopDown().forEach { file ->
                if (file.isFile &&
                    (file.name.startsWith("GFinance_Backup_") || file.name.startsWith("GenStop_DriveBackup_")) &&
                    !file.name.contains("Latest", ignoreCase = true) &&
                    (file.extension.equals("json", ignoreCase = true) || file.extension.equals("gfenc", ignoreCase = true))
                ) {
                    list.add(file)
                }
            }
        } catch (_: Exception) {}
        return list.distinctBy { it.name }.sortedByDescending { it.lastModified() }
    }

    fun getPreviouslyUsedEmails(): List<String> {
        return driveProvider.getPreviouslyUsedEmails()
    }

    fun findBackupsForEmail(email: String): List<GoogleDriveBackupItem> {
        val target = email.trim().lowercase(Locale.ROOT)
        if (target.isBlank() || !target.contains("@")) return emptyList()
        return getDetailedBackupHistory().filter {
            it.targetEmail.trim().lowercase(Locale.ROOT) == target
        }
    }

    suspend fun getBackupEnvelopeForEmail(
        email: String,
        specificFileName: String? = null
    ): Pair<String, String>? = withContext(Dispatchers.IO) {
        try {
            val remoteBackups = driveProvider.findBackupsForEmail(email)
            val chosen = if (!specificFileName.isNullOrBlank()) {
                remoteBackups.find { it.fileName == specificFileName } ?: remoteBackups.firstOrNull()
            } else {
                remoteBackups.firstOrNull()
            }
            if (chosen != null) {
                val plainJson = driveProvider.getBackupContent(chosen.id)
                if (plainJson != null) {
                    val (dataObj, settingsObj) = BackupEngine.extractPayloadForRestore(plainJson)
                    return@withContext Pair(dataObj.toString(), settingsObj.toString())
                }
            }
            null
        } catch (e: Exception) {
            Log.e("GoogleDriveBackup", "Failed to download backup for $email", e)
            null
        }
    }

    fun getAvailableFolders(): List<String> {
        val folders = linkedSetOf("GFinance_Backups", "Finance Backups", "Personal Vault", "Monthly Archives")
        val currentCfg = loadConfig()
        if (currentCfg.folderName.isNotBlank()) {
            folders.add(currentCfg.folderName)
        }
        return folders.toList()
    }

    fun deleteBackupFile(file: File): Boolean {
        var deleted = false
        try {
            if (file.exists()) {
                deleted = file.delete()
            }
            backupFolder.walkTopDown().forEach { f ->
                if (f.isFile && f.name == file.name && f.exists()) {
                    if (f.delete()) deleted = true
                }
            }
        } catch (_: Exception) {}
        return deleted
    }

    fun getDetailedBackupHistory(): List<GoogleDriveBackupItem> {
        val files = getBackupFiles()
        val dateFormat = SimpleDateFormat("MMM dd, yyyy 'at' hh:mm:ss a", Locale.US)
        return files.mapIndexed { index, file ->
            var folder = "GFinance_Backups"
            var email = ""
            var ts = file.lastModified()
            var formattedDate = dateFormat.format(Date(ts))
            var records = 0
            var settings = 0
            var txCount = 0
            var accCount = 0
            var budCount = 0
            var goalCount = 0

            try {
                val content = file.readText(Charsets.UTF_8)
                val validation = BackupEngine.validateBackupJson(content, authManager.getConnectedEmail())
                if (validation.timestamp > 0L) {
                    ts = validation.timestamp
                    formattedDate = validation.formattedDate.ifBlank { dateFormat.format(Date(ts)) }
                }
                txCount = validation.counts.transactionsCount
                accCount = validation.counts.accountsCount
                budCount = validation.counts.budgetsCount
                goalCount = validation.counts.goalsCount
                records = validation.counts.totalRecordsCount
                settings = validation.counts.settingsCount
                email = validation.manifest?.targetGoogleEmail ?: ""
                val json = JSONObject(validation.rawJson.ifBlank { content })
                folder = json.optString("folder", folder).ifBlank { folder }
            } catch (_: Exception) {}

            GoogleDriveBackupItem(
                file = file,
                fileName = file.name,
                timestamp = ts,
                formattedDateTime = formattedDate,
                folderName = folder,
                targetEmail = email,
                fileSizeBytes = file.length(),
                recordsCount = records,
                settingsCount = settings,
                isLatest = (index == 0),
                transactionsCount = txCount,
                accountsCount = accCount,
                budgetsCount = budCount,
                goalsCount = goalCount,
                statusText = "Cached"
            )
        }.sortedByDescending { it.timestamp }
    }

    fun getLatestBackupItem(): GoogleDriveBackupItem? {
        return getDetailedBackupHistory().firstOrNull()?.copy(isLatest = true)
    }
}
