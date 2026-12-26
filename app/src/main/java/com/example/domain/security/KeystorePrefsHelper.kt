package com.example.domain.security

import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts and decrypts sensitive preference strings using an AndroidKeyStore-backed
 * AES-256-GCM master key, with a graceful Base64 fallback for environments without
 * hardware/software KeyStore support (e.g. Robolectric JVM tests).
 */
object KeystorePrefsHelper {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "gfinance_security_master_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_LENGTH_BITS = 128
    private const val GCM_IV_LENGTH_BYTES = 12

    private const val PREFIX_ENCRYPTED = "enc_v1:"
    private const val PREFIX_FALLBACK = "plain_v1:"

    private fun getOrCreateSecretKey(): SecretKey? {
        return try {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) return existing

            val keyGenerator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES,
                ANDROID_KEYSTORE
            )
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()

            keyGenerator.init(spec)
            keyGenerator.generateKey()
        } catch (_: Throwable) {
            null
        }
    }

    fun encrypt(plainText: String): String {
        val secretKey = getOrCreateSecretKey()
        if (secretKey != null) {
            try {
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.ENCRYPT_MODE, secretKey)
                val iv = cipher.iv
                val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
                val combined = ByteArray(iv.size + cipherBytes.size)
                System.arraycopy(iv, 0, combined, 0, iv.size)
                System.arraycopy(cipherBytes, 0, combined, iv.size, cipherBytes.size)
                return PREFIX_ENCRYPTED + Base64.encodeToString(combined, Base64.NO_WRAP)
            } catch (_: Throwable) {
                // Fall through to graceful fallback below
            }
        }
        return PREFIX_FALLBACK + Base64.encodeToString(
            plainText.toByteArray(Charsets.UTF_8),
            Base64.NO_WRAP
        )
    }

    fun decrypt(storedValue: String?): String? {
        if (storedValue.isNullOrBlank()) return null

        return when {
            storedValue.startsWith(PREFIX_ENCRYPTED) -> {
                try {
                    val secretKey = getOrCreateSecretKey() ?: return null
                    val payload = Base64.decode(
                        storedValue.removePrefix(PREFIX_ENCRYPTED),
                        Base64.NO_WRAP
                    )
                    if (payload.size <= GCM_IV_LENGTH_BYTES) return null

                    val iv = payload.copyOfRange(0, GCM_IV_LENGTH_BYTES)
                    val cipherBytes = payload.copyOfRange(GCM_IV_LENGTH_BYTES, payload.size)
                    val cipher = Cipher.getInstance(TRANSFORMATION)
                    cipher.init(
                        Cipher.DECRYPT_MODE,
                        secretKey,
                        GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
                    )
                    String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
                } catch (_: Throwable) {
                    null
                }
            }

            storedValue.startsWith(PREFIX_FALLBACK) -> {
                try {
                    val decoded = Base64.decode(
                        storedValue.removePrefix(PREFIX_FALLBACK),
                        Base64.NO_WRAP
                    )
                    String(decoded, Charsets.UTF_8)
                } catch (_: Throwable) {
                    null
                }
            }

            else -> {
                // Legacy plaintext value stored before Keystore encryption was enabled
                storedValue
            }
        }
    }

    fun putEncryptedString(prefs: SharedPreferences, key: String, value: String) {
        prefs.edit().putString(key, encrypt(value)).apply()
    }

    fun getEncryptedString(prefs: SharedPreferences, key: String): String? {
        val raw = prefs.getString(key, null) ?: return null
        return decrypt(raw)
    }
}
