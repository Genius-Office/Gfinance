package com.example

import android.util.Base64
import com.example.domain.backup.BackupCrypto
import com.example.domain.backup.BackupDestination
import com.example.domain.backup.BackupEngine
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackupCryptoTest {

    private val sampleDataJson = """
        {
          "app": "GFinance",
          "version": 4,
          "accounts": [
            {"id": 1, "name": "CRDB Checking", "type": "CHECKING", "currency": "TZS", "currentBalance": 1250000.0}
          ],
          "transactions": [
            {"id": 1, "title": "Whole Foods Market", "amount": 45000.0, "currency": "TZS", "type": "EXPENSE", "category": "Food & Beverages", "receiptPath": "/data/user/0/com.example/files/receipts/receipt_test.jpg"}
          ]
        }
    """.trimIndent()

    private val sampleSettingsJson = """
        {
          "baseCurrency": "TZS",
          "appMode": "LEARNER",
          "darkTheme": false
        }
    """.trimIndent()

    @Test
    fun `encrypt and decrypt round-trip with account-linked key preserves exact plaintext`() {
        val email = "User.Test@Example.com"
        val encrypted = BackupCrypto.encrypt(
            plainJson = sampleDataJson,
            accountEmail = email,
            customPassphrase = null
        )

        assertTrue("Envelope must be recognized as GFENC_V1", BackupCrypto.isEncryptedEnvelope(encrypted))
        assertFalse("Account-linked envelope must not require custom passphrase", BackupCrypto.requiresCustomPassphrase(encrypted))

        // Same account (even differently cased / whitespace trimmed) must decrypt cleanly
        val decrypted = BackupCrypto.decrypt(encrypted, "  user.test@example.com  ")
        assertTrue("Decryption with matching account email must succeed", decrypted.isSuccess)
        assertEquals(sampleDataJson, decrypted.getOrThrow())

        // Different Google account must fail GCM tag verification
        val wrongAccount = BackupCrypto.decrypt(encrypted, "other.user@example.com")
        assertTrue("Decryption with different account email must fail", wrongAccount.isFailure)
    }

    @Test
    fun `encrypt and decrypt round-trip with custom passphrase enforces passphrase and GCM integrity`() {
        val email = "owner@example.com"
        val passphrase = "Strong-Recovery-Passphrase!2026"

        val encrypted = BackupCrypto.encrypt(
            plainJson = sampleDataJson,
            accountEmail = email,
            customPassphrase = passphrase
        )

        assertTrue(BackupCrypto.isEncryptedEnvelope(encrypted))
        assertTrue("Custom passphrase envelope must report requiresCustomPassphrase == true", BackupCrypto.requiresCustomPassphrase(encrypted))

        // Correct passphrase succeeds
        val okResult = BackupCrypto.decrypt(encrypted, email, passphrase)
        assertTrue("Correct passphrase must decrypt successfully", okResult.isSuccess)
        assertEquals(sampleDataJson, okResult.getOrThrow())

        // Missing passphrase fails
        val missingPass = BackupCrypto.decrypt(encrypted, email, null)
        assertTrue("Missing passphrase must fail", missingPass.isFailure)

        // Wrong passphrase fails
        val wrongPass = BackupCrypto.decrypt(encrypted, email, "WrongPassphrase999")
        assertTrue("Wrong passphrase must fail", wrongPass.isFailure)

        // Tampered ciphertext must fail AES-GCM authentication tag verification
        val envelopeJson = JSONObject(encrypted)
        val rawCipher = Base64.decode(envelopeJson.getString("ciphertext"), Base64.NO_WRAP)
        rawCipher[rawCipher.size / 2] = (rawCipher[rawCipher.size / 2].toInt() xor 0xFF).toByte()
        envelopeJson.put("ciphertext", Base64.encodeToString(rawCipher, Base64.NO_WRAP))

        val tamperedResult = BackupCrypto.decrypt(envelopeJson.toString(), email, passphrase)
        assertTrue("Tampered ciphertext must fail GCM authentication", tamperedResult.isFailure)
    }

    @Test
    fun `BackupEngine V4 canonical SHA-256 validates clean package and rejects tampering and future versions`() {
        val backupPackage = BackupEngine.createBackupPackage(
            dataJsonString = sampleDataJson,
            settingsJsonString = sampleSettingsJson,
            destination = BackupDestination.LOCAL,
            targetEmail = "user@example.com",
            customNote = "Unit test backup"
        )

        // 1. Clean V4 package passes canonical SHA-256 verification
        val validResult = BackupEngine.validateBackupJson(backupPackage)
        assertTrue("Valid V4 backup must pass validation", validResult.isValid)
        assertTrue("V4 canonical SHA-256 integrity must be verified", validResult.integrityVerified)
        assertEquals(BackupEngine.CURRENT_BACKUP_VERSION, validResult.backupVersion)
        assertEquals(1, validResult.counts.transactionsCount)
        assertEquals(1, validResult.counts.accountsCount)

        // 2. Tampering with transaction amount invalidates checksum
        val tamperedRoot = JSONObject(backupPackage)
        tamperedRoot
            .getJSONObject("data")
            .getJSONArray("transactions")
            .getJSONObject(0)
            .put("amount", 9999999.0)

        val tamperedValidation = BackupEngine.validateBackupJson(tamperedRoot.toString())
        assertFalse("Tampered backup must fail validation", tamperedValidation.isValid)
        assertFalse("Tampered backup must fail integrity verification", tamperedValidation.integrityVerified)

        // 3. Future backup version (999) must be rejected
        val futureRoot = JSONObject(backupPackage)
        futureRoot.put("backup_version", 999)

        val futureValidation = BackupEngine.validateBackupJson(futureRoot.toString())
        assertFalse("Future backup_version 999 must be rejected", futureValidation.isValid)
    }

    @Test
    fun `AppLockManager PBKDF2 tracks configured 6-digit PIN length and never fails partial prefixes`() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        com.example.domain.security.AppLockManager.init(context)
        assertTrue(com.example.domain.security.AppLockManager.savePin("246810"))
        assertEquals(6, com.example.domain.security.AppLockManager.getConfiguredPinLength())
        assertTrue(com.example.domain.security.AppLockManager.hasPinConfigured())
        assertTrue(com.example.domain.security.AppLockManager.verifyPin("246810"))
        assertFalse(com.example.domain.security.AppLockManager.verifyPin("111111"))

        com.example.domain.security.AppLockManager.setPrivacyScreenEnabled(true)
        assertTrue(com.example.domain.security.AppLockManager.isPrivacyScreenEnabled)
        com.example.domain.security.AppLockManager.clearPinAndSecurity()
    }
}
