package com.example

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.example.data.local.BudgetEntity
import com.example.data.local.TransactionEntity
import com.example.domain.BudgetEvaluator
import com.example.domain.CurrencyService
import com.example.domain.DateCountdownUtil
import com.example.domain.SmartExpenseParser
import com.example.domain.storage.ReceiptStorageManager
import com.example.ui.theme.ChartColorPalettes
import com.example.ui.theme.contrastingInk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.max
import kotlin.math.min

class SecurityAndDomainFixesTest {

    @Test
    fun `BudgetEvaluator calculateSpent isolates subcategory budgets and never fabricates monthly history`() {
        val cal = Calendar.getInstance().apply {
            set(2026, Calendar.SEPTEMBER, 15, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val sepMillis = cal.timeInMillis

        val groceriesBudget = BudgetEntity(
            id = 1,
            category = "Food & Beverages",
            subcategory = "Groceries",
            monthlyLimit = 500.0,
            monthYearKey = "2026-09",
            alertThresholdPercent = 80
        )

        val transactions = listOf(
            TransactionEntity(
                id = 1,
                title = "Whole Foods Market",
                amount = 120.0,
                currency = "USD",
                type = "EXPENSE",
                category = "Food & Beverages",
                subcategory = "Groceries",
                dateMillis = sepMillis
            ),
            // Same parent category, DIFFERENT subcategory -> MUST NOT be counted under Groceries budget
            TransactionEntity(
                id = 2,
                title = "Blue Bottle Cafe",
                amount = 45.0,
                currency = "USD",
                type = "EXPENSE",
                category = "Food & Beverages",
                subcategory = "Coffee & Snacks",
                dateMillis = sepMillis
            ),
            // Same parent category, DIFFERENT subcategory -> MUST NOT be counted under Groceries budget
            TransactionEntity(
                id = 3,
                title = "Bistro Dinner",
                amount = 85.0,
                currency = "USD",
                type = "EXPENSE",
                category = "Food & Beverages",
                subcategory = "Restaurants & Dining",
                dateMillis = sepMillis
            )
        )

        val spent = BudgetEvaluator.calculateSpent(
            transactions = transactions,
            budget = groceriesBudget,
            baseCurrency = "USD",
            monthKey = "2026-09"
        )
        assertEquals(
            "Subcategory budget must only count matching subcategory and not fall through to parent category",
            120.0,
            spent,
            0.001
        )

        // Zero-transaction months MUST return exact 0.0 (never fabricated synthetic spending)
        val history = BudgetEvaluator.calculateMonthlyHistory(
            transactions = emptyList(),
            budget = groceriesBudget,
            baseCurrency = "USD",
            timeFrameMonths = 6
        )
        assertEquals(6, history.size)
        history.forEach { monthItem ->
            assertEquals("Month ${monthItem.monthKey} with no transactions must have 0.0 spent", 0.0, monthItem.spent, 0.0001)
            assertEquals("Month ${monthItem.monthKey} with no transactions must have 0 count", 0, monthItem.transactionCount)
        }
    }

    @Test
    fun `CurrencyService returns expected symbols and formats amounts cleanly`() {
        assertEquals("$", CurrencyService.getSymbol("USD"))
        assertTrue(
            "TZS symbol should contain TZS",
            CurrencyService.getSymbol("TZS").contains("TZS")
        )

        assertEquals("$1,234.50", CurrencyService.format(1234.5, "USD"))
        assertEquals("-$50.00", CurrencyService.format(-50.0, "USD"))
        assertEquals("TZS 25,000", CurrencyService.format(25000.0, "TZS"))
        assertEquals("-TZS 10,500", CurrencyService.format(-10500.0, "TZS"))
    }

    @Test
    fun `SmartExpenseParser extracts TZS expense and KES income accurately`() {
        val tzsExpense = SmartExpenseParser.parse("Paid TSh 25,000 for groceries")
        assertEquals(25000.0, tzsExpense.amount, 0.001)
        assertEquals("TZS", tzsExpense.currency)
        assertEquals("EXPENSE", tzsExpense.type)

        val kesIncome = SmartExpenseParser.parse("Received KES 5,000 from John")
        assertEquals(5000.0, kesIncome.amount, 0.001)
        assertEquals("KES", kesIncome.currency)
        assertEquals("INCOME", kesIncome.type)
    }

    @Test
    fun `DateCountdownUtil handles 23-hour spring-forward and 25-hour fall-back DST days safely`() {
        val originalTz = TimeZone.getDefault()
        try {
            // America/New_York observes DST:
            // - 2026-03-08 is a 23-hour spring-forward day (2:00 AM -> 3:00 AM)
            // - 2026-11-01 is a 25-hour fall-back day (2:00 AM -> 1:00 AM)
            val nyTz = TimeZone.getTimeZone("America/New_York")
            TimeZone.setDefault(nyTz)

            val springStart = Calendar.getInstance(nyTz).apply {
                set(2026, Calendar.MARCH, 8, 0, 30, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis

            val springNextDay = Calendar.getInstance(nyTz).apply {
                set(2026, Calendar.MARCH, 9, 0, 30, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis

            assertEquals(
                "23-hour DST spring-forward day must still count as exactly 1 calendar day",
                1,
                DateCountdownUtil.calculateDaysRemaining(springNextDay, springStart)
            )

            val fallStart = Calendar.getInstance(nyTz).apply {
                set(2026, Calendar.NOVEMBER, 1, 0, 30, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis

            val fallNextDay = Calendar.getInstance(nyTz).apply {
                set(2026, Calendar.NOVEMBER, 2, 0, 30, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis

            assertEquals(
                "25-hour DST fall-back day must still count as exactly 1 calendar day",
                1,
                DateCountdownUtil.calculateDaysRemaining(fallNextDay, fallStart)
            )

            assertEquals(0, DateCountdownUtil.calculateDaysRemaining(springStart, springStart))
            assertEquals(-1, DateCountdownUtil.calculateDaysRemaining(springStart, springNextDay))
            assertNull(DateCountdownUtil.calculateDaysRemaining(null, springStart))
        } finally {
            TimeZone.setDefault(originalTz)
        }
    }

    @Test
    fun `ReceiptStorageManager deleteReceipt strictly confines deletions to receipts directory`() {
        val tempRoot = File(System.getProperty("java.io.tmpdir"), "gfinance_receipt_test_${System.nanoTime()}")
        val receiptsDir = File(tempRoot, "receipts").apply { mkdirs() }
        val outsideFile = File(tempRoot, "sensitive_outside.txt").apply { writeText("keep me") }
        val insideFile = File(receiptsDir, "receipt_test.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }

        try {
            // Attempting to delete an outside file or via path traversal must be rejected
            assertFalse(ReceiptStorageManager.deleteReceipt(outsideFile.absolutePath))
            assertTrue("Outside file must not be deleted", outsideFile.exists())

            val traversalPath = File(receiptsDir, "../sensitive_outside.txt").path
            assertFalse("Path traversal must be rejected", ReceiptStorageManager.deleteReceipt(traversalPath))
            assertTrue("Outside file must survive path traversal attempt", outsideFile.exists())

            // Legitimate receipt inside receipts/ must be deleted
            assertTrue(ReceiptStorageManager.deleteReceipt(insideFile.absolutePath))
            assertFalse(insideFile.exists())

            // Missing file returns false / null safely
            assertFalse(ReceiptStorageManager.deleteReceipt(insideFile.absolutePath))
            assertNull(ReceiptStorageManager.loadReceiptBitmap(insideFile.absolutePath))
        } finally {
            outsideFile.delete()
            insideFile.delete()
            receiptsDir.delete()
            tempRoot.delete()
        }
    }

    @Test
    fun `all ChartColorPalettes swatches paired with contrastingInk achieve WCAG AA contrast ratio of at least 4_5 to 1`() {
        val namedPalettes: List<Pair<String, List<Color>>> = listOf(
            "DynamicExpenseRankedColors" to ChartColorPalettes.DynamicExpenseRankedColors,
            "DynamicCustomPalette" to ChartColorPalettes.DynamicCustomPalette,
            "IncomeSlavenBelupo" to ChartColorPalettes.IncomeSlavenBelupo,
            "IncomeGoogleSpreadsheets" to ChartColorPalettes.IncomeGoogleSpreadsheets,
            "IncomeBlueWebInterface" to ChartColorPalettes.IncomeBlueWebInterface,
            "IncomeFlipkart" to ChartColorPalettes.IncomeFlipkart,
            "ExpenseBrightGreen" to ChartColorPalettes.ExpenseBrightGreen
        )

        val failures = mutableListOf<String>()

        for ((paletteName, colors) in namedPalettes) {
            colors.forEachIndexed { index, bgColor ->
                val inkColor = bgColor.contrastingInk()
                val ratio = wcagContrastRatio(bgColor, inkColor)
                if (ratio < 4.5) {
                    val bgHex = String.format("#%06X", bgColor.toArgb() and 0xFFFFFF)
                    val inkHex = String.format("#%06X", inkColor.toArgb() and 0xFFFFFF)
                    failures.add(
                        "$paletteName[$index] bg=$bgHex (lum=${"%.3f".format(bgColor.luminance())}) " +
                            "ink=$inkHex -> contrast=${"%.2f".format(ratio)}:1 (< 4.50:1)"
                    )
                }
            }
        }

        assertTrue(
            "WCAG AA (>= 4.5:1) contrast violations found (${failures.size}):\n${failures.joinToString("\n")}",
            failures.isEmpty()
        )
    }

    private fun wcagContrastRatio(c1: Color, c2: Color): Double {
        val l1 = c1.luminance().toDouble()
        val l2 = c2.luminance().toDouble()
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }
}
