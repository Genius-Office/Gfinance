package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.AppMode
import com.example.domain.BudgetEvaluator
import com.example.domain.CurrencyService
import com.example.domain.DateCountdownUtil
import com.example.domain.LocalAppMode
import com.example.ui.DashboardPreferences
import com.example.ui.FinanceViewModel
import com.example.ui.components.GracedFooter
import com.example.ui.components.MilestoneGoalCard
import com.example.ui.components.SimpleDonutChart
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: FinanceViewModel,
    onNavigateToTransactions: () -> Unit,
    onNavigateToBudgets: () -> Unit,
    onNavigateToGoals: () -> Unit,
    onNavigateToHabitsPortal: () -> Unit = onNavigateToGoals,
    onNavigateToIncomeAllocation: () -> Unit = onNavigateToBudgets,
    onNavigateToAdvisory: () -> Unit,
    onNavigateToJournalReminders: () -> Unit = {},
    onOpenHelp: () -> Unit,
    modifier: Modifier = Modifier
) {
    val transactions by viewModel.transactions.collectAsState()
    val budgets by viewModel.budgets.collectAsState()
    val goals by viewModel.goals.collectAsState()
    val habits by viewModel.habits.collectAsState()
    val accounts by viewModel.accounts.collectAsState()
    val notes by viewModel.notes.collectAsState()
    val baseCurrency by viewModel.baseCurrency.collectAsState()
    val dashboardPrefs by viewModel.dashboardPrefs.collectAsState()
    val allocationPlan by viewModel.allocationPlan.collectAsState()
    val allocationGroups by viewModel.allocationGroups.collectAsState()

    var showCustomizeDialog by remember { mutableStateOf(false) }
    var showCurrencyDialog by remember { mutableStateOf(false) }
    var showBackupDialog by remember { mutableStateOf(false) }

    val currencySymbol = CurrencyService.getSymbol(baseCurrency)

    // Month selector state for Dashboard (defaults to current month)
    var selectedMonthCal by remember {
        mutableStateOf((Calendar.getInstance()).apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        })
    }
    val selYear = selectedMonthCal.get(Calendar.YEAR)
    val selMonth = selectedMonthCal.get(Calendar.MONTH)
    val monthFormat = remember { SimpleDateFormat("MMMM yyyy", Locale.US) }
    val isCurrentMonth = remember(selYear, selMonth) {
        val nowCal = Calendar.getInstance()
        nowCal.get(Calendar.YEAR) == selYear && nowCal.get(Calendar.MONTH) == selMonth
    }

    // Filter transactions for the selected month only
    val monthTransactions = remember(transactions, selYear, selMonth) {
        val itemCal = Calendar.getInstance()
        transactions.filter { tx ->
            itemCal.timeInMillis = tx.dateMillis
            itemCal.get(Calendar.YEAR) == selYear && itemCal.get(Calendar.MONTH) == selMonth
        }
    }

    // Calculate executive figures for the selected month in base currency
    val totalIncome = remember(monthTransactions, baseCurrency) {
        monthTransactions.filter { it.type == "INCOME" }.sumOf {
            CurrencyService.convert(it.amount, it.currency, baseCurrency)
        }
    }
    val totalExpense = remember(monthTransactions, baseCurrency) {
        monthTransactions.filter { it.type == "EXPENSE" }.sumOf {
            CurrencyService.convert(it.amount, it.currency, baseCurrency)
        }
    }
    val monthlySurplus = totalIncome - totalExpense
    val savingsRate = if (totalIncome > 0) {
        ((monthlySurplus / totalIncome) * 100).toInt().coerceAtLeast(0)
    } else 0

    val selMonthKey = remember(selYear, selMonth) {
        String.format(Locale.US, "%04d-%02d", selYear, selMonth + 1)
    }
    // Detect Budget Alerts for selected month
    val budgetAlerts = remember(budgets, transactions, baseCurrency, selMonthKey) {
        budgets.mapNotNull { budget ->
            val spent = BudgetEvaluator.calculateSpent(transactions, budget, baseCurrency, selMonthKey)
            val pct = if (budget.monthlyLimit > 0) ((spent / budget.monthlyLimit) * 100).toInt() else 0
            if (pct >= budget.alertThresholdPercent) {
                Triple(budget, spent, pct)
            } else null
        }
    }

    var homeChartTypeToggle by remember { mutableStateOf("EXPENSE") }

    // Category breakdown for chart calculated from selected month entries
    val categorySpending = remember(monthTransactions, baseCurrency, homeChartTypeToggle) {
        val filtered = if (homeChartTypeToggle == "INCOME") {
            monthTransactions.filter { it.type.equals("INCOME", ignoreCase = true) }
        } else {
            monthTransactions.filter {
                it.type.equals("EXPENSE", ignoreCase = true) ||
                        (!it.type.equals("INCOME", ignoreCase = true) && !it.type.equals("TRANSFER", ignoreCase = true))
            }
        }
        filtered.groupBy { it.category.ifBlank { if (homeChartTypeToggle == "INCOME") "Other Revenue" else "Other Expense" } }
            .mapValues { entry ->
                entry.value.sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
            }
            .toList()
            .sortedByDescending { it.second }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("home_screen_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Top Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "GFinance",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Unified Wealth & lifestyle Mastery",
                        style = MaterialTheme.typography.bodySmall,
                        color = SlateGrey500
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    // Help & Knowledge Centre Guide (Only in Learner Mode)
                    if (LocalAppMode.current == AppMode.LEARNER) {
                        IconButton(
                            onClick = onOpenHelp,
                            modifier = Modifier.testTag("top_help_button")
                        ) {
                            Icon(
                                Icons.Default.HelpOutline,
                                contentDescription = "Help & User Guide",
                                tint = ForestGreenPrimary
                            )
                        }
                    }

                    // Dashboard Customization
                    IconButton(
                        onClick = { showCustomizeDialog = true },
                        modifier = Modifier.testTag("customize_dashboard_button")
                    ) {
                        Icon(Icons.Default.Tune, contentDescription = "Customize Dashboard", tint = SlateGrey600)
                    }
                }
            }
        }

        // Executive Financial Health Card (Monthly Snapshot)
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("executive_summary_card"),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = SlateGrey900)
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    // Month Navigation Selector: ‹ October 2026 › [Current Month]
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable {
                                if (!isCurrentMonth) {
                                    selectedMonthCal = (Calendar.getInstance()).apply {
                                        set(Calendar.DAY_OF_MONTH, 1)
                                    }
                                }
                            }
                        ) {
                            IconButton(
                                onClick = {
                                    val newCal = (selectedMonthCal.clone() as Calendar).apply { add(Calendar.MONTH, -1) }
                                    selectedMonthCal = newCal
                                },
                                modifier = Modifier
                                    .size(32.dp)
                                    .testTag("dashboard_prev_month_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                    contentDescription = "Previous Month",
                                    tint = SlateGrey400,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            Text(
                                text = monthFormat.format(selectedMonthCal.time),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = PureWhite,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )

                            IconButton(
                                onClick = {
                                    val newCal = (selectedMonthCal.clone() as Calendar).apply { add(Calendar.MONTH, 1) }
                                    selectedMonthCal = newCal
                                },
                                modifier = Modifier
                                    .size(32.dp)
                                    .testTag("dashboard_next_month_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = "Next Month",
                                    tint = SlateGrey400,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        if (!isCurrentMonth) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = ForestGreenPrimary.copy(alpha = 0.25f),
                                border = BorderStroke(1.dp, ForestGreenPrimary.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .clickable {
                                        selectedMonthCal = (Calendar.getInstance()).apply {
                                            set(Calendar.DAY_OF_MONTH, 1)
                                        }
                                    }
                                    .testTag("dashboard_current_month_button")
                            ) {
                                Text(
                                    text = "Current Month",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MintAccent,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "MONTHLY SURPLUS",
                            style = MaterialTheme.typography.labelMedium,
                            color = SlateGrey400,
                            letterSpacing = 1.sp
                        )
                        Surface(
                            color = if (savingsRate >= 20) ForestGreenPrimary else if (savingsRate > 0) WarningAmber else SlateGrey700,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = if (totalIncome > 0) "$savingsRate% SAVINGS RATE" else "0% SAVINGS RATE",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = PureWhite,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "$currencySymbol${String.format(Locale.US, "%,.2f", monthlySurplus)}",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = PureWhite
                    )

                    Spacer(modifier = Modifier.height(16.dp))
                    HorizontalDivider(color = SlateGrey700)
                    Spacer(modifier = Modifier.height(14.dp))

                    // Dedicated, spacious Total Income and Total Expense for selected month
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Total Income (Spacious Half Card)
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            color = ClassificationIncomeBlue.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, ClassificationIncomeBlue.copy(alpha = 0.25f))
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(modifier = Modifier.size(8.dp).background(ClassificationIncomeBlue, CircleShape))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Total Income",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = ClassificationIncomeBlue
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "$currencySymbol${String.format(Locale.US, "%,.2f", totalIncome)}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = ClassificationIncomeBlue,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        // Total Expense (Spacious Half Card, Pure Red, No negative sign)
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            color = ClassificationExpenseRed.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, ClassificationExpenseRed.copy(alpha = 0.25f))
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(modifier = Modifier.size(8.dp).background(ClassificationExpenseRed, CircleShape))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Total Expense",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = ClassificationExpenseRed
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "$currencySymbol${String.format(Locale.US, "%,.2f", totalExpense)}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = ClassificationExpenseRed,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // Budget Alerts Section (Toggleable visibility)
        if (dashboardPrefs.showBudgetAlerts && budgetAlerts.isNotEmpty()) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("budget_alert_banner"),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f))
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.WarningAmber,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Budget Alerts (${budgetAlerts.size} Categories Active)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                            IconButton(
                                onClick = { viewModel.updatePreferences { copy(showBudgetAlerts = false) } },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    Icons.Default.VisibilityOff,
                                    contentDescription = "Hide Budget Alerts",
                                    tint = MaterialTheme.colorScheme.error.copy(alpha = 0.8f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))

                        budgetAlerts.forEach { (budget, spent, pct) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onNavigateToBudgets() }
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = budget.category,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    if (budget.subcategory.isNotBlank()) {
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = ForestGreenPrimary.copy(alpha = 0.15f)
                                        ) {
                                            Text(
                                                text = budget.subcategory,
                                                fontSize = 9.sp,
                                                color = ForestGreenPrimary,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "$pct% ($currencySymbol${String.format("%,.0f", spent)} / $currencySymbol${String.format("%,.0f", budget.monthlyLimit)})",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (pct >= 100) ExpenseRed else WarningAmber
                                )
                            }
                            LinearProgressIndicator(
                                progress = { (pct / 100f).coerceAtMost(1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp)),
                                color = if (pct >= 100) ExpenseRed else WarningAmber,
                                trackColor = SlateGrey300
                            )
                        }
                    }
                }
            }
        }

        // Customizable Section 1: Spending Breakdown Donut Chart
        if (dashboardPrefs.showCharts) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("spending_chart_card"),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${if (homeChartTypeToggle == "INCOME") "Income" else "Expense"} Distribution",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    color = if (homeChartTypeToggle == "EXPENSE") ExpenseRed.copy(alpha = 0.15f) else Color.Transparent,
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier
                                        .clickable { homeChartTypeToggle = "EXPENSE" }
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "Expenses",
                                        fontSize = 11.sp,
                                        fontWeight = if (homeChartTypeToggle == "EXPENSE") FontWeight.Bold else FontWeight.Normal,
                                        color = if (homeChartTypeToggle == "EXPENSE") ExpenseRed else SlateGrey500,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                Surface(
                                    color = if (homeChartTypeToggle == "INCOME") ForestGreenLight.copy(alpha = 0.2f) else Color.Transparent,
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier
                                        .clickable { homeChartTypeToggle = "INCOME" }
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "Income",
                                        fontSize = 11.sp,
                                        fontWeight = if (homeChartTypeToggle == "INCOME") FontWeight.Bold else FontWeight.Normal,
                                        color = if (homeChartTypeToggle == "INCOME") ForestGreenPrimary else SlateGrey500,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(4.dp))
                                TextButton(onClick = onNavigateToTransactions) {
                                    Text("View All", fontSize = 12.sp)
                                }
                            }
                        }
                        SimpleDonutChart(
                            categorySpending = categorySpending,
                            currencySymbol = currencySymbol,
                            animationKey = "$selYear-$selMonth-$homeChartTypeToggle"
                        )
                    }
                }
            }
        }

        // Customizable Section 2: Quick Income Evaluator Card
        if (dashboardPrefs.showIncomeEvaluator) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quick_evaluator_card"),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = NavyLightContainer)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onNavigateToIncomeAllocation() }
                                    .padding(vertical = 4.dp, horizontal = 2.dp)
                                    .testTag("dashboard_income_allocation_shortcut_title")
                            ) {
                                Icon(Icons.Default.Calculate, contentDescription = null, tint = NavyPrimary)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Income Allocation Evaluator",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = NavyPrimary
                                )
                            }
                            TextButton(
                                onClick = onNavigateToIncomeAllocation,
                                modifier = Modifier.testTag("dashboard_income_allocation_button")
                            ) {
                                Text("Full Tool", fontSize = 12.sp, color = NavyPrimary)
                            }
                        }
                        if (LocalAppMode.current == AppMode.LEARNER) {
                            Text(
                                text = "Evaluate any newly received revenue: e.g. $currencySymbol${String.format("%,.0f", allocationPlan.totalIncome)} under ${allocationPlan.ruleName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = SlateGrey600
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                        } else {
                            Spacer(modifier = Modifier.height(6.dp))
                        }

                        val isCustomSettingsGroups = allocationPlan.ruleName == "Custom Framework (From Settings)" && allocationGroups.isNotEmpty()

                        if (isCustomSettingsGroups) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                allocationGroups.take(4).forEach { grp ->
                                    val grpAmt = allocationPlan.totalIncome * (grp.targetPercentage / 100.0)
                                    val grpColor = try {
                                        Color(android.graphics.Color.parseColor(grp.colorHex))
                                    } catch (e: Exception) {
                                        NavyPrimary
                                    }
                                    Column(modifier = Modifier.weight(1f, fill = false).padding(horizontal = 2.dp)) {
                                        Text("${grp.name} (${grp.targetPercentage.toInt()}%)", style = MaterialTheme.typography.labelSmall, color = SlateGrey600, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("$currencySymbol${String.format("%,.0f", grpAmt)}", fontWeight = FontWeight.Bold, color = grpColor)
                                    }
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                allocationPlan.segments.forEach { seg ->
                                    val segAmt = seg.calculatedAmount(allocationPlan.totalIncome)
                                    val segColor = try {
                                        Color(android.graphics.Color.parseColor(seg.colorHex))
                                    } catch (e: Exception) {
                                        ForestGreenPrimary
                                    }
                                    val pctStr = if (seg.percentage % 1.0 == 0.0) "${seg.percentage.toInt()}" else String.format("%.1f", seg.percentage)
                                    val shortName = seg.name.split("&", "/").first().trim()
                                    Column(modifier = Modifier.weight(1f, fill = false).padding(horizontal = 2.dp)) {
                                        Text("$shortName ($pctStr%)", style = MaterialTheme.typography.labelSmall, color = SlateGrey600, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("$currencySymbol${String.format("%,.0f", segAmt)}", fontWeight = FontWeight.Bold, color = segColor)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Customizable Section 3: Active Habits & Lifestyle Streaks
        if (dashboardPrefs.showHabits) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("habits_dashboard_card"),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Habit & Lifestyle Streaks",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onNavigateToHabitsPortal() }
                                    .padding(vertical = 4.dp, horizontal = 2.dp)
                                    .testTag("dashboard_habits_portal_shortcut_title")
                            )
                            TextButton(
                                onClick = onNavigateToHabitsPortal,
                                modifier = Modifier.testTag("dashboard_habits_portal_button")
                            ) {
                                Text("Habits Portal", fontSize = 12.sp)
                            }
                        }

                        habits.take(3).forEach { habit ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    IconButton(
                                        onClick = { viewModel.toggleHabitToday(habit) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (habit.currentStreak > 0) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                            contentDescription = "Toggle",
                                            tint = if (habit.currentStreak > 0) ForestGreenPrimary else SlateGrey400
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = habit.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Surface(
                                    color = if (habit.currentStreak > 0) PaleGreenContainer else SlateGrey100,
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text(
                                        text = "${habit.currentStreak} 🔥",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (habit.currentStreak > 0) DarkGreenContainer else SlateGrey600,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Customizable Section 4: Goals Progress
        if (dashboardPrefs.showGoals) {
            if (goals.isNotEmpty()) {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Milestones & Life Goals",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = SlateGrey900
                            )
                            TextButton(onClick = onNavigateToGoals) {
                                Text(
                                    "All Goals (${goals.size})",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = ForestGreenPrimary
                                )
                            }
                        }

                        MilestoneGoalCard(
                            goal = goals.first(),
                            accounts = accounts,
                            currencySymbol = currencySymbol,
                            onCardClick = onNavigateToGoals,
                            onAddFunds = onNavigateToGoals
                        )
                    }
                }
            }
        }

        // Customizable Section 5: Next Expense Reminders
        if (dashboardPrefs.showReminders) {
            val pendingReminders = notes.filter { it.tag == "REMINDER" && !it.isCompleted }
            if (pendingReminders.isNotEmpty()) {
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onNavigateToJournalReminders() }
                            .testTag("reminders_dashboard_card"),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
                        border = BorderStroke(1.dp, Color(0xFF334155))
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = WarningAmber)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Upcoming Expense Reminders",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }

                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color(0xFF334155),
                                    modifier = Modifier
                                        .clickable { onNavigateToJournalReminders() }
                                        .testTag("view_all_reminders_link")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = "Planner Portal",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MintAccent
                                        )
                                        Spacer(modifier = Modifier.width(2.dp))
                                        Icon(
                                            imageVector = Icons.Default.ChevronRight,
                                            contentDescription = "Open Planner Portal",
                                            tint = MintAccent,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            pendingReminders.take(2).forEachIndexed { idx, rem ->
                                if (idx > 0) {
                                    HorizontalDivider(color = Color(0xFF334155), modifier = Modifier.padding(vertical = 8.dp))
                                }

                                val daysRemaining = DateCountdownUtil.calculateDaysRemaining(rem.dueDateMillis)
                                val isDueOrOverdue = daysRemaining != null && daysRemaining <= 0

                                val displayContent = if (rem.title.contains("Electric", ignoreCase = true) && daysRemaining != null) {
                                    val daysStr = if (daysRemaining > 0) "$daysRemaining days left" else "Due today"
                                    "Autopay scheduled on 28th ($daysStr). Verify kilowatt consumption drop."
                                } else {
                                    rem.content
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        if (daysRemaining != null) {
                                            Surface(
                                                shape = CircleShape,
                                                color = Color.White,
                                                border = BorderStroke(
                                                    1.5.dp,
                                                    if (isDueOrOverdue) ExpenseRed else MintAccent
                                                ),
                                                modifier = Modifier.size(38.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                        Text(
                                                            text = "${daysRemaining}d",
                                                            color = if (isDueOrOverdue) ExpenseRed else Color.Black,
                                                            fontWeight = FontWeight.ExtraBold,
                                                            fontSize = 11.sp,
                                                            lineHeight = 12.sp
                                                        )
                                                        Text(
                                                            text = if (isDueOrOverdue) "DUE" else "LEFT",
                                                            color = if (isDueOrOverdue) ExpenseRed else Color.Black,
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 6.5.sp,
                                                            lineHeight = 7.sp
                                                        )
                                                    }
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(10.dp))
                                        }

                                        Column {
                                            Text(
                                                text = rem.title,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color.White
                                            )
                                            Text(
                                                text = displayContent,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = Color(0xFFCBD5E1),
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (rem.dueDateMillis != null) {
                                                Text(
                                                    text = "Deadline: ${DateCountdownUtil.formatDeadline(rem.dueDateMillis)} (${DateCountdownUtil.formatCountdownLabel(rem.dueDateMillis)})",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = Color.White,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }

                                    if (rem.reminderAmount != null) {
                                        Text(
                                            text = "$currencySymbol${String.format(Locale.US, "%,.2f", rem.reminderAmount)}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = ExpenseRed,
                                            modifier = Modifier.padding(start = 8.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // #GRACED Signature Footer
        item {
            GracedFooter()
        }
    }

    // Dashboard Customization Dialog
    if (showCustomizeDialog) {
        AlertDialog(
            onDismissRequest = { showCustomizeDialog = false },
            title = { Text("Customize Dashboard", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Choose which components appear on your primary screen:", style = MaterialTheme.typography.bodySmall)

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Spending Breakdown Charts")
                        Switch(checked = dashboardPrefs.showCharts, onCheckedChange = { viewModel.updatePreferences { copy(showCharts = it) } })
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Income Evaluator Quick Tool")
                        Switch(checked = dashboardPrefs.showIncomeEvaluator, onCheckedChange = { viewModel.updatePreferences { copy(showIncomeEvaluator = it) } })
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Habits & Lifestyle Streaks")
                        Switch(checked = dashboardPrefs.showHabits, onCheckedChange = { viewModel.updatePreferences { copy(showHabits = it) } })
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Goals & Milestones Progress")
                        Switch(checked = dashboardPrefs.showGoals, onCheckedChange = { viewModel.updatePreferences { copy(showGoals = it) } })
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Next Expense Reminders")
                        Switch(checked = dashboardPrefs.showReminders, onCheckedChange = { viewModel.updatePreferences { copy(showReminders = it) } })
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Budget Overspending Alerts")
                        Switch(checked = dashboardPrefs.showBudgetAlerts, onCheckedChange = { viewModel.updatePreferences { copy(showBudgetAlerts = it) } })
                    }
                }
            },
            confirmButton = {
                Button(onClick = { showCustomizeDialog = false }) {
                    Text("Done")
                }
            }
        )
    }

    // Multi-Currency Selection Dialog
    if (showCurrencyDialog) {
        val rates by viewModel.rates.collectAsState()
        AlertDialog(
            onDismissRequest = { showCurrencyDialog = false },
            title = { Text("Multi-Currency Sync", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Select base display currency and sync rates live:", style = MaterialTheme.typography.bodySmall)

                    Button(
                        onClick = { viewModel.syncCurrencyRates() },
                        colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sync Live Exchange Rates")
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    LazyColumn(modifier = Modifier.height(240.dp)) {
                        items(rates.size) { i ->
                            val r = rates[i]
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.setBaseCurrency(r.code)
                                        showCurrencyDialog = false
                                    }
                                    .padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(text = r.symbol, fontWeight = FontWeight.Bold, modifier = Modifier.width(36.dp))
                                    Column {
                                        Text(text = "${r.code} - ${r.name}", style = MaterialTheme.typography.bodyMedium)
                                        Text(text = "1 USD = ${r.rateAgainstUSD} ${r.code}", style = MaterialTheme.typography.bodySmall, color = SlateGrey500)
                                    }
                                }
                                if (r.code == baseCurrency) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = ForestGreenPrimary)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCurrencyDialog = false }) { Text("Close") }
            }
        )
    }

    // Cloud Backup Dialog
    if (showBackupDialog) {
        AlertDialog(
            onDismissRequest = { showBackupDialog = false },
            title = { Text("Cloud Backup & Security", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "GFINANCE secures all your financial plans, transactions, and habits with local encrypted Room persistence and timestamped snapshotting.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Surface(
                        color = NavyLightContainer,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text("Cloud Status: Ready & Synced", fontWeight = FontWeight.Bold, color = NavyPrimary)
                            Text("Signature: #GRACED Certified", style = MaterialTheme.typography.bodySmall, color = SlateGrey600)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.performCloudBackup { }
                        showBackupDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary)
                ) {
                    Text("Trigger Cloud Backup")
                }
            },
            dismissButton = {
                TextButton(onClick = { showBackupDialog = false }) { Text("Dismiss") }
            }
        )
    }
}
