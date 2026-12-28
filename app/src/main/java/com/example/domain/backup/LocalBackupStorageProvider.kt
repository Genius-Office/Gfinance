package com.example.domain.backup

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Storage Provider for Local Device Storage.
 *
 * Stores and manages backups in:
 * 1. App-specific internal storage directory (files/local_backups).
 * 2. External app-specific directory (files/local_backups on external storage).
 * 3. Automatic Safety Backups before destructive restore or reset operations.
 */
class LocalBackupStorageProvider(private val context: Context) : BackupStorageProvider {

    override val destination: BackupDestination = BackupDestination.LOCAL

    private val localBackupDir: File by lazy {
        File(context.filesDir, "local_backups").apply {
            if (!exists()) mkdirs()
        }
    }

    private val externalBackupDir: File? by lazy {
        try {
            context.getExternalFilesDir("local_backups")?.apply {
                if (!exists()) mkdirs()
            }
        } catch (_: Exception) {
            null
        }
    }

    private val safetyBackupDir: File by lazy {
        File(context.filesDir, "safety_backups").apply {
            if (!exists()) mkdirs()
        }
    }

    override suspend fun saveBackup(
        fileName: String,
        backupPackageJson: String,
        folderName: String
    ): BackupOperationResult = withContext(Dispatchers.IO) {
        try {
            val targetFolder = if (folderName.isNotBlank()) {
                File(localBackupDir, folderName).apply { if (!exists()) mkdirs() }
            } else {
                localBackupDir
            }

            val file = File(targetFolder, fileName)
            file.writeText(backupPackageJson)

            // Duplicate in external files dir if available for persistence
            try {
                externalBackupDir?.let { ext ->
                    val extTarget = if (folderName.isNotBlank()) {
                        File(ext, folderName).apply { if (!exists()) mkdirs() }
                    } else ext
                    File(extTarget, fileName).writeText(backupPackageJson)
                    File(ext, "GFinance_Local_Latest.json").writeText(backupPackageJson)
                }
            } catch (_: Exception) {}

            // Keep latest marker
            File(localBackupDir, "GFinance_Local_Latest.json").writeText(backupPackageJson)

            val validation = BackupEngine.validateBackupJson(backupPackageJson)

            BackupOperationResult(
                success = true,
                message = "Local backup saved successfully to device storage (${file.length() / 1024} KB).",
                timestamp = validation.timestamp,
                fileName = fileName,
                fileSizeBytes = file.length(),
                counts = validation.counts,
                destination = BackupDestination.LOCAL,
                checksumSha256 = validation.checksum
            )
        } catch (e: Exception) {
            BackupOperationResult(
                success = false,
                message = "Failed to save local backup: ${e.localizedMessage}",
                destination = BackupDestination.LOCAL,
                errorMessage = e.localizedMessage
            )
        }
    }

    override suspend fun listBackups(filterFolder: String?): List<BackupItem> = withContext(Dispatchers.IO) {
        val list = mutableListOf<File>()

        fun scanDir(dir: File) {
            dir.walkTopDown().forEach { f ->
                if (f.isFile && (f.extension in listOf("json", "mmbak", "enc", "gfbak")) &&
                    !f.name.contains("Latest", ignoreCase = true)
                ) {
                    list.add(f)
                }
            }
        }

        scanDir(localBackupDir)
        externalBackupDir?.let { scanDir(it) }
        scanDir(safetyBackupDir)

        val distinctFiles = list.distinctBy { it.name }.sortedByDescending { it.lastModified() }

        distinctFiles.mapIndexed { index, file ->
            val isEnc = file.extension in listOf("enc", "gfbak")
            val isSafety = file.name.startsWith("Safety_") || file.parentFile == safetyBackupDir
            val content = try { file.readText() } catch (_: Exception) { "" }
            val isActuallyEncrypted = isEnc || EncryptedBackupService.isEncryptedBackup(content)
            val validation = if (isActuallyEncrypted) {
                BackupValidationResult(
                    isValid = true,
                    formattedDate = SimpleDateFormat("MMM dd, yyyy 'at' hh:mm a", Locale.US).format(Date(file.lastModified())),
                    timestamp = file.lastModified(),
                    integrityVerified = true
                )
            } else {
                BackupEngine.validateBackupJson(content)
            }
            val parentFolder = if (file.parentFile != null && file.parentFile != localBackupDir) {
                file.parentFile!!.name
            } else "Device Storage"

            BackupItem(
                id = file.absolutePath,
                fileName = file.name,
                destination = BackupDestination.LOCAL,
                timestamp = if (validation.timestamp > 0) validation.timestamp else file.lastModified(),
                formattedDateTime = if (validation.formattedDate.isNotBlank()) validation.formattedDate else {
                    SimpleDateFormat("MMM dd, yyyy 'at' hh:mm a", Locale.US).format(Date(file.lastModified()))
                },
                fileSizeBytes = file.length(),
                counts = validation.counts,
                baseCurrency = validation.baseCurrency,
                appMode = validation.appMode,
                folderName = if (isSafety) "Safety Snapshots" else parentFolder,
                isValid = if (isActuallyEncrypted) true else validation.isValid,
                integrityVerified = if (isActuallyEncrypted) true else validation.integrityVerified,
                isLatest = (index == 0),
                isEncrypted = isActuallyEncrypted,
                isSafetySnapshot = isSafety,
                customNote = if (isSafety) "Pre-restore safety snapshot" else "",
                rawJson = content,
                sourceFilePath = file.absolutePath
            )
        }.filter {
            filterFolder == null || filterFolder == "All Folders" || it.folderName.equals(filterFolder, ignoreCase = true)
        }
    }

    override suspend fun getBackupContent(backupId: String): String? = withContext(Dispatchers.IO) {
        try {
            val file = File(backupId)
            if (file.exists()) {
                file.readText()
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    override suspend fun deleteBackup(backupId: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val file = File(backupId)
            var deleted = false
            if (file.exists()) {
                deleted = file.delete()
            }
            // Also clean up from mirror in external
            externalBackupDir?.let { ext ->
                File(ext, file.name).let { if (it.exists()) it.delete() }
            }
            deleted
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Creates an automated safety backup before any destructive restore or reset operation.
     */
    fun createSafetyBackup(backupContent: String): File? {
        return try {
            val dateStr = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val file = File(safetyBackupDir, "Safety_Backup_${dateStr}.json")
            file.writeText(backupContent)
            file
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Cleans up safety backups older than 7 days.
     */
    fun cleanupOldSafetyBackups(): Int {
        var count = 0
        try {
            val sevenDaysAgo = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000L
            safetyBackupDir.listFiles()?.forEach { f ->
                if (f.isFile && f.lastModified() < sevenDaysAgo) {
                    if (f.delete()) count++
                }
            }
        } catch (_: Exception) {}
        return count
    }

    /**
     * Prunes local device backups keeping only the newest maxKeep files.
     */
    fun pruneBackups(maxKeep: Int = 5): Int {
        var deletedCount = 0
        try {
            val files = localBackupDir.listFiles { f ->
                f.isFile && f.extension in listOf("json", "mmbak", "enc", "gfbak") && !f.name.contains("Latest", ignoreCase = true)
            }?.sortedByDescending { it.lastModified() } ?: return 0

            if (files.size > maxKeep) {
                files.drop(maxKeep).forEach { f ->
                    if (f.delete()) deletedCount++
                }
            }
        } catch (_: Exception) {}
        return deletedCount
    }

    /**
     * Renames a backup file on device storage.
     */
    fun renameBackup(backupId: String, newFileName: String): Boolean {
        return try {
            val file = File(backupId)
            if (file.exists()) {
                val cleanName = if (newFileName.contains(".")) newFileName else "$newFileName.json"
                val target = File(file.parentFile ?: localBackupDir, cleanName)
                file.renameTo(target)
            } else false
        } catch (_: Exception) {
            false
        }
    }
}
