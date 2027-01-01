package com.example.domain

import com.example.data.local.AccountEntity
import com.example.data.local.TransactionEntity
import com.example.domain.catalog.CatalogCategoryItem
import com.example.domain.catalog.CatalogSubcategoryItem
import java.util.Locale

/**
 * Structured ranking result for account, category, and sub-category pickers:
 * 1. [lastUsed]: Single most recent valid item (null if none).
 * 2. [mostUsed]: Up to 5 most frequent valid items in the last 90 days, strictly excluding [lastUsed].
 * 3. [fullList]: Full allowed list in the order configured in Settings.
 */
data class RankedPickerSections<T>(
    val lastUsed: T? = null,
    val mostUsed: List<T> = emptyList(),
    val fullList: List<T> = emptyList()
)

enum class AccountPickerContext {
    EXPENSE,
    INCOME,
    TRANSFER_SOURCE,
    TRANSFER_DESTINATION
}

/**
 * Pure on-device ranking engine for Account, Category, and Sub-category pickers.
 *
 * Rules:
 * - Last used = most recent matching real entry.
 * - Most used = frequency over the last 90 days, up to 5 items, never repeating [lastUsed].
 * - Separate rankings for expense, income, transfer source, and transfer destination accounts.
 * - Sub-category rankings belong strictly to their parent category and transaction type.
 * - Automatically excludes hidden, deleted, and sample items (and in Quick Entry, ranks only allowed items).
 */
object PickerRankingEngine {

    const val NINETY_DAYS_MILLIS: Long = 90L * 24L * 60L * 60L * 1000L
    const val MAX_MOST_USED: Int = 5

    private fun isRealTransaction(tx: TransactionEntity, minTimestampMillis: Long): Boolean {
        if (tx.dateMillis < minTimestampMillis) return false
        val src = tx.sourceId?.trim().orEmpty()
        if (src.startsWith("sample_", ignoreCase = true)) return false
        return true
    }

    private fun extractAccountIdForContext(
        tx: TransactionEntity,
        context: AccountPickerContext
    ): Long? {
        val type = tx.type.trim().uppercase(Locale.ROOT)
        return when (context) {
            AccountPickerContext.EXPENSE -> {
                if (type == "EXPENSE" || (type != "INCOME" && type != "TRANSFER")) {
                    tx.fromAccountId ?: tx.accountId
                } else null
            }
            AccountPickerContext.INCOME -> {
                if (type == "INCOME") {
                    tx.toAccountId ?: tx.accountId ?: tx.fromAccountId
                } else null
            }
            AccountPickerContext.TRANSFER_SOURCE -> {
                if (type == "TRANSFER") tx.fromAccountId else null
            }
            AccountPickerContext.TRANSFER_DESTINATION -> {
                if (type == "TRANSFER") tx.toAccountId else null
            }
        }
    }

    fun rankAccounts(
        allowedAccounts: List<AccountEntity>,
        transactions: List<TransactionEntity>,
        context: AccountPickerContext,
        nowMillis: Long = System.currentTimeMillis(),
        historyCutoffMillis: Long = 0L,
        excludeAccountId: Long? = null
    ): RankedPickerSections<AccountEntity> {
        val eligible = allowedAccounts.filter { !it.isHidden && (excludeAccountId == null || it.id != excludeAccountId) }
        if (eligible.isEmpty()) return RankedPickerSections(fullList = emptyList())

        val eligibleById = eligible.associateBy { it.id }
        val cutoff90 = maxOf(historyCutoffMillis, nowMillis - NINETY_DAYS_MILLIS)

        var lastUsedId: Long? = null
        var lastUsedTime = Long.MIN_VALUE
        var lastUsedTxId = Long.MIN_VALUE

        val freq90 = HashMap<Long, Int>()
        val latest90 = HashMap<Long, Long>()

        for (tx in transactions) {
            if (!isRealTransaction(tx, historyCutoffMillis)) continue
            val accId = extractAccountIdForContext(tx, context) ?: continue
            if (accId !in eligibleById) continue

            if (tx.dateMillis > lastUsedTime || (tx.dateMillis == lastUsedTime && tx.id > lastUsedTxId)) {
                lastUsedTime = tx.dateMillis
                lastUsedTxId = tx.id
                lastUsedId = accId
            }

            if (tx.dateMillis >= cutoff90 && tx.dateMillis <= nowMillis + 86_400_000L) {
                freq90[accId] = (freq90[accId] ?: 0) + 1
                val prevLatest = latest90[accId] ?: Long.MIN_VALUE
                if (tx.dateMillis > prevLatest) latest90[accId] = tx.dateMillis
            }
        }

        val lastUsedAcc = lastUsedId?.let { eligibleById[it] }
        val mostUsed = freq90.entries
            .asSequence()
            .filter { it.key != lastUsedId }
            .sortedWith(
                compareByDescending<Map.Entry<Long, Int>> { it.value }
                    .thenByDescending { latest90[it.key] ?: 0L }
            )
            .take(MAX_MOST_USED)
            .mapNotNull { eligibleById[it.key] }
            .toList()

        return RankedPickerSections(
            lastUsed = lastUsedAcc,
            mostUsed = mostUsed,
            fullList = eligible
        )
    }

    fun rankCategories(
        allowedCategories: List<CatalogCategoryItem>,
        transactions: List<TransactionEntity>,
        type: String, // "EXPENSE" or "INCOME"
        nowMillis: Long = System.currentTimeMillis(),
        historyCutoffMillis: Long = 0L
    ): RankedPickerSections<CatalogCategoryItem> {
        val upper = type.trim().uppercase(Locale.ROOT)
        val eligible = allowedCategories.filter { !it.isHidden && it.type.equals(upper, ignoreCase = true) }
        if (eligible.isEmpty()) return RankedPickerSections(fullList = emptyList())

        val eligibleByKey = eligible.associateBy { it.name.trim().lowercase(Locale.ROOT) }
        val cutoff90 = maxOf(historyCutoffMillis, nowMillis - NINETY_DAYS_MILLIS)

        var lastUsedKey: String? = null
        var lastUsedTime = Long.MIN_VALUE
        var lastUsedTxId = Long.MIN_VALUE

        val freq90 = HashMap<String, Int>()
        val latest90 = HashMap<String, Long>()

        for (tx in transactions) {
            if (!isRealTransaction(tx, historyCutoffMillis)) continue
            val txType = tx.type.trim().uppercase(Locale.ROOT)
            val matchesType = if (upper == "INCOME") txType == "INCOME"
            else (txType == "EXPENSE" || (txType != "INCOME" && txType != "TRANSFER"))
            if (!matchesType) continue

            val catKey = tx.category.trim().lowercase(Locale.ROOT)
            if (catKey !in eligibleByKey) continue

            if (tx.dateMillis > lastUsedTime || (tx.dateMillis == lastUsedTime && tx.id > lastUsedTxId)) {
                lastUsedTime = tx.dateMillis
                lastUsedTxId = tx.id
                lastUsedKey = catKey
            }

            if (tx.dateMillis >= cutoff90 && tx.dateMillis <= nowMillis + 86_400_000L) {
                freq90[catKey] = (freq90[catKey] ?: 0) + 1
                val prevLatest = latest90[catKey] ?: Long.MIN_VALUE
                if (tx.dateMillis > prevLatest) latest90[catKey] = tx.dateMillis
            }
        }

        val lastUsedCat = lastUsedKey?.let { eligibleByKey[it] }
        val mostUsed = freq90.entries
            .asSequence()
            .filter { it.key != lastUsedKey }
            .sortedWith(
                compareByDescending<Map.Entry<String, Int>> { it.value }
                    .thenByDescending { latest90[it.key] ?: 0L }
            )
            .take(MAX_MOST_USED)
            .mapNotNull { eligibleByKey[it.key] }
            .toList()

        return RankedPickerSections(
            lastUsed = lastUsedCat,
            mostUsed = mostUsed,
            fullList = eligible
        )
    }

    fun rankSubcategories(
        parentCategory: String,
        allowedSubcategories: List<CatalogSubcategoryItem>,
        transactions: List<TransactionEntity>,
        type: String,
        nowMillis: Long = System.currentTimeMillis(),
        historyCutoffMillis: Long = 0L
    ): RankedPickerSections<CatalogSubcategoryItem> {
        val upper = type.trim().uppercase(Locale.ROOT)
        val parentKey = parentCategory.trim().lowercase(Locale.ROOT)
        val eligible = allowedSubcategories.filter { !it.isHidden }
        if (eligible.isEmpty() || parentKey.isBlank()) {
            return RankedPickerSections(fullList = eligible)
        }

        val eligibleByKey = eligible.associateBy { it.name.trim().lowercase(Locale.ROOT) }
        val cutoff90 = maxOf(historyCutoffMillis, nowMillis - NINETY_DAYS_MILLIS)

        var lastUsedKey: String? = null
        var lastUsedTime = Long.MIN_VALUE
        var lastUsedTxId = Long.MIN_VALUE

        val freq90 = HashMap<String, Int>()
        val latest90 = HashMap<String, Long>()

        for (tx in transactions) {
            if (!isRealTransaction(tx, historyCutoffMillis)) continue
            val txType = tx.type.trim().uppercase(Locale.ROOT)
            val matchesType = if (upper == "INCOME") txType == "INCOME"
            else (txType == "EXPENSE" || (txType != "INCOME" && txType != "TRANSFER"))
            if (!matchesType) continue

            if (tx.category.trim().lowercase(Locale.ROOT) != parentKey) continue
            val subKey = tx.subcategory.trim().lowercase(Locale.ROOT)
            if (subKey.isBlank() || subKey !in eligibleByKey) continue

            if (tx.dateMillis > lastUsedTime || (tx.dateMillis == lastUsedTime && tx.id > lastUsedTxId)) {
                lastUsedTime = tx.dateMillis
                lastUsedTxId = tx.id
                lastUsedKey = subKey
            }

            if (tx.dateMillis >= cutoff90 && tx.dateMillis <= nowMillis + 86_400_000L) {
                freq90[subKey] = (freq90[subKey] ?: 0) + 1
                val prevLatest = latest90[subKey] ?: Long.MIN_VALUE
                if (tx.dateMillis > prevLatest) latest90[subKey] = tx.dateMillis
            }
        }

        val lastUsedSub = lastUsedKey?.let { eligibleByKey[it] }
        val mostUsed = freq90.entries
            .asSequence()
            .filter { it.key != lastUsedKey }
            .sortedWith(
                compareByDescending<Map.Entry<String, Int>> { it.value }
                    .thenByDescending { latest90[it.key] ?: 0L }
            )
            .take(MAX_MOST_USED)
            .mapNotNull { eligibleByKey[it.key] }
            .toList()

        return RankedPickerSections(
            lastUsed = lastUsedSub,
            mostUsed = mostUsed,
            fullList = eligible
        )
    }

    /**
     * Computes account usage statistics (total count & last used timestamp) across all real entries
     * for global AccountSortMode (MOST_USED, LAST_USED).
     */
    fun computeAccountUsageStats(
        transactions: List<TransactionEntity>,
        nowMillis: Long = System.currentTimeMillis()
    ): Pair<Map<Long, Int>, Map<Long, Long>> {
        val counts = HashMap<Long, Int>()
        val latest = HashMap<Long, Long>()
        for (tx in transactions) {
            if (!isRealTransaction(tx, 0L)) continue
            val touched = buildSet {
                tx.fromAccountId?.let { add(it) }
                tx.toAccountId?.let { add(it) }
                if (tx.fromAccountId == null && tx.toAccountId == null) {
                    tx.accountId?.let { add(it) }
                }
            }
            for (accId in touched) {
                counts[accId] = (counts[accId] ?: 0) + 1
                val prev = latest[accId] ?: Long.MIN_VALUE
                if (tx.dateMillis > prev) latest[accId] = tx.dateMillis
            }
        }
        return counts to latest
    }
}
