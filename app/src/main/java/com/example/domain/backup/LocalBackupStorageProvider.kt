package com.example.domain.backup

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Storage Provider for Local Device Storage.
 *
 * Stores and manages backups strictly inside private app-internal storage:
 * 1. Internal backup directory (`filesDir/local_backups`) with atomic fsync writes & retention pruning.
 * 2. Automatic Safety Backups (`filesDir/safety_backups`) before destructive restore or reset operations.
 *
 * Never duplicates unencrypted backups into shared external storage, and never pins full backup JSON
 * payloads in RAM during [listBackups].
 */
class LocalBackupStorageProvider(
    context: Context,
    var maxRetentionCount: Int = DEFAULT_MAX_RETENTION
) : BackupStorageProvider {

    companion object {
        const val DEFAULT_MAX_RETENTION = 10
        private const val LATEST_MARKER_NAME = "GFinance_Local_Latest.json"
        private const val META_SUFFIX = ".meta.json"
    }

    private val appContext: Context = context.applicationContext ?: context

    override val destination: BackupDestination = BackupDestination.LOCAL

    private val localBackupDir: File by lazy {
        File(appContext.filesDir, "local_backups").apply {
            if (!exists()) mkdirs()
        }
    }

    private val safetyBackupDir: File by lazy {
        File(appContext.filesDir, "safety_backups").apply {
            if (!exists()) mkdirs()
        }
    }

    /**
     * Fast directory count of local backup files without reading or parsing file payloads.
     */
    fun countBackupFilesFast(): Int {
        return try {
            localBackupDir.walkTopDown().count { isBackupFile(it) }
        } catch (_: Exception) {
            0
        }
    }

    override suspend fun saveBackup(
        fileName: String,
        backupPackageJson: String,
        folderName: String
    ): BackupOperationResult = withContext(Dispatchers.IO) {
        try {
            val safeFolder = sanitizeSegment(folderName)
            val targetFolder = if (safeFolder.isNotBlank()) {
                File(localBackupDir, safeFolder).apply { if (!exists()) mkdirs() }
            } else {
                localBackupDir
            }

            val validation = BackupEngine.validateBackupJson(backupPackageJson)

            val file = File(targetFolder, fileName)
            writeTextAtomically(file, backupPackageJson)
            writeSidecarMeta(file, validation)

            // Keep canonical latest snapshot atomically inside internal storage
            val latestMarker = File(localBackupDir, LATEST_MARKER_NAME)
            writeTextAtomically(latestMarker, backupPackageJson)

            // Enforce retention pruning on every save
            val configuredMax = resolveRetentionLimit()
            pruneOldBackups(configuredMax)

            BackupOperationResult(
                success = true,
                message = "Local backup saved securely to internal storage (${(file.length() / 1024).coerceAtLeast(1)} KB).",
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

        localBackupDir.walkTopDown().forEach { f ->
            if (isBackupFile(f)) {
                list.add(f)
            }
        }

        val distinctFiles = list.distinctBy { it.absolutePath }.sortedByDescending { it.lastModified() }
        val dateFormat = SimpleDateFormat("MMM dd, yyyy 'at' hh:mm a", Locale.US)

        distinctFiles.mapIndexed { index, file ->
            val validation = readSidecarMeta(file) ?: try {
                BackupEngine.validateBackupJson(file.readText(Charsets.UTF_8)).also { parsed ->
                    writeSidecarMeta(file, parsed)
                }
            } catch (_: Exception) {
                BackupValidationResult(isValid = false)
            }
            val parentFolder = if (file.parentFile != null && file.parentFile != localBackupDir) {
                file.parentFile!!.name
            } else {
                "Device Storage"
            }

            BackupItem(
                id = file.absolutePath,
                fileName = file.name,
                destination = BackupDestination.LOCAL,
                timestamp = if (validation.timestamp > 0) validation.timestamp else file.lastModified(),
                formattedDateTime = if (validation.formattedDate.isNotBlank()) validation.formattedDate else {
                    dateFormat.format(Date(file.lastModified()))
                },
                fileSizeBytes = file.length(),
                counts = validation.counts,
                baseCurrency = validation.baseCurrency,
                appMode = validation.appMode,
                folderName = parentFolder,
                isValid = validation.isValid,
                integrityVerified = validation.integrityVerified,
                isLatest = (index == 0),
                rawJson = "", // Never pin full JSON payloads in RAM; read on demand via getBackupContent()
                sourceFilePath = file.absolutePath
            )
        }.filter {
            filterFolder == null || filterFolder == "All Folders" || it.folderName.equals(filterFolder, ignoreCase = true)
        }
    }

    override suspend fun getBackupContent(backupId: String): String? = withContext(Dispatchers.IO) {
        try {
            val file = File(backupId)
            if (file.exists() && file.isFile) {
                file.readText(Charsets.UTF_8)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    override suspend fun deleteBackup(backupId: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val target = File(backupId)
            val targetName = target.name
            var deleted = false

            if (target.exists() && target.isFile) {
                deleted = target.delete()
            }
            deleteSidecarMeta(target)

            // Ensure no duplicate ghost copies with the same name remain anywhere under localBackupDir
            localBackupDir.walkTopDown().forEach { f ->
                if (f.isFile && f.name == targetName && f.exists()) {
                    if (f.delete()) deleted = true
                    deleteSidecarMeta(f)
                }
            }

            // Prune empty subfolders (except root localBackupDir)
            localBackupDir.listFiles { f -> f.isDirectory }?.forEach { dir ->
                if (dir.listFiles().isNullOrEmpty()) {
                    dir.delete()
                }
            }

            // If no backups remain, remove the latest marker so no ghost snapshot lingers
            val remaining = localBackupDir.walkTopDown().filter { isBackupFile(it) }.toList()
            if (remaining.isEmpty()) {
                File(localBackupDir, LATEST_MARKER_NAME).let { if (it.exists()) it.delete() }
            }

            deleted
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Creates an automated safety backup before any destructive restore or reset operation
     * using atomic fsync write.
     */
    fun createSafetyBackup(backupContent: String): File? {
        return try {
            val dateStr = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val file = File(safetyBackupDir, "Safety_Backup_${dateStr}.json")
            writeTextAtomically(file, backupContent)
            cleanupOldSafetyBackups()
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

    private fun isBackupFile(f: File): Boolean {
        if (!f.isFile) return false
        val name = f.name
        if (name.endsWith(META_SUFFIX, ignoreCase = true)) return false
        if (name.contains("Latest", ignoreCase = true) || name.contains(".tmp.")) return false
        return f.extension.equals("json", ignoreCase = true) ||
            f.extension.equals("mmbak", ignoreCase = true) ||
            f.extension.equals("gfenc", ignoreCase = true)
    }

    private fun sidecarFileFor(backupFile: File): File =
        File(backupFile.parentFile, "${backupFile.name}$META_SUFFIX")

    private fun writeSidecarMeta(backupFile: File, validation: BackupValidationResult) {
        try {
            val meta = JSONObject().apply {
                put("fileSizeBytes", backupFile.length())
                put("timestamp", validation.timestamp)
                put("formattedDate", validation.formattedDate)
                put("baseCurrency", validation.baseCurrency)
                put("appMode", validation.appMode)
                put("isValid", validation.isValid)
                put("integrityVerified", validation.integrityVerified)
                put("checksum", validation.checksum)
                put("backupVersion", validation.backupVersion)
                put("appVersion", validation.appVersion)
                put("counts", validation.counts.toJson())
            }
            writeTextAtomically(sidecarFileFor(backupFile), meta.toString())
        } catch (_: Exception) {}
    }

    private fun readSidecarMeta(backupFile: File): BackupValidationResult? {
        return try {
            val metaFile = sidecarFileFor(backupFile)
            if (!metaFile.exists() || !metaFile.isFile) return null
            val obj = JSONObject(metaFile.readText(Charsets.UTF_8))
            val recordedSize = obj.optLong("fileSizeBytes", -1L)
            if (recordedSize >= 0L && recordedSize != backupFile.length()) return null
            val countsObj = obj.optJSONObject("counts") ?: return null
            BackupValidationResult(
                isValid = obj.optBoolean("isValid", false),
                backupVersion = obj.optInt("backupVersion", BackupEngine.CURRENT_BACKUP_VERSION),
                appVersion = obj.optString("appVersion", "1.0.0"),
                formattedDate = obj.optString("formattedDate", ""),
                timestamp = obj.optLong("timestamp", backupFile.lastModified()),
                baseCurrency = obj.optString("baseCurrency", "TZS"),
                appMode = obj.optString("appMode", "LEARNER"),
                counts = BackupDataCounts.fromJson(countsObj),
                integrityVerified = obj.optBoolean("integrityVerified", false),
                checksum = obj.optString("checksum", "")
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun deleteSidecarMeta(backupFile: File) {
        try {
            val meta = sidecarFileFor(backupFile)
            if (meta.exists()) meta.delete()
        } catch (_: Exception) {}
    }

    private fun resolveRetentionLimit(): Int {
        val prefLimit = try {
            appContext.getSharedPreferences("unified_backup_system_prefs", Context.MODE_PRIVATE)
                .getInt("backup_max_retention", maxRetentionCount)
        } catch (_: Exception) {
            maxRetentionCount
        }
        return prefLimit.coerceAtLeast(1)
    }

    private fun pruneOldBackups(maxCount: Int) {
        if (maxCount <= 0) return
        try {
            val allBackups = localBackupDir.walkTopDown()
                .filter { isBackupFile(it) }
                .sortedByDescending { it.lastModified() }
                .toList()

            if (allBackups.size > maxCount) {
                allBackups.drop(maxCount).forEach { oldFile ->
                    oldFile.delete()
                    deleteSidecarMeta(oldFile)
                }
            }
        } catch (_: Exception) {}
    }

    private fun writeTextAtomically(target: File, content: String) {
        target.parentFile?.let { if (!it.exists()) it.mkdirs() }
        val tmpFile = File(target.parentFile, "${target.name}.tmp.${System.nanoTime()}")
        try {
            FileOutputStream(tmpFile).use { fos ->
                fos.write(content.toByteArray(Charsets.UTF_8))
                fos.flush()
                try {
                    fos.fd.sync()
                } catch (_: Exception) {
                    // Some virtual filesystems may not support sync; flush still succeeded
                }
            }
            if (!tmpFile.renameTo(target)) {
                if (target.exists()) target.delete()
                if (!tmpFile.renameTo(target)) {
                    tmpFile.copyTo(target, overwrite = true)
                    tmpFile.delete()
                }
            }
        } catch (e: Exception) {
            try {
                if (tmpFile.exists()) tmpFile.delete()
            } catch (_: Exception) {}
            throw e
        }
    }

    private fun sanitizeSegment(raw: String): String {
        return raw.trim()
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .replace("..", "")
            .trim()
    }
}
