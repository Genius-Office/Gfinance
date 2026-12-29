package com.example

import com.example.domain.CategoryRegistry
import com.example.domain.TransactionFeeHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TransactionFeeHelperTest {

    @Test
    fun transactionFeeExpenseGroupExistsInRegistry() {
        assertEquals("Transaction Fees", CategoryRegistry.TRANSACTION_FEE_CATEGORY)
        assertTrue(CategoryRegistry.expenseCategories.containsKey(CategoryRegistry.TRANSACTION_FEE_CATEGORY))
    }

    @Test
    fun feeSubcategoryUsesSourceAccountNameFollowedByFees() {
        assertEquals("Vodacom Fees", TransactionFeeHelper.feeSubcategoryForAccount("Vodacom"))
        assertEquals("CRDB Bank Fees", TransactionFeeHelper.feeSubcategoryForAccount("CRDB Bank"))
        assertEquals("Vodacom Fees", TransactionFeeHelper.feeSubcategoryForAccount("Vodacom Fees"))
        assertEquals("General Fees", TransactionFeeHelper.feeSubcategoryForAccount("   "))
    }

    @Test
    fun linkedTransferFeeCreatesProperExpenseRecord() {
        val feeTx = TransactionFeeHelper.createLinkedFeeExpense(
            parentId = 42L,
            parentTitle = "Transfer: Vodacom → Tigo",
            parentType = "TRANSFER",
            feeAmount = 400.0,
            currency = "TZS",
            fromAccountId = 7L,
            fromAccountName = "Vodacom",
            toAccountName = "Tigo",
            dateMillis = 1_700_000_000_000L
        )

        assertEquals("EXPENSE", feeTx.type)
        assertEquals(400.0, feeTx.amount, 0.001)
        assertEquals("TZS", feeTx.currency)
        assertEquals("Transaction Fees", feeTx.category)
        assertEquals("Vodacom Fees", feeTx.subcategory)
        assertEquals(7L, feeTx.fromAccountId)
        assertNull(feeTx.toAccountId)
        assertEquals(0.0, feeTx.transferRateOrFee, 0.001)
        assertEquals("tx_fee:42", feeTx.sourceId)
        assertTrue(TransactionFeeHelper.isLinkedFeeExpense(feeTx))
    }

    @Test
    fun linkedExpenseFeeUsesAccountFeesSubcategory() {
        val feeTx = TransactionFeeHelper.createLinkedFeeExpense(
            parentId = 99L,
            parentTitle = "Electricity Bill",
            parentType = "EXPENSE",
            feeAmount = 380.0,
            currency = "TZS",
            fromAccountId = 3L,
            fromAccountName = "M-Pesa",
            dateMillis = 1_700_000_000_000L
        )

        assertEquals("EXPENSE", feeTx.type)
        assertEquals("Transaction Fees", feeTx.category)
        assertEquals("M-Pesa Fees", feeTx.subcategory)
        assertEquals(3L, feeTx.fromAccountId)
        assertEquals("tx_fee:99", feeTx.sourceId)
    }

    @Test
    fun linkedGroupFeeUsesSingleExpenseWithGroupIdAndSourceId() {
        val feeTx = TransactionFeeHelper.createLinkedGroupFeeExpense(
            groupId = "grp_123",
            itemCount = 4,
            feeAmount = 500.0,
            currency = "TZS",
            fromAccountId = 5L,
            fromAccountName = "Vodacom",
            dateMillis = 1_700_000_000_000L
        )

        assertEquals("EXPENSE", feeTx.type)
        assertEquals("Transaction Fees", feeTx.category)
        assertEquals("Vodacom Fees", feeTx.subcategory)
        assertEquals("tx_fee_group:grp_123", feeTx.sourceId)
        assertEquals("grp_123", feeTx.groupId)
        assertTrue(TransactionFeeHelper.isLinkedFeeExpense(feeTx))
    }
}
