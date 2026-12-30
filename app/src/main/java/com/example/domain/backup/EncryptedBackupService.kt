package com.example.domain.backup

import android.util.Base64
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Military-grade AES-256-GCM Encrypted Backup Service.
 * Protects financial records with user-defined passwords for secure cloud or offline storage.
 */
object EncryptedBackupService {

    private const val HEADER = "#GFINANCE_ENC_V1#"
    private const val ITERATIONS = 12000
    private const val KEY_LENGTH_BITS = 256
    private const val SALT_LENGTH_BYTES = 16
    private const val IV_LENGTH_BYTES = 12
    private const val TAG_LENGTH_BITS = 128

    fun isEncryptedBackup(content: String): Boolean {
        val trimmed = content.trim()
        return trimmed.startsWith(HEADER)
    }

    /**
     * Encrypts plaintext backup JSON using AES-256-GCM derived from password.
     */
    fun encrypt(plainText: String, password: String): String {
        require(password.isNotBlank()) { "Password cannot be empty" }

        val random = SecureRandom()
        val salt = ByteArray(SALT_LENGTH_BYTES)
        random.nextBytes(salt)

        val iv = ByteArray(IV_LENGTH_BYTES)
        random.nextBytes(iv)

        val keySpec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, KEY_LENGTH_BITS)
        val secretKey = try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            val secretKeyBytes = factory.generateSecret(keySpec).encoded
            SecretKeySpec(secretKeyBytes, "AES")
        } finally {
            keySpec.clearPassword()
        }

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val gcmSpec = GCMParameterSpec(TAG_LENGTH_BITS, iv)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, gcmSpec)

        val cipherText = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))

        // Format: HEADER + Base64(salt) + ":" + Base64(iv) + ":" + Base64(cipherText)
        val saltB64 = Base64.encodeToString(salt, Base64.NO_WRAP)
        val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        val ctB64 = Base64.encodeToString(cipherText, Base64.NO_WRAP)

        return "$HEADER$saltB64:$ivB64:$ctB64"
    }

    /**
     * Decrypts encrypted backup package using provided password.
     * Returns Result with decrypted JSON or descriptive failure.
     */
    fun decrypt(encryptedContent: String, password: String): Result<String> {
        return try {
            val trimmed = encryptedContent.trim()
            if (!trimmed.startsWith(HEADER)) {
                return Result.failure(IllegalArgumentException("File does not have a valid encrypted backup header."))
            }

            val body = trimmed.removePrefix(HEADER)
            val parts = body.split(":")
            if (parts.size != 3) {
                return Result.failure(IllegalArgumentException("Malformed encrypted backup payload."))
            }

            val salt = Base64.decode(parts[0], Base64.NO_WRAP)
            val iv = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipherText = Base64.decode(parts[2], Base64.NO_WRAP)

            val keySpec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, KEY_LENGTH_BITS)
            val secretKey = try {
                val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                val secretKeyBytes = factory.generateSecret(keySpec).encoded
                SecretKeySpec(secretKeyBytes, "AES")
            } finally {
                keySpec.clearPassword()
            }

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val gcmSpec = GCMParameterSpec(TAG_LENGTH_BITS, iv)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, gcmSpec)

            val plainBytes = cipher.doFinal(cipherText)
            Result.success(String(plainBytes, Charsets.UTF_8))
        } catch (e: javax.crypto.AEADBadTagException) {
            Result.failure(IllegalArgumentException("Incorrect backup password. Could not decrypt financial records."))
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("Decryption failed: ${e.localizedMessage}"))
        }
    }
}
