package com.example.domain.security

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.security.SecureRandom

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
    private const val KEY_FAILED_ATTEMPTS = "failed_attempts_count"
    private const val KEY_LOCKOUT_UNTIL = "lockout_until_timestamp"

    private lateinit var prefs: SharedPreferences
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

    private var lastBackgroundTimeMillis: Long = 0L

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

    fun hasPinConfigured(): Boolean {
        if (!isInitialized) return false
        val hash = prefs.getString(KEY_PIN_HASH, null)
        val salt = prefs.getString(KEY_PIN_SALT, null)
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
            // Already locked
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

    fun savePin(pin: String): Boolean {
        if (!isInitialized || pin.length < 4 || pin.length > 6) return false
        return try {
            val salt = ByteArray(32).also { SecureRandom().nextBytes(it) }
            val hash = computeHash(pin, salt)
            prefs.edit()
                .putString(KEY_PIN_SALT, bytesToHex(salt))
                .putString(KEY_PIN_HASH, bytesToHex(hash))
                .apply()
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

        val storedSaltHex = prefs.getString(KEY_PIN_SALT, null) ?: return false
        val storedHashHex = prefs.getString(KEY_PIN_HASH, null) ?: return false

        return try {
            val salt = hexToBytes(storedSaltHex)
            val expectedHash = hexToBytes(storedHashHex)
            val computedHash = computeHash(inputPin, salt)

            val matches = MessageDigest.isEqual(computedHash, expectedHash)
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

    fun clearPinAndSecurity() {
        if (!isInitialized) return
        prefs.edit()
            .remove(KEY_APP_LOCK_ENABLED)
            .remove(KEY_AUTH_METHOD)
            .remove(KEY_PIN_SALT)
            .remove(KEY_PIN_HASH)
            .remove(KEY_FAILED_ATTEMPTS)
            .remove(KEY_LOCKOUT_UNTIL)
            .apply()
        _isAppLockEnabledFlow.value = false
        _isAppLocked.value = false
        _failedAttemptsFlow.value = 0
    }

    // ================= Lockout & Attempt Throttling =================

    fun isLockoutActive(): Boolean {
        if (!isInitialized) return false
        val lockoutUntil = prefs.getLong(KEY_LOCKOUT_UNTIL, 0L)
        return System.currentTimeMillis() < lockoutUntil
    }

    fun getRemainingLockoutSeconds(): Int {
        if (!isInitialized) return 0
        val lockoutUntil = prefs.getLong(KEY_LOCKOUT_UNTIL, 0L)
        val diff = lockoutUntil - System.currentTimeMillis()
        return if (diff > 0) (diff / 1000).toInt() + 1 else 0
    }

    fun getFailedAttempts(): Int {
        return _failedAttemptsFlow.value
    }

    private fun recordFailedAttempt() {
        val current = prefs.getInt(KEY_FAILED_ATTEMPTS, 0) + 1
        val editor = prefs.edit().putInt(KEY_FAILED_ATTEMPTS, current)

        // After 5 attempts -> 30s lockout
        // After 10 attempts -> 60s lockout
        if (current >= 10) {
            val lockoutUntil = System.currentTimeMillis() + 60_000L
            editor.putLong(KEY_LOCKOUT_UNTIL, lockoutUntil)
        } else if (current >= 5) {
            val lockoutUntil = System.currentTimeMillis() + 30_000L
            editor.putLong(KEY_LOCKOUT_UNTIL, lockoutUntil)
        }
        editor.apply()
        _failedAttemptsFlow.value = current
    }

    private fun resetFailedAttempts() {
        if (!isInitialized) return
        prefs.edit()
            .putInt(KEY_FAILED_ATTEMPTS, 0)
            .putLong(KEY_LOCKOUT_UNTIL, 0L)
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
            .setConfirmationRequired(false)
            .build()

        prompt.authenticate(promptInfo)
    }

    // ================= Private Cryptographic Helpers =================

    private fun computeHash(input: String, salt: ByteArray): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(salt)
        return md.digest(input.toByteArray(Charsets.UTF_8))
    }

    private fun bytesToHex(bytes: ByteArray): String {
        val sb = StringBuilder()
        for (b in bytes) {
            sb.append(String.format("%02x", b))
        }
        return sb.toString()
    }

    private fun hexToBytes(hex: String): ByteArray {
        val len = hex.length
        val data = ByteArray(len / 2)
        var i = 0
        while (i < len) {
            data[i / 2] = ((Character.digit(hex[i], 16) shl 4) + Character.digit(hex[i + 1], 16)).toByte()
            i += 2
        }
        return data
    }
}
