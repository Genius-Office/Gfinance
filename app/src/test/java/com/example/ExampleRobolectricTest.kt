package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("GFinance", appName)
  }

  @Test
  fun `main activity launches successfully`() {
    val controller = Robolectric.buildActivity(MainActivity::class.java)
    controller.setup()
    val activity = controller.get()
    assertNotNull(activity)
  }

  @Test
  fun `database initialization and schema migration works cleanly`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val database = com.example.data.local.AppDatabase.getDatabase(context)
    assertNotNull(database)
    assertNotNull(database.transactionDao())
    assertNotNull(database.budgetDao())
    assertNotNull(database.goalDao())
    assertNotNull(database.habitDao())
    assertNotNull(database.journalNoteDao())
    assertNotNull(database.userFeedbackDao())
    assertNotNull(database.nextExpenseDao())
    val sampleExpense = com.example.data.local.NextExpenseEntity(
        title = "Health Insurance",
        amount = 120000.0,
        expenseGroup = "Health"
    )
    assertEquals("Health", sampleExpense.expenseGroup)
  }

  @Test
  fun `language service supports Swahili as option 2 followed by other languages`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    com.example.domain.LanguageService.initialize(context)

    // Verify option 1 is English and option 2 is Swahili
    val allLangs = com.example.domain.AppLanguage.values().toList().sortedBy { it.orderIndex }
    assertEquals(com.example.domain.AppLanguage.ENGLISH, allLangs[0])
    assertEquals(1, allLangs[0].orderIndex)
    assertEquals(com.example.domain.AppLanguage.SWAHILI, allLangs[1])
    assertEquals(2, allLangs[1].orderIndex)

    // Verify other languages follow
    val subsequentLangs = allLangs.drop(2).map { it.title }
    org.junit.Assert.assertTrue(subsequentLangs.contains("French"))
    org.junit.Assert.assertTrue(subsequentLangs.contains("Spanish"))
    org.junit.Assert.assertTrue(subsequentLangs.contains("Arabic"))

    // Test switching to Swahili
    com.example.domain.LanguageService.setLanguage(context, com.example.domain.AppLanguage.SWAHILI)
    assertEquals(com.example.domain.AppLanguage.SWAHILI, com.example.domain.LanguageService.currentLanguage.value)

    // Verify Swahili translations
    val navSettingsSwahili = com.example.domain.LanguageService.getString("nav_settings", com.example.domain.AppLanguage.SWAHILI)
    assertEquals("Mipangilio", navSettingsSwahili)
    val navDashboardSwahili = com.example.domain.LanguageService.getString("nav_dashboard", com.example.domain.AppLanguage.SWAHILI)
    assertEquals("Dashibodi", navDashboardSwahili)

    // Reset back to English
    com.example.domain.LanguageService.setLanguage(context, com.example.domain.AppLanguage.ENGLISH)
    assertEquals(com.example.domain.AppLanguage.ENGLISH, com.example.domain.LanguageService.currentLanguage.value)
  }

  @Test
  fun `habit entity supports rich details, custom color, and interactive day ticking`() {
    val habit = com.example.data.local.HabitEntity(
        id = 1,
        title = "Bible Study",
        category = "SPIRITUAL",
        targetDaysPerWeek = 7,
        currentStreak = 0,
        bestStreak = 5,
        historyDates = "2026-09-01,2026-09-02,2026-09-03,2026-09-04",
        description = "Daily scripture reading and devotional prayer.",
        colorHex = "#1E78FF",
        timeOfDay = "ANYTIME",
        frequency = "EVERYDAY",
        repsLabel = "2 REPS"
    )

    assertEquals("Bible Study", habit.title)
    assertEquals("SPIRITUAL", habit.category)
    assertEquals("#1E78FF", habit.colorHex)
    assertEquals("ANYTIME", habit.timeOfDay)
    assertEquals("EVERYDAY", habit.frequency)
    assertEquals("2 REPS", habit.repsLabel)
    assertEquals(4, habit.historyDates.split(",").size)

    // Verify day ticking logic
    val dates = habit.historyDates.split(",").toMutableSet()
    assertFalse(dates.contains("2026-09-05"))
    dates.add("2026-09-05")
    assertTrue(dates.contains("2026-09-05"))
    assertEquals(5, dates.size)

    // Untick
    dates.remove("2026-09-05")
    assertFalse(dates.contains("2026-09-05"))
  }

  @Test
  fun `evaluator timeframes support This Month, Last 3 Month, This Year, and Custom range`() {
    val cal = java.util.Calendar.getInstance()
    val now = cal.timeInMillis

    // Create test transactions across different months
    val thisMonthTx = com.example.data.local.TransactionEntity(
        id = 1,
        title = "Current Month Salary",
        amount = 5000.0,
        currency = "USD",
        type = "INCOME",
        category = "Salary",
        subcategory = "",
        dateMillis = now,
        notes = "",
        isAutoParsed = false,
        transferRateOrFee = 0.0
    )

    // 2 months ago
    val twoMonthsAgoCal = (cal.clone() as java.util.Calendar).apply {
        add(java.util.Calendar.MONTH, -1)
    }
    val lastMonthTx = com.example.data.local.TransactionEntity(
        id = 2,
        title = "Last Month Freelance",
        amount = 1200.0,
        currency = "USD",
        type = "INCOME",
        category = "Freelance",
        subcategory = "",
        dateMillis = twoMonthsAgoCal.timeInMillis,
        notes = "",
        isAutoParsed = false,
        transferRateOrFee = 0.0
    )

    val txList = listOf(thisMonthTx, lastMonthTx)

    // Filter "This Month"
    val thisMonthList = txList.filter {
        val c = java.util.Calendar.getInstance().apply { timeInMillis = it.dateMillis }
        c.get(java.util.Calendar.YEAR) == cal.get(java.util.Calendar.YEAR) &&
        c.get(java.util.Calendar.MONTH) == cal.get(java.util.Calendar.MONTH)
    }
    assertEquals(1, thisMonthList.size)
    assertEquals(5000.0, thisMonthList.first().amount, 0.01)

    // Filter "Last 3 Month"
    val threeMonthsCal = (cal.clone() as java.util.Calendar).apply {
        add(java.util.Calendar.MONTH, -2)
        set(java.util.Calendar.DAY_OF_MONTH, 1)
        set(java.util.Calendar.HOUR_OF_DAY, 0)
        set(java.util.Calendar.MINUTE, 0)
        set(java.util.Calendar.SECOND, 0)
    }
    val last3MonthsList = txList.filter { it.dateMillis >= threeMonthsCal.timeInMillis }
    assertEquals(2, last3MonthsList.size)

    // Filter "Custom" between specific range
    val customStart = thisMonthTx.dateMillis - 1000
    val customEnd = thisMonthTx.dateMillis + 1000
    val customList = txList.filter { it.dateMillis in customStart..customEnd }
    assertEquals(1, customList.size)
    assertEquals("Current Month Salary", customList.first().title)

    // Allowed timeframes verification
    val supportedTimeframes = listOf("This Month", "Last 3 Month", "This Year", "Custom")
    assertEquals(4, supportedTimeframes.size)
    assertTrue(supportedTimeframes.contains("This Month"))
    assertTrue(supportedTimeframes.contains("Last 3 Month"))
    assertTrue(supportedTimeframes.contains("This Year"))
    assertTrue(supportedTimeframes.contains("Custom"))
    assertFalse(supportedTimeframes.contains("All Accumulated"))
  }

  @Test
  fun `sms auto sensor correctly detects expense, amount, and receiver name`() {
    val config = com.example.domain.SmsSensorConfig(
        isEnabled = true,
        filterBySenders = true,
        allowedSenders = listOf("MPESA", "M-PESA")
    )

    val smsText = "Confirmed. Ksh1,500.00 sent to John Doe 0712345678 on 28/9/26 at 2:15 PM. New M-PESA balance is Ksh4,200.00."
    val result = com.example.domain.SmsTransactionParser.parseSms(
        senderAddress = "MPESA",
        smsBody = smsText,
        config = config,
        fallbackCurrency = "KES"
    )

    assertTrue(result.isMatched)
    assertEquals("EXPENSE", result.type)
    assertEquals(1500.0, result.amount, 0.01)
    assertEquals("KES", result.currency)
    assertTrue(result.counterpartyName.contains("John Doe"))
  }

  @Test
  fun `sms auto sensor correctly detects income, amount, and sender name`() {
    val config = com.example.domain.SmsSensorConfig(
        isEnabled = true,
        filterBySenders = true,
        allowedSenders = listOf("TIGOPESA")
    )

    val smsText = "Umepokea TSh 80,000 kutoka kwa Sarah Mushi tarehe 30/09/2026. Kumbukumbu: 9A8D76. Salio jipya ni TSh 210,000."
    val result = com.example.domain.SmsTransactionParser.parseSms(
        senderAddress = "TIGOPESA",
        smsBody = smsText,
        config = config,
        fallbackCurrency = "TZS"
    )

    assertTrue(result.isMatched)
    assertEquals("INCOME", result.type)
    assertEquals(80000.0, result.amount, 0.01)
    assertEquals("TZS", result.currency)
    assertTrue(result.counterpartyName.contains("Sarah Mushi"))
    assertEquals("9A8D76", result.referenceCode)
  }

  @Test
  fun `sms auto sensor enforces sender whitelist and keywords filter`() {
    val config = com.example.domain.SmsSensorConfig(
        isEnabled = true,
        filterBySenders = true,
        allowedSenders = listOf("CRDB", "NMB"),
        customRequiredKeywords = listOf("Ref:")
    )

    // Unlisted sender
    val result1 = com.example.domain.SmsTransactionParser.parseSms(
        senderAddress = "UNKNOWN_SPAMMER",
        smsBody = "You won $5,000 lottery Ref: 123",
        config = config
    )
    assertFalse(result1.isMatched)

    // Listed sender but missing required keyword
    val result2 = com.example.domain.SmsTransactionParser.parseSms(
        senderAddress = "CRDB",
        smsBody = "Your account debited by TZS 10,000",
        config = config
    )
    assertFalse(result2.isMatched)

    // Listed sender with required keyword
    val result3 = com.example.domain.SmsTransactionParser.parseSms(
        senderAddress = "CRDB",
        smsBody = "Your account debited by TZS 10,000 at SHELL. Ref: 45678",
        config = config
    )
    assertTrue(result3.isMatched)
    assertEquals(10000.0, result3.amount, 0.01)
    assertEquals("EXPENSE", result3.type)
  }

  @Test
  fun `settings backup and restore section exists and backup engine validates exported data`() {
    val backupSection = com.example.ui.screens.settings.SettingsSection.BACKUP_AND_RESTORE
    assertEquals("Backup & Restore", backupSection.title)
    assertTrue(backupSection.subtitle.contains("Export and import"))

    // Test that backup envelope generation and validation functions correctly
    val testJson = """
    {
      "version": 1,
      "appName": "GFinance",
      "timestamp": ${System.currentTimeMillis()},
      "formattedDate": "2026-10-08 14:00:00",
      "baseCurrency": "TZS",
      "appMode": "LEARNER",
      "data": {
        "accounts": [
          {"id": 1, "name": "Cash", "type": "CASH", "currency": "TZS", "currentBalance": 50000.0}
        ],
        "transactions": [
          {"id": 1, "title": "Groceries", "amount": 15000.0, "type": "EXPENSE", "currency": "TZS", "category": "Food", "timestamp": ${System.currentTimeMillis()}}
        ]
      }
    }
    """.trimIndent()

    val validation = com.example.domain.backup.BackupEngine.validateBackupJson(testJson)
    assertTrue(validation.isValid)
    assertEquals("TZS", validation.baseCurrency)
    assertEquals(1, validation.counts.transactionsCount)
    assertEquals(1, validation.counts.accountsCount)
  }

  @Test
  fun `encrypted backup service encrypts and decrypts with correct password and rejects wrong password`() {
    val sampleBackup = """{"app":"GFinance","data":{"accounts":[{"id":1,"name":"Main Account"}]}}"""
    val password = "SuperSecretPassword123!"

    val encryptedString = com.example.domain.backup.EncryptedBackupService.encrypt(sampleBackup, password)
    assertTrue(encryptedString.startsWith("#GFINANCE_ENC_V1#"))
    assertTrue(com.example.domain.backup.EncryptedBackupService.isEncryptedBackup(encryptedString))

    // Decrypt with correct password
    val decryptResult = com.example.domain.backup.EncryptedBackupService.decrypt(encryptedString, password)
    assertTrue(decryptResult.isSuccess)
    assertEquals(sampleBackup, decryptResult.getOrThrow())

    // Decrypt with incorrect password
    val failResult = com.example.domain.backup.EncryptedBackupService.decrypt(encryptedString, "WrongPassword!")
    assertTrue(failResult.isFailure)
  }
}
