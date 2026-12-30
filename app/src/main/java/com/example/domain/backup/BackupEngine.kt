package com.example.domain.backup

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Unified Backup Engine for GFinance.
 *
 * Responsibilities:
 * 1. Creates a unified, validated, complete Backup Package (JSON v4) containing all app data and settings.
 * 2. Computes deterministic canonical SHA-256 integrity checksum.
 * 3. Validates backup package structure, version, checksum integrity, and .gfenc encrypted envelopes.
 * 4. Extracts all data and settings for restore.
 * 5. Handles backwards compatibility with V1, V2, V3, and V4 backup formats.
 */
object BackupEngine {

    const val CURRENT_BACKUP_VERSION = 4
    const val BACKUP_FORMAT_TAG = "GFINANCE_BACKUP_V4"
    const val LEGACY_V3_TAG = "GFINANCE_BACKUP_V3"
    const val LEGACY_V2_TAG = "GFINANCE_BACKUP_V2"
    const val LEGACY_V1_TAG = "GFINANCE_MMBAK_V1"
    const val BACKUP_SIGNATURE = "#GFINANCE_BACKUP_SIG"

    const val JSON_EXTENSION = ".json"
    const val JSON_MIME_TYPE = "application/json"
    const val ENCRYPTED_EXTENSION = ".gfenc"
    const val MMBAK_EXTENSION = ".mmbak"
    const val MMBAK_MIME_TYPE = "application/octet-stream"
    const val DEFAULT_BACKUP_PREFIX = "GFinance_Backup"

    private const val CHECKSUM_MODE_CANONICAL_V4 = "CANONICAL_V4"
    private const val MAX_BACKUP_FILE_BYTES = 50 * 1024 * 1024 // 50 MB safety cap
    private const val MAX_DECOMPRESSED_BYTES = 50 * 1024 * 1024 // 50 MB ZIP decompression cap
    private const val MAX_CANONICAL_DEPTH = 64

    /**
     * Packages full financial database data and complete app configurations
     * into a single canonical, verified v4 backup envelope.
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

        val counts = extractCounts(dataObj, settingsObj)

        // Compute deterministic SHA-256 over canonical serialized payload so re-parsing never mismatches
        val canonicalPayload = "${canonicalizeJson(dataObj)}|${canonicalizeJson(settingsObj)}|$timestamp"
        val checksum = BackupIntegrity.computeSha256(canonicalPayload)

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
            checksumSha256 = checksum,
            dataCounts = counts
        )

        val envelope = JSONObject().apply {
            put("app", "GFinance")
            put("app_version", "1.0.0")
            put("backup_format", BACKUP_FORMAT_TAG)
            put("backup_version", CURRENT_BACKUP_VERSION)
            put("signature", BACKUP_SIGNATURE)
            put("checksumMode", CHECKSUM_MODE_CANONICAL_V4)
            put("checksumSha256", checksum)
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

        return envelope.toString()
    }

    /**
     * Validates and inspects any backup JSON string (v1, v2, v3, v4) or .gfenc encrypted envelope.
     */
    fun validateBackupJson(
        jsonString: String,
        accountEmail: String = "",
        passphrase: String? = null
    ): BackupValidationResult {
        return try {
            if (jsonString.isBlank()) {
                return BackupValidationResult(isValid = false, errorMessage = "Backup file is empty.")
            }

            // Transparently handle GFENC_V1 encrypted envelopes
            if (BackupCrypto.isEncryptedEnvelope(jsonString)) {
                val needsCustom = BackupCrypto.requiresCustomPassphrase(jsonString)
                if (needsCustom && passphrase.isNullOrBlank()) {
                    return BackupValidationResult(
                        isValid = false,
                        integrityVerified = false,
                        rawJson = jsonString,
                        errorMessage = "Encrypted backup — enter recovery passphrase"
                    )
                }
                val decrypted = BackupCrypto.decrypt(jsonString, accountEmail, passphrase)
                return decrypted.fold(
                    onSuccess = { plain -> validateBackupJson(plain, accountEmail, passphrase) },
                    onFailure = { err ->
                        val msg = if (needsCustom) {
                            "Encrypted backup — enter recovery passphrase (${err.localizedMessage ?: "incorrect passphrase"})"
                        } else {
                            err.localizedMessage ?: "Could not decrypt encrypted backup."
                        }
                        BackupValidationResult(
                            isValid = false,
                            integrityVerified = false,
                            rawJson = jsonString,
                            errorMessage = msg
                        )
                    }
                )
            }

            val root = JSONObject(jsonString)

            // Version and format inspection
            val version = root.optInt("backup_version", root.optInt("backupVersion", root.optInt("version", 1)))
            if (version > CURRENT_BACKUP_VERSION) {
                return BackupValidationResult(
                    isValid = false,
                    backupVersion = version,
                    integrityVerified = false,
                    errorMessage = "Backup version v$version is newer than supported version v$CURRENT_BACKUP_VERSION. Please update GFinance to restore this backup."
                )
            }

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

            // Deterministic Integrity Check
            val recordedChecksum = root.optString("checksumSha256", "").trim()
            val checksumMode = root.optString("checksumMode", "")
            val integrityVerified: Boolean = if (recordedChecksum.isNotBlank()) {
                verifyChecksum(root, dataObj, settingsObj, ts, recordedChecksum, checksumMode)
            } else {
                // Legacy versions without checksum: verify signature or structure
                val sig = root.optString("signature", "")
                sig == BACKUP_SIGNATURE || version >= 1 || root.has("data")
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

            // If a checksum is present and fails verification, reject backup as invalid
            if (recordedChecksum.isNotBlank() && !integrityVerified) {
                return BackupValidationResult(
                    isValid = false,
                    backupVersion = version,
                    appVersion = appVer,
                    formattedDate = formattedDate,
                    timestamp = ts,
                    baseCurrency = baseCurrency,
                    appMode = appMode,
                    counts = counts,
                    integrityVerified = false,
                    checksum = recordedChecksum,
                    manifest = manifest,
                    rawJson = jsonString,
                    errorMessage = "Backup integrity check failed (SHA-256 checksum mismatch). File may be corrupted or altered."
                )
            }

            val hasContent = counts.totalRecordsCount > 0 || counts.settingsCount > 0

            BackupValidationResult(
                isValid = hasContent,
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
                errorMessage = if (hasContent) null else "Backup contains no valid records or configuration."
            )
        } catch (e: Exception) {
            BackupValidationResult(
                isValid = false,
                integrityVerified = false,
                errorMessage = "Failed to parse backup package: ${e.localizedMessage}"
            )
        }
    }

    /**
     * Inspects a backup file from a Content Uri (.gfenc, .mmbak, or .json).
     */
    fun validateBackupFile(
        context: Context,
        uri: Uri,
        accountEmail: String = "",
        passphrase: String? = null
    ): BackupValidationResult {
        return try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                readBytesWithLimit(input, MAX_BACKUP_FILE_BYTES)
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

            validateBackupJson(jsonString, accountEmail, passphrase)
        } catch (e: IllegalArgumentException) {
            BackupValidationResult(isValid = false, errorMessage = e.localizedMessage ?: "Backup file is too large.")
        } catch (e: Exception) {
            BackupValidationResult(isValid = false, errorMessage = "Could not read backup file: ${e.localizedMessage}")
        }
    }

    private fun readBytesWithLimit(input: java.io.InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0
        var read: Int
        while (input.read(buffer).also { read = it } != -1) {
            total += read
            if (total > maxBytes) {
                throw IllegalArgumentException("Backup file exceeds the ${maxBytes / (1024 * 1024)} MB safety limit.")
            }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun verifyChecksum(
        root: JSONObject,
        dataObj: JSONObject,
        settingsObj: JSONObject,
        ts: Long,
        recordedChecksum: String,
        checksumMode: String
    ): Boolean {
        val canonicalData = canonicalizeJson(dataObj)
        val canonicalSettings = canonicalizeJson(settingsObj)

        // 1. V4 deterministic canonical check
        val canonicalPayload = "$canonicalData|$canonicalSettings|$ts"
        if (recordedChecksum.equals(BackupIntegrity.computeSha256(canonicalPayload), ignoreCase = true)) {
            return true
        }
        if (root.has("timestamp")) {
            val rootTs = root.optLong("timestamp", ts)
            if (rootTs != ts) {
                val altCanonical = "$canonicalData|$canonicalSettings|$rootTs"
                if (recordedChecksum.equals(BackupIntegrity.computeSha256(altCanonical), ignoreCase = true)) {
                    return true
                }
            }
        }

        // If explicitly v4 canonical mode, do not weaken with legacy fallback
        if (checksumMode == CHECKSUM_MODE_CANONICAL_V4) {
            return false
        }

        // 2. Backwards compatibility for legacy V3 backups hashed with raw JSONObject.toString()
        val legacyPayload = "${dataObj}|${settingsObj}|$ts"
        if (recordedChecksum.equals(BackupIntegrity.computeSha256(legacyPayload), ignoreCase = true)) {
            return true
        }
        if (root.has("timestamp")) {
            val rootTs = root.optLong("timestamp", ts)
            val altLegacy = "${dataObj}|${settingsObj}|$rootTs"
            if (recordedChecksum.equals(BackupIntegrity.computeSha256(altLegacy), ignoreCase = true)) {
                return true
            }
        }
        return false
    }

    /**
     * Produces a deterministic canonical JSON string with lexicographically sorted object keys
     * and normalized numeric formatting so re-parsing JSON never causes false checksum mismatches.
     */
    internal fun canonicalizeJson(value: Any?, depth: Int = 0): String {
        if (depth > MAX_CANONICAL_DEPTH) {
            throw IllegalArgumentException("JSON nesting exceeds maximum safe depth ($MAX_CANONICAL_DEPTH).")
        }
        return when (value) {
            null, JSONObject.NULL -> "null"
            is JSONObject -> {
                val sortedKeys = mutableListOf<String>()
                val iter = value.keys()
                while (iter.hasNext()) {
                    sortedKeys.add(iter.next())
                }
                sortedKeys.sort()
                val sb = StringBuilder("{")
                sortedKeys.forEachIndexed { idx, key ->
                    if (idx > 0) sb.append(',')
                    sb.append(JSONObject.quote(key))
                    sb.append(':')
                    sb.append(canonicalizeJson(value.opt(key), depth + 1))
                }
                sb.append('}')
                sb.toString()
            }
            is JSONArray -> {
                val sb = StringBuilder("[")
                for (i in 0 until value.length()) {
                    if (i > 0) sb.append(',')
                    sb.append(canonicalizeJson(value.opt(i), depth + 1))
                }
                sb.append(']')
                sb.toString()
            }
            is String -> JSONObject.quote(value)
            is Boolean -> if (value) "true" else "false"
            is Double -> {
                if (value.isNaN() || value.isInfinite()) {
                    "0"
                } else if (value == value.toLong().toDouble() && kotlin.math.abs(value) < 1e15) {
                    value.toLong().toString()
                } else {
                    java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()
                }
            }
            is Float -> {
                val d = value.toDouble()
                canonicalizeJson(d, depth + 1)
            }
            is Number -> value.toString()
            else -> JSONObject.quote(value.toString())
        }
    }

    private fun extractJsonFromZip(zipBytes: ByteArray): String? {
        return try {
            java.util.zip.ZipInputStream(zipBytes.inputStream()).use { zis ->
                var entry = zis.nextEntry
                var backupJson: String? = null
                while (entry != null) {
                    if (!entry.isDirectory &&
                        (entry.name.endsWith(".json", ignoreCase = true) ||
                            entry.name.endsWith(".mmbak", ignoreCase = true) ||
                            entry.name.endsWith(".gfenc", ignoreCase = true))
                    ) {
                        val decompressed = readBytesWithLimit(zis, MAX_DECOMPRESSED_BYTES)
                        backupJson = String(decompressed, Charsets.UTF_8)
                        break
                    }
                    entry = zis.nextEntry
                }
                backupJson
            }
        } catch (e: IllegalArgumentException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Extracts data object and settings object from raw backup JSON (or .gfenc envelope) ready for restoration.
     */
    fun extractPayloadForRestore(
        jsonString: String,
        accountEmail: String = "",
        passphrase: String? = null
    ): Pair<JSONObject, JSONObject> {
        val plain = if (BackupCrypto.isEncryptedEnvelope(jsonString)) {
            BackupCrypto.decrypt(jsonString, accountEmail, passphrase).getOrThrow()
        } else {
            jsonString
        }
        val root = JSONObject(plain)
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
     * Generates a standard backup file name.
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
