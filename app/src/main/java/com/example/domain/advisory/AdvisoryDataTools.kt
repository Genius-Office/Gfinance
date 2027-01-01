package com.example.domain.advisory

import com.example.data.local.AccountEntity
import com.example.data.local.BudgetEntity
import com.example.data.local.GoalEntity
import com.example.data.local.HabitEntity
import com.example.data.local.NextExpenseEntity
import com.example.data.local.TransactionEntity
import com.example.domain.BudgetEvaluator
import com.example.domain.CategoryRegistry
import com.example.domain.CurrencyService
import com.example.domain.TariffSchedule
import com.example.domain.TransferTariffMatcher
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Deterministic On-Device Query, Calculation, Diet Analysis, Routine Learning,
 * and Draft Generation engine.
 *
 * Principle #1: "The app calculates, Gemini explains."
 * Every sum, count, average, comparison, diet breakdown, and projection comes strictly
 * from exact Room/ledger records filtered through AdvisoryPrivacySanitizer.
 */
object AdvisoryDataTools {

    private val monthKeyFormat: ThreadLocal<SimpleDateFormat> =
        object : ThreadLocal<SimpleDateFormat>() {
            override fun initialValue(): SimpleDateFormat = SimpleDateFormat("yyyy-MM", Locale.US)
        }

    private val PALETTE = listOf(
        "#047857", "#1E3A8A", "#D97706", "#DC2626", "#7C3AED", "#0D9488", "#64748B"
    )

    private val FOOD_ENGLISH_SW_KEYWORDS = listOf(
        "food", "beverage", "grocer", "restaurant", "dining", "coffee", "snack", "lunch",
        "dinner", "breakfast", "cafe", "bakery", "takeout", "delivery", "supermarket",
        "market", "sokoni", "chakula", "mboga", "vinywaji", "matunda", "nyama", "samaki",
        "kuku", "mayai", "maziwa", "mchele", "unga", "mkate", "maharage", "ndizi", "viazi",
        "mafuta ya kupikia", "cooking oil", "soda", "juice", "juisi", "chai", "kahawa",
        "chips", "pilau", "ugali", "wali", "chapati", "mandazi", "vitafunwa", "mgahawa",
        "hotel", "bistro", "pizza", "burger", "fruit", "vegetable", "salad", "water", "maji ya kunywa"
    )

    private val DIET_VEG_FRUIT = listOf(
        "mboga", "matunda", "vegetable", "veg", "fruit", "salad", "tomato", "nyanya",
        "onion", "vitunguu", "spinach", "mchicha", "cabbage", "avocado", "parachichi",
        "banana", "ndizi", "mango", "embe", "orange", "machungwa", "apple", "watermelon",
        "tikiti", "papaya", "carrot", "green", "lettuce", "kale", "sukuma"
    )
    private val DIET_STAPLES = listOf(
        "rice", "mchele", "wali", "flour", "unga", "ugali", "bread", "mkate", "maize",
        "mahindi", "potato", "viazi", "pasta", "spaghetti", "oats", "cereal", "chapati",
        "beans", "maharage", "lentil", "dengu", "cassava", "muhogo", "wheat", "sembe"
    )
    private val DIET_PROTEIN = listOf(
        "meat", "nyama", "beef", "chicken", "kuku", "fish", "samaki", "egg", "mayai",
        "milk", "maziwa", "yogurt", "mtindi", "cheese", "pork", "goat", "mbuzi",
        "dagaa", "sardine", "nut", "karanga", "peanut", "protein", "liver", "maini"
    )
    private val DIET_COOKING_OIL = listOf(
        "cooking oil", "mafuta ya kupikia", "mafuta", "sunflower oil", "olive oil",
        "butter", "siagi", "margarine", "salt", "chumvi", "sugar", "sukari", "spice", "viungo"
    )
    private val DIET_SUGARY_DRINKS = listOf(
        "soda", "coca", "pepsi", "fanta", "sprite", "energy drink", "red bull", "azam",
        "juice", "juisi", "vinywaji", "drink", "sweet", "candy", "chocolate", "cake",
        "keki", "ice cream", "biscuit", "biskuti", "donut", "mandazi", "samosa", "snack",
        "coffee", "latte", "frappe", "milkshake", "beer", "bia", "wine", "alcohol"
    )
    private val DIET_EATING_OUT = listOf(
        "restaurant", "mgahawa", "dining", "takeout", "delivery", "uber eats", "bolt food",
        "kfc", "pizza", "burger", "chips", "mishkaki", "nyama choma", "pilau", "lunch",
        "dinner", "breakfast", "cafe", "bistro", "fast food", "canteen", "hotel", "mama ntilie", "mama lishe"
    )
    private val VAGUE_FOOD_ONLY = setOf(
        "food", "chakula", "foods", "groceries", "grocery", "shopping", "manunuzi",
        "food & beverages", "food and beverage", "food and beverages", "misc", "other", "general",
        "expense", "expenses", "matumizi", "soko", "market", "supermarket"
    )

    // =========================================================================
    // PERIOD WINDOWS (EXACTLY MATCHING RECORDS SCREEN)
    // =========================================================================

    fun resolvePeriodBounds(period: AdvisoryPeriod, nowMillis: Long = System.currentTimeMillis()): Pair<Long, Long> {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val endOfToday = (cal.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis

        return when (period) {
            AdvisoryPeriod.THIS_WEEK -> {
                val start = (cal.clone() as Calendar).apply {
                    firstDayOfWeek = Calendar.MONDAY
                    set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }.timeInMillis
                start to endOfToday
            }
            AdvisoryPeriod.THIS_MONTH -> {
                val start = (cal.clone() as Calendar).apply {
                    set(Calendar.DAY_OF_MONTH, 1)
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }.timeInMillis
                start to endOfToday
            }
            AdvisoryPeriod.LAST_30_DAYS -> {
                (endOfToday - 30L * 86_400_000L + 1L) to endOfToday
            }
            AdvisoryPeriod.LAST_90_DAYS -> {
                (endOfToday - 90L * 86_400_000L + 1L) to endOfToday
            }
            AdvisoryPeriod.LAST_MONTH -> {
                val startThisMonth = (cal.clone() as Calendar).apply {
                    set(Calendar.DAY_OF_MONTH, 1)
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                val endLast = startThisMonth.timeInMillis - 1L
                val startLast = (startThisMonth.clone() as Calendar).apply {
                    add(Calendar.MONTH, -1)
                }.timeInMillis
                startLast to endLast
            }
            AdvisoryPeriod.THIS_YEAR -> {
                val start = (cal.clone() as Calendar).apply {
                    set(Calendar.DAY_OF_YEAR, 1)
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }.timeInMillis
                start to endOfToday
            }
        }
    }

    fun computePeriodSnapshot(
        allTransactions: List<TransactionEntity>,
        settings: AdvisoryConsentAndSettings,
        period: AdvisoryPeriod,
        baseCurrency: String,
        nowMillis: Long = System.currentTimeMillis()
    ): PeriodSnapshot {
        val allowed = AdvisoryPrivacySanitizer.filterAllowedTransactions(allTransactions, settings)
        val (start, end) = resolvePeriodBounds(period, nowMillis)
        val inPeriod = allowed.filter { it.dateMillis in start..end }

        val income = inPeriod.filter {
            it.type.equals("INCOME", ignoreCase = true) &&
                !com.example.domain.starter.StarterCatalog.isNonEarningsIncome(it)
        }.sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
        val expenses = inPeriod.filter { BudgetEvaluator.isExpenseTransaction(it) }
            .sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
        val fees = computeTotalFees(inPeriod, baseCurrency)

        return PeriodSnapshot(
            period = period,
            startMillis = start,
            endMillis = end,
            totalIncome = income,
            totalExpenses = expenses,
            totalFees = fees,
            netBalance = income - expenses,
            entryCount = inPeriod.size,
            currency = baseCurrency
        )
    }

    fun computeTotalFees(transactions: List<TransactionEntity>, baseCurrency: String): Double {
        return transactions.sumOf { tx ->
            val isFeeCat = tx.category.equals(CategoryRegistry.TRANSACTION_FEE_CATEGORY, ignoreCase = true) ||
                tx.category.contains("fee", ignoreCase = true) ||
                tx.title.contains("fee", ignoreCase = true) ||
                tx.title.contains("makato", ignoreCase = true) ||
                tx.title.contains("levy", ignoreCase = true)
            when {
                isFeeCat && BudgetEvaluator.isExpenseTransaction(tx) ->
                    CurrencyService.convert(tx.amount, tx.currency, baseCurrency)
                tx.transferRateOrFee > 0.0 ->
                    CurrencyService.convert(tx.transferRateOrFee, tx.currency, baseCurrency)
                else -> 0.0
            }
        }
    }

    // =========================================================================
    // TOOL 1: search_transactions
    // =========================================================================

    fun searchTransactions(
        allTransactions: List<TransactionEntity>,
        accounts: List<AccountEntity>,
        settings: AdvisoryConsentAndSettings,
        startMillis: Long? = null,
        endMillis: Long? = null,
        type: String? = null,
        categoryQuery: String? = null,
        accountQuery: String? = null,
        keyword: String? = null,
        minAmount: Double? = null,
        maxAmount: Double? = null,
        limit: Int = 50
    ): List<TransactionEntity> {
        val allowed = AdvisoryPrivacySanitizer.filterAllowedTransactions(allTransactions, settings)
        val accNameById = accounts.associate { it.id to it.name.lowercase(Locale.ROOT) }
        val kwLower = keyword?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val catLower = categoryQuery?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val accLower = accountQuery?.trim()?.lowercase(Locale.ROOT).orEmpty()

        // Expand bilingual aliases for broad search
        val expandedTerms = expandBilingualQueryTerms(kwLower)

        return allowed.filter { tx ->
            if (startMillis != null && tx.dateMillis < startMillis) return@filter false
            if (endMillis != null && tx.dateMillis > endMillis) return@filter false
            if (!type.isNullOrBlank() && !tx.type.equals(type, ignoreCase = true)) return@filter false
            if (minAmount != null && tx.amount < minAmount) return@filter false
            if (maxAmount != null && tx.amount > maxAmount) return@filter false

            if (catLower.isNotBlank()) {
                val catText = "${tx.category} ${tx.subcategory}".lowercase(Locale.ROOT)
                if (!catText.contains(catLower)) return@filter false
            }

            if (accLower.isNotBlank()) {
                val fromName = tx.fromAccountId?.let { accNameById[it] }.orEmpty()
                val toName = tx.toAccountId?.let { accNameById[it] }.orEmpty()
                if (!fromName.contains(accLower) && !toName.contains(accLower)) return@filter false
            }

            if (expandedTerms.isNotEmpty()) {
                val haystack = "${tx.title} ${tx.category} ${tx.subcategory} ${tx.notes}".lowercase(Locale.ROOT)
                if (expandedTerms.none { haystack.contains(it) }) return@filter false
            }
            true
        }.sortedByDescending { it.dateMillis }.take(limit)
    }

    private fun expandBilingualQueryTerms(query: String): List<String> {
        if (query.isBlank()) return emptyList()
        val terms = mutableSetOf(query)
        val pairs = listOf(
            listOf("food", "chakula", "mboga", "vinywaji", "groceries", "restaurant", "mgahawa"),
            listOf("transport", "nauli", "daladala", "bus", "fuel", "mafuta", "uber", "bolt", "taxi"),
            listOf("rent", "kodi", "nyumba", "housing"),
            listOf("fee", "fees", "makato", "charge", "levy", "tariff"),
            listOf("church", "kanisani", "sadaka", "tithe", "offering", "zaka"),
            listOf("electricity", "umeme", "luku", "tanesco"),
            listOf("water", "maji", "dawasa"),
            listOf("internet", "bundle", "airtime", "vocha", "data"),
            listOf("salary", "mshahara", "income", "mapato"),
            listOf("health", "afya", "hospital", "dawa", "pharmacy", "medical")
        )
        pairs.forEach { group ->
            if (group.any { query.contains(it) }) terms.addAll(group)
        }
        return terms.toList()
    }

    // =========================================================================
    // TOOL 2: summarize
    // =========================================================================

    data class CategoryBreakdownSummary(
        val period: AdvisoryPeriod,
        val totalIncome: Double,
        val totalExpenses: Double,
        val totalFees: Double,
        val netBalance: Double,
        val totalCount: Int,
        val averageExpense: Double,
        val categorySlices: List<AdvisoryChartSlice>,
        val accountSlices: List<AdvisoryChartSlice>,
        val matchingTransactionIds: List<Long>
    )

    fun summarizePeriod(
        allTransactions: List<TransactionEntity>,
        accounts: List<AccountEntity>,
        settings: AdvisoryConsentAndSettings,
        period: AdvisoryPeriod,
        baseCurrency: String,
        nowMillis: Long = System.currentTimeMillis()
    ): CategoryBreakdownSummary {
        val allowed = AdvisoryPrivacySanitizer.filterAllowedTransactions(allTransactions, settings)
        val (start, end) = resolvePeriodBounds(period, nowMillis)
        val inPeriod = allowed.filter { it.dateMillis in start..end }
        val expenseTxs = inPeriod.filter { BudgetEvaluator.isExpenseTransaction(it) }
        val incomeTxs = inPeriod.filter { it.type.equals("INCOME", ignoreCase = true) }

        val totalIncome = incomeTxs.sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
        val totalExpenses = expenseTxs.sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
        val totalFees = computeTotalFees(inPeriod, baseCurrency)
        val avgExpense = if (expenseTxs.isNotEmpty()) totalExpenses / expenseTxs.size else 0.0

        val catGroups = expenseTxs.groupBy { it.category.ifBlank { "Uncategorized" } }
            .entries
            .map { (cat, list) ->
                val sum = list.sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
                Triple(cat, sum, list)
            }
            .sortedByDescending { it.second }

        val catSlices = catGroups.mapIndexed { idx, (cat, sum, list) ->
            val pct = if (totalExpenses > 0.0) ((sum / totalExpenses) * 100.0).roundToInt() else 0
            AdvisoryChartSlice(
                label = cat,
                amount = sum,
                count = list.size,
                percentage = pct,
                transactionIds = list.map { it.id },
                colorHex = PALETTE[idx % PALETTE.size]
            )
        }

        val accMap = accounts.associateBy { it.id }
        val accGroups = expenseTxs.groupBy { tx ->
            val id = tx.fromAccountId ?: tx.accountId
            id?.let { accMap[it]?.name } ?: "Unassigned"
        }.entries.map { (accName, list) ->
            val sum = list.sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
            Triple(accName, sum, list)
        }.sortedByDescending { it.second }

        val accSlices = accGroups.mapIndexed { idx, (name, sum, list) ->
            val pct = if (totalExpenses > 0.0) ((sum / totalExpenses) * 100.0).roundToInt() else 0
            AdvisoryChartSlice(
                label = name,
                amount = sum,
                count = list.size,
                percentage = pct,
                transactionIds = list.map { it.id },
                colorHex = PALETTE[idx % PALETTE.size]
            )
        }

        return CategoryBreakdownSummary(
            period = period,
            totalIncome = totalIncome,
            totalExpenses = totalExpenses,
            totalFees = totalFees,
            netBalance = totalIncome - totalExpenses,
            totalCount = inPeriod.size,
            averageExpense = avgExpense,
            categorySlices = catSlices,
            accountSlices = accSlices,
            matchingTransactionIds = inPeriod.map { it.id }
        )
    }

    // =========================================================================
    // TOOL 3: compare_periods
    // =========================================================================

    data class PeriodComparisonResult(
        val currentLabel: String,
        val previousLabel: String,
        val currentExpenses: Double,
        val previousExpenses: Double,
        val expenseDelta: Double,
        val expenseDeltaPercent: Int,
        val currentIncome: Double,
        val previousIncome: Double,
        val topCategoryDrivers: List<Triple<String, Double, List<Long>>>, // (category, delta, currentTxIds)
        val allInvolvedIds: List<Long>
    )

    fun comparePeriods(
        allTransactions: List<TransactionEntity>,
        accounts: List<AccountEntity>,
        settings: AdvisoryConsentAndSettings,
        currentPeriod: AdvisoryPeriod = AdvisoryPeriod.THIS_MONTH,
        previousPeriod: AdvisoryPeriod = AdvisoryPeriod.LAST_MONTH,
        baseCurrency: String,
        nowMillis: Long = System.currentTimeMillis()
    ): PeriodComparisonResult {
        val curr = summarizePeriod(allTransactions, accounts, settings, currentPeriod, baseCurrency, nowMillis)
        val prev = summarizePeriod(allTransactions, accounts, settings, previousPeriod, baseCurrency, nowMillis)

        val currByCat = curr.categorySlices.associateBy { it.label }
        val prevByCat = prev.categorySlices.associateBy { it.label }
        val allCats = (currByCat.keys + prevByCat.keys).distinct()

        val drivers = allCats.map { cat ->
            val c = currByCat[cat]?.amount ?: 0.0
            val p = prevByCat[cat]?.amount ?: 0.0
            Triple(cat, c - p, currByCat[cat]?.transactionIds.orEmpty())
        }.sortedByDescending { abs(it.second) }.take(5)

        val delta = curr.totalExpenses - prev.totalExpenses
        val pct = if (prev.totalExpenses > 0.0) ((delta / prev.totalExpenses) * 100.0).roundToInt() else 0

        return PeriodComparisonResult(
            currentLabel = currentPeriod.label,
            previousLabel = previousPeriod.label,
            currentExpenses = curr.totalExpenses,
            previousExpenses = prev.totalExpenses,
            expenseDelta = delta,
            expenseDeltaPercent = pct,
            currentIncome = curr.totalIncome,
            previousIncome = prev.totalIncome,
            topCategoryDrivers = drivers,
            allInvolvedIds = (curr.matchingTransactionIds + prev.matchingTransactionIds).distinct()
        )
    }

    // =========================================================================
    // TOOL 4: find_recurring
    // =========================================================================

    data class RecurringPatternItem(
        val label: String,
        val category: String,
        val occurrences: Int,
        val averageAmount: Double,
        val totalAmount: Double,
        val usualAccountId: Long?,
        val usualAccountName: String,
        val usualDayOfWeek: Int?, // Calendar.SUNDAY..SATURDAY if strongly clustered
        val transactionIds: List<Long>
    )

    fun findRecurringPatterns(
        allTransactions: List<TransactionEntity>,
        accounts: List<AccountEntity>,
        settings: AdvisoryConsentAndSettings,
        baseCurrency: String,
        lookbackDays: Int = 90,
        nowMillis: Long = System.currentTimeMillis()
    ): List<RecurringPatternItem> {
        val allowed = AdvisoryPrivacySanitizer.filterAllowedTransactions(allTransactions, settings)
        val cutoff = nowMillis - lookbackDays.toLong() * 86_400_000L
        val recentExpenses = allowed.filter {
            it.dateMillis >= cutoff && BudgetEvaluator.isExpenseTransaction(it) && it.title.isNotBlank()
        }
        val accMap = accounts.associateBy { it.id }

        return recentExpenses.groupBy { it.title.trim().lowercase(Locale.ROOT) }
            .values
            .filter { it.size >= 2 }
            .map { group ->
                val display = group.first().title.trim()
                val total = group.sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
                val avg = total / group.size
                val topAccId = group.mapNotNull { it.fromAccountId ?: it.accountId }
                    .groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
                val dayCounts = group.map { tx ->
                    Calendar.getInstance().apply { timeInMillis = tx.dateMillis }.get(Calendar.DAY_OF_WEEK)
                }.groupingBy { it }.eachCount()
                val dominantDay = dayCounts.maxByOrNull { it.value }
                    ?.takeIf { it.value.toDouble() / group.size.toDouble() >= 0.65 }
                    ?.key

                RecurringPatternItem(
                    label = display,
                    category = group.first().category,
                    occurrences = group.size,
                    averageAmount = avg,
                    totalAmount = total,
                    usualAccountId = topAccId,
                    usualAccountName = topAccId?.let { accMap[it]?.name } ?: "Cash",
                    usualDayOfWeek = dominantDay,
                    transactionIds = group.map { it.id }
                )
            }
            .sortedByDescending { it.totalAmount }
            .take(12)
    }

    // =========================================================================
    // TOOL 5: get_budgets_goals
    // =========================================================================

    data class BudgetsAndGoalsSnapshot(
        val overspentBudgets: List<Triple<BudgetEntity, Double, Int>>, // (budget, spent, pct)
        val activeGoals: List<Pair<GoalEntity, Int>>, // (goal, progressPct)
        val upcomingBills: List<NextExpenseEntity>,
        val activeHabits: List<HabitEntity>,
        val realMonthlySurplus: Double
    )

    fun getBudgetsAndGoalsSnapshot(
        allTransactions: List<TransactionEntity>,
        budgets: List<BudgetEntity>,
        goals: List<GoalEntity>,
        habits: List<HabitEntity>,
        nextExpenses: List<NextExpenseEntity>,
        settings: AdvisoryConsentAndSettings,
        baseCurrency: String,
        nowMillis: Long = System.currentTimeMillis()
    ): BudgetsAndGoalsSnapshot {
        val allowed = AdvisoryPrivacySanitizer.filterAllowedTransactions(allTransactions, settings)
        val monthKey = monthKeyFormat.get()!!.format(Date(nowMillis))
        val monthSnap = computePeriodSnapshot(allTransactions, settings, AdvisoryPeriod.THIS_MONTH, baseCurrency, nowMillis)

        val overspent = budgets
            .filter { it.monthYearKey.isBlank() || it.monthYearKey == monthKey }
            .map { b ->
                val spent = BudgetEvaluator.calculateSpent(allowed, b, baseCurrency, monthKey)
                val pct = if (b.monthlyLimit > 0.0) ((spent / b.monthlyLimit) * 100.0).roundToInt() else 0
                Triple(b, spent, pct)
            }
            .filter { it.third >= it.first.alertThresholdPercent }
            .sortedByDescending { it.third }

        val goalProgress = goals.map { g ->
            val pct = if (g.targetAmount > 0.0) ((g.currentAmount / g.targetAmount) * 100.0).roundToInt().coerceIn(0, 100) else 0
            g to pct
        }

        val upcoming = nextExpenses
            .filter { !it.isPaid && it.nextDueDateMillis <= nowMillis + 14L * 86_400_000L }
            .sortedBy { it.nextDueDateMillis }

        return BudgetsAndGoalsSnapshot(
            overspentBudgets = overspent,
            activeGoals = goalProgress,
            upcomingBills = upcoming,
            activeHabits = habits,
            realMonthlySurplus = (monthSnap.totalIncome - monthSnap.totalExpenses).coerceAtLeast(0.0)
        )
    }

    // =========================================================================
    // DEEP FOOD & DIET ANALYSIS (ENGLISH + SWAHILI + GROUP RECORDING)
    // =========================================================================

    data class DietReviewAnalysis(
        val periodLabel: String,
        val totalCounted: Int,
        val totalSpend: Double,
        val unclearCount: Int,
        val leftOutCount: Int,
        val groupSlices: List<AdvisoryChartSlice>,
        val items: List<DeepReviewItem>,
        val currency: String
    )

    fun analyzeFoodAndDiet(
        allTransactions: List<TransactionEntity>,
        settings: AdvisoryConsentAndSettings,
        baseCurrency: String,
        days: Int = 30,
        excludedTransactionIds: Set<Long> = emptySet(),
        nowMillis: Long = System.currentTimeMillis()
    ): DietReviewAnalysis {
        val allowed = AdvisoryPrivacySanitizer.filterAllowedTransactions(allTransactions, settings)
        val cutoff = nowMillis - days.toLong() * 86_400_000L
        val recentExpenses = allowed.filter {
            it.dateMillis >= cutoff && BudgetEvaluator.isExpenseTransaction(it)
        }

        val matched = mutableListOf<DeepReviewItem>()
        var leftOut = 0

        for (tx in recentExpenses) {
            if (tx.id in excludedTransactionIds) {
                leftOut++
                continue
            }
            val combined = "${tx.title} ${tx.category} ${tx.subcategory} ${tx.notes}".lowercase(Locale.ROOT)
            val isFoodCategory = tx.category.contains("food", ignoreCase = true) ||
                tx.category.contains("beverage", ignoreCase = true) ||
                tx.category.contains("dining", ignoreCase = true) ||
                tx.category.contains("chakula", ignoreCase = true) ||
                tx.subcategory.contains("grocer", ignoreCase = true) ||
                tx.subcategory.contains("restaurant", ignoreCase = true) ||
                tx.subcategory.contains("coffee", ignoreCase = true) ||
                tx.subcategory.contains("snack", ignoreCase = true)

            val isFoodKeyword = FOOD_ENGLISH_SW_KEYWORDS.any { kw -> combined.contains(kw) }
            val isGroupFood = !tx.groupId.isNullOrBlank() && (isFoodCategory || isFoodKeyword)

            if (!isFoodCategory && !isFoodKeyword && !isGroupFood) {
                leftOut++
                continue
            }

            val cleanTitleLower = tx.title.trim().lowercase(Locale.ROOT)
            val detailText = "${tx.title} ${tx.subcategory} ${tx.notes}".lowercase(Locale.ROOT)

            val (bucket, isUnclear) = classifyDietBucket(cleanTitleLower, detailText, tx.subcategory.lowercase(Locale.ROOT))

            matched.add(
                DeepReviewItem(
                    transactionId = tx.id,
                    title = tx.title.ifBlank { tx.category },
                    category = tx.category,
                    subcategory = tx.subcategory,
                    amount = CurrencyService.convert(tx.amount, tx.currency, baseCurrency),
                    currency = baseCurrency,
                    dateMillis = tx.dateMillis,
                    groupLabel = bucket,
                    isUnclear = isUnclear,
                    isGroupRecorded = !tx.groupId.isNullOrBlank(),
                    isExcludedByUser = false
                )
            )
        }

        val totalSpend = matched.sumOf { it.amount }
        val bucketOrder = listOf(
            "Vegetables & Fruit" to "#16A34A",
            "Staples" to "#0D9488",
            "Protein" to "#1E3A8A",
            "Cooking Oil & Essentials" to "#D97706",
            "Sugary Drinks & Snacks" to "#DC2626",
            "Eating Out" to "#7C3AED",
            "Unclear" to "#64748B"
        )

        val slices = bucketOrder.mapNotNull { (label, color) ->
            val groupItems = matched.filter { it.groupLabel == label }
            if (groupItems.isEmpty()) null
            else {
                val sum = groupItems.sumOf { it.amount }
                val pct = if (totalSpend > 0.0) ((sum / totalSpend) * 100.0).roundToInt() else 0
                AdvisoryChartSlice(
                    label = label,
                    amount = sum,
                    count = groupItems.size,
                    percentage = pct,
                    transactionIds = groupItems.map { it.transactionId },
                    colorHex = color
                )
            }
        }

        return DietReviewAnalysis(
            periodLabel = "Last $days days",
            totalCounted = matched.size,
            totalSpend = totalSpend,
            unclearCount = matched.count { it.isUnclear },
            leftOutCount = leftOut,
            groupSlices = slices,
            items = matched,
            currency = baseCurrency
        )
    }

    private fun classifyDietBucket(cleanTitle: String, detailText: String, subLower: String): Pair<String, Boolean> {
        val isEatingOut = DIET_EATING_OUT.any { detailText.contains(it) || subLower.contains(it) }
        val isSugary = DIET_SUGARY_DRINKS.any { detailText.contains(it) }
        val isVegFruit = DIET_VEG_FRUIT.any { detailText.contains(it) }
        val isProtein = DIET_PROTEIN.any { detailText.contains(it) }
        val isStaple = DIET_STAPLES.any { detailText.contains(it) }
        val isOil = DIET_COOKING_OIL.any { detailText.contains(it) }

        return when {
            isVegFruit -> "Vegetables & Fruit" to false
            isProtein -> "Protein" to false
            isStaple -> "Staples" to false
            isOil -> "Cooking Oil & Essentials" to false
            isSugary -> "Sugary Drinks & Snacks" to false
            isEatingOut -> "Eating Out" to false
            cleanTitle.isBlank() || cleanTitle in VAGUE_FOOD_ONLY -> "Unclear" to true
            else -> "Unclear" to true
        }
    }

    // =========================================================================
    // TOOL 6: draft_entry (MULTI-ITEM ENGLISH & SWAHILI CHAT ENTRY PARSER)
    // =========================================================================

    fun draftEntriesFromChatMessage(
        userMessage: String,
        accounts: List<AccountEntity>,
        existingTransactions: List<TransactionEntity>,
        tariffSchedules: List<TariffSchedule>,
        baseCurrency: String,
        nowMillis: Long = System.currentTimeMillis()
    ): List<ChatDraftEntry> {
        val text = userMessage.trim()
        val lower = text.lowercase(Locale.ROOT)

        // Detect account mentioned globally (e.g., "kwa M-Pesa", "via CRDB", "from Cash")
        val matchedAccount = accounts.firstOrNull { acc ->
            val accClean = acc.name.lowercase(Locale.ROOT)
            lower.contains(accClean) ||
                (accClean.contains("m-pesa") && (lower.contains("mpesa") || lower.contains("m-pesa"))) ||
                (accClean.contains("cash") && (lower.contains("cash") || lower.contains("taslimu"))) ||
                (accClean.contains("crdb") && lower.contains("crdb")) ||
                (accClean.contains("nmb") && lower.contains("nmb")) ||
                (accClean.contains("airtel") && lower.contains("airtel")) ||
                (accClean.contains("tigo") && (lower.contains("tigo") || lower.contains("mixx") || lower.contains("yas"))) ||
                (accClean.contains("halo") && lower.contains("halo"))
        } ?: accounts.firstOrNull()

        // Detect date hint ("jana" / "yesterday")
        val entryDate = if (lower.contains("jana") || lower.contains("yesterday")) {
            nowMillis - 86_400_000L
        } else nowMillis

        // Detect transaction type
        val isIncome = lower.contains("received") || lower.contains("nimepokea") ||
            lower.contains("nilipokea") || lower.contains("salary") || lower.contains("mshahara") ||
            lower.contains("income") || lower.contains("mapato") || lower.contains("bonus") ||
            lower.contains("sold") || lower.contains("nimeuza")

        val isTransfer = lower.contains("transfer") || lower.contains("nimehamisha") ||
            lower.contains("hamisha") || lower.contains("moved") || lower.contains("withdraw")

        // Split compound phrases like "Nimenunua mboga 4,000 na mafuta 5,000 kwa M-Pesa leo"
        val cleanedForSplit = text
            .replace(Regex("""(?i)\b(?:kwa|via|from|using|kutoka)\s+[A-Za-z0-9\-\s]{2,25}(?:\s+(?:leo|jana|today|yesterday))?$"""), "")
            .replace(Regex("""(?i)\b(?:nimenunua|nilitumia|nimepata|nimepokea|bought|spent|paid|received|add|log|record)\b"""), "")
            .trim()

        val clauses = cleanedForSplit
            .split(Regex("""(?i)\s+(?:na|and|,|\+|pia)\s+"""))
            .map { it.trim() }
            .filter { it.isNotBlank() && Regex("""\d""").containsMatchIn(it) }

        val targetClauses = if (clauses.isNotEmpty()) clauses else listOf(text)
        val amountRegex = Regex("""(\d{1,3}(?:,\d{3})+|\d+(?:\.\d{1,2})?)\s*(k\b|K\b)?""")

        val results = mutableListOf<ChatDraftEntry>()
        for (clause in targetClauses) {
            val match = amountRegex.find(clause) ?: continue
            var amt = match.groupValues[1].replace(",", "").toDoubleOrNull() ?: continue
            if (match.groupValues[2].equals("k", ignoreCase = true) && amt < 10_000.0) {
                amt *= 1000.0
            }
            if (amt <= 0.0) continue

            val rawLabel = clause
                .replace(match.value, " ")
                .replace(Regex("""(?i)\b(?:tzs|tsh|sh\.?|shilingi|usd|kes|leo|jana|today|yesterday|for|on|ya|wa|za|kwenye|katika)\b"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }

            val (category, subcategory) = inferCategoryAndSubcategory(rawLabel, isIncome, isTransfer)
            val title = rawLabel.ifBlank { if (isIncome) "Income Entry" else if (isTransfer) "Account Transfer" else category }

            // Check duplicate against recent existing / SMS transactions on same day & same amount
            val dayBucket = entryDate / 86_400_000L
            val dupMatch = existingTransactions.firstOrNull { ex ->
                ex.dateMillis / 86_400_000L == dayBucket && abs(ex.amount - amt) < 0.5
            }
            val dupWarning = dupMatch?.let {
                "Possible duplicate of existing '${it.title}' (${if (it.isAutoParsed) "SMS entry" else "manual entry"})"
            }

            // Estimate transaction fee using existing TransferTariffMatcher when paying via mobile money
            val estFee = if (!isIncome && matchedAccount != null && tariffSchedules.isNotEmpty()) {
                val rail = TransferTariffMatcher.detectPreferredRails(
                    fromAccount = matchedAccount,
                    toAccount = null
                ).firstOrNull()
                val schedule = rail?.let { r -> tariffSchedules.firstOrNull { it.rail == r } }
                if (schedule != null) {
                    TransferTariffMatcher.matchSchedule(schedule, amt)?.totalFee ?: 0.0
                } else 0.0
            } else 0.0

            val isUncertain = rawLabel.isBlank() || matchedAccount == null || dupWarning != null

            results.add(
                ChatDraftEntry(
                    title = title,
                    amount = amt,
                    currency = matchedAccount?.currency ?: baseCurrency,
                    type = when {
                        isTransfer -> "TRANSFER"
                        isIncome -> "INCOME"
                        else -> "EXPENSE"
                    },
                    category = category,
                    subcategory = subcategory,
                    accountId = matchedAccount?.id,
                    accountName = matchedAccount?.name ?: "Default Account",
                    dateMillis = entryDate,
                    notes = "Added via AI Advisory chat",
                    estimatedFee = estFee,
                    duplicateWarning = dupWarning,
                    isUncertain = isUncertain
                )
            )
        }
        return results
    }

    fun inferCategoryAndSubcategory(label: String, isIncome: Boolean, isTransfer: Boolean): Pair<String, String> {
        if (isTransfer) return "Transfers & Movements" to "Internal Account Transfer"
        val l = label.lowercase(Locale.ROOT)
        if (isIncome) {
            return when {
                l.contains("salary") || l.contains("mshahara") -> "Primary Salary" to "Base Salary"
                l.contains("bonus") -> "Bonuses" to "Performance Incentive"
                l.contains("freelance") || l.contains("sale") || l.contains("mauzo") -> "Side Hustle" to "Freelance Work"
                else -> "Other Income" to "General"
            }
        }
        return when {
            DIET_VEG_FRUIT.any { l.contains(it) } || DIET_STAPLES.any { l.contains(it) } || DIET_PROTEIN.any { l.contains(it) } ->
                "Food & Beverages" to "Groceries"
            DIET_EATING_OUT.any { l.contains(it) } ->
                "Food & Beverages" to "Restaurants & Dining"
            DIET_SUGARY_DRINKS.any { l.contains(it) } ->
                "Food & Beverages" to "Coffee & Snacks"
            l.contains("mafuta") && !l.contains("kupikia") ->
                "Transportation" to "Fuel & Gas"
            l.contains("mafuta") && l.contains("kupikia") ->
                "Food & Beverages" to "Groceries"
            l.contains("daladala") || l.contains("bus") || l.contains("nauli") || l.contains("uber") || l.contains("bolt") || l.contains("taxi") || l.contains("boda") ->
                "Transportation" to "Public Transit"
            l.contains("rent") || l.contains("kodi") ->
                "Home Utilities" to "Rent & Housing"
            l.contains("luku") || l.contains("umeme") || l.contains("electric") ->
                "Home Utilities" to "Electricity & Gas"
            l.contains("maji") || l.contains("water") ->
                "Home Utilities" to "Water & Trash"
            l.contains("bundle") || l.contains("internet") || l.contains("airtime") || l.contains("wifi") ->
                "Home Utilities" to "Internet & Mobile"
            l.contains("sadaka") || l.contains("kanisani") || l.contains("offering") || l.contains("tithe") || l.contains("gift") ->
                "Other Expenses" to "Gifts & Charity"
            l.contains("dawa") || l.contains("hospital") || l.contains("clinic") || l.contains("pharmacy") ->
                "Other Expenses" to "Medical & Pharmacy"
            l.contains("fee") || l.contains("makato") ->
                CategoryRegistry.TRANSACTION_FEE_CATEGORY to "Transfer Fee"
            else -> "Other Expenses" to "General Miscellaneous"
        }
    }

    // =========================================================================
    // TOOL 7: draft_goal (GOAL / BUDGET / MILESTONE / CHALLENGE FROM REAL DATA)
    // =========================================================================

    fun draftGoalFromSurplus(
        allTransactions: List<TransactionEntity>,
        accounts: List<AccountEntity>,
        settings: AdvisoryConsentAndSettings,
        baseCurrency: String,
        requestedTitle: String? = null,
        requestedTarget: Double? = null
    ): ChatDraftPlan {
        val snap = computePeriodSnapshot(allTransactions, settings, AdvisoryPeriod.THIS_MONTH, baseCurrency)
        val monthlySurplus = (snap.totalIncome - snap.totalExpenses).coerceAtLeast(0.0)
        val suggestedMonthly = if (monthlySurplus > 0.0) (monthlySurplus * 0.5) else (snap.totalExpenses * 0.1).coerceAtLeast(50_000.0)
        val target = requestedTarget?.takeIf { it > 0.0 } ?: (snap.totalExpenses * 3.0).coerceAtLeast(suggestedMonthly * 6.0)
        val monthsNeeded = if (suggestedMonthly > 0.0) ceil(target / suggestedMonthly).toInt().coerceIn(1, 60) else 6
        val targetDate = System.currentTimeMillis() + monthsNeeded.toLong() * 30L * 86_400_000L

        return ChatDraftPlan(
            kind = DraftPlanKind.GOAL,
            title = requestedTitle?.ifBlank { null } ?: "3-Month Emergency Safety Fund",
            targetAmount = target,
            monthlyContribution = suggestedMonthly,
            targetDateMillis = targetDate,
            currency = baseCurrency,
            notes = "Suggested from your real monthly surplus (${CurrencyService.format(monthlySurplus, baseCurrency)}/mo → ~$monthsNeeded months)."
        )
    }

    // =========================================================================
    // WHAT-IF CALCULATOR
    // =========================================================================

    fun calculateWhatIf(
        allTransactions: List<TransactionEntity>,
        goals: List<GoalEntity>,
        settings: AdvisoryConsentAndSettings,
        categoryKeyword: String,
        reductionFraction: Double, // e.g., 0.5 for "halve"
        baseCurrency: String,
        nowMillis: Long = System.currentTimeMillis()
    ): WhatIfSummary {
        val allowed = AdvisoryPrivacySanitizer.filterAllowedTransactions(allTransactions, settings)
        val cutoff = nowMillis - 30L * 86_400_000L
        val recentExpenses = allowed.filter { it.dateMillis >= cutoff && BudgetEvaluator.isExpenseTransaction(it) }
        val expanded = expandBilingualQueryTerms(categoryKeyword.lowercase(Locale.ROOT))

        val matching = recentExpenses.filter { tx ->
            val hay = "${tx.title} ${tx.category} ${tx.subcategory} ${tx.notes}".lowercase(Locale.ROOT)
            if (categoryKeyword.contains("eating out", ignoreCase = true) || categoryKeyword.contains("restaurant", ignoreCase = true)) {
                DIET_EATING_OUT.any { hay.contains(it) } || tx.subcategory.contains("Restaurant", ignoreCase = true)
            } else {
                expanded.any { hay.contains(it) }
            }
        }

        val currentSpend = matching.sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
        val monthlySavings = currentSpend * reductionFraction.coerceIn(0.05, 1.0)

        val snap = computePeriodSnapshot(allTransactions, settings, AdvisoryPeriod.LAST_30_DAYS, baseCurrency, nowMillis)
        val baseMonthlySurplus = (snap.totalIncome - snap.totalExpenses).coerceAtLeast(0.0)
        val activeGoal = goals.firstOrNull { !it.isAchieved && it.targetAmount > it.currentAmount }

        val remaining = activeGoal?.let { (it.targetAmount - it.currentAmount).coerceAtLeast(0.0) }
        val currMonths = if (remaining != null && baseMonthlySurplus > 0.0) ceil(remaining / baseMonthlySurplus).toInt() else null
        val newMonthlySurplus = baseMonthlySurplus + monthlySavings
        val newMonths = if (remaining != null && newMonthlySurplus > 0.0) ceil(remaining / newMonthlySurplus).toInt() else null

        val pctLabel = "${(reductionFraction * 100).roundToInt()}%"
        return WhatIfSummary(
            scenarioLabel = "Cut $categoryKeyword by $pctLabel",
            categoryName = categoryKeyword,
            currentMonthlySpend = currentSpend,
            projectedMonthlySavings = monthlySavings,
            goalTitle = activeGoal?.title,
            currentMonthsToGoal = currMonths,
            newMonthsToGoal = newMonths,
            currency = baseCurrency
        )
    }

    // =========================================================================
    // DATA QUALITY SCORE & VAGUE ENTRY SUGGESTIONS
    // =========================================================================

    fun computeDataQualityScore(
        allTransactions: List<TransactionEntity>,
        settings: AdvisoryConsentAndSettings
    ): DataQualityReport {
        val allowed = AdvisoryPrivacySanitizer.filterAllowedTransactions(allTransactions, settings)
        if (allowed.isEmpty()) {
            return DataQualityReport(100, 0, 0, 0, emptyList(), emptyList())
        }
        val vague = allowed.filter { tx ->
            val t = tx.title.trim().lowercase(Locale.ROOT)
            t.length < 3 || t in VAGUE_FOOD_ONLY || t == "imported record" || t == "general expense"
        }
        val clearCount = allowed.size - vague.size
        val score = ((clearCount.toDouble() / allowed.size.toDouble()) * 100.0).roundToInt().coerceIn(0, 100)

        val suggestions = vague.take(6).map { tx ->
            val (sCat, sSub) = inferCategoryAndSubcategory(
                label = "${tx.title} ${tx.notes}",
                isIncome = tx.type.equals("INCOME", ignoreCase = true),
                isTransfer = tx.type.equals("TRANSFER", ignoreCase = true)
            )
            VagueEntrySuggestion(
                transactionId = tx.id,
                currentTitle = tx.title.ifBlank { "(blank)" },
                currentCategory = tx.category,
                suggestedCategory = sCat,
                suggestedSubcategory = sSub,
                amount = tx.amount,
                currency = tx.currency
            )
        }

        return DataQualityReport(
            scorePercent = score,
            totalEntries = allowed.size,
            clearEntries = clearCount,
            vagueEntries = vague.size,
            vagueEntryIds = vague.map { it.id },
            categorySuggestions = suggestions
        )
    }

    // =========================================================================
    // SMART DAILY ROUTINE / QUESTION FLOW LEARNER (PERSONALIZED BY HISTORY + DAY)
    // =========================================================================

    fun buildDailyRoutineSession(
        allTransactions: List<TransactionEntity>,
        accounts: List<AccountEntity>,
        settings: AdvisoryConsentAndSettings,
        baseCurrency: String,
        isSwahili: Boolean,
        nowMillis: Long = System.currentTimeMillis()
    ): RoutineCheckInSession {
        val allowed = AdvisoryPrivacySanitizer.filterAllowedTransactions(allTransactions, settings)
        val recurring = findRecurringPatterns(allTransactions, accounts, settings, baseCurrency, 90, nowMillis)
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val dayOfWeek = cal.get(Calendar.DAY_OF_WEEK)
        val isSunday = dayOfWeek == Calendar.SUNDAY
        val defaultCashAcc = accounts.firstOrNull { it.type == "CASH" || it.name.contains("cash", ignoreCase = true) }
            ?: accounts.firstOrNull()

        val steps = mutableListOf<RoutineQuestionStep>()

        // 1. Sunday Church / Offering question if Sunday OR user has historical Sunday offering entries
        val offeringHistory = allowed.filter { tx ->
            val hay = "${tx.title} ${tx.category} ${tx.subcategory} ${tx.notes}".lowercase(Locale.ROOT)
            hay.contains("sadaka") || hay.contains("offering") || hay.contains("kanisani") || hay.contains("church") || hay.contains("tithe")
        }
        if (isSunday || offeringHistory.isNotEmpty()) {
            val usualAccId = offeringHistory.mapNotNull { it.fromAccountId }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
                ?: defaultCashAcc?.id
            val usualAccName = accounts.firstOrNull { it.id == usualAccId }?.name ?: defaultCashAcc?.name ?: "Cash"
            val avgAmt = offeringHistory.takeIf { it.isNotEmpty() }?.map { it.amount }?.average()
            if (isSunday) {
                steps.add(
                    RoutineQuestionStep(
                        questionText = if (isSwahili) {
                            "Umeenda kanisani leo? Kama ndio, ulitoa sadaka ya sh. ngapi? (Akaunti yako ya kawaida: $usualAccName)"
                        } else {
                            "Did you go to church today? If yes, how much offering did you give? (Usual account: $usualAccName)"
                        },
                        category = "Other Expenses",
                        subcategory = "Gifts & Charity",
                        defaultTitle = if (isSwahili) "Sadaka ya Jumapili" else "Sunday Church Offering",
                        defaultAccountId = usualAccId,
                        defaultAccountName = usualAccName,
                        typicalAmount = avgAmt,
                        patternReason = if (offeringHistory.isNotEmpty()) "Based on ${offeringHistory.size} past offering entries" else "Sunday check-in"
                    )
                )
            }
        }

        // 2. Commute / Transport (daladala / bus / private fuel) — remembers usual account automatically!
        val transportHistory = allowed.filter { tx ->
            tx.category.contains("transport", ignoreCase = true) ||
                listOf("daladala", "bus", "nauli", "fuel", "mafuta", "uber", "bolt", "boda").any {
                    tx.title.lowercase(Locale.ROOT).contains(it)
                }
        }
        val transportAccId = transportHistory.mapNotNull { it.fromAccountId }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
            ?: defaultCashAcc?.id
        val transportAccName = accounts.firstOrNull { it.id == transportAccId }?.name ?: defaultCashAcc?.name ?: "Cash"
        val transportAvg = transportHistory.takeIf { it.isNotEmpty() }?.map { it.amount }?.average()

        steps.add(
            RoutineQuestionStep(
                questionText = if (isSwahili) {
                    "Leo umetumia sh. ngapi kwenye daladala, bus, au usafiri binafsi kwenda na kurudi kazini? (Nitatumia $transportAccName moja kwa moja kama kawaida yako)"
                } else {
                    "How much did you spend on transport (daladala, bus, or private fuel/ride) today? (I'll pre-fill $transportAccName from your usual pattern)"
                },
                category = "Transportation",
                subcategory = "Public Transit",
                defaultTitle = if (isSwahili) "Nauli / Usafiri wa Leo" else "Daily Commute Transport",
                defaultAccountId = transportAccId,
                defaultAccountName = transportAccName,
                typicalAmount = transportAvg,
                patternReason = "Usual payment method: $transportAccName"
            )
        )

        // 3. Work Lunch / Food check-in
        val lunchHistory = allowed.filter { tx ->
            val hay = "${tx.title} ${tx.subcategory}".lowercase(Locale.ROOT)
            hay.contains("lunch") || hay.contains("chakula") || hay.contains("restaurant") || hay.contains("mgahawa")
        }
        val lunchAccId = lunchHistory.mapNotNull { it.fromAccountId }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
            ?: defaultCashAcc?.id
        val lunchAccName = accounts.firstOrNull { it.id == lunchAccId }?.name ?: defaultCashAcc?.name ?: "Cash"
        val lunchAvg = lunchHistory.takeIf { it.isNotEmpty() }?.map { it.amount }?.average()

        steps.add(
            RoutineQuestionStep(
                questionText = if (isSwahili) {
                    "Je, ulikula lunch kazini leo? Kama ndio, ilikuwa ya sh. ngapi? (Akaunti: $lunchAccName)"
                } else {
                    "Did you have lunch at work today? If yes, how much did it cost? (Account: $lunchAccName)"
                },
                category = "Food & Beverages",
                subcategory = "Restaurants & Dining",
                defaultTitle = if (isSwahili) "Lunch Kazini" else "Work Lunch",
                defaultAccountId = lunchAccId,
                defaultAccountName = lunchAccName,
                typicalAmount = lunchAvg,
                patternReason = "Usual payment method: $lunchAccName"
            )
        )

        // 4. Add up to 2 extra top recurring patterns discovered from the user's own history!
        recurring.filterNot { r ->
            val l = r.label.lowercase(Locale.ROOT)
            l.contains("lunch") || l.contains("nauli") || l.contains("daladala") || l.contains("sadaka") || l.contains("transport")
        }.take(2).forEach { pat ->
            steps.add(
                RoutineQuestionStep(
                    questionText = if (isSwahili) {
                        "Kwa kawaida huwa unatumia pesa kwenye '${pat.label}' (~${CurrencyService.format(pat.averageAmount, baseCurrency)}). Je, umetumia leo? Kama ndio, kiasi gani?"
                    } else {
                        "You regularly record '${pat.label}' (~${CurrencyService.format(pat.averageAmount, baseCurrency)} via ${pat.usualAccountName}). Any spend on it today?"
                    },
                    category = pat.category,
                    subcategory = "",
                    defaultTitle = pat.label,
                    defaultAccountId = pat.usualAccountId ?: defaultCashAcc?.id,
                    defaultAccountName = pat.usualAccountName,
                    typicalAmount = pat.averageAmount,
                    patternReason = "Appeared ${pat.occurrences}x in your recent history"
                )
            )
        }

        return RoutineCheckInSession(
            title = if (isSwahili) "Ukaguzi wa Matumizi ya Leo" else "Daily Expense Routine Check-In",
            languageIsSwahili = isSwahili,
            steps = steps,
            currentStepIndex = 0,
            isFinished = false
        )
    }

    // =========================================================================
    // OPT-IN PROACTIVE ALERTS & DATA-FIT SUGGESTED CHIPS
    // =========================================================================

    fun computeProactiveAlerts(
        allTransactions: List<TransactionEntity>,
        budgets: List<BudgetEntity>,
        nextExpenses: List<NextExpenseEntity>,
        accounts: List<AccountEntity>,
        settings: AdvisoryConsentAndSettings,
        baseCurrency: String,
        nowMillis: Long = System.currentTimeMillis()
    ): List<AdvisoryAlertItem> {
        if (!settings.alertsEnabled) return emptyList()
        val alerts = mutableListOf<AdvisoryAlertItem>()
        val bg = getBudgetsAndGoalsSnapshot(allTransactions, budgets, emptyList(), emptyList(), nextExpenses, settings, baseCurrency, nowMillis)

        bg.overspentBudgets.take(2).forEach { (b, spent, pct) ->
            alerts.add(
                AdvisoryAlertItem(
                    id = "budget_${b.id}",
                    title = "Budget Alert: ${b.category} at $pct%",
                    detail = "Spent ${CurrencyService.format(spent, baseCurrency)} of ${CurrencyService.format(b.monthlyLimit, baseCurrency)} this month.",
                    severity = if (pct >= 100) "HIGH" else "MEDIUM",
                    actionTarget = AdvisoryAppTarget.BUDGETS
                )
            )
        }

        bg.upcomingBills.take(2).forEach { bill ->
            val daysLeft = ((bill.nextDueDateMillis - nowMillis) / 86_400_000L).coerceAtLeast(0L)
            alerts.add(
                AdvisoryAlertItem(
                    id = "bill_${bill.id}",
                    title = "Upcoming Bill: ${bill.title}",
                    detail = "${CurrencyService.format(bill.amount, bill.currency)} due in $daysLeft day(s).",
                    severity = if (daysLeft <= 3L) "HIGH" else "INFO",
                    actionTarget = AdvisoryAppTarget.RECORDS
                )
            )
        }

        val snap = computePeriodSnapshot(allTransactions, settings, AdvisoryPeriod.THIS_MONTH, baseCurrency, nowMillis)
        if (snap.totalFees > 0.0 && snap.totalExpenses > 0.0 && (snap.totalFees / snap.totalExpenses) >= 0.05) {
            alerts.add(
                AdvisoryAlertItem(
                    id = "high_fees",
                    title = "Elevated Transaction Fees",
                    detail = "Fees reached ${CurrencyService.format(snap.totalFees, baseCurrency)} this month (${((snap.totalFees / snap.totalExpenses) * 100).roundToInt()}% of spend).",
                    severity = "MEDIUM",
                    actionTarget = AdvisoryAppTarget.RECORDS
                )
            )
        }
        return alerts
    }

    fun buildSuggestedQuestionChips(
        allTransactions: List<TransactionEntity>,
        goals: List<GoalEntity>,
        settings: AdvisoryConsentAndSettings,
        isSwahili: Boolean
    ): List<String> {
        val allowed = AdvisoryPrivacySanitizer.filterAllowedTransactions(allTransactions, settings)
        val hasFood = allowed.any { tx ->
            "${tx.title} ${tx.category} ${tx.subcategory}".lowercase(Locale.ROOT).let { hay ->
                FOOD_ENGLISH_SW_KEYWORDS.any { hay.contains(it) }
            }
        }
        val hasFees = allowed.any {
            it.category.equals(CategoryRegistry.TRANSACTION_FEE_CATEGORY, ignoreCase = true) || it.transferRateOrFee > 0.0
        }
        val hasGoals = goals.any { !it.isAchieved }

        return if (isSwahili) {
            buildList {
                add("Pesa zangu zimeenda wapi mwezi huu?")
                add("Nieleze kwa ufupi lishe yangu")
                add("Anza ukaguzi wa matumizi ya leo")
                if (hasFees) add("Makato ya miamala yamegharimu kiasi gani?")
                add("Linganisha mwezi huu na mwezi uliopita")
                add("Tathmini ya wiki hii")
                add("Nisaidie kupunguza kodi na gharama")
            }
        } else {
            buildList {
                add("Where did my money go this month?")
                if (hasFood) add("Explain simply my diet") else add("Explain simply my diet")
                add("Start daily expense check-in")
                add("Why did I spend more than last month?")
                if (hasFees) add("How much goes to transaction fees?")
                if (hasGoals) add("If I halve eating out, when do I reach my goal?")
                add("Weekly review & wins")
                add("Suggest a savings goal from my surplus")
            }
        }
    }
}
