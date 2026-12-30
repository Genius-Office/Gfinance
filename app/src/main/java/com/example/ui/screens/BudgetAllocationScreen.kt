package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import com.example.data.local.BudgetEntity
import com.example.domain.AllocationSegment
import com.example.domain.AllocationStrategyFramework
import com.example.domain.AppMode
import com.example.domain.BudgetEvaluator
import com.example.domain.CategoryRegistry
import com.example.domain.CurrencyService
import com.example.domain.OverallBudgetHealth
import com.example.ui.FinanceViewModel
import com.example.ui.components.GracedFooter
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BudgetAllocationScreen(
    viewModel: FinanceViewModel,
    initialPage: Int = 1,
    navToken: Long = 0L,
    isActive: Boolean = true,
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val transactions by viewModel.transactions.collectAsState()
    val budgets by viewModel.budgets.collectAsState()
    val baseCurrency by viewModel.baseCurrency.collectAsState()
    val allocationPlan by viewModel.allocationPlan.collectAsState()
    val frameworks by viewModel.frameworks.collectAsState()
    val allocationGroupsWithSubdivisions by viewModel.allocationGroupsWithSubdivisions.collectAsState()
    val allocationGroups by viewModel.allocationGroups.collectAsState()
    val appMode by viewModel.appMode.collectAsState()

    val initialCalendar = remember(transactions) {
        val latestMillis = transactions.maxOfOrNull { it.dateMillis } ?: System.currentTimeMillis()
        Calendar.getInstance().apply { timeInMillis = latestMillis }
    }
    var selectedCalendar by remember { mutableStateOf(initialCalendar.clone() as Calendar) }

    var selectedBudgetForHistory by remember { mutableStateOf<BudgetEntity?>(null) }
    var selectedCategoryForDetail by remember { mutableStateOf<String?>(null) }
    var isDetailCategoryIncome by remember { mutableStateOf(false) }

    // Hoisted pager, navigation, filter, and dialog states ABOVE early returns so Back preserves state!
    val pagerState = rememberPagerState(
        initialPage = initialPage,
        pageCount = { 3 }
    )
    val coroutineScope = rememberCoroutineScope()
    val pageHistory = remember { mutableStateListOf<Int>() }

    var lastNavToken by remember { mutableLongStateOf(navToken) }
    var showAddBudgetDialog by remember { mutableStateOf(false) }
    var budgetToDelete by remember { mutableStateOf<BudgetEntity?>(null) }
    var showFrameworkEditorDialog by remember { mutableStateOf(false) }
    var frameworkToEdit by remember { mutableStateOf<AllocationStrategyFramework?>(null) }
    var frameworkToDelete by remember { mutableStateOf<AllocationStrategyFramework?>(null) }
    var showResetConfirmDialog by remember { mutableStateOf(false) }
    var showFrameworkInfoTooltip by remember { mutableStateOf(false) }

    // Evaluator visual analytics states
    var evaluationPeriod by remember { mutableStateOf("This Month") }
    var periodDropdownExpanded by remember { mutableStateOf(false) }

    val monthlyFormat = remember { SimpleDateFormat("MMMM yyyy", Locale.US) }
    val shortMonthFormat = remember { SimpleDateFormat("MMM yyyy", Locale.US) }
    val annualFormat = remember { SimpleDateFormat("yyyy", Locale.US) }
    val customRangeDateFormat = remember { SimpleDateFormat("d MMM yyyy", Locale.US) }

    var customStartDateMillis by remember {
        val cal = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        mutableLongStateOf(cal.timeInMillis)
    }
    var customEndDateMillis by remember {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }
        mutableLongStateOf(cal.timeInMillis)
    }

    var showCustomDateDialog by remember { mutableStateOf(false) }
    var evaluationChartMode by remember { mutableStateOf("Expense Types") } // "Expense Types", "Income Types", "Income vs Expenses", "Framework Allocation"
    var selectedSliceCategory by remember { mutableStateOf<String?>(null) }
    var useManualAmountOverride by remember { mutableStateOf(false) }
    var manualIncomeInput by remember {
        mutableStateOf(
            if (allocationPlan.totalIncome > 0) String.format(Locale.US, "%.0f", allocationPlan.totalIncome) else ""
        )
    }

    LaunchedEffect(selectedCategoryForDetail, selectedBudgetForHistory) {
        viewModel.setDetailedFinancialPageActive(selectedCategoryForDetail != null || selectedBudgetForHistory != null)
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.setDetailedFinancialPageActive(false)
        }
    }

    LaunchedEffect(navToken) {
        if (navToken != 0L && navToken != lastNavToken) {
            lastNavToken = navToken
            if (pagerState.currentPage != initialPage) {
                pagerState.scrollToPage(initialPage)
            }
            pageHistory.clear()
        }
    }

    LaunchedEffect(initialPage) {
        if (pagerState.currentPage != initialPage) {
            pagerState.scrollToPage(initialPage)
            pageHistory.clear()
        }
    }

    if (selectedCategoryForDetail != null) {
        CategoryAnalyticsScreen(
            categoryName = selectedCategoryForDetail!!,
            viewModel = viewModel,
            isIncome = isDetailCategoryIncome,
            initialMonthCal = selectedCalendar,
            onBack = { selectedCategoryForDetail = null },
            modifier = modifier
        )
        return
    }

    if (selectedBudgetForHistory != null) {
        BudgetHistoryScreen(
            budget = selectedBudgetForHistory!!,
            viewModel = viewModel,
            onBack = { selectedBudgetForHistory = null }
        )
        return
    }

    BackHandler(enabled = isActive) {
        if (selectedCategoryForDetail != null) {
            selectedCategoryForDetail = null
        } else if (selectedBudgetForHistory != null) {
            selectedBudgetForHistory = null
        } else if (pageHistory.isNotEmpty()) {
            val prev = pageHistory.removeAt(pageHistory.size - 1)
            coroutineScope.launch { pagerState.animateScrollToPage(prev) }
        } else {
            onBack()
        }
    }

    val switchPage: (Int) -> Unit = { page ->
        if (pagerState.currentPage != page) {
            pageHistory.add(pagerState.currentPage)
            coroutineScope.launch { pagerState.animateScrollToPage(page) }
        }
    }
    val currencySymbol = CurrencyService.getSymbol(baseCurrency)

    val periodDisplayString = remember(selectedCalendar, evaluationPeriod, customStartDateMillis, customEndDateMillis) {
        when (evaluationPeriod) {
            "This Month" -> monthlyFormat.format(selectedCalendar.time)
            "Last 3 Month" -> {
                val startCal = (selectedCalendar.clone() as Calendar).apply { add(Calendar.MONTH, -2) }
                "${shortMonthFormat.format(startCal.time)} - ${monthlyFormat.format(selectedCalendar.time)}"
            }
            "This Year" -> annualFormat.format(selectedCalendar.time)
            "Custom" -> {
                val s = customRangeDateFormat.format(Date(minOf(customStartDateMillis, customEndDateMillis)))
                val e = customRangeDateFormat.format(Date(maxOf(customStartDateMillis, customEndDateMillis)))
                "$s - $e"
            }
            else -> monthlyFormat.format(selectedCalendar.time)
        }
    }

    val evaluatedTransactions = remember(transactions, evaluationPeriod, selectedCalendar, customStartDateMillis, customEndDateMillis) {
        val targetCal = selectedCalendar
        val targetYear = targetCal.get(Calendar.YEAR)
        val targetMonth = targetCal.get(Calendar.MONTH)
        val txCal = Calendar.getInstance()

        when (evaluationPeriod) {
            "This Month" -> {
                transactions.filter { tx ->
                    txCal.timeInMillis = tx.dateMillis
                    txCal.get(Calendar.YEAR) == targetYear && txCal.get(Calendar.MONTH) == targetMonth
                }
            }
            "Last 3 Month" -> {
                val startCal = (targetCal.clone() as Calendar).apply {
                    add(Calendar.MONTH, -2) // Selected month + 2 previous months = 3 months
                    set(Calendar.DAY_OF_MONTH, 1)
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                val endCal = (targetCal.clone() as Calendar).apply {
                    set(Calendar.DAY_OF_MONTH, targetCal.getActualMaximum(Calendar.DAY_OF_MONTH))
                    set(Calendar.HOUR_OF_DAY, 23)
                    set(Calendar.MINUTE, 59)
                    set(Calendar.SECOND, 59)
                    set(Calendar.MILLISECOND, 999)
                }
                transactions.filter { it.dateMillis in startCal.timeInMillis..endCal.timeInMillis }
            }
            "This Year" -> {
                transactions.filter { tx ->
                    txCal.timeInMillis = tx.dateMillis
                    txCal.get(Calendar.YEAR) == targetYear
                }
            }
            "Custom" -> {
                val startMillis = minOf(customStartDateMillis, customEndDateMillis)
                val endMillis = maxOf(customStartDateMillis, customEndDateMillis)
                val startCal = Calendar.getInstance().apply {
                    timeInMillis = startMillis
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                val endCal = Calendar.getInstance().apply {
                    timeInMillis = endMillis
                    set(Calendar.HOUR_OF_DAY, 23)
                    set(Calendar.MINUTE, 59)
                    set(Calendar.SECOND, 59)
                    set(Calendar.MILLISECOND, 999)
                }
                transactions.filter { it.dateMillis in startCal.timeInMillis..endCal.timeInMillis }
            }
            else -> {
                transactions.filter { tx ->
                    txCal.timeInMillis = tx.dateMillis
                    txCal.get(Calendar.YEAR) == targetYear && txCal.get(Calendar.MONTH) == targetMonth
                }
            }
        }
    }

    val accumulatedIncome = remember(evaluatedTransactions, baseCurrency) {
        evaluatedTransactions.filter { it.type.equals("INCOME", ignoreCase = true) }
            .sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
    }

    val accumulatedExpenses = remember(evaluatedTransactions, baseCurrency) {
        evaluatedTransactions.filter {
            it.type.equals("EXPENSE", ignoreCase = true) ||
                    (!it.type.equals("INCOME", ignoreCase = true) && !it.type.equals("TRANSFER", ignoreCase = true))
        }.sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
    }

    val netAccumulatedBalance = accumulatedIncome - accumulatedExpenses
    val retentionRate = if (accumulatedIncome > 0) ((netAccumulatedBalance / accumulatedIncome) * 100).coerceIn(-100.0, 100.0) else 0.0

    val effectiveEvaluationIncome = remember(useManualAmountOverride, manualIncomeInput, accumulatedIncome, allocationPlan.totalIncome) {
        if (useManualAmountOverride) {
            manualIncomeInput.toDoubleOrNull() ?: allocationPlan.totalIncome
        } else {
            if (accumulatedIncome > 0) accumulatedIncome else allocationPlan.totalIncome
        }
    }

    // Only auto-sync accumulated tracked income when NOT in manual override mode (never overwrite manual user input!)
    LaunchedEffect(accumulatedIncome, useManualAmountOverride) {
        if (!useManualAmountOverride && accumulatedIncome > 0 && allocationPlan.totalIncome != accumulatedIncome) {
            viewModel.setIncomeEvaluatorAmount(accumulatedIncome, isUserManual = false)
        }
    }

    // Pie chart slices evaluated strictly from entries made
    val evaluationSlices = remember(
        evaluatedTransactions,
        evaluationChartMode,
        accumulatedIncome,
        accumulatedExpenses,
        effectiveEvaluationIncome,
        allocationPlan,
        baseCurrency
    ) {
        when (evaluationChartMode) {
            "Income vs Expenses" -> {
                val totalVolume = accumulatedIncome + accumulatedExpenses
                val effTotal = if (totalVolume > 0) totalVolume else 1.0
                val slices = mutableListOf<CategorySlice>()

                if (accumulatedIncome > 0) {
                    slices.add(
                        CategorySlice(
                            category = "Income",
                            amount = accumulatedIncome,
                            percentage = ((accumulatedIncome / effTotal) * 100).toFloat(),
                            color = Color(0xFF10B981)
                        )
                    )
                }
                if (accumulatedExpenses > 0) {
                    slices.add(
                        CategorySlice(
                            category = "Expenses",
                            amount = accumulatedExpenses,
                            percentage = ((accumulatedExpenses / effTotal) * 100).toFloat(),
                            color = Color(0xFFEF5350)
                        )
                    )
                }
                slices
            }

            "Expense Types" -> {
                val expenseTxs = evaluatedTransactions.filter {
                    it.type.equals("EXPENSE", ignoreCase = true) ||
                            (!it.type.equals("INCOME", ignoreCase = true) && !it.type.equals("TRANSFER", ignoreCase = true))
                }
                val effTotal = if (accumulatedExpenses > 0) accumulatedExpenses else 1.0
                expenseTxs.groupBy { it.category.ifBlank { "Other" } }
                    .mapValues { entry ->
                        entry.value.sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
                    }
                    .toList()
                    .sortedByDescending { it.second }
                    .mapIndexed { idx, (cat, amt) ->
                        CategorySlice(
                            category = cat,
                            amount = amt,
                            percentage = ((amt / effTotal) * 100).toFloat(),
                            color = ChartColorPalettes.getRankedExpenseColor(idx)
                        )
                    }
            }

            "Income Types" -> {
                val incomeTxs = evaluatedTransactions.filter { it.type.equals("INCOME", ignoreCase = true) }
                val effTotal = if (accumulatedIncome > 0) accumulatedIncome else 1.0
                incomeTxs.groupBy { it.category.ifBlank { "Other Revenue" } }
                    .mapValues { entry ->
                        entry.value.sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
                    }
                    .toList()
                    .sortedByDescending { it.second }
                    .map { (cat, amt) ->
                        CategorySlice(
                            category = cat,
                            amount = amt,
                            percentage = ((amt / effTotal) * 100).toFloat(),
                            color = ChartColorPalettes.getColorForCategory(cat, isIncome = true)
                        )
                    }
            }

            else -> { // "Framework Allocation"
                val framework = allocationPlan.selectedFramework
                framework.segments.mapIndexed { idx, seg ->
                    val segAmt = (seg.percentage / 100.0) * effectiveEvaluationIncome
                    val segColor = when (idx % 4) {
                        0 -> Color(0xFF0284C7)
                        1 -> Color(0xFFE11D48)
                        2 -> Color(0xFF10B981)
                        else -> Color(0xFFF59E0B)
                    }
                    CategorySlice(
                        category = seg.name,
                        amount = segAmt,
                        percentage = seg.percentage.toFloat(),
                        color = segColor
                    )
                }
            }
        }
    }

    val expenseCategorySlices = remember(evaluatedTransactions, accumulatedExpenses, baseCurrency) {
        val expenseTxs = evaluatedTransactions.filter {
            it.type.equals("EXPENSE", ignoreCase = true) ||
                    (!it.type.equals("INCOME", ignoreCase = true) && !it.type.equals("TRANSFER", ignoreCase = true))
        }
        val effTotal = if (accumulatedExpenses > 0) accumulatedExpenses else 1.0
        expenseTxs.groupBy { it.category.ifBlank { "Other" } }
            .mapValues { entry ->
                entry.value.sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
            }
            .toList()
            .sortedByDescending { it.second }
            .mapIndexed { idx, (cat, amt) ->
                CategorySlice(
                    category = cat,
                    amount = amt,
                    percentage = ((amt / effTotal) * 100).toFloat(),
                    color = ChartColorPalettes.getRankedExpenseColor(idx)
                )
            }
    }

    val incomeCategorySlices = remember(evaluatedTransactions, accumulatedIncome, baseCurrency) {
        val incomeTxs = evaluatedTransactions.filter { it.type.equals("INCOME", ignoreCase = true) }
        val effTotal = if (accumulatedIncome > 0) accumulatedIncome else 1.0
        incomeTxs.groupBy { it.category.ifBlank { "Other Revenue" } }
            .mapValues { entry ->
                entry.value.sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
            }
            .toList()
            .sortedByDescending { it.second }
            .map { (cat, amt) ->
                CategorySlice(
                    category = cat,
                    amount = amt,
                    percentage = ((amt / effTotal) * 100).toFloat(),
                    color = ChartColorPalettes.getColorForCategory(cat, isIncome = true)
                )
            }
    }

    val darkNavyBlue = Color(0xFF0F172A)
    val animationsEnabled = LocalAnimationsEnabled.current

    // Pre-aggregate spent-by-budget once instead of O(B*T) per row on every scroll
    val budgetSpentMap = remember(budgets, transactions, baseCurrency) {
        val monthFmt = SimpleDateFormat("yyyy-MM", Locale.US)
        val currentMonthKey = monthFmt.format(Date())
        val expensesByMonth = transactions
            .filter { BudgetEvaluator.isExpenseTransaction(it) }
            .map { tx ->
                Triple(
                    tx,
                    monthFmt.format(Date(tx.dateMillis)),
                    CurrencyService.convert(tx.amount, tx.currency, baseCurrency)
                )
            }
            .groupBy { it.second }

        budgets.associate { b ->
            val targetMonth = b.monthYearKey.ifBlank { currentMonthKey }
            val monthEntries = expensesByMonth[targetMonth].orEmpty()
            val spent = monthEntries.sumOf { (tx, _, converted) ->
                if (BudgetEvaluator.matches(tx, b)) converted else 0.0
            }
            b.id to spent
        }
    }

    val tab0Bg by animateColorAsState(
        targetValue = if (pagerState.currentPage == 0) ForestGreenPrimary.copy(alpha = 0.28f) else Color.Transparent,
        animationSpec = if (animationsEnabled) tween(220) else snap(),
        label = "tab0Bg"
    )
    val tab1Bg by animateColorAsState(
        targetValue = if (pagerState.currentPage == 1) Color(0xFF8B5CF6).copy(alpha = 0.3f) else Color.Transparent,
        animationSpec = if (animationsEnabled) tween(220) else snap(),
        label = "tab1Bg"
    )
    val tab2Bg by animateColorAsState(
        targetValue = if (pagerState.currentPage == 2) Color(0xFF0284C7).copy(alpha = 0.3f) else Color.Transparent,
        animationSpec = if (animationsEnabled) tween(220) else snap(),
        label = "tab2Bg"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(darkNavyBlue)
    ) {
        // Top tabs: Income Evaluator, Visual Evaluator (default), Budget Limits
        // Compact Segmented Pill Tabs to eliminate excessive space below the GFinance header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF1E293B))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Tab 0: Income Evaluator
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { switchPage(0) }
                    .testTag("tab_income_evaluator"),
                color = tab0Bg,
                border = if (pagerState.currentPage == 0) BorderStroke(1.dp, ForestGreenPrimary) else null,
                shape = RoundedCornerShape(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 7.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.AccountBalanceWallet,
                        contentDescription = null,
                        tint = if (pagerState.currentPage == 0) MintAccent else Color(0xFF94A3B8),
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Income",
                        color = if (pagerState.currentPage == 0) Color.White else Color(0xFF94A3B8),
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        softWrap = false
                    )
                }
            }

            // Tab 1: Visual Evaluator
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { switchPage(1) }
                    .testTag("tab_visual_evaluator"),
                color = tab1Bg,
                border = if (pagerState.currentPage == 1) BorderStroke(1.2.dp, Color(0xFFA78BFA)) else null,
                shape = RoundedCornerShape(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 7.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.Insights,
                        contentDescription = null,
                        tint = if (pagerState.currentPage == 1) Color(0xFFDDD6FE) else Color(0xFF94A3B8),
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Evaluator",
                        color = if (pagerState.currentPage == 1) Color.White else Color(0xFF94A3B8),
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        softWrap = false
                    )
                }
            }

            // Tab 2: Budget Limits
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { switchPage(2) }
                    .testTag("tab_budget_limits"),
                color = tab2Bg,
                border = if (pagerState.currentPage == 2) BorderStroke(1.dp, Color(0xFF38BDF8)) else null,
                shape = RoundedCornerShape(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 7.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.NotificationsActive,
                        contentDescription = null,
                        tint = if (pagerState.currentPage == 2) Color(0xFFBAE6FD) else Color(0xFF94A3B8),
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Limits",
                        color = if (pagerState.currentPage == 2) Color.White else Color(0xFF94A3B8),
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        softWrap = false
                    )
                }
            }
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            when (page) {
                0 -> {
                    // ================= PAGE 0: INCOME EVALUATOR =================
                    IncomeEvaluatorTabContent(
                        viewModel = viewModel,
                        allocationPlan = allocationPlan,
                        frameworks = frameworks,
                        allocationGroupsWithSubdivisions = allocationGroupsWithSubdivisions,
                        allocationGroups = allocationGroups,
                        accumulatedIncome = accumulatedIncome,
                        currencySymbol = currencySymbol,
                        useManualAmountOverride = useManualAmountOverride,
                        onToggleManualOverride = {
                            useManualAmountOverride = !useManualAmountOverride
                            if (!useManualAmountOverride) {
                                if (accumulatedIncome > 0) {
                                    viewModel.setIncomeEvaluatorAmount(accumulatedIncome, isUserManual = false)
                                } else {
                                    viewModel.resetIncomeEvaluatorToAccumulated()
                                }
                            } else {
                                manualIncomeInput.toDoubleOrNull()?.takeIf { it > 0 }?.let { amt ->
                                    viewModel.setIncomeEvaluatorAmount(amt, isUserManual = true)
                                }
                            }
                        },
                        manualIncomeInput = manualIncomeInput,
                        onManualIncomeInputChange = {
                            manualIncomeInput = it
                            useManualAmountOverride = true
                        },
                        onShowFrameworkInfo = { showFrameworkInfoTooltip = true },
                        onEditFramework = { fw ->
                            frameworkToEdit = fw
                            showFrameworkEditorDialog = true
                        },
                        onDeleteFramework = { fw -> frameworkToDelete = fw },
                        onResetFrameworks = { showResetConfirmDialog = true },
                        appMode = appMode
                    )
                }
                1 -> {
                    // ================= PAGE 1: VISUAL EVALUATOR (DEFAULT) =================
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("visual_evaluator_scroll"),
                        contentPadding = PaddingValues(start = 14.dp, top = 6.dp, end = 14.dp, bottom = 88.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (appMode != AppMode.PRO) {
                            item {
                                Text(
                                    text = "Visual Financial Evaluator",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Visual evaluations calculated dynamically from your income & expense entries over the selected timeframe. Everything in the chart reflects your real calculations.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFCBD5E1)
                                )
                            }
                        }

                // Evaluation Timeframe: Dynamic Month Navigator with Period Dropdown (3 Months, Yearly, Custom)
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("evaluation_period_card"),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B))
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = if (appMode != AppMode.PRO) Arrangement.SpaceBetween else Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Dynamic Month Navigator with Dropdown
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    modifier = Modifier.weight(1f, fill = false)
                                ) {
                                    IconButton(
                                        onClick = {
                                            val c = selectedCalendar.clone() as Calendar
                                            when (evaluationPeriod) {
                                                "This Year" -> c.add(Calendar.YEAR, -1)
                                                "Last 3 Month" -> c.add(Calendar.MONTH, -3)
                                                else -> c.add(Calendar.MONTH, -1)
                                            }
                                            selectedCalendar = c
                                            selectedSliceCategory = null
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.ChevronLeft,
                                            contentDescription = "Previous Period",
                                            tint = Color.White,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }

                                    Box(modifier = Modifier.weight(1f, fill = false)) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = Color(0xFF0F172A),
                                            border = BorderStroke(1.dp, ForestGreenPrimary.copy(alpha = 0.5f)),
                                            modifier = Modifier
                                                .clickable { periodDropdownExpanded = true }
                                                .testTag("evaluation_month_dropdown_button")
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.CalendarToday,
                                                    contentDescription = null,
                                                    tint = ForestGreenPrimary,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                                Spacer(modifier = Modifier.width(5.dp))
                                                Text(
                                                    text = periodDisplayString,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 12.5.sp,
                                                    color = Color.White,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false)
                                                )
                                                Spacer(modifier = Modifier.width(3.dp))
                                                Icon(
                                                    Icons.Default.ArrowDropDown,
                                                    contentDescription = "Period Options Dropdown",
                                                    tint = MintAccent,
                                                    modifier = Modifier.size(17.dp)
                                                )
                                            }
                                        }

                                        DropdownMenu(
                                            expanded = periodDropdownExpanded,
                                            onDismissRequest = { periodDropdownExpanded = false }
                                        ) {
                                            listOf(
                                                "This Month" to "This Month (${monthlyFormat.format(selectedCalendar.time)})",
                                                "Last 3 Month" to "Last 3 Months",
                                                "This Year" to "This Year (${annualFormat.format(selectedCalendar.time)})",
                                                "Custom" to "Custom Date Range..."
                                            ).forEach { (key, label) ->
                                                val isSelected = evaluationPeriod == key
                                                DropdownMenuItem(
                                                    text = {
                                                        Text(
                                                            text = label,
                                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                                        )
                                                    },
                                                    leadingIcon = {
                                                        if (isSelected) {
                                                            Icon(
                                                                Icons.Default.Check,
                                                                contentDescription = null,
                                                                tint = MaterialTheme.colorScheme.primary,
                                                                modifier = Modifier.size(16.dp)
                                                            )
                                                        } else {
                                                            Spacer(modifier = Modifier.size(16.dp))
                                                        }
                                                    },
                                                    onClick = {
                                                        evaluationPeriod = key
                                                        periodDropdownExpanded = false
                                                        selectedSliceCategory = null
                                                        if (key == "Custom") {
                                                            showCustomDateDialog = true
                                                        }
                                                    },
                                                    modifier = Modifier.testTag("evaluator_period_${key.lowercase().replace(" ", "_")}")
                                                )
                                            }
                                        }
                                    }

                                    IconButton(
                                        onClick = {
                                            val c = selectedCalendar.clone() as Calendar
                                            when (evaluationPeriod) {
                                                "This Year" -> c.add(Calendar.YEAR, 1)
                                                "Last 3 Month" -> c.add(Calendar.MONTH, 3)
                                                else -> c.add(Calendar.MONTH, 1)
                                            }
                                            selectedCalendar = c
                                            selectedSliceCategory = null
                                        },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.ChevronRight,
                                            contentDescription = "Next Period",
                                            tint = Color.White,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }

                                if (appMode != AppMode.PRO) {
                                    Surface(
                                        color = ForestGreenPrimary.copy(alpha = 0.2f),
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = "${evaluatedTransactions.size} Entries",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MintAccent,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }

                            // Custom date range interactive selector (When Custom is selected)
                            if (evaluationPeriod == "Custom") {
                                Spacer(modifier = Modifier.height(10.dp))
                                val dateFormat = remember { SimpleDateFormat("d MMM yyyy", Locale.US) }
                                val startStr = dateFormat.format(Date(customStartDateMillis))
                                val endStr = dateFormat.format(Date(customEndDateMillis))

                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color(0xFF0F172A),
                                    border = BorderStroke(1.dp, ForestGreenPrimary.copy(alpha = 0.5f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("custom_date_range_bar")
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "CUSTOM EVALUATION RANGE",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MintAccent,
                                                letterSpacing = 0.5.sp
                                            )
                                            TextButton(
                                                onClick = { showCustomDateDialog = true },
                                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                                modifier = Modifier.height(28.dp).testTag("change_custom_dates_button")
                                            ) {
                                                Icon(Icons.Default.EditCalendar, contentDescription = null, tint = MintAccent, modifier = Modifier.size(14.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("Pick Range", color = MintAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }

                                        Spacer(modifier = Modifier.height(6.dp))

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            // First date picker trigger
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = Color(0xFF1E293B),
                                                border = BorderStroke(1.dp, Color(0xFF334155)),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clickable {
                                                        val c = Calendar.getInstance().apply { timeInMillis = customStartDateMillis }
                                                        android.app.DatePickerDialog(
                                                            context,
                                                            { _, y, m, d ->
                                                                val newC = Calendar.getInstance().apply {
                                                                    set(Calendar.YEAR, y)
                                                                    set(Calendar.MONTH, m)
                                                                    set(Calendar.DAY_OF_MONTH, d)
                                                                    set(Calendar.HOUR_OF_DAY, 0)
                                                                    set(Calendar.MINUTE, 0)
                                                                    set(Calendar.SECOND, 0)
                                                                    set(Calendar.MILLISECOND, 0)
                                                                }
                                                                customStartDateMillis = newC.timeInMillis
                                                            },
                                                            c.get(Calendar.YEAR),
                                                            c.get(Calendar.MONTH),
                                                            c.get(Calendar.DAY_OF_MONTH)
                                                        ).show()
                                                    }
                                                    .testTag("pick_first_date_button")
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Icon(Icons.Default.CalendarToday, contentDescription = null, tint = ForestGreenPrimary, modifier = Modifier.size(14.dp))
                                                    Column {
                                                        Text("FIRST DATE", fontSize = 8.5.sp, color = Color(0xFF94A3B8), fontWeight = FontWeight.Bold)
                                                        Text(startStr, fontSize = 11.5.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
                                                    }
                                                }
                                            }

                                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = Color(0xFF64748B), modifier = Modifier.size(16.dp))

                                            // End date picker trigger
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = Color(0xFF1E293B),
                                                border = BorderStroke(1.dp, Color(0xFF334155)),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clickable {
                                                        val c = Calendar.getInstance().apply { timeInMillis = customEndDateMillis }
                                                        android.app.DatePickerDialog(
                                                            context,
                                                            { _, y, m, d ->
                                                                val newC = Calendar.getInstance().apply {
                                                                    set(Calendar.YEAR, y)
                                                                    set(Calendar.MONTH, m)
                                                                    set(Calendar.DAY_OF_MONTH, d)
                                                                    set(Calendar.HOUR_OF_DAY, 23)
                                                                    set(Calendar.MINUTE, 59)
                                                                    set(Calendar.SECOND, 59)
                                                                    set(Calendar.MILLISECOND, 999)
                                                                }
                                                                customEndDateMillis = newC.timeInMillis
                                                            },
                                                            c.get(Calendar.YEAR),
                                                            c.get(Calendar.MONTH),
                                                            c.get(Calendar.DAY_OF_MONTH)
                                                        ).show()
                                                    }
                                                    .testTag("pick_end_date_button")
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Icon(Icons.Default.Event, contentDescription = null, tint = ForestGreenPrimary, modifier = Modifier.size(14.dp))
                                                    Column {
                                                        Text("END DATE", fontSize = 8.5.sp, color = Color(0xFF94A3B8), fontWeight = FontWeight.Bold)
                                                        Text(endStr, fontSize = 11.5.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Financial Metrics Summary Strip (Calculated directly from entries)
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("evaluation_metrics_card"),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = if (appMode != AppMode.PRO) 12.dp else 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(horizontalAlignment = Alignment.Start) {
                                if (appMode != AppMode.PRO) {
                                    Text("Evaluated Income", style = MaterialTheme.typography.labelSmall, color = Color(0xFF94A3B8), fontSize = 10.5.sp)
                                    Spacer(modifier = Modifier.height(2.dp))
                                }
                                Text(
                                    text = "$currencySymbol${String.format(Locale.US, "%,.0f", accumulatedIncome)}",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp,
                                    color = Color(0xFF10B981)
                                )
                            }

                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                if (appMode != AppMode.PRO) {
                                    Text("Net Retained", style = MaterialTheme.typography.labelSmall, color = Color(0xFF94A3B8), fontSize = 10.5.sp)
                                    Spacer(modifier = Modifier.height(2.dp))
                                }
                                Text(
                                    text = (if (netAccumulatedBalance >= 0) "+" else "") + "$currencySymbol${String.format(Locale.US, "%,.0f", netAccumulatedBalance)}",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp,
                                    color = if (netAccumulatedBalance >= 0) MintAccent else Color(0xFFEF5350)
                                )
                            }

                            Column(horizontalAlignment = Alignment.End) {
                                if (appMode != AppMode.PRO) {
                                    Text("Evaluated Expenses", style = MaterialTheme.typography.labelSmall, color = Color(0xFF94A3B8), fontSize = 10.5.sp)
                                    Spacer(modifier = Modifier.height(2.dp))
                                }
                                Text(
                                    text = "$currencySymbol${String.format(Locale.US, "%,.0f", accumulatedExpenses)}",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp,
                                    color = Color(0xFFEF5350)
                                )
                            }
                        }
                    }
                }

                // Interactive Visual Evaluation Pie Chart Card
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("evaluation_pie_chart_card"),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B))
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            if (appMode != AppMode.PRO) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text(
                                            text = "Visual Pie Chart Evaluation",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "Evaluated strictly from filled records ($evaluationPeriod)",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color(0xFF94A3B8),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Surface(
                                        color = Color(0xFF0F172A),
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = "${String.format(Locale.US, "%.0f", retentionRate)}% Retained",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (retentionRate >= 0) MintAccent else Color(0xFFEF5350),
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(12.dp))
                            }

                            // Evaluation Chart Mode Selector (compact labels so all 4 fit cleanly on 360dp)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF0F172A))
                                    .padding(3.dp),
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                listOf(
                                    "Income vs Expenses" to "Inc vs Exp",
                                    "Expense Types" to "Expenses",
                                    "Income Types" to "Income",
                                    "Framework Allocation" to "Framework"
                                ).forEach { (modeKey, modeLabel) ->
                                    val isSelected = evaluationChartMode == modeKey
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable {
                                                evaluationChartMode = modeKey
                                                selectedSliceCategory = null
                                            },
                                        color = if (isSelected) MintAccent.copy(alpha = 0.2f) else Color.Transparent,
                                        border = if (isSelected) BorderStroke(1.dp, MintAccent) else null,
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = modeLabel,
                                            fontSize = 10.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isSelected) Color.White else Color(0xFF94A3B8),
                                            textAlign = TextAlign.Center,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(vertical = 6.dp, horizontal = 2.dp)
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            // Pie Chart Canvas & Interactive Inspector
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(280.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (evaluationSlices.isEmpty()) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            Icons.Default.PieChartOutline,
                                            contentDescription = null,
                                            tint = Color.Gray,
                                            modifier = Modifier.size(44.dp)
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = "No entry calculations available for $evaluationPeriod",
                                            color = Color.LightGray,
                                            fontSize = 12.sp
                                        )
                                    }
                                } else {
                                    InteractiveLeaderPieChart(
                                        slices = evaluationSlices,
                                        selectedCategory = selectedSliceCategory,
                                        onSelectSlice = { cat ->
                                            selectedSliceCategory = if (selectedSliceCategory == cat) null else cat
                                        },
                                        modifier = Modifier.fillMaxSize()
                                    )

                                    // Touch Details Floating Popup for Exploded Slice
                                    val activeSlice = evaluationSlices.find { it.category == selectedSliceCategory }
                                    if (activeSlice != null) {
                                        Surface(
                                            color = Color(0xFF0F172A).copy(alpha = 0.95f),
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(1.5.dp, activeSlice.color),
                                            modifier = Modifier
                                                .align(Alignment.TopStart)
                                                .padding(6.dp)
                                                .clickable {
                                                    if (evaluationChartMode == "Framework Allocation") {
                                                        switchPage(0)
                                                    } else if (activeSlice.category == "Income") {
                                                        evaluationChartMode = "Income Types"
                                                    } else if (activeSlice.category == "Expenses") {
                                                        evaluationChartMode = "Expense Types"
                                                    } else {
                                                        selectedCategoryForDetail = activeSlice.category
                                                        isDetailCategoryIncome = evaluationChartMode == "Income Types"
                                                    }
                                                }
                                        ) {
                                            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Box(modifier = Modifier.size(8.dp).background(activeSlice.color, CircleShape))
                                                    Text(
                                                        text = activeSlice.category,
                                                        color = Color.White,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 12.sp
                                                    )
                                                }
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Text(
                                                    text = CurrencyService.formatDisplayAmount(activeSlice.amount, baseCurrency, withSuffixSlashEquals = true),
                                                    color = MintAccent,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.sp
                                                )
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Text(
                                                        text = "${String.format(Locale.US, "%.1f", activeSlice.percentage)}% • Tap for details",
                                                        color = Color(0xFFCBD5E1),
                                                        fontSize = 10.5.sp
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Icon(
                                                        Icons.AutoMirrored.Filled.ArrowForward,
                                                        contentDescription = null,
                                                        tint = activeSlice.color,
                                                        modifier = Modifier.size(12.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Category Breakdown Slices List (Directly Selectable Category Groups)
                            if (evaluationSlices.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(12.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    evaluationSlices.forEach { slice ->
                                        val isSelected = slice.category == selectedSliceCategory
                                        Surface(
                                            color = if (isSelected) Color(0xFF334155) else Color(0xFF0F172A),
                                            shape = RoundedCornerShape(10.dp),
                                            border = if (isSelected) BorderStroke(1.5.dp, slice.color) else BorderStroke(0.5.dp, Color(0xFF1E293B)),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable {
                                                    selectedSliceCategory = slice.category
                                                    if (evaluationChartMode == "Framework Allocation") {
                                                        switchPage(0)
                                                    } else if (slice.category == "Income") {
                                                        evaluationChartMode = "Income Types"
                                                    } else if (slice.category == "Expenses") {
                                                        evaluationChartMode = "Expense Types"
                                                    } else {
                                                        selectedCategoryForDetail = slice.category
                                                        isDetailCategoryIncome = evaluationChartMode == "Income Types"
                                                    }
                                                }
                                                .testTag("evaluation_category_${slice.category.lowercase().replace(" ", "_")}")
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                                    Surface(
                                                        color = slice.color,
                                                        shape = RoundedCornerShape(6.dp),
                                                        modifier = Modifier.defaultMinSize(minWidth = 38.dp)
                                                    ) {
                                                        Text(
                                                            text = "${slice.percentage.roundToInt()}%",
                                                            color = slice.color.contrastingInk(),
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            textAlign = TextAlign.Center,
                                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                    Spacer(modifier = Modifier.width(12.dp))
                                                    Text(
                                                        text = slice.category,
                                                        color = Color.White,
                                                        fontSize = 13.5.sp,
                                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Text(
                                                        text = CurrencyService.formatDisplayAmount(slice.amount, baseCurrency, withSuffixSlashEquals = true),
                                                        color = Color.White,
                                                        fontSize = 13.5.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    Icon(
                                                        Icons.Default.ChevronRight,
                                                        contentDescription = "Inspect ${slice.category}",
                                                        tint = slice.color,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // If in "Income vs Expenses" summary mode, also show the Expense and Income Category Lists below
                            if (evaluationChartMode == "Income vs Expenses") {
                                if (expenseCategorySlices.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(14.dp))
                                    Text(
                                        text = "Expense Categories",
                                        color = Color(0xFF94A3B8),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        expenseCategorySlices.forEach { slice ->
                                            Surface(
                                                color = Color(0xFF0F172A),
                                                shape = RoundedCornerShape(10.dp),
                                                border = BorderStroke(0.5.dp, Color(0xFF1E293B)),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .clickable {
                                                        selectedCategoryForDetail = slice.category
                                                        isDetailCategoryIncome = false
                                                    }
                                                    .testTag("evaluation_expense_category_${slice.category.lowercase().replace(" ", "_")}")
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 14.dp, vertical = 11.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                                        Surface(
                                                            color = slice.color,
                                                            shape = RoundedCornerShape(6.dp),
                                                            modifier = Modifier.defaultMinSize(minWidth = 38.dp)
                                                        ) {
                                                            Text(
                                                                text = "${slice.percentage.roundToInt()}%",
                                                                color = slice.color.contrastingInk(),
                                                                fontSize = 11.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                textAlign = TextAlign.Center,
                                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                                            )
                                                        }
                                                        Spacer(modifier = Modifier.width(12.dp))
                                                        Text(
                                                            text = slice.category,
                                                            color = Color.White,
                                                            fontSize = 13.5.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Text(
                                                            text = CurrencyService.formatDisplayAmount(slice.amount, baseCurrency, withSuffixSlashEquals = true),
                                                            color = Color.White,
                                                            fontSize = 13.5.sp,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                        Spacer(modifier = Modifier.width(8.dp))
                                                        Icon(
                                                            Icons.Default.ChevronRight,
                                                            contentDescription = "Inspect ${slice.category}",
                                                            tint = slice.color,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                if (incomeCategorySlices.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(14.dp))
                                    Text(
                                        text = "Income Categories",
                                        color = Color(0xFF94A3B8),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        incomeCategorySlices.forEach { slice ->
                                            Surface(
                                                color = Color(0xFF0F172A),
                                                shape = RoundedCornerShape(10.dp),
                                                border = BorderStroke(0.5.dp, Color(0xFF1E293B)),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .clickable {
                                                        selectedCategoryForDetail = slice.category
                                                        isDetailCategoryIncome = true
                                                    }
                                                    .testTag("evaluation_income_category_${slice.category.lowercase().replace(" ", "_")}")
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 14.dp, vertical = 11.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                                        Surface(
                                                            color = slice.color,
                                                            shape = RoundedCornerShape(6.dp),
                                                            modifier = Modifier.defaultMinSize(minWidth = 38.dp)
                                                        ) {
                                                            Text(
                                                                text = "${slice.percentage.roundToInt()}%",
                                                                color = slice.color.contrastingInk(),
                                                                fontSize = 11.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                textAlign = TextAlign.Center,
                                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                                            )
                                                        }
                                                        Spacer(modifier = Modifier.width(12.dp))
                                                        Text(
                                                            text = slice.category,
                                                            color = Color.White,
                                                            fontSize = 13.5.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Text(
                                                            text = CurrencyService.formatDisplayAmount(slice.amount, baseCurrency, withSuffixSlashEquals = true),
                                                            color = Color.White,
                                                            fontSize = 13.5.sp,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                        Spacer(modifier = Modifier.width(8.dp))
                                                        Icon(
                                                            Icons.Default.ChevronRight,
                                                            contentDescription = "Inspect ${slice.category}",
                                                            tint = slice.color,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // #GRACED footer for Visual Evaluator
                item {
                    GracedFooter(isDarkBackground = true)
                }
            }
        }
        2 -> {
            // ================= PAGE 2: BUDGET LIMITS =================
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("budget_limits_scroll"),
                contentPadding = PaddingValues(start = 14.dp, top = 6.dp, end = 14.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Monthly Budget Limits",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Track category limits and proactive threshold alerts",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFCBD5E1)
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Button(
                            onClick = { showAddBudgetDialog = true },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ForestGreenPrimary,
                                contentColor = PureWhite
                            ),
                            modifier = Modifier.testTag("add_budget_button")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Set Budget")
                        }
                    }
                }

                // Overall Budget Health Hero Card
                item {
                    val overallHealth = remember(budgets, transactions, baseCurrency) {
                        BudgetEvaluator.calculateOverallBudgetHealth(budgets, transactions, baseCurrency)
                    }

                    OverallBudgetHealthCard(
                        health = overallHealth,
                        baseCurrency = baseCurrency
                    )
                }

                if (budgets.isEmpty()) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF162232)),
                            border = BorderStroke(1.dp, Color(0xFF233549))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AccountBalanceWallet,
                                    contentDescription = null,
                                    tint = MintAccent,
                                    modifier = Modifier.size(40.dp)
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "No Monthly Budget Limits Yet",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = PureWhite
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Tap 'Set Budget' above to add spending caps and proactive alerts for your expense categories.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SlateGrey400,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }

                items(budgets, key = { it.id }) { budget ->
                    val spent = budgetSpentMap[budget.id] ?: 0.0
                    val pct = if (budget.monthlyLimit > 0) ((spent / budget.monthlyLimit) * 100).toInt() else 0
                    val isExceeded = pct >= 100
                    val isWarning = pct >= budget.alertThresholdPercent
                    val remaining = budget.monthlyLimit - spent
                    val animatedRowProgress by animateFloatAsState(
                        targetValue = (pct / 100f).coerceIn(0f, 1f),
                        animationSpec = if (animationsEnabled) tween(450) else snap(),
                        label = "budgetRowProgress_${budget.id}"
                    )

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedBudgetForHistory = budget }
                            .testTag("budget_card_${budget.category.replace(" ", "_")}"),
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF162232)),
                        border = BorderStroke(
                            1.dp,
                            if (isExceeded) ExpenseRed.copy(alpha = 0.6f)
                            else if (isWarning) WarningAmber.copy(alpha = 0.6f)
                            else Color(0xFF233549)
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            // Header Row: Category name, subcategory badge, and status pill
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Icon(
                                        imageVector = if (isExceeded) Icons.Default.Error else if (isWarning) Icons.Default.Warning else Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = if (isExceeded) ExpenseRed else if (isWarning) WarningAmber else ForestGreenLight,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = budget.category,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                    if (budget.subcategory.isNotBlank()) {
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = ForestGreenPrimary.copy(alpha = 0.25f)
                                        ) {
                                            Text(
                                                text = budget.subcategory,
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MintAccent,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp)
                                            )
                                        }
                                    }
                                }

                                Surface(
                                    color = if (isExceeded) ExpenseRed.copy(alpha = 0.2f) else if (isWarning) WarningAmber.copy(alpha = 0.2f) else Color(0xFF064E3B),
                                    shape = RoundedCornerShape(5.dp)
                                ) {
                                    Text(
                                        text = if (isExceeded) "EXCEEDED $pct%" else if (isWarning) "ALERT ($pct%)" else "$pct% OK",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isExceeded) ExpenseRed else if (isWarning) WarningAmber else MintAccent,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            // 3-Column Clean Financial Row: Allocated | Spent | Remaining
                            val isTsh = CurrencyService.isTshCurrency(baseCurrency)
                            val fmtPrefix = if (isTsh) "" else currencySymbol
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Allocated", fontSize = 10.sp, color = Color(0xFF94A3B8), fontWeight = FontWeight.Medium)
                                    Spacer(modifier = Modifier.height(1.dp))
                                    Text(
                                        text = "$fmtPrefix${CurrencyService.formatDisplayAmount(budget.monthlyLimit, baseCurrency, withSuffixSlashEquals = isTsh)}",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("Spent", fontSize = 10.sp, color = Color(0xFF94A3B8), fontWeight = FontWeight.Medium)
                                    Spacer(modifier = Modifier.height(1.dp))
                                    Text(
                                        text = "$fmtPrefix${CurrencyService.formatDisplayAmount(spent, baseCurrency, withSuffixSlashEquals = isTsh)}",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isExceeded) ExpenseRed else Color.White,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                                    Text("Remaining", fontSize = 10.sp, color = Color(0xFF94A3B8), fontWeight = FontWeight.Medium)
                                    Spacer(modifier = Modifier.height(1.dp))
                                    val remSign = if (remaining < 0) "-" else ""
                                    val remStr = "$remSign$fmtPrefix${CurrencyService.formatDisplayAmount(Math.abs(remaining), baseCurrency, withSuffixSlashEquals = isTsh)}"
                                    Text(
                                        text = remStr,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (remaining < 0) ExpenseRed else MintAccent,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            LinearProgressIndicator(
                                progress = { animatedRowProgress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(3.dp)),
                                color = if (isExceeded) ExpenseRed else if (isWarning) WarningAmber else ForestGreenLight,
                                trackColor = Color(0xFF26384C)
                            )

                            Spacer(modifier = Modifier.height(6.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.ArrowForward,
                                        contentDescription = null,
                                        tint = MintAccent,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "View Trend & History Bar Chart",
                                        fontSize = 11.sp,
                                        color = MintAccent,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }

                                IconButton(
                                    onClick = { budgetToDelete = budget },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(
                                        Icons.Default.DeleteOutline,
                                        contentDescription = "Delete",
                                        tint = Color(0xFF94A3B8),
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // #GRACED footer
                item {
                    GracedFooter(isDarkBackground = true)
                }
            }
        }
    }
}
    }

    // Add / Edit Budget Dialog
    if (showAddBudgetDialog) {
        val customCategories by viewModel.customCategories.collectAsState()
        val allExpenseCategories = remember(customCategories, context) {
            val standard = CategoryRegistry.getOrderedExpenseCategories(context)
            val custom = customCategories.filter { it.type.equals("EXPENSE", ignoreCase = true) }.map { it.name }
            (standard + custom).distinct()
        }

        var selectedCat by remember { mutableStateOf(allExpenseCategories.firstOrNull() ?: "Food & Beverages") }
        var selectedSub by remember { mutableStateOf("All Subcategories") }
        var limitStr by remember { mutableStateOf("500") }
        var thresholdInt by remember { mutableIntStateOf(80) }

        val availableSubs = remember(selectedCat, customCategories, context) {
            val customCat = customCategories.firstOrNull { it.name.equals(selectedCat, ignoreCase = true) }
            val subsFromRegistry = CategoryRegistry.getOrderedSubcategories(selectedCat, context)
            val subsFromCustom = customCat?.subcategoriesCsv?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() } ?: emptyList()
            listOf("All Subcategories") + (subsFromRegistry + subsFromCustom).filter { it != "General" }.distinct()
        }

        AlertDialog(
            onDismissRequest = { showAddBudgetDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AccountBalanceWallet, contentDescription = null, tint = ForestGreenPrimary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Set Category/Subcategory Budget", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 440.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("1. Select Expense Category:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    ScrollableTabRow(
                        selectedTabIndex = allExpenseCategories.indexOf(selectedCat).coerceAtLeast(0),
                        edgePadding = 0.dp
                    ) {
                        allExpenseCategories.forEach { c ->
                            Tab(
                                selected = selectedCat == c,
                                onClick = {
                                    selectedCat = c
                                    selectedSub = "All Subcategories"
                                },
                                text = {
                                    Text(
                                        c,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (selectedCat == c) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 160.dp)
                                    )
                                }
                            )
                        }
                    }

                    Text("2. Subcategory Scope (Optional):", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    ScrollableTabRow(
                        selectedTabIndex = availableSubs.indexOf(selectedSub).coerceAtLeast(0),
                        edgePadding = 0.dp
                    ) {
                        availableSubs.forEach { s ->
                            Tab(
                                selected = selectedSub == s,
                                onClick = { selectedSub = s },
                                text = {
                                    Text(
                                        s,
                                        fontSize = 11.sp,
                                        fontWeight = if (selectedSub == s) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 160.dp)
                                    )
                                }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = limitStr,
                        onValueChange = { raw ->
                            val filtered = raw.filter { ch -> ch.isDigit() || ch == '.' }
                            val dotIdx = filtered.indexOf('.')
                            limitStr = if (dotIdx >= 0) {
                                filtered.substring(0, dotIdx + 1) + filtered.substring(dotIdx + 1).replace(".", "")
                            } else filtered
                        },
                        label = { Text("Monthly Budget Limit ($baseCurrency)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text("Alert Warning Threshold: $thresholdInt%", style = MaterialTheme.typography.labelSmall)
                    Slider(
                        value = thresholdInt.toFloat(),
                        onValueChange = { thresholdInt = it.toInt() },
                        valueRange = 50f..95f,
                        steps = 8
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val limit = limitStr.toDoubleOrNull() ?: 0.0
                        if (limit > 0) {
                            val subVal = if (selectedSub == "All Subcategories") "" else selectedSub
                            viewModel.addOrUpdateBudget(selectedCat, limit, thresholdInt, subVal)
                            showAddBudgetDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreenPrimary,
                        contentColor = PureWhite
                    )
                ) {
                    Text("Save Budget")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddBudgetDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Framework Editor Dialog
    if (showFrameworkEditorDialog) {
        AllocationFrameworkEditorDialog(
            initialFramework = frameworkToEdit,
            onDismiss = {
                showFrameworkEditorDialog = false
                frameworkToEdit = null
            },
            onSave = { updatedFw ->
                viewModel.saveAndSelectFramework(updatedFw)
                showFrameworkEditorDialog = false
                frameworkToEdit = null
            }
        )
    }

    // Budget Limit Delete Confirmation Dialog
    if (budgetToDelete != null) {
        val target = budgetToDelete!!
        AlertDialog(
            onDismissRequest = { budgetToDelete = null },
            title = { Text("Delete Budget Limit?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = "Are you sure you want to delete the monthly budget cap for '${target.category}${if (target.subcategory.isNotBlank()) " • ${target.subcategory}" else ""}'?",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteBudget(target)
                        budgetToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ExpenseRed,
                        contentColor = PureWhite
                    )
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { budgetToDelete = null }) { Text("Cancel") }
            }
        )
    }

    // Framework Delete Confirmation Dialog
    if (frameworkToDelete != null) {
        val fw = frameworkToDelete!!
        AlertDialog(
            onDismissRequest = { frameworkToDelete = null },
            title = { Text("Delete Custom Framework?", fontWeight = FontWeight.Bold) },
            text = { Text("Are you sure you want to remove '${fw.name}' (${fw.formulaString})? This action cannot be undone.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteFramework(fw.id)
                        frameworkToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ExpenseRed,
                        contentColor = PureWhite
                    )
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { frameworkToDelete = null }) { Text("Cancel") }
            }
        )
    }

    // Reset Defaults Confirmation Dialog
    if (showResetConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showResetConfirmDialog = false },
            title = { Text("Reset to Default Frameworks?", fontWeight = FontWeight.Bold) },
            text = { Text("This will restore the standard presets: 50/30/20 Rule, 50/20/20/10 Four-Pillar Plan, 70/20/10 Wealth Builder, and 60/20/20 Balanced.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.resetFrameworksToDefault()
                        showResetConfirmDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreenPrimary,
                        contentColor = PureWhite
                    )
                ) {
                    Text("Reset Defaults")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirmDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Framework Tooltip & Educational Guide Dialog
    if (showFrameworkInfoTooltip) {
        AlertDialog(
            onDismissRequest = { showFrameworkInfoTooltip = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Allocation Strategy Guide", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Frameworks provide structured formulas to automatically partition incoming revenue into distinct financial buckets before spending begins.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    HorizontalDivider()
                    Text(
                        text = "• 50/30/20 Rule: 50% Essential Needs, 30% Lifestyle Wants, 20% Savings & Debt payoff.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "• 50/20/20/10 Four-Pillar: Adds dedicated 10% Tithe/Giving alongside 20% Savings & 20% Discretionary.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "• 70/20/10 Aggressive Growth: 70% Living Expenses, 20% Investments & Savings, 10% Giving.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Tip: You can customize any ratio (e.g. 50/25/25) or add custom pillars by tapping the + or Edit icons.",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { showFrameworkInfoTooltip = false },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreenPrimary,
                        contentColor = PureWhite
                    )
                ) {
                    Text("Got It")
                }
            }
        )
    }

    // Custom Date Range Picker Dialog
    if (showCustomDateDialog) {
        val dateFormat = remember { SimpleDateFormat("EEEE, d MMMM yyyy", Locale.US) }
        var tempStartMillis by remember { mutableLongStateOf(customStartDateMillis) }
        var tempEndMillis by remember { mutableLongStateOf(customEndDateMillis) }

        AlertDialog(
            onDismissRequest = { showCustomDateDialog = false },
            containerColor = Color(0xFF1E293B),
            titleContentColor = Color.White,
            textContentColor = Color(0xFFCBD5E1),
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.DateRange, contentDescription = null, tint = MintAccent)
                    Text("Select Evaluation Date Range", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(
                        text = "Choose the first date to start evaluating entries up to the end date.",
                        fontSize = 13.sp,
                        color = Color(0xFF94A3B8)
                    )

                    // First Date selector card
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFF0F172A),
                        border = BorderStroke(1.2.dp, ForestGreenPrimary.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val c = Calendar.getInstance().apply { timeInMillis = tempStartMillis }
                                android.app.DatePickerDialog(
                                    context,
                                    { _, y, m, d ->
                                        val newC = Calendar.getInstance().apply {
                                            set(Calendar.YEAR, y)
                                            set(Calendar.MONTH, m)
                                            set(Calendar.DAY_OF_MONTH, d)
                                            set(Calendar.HOUR_OF_DAY, 0)
                                            set(Calendar.MINUTE, 0)
                                            set(Calendar.SECOND, 0)
                                            set(Calendar.MILLISECOND, 0)
                                        }
                                        tempStartMillis = newC.timeInMillis
                                    },
                                    c.get(Calendar.YEAR),
                                    c.get(Calendar.MONTH),
                                    c.get(Calendar.DAY_OF_MONTH)
                                ).show()
                            }
                            .testTag("dialog_pick_first_date")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("FIRST DATE (START)", fontSize = 10.sp, color = MintAccent, fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(dateFormat.format(Date(tempStartMillis)), fontSize = 14.sp, color = Color.White, fontWeight = FontWeight.Bold)
                            }
                            Icon(Icons.Default.CalendarToday, contentDescription = null, tint = MintAccent)
                        }
                    }

                    // End Date selector card
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFF0F172A),
                        border = BorderStroke(1.2.dp, ForestGreenPrimary.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val c = Calendar.getInstance().apply { timeInMillis = tempEndMillis }
                                android.app.DatePickerDialog(
                                    context,
                                    { _, y, m, d ->
                                        val newC = Calendar.getInstance().apply {
                                            set(Calendar.YEAR, y)
                                            set(Calendar.MONTH, m)
                                            set(Calendar.DAY_OF_MONTH, d)
                                            set(Calendar.HOUR_OF_DAY, 23)
                                            set(Calendar.MINUTE, 59)
                                            set(Calendar.SECOND, 59)
                                            set(Calendar.MILLISECOND, 999)
                                        }
                                        tempEndMillis = newC.timeInMillis
                                    },
                                    c.get(Calendar.YEAR),
                                    c.get(Calendar.MONTH),
                                    c.get(Calendar.DAY_OF_MONTH)
                                ).show()
                            }
                            .testTag("dialog_pick_end_date")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("END DATE (FINISH)", fontSize = 10.sp, color = MintAccent, fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(dateFormat.format(Date(tempEndMillis)), fontSize = 14.sp, color = Color.White, fontWeight = FontWeight.Bold)
                            }
                            Icon(Icons.Default.Event, contentDescription = null, tint = MintAccent)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        customStartDateMillis = minOf(tempStartMillis, tempEndMillis)
                        customEndDateMillis = maxOf(tempStartMillis, tempEndMillis)
                        evaluationPeriod = "Custom"
                        showCustomDateDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreenPrimary,
                        contentColor = PureWhite
                    ),
                    modifier = Modifier.testTag("confirm_custom_dates_button")
                ) {
                    Text("Apply Range", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCustomDateDialog = false }) {
                    Text("Cancel", color = Color.White)
                }
            }
        )
    }
}

@Composable
fun OverallBudgetHealthCard(
    health: OverallBudgetHealth,
    baseCurrency: String,
    modifier: Modifier = Modifier
) {
    val mintNeon = Color(0xFF00E5A3)
    val cardBackground = Color(0xFF07121B)
    val trackBackground = Color(0xFF132534)
    val labelColor = Color(0xFF7C92A6)
    val dividerColor = Color(0xFF162A3B)
    val animationsEnabled = LocalAnimationsEnabled.current
    val animatedHealthFraction by animateFloatAsState(
        targetValue = (health.healthScore / 100f).coerceIn(0f, 1f),
        animationSpec = if (animationsEnabled) tween(600) else snap(),
        label = "overallHealthRing"
    )
    val animatedUtilFraction by animateFloatAsState(
        targetValue = (health.overallUtilizationPercent / 100f).coerceIn(0f, 1f),
        animationSpec = if (animationsEnabled) tween(550) else snap(),
        label = "overallUtilBar"
    )

    val gradeTitle = when {
        health.healthScore >= 85 && health.budgetsExceededCount == 0 -> "Excellent"
        health.healthScore >= 70 && health.budgetsExceededCount == 0 -> "Healthy"
        health.healthScore >= 50 -> "Warning"
        else -> "Critical"
    }

    val gradeStatusColor = when {
        health.healthScore >= 70 && health.budgetsExceededCount == 0 -> mintNeon
        health.healthScore >= 50 -> Color(0xFFF59E0B)
        else -> Color(0xFFEF4444)
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("overall_budget_health_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = cardBackground),
        border = BorderStroke(1.2.dp, mintNeon.copy(alpha = 0.85f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            // -------------------------------------------------------------
            // 1. TOP HEALTH SUMMARY (Compact horizontal layout)
            // -------------------------------------------------------------
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Compact Shield Icon Badge (34dp)
                    Surface(
                        shape = CircleShape,
                        color = Color(0xFF0D2F2E),
                        modifier = Modifier.size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.HealthAndSafety,
                                contentDescription = null,
                                tint = gradeStatusColor,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    // Thin vertical separator
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(28.dp)
                            .background(dividerColor)
                    )

                    Spacer(modifier = Modifier.width(10.dp))

                    Column {
                        Text(
                            text = "OVERALL BUDGET HEALTH",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = labelColor,
                            letterSpacing = 0.6.sp
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = gradeTitle,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            // Compact filled checkmark badge
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .background(gradeStatusColor, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = Color(0xFF07121B),
                                    modifier = Modifier.size(11.dp)
                                )
                            }
                        }
                    }
                }

                // Compact Circular Progress Gauge on Right (44dp)
                Box(
                    modifier = Modifier.size(44.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.size(44.dp)) {
                        val strokeWidth = 4.dp.toPx()
                        val diameter = size.minDimension - strokeWidth
                        val topLeft = Offset(strokeWidth / 2, strokeWidth / 2)
                        val arcSize = Size(diameter, diameter)

                        // Dark Circular Track
                        drawArc(
                            color = trackBackground,
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokeWidth)
                        )

                        // Mint Glowing Progress Arc
                        val sweep = animatedHealthFraction * 360f
                        if (sweep > 0f) {
                            drawArc(
                                color = gradeStatusColor,
                                startAngle = -90f,
                                sweepAngle = sweep,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                            )
                        }
                    }

                    Text(
                        text = "${health.healthScore}%",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp
                    )
                }
            }

            // Subtle Horizontal Divider
            HorizontalDivider(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                thickness = 1.dp,
                color = dividerColor
            )

            // -------------------------------------------------------------
            // 2. FINANCIAL SUMMARY: Compact 2-Column Info Row
            // -------------------------------------------------------------
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left Stat: Total Spent
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AccountBalanceWallet,
                            contentDescription = null,
                            tint = labelColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "TOTAL SPENT",
                            fontSize = 11.sp,
                            color = labelColor,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.5.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = CurrencyService.formatDisplayAmount(health.totalSpent, baseCurrency, withSuffixSlashEquals = true),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Vertical separator between KPI columns
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(32.dp)
                        .background(dividerColor)
                )

                // Right Stat: Total Monthly Budget Cap
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Paid,
                            contentDescription = null,
                            tint = labelColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "MONTHLY BUDGET CAP",
                            fontSize = 11.sp,
                            color = labelColor,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.5.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = CurrencyService.formatDisplayAmount(health.totalLimit, baseCurrency, withSuffixSlashEquals = true),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = mintNeon,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // -------------------------------------------------------------
            // 3. CAP UTILIZATION & REMAINING ROW
            // -------------------------------------------------------------
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .background(
                                if (health.overallUtilizationPercent >= 100) ExpenseRed
                                else if (health.overallUtilizationPercent >= 80) Color(0xFFF59E0B)
                                else mintNeon,
                                CircleShape
                            )
                    )
                    Text(
                        text = "${health.overallUtilizationPercent}% Cap Utilized",
                        color = if (health.overallUtilizationPercent >= 100) ExpenseRed
                            else if (health.overallUtilizationPercent >= 80) Color(0xFFF59E0B)
                            else mintNeon,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Remaining: ",
                        color = labelColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Normal
                    )
                    Text(
                        text = CurrencyService.formatDisplayAmount(health.totalRemaining, baseCurrency, withSuffixSlashEquals = true),
                        color = if (health.totalRemaining < 0) ExpenseRed else mintNeon,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Refined thin horizontal progress bar (6dp height)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color(0xFF132331))
            ) {
                if (animatedUtilFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction = animatedUtilFraction)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(3.dp))
                            .background(
                                if (health.overallUtilizationPercent >= 100) ExpenseRed
                                else if (health.overallUtilizationPercent >= 80) Color(0xFFF59E0B)
                                else mintNeon
                            )
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // -------------------------------------------------------------
            // 4. COMPACT HORIZONTAL STATUS SUMMARY (3 pills in a single unified row, fits 360dp)
            // -------------------------------------------------------------
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // 1. On Track Pill
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFF081C22),
                    border = BorderStroke(1.dp, mintNeon.copy(alpha = 0.5f)),
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.TrendingUp,
                            contentDescription = null,
                            tint = mintNeon,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = "${health.budgetsOnTrackCount}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = mintNeon,
                            maxLines = 1,
                            softWrap = false
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = "On Track",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFF94A3B8),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // 2. Near Alert Pill
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFF1A170F),
                    border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.5f)),
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Notifications,
                            contentDescription = null,
                            tint = Color(0xFFF59E0B),
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = "${health.budgetsWarningCount}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFF59E0B),
                            maxLines = 1,
                            softWrap = false
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = "Alert",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFF94A3B8),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // 3. Exceeded Pill
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFF1E1116),
                    border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.5f)),
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = Color(0xFFEF4444),
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = "${health.budgetsExceededCount}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFEF4444),
                            maxLines = 1,
                            softWrap = false
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = "Over",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFF94A3B8),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

