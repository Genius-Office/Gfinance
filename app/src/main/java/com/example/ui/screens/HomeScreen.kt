package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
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
import com.example.domain.DashboardItemId
import com.example.domain.DateCountdownUtil
import com.example.domain.LocalAppMode
import com.example.ui.DashboardPreferences
import com.example.ui.FinanceViewModel
import com.example.ui.components.GracedFooter
import com.example.ui.components.MilestoneGoalCard
import com.example.ui.components.SimpleDonutChart
import com.example.ui.screens.settings.DashboardCustomizerContent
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
    val appearanceLayoutConfig by viewModel.appearanceLayoutConfig.collectAsState()
    val allocationPlan by viewModel.allocationPlan.collectAsState()
    val allocationGroups by viewModel.allocationGroups.collectAsState()

    var showCustomizeDialog by remember { mutableStateOf(false) }

    val financeColors = LocalFinanceColors.current
    val animationsEnabled = LocalAnimationsEnabled.current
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

    val animatedMonthlySurplus by animateFloatAsState(
        targetValue = monthlySurplus.toFloat(),
        animationSpec = if (animationsEnabled) tween(durationMillis = 550, easing = FastOutSlowInEasing) else tween(0),
        label = "home_surplus_countup"
    )
    val animatedTotalIncome by animateFloatAsState(
        targetValue = totalIncome.toFloat(),
        animationSpec = if (animationsEnabled) tween(durationMillis = 550, easing = FastOutSlowInEasing) else tween(0),
        label = "home_income_countup"
    )
    val animatedTotalExpense by animateFloatAsState(
        targetValue = totalExpense.toFloat(),
        animationSpec = if (animationsEnabled) tween(durationMillis = 550, easing = FastOutSlowInEasing) else tween(0),
        label = "home_expense_countup"
    )

    val pendingReminders = remember(notes) {
        notes.filter { it.tag == "REMINDER" && !it.isCompleted }
    }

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
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Top Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 4.dp)) {
                    Text(
                        text = "GFinance",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Unified Wealth & Lifestyle Mastery",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    // Show Planner & AI Advisory shortcuts in Home header ONLY when not shown as bottom tabs
                    if (!appearanceLayoutConfig.showPlannerTab) {
                        IconButton(
                            onClick = onNavigateToJournalReminders,
                            modifier = Modifier.testTag("home_top_nav_journal")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.EventNote,
                                contentDescription = "Planner",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (!appearanceLayoutConfig.showAdvisoryTab) {
                        IconButton(
                            onClick = onNavigateToAdvisory,
                            modifier = Modifier.testTag("home_top_nav_advisory")
                        ) {
                            Icon(
                                Icons.Default.AutoAwesome,
                                contentDescription = "AI Advisory",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    // Help & Knowledge Centre Guide (Only in Learner Mode)
                    if (LocalAppMode.current == AppMode.LEARNER) {
                        IconButton(
                            onClick = onOpenHelp,
                            modifier = Modifier.testTag("top_help_button")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.HelpOutline,
                                contentDescription = "Help & User Guide",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    // Dashboard Customization
                    IconButton(
                        onClick = { showCustomizeDialog = true },
                        modifier = Modifier.testTag("customize_dashboard_button")
                    ) {
                        Icon(
                            Icons.Default.Tune,
                            contentDescription = "Customize Dashboard",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (dashboardPrefs.areAllHidden()) {
            item(key = "dashboard_empty_state") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dashboard_all_hidden_card"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, financeColors.cardBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DashboardCustomize,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = "Your dashboard is empty",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "All cards and shortcuts are hidden. Your data is safe and unchanged.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = { showCustomizeDialog = true },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("empty_dashboard_customize_button")
                        ) {
                            Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Customize Dashboard", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        val orderedDashboardIds = dashboardPrefs.normalizedOrder().mapNotNull { DashboardItemId.fromId(it) }
        orderedDashboardIds.forEach { dashboardItemId ->
            if (!dashboardPrefs.isVisible(dashboardItemId)) return@forEach
            when (dashboardItemId) {
                DashboardItemId.EXECUTIVE_SUMMARY -> {
        // Executive Financial Health Card (Monthly Snapshot)
        item(key = "card_executive_summary") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("executive_summary_card"),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = financeColors.heroCardContainer),
                border = BorderStroke(1.dp, financeColors.heroCardBorder)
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
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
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
                                    .size(38.dp)
                                    .testTag("dashboard_prev_month_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                    contentDescription = "Previous Month",
                                    tint = SlateGrey300,
                                    modifier = Modifier.size(22.dp)
                                )
                            }

                            Text(
                                text = monthFormat.format(selectedMonthCal.time),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = PureWhite,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .padding(horizontal = 2.dp)
                            )

                            IconButton(
                                onClick = {
                                    val newCal = (selectedMonthCal.clone() as Calendar).apply { add(Calendar.MONTH, 1) }
                                    selectedMonthCal = newCal
                                },
                                modifier = Modifier
                                    .size(38.dp)
                                    .testTag("dashboard_next_month_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = "Next Month",
                                    tint = SlateGrey300,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }

                        if (!isCurrentMonth) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = ForestGreenPrimary.copy(alpha = 0.25f),
                                border = BorderStroke(1.dp, MintAccent.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .clickable {
                                        selectedMonthCal = (Calendar.getInstance()).apply {
                                            set(Calendar.DAY_OF_MONTH, 1)
                                        }
                                    }
                                    .testTag("dashboard_current_month_button")
                            ) {
                                Text(
                                    text = "Current",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MintAccent,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    val savingsPillColor = when {
                        savingsRate >= 20 -> ForestGreenPrimary
                        savingsRate > 0 -> WarningAmber
                        else -> SlateGrey700
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "MONTHLY SURPLUS",
                            style = MaterialTheme.typography.labelMedium,
                            color = SlateGrey300,
                            letterSpacing = 1.sp
                        )
                        Surface(
                            color = savingsPillColor,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = if (totalIncome > 0) "$savingsRate% SAVINGS RATE" else "0% SAVINGS RATE",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = savingsPillColor.contrastingInk(),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "$currencySymbol${String.format(Locale.US, "%,.2f", animatedMonthlySurplus.toDouble())}",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = PureWhite
                    )

                    Spacer(modifier = Modifier.height(16.dp))
                    HorizontalDivider(color = financeColors.heroCardBorder)
                    Spacer(modifier = Modifier.height(14.dp))

                    // Dedicated, spacious Total Income and Total Expense for selected month
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Total Income (Spacious Half Card - dark-surface legible blue)
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            color = IncomeBlueDarkSurface.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, IncomeBlueDarkSurface.copy(alpha = 0.30f))
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(modifier = Modifier.size(8.dp).background(IncomeBlueDarkSurface, CircleShape))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Total Income",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = IncomeBlueDarkSurface
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "$currencySymbol${String.format(Locale.US, "%,.2f", animatedTotalIncome.toDouble())}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = IncomeBlueDarkSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        // Total Expense (Spacious Half Card - dark-surface legible red, no negative sign)
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            color = ExpenseRedDarkSurface.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, ExpenseRedDarkSurface.copy(alpha = 0.30f))
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(modifier = Modifier.size(8.dp).background(ExpenseRedDarkSurface, CircleShape))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Total Expense",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = ExpenseRedDarkSurface
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "$currencySymbol${String.format(Locale.US, "%,.2f", animatedTotalExpense.toDouble())}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = ExpenseRedDarkSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

                }

                DashboardItemId.BUDGET_ALERTS -> {
        // Budget Alerts Section (Toggleable visibility)
        if (budgetAlerts.isNotEmpty()) {
            item(key = "card_budget_alerts") {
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
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    Icons.Default.VisibilityOff,
                                    contentDescription = "Hide Budget Alerts",
                                    tint = MaterialTheme.colorScheme.error.copy(alpha = 0.85f),
                                    modifier = Modifier.size(18.dp)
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
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                ) {
                                    Text(
                                        text = budget.category,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (budget.subcategory.isNotBlank()) {
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                        ) {
                                            Text(
                                                text = budget.subcategory,
                                                fontSize = 9.sp,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier
                                                    .widthIn(max = 80.dp)
                                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "$pct% ($currencySymbol${String.format(Locale.US, "%,.0f", spent)} / $currencySymbol${String.format(Locale.US, "%,.0f", budget.monthlyLimit)})",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (pct >= 100) financeColors.expense else financeColors.warning,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            LinearProgressIndicator(
                                progress = { (pct / 100f).coerceAtMost(1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp)),
                                color = if (pct >= 100) financeColors.expense else financeColors.warning,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        }
                    }
                }
            }
        }

                }

                DashboardItemId.SPENDING_CHART -> {
        // Customizable Section 1: Spending Breakdown Donut Chart
        item(key = "card_spending_chart") {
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
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(end = 6.dp)
                            )
                            TextButton(
                                onClick = onNavigateToTransactions,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text("View All", fontSize = 12.sp, maxLines = 1, softWrap = false)
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(bottom = 8.dp)
                        ) {
                            Surface(
                                color = if (homeChartTypeToggle == "EXPENSE") financeColors.expense.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { homeChartTypeToggle = "EXPENSE" }
                            ) {
                                Text(
                                    text = "Expenses",
                                    fontSize = 11.5.sp,
                                    fontWeight = if (homeChartTypeToggle == "EXPENSE") FontWeight.Bold else FontWeight.Medium,
                                    color = if (homeChartTypeToggle == "EXPENSE") financeColors.expense else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                            Surface(
                                color = if (homeChartTypeToggle == "INCOME") financeColors.positive.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { homeChartTypeToggle = "INCOME" }
                            ) {
                                Text(
                                    text = "Income",
                                    fontSize = 11.5.sp,
                                    fontWeight = if (homeChartTypeToggle == "INCOME") FontWeight.Bold else FontWeight.Medium,
                                    color = if (homeChartTypeToggle == "INCOME") financeColors.positive else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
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

                DashboardItemId.INCOME_EVALUATOR -> {
        // Customizable Section 2: Quick Income Evaluator Card
        item(key = "card_income_evaluator") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quick_evaluator_card"),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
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
                                    .weight(1f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onNavigateToIncomeAllocation() }
                                    .padding(vertical = 4.dp, horizontal = 2.dp)
                                    .testTag("dashboard_income_allocation_shortcut_title")
                            ) {
                                Icon(
                                    Icons.Default.Calculate,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Income Allocation Evaluator",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            TextButton(
                                onClick = onNavigateToIncomeAllocation,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier.testTag("dashboard_income_allocation_button")
                            ) {
                                Text(
                                    "Full Tool",
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                        if (LocalAppMode.current == AppMode.LEARNER) {
                            Text(
                                text = "Evaluate any newly received revenue: e.g. $currencySymbol${String.format(Locale.US, "%,.0f", allocationPlan.totalIncome)} under ${allocationPlan.ruleName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.80f)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                        } else {
                            Spacer(modifier = Modifier.height(6.dp))
                        }

                        val isCustomSettingsGroups = allocationPlan.ruleName == "Custom Framework (From Settings)" && allocationGroups.isNotEmpty()

                        if (isCustomSettingsGroups) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                allocationGroups.take(4).forEach { grp ->
                                    val grpAmt = allocationPlan.totalIncome * (grp.targetPercentage / 100.0)
                                    val rawColor = try {
                                        Color(android.graphics.Color.parseColor(grp.colorHex))
                                    } catch (e: Exception) {
                                        MaterialTheme.colorScheme.primary
                                    }
                                    val grpColor = if (financeColors.isDark) rawColor.ensureDarkSurfaceReadable() else rawColor
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "${grp.name} (${grp.targetPercentage.toInt()}%)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.78f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            "$currencySymbol${String.format(Locale.US, "%,.0f", grpAmt)}",
                                            fontWeight = FontWeight.Bold,
                                            color = grpColor,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                allocationPlan.segments.forEach { seg ->
                                    val segAmt = seg.calculatedAmount(allocationPlan.totalIncome)
                                    val rawColor = try {
                                        Color(android.graphics.Color.parseColor(seg.colorHex))
                                    } catch (e: Exception) {
                                        MaterialTheme.colorScheme.primary
                                    }
                                    val segColor = if (financeColors.isDark) rawColor.ensureDarkSurfaceReadable() else rawColor
                                    val pctStr = if (seg.percentage % 1.0 == 0.0) "${seg.percentage.toInt()}" else String.format(Locale.US, "%.1f", seg.percentage)
                                    val shortName = seg.name.split("&", "/").first().trim()
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "$shortName ($pctStr%)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.78f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            "$currencySymbol${String.format(Locale.US, "%,.0f", segAmt)}",
                                            fontWeight = FontWeight.Bold,
                                            color = segColor,
                                            fontSize = 13.sp,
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
            }
                }

                DashboardItemId.HABITS -> {
        // Customizable Section 3: Active Habits & Lifestyle Streaks
        item(key = "card_habits") {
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

                        if (habits.isEmpty()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Build daily wealth & lifestyle streaks",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                )
                                Button(
                                    onClick = onNavigateToHabitsPortal,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .height(34.dp)
                                        .testTag("home_create_habit_cta")
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Create Habit", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                                }
                            }
                        } else {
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
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (habit.currentStreak > 0) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                            contentDescription = "Toggle",
                                            tint = if (habit.currentStreak > 0) financeColors.positive else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = habit.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Surface(
                                    color = if (habit.currentStreak > 0) financeColors.positiveContainer else MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text(
                                        text = "${habit.currentStreak} 🔥",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (habit.currentStreak > 0) {
                                            if (financeColors.isDark) MintAccent else DarkGreenContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        }
                    }
                }
            }
                }

                DashboardItemId.GOALS -> {
        // Customizable Section 4: Goals Progress
        if (goals.isNotEmpty()) {
            item(key = "card_goals") {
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
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            TextButton(onClick = onNavigateToGoals) {
                                Text(
                                    "All Goals (${goals.size})",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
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

                DashboardItemId.REMINDERS -> {
        // Customizable Section 5: Next Expense Reminders
        if (pendingReminders.isNotEmpty()) {
            item(key = "card_reminders") {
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

                                val displayContent = rem.content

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
                                            color = ExpenseRedDarkSurface,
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

                DashboardItemId.SHORTCUT_PLANNER -> item(key = "shortcut_planner") {
                    DashboardShortcutCard(
                        title = "Planner & Reminders",
                        subtitle = "Bills, notes and scheduled money events",
                        icon = Icons.AutoMirrored.Filled.EventNote,
                        onClick = onNavigateToJournalReminders,
                        testTag = "dashboard_shortcut_planner"
                    )
                }
                DashboardItemId.SHORTCUT_ADVISORY -> item(key = "shortcut_advisory") {
                    DashboardShortcutCard(
                        title = "AI Advisory",
                        subtitle = "Insights and spending guidance",
                        icon = Icons.Default.AutoAwesome,
                        onClick = onNavigateToAdvisory,
                        testTag = "dashboard_shortcut_advisory"
                    )
                }
                DashboardItemId.SHORTCUT_RECORDS -> item(key = "shortcut_records") {
                    DashboardShortcutCard(
                        title = "Transaction Records",
                        subtitle = "Browse, edit and search entries",
                        icon = Icons.AutoMirrored.Filled.ReceiptLong,
                        onClick = onNavigateToTransactions,
                        testTag = "dashboard_shortcut_records"
                    )
                }
                DashboardItemId.SHORTCUT_BUDGETS -> item(key = "shortcut_budgets") {
                    DashboardShortcutCard(
                        title = "Monthly Budgets",
                        subtitle = "Category limits and progress",
                        icon = Icons.Default.TrackChanges,
                        onClick = onNavigateToBudgets,
                        testTag = "dashboard_shortcut_budgets"
                    )
                }
            }
        }

        // #GRACED Signature Footer
        item {
            GracedFooter()
        }
    }

    // Dashboard Customization Dialog (reuses drag-and-drop DashboardCustomizerContent)
    if (showCustomizeDialog) {
        AlertDialog(
            onDismissRequest = { showCustomizeDialog = false },
            title = { Text("Customize Dashboard", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 440.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "Show, hide, or drag cards and shortcuts into any order. Hiding never deletes your data.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    DashboardCustomizerContent(
                        prefs = dashboardPrefs,
                        onToggleVisibility = { itemId, visible ->
                            viewModel.updatePreferences { withVisibility(itemId, visible) }
                        },
                        onMoveItem = { fromIndex, toIndex ->
                            viewModel.updatePreferences { withMovedOrder(fromIndex, toIndex) }
                        },
                        onResetToDefault = {
                            viewModel.resetDashboardPreferencesToDefault()
                        }
                    )
                }
            },
            confirmButton = {
                Button(onClick = { showCustomizeDialog = false }) {
                    Text("Done")
                }
            }
        )
    }
}

@Composable
private fun DashboardShortcutCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    testTag: String
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colorScheme.surface,
        border = BorderStroke(1.dp, financeColors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = colorScheme.primary.copy(alpha = 0.14f),
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = "Open $title",
                tint = colorScheme.onSurfaceVariant
            )
        }
    }
}
