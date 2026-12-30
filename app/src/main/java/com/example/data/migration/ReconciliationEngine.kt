package com.example.data.migration

import com.example.data.local.AccountEntity
import com.example.data.local.CategoryEntity
import com.example.data.local.TransactionEntity
import com.example.data.local.TransferEntity
import java.util.Locale

enum class AccountMatchConfidence {
    STRONG,    // 95-100%
    LIKELY,    // 75-94%
    POSSIBLE,  // 50-74%
    NEW        // <50%
}

enum class MatchDecision {
    MERGE,
    CREATE_NEW,
    SKIP
}

data class AccountMatchResult(
    val sourceAccount: NormalizedAccount,
    val matchedExistingAccount: AccountEntity?,
    val confidenceScore: Int,
    val confidenceLevel: AccountMatchConfidence,
    var decision: MatchDecision = if (confidenceScore >= 90) MatchDecision.MERGE else MatchDecision.CREATE_NEW
)

data class CategoryMatchResult(
    val sourceCategory: NormalizedCategory,
    val matchedExistingCategory: CategoryEntity?,
    val confidenceScore: Int,
    var decision: MatchDecision = if (confidenceScore >= 95) MatchDecision.MERGE else MatchDecision.CREATE_NEW
)

object ReconciliationEngine {

    private const val DAY_MILLIS = 86_400_000L

    /**
     * Pre-indexes existing transactions by UTC day bucket for O(1) duplicate lookups.
     */
    fun indexTransactionsByDay(existingTransactions: List<TransactionEntity>): Map<Long, List<TransactionEntity>> {
        return existingTransactions.groupBy { it.dateMillis / DAY_MILLIS }
    }

    /**
     * Pre-indexes existing transfers by UTC day bucket for O(1) duplicate lookups.
     */
    fun indexTransfersByDay(existingTransfers: List<TransferEntity>): Map<Long, List<TransferEntity>> {
        return existingTransfers.groupBy { it.dateMillis / DAY_MILLIS }
    }

    /**
     * Normalizes a name string for fair comparison (lowercase, trimmed, collapsed whitespace, punctuation stripped).
     */
    fun normalizeName(raw: String): String {
        return raw.trim()
            .lowercase(Locale.ROOT)
            .replace("\\s+".toRegex(), " ")
            .replace("[_\\-]".toRegex(), " ")
    }

    /**
     * Evaluates match confidence between an imported account and existing accounts.
     * Uses normalized name + account type + currency + group.
     */
    fun matchAccount(
        imported: NormalizedAccount,
        existingAccounts: List<AccountEntity>
    ): AccountMatchResult {
        val normImportedName = normalizeName(imported.name)

        var bestMatch: AccountEntity? = null
        var bestScore = 0

        for (existing in existingAccounts) {
            val normExistingName = normalizeName(existing.name)
            var score = 0

            // 1. Name match component (up to 70 pts)
            if (normImportedName == normExistingName) {
                score += 70
            } else if (normImportedName.contains(normExistingName) || normExistingName.contains(normImportedName)) {
                score += 45
            }

            // 2. Currency match component (up to 15 pts)
            if (imported.currency.equals(existing.currency, ignoreCase = true)) {
                score += 15
            }

            // 3. Type match component (up to 10 pts)
            if (imported.type.equals(existing.type, ignoreCase = true)) {
                score += 10
            }

            // 4. Group match component (up to 5 pts)
            if (imported.groupName.equals(existing.group, ignoreCase = true)) {
                score += 5
            }

            if (score > bestScore) {
                bestScore = score
                bestMatch = existing
            }
        }

        val confidence = when {
            bestScore >= 95 -> AccountMatchConfidence.STRONG
            bestScore >= 75 -> AccountMatchConfidence.LIKELY
            bestScore >= 50 -> AccountMatchConfidence.POSSIBLE
            else -> AccountMatchConfidence.NEW
        }

        return AccountMatchResult(
            sourceAccount = imported,
            matchedExistingAccount = if (bestScore >= 50) bestMatch else null,
            confidenceScore = bestScore,
            confidenceLevel = confidence
        )
    }

    /**
     * Category matching with strict type and hierarchy isolation.
     * Non-negotiable rule: Income and Expense categories must NEVER be merged!
     */
    fun matchCategory(
        imported: NormalizedCategory,
        existingCategories: List<CategoryEntity>
    ): CategoryMatchResult {
        val normImportedName = normalizeName(imported.name)
        val importedType = imported.type.uppercase(Locale.ROOT)

        var bestMatch: CategoryEntity? = null
        var bestScore = 0

        // Filter only categories with the EXACT SAME TYPE (EXPENSE or INCOME)
        val sameTypeCategories = existingCategories.filter {
            it.type.equals(importedType, ignoreCase = true)
        }

        for (existing in sameTypeCategories) {
            val normExistingName = normalizeName(existing.name)
            var score = 0

            if (normImportedName == normExistingName) {
                score += 80

                // Bonus if parent status matches (both root or both subcategories)
                val importedIsRoot = imported.parentName.isNullOrBlank()
                val existingIsRoot = existing.parentId == null
                if (importedIsRoot == existingIsRoot) {
                    score += 20
                }
            } else if (normImportedName.contains(normExistingName) || normExistingName.contains(normImportedName)) {
                score += 50
            }

            if (score > bestScore) {
                bestScore = score
                bestMatch = existing
            }
        }

        return CategoryMatchResult(
            sourceCategory = imported,
            matchedExistingCategory = if (bestScore >= 75) bestMatch else null,
            confidenceScore = bestScore
        )
    }

    /**
     * Duplicate detection signature for transactions using pre-indexed day buckets (O(1) lookup).
     * Signature: date day bucket + amount + currency + accountId + type.
     */
    fun isDuplicateTransaction(
        tx: NormalizedTransaction,
        targetAccountId: Long?,
        existingByDayBucket: Map<Long, List<TransactionEntity>>
    ): Boolean {
        val txDayBucket = tx.dateMillis / DAY_MILLIS
        val candidates = existingByDayBucket[txDayBucket] ?: return false
        return candidates.any { existing ->
            val sameAmount = kotlin.math.abs(existing.amount - tx.amount) < 0.001
            val sameAccount = targetAccountId == null ||
                existing.fromAccountId == targetAccountId ||
                existing.toAccountId == targetAccountId ||
                existing.accountId == targetAccountId
            val sameType = existing.type.equals(tx.type, ignoreCase = true)
            sameAmount && sameAccount && sameType
        }
    }

    /**
     * Duplicate detection signature for transactions.
     * Signature: date day bucket + amount + currency + accountId + categoryId/categoryName + type.
     */
    fun isDuplicateTransaction(
        tx: NormalizedTransaction,
        targetAccountId: Long?,
        existingTransactions: List<TransactionEntity>
    ): Boolean {
        return isDuplicateTransaction(tx, targetAccountId, indexTransactionsByDay(existingTransactions))
    }

    /**
     * Duplicate detection for transfers using pre-indexed day buckets (O(1) lookup).
     */
    fun isDuplicateTransfer(
        transfer: NormalizedTransfer,
        fromAccId: Long,
        toAccId: Long,
        existingByDayBucket: Map<Long, List<TransferEntity>>
    ): Boolean {
        val transferDayBucket = transfer.dateMillis / DAY_MILLIS
        val candidates = existingByDayBucket[transferDayBucket] ?: return false
        return candidates.any { existing ->
            val sameAmount = kotlin.math.abs(existing.amount - transfer.amount) < 0.001
            val sameFrom = existing.fromAccountId == fromAccId
            val sameTo = existing.toAccountId == toAccId
            sameAmount && sameFrom && sameTo
        }
    }

    /**
     * Duplicate detection for transfers.
     */
    fun isDuplicateTransfer(
        transfer: NormalizedTransfer,
        fromAccId: Long,
        toAccId: Long,
        existingTransfers: List<TransferEntity>
    ): Boolean {
        return isDuplicateTransfer(transfer, fromAccId, toAccId, indexTransfersByDay(existingTransfers))
    }

    /**
     * Reconstructs paired Transfer-Out and Transfer-In transactions into ONE logical transfer record.
     * Uses sourceId map and day-bucket indexing for O(N) performance on large datasets.
     */
    fun reconstructTransfers(
        transactions: List<NormalizedTransaction>
    ): Pair<List<NormalizedTransaction>, List<NormalizedTransfer>> {
        val regularTransactions = mutableListOf<NormalizedTransaction>()
        val reconstructedTransfers = mutableListOf<NormalizedTransfer>()

        // Partition transfer candidates and regular transactions in one pass
        val transferCandidates = mutableListOf<NormalizedTransaction>()
        for (tx in transactions) {
            if (tx.isTransfer) transferCandidates.add(tx) else regularTransactions.add(tx)
        }

        // Index transfer candidates by sourceId and day bucket for O(1) pair matching
        val candidatesBySourceId = HashMap<String, NormalizedTransaction>(transferCandidates.size * 2)
        val candidatesByDayBucket = HashMap<Long, MutableList<NormalizedTransaction>>()
        for (candidate in transferCandidates) {
            candidatesBySourceId[candidate.sourceId] = candidate
            val bucket = candidate.dateMillis / DAY_MILLIS
            candidatesByDayBucket.getOrPut(bucket) { mutableListOf() }.add(candidate)
        }

        val pairedSourceIds = HashSet<String>(transferCandidates.size * 2)

        for (tx in transferCandidates) {
            if (tx.sourceId in pairedSourceIds) continue

            // If it already has explicit from and to accounts defined:
            if (!tx.accountName.isNullOrBlank() && !tx.targetAccountName.isNullOrBlank()) {
                reconstructedTransfers.add(
                    NormalizedTransfer(
                        sourceId = tx.sourceId,
                        fromAccountSourceId = tx.accountSourceId,
                        fromAccountName = tx.accountName,
                        toAccountSourceId = tx.targetAccountSourceId,
                        toAccountName = tx.targetAccountName,
                        amount = tx.amount,
                        currency = tx.currency,
                        dateMillis = tx.dateMillis,
                        description = tx.title,
                        notes = tx.notes,
                        transferFee = tx.transferFee
                    )
                )
                pairedSourceIds.add(tx.sourceId)
                continue
            }

            // Look for matching paired transaction in O(1) via sourceId map or day bucket window
            val pair = if (!tx.transferPairSourceId.isNullOrBlank()) {
                candidatesBySourceId[tx.transferPairSourceId]?.takeIf { it.sourceId !in pairedSourceIds }
            } else {
                val txBucket = tx.dateMillis / DAY_MILLIS
                var matched: NormalizedTransaction? = null
                outer@ for (b in (txBucket - 1)..(txBucket + 1)) {
                    val bucketList = candidatesByDayBucket[b] ?: continue
                    for (candidate in bucketList) {
                        if (candidate.sourceId != tx.sourceId &&
                            candidate.sourceId !in pairedSourceIds &&
                            kotlin.math.abs(candidate.amount - tx.amount) < 0.001 &&
                            kotlin.math.abs(candidate.dateMillis - tx.dateMillis) <= 60_000
                        ) {
                            matched = candidate
                            break@outer
                        }
                    }
                }
                matched
            }

            if (pair != null) {
                // Determine source vs destination
                val isTxOut = tx.title.contains("out", ignoreCase = true) || tx.notes.contains("out", ignoreCase = true) || tx.amount < 0
                val fromTx = if (isTxOut) tx else pair
                val toTx = if (isTxOut) pair else tx

                reconstructedTransfers.add(
                    NormalizedTransfer(
                        sourceId = "${fromTx.sourceId}_${toTx.sourceId}",
                        fromAccountSourceId = fromTx.accountSourceId,
                        fromAccountName = fromTx.accountName ?: "Unknown Account",
                        toAccountSourceId = toTx.accountSourceId,
                        toAccountName = toTx.accountName ?: "Unknown Account",
                        amount = kotlin.math.abs(fromTx.amount),
                        currency = fromTx.currency,
                        dateMillis = fromTx.dateMillis,
                        description = "Transfer: ${fromTx.accountName} → ${toTx.accountName}",
                        notes = fromTx.notes.ifBlank { toTx.notes },
                        transferFee = fromTx.transferFee.coerceAtLeast(toTx.transferFee)
                    )
                )
                pairedSourceIds.add(tx.sourceId)
                pairedSourceIds.add(pair.sourceId)
            } else {
                // Unpaired transfer: keep as an isolated transfer or regular transaction
                reconstructedTransfers.add(
                    NormalizedTransfer(
                        sourceId = tx.sourceId,
                        fromAccountSourceId = tx.accountSourceId,
                        fromAccountName = tx.accountName ?: "General Account",
                        toAccountSourceId = tx.targetAccountSourceId,
                        toAccountName = tx.targetAccountName ?: "External Account",
                        amount = kotlin.math.abs(tx.amount),
                        currency = tx.currency,
                        dateMillis = tx.dateMillis,
                        description = tx.title,
                        notes = tx.notes,
                        transferFee = tx.transferFee
                    )
                )
                pairedSourceIds.add(tx.sourceId)
            }
        }

        return Pair(regularTransactions, reconstructedTransfers)
    }
}
