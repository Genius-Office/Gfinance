package com.example.data.migration

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.zip.ZipInputStream

class MmBakImportAdapter : ImportAdapter {

    companion object {
        private const val MAX_DECOMPRESSED_BYTES = 100L * 1024L * 1024L // 100 MB cap
        private val ALLOWED_TABLES = setOf("CURRENCY", "ASSETGROUP", "ASSETS", "ZCATEGORY", "INOUTCOME")
        private val IDENTIFIER_REGEX = Regex("^[A-Za-z_][A-Za-z0-9_]*$")
        private val DATE_PATTERNS = listOf(
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd HH:mm",
            "yyyy-MM-dd",
            "yyyy/MM/dd HH:mm:ss",
            "dd/MM/yyyy HH:mm:ss"
        )
    }

    private fun cleanupTempDbFiles(file: File?) {
        if (file == null) return
        val basePath = file.absolutePath
        listOf(
            file,
            File("$basePath-wal"),
            File("$basePath-shm"),
            File("$basePath-journal")
        ).forEach { target ->
            try {
                if (target.exists()) target.delete()
            } catch (_: Exception) {}
        }
    }

    override fun detect(context: Context, uri: Uri): Boolean {
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val header = ByteArray(16)
                val read = stream.read(header)
                if (read >= 16) {
                    val headerStr = String(header, 0, 15, Charsets.US_ASCII)
                    // SQLite signature: "SQLite format 3"
                    if (headerStr.startsWith("SQLite format 3")) {
                        return true
                    }
                    // Zip header: PK\u0003\u0004
                    if (header[0] == 0x50.toByte() && header[1] == 0x4B.toByte() && header[2] == 0x03.toByte() && header[3] == 0x04.toByte()) {
                        return true
                    }
                }
                false
            } ?: false
        } catch (_: Exception) {
            false
        }
    }

    override fun analyze(context: Context, uri: Uri): ImportAnalysisResult {
        var tempFile: File? = null
        var dbFile: File? = null
        var db: SQLiteDatabase? = null
        return try {
            tempFile = copyUriToTempFile(context, uri)
            dbFile = extractIfZip(context, tempFile)

            if (!dbFile.exists()) {
                return ImportAnalysisResult(
                    formatName = "MMBAK / SQLite",
                    isSupported = false,
                    errorMessage = "Could not locate valid database inside file."
                )
            }

            var accountsCount = 0
            var categoriesCount = 0
            var transactionsCount = 0
            var transfersCount = 0
            var currenciesCount = 0

            db = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            accountsCount = queryCount(db, "ASSETS")
            categoriesCount = queryCount(db, "ZCATEGORY")
            currenciesCount = queryCount(db, "CURRENCY")
            transactionsCount = queryCount(db, "INOUTCOME")

            // Approximate transfer pairs
            if (tableExists(db, "INOUTCOME") && columnExists(db, "INOUTCOME", "toAssetUid")) {
                val cursor = db.rawQuery("SELECT COUNT(*) FROM `INOUTCOME` WHERE toAssetUid IS NOT NULL AND toAssetUid > 0", null)
                cursor.use {
                    if (it.moveToFirst()) {
                        transfersCount = it.getInt(0) / 2 // Reconstructed pairs
                    }
                }
            }

            ImportAnalysisResult(
                formatName = "MMBAK (SQLite Financial Database)",
                isSupported = true,
                accountsCount = accountsCount,
                categoriesCount = categoriesCount,
                transactionsCount = transactionsCount,
                transfersCount = transfersCount,
                currenciesCount = currenciesCount
            )
        } catch (e: Exception) {
            ImportAnalysisResult(
                formatName = "MMBAK",
                isSupported = false,
                errorMessage = "Failed to analyze MMBAK file: ${e.localizedMessage}"
            )
        } finally {
            try { db?.close() } catch (_: Exception) {}
            if (dbFile != null && dbFile != tempFile) {
                cleanupTempDbFiles(dbFile)
            }
            cleanupTempDbFiles(tempFile)
        }
    }

    override suspend fun extract(context: Context, uri: Uri): NormalizedFinancialPackage {
        var tempFile: File? = null
        var dbFile: File? = null
        var db: SQLiteDatabase? = null

        val accounts = mutableListOf<NormalizedAccount>()
        val categories = mutableListOf<NormalizedCategory>()
        val rawTransactions = mutableListOf<NormalizedTransaction>()
        val currencies = mutableListOf<NormalizedCurrency>()
        val accountGroups = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        try {
            tempFile = copyUriToTempFile(context, uri)
            dbFile = extractIfZip(context, tempFile)
            db = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)

            // Hoist SimpleDateFormat instances once per extract() call (out of row loop)
            val dateFormatters = DATE_PATTERNS.map { SimpleDateFormat(it, Locale.US) }

            // 1. Currencies
            val currencyUidToCode = mutableMapOf<Long, String>()
            var defaultCurrencyCode = "TZS"
            if (tableExists(db, "CURRENCY")) {
                val cursor = db.rawQuery("SELECT * FROM `CURRENCY`", null)
                cursor.use {
                    val uidCol = it.getColumnIndex("uid")
                    val isoCol = it.getColumnIndex("iso")
                    val codeCol = if (isoCol != -1) isoCol else {
                        val c = it.getColumnIndex("code")
                        if (c != -1) c else it.getColumnIndex("name")
                    }
                    val nameCol = it.getColumnIndex("name")
                    val symCol = it.getColumnIndex("unit")
                    val isDefCol = it.getColumnIndex("isDefault")
                    while (it.moveToNext()) {
                        val uid = if (uidCol != -1 && !it.isNull(uidCol)) it.getLong(uidCol) else 0L
                        val rawCode = if (codeCol != -1 && !it.isNull(codeCol)) it.getString(codeCol)?.trim() else null
                        val rawName = if (nameCol != -1 && !it.isNull(nameCol)) it.getString(nameCol)?.trim() else null
                        val code = rawCode?.takeIf { s -> s.isNotBlank() }
                            ?: rawName?.takeIf { s -> s.isNotBlank() }
                            ?: "TZS"
                        val symbol = if (symCol != -1 && !it.isNull(symCol)) it.getString(symCol) ?: "/=" else "/="
                        val isDef = if (isDefCol != -1 && !it.isNull(isDefCol)) it.getInt(isDefCol) == 1 else false

                        if (uid > 0L) currencyUidToCode[uid] = code
                        if (isDef || currencies.isEmpty()) defaultCurrencyCode = code

                        currencies.add(
                            NormalizedCurrency(
                                code = code,
                                name = rawName?.takeIf { s -> s.isNotBlank() } ?: code,
                                symbol = symbol,
                                isDefault = isDef
                            )
                        )
                    }
                }
            }

            // 2. Account Groups
            val groupMap = mutableMapOf<Long, String>()
            if (tableExists(db, "ASSETGROUP")) {
                val cursor = db.rawQuery("SELECT * FROM `ASSETGROUP`", null)
                cursor.use {
                    val uidCol = it.getColumnIndex("uid")
                    val nameCol = it.getColumnIndex("name")
                    while (it.moveToNext()) {
                        val uid = if (uidCol != -1 && !it.isNull(uidCol)) it.getLong(uidCol) else 0L
                        val name = if (nameCol != -1 && !it.isNull(nameCol)) it.getString(nameCol) else "Banks"
                        if (!name.isNullOrBlank()) {
                            groupMap[uid] = name
                            accountGroups.add(name)
                        }
                    }
                }
            }

            // 3. Accounts (from ASSETS)
            val accountIdToName = mutableMapOf<Long, String>()
            val accountIdToCurrency = mutableMapOf<Long, String>()
            if (tableExists(db, "ASSETS")) {
                val cursor = db.rawQuery("SELECT * FROM `ASSETS`", null)
                cursor.use {
                    val uidCol = it.getColumnIndex("uid")
                    val nameCol = it.getColumnIndex("name")
                    val groupUidCol = it.getColumnIndex("groupUid")
                    val balanceCol = it.getColumnIndex("balance")
                    val curCol = it.getColumnIndex("currency")
                    val curUidCol = it.getColumnIndex("currencyUid")
                    while (it.moveToNext()) {
                        val uid = if (uidCol != -1 && !it.isNull(uidCol)) it.getLong(uidCol) else 0L
                        val name = if (nameCol != -1 && !it.isNull(nameCol)) it.getString(nameCol) ?: "Account $uid" else "Account $uid"
                        val grpUid = if (groupUidCol != -1 && !it.isNull(groupUidCol)) it.getLong(groupUidCol) else 0L
                        val bal = if (balanceCol != -1 && !it.isNull(balanceCol)) it.getDouble(balanceCol) else 0.0
                        val rawCurStr = if (curCol != -1 && !it.isNull(curCol)) it.getString(curCol)?.trim() else null
                        val curUid = if (curUidCol != -1 && !it.isNull(curUidCol)) it.getLong(curUidCol) else 0L
                        val cur = rawCurStr?.takeIf { s -> s.isNotBlank() }
                            ?: currencyUidToCode[curUid]
                            ?: defaultCurrencyCode

                        accountIdToName[uid] = name
                        accountIdToCurrency[uid] = cur
                        accounts.add(
                            NormalizedAccount(
                                sourceId = uid.toString(),
                                name = name,
                                groupName = groupMap[grpUid] ?: "Banks",
                                currency = cur,
                                openingBalance = bal,
                                currentBalance = bal
                            )
                        )
                    }
                }
            }

            // 4. Categories (from ZCATEGORY)
            val categoryIdToCategory = mutableMapOf<Long, NormalizedCategory>()
            if (tableExists(db, "ZCATEGORY")) {
                val cursor = db.rawQuery("SELECT * FROM `ZCATEGORY`", null)
                cursor.use {
                    val uidCol = it.getColumnIndex("uid")
                    val nameCol = it.getColumnIndex("name")
                    val parentUidCol = it.getColumnIndex("parentUid")
                    val typeCol = it.getColumnIndex("type") // 0 = Expense, 1 = Income or vice versa
                    while (it.moveToNext()) {
                        val uid = if (uidCol != -1 && !it.isNull(uidCol)) it.getLong(uidCol) else 0L
                        val name = if (nameCol != -1 && !it.isNull(nameCol)) it.getString(nameCol) ?: "Category $uid" else "Category $uid"
                        val pUid = if (parentUidCol != -1 && !it.isNull(parentUidCol)) it.getLong(parentUidCol) else 0L
                        val rawType = if (typeCol != -1 && !it.isNull(typeCol)) it.getInt(typeCol) else 0
                        val type = if (rawType == 1) "INCOME" else "EXPENSE"

                        val normCat = NormalizedCategory(
                            sourceId = uid.toString(),
                            name = name,
                            type = type,
                            parentSourceId = if (pUid > 0) pUid.toString() else null
                        )
                        categoryIdToCategory[uid] = normCat
                    }
                }
                // Resolve parentName now that all categories are loaded
                categoryIdToCategory.entries.forEach { entry ->
                    val cat = entry.value
                    val parentUid = cat.parentSourceId?.toLongOrNull()
                    val parentName = if (parentUid != null) categoryIdToCategory[parentUid]?.name else null
                    val resolved = if (parentName != null) cat.copy(parentName = parentName) else cat
                    categoryIdToCategory[entry.key] = resolved
                    categories.add(resolved)
                }
            }

            // 5. Transactions & Transfers (from INOUTCOME)
            if (tableExists(db, "INOUTCOME")) {
                val cursor = db.rawQuery("SELECT * FROM `INOUTCOME`", null)
                cursor.use {
                    val uidCol = it.getColumnIndex("uid")
                    val assetUidCol = it.getColumnIndex("assetUid")
                    val toAssetUidCol = it.getColumnIndex("toAssetUid")
                    val ctgUidCol = if (it.getColumnIndex("ctgUid") != -1) it.getColumnIndex("ctgUid") else it.getColumnIndex("categoryUid")
                    val txUidTransCol = it.getColumnIndex("txUidTrans")
                    val moneyCol = if (it.getColumnIndex("money") != -1) it.getColumnIndex("money") else it.getColumnIndex("amount")
                    val dateCol = if (it.getColumnIndex("date") != -1) it.getColumnIndex("date") else it.getColumnIndex("datetime")
                    val memoCol = it.getColumnIndex("memo")
                    val doTypeCol = it.getColumnIndex("doType")
                    val curCol = it.getColumnIndex("currency")
                    val curUidCol = it.getColumnIndex("currencyUid")

                    while (it.moveToNext()) {
                        val uid = if (uidCol != -1 && !it.isNull(uidCol)) it.getLong(uidCol) else 0L
                        val aUid = if (assetUidCol != -1 && !it.isNull(assetUidCol)) it.getLong(assetUidCol) else 0L
                        val toAUid = if (toAssetUidCol != -1 && !it.isNull(toAssetUidCol)) it.getLong(toAssetUidCol) else 0L
                        val cUid = if (ctgUidCol != -1 && !it.isNull(ctgUidCol)) it.getLong(ctgUidCol) else 0L
                        val transUid = if (txUidTransCol != -1 && !it.isNull(txUidTransCol)) it.getLong(txUidTransCol) else 0L
                        val amt = if (moneyCol != -1 && !it.isNull(moneyCol)) it.getDouble(moneyCol) else 0.0
                        val dateRaw = if (dateCol != -1 && !it.isNull(dateCol)) it.getString(dateCol) else null
                        val memo = if (memoCol != -1 && !it.isNull(memoCol)) it.getString(memoCol) ?: "" else ""
                        val doType = if (doTypeCol != -1 && !it.isNull(doTypeCol)) it.getInt(doTypeCol) else 0
                        val rawCur = if (curCol != -1 && !it.isNull(curCol)) it.getString(curCol)?.trim() else null
                        val curUid = if (curUidCol != -1 && !it.isNull(curUidCol)) it.getLong(curUidCol) else 0L
                        val txCurrency = rawCur?.takeIf { s -> s.isNotBlank() }
                            ?: currencyUidToCode[curUid]
                            ?: accountIdToCurrency[aUid]
                            ?: defaultCurrencyCode

                        val dateMillis = parseDate(dateRaw, dateFormatters)
                        val cat = categoryIdToCategory[cUid]
                        val parentCat = cat?.parentSourceId?.toLongOrNull()?.let { pId -> categoryIdToCategory[pId] }
                        val resolvedCategoryName = if (parentCat != null) parentCat.name else cat?.name
                        val resolvedSubcategoryName = if (parentCat != null) cat?.name.orEmpty() else ""

                        val isTransfer = toAUid > 0 || transUid > 0 || doType == 2

                        val type = when {
                            isTransfer -> "TRANSFER"
                            doType == 1 || (cat?.type == "INCOME") -> "INCOME"
                            else -> "EXPENSE"
                        }

                        rawTransactions.add(
                            NormalizedTransaction(
                                sourceId = uid.toString(),
                                title = memo.ifBlank { cat?.name ?: if (isTransfer) "Transfer" else "Transaction" },
                                amount = kotlin.math.abs(amt),
                                currency = txCurrency,
                                type = type,
                                accountSourceId = aUid.toString(),
                                accountName = accountIdToName[aUid],
                                categorySourceId = cUid.toString(),
                                categoryName = resolvedCategoryName,
                                subcategoryName = resolvedSubcategoryName,
                                dateMillis = dateMillis,
                                notes = memo,
                                isTransfer = isTransfer,
                                transferPairSourceId = if (transUid > 0) transUid.toString() else null,
                                targetAccountSourceId = if (toAUid > 0) toAUid.toString() else null,
                                targetAccountName = if (toAUid > 0) accountIdToName[toAUid] else null
                            )
                        )
                    }
                }
            }
        } finally {
            try { db?.close() } catch (_: Exception) {}
            if (dbFile != null && dbFile != tempFile) {
                cleanupTempDbFiles(dbFile)
            }
            cleanupTempDbFiles(tempFile)
        }

        // Reconstruct transfers
        val (finalTransactions, finalTransfers) = ReconciliationEngine.reconstructTransfers(rawTransactions)

        return NormalizedFinancialPackage(
            manifest = BackupManifest(
                backupFormat = "MMBAK",
                backupVersion = 2,
                totalTransactions = finalTransactions.size,
                totalAccounts = accounts.size,
                totalCategories = categories.size,
                totalTransfers = finalTransfers.size
            ),
            currencies = currencies,
            accountGroups = accountGroups,
            accounts = accounts,
            categories = categories,
            transactions = finalTransactions,
            transfers = finalTransfers,
            warnings = warnings
        )
    }

    private fun copyUriToTempFile(context: Context, uri: Uri): File {
        val temp = File(context.cacheDir, "mmbak_import_temp_${System.currentTimeMillis()}.bin")
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(temp).use { output ->
                input.copyTo(output)
            }
        }
        return temp
    }

    private fun extractIfZip(context: Context, file: File): File {
        var extracted: File? = null
        try {
            ZipInputStream(file.inputStream()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && (
                            entry.name.endsWith(".db", true) ||
                            entry.name.endsWith(".sqlite", true) ||
                            entry.name.contains("money", true) ||
                            entry.name.contains("finance", true)
                        )
                    ) {
                        val target = File(context.cacheDir, "extracted_${System.currentTimeMillis()}.db")
                        extracted = target
                        var totalRead = 0L
                        val buffer = ByteArray(8192)
                        FileOutputStream(target).use { out ->
                            while (true) {
                                val count = zis.read(buffer)
                                if (count == -1) break
                                totalRead += count
                                if (totalRead > MAX_DECOMPRESSED_BYTES) {
                                    throw IOException("MMBAK archive exceeds maximum allowed 100 MB decompressed size")
                                }
                                out.write(buffer, 0, count)
                            }
                        }
                        return target
                    }
                    entry = zis.nextEntry
                }
            }
        } catch (e: IOException) {
            cleanupTempDbFiles(extracted)
            if (e.message?.contains("100 MB") == true) {
                throw e
            }
        } catch (_: Exception) {
            cleanupTempDbFiles(extracted)
        }
        return file
    }

    private fun isAllowedTable(tableName: String): Boolean {
        return IDENTIFIER_REGEX.matches(tableName) &&
            tableName.uppercase(Locale.ROOT) in ALLOWED_TABLES
    }

    private fun tableExists(db: SQLiteDatabase, tableName: String): Boolean {
        if (!isAllowedTable(tableName)) return false
        val cursor = db.rawQuery("SELECT name FROM sqlite_master WHERE type='table' AND LOWER(name)=LOWER(?)", arrayOf(tableName))
        cursor.use { return it.count > 0 }
    }

    private fun columnExists(db: SQLiteDatabase, tableName: String, columnName: String): Boolean {
        if (!isAllowedTable(tableName)) return false
        val cursor = db.rawQuery("PRAGMA table_info(`$tableName`)", null)
        cursor.use {
            val nameCol = it.getColumnIndex("name")
            while (it.moveToNext()) {
                if (nameCol != -1 && it.getString(nameCol).equals(columnName, ignoreCase = true)) {
                    return true
                }
            }
        }
        return false
    }

    private fun queryCount(db: SQLiteDatabase, tableName: String): Int {
        if (!isAllowedTable(tableName) || !tableExists(db, tableName)) return 0
        val cursor = db.rawQuery("SELECT COUNT(*) FROM `$tableName`", null)
        cursor.use {
            if (it.moveToFirst()) return it.getInt(0)
        }
        return 0
    }

    private fun parseDate(raw: String?, formatters: List<SimpleDateFormat>): Long {
        if (raw == null) return System.currentTimeMillis()
        val num = raw.toLongOrNull()
        if (num != null) {
            // Check if seconds or milliseconds
            return if (num < 100_000_000_000L) num * 1000L else num
        }
        for (formatter in formatters) {
            try {
                val parsed = formatter.parse(raw)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {}
        }
        return System.currentTimeMillis()
    }
}
