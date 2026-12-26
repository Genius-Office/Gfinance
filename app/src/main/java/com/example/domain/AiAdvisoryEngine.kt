package com.example.domain

import com.example.BuildConfig
import com.example.data.local.BudgetEntity
import com.example.data.local.GoalEntity
import com.example.data.local.HabitEntity
import com.example.data.local.TransactionEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

data class ExpertAdvice(
    val expertName: String,
    val expertTitle: String,
    val recommendation: String,
    val priorityLevel: String // "HIGH", "MEDIUM", "INSIGHT"
)

data class AiFinancialReport(
    val summaryOverview: String,
    val savingsRatePercent: Int,
    val needsRatio: Int,
    val wantsRatio: Int,
    val savingsRatio: Int,
    val expertAdvices: List<ExpertAdvice>,
    val habitLifestyleInsights: List<String>,
    val repetitivePatternSuggestions: List<String>
)

object AiAdvisoryEngine {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val monthKeyFormat = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("yyyy-MM", Locale.US)
    }

    private val needsCategories = setOf(
        "Housing & Rent",
        "Utilities",
        "Home Utilities",
        "Healthcare",
        "Transportation"
    )

    private val subscriptionKeywords = listOf(
        "netflix", "spotify", "youtube", "icloud", "prime", "disney", "hulu",
        "dstv", "azam", "startimes", "subscription", "membership", "wifi", "internet", "bundle"
    )

    suspend fun generateComprehensiveReport(
        transactions: List<TransactionEntity>,
        budgets: List<BudgetEntity>,
        goals: List<GoalEntity>,
        habits: List<HabitEntity>,
        baseCurrency: String
    ): AiFinancialReport = withContext(Dispatchers.Default) {
        val totalIncome = transactions.filter { it.type == "INCOME" }.sumOf {
            CurrencyService.convert(it.amount, it.currency, baseCurrency)
        }
        val expenseTxs = transactions.filter { BudgetEvaluator.isExpenseTransaction(it) }
        val totalExpenses = expenseTxs.sumOf {
            CurrencyService.convert(it.amount, it.currency, baseCurrency)
        }
        val totalInvested = transactions.filter { it.type in listOf("INVESTMENT", "SAVINGS_TRANSFER") }.sumOf {
            CurrencyService.convert(it.amount, it.currency, baseCurrency)
        }

        val netSavings = (totalIncome - totalExpenses).coerceAtLeast(0.0) + totalInvested
        val savingsRate = if (totalIncome > 0) ((netSavings / totalIncome) * 100).toInt().coerceIn(0, 100) else 0

        // 50/30/20 breakdown calculation (matching Housing & Rent, Utilities, Home Utilities, Healthcare, Transportation)
        val needsSpent = expenseTxs.filter { tx ->
            needsCategories.any { it.equals(tx.category.trim(), ignoreCase = true) }
        }.sumOf {
            CurrencyService.convert(it.amount, it.currency, baseCurrency)
        }
        val wantsSpent = (totalExpenses - needsSpent).coerceAtLeast(0.0)

        val totalAllocated = totalExpenses + totalInvested
        val needsPercent = if (totalAllocated > 0) ((needsSpent / totalAllocated) * 100).toInt() else 50
        val wantsPercent = if (totalAllocated > 0) ((wantsSpent / totalAllocated) * 100).toInt() else 30
        val savingsPercent = if (totalAllocated > 0) ((totalInvested / totalAllocated) * 100).toInt() else 20

        // Detect overspent budgets strictly scoped to the current calendar month
        val currentMonthKey = monthKeyFormat.get()!!.format(Date())
        val currentMonthBudgets = budgets.filter { b ->
            b.monthYearKey.isBlank() || b.monthYearKey == currentMonthKey
        }
        val overspentBudgets = currentMonthBudgets.filter { b ->
            val spentThisMonth = BudgetEvaluator.calculateSpent(
                transactions = transactions,
                budget = b,
                baseCurrency = baseCurrency,
                monthKey = currentMonthKey
            )
            b.monthlyLimit > 0.0 && spentThisMonth >= b.monthlyLimit * (b.alertThresholdPercent / 100.0)
        }

        // Try Gemini AI if API key is configured
        var aiSummary: String? = null
        val apiKey = try {
            BuildConfig::class.java.getField("GEMINI_API_KEY").get(null) as? String
        } catch (_: Exception) {
            null
        }

        if (!apiKey.isNullOrBlank() && apiKey != "MY_GEMINI_API_KEY") {
            aiSummary = fetchGeminiAdvisory(apiKey, totalIncome, totalExpenses, savingsRate, overspentBudgets)
        }

        // Deep expert perspectives synthesized
        val expertList = mutableListOf<ExpertAdvice>()

        // 1. Elizabeth Warren (50/30/20)
        if (needsPercent > 55) {
            expertList.add(
                ExpertAdvice(
                    expertName = "Elizabeth Warren Lens",
                    expertTitle = "Balanced Money 50/30/20 Framework",
                    recommendation = "Fixed essentials consume $needsPercent% of outgoing funds (target: 50%). Look into renegotiating telecom/utility plans or refinancing fixed monthly commitments to release cash flow.",
                    priorityLevel = "HIGH"
                )
            )
        } else {
            expertList.add(
                ExpertAdvice(
                    expertName = "Elizabeth Warren Lens",
                    expertTitle = "Balanced Money 50/30/20 Framework",
                    recommendation = "Your essential living expenses ($needsPercent%) are comfortably under control. Protect this baseline by directing surpluses directly into planned savings before lifestyle inflation sets in.",
                    priorityLevel = "INSIGHT"
                )
            )
        }

        // 2. Warren Buffett (Value & Compounding)
        if (totalInvested < totalIncome * 0.15) {
            expertList.add(
                ExpertAdvice(
                    expertName = "Warren Buffett Principle",
                    expertTitle = "Value & Compounding Capital",
                    recommendation = "Do not save what is left after spending, but spend what is left after saving. Automate transfers of at least 15-20% of all incoming revenue into broad market index assets on the day funds arrive.",
                    priorityLevel = "HIGH"
                )
            )
        } else {
            expertList.add(
                ExpertAdvice(
                    expertName = "Warren Buffett Principle",
                    expertTitle = "Compounding & Consistency",
                    recommendation = "Outstanding asset-accumulation momentum! Your investment allocation exceeds 15%. Focus on holding through market fluctuations and avoiding high-fee discretionary instruments.",
                    priorityLevel = "INSIGHT"
                )
            )
        }

        // 3. Dave Ramsey (Debt-Free & Liquid Safety)
        val emergencyGoal = goals.find { it.title.contains("Emergency", ignoreCase = true) }
        if (emergencyGoal != null && emergencyGoal.currentAmount < emergencyGoal.targetAmount) {
            val remaining = emergencyGoal.targetAmount - emergencyGoal.currentAmount
            expertList.add(
                ExpertAdvice(
                    expertName = "Dave Ramsey Strategy",
                    expertTitle = "Financial Peace & Emergency Safety",
                    recommendation = "Your emergency cushion requires ${CurrencyService.format(remaining, baseCurrency)} more to reach full 3-6 month fortification. Temporarily pause speculative investments until safety vault is complete.",
                    priorityLevel = "MEDIUM"
                )
            )
        } else {
            expertList.add(
                ExpertAdvice(
                    expertName = "Dave Ramsey Strategy",
                    expertTitle = "Foundation Fortified",
                    recommendation = "Your safety foundation provides security against unexpected life shocks. Any surplus revenue can now aggressively target high-return milestones.",
                    priorityLevel = "INSIGHT"
                )
            )
        }

        // 4. Behavioral Lifestyle & Habit Insights derived from actual habits
        val habitInsights = buildHabitInsights(habits)

        // 5. Real Repetitive Merchant & Category Pattern Suggestions computed from actual transactions
        val repetitiveSuggestions = detectRepetitivePatterns(
            expenseTxs = expenseTxs,
            totalExpenses = totalExpenses,
            overspentBudgets = overspentBudgets,
            baseCurrency = baseCurrency
        )

        val defaultSummary = if (savingsRate >= 20) {
            "GFinance analysis indicates robust financial health with a $savingsRate% net savings rate. Discretionary spending remains within controlled bounds, and your active financial discipline is creating positive compounding momentum."
        } else {
            "GFinance financial audit reveals opportunities to optimize cash flow. Current savings rate is $savingsRate%. Applying the 50/30/20 guideline and trimming high-frequency discretionary spending will rapidly fortify your monthly reserves."
        }

        AiFinancialReport(
            summaryOverview = aiSummary ?: defaultSummary,
            savingsRatePercent = savingsRate,
            needsRatio = needsPercent,
            wantsRatio = wantsPercent,
            savingsRatio = savingsPercent,
            expertAdvices = expertList,
            habitLifestyleInsights = habitInsights,
            repetitivePatternSuggestions = repetitiveSuggestions
        )
    }

    private fun buildHabitInsights(habits: List<HabitEntity>): List<String> {
        if (habits.isEmpty()) return emptyList()
        val insights = mutableListOf<String>()
        val topHabit = habits.maxByOrNull { it.currentStreak }
        if (topHabit != null && topHabit.currentStreak > 0) {
            insights.add(
                "Strongest Habit Momentum: '${topHabit.title}' is on a ${topHabit.currentStreak}-day streak — consistency in daily tracking directly correlates with higher savings retention."
            )
        }
        val stalledHabits = habits.filter { it.currentStreak == 0 }
        if (stalledHabits.isNotEmpty()) {
            insights.add(
                "Habit Restart Opportunity: ${stalledHabits.size} tracked habit${if (stalledHabits.size == 1) "" else "s"} currently at a 0-day streak (e.g. '${stalledHabits.first().title}'). Pairing check-ins with your evening reminder helps rebuild momentum."
            )
        }
        return insights
    }

    private fun detectRepetitivePatterns(
        expenseTxs: List<TransactionEntity>,
        totalExpenses: Double,
        overspentBudgets: List<BudgetEntity>,
        baseCurrency: String
    ): List<String> {
        if (expenseTxs.isEmpty()) {
            return listOf(
                "No expense patterns recorded yet. Log your daily transactions so GFinance can surface real repeating merchants and category trends."
            )
        }

        val suggestions = mutableListOf<String>()

        // 1. Repeated merchant/title outflows (>= 2 occurrences)
        val merchantGroups = expenseTxs
            .filter { it.title.isNotBlank() }
            .groupBy { it.title.trim().lowercase(Locale.US) }
            .map { (_, txs) ->
                val displayName = txs.first().title.trim()
                val total = txs.sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
                Triple(displayName, txs.size, total)
            }
            .filter { it.second >= 2 }
            .sortedWith(compareByDescending<Triple<String, Int, Double>> { it.second }.thenByDescending { it.third })

        val topMerchant = merchantGroups.firstOrNull()
        if (topMerchant != null) {
            val (name, count, total) = topMerchant
            val avg = total / count
            suggestions.add(
                "Repeated Merchant Outflow: '$name' appeared $count times totaling ${CurrencyService.format(total, baseCurrency)} (avg ${CurrencyService.format(avg, baseCurrency)} each). Setting a dedicated cap or batching purchases could trim recurring drift."
            )
        }

        // 2. Highest-frequency spending category
        val categoryGroups = expenseTxs
            .groupBy { it.category.ifBlank { "Uncategorized" } }
            .map { (cat, txs) ->
                val total = txs.sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
                Triple(cat, txs.size, total)
            }
            .sortedByDescending { it.third }

        val topCategory = categoryGroups.firstOrNull()
        if (topCategory != null && totalExpenses > 0.0) {
            val (cat, count, total) = topCategory
            val sharePct = ((total / totalExpenses) * 100).toInt()
            suggestions.add(
                "Top Expense Driver: '$cat' accounts for $sharePct% of recorded expenses across $count transaction${if (count == 1) "" else "s"} (${CurrencyService.format(total, baseCurrency)}). Reviewing entries in this category offers the highest immediate savings leverage."
            )
        }

        // 3. Potential recurring / subscription outflows found in actual transactions
        val subscriptionTxs = expenseTxs.filter { tx ->
            val combined = "${tx.title} ${tx.category} ${tx.notes}".lowercase(Locale.US)
            subscriptionKeywords.any { kw -> combined.contains(kw) }
        }
        if (subscriptionTxs.isNotEmpty()) {
            val subTotal = subscriptionTxs.sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
            suggestions.add(
                "Recurring Services & Utilities: Detected ${subscriptionTxs.size} recurring/service charge${if (subscriptionTxs.size == 1) "" else "s"} totaling ${CurrencyService.format(subTotal, baseCurrency)}. Verify all active plans are still needed."
            )
        } else if (overspentBudgets.isNotEmpty()) {
            val catNames = overspentBudgets.take(3).joinToString(", ") { it.category }
            suggestions.add(
                "Current-Month Budget Alert: ${overspentBudgets.size} budget${if (overspentBudgets.size == 1) "" else "s"} reached or exceeded threshold this month ($catNames). Prioritize trimming discretionary spending in these categories."
            )
        }

        if (suggestions.isEmpty()) {
            suggestions.add(
                "Spending Distribution Healthy: No high-frequency repeating merchant leaks were detected across your ${expenseTxs.size} recorded expense${if (expenseTxs.size == 1) "" else "s"}."
            )
        }

        return suggestions
    }

    private suspend fun fetchGeminiAdvisory(
        apiKey: String,
        income: Double,
        expenses: Double,
        savingsRate: Int,
        overspent: List<BudgetEntity>
    ): String? = withContext(Dispatchers.IO) {
        try {
            val url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey"
            val prompt = """
                You are the senior financial AI advisor inside "GFINANCE".
                Analyze these financial statistics:
                Total Monthly Income: $income
                Total Monthly Expenses: $expenses
                Net Savings Rate: $savingsRate%
                Overspent Budget Categories (Current Month): ${overspent.joinToString { it.category }.ifBlank { "None" }}
                
                Provide a punchy, inspiring 2-sentence executive financial diagnosis and one high-leverage tactical recommendation.
            """.trimIndent()

            val jsonBody = JSONObject().apply {
                put("contents", JSONArray().put(
                    JSONObject().put("parts", JSONArray().put(
                        JSONObject().put("text", prompt)
                    ))
                ))
            }

            val request = Request.Builder()
                .url(url)
                .post(jsonBody.toString().toRequestBody("application/json".toMediaType()))
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val respStr = response.body?.string() ?: return@withContext null
                    val root = JSONObject(respStr)
                    val candidates = root.optJSONArray("candidates")
                    if (candidates != null && candidates.length() > 0) {
                        val candidate = candidates.getJSONObject(0)
                        val content = candidate.optJSONObject("content")
                        val parts = content?.optJSONArray("parts")
                        if (parts != null && parts.length() > 0) {
                            return@withContext parts.getJSONObject(0).optString("text")
                        }
                    }
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }
}
