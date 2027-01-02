package com.example

import com.example.domain.AppLanguage
import com.example.domain.LanguageService
import com.example.domain.SmsSensorConfig
import com.example.domain.SmsTransactionParser
import com.example.domain.importer.CanonicalField
import com.example.domain.importer.FinancialImportParsers
import com.example.domain.reset.ResetDepartment
import com.example.domain.reset.ResetSectionGroup
import com.example.domain.starter.StarterCatalog
import com.example.ui.screens.settings.SettingsSection
import com.example.ui.screens.settings.matchesSettingsSearchQuery
import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import java.util.Calendar
import java.util.TimeZone
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Full build check & acceptance tests for GFinance Kiswahili / English localization (Phases 1–3).
 */
class LocalizationParityTest {

    private fun resolveResFile(relativePath: String): File {
        val candidates = listOf(
            File("src/main/res/$relativePath"),
            File("app/src/main/res/$relativePath")
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Could not locate resource file $relativePath from ${File(".").absolutePath}")
    }

    private fun parseStrings(file: File): Map<String, Pair<Boolean, String>> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("string")
        val map = linkedMapOf<String, Pair<Boolean, String>>()
        for (i in 0 until nodes.length) {
            val el = nodes.item(i) as Element
            val name = el.getAttribute("name")
            val translatable = el.getAttribute("translatable") != "false"
            map[name] = translatable to el.textContent.trim()
        }
        return map
    }

    private fun parsePlurals(file: File): Map<String, Map<String, String>> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("plurals")
        val map = linkedMapOf<String, Map<String, String>>()
        for (i in 0 until nodes.length) {
            val el = nodes.item(i) as Element
            val name = el.getAttribute("name")
            val items = el.getElementsByTagName("item")
            val quantities = linkedMapOf<String, String>()
            for (j in 0 until items.length) {
                val itemEl = items.item(j) as Element
                quantities[itemEl.getAttribute("quantity")] = itemEl.textContent.trim()
            }
            map[name] = quantities
        }
        return map
    }

    private val placeholderRegex = Regex("%\\d+\\$[sd]|%\\d+\\$\\.\\d+f")

    @Test
    fun acceptance6_allEnglishStringsAndPluralsHaveMatchingSwahiliResourcesAndPlaceholders() {
        val enStrings = parseStrings(resolveResFile("values/strings.xml"))
        val swStrings = parseStrings(resolveResFile("values-sw/strings.xml"))

        val missingInSw = mutableListOf<String>()
        val blankInSw = mutableListOf<String>()
        val placeholderMismatch = mutableListOf<String>()

        enStrings.forEach { (key, pair) ->
            val (translatable, enVal) = pair
            if (!translatable) return@forEach
            val swEntry = swStrings[key]
            if (swEntry == null) {
                missingInSw.add(key)
            } else {
                val swVal = swEntry.second
                if (swVal.isBlank()) blankInSw.add(key)
                val enPlaceholders = placeholderRegex.findAll(enVal).map { it.value }.sorted().toList()
                val swPlaceholders = placeholderRegex.findAll(swVal).map { it.value }.sorted().toList()
                if (enPlaceholders != swPlaceholders) {
                    placeholderMismatch.add("$key: EN=$enPlaceholders vs SW=$swPlaceholders")
                }
            }
        }

        val orphanInSw = swStrings.keys.filter { it !in enStrings }

        assertTrue("Missing Swahili keys: $missingInSw", missingInSw.isEmpty())
        assertTrue("Blank Swahili keys: $blankInSw", blankInSw.isEmpty())
        assertTrue("Placeholder mismatches: $placeholderMismatch", placeholderMismatch.isEmpty())
        assertTrue("Orphan Swahili keys not in default strings.xml: $orphanInSw", orphanInSw.isEmpty())

        val enPlurals = parsePlurals(resolveResFile("values/strings.xml"))
        val swPlurals = parsePlurals(resolveResFile("values-sw/strings.xml"))
        enPlurals.forEach { (key, enForms) ->
            val swForms = swPlurals[key]
            assertNotNull("Missing Swahili plural: $key", swForms)
            enForms.keys.forEach { qty ->
                assertFalse("Missing quantity '$qty' in Swahili plural '$key'", swForms!![qty].isNullOrBlank())
            }
        }
    }

    @Test
    fun noTwoLanguageMixedFormatAnywhereInXmlResources() {
        val enStrings = parseStrings(resolveResFile("values/strings.xml"))
        val swStrings = parseStrings(resolveResFile("values-sw/strings.xml"))

        val forbiddenMixedPatterns = listOf(
            Regex("\\(Mfano\\)", RegexOption.IGNORE_CASE),
            Regex("\\bEN:\\s"),
            Regex("\\bSW:\\s"),
            Regex("\\(English\\s*&\\s*Kiswahili\\)", RegexOption.IGNORE_CASE),
            Regex("offerings/sadaka", RegexOption.IGNORE_CASE),
            Regex("\\bcar/gari\\b", RegexOption.IGNORE_CASE),
            Regex("Akiba haiozi", RegexOption.IGNORE_CASE)
        )

        val enViolations = mutableListOf<String>()
        enStrings.forEach { (k, pair) ->
            if (!pair.first) return@forEach
            val v = pair.second
            if (forbiddenMixedPatterns.any { it.containsMatchIn(v) }) {
                enViolations.add("$k=$v")
            }
        }
        assertTrue("English resources must not mix Swahili: $enViolations", enViolations.isEmpty())

        val swForbidden = listOf(
            Regex("\\bEN:\\s"),
            Regex("\\(English", RegexOption.IGNORE_CASE),
            Regex("\\(Swahili\\)", RegexOption.IGNORE_CASE)
        )
        val swViolations = mutableListOf<String>()
        swStrings.forEach { (k, pair) ->
            val v = pair.second
            if (swForbidden.any { it.containsMatchIn(v) }) {
                swViolations.add("$k=$v")
            }
        }
        assertTrue("Swahili resources must not mix English pairs: $swViolations", swViolations.isEmpty())
    }

    @Test
    fun mandatorySwahiliWordListTermsMatchSpecification() {
        val sw = parseStrings(resolveResFile("values-sw/strings.xml")).mapValues { it.value.second }

        assertEquals("Nyumbani", sw["nav_dashboard"])
        assertEquals("Miamala", sw["nav_records"])
        assertEquals("Bajeti", sw["nav_budgets"])
        assertEquals("Malengo", sw["nav_milestones"])
        assertEquals("Mipango", sw["nav_planner"])
        assertEquals("Mshauri", sw["nav_advisory"])
        assertEquals("Mipangilio", sw["nav_settings"])
        assertEquals("Hamisha Pesa", sw["type_transfer"])
        assertEquals("Pesa zako zote", sw["label_total_wealth"])
        assertEquals("Kilichobaki", sw["label_net_cash_flow"])
        assertEquals("Andika vitu vingi", sw["entry_group_recording"])
        assertEquals("Andika haraka", sw["qe_title"])
        assertEquals("Anza upya", sw["setting_reset_title"])
        assertEquals("Hujaandika kitu leo", sw["records_no_entries_today"])
        assertEquals("Hakuna kitu cha kuonyesha hapa", sw["home_empty_title"])
        assertEquals("Andika kiasi", sw["entry_err_enter_amount"])
        assertEquals("Miamala itahamia Nyingine", sw["ac_entries_move_others"])
        assertEquals("FUTA", sw["reset_phrase_selective"])
        assertEquals("FUTA ZOTE", sw["reset_phrase_all"])
    }

    @Test
    fun acceptance3_starterCashAccountUsesPesaMkononiAndPreservesUserRenames() {
        val cashSpec = StarterCatalog.defaultAccounts.first { it.id == StarterCatalog.ID_ACC_CASH }
        assertEquals("Cash in Hand", cashSpec.nameFor(AppLanguage.ENGLISH))
        assertEquals("Pesa Mkononi", cashSpec.nameFor(AppLanguage.SWAHILI))

        assertTrue(cashSpec.isDefaultName("Cash in Hand"))
        assertTrue(cashSpec.isDefaultName("Pesa Mkononi"))
        assertTrue(cashSpec.isDefaultName("Fedha Mkononi"))
        assertTrue(cashSpec.isDefaultName("Pesa Taslimu"))

        assertFalse(cashSpec.isDefaultName("Mkoba Wangu"))
        assertFalse(cashSpec.isDefaultName("Shop Till Cash"))
    }

    @Test
    fun acceptance7_bilingualSettingsSearchAndSwahiliImportHeadingsWork() {
        // Settings search accepts both English and Swahili
        assertTrue(matchesSettingsSearchQuery(SettingsSection.LANGUAGE_SETTINGS, "language"))
        assertTrue(matchesSettingsSearchQuery(SettingsSection.LANGUAGE_SETTINGS, "lugha"))
        assertTrue(matchesSettingsSearchQuery(SettingsSection.BACKUP_AND_RESTORE, "rudisha taarifa"))
        assertTrue(matchesSettingsSearchQuery(SettingsSection.RESET_AND_FRESH_START, "anza upya"))
        assertTrue(matchesSettingsSearchQuery(SettingsSection.SECURITY_AND_APP_LOCK, "funga programu"))
        assertTrue(matchesSettingsSearchQuery(SettingsSection.AUTO_ENTRIES_SMS_SENSOR, "andika kutoka sms"))
        assertTrue(matchesSettingsSearchQuery(SettingsSection.TRANSFER_RATES_GUIDE_AND_AI, "viwango vya makato"))

        // Import column auto-detection accepts Swahili headers & Swahili transaction types
        val swCsv = """
            Tarehe,Aina,Kiasi,Akaunti,Kundi,Kundi dogo,Maelezo,Dokezo,Sarafu,Makato
            2026-12-20,Matumizi,15000,M-Pesa,Chakula,Mboga,Sokoni,Mboga za wiki,TZS,200
            2026-12-21,Mapato,500000,NMB,Mshahara,,Mshahara wa mwezi,Desemba,TZS,0
        """.trimIndent()
        val parsed = FinancialImportParsers.parseDocument(
            context = null,
            fileName = "miamala_sw.csv",
            bytes = swCsv.toByteArray(Charsets.UTF_8)
        )
        val mappedFields = parsed.columnMappings.map { it.mappedField }.toSet()
        assertTrue("Expected DATE column detected", CanonicalField.DATE in mappedFields)
        assertTrue("Expected TYPE column detected", CanonicalField.TYPE in mappedFields)
        assertTrue("Expected AMOUNT column detected", CanonicalField.AMOUNT in mappedFields)
        assertTrue("Expected ACCOUNT column detected", CanonicalField.ACCOUNT in mappedFields)
        assertTrue("Expected CATEGORY column detected", CanonicalField.CATEGORY in mappedFields)
        assertTrue("Expected SUBCATEGORY column detected", CanonicalField.SUBCATEGORY in mappedFields)
        assertTrue("Expected FEE column detected", CanonicalField.FEE in mappedFields)
        assertEquals(2, parsed.drafts.size)
        assertEquals("EXPENSE", parsed.drafts[0].type)
        assertEquals("INCOME", parsed.drafts[1].type)
        assertEquals(15_000.0, parsed.drafts[0].amount, 0.01)
        assertEquals(500_000.0, parsed.drafts[1].amount, 0.01)
    }

    @Test
    fun acceptance7_smsParserReadsBothLanguagesAndResetDepartmentsHaveResources() {
        val swSms = "Imethibitishwa. Umelipa Tsh 10,000 kwa SHOPPERS SUPERMARKET tarehe 17-03-2026. Makato Tsh 200."
        val enSms = "Confirmed. You paid TZS 10,000 to SHOPPERS SUPERMARKET on 17-03-2026. Fee TZS 200."

        val swRes = SmsTransactionParser.parseSms("M-PESA", swSms, SmsSensorConfig())
        val enRes = SmsTransactionParser.parseSms("M-PESA", enSms, SmsSensorConfig())
        assertTrue(swRes.isMatched)
        assertTrue(enRes.isMatched)
        assertEquals("EXPENSE", swRes.type)
        assertEquals("EXPENSE", enRes.type)
        assertEquals(10_000.0, swRes.amount, 0.01)
        assertEquals(10_000.0, enRes.amount, 0.01)

        // All Reset departments & groups carry valid string resources
        ResetSectionGroup.entries.forEach { grp ->
            assertTrue(grp.titleRes != 0)
            assertTrue(grp.subtitleRes != 0)
        }
        ResetDepartment.entries.forEach { dept ->
            assertTrue(dept.titleRes != 0)
        }
    }

    @Test
    fun swahiliDatesUseSwahiliMonthNamesAndOtherLanguagesFallbackCleanly() {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Africa/Dar_es_Salaam")).apply {
            set(2026, Calendar.DECEMBER, 15, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val enMonth = LanguageService.formatLocalizedDate(cal.timeInMillis, "MMMM yyyy", AppLanguage.ENGLISH)
        val swMonth = LanguageService.formatLocalizedDate(cal.timeInMillis, "MMMM yyyy", AppLanguage.SWAHILI)

        assertEquals("December 2026", enMonth)
        assertTrue("Expected Swahili month name in '$swMonth'", swMonth.contains("Desemba", ignoreCase = true))

        assertEquals("Tableau de bord", LanguageService.getString("nav_dashboard", AppLanguage.FRENCH))
        assertEquals("لوحة التحكم", LanguageService.getString("nav_dashboard", AppLanguage.ARABIC))
        assertEquals(AppLanguage.ARABIC, AppLanguage.fromCode("ar-SA"))
        assertEquals(AppLanguage.SWAHILI, AppLanguage.fromCode("sw-TZ"))
    }
}
