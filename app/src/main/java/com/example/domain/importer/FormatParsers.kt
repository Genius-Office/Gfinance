package com.example.domain.importer

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Xml
import com.example.domain.backup.BackupCrypto
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import kotlin.math.abs

/**
 * Format detector and specialized parsers for:
 * 1. Money Manager SQLite backups (.mmbak — raw SQLite or ZIP-wrapped SQLite)
 * 2. OpenXML Excel workbooks (.xlsx), XML Spreadsheet 2003 (.xls), and CSV/TSV files
 * 3. GFinance JSON backups (V1..V4, encrypted .gfenc) and generic JSON transaction exports
 */
object FinancialImportParsers {

    const val MAX_IMPORT_BYTES = 50 * 1024 * 1024 // 50 MB safety cap
    private const val MAX_DECOMPRESSED_BYTES = 50L * 1024L * 1024L // 50 MB XLSX XML decompression cap
    private const val MAX_SQLITE_UNZIP_BYTES = 100L * 1024L * 1024L // 100 MB SQLite unzip cap
    private const val MAX_XLSX_COLUMNS = 256

    private class BoundedInputStream(
        delegate: InputStream,
        private val maxTotalBytes: Long,
        private val sharedCounter: LongArray
    ) : FilterInputStream(delegate) {
        override fun read(): Int {
            val b = super.read()
            if (b != -1) {
                sharedCounter[0] += 1L
                checkLimit()
            }
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val n = super.read(b, off, len)
            if (n > 0) {
                sharedCounter[0] += n.toLong()
                checkLimit()
            }
            return n
        }

        private fun checkLimit() {
            if (sharedCounter[0] > maxTotalBytes) {
                throw IllegalArgumentException(
                    "Decompressed archive exceeds the ${maxTotalBytes / (1024L * 1024L)} MB safety limit."
                )
            }
        }
    }

    fun detectFormat(fileName: String, bytes: ByteArray, context: Context? = null): ImportFormat {
        val lower = fileName.lowercase(Locale.ROOT)
        if (bytes.size >= 15) {
            val asciiHead = String(bytes, 0, 15, Charsets.US_ASCII)
            if (asciiHead == "SQLite format 3") return ImportFormat.MMBAK
        }
        val isZip = bytes.size >= 4 &&
            bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() &&
            (bytes[2] == 0x03.toByte() || bytes[2] == 0x05.toByte() || bytes[2] == 0x07.toByte())

        if (isZip) {
            // Inspect ZIP entry names via ZipFile (safe for SXSSF streaming XLSX exports!)
            val cacheDir = context?.cacheDir ?: File(System.getProperty("java.io.tmpdir") ?: ".")
            val tmp = File(cacheDir, "gfinance_detect_${System.nanoTime()}.zip")
            try {
                FileOutputStream(tmp).use { it.write(bytes) }
                ZipFile(tmp).use { zf ->
                    val en = zf.entries()
                    while (en.hasMoreElements()) {
                        val n = en.nextElement().name.lowercase(Locale.ROOT)
                        if (n.startsWith("xl/") || n == "[content_types].xml") {
                            return ImportFormat.XLSX
                        }
                        if (n.endsWith(".db") || n.endsWith(".sqlite") || n.endsWith(".mmbak")) {
                            return ImportFormat.MMBAK
                        }
                    }
                }
            } catch (_: Exception) {
            } finally {
                try { tmp.delete() } catch (_: Exception) {}
            }
            if (lower.endsWith(".xlsx")) return ImportFormat.XLSX
            if (lower.endsWith(".mmbak")) return ImportFormat.MMBAK
        }

        val textHead = String(bytes, 0, minOf(bytes.size, 512), Charsets.UTF_8)
            .trimStart('\uFEFF', ' ', '\t', '\r', '\n')

        if (textHead.startsWith("{") || textHead.startsWith("[") || lower.endsWith(".json") || lower.endsWith(".gfenc")) {
            return ImportFormat.JSON
        }
        if (textHead.startsWith("<?xml") || textHead.contains("<Workbook", ignoreCase = true)) {
            return ImportFormat.XLS_XML
        }
        if (lower.endsWith(".mmbak") || lower.endsWith(".sqlite") || lower.endsWith(".db")) {
            return ImportFormat.MMBAK
        }
        if (lower.endsWith(".xlsx")) return ImportFormat.XLSX
        if (lower.endsWith(".xls")) return ImportFormat.XLS_XML
        if (lower.endsWith(".csv") || lower.endsWith(".tsv") || lower.endsWith(".txt")) {
            return ImportFormat.CSV
        }
        // Fallback: if printable text with commas/tabs/semicolons -> CSV
        if (textHead.contains(",") || textHead.contains(";") || textHead.contains("\t")) {
            return ImportFormat.CSV
        }
        return ImportFormat.UNKNOWN
    }

    /**
     * Entry point: analyses raw file bytes and builds a ParsedImportDocument ready for
     * Stage 2 (Analyse) and Stage 3 (Map Fields) or direct Stage 4 (Reconcile).
     */
    fun parseDocument(
        context: Context?,
        fileName: String,
        bytes: ByteArray,
        defaultCurrency: String = "TZS",
        passphrase: String? = null,
        accountEmail: String = "",
        previouslyImportedBatch: com.example.data.local.ImportBatchEntity? = null
    ): ParsedImportDocument {
        val sha256 = ImportNormalizer.computeSha256(bytes)
        val format = detectFormat(fileName, bytes, context)
        val metadata = ImportFileMetadata(
            fileName = fileName,
            fileSizeBytes = bytes.size.toLong(),
            sha256 = sha256,
            detectedFormat = format,
            previouslyImportedBatch = previouslyImportedBatch
        )

        return when (format) {
            ImportFormat.MMBAK -> parseMmbak(context, metadata, bytes, defaultCurrency)
            ImportFormat.XLSX -> parseXlsx(context, metadata, bytes, defaultCurrency)
            ImportFormat.XLS_XML -> parseXmlSpreadsheet(metadata, bytes, defaultCurrency)
            ImportFormat.CSV -> parseCsv(metadata, bytes, defaultCurrency)
            ImportFormat.JSON -> parseJson(metadata, bytes, defaultCurrency, passphrase, accountEmail)
            ImportFormat.UNKNOWN -> ParsedImportDocument(
                metadata = metadata,
                sheets = emptyList(),
                selectedSheetId = "",
                isStructuredNative = false,
                parserWarnings = listOf("Unsupported file format for '$fileName'. Supported: .mmbak, .xlsx, .xls, .csv, .json.")
            )
        }
    }

    // =========================================================================
    // 1. MMBAK (MONEY MANAGER SQLITE) PARSER
    // =========================================================================

    private fun parseMmbak(
        context: Context?,
        metadata: ImportFileMetadata,
        bytes: ByteArray,
        defaultCurrency: String
    ): ParsedImportDocument {
        val cacheDir = context?.cacheDir ?: File(System.getProperty("java.io.tmpdir") ?: ".")
        val tempFile = File(cacheDir, "gfinance_mmbak_${System.nanoTime()}.db")
        var extractedFile: File? = null

        try {
            FileOutputStream(tempFile).use { it.write(bytes) }
            val dbFile = unwrapSqliteFromZipIfNeeded(tempFile, cacheDir)?.also { extractedFile = it } ?: tempFile

            val db = SQLiteDatabase.openDatabase(
                dbFile.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS
            )

            try {
                val tables = queryAllTableNames(db)
                val hasMoneyManagerSchema = tables.any { it.equals("INOUTCOME", ignoreCase = true) }

                return if (hasMoneyManagerSchema) {
                    extractMoneyManagerSchema(db, metadata, defaultCurrency)
                } else {
                    extractGenericSqliteSchema(db, tables, metadata, defaultCurrency)
                }
            } finally {
                db.close()
            }
        } catch (e: Exception) {
            return ParsedImportDocument(
                metadata = metadata,
                sheets = emptyList(),
                selectedSheetId = "",
                isStructuredNative = true,
                parserWarnings = listOf("Failed to read .mmbak SQLite database: ${e.localizedMessage ?: e.javaClass.simpleName}")
            )
        } finally {
            try { tempFile.delete() } catch (_: Exception) {}
            try { extractedFile?.delete() } catch (_: Exception) {}
        }
    }

    private fun unwrapSqliteFromZipIfNeeded(file: File, cacheDir: File): File? {
        val header = ByteArray(16)
        file.inputStream().use { it.read(header) }
        if (String(header, 0, 15, Charsets.US_ASCII) == "SQLite format 3") return null
        if (header[0] != 0x50.toByte() || header[1] != 0x4B.toByte()) return null

        ZipFile(file).use { zf ->
            val en = zf.entries()
            while (en.hasMoreElements()) {
                val entry = en.nextElement()
                val n = entry.name.lowercase(Locale.ROOT)
                if (!entry.isDirectory && (n.endsWith(".db") || n.endsWith(".sqlite") || n.endsWith(".mmbak") || n.contains("money"))) {
                    val out = File(cacheDir, "gfinance_mmbak_unzipped_${System.nanoTime()}.db")
                    var succeeded = false
                    try {
                        zf.getInputStream(entry).use { input ->
                            FileOutputStream(out).use { fos ->
                                val buf = ByteArray(16 * 1024)
                                var total = 0L
                                var read: Int
                                while (input.read(buf).also { read = it } != -1) {
                                    total += read
                                    if (total > MAX_SQLITE_UNZIP_BYTES) {
                                        throw IllegalArgumentException(
                                            "Uncompressed SQLite backup exceeds the ${MAX_SQLITE_UNZIP_BYTES / (1024L * 1024L)} MB safety limit."
                                        )
                                    }
                                    fos.write(buf, 0, read)
                                }
                            }
                        }
                        succeeded = true
                        return out
                    } finally {
                        if (!succeeded) {
                            try { out.delete() } catch (_: Exception) {}
                        }
                    }
                }
            }
        }
        return null
    }

    private fun queryAllTableNames(db: SQLiteDatabase): List<String> {
        val out = mutableListOf<String>()
        db.rawQuery(
            "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' AND name NOT LIKE 'android_%'",
            null
        ).use { c ->
            while (c.moveToNext()) out.add(c.getString(0))
        }
        return out
    }

    private fun getColumns(db: SQLiteDatabase, table: String): Set<String> {
        val set = mutableSetOf<String>()
        try {
            db.rawQuery("PRAGMA table_info(`$table`)", null).use { c ->
                val idx = c.getColumnIndex("name")
                while (c.moveToNext()) {
                    if (idx >= 0) set.add(c.getString(idx).lowercase(Locale.ROOT))
                }
            }
        } catch (_: Exception) {}
        return set
    }

    private fun extractMoneyManagerSchema(
        db: SQLiteDatabase,
        metadata: ImportFileMetadata,
        defaultCurrency: String
    ): ParsedImportDocument {
        val warnings = mutableListOf<String>()

        // 1. Currencies (uid -> normalized ISO)
        val currencyUidToIso = mutableMapOf<String, String>()
        var mainCurrency = defaultCurrency
        if (tableExists(db, "CURRENCY")) {
            db.rawQuery("SELECT uid, ISO, MAIN_ISO, IS_MAIN_CURRENCY FROM CURRENCY", null).use { c ->
                while (c.moveToNext()) {
                    val uid = c.optStr(0)
                    val iso = ImportNormalizer.normalizeCurrency(c.optStr(1).ifBlank { c.optStr(2) }, defaultCurrency)
                    if (uid.isNotBlank()) currencyUidToIso[uid] = iso
                    if (c.optInt(3) == 1) mainCurrency = iso
                }
            }
        }

        // 2. Account Groups (uid -> ACC_GROUP_NAME)
        val groupUidToName = mutableMapOf<String, String>()
        if (tableExists(db, "ASSETGROUP")) {
            db.rawQuery("SELECT uid, ACC_GROUP_NAME FROM ASSETGROUP", null).use { c ->
                while (c.moveToNext()) {
                    val uid = c.optStr(0)
                    val name = ImportNormalizer.cleanDisplayName(c.optStr(1))
                    if (uid.isNotBlank() && name.isNotBlank()) groupUidToName[uid] = name
                }
            }
        }

        // 3. Accounts from ASSETS (uid -> SourceAccountHint)
        val accountUidToHint = mutableMapOf<String, SourceAccountHint>()
        val sourceAccounts = mutableListOf<SourceAccountHint>()
        if (tableExists(db, "ASSETS")) {
            val cols = getColumns(db, "ASSETS")
            val nameCol = when {
                "nic_name" in cols -> "NIC_NAME"
                "name" in cols -> "name"
                else -> "NIC_NAME"
            }
            val descCol = if ("zdata1" in cols) "ZDATA1" else "''"
            val currCol = if ("currencyuid" in cols) "currencyUid" else "''"
            val grpCol = if ("groupuid" in cols) "groupUid" else "''"
            val uidCol = if ("uid" in cols) "uid" else "CAST(ID AS TEXT)"

            db.rawQuery("SELECT $uidCol, $nameCol, $currCol, $grpCol, $descCol FROM ASSETS", null).use { c ->
                while (c.moveToNext()) {
                    val uid = c.optStr(0)
                    val name = ImportNormalizer.cleanDisplayName(c.optStr(1))
                    if (uid.isBlank() || name.isBlank()) continue
                    val rawCurrUid = c.optStr(2)
                    val curr = currencyUidToIso[rawCurrUid]
                        ?: ImportNormalizer.normalizeCurrency(rawCurrUid, mainCurrency)
                    val grpHint = groupUidToName[c.optStr(3)].orEmpty()
                    val (inferredType, inferredGroup) = ImportNormalizer.inferAccountClassification(name, grpHint)
                    val hint = SourceAccountHint(
                        sourceId = uid,
                        name = name,
                        type = inferredType,
                        group = inferredGroup,
                        currency = curr,
                        description = ImportNormalizer.cleanDisplayName(c.optStr(4))
                    )
                    accountUidToHint[uid] = hint
                    sourceAccounts.add(hint)
                }
            }
        }

        // 4. Categories & Subcategories from ZCATEGORY (uid -> name, type, pUid)
        data class RawCatRow(val uid: String, val name: String, val type: String, val pUid: String, val isDeleted: Boolean)
        val catByUid = mutableMapOf<String, RawCatRow>()
        if (tableExists(db, "ZCATEGORY")) {
            db.rawQuery("SELECT uid, NAME, TYPE, pUid, COALESCE(C_IS_DEL, 0) FROM ZCATEGORY", null).use { c ->
                while (c.moveToNext()) {
                    val uid = c.optStr(0)
                    val name = ImportNormalizer.cleanDisplayName(c.optStr(1))
                    if (uid.isBlank() || name.isBlank()) continue
                    // Money Manager: TYPE 0 = INCOME, TYPE 1 = EXPENSE
                    val rawType = c.optInt(2)
                    val typeStr = if (rawType == 0) "INCOME" else "EXPENSE"
                    val pUid = c.optStr(3).let { if (it == "0") "" else it }
                    val isDel = c.optInt(4) == 1
                    catByUid[uid] = RawCatRow(uid, name, typeStr, pUid, isDel)
                }
            }
        }

        val sourceCategories = mutableListOf<SourceCategoryHint>()
        val subsByParentUid = catByUid.values.filter { it.pUid.isNotBlank() }.groupBy { it.pUid }
        catByUid.values.filter { it.pUid.isBlank() && !it.isDeleted }.forEach { parent ->
            val subs = subsByParentUid[parent.uid].orEmpty().filter { !it.isDeleted }.map { it.name }.distinct()
            sourceCategories.add(
                SourceCategoryHint(
                    sourceId = parent.uid,
                    name = parent.name,
                    type = parent.type,
                    subcategories = subs
                )
            )
        }

        // 5. Tags (txUid -> comma-separated tag names)
        val txTagsMap = mutableMapOf<String, MutableList<String>>()
        if (tableExists(db, "TAG") && tableExists(db, "TX_TAG")) {
            val tagByUid = mutableMapOf<String, String>()
            db.rawQuery("SELECT uid, name FROM TAG WHERE COALESCE(isDel, 0) = 0", null).use { c ->
                while (c.moveToNext()) {
                    val u = c.optStr(0)
                    val n = ImportNormalizer.cleanDisplayName(c.optStr(1))
                    if (u.isNotBlank() && n.isNotBlank()) tagByUid[u] = n
                }
            }
            db.rawQuery("SELECT txUid, tagUid FROM TX_TAG WHERE COALESCE(isDel, 0) = 0", null).use { c ->
                while (c.moveToNext()) {
                    val txU = c.optStr(0)
                    val tagName = tagByUid[c.optStr(1)]
                    if (txU.isNotBlank() && !tagName.isNullOrBlank()) {
                        txTagsMap.getOrPut(txU) { mutableListOf() }.add(tagName)
                    }
                }
            }
        }

        // 6. Transactions & Transfers from INOUTCOME
        // Collect all active DO_TYPE=3 txUidTrans keys so we deduplicate their paired DO_TYPE=4 transfer-in legs
        val transferOutPairIds = mutableSetOf<String>()
        db.rawQuery(
            "SELECT txUidTrans FROM INOUTCOME WHERE COALESCE(IS_DEL, 0) = 0 AND DO_TYPE = '3' AND txUidTrans IS NOT NULL AND txUidTrans != ''",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val pairId = c.optStr(0)
                if (pairId.isNotBlank()) transferOutPairIds.add(pairId)
            }
        }

        val drafts = mutableListOf<ImportTransactionDraft>()
        var incomeCount = 0
        var expenseCount = 0
        var transferCount = 0
        var adjustmentCount = 0
        var skippedTransferInLegs = 0
        var rowNum = 0

        val sql = """
            SELECT AID, uid, assetUid, toAssetUid, categoryUid, ctgUid, DO_TYPE,
                   ZMONEY, AMOUNT_ACCOUNT, ZDATE, WDATE, ZCONTENT, ZDATA,
                   ASSET_NIC, CATEGORY_NAME, txUidTrans, currencyUid
            FROM INOUTCOME
            WHERE COALESCE(IS_DEL, 0) = 0
            ORDER BY ZDATE DESC, AID DESC
        """.trimIndent()

        db.rawQuery(sql, null).use { c ->
            while (c.moveToNext()) {
                val aid = c.optStr(0)
                val uid = c.optStr(1).ifBlank { "mmbak_$aid" }
                val assetUid = c.optStr(2)
                val toAssetUid = c.optStr(3)
                val categoryUid = c.optStr(4)
                val ctgUid = c.optStr(5)
                val doType = c.optStr(6)
                val zMoneyStr = c.optStr(7)
                val amountAccount = if (!c.isNull(8)) c.getDouble(8) else null
                val zDate = c.optStr(9)
                val wDate = c.optStr(10)
                val zContent = ImportNormalizer.cleanDisplayName(c.optStr(11))
                val zData = ImportNormalizer.cleanDisplayName(c.optStr(12))
                val assetNic = ImportNormalizer.cleanDisplayName(c.optStr(13))
                val catNameFallback = ImportNormalizer.cleanDisplayName(c.optStr(14))
                val txUidTrans = c.optStr(15)
                val currencyUid = c.optStr(16)

                // Deduplicate Transfer-In legs (DO_TYPE = 4) when their Transfer-Out partner (DO_TYPE = 3) exists
                if (doType == "4" && txUidTrans.isNotBlank() && txUidTrans in transferOutPairIds) {
                    skippedTransferInLegs++
                    continue
                }

                rowNum++

                val parsedAmount = when {
                    amountAccount != null && amountAccount != 0.0 -> abs(amountAccount)
                    else -> abs(ImportNormalizer.parseAmount(zMoneyStr) ?: 0.0)
                }

                val dateMillis = ImportNormalizer.parseFlexibleDate(zDate)
                    ?: ImportNormalizer.parseFlexibleDate(wDate)
                val hasValidDate = dateMillis != null

                val currency = currencyUidToIso[currencyUid]
                    ?: accountUidToHint[assetUid]?.currency
                    ?: ImportNormalizer.normalizeCurrency(currencyUid, mainCurrency)

                val fromAccName = accountUidToHint[assetUid]?.name
                    ?: assetNic.ifBlank { if (assetUid.isNotBlank()) "Account #$assetUid" else "" }

                val type: String
                var resolvedFromAcc = fromAccName
                var resolvedToAcc = ""
                var resolvedCat = ""
                var resolvedSubcat = ""

                when (doType) {
                    "0" -> {
                        type = "INCOME"
                        incomeCount++
                    }
                    "1" -> {
                        type = "EXPENSE"
                        expenseCount++
                    }
                    "3" -> {
                        type = "TRANSFER"
                        val destUid = toAssetUid.ifBlank { categoryUid }
                        resolvedToAcc = accountUidToHint[destUid]?.name
                            ?: if (destUid.isNotBlank()) "Account #$destUid" else ""
                        resolvedCat = "Transfers & Movements"
                        transferCount++
                    }
                    "4" -> {
                        // Orphaned transfer-in leg (no matching DO_TYPE=3): swap source/dest
                        type = "TRANSFER"
                        val srcUid = toAssetUid.ifBlank { categoryUid }
                        resolvedFromAcc = accountUidToHint[srcUid]?.name
                            ?: if (srcUid.isNotBlank()) "Account #$srcUid" else ""
                        resolvedToAcc = fromAccName
                        resolvedCat = "Transfers & Movements"
                        transferCount++
                    }
                    "7" -> {
                        type = "ADJUSTMENT"
                        resolvedCat = "Balance Adjustment"
                        adjustmentCount++
                    }
                    else -> {
                        type = "EXPENSE"
                        expenseCount++
                    }
                }

                // Resolve Category & Subcategory for non-transfers
                if (type == "INCOME" || type == "EXPENSE") {
                    if (categoryUid == "-4" || ctgUid == "-4") {
                        resolvedCat = "Balance Adjustment"
                    } else {
                        val leafRow = catByUid[ctgUid] ?: catByUid[categoryUid]
                        val parentRow = catByUid[categoryUid]
                        when {
                            leafRow != null && leafRow.pUid.isNotBlank() -> {
                                val actualParent = catByUid[leafRow.pUid] ?: parentRow
                                resolvedCat = actualParent?.name ?: leafRow.name
                                resolvedSubcat = leafRow.name
                            }
                            parentRow != null && leafRow != null && parentRow.uid != leafRow.uid -> {
                                resolvedCat = parentRow.name
                                resolvedSubcat = leafRow.name
                            }
                            leafRow != null -> {
                                resolvedCat = leafRow.name
                            }
                            parentRow != null -> {
                                resolvedCat = parentRow.name
                            }
                            catNameFallback.isNotBlank() -> {
                                resolvedCat = catNameFallback
                            }
                            else -> {
                                resolvedCat = if (type == "INCOME") "Other Income" else "Other Expenses"
                            }
                        }
                    }
                }

                val title = when {
                    zContent.isNotBlank() -> zContent
                    zData.isNotBlank() -> zData.take(80)
                    type == "TRANSFER" -> "Transfer: $resolvedFromAcc → $resolvedToAcc"
                    resolvedSubcat.isNotBlank() -> resolvedSubcat
                    else -> resolvedCat.ifBlank { "Imported Transaction" }
                }

                val notes = when {
                    zData.isNotBlank() && !zData.equals(title, ignoreCase = true) -> zData
                    else -> ""
                }

                val tags = txTagsMap[uid]?.distinct()?.joinToString(", ").orEmpty()

                drafts.add(
                    ImportTransactionDraft(
                        sourceRowNumber = rowNum,
                        sourceUid = "mmbak:$uid",
                        dateMillis = dateMillis ?: System.currentTimeMillis(),
                        rawDateText = wDate.ifBlank { zDate },
                        hasValidDate = hasValidDate,
                        type = type,
                        amount = parsedAmount,
                        currency = currency,
                        sourceAccountName = resolvedFromAcc,
                        sourceToAccountName = resolvedToAcc,
                        sourceCategoryName = resolvedCat,
                        sourceSubcategoryName = resolvedSubcat,
                        title = title,
                        notes = notes,
                        referenceCode = uid,
                        tags = tags,
                        isIncluded = type != "ADJUSTMENT" && parsedAmount > 0.0
                    )
                )
            }
        }

        if (skippedTransferInLegs > 0) {
            warnings.add("Paired $skippedTransferInLegs Transfer-Out / Transfer-In legs into single logical transfers to prevent double-counting.")
        }

        val sampleGrid = drafts.take(8).map { d ->
            listOf(
                d.rawDateText,
                d.type,
                d.sourceAccountName,
                if (d.type == "TRANSFER") "→ ${d.sourceToAccountName}" else d.sourceCategoryName,
                d.sourceSubcategoryName,
                String.format(Locale.US, "%,.0f %s", d.amount, d.currency),
                d.title
            )
        }

        val sheet = DatasetSheet(
            id = "mmbak_main",
            name = "Money Manager Database",
            headers = listOf("Date", "Type", "Account", "Category / To", "Subcategory", "Amount", "Title"),
            rows = sampleGrid,
            isStructuredNative = true,
            summaryStats = mapOf(
                "Accounts" to sourceAccounts.size,
                "Categories" to sourceCategories.size,
                "Expenses" to expenseCount,
                "Income" to incomeCount,
                "Transfers" to transferCount,
                "Adjustments" to adjustmentCount
            )
        )

        return ParsedImportDocument(
            metadata = metadata,
            sheets = listOf(sheet),
            selectedSheetId = sheet.id,
            isStructuredNative = true,
            sourceAccounts = sourceAccounts,
            sourceCategories = sourceCategories,
            drafts = drafts,
            parserWarnings = warnings
        )
    }

    private fun extractGenericSqliteSchema(
        db: SQLiteDatabase,
        tables: List<String>,
        metadata: ImportFileMetadata,
        defaultCurrency: String
    ): ParsedImportDocument {
        val txTable = tables.firstOrNull { t ->
            val l = t.lowercase(Locale.ROOT)
            l.contains("trans") || l.contains("ledger") || l.contains("expense") || l.contains("record")
        } ?: return ParsedImportDocument(
            metadata = metadata,
            sheets = emptyList(),
            selectedSheetId = "",
            isStructuredNative = true,
            parserWarnings = listOf("No financial transactions table found in SQLite database (tables: ${tables.joinToString()}).")
        )

        val headers = mutableListOf<String>()
        val rows = mutableListOf<List<String>>()
        db.rawQuery("SELECT * FROM `$txTable`", null).use { c ->
            headers.addAll(c.columnNames)
            while (c.moveToNext()) {
                val r = (0 until c.columnCount).map { idx -> c.optStr(idx) }
                rows.add(r)
            }
        }
        val sheet = DatasetSheet(id = txTable, name = txTable, headers = headers, rows = rows)
        return buildTabularDocument(metadata, listOf(sheet), sheet.id, defaultCurrency, isDate1904 = false)
    }

    private fun tableExists(db: SQLiteDatabase, name: String): Boolean {
        return try {
            db.rawQuery(
                "SELECT name FROM sqlite_master WHERE type='table' AND LOWER(name)=LOWER(?)",
                arrayOf(name)
            ).use { it.moveToFirst() }
        } catch (_: Exception) {
            false
        }
    }

    private fun android.database.Cursor.optStr(index: Int): String =
        if (index < 0 || isNull(index)) "" else try { getString(index) ?: "" } catch (_: Exception) { "" }

    private fun android.database.Cursor.optInt(index: Int): Int =
        if (index < 0 || isNull(index)) 0 else try { getInt(index) } catch (_: Exception) { 0 }

    // =========================================================================
    // 2. XLSX (STREAMING XMLPULLPARSER) / XLS XML / CSV PARSERS
    // =========================================================================

    private fun parseXlsx(
        context: Context?,
        metadata: ImportFileMetadata,
        bytes: ByteArray,
        defaultCurrency: String
    ): ParsedImportDocument {
        val cacheDir = context?.cacheDir ?: File(System.getProperty("java.io.tmpdir") ?: ".")
        val tmpZip = File(cacheDir, "gfinance_xlsx_${System.nanoTime()}.zip")

        try {
            FileOutputStream(tmpZip).use { it.write(bytes) }
            val decompressedCounter = longArrayOf(0L)

            ZipFile(tmpZip).use { zf ->
                val entriesByLower = linkedMapOf<String, ZipEntry>()
                val en = zf.entries()
                while (en.hasMoreElements()) {
                    val entry = en.nextElement()
                    if (!entry.isDirectory) {
                        entriesByLower[entry.name.lowercase(Locale.ROOT)] = entry
                    }
                }

                fun openBounded(entry: ZipEntry): InputStream =
                    BoundedInputStream(zf.getInputStream(entry), MAX_DECOMPRESSED_BYTES, decompressedCounter)

                // 1. Stream shared strings via XmlPullParser (handles rich text <r><t> and whitespace safely)
                val sharedStrings = mutableListOf<String>()
                entriesByLower["xl/sharedstrings.xml"]?.let { ssEntry ->
                    openBounded(ssEntry).use { parseSharedStringsXml(it, sharedStrings) }
                }

                // 2. Stream workbook.xml & rels to discover sheet names, order, and date1904 flag
                val relIdToTarget = mutableMapOf<String, String>()
                entriesByLower["xl/_rels/workbook.xml.rels"]?.let { relEntry ->
                    openBounded(relEntry).use { parseWorkbookRelsXml(it, relIdToTarget) }
                }

                var isDate1904 = false
                val sheetSpecs = mutableListOf<Pair<String, String>>() // (sheetName, zipPath)
                entriesByLower["xl/workbook.xml"]?.let { wbEntry ->
                    openBounded(wbEntry).use { isDate1904 = parseWorkbookXml(it, relIdToTarget, sheetSpecs) }
                }

                if (sheetSpecs.isEmpty()) {
                    entriesByLower.keys.filter { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
                        .sorted()
                        .forEachIndexed { idx, path -> sheetSpecs.add("Sheet ${idx + 1}" to path) }
                }

                // 3. Stream every worksheet directly from ZipFile without buffering full XML in RAM
                val parsedSheets = mutableListOf<DatasetSheet>()
                sheetSpecs.forEachIndexed { idx, (sheetName, zipPath) ->
                    val entry = entriesByLower[zipPath.lowercase(Locale.ROOT)]
                        ?: entriesByLower["xl/${zipPath.trimStart('/').lowercase(Locale.ROOT)}"]
                        ?: return@forEachIndexed
                    val allRows = openBounded(entry).use { parseWorksheetXml(it, sharedStrings) }
                    if (allRows.isEmpty()) return@forEachIndexed
                    val headerRowIndex = detectHeaderRowIndex(allRows)
                    val headers = allRows[headerRowIndex]
                    val dataRows = allRows.drop(headerRowIndex + 1)
                    parsedSheets.add(
                        DatasetSheet(
                            id = "sheet_$idx",
                            name = sheetName,
                            headers = headers,
                            rows = dataRows
                        )
                    )
                }

                if (parsedSheets.isEmpty()) {
                    return ParsedImportDocument(
                        metadata = metadata,
                        sheets = emptyList(),
                        selectedSheetId = "",
                        isStructuredNative = false,
                        parserWarnings = listOf("No readable worksheets with data were found in '${metadata.fileName}'.")
                    )
                }

                // Auto-select best worksheet ("Transactions", "Money Manager", or largest non-instructions sheet)
                val preferred = parsedSheets.firstOrNull { it.name.equals("Transactions", ignoreCase = true) }
                    ?: parsedSheets.firstOrNull { it.name.contains("Money Manager", ignoreCase = true) }
                    ?: parsedSheets.filterNot {
                        it.name.contains("instruction", ignoreCase = true) ||
                            it.name.contains("overview", ignoreCase = true) ||
                            it.name.contains("summary", ignoreCase = true)
                    }.maxByOrNull { it.rows.size }
                    ?: parsedSheets.first()

                return buildTabularDocument(metadata, parsedSheets, preferred.id, defaultCurrency, isDate1904)
            }
        } catch (e: Exception) {
            return ParsedImportDocument(
                metadata = metadata,
                sheets = emptyList(),
                selectedSheetId = "",
                isStructuredNative = false,
                parserWarnings = listOf("Could not open Excel (.xlsx) archive: ${e.localizedMessage}")
            )
        } finally {
            try { tmpZip.delete() } catch (_: Exception) {}
        }
    }

    private fun parseSharedStringsXml(input: InputStream, out: MutableList<String>) {
        val parser = Xml.newPullParser()
        parser.setInput(input, "UTF-8")
        var inSi = false
        var inT = false
        val current = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "si" -> {
                            inSi = true
                            current.setLength(0)
                        }
                        "t" -> if (inSi) inT = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inSi && inT) current.append(parser.text)
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "t" -> inT = false
                        "si" -> {
                            inSi = false
                            out.add(current.toString())
                        }
                    }
                }
            }
            event = parser.next()
        }
    }

    private fun parseWorkbookRelsXml(input: InputStream, relIdToTarget: MutableMap<String, String>) {
        val parser = Xml.newPullParser()
        parser.setInput(input, "UTF-8")
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name.equals("Relationship", ignoreCase = true)) {
                val id = parser.getAttributeValue(null, "Id").orEmpty()
                val target = parser.getAttributeValue(null, "Target").orEmpty()
                if (id.isNotBlank() && target.isNotBlank()) {
                    val normalized = if (target.startsWith("/")) target.drop(1) else "xl/$target"
                    relIdToTarget[id] = normalized
                }
            }
            event = parser.next()
        }
    }

    private fun parseWorkbookXml(
        input: InputStream,
        relIdToTarget: Map<String, String>,
        outSpecs: MutableList<Pair<String, String>>
    ): Boolean {
        var isDate1904 = false
        val parser = Xml.newPullParser()
        parser.setInput(input, "UTF-8")
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "workbookPr" -> {
                        val d1904 = parser.getAttributeValue(null, "date1904")
                        if (d1904 == "1" || d1904.equals("true", ignoreCase = true)) isDate1904 = true
                    }
                    "sheet" -> {
                        val name = parser.getAttributeValue(null, "name") ?: "Sheet"
                        var rId: String? = null
                        for (i in 0 until parser.attributeCount) {
                            if (parser.getAttributeName(i).endsWith("id", ignoreCase = true) &&
                                !parser.getAttributeName(i).equals("sheetId", ignoreCase = true)
                            ) {
                                rId = parser.getAttributeValue(i)
                                break
                            }
                        }
                        val target = rId?.let { relIdToTarget[it] }
                        if (target != null) outSpecs.add(name to target)
                    }
                }
            }
            event = parser.next()
        }
        return isDate1904
    }

    private fun parseWorksheetXml(input: InputStream, sharedStrings: List<String>): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val parser = Xml.newPullParser()
        parser.setInput(input, "UTF-8")

        var inRow = false
        var inCell = false
        var inValue = false
        var inInlineT = false
        var cellType = ""
        var cellColIdx = -1
        var nextColIdx = 0
        var maxColIdx = -1
        val cellMap = HashMap<Int, String>()
        val valBuilder = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "row" -> {
                            inRow = true
                            cellMap.clear()
                            nextColIdx = 0
                            maxColIdx = -1
                        }
                        "c" -> if (inRow) {
                            inCell = true
                            cellType = parser.getAttributeValue(null, "t").orEmpty()
                            val ref = parser.getAttributeValue(null, "r").orEmpty()
                            cellColIdx = parseColumnIndex(ref, nextColIdx)
                            nextColIdx = cellColIdx + 1
                            valBuilder.setLength(0)
                        }
                        "v" -> if (inCell) inValue = true
                        "t" -> if (inCell && cellType == "inlineStr") inInlineT = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inValue || inInlineT) valBuilder.append(parser.text)
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "v" -> inValue = false
                        "t" -> inInlineT = false
                        "c" -> if (inCell) {
                            inCell = false
                            val raw = valBuilder.toString()
                            val resolved = when (cellType) {
                                "s" -> {
                                    val idx = raw.trim().toIntOrNull() ?: -1
                                    if (idx in sharedStrings.indices) sharedStrings[idx] else raw
                                }
                                else -> raw
                            }
                            if (cellColIdx in 0 until MAX_XLSX_COLUMNS && resolved.isNotBlank()) {
                                cellMap[cellColIdx] = resolved
                                if (cellColIdx > maxColIdx) maxColIdx = cellColIdx
                            }
                        }
                        "row" -> if (inRow) {
                            inRow = false
                            if (maxColIdx >= 0) {
                                val rowList = ArrayList<String>(maxColIdx + 1)
                                for (c in 0..maxColIdx) {
                                    rowList.add(cellMap[c].orEmpty())
                                }
                                rows.add(rowList)
                            }
                        }
                    }
                }
            }
            event = parser.next()
        }
        return rows
    }

    private fun parseColumnIndex(cellRef: String, fallback: Int): Int {
        if (cellRef.isBlank()) return fallback
        var col = 0
        var sawLetter = false
        for (ch in cellRef) {
            if (ch in 'A'..'Z') {
                sawLetter = true
                col = col * 26 + (ch - 'A' + 1)
            } else if (ch in 'a'..'z') {
                sawLetter = true
                col = col * 26 + (ch - 'a' + 1)
            } else {
                break
            }
        }
        return if (sawLetter) col - 1 else fallback
    }

    private fun parseXmlSpreadsheet(
        metadata: ImportFileMetadata,
        bytes: ByteArray,
        defaultCurrency: String
    ): ParsedImportDocument {
        val parsedSheets = mutableListOf<DatasetSheet>()
        try {
            val parser = Xml.newPullParser()
            parser.setInput(ByteArrayInputStream(bytes), "UTF-8")
            var currentSheetName = "Sheet 1"
            var currentRows = mutableListOf<List<String>>()
            var currentRow = mutableListOf<String>()
            var inData = false
            val textBuf = StringBuilder()

            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        when (parser.name.lowercase(Locale.ROOT)) {
                            "worksheet" -> {
                                currentSheetName = parser.getAttributeValue(null, "Name")
                                    ?: (0 until parser.attributeCount).firstOrNull {
                                        parser.getAttributeName(it).endsWith("Name", ignoreCase = true)
                                    }?.let { parser.getAttributeValue(it) }
                                    ?: "Sheet ${parsedSheets.size + 1}"
                                currentRows = mutableListOf()
                            }
                            "row" -> currentRow = mutableListOf()
                            "data" -> {
                                inData = true
                                textBuf.setLength(0)
                            }
                        }
                    }
                    XmlPullParser.TEXT -> if (inData) textBuf.append(parser.text)
                    XmlPullParser.END_TAG -> {
                        when (parser.name.lowercase(Locale.ROOT)) {
                            "data" -> {
                                inData = false
                                currentRow.add(textBuf.toString())
                            }
                            "row" -> {
                                if (currentRow.any { it.isNotBlank() }) currentRows.add(currentRow.toList())
                            }
                            "worksheet" -> {
                                if (currentRows.isNotEmpty()) {
                                    val hIdx = detectHeaderRowIndex(currentRows)
                                    parsedSheets.add(
                                        DatasetSheet(
                                            id = "xml_sheet_${parsedSheets.size}",
                                            name = currentSheetName,
                                            headers = currentRows[hIdx],
                                            rows = currentRows.drop(hIdx + 1)
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
                event = parser.next()
            }
        } catch (e: Exception) {
            return ParsedImportDocument(
                metadata = metadata,
                sheets = emptyList(),
                selectedSheetId = "",
                isStructuredNative = false,
                parserWarnings = listOf("Failed to parse XML Spreadsheet: ${e.localizedMessage}")
            )
        }

        if (parsedSheets.isEmpty()) {
            return ParsedImportDocument(
                metadata = metadata,
                sheets = emptyList(),
                selectedSheetId = "",
                isStructuredNative = false,
                parserWarnings = listOf("No worksheets with data found in XML Spreadsheet.")
            )
        }

        val preferred = parsedSheets.firstOrNull { it.name.equals("Transactions", ignoreCase = true) }
            ?: parsedSheets.maxByOrNull { it.rows.size }
            ?: parsedSheets.first()

        return buildTabularDocument(metadata, parsedSheets, preferred.id, defaultCurrency, isDate1904 = false)
    }

    private fun parseCsv(
        metadata: ImportFileMetadata,
        bytes: ByteArray,
        defaultCurrency: String
    ): ParsedImportDocument {
        val text = String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")
        val firstLine = text.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        val delimiter = detectCsvDelimiter(firstLine)
        val allRows = parseRfc4180Csv(text, delimiter)
        if (allRows.isEmpty()) {
            return ParsedImportDocument(
                metadata = metadata,
                sheets = emptyList(),
                selectedSheetId = "",
                isStructuredNative = false,
                parserWarnings = listOf("CSV file contains no data rows.")
            )
        }
        val hIdx = detectHeaderRowIndex(allRows)
        val headers = allRows[hIdx]
        val dataRows = allRows.drop(hIdx + 1)
        val sheet = DatasetSheet(id = "csv_main", name = metadata.fileName, headers = headers, rows = dataRows)
        return buildTabularDocument(metadata, listOf(sheet), sheet.id, defaultCurrency, isDate1904 = false)
    }

    private fun detectCsvDelimiter(sampleLine: String): Char {
        val candidates = listOf(',', ';', '\t', '|')
        return candidates.maxByOrNull { ch -> sampleLine.count { it == ch } }
            ?.takeIf { sampleLine.count { c -> c == it } > 0 }
            ?: ','
    }

    private fun parseRfc4180Csv(content: String, delimiter: Char): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var currentRow = mutableListOf<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0
        val len = content.length

        while (i < len) {
            val c = content[i]
            when {
                c == '"' -> {
                    if (inQuotes && i + 1 < len && content[i + 1] == '"') {
                        cell.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                c == delimiter && !inQuotes -> {
                    currentRow.add(cell.toString())
                    cell.setLength(0)
                }
                (c == '\n' || c == '\r') && !inQuotes -> {
                    if (c == '\r' && i + 1 < len && content[i + 1] == '\n') i++
                    currentRow.add(cell.toString())
                    cell.setLength(0)
                    if (currentRow.any { it.isNotBlank() }) rows.add(currentRow)
                    currentRow = mutableListOf()
                }
                else -> cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(cell.toString())
            if (currentRow.any { it.isNotBlank() }) rows.add(currentRow)
        }
        return rows
    }

    private fun detectHeaderRowIndex(rows: List<List<String>>): Int {
        val headerKeywords = listOf(
            "date", "amount", "account", "category", "type", "income", "expense",
            "title", "description", "note", "debit", "credit", "currency",
            "tarehe", "kiasi", "jumla", "aina", "kundi", "akaunti",
            "maelezo", "kichwa", "dokezo", "madokezo", "sarafu", "makato", "ada",
            "mapato", "matumizi"
        )
        for (i in 0 until minOf(rows.size, 8)) {
            val lower = rows[i].map { it.trim().lowercase(Locale.ROOT) }
            val hits = lower.count { cell -> headerKeywords.any { kw -> cell.contains(kw) } }
            if (hits >= 2) return i
        }
        return 0
    }

    /**
     * Builds a ParsedImportDocument from tabular sheets using intelligent header + data-shape mapping.
     * Can also be re-invoked whenever the user switches sheets, edits column mappings, or changes date order!
     */
    fun buildTabularDocument(
        metadata: ImportFileMetadata,
        sheets: List<DatasetSheet>,
        selectedSheetId: String,
        defaultCurrency: String,
        isDate1904: Boolean = false,
        overrideMappings: List<ColumnMappingEntry>? = null,
        overrideDateOrder: DateOrderPreference? = null
    ): ParsedImportDocument {
        val sheet = sheets.firstOrNull { it.id == selectedSheetId }
            ?: sheets.firstOrNull()
            ?: return ParsedImportDocument(
                metadata = metadata,
                sheets = emptyList(),
                selectedSheetId = "",
                isStructuredNative = false,
                parserWarnings = listOf("No readable worksheets were found.")
            )
        val mappings = overrideMappings ?: detectColumnMappings(sheet.headers, sheet.rows)

        val dateColIdx = mappings.firstOrNull { it.mappedField == CanonicalField.DATE }?.columnIndex ?: -1
        val sampleDates = if (dateColIdx >= 0) {
            sheet.rows.take(60).mapNotNull { it.getOrNull(dateColIdx)?.trim()?.takeIf { s -> s.isNotBlank() } }
        } else emptyList()

        val (detectedOrder, isAmbiguous) = ImportNormalizer.detectDateOrder(sampleDates)
        val effectiveDateOrder = overrideDateOrder ?: detectedOrder

        val drafts = extractDraftsFromSheet(
            sheet = sheet,
            mappings = mappings,
            defaultCurrency = defaultCurrency,
            dateOrder = effectiveDateOrder,
            isDate1904 = isDate1904
        )

        val warnings = mutableListOf<String>()
        if (isAmbiguous && overrideDateOrder == null) {
            warnings.add("Date format could be DD/MM/YYYY or MM/DD/YYYY. Please confirm your date order below.")
        }
        val sampleRowsCount = drafts.count { it.isSampleRow }
        if (sampleRowsCount > 0) {
            warnings.add("Detected $sampleRowsCount template SAMPLE row(s) — excluded automatically so sample data is not imported.")
        }

        return ParsedImportDocument(
            metadata = metadata,
            sheets = sheets,
            selectedSheetId = sheet.id,
            isStructuredNative = false,
            dateAmbiguityDetected = isAmbiguous,
            detectedDateOrder = effectiveDateOrder,
            columnMappings = mappings,
            drafts = drafts,
            parserWarnings = warnings
        )
    }

    /**
     * Auto-maps tabular headers to canonical GFinance fields using BOTH header aliases
     * AND column data-shape inspection (solves duplicate "Account" header in Money Manager Excel!).
     */
    fun detectColumnMappings(
        headers: List<String>,
        rows: List<List<String>>
    ): List<ColumnMappingEntry> {
        val sampleRows = rows.take(40)

        fun colSamples(colIdx: Int): List<String> =
            sampleRows.mapNotNull { it.getOrNull(colIdx)?.trim()?.takeIf { v -> v.isNotBlank() } }

        fun numericRatio(values: List<String>): Double {
            if (values.isEmpty()) return 0.0
            return values.count { ImportNormalizer.parseAmount(it) != null }.toDouble() / values.size.toDouble()
        }

        val assignedFields = mutableSetOf<CanonicalField>()
        val result = mutableListOf<ColumnMappingEntry>()

        // Pre-check if there is an explicit "Amount" column so duplicate currency-named numeric columns (e.g. "TSH") can be ignored
        val hasExplicitAmountHeader = headers.any { h ->
            val l = h.trim().lowercase(Locale.ROOT)
            l == "amount" || l.contains("amount") || l == "kiasi" || l.contains("kiasi") ||
                l == "jumla" || l.contains("jumla") || l == "value" || l == "total"
        }

        headers.forEachIndexed { idx, rawHeader ->
            val h = rawHeader.trim().lowercase(Locale.ROOT)
            val samples = colSamples(idx)
            val numRatio = numericRatio(samples)

            var field = CanonicalField.IGNORE
            var confidence = MappingConfidence.UNCERTAIN
            var reason = ""

            when {
                // Date / Time
                (h.contains("date") || h.contains("tarehe") || h == "time" || h == "timestamp") &&
                    CanonicalField.DATE !in assignedFields -> {
                    field = CanonicalField.DATE
                    confidence = MappingConfidence.HIGH
                    reason = "Matched date header"
                }

                // Destination Account (Transfers — checked BEFORE Account so "kwenda akaunti" matches here)
                (h.contains("to account") || h.contains("to_account") || h.contains("destination") ||
                    h.contains("target account") || h.contains("kwenda akaunti") ||
                    h.contains("akaunti ya kupokea") || h.contains("akaunti lengwa")) &&
                    CanonicalField.TO_ACCOUNT !in assignedFields -> {
                    field = CanonicalField.TO_ACCOUNT
                    confidence = MappingConfidence.HIGH
                    reason = "Matched transfer destination account"
                }

                // Account (must be text-shaped, NOT Money Manager's trailing numeric duplicate "Account" column!)
                (h == "account" || h.contains("account") || h.contains("wallet") || h.contains("bank") || h.contains("akaunti")) -> {
                    if (numRatio >= 0.85 && samples.isNotEmpty()) {
                        field = CanonicalField.IGNORE
                        confidence = MappingConfidence.HIGH
                        reason = "Numeric duplicate column (not account names)"
                    } else if (CanonicalField.ACCOUNT !in assignedFields) {
                        field = CanonicalField.ACCOUNT
                        confidence = MappingConfidence.HIGH
                        reason = "Matched text account column"
                    } else {
                        field = CanonicalField.IGNORE
                        confidence = MappingConfidence.NEEDS_CONFIRMATION
                        reason = "Secondary account column"
                    }
                }

                // Subcategory (check BEFORE category so "kundi dogo" matches here!)
                (h.contains("subcat") || h.contains("sub-cat") || h.contains("sub cat") || h == "subcategory" ||
                    h.contains("kundi dogo") || h.contains("makundi madogo")) &&
                    CanonicalField.SUBCATEGORY !in assignedFields -> {
                    field = CanonicalField.SUBCATEGORY
                    confidence = MappingConfidence.HIGH
                    reason = "Matched subcategory header"
                }

                // Category
                (h.contains("category") || h.contains("kundi") || h == "class") &&
                    !h.contains("sub") && !h.contains("dogo") && !h.contains("madogo") &&
                    CanonicalField.CATEGORY !in assignedFields -> {
                    field = CanonicalField.CATEGORY
                    confidence = MappingConfidence.HIGH
                    reason = "Matched category header"
                }

                // Transaction Type (including Money Manager's "Income/Expense" and Swahili "Aina" / "Mapato/Matumizi")
                (h == "type" || h.contains("income/expense") || h.contains("income / expense") ||
                    h.contains("mapato/matumizi") || h.contains("mapato / matumizi") ||
                    h.contains("transaction type") || h.contains("aina") || h == "kind" || h == "direction") &&
                    CanonicalField.TYPE !in assignedFields -> {
                    field = CanonicalField.TYPE
                    confidence = MappingConfidence.HIGH
                    reason = "Matched transaction type header"
                }

                // Debit / Credit split columns
                (h == "debit" || h == "dr" || h.contains("withdraw") || h.contains("outflow") || h.contains("paid out")) &&
                    CanonicalField.DEBIT !in assignedFields -> {
                    field = CanonicalField.DEBIT
                    confidence = MappingConfidence.HIGH
                    reason = "Matched debit outflow column"
                }
                (h == "credit" || h == "cr" || h.contains("deposit") || h.contains("inflow") || h.contains("paid in")) &&
                    CanonicalField.CREDIT !in assignedFields -> {
                    field = CanonicalField.CREDIT
                    confidence = MappingConfidence.HIGH
                    reason = "Matched credit inflow column"
                }

                // Fee / Charge (including Swahili "Makato" / "Ada" / "Tozo")
                (h.contains("fee") || h.contains("charge") || h.contains("tariff") || h.contains("commission") ||
                    h.contains("makato") || h == "ada" || h.startsWith("ada ") || h.endsWith(" ada") || h.contains("tozo")) &&
                    CanonicalField.FEE !in assignedFields -> {
                    field = CanonicalField.FEE
                    confidence = MappingConfidence.HIGH
                    reason = "Matched fee column"
                }

                // Explicit Amount (including Swahili "Kiasi" / "Jumla")
                (h == "amount" || h.contains("amount") || h == "kiasi" || h.contains("kiasi") ||
                    h == "jumla" || h.contains("jumla") || h == "total" || h == "sum" || h == "value") &&
                    CanonicalField.AMOUNT !in assignedFields -> {
                    field = CanonicalField.AMOUNT
                    confidence = MappingConfidence.HIGH
                    reason = "Matched amount column"
                }

                // Currency-named numeric column (like Money Manager's "TSH" column)
                (h in setOf("tsh", "tzs", "usd", "eur", "gbp", "kes", "ugx")) && numRatio >= 0.8 -> {
                    if (!hasExplicitAmountHeader && CanonicalField.AMOUNT !in assignedFields) {
                        field = CanonicalField.AMOUNT
                        confidence = MappingConfidence.NEEDS_CONFIRMATION
                        reason = "Numeric currency column used as amount"
                    } else {
                        field = CanonicalField.IGNORE
                        confidence = MappingConfidence.HIGH
                        reason = "Duplicate amount column ($rawHeader)"
                    }
                }

                // Currency code column (including Swahili "Sarafu")
                (h == "currency" || h == "curr" || h == "ccy" || h == "sarafu" || h.contains("sarafu")) &&
                    CanonicalField.CURRENCY !in assignedFields -> {
                    field = CanonicalField.CURRENCY
                    confidence = MappingConfidence.HIGH
                    reason = "Matched currency code column"
                }

                // Description / Title / Merchant (including Swahili "Maelezo" / "Kichwa")
                (h.contains("title") || h.contains("merchant") || h.contains("payee") || h.contains("particular") ||
                    h.contains("maelezo") || h.contains("kichwa") || h == "item") &&
                    CanonicalField.TITLE !in assignedFields -> {
                    field = CanonicalField.TITLE
                    confidence = MappingConfidence.HIGH
                    reason = "Matched title/merchant header"
                }

                h.contains("desc") -> {
                    if (CanonicalField.TITLE !in assignedFields) {
                        field = CanonicalField.TITLE
                        confidence = MappingConfidence.HIGH
                        reason = "Matched description as title"
                    } else if (CanonicalField.NOTES !in assignedFields) {
                        field = CanonicalField.NOTES
                        confidence = MappingConfidence.HIGH
                        reason = "Matched description as notes"
                    }
                }

                // Note / Memo (including Swahili "Dokezo" / "Madokezo")
                (h == "note" || h == "notes" || h.contains("memo") || h.contains("remark") ||
                    h == "dokezo" || h == "madokezo" || h.contains("dokezo") || h.contains("madokezo")) -> {
                    if (CanonicalField.NOTES !in assignedFields) {
                        field = CanonicalField.NOTES
                        confidence = MappingConfidence.HIGH
                        reason = "Matched notes/memo column"
                    } else if (CanonicalField.TITLE !in assignedFields) {
                        field = CanonicalField.TITLE
                        confidence = MappingConfidence.NEEDS_CONFIRMATION
                        reason = "Used note as title"
                    }
                }

                // Reference / Tx ID (including Swahili "Kumbukumbu")
                (h.contains("ref") || h == "tx id" || h == "transaction id" || h == "id" || h.contains("kumbukumbu")) &&
                    CanonicalField.REFERENCE !in assignedFields -> {
                    field = CanonicalField.REFERENCE
                    confidence = MappingConfidence.NEEDS_CONFIRMATION
                    reason = "Matched reference/ID column"
                }

                // Tags / Status (also catches Template "Status" column for SAMPLE rows!)
                (h == "tag" || h == "tags" || h == "status" || h == "label" || h == "lebo" || h == "hali") &&
                    CanonicalField.TAGS !in assignedFields -> {
                    field = CanonicalField.TAGS
                    confidence = MappingConfidence.HIGH
                    reason = "Matched tag/status column"
                }
            }

            if (field != CanonicalField.IGNORE) assignedFields.add(field)
            result.add(
                ColumnMappingEntry(
                    columnIndex = idx,
                    headerName = rawHeader.ifBlank { "Column ${idx + 1}" },
                    mappedField = field,
                    confidence = confidence,
                    sampleValues = samples.take(3),
                    reason = reason
                )
            )
        }

        // Special enhancement for Money Manager Excel: if Note was mapped to NOTES and Description to TITLE,
        // swap or combine cleanly — both are preserved in extractDraftsFromSheet!
        return result
    }

    internal fun normalizeTransactionTypeWithSwahili(
        rawType: String?,
        signedAmount: Double? = null
    ): String {
        val t = rawType?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return when {
            t == "hamisha" || t == "hamisha pesa" || t == "uhamisho" ||
                t.contains("hamisha") || t.contains("uhamisho") -> "TRANSFER"
            t == "mapato" || t == "kipato" || t.contains("mapato") -> "INCOME"
            t == "matumizi" || t.contains("matumizi") -> "EXPENSE"
            else -> ImportNormalizer.normalizeTransactionType(rawType, signedAmount)
        }
    }

    private fun extractDraftsFromSheet(
        sheet: DatasetSheet,
        mappings: List<ColumnMappingEntry>,
        defaultCurrency: String,
        dateOrder: DateOrderPreference,
        isDate1904: Boolean
    ): List<ImportTransactionDraft> {
        fun colOf(field: CanonicalField): Int =
            mappings.firstOrNull { it.mappedField == field }?.columnIndex ?: -1

        val dateIdx = colOf(CanonicalField.DATE)
        val amountIdx = colOf(CanonicalField.AMOUNT)
        val debitIdx = colOf(CanonicalField.DEBIT)
        val creditIdx = colOf(CanonicalField.CREDIT)
        val typeIdx = colOf(CanonicalField.TYPE)
        val accountIdx = colOf(CanonicalField.ACCOUNT)
        val toAccountIdx = colOf(CanonicalField.TO_ACCOUNT)
        val categoryIdx = colOf(CanonicalField.CATEGORY)
        val subcatIdx = colOf(CanonicalField.SUBCATEGORY)
        val titleIdx = colOf(CanonicalField.TITLE)
        val notesIdx = colOf(CanonicalField.NOTES)
        val currIdx = colOf(CanonicalField.CURRENCY)
        val feeIdx = colOf(CanonicalField.FEE)
        val refIdx = colOf(CanonicalField.REFERENCE)
        val tagsIdx = colOf(CanonicalField.TAGS)

        val drafts = mutableListOf<ImportTransactionDraft>()

        sheet.rows.forEachIndexed { rowOffset, row ->
            fun cell(idx: Int): String = if (idx in row.indices) row[idx].trim() else ""

            val rawTags = cell(tagsIdx)
            val rawNotes = cell(notesIdx)
            val rawTitle = cell(titleIdx)
            val rawRef = cell(refIdx)

            val isSampleRow = rawTags.equals("SAMPLE", ignoreCase = true) ||
                rawTags.equals("MFANO", ignoreCase = true) ||
                rawTags.contains("EXAMPLE_ROW", ignoreCase = true) ||
                rawRef.startsWith("SAMPLE_", ignoreCase = true)

            val rawDate = cell(dateIdx)
            val parsedDate = ImportNormalizer.parseFlexibleDate(rawDate, dateOrder, isDate1904)

            // Resolve Amount & Direction
            var signedAmount: Double? = null
            var inferredFromSplit: String? = null

            if (amountIdx >= 0) {
                signedAmount = ImportNormalizer.parseAmount(cell(amountIdx))
            }
            if (signedAmount == null && (debitIdx >= 0 || creditIdx >= 0)) {
                val cr = ImportNormalizer.parseAmount(cell(creditIdx)) ?: 0.0
                val dr = ImportNormalizer.parseAmount(cell(debitIdx)) ?: 0.0
                if (cr > 0.0) {
                    signedAmount = cr
                    inferredFromSplit = "INCOME"
                } else if (dr > 0.0) {
                    signedAmount = dr
                    inferredFromSplit = "EXPENSE"
                }
            }

            val absAmount = abs(signedAmount ?: 0.0)

            val rawType = cell(typeIdx)
            val resolvedType = when {
                rawType.isNotBlank() -> normalizeTransactionTypeWithSwahili(rawType, signedAmount)
                inferredFromSplit != null -> inferredFromSplit
                signedAmount != null && signedAmount < 0 -> "EXPENSE"
                else -> "EXPENSE"
            }

            val sourceAccount = ImportNormalizer.cleanDisplayName(cell(accountIdx))
            var sourceToAccount = ImportNormalizer.cleanDisplayName(cell(toAccountIdx))
            var sourceCategory = ImportNormalizer.cleanDisplayName(cell(categoryIdx))
            var sourceSubcategory = ImportNormalizer.cleanDisplayName(cell(subcatIdx))

            // Money Manager Excel Rule: Transfer-Out puts destination account inside Category column!
            if (resolvedType == "TRANSFER" && sourceToAccount.isBlank() && sourceCategory.isNotBlank()) {
                sourceToAccount = sourceCategory
                sourceCategory = "Transfers & Movements"
                sourceSubcategory = ""
            } else if (resolvedType != "TRANSFER" && sourceCategory.isNotBlank() && sourceSubcategory.isBlank()) {
                // Split combined "Parent > Child" or "Parent / Child"
                for (sep in listOf(" > ", " / ")) {
                    if (sourceCategory.contains(sep)) {
                        val parts = sourceCategory.split(sep, limit = 2)
                        sourceCategory = parts[0].trim()
                        sourceSubcategory = parts[1].trim()
                        break
                    }
                }
            }

            val currency = ImportNormalizer.normalizeCurrency(cell(currIdx), defaultCurrency)
            val fee = abs(ImportNormalizer.parseAmount(cell(feeIdx)) ?: 0.0)

            // Preserve both Note and Description cleanly
            val cleanTitle = when {
                rawTitle.isNotBlank() -> rawTitle.replace("\n", " ").trim().take(120)
                rawNotes.isNotBlank() -> rawNotes.replace("\n", " ").trim().take(120)
                resolvedType == "TRANSFER" -> "Transfer: $sourceAccount → $sourceToAccount"
                sourceSubcategory.isNotBlank() -> sourceSubcategory
                sourceCategory.isNotBlank() -> sourceCategory
                else -> "Imported Record"
            }

            val combinedNotes = buildString {
                if (rawNotes.isNotBlank() && !rawNotes.trim().equals(cleanTitle, ignoreCase = true)) {
                    append(rawNotes.trim())
                }
                if (rawTitle.isNotBlank() && rawTitle.length > 120) {
                    if (isNotEmpty()) append(" | ")
                    append(rawTitle.trim())
                }
            }

            drafts.add(
                ImportTransactionDraft(
                    sourceRowNumber = rowOffset + 2, // 1-based Excel row (after header)
                    sourceUid = rawRef.takeIf { it.isNotBlank() },
                    dateMillis = parsedDate ?: System.currentTimeMillis(),
                    rawDateText = rawDate,
                    hasValidDate = parsedDate != null,
                    type = resolvedType,
                    amount = absAmount,
                    currency = currency,
                    sourceAccountName = sourceAccount,
                    sourceToAccountName = sourceToAccount,
                    sourceCategoryName = sourceCategory.ifBlank {
                        when (resolvedType) {
                            "INCOME" -> "Other Income"
                            "TRANSFER" -> "Transfers & Movements"
                            else -> "Other Expenses"
                        }
                    },
                    sourceSubcategoryName = sourceSubcategory,
                    title = cleanTitle,
                    notes = combinedNotes,
                    fee = fee,
                    referenceCode = rawRef,
                    tags = rawTags,
                    isSampleRow = isSampleRow,
                    isIncluded = !isSampleRow && absAmount > 0.0 && parsedDate != null
                )
            )
        }

        return drafts
    }

    // =========================================================================
    // 3. JSON / GFINANCE BACKUP (.json / .gfenc) PARSER
    // =========================================================================

    private fun parseJson(
        metadata: ImportFileMetadata,
        bytes: ByteArray,
        defaultCurrency: String,
        passphrase: String?,
        accountEmail: String
    ): ParsedImportDocument {
        val rawText = String(bytes, Charsets.UTF_8).removePrefix("\uFEFF").trim()
        if (rawText.isBlank()) {
            return ParsedImportDocument(
                metadata = metadata,
                sheets = emptyList(),
                selectedSheetId = "",
                isStructuredNative = true,
                parserWarnings = listOf("JSON file is empty.")
            )
        }

        // Handle encrypted GFinance .gfenc envelopes cleanly
        val plainText = if (BackupCrypto.isEncryptedEnvelope(rawText)) {
            val needsCustom = BackupCrypto.requiresCustomPassphrase(rawText)
            if (needsCustom && passphrase.isNullOrBlank()) {
                return ParsedImportDocument(
                    metadata = metadata,
                    sheets = emptyList(),
                    selectedSheetId = "",
                    isStructuredNative = true,
                    requiresPassphrase = true,
                    parserWarnings = listOf("This backup file is encrypted. Enter your recovery passphrase to unlock and inspect it.")
                )
            }
            val decrypted = BackupCrypto.decrypt(rawText, accountEmail, passphrase)
            if (decrypted.isFailure) {
                return ParsedImportDocument(
                    metadata = metadata,
                    sheets = emptyList(),
                    selectedSheetId = "",
                    isStructuredNative = true,
                    requiresPassphrase = true,
                    parserWarnings = listOf("Decryption failed: ${decrypted.exceptionOrNull()?.localizedMessage ?: "Incorrect passphrase"}")
                )
            }
            decrypted.getOrThrow()
        } else {
            rawText
        }

        return try {
            if (plainText.startsWith("[")) {
                parseGenericJsonArray(metadata, JSONArray(plainText), defaultCurrency)
            } else {
                val root = JSONObject(plainText)
                val dataObj = if (root.has("data") && root.optJSONObject("data") != null) {
                    root.getJSONObject("data")
                } else {
                    root
                }

                if (dataObj.has("transactions") || dataObj.has("accounts")) {
                    parseGFinanceBackupJson(metadata, root, dataObj, defaultCurrency)
                } else {
                    // Find any nested array of objects (records, entries, items, expenses)
                    val arrayKey = listOf("records", "entries", "items", "expenses", "ledger")
                        .firstOrNull { dataObj.optJSONArray(it) != null }
                    if (arrayKey != null) {
                        parseGenericJsonArray(metadata, dataObj.getJSONArray(arrayKey), defaultCurrency)
                    } else {
                        ParsedImportDocument(
                            metadata = metadata,
                            sheets = emptyList(),
                            selectedSheetId = "",
                            isStructuredNative = true,
                            parserWarnings = listOf("JSON file does not contain a recognizable transactions array.")
                        )
                    }
                }
            }
        } catch (e: Exception) {
            ParsedImportDocument(
                metadata = metadata,
                sheets = emptyList(),
                selectedSheetId = "",
                isStructuredNative = true,
                parserWarnings = listOf("Invalid JSON format: ${e.localizedMessage}")
            )
        }
    }

    private fun parseGFinanceBackupJson(
        metadata: ImportFileMetadata,
        root: JSONObject,
        dataObj: JSONObject,
        defaultCurrency: String
    ): ParsedImportDocument {
        val sourceAccounts = mutableListOf<SourceAccountHint>()
        val accountIdToHint = mutableMapOf<Long, SourceAccountHint>()

        val accArray = dataObj.optJSONArray("accounts")
        if (accArray != null) {
            for (i in 0 until accArray.length()) {
                val obj = accArray.optJSONObject(i) ?: continue
                val id = obj.optLong("id", i.toLong() + 1L)
                val name = ImportNormalizer.cleanDisplayName(obj.optString("name", "Account $id"))
                val currency = ImportNormalizer.normalizeCurrency(obj.optString("currency", defaultCurrency), defaultCurrency)
                val (infType, infGroup) = ImportNormalizer.inferAccountClassification(name, obj.optString("group", ""))
                val hint = SourceAccountHint(
                    sourceId = id.toString(),
                    name = name,
                    type = obj.optString("type", infType).ifBlank { infType },
                    group = obj.optString("group", infGroup).ifBlank { infGroup },
                    currency = currency,
                    initialBalance = obj.optDouble("initialBalance", obj.optDouble("openingBalance", 0.0)),
                    currentBalance = obj.optDouble("currentBalance", 0.0),
                    description = obj.optString("description", "")
                )
                accountIdToHint[id] = hint
                sourceAccounts.add(hint)
            }
        }

        val sourceCategories = mutableListOf<SourceCategoryHint>()
        val catArray = dataObj.optJSONArray("customCategories") ?: dataObj.optJSONArray("categories")
        if (catArray != null) {
            for (i in 0 until catArray.length()) {
                val obj = catArray.optJSONObject(i) ?: continue
                val name = ImportNormalizer.cleanDisplayName(obj.optString("name", ""))
                if (name.isBlank()) continue
                val type = obj.optString("type", "EXPENSE").uppercase(Locale.ROOT)
                val subs = obj.optString("subcategoriesCsv", "")
                    .split(",")
                    .map { ImportNormalizer.cleanDisplayName(it) }
                    .filter { it.isNotBlank() }
                sourceCategories.add(
                    SourceCategoryHint(
                        sourceId = obj.optString("id", i.toString()),
                        name = name,
                        type = if (type == "INCOME") "INCOME" else "EXPENSE",
                        subcategories = subs
                    )
                )
            }
        }

        val drafts = mutableListOf<ImportTransactionDraft>()
        var incomeCount = 0
        var expenseCount = 0
        var transferCount = 0

        val txArray = dataObj.optJSONArray("transactions")
        if (txArray != null) {
            for (i in 0 until txArray.length()) {
                val obj = txArray.optJSONObject(i) ?: continue
                val rawType = obj.optString("type", "EXPENSE")
                val type = normalizeTransactionTypeWithSwahili(rawType)

                val fromId = if (obj.has("fromAccountId") && !obj.isNull("fromAccountId")) obj.optLong("fromAccountId", -1L) else -1L
                val toId = if (obj.has("toAccountId") && !obj.isNull("toAccountId")) obj.optLong("toAccountId", -1L) else -1L
                val altAccId = if (obj.has("accountId") && !obj.isNull("accountId")) obj.optLong("accountId", -1L) else -1L

                val resolvedFromId = when {
                    type == "INCOME" -> if (toId > 0L) toId else if (fromId > 0L) fromId else altAccId
                    else -> if (fromId > 0L) fromId else if (altAccId > 0L) altAccId else toId
                }
                val resolvedToId = if (type == "TRANSFER" && toId > 0L) toId else -1L

                // Resolve account names via data.accounts[] (or fallback to explicit name field)
                val fromAccountName = accountIdToHint[resolvedFromId]?.name
                    ?: ImportNormalizer.cleanDisplayName(obj.optString("accountName", obj.optString("fromAccountName", "")))
                val toAccountName = if (type == "TRANSFER") {
                    accountIdToHint[resolvedToId]?.name
                        ?: ImportNormalizer.cleanDisplayName(obj.optString("toAccountName", ""))
                } else ""

                val amount = abs(obj.optDouble("amount", 0.0))
                val currency = ImportNormalizer.normalizeCurrency(
                    obj.optString("currency", accountIdToHint[resolvedFromId]?.currency ?: defaultCurrency),
                    defaultCurrency
                )
                val dateMillis = obj.optLong("dateMillis", 0L).takeIf { it > 0L }
                    ?: ImportNormalizer.parseFlexibleDate(obj.optString("date", ""))

                val cat = ImportNormalizer.cleanDisplayName(obj.optString("category", "")).ifBlank {
                    when (type) {
                        "INCOME" -> "Other Income"
                        "TRANSFER" -> "Transfers & Movements"
                        else -> "Other Expenses"
                    }
                }
                val subcat = ImportNormalizer.cleanDisplayName(obj.optString("subcategory", ""))
                val title = ImportNormalizer.cleanDisplayName(obj.optString("title", "")).ifBlank { cat }
                val notes = ImportNormalizer.cleanDisplayName(obj.optString("notes", ""))
                val fee = abs(obj.optDouble("transferRateOrFee", obj.optDouble("fee", 0.0)))
                val refCode = obj.optString("referenceCode", "")
                val sourceId = obj.optString("sourceId", "").ifBlank {
                    val txId = obj.optLong("id", 0L)
                    if (txId > 0L) "json_tx_$txId" else null
                }

                when (type) {
                    "INCOME" -> incomeCount++
                    "TRANSFER" -> transferCount++
                    else -> expenseCount++
                }

                drafts.add(
                    ImportTransactionDraft(
                        sourceRowNumber = i + 1,
                        sourceUid = sourceId,
                        dateMillis = dateMillis ?: System.currentTimeMillis(),
                        rawDateText = dateMillis?.toString() ?: obj.optString("date", ""),
                        hasValidDate = dateMillis != null,
                        type = type,
                        amount = amount,
                        currency = currency,
                        sourceAccountName = fromAccountName,
                        sourceToAccountName = toAccountName,
                        sourceCategoryName = cat,
                        sourceSubcategoryName = subcat,
                        title = title,
                        notes = notes,
                        fee = fee,
                        referenceCode = refCode,
                        isIncluded = amount > 0.0 && dateMillis != null
                    )
                )
            }
        }

        val backupFormatLabel = root.optString("backup_format", "GFinance JSON")
        val sampleGrid = drafts.take(8).map { d ->
            listOf(
                d.type,
                d.sourceAccountName.ifBlank { "Unassigned" },
                d.sourceCategoryName,
                d.sourceSubcategoryName,
                String.format(Locale.US, "%,.0f %s", d.amount, d.currency),
                d.title
            )
        }
        val sheet = DatasetSheet(
            id = "json_main",
            name = backupFormatLabel,
            headers = listOf("Type", "Account", "Category", "Subcategory", "Amount", "Title"),
            rows = sampleGrid,
            isStructuredNative = true,
            summaryStats = mapOf(
                "Accounts" to sourceAccounts.size,
                "Categories" to sourceCategories.size,
                "Expenses" to expenseCount,
                "Income" to incomeCount,
                "Transfers" to transferCount
            )
        )

        return ParsedImportDocument(
            metadata = metadata,
            sheets = listOf(sheet),
            selectedSheetId = sheet.id,
            isStructuredNative = true,
            sourceAccounts = sourceAccounts,
            sourceCategories = sourceCategories,
            drafts = drafts
        )
    }

    private fun parseGenericJsonArray(
        metadata: ImportFileMetadata,
        array: JSONArray,
        defaultCurrency: String
    ): ParsedImportDocument {
        val keyOrder = linkedSetOf<String>()
        for (i in 0 until minOf(array.length(), 30)) {
            val obj = array.optJSONObject(i) ?: continue
            val it = obj.keys()
            while (it.hasNext()) keyOrder.add(it.next())
        }
        val headers = keyOrder.toList()
        val rows = mutableListOf<List<String>>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            rows.add(headers.map { k -> if (obj.isNull(k)) "" else obj.opt(k)?.toString().orEmpty() })
        }
        val sheet = DatasetSheet(id = "json_array", name = "JSON Records", headers = headers, rows = rows)
        return buildTabularDocument(metadata, listOf(sheet), sheet.id, defaultCurrency, isDate1904 = false)
    }
}
