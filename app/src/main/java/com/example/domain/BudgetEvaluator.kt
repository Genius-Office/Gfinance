package com.example.domain

import com.example.data.local.BudgetEntity
import com.example.data.local.TransactionEntity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class OverallBudgetHealth(
    val healthScore: Int, // 0 - 100
    val healthGrade: String, // "OPTIMAL", "HEALTHY", "WARNING", "CRITICAL"
    val statusSummary: String,
    val totalLimit: Double,
    val totalSpent: Double,
    val totalRemaining: Double,
    val overallUtilizationPercent: Int,
    val totalBudgetsCount: Int,
    val budgetsOnTrackCount: Int,
    val budgetsWarningCount: Int,
    val budgetsExceededCount: Int,
    val recommendation: String
)

data class BudgetHistoryItem(
    val monthName: String, // e.g. "Sep 2026"
    val monthKey: String,  // e.g. "2026-09"
    val limit: Double,
    val spent: Double,
    val isWithinBudget: Boolean,
    val variance: Double,
    val utilizationPercent: Int,
    val transactionCount: Int
)

object BudgetEvaluator {

    private val NON_ALPHANUMERIC_REGEX = Regex("[^a-z0-9]")

    private val monthKeyFormatter = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("yyyy-MM", Locale.US)
    }

    private val monthLabelFormatter = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("MMM yyyy", Locale.US)
    }

    private fun formatMonthKey(date: Date): String = monthKeyFormatter.get()!!.format(date)

    private fun formatMonthLabel(date: Date): String = monthLabelFormatter.get()!!.format(date)

    fun normalize(name: String): String {
        return name.lowercase(Locale.US)
            .replace("&", "and")
            .replace("dining", "food")
            .replace("beverages", "food")
            .replace("housing", "home")
            .replace("utilities", "home")
            .replace(NON_ALPHANUMERIC_REGEX, "")
    }

    fun isExpenseTransaction(tx: TransactionEntity): Boolean {
        val t = tx.type.uppercase(Locale.US)
        return t == "EXPENSE" || (t != "INCOME" && t != "TRANSFER" && t != "SAVINGS_TRANSFER" && t != "INVESTMENT")
    }

    fun matches(tx: TransactionEntity, budget: BudgetEntity): Boolean {
        if (!isExpenseTransaction(tx)) return false

        val txCat = tx.category.trim()
        val txSub = tx.subcategory.trim()
        val bCat = budget.category.trim()
        val bSub = budget.subcategory.trim()

        // 1. If budget is scoped to a specific subcategory, NEVER fall through to parent category
        if (bSub.isNotBlank() && !bSub.equals("All", ignoreCase = true) && !bSub.equals("All Subcategories", ignoreCase = true)) {
            val subMatched = txSub.equals(bSub, ignoreCase = true) ||
                    txCat.equals(bSub, ignoreCase = true) ||
                    (txSub.isNotBlank() && normalize(txSub) == normalize(bSub)) ||
                    tx.title.contains(bSub, ignoreCase = true)

            val catMatched = bCat.isBlank() ||
                    txCat.equals(bCat, ignoreCase = true) ||
                    normalize(txCat) == normalize(bCat) ||
                    matchesCategorySynonyms(txCat, bCat)

            return subMatched && catMatched
        }

        // 2. Budget is for an entire category
        if (txCat.equals(bCat, ignoreCase = true)) return true

        val normTx = normalize(txCat)
        val normB = normalize(bCat)
        if (normTx.isNotBlank() && normTx == normB) return true

        // Category Synonyms & Aliases
        if (matchesCategorySynonyms(txCat, bCat)) return true

        // Check if transaction's subcategory is what budget category points to
        if (txSub.isNotBlank() && txSub.equals(bCat, ignoreCase = true)) return true

        return false
    }

    private fun matchesCategorySynonyms(c1: String, c2: String): Boolean {
        // Food synonyms
        val isFood1 = c1.contains("Food", ignoreCase = true) || c1.contains("Beverage", ignoreCase = true) || c1.contains("Dining", ignoreCase = true)
        val isFood2 = c2.contains("Food", ignoreCase = true) || c2.contains("Beverage", ignoreCase = true) || c2.contains("Dining", ignoreCase = true)
        if (isFood1 && isFood2) return true

        // Housing & Utilities synonyms
        val isHome1 = c1.contains("Home", ignoreCase = true) || c1.contains("Housing", ignoreCase = true) || c1.contains("Utilities", ignoreCase = true) || c1.contains("Rent", ignoreCase = true)
        val isHome2 = c2.contains("Home", ignoreCase = true) || c2.contains("Housing", ignoreCase = true) || c2.contains("Utilities", ignoreCase = true) || c2.contains("Rent", ignoreCase = true)
        if (isHome1 && isHome2) return true

        // Transport synonyms
        val isTransport1 = c1.contains("Transport", ignoreCase = true) || c1.contains("Transit", ignoreCase = true) || c1.contains("Auto", ignoreCase = true)
        val isTransport2 = c2.contains("Transport", ignoreCase = true) || c2.contains("Transit", ignoreCase = true) || c2.contains("Auto", ignoreCase = true)
        if (isTransport1 && isTransport2) return true

        // Entertainment synonyms
        val isEnt1 = c1.contains("Entertain", ignoreCase = true) || c1.contains("Leisure", ignoreCase = true)
        val isEnt2 = c2.contains("Entertain", ignoreCase = true) || c2.contains("Leisure", ignoreCase = true)
        if (isEnt1 && isEnt2) return true

        // Personal Care synonyms (strictly separate from Healthcare)
        val isPers1 = c1.contains("Personal", ignoreCase = true) || c1.contains("Grooming", ignoreCase = true) || c1.contains("Beauty", ignoreCase = true) || c1.contains("Salon", ignoreCase = true)
        val isPers2 = c2.contains("Personal", ignoreCase = true) || c2.contains("Grooming", ignoreCase = true) || c2.contains("Beauty", ignoreCase = true) || c2.contains("Salon", ignoreCase = true)
        if (isPers1 && isPers2) return true

        // Healthcare synonyms (strictly separate from Personal Care)
        val isHealth1 = c1.contains("Health", ignoreCase = true) || c1.contains("Medical", ignoreCase = true) || c1.contains("Pharmacy", ignoreCase = true) || c1.contains("Clinic", ignoreCase = true) || c1.contains("Hospital", ignoreCase = true)
        val isHealth2 = c2.contains("Health", ignoreCase = true) || c2.contains("Medical", ignoreCase = true) || c2.contains("Pharmacy", ignoreCase = true) || c2.contains("Clinic", ignoreCase = true) || c2.contains("Hospital", ignoreCase = true)
        if (isHealth1 && isHealth2) return true

        return false
    }

    fun calculateSpent(
        transactions: List<TransactionEntity>,
        budget: BudgetEntity,
        baseCurrency: String,
        monthKey: String? = null
    ): Double {
        val targetMonth = monthKey ?: budget.monthYearKey.ifBlank { formatMonthKey(Date()) }

        val matching = transactions.filter { tx ->
            if (!matches(tx, budget)) return@filter false
            if (targetMonth.isNotBlank()) {
                val txMonth = formatMonthKey(Date(tx.dateMillis))
                txMonth == targetMonth
            } else {
                true
            }
        }

        return matching.sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
    }

    fun getMatchingTransactions(
        transactions: List<TransactionEntity>,
        budget: BudgetEntity,
        monthKey: String? = null
    ): List<TransactionEntity> {
        return transactions.filter { tx ->
            if (!matches(tx, budget)) return@filter false
            if (monthKey != null && monthKey.isNotBlank()) {
                val txMonth = formatMonthKey(Date(tx.dateMillis))
                txMonth == monthKey
            } else {
                true
            }
        }.sortedByDescending { it.dateMillis }
    }

    fun calculateMonthlyHistory(
        transactions: List<TransactionEntity>,
        budget: BudgetEntity,
        baseCurrency: String,
        timeFrameMonths: Int = 6
    ): List<BudgetHistoryItem> {
        val result = mutableListOf<BudgetHistoryItem>()

        // Generate backwards from current month using real recorded transactions only
        val monthsToGen = (0 until timeFrameMonths).reversed()
        for (offset in monthsToGen) {
            val cal = Calendar.getInstance().apply {
                add(Calendar.MONTH, -offset)
            }
            val mKey = formatMonthKey(cal.time)
            val mName = formatMonthLabel(cal.time)

            val monthTxs = transactions.filter { tx ->
                matches(tx, budget) && formatMonthKey(Date(tx.dateMillis)) == mKey
            }

            val actualSpent = monthTxs.sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
            val limit = budget.monthlyLimit

            result.add(
                BudgetHistoryItem(
                    monthName = mName,
                    monthKey = mKey,
                    limit = limit,
                    spent = actualSpent,
                    isWithinBudget = actualSpent <= limit,
                    variance = actualSpent - limit,
                    utilizationPercent = if (limit > 0) ((actualSpent / limit) * 100).toInt() else 0,
                    transactionCount = monthTxs.size
                )
            )
        }

        return result
    }

    fun calculateOverallBudgetHealth(
        budgets: List<BudgetEntity>,
        transactions: List<TransactionEntity>,
        baseCurrency: String,
        monthKey: String? = null
    ): OverallBudgetHealth {
        if (budgets.isEmpty()) {
            return OverallBudgetHealth(
                healthScore = 100,
                healthGrade = "NO BUDGETS SET",
                statusSummary = "No active monthly budget caps configured yet.",
                totalLimit = 0.0,
                totalSpent = 0.0,
                totalRemaining = 0.0,
                overallUtilizationPercent = 0,
                totalBudgetsCount = 0,
                budgetsOnTrackCount = 0,
                budgetsWarningCount = 0,
                budgetsExceededCount = 0,
                recommendation = "Tap 'Set Budget' to establish monthly caps on key expense categories like Food, Utilities, and Transportation."
            )
        }

        var totalLimit = 0.0
        var totalSpent = 0.0
        var onTrack = 0
        var warning = 0
        var exceeded = 0

        budgets.forEach { budget ->
            val limit = budget.monthlyLimit
            val spent = calculateSpent(transactions, budget, baseCurrency, monthKey)
            totalLimit += limit
            totalSpent += spent

            val pct = if (limit > 0) ((spent / limit) * 100).toInt() else 0
            when {
                pct >= 100 -> exceeded++
                pct >= budget.alertThresholdPercent -> warning++
                else -> onTrack++
            }
        }

        val totalRemaining = (totalLimit - totalSpent).coerceAtLeast(0.0)
        val overallUtilization = if (totalLimit > 0) ((totalSpent / totalLimit) * 100).toInt() else 0

        // Score logic (0 - 100)
        var score = 100

        // Utilization penalties
        if (overallUtilization > 100) {
            score -= (35 + (overallUtilization - 100) * 1.5).toInt()
        } else if (overallUtilization > 85) {
            score -= (15 + (overallUtilization - 85) * 1.2).toInt()
        } else if (overallUtilization > 70) {
            score -= ((overallUtilization - 70) * 0.8).toInt()
        }

        // Individual category penalties
        score -= (exceeded * 16)
        score -= (warning * 6)

        val finalScore = score.coerceIn(8, 100)

        val (grade, summary, recommendation) = when {
            finalScore >= 85 && exceeded == 0 -> Triple(
                "OPTIMAL",
                "Excellent budget discipline across all categories",
                "Your overall spending is well below configured caps. High financial health protects your savings and wealth acceleration targets."
            )
            finalScore >= 70 && exceeded == 0 -> Triple(
                "HEALTHY",
                "Budgets on track with steady spending pace",
                "Spending is pacing consistently. Keep monitoring alert thresholds as the month progresses."
            )
            finalScore >= 50 || (exceeded <= 1 && overallUtilization <= 95) -> Triple(
                "WARNING",
                "Approaching threshold limits in key categories",
                if (exceeded > 0) "$exceeded category has exceeded its monthly limit. Curtail non-essential purchases to restore health."
                else "$warning categories are nearing alert caps. Review discretionary spending."
            )
            else -> Triple(
                "CRITICAL",
                "Budget overrun detected across multiple categories",
                "$exceeded categories exceeded limit and total utilization is $overallUtilization%. Immediate spending freeze recommended on non-essential categories."
            )
        }

        return OverallBudgetHealth(
            healthScore = finalScore,
            healthGrade = grade,
            statusSummary = summary,
            totalLimit = totalLimit,
            totalSpent = totalSpent,
            totalRemaining = totalRemaining,
            overallUtilizationPercent = overallUtilization,
            totalBudgetsCount = budgets.size,
            budgetsOnTrackCount = onTrack,
            budgetsWarningCount = warning,
            budgetsExceededCount = exceeded,
            recommendation = recommendation
        )
    }
}
