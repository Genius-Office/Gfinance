package com.example.domain.backup

import android.util.Base64
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import java.util.Locale
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Authenticated GZIP + AES-256-GCM encryption/decryption engine for GFinance backups.
 *
 * Uses PBKDF2WithHmacSHA256 (120,000 iterations, random 16-byte salt, random 12-byte IV,
 * 128-bit GCM authentication tag). Supports both:
 *  - Zero-knowledge custom recovery passphrase mode
 *  - Account-linked automatic encryption so a user on a brand-new phone can recover
 *    seamlessly immediately after signing in with Google OAuth.
 */
object BackupCrypto {

    const val ENVELOPE_FORMAT = "GFENC_V1"
    const val KDF_ALGORITHM = "PBKDF2WithHmacSHA256"
    const val DEFAULT_ITERATIONS = 120_000
    private const val KEY_LENGTH_BITS = 256
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private const val MAX_DECOMPRESSED_BYTES = 50 * 1024 * 1024 // 50 MB safety cap

    // Domain separation pepper for deterministic account-linked backup recovery
    private const val ACCOUNT_KEY_DOMAIN_PEPPER =
        "GFinance::CloudBackup::V1::8c4f1e92a7b3d605e4f82c19b7a60d3e"

    private val secureRandom = SecureRandom()

    /**
     * Checks whether [content] is a GFENC_V1 encrypted backup envelope JSON.
     */
    fun isEncryptedEnvelope(content: String): Boolean {
        val trimmed = content.trim()
        if (!trimmed.startsWith("{") || !trimmed.contains(ENVELOPE_FORMAT)) return false
        return try {
            val json = JSONObject(trimmed)
            json.optString("format") == ENVELOPE_FORMAT &&
                json.optString("salt").isNotBlank() &&
                json.optString("iv").isNotBlank() &&
                json.optString("ciphertext").isNotBlank()
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Returns true if [encryptedEnvelope] is a GFENC_V1 envelope encrypted with a custom
     * user-provided recovery passphrase.
     */
    fun requiresCustomPassphrase(encryptedEnvelope: String): Boolean {
        if (!isEncryptedEnvelope(encryptedEnvelope)) return false
        return try {
            JSONObject(encryptedEnvelope.trim()).optBoolean("usesCustomPassphrase", false)
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Compresses [plainJson] with GZIP and encrypts it with AES-256-GCM.
     * If [customPassphrase] is non-blank, derives the encryption key from it; otherwise
     * derives a deterministic account-linked secret from normalized [accountEmail] + domain pepper.
     */
    fun encrypt(
        plainJson: String,
        accountEmail: String,
        customPassphrase: String? = null
    ): String {
        val usesCustom = !customPassphrase.isNullOrBlank()
        val keyMaterial = resolveKeyMaterial(accountEmail, customPassphrase)

        val sha256Plaintext = BackupIntegrity.computeSha256(plainJson)
        val compressedBytes = gzipCompress(plainJson.toByteArray(Charsets.UTF_8))

        val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { secureRandom.nextBytes(it) }

        val secretKey = deriveAesKey(keyMaterial, salt, DEFAULT_ITERATIONS)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        val ciphertext = cipher.doFinal(compressedBytes)

        val envelope = JSONObject().apply {
            put("format", ENVELOPE_FORMAT)
            put("kdf", KDF_ALGORITHM)
            put("iterations", DEFAULT_ITERATIONS)
            put("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
            put("ciphertext", Base64.encodeToString(ciphertext, Base64.NO_WRAP))
            put("usesCustomPassphrase", usesCustom)
            put("sha256Plaintext", sha256Plaintext)
        }
        return envelope.toString()
    }

    /**
     * Decrypts a GFENC_V1 [encryptedEnvelope] back to plaintext JSON and verifies its
     * GCM authentication tag and SHA-256 plaintext integrity digest.
     */
    fun decrypt(
        encryptedEnvelope: String,
        accountEmail: String,
        customPassphrase: String? = null
    ): Result<String> {
        return try {
            val json = JSONObject(encryptedEnvelope.trim())
            val format = json.optString("format", "")
            if (format != ENVELOPE_FORMAT) {
                return Result.failure(IllegalArgumentException("Unsupported encrypted backup format: $format"))
            }

            val usesCustom = json.optBoolean("usesCustomPassphrase", false)
            if (usesCustom && customPassphrase.isNullOrBlank()) {
                return Result.failure(
                    IllegalArgumentException("Encrypted backup — enter recovery passphrase")
                )
            }

            val iterations = json.optInt("iterations", DEFAULT_ITERATIONS)
            if (iterations !in 10_000..1_000_000) {
                return Result.failure(IllegalArgumentException("Invalid KDF iteration count: $iterations"))
            }

            val salt = Base64.decode(json.getString("salt"), Base64.NO_WRAP)
            val iv = Base64.decode(json.getString("iv"), Base64.NO_WRAP)
            val ciphertext = Base64.decode(json.getString("ciphertext"), Base64.NO_WRAP)
            val expectedSha256 = json.optString("sha256Plaintext", "")

            val keyMaterial = if (usesCustom) {
                customPassphrase!!.trim()
            } else {
                resolveKeyMaterial(accountEmail, null)
            }

            val secretKey = deriveAesKey(keyMaterial, salt, iterations)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))

            val compressedBytes = try {
                cipher.doFinal(ciphertext)
            } catch (badTag: AEADBadTagException) {
                val msg = if (usesCustom) {
                    "Incorrect recovery passphrase or corrupted backup data."
                } else {
                    "Could not decrypt backup for this Google account. Ensure you signed in with the same account."
                }
                return Result.failure(SecurityException(msg, badTag))
            }

            val plainBytes = gzipDecompress(compressedBytes)
            val plainJson = String(plainBytes, Charsets.UTF_8)

            if (expectedSha256.isNotBlank()) {
                val actualSha256 = BackupIntegrity.computeSha256(plainJson)
                if (!actualSha256.equals(expectedSha256, ignoreCase = true)) {
                    return Result.failure(
                        SecurityException("Backup plaintext integrity check failed after decryption.")
                    )
                }
            }

            Result.success(plainJson)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun resolveKeyMaterial(accountEmail: String, customPassphrase: String?): String {
        if (!customPassphrase.isNullOrBlank()) {
            return customPassphrase.trim()
        }
        val normalizedEmail = accountEmail.trim().lowercase(Locale.ROOT)
        return "$normalizedEmail|$ACCOUNT_KEY_DOMAIN_PEPPER"
    }

    private fun deriveAesKey(password: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, KEY_LENGTH_BITS)
        return try {
            val factory = SecretKeyFactory.getInstance(KDF_ALGORITHM)
            val keyBytes = factory.generateSecret(spec).encoded
            SecretKeySpec(keyBytes, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    private fun gzipCompress(data: ByteArray): ByteArray {
        val bos = ByteArrayOutputStream()
        GZIPOutputStream(bos).use { gzip ->
            gzip.write(data)
        }
        return bos.toByteArray()
    }

    private fun gzipDecompress(compressed: ByteArray): ByteArray {
        val bos = ByteArrayOutputStream()
        GZIPInputStream(ByteArrayInputStream(compressed)).use { gzip ->
            val buffer = ByteArray(8192)
            var total = 0
            var read: Int
            while (gzip.read(buffer).also { read = it } != -1) {
                total += read
                if (total > MAX_DECOMPRESSED_BYTES) {
                    throw IllegalArgumentException(
                        "Decompressed backup exceeds the ${MAX_DECOMPRESSED_BYTES / (1024 * 1024)} MB safety limit."
                    )
                }
                bos.write(buffer, 0, read)
            }
        }
        return bos.toByteArray()
    }
}
