package com.example

import com.example.domain.AllocationSegment
import com.example.domain.AllocationStrategyFramework
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleUnitTest {
    @Test
    fun addition_isCorrect() {
        assertEquals(4, 2 + 2)
    }

    @Test
    fun customAllocation_50_25_25_calculation() {
        val framework = AllocationStrategyFramework(
            name = "50/25/25 Balanced Plan",
            description = "Customized from 50/30/20",
            segments = listOf(
                AllocationSegment(name = "Living Needs", percentage = 50.0, description = "Rent, food, bills"),
                AllocationSegment(name = "Lifestyle & Fun", percentage = 25.0, description = "Dining out and recreation"),
                AllocationSegment(name = "Savings & Capital", percentage = 25.0, description = "Investments and emergency fund")
            ),
            isCustom = true
        )

        assertEquals(100.0, framework.totalPercentage, 0.001)
        assertEquals("50/25/25", framework.formulaString)
        assertEquals(3, framework.segments.size)

        val totalIncome = 4000.0
        assertEquals(2000.0, framework.segments[0].calculatedAmount(totalIncome), 0.001)
        assertEquals(1000.0, framework.segments[1].calculatedAmount(totalIncome), 0.001)
        assertEquals(1000.0, framework.segments[2].calculatedAmount(totalIncome), 0.001)
    }

    @Test
    fun customAllocation_fourPillars_50_20_20_10_withDescriptions() {
        val framework = AllocationStrategyFramework(
            name = "50/20/20/10 Four Pillars",
            description = "Expanded 4-segment allocation",
            segments = listOf(
                AllocationSegment(name = "Living Needs", percentage = 50.0, description = "Housing, groceries, commute"),
                AllocationSegment(name = "Discretionary Lifestyle", percentage = 20.0, description = "Personal freedom allowance"),
                AllocationSegment(name = "Compounding Investments", percentage = 20.0, description = "Index funds & liquid cushion"),
                AllocationSegment(name = "Giving & Growth", percentage = 10.0, description = "Charity, courses & books")
            ),
            isCustom = true
        )

        assertEquals(100.0, framework.totalPercentage, 0.001)
        assertEquals("50/20/20/10", framework.formulaString)
        assertEquals(4, framework.segments.size)
        assertEquals("Charity, courses & books", framework.segments[3].description)

        val totalIncome = 5000.0
        assertEquals(2500.0, framework.segments[0].calculatedAmount(totalIncome), 0.001)
        assertEquals(1000.0, framework.segments[1].calculatedAmount(totalIncome), 0.001)
        assertEquals(1000.0, framework.segments[2].calculatedAmount(totalIncome), 0.001)
        assertEquals(500.0, framework.segments[3].calculatedAmount(totalIncome), 0.001)

        // Test JSON serialization & round-trip
        val json = framework.toJson()
        val restored = AllocationStrategyFramework.fromJson(json)
        assertEquals(framework.name, restored.name)
        assertEquals(4, restored.segments.size)
        assertEquals("Charity, courses & books", restored.segments[3].description)
        assertEquals("50/20/20/10", restored.formulaString)
    }

    @Test
    fun encode_and_decode_list_preserves_custom_data() {
        val list = listOf(
            AllocationStrategyFramework(
                name = "My Custom 50/20/20/10",
                description = "User personal plan",
                segments = listOf(
                    AllocationSegment(name = "Needs", percentage = 50.0, description = "Core bills"),
                    AllocationSegment(name = "Wants", percentage = 20.0, description = "Fun"),
                    AllocationSegment(name = "Savings", percentage = 20.0, description = "Assets"),
                    AllocationSegment(name = "Giving", percentage = 10.0, description = "Tithes & philanthropy")
                ),
                isCustom = true
            )
        )

        val encoded = AllocationStrategyFramework.encodeList(list)
        val decoded = AllocationStrategyFramework.decodeList(encoded)

        assertEquals(1, decoded.size)
        assertEquals("My Custom 50/20/20/10", decoded[0].name)
        assertEquals(4, decoded[0].segments.size)
        assertEquals("Tithes & philanthropy", decoded[0].segments[3].description)
    }

    @Test
    fun tshCurrency_approximatesToNearestHundred_noCents() {
        val tsh1 = com.example.domain.CurrencyService.approximateAmount(1022.0, "TSH")
        val tsh2 = com.example.domain.CurrencyService.approximateAmount(1078.0, "TSH")
        val tzs = com.example.domain.CurrencyService.approximateAmount(595300.0, "TZS")

        assertEquals(1000.0, tsh1, 0.001)
        assertEquals(1100.0, tsh2, 0.001)
        assertEquals(595300.0, tzs, 0.001)

        val formatted = com.example.domain.CurrencyService.formatDisplayAmount(1022.0, "TZS", withSuffixSlashEquals = true)
        assertEquals("1,000/=", formatted)
    }

    @Test
    fun accountEntity_hiddenAndExcludedDefaults() {
        val account = com.example.data.local.AccountEntity(
            name = "M-Pawa - Godly Savings",
            type = "SAVINGS",
            group = "Network",
            currency = "TZS",
            initialBalance = 100000.0,
            currentBalance = 100000.0
        )

        assertFalse(account.isHidden)
        assertFalse(account.isExcludedFromWealth)

        val updated = account.copy(isHidden = true, isExcludedFromWealth = true)
        assertTrue(updated.isHidden)
        assertTrue(updated.isExcludedFromWealth)
    }

    @Test
    fun financialKeypad_formatAmountWithThousandsCommas() {
        val test1 = com.example.ui.components.formatAmountWithCommas("1000")
        assertEquals("1,000", test1)

        val test2 = com.example.ui.components.formatAmountWithCommas("250000")
        assertEquals("250,000", test2)

        val test3 = com.example.ui.components.formatAmountWithCommas("1234567.89")
        assertEquals("1,234,567.89", test3)

        val test4 = com.example.ui.components.formatAmountWithCommas("500")
        assertEquals("500", test4)

        val test5 = com.example.ui.components.formatAmountWithCommas("00")
        assertEquals("0", test5)

        val parsed = com.example.ui.components.parseFormattedAmount("1,234,567.50")
        assertEquals(1234567.50, parsed, 0.001)
    }

    @Test
    fun dashboardPreferences_cloudSyncHiddenByDefault() {
        val defaultPrefs = com.example.ui.DashboardPreferences()
        assertFalse("Cloud sync should be hidden by default on app launch", defaultPrefs.showCloudSync)
        assertTrue("Charts should be shown by default", defaultPrefs.showCharts)
        assertTrue("Income evaluator should be shown by default", defaultPrefs.showIncomeEvaluator)

        val updatedPrefs = defaultPrefs.copy(showCloudSync = true)
        assertTrue("User can allow viewing cloud sync on dashboard", updatedPrefs.showCloudSync)

        val hiddenAgain = updatedPrefs.copy(showCloudSync = false)
        assertFalse("User can hide cloud sync on dashboard", hiddenAgain.showCloudSync)
    }

    @Test
    fun visualEvaluator_defaultGroupsAndDescriptions() {
        val groups = com.example.domain.ExpenseGroup.defaultGroups()
        assertEquals(3, groups.size)

        val necessity = groups.find { it.name == "Necessity" }
        assertNotNull(necessity)
        assertTrue(necessity!!.isDefault)
        assertTrue(necessity.description.contains("Critical survival"))

        val essentials = groups.find { it.name == "Essentials" }
        assertNotNull(essentials)
        assertTrue(essentials!!.isDefault)
        assertTrue(essentials.description.contains("operational"))

        val investments = groups.find { it.name == "Investments" }
        assertNotNull(investments)
        assertTrue(investments!!.isDefault)
        assertTrue(investments.description.contains("Wealth acceleration"))
    }

    @Test
    fun visualEvaluator_percentageSpentOnEachExpenseWithinGroup() {
        // Given expenses within "Necessity" group
        val rentAmount = 500000.0
        val groceriesAmount = 300000.0
        val utilitiesAmount = 200000.0
        val groupTotal = rentAmount + groceriesAmount + utilitiesAmount // 1,000,000.0
        val totalExpenses = 2000000.0 // overall spending

        val rentItem = com.example.domain.GroupExpenseItem(
            category = "Rent & Housing",
            amount = rentAmount,
            percentageOfGroup = ((rentAmount / groupTotal) * 100).toFloat(),
            percentageOfTotalExpenses = ((rentAmount / totalExpenses) * 100).toFloat(),
            transactionCount = 1
        )

        val groceriesItem = com.example.domain.GroupExpenseItem(
            category = "Groceries",
            amount = groceriesAmount,
            percentageOfGroup = ((groceriesAmount / groupTotal) * 100).toFloat(),
            percentageOfTotalExpenses = ((groceriesAmount / totalExpenses) * 100).toFloat(),
            transactionCount = 4
        )

        val utilitiesItem = com.example.domain.GroupExpenseItem(
            category = "Electricity & Gas",
            amount = utilitiesAmount,
            percentageOfGroup = ((utilitiesAmount / groupTotal) * 100).toFloat(),
            percentageOfTotalExpenses = ((utilitiesAmount / totalExpenses) * 100).toFloat(),
            transactionCount = 2
        )

        // Verify percentage spent on each expense within the group
        assertEquals(50.0f, rentItem.percentageOfGroup, 0.01f)
        assertEquals(30.0f, groceriesItem.percentageOfGroup, 0.01f)
        assertEquals(20.0f, utilitiesItem.percentageOfGroup, 0.01f)

        // Verify percentage relative to total expenses
        assertEquals(25.0f, rentItem.percentageOfTotalExpenses, 0.01f)
        assertEquals(15.0f, groceriesItem.percentageOfTotalExpenses, 0.01f)
        assertEquals(10.0f, utilitiesItem.percentageOfTotalExpenses, 0.01f)
    }

    @Test
    fun visualEvaluator_customGroupCreationAndEncoding() {
        val initial = com.example.domain.ExpenseGroup.defaultGroups()
        val customGroup = com.example.domain.ExpenseGroup(
            name = "Leisure & Fun",
            colorHex = "#8E24AA",
            isDefault = false,
            description = "Discretionary lifestyle and recreation"
        )
        val combined = initial + customGroup
        assertEquals(4, combined.size)

        val encoded = com.example.domain.ExpenseGroup.encodeGroups(combined)
        val decoded = com.example.domain.ExpenseGroup.decodeGroups(encoded)
        assertEquals(4, decoded.size)
        val found = decoded.find { it.name == "Leisure & Fun" }
        assertNotNull(found)
        assertEquals("#8E24AA", found!!.colorHex)
        assertFalse(found.isDefault)
    }

    @Test
    fun languageSettings_option2SwahiliPrioritizedAndLocalized() {
        val allLangs = com.example.domain.AppLanguage.values()
        assertEquals(9, allLangs.size)

        val english = com.example.domain.AppLanguage.ENGLISH
        assertEquals("en", english.code)
        assertEquals(1, english.orderIndex)

        val swahili = com.example.domain.AppLanguage.SWAHILI
        assertEquals("sw", swahili.code)
        assertEquals("Swahili", swahili.title)
        assertEquals("Kiswahili", swahili.nativeName)
        assertEquals(2, swahili.orderIndex) // Specifically Option 2 as requested!
        assertTrue(swahili.subtitle.contains("Option 2"))

        // Followed by other languages
        val french = com.example.domain.AppLanguage.FRENCH
        assertEquals(3, french.orderIndex)
        val spanish = com.example.domain.AppLanguage.SPANISH
        assertEquals(4, spanish.orderIndex)

        // Test Swahili Localization
        assertEquals("Dashibodi", com.example.domain.LanguageService.getString("nav_dashboard", swahili))
        assertEquals("Kumbukumbu", com.example.domain.LanguageService.getString("nav_records", swahili))
        assertEquals("Bajeti", com.example.domain.LanguageService.getString("nav_budgets", swahili))
        assertEquals("Malengo", com.example.domain.LanguageService.getString("nav_milestones", swahili))
        assertEquals("Shajara", com.example.domain.LanguageService.getString("nav_journal", swahili))
        assertEquals("Ushauri wa AI", com.example.domain.LanguageService.getString("nav_advisory", swahili))
        assertEquals("Mipangilio", com.example.domain.LanguageService.getString("nav_settings", swahili))

        // Test Glossary
        val glossary = com.example.domain.LanguageService.financialGlossary
        assertTrue(glossary.any { it.swahiliTerm == "Mapato" && it.englishTerm.contains("Income") })
        assertTrue(glossary.any { it.swahiliTerm == "Matumizi" && it.englishTerm.contains("Expenses") })
        assertTrue(glossary.any { it.swahiliTerm.contains("Bajeti") })

        // Test SettingsSection has LANGUAGE_SETTINGS
        val langSetting = com.example.ui.screens.settings.SettingsSection.LANGUAGE_SETTINGS
        assertEquals("Language Settings", langSetting.title)
        assertEquals("setting_item_language_settings", langSetting.testTag)
        assertTrue(langSetting.subtitle.contains("Option 2: Swahili"))
    }

    @Test
    fun testEncryptedBackupRoundTrip() {
        val plainText = "{\"app\":\"GFinance\",\"test\":\"data_integrity_check\"}"
        val password = "SuperSecretPassword123"

        val encryptedEnvelope = com.example.domain.backup.EncryptedBackupService.encrypt(plainText, password)
        assertTrue("Envelope must be detected as encrypted", com.example.domain.backup.EncryptedBackupService.isEncryptedBackup(encryptedEnvelope))

        // Decrypt with correct password
        val decryptResult = com.example.domain.backup.EncryptedBackupService.decrypt(encryptedEnvelope, password)
        assertTrue("Decryption with valid password must succeed", decryptResult.isSuccess)
        assertEquals(plainText, decryptResult.getOrThrow())

        // Decrypt with invalid password must fail
        val failedResult = com.example.domain.backup.EncryptedBackupService.decrypt(encryptedEnvelope, "WrongPassword")
        assertTrue("Decryption with invalid password must fail", failedResult.isFailure)
    }

    @Test
    fun testGoogleDriveBackupConfigDefaults() {
        val config = com.example.domain.GoogleDriveBackupConfig()
        assertEquals("GFinance_Backups", config.folderName)
        assertEquals(com.example.domain.BackupFrequency.DAILY, config.frequency)
        assertEquals(24L * 60 * 60 * 1000L, config.frequency.intervalMillis)
    }

    @Test
    fun testBackupIntegrityChecksum() {
        val sampleJson = "{\"test\":123}"
        val checksum1 = com.example.domain.backup.BackupIntegrity.computeSha256(sampleJson)
        val checksum2 = com.example.domain.backup.BackupIntegrity.computeSha256(sampleJson)
        assertFalse(checksum1.isBlank())
        assertEquals(checksum1, checksum2)
    }

    @Test
    fun testSelectiveRestoreOptions() {
        val defaultOptions = com.example.domain.backup.SelectiveRestoreOptions()
        assertTrue(defaultOptions.restoreTransactions)
        assertTrue(defaultOptions.restoreAccounts)
        assertTrue(defaultOptions.restoreBudgets)
        assertTrue(defaultOptions.restoreGoals)
        assertTrue(defaultOptions.restoreSettings)

        val customOptions = defaultOptions.copy(
            restoreTransactions = false,
            restoreSettings = false
        )
        assertFalse(customOptions.restoreTransactions)
        assertTrue(customOptions.restoreAccounts)
        assertFalse(customOptions.restoreSettings)
    }

    @Test
    fun nextExpenseOrganizer_filtersBySingleGroupAndDiscoversCustomGroups() {
        val expenses = listOf(
            com.example.data.local.NextExpenseEntity(
                id = 1,
                title = "School Tuition",
                amount = 450000.0,
                expenseGroup = "Family"
            ),
            com.example.data.local.NextExpenseEntity(
                id = 2,
                title = "Cloud Certification",
                amount = 150000.0,
                expenseGroup = "Career"
            ),
            com.example.data.local.NextExpenseEntity(
                id = 3,
                title = "Birthday Dinner",
                amount = 80000.0,
                expenseGroup = "Social Life"
            ),
            com.example.data.local.NextExpenseEntity(
                id = 4,
                title = "Dental Checkup",
                amount = 65000.0,
                expenseGroup = "Health"
            ),
            com.example.data.local.NextExpenseEntity(
                id = 5,
                title = "Weekend Safari",
                amount = 320000.0,
                expenseGroup = "Travel"
            )
        )

        val groups = com.example.domain.NextExpenseOrganizer.availableFilterGroups(expenses)
        assertTrue(groups.contains(com.example.domain.NextExpenseOrganizer.FILTER_ALL))
        assertTrue(groups.contains("Family"))
        assertTrue(groups.contains("Career"))
        assertTrue(groups.contains("Social Life"))
        assertTrue(groups.contains("Health"))
        assertTrue(groups.contains("Travel"))

        val allFiltered = com.example.domain.NextExpenseOrganizer.filterByGroup(expenses, "ALL")
        assertEquals(5, allFiltered.size)

        val careerOnly = com.example.domain.NextExpenseOrganizer.filterByGroup(expenses, "career")
        assertEquals(1, careerOnly.size)
        assertEquals("Cloud Certification", careerOnly.first().title)

        val travelOnly = com.example.domain.NextExpenseOrganizer.filterByGroup(expenses, "Travel")
        assertEquals(1, travelOnly.size)
        assertEquals("Weekend Safari", travelOnly.first().title)
    }

    @Test
    fun nextExpenseOrganizer_sortsByAmountLetterEntryUpNextAndRelated() {
        val e1 = com.example.data.local.NextExpenseEntity(
            id = 1,
            title = "Zebra Club",
            amount = 200.0,
            category = "Leisure",
            expenseGroup = "Social Life",
            recurrenceType = "MONTHLY",
            nextDueDateMillis = 3000L,
            createdAtMillis = 100L
        )
        val e2 = com.example.data.local.NextExpenseEntity(
            id = 2,
            title = "Alpha Clinic",
            amount = 900.0,
            category = "Health",
            expenseGroup = "Health",
            recurrenceType = "NO_MONTHS",
            nextDueDateMillis = 1000L,
            createdAtMillis = 300L
        )
        val e3 = com.example.data.local.NextExpenseEntity(
            id = 3,
            title = "Middle Course",
            amount = 500.0,
            category = "Education",
            expenseGroup = "Career",
            recurrenceType = "CUSTOMIZABLE",
            nextDueDateMillis = 2000L,
            createdAtMillis = 200L
        )
        val list = listOf(e1, e2, e3)

        // Up Next (Soonest due first)
        assertEquals(
            listOf(2L, 3L, 1L),
            com.example.domain.NextExpenseOrganizer.sortExpenses(list, com.example.ui.NextExpenseSortOption.UP_NEXT).map { it.id }
        )

        // Amount (High to Low & Low to High)
        assertEquals(
            listOf(2L, 3L, 1L),
            com.example.domain.NextExpenseOrganizer.sortExpenses(list, com.example.ui.NextExpenseSortOption.AMOUNT_DESC).map { it.id }
        )
        assertEquals(
            listOf(1L, 3L, 2L),
            com.example.domain.NextExpenseOrganizer.sortExpenses(list, com.example.ui.NextExpenseSortOption.AMOUNT_ASC).map { it.id }
        )

        // Letter (A-Z & Z-A)
        assertEquals(
            listOf(2L, 3L, 1L),
            com.example.domain.NextExpenseOrganizer.sortExpenses(list, com.example.ui.NextExpenseSortOption.LETTER_AZ).map { it.id }
        )
        assertEquals(
            listOf(1L, 3L, 2L),
            com.example.domain.NextExpenseOrganizer.sortExpenses(list, com.example.ui.NextExpenseSortOption.LETTER_ZA).map { it.id }
        )

        // Entry (Newest & Oldest added first)
        assertEquals(
            listOf(2L, 3L, 1L),
            com.example.domain.NextExpenseOrganizer.sortExpenses(list, com.example.ui.NextExpenseSortOption.ENTRY_NEWEST).map { it.id }
        )
        assertEquals(
            listOf(1L, 3L, 2L),
            com.example.domain.NextExpenseOrganizer.sortExpenses(list, com.example.ui.NextExpenseSortOption.ENTRY_OLDEST).map { it.id }
        )

        // Related (Group & Category: Career -> Health -> Social Life)
        assertEquals(
            listOf(3L, 2L, 1L),
            com.example.domain.NextExpenseOrganizer.sortExpenses(list, com.example.ui.NextExpenseSortOption.RELATED_GROUP).map { it.id }
        )
    }
}
