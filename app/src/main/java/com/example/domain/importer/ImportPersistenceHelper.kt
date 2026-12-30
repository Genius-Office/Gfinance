package com.example.domain.importer

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.data.local.AccountEntity
import com.example.data.local.CustomCategoryEntity
import com.example.domain.CategoryRegistry
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Persists reusable Import Mapping Profiles and remembers confirmed Account/Category mappings
 * so repeat imports from the same bank/app become instant 1-tap workflows.
 */
class ImportPreferencesStore(context: Context) {

    private val appContext = context.applicationContext ?: context
    private val prefs = appContext.getSharedPreferences("gfinance_intelligent_import_prefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_PROFILES = "saved_mapping_profiles_v1"
        private const val KEY_ACCOUNT_MEMORY = "remembered_account_mappings_v1"
        private const val KEY_CATEGORY_MEMORY = "remembered_category_mappings_v1"
        private const val MAX_REMEMBERED_MAPPINGS = 250
    }

    fun loadProfiles(): List<ImportMappingProfile> {
        val raw = prefs.getString(KEY_PROFILES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val format = try { ImportFormat.valueOf(o.optString("format", "CSV")) } catch (_: Exception) { ImportFormat.CSV }
                val dateOrder = try { DateOrderPreference.valueOf(o.optString("dateOrder", "AUTO")) } catch (_: Exception) { DateOrderPreference.AUTO }
                val sigArr = o.optJSONArray("headerSignature") ?: JSONArray()
                val headerSig = (0 until sigArr.length()).map { sigArr.optString(it) }
                val mapObj = o.optJSONObject("fieldByColumnIndex") ?: JSONObject()
                val colMap = mutableMapOf<Int, CanonicalField>()
                val keys = mapObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val idx = k.toIntOrNull() ?: continue
                    val field = try { CanonicalField.valueOf(mapObj.getString(k)) } catch (_: Exception) { CanonicalField.IGNORE }
                    colMap[idx] = field
                }
                ImportMappingProfile(
                    id = o.optString("id"),
                    name = o.optString("name", "Saved Profile"),
                    format = format,
                    headerSignature = headerSig,
                    fieldByColumnIndex = colMap,
                    dateOrder = dateOrder,
                    defaultCurrency = o.optString("defaultCurrency", "TZS"),
                    createdAtMillis = o.optLong("createdAtMillis", System.currentTimeMillis())
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveProfile(profile: ImportMappingProfile) {
        val current = loadProfiles().filterNot { it.id == profile.id || it.name.equals(profile.name, ignoreCase = true) }
        val updated = listOf(profile) + current.take(24)
        val arr = JSONArray()
        updated.forEach { p ->
            val obj = JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("format", p.format.name)
                put("dateOrder", p.dateOrder.name)
                put("defaultCurrency", p.defaultCurrency)
                put("createdAtMillis", p.createdAtMillis)
                put("headerSignature", JSONArray(p.headerSignature))
                val m = JSONObject()
                p.fieldByColumnIndex.forEach { (idx, field) -> m.put(idx.toString(), field.name) }
                put("fieldByColumnIndex", m)
            }
            arr.put(obj)
        }
        prefs.edit().putString(KEY_PROFILES, arr.toString()).apply()
    }

    fun deleteProfile(profileId: String) {
        val remaining = loadProfiles().filterNot { it.id == profileId }
        val arr = JSONArray()
        remaining.forEach { p ->
            val obj = JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("format", p.format.name)
                put("dateOrder", p.dateOrder.name)
                put("defaultCurrency", p.defaultCurrency)
                put("createdAtMillis", p.createdAtMillis)
                put("headerSignature", JSONArray(p.headerSignature))
                val m = JSONObject()
                p.fieldByColumnIndex.forEach { (idx, field) -> m.put(idx.toString(), field.name) }
                put("fieldByColumnIndex", m)
            }
            arr.put(obj)
        }
        prefs.edit().putString(KEY_PROFILES, arr.toString()).apply()
    }

    fun loadAccountMemory(): Map<String, Long> {
        val raw = prefs.getString(KEY_ACCOUNT_MEMORY, null) ?: return emptyMap()
        return try {
            val obj = JSONObject(raw)
            val map = mutableMapOf<String, Long>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                map[k] = obj.optLong(k, -1L)
            }
            map.filterValues { it > 0L }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun saveAccountMemory(additions: Map<String, Long>) {
        if (additions.isEmpty()) return
        val merged = LinkedHashMap(loadAccountMemory())
        additions.forEach { (k, v) ->
            if (v > 0L) {
                merged.remove(k)
                merged[k] = v
            }
        }
        val capped = if (merged.size > MAX_REMEMBERED_MAPPINGS) {
            merged.entries.toList().takeLast(MAX_REMEMBERED_MAPPINGS)
        } else {
            merged.entries.toList()
        }
        val obj = JSONObject()
        capped.forEach { (k, v) -> obj.put(k, v) }
        prefs.edit().putString(KEY_ACCOUNT_MEMORY, obj.toString()).apply()
    }

    fun loadCategoryMemory(): Map<String, String> {
        val raw = prefs.getString(KEY_CATEGORY_MEMORY, null) ?: return emptyMap()
        return try {
            val obj = JSONObject(raw)
            val map = linkedMapOf<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = obj.optString(k)
                if (v.isNotBlank()) map[k] = v
            }
            map
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun saveCategoryMemory(additions: Map<String, String>) {
        if (additions.isEmpty()) return
        val merged = LinkedHashMap(loadCategoryMemory())
        additions.forEach { (k, v) ->
            if (v.isNotBlank()) {
                merged.remove(k)
                merged[k] = v
            }
        }
        val capped = if (merged.size > MAX_REMEMBERED_MAPPINGS) {
            merged.entries.toList().takeLast(MAX_REMEMBERED_MAPPINGS)
        } else {
            merged.entries.toList()
        }
        val obj = JSONObject()
        capped.forEach { (k, v) -> obj.put(k, v) }
        prefs.edit().putString(KEY_CATEGORY_MEMORY, obj.toString()).apply()
    }
}

/**
 * Generates an official, clean OpenXML (.xlsx) GFinance Import Template with 4 worksheets:
 * 1. Transactions (styled header row, frozen pane, auto-filter, SAMPLE-marked Expense/Income/Transfer examples)
 * 2. Accounts (user's live accounts reference list)
 * 3. Categories (distinct Expense & Income categories + subcategories reference)
 * 4. Instructions (step-by-step usage guide)
 */
object GFinanceExcelTemplateGenerator {

    fun generateTemplateXlsxBytes(
        accounts: List<AccountEntity>,
        customCategories: List<CustomCategoryEntity>,
        baseCurrency: String = "TZS"
    ): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            fun addEntry(path: String, xml: String) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(xml.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }

            addEntry("[Content_Types].xml", contentTypesXml())
            addEntry("_rels/.rels", rootRelsXml())
            addEntry("xl/workbook.xml", workbookXml())
            addEntry("xl/_rels/workbook.xml.rels", workbookRelsXml())
            addEntry("xl/styles.xml", stylesXml())

            val sampleAcc1 = accounts.firstOrNull()?.name ?: "Cash Daily"
            val sampleAcc2 = accounts.getOrNull(1)?.name ?: "CRDB Main Checking"

            // Sheet 1: Transactions
            val txRows = listOf(
                listOf("Date", "Type", "Amount", "Currency", "Account", "To Account", "Category", "Subcategory", "Title", "Notes", "Fee", "Reference", "Status"),
                listOf("2026-01-15", "EXPENSE", "25000", baseCurrency, sampleAcc1, "", "Food & Beverages", "Groceries", "Supermarket groceries", "Example expense row — replace or keep SAMPLE status", "0", "SAMPLE_EXP_1", "SAMPLE"),
                listOf("2026-01-16", "INCOME", "1500000", baseCurrency, sampleAcc2, "", "Primary Salary", "Base Salary", "Monthly Salary Deposit", "Example income row — excluded automatically during import", "0", "SAMPLE_INC_1", "SAMPLE"),
                listOf("2026-01-17", "TRANSFER", "100000", baseCurrency, sampleAcc2, sampleAcc1, "Transfers & Movements", "Internal Account Transfer", "ATM / Cash Withdrawal", "Example transfer row — moves funds between two accounts", "1500", "SAMPLE_TRF_1", "SAMPLE")
            )
            addEntry(
                "xl/worksheets/sheet1.xml",
                buildSheetXml(rows = txRows, numericColumns = setOf(2, 10), freezeHeader = true, autoFilterLastCol = "M")
            )

            // Sheet 2: Accounts
            val accRows = mutableListOf(
                listOf("Account Name", "Type", "Group", "Currency", "Current Balance")
            )
            if (accounts.isEmpty()) {
                accRows.add(listOf("Cash Daily", "CASH", "Cash", baseCurrency, "0"))
                accRows.add(listOf("CRDB Main Checking", "CHECKING", "Banks", baseCurrency, "0"))
                accRows.add(listOf("M-PESA", "CHECKING", "Mobile Money", baseCurrency, "0"))
            } else {
                accounts.forEach { acc ->
                    accRows.add(listOf(acc.name, acc.type, acc.group, acc.currency, acc.currentBalance.toString()))
                }
            }
            addEntry(
                "xl/worksheets/sheet2.xml",
                buildSheetXml(rows = accRows, numericColumns = setOf(4), freezeHeader = true, autoFilterLastCol = "E")
            )

            // Sheet 3: Categories
            val catRows = mutableListOf(
                listOf("Type", "Category", "Subcategories")
            )
            val expTree = ImportReconciliationEngine.getExistingCategoryTree("EXPENSE", customCategories)
            expTree.forEach { (cat, subs) ->
                catRows.add(listOf("EXPENSE", cat, subs.joinToString(", ")))
            }
            val incTree = ImportReconciliationEngine.getExistingCategoryTree("INCOME", customCategories)
            incTree.forEach { (cat, subs) ->
                catRows.add(listOf("INCOME", cat, subs.joinToString(", ")))
            }
            addEntry(
                "xl/worksheets/sheet3.xml",
                buildSheetXml(rows = catRows, numericColumns = emptySet(), freezeHeader = true, autoFilterLastCol = "C")
            )

            // Sheet 4: Instructions
            val instrRows = listOf(
                listOf("Section", "Guidance"),
                listOf("1. Required Columns", "Date (YYYY-MM-DD or DD/MM/YYYY), Type (EXPENSE, INCOME, or TRANSFER), Amount (positive number), and Account."),
                listOf("2. Transfers", "Set Type = TRANSFER, fill Account (source) and To Account (destination). Add optional Fee if charged."),
                listOf("3. SAMPLE Rows", "Rows with Status = SAMPLE are automatically ignored by GFinance so example entries are never imported. Leave Status blank for real records."),
                listOf("4. Categories & Subcategories", "Use the Categories sheet for reference, or type any new Category / Subcategory — GFinance lets you match, remap, or create them interactively during import."),
                listOf("5. Currencies", "Use ISO codes like TZS, USD, KES, EUR, GBP. TSH is automatically normalized to TZS.")
            )
            addEntry(
                "xl/worksheets/sheet4.xml",
                buildSheetXml(rows = instrRows, numericColumns = emptySet(), freezeHeader = true, autoFilterLastCol = "B")
            )
        }
        return baos.toByteArray()
    }

    fun shareTemplateXlsx(
        context: Context,
        accounts: List<AccountEntity>,
        customCategories: List<CustomCategoryEntity>,
        baseCurrency: String = "TZS"
    ): Boolean {
        return try {
            val bytes = generateTemplateXlsxBytes(accounts, customCategories, baseCurrency)
            val file = File(context.cacheDir, "GFinance_Import_Template.xlsx")
            file.writeBytes(bytes)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "GFinance Official Excel Import Template (.xlsx)")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "Save or Share GFinance Excel Template")
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    private fun buildSheetXml(
        rows: List<List<String>>,
        numericColumns: Set<Int>,
        freezeHeader: Boolean,
        autoFilterLastCol: String
    ): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        if (freezeHeader) {
            sb.append("""<sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>""")
        }
        sb.append("""<sheetData>""")
        rows.forEachIndexed { rIdx, row ->
            val excelRow = rIdx + 1
            sb.append("""<row r="$excelRow">""")
            row.forEachIndexed { cIdx, value ->
                val colRef = colLetter(cIdx) + excelRow
                val styleAttr = if (rIdx == 0) """ s="1"""" else ""
                val isNumeric = rIdx > 0 && cIdx in numericColumns && value.toDoubleOrNull() != null
                if (isNumeric) {
                    sb.append("""<c r="$colRef"$styleAttr><v>${escapeXml(value)}</v></c>""")
                } else {
                    sb.append("""<c r="$colRef" t="inlineStr"$styleAttr><is><t>${escapeXml(value)}</t></is></c>""")
                }
            }
            sb.append("""</row>""")
        }
        sb.append("""</sheetData>""")
        if (rows.isNotEmpty()) {
            sb.append("""<autoFilter ref="A1:${autoFilterLastCol}${rows.size}"/>""")
        }
        sb.append("""</worksheet>""")
        return sb.toString()
    }

    private fun colLetter(index: Int): String {
        var n = index + 1
        val sb = StringBuilder()
        while (n > 0) {
            val rem = (n - 1) % 26
            sb.insert(0, ('A'.code + rem).toChar())
            n = (n - 1) / 26
        }
        return sb.toString()
    }

    private fun escapeXml(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")

    private fun contentTypesXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/worksheets/sheet2.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/worksheets/sheet3.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/worksheets/sheet4.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
</Types>"""

    private fun rootRelsXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""

    private fun workbookXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <workbookPr date1904="false"/>
  <sheets>
    <sheet name="Transactions" sheetId="1" r:id="rId1"/>
    <sheet name="Accounts" sheetId="2" r:id="rId2"/>
    <sheet name="Categories" sheetId="3" r:id="rId3"/>
    <sheet name="Instructions" sheetId="4" r:id="rId4"/>
  </sheets>
</workbook>"""

    private fun workbookRelsXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/>
  <Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet3.xml"/>
  <Relationship Id="rId4" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet4.xml"/>
  <Relationship Id="rId5" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>"""

    private fun stylesXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <fonts count="2">
    <font><sz val="11"/><color rgb="FF1E293B"/><name val="Calibri"/></font>
    <font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
  </fonts>
  <fills count="3">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF0A2540"/><bgColor indexed="64"/></patternFill></fill>
  </fills>
  <borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>
  <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
  <cellXfs count="2">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
    <xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1"/>
  </cellXfs>
</styleSheet>"""
}
