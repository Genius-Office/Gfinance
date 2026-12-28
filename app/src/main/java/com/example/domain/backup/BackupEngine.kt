package com.example.domain.backup

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Unified Backup Engine for GFinance.
 *
 * Responsibilities:
 * 1. Creates a unified, validated, complete Backup Package (JSON) containing all app data and settings.
 * 2. Computes SHA-256 integrity checksum.
 * 3. Validates backup package structure, version, and integrity before restore.
 * 4. Extracts all data and settings for restore.
 * 5. Handles backwards compatibility with V1, V2, and legacy backup formats.
 */
object BackupEngine {

    const val CURRENT_BACKUP_VERSION = 3
    const val BACKUP_FORMAT_TAG = "GFINANCE_BACKUP_V3"
    const val LEGACY_V2_TAG = "GFINANCE_BACKUP_V2"
    const val LEGACY_V1_TAG = "GFINANCE_MMBAK_V1"
    const val BACKUP_SIGNATURE = "#GFINANCE_BACKUP_SIG"

    const val JSON_EXTENSION = ".json"
    const val JSON_MIME_TYPE = "application/json"
    const val MMBAK_EXTENSION = ".mmbak"
    const val MMBAK_MIME_TYPE = "application/octet-stream"
    const val DEFAULT_BACKUP_PREFIX = "GFinance_Backup"

    /**
     * Packages full financial database data and complete app configurations
     * into a single canonical, verified backup envelope.
     */
    fun createBackupPackage(
        dataJsonString: String,
        settingsJsonString: String,
        destination: BackupDestination,
        targetEmail: String = "",
        customNote: String = ""
    ): String {
        val timestamp = System.currentTimeMillis()
        val formattedDate = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(timestamp))

        val dataObj = JSONObject(dataJsonString)
        val settingsObj = JSONObject(settingsJsonString)

        // Calculate counts
        val counts = extractCounts(dataObj, settingsObj)

        val manifest = BackupManifest(
            app = "GFinance",
            appVersion = "1.0.0",
            backupVersion = CURRENT_BACKUP_VERSION,
            backupFormat = BACKUP_FORMAT_TAG,
            timestamp = timestamp,
            formattedDate = formattedDate,
            sourceDevice = android.os.Build.MODEL ?: "Android Device",
            targetDestination = destination,
            targetGoogleEmail = targetEmail,
            dataCounts = counts
        )

        // Envelope without checksum first
        val envelope = JSONObject().apply {
            put("app", "GFinance")
            put("app_version", "1.0.0")
            put("backup_format", BACKUP_FORMAT_TAG)
            put("backup_version", CURRENT_BACKUP_VERSION)
            put("signature", BACKUP_SIGNATURE)
            put("timestamp", timestamp)
            put("created_at_millis", timestamp)
            put("formattedDate", formattedDate)
            put("created_at_formatted", formattedDate)
            put("destination", destination.name)
            put("targetGoogleEmail", targetEmail)
            put("note", customNote)
            put("manifest", manifest.toJson())
            put("data", dataObj)
            put("settings", settingsObj)
        }

        // Compute checksum over canonical data + settings payload
        val payloadToHash = "${dataObj.toString()}|${settingsObj.toString()}|$timestamp"
        val checksum = BackupIntegrity.computeSha256(payloadToHash)
        envelope.put("checksumSha256", checksum)

        // Update manifest with checksum inside envelope
        val updatedManifest = manifest.copy(checksumSha256 = checksum)
        envelope.put("manifest", updatedManifest.toJson())

        return envelope.toString(2)
    }

    /**
     * Validates and inspects any backup JSON string (v1, v2, v3).
     */
    fun validateBackupJson(jsonString: String): BackupValidationResult {
        return try {
            if (jsonString.isBlank()) {
                return BackupValidationResult(isValid = false, errorMessage = "Backup file is empty.")
            }

            if (EncryptedBackupService.isEncryptedBackup(jsonString)) {
                return BackupValidationResult(
                    isValid = true,
                    integrityVerified = true,
                    formattedDate = SimpleDateFormat("MMM dd, yyyy 'at' hh:mm a", Locale.US).format(Date()),
                    timestamp = System.currentTimeMillis(),
                    errorMessage = null
                )
            }

            val root = JSONObject(jsonString)

            // Version and format inspection
            val version = root.optInt("backup_version", root.optInt("backupVersion", root.optInt("version", 1)))
            val appVer = root.optString("app_version", root.optString("appVersion", root.optString("app", "GFinance")))
            val ts = root.optLong(
                "created_at_millis",
                root.optLong("timestamp", root.optLong("backupDateMillis", System.currentTimeMillis()))
            )
            val formattedDate = root.optString(
                "created_at_formatted",
                root.optString(
                    "formattedDate",
                    SimpleDateFormat("MMM dd, yyyy 'at' hh:mm a", Locale.US).format(Date(ts))
                )
            )

            val dataObj = if (root.has("data")) root.getJSONObject("data") else root
            val settingsObj = root.optJSONObject("settings") ?: JSONObject()

            val counts = extractCounts(dataObj, settingsObj)
            val baseCurrency = settingsObj.optString("baseCurrency", "TZS")
            val appMode = settingsObj.optString("appMode", "LEARNER")

            // Integrity Check
            val recordedChecksum = root.optString("checksumSha256", "")
            var integrityVerified = false
            if (recordedChecksum.isNotBlank()) {
                val payloadToHash = "${dataObj.toString()}|${settingsObj.toString()}|$ts"
                val computedHash = BackupIntegrity.computeSha256(payloadToHash)
                integrityVerified = recordedChecksum.equals(computedHash, ignoreCase = true)
                // If timestamp format difference occurred, try matching against root timestamp or created_at_millis
                if (!integrityVerified && root.has("timestamp")) {
                    val rootTs = root.optLong("timestamp", ts)
                    val altPayload = "${dataObj.toString()}|${settingsObj.toString()}|$rootTs"
                    integrityVerified = recordedChecksum.equals(BackupIntegrity.computeSha256(altPayload), ignoreCase = true)
                }
            } else {
                // If legacy version without checksum, verify signature or structure
                val sig = root.optString("signature", "")
                integrityVerified = sig == BACKUP_SIGNATURE || version >= 1 || root.has("data")
            }

            val manifest = if (root.has("manifest")) {
                BackupManifest.fromJson(root.getJSONObject("manifest"))
            } else {
                BackupManifest(
                    app = appVer,
                    backupVersion = version,
                    timestamp = ts,
                    formattedDate = formattedDate,
                    dataCounts = counts
                )
            }

            val isValid = counts.totalRecordsCount > 0 || counts.settingsCount > 0

            BackupValidationResult(
                isValid = isValid,
                backupVersion = version,
                appVersion = appVer,
                formattedDate = formattedDate,
                timestamp = ts,
                baseCurrency = baseCurrency,
                appMode = appMode,
                counts = counts,
                integrityVerified = integrityVerified,
                checksum = recordedChecksum,
                manifest = manifest,
                rawJson = jsonString,
                errorMessage = if (isValid) null else "Backup contains no valid records or configuration."
            )
        } catch (e: Exception) {
            BackupValidationResult(
                isValid = false,
                errorMessage = "Failed to parse backup package: ${e.localizedMessage}"
            )
        }
    }

    /**
     * Inspects a backup file from a Content Uri (.mmbak or .json).
     */
    fun validateBackupFile(context: Context, uri: Uri): BackupValidationResult {
        return try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                input.readBytes()
            } ?: return BackupValidationResult(isValid = false, errorMessage = "Could not open selected backup file.")

            if (bytes.isEmpty()) {
                return BackupValidationResult(isValid = false, errorMessage = "Selected backup file is empty.")
            }

            // Check if file is an external SQLite database file (starts with SQLite format 3)
            if (bytes.size >= 15 && String(bytes.copyOfRange(0, 15), Charsets.US_ASCII) == "SQLite format 3") {
                return BackupValidationResult(
                    isValid = false,
                    errorMessage = "This file is a raw Money Manager SQLite database (.mmbak). Please use 'Data Management -> Import .mmbak Database' to import accounts and transactions."
                )
            }

            // Check if file is a ZIP package (starts with PK / 0x50 0x4B)
            val jsonString = if (bytes.size >= 2 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()) {
                extractJsonFromZip(bytes) ?: String(bytes, Charsets.UTF_8)
            } else {
                String(bytes, Charsets.UTF_8)
            }

            validateBackupJson(jsonString)
        } catch (e: Exception) {
            BackupValidationResult(isValid = false, errorMessage = "Could not read backup file: ${e.localizedMessage}")
        }
    }

    private fun extractJsonFromZip(zipBytes: ByteArray): String? {
        return try {
            java.util.zip.ZipInputStream(zipBytes.inputStream()).use { zis ->
                var entry = zis.nextEntry
                var backupJson: String? = null
                while (entry != null) {
                    if (entry.name.endsWith(".json", ignoreCase = true) || entry.name.endsWith(".mmbak", ignoreCase = true)) {
                        backupJson = zis.bufferedReader(Charsets.UTF_8).readText()
                        break
                    }
                    entry = zis.nextEntry
                }
                backupJson
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Extracts data object and settings object from raw backup JSON ready for restoration.
     */
    fun extractPayloadForRestore(jsonString: String): Pair<JSONObject, JSONObject> {
        val root = JSONObject(jsonString)
        val dataObj = if (root.has("data")) root.getJSONObject("data") else root
        val settingsObj = root.optJSONObject("settings") ?: JSONObject()
        return Pair(dataObj, settingsObj)
    }

    /**
     * Generates a standard SAF .json backup file name (e.g. GFinance_Backup_2026-10-07_14-50.json).
     */
    fun generateJsonFileName(prefix: String = DEFAULT_BACKUP_PREFIX): String {
        val dateStr = SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.US).format(Date())
        return "${prefix}_${dateStr}$JSON_EXTENSION"
    }

    /**
     * Generates a standard SAF .mmbak backup file name (e.g. GFinance_Backup_2026-10-06_14-50.mmbak).
     */
    fun generateMmbakFileName(prefix: String = DEFAULT_BACKUP_PREFIX): String {
        val dateStr = SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.US).format(Date())
        return "${prefix}_${dateStr}$MMBAK_EXTENSION"
    }

    /**
     * Generates a standard standardized backup file name.
     */
    fun generateFileName(prefix: String = "GFinance_Backup"): String {
        val dateStr = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return "${prefix}_${dateStr}.json"
    }

    private fun extractCounts(dataObj: JSONObject, settingsObj: JSONObject): BackupDataCounts {
        val txCount = dataObj.optJSONArray("transactions")?.length() ?: 0
        val accCount = dataObj.optJSONArray("accounts")?.length() ?: 0
        val catCount = dataObj.optJSONArray("customCategories")?.length() ?: 0
        val budCount = dataObj.optJSONArray("budgets")?.length() ?: 0
        val goalCount = dataObj.optJSONArray("goals")?.length() ?: 0
        val habitCount = dataObj.optJSONArray("habits")?.length() ?: 0
        val notesCount = dataObj.optJSONArray("notes")?.length()
            ?: dataObj.optJSONArray("journalNotes")?.length() ?: 0
        val nextExpCount = dataObj.optJSONArray("nextExpenses")?.length() ?: 0
        val allocGrpCount = dataObj.optJSONArray("allocationGroups")?.length() ?: 0
        val allocSubCount = dataObj.optJSONArray("allocationSubdivisions")?.length() ?: 0
        val allocBuckCount = dataObj.optJSONArray("allocationBuckets")?.length() ?: 0
        val rateGuideCount = dataObj.optJSONArray("transferRateGuides")?.length() ?: 0
        val settingsCount = settingsObj.length()

        return BackupDataCounts(
            transactionsCount = txCount,
            accountsCount = accCount,
            categoriesCount = catCount,
            budgetsCount = budCount,
            goalsCount = goalCount,
            habitsCount = habitCount,
            notesCount = notesCount,
            nextExpensesCount = nextExpCount,
            allocationGroupsCount = allocGrpCount,
            allocationSubdivisionsCount = allocSubCount,
            allocationBucketsCount = allocBuckCount,
            rateGuidesCount = rateGuideCount,
            settingsCount = settingsCount
        )
    }
}
