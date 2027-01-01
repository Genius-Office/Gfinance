package com.example.domain.backup

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

/**
 * Real Google Drive v3 Cloud Backup Storage Provider (`appDataFolder` scope).
 *
 * - Authenticates strictly via [GoogleDriveAuthManager] OAuth 2.0 + PKCE Bearer tokens.
 * - Encrypts every cloud backup with [BackupCrypto] (GZIP + AES-256-GCM `.gfenc`) before upload.
 * - Uploads via real Drive v3 multipart upload (`uploadType=multipart`).
 * - Lists, downloads, and deletes real remote Drive files; NEVER masks HTTP 4xx/5xx or offline
 *   errors as successful cloud backups, and NEVER dumps database JSON into SharedPreferences.
 */
class GoogleDriveBackupStorageProvider(
    context: Context,
    val authManager: GoogleDriveAuthManager = GoogleDriveAuthManager(context.applicationContext ?: context)
) : BackupStorageProvider {

    companion object {
        private const val TAG = "GoogleDriveBackup"
        const val ERROR_OAUTH_REQUIRED = "OAUTH_REQUIRED"
        private const val DRIVE_UPLOAD_URL =
            "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name,size,modifiedTime"
        private const val DRIVE_LIST_URL =
            "https://www.googleapis.com/drive/v3/files?spaces=appDataFolder&orderBy=modifiedTime%20desc&fields=files(id,name,size,modifiedTime,appProperties)&pageSize=30"
        private const val DRIVE_FILES_BASE = "https://www.googleapis.com/drive/v3/files"
        private const val GDRIVE_ID_PREFIX = "gdrive:"
        private const val REMOTE_METADATA_CACHE_FILE = "remote_metadata_cache.json"
        private const val MAX_REGISTERED_EMAILS = 15
    }

    override val destination: BackupDestination = BackupDestination.GOOGLE_DRIVE

    private val appContext: Context = context.applicationContext ?: context

    private val prefs: SharedPreferences =
        appContext.getSharedPreferences("google_drive_backup_prefs", Context.MODE_PRIVATE)

    private val okHttpClient = NetworkClient.newClient(
        connectTimeoutSec = 20,
        readTimeoutSec = 30,
        writeTimeoutSec = 30
    )

    private val cacheFolder: File by lazy {
        File(appContext.filesDir, "google_drive_sync").apply {
            if (!exists()) mkdirs()
        }
    }

    @Volatile
    var lastError: String? = null
        private set

    override suspend fun saveBackup(
        fileName: String,
        backupPackageJson: String,
        folderName: String
    ): BackupOperationResult {
        return saveBackup(fileName, backupPackageJson, folderName, customPassphrase = null)
    }

    suspend fun saveBackup(
        fileName: String,
        backupPackageJson: String,
        folderName: String = "",
        customPassphrase: String? = null
    ): BackupOperationResult = withContext(Dispatchers.IO) {
        if (!authManager.isAuthorized()) {
            val msg = "Google Drive authorization required. Sign in with Google OAuth to enable real cloud backup."
            lastError = msg
            prefs.edit().putString("gdrive_last_status_message", msg).apply()
            return@withContext BackupOperationResult(
                success = false,
                message = msg,
                destination = BackupDestination.GOOGLE_DRIVE,
                errorMessage = ERROR_OAUTH_REQUIRED
            )
        }

        val accessToken = authManager.getValidAccessToken()
        if (accessToken.isNullOrBlank()) {
            val msg = "Google Drive authorization required. Sign in with Google OAuth to enable real cloud backup."
            lastError = msg
            prefs.edit().putString("gdrive_last_status_message", msg).apply()
            return@withContext BackupOperationResult(
                success = false,
                message = msg,
                destination = BackupDestination.GOOGLE_DRIVE,
                errorMessage = ERROR_OAUTH_REQUIRED
            )
        }

        val email = authManager.getConnectedEmail()
            .ifBlank { prefs.getString("gdrive_user_email", "") ?: "" }
            .trim()
        val targetFolder = folderName.ifBlank {
            prefs.getString("gdrive_backup_folder", "GFinance_Backups") ?: "GFinance_Backups"
        }

        try {
            val validation = BackupEngine.validateBackupJson(backupPackageJson)
            val now = System.currentTimeMillis()
            val encryptedEnvelope = BackupCrypto.encrypt(
                plainJson = backupPackageJson,
                accountEmail = email,
                customPassphrase = customPassphrase
            )
            val encryptedBytes = encryptedEnvelope.toByteArray(Charsets.UTF_8)
            val cloudFileName = toEncryptedFileName(fileName)

            val appProperties = JSONObject().apply {
                put("app", "GFinance")
                put("records", validation.counts.totalRecordsCount.toString())
                put("tx", validation.counts.transactionsCount.toString())
                put("acc", validation.counts.accountsCount.toString())
                put("bud", validation.counts.budgetsCount.toString())
                put("goals", validation.counts.goalsCount.toString())
                put("settings", validation.counts.settingsCount.toString())
                put("device", (Build.MODEL ?: "Android").take(64))
                put("encrypted", "true")
                put("customPass", (!customPassphrase.isNullOrBlank()).toString())
                put("folder", targetFolder.take(64))
                put("currency", validation.baseCurrency.take(12))
                put("appMode", validation.appMode.take(24))
                put("timestamp", now.toString())
                if (email.isNotBlank()) {
                    put("email", email.take(90))
                }
            }

            val metadataJson = JSONObject().apply {
                put("name", cloudFileName)
                put("parents", JSONArray().put("appDataFolder"))
                put("appProperties", appProperties)
            }.toString()

            val boundary = "gfinance_boundary_${UUID.randomUUID().toString().replace("-", "")}"
            val multipartBytes = buildMultipartRelatedBody(
                boundary = boundary,
                metadataJson = metadataJson,
                payloadBytes = encryptedBytes
            )

            val requestBody = multipartBytes.toRequestBody("multipart/related; boundary=$boundary".toMediaType())
            val request = Request.Builder()
                .url(DRIVE_UPLOAD_URL)
                .header("Authorization", "Bearer $accessToken")
                .post(requestBody)
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                val respBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val detail = extractGoogleError(respBody, "HTTP ${response.code}")
                    if (response.code == 401) {
                        authManager.invalidateCachedAccessToken()
                    }
                    val errMsg = when {
                        response.code == 403 && detail.contains("Drive API", ignoreCase = true) ->
                            "Google Drive API is not enabled for this Google Cloud project yet ($detail)."
                        response.code == 401 || response.code == 403 ->
                            "Google Drive authorization expired or rejected ($detail). Please sign in again."
                        else ->
                            "Google Drive upload failed ($detail)."
                    }
                    lastError = errMsg
                    prefs.edit().putString("gdrive_last_status_message", errMsg).apply()
                    return@withContext BackupOperationResult(
                        success = false,
                        message = errMsg,
                        destination = BackupDestination.GOOGLE_DRIVE,
                        errorMessage = if (response.code == 401) ERROR_OAUTH_REQUIRED else "HTTP_${response.code}"
                    )
                }

                val uploaded = try { JSONObject(respBody) } catch (_: Exception) { JSONObject() }
                val uploadedName = uploaded.optString("name", cloudFileName)
                val uploadedSize = uploaded.optString("size", "").toLongOrNull() ?: encryptedBytes.size.toLong()

                lastError = null
                registerEmail(email)

                val successMsg =
                    "Encrypted cloud backup uploaded to Google Drive (${validation.counts.totalRecordsCount} records, ${(uploadedSize / 1024).coerceAtLeast(1)} KB)."

                prefs.edit()
                    .putLong("gdrive_last_backup_timestamp", now)
                    .putLong("gdrive_last_backup_ts", now)
                    .putString("gdrive_last_backup_filename", uploadedName)
                    .putString("gdrive_last_filename", uploadedName)
                    .putLong("gdrive_last_backup_size", uploadedSize)
                    .putLong("gdrive_last_size_bytes", uploadedSize)
                    .putString("gdrive_last_status_message", successMsg)
                    .putString("gdrive_last_status", successMsg)
                    .apply()

                // Best-effort remote retention pruning
                val maxRetention = prefs.getInt("gdrive_max_retention", 10).coerceAtLeast(1)
                pruneRemoteBackups(accessToken, maxRetention)

                BackupOperationResult(
                    success = true,
                    message = successMsg,
                    timestamp = now,
                    fileName = uploadedName,
                    fileSizeBytes = uploadedSize,
                    counts = validation.counts,
                    destination = BackupDestination.GOOGLE_DRIVE,
                    checksumSha256 = validation.checksum
                )
            }
        } catch (e: Exception) {
            val err = "Google Drive backup failed: ${e.localizedMessage ?: "Network error"}"
            Log.e(TAG, err, e)
            lastError = err
            prefs.edit().putString("gdrive_last_status_message", err).apply()
            BackupOperationResult(
                success = false,
                message = err,
                destination = BackupDestination.GOOGLE_DRIVE,
                errorMessage = e.localizedMessage ?: "NETWORK_ERROR"
            )
        }
    }

    override suspend fun listBackups(filterFolder: String?): List<BackupItem> = withContext(Dispatchers.IO) {
        if (!authManager.isAuthorized()) {
            return@withContext emptyList()
        }

        val accessToken = authManager.getValidAccessToken()
        if (accessToken.isNullOrBlank()) {
            lastError = "Google Drive authorization required."
            return@withContext emptyList()
        }

        val connectedEmail = authManager.getConnectedEmail()

        try {
            val request = Request.Builder()
                .url(DRIVE_LIST_URL)
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val detail = extractGoogleError(bodyStr, "HTTP ${response.code}")
                    if (response.code == 401) {
                        authManager.invalidateCachedAccessToken()
                    }
                    lastError = if (response.code == 403 && detail.contains("Drive API", ignoreCase = true)) {
                        "Google Drive API is not enabled for this Google Cloud project yet ($detail)."
                    } else {
                        "Could not list Google Drive backups ($detail)."
                    }
                    Log.w(TAG, lastError!!)
                    return@withContext if (response.code == 401 || response.code == 403) {
                        emptyList()
                    } else {
                        loadOfflineMetadataCache(filterFolder)
                    }
                }

                lastError = null
                val root = JSONObject(bodyStr)
                val filesArray = root.optJSONArray("files") ?: JSONArray()
                val items = parseRemoteFilesArray(filesArray, connectedEmail, isOffline = false)

                // Save lightweight metadata cache ONLY (never payload JSON!)
                saveMetadataCache(filesArray)

                filterByFolder(items, filterFolder)
            }
        } catch (e: Exception) {
            lastError = "Offline — unable to reach Google Drive (${e.localizedMessage})."
            Log.w(TAG, lastError!!)
            loadOfflineMetadataCache(filterFolder)
        }
    }

    override suspend fun getBackupContent(backupId: String): String? {
        return getBackupContent(backupId, passphrase = null)
    }

    /**
     * Downloads a remote Google Drive backup by ID (`gdrive:<fileId>`) using a real Bearer token
     * and decrypts GFENC_V1 envelopes via [BackupCrypto.decrypt]. Returns plaintext JSON on success.
     */
    suspend fun getBackupContent(backupId: String, passphrase: String?): String? {
        return downloadBackupResult(backupId, passphrase).getOrNull()
    }

    /**
     * Downloads and decrypts a remote Google Drive backup, returning a detailed [Result] so callers
     * can distinguish passphrase errors from auth/network failures.
     */
    suspend fun downloadBackupResult(
        backupId: String,
        passphrase: String? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!backupId.startsWith(GDRIVE_ID_PREFIX)) {
            return@withContext Result.failure(
                IllegalArgumentException("Invalid Google Drive backup identifier.")
            )
        }

        val fileId = backupId.removePrefix(GDRIVE_ID_PREFIX).trim()
        if (fileId.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Empty Google Drive file ID."))
        }

        val accessToken = authManager.getValidAccessToken()
        if (accessToken.isNullOrBlank()) {
            val msg = "Google Drive authorization required to download cloud backup."
            lastError = msg
            return@withContext Result.failure(IllegalStateException(msg))
        }

        try {
            val url = "$DRIVE_FILES_BASE/$fileId?alt=media"
            val request = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val detail = extractGoogleError(rawBody, "HTTP ${response.code}")
                    val msg = "Failed to download Google Drive backup ($detail)."
                    lastError = msg
                    return@withContext Result.failure(IllegalStateException(msg))
                }

                if (rawBody.isBlank()) {
                    return@withContext Result.failure(IllegalStateException("Downloaded cloud backup is empty."))
                }

                if (BackupCrypto.isEncryptedEnvelope(rawBody)) {
                    val email = authManager.getConnectedEmail()
                    val decrypted = BackupCrypto.decrypt(rawBody, email, passphrase)
                    decrypted.onFailure { lastError = it.localizedMessage }
                    decrypted.onSuccess { lastError = null }
                    return@withContext decrypted
                }

                lastError = null
                Result.success(rawBody)
            }
        } catch (e: Exception) {
            val msg = "Failed to download cloud backup: ${e.localizedMessage}"
            lastError = msg
            Result.failure(e)
        }
    }

    override suspend fun deleteBackup(backupId: String): Boolean = withContext(Dispatchers.IO) {
        try {
            if (backupId.startsWith(GDRIVE_ID_PREFIX)) {
                val fileId = backupId.removePrefix(GDRIVE_ID_PREFIX).trim()
                val accessToken = authManager.getValidAccessToken() ?: return@withContext false

                val request = Request.Builder()
                    .url("$DRIVE_FILES_BASE/$fileId")
                    .header("Authorization", "Bearer $accessToken")
                    .delete()
                    .build()

                val remoteDeleted = okHttpClient.newCall(request).execute().use { resp ->
                    resp.isSuccessful || resp.code == 404
                }

                if (remoteDeleted) {
                    removeFileIdFromMetadataCache(fileId)
                }
                return@withContext remoteDeleted
            }

            // Legacy local cache file cleanup if an old path is passed
            val legacyFile = File(backupId)
            if (legacyFile.exists() && legacyFile.absolutePath.startsWith(cacheFolder.absolutePath)) {
                return@withContext legacyFile.delete()
            }
            false
        } catch (e: Exception) {
            Log.w(TAG, "Failed to delete Google Drive backup: ${e.localizedMessage}")
            false
        }
    }

    /**
     * Queries real remote backups for the currently authorized Google account matching [email].
     */
    suspend fun findBackupsForEmail(email: String): List<BackupItem> {
        val target = email.trim().lowercase(Locale.ROOT)
        if (target.isBlank() || !target.contains("@")) return emptyList()
        val connected = authManager.getConnectedEmail().trim().lowercase(Locale.ROOT)
        if (!authManager.isAuthorized() || (connected.isNotBlank() && connected != target)) {
            return emptyList()
        }
        return listBackups()
    }

    fun getPreviouslyUsedEmails(): List<String> {
        val savedCsv = prefs.getString("gdrive_registered_emails", "") ?: ""
        val savedList = savedCsv.split(",").map { it.trim() }.filter { it.contains("@") }.toMutableSet()
        val authEmail = authManager.getConnectedEmail()
        if (authEmail.contains("@")) savedList.add(authEmail)
        val current = prefs.getString("gdrive_user_email", "")?.trim() ?: ""
        if (current.contains("@")) savedList.add(current)
        return savedList.toList()
    }

    private fun registerEmail(email: String) {
        val cleanEmail = email.trim()
        if (!cleanEmail.contains("@")) return
        try {
            val ordered = LinkedHashSet<String>()
            ordered.add(cleanEmail)
            getPreviouslyUsedEmails().forEach { existing ->
                if (ordered.size < MAX_REGISTERED_EMAILS) {
                    ordered.add(existing)
                }
            }
            prefs.edit()
                .putString("gdrive_registered_emails", ordered.joinToString(","))
                .putString("gdrive_user_email", cleanEmail)
                .apply()
        } catch (_: Exception) {}
    }

    private fun pruneRemoteBackups(accessToken: String, maxRetention: Int) {
        try {
            val req = Request.Builder()
                .url(DRIVE_LIST_URL)
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return
                val files = JSONObject(resp.body?.string().orEmpty()).optJSONArray("files") ?: return
                val gfFiles = mutableListOf<String>()
                for (i in 0 until files.length()) {
                    val obj = files.getJSONObject(i)
                    val id = obj.optString("id", "")
                    val appProp = obj.optJSONObject("appProperties")?.optString("app", "")
                    val name = obj.optString("name", "")
                    if (id.isNotBlank() && (appProp == "GFinance" || name.startsWith("GFinance_"))) {
                        gfFiles.add(id)
                    }
                }
                if (gfFiles.size > maxRetention) {
                    gfFiles.drop(maxRetention).forEach { oldId ->
                        try {
                            val delReq = Request.Builder()
                                .url("$DRIVE_FILES_BASE/$oldId")
                                .header("Authorization", "Bearer $accessToken")
                                .delete()
                                .build()
                            okHttpClient.newCall(delReq).execute().close()
                        } catch (_: Exception) {}
                    }
                }
            }
        } catch (_: Exception) {}
    }

    private fun parseRemoteFilesArray(
        filesArray: JSONArray,
        connectedEmail: String,
        isOffline: Boolean
    ): List<BackupItem> {
        val displayFormat = SimpleDateFormat("MMM dd, yyyy 'at' hh:mm a", Locale.US)
        val items = mutableListOf<BackupItem>()

        for (i in 0 until filesArray.length()) {
            val obj = filesArray.optJSONObject(i) ?: continue
            val fileId = obj.optString("id", "").trim()
            val name = obj.optString("name", "").trim()
            if (fileId.isBlank() || name.isBlank()) continue

            val appProps = obj.optJSONObject("appProperties") ?: JSONObject()
            val appTag = appProps.optString("app", "")
            if (appTag.isNotBlank() && appTag != "GFinance") continue

            val sizeBytes = obj.optString("size", "0").toLongOrNull() ?: 0L
            val ts = appProps.optString("timestamp", "").toLongOrNull()
                ?: parseRfc3339Millis(obj.optString("modifiedTime", ""))
                ?: System.currentTimeMillis()

            val txCount = appProps.optString("tx", "0").toIntOrNull() ?: 0
            val accCount = appProps.optString("acc", "0").toIntOrNull() ?: 0
            val budCount = appProps.optString("bud", "0").toIntOrNull() ?: 0
            val goalsCount = appProps.optString("goals", "0").toIntOrNull() ?: 0
            val settingsCount = appProps.optString("settings", "0").toIntOrNull() ?: 0
            val totalRecs = appProps.optString("records", "0").toIntOrNull() ?: 0
            val knownSum = txCount + accCount + budCount + goalsCount
            val adjustedTx = if (totalRecs > knownSum && txCount == 0) totalRecs else txCount

            val counts = BackupDataCounts(
                transactionsCount = adjustedTx,
                accountsCount = accCount,
                budgetsCount = budCount,
                goalsCount = goalsCount,
                settingsCount = settingsCount
            )

            val rawFolder = appProps.optString("folder", "GFinance_Backups").ifBlank { "GFinance_Backups" }
            val folderLabel = if (isOffline) "$rawFolder (Offline cached metadata)" else rawFolder

            items.add(
                BackupItem(
                    id = "$GDRIVE_ID_PREFIX$fileId",
                    fileName = name,
                    destination = BackupDestination.GOOGLE_DRIVE,
                    timestamp = ts,
                    formattedDateTime = displayFormat.format(Date(ts)),
                    fileSizeBytes = sizeBytes,
                    counts = counts,
                    baseCurrency = appProps.optString("currency", "TZS").ifBlank { "TZS" },
                    appMode = appProps.optString("appMode", "LEARNER").ifBlank { "LEARNER" },
                    targetEmail = appProps.optString("email", connectedEmail).ifBlank { connectedEmail },
                    folderName = folderLabel,
                    isValid = true,
                    integrityVerified = !isOffline,
                    isLatest = items.isEmpty(),
                    rawJson = "", // Never pin full JSON in RAM
                    sourceFilePath = null
                )
            )
        }

        return items.sortedByDescending { it.timestamp }
            .mapIndexed { idx, item -> item.copy(isLatest = idx == 0) }
    }

    private fun filterByFolder(items: List<BackupItem>, filterFolder: String?): List<BackupItem> {
        return if (filterFolder == null || filterFolder == "All Folders") {
            items
        } else {
            items.filter { it.folderName.startsWith(filterFolder, ignoreCase = true) }
        }
    }

    private fun saveMetadataCache(filesArray: JSONArray) {
        try {
            val cacheFile = File(cacheFolder, REMOTE_METADATA_CACHE_FILE)
            cacheFile.writeText(filesArray.toString(), Charsets.UTF_8)
        } catch (_: Exception) {}
    }

    private fun loadOfflineMetadataCache(filterFolder: String?): List<BackupItem> {
        return try {
            val cacheFile = File(cacheFolder, REMOTE_METADATA_CACHE_FILE)
            if (!cacheFile.exists()) return emptyList()
            val arr = JSONArray(cacheFile.readText(Charsets.UTF_8))
            val items = parseRemoteFilesArray(arr, authManager.getConnectedEmail(), isOffline = true)
            filterByFolder(items, filterFolder)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun removeFileIdFromMetadataCache(fileId: String) {
        try {
            val cacheFile = File(cacheFolder, REMOTE_METADATA_CACHE_FILE)
            if (!cacheFile.exists()) return
            val arr = JSONArray(cacheFile.readText(Charsets.UTF_8))
            val updated = JSONArray()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (obj.optString("id") != fileId) {
                    updated.put(obj)
                }
            }
            cacheFile.writeText(updated.toString(), Charsets.UTF_8)
        } catch (_: Exception) {}
    }

    private fun toEncryptedFileName(fileName: String): String {
        val base = fileName.trim().ifBlank { BackupEngine.generateFileName("GFinance_Cloud") }
        return when {
            base.endsWith(BackupEngine.ENCRYPTED_EXTENSION, ignoreCase = true) -> base
            base.endsWith(".json", ignoreCase = true) ->
                base.dropLast(5) + BackupEngine.ENCRYPTED_EXTENSION
            else -> base + BackupEngine.ENCRYPTED_EXTENSION
        }
    }

    private fun buildMultipartRelatedBody(
        boundary: String,
        metadataJson: String,
        payloadBytes: ByteArray
    ): ByteArray {
        val bos = ByteArrayOutputStream()
        fun writeAscii(s: String) = bos.write(s.toByteArray(Charsets.UTF_8))

        writeAscii("--$boundary\r\n")
        writeAscii("Content-Type: application/json; charset=UTF-8\r\n\r\n")
        writeAscii(metadataJson)
        writeAscii("\r\n--$boundary\r\n")
        writeAscii("Content-Type: application/octet-stream\r\n\r\n")
        bos.write(payloadBytes)
        writeAscii("\r\n--$boundary--\r\n")
        return bos.toByteArray()
    }

    private fun extractGoogleError(body: String, fallback: String): String {
        return try {
            val json = JSONObject(body)
            val errObj = json.optJSONObject("error")
            val msg = errObj?.optString("message", "").orEmpty()
            msg.ifBlank { fallback }
        } catch (_: Exception) {
            fallback
        }
    }

    private fun parseRfc3339Millis(iso: String): Long? {
        if (iso.isBlank()) return null
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'"
        )
        for (p in patterns) {
            try {
                val sdf = SimpleDateFormat(p, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                val parsed = sdf.parse(iso)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {}
        }
        return null
    }
}
