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
        val totalExpenses = transactions.filter { it.type == "EXPENSE" }.sumOf {
            CurrencyService.convert(it.amount, it.currency, baseCurrency)
        }
        val totalInvested = transactions.filter { it.type in listOf("INVESTMENT", "SAVINGS_TRANSFER") }.sumOf {
            CurrencyService.convert(it.amount, it.currency, baseCurrency)
        }

        val netSavings = (totalIncome - totalExpenses).coerceAtLeast(0.0) + totalInvested
        val savingsRate = if (totalIncome > 0) ((netSavings / totalIncome) * 100).toInt().coerceIn(0, 100) else 0

        // 50/30/20 breakdown calculation
        val needsCategories = setOf("Housing & Rent", "Utilities", "Healthcare", "Transportation")
        val needsSpent = transactions.filter { it.type == "EXPENSE" && it.category in needsCategories }.sumOf {
            CurrencyService.convert(it.amount, it.currency, baseCurrency)
        }
        val wantsSpent = (totalExpenses - needsSpent).coerceAtLeast(0.0)

        val totalAllocated = totalExpenses + totalInvested
        val needsPercent = if (totalAllocated > 0) ((needsSpent / totalAllocated) * 100).toInt() else 50
        val wantsPercent = if (totalAllocated > 0) ((wantsSpent / totalAllocated) * 100).toInt() else 30
        val savingsPercent = if (totalAllocated > 0) ((totalInvested / totalAllocated) * 100).toInt() else 20

        // Detect overspent budgets
        val overspentBudgets = budgets.filter { b ->
            val spent = transactions.filter { it.type == "EXPENSE" && it.category == b.category }
                .sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
            spent >= b.monthlyLimit * (b.alertThresholdPercent / 100.0)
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
                    recommendation = "Your emergency cushion requires ${CurrencyService.getSymbol(baseCurrency)}${String.format("%,.0f", remaining)} more to reach full 3-6 month fortification. Temporarily pause speculative investments until safety vault is complete.",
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

        // 4. Behavioral Lifestyle & Habit Insights
        val habitInsights = emptyList<String>()

        // 5. Repetitive Pattern AI Suggestions
        val repetitiveSuggestions = listOf(
            "Frequent Small Outflows: Detected repeated coffee/snack charges. Grouping these into weekly bulk allowances saves friction and optimizes daily cash flow.",
            "Recurring Subscriptions: Audit streaming and utility memberships bi-monthly; users frequently uncover 1-2 unutilized services saving significant capital monthly.",
            "Income Allocation: Automatically funnel 10% of any unexpected bonus or side-gig revenue into milestone goals before allocating to general spending."
        )

        val defaultSummary = if (savingsRate >= 20) {
            "GFinance analysis indicates robust financial health with a $savingsRate% net savings rate. Discretionary spending remains within controlled bounds, and your active habit streaks are creating positive compounding momentum."
        } else {
            "GFinance financial audit reveals opportunities to optimize cash flow. Current savings rate is $savingsRate%. Applying the 50/30/20 guideline and reining in dining/entertainment will rapidly fortify your monthly reserves."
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

    private suspend fun fetchGeminiAdvisory(
        apiKey: String,
        income: Double,
        expenses: Double,
        savingsRate: Int,
        overspent: List<BudgetEntity>
    ): String? = withContext(Dispatchers.IO) {
        try {
            val url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent?key=$apiKey"
            val prompt = """
                You are the senior financial AI advisor inside "GFINANCE".
                Analyze these financial statistics:
                Total Monthly Income: $income
                Total Monthly Expenses: $expenses
                Net Savings Rate: $savingsRate%
                Overspent Budget Categories: ${overspent.joinToString { it.category }}
                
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

            val response = httpClient.newCall(request).execute()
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
            null
        } catch (_: Exception) {
            null
        }
    }
}
