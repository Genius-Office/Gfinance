package com.example.domain.backup.export

import android.content.ContentResolver
import android.net.Uri
import com.example.domain.backup.BackupEngine
import com.example.domain.backup.BackupValidationResult
import com.example.domain.backup.EncryptedBackupService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Result of exporting a backup to a custom SAF Uri.
 */
sealed class CustomExportResult {
    data class Success(
        val uri: Uri,
        val fileName: String,
        val bytesWritten: Long,
        val validation: BackupValidationResult
    ) : CustomExportResult()

    data class Failure(
        val errorMessage: String,
        val throwable: Throwable? = null
    ) : CustomExportResult()

    data object Cancelled : CustomExportResult()
}

/**
 * Storage Access Framework (SAF) Custom File Exporter.
 *
 * Implements:
 * SAF content:// URI -> ContentResolver -> OutputStream -> Verification -> Result
 *
 * Adheres strictly to Android Storage Access Framework guidelines:
 * - Never constructs hardcoded external storage paths
 * - Streams directly to contentResolver.openOutputStream(uri)
 * - Verifies non-zero byte write and reads back for integrity/manifest verification
 */
class CustomFileExporter(
    private val contentResolver: ContentResolver
) {

    /**
     * Streams and writes the complete backup package to the user-selected SAF Uri.
     */
    suspend fun exportToUri(
        destinationUri: Uri,
        backupPackageString: String,
        suggestedFileName: String = ""
    ): CustomExportResult = withContext(Dispatchers.IO) {
        try {
            if (backupPackageString.isBlank()) {
                return@withContext CustomExportResult.Failure("Cannot export an empty backup package.")
            }

            val bytes = backupPackageString.toByteArray(Charsets.UTF_8)
            var bytesWritten = 0L

            // Open stream via ContentResolver in write-truncate mode
            contentResolver.openOutputStream(destinationUri, "wt")?.use { outputStream ->
                outputStream.write(bytes)
                outputStream.flush()
                bytesWritten = bytes.size.toLong()
            } ?: return@withContext CustomExportResult.Failure(
                "Unable to open destination storage location. Please ensure the selected folder is accessible."
            )

            if (bytesWritten <= 0L) {
                return@withContext CustomExportResult.Failure("Failed to write data: zero bytes were written.")
            }

            // Verify written file by reading back through ContentResolver
            val readBack = try {
                contentResolver.openInputStream(destinationUri)?.use { inputStream ->
                    inputStream.bufferedReader(Charsets.UTF_8).readText()
                }
            } catch (e: Exception) {
                null
            }

            if (readBack.isNullOrBlank()) {
                return@withContext CustomExportResult.Failure(
                    "Integrity check failed: written backup file could not be read back."
                )
            }

            val isEncrypted = EncryptedBackupService.isEncryptedBackup(readBack)
            val isCsvOrTxt = readBack.startsWith("ID,") || readBack.startsWith("=") || suggestedFileName.endsWith(".csv") || suggestedFileName.endsWith(".txt")

            val verification = if (isEncrypted) {
                BackupValidationResult(isValid = true, integrityVerified = true, errorMessage = null)
            } else if (isCsvOrTxt) {
                BackupValidationResult(isValid = true, integrityVerified = true, errorMessage = null)
            } else {
                BackupEngine.validateBackupJson(readBack)
            }

            if (!verification.isValid) {
                return@withContext CustomExportResult.Failure(
                    verification.errorMessage
                        ?: "Integrity check failed: written backup file could not be verified."
                )
            }

            val displayName = resolveDisplayName(destinationUri, suggestedFileName)

            CustomExportResult.Success(
                uri = destinationUri,
                fileName = displayName,
                bytesWritten = bytesWritten,
                validation = verification
            )
        } catch (e: SecurityException) {
            CustomExportResult.Failure(
                "Permission denied: unable to write to the selected location (${e.localizedMessage}).",
                e
            )
        } catch (e: Exception) {
            CustomExportResult.Failure(
                "Backup could not be saved to the selected location: ${e.localizedMessage}",
                e
            )
        }
    }

    private fun resolveDisplayName(uri: Uri, fallback: String): String {
        return try {
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (nameIndex != -1 && cursor.moveToFirst()) {
                    cursor.getString(nameIndex)
                } else null
            } ?: uri.lastPathSegment ?: fallback.ifBlank { "GFinance_Backup.json" }
        } catch (_: Exception) {
            fallback.ifBlank { uri.lastPathSegment ?: "GFinance_Backup.json" }
        }
    }
}
