package com.example.domain.backup

import java.io.InputStream

/**
 * Storage provider interface representing a target destination for backups.
 * Allows interchangeable backup creation and retrieval across Local Storage and Google Drive.
 */
interface BackupStorageProvider {

    val destination: BackupDestination

    /**
     * Stores a backup package string.
     */
    suspend fun saveBackup(
        fileName: String,
        backupPackageJson: String,
        folderName: String = ""
    ): BackupOperationResult

    /**
     * Lists all available backups stored in this destination.
     */
    suspend fun listBackups(filterFolder: String? = null): List<BackupItem>

    /**
     * Retrieves the raw JSON string of a specific backup.
     */
    suspend fun getBackupContent(backupId: String): String?

    /**
     * Deletes a backup item from this destination.
     */
    suspend fun deleteBackup(backupId: String): Boolean
}
