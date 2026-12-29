package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AccountEntity
import com.example.data.local.AppDatabase
import com.example.data.local.CustomCategoryEntity
import com.example.data.repository.FinanceRepository
import com.example.domain.importer.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class IntelligentFinancialImportTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repository: FinanceRepository

    private val uploadsDir = File("C:/Users/user/.gemini/antigravity/brain/f71977ee-6a51-4637-b5f2-8ff9c308d146/.user_uploaded")

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("gfinance_intelligent_import_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = FinanceRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun realMmbakFile_parsesReconcilesCommitsAndRollsBackCleanly() = runBlocking {
        val mmbakFile = File(uploadsDir, "media_1798564488495_a2b484b0.mmbak")
        if (!mmbakFile.exists()) return@runBlocking // Skip only if running on external CI without local fixture

        // Seed existing user accounts to test interactive matching & remapping
        val cashAccId = repository.insertAccount(
            AccountEntity(name = "Cash Daily", type = "CASH", group = "Cash", currency = "TZS", initialBalance = 100_000.0, currentBalance = 100_000.0)
        )
        val altAccId = repository.insertAccount(
            AccountEntity(name = "My Main Bank", type = "CHECKING", group = "Banks", currency = "TZS", initialBalance = 500_000.0, currentBalance = 500_000.0)
        )

        val bytes = mmbakFile.readBytes()
        val parsed = FinancialImportParsers.parseDocument(
            context = context,
            fileName = "MMAuto-GF261229-(29-12-2026-150515).mmbak",
            bytes = bytes,
            defaultCurrency = "TZS"
        )

        assertEquals(ImportFormat.MMBAK, parsed.metadata.detectedFormat)
        assertTrue(parsed.isStructuredNative)
        assertEquals("31 accounts expected from ASSETS", 31, parsed.sourceAccounts.size)

        // Exact logical counts: 1229 Income + 10033 Expense + 1853 deduplicated Transfers + 1 Adjustment = 13116
        assertEquals(13_116, parsed.drafts.size)
        assertEquals(1_229, parsed.drafts.count { it.type == "INCOME" })
        assertEquals(10_033, parsed.drafts.count { it.type == "EXPENSE" })
        assertEquals(1_853, parsed.drafts.count { it.type == "TRANSFER" })
        assertEquals(1, parsed.drafts.count { it.type == "ADJUSTMENT" })
        assertTrue("Currencies must normalize TSH -> TZS", parsed.drafts.all { it.currency == "TZS" })

        // Stage 4: Build reconciliation
        val existingAccs = repository.getAllAccountsList()
        var reconciliation = ImportReconciliationEngine.buildReconciliationState(
            document = parsed,
            existingAccounts = existingAccs,
            existingCustomCategories = emptyList(),
            defaultCurrency = "TZS"
        )

        // Verify "Cash Daily" auto-matched to existing Cash Daily account
        val cashItem = reconciliation.accounts.firstOrNull { it.sourceName.equals("Cash Daily", ignoreCase = true) }
        assertNotNull("Cash Daily should appear in reconciliation", cashItem)
        assertEquals(AccountReconciliationAction.USE_EXISTING, cashItem!!.action)
        assertEquals(cashAccId, cashItem.selectedExistingAccountId)

        // User interactively remaps "Nmb Bonus" -> "My Main Bank" and renames "Malengo Acc." -> "Long-Term Goals Vault"
        reconciliation = reconciliation.copy(
            accounts = reconciliation.accounts.map { item ->
                when {
                    item.sourceName.equals("Nmb Bonus", ignoreCase = true) ->
                        item.copy(action = AccountReconciliationAction.USE_EXISTING, selectedExistingAccountId = altAccId)
                    item.sourceName.equals("Malengo Acc.", ignoreCase = true) ->
                        item.copy(action = AccountReconciliationAction.CREATE_NEW, newAccountName = "Long-Term Goals Vault")
                    else -> item
                }
            }
        )

        // Stage 5: Validate & Deduplicate
        val validated = ImportReconciliationEngine.validateAndDetectDuplicates(
            drafts = parsed.drafts,
            reconciliation = reconciliation,
            existingTransactions = emptyList(),
            existingAccounts = existingAccs
        )
        val includedCount = validated.count { it.isIncluded && !it.hasBlockingError }
        assertTrue("Should import >12,500 valid records from real .mmbak (got $includedCount)", includedCount > 12_500)

        // Stage 7: Atomic Commit
        val commitOutput = repository.executeIntelligentImport(
            metadata = parsed.metadata,
            drafts = validated,
            reconciliation = reconciliation,
            defaultCurrency = "TZS"
        )
        assertEquals(includedCount, commitOutput.report.importedCount)
        assertTrue(repository.getAllAccountsList().any { it.name == "Long-Term Goals Vault" })
        assertEquals(1, repository.getAllImportBatchesList().size)

        // Verify safe Rollback restores original pre-import balances and removes all imported transactions!
        val rolledBack = repository.rollbackImportBatch(commitOutput.report.batchUuid)
        assertEquals(includedCount, rolledBack)
        assertEquals(0, repository.getAllTransactionsList().size)
        assertEquals(100_000.0, repository.getAccountById(cashAccId)!!.currentBalance, 0.01)
        assertEquals(500_000.0, repository.getAccountById(altAccId)!!.currentBalance, 0.01)
        assertEquals("ROLLED_BACK", repository.getAllImportBatchesList().first().status)
    }

    @Test
    fun realXlsxFile_disambiguatesDuplicateAccountHeaderAndTransferOutCleanly() = runBlocking {
        val xlsxFile = File(uploadsDir, "media_1798564498012_88bfc2d2.xlsx")
        if (!xlsxFile.exists()) return@runBlocking

        val existingCashId = repository.insertAccount(
            AccountEntity(name = "Cash Daily", type = "CASH", group = "Cash", currency = "TZS", initialBalance = 0.0, currentBalance = 0.0)
        )
        val existingMpesaId = repository.insertAccount(
            AccountEntity(name = "M-PESA", type = "CHECKING", group = "Mobile Money", currency = "TZS", initialBalance = 0.0, currentBalance = 0.0)
        )

        val parsed = FinancialImportParsers.parseDocument(
            context = context,
            fileName = "01-01-2025_31-12-2025.xlsx",
            bytes = xlsxFile.readBytes(),
            defaultCurrency = "TZS"
        )

        assertEquals(ImportFormat.XLSX, parsed.metadata.detectedFormat)
        assertFalse(parsed.isStructuredNative)
        assertEquals(2_383, parsed.drafts.size)

        // Verify Column B mapped to ACCOUNT and duplicate numeric Column L ("Account") mapped to IGNORE!
        val colB = parsed.columnMappings.first { it.columnIndex == 1 }
        val colL = parsed.columnMappings.first { it.columnIndex == 11 }
        assertEquals(CanonicalField.ACCOUNT, colB.mappedField)
        assertEquals(CanonicalField.IGNORE, colL.mappedField)

        // Exact type counts from real Excel file: 1793 Expense, 224 Income, 366 Transfer-Out
        assertEquals(1_793, parsed.drafts.count { it.type == "EXPENSE" })
        assertEquals(224, parsed.drafts.count { it.type == "INCOME" })
        assertEquals(366, parsed.drafts.count { it.type == "TRANSFER" })
        assertTrue("All Transfer-Out rows must resolve a destination account", parsed.drafts.filter { it.type == "TRANSFER" }.all { it.sourceToAccountName.isNotBlank() })
        assertTrue("TSH must normalize to TZS", parsed.drafts.all { it.currency == "TZS" })
        assertEquals("17 zero-amount milestone rows detected", 17, parsed.drafts.count { it.amount == 0.0 })

        // Verify reconciliation does NOT pollute Expense categories with transfer destination account names!
        val existingAccs = repository.getAllAccountsList()
        val recon = ImportReconciliationEngine.buildReconciliationState(
            document = parsed,
            existingAccounts = existingAccs,
            existingCustomCategories = emptyList(),
            defaultCurrency = "TZS"
        )
        assertTrue("Cash Daily should auto-match existing", recon.accounts.first { it.sourceName == "Cash Daily" }.selectedExistingAccountId == existingCashId)
        assertTrue("M-PESA should auto-match existing", recon.accounts.first { it.sourceName == "M-PESA" }.selectedExistingAccountId == existingMpesaId)
        assertFalse("Expense categories must NOT contain 'M-PESA'", recon.expenseCategories.any { it.sourceName.equals("M-PESA", ignoreCase = true) })
        assertFalse("Expense categories must NOT contain 'Cash Daily'", recon.expenseCategories.any { it.sourceName.equals("Cash Daily", ignoreCase = true) })

        // Validate & Commit
        val validated = ImportReconciliationEngine.validateAndDetectDuplicates(parsed.drafts, recon, emptyList(), existingAccs)
        val validCount = validated.count { it.isIncluded && !it.hasBlockingError }
        assertEquals("2383 - 17 zero-amount rows = 2366 valid active rows", 2_366, validCount)

        val output = repository.executeIntelligentImport(parsed.metadata, validated, recon, "TZS")
        assertEquals(2_366, output.report.importedCount)
        assertEquals(366, output.report.transfersCount)
    }

    @Test
    fun realJsonBackupFile_resolvesAccountIdsAndDetectsDuplicatesOnReimport() = runBlocking {
        val jsonFile = File(uploadsDir, "media_1798564478751_77377e1d.json")
        if (!jsonFile.exists()) return@runBlocking

        val parsed = FinancialImportParsers.parseDocument(
            context = context,
            fileName = "GFinance_Backup_20261229_201003.json",
            bytes = jsonFile.readBytes(),
            defaultCurrency = "TZS"
        )

        assertEquals(ImportFormat.JSON, parsed.metadata.detectedFormat)
        assertEquals(21, parsed.sourceAccounts.size)
        assertEquals(484, parsed.drafts.size)
        assertTrue("All transactions must resolve account names from data.accounts[]", parsed.drafts.all { it.sourceAccountName.isNotBlank() })

        val recon1 = ImportReconciliationEngine.buildReconciliationState(parsed, emptyList(), emptyList(), defaultCurrency = "TZS")
        val validated1 = ImportReconciliationEngine.validateAndDetectDuplicates(parsed.drafts, recon1, emptyList(), emptyList())
        val firstImport = repository.executeIntelligentImport(parsed.metadata, validated1, recon1, "TZS")
        assertTrue(firstImport.report.importedCount >= 480)

        // Second import of exact same JSON file: SHA-256 fingerprint match + duplicate detection!
        val prevBatch = repository.findCompletedImportBatchBySha256(parsed.metadata.sha256)
        assertNotNull("Repeated file fingerprint must be detected", prevBatch)

        val existingAccs = repository.getAllAccountsList()
        val existingTxs = repository.getAllTransactionsList()
        val recon2 = ImportReconciliationEngine.buildReconciliationState(parsed, existingAccs, emptyList(), defaultCurrency = "TZS")
        val validated2 = ImportReconciliationEngine.validateAndDetectDuplicates(parsed.drafts, recon2, existingTxs, existingAccs)
        val confirmedDups = validated2.count { it.duplicateStatus == DuplicateStatus.CONFIRMED_DUPLICATE }
        assertEquals("All previously imported rows must be flagged as CONFIRMED_DUPLICATE", firstImport.report.importedCount, confirmedDups)
        assertEquals("Confirmed duplicates must be excluded by default", 0, validated2.count { it.isIncluded })
    }

    @Test
    fun officialExcelTemplate_roundTripsAndExcludesSampleRowsAutomatically() {
        val sampleAccounts = listOf(
            AccountEntity(id = 1, name = "CRDB Main", type = "CHECKING", group = "Banks", currency = "TZS", currentBalance = 250_000.0),
            AccountEntity(id = 2, name = "Cash Wallet", type = "CASH", group = "Cash", currency = "TZS", currentBalance = 50_000.0)
        )
        val sampleCats = listOf(
            CustomCategoryEntity(id = 1, name = "Church & Giving", type = "EXPENSE", subcategoriesCsv = "Tithe, Offering")
        )

        val xlsxBytes = GFinanceExcelTemplateGenerator.generateTemplateXlsxBytes(sampleAccounts, sampleCats, "TZS")
        val parsed = FinancialImportParsers.parseDocument(
            context = context,
            fileName = "GFinance_Import_Template.xlsx",
            bytes = xlsxBytes,
            defaultCurrency = "TZS"
        )

        assertEquals(ImportFormat.XLSX, parsed.metadata.detectedFormat)
        assertEquals("Template must contain 4 worksheets", 4, parsed.sheets.size)
        assertEquals("Transactions", parsed.sheets.first { it.id == parsed.selectedSheetId }.name)
        assertEquals("Template has 3 SAMPLE rows", 3, parsed.drafts.size)
        assertTrue("All 3 template rows must be flagged isSampleRow=true", parsed.drafts.all { it.isSampleRow })
        assertTrue("All 3 SAMPLE rows must default to isIncluded=false", parsed.drafts.none { it.isIncluded })
    }

    @Test
    fun csvAmbiguousDates_strictExpenseIncomeIsolation_andProfilePersistence() {
        val csv = """
            Date;Account;Type;Category;Subcategory;Amount;Currency;Title
            04/05/2026;Cash;Expense;Bonus;Team Lunch;15000,50;TSH;Lunch with team
            06/07/2026;CRDB;Income;Bonus;Year-End;500000;TZS;Annual Bonus
        """.trimIndent()

        val parsed = FinancialImportParsers.parseDocument(
            context = context,
            fileName = "mixed_eu.csv",
            bytes = csv.toByteArray(Charsets.UTF_8),
            defaultCurrency = "TZS"
        )

        assertEquals(ImportFormat.CSV, parsed.metadata.detectedFormat)
        assertTrue("04/05/2026 & 06/07/2026 must flag date ambiguity", parsed.dateAmbiguityDetected)
        assertEquals(15_000.50, parsed.drafts[0].amount, 0.001)
        assertEquals("TZS", parsed.drafts[0].currency)

        // Strict Expense vs Income category isolation: same name "Bonus" stays in separate trees!
        val recon = ImportReconciliationEngine.buildReconciliationState(parsed, emptyList(), emptyList())
        assertEquals(1, recon.expenseCategories.size)
        assertEquals("EXPENSE", recon.expenseCategories.first().categoryType)
        assertEquals(1, recon.incomeCategories.size)
        assertEquals("INCOME", recon.incomeCategories.first().categoryType)

        // Mapping profile persistence round-trip
        val store = ImportPreferencesStore(context)
        val profile = ImportMappingProfile(
            name = "My Bank EU CSV",
            format = ImportFormat.CSV,
            headerSignature = listOf("Date", "Account", "Type", "Category", "Subcategory", "Amount", "Currency", "Title"),
            fieldByColumnIndex = parsed.columnMappings.associate { it.columnIndex to it.mappedField },
            dateOrder = DateOrderPreference.DMY,
            defaultCurrency = "TZS"
        )
        store.saveProfile(profile)
        val loaded = store.loadProfiles()
        assertEquals(1, loaded.size)
        assertEquals("My Bank EU CSV", loaded.first().name)
        assertEquals(DateOrderPreference.DMY, loaded.first().dateOrder)
    }
}
