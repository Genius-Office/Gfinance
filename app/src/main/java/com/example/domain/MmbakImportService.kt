package com.example.domain

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import com.example.data.local.AccountEntity
import com.example.data.local.TransactionEntity
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * MMBAK Import Service.
 * Selectively extracts financial data (accounts, categories, subcategories, transactions, transfers, notes)
 * from external .mmbak SQLite databases without copying external application configuration or settings.
 */
object MmbakImportService {

    data class MmbakSourceAccount(
        val sourceId: Long,
        val name: String,
        val type: String = "CHECKING",
        val currency: String = "TZS",
        val balance: Double = 0.0
    )

    data class MmbakSourceCategory(
        val sourceId: Long,
        val name: String,
        val type: String = "EXPENSE",
        val parentId: Long = 0L,
        val subcategories: List<String> = emptyList()
    )

    data class MmbakSourceTransaction(
        val sourceId: Long,
        val dateMillis: Long,
        val title: String,
        val amount: Double,
        val currency: String,
        val type: String, // "EXPENSE", "INCOME", "TRANSFER"
        val sourceAccountId: Long?,
        val targetAccountId: Long?, // For transfers
        val sourceAccountName: String,
        val targetAccountName: String?,
        val categoryName: String,
        val subcategoryName: String,
        val memo: String = "",
        val fee: Double = 0.0,
        val isTransfer: Boolean = false,
        val linkId: Long? = null
    )

    data class MmbakParsedData(
        val fileName: String,
        val fileSize: Long,
        val accounts: List<MmbakSourceAccount>,
        val categories: List<MmbakSourceCategory>,
        val transactions: List<MmbakSourceTransaction>,
        val potentialDuplicatesCount: Int = 0,
        val notesCount: Int = 0,
        val incomeCount: Int = 0,
        val expenseCount: Int = 0,
        val transferCount: Int = 0,
        val warnings: List<String> = emptyList()
    )

    enum class AccountMappingAction {
        LINK_EXISTING,
        CREATE_NEW
    }

    data class AccountMappingItem(
        val sourceAccount: MmbakSourceAccount,
        var action: AccountMappingAction,
        var targetAccountId: Long? = null,
        var targetAccountName: String = ""
    )

    enum class DuplicateStrategy(val label: String, val description: String) {
        SKIP_DUPLICATES("Skip Detected Duplicates (Recommended)", "Do not import transactions that match an existing record"),
        IMPORT_ONLY_NEW("Import Only New Records", "Ensure only unrecorded transactions are added"),
        IMPORT_ALL("Import All Records", "Import every transaction regardless of duplicates")
    }

    data class MmbakImportReport(
        val accountsLinked: Int,
        val accountsCreated: Int,
        val categoriesLinked: Int,
        val categoriesCreated: Int,
        val subcategoriesCreated: Int,
        val incomeImported: Int,
        val expensesImported: Int,
        val transfersImported: Int,
        val duplicatesSkipped: Int,
        val notesImported: Int,
        val unimportedCount: Int = 0,
        val unimportedDetails: List<String> = emptyList()
    )

    private const val MAX_DECOMPRESSED_BYTES = 50L * 1024L * 1024L // 50 MB safety cap

    private fun threadLocalDateFormat(pattern: String): ThreadLocal<SimpleDateFormat> =
        object : ThreadLocal<SimpleDateFormat>() {
            override fun initialValue(): SimpleDateFormat = SimpleDateFormat(pattern, Locale.US)
        }

    private val isoDateFormat = threadLocalDateFormat("yyyy-MM-dd HH:mm:ss")
    private val dateOnlyFormat = threadLocalDateFormat("yyyy-MM-dd")
    private val compactDateFormat = threadLocalDateFormat("yyyyMMdd")

    /**
     * Inspects, validates and extracts financial data from an external .mmbak file.
     * The file is opened in READ-ONLY mode and never modified.
     */
    fun parseMmbakFile(
        context: Context,
        uri: Uri,
        fileName: String,
        existingAccounts: List<AccountEntity>,
        existingTransactions: List<TransactionEntity>,
        defaultCurrency: String = "TZS"
    ): MmbakParsedData {
        val tempDbFile = extractSqliteDatabase(context, uri)
        try {
            val db = SQLiteDatabase.openDatabase(
                tempDbFile.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS
            )

            try {
                // 1. Discover all non-system, non-settings tables
                val allTables = queryTables(db)

                // 2. Extract Accounts
                val sourceAccounts = extractAccounts(db, allTables, defaultCurrency)
                val accountLookup = sourceAccounts.associateBy { it.sourceId }

                // 3. Extract Categories & Subcategories
                val sourceCategories = extractCategories(db, allTables)
                val categoryLookup = sourceCategories.associateBy { it.sourceId }

                // 4. Extract Transactions & Reconstruct Transfers
                val sourceTransactions = extractTransactions(
                    db = db,
                    tables = allTables,
                    accountLookup = accountLookup,
                    categoryLookup = categoryLookup,
                    defaultCurrency = defaultCurrency
                )

                // 5. Count types & notes
                var incomeCount = 0
                var expenseCount = 0
                var transferCount = 0
                var notesCount = 0

                sourceTransactions.forEach { tx ->
                    when (tx.type) {
                        "INCOME" -> incomeCount++
                        "TRANSFER" -> transferCount++
                        else -> expenseCount++
                    }
                    if (tx.memo.isNotBlank()) notesCount++
                }

                // 6. Detect potential duplicates against current transactions
                val potentialDuplicatesCount = detectDuplicates(sourceTransactions, existingTransactions)

                return MmbakParsedData(
                    fileName = fileName,
                    fileSize = tempDbFile.length(),
                    accounts = sourceAccounts,
                    categories = sourceCategories,
                    transactions = sourceTransactions,
                    potentialDuplicatesCount = potentialDuplicatesCount,
                    notesCount = notesCount,
                    incomeCount = incomeCount,
                    expenseCount = expenseCount,
                    transferCount = transferCount
                )
            } finally {
                db.close()
            }
        } finally {
            try {
                if (tempDbFile.exists()) tempDbFile.delete()
            } catch (_: Exception) {}
        }
    }

    /**
     * Extracts the SQLite database file from the URI into a temporary cache file.
     * Handles raw SQLite files or ZIP-packaged SQLite databases with a 50 MB decompression cap.
     */
    private fun extractSqliteDatabase(context: Context, uri: Uri): File {
        val tempFile = File(context.cacheDir, "mmbak_import_inspect_${System.currentTimeMillis()}.db")
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { output ->
                    copyWithCap(input, output, MAX_DECOMPRESSED_BYTES)
                }
            } ?: throw IllegalArgumentException("Cannot open stream for selected .mmbak file.")

            // Inspect header bytes
            val header = ByteArray(16)
            FileInputStream(tempFile).use { fis ->
                fis.read(header)
            }

            val isRawSqlite = header.size >= 15 && String(header, 0, 15, Charsets.US_ASCII) == "SQLite format 3"
            if (isRawSqlite) {
                return tempFile
            }

            // Check if ZIP archive containing SQLite database
            val isZip = header.size >= 4 && header[0] == 0x50.toByte() && header[1] == 0x4B.toByte()
            if (isZip) {
                val unzippedFile = File(context.cacheDir, "mmbak_unzipped_${System.currentTimeMillis()}.db")
                var returnedUnzipped = false
                try {
                    var foundDb = false
                    ZipInputStream(FileInputStream(tempFile)).use { zis ->
                        var entry = zis.nextEntry
                        while (entry != null) {
                            val name = entry.name.lowercase(Locale.ROOT)
                            if (!entry.isDirectory && (name.endsWith(".db") || name.endsWith(".sqlite") || name.endsWith(".sqlite3") || name.contains("data") || name.contains("money"))) {
                                FileOutputStream(unzippedFile).use { out ->
                                    copyWithCap(zis, out, MAX_DECOMPRESSED_BYTES)
                                }
                                foundDb = true
                                break
                            }
                            zis.closeEntry()
                            entry = zis.nextEntry
                        }
                    }

                    if (foundDb && unzippedFile.exists()) {
                        val zipHeader = ByteArray(16)
                        FileInputStream(unzippedFile).use { it.read(zipHeader) }
                        if (zipHeader.size >= 15 && String(zipHeader, 0, 15, Charsets.US_ASCII) == "SQLite format 3") {
                            returnedUnzipped = true
                            return unzippedFile
                        }
                    }
                } finally {
                    try { if (tempFile.exists()) tempFile.delete() } catch (_: Exception) {}
                    if (!returnedUnzipped) {
                        try { if (unzippedFile.exists()) unzippedFile.delete() } catch (_: Exception) {}
                    }
                }
            }

            try { if (tempFile.exists()) tempFile.delete() } catch (_: Exception) {}
            throw IllegalArgumentException("The selected file is not a valid SQLite .mmbak database.")
        } catch (e: Exception) {
            try { if (tempFile.exists()) tempFile.delete() } catch (_: Exception) {}
            throw e
        }
    }

    private fun copyWithCap(input: InputStream, output: FileOutputStream, maxBytes: Long) {
        val buf = ByteArray(16 * 1024)
        var total = 0L
        var read: Int
        while (input.read(buf).also { read = it } != -1) {
            total += read
            if (total > maxBytes) {
                throw IllegalArgumentException(
                    "Database file exceeds the ${maxBytes / (1024L * 1024L)} MB safety limit."
                )
            }
            output.write(buf, 0, read)
        }
    }

    private fun android.database.Cursor.optStringCol(colName: String?, default: String = ""): String {
        if (colName == null) return default
        val idx = getColumnIndex(colName)
        if (idx < 0 || isNull(idx)) return default
        return try { getString(idx) ?: default } catch (_: Exception) { default }
    }

    private fun android.database.Cursor.optLongCol(colName: String?, default: Long = 0L): Long {
        if (colName == null) return default
        val idx = getColumnIndex(colName)
        if (idx < 0 || isNull(idx)) return default
        return try { getLong(idx) } catch (_: Exception) { default }
    }

    private fun android.database.Cursor.optLongOrNullCol(colName: String?): Long? {
        if (colName == null) return null
        val idx = getColumnIndex(colName)
        if (idx < 0 || isNull(idx)) return null
        return try { getLong(idx) } catch (_: Exception) { null }
    }

    private fun android.database.Cursor.optDoubleCol(colName: String?, default: Double = 0.0): Double {
        if (colName == null) return default
        val idx = getColumnIndex(colName)
        if (idx < 0 || isNull(idx)) return default
        return try { getDouble(idx) } catch (_: Exception) { default }
    }

    private fun queryTables(db: SQLiteDatabase): List<String> {
        val tables = mutableListOf<String>()
        db.rawQuery(
            "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' AND name NOT LIKE 'android_%'",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val name = cursor.getString(0)
                val lower = name.lowercase(Locale.ROOT)
                // Filter out internal setting, config, sync, device tables
                val isExcluded = lower.contains("setting") || lower.contains("config") ||
                        lower.contains("pref") || lower.contains("theme") ||
                        lower.contains("sync") || lower.contains("device") ||
                        lower.contains("notice") || lower.contains("help") ||
                        lower.contains("version") || lower.contains("push") ||
                        lower.contains("password") || lower.contains("backup")
                if (!isExcluded) {
                    tables.add(name)
                }
            }
        }
        return tables
    }

    private fun getTableColumns(db: SQLiteDatabase, tableName: String): List<String> {
        val columns = mutableListOf<String>()
        try {
            db.rawQuery("PRAGMA table_info(`$tableName`)", null).use { cursor ->
                val nameIdx = cursor.getColumnIndex("name")
                while (cursor.moveToNext()) {
                    if (nameIdx >= 0) columns.add(cursor.getString(nameIdx))
                }
            }
        } catch (_: Exception) {}
        return columns
    }

    private fun extractAccounts(
        db: SQLiteDatabase,
        tables: List<String>,
        defaultCurrency: String
    ): List<MmbakSourceAccount> {
        val accounts = mutableListOf<MmbakSourceAccount>()

        // Find account table
        val accountTable = tables.firstOrNull { t ->
            val l = t.lowercase(Locale.ROOT)
            l == "account" || l == "asset" || l == "tb_account" || l == "tb_asset" ||
                    l == "accounts" || l == "assets" || l == "card" || l == "cards"
        } ?: tables.firstOrNull { t ->
            val cols = getTableColumns(db, t).map { it.lowercase(Locale.ROOT) }
            cols.any { it.contains("account") || it.contains("asset") } && cols.any { it.contains("name") || it.contains("title") }
        }

        if (accountTable != null) {
            val cols = getTableColumns(db, accountTable)
            val lowerCols = cols.map { it.lowercase(Locale.ROOT) }

            val idCol = cols.getOrNull(lowerCols.indexOfFirst { it == "_id" || it == "id" || it == "uid" || it.contains("id") })
            val nameCol = cols.getOrNull(lowerCols.indexOfFirst { it == "name" || it == "title" || it.contains("name") })
            val typeCol = cols.getOrNull(lowerCols.indexOfFirst { it == "type" || it == "kind" || it == "group" || it.contains("type") })
            val currCol = cols.getOrNull(lowerCols.indexOfFirst { it.contains("curr") })
            val balCol = cols.getOrNull(lowerCols.indexOfFirst { it.contains("amount") || it.contains("balance") || it.contains("money") })

            if (nameCol != null) {
                try {
                    db.rawQuery("SELECT * FROM `$accountTable`", null).use { cursor ->
                        while (cursor.moveToNext()) {
                            val id = cursor.optLongOrNullCol(idCol) ?: (cursor.position.toLong() + 1L)
                            val name = cursor.optStringCol(nameCol)
                            if (name.isBlank()) continue

                            val rawType = cursor.optStringCol(typeCol)
                            val normalizedType = when {
                                rawType.contains("cash", ignoreCase = true) -> "CASH"
                                rawType.contains("save", ignoreCase = true) || rawType.contains("saving", ignoreCase = true) -> "SAVINGS"
                                rawType.contains("invest", ignoreCase = true) -> "INVESTMENT"
                                rawType.contains("card", ignoreCase = true) -> "CREDIT_CARD"
                                else -> "CHECKING"
                            }

                            val curr = cursor.optStringCol(currCol, defaultCurrency)
                            val bal = cursor.optDoubleCol(balCol, 0.0)

                            accounts.add(
                                MmbakSourceAccount(
                                    sourceId = id,
                                    name = name.trim(),
                                    type = normalizedType,
                                    currency = curr.ifBlank { defaultCurrency },
                                    balance = bal
                                )
                            )
                        }
                    }
                } catch (_: Exception) {}
            }
        }

        // If no explicit account table, fallback to single default source account
        if (accounts.isEmpty()) {
            accounts.add(
                MmbakSourceAccount(
                    sourceId = 1L,
                    name = "Imported Account",
                    type = "CHECKING",
                    currency = defaultCurrency
                )
            )
        }

        return accounts
    }

    private fun extractCategories(
        db: SQLiteDatabase,
        tables: List<String>
    ): List<MmbakSourceCategory> {
        val categories = mutableListOf<MmbakSourceCategory>()

        val catTable = tables.firstOrNull { t ->
            val l = t.lowercase(Locale.ROOT)
            l == "category" || l == "tb_category" || l == "categories" || l == "kundi"
        } ?: tables.firstOrNull { t ->
            val cols = getTableColumns(db, t).map { it.lowercase(Locale.ROOT) }
            cols.any { it.contains("category") } && cols.any { it.contains("name") || it.contains("title") }
        }

        if (catTable != null) {
            val cols = getTableColumns(db, catTable)
            val lowerCols = cols.map { it.lowercase(Locale.ROOT) }

            val idCol = cols.getOrNull(lowerCols.indexOfFirst { it == "_id" || it == "id" || it == "uid" || it.contains("id") })
            val nameCol = cols.getOrNull(lowerCols.indexOfFirst { it == "name" || it == "title" || it.contains("name") })
            val typeCol = cols.getOrNull(lowerCols.indexOfFirst { it == "type" || it == "kind" || it.contains("inout") || it.contains("type") })
            val parentCol = cols.getOrNull(lowerCols.indexOfFirst { it.contains("parent") || it == "pid" })

            val rawList = mutableListOf<Triple<Long, String, Long>>()
            val typeMap = mutableMapOf<Long, String>()

            if (nameCol != null) {
                try {
                    db.rawQuery("SELECT * FROM `$catTable`", null).use { cursor ->
                        while (cursor.moveToNext()) {
                            val id = cursor.optLongOrNullCol(idCol) ?: (cursor.position.toLong() + 1L)
                            val name = cursor.optStringCol(nameCol)
                            if (name.isBlank()) continue

                            val pId = cursor.optLongCol(parentCol, 0L)
                            val rawType = cursor.optStringCol(typeCol)
                            val isIncome = rawType == "1" || rawType.contains("income", ignoreCase = true) || rawType.contains("credit", ignoreCase = true)

                            rawList.add(Triple(id, name.trim(), pId))
                            typeMap[id] = if (isIncome) "INCOME" else "EXPENSE"
                        }
                    }
                } catch (_: Exception) {}
            }

            // Also check for separate subcategory table if present
            val subTable = tables.firstOrNull { t ->
                val l = t.lowercase(Locale.ROOT)
                l == "subcategory" || l == "tb_subcategory" || l == "sub_category" || l == "subcategories"
            }

            val subMap = mutableMapOf<Long, MutableList<String>>()

            if (subTable != null) {
                val sCols = getTableColumns(db, subTable)
                val sLowerCols = sCols.map { it.lowercase(Locale.ROOT) }
                val sNameCol = sCols.getOrNull(sLowerCols.indexOfFirst { it == "name" || it == "title" || it.contains("name") })
                val sParentCol = sCols.getOrNull(sLowerCols.indexOfFirst { it.contains("category") || it.contains("parent") })

                if (sNameCol != null && sParentCol != null) {
                    try {
                        db.rawQuery("SELECT * FROM `$subTable`", null).use { cursor ->
                            while (cursor.moveToNext()) {
                                val subName = cursor.optStringCol(sNameCol)
                                if (subName.isBlank()) continue
                                val pId = cursor.optLongCol(sParentCol, 0L)
                                subMap.getOrPut(pId) { mutableListOf() }.add(subName.trim())
                            }
                        }
                    } catch (_: Exception) {}
                }
            }

            // Group hierarchy: parent categories vs child subcategories
            val topParents = rawList.filter { it.third == 0L }
            val childrenByParent = rawList.filter { it.third != 0L }.groupBy { it.third }

            topParents.forEach { (catId, catName, _) ->
                val childNames = (childrenByParent[catId]?.map { it.second } ?: emptyList()).toMutableList()
                subMap[catId]?.let { childNames.addAll(it) }

                categories.add(
                    MmbakSourceCategory(
                        sourceId = catId,
                        name = catName,
                        type = typeMap[catId] ?: "EXPENSE",
                        parentId = 0L,
                        subcategories = childNames.distinct()
                    )
                )
            }

            // In case no parent hierarchy was found, add all raw items
            if (categories.isEmpty() && rawList.isNotEmpty()) {
                rawList.forEach { (id, name, pId) ->
                    categories.add(
                        MmbakSourceCategory(
                            sourceId = id,
                            name = name,
                            type = typeMap[id] ?: "EXPENSE",
                            parentId = pId,
                            subcategories = subMap[id] ?: emptyList()
                        )
                    )
                }
            }
        }

        return categories
    }

    private fun extractTransactions(
        db: SQLiteDatabase,
        tables: List<String>,
        accountLookup: Map<Long, MmbakSourceAccount>,
        categoryLookup: Map<Long, MmbakSourceCategory>,
        defaultCurrency: String
    ): List<MmbakSourceTransaction> {
        val transactions = mutableListOf<MmbakSourceTransaction>()

        val txTable = tables.firstOrNull { t ->
            val l = t.lowercase(Locale.ROOT)
            l == "income_expense" || l == "tb_income_expense" || l == "accountbook" ||
                    l == "transaction" || l == "transactions" || l == "expense" || l == "ledger"
        } ?: tables.firstOrNull { t ->
            val cols = getTableColumns(db, t).map { it.lowercase(Locale.ROOT) }
            cols.any { it.contains("amount") || it.contains("money") } &&
                    cols.any { it.contains("date") || it.contains("time") }
        } ?: return emptyList()

        val cols = getTableColumns(db, txTable)
        val lowerCols = cols.map { it.lowercase(Locale.ROOT) }

        val idCol = cols.getOrNull(lowerCols.indexOfFirst { it == "_id" || it == "id" || it == "uid" || it.contains("id") })
        val dateCol = cols.getOrNull(lowerCols.indexOfFirst { it == "date" || it == "datetime" || it == "write_date" || it.contains("date") || it.contains("time") })
        val amtCol = cols.getOrNull(lowerCols.indexOfFirst { it == "amount" || it == "money" || it == "price" || it == "val" || it.contains("amount") })
        val typeCol = cols.getOrNull(lowerCols.indexOfFirst { it == "type" || it == "inout_type" || it == "kind" || it.contains("type") })
        val fromAccCol = cols.getOrNull(lowerCols.indexOfFirst { it == "account_uid" || it == "account_id" || it == "asset_id" || it.contains("account") || it.contains("asset") })
        val toAccCol = cols.getOrNull(lowerCols.indexOfFirst { it == "to_account_uid" || it == "to_account_id" || it.contains("to_acc") || it.contains("target_acc") })
        val catCol = cols.getOrNull(lowerCols.indexOfFirst { it == "category_uid" || it == "category_id" || it.contains("category") })
        val subcatCol = cols.getOrNull(lowerCols.indexOfFirst { it == "subcategory_uid" || it == "subcategory_id" || it.contains("subcategory") })
        val titleCol = cols.getOrNull(lowerCols.indexOfFirst { it == "content" || it == "title" || it == "name" || it == "merchant" || it == "payee" || it.contains("desc") })
        val memoCol = cols.getOrNull(lowerCols.indexOfFirst { it == "memo" || it == "note" || it == "remark" || it.contains("note") })
        val currCol = cols.getOrNull(lowerCols.indexOfFirst { it.contains("curr") })
        val feeCol = cols.getOrNull(lowerCols.indexOfFirst { it.contains("fee") || it.contains("charge") })
        val linkCol = cols.getOrNull(lowerCols.indexOfFirst {
            it == "link_id" || it == "pair_id" || it == "transfer_id" || it == "linked_id" ||
            it == "trans_link" || it == "related_id" || it == "to_trans_id" || it.contains("link") || it.contains("pair")
        })

        if (amtCol == null) return emptyList()

        try {
            db.rawQuery("SELECT * FROM `$txTable`", null).use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.optLongOrNullCol(idCol) ?: (cursor.position.toLong() + 1L)
                    val rawAmt = cursor.optDoubleCol(amtCol, 0.0)
                    val absAmt = kotlin.math.abs(rawAmt)
                    if (absAmt <= 0.0) continue

                    // Resolve Date
                    val dateMillis = if (dateCol != null) {
                        val rawDateStr = cursor.optStringCol(dateCol)
                        parseFlexibleDate(rawDateStr)
                    } else System.currentTimeMillis()

                    // Resolve Link/Pair ID
                    val linkId = cursor.optLongOrNullCol(linkCol)?.takeIf { it > 0L }

                    // Resolve Type
                    val rawType = cursor.optStringCol(typeCol)
                    val isExplicitTransfer = rawType == "2" || rawType.contains("transfer", ignoreCase = true)
                    val isIncome = rawType == "1" || rawType.contains("income", ignoreCase = true) || rawType.contains("credit", ignoreCase = true)

                    // Resolve Accounts
                    val fromAccId = cursor.optLongOrNullCol(fromAccCol)
                    val toAccId = cursor.optLongOrNullCol(toAccCol)?.takeIf { it > 0L && it != fromAccId }

                    val finalType = when {
                        isExplicitTransfer || toAccId != null -> "TRANSFER"
                        isIncome -> "INCOME"
                        else -> "EXPENSE"
                    }

                    // Resolve Category & Subcategory
                    val catId = cursor.optLongCol(catCol, 0L)
                    val matchedCat = categoryLookup[catId]
                    val catName = when {
                        matchedCat != null -> matchedCat.name
                        finalType == "INCOME" -> "Income"
                        finalType == "TRANSFER" -> "Transfers & Movements"
                        else -> "Other"
                    }

                    val subcatId = cursor.optLongCol(subcatCol, 0L)
                    val subcatName = if (subcatId > 0L) {
                        categoryLookup[subcatId]?.name ?: ""
                    } else ""

                    // Resolve Title & Notes
                    val title = cursor.optStringCol(titleCol)
                    val memo = cursor.optStringCol(memoCol)

                    val cleanTitle = when {
                        title.isNotBlank() -> title.trim()
                        memo.isNotBlank() -> memo.trim()
                        finalType == "TRANSFER" -> "Internal Transfer"
                        finalType == "INCOME" -> "Imported Income"
                        else -> "Imported Expense"
                    }

                    val curr = cursor.optStringCol(currCol, defaultCurrency)
                    val fee = cursor.optDoubleCol(feeCol, 0.0)

                    val fromAccName = if (fromAccId != null) accountLookup[fromAccId]?.name ?: "Imported Account" else "Imported Account"
                    val toAccName = if (toAccId != null) accountLookup[toAccId]?.name else null

                    transactions.add(
                        MmbakSourceTransaction(
                            sourceId = id,
                            dateMillis = dateMillis,
                            title = cleanTitle,
                            amount = absAmt,
                            currency = curr.ifBlank { defaultCurrency },
                            type = finalType,
                            sourceAccountId = fromAccId,
                            targetAccountId = toAccId,
                            sourceAccountName = fromAccName,
                            targetAccountName = toAccName,
                            categoryName = catName,
                            subcategoryName = subcatName,
                            memo = memo.trim(),
                            fee = fee,
                            isTransfer = finalType == "TRANSFER",
                            linkId = linkId
                        )
                    )
                }
            }
        } catch (_: Exception) {}

        // Reconstruct paired transfers using linked transaction IDs if present
        if (transactions.any { it.linkId != null && it.linkId > 0L }) {
            val paired = transactions.filter { it.linkId != null && it.linkId > 0L }.groupBy { it.linkId }
            val reconstructed = mutableListOf<MmbakSourceTransaction>()
            val handledIds = mutableSetOf<Long>()

            paired.forEach { (_, group) ->
                if (group.size >= 2) {
                    val outflow = group.find { it.type == "EXPENSE" || it.type == "TRANSFER" } ?: group[0]
                    val inflow = group.find { it.sourceId != outflow.sourceId } ?: group[1]

                    val srcAccId = outflow.sourceAccountId
                    val tgtAccId = inflow.sourceAccountId ?: outflow.targetAccountId

                    reconstructed.add(
                        outflow.copy(
                            type = "TRANSFER",
                            isTransfer = true,
                            sourceAccountId = srcAccId,
                            sourceAccountName = outflow.sourceAccountName,
                            targetAccountId = tgtAccId,
                            targetAccountName = inflow.sourceAccountName.ifBlank { "Destination Account" },
                            categoryName = "Transfers & Movements"
                        )
                    )
                    group.forEach { handledIds.add(it.sourceId) }
                }
            }

            val finalResult = mutableListOf<MmbakSourceTransaction>()
            finalResult.addAll(reconstructed)
            transactions.forEach {
                if (!handledIds.contains(it.sourceId)) {
                    finalResult.add(it)
                }
            }
            return finalResult
        }

        return transactions
    }

    private fun parseFlexibleDate(rawDateStr: String): Long {
        val clean = rawDateStr.trim()
        if (clean.isBlank()) return System.currentTimeMillis()
        val rawVal = clean.toLongOrNull()
        if (rawVal != null && clean.length >= 10) {
            return if (rawVal < 10_000_000_000L) rawVal * 1000L else rawVal
        }
        val formatters = listOf(isoDateFormat, dateOnlyFormat, compactDateFormat)
        for (fmt in formatters) {
            val parsed = try {
                fmt.get()?.parse(clean)?.time
            } catch (_: Exception) {
                null
            }
            if (parsed != null) return parsed
        }
        return System.currentTimeMillis()
    }

    /**
     * Detects potential duplicate transactions based on Date (same day), Amount, and Type.
     */
    private fun detectDuplicates(
        incoming: List<MmbakSourceTransaction>,
        existing: List<TransactionEntity>
    ): Int {
        if (existing.isEmpty() || incoming.isEmpty()) return 0

        var dupCount = 0
        val dayBucketMap = existing.groupBy { it.dateMillis / (1000 * 60 * 60 * 24) }

        incoming.forEach { inTx ->
            val dayBucket = inTx.dateMillis / (1000 * 60 * 60 * 24)
            val candidates = dayBucketMap[dayBucket]
            if (candidates != null) {
                val isDup = candidates.any { ex ->
                    kotlin.math.abs(ex.amount - inTx.amount) < 0.01 &&
                            ex.type.equals(inTx.type, ignoreCase = true) &&
                            (ex.category.equals(inTx.categoryName, ignoreCase = true) ||
                                    ex.title.equals(inTx.title, ignoreCase = true))
                }
                if (isDup) dupCount++
            }
        }
        return dupCount
    }

    /**
     * Builds intelligent proposed account mappings for the user to review.
     * Compares source account names against existing destination accounts.
     */
    fun buildProposedAccountMappings(
        sourceAccounts: List<MmbakSourceAccount>,
        existingAccounts: List<AccountEntity>
    ): List<AccountMappingItem> {
        val mappings = mutableListOf<AccountMappingItem>()

        sourceAccounts.forEach { src ->
            val exactMatch = existingAccounts.find { it.name.trim().equals(src.name.trim(), ignoreCase = true) }
            if (exactMatch != null) {
                mappings.add(
                    AccountMappingItem(
                        sourceAccount = src,
                        action = AccountMappingAction.LINK_EXISTING,
                        targetAccountId = exactMatch.id,
                        targetAccountName = exactMatch.name
                    )
                )
            } else {
                mappings.add(
                    AccountMappingItem(
                        sourceAccount = src,
                        action = AccountMappingAction.CREATE_NEW,
                        targetAccountId = null,
                        targetAccountName = src.name
                    )
                )
            }
        }

        return mappings
    }
}
