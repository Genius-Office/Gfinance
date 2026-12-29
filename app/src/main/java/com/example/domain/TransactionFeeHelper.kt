package com.example.domain

import com.example.data.local.TransactionEntity
import java.util.Locale

object TransactionFeeHelper {
    const val TX_FEE_SOURCE_PREFIX = "tx_fee:"
    const val GROUP_TX_FEE_SOURCE_PREFIX = "tx_fee_group:"
    const val LEGACY_TRANSACTION_FEE_CATEGORY = "Transaction Fee"

    fun linkedSourceId(parentTransactionId: Long): String =
        "$TX_FEE_SOURCE_PREFIX$parentTransactionId"

    fun linkedGroupSourceId(groupId: String): String =
        "$GROUP_TX_FEE_SOURCE_PREFIX$groupId"

    fun feeSubcategoryForAccount(fromAccountName: String): String {
        val cleaned = fromAccountName.trim()
        return if (cleaned.isEmpty()) {
            "General Fees"
        } else if (cleaned.endsWith("Fees", ignoreCase = true)) {
            cleaned
        } else {
            "$cleaned Fees"
        }
    }

    fun isLinkedFeeExpense(transaction: TransactionEntity): Boolean =
        transaction.sourceId?.startsWith(TX_FEE_SOURCE_PREFIX) == true ||
            transaction.sourceId?.startsWith(GROUP_TX_FEE_SOURCE_PREFIX) == true ||
            transaction.category.equals(CategoryRegistry.TRANSACTION_FEE_CATEGORY, ignoreCase = true) ||
            transaction.category.equals(LEGACY_TRANSACTION_FEE_CATEGORY, ignoreCase = true)

    fun createLinkedFeeExpense(
        parentId: Long,
        parentTitle: String,
        parentType: String,
        feeAmount: Double,
        currency: String,
        fromAccountId: Long,
        fromAccountName: String = "",
        toAccountName: String? = null,
        dateMillis: Long,
        isAutoParsed: Boolean = false
    ): TransactionEntity {
        val upperType = parentType.uppercase(Locale.ROOT)
        val subcategory = feeSubcategoryForAccount(fromAccountName)
        val routeNote = when {
            upperType == "TRANSFER" && fromAccountName.isNotBlank() && !toAccountName.isNullOrBlank() ->
                "Transaction fee for transfer from $fromAccountName to $toAccountName"
            fromAccountName.isNotBlank() ->
                "Transaction fee deducted from $fromAccountName"
            else ->
                "Transaction fee for: $parentTitle"
        }
        return TransactionEntity(
            title = "Fee: $parentTitle",
            amount = feeAmount,
            currency = currency,
            type = "EXPENSE",
            category = CategoryRegistry.TRANSACTION_FEE_CATEGORY,
            subcategory = subcategory,
            dateMillis = dateMillis,
            notes = routeNote,
            isAutoParsed = isAutoParsed,
            fromAccountId = fromAccountId,
            toAccountId = null,
            transferRateOrFee = 0.0,
            sourceId = linkedSourceId(parentId)
        )
    }

    fun createLinkedGroupFeeExpense(
        groupId: String,
        itemCount: Int,
        feeAmount: Double,
        currency: String,
        fromAccountId: Long,
        fromAccountName: String = "",
        dateMillis: Long
    ): TransactionEntity {
        val subcategory = feeSubcategoryForAccount(fromAccountName)
        val label = if (itemCount > 1) "Group payment ($itemCount items)" else "Group payment"
        val note = if (fromAccountName.isNotBlank()) {
            "Single transaction fee for $label from $fromAccountName"
        } else {
            "Single transaction fee for $label"
        }
        return TransactionEntity(
            title = "Fee: $label",
            amount = feeAmount,
            currency = currency,
            type = "EXPENSE",
            category = CategoryRegistry.TRANSACTION_FEE_CATEGORY,
            subcategory = subcategory,
            dateMillis = dateMillis,
            notes = note,
            isAutoParsed = false,
            fromAccountId = fromAccountId,
            toAccountId = null,
            transferRateOrFee = 0.0,
            sourceId = linkedGroupSourceId(groupId),
            groupId = groupId
        )
    }
}
