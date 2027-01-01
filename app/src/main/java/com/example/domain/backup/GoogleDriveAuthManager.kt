package com.example.domain.backup

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import okhttp3.FormBody
import okhttp3.Request
import org.json.JSONObject
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Manages real OAuth 2.0 + PKCE (S256) authentication for Google Drive AppData API.
 *
 * All OAuth tokens (`access_token`, `refresh_token`, `expires_at`, `user_email`, `oauth_client_id`)
 * are stored encrypted using an Android Keystore AES-256-GCM key (`gfinance_oauth_token_key`),
 * with a safe fallback when AndroidKeyStore is unavailable (e.g. unit test environments).
 */
class GoogleDriveAuthManager(context: Context) {

    companion object {
        private const val TAG = "GoogleDriveAuthManager"
        const val PREFS_NAME = "gfinance_oauth_secure_prefs"
        const val KEYSTORE_ALIAS = "gfinance_oauth_token_key"
        const val REDIRECT_URI = "com.aistudio.genstopcentre.nxqrv:/oauth2redirect"
        const val DRIVE_APPDATA_SCOPE = "https://www.googleapis.com/auth/drive.appdata"
        const val USERINFO_EMAIL_SCOPE = "https://www.googleapis.com/auth/userinfo.email"
        const val SCOPES = "$DRIVE_APPDATA_SCOPE $USERINFO_EMAIL_SCOPE"
        const val AUTH_ENDPOINT = "https://accounts.google.com/o/oauth2/v2/auth"
        const val TOKEN_ENDPOINT = "https://oauth2.googleapis.com/token"
        const val USERINFO_ENDPOINT = "https://www.googleapis.com/oauth2/v2/userinfo"
        const val AUTH_MODE_GIS_NATIVE = "gis_native"
        const val AUTH_MODE_BROWSER_PKCE = "browser_pkce"

        /**
         * Default Android OAuth 2.0 Client ID (can be overridden in Settings / preferences).
         */
        const val DEFAULT_OAUTH_CLIENT_ID = ""

        private const val KEY_ACCESS_TOKEN = "access_token"
        private const val KEY_REFRESH_TOKEN = "refresh_token"
        private const val KEY_EXPIRES_AT = "expires_at"
        private const val KEY_USER_EMAIL = "user_email"
        private const val KEY_AUTH_MODE = "auth_mode"
        private const val KEY_OAUTH_CLIENT_ID = "oauth_client_id"
        private const val KEY_PKCE_VERIFIER = "pkce_code_verifier"
        private const val KEY_OAUTH_STATE = "oauth_state"

        private const val PREFIX_KS = "ks1:"
        private const val PREFIX_FB = "fb1:"
        private const val TOKEN_REFRESH_MARGIN_MS = 60_000L
        private const val NATIVE_TOKEN_TTL_MS = 50 * 60_000L
        private val keystoreLock = Any()

        /**
         * Builds the native Google Play Services [AuthorizationRequest] for Drive AppData backup
         * without requiring browser redirects or custom URI schemes.
         */
        fun buildNativeAuthorizationRequest(): AuthorizationRequest {
            return AuthorizationRequest.builder()
                .setRequestedScopes(
                    listOf(
                        Scope(DRIVE_APPDATA_SCOPE),
                        Scope(USERINFO_EMAIL_SCOPE)
                    )
                )
                .build()
        }

        /**
         * Converts Play Services / OAuth exceptions into concise, actionable user-facing text.
         */
        fun describeAuthorizationFailure(throwable: Throwable): String {
            if (throwable is ApiException) {
                return when (throwable.statusCode) {
                    CommonStatusCodes.CANCELED, 12501 ->
                        "Google Drive sign-in was cancelled."
                    CommonStatusCodes.DEVELOPER_ERROR ->
                        "Google OAuth configuration error (DEVELOPER_ERROR). Verify package name and SHA-1 certificate in Google Cloud Console for project gen-lang-client-0315007765."
                    CommonStatusCodes.NETWORK_ERROR ->
                        "Network error while contacting Google Play Services. Check your internet connection and try again."
                    CommonStatusCodes.SIGN_IN_REQUIRED ->
                        "Please select a Google account on this device and try again."
                    CommonStatusCodes.RESOLUTION_REQUIRED ->
                        "Additional Google consent is required. Please tap Sign In with Google Drive again."
                    CommonStatusCodes.API_NOT_CONNECTED, CommonStatusCodes.SERVICE_VERSION_UPDATE_REQUIRED ->
                        "Google Play Services is unavailable or outdated on this device."
                    else -> {
                        val detail = throwable.status.statusMessage?.takeIf { it.isNotBlank() }
                            ?: "code ${throwable.statusCode}"
                        "Google Drive authorization failed ($detail). Confirm Google Drive API and drive.appdata scope are enabled in Google Cloud Console."
                    }
                }
            }
            return throwable.localizedMessage?.takeIf { it.isNotBlank() }
                ?: "Google Drive authorization failed."
        }
    }

    private val appContext: Context = context.applicationContext ?: context

    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val okHttpClient = NetworkClient.newClient(
        connectTimeoutSec = 20,
        readTimeoutSec = 20,
        writeTimeoutSec = 20
    )

    private val tokenRefreshMutex = Mutex()

    private val secureRandom = SecureRandom()

    fun getConnectedEmail(): String {
        return getEncryptedString(KEY_USER_EMAIL)?.trim() ?: ""
    }

    /**
     * Returns true when a native Play Services Drive authorization session, refreshable OAuth
     * refresh token, or non-expired access token exists.
     */
    fun isAuthorized(): Boolean {
        val authMode = getEncryptedString(KEY_AUTH_MODE)
        if (authMode == AUTH_MODE_GIS_NATIVE && getConnectedEmail().isNotBlank()) {
            return true
        }
        val refreshToken = getEncryptedString(KEY_REFRESH_TOKEN)
        if (!refreshToken.isNullOrBlank()) return true

        val accessToken = getEncryptedString(KEY_ACCESS_TOKEN)
        val expiresAt = getEncryptedString(KEY_EXPIRES_AT)?.toLongOrNull() ?: 0L
        return !accessToken.isNullOrBlank() && expiresAt > System.currentTimeMillis() + 30_000L
    }

    /**
     * Persists a token obtained from native Google Play Services [Identity.getAuthorizationClient]
     * after verifying the connected account's email address from Google's userinfo endpoint.
     */
    suspend fun completeNativeAuthorization(accessToken: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val cleanToken = accessToken.trim()
            if (cleanToken.isBlank()) {
                return@withContext Result.failure(
                    IllegalStateException("Google Play Services did not return a Drive access token.")
                )
            }
            val email = fetchUserEmail(cleanToken)
                ?: return@withContext Result.failure(
                    IllegalStateException(
                        "Authorized Google Drive, but could not verify your Google account email. Check your internet connection and retry."
                    )
                )
            saveTokens(
                accessToken = cleanToken,
                refreshToken = null,
                expiresAtMillis = System.currentTimeMillis() + NATIVE_TOKEN_TTL_MS,
                email = email,
                authMode = AUTH_MODE_GIS_NATIVE
            )
            Result.success(email)
        } catch (e: Exception) {
            Log.e(TAG, "Native Google Drive authorization completion failed", e)
            Result.failure(e)
        }
    }

    /**
     * Clears the cached access token locally (and in Play Services cache) so the next request
     * fetches a fresh token cleanly.
     */
    fun invalidateCachedAccessToken() {
        val oldToken = getEncryptedString(KEY_ACCESS_TOKEN)
        prefs.edit()
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_EXPIRES_AT)
            .apply()
        if (!oldToken.isNullOrBlank() && getEncryptedString(KEY_AUTH_MODE) == AUTH_MODE_GIS_NATIVE) {
            clearPlayServicesTokenAsync(oldToken)
        }
    }

    fun getOAuthClientId(): String {
        val stored = getEncryptedString(KEY_OAUTH_CLIENT_ID)?.trim()
        if (!stored.isNullOrBlank()) return stored
        val resId = appContext.resources.getIdentifier(
            "google_drive_oauth_client_id",
            "string",
            appContext.packageName
        )
        if (resId != 0) {
            val fromRes = runCatching { appContext.getString(resId).trim() }.getOrDefault("")
            if (fromRes.isNotBlank()) return fromRes
        }
        return DEFAULT_OAUTH_CLIENT_ID
    }

    fun setOAuthClientId(clientId: String) {
        val trimmed = clientId.trim()
        if (trimmed.isBlank()) {
            prefs.edit().remove(KEY_OAUTH_CLIENT_ID).apply()
        } else {
            putEncryptedString(KEY_OAUTH_CLIENT_ID, trimmed)
        }
    }

    /**
     * Generates a fresh PKCE S256 verifier/challenge and returns the Google OAuth 2.0
     * authorization URI to launch in Chrome Custom Tabs or the system browser.
     */
    fun buildAuthorizationIntentUri(): Uri {
        val clientId = getOAuthClientId()
        val verifierBytes = ByteArray(64).also { secureRandom.nextBytes(it) }
        val codeVerifier = Base64.encodeToString(
            verifierBytes,
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )

        val challengeDigest = MessageDigest.getInstance("SHA-256")
            .digest(codeVerifier.toByteArray(Charsets.US_ASCII))
        val codeChallenge = Base64.encodeToString(
            challengeDigest,
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )

        val stateBytes = ByteArray(24).also { secureRandom.nextBytes(it) }
        val state = Base64.encodeToString(
            stateBytes,
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )

        putEncryptedString(KEY_PKCE_VERIFIER, codeVerifier)
        putEncryptedString(KEY_OAUTH_STATE, state)

        return Uri.parse(AUTH_ENDPOINT).buildUpon()
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("scope", SCOPES)
            .appendQueryParameter("code_challenge", codeChallenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("access_type", "offline")
            .appendQueryParameter("prompt", "consent select_account")
            .appendQueryParameter("state", state)
            .build()
    }

    /**
     * Handles the OAuth 2.0 redirect callback URI: exchanges the authorization code + PKCE
     * verifier at Google's token endpoint, fetches the user's email from userinfo, persists
     * encrypted tokens, and returns the connected email address.
     */
    suspend fun handleAuthCallback(callbackUri: Uri): Result<String> = withContext(Dispatchers.IO) {
        try {
            val error = callbackUri.getQueryParameter("error")
            if (!error.isNullOrBlank()) {
                val desc = callbackUri.getQueryParameter("error_description") ?: error
                return@withContext Result.failure(IllegalStateException("Google OAuth denied: $desc"))
            }

            // Support direct bearer token in callback fragment/query if supplied by an external helper
            val directToken = callbackUri.getQueryParameter("access_token")
            if (!directToken.isNullOrBlank()) {
                val expiresIn = callbackUri.getQueryParameter("expires_in")?.toLongOrNull() ?: 3600L
                val email = fetchUserEmail(directToken)
                    ?: callbackUri.getQueryParameter("email")?.trim().orEmpty()
                if (email.isBlank()) {
                    return@withContext Result.failure(
                        IllegalStateException("Could not verify Google account email for token.")
                    )
                }
                saveTokens(
                    accessToken = directToken,
                    refreshToken = callbackUri.getQueryParameter("refresh_token"),
                    expiresAtMillis = System.currentTimeMillis() + expiresIn * 1000L,
                    email = email
                )
                return@withContext Result.success(email)
            }

            val returnedState = callbackUri.getQueryParameter("state")
            val expectedState = getEncryptedString(KEY_OAUTH_STATE)
            if (!expectedState.isNullOrBlank() && !returnedState.isNullOrBlank() && returnedState != expectedState) {
                return@withContext Result.failure(
                    SecurityException("OAuth state mismatch. Please retry Google Sign-In.")
                )
            }

            val code = callbackUri.getQueryParameter("code")
            if (code.isNullOrBlank()) {
                return@withContext Result.failure(
                    IllegalArgumentException("Missing authorization code in Google OAuth callback.")
                )
            }

            val codeVerifier = getEncryptedString(KEY_PKCE_VERIFIER)
            if (codeVerifier.isNullOrBlank()) {
                return@withContext Result.failure(
                    IllegalStateException("PKCE session expired. Please start Google Sign-In again.")
                )
            }

            val clientId = getOAuthClientId()
            if (clientId.isBlank()) {
                return@withContext Result.failure(
                    IllegalStateException("Google OAuth Client ID is not configured.")
                )
            }

            val formBody = FormBody.Builder()
                .add("code", code)
                .add("client_id", clientId)
                .add("redirect_uri", REDIRECT_URI)
                .add("grant_type", "authorization_code")
                .add("code_verifier", codeVerifier)
                .build()

            val tokenRequest = Request.Builder()
                .url(TOKEN_ENDPOINT)
                .post(formBody)
                .build()

            val tokenResponseBody = okHttpClient.newCall(tokenRequest).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val errDetail = parseOAuthError(bodyStr, "HTTP ${response.code}")
                    return@withContext Result.failure(
                        IllegalStateException("Token exchange failed: $errDetail")
                    )
                }
                bodyStr
            }

            val tokenJson = JSONObject(tokenResponseBody)
            val accessToken = tokenJson.optString("access_token", "")
            val refreshToken = tokenJson.optString("refresh_token", "").ifBlank { null }
            val expiresInSec = tokenJson.optLong("expires_in", 3600L)

            if (accessToken.isBlank()) {
                return@withContext Result.failure(
                    IllegalStateException("Google OAuth response did not contain an access token.")
                )
            }

            val email = fetchUserEmail(accessToken)
            if (email.isNullOrBlank()) {
                return@withContext Result.failure(
                    IllegalStateException("Authorized Drive access, but failed to retrieve Google account email.")
                )
            }

            saveTokens(
                accessToken = accessToken,
                refreshToken = refreshToken,
                expiresAtMillis = System.currentTimeMillis() + expiresInSec * 1000L,
                email = email,
                authMode = AUTH_MODE_BROWSER_PKCE
            )

            prefs.edit()
                .remove(KEY_PKCE_VERIFIER)
                .remove(KEY_OAUTH_STATE)
                .apply()

            Result.success(email)
        } catch (e: Exception) {
            Log.e(TAG, "OAuth callback handling failed", e)
            Result.failure(e)
        }
    }

    /**
     * Returns a valid Bearer access token, automatically refreshing it via `refresh_token`
     * if expired or close to expiry. Returns null if not authorized or refresh fails.
     */
    suspend fun getValidAccessToken(): String? = withContext(Dispatchers.IO) {
        val fastAccess = getEncryptedString(KEY_ACCESS_TOKEN)
        val fastExpiresAt = getEncryptedString(KEY_EXPIRES_AT)?.toLongOrNull() ?: 0L
        if (!fastAccess.isNullOrBlank() && fastExpiresAt > System.currentTimeMillis() + TOKEN_REFRESH_MARGIN_MS) {
            return@withContext fastAccess
        }

        tokenRefreshMutex.withLock {
            val cachedAccess = getEncryptedString(KEY_ACCESS_TOKEN)
            val expiresAt = getEncryptedString(KEY_EXPIRES_AT)?.toLongOrNull() ?: 0L
            val now = System.currentTimeMillis()

            if (!cachedAccess.isNullOrBlank() && expiresAt > now + TOKEN_REFRESH_MARGIN_MS) {
                return@withLock cachedAccess
            }

            val authMode = getEncryptedString(KEY_AUTH_MODE)
            if (authMode == AUTH_MODE_GIS_NATIVE) {
                val refreshed = refreshNativeTokenSilently()
                if (!refreshed.isNullOrBlank()) {
                    putEncryptedString(KEY_ACCESS_TOKEN, refreshed)
                    putEncryptedString(KEY_EXPIRES_AT, (System.currentTimeMillis() + NATIVE_TOKEN_TTL_MS).toString())
                    return@withLock refreshed
                }
                return@withLock if (!cachedAccess.isNullOrBlank() && expiresAt > now) cachedAccess else null
            }

            val refreshToken = getEncryptedString(KEY_REFRESH_TOKEN)
            val clientId = getOAuthClientId()
            if (refreshToken.isNullOrBlank() || clientId.isBlank()) {
                return@withLock if (!cachedAccess.isNullOrBlank() && expiresAt > now) cachedAccess else null
            }

            try {
                val formBody = FormBody.Builder()
                    .add("client_id", clientId)
                    .add("refresh_token", refreshToken)
                    .add("grant_type", "refresh_token")
                    .build()

                val request = Request.Builder()
                    .url(TOKEN_ENDPOINT)
                    .post(formBody)
                    .build()

                okHttpClient.newCall(request).execute().use { response ->
                    val bodyStr = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        Log.w(TAG, "OAuth token refresh failed (${response.code}): $bodyStr")
                        if (response.code == 400 || response.code == 401) {
                            if (bodyStr.contains("invalid_grant", ignoreCase = true)) {
                                // Refresh token was revoked; clear stale tokens so UI prompts re-auth
                                clearTokenCredentials()
                            }
                        }
                        return@withLock null
                    }

                    val json = JSONObject(bodyStr)
                    val newAccess = json.optString("access_token", "")
                    val newRefresh = json.optString("refresh_token", "").ifBlank { refreshToken }
                    val expiresIn = json.optLong("expires_in", 3600L)
                    if (newAccess.isBlank()) return@withLock null

                    putEncryptedString(KEY_ACCESS_TOKEN, newAccess)
                    putEncryptedString(KEY_REFRESH_TOKEN, newRefresh)
                    putEncryptedString(KEY_EXPIRES_AT, (System.currentTimeMillis() + expiresIn * 1000L).toString())
                    newAccess
                }
            } catch (e: Exception) {
                Log.w(TAG, "Token refresh network error: ${e.localizedMessage}")
                null
            }
        }
    }

    /**
     * Signs out of Google Drive OAuth, removing all stored tokens and account state
     * while preserving any user-configured OAuth Client ID.
     */
    fun signOut() {
        val oldToken = getEncryptedString(KEY_ACCESS_TOKEN)
        val wasNative = getEncryptedString(KEY_AUTH_MODE) == AUTH_MODE_GIS_NATIVE
        prefs.edit()
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_REFRESH_TOKEN)
            .remove(KEY_EXPIRES_AT)
            .remove(KEY_USER_EMAIL)
            .remove(KEY_AUTH_MODE)
            .remove(KEY_PKCE_VERIFIER)
            .remove(KEY_OAUTH_STATE)
            .apply()
        if (wasNative && !oldToken.isNullOrBlank()) {
            clearPlayServicesTokenAsync(oldToken)
        }
    }

    /**
     * Stores an arbitrary secret string encrypted with the Keystore-backed key
     * (reused for optional zero-knowledge backup recovery passphrase storage).
     */
    fun putEncryptedString(key: String, value: String?) {
        if (value == null) {
            prefs.edit().remove(key).apply()
            return
        }
        val encoded = encryptPreferenceValue(value)
        prefs.edit().putString(key, encoded).apply()
    }

    /**
     * Retrieves and decrypts a secret string stored via [putEncryptedString].
     */
    fun getEncryptedString(key: String): String? {
        val raw = prefs.getString(key, null) ?: return null
        return decryptPreferenceValue(raw)
    }

    private fun clearTokenCredentials() {
        prefs.edit()
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_REFRESH_TOKEN)
            .remove(KEY_EXPIRES_AT)
            .remove(KEY_AUTH_MODE)
            .apply()
    }

    private fun saveTokens(
        accessToken: String,
        refreshToken: String?,
        expiresAtMillis: Long,
        email: String,
        authMode: String = AUTH_MODE_BROWSER_PKCE
    ) {
        putEncryptedString(KEY_ACCESS_TOKEN, accessToken)
        if (!refreshToken.isNullOrBlank()) {
            putEncryptedString(KEY_REFRESH_TOKEN, refreshToken)
        }
        putEncryptedString(KEY_EXPIRES_AT, expiresAtMillis.toString())
        putEncryptedString(KEY_USER_EMAIL, email.trim())
        putEncryptedString(KEY_AUTH_MODE, authMode)
    }

    private suspend fun refreshNativeTokenSilently(): String? = suspendCancellableCoroutine { cont ->
        try {
            val request = buildNativeAuthorizationRequest()
            Identity.getAuthorizationClient(appContext)
                .authorize(request)
                .addOnSuccessListener { result ->
                    if (!cont.isActive) return@addOnSuccessListener
                    if (result.hasResolution()) {
                        // User revoked consent or re-authentication is required
                        clearTokenCredentials()
                        cont.resume(null)
                    } else {
                        cont.resume(result.accessToken?.takeIf { it.isNotBlank() })
                    }
                }
                .addOnFailureListener { e ->
                    Log.w(TAG, "Silent native Drive token refresh failed: ${e.localizedMessage}")
                    if (cont.isActive) cont.resume(null)
                }
        } catch (e: Exception) {
            Log.w(TAG, "Silent native Drive token refresh error: ${e.localizedMessage}")
            if (cont.isActive) cont.resume(null)
        }
    }

    private fun clearPlayServicesTokenAsync(token: String) {
        try {
            val req = ClearTokenRequest.builder().setToken(token).build()
            Identity.getAuthorizationClient(appContext)
                .clearToken(req)
                .addOnFailureListener { e ->
                    Log.w(TAG, "Failed to clear Play Services Drive token cache: ${e.localizedMessage}")
                }
        } catch (e: Exception) {
            Log.w(TAG, "clearToken unavailable: ${e.localizedMessage}")
        }
    }

    private fun fetchUserEmail(accessToken: String): String? {
        return try {
            val req = Request.Builder()
                .url(USERINFO_ENDPOINT)
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val json = JSONObject(resp.body?.string().orEmpty())
                json.optString("email", "").trim().ifBlank { null }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to fetch userinfo email: ${e.localizedMessage}")
            null
        }
    }

    private fun parseOAuthError(body: String, fallback: String): String {
        return try {
            val json = JSONObject(body)
            val err = json.optString("error", "")
            val desc = json.optString("error_description", "")
            listOf(err, desc).filter { it.isNotBlank() }.joinToString(": ").ifBlank { fallback }
        } catch (_: Exception) {
            fallback
        }
    }

    private fun getOrCreateKeystoreKey(): SecretKey? {
        return synchronized(keystoreLock) {
            try {
                val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
                val existing = keyStore.getKey(KEYSTORE_ALIAS, null) as? SecretKey
                if (existing != null) return@synchronized existing

                val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
                val spec = KeyGenParameterSpec.Builder(
                    KEYSTORE_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
                keyGen.init(spec)
                keyGen.generateKey()
            } catch (e: Exception) {
                Log.w(TAG, "AndroidKeyStore unavailable, using fallback cipher: ${e.localizedMessage}")
                null
            }
        }
    }

    private fun getFallbackAesKey(): SecretKey {
        val seed = "gfinance_fallback_key:${appContext.packageName}:$KEYSTORE_ALIAS"
        val hash = MessageDigest.getInstance("SHA-256").digest(seed.toByteArray(Charsets.UTF_8))
        return SecretKeySpec(hash, "AES")
    }

    private fun encryptPreferenceValue(plaintext: String): String {
        val ksKey = getOrCreateKeystoreKey()
        return if (ksKey != null) {
            try {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, ksKey)
                val iv = cipher.iv
                val encrypted = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
                val combined = ByteArray(1 + iv.size + encrypted.size)
                combined[0] = iv.size.toByte()
                System.arraycopy(iv, 0, combined, 1, iv.size)
                System.arraycopy(encrypted, 0, combined, 1 + iv.size, encrypted.size)
                PREFIX_KS + Base64.encodeToString(combined, Base64.NO_WRAP)
            } catch (_: Exception) {
                encryptWithFallback(plaintext)
            }
        } else {
            encryptWithFallback(plaintext)
        }
    }

    private fun encryptWithFallback(plaintext: String): String {
        val iv = ByteArray(12).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getFallbackAesKey(), GCMParameterSpec(128, iv))
        val encrypted = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(1 + iv.size + encrypted.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(encrypted, 0, combined, 1 + iv.size, encrypted.size)
        return PREFIX_FB + Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decryptPreferenceValue(encoded: String): String? {
        return try {
            val (useKeystore, b64) = when {
                encoded.startsWith(PREFIX_KS) -> true to encoded.removePrefix(PREFIX_KS)
                encoded.startsWith(PREFIX_FB) -> false to encoded.removePrefix(PREFIX_FB)
                else -> return null
            }
            val combined = Base64.decode(b64, Base64.NO_WRAP)
            if (combined.size < 14) return null
            val ivLen = combined[0].toInt() and 0xFF
            if (combined.size <= 1 + ivLen) return null
            val iv = combined.copyOfRange(1, 1 + ivLen)
            val encrypted = combined.copyOfRange(1 + ivLen, combined.size)

            val key = if (useKeystore) {
                getOrCreateKeystoreKey() ?: return null
            } else {
                getFallbackAesKey()
            }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to decrypt stored OAuth value: ${e.localizedMessage}")
            null
        }
    }
}
