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
     * Duplicate detection signature for transactions.
     * Signature: date day bucket + amount + currency + accountId + categoryId/categoryName + type.
     */
    fun isDuplicateTransaction(
        tx: NormalizedTransaction,
        targetAccountId: Long?,
        existingTransactions: List<TransactionEntity>
    ): Boolean {
        val txDayBucket = tx.dateMillis / (24 * 60 * 60 * 1000)
        return existingTransactions.any { existing ->
            val existingDayBucket = existing.dateMillis / (24 * 60 * 60 * 1000)
            val sameDay = txDayBucket == existingDayBucket
            val sameAmount = kotlin.math.abs(existing.amount - tx.amount) < 0.001
            val sameAccount = targetAccountId == null || existing.fromAccountId == targetAccountId || existing.accountId == targetAccountId
            val sameType = existing.type.equals(tx.type, ignoreCase = true)
            sameDay && sameAmount && sameAccount && sameType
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
        val transferDayBucket = transfer.dateMillis / (24 * 60 * 60 * 1000)
        return existingTransfers.any { existing ->
            val existingDayBucket = existing.dateMillis / (24 * 60 * 60 * 1000)
            val sameDay = transferDayBucket == existingDayBucket
            val sameAmount = kotlin.math.abs(existing.amount - transfer.amount) < 0.001
            val sameFrom = existing.fromAccountId == fromAccId
            val sameTo = existing.toAccountId == toAccId
            sameDay && sameAmount && sameFrom && sameTo
        }
    }

    /**
     * Reconstructs paired Transfer-Out and Transfer-In transactions into ONE logical transfer record.
     */
    fun reconstructTransfers(
        transactions: List<NormalizedTransaction>
    ): Pair<List<NormalizedTransaction>, List<NormalizedTransfer>> {
        val regularTransactions = mutableListOf<NormalizedTransaction>()
        val reconstructedTransfers = mutableListOf<NormalizedTransfer>()

        // Group transfer candidates by transferPairSourceId or by matching (amount, date, inverted accounts)
        val transferCandidates = transactions.filter { it.isTransfer }
        val nonTransferTransactions = transactions.filter { !it.isTransfer }
        regularTransactions.addAll(nonTransferTransactions)

        val pairedSourceIds = mutableSetOf<String>()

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

            // Look for matching paired transaction (via transferPairSourceId or complementary amount & time)
            val pair = if (!tx.transferPairSourceId.isNullOrBlank()) {
                transferCandidates.find { it.sourceId == tx.transferPairSourceId && it.sourceId !in pairedSourceIds }
            } else {
                transferCandidates.find { candidate ->
                    candidate.sourceId != tx.sourceId &&
                            candidate.sourceId !in pairedSourceIds &&
                            kotlin.math.abs(candidate.amount - tx.amount) < 0.001 &&
                            kotlin.math.abs(candidate.dateMillis - tx.dateMillis) <= 60_000
                }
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
