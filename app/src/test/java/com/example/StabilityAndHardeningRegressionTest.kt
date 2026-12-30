package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AccountEntity
import com.example.data.local.AppDatabase
import com.example.data.repository.FinanceRepository
import com.example.domain.AppLanguage
import com.example.domain.DataEntryConfig
import com.example.domain.DataEntryPreferences
import com.example.domain.LanguageService
import com.example.domain.SmsSensorPreferences
import com.example.domain.advisory.AdvisoryChatMessage
import com.example.domain.advisory.AdvisoryConversation
import com.example.domain.advisory.AdvisoryPreferencesStore
import com.example.domain.advisory.AdvisorMemoryItem
import com.example.domain.advisory.ChatRole
import com.example.domain.advisory.EvidenceSummary
import com.example.domain.backup.NetworkClient
import com.example.domain.backup.UnifiedBackupManager
import com.example.domain.reset.ResetDepartment
import com.example.domain.reset.ResetManager
import com.example.domain.reset.ResetSelectionState
import com.example.domain.security.AppLockManager
import com.example.ui.theme.ChartColorPalettes
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StabilityAndHardeningRegressionTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repo: FinanceRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = FinanceRepository(db)
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun singletonBackupManagerAndSharedOkHttpPoolPreventThreadLeaks() {
        val m1 = UnifiedBackupManager.getInstance(context)
        val m2 = UnifiedBackupManager.getInstance(context)
        assertSame("UnifiedBackupManager.getInstance must return process singleton", m1, m2)

        val c1 = NetworkClient.newClient(15, 20, 20)
        val c2 = NetworkClient.newClient(10, 15, 15)
        assertSame("Derived OkHttpClients must share one Dispatcher", c1.dispatcher, c2.dispatcher)
        assertSame("Derived OkHttpClients must share one ConnectionPool", c1.connectionPool, c2.connectionPool)
    }

    @Test
    fun sharedPreferencesCapsPreventMultiMbXmlBloat() {
        val advStore = AdvisoryPreferencesStore(context)
        val hugeIds = (1L..2500L).toList()
        val conv = AdvisoryConversation(
            title = "Heavy Chat",
            messages = listOf(
                AdvisoryChatMessage(
                    role = ChatRole.ASSISTANT,
                    text = "Summary",
                    evidence = EvidenceSummary(
                        periodLabel = "This Year",
                        entryCount = 2500,
                        transactionIds = hugeIds,
                        description = "All entries"
                    )
                )
            )
        )
        advStore.saveConversations(listOf(conv))
        val loadedIds = advStore.loadConversations().first().messages.first().evidence!!.transactionIds
        assertTrue("evidence.transactionIds must be capped at <= 100", loadedIds.size <= 100)

        val manyMemories = (1..80).map { AdvisorMemoryItem(summary = "Pref #$it") }
        advStore.saveSettings(advStore.loadSettings().copy(rememberedPreferences = manyMemories))
        assertTrue("rememberedPreferences must be capped at <= 50", advStore.loadSettings().rememberedPreferences.size <= 50)

        val smsPrefs = SmsSensorPreferences(context)
        for (i in 1..300) {
            smsPrefs.saveMerchantMemory("merchant_$i", "Food & Beverages")
        }
        assertTrue("sms_merchant_memory must be capped at <= 250", smsPrefs.loadConfig().merchantMemory.size <= 250)
    }

    @Test
    fun chartColorPaletteHandlesIntMinValueHashWithoutCrash() {
        // "polygenelubricants".hashCode() == Int.MIN_VALUE on JVM
        assertEquals(Int.MIN_VALUE, "polygenelubricants".hashCode())
        val catColor = ChartColorPalettes.getColorForCategory("polygenelubricants", isIncome = false)
        val subColor = ChartColorPalettes.getColorForSubcategory("polygenelubricants", "polygenelubricants", isIncome = false)
        assertNotNull(catColor)
        assertNotNull(subColor)
    }

    @Test
    fun selfTransferIsRejectedAndDoesNotCreateMoney() = runBlocking {
        val accId = db.accountDao().insertAccount(
            AccountEntity(name = "Checking", initialBalance = 100_000.0, currentBalance = 100_000.0, currency = "TZS")
        )
        val ok = repo.transferBetweenAccounts(
            fromAccountId = accId,
            toAccountId = accId,
            amount = 50_000.0,
            transferFee = 0.0
        )
        assertFalse("Self-transfer must be rejected", ok)
        assertEquals(100_000.0, db.accountDao().getAccountById(accId)!!.currentBalance, 0.01)
    }

    @Test
    fun resetPersonalPreferencesClearsActualDataEntryPrefsFile() = runBlocking {
        DataEntryPreferences.save(context, DataEntryConfig(quickAmounts = listOf(99_999L, 88_888L)))
        assertEquals(listOf(99_999L, 88_888L), DataEntryPreferences.load(context).quickAmounts)

        val rm = ResetManager(context, db, repo)
        val plan = rm.buildResetPlan(ResetSelectionState(selectedDepartments = setOf(ResetDepartment.PERSONAL_PREFERENCES)))
        val report = rm.executeReset(plan)
        assertTrue(report.success)

        // Must revert back to default quickAmounts after clearing data_entry_prefs!
        assertNotEquals(listOf(99_999L, 88_888L), DataEntryPreferences.load(context).quickAmounts)
    }

    @Test
    fun appLockAsyncPinSaveAndVerifyWorksOffMainThread() = runBlocking {
        AppLockManager.init(context)
        assertTrue(AppLockManager.savePinAsync("2580"))
        assertTrue(AppLockManager.verifyPinAsync("2580"))
        assertFalse(AppLockManager.verifyPinAsync("0000"))
        AppLockManager.clearPinAndSecurity()
    }

    @Test
    fun swahiliShortNavLabelsNeverFallBackToEnglish() {
        val homeSw = LanguageService.getShortNavLabel("nav_home", AppLanguage.SWAHILI)
        val recordsSw = LanguageService.getShortNavLabel("nav_records", AppLanguage.SWAHILI)
        val settingsSw = LanguageService.getShortNavLabel("nav_settings", AppLanguage.SWAHILI)
        assertNotEquals("Home", homeSw)
        assertNotEquals("Records", recordsSw)
        assertNotEquals("More", settingsSw)
        assertTrue(homeSw.isNotBlank() && recordsSw.isNotBlank() && settingsSw.isNotBlank())
    }
}
