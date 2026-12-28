package com.example.data.migration

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.zip.ZipInputStream

class MmBakImportAdapter : ImportAdapter {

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
        return try {
            val tempFile = copyUriToTempFile(context, uri)
            val dbFile = extractIfZip(context, tempFile)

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

            val db = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            try {
                accountsCount = queryCount(db, "ASSETS")
                categoriesCount = queryCount(db, "ZCATEGORY")
                currenciesCount = queryCount(db, "CURRENCY")
                transactionsCount = queryCount(db, "INOUTCOME")

                // Approximate transfer pairs
                if (tableExists(db, "INOUTCOME") && columnExists(db, "INOUTCOME", "toAssetUid")) {
                    val cursor = db.rawQuery("SELECT COUNT(*) FROM INOUTCOME WHERE toAssetUid IS NOT NULL AND toAssetUid > 0", null)
                    cursor.use {
                        if (it.moveToFirst()) {
                            transfersCount = it.getInt(0) / 2 // Reconstructed pairs
                        }
                    }
                }
            } finally {
                db.close()
                tempFile.delete()
                if (dbFile != tempFile) dbFile.delete()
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
        }
    }

    override suspend fun extract(context: Context, uri: Uri): NormalizedFinancialPackage {
        val tempFile = copyUriToTempFile(context, uri)
        val dbFile = extractIfZip(context, tempFile)

        val accounts = mutableListOf<NormalizedAccount>()
        val categories = mutableListOf<NormalizedCategory>()
        val rawTransactions = mutableListOf<NormalizedTransaction>()
        val currencies = mutableListOf<NormalizedCurrency>()
        val accountGroups = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        val db = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        try {
            // 1. Currencies
            if (tableExists(db, "CURRENCY")) {
                val cursor = db.rawQuery("SELECT * FROM CURRENCY", null)
                cursor.use {
                    val codeCol = it.getColumnIndex("name") // often code is in name or unit
                    val symCol = it.getColumnIndex("unit")
                    while (it.moveToNext()) {
                        val code = if (codeCol != -1) it.getString(codeCol) else "TZS"
                        val symbol = if (symCol != -1) it.getString(symCol) else "/="
                        currencies.add(
                            NormalizedCurrency(
                                code = code ?: "TZS",
                                name = code ?: "Currency",
                                symbol = symbol ?: "/="
                            )
                        )
                    }
                }
            }

            // 2. Account Groups
            val groupMap = mutableMapOf<Long, String>()
            if (tableExists(db, "ASSETGROUP")) {
                val cursor = db.rawQuery("SELECT * FROM ASSETGROUP", null)
                cursor.use {
                    val uidCol = it.getColumnIndex("uid")
                    val nameCol = it.getColumnIndex("name")
                    while (it.moveToNext()) {
                        val uid = if (uidCol != -1) it.getLong(uidCol) else 0L
                        val name = if (nameCol != -1) it.getString(nameCol) else "Banks"
                        if (name != null) {
                            groupMap[uid] = name
                            accountGroups.add(name)
                        }
                    }
                }
            }

            // 3. Accounts (from ASSETS)
            val accountIdToName = mutableMapOf<Long, String>()
            if (tableExists(db, "ASSETS")) {
                val cursor = db.rawQuery("SELECT * FROM ASSETS", null)
                cursor.use {
                    val uidCol = it.getColumnIndex("uid")
                    val nameCol = it.getColumnIndex("name")
                    val groupUidCol = it.getColumnIndex("groupUid")
                    val balanceCol = it.getColumnIndex("balance")
                    val curCol = it.getColumnIndex("currency")
                    while (it.moveToNext()) {
                        val uid = if (uidCol != -1) it.getLong(uidCol) else 0L
                        val name = if (nameCol != -1) it.getString(nameCol) ?: "Account $uid" else "Account $uid"
                        val grpUid = if (groupUidCol != -1) it.getLong(groupUidCol) else 0L
                        val bal = if (balanceCol != -1) it.getDouble(balanceCol) else 0.0
                        val cur = if (curCol != -1) it.getString(curCol) ?: "TZS" else "TZS"

                        accountIdToName[uid] = name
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
                val cursor = db.rawQuery("SELECT * FROM ZCATEGORY", null)
                cursor.use {
                    val uidCol = it.getColumnIndex("uid")
                    val nameCol = it.getColumnIndex("name")
                    val parentUidCol = it.getColumnIndex("parentUid")
                    val typeCol = it.getColumnIndex("type") // 0 = Expense, 1 = Income or vice versa
                    while (it.moveToNext()) {
                        val uid = if (uidCol != -1) it.getLong(uidCol) else 0L
                        val name = if (nameCol != -1) it.getString(nameCol) ?: "Category $uid" else "Category $uid"
                        val pUid = if (parentUidCol != -1) it.getLong(parentUidCol) else 0L
                        val rawType = if (typeCol != -1) it.getInt(typeCol) else 0
                        val type = if (rawType == 1) "INCOME" else "EXPENSE"

                        val normCat = NormalizedCategory(
                            sourceId = uid.toString(),
                            name = name,
                            type = type,
                            parentSourceId = if (pUid > 0) pUid.toString() else null
                        )
                        categoryIdToCategory[uid] = normCat
                        categories.add(normCat)
                    }
                }
            }

            // 5. Transactions & Transfers (from INOUTCOME)
            if (tableExists(db, "INOUTCOME")) {
                val cursor = db.rawQuery("SELECT * FROM INOUTCOME", null)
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

                    while (it.moveToNext()) {
                        val uid = if (uidCol != -1) it.getLong(uidCol) else 0L
                        val aUid = if (assetUidCol != -1) it.getLong(assetUidCol) else 0L
                        val toAUid = if (toAssetUidCol != -1) it.getLong(toAssetUidCol) else 0L
                        val cUid = if (ctgUidCol != -1) it.getLong(ctgUidCol) else 0L
                        val transUid = if (txUidTransCol != -1) it.getLong(txUidTransCol) else 0L
                        val amt = if (moneyCol != -1) it.getDouble(moneyCol) else 0.0
                        val dateRaw = if (dateCol != -1) it.getString(dateCol) else null
                        val memo = if (memoCol != -1) it.getString(memoCol) ?: "" else ""
                        val doType = if (doTypeCol != -1) it.getInt(doTypeCol) else 0

                        val dateMillis = parseDate(dateRaw)
                        val cat = categoryIdToCategory[cUid]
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
                                currency = "TZS",
                                type = type,
                                accountSourceId = aUid.toString(),
                                accountName = accountIdToName[aUid],
                                categorySourceId = cUid.toString(),
                                categoryName = cat?.name,
                                subcategoryName = if (cat?.parentSourceId != null) cat.name else "",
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
            db.close()
            tempFile.delete()
            if (dbFile != tempFile) dbFile.delete()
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
        try {
            val zis = ZipInputStream(file.inputStream())
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory && (entry.name.endsWith(".db", true) || entry.name.endsWith(".sqlite", true) || entry.name.contains("money", true) || entry.name.contains("finance", true))) {
                    val extracted = File(context.cacheDir, "extracted_${System.currentTimeMillis()}.db")
                    FileOutputStream(extracted).use { out ->
                        zis.copyTo(out)
                    }
                    zis.close()
                    return extracted
                }
                entry = zis.nextEntry
            }
            zis.close()
        } catch (_: Exception) {}
        return file
    }

    private fun tableExists(db: SQLiteDatabase, tableName: String): Boolean {
        val cursor = db.rawQuery("SELECT name FROM sqlite_master WHERE type='table' AND LOWER(name)=LOWER(?)", arrayOf(tableName))
        cursor.use { return it.count > 0 }
    }

    private fun columnExists(db: SQLiteDatabase, tableName: String, columnName: String): Boolean {
        val cursor = db.rawQuery("PRAGMA table_info($tableName)", null)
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
        if (!tableExists(db, tableName)) return 0
        val cursor = db.rawQuery("SELECT COUNT(*) FROM $tableName", null)
        cursor.use {
            if (it.moveToFirst()) return it.getInt(0)
        }
        return 0
    }

    private fun parseDate(raw: String?): Long {
        if (raw == null) return System.currentTimeMillis()
        val num = raw.toLongOrNull()
        if (num != null) {
            // Check if seconds or milliseconds
            return if (num < 100_000_000_000L) num * 1000L else num
        }
        val patterns = listOf(
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd HH:mm",
            "yyyy-MM-dd",
            "yyyy/MM/dd HH:mm:ss",
            "dd/MM/yyyy HH:mm:ss"
        )
        for (pattern in patterns) {
            try {
                val parsed = SimpleDateFormat(pattern, Locale.US).parse(raw)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {}
        }
        return System.currentTimeMillis()
    }
}
