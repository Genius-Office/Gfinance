package com.example.domain.security

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.SystemClock
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

enum class AuthMethod(val title: String, val description: String) {
    PIN("PIN Code", "Use a personal 4–6 digit PIN to unlock GFinance"),
    BIOMETRIC("Biometric", "Use fingerprint or supported device biometrics")
}

enum class LockTimeoutOption(val label: String, val durationMillis: Long) {
    IMMEDIATELY("Immediately", 0L),
    SECONDS_30("After 30 seconds", 30_000L),
    MINUTES_1("After 1 minute", 60_000L),
    MINUTES_5("After 5 minutes", 300_000L),
    MINUTES_15("After 15 minutes", 900_000L),
    LEAVES_FOREGROUND("When app leaves foreground", 0L)
}

enum class BiometricStatus {
    AVAILABLE,
    NOT_ENROLLED,
    NOT_SUPPORTED
}

object AppLockManager {
    private const val PREFS_NAME = "gfinance_security_secure_prefs"
    private const val KEY_APP_LOCK_ENABLED = "app_lock_enabled"
    private const val KEY_AUTH_METHOD = "auth_method"
    private const val KEY_LOCK_TIMEOUT = "lock_timeout"
    private const val KEY_PIN_SALT = "pin_salt_hex"
    private const val KEY_PIN_HASH = "pin_hash_hex"
    private const val KEY_PIN_HASH_VERSION = "pin_hash_version"
    private const val KEY_PIN_LENGTH = "configured_pin_length"
    private const val KEY_FAILED_ATTEMPTS = "failed_attempts_count"
    private const val KEY_LOCKOUT_UNTIL_ELAPSED = "lockout_until_elapsed_realtime"
    private const val KEY_PRIVACY_SCREEN_ENABLED = "privacy_screen_enabled"

    private const val HASH_VERSION_PBKDF2 = "pbkdf2_v1"
    private const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val PBKDF2_ITERATIONS = 100_000
    private const val PBKDF2_KEY_LENGTH_BITS = 256
    private const val MAX_LOCKOUT_DURATION_MS = 60_000L

    private lateinit var prefs: SharedPreferences
    @Volatile
    private var isInitialized = false

    private val _isAppLocked = MutableStateFlow(false)
    val isAppLocked: StateFlow<Boolean> = _isAppLocked.asStateFlow()

    private val _isAppLockEnabledFlow = MutableStateFlow(false)
    val isAppLockEnabledFlow: StateFlow<Boolean> = _isAppLockEnabledFlow.asStateFlow()

    private val _currentAuthMethodFlow = MutableStateFlow(AuthMethod.PIN)
    val currentAuthMethodFlow: StateFlow<AuthMethod> = _currentAuthMethodFlow.asStateFlow()

    private val _lockTimeoutFlow = MutableStateFlow(LockTimeoutOption.MINUTES_1)
    val lockTimeoutFlow: StateFlow<LockTimeoutOption> = _lockTimeoutFlow.asStateFlow()

    private val _failedAttemptsFlow = MutableStateFlow(0)
    val failedAttemptsFlow: StateFlow<Int> = _failedAttemptsFlow.asStateFlow()

    private val _privacyScreenEnabledFlow = MutableStateFlow(false)
    val privacyScreenEnabledFlow: StateFlow<Boolean> = _privacyScreenEnabledFlow.asStateFlow()

    private val _configuredPinLengthFlow = MutableStateFlow(4)
    val configuredPinLengthFlow: StateFlow<Int> = _configuredPinLengthFlow.asStateFlow()

    private val _isKeystoreRecoveryNeededFlow = MutableStateFlow(false)
    val isKeystoreRecoveryNeededFlow: StateFlow<Boolean> = _isKeystoreRecoveryNeededFlow.asStateFlow()

    private var lastBackgroundTimeMillis: Long = 0L

    @Synchronized
    fun init(context: Context) {
        if (isInitialized) return
        prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        isInitialized = true

        val enabled = prefs.getBoolean(KEY_APP_LOCK_ENABLED, false)
        _isAppLockEnabledFlow.value = enabled

        val methodStr = prefs.getString(KEY_AUTH_METHOD, AuthMethod.PIN.name) ?: AuthMethod.PIN.name
        _currentAuthMethodFlow.value = try {
            AuthMethod.valueOf(methodStr)
        } catch (_: Exception) {
            AuthMethod.PIN
        }

        val timeoutStr = prefs.getString(KEY_LOCK_TIMEOUT, LockTimeoutOption.MINUTES_1.name) ?: LockTimeoutOption.MINUTES_1.name
        _lockTimeoutFlow.value = try {
            LockTimeoutOption.valueOf(timeoutStr)
        } catch (_: Exception) {
            LockTimeoutOption.MINUTES_1
        }

        _failedAttemptsFlow.value = prefs.getInt(KEY_FAILED_ATTEMPTS, 0)
        _privacyScreenEnabledFlow.value = prefs.getBoolean(KEY_PRIVACY_SCREEN_ENABLED, false)
        _configuredPinLengthFlow.value = prefs.getInt(KEY_PIN_LENGTH, 4).coerceIn(4, 6)

        // Detect Keystore invalidation (e.g. after OS security patch or hardware key reset)
        val saltResult = KeystorePrefsHelper.getEncryptedStringWithStatus(prefs, KEY_PIN_SALT)
        val hashResult = KeystorePrefsHelper.getEncryptedStringWithStatus(prefs, KEY_PIN_HASH)
        val keystoreCorrupted = saltResult.status == DecryptStatus.KEYSTORE_INVALIDATED ||
            hashResult.status == DecryptStatus.KEYSTORE_INVALIDATED
        _isKeystoreRecoveryNeededFlow.value = keystoreCorrupted

        // Validate lockout timestamp against device reboot
        sanitizeElapsedLockout()

        // If enabled on app launch, start in locked state
        if (enabled) {
            _isAppLocked.value = true
        }
    }

    val isAppLockEnabled: Boolean
        get() = if (isInitialized) prefs.getBoolean(KEY_APP_LOCK_ENABLED, false) else false

    val currentAuthMethod: AuthMethod
        get() = _currentAuthMethodFlow.value

    val lockTimeout: LockTimeoutOption
        get() = _lockTimeoutFlow.value

    val isPrivacyScreenEnabled: Boolean
        get() = _privacyScreenEnabledFlow.value

    fun getConfiguredPinLength(): Int {
        if (!isInitialized) return 4
        return prefs.getInt(KEY_PIN_LENGTH, 4).coerceIn(4, 6)
    }

    fun hasExplicitPinLength(): Boolean {
        if (!isInitialized) return false
        return prefs.contains(KEY_PIN_LENGTH)
    }

    fun hasPinConfigured(): Boolean {
        if (!isInitialized) return false
        val hash = KeystorePrefsHelper.getEncryptedString(prefs, KEY_PIN_HASH)
        val salt = KeystorePrefsHelper.getEncryptedString(prefs, KEY_PIN_SALT)
        return !hash.isNullOrBlank() && !salt.isNullOrBlank()
    }

    fun setAppLockEnabled(enabled: Boolean) {
        if (!isInitialized) return
        prefs.edit().putBoolean(KEY_APP_LOCK_ENABLED, enabled).apply()
        _isAppLockEnabledFlow.value = enabled
        if (!enabled) {
            _isAppLocked.value = false
            resetFailedAttempts()
        }
    }

    fun setPrivacyScreenEnabled(enabled: Boolean) {
        if (!isInitialized) return
        prefs.edit().putBoolean(KEY_PRIVACY_SCREEN_ENABLED, enabled).apply()
        _privacyScreenEnabledFlow.value = enabled
    }

    fun setAuthMethod(method: AuthMethod) {
        if (!isInitialized) return
        prefs.edit().putString(KEY_AUTH_METHOD, method.name).apply()
        _currentAuthMethodFlow.value = method
    }

    fun setLockTimeout(option: LockTimeoutOption) {
        if (!isInitialized) return
        prefs.edit().putString(KEY_LOCK_TIMEOUT, option.name).apply()
        _lockTimeoutFlow.value = option
    }

    fun lockNow() {
        if (isAppLockEnabled) {
            _isAppLocked.value = true
        }
    }

    fun unlock() {
        _isAppLocked.value = false
        resetFailedAttempts()
    }

    fun onAppBackgrounded() {
        lastBackgroundTimeMillis = SystemClock.elapsedRealtime()
    }

    fun onAppForegrounded() {
        if (!isAppLockEnabled) {
            _isAppLocked.value = false
            return
        }

        if (_isAppLocked.value) {
            return
        }

        if (lastBackgroundTimeMillis == 0L) {
            return
        }

        val elapsed = SystemClock.elapsedRealtime() - lastBackgroundTimeMillis
        val timeout = lockTimeout

        when (timeout) {
            LockTimeoutOption.IMMEDIATELY,
            LockTimeoutOption.LEAVES_FOREGROUND -> {
                _isAppLocked.value = true
            }
            else -> {
                if (elapsed >= timeout.durationMillis) {
                    _isAppLocked.value = true
                }
            }
        }
    }

    // ================= Cryptographic PIN Operations =================

    suspend fun savePinAsync(pin: String): Boolean = withContext(Dispatchers.Default) {
        savePin(pin)
    }

    suspend fun verifyPinAsync(pin: String): Boolean = withContext(Dispatchers.Default) {
        verifyPin(pin)
    }

    fun savePin(pin: String): Boolean {
        if (!isInitialized || pin.length !in 4..6 || !pin.all { it.isDigit() }) return false
        return try {
            val salt = ByteArray(32).also { SecureRandom().nextBytes(it) }
            val hash = computePbkdf2Hash(pin, salt)
            val encryptedSalt = KeystorePrefsHelper.encrypt(bytesToHex(salt))
            val encryptedHash = KeystorePrefsHelper.encrypt(bytesToHex(hash))

            prefs.edit()
                .putString(KEY_PIN_SALT, encryptedSalt)
                .putString(KEY_PIN_HASH, encryptedHash)
                .putString(KEY_PIN_HASH_VERSION, HASH_VERSION_PBKDF2)
                .putInt(KEY_PIN_LENGTH, pin.length)
                .apply()

            _configuredPinLengthFlow.value = pin.length
            _isKeystoreRecoveryNeededFlow.value = false
            resetFailedAttempts()
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    fun verifyPin(inputPin: String): Boolean {
        if (!isInitialized) return false
        if (isLockoutActive()) return false

        val saltResult = KeystorePrefsHelper.getEncryptedStringWithStatus(prefs, KEY_PIN_SALT)
        val hashResult = KeystorePrefsHelper.getEncryptedStringWithStatus(prefs, KEY_PIN_HASH)

        if (saltResult.status == DecryptStatus.KEYSTORE_INVALIDATED ||
            hashResult.status == DecryptStatus.KEYSTORE_INVALIDATED
        ) {
            _isKeystoreRecoveryNeededFlow.value = true
            return false
        }

        val storedSaltHex = saltResult.value ?: return false
        val storedHashHex = hashResult.value ?: return false
        val version = prefs.getString(KEY_PIN_HASH_VERSION, null)

        return try {
            val salt = hexToBytes(storedSaltHex)
            val expectedHash = hexToBytes(storedHashHex)

            val matches = if (version == HASH_VERSION_PBKDF2) {
                val computedHash = computePbkdf2Hash(inputPin, salt)
                MessageDigest.isEqual(computedHash, expectedHash)
            } else {
                // Transparent backward compatibility for legacy single-round SHA-256 PIN hashes
                val legacyHash = computeLegacySha256Hash(inputPin, salt)
                val legacyMatched = MessageDigest.isEqual(legacyHash, expectedHash)
                if (legacyMatched) {
                    // Auto-upgrade legacy hash in-place to PBKDF2 + Keystore encryption + stored length
                    savePin(inputPin)
                }
                legacyMatched
            }

            if (matches) {
                resetFailedAttempts()
                unlock()
                true
            } else {
                recordFailedAttempt()
                false
            }
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    /**
     * Resets App Lock & clears the stored PIN after emergency recovery verification
     * (e.g. biometric recovery or confirmed Forgot PIN reset).
     */
    fun resetLockWithVerification(): Boolean {
        if (!isInitialized) return false
        clearPinAndSecurity()
        return true
    }

    fun clearPinAndSecurity() {
        if (!isInitialized) return
        prefs.edit()
            .remove(KEY_APP_LOCK_ENABLED)
            .remove(KEY_AUTH_METHOD)
            .remove(KEY_PIN_SALT)
            .remove(KEY_PIN_HASH)
            .remove(KEY_PIN_HASH_VERSION)
            .remove(KEY_PIN_LENGTH)
            .remove(KEY_FAILED_ATTEMPTS)
            .remove(KEY_LOCKOUT_UNTIL_ELAPSED)
            .apply()
        _isAppLockEnabledFlow.value = false
        _isAppLocked.value = false
        _failedAttemptsFlow.value = 0
        _configuredPinLengthFlow.value = 4
        _currentAuthMethodFlow.value = AuthMethod.PIN
        _isKeystoreRecoveryNeededFlow.value = false
    }

    // ================= Lockout & Attempt Throttling (ElapsedRealtime) =================

    private fun sanitizeElapsedLockout() {
        if (!isInitialized) return
        val lockoutUntil = prefs.getLong(KEY_LOCKOUT_UNTIL_ELAPSED, 0L)
        if (lockoutUntil <= 0L) return
        val nowElapsed = SystemClock.elapsedRealtime()
        // If device rebooted, elapsedRealtime() restarted from 0 and stored lockoutUntil
        // would appear further in the future than MAX_LOCKOUT_DURATION_MS; clear safely.
        if (lockoutUntil - nowElapsed > MAX_LOCKOUT_DURATION_MS || nowElapsed >= lockoutUntil) {
            prefs.edit().putLong(KEY_LOCKOUT_UNTIL_ELAPSED, 0L).apply()
        }
    }

    fun isLockoutActive(): Boolean {
        if (!isInitialized) return false
        val lockoutUntil = prefs.getLong(KEY_LOCKOUT_UNTIL_ELAPSED, 0L)
        if (lockoutUntil <= 0L) return false
        val nowElapsed = SystemClock.elapsedRealtime()
        if (lockoutUntil - nowElapsed > MAX_LOCKOUT_DURATION_MS) {
            // Reboot detected: reset stale monotonic deadline
            prefs.edit().putLong(KEY_LOCKOUT_UNTIL_ELAPSED, 0L).apply()
            return false
        }
        return nowElapsed < lockoutUntil
    }

    fun getRemainingLockoutSeconds(): Int {
        if (!isInitialized) return 0
        val lockoutUntil = prefs.getLong(KEY_LOCKOUT_UNTIL_ELAPSED, 0L)
        if (lockoutUntil <= 0L) return 0
        val nowElapsed = SystemClock.elapsedRealtime()
        val diff = lockoutUntil - nowElapsed
        if (diff > MAX_LOCKOUT_DURATION_MS) {
            prefs.edit().putLong(KEY_LOCKOUT_UNTIL_ELAPSED, 0L).apply()
            return 0
        }
        return if (diff > 0L) ((diff + 999L) / 1000L).toInt() else 0
    }

    fun getFailedAttempts(): Int {
        return _failedAttemptsFlow.value
    }

    private fun recordFailedAttempt() {
        val current = prefs.getInt(KEY_FAILED_ATTEMPTS, 0) + 1
        val editor = prefs.edit().putInt(KEY_FAILED_ATTEMPTS, current)
        val nowElapsed = SystemClock.elapsedRealtime()

        // After 5 attempts -> 30s lockout
        // After 10 attempts -> 60s lockout
        if (current >= 10) {
            editor.putLong(KEY_LOCKOUT_UNTIL_ELAPSED, nowElapsed + MAX_LOCKOUT_DURATION_MS)
        } else if (current >= 5) {
            editor.putLong(KEY_LOCKOUT_UNTIL_ELAPSED, nowElapsed + 30_000L)
        }
        editor.apply()
        _failedAttemptsFlow.value = current
    }

    private fun resetFailedAttempts() {
        if (!isInitialized) return
        prefs.edit()
            .putInt(KEY_FAILED_ATTEMPTS, 0)
            .putLong(KEY_LOCKOUT_UNTIL_ELAPSED, 0L)
            .apply()
        _failedAttemptsFlow.value = 0
    }

    // ================= Biometric Checking & Authentication =================

    fun checkBiometricStatus(context: Context): BiometricStatus {
        val bm = BiometricManager.from(context)
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK
        return when (bm.canAuthenticate(authenticators)) {
            BiometricManager.BIOMETRIC_SUCCESS -> BiometricStatus.AVAILABLE
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricStatus.NOT_ENROLLED
            else -> BiometricStatus.NOT_SUPPORTED
        }
    }

    fun authenticateWithBiometrics(
        activity: FragmentActivity,
        title: String = "Unlock GFinance",
        subtitle: String = "Confirm your fingerprint or biometric credential",
        negativeButtonText: String = "Use PIN",
        onSuccess: () -> Unit,
        onError: (errorCode: Int, errString: CharSequence) -> Unit = { _, _ -> },
        onFailed: () -> Unit = {}
    ) {
        if (activity.isFinishing || activity.isDestroyed) return
        try {
            val executor = ContextCompat.getMainExecutor(activity)
            val prompt = BiometricPrompt(
                activity,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        super.onAuthenticationSucceeded(result)
                        unlock()
                        onSuccess()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        super.onAuthenticationError(errorCode, errString)
                        onError(errorCode, errString)
                    }

                    override fun onAuthenticationFailed() {
                        super.onAuthenticationFailed()
                        onFailed()
                    }
                }
            )

            val promptInfo = BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setNegativeButtonText(negativeButtonText)
                .setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.BIOMETRIC_WEAK
                )
                .setConfirmationRequired(false)
                .build()

            prompt.authenticate(promptInfo)
        } catch (e: Exception) {
            onError(
                BiometricPrompt.ERROR_UNABLE_TO_PROCESS,
                e.localizedMessage ?: "Biometric prompt unavailable"
            )
        }
    }

    /**
     * Authenticates the user with biometrics OR OS device credential (PIN / pattern / password)
     * for secure "Forgot PIN?" or Keystore recovery flows.
     * Note: Does NOT call `setNegativeButtonText` because Android throws `IllegalArgumentException`
     * when both `DEVICE_CREDENTIAL` and a negative button are specified.
     */
    fun authenticateWithDeviceCredential(
        activity: FragmentActivity,
        title: String = "Verify Device Identity",
        subtitle: String = "Confirm your screen lock or biometric credential to continue",
        onSuccess: () -> Unit,
        onError: (Int, CharSequence) -> Unit = { _, _ -> }
    ) {
        if (activity.isFinishing || activity.isDestroyed) return
        try {
            val authenticators = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            } else {
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            }

            val executor = ContextCompat.getMainExecutor(activity)
            val prompt = BiometricPrompt(
                activity,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        super.onAuthenticationSucceeded(result)
                        onSuccess()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        super.onAuthenticationError(errorCode, errString)
                        onError(errorCode, errString)
                    }
                }
            )

            val promptInfo = BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setAllowedAuthenticators(authenticators)
                .build()

            prompt.authenticate(promptInfo)
        } catch (e: Exception) {
            onError(
                BiometricPrompt.ERROR_UNABLE_TO_PROCESS,
                e.localizedMessage ?: "Device credential verification unavailable"
            )
        }
    }

    // ================= Private Cryptographic Helpers =================

    private fun computePbkdf2Hash(input: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(input.toCharArray(), salt, PBKDF2_ITERATIONS, PBKDF2_KEY_LENGTH_BITS)
        return try {
            val factory = SecretKeyFactory.getInstance(PBKDF2_ALGORITHM)
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun computeLegacySha256Hash(input: String, salt: ByteArray): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(salt)
        return md.digest(input.toByteArray(Charsets.UTF_8))
    }

    private fun bytesToHex(bytes: ByteArray): String {
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            sb.append(String.format("%02x", b))
        }
        return sb.toString()
    }

    private fun hexToBytes(hex: String): ByteArray {
        val len = hex.length
        require(len > 0 && len % 2 == 0) { "Invalid hex string length: $len" }
        val data = ByteArray(len / 2)
        var i = 0
        while (i < len) {
            val hi = Character.digit(hex[i], 16)
            val lo = Character.digit(hex[i + 1], 16)
            require(hi != -1 && lo != -1) { "Invalid hex character at index $i" }
            data[i / 2] = ((hi shl 4) or lo).toByte()
            i += 2
        }
        return data
    }
}
