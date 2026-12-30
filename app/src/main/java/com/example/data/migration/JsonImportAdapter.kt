package com.example.data.migration

import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.io.InputStreamReader

class JsonImportAdapter : ImportAdapter {

    private fun optNullableCleanString(obj: JSONObject, key: String): String? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val value = obj.optString(key, "").trim()
        return value.takeIf { it.isNotEmpty() }
    }

    override fun detect(context: Context, uri: Uri): Boolean {
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val reader = InputStreamReader(stream, Charsets.UTF_8)
                val buffer = CharArray(100)
                val read = reader.read(buffer)
                if (read > 0) {
                    val sample = String(buffer, 0, read).removePrefix("\uFEFF").trim()
                    sample.startsWith("{") || sample.startsWith("[")
                } else false
            } ?: false
        } catch (_: Exception) {
            false
        }
    }

    override fun analyze(context: Context, uri: Uri): ImportAnalysisResult {
        return try {
            val content = context.contentResolver.openInputStream(uri)?.use { stream ->
                stream.bufferedReader(Charsets.UTF_8).readText().removePrefix("\uFEFF").trim()
            } ?: return ImportAnalysisResult("JSON", false, errorMessage = "Could not read file")

            val root = JSONObject(content)
            val dataObj = if (root.has("data")) root.getJSONObject("data") else root
            val txCount = dataObj.optJSONArray("transactions")?.length() ?: 0
            val accCount = dataObj.optJSONArray("accounts")?.length() ?: 0
            val catCount = dataObj.optJSONArray("categories")?.length()
                ?: dataObj.optJSONArray("customCategories")?.length() ?: 0
            val tfCount = dataObj.optJSONArray("transfers")?.length() ?: 0

            ImportAnalysisResult(
                formatName = "JSON Backup",
                isSupported = true,
                accountsCount = accCount,
                categoriesCount = catCount,
                transactionsCount = txCount,
                transfersCount = tfCount
            )
        } catch (e: Exception) {
            ImportAnalysisResult("JSON", false, errorMessage = e.localizedMessage)
        }
    }

    override suspend fun extract(context: Context, uri: Uri): NormalizedFinancialPackage {
        val content = context.contentResolver.openInputStream(uri)?.use { stream ->
            stream.bufferedReader(Charsets.UTF_8).readText().removePrefix("\uFEFF").trim()
        } ?: throw IllegalArgumentException("Could not read JSON file")

        val root = JSONObject(content)
        val dataObj = if (root.has("data")) root.getJSONObject("data") else root
        val settingsObj = root.optJSONObject("settings")

        val accounts = mutableListOf<NormalizedAccount>()
        val categories = mutableListOf<NormalizedCategory>()
        val transactions = mutableListOf<NormalizedTransaction>()
        val transfers = mutableListOf<NormalizedTransfer>()
        val settings = mutableListOf<NormalizedSetting>()

        // Accounts
        val accArray = dataObj.optJSONArray("accounts")
        if (accArray != null) {
            for (i in 0 until accArray.length()) {
                val obj = accArray.getJSONObject(i)
                accounts.add(
                    NormalizedAccount(
                        sourceId = obj.optString("id", i.toString()),
                        name = obj.optString("name", "Account $i"),
                        type = obj.optString("type", "CHECKING"),
                        groupName = obj.optString("group", "Banks"),
                        currency = obj.optString("currency", "TZS"),
                        openingBalance = obj.optDouble("initialBalance", obj.optDouble("openingBalance", 0.0)),
                        currentBalance = obj.optDouble("currentBalance", 0.0),
                        colorHex = obj.optString("colorHex", "#1E3A8A"),
                        isHidden = obj.optBoolean("isHidden", false)
                    )
                )
            }
        }

        // Categories
        val catArray = dataObj.optJSONArray("categories") ?: dataObj.optJSONArray("customCategories")
        if (catArray != null) {
            for (i in 0 until catArray.length()) {
                val obj = catArray.getJSONObject(i)
                val subCsv = obj.optString("subcategoriesCsv", "")
                val subs = if (subCsv.isNotBlank()) subCsv.split(",").map { it.trim() } else emptyList()
                categories.add(
                    NormalizedCategory(
                        sourceId = obj.optString("id", i.toString()),
                        name = obj.optString("name", "Category $i"),
                        type = obj.optString("type", "EXPENSE"),
                        subcategories = subs,
                        colorHex = obj.optString("colorHex", "#60B410")
                    )
                )
            }
        }

        // Transactions
        val txArray = dataObj.optJSONArray("transactions")
        if (txArray != null) {
            for (i in 0 until txArray.length()) {
                val obj = txArray.getJSONObject(i)
                val isTxTransfer = obj.optString("type", "").equals("TRANSFER", ignoreCase = true)
                val fromAccSourceId = optNullableCleanString(obj, "fromAccountId")
                    ?: optNullableCleanString(obj, "accountId")
                val toAccSourceId = optNullableCleanString(obj, "toAccountId")
                transactions.add(
                    NormalizedTransaction(
                        sourceId = obj.optString("id", i.toString()),
                        title = obj.optString("title", "Transaction $i"),
                        amount = obj.optDouble("amount", 0.0),
                        currency = obj.optString("currency", "TZS"),
                        type = obj.optString("type", "EXPENSE"),
                        accountSourceId = fromAccSourceId,
                        categoryName = obj.optString("category", "Other"),
                        subcategoryName = obj.optString("subcategory", ""),
                        dateMillis = obj.optLong("dateMillis", System.currentTimeMillis()),
                        notes = obj.optString("notes", ""),
                        isTransfer = isTxTransfer,
                        transferFee = obj.optDouble("transferRateOrFee", 0.0),
                        targetAccountSourceId = toAccSourceId
                    )
                )
            }
        }

        // Transfers
        val tfArray = dataObj.optJSONArray("transfers")
        if (tfArray != null) {
            for (i in 0 until tfArray.length()) {
                val obj = tfArray.getJSONObject(i)
                transfers.add(
                    NormalizedTransfer(
                        sourceId = obj.optString("id", i.toString()),
                        fromAccountName = obj.optString("fromAccountName", "Account"),
                        toAccountName = obj.optString("toAccountName", "Account"),
                        amount = obj.optDouble("amount", 0.0),
                        currency = obj.optString("currency", "TZS"),
                        dateMillis = obj.optLong("dateMillis", System.currentTimeMillis()),
                        description = obj.optString("description", "Transfer"),
                        notes = obj.optString("notes", ""),
                        transferFee = obj.optDouble("transferFee", 0.0)
                    )
                )
            }
        }

        // Settings
        if (settingsObj != null) {
            val keys = settingsObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                settings.add(
                    NormalizedSetting(
                        key = k,
                        value = settingsObj.get(k).toString(),
                        valueType = "STRING"
                    )
                )
            }
        }

        val (finalTxs, reconstructedTfs) = ReconciliationEngine.reconstructTransfers(transactions)
        val allTransfers = (transfers + reconstructedTfs).distinctBy { it.sourceId }

        return NormalizedFinancialPackage(
            manifest = BackupManifest(
                backupFormat = "JSON",
                backupVersion = root.optInt("backup_version", 2),
                totalTransactions = finalTxs.size,
                totalAccounts = accounts.size,
                totalCategories = categories.size,
                totalTransfers = allTransfers.size
            ),
            accounts = accounts,
            categories = categories,
            transactions = finalTxs,
            transfers = allTransfers,
            settings = settings
        )
    }
}
