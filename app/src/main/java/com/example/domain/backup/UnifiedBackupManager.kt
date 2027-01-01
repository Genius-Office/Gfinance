package com.example.domain.backup

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import com.example.domain.BackupFrequency
import com.example.domain.backup.export.CustomExportResult
import com.example.domain.backup.export.CustomFileExporter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Unified Backup Manager orchestrating all backup and restore operations.
 *
 * Implements:
 * App Data -> Backup Engine -> Backup Package -> Local Storage / Encrypted Google Drive (OAuth 2.0 PKCE)
 */
class UnifiedBackupManager @JvmOverloads constructor(
    context: Context,
    autoRefreshOnInit: Boolean = true
) {

    companion object {
        private const val KEY_BACKUP_PASSPHRASE = "zero_knowledge_backup_passphrase"

        @Volatile
        private var INSTANCE: UnifiedBackupManager? = null

        fun getInstance(context: Context): UnifiedBackupManager {
            val appCtx = context.applicationContext ?: context
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: UnifiedBackupManager(appCtx).also { INSTANCE = it }
            }
        }
    }

    private val appContext: Context = context.applicationContext ?: context

    private val prefs: SharedPreferences =
        appContext.getSharedPreferences("unified_backup_system_prefs", Context.MODE_PRIVATE)

    private val managerScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    val authManager = GoogleDriveAuthManager(appContext)
    val localProvider = LocalBackupStorageProvider(appContext)
    val driveProvider = GoogleDriveBackupStorageProvider(appContext, authManager)
    val customFileExporter = CustomFileExporter(appContext.contentResolver)

    private val _config = MutableStateFlow(loadConfig())
    val config: StateFlow<BackupSystemConfig> = _config.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _availableBackups = MutableStateFlow<List<BackupItem>>(emptyList())
    val availableBackups: StateFlow<List<BackupItem>> = _availableBackups.asStateFlow()

    private val _detectedCloudBackup = MutableStateFlow<BackupItem?>(null)
    val detectedCloudBackup: StateFlow<BackupItem?> = _detectedCloudBackup.asStateFlow()

    private val _isCloudAuthorized = MutableStateFlow(authManager.isAuthorized())
    val isCloudAuthorized: StateFlow<Boolean> = _isCloudAuthorized.asStateFlow()

    private val _cloudSyncError = MutableStateFlow<String?>(null)
    val cloudSyncError: StateFlow<String?> = _cloudSyncError.asStateFlow()

    private val _backupPassphraseHint = MutableStateFlow(!getBackupPassphrase().isNullOrBlank())
    val backupPassphraseHint: StateFlow<Boolean> = _backupPassphraseHint.asStateFlow()

    init {
        localProvider.maxRetentionCount = _config.value.maxRetentionCount
        if (autoRefreshOnInit) {
            refreshBackups()
            if (authManager.isAuthorized()) {
                managerScope.launch {
                    discoverCloudBackups()
                }
            }
        }
    }

    fun close() {
        managerScope.cancel()
    }

    fun reloadConfig(): BackupSystemConfig {
        val cfg = loadConfig()
        localProvider.maxRetentionCount = cfg.maxRetentionCount
        _isCloudAuthorized.value = authManager.isAuthorized()
        _config.value = cfg
        return cfg
    }

    fun loadConfig(): BackupSystemConfig {
        val destStr = prefs.getString("backup_pref_destination", BackupDestination.LOCAL.name) ?: BackupDestination.LOCAL.name
        val dest = try { BackupDestination.valueOf(destStr) } catch (_: Exception) { BackupDestination.LOCAL }
        val autoEnabled = prefs.getBoolean("backup_auto_enabled", true)
        val freqStr = prefs.getString("backup_auto_frequency", BackupFrequency.DAILY.name) ?: BackupFrequency.DAILY.name
        val freq = try { BackupFrequency.valueOf(freqStr) } catch (_: Exception) { BackupFrequency.DAILY }

        val oauthAuthorized = authManager.isAuthorized()
        val oauthEmail = authManager.getConnectedEmail()
        val storedEmail = prefs.getString("backup_google_email", "") ?: ""
        val email = oauthEmail.ifBlank { storedEmail }
        val connected = oauthAuthorized && email.isNotBlank()

        val folder = prefs.getString("backup_drive_folder", "GFinance_Backups") ?: "GFinance_Backups"
        val maxRetention = prefs.getInt("backup_max_retention", 10).coerceAtLeast(1)
        val lastTs = prefs.getLong("backup_last_timestamp", 0L)
        val lastDestStr = prefs.getString("backup_last_dest", BackupDestination.LOCAL.name) ?: BackupDestination.LOCAL.name
        val lastDest = try { BackupDestination.valueOf(lastDestStr) } catch (_: Exception) { BackupDestination.LOCAL }
        val lastSize = prefs.getLong("backup_last_size", 0L)
        val lastFile = prefs.getString("backup_last_file", "") ?: ""
        val lastStatus = prefs.getString("backup_last_status", "Ready for backup") ?: "Ready for backup"
        val lastError = prefs.getBoolean("backup_last_error", false)

        val lastFormatted = if (lastTs > 0L) {
            SimpleDateFormat("MMM dd, yyyy 'at' hh:mm a", Locale.US).format(Date(lastTs))
        } else "Never"

        return BackupSystemConfig(
            preferredDestination = dest,
            isAutoBackupEnabled = autoEnabled,
            autoFrequency = freq,
            googleAccountEmail = email,
            isGoogleAccountConnected = connected,
            driveFolderName = folder,
            maxRetentionCount = maxRetention,
            lastBackupTimestamp = lastTs,
            lastBackupFormatted = lastFormatted,
            lastBackupDestination = lastDest,
            lastBackupSizeBytes = lastSize,
            lastBackupFileName = lastFile,
            lastStatusMessage = lastStatus,
            lastStatusIsError = lastError
        )
    }

    fun updateConfig(
        preferredDestination: BackupDestination? = null,
        isAutoBackupEnabled: Boolean? = null,
        autoFrequency: BackupFrequency? = null,
        driveFolderName: String? = null,
        maxRetentionCount: Int? = null
    ) {
        val cur = _config.value
        val updated = cur.copy(
            preferredDestination = preferredDestination ?: cur.preferredDestination,
            isAutoBackupEnabled = isAutoBackupEnabled ?: cur.isAutoBackupEnabled,
            autoFrequency = autoFrequency ?: cur.autoFrequency,
            driveFolderName = driveFolderName?.trim()?.ifBlank { cur.driveFolderName } ?: cur.driveFolderName,
            maxRetentionCount = (maxRetentionCount ?: cur.maxRetentionCount).coerceAtLeast(1)
        )

        prefs.edit()
            .putString("backup_pref_destination", updated.preferredDestination.name)
            .putBoolean("backup_auto_enabled", updated.isAutoBackupEnabled)
            .putString("backup_auto_frequency", updated.autoFrequency.name)
            .putString("backup_drive_folder", updated.driveFolderName)
            .putInt("backup_max_retention", updated.maxRetentionCount)
            .apply()

        localProvider.maxRetentionCount = updated.maxRetentionCount
        _config.value = updated

        if (updated.isAutoBackupEnabled) {
            BackupSyncScheduler.schedulePeriodicBackup(appContext, updated.autoFrequency)
        } else {
            BackupSyncScheduler.cancelScheduledBackups(appContext)
        }
    }

    /**
     * Completes real OAuth 2.0 + PKCE callback from Google Sign-In, persists encrypted tokens,
     * refreshes authorization state, and discovers available cloud backups.
     */
    suspend fun handleGoogleAuthCallback(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        finalizeAuthResult(authManager.handleAuthCallback(uri))
    }

    /**
     * Completes native Google Play Services AuthorizationClient sign-in (no browser redirect or
     * custom URI scheme required), persists encrypted token state, and discovers cloud backups.
     */
    suspend fun completeNativeGoogleAuth(accessToken: String): Result<String> = withContext(Dispatchers.IO) {
        finalizeAuthResult(authManager.completeNativeAuthorization(accessToken))
    }

    fun setCloudSyncError(message: String?) {
        _cloudSyncError.value = message
    }

    private suspend fun finalizeAuthResult(result: Result<String>): Result<String> {
        return result.fold(
            onSuccess = { email ->
                prefs.edit()
                    .putString("backup_google_email", email)
                    .putBoolean("backup_google_connected", true)
                    .apply()
                appContext.getSharedPreferences("google_drive_backup_prefs", Context.MODE_PRIVATE)
                    .edit()
                    .putString("gdrive_user_email", email)
                    .putBoolean("gdrive_account_connected", true)
                    .apply()

                _isCloudAuthorized.value = authManager.isAuthorized()
                _cloudSyncError.value = null
                _config.value = loadConfig()
                discoverCloudBackups()
                refreshBackups()
                Result.success(email)
            },
            onFailure = { err ->
                _isCloudAuthorized.value = authManager.isAuthorized()
                _cloudSyncError.value = err.localizedMessage ?: "Google OAuth authorization failed."
                _config.value = loadConfig()
                Result.failure(err)
            }
        )
    }

    /**
     * Queries real remote Google Drive appDataFolder backups for the authorized account.
     */
    suspend fun discoverCloudBackups(): List<BackupItem> = withContext(Dispatchers.IO) {
        _isCloudAuthorized.value = authManager.isAuthorized()
        if (!authManager.isAuthorized()) {
            _detectedCloudBackup.value = null
            _cloudSyncError.value = "Google Drive authorization required."
            return@withContext emptyList()
        }
        val remoteBackups = driveProvider.listBackups()
        _detectedCloudBackup.value = remoteBackups.firstOrNull()
        _cloudSyncError.value = driveProvider.lastError
        remoteBackups
    }

    /**
     * Retrieves the optional user-configured zero-knowledge backup passphrase (stored encrypted via Keystore).
     */
    fun getBackupPassphrase(): String? {
        return authManager.getEncryptedString(KEY_BACKUP_PASSPHRASE)?.takeIf { it.isNotBlank() }
    }

    /**
     * Sets or clears the optional zero-knowledge backup passphrase (stored encrypted via Keystore).
     */
    fun setBackupPassphrase(passphrase: String?) {
        val clean = passphrase?.trim()?.takeIf { it.isNotBlank() }
        authManager.putEncryptedString(KEY_BACKUP_PASSPHRASE, clean)
        _backupPassphraseHint.value = clean != null
    }

    fun connectGoogleAccount(email: String) {
        val trimmed = email.trim()
        prefs.edit()
            .putString("backup_google_email", trimmed)
            .putBoolean("backup_google_connected", authManager.isAuthorized() && trimmed.isNotBlank())
            .apply()

        appContext.getSharedPreferences("google_drive_backup_prefs", Context.MODE_PRIVATE)
            .edit()
            .putString("gdrive_user_email", trimmed)
            .putBoolean("gdrive_account_connected", authManager.isAuthorized() && trimmed.isNotBlank())
            .apply()

        _isCloudAuthorized.value = authManager.isAuthorized()
        _config.value = loadConfig()
        if (!authManager.isAuthorized()) {
            _cloudSyncError.value = "Google Drive OAuth sign-in required to access cloud backups."
        } else {
            detectCloudBackupForEmail(trimmed)
        }
    }

    fun disconnectGoogleAccount() {
        authManager.signOut()
        prefs.edit()
            .putString("backup_google_email", "")
            .putBoolean("backup_google_connected", false)
            .apply()

        appContext.getSharedPreferences("google_drive_backup_prefs", Context.MODE_PRIVATE)
            .edit()
            .putString("gdrive_user_email", "")
            .putBoolean("gdrive_account_connected", false)
            .apply()

        _isCloudAuthorized.value = false
        _cloudSyncError.value = null
        _detectedCloudBackup.value = null
        _config.value = loadConfig()
        refreshBackups()
    }

    fun detectCloudBackupForEmail(email: String) {
        managerScope.launch {
            try {
                val detected = driveProvider.findBackupsForEmail(email).firstOrNull()
                _detectedCloudBackup.value = detected
                _cloudSyncError.value = driveProvider.lastError
            } catch (e: Exception) {
                _cloudSyncError.value = e.localizedMessage
            }
        }
    }

    fun refreshBackups() {
        managerScope.launch {
            try {
                _isCloudAuthorized.value = authManager.isAuthorized()
                val localList = localProvider.listBackups()
                val driveList = if (authManager.isAuthorized()) {
                    driveProvider.listBackups().also {
                        _cloudSyncError.value = driveProvider.lastError
                    }
                } else {
                    emptyList()
                }
                val combined = (localList + driveList).distinctBy { it.id }.sortedByDescending { it.timestamp }
                _availableBackups.value = combined
                _detectedCloudBackup.value = driveList.firstOrNull()
            } catch (e: Exception) {
                _cloudSyncError.value = e.localizedMessage
            }
        }
    }

    /**
     * Checks if auto-backup is due.
     */
    fun isAutoBackupDue(): Boolean {
        val cfg = _config.value
        if (!cfg.isAutoBackupEnabled) return false
        if (cfg.lastBackupTimestamp <= 0L) return true
        val elapsed = System.currentTimeMillis() - cfg.lastBackupTimestamp
        return elapsed >= cfg.autoFrequency.intervalMillis
    }

    /**
     * Executes backup according to the requested destination (Local, Google Drive, or Both).
     */
    suspend fun executeBackup(
        dataJsonString: String,
        settingsJsonString: String,
        destination: BackupDestination = _config.value.preferredDestination,
        targetFolderName: String = _config.value.driveFolderName,
        isAuto: Boolean = false
    ): BackupOperationResult = withContext(Dispatchers.IO) {
        _isBusy.value = true
        try {
            val email = authManager.getConnectedEmail().ifBlank { _config.value.googleAccountEmail }
            val passphrase = getBackupPassphrase()
            localProvider.maxRetentionCount = _config.value.maxRetentionCount

            val backupPackage = BackupEngine.createBackupPackage(
                dataJsonString = dataJsonString,
                settingsJsonString = settingsJsonString,
                destination = destination,
                targetEmail = email
            )

            val fileName = BackupEngine.generateFileName(
                if (isAuto) "GFinance_AutoBackup" else "GFinance_Backup"
            )

            var lastResult: BackupOperationResult? = null

            // 1. Local backup if requested
            if (destination == BackupDestination.LOCAL || destination == BackupDestination.BOTH) {
                lastResult = localProvider.saveBackup(fileName, backupPackage, targetFolderName)
            }

            // 2. Real encrypted Google Drive backup if requested
            if (destination == BackupDestination.GOOGLE_DRIVE || destination == BackupDestination.BOTH) {
                val driveResult = driveProvider.saveBackup(
                    fileName = fileName,
                    backupPackageJson = backupPackage,
                    folderName = targetFolderName,
                    customPassphrase = passphrase
                )
                _isCloudAuthorized.value = authManager.isAuthorized()
                _cloudSyncError.value = if (driveResult.success) null else driveResult.message

                lastResult = if (destination == BackupDestination.BOTH) {
                    if (driveResult.success) {
                        lastResult?.copy(
                            destination = BackupDestination.BOTH,
                            message = "Backed up simultaneously to Local Storage and encrypted Google Drive cloud!"
                        ) ?: driveResult
                    } else {
                        lastResult?.copy(
                            message = "${lastResult.message} (Google Drive sync failed: ${driveResult.message})",
                            errorMessage = driveResult.errorMessage
                        ) ?: driveResult
                    }
                } else {
                    driveResult
                }
            }

            val finalResult = lastResult ?: BackupOperationResult(
                success = false,
                message = "No backup destination selected.",
                errorMessage = "Invalid destination"
            )

            if (finalResult.success) {
                val now = System.currentTimeMillis()
                prefs.edit()
                    .putLong("backup_last_timestamp", now)
                    .putString("backup_last_dest", destination.name)
                    .putLong("backup_last_size", finalResult.fileSizeBytes)
                    .putString("backup_last_file", finalResult.fileName)
                    .putString("backup_last_status", finalResult.message)
                    .putBoolean("backup_last_error", false)
                    .apply()
                _config.value = loadConfig()
                refreshBackups()
            } else {
                prefs.edit()
                    .putString("backup_last_status", finalResult.message)
                    .putBoolean("backup_last_error", true)
                    .apply()
                _config.value = loadConfig()
            }

            finalResult
        } catch (e: Exception) {
            val errResult = BackupOperationResult(
                success = false,
                message = "Backup failed: ${e.localizedMessage}",
                errorMessage = e.localizedMessage
            )
            prefs.edit()
                .putString("backup_last_status", errResult.message)
                .putBoolean("backup_last_error", true)
                .apply()
            _config.value = loadConfig()
            errResult
        } finally {
            _isBusy.value = false
        }
    }

    /**
     * Exports a complete GFinance backup package to an Android SAF Uri destination.
     */
    suspend fun exportToCustomUri(
        destinationUri: Uri,
        dataJsonString: String,
        settingsJsonString: String,
        suggestedFileName: String = ""
    ): CustomExportResult = withContext(Dispatchers.IO) {
        _isBusy.value = true
        try {
            val email = authManager.getConnectedEmail().ifBlank { _config.value.googleAccountEmail }
            val backupPackage = BackupEngine.createBackupPackage(
                dataJsonString = dataJsonString,
                settingsJsonString = settingsJsonString,
                destination = BackupDestination.LOCAL,
                targetEmail = email,
                customNote = "Custom SAF Storage Export"
            )

            val exportRes = customFileExporter.exportToUri(
                destinationUri = destinationUri,
                backupPackageString = backupPackage,
                suggestedFileName = suggestedFileName
            )

            if (exportRes is CustomExportResult.Success) {
                val now = System.currentTimeMillis()
                prefs.edit()
                    .putLong("backup_last_timestamp", now)
                    .putString("backup_last_dest", BackupDestination.LOCAL.name)
                    .putLong("backup_last_size", exportRes.bytesWritten)
                    .putString("backup_last_file", exportRes.fileName)
                    .putString("backup_last_status", "Exported successfully to: ${exportRes.fileName}")
                    .putBoolean("backup_last_error", false)
                    .apply()
                _config.value = loadConfig()
                refreshBackups()
            }

            exportRes
        } catch (e: Exception) {
            CustomExportResult.Failure(
                "Export to custom location failed: ${e.localizedMessage}",
                e
            )
        } finally {
            _isBusy.value = false
        }
    }

    /**
     * Inspects / Validates a backup before user confirmation.
     */
    fun validateBackup(backupJson: String, passphrase: String? = null): BackupValidationResult {
        val email = authManager.getConnectedEmail().ifBlank { _config.value.googleAccountEmail }
        return BackupEngine.validateBackupJson(
            jsonString = backupJson,
            accountEmail = email,
            passphrase = passphrase ?: getBackupPassphrase()
        )
    }

    fun validateBackupFile(uri: Uri, passphrase: String? = null): BackupValidationResult {
        val email = authManager.getConnectedEmail().ifBlank { _config.value.googleAccountEmail }
        return BackupEngine.validateBackupFile(
            context = appContext,
            uri = uri,
            accountEmail = email,
            passphrase = passphrase ?: getBackupPassphrase()
        )
    }

    /**
     * Creates safety backup before restore or data wipe.
     */
    fun createPreRestoreSafetyBackup(currentDataJson: String, currentSettingsJson: String): File? {
        val packageJson = BackupEngine.createBackupPackage(
            dataJsonString = currentDataJson,
            settingsJsonString = currentSettingsJson,
            destination = BackupDestination.LOCAL,
            customNote = "Pre-Restore Safety Snapshot"
        )
        return localProvider.createSafetyBackup(packageJson)
    }

    /**
     * Retrieves the complete plaintext backup JSON string for any [BackupItem],
     * downloading and decrypting remote Google Drive items on demand.
     */
    suspend fun getBackupContent(
        backup: BackupItem,
        passphrase: String? = null
    ): String? = withContext(Dispatchers.IO) {
        val effectivePassphrase = passphrase ?: getBackupPassphrase()
        val email = authManager.getConnectedEmail().ifBlank { backup.targetEmail }

        val raw = if (backup.rawJson.isNotBlank()) {
            backup.rawJson
        } else {
            when (backup.destination) {
                BackupDestination.LOCAL -> localProvider.getBackupContent(backup.id)
                BackupDestination.GOOGLE_DRIVE -> {
                    val res = driveProvider.downloadBackupResult(backup.id, effectivePassphrase)
                    res.onFailure { _cloudSyncError.value = it.localizedMessage }
                    res.onSuccess { _cloudSyncError.value = null }
                    return@withContext res.getOrNull()
                }
                BackupDestination.BOTH -> {
                    localProvider.getBackupContent(backup.id)
                        ?: driveProvider.getBackupContent(backup.id, effectivePassphrase)
                }
            }
        } ?: return@withContext null

        if (BackupCrypto.isEncryptedEnvelope(raw)) {
            BackupCrypto.decrypt(raw, email, effectivePassphrase).getOrNull()
        } else {
            raw
        }
    }

    suspend fun deleteBackup(backup: BackupItem): Boolean = withContext(Dispatchers.IO) {
        val ok = when (backup.destination) {
            BackupDestination.LOCAL -> localProvider.deleteBackup(backup.id)
            BackupDestination.GOOGLE_DRIVE -> driveProvider.deleteBackup(backup.id)
            BackupDestination.BOTH -> {
                localProvider.deleteBackup(backup.id) || driveProvider.deleteBackup(backup.id)
            }
        }
        refreshBackups()
        ok
    }
}
