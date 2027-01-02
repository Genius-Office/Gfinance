package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.BudgetEntity
import com.example.data.local.TransactionEntity
import com.example.domain.AppLanguage
import com.example.domain.BudgetEvaluator
import com.example.domain.BudgetHistoryItem
import com.example.domain.CurrencyService
import com.example.domain.LanguageService
import com.example.ui.FinanceViewModel
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Locale

private fun formatLocalizedMonthKey(
    monthKey: String,
    pattern: String,
    language: AppLanguage,
    fallback: String
): String {
    return try {
        val parsed = SimpleDateFormat("yyyy-MM", Locale.US).parse(monthKey) ?: return fallback
        LanguageService.formatLocalizedDate(parsed.time, pattern, language)
    } catch (_: Exception) {
        fallback
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BudgetHistoryScreen(
    budget: BudgetEntity,
    viewModel: FinanceViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    DisposableEffect(Unit) {
        viewModel.setDetailedFinancialPageActive(true)
        onDispose {
            viewModel.setDetailedFinancialPageActive(false)
        }
    }

    val transactions by viewModel.transactions.collectAsState()
    val budgets by viewModel.budgets.collectAsState()
    val baseCurrency by viewModel.baseCurrency.collectAsState()
    val currentLanguage by viewModel.currentLanguage.collectAsState()
    val currencySymbol = CurrencyService.getSymbol(baseCurrency)

    val currentBudget = remember(budgets, budget.id) {
        budgets.find { it.id == budget.id } ?: budget
    }

    var selectedTimeFrameMonths by remember { mutableIntStateOf(6) } // 3, 6, 12
    var showEditLimitDialog by remember { mutableStateOf(false) }
    var selectedMonthForTransactions by remember { mutableStateOf<String?>(null) }
    var selectedTxForDetail by remember { mutableStateOf<TransactionEntity?>(null) }

    // Multi-month history for this category & subcategory
    val historyList = remember(transactions, currentBudget, baseCurrency, selectedTimeFrameMonths) {
        BudgetEvaluator.calculateMonthlyHistory(
            transactions = transactions,
            budget = currentBudget,
            baseCurrency = baseCurrency,
            timeFrameMonths = selectedTimeFrameMonths
        )
    }

    val selectedMonthTransactions = remember(transactions, currentBudget, selectedMonthForTransactions) {
        if (selectedMonthForTransactions != null) {
            BudgetEvaluator.getMatchingTransactions(transactions, currentBudget, selectedMonthForTransactions)
        } else emptyList()
    }

    val currentMonthItem = historyList.lastOrNull()
    val currentSpent = currentMonthItem?.spent ?: 0.0
    val currentLimit = currentBudget.monthlyLimit
    val pct = if (currentLimit > 0) ((currentSpent / currentLimit) * 100).toInt() else 0
    val isExceeded = pct >= 100
    val isWarning = pct >= currentBudget.alertThresholdPercent

    // Budget changes & evaluation insights
    val avgSpent = remember(historyList) {
        if (historyList.isNotEmpty()) historyList.map { it.spent }.average() else 0.0
    }
    val avgLimit = remember(historyList) {
        if (historyList.isNotEmpty()) historyList.map { it.limit }.average() else currentLimit
    }

    val darkNavyBlue = Color(0xFF0F172A)
    val animationsEnabled = LocalAnimationsEnabled.current
    val animatedCurrentProgress by animateFloatAsState(
        targetValue = (pct / 100f).coerceIn(0f, 1f),
        animationSpec = if (animationsEnabled) tween(500) else snap(),
        label = "currentBudgetProgress"
    )

    Scaffold(
        containerColor = darkNavyBlue,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                title = {
                    Column {
                        Text(
                            text = if (currentBudget.subcategory.isNotBlank())
                                "${currentBudget.category} • ${currentBudget.subcategory}"
                            else
                                stringResource(R.string.budget_hist_title, currentBudget.category),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.budget_hist_subtitle),
                            style = MaterialTheme.typography.labelSmall,
                            color = SlateGrey400
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("budget_history_back_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            tint = Color.White
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showEditLimitDialog = true },
                        modifier = Modifier.testTag("edit_budget_limit_button")
                    ) {
                        Icon(Icons.Default.Tune, contentDescription = stringResource(R.string.budget_hist_edit_cap_cd), tint = MintAccent)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = darkNavyBlue,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White
                )
            )
        },
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(darkNavyBlue)
                .padding(innerPadding)
                .testTag("budget_history_screen"),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Current Active Month Budget Cap Card
            item {
                val statusPillColor = if (isExceeded) ExpenseRed else if (isWarning) WarningAmber else ForestGreenPrimary
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
                    border = BorderStroke(1.dp, Color(0xFF334155))
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.budget_hist_current_status),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MintAccent,
                                    letterSpacing = 1.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (currentBudget.subcategory.isNotBlank())
                                        stringResource(R.string.budget_hist_specific_sub, currentBudget.subcategory)
                                    else
                                        stringResource(R.string.budget_hist_entire_cat, currentBudget.category),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SlateGrey400
                                )
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            Surface(
                                color = statusPillColor,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = if (isExceeded) stringResource(R.string.budget_hist_over_limit, pct)
                                    else if (isWarning) stringResource(R.string.budget_hist_warning_pct, pct)
                                    else stringResource(R.string.budget_hist_on_track_pct, pct),
                                    color = statusPillColor.contrastingInk(),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(stringResource(R.string.budget_hist_spent_month), color = SlateGrey400, fontSize = 11.sp)
                                Text(
                                    text = CurrencyService.formatDisplayAmount(currentSpent, baseCurrency, withSuffixSlashEquals = true),
                                    color = PureWhite,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Column(horizontalAlignment = Alignment.End) {
                                Text(stringResource(R.string.budget_hist_monthly_limit), color = SlateGrey400, fontSize = 11.sp)
                                Text(
                                    text = CurrencyService.formatDisplayAmount(currentLimit, baseCurrency, withSuffixSlashEquals = true),
                                    color = MintAccent,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        LinearProgressIndicator(
                            progress = { animatedCurrentProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = statusPillColor,
                            trackColor = Color(0xFF0F172A)
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val remaining = (currentLimit - currentSpent).coerceAtLeast(0.0)
                            Text(
                                text = stringResource(
                                    R.string.budget_hist_remaining_val,
                                    CurrencyService.formatDisplayAmount(remaining, baseCurrency, withSuffixSlashEquals = true)
                                ),
                                color = if (isExceeded) ExpenseRed else MintAccent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = stringResource(R.string.budget_hist_threshold_val, currentBudget.alertThresholdPercent),
                                color = SlateGrey400,
                                fontSize = 11.sp
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Button(
                            onClick = { showEditLimitDialog = true },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ForestGreenPrimary,
                                contentColor = PureWhite
                            ),
                            modifier = Modifier.fillMaxWidth().testTag("open_budget_edit_button")
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.budget_hist_adjust_cap), fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }

            // 2. Budget Evaluation & Change Analysis Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
                    border = BorderStroke(1.dp, Color(0xFF334155))
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Insights, contentDescription = null, tint = MintAccent, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.budget_hist_eval_changes),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        val momChange = if (historyList.size >= 2) {
                            val thisM = historyList.last().spent
                            val lastM = historyList[historyList.size - 2].spent
                            thisM - lastM
                        } else 0.0

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xFF0F172A),
                                modifier = Modifier.weight(1f).padding(vertical = 4.dp)
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(stringResource(R.string.budget_hist_avg_spent), fontSize = 10.sp, color = SlateGrey400, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = CurrencyService.formatDisplayAmount(avgSpent, baseCurrency),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = PureWhite
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xFF0F172A),
                                modifier = Modifier.weight(1f).padding(vertical = 4.dp)
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(stringResource(R.string.budget_hist_mom_variance), fontSize = 10.sp, color = SlateGrey400, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = if (momChange >= 0) "+${CurrencyService.formatDisplayAmount(momChange, baseCurrency)}"
                                        else CurrencyService.formatDisplayAmount(momChange, baseCurrency),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (momChange > 0) WarningAmber else ForestGreenLight
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Text(
                            text = if (currentSpent > currentLimit) {
                                stringResource(
                                    R.string.budget_hist_msg_exceeded,
                                    CurrencyService.formatDisplayAmount(currentSpent - currentLimit, baseCurrency)
                                )
                            } else if (currentSpent >= currentLimit * (currentBudget.alertThresholdPercent / 100.0)) {
                                stringResource(R.string.budget_hist_msg_warning, currentBudget.alertThresholdPercent, pct)
                            } else {
                                stringResource(R.string.budget_hist_msg_ok, pct)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFCBD5E1),
                            lineHeight = 16.sp
                        )
                    }
                }
            }

            // 3. Proper Bar Chart with Time Frame Switcher
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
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
                            Text(
                                text = stringResource(R.string.budget_hist_trend_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(end = 6.dp)
                            )

                            // Time frame picker
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                listOf(3 to "3M", 6 to "6M", 12 to "1Y").forEach { (months, label) ->
                                    val isSelected = selectedTimeFrameMonths == months
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (isSelected) ForestGreenPrimary else Color(0xFF0F172A),
                                        border = BorderStroke(1.dp, if (isSelected) ForestGreenPrimary else SlateGrey700),
                                        modifier = Modifier
                                            .clickable { selectedTimeFrameMonths = months }
                                            .testTag("timeframe_$label")
                                    ) {
                                        Text(
                                            text = label,
                                            fontSize = 11.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                            color = PureWhite,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        // Chart Legend
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(modifier = Modifier.size(10.dp).background(ForestGreenLight, RoundedCornerShape(2.dp)))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(stringResource(R.string.budget_hist_within_cap), fontSize = 10.sp, color = SlateGrey400)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(modifier = Modifier.size(10.dp).background(ExpenseRed, RoundedCornerShape(2.dp)))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(stringResource(R.string.budget_hist_exceeded_cap), fontSize = 10.sp, color = SlateGrey400)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(modifier = Modifier.width(14.dp).height(2.dp).background(Color(0xFFE2E8F0)))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(stringResource(R.string.budget_hist_limit_line), fontSize = 10.sp, color = SlateGrey400)
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Proper Bar Chart Canvas
                        ProperBudgetBarChart(
                            history = historyList,
                            currencySymbol = currencySymbol,
                            currentLanguage = currentLanguage,
                            onSelectMonth = { monthKey ->
                                selectedMonthForTransactions = if (selectedMonthForTransactions == monthKey) null else monthKey
                            },
                            selectedMonthKey = selectedMonthForTransactions,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(210.dp)
                                .testTag("budget_bar_chart")
                        )

                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.budget_hist_tap_bar),
                            fontSize = 11.sp,
                            color = SlateGrey400,
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        )
                    }
                }
            }

            // 4. Entries for selected month or historical list
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (selectedMonthForTransactions != null) {
                            val displayMonth = formatLocalizedMonthKey(
                                selectedMonthForTransactions!!,
                                "MMMM yyyy",
                                currentLanguage,
                                selectedMonthForTransactions!!
                            )
                            stringResource(R.string.budget_hist_entries_in, displayMonth)
                        } else {
                            stringResource(R.string.budget_hist_monthly_log, historyList.size)
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.weight(1f, fill = false)
                    )

                    if (selectedMonthForTransactions != null) {
                        TextButton(onClick = { selectedMonthForTransactions = null }) {
                            Text(stringResource(R.string.budget_hist_show_all_months), color = MintAccent, fontSize = 12.sp)
                        }
                    }
                }
            }

            // If a month is selected, show the specific transactions!
            if (selectedMonthForTransactions != null) {
                if (selectedMonthTransactions.isEmpty()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(modifier = Modifier.padding(24.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                Text(stringResource(R.string.budget_hist_no_tx_month), color = SlateGrey400, fontSize = 13.sp)
                            }
                        }
                    }
                } else {
                    items(selectedMonthTransactions, key = { it.id }) { tx ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedTxForDetail = tx },
                            shape = RoundedCornerShape(10.dp),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
                            border = BorderStroke(1.dp, Color(0xFF334155))
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = tx.title,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.5.sp,
                                        color = PureWhite,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    val formattedDate = LanguageService.formatLocalizedDate(tx.dateMillis, "dd MMM yyyy, hh:mm a", currentLanguage)
                                    Text(
                                        text = "${tx.category}${if (tx.subcategory.isNotBlank()) " • ${tx.subcategory}" else ""} • $formattedDate",
                                        fontSize = 11.sp,
                                        color = SlateGrey400,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (tx.notes.isNotBlank()) {
                                        Text(
                                            text = tx.notes,
                                            fontSize = 10.5.sp,
                                            color = SlateGrey400,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Text(
                                    text = "-${CurrencyService.formatDisplayAmount(tx.amount, tx.currency)}",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = ExpenseRed,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            } else {
                // All months list
                items(historyList.reversed(), key = { it.monthKey }) { item ->
                    val localizedMonthName = remember(item.monthKey, item.monthName, currentLanguage) {
                        formatLocalizedMonthKey(item.monthKey, "MMMM yyyy", currentLanguage, item.monthName)
                    }
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedMonthForTransactions = item.monthKey },
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
                        border = BorderStroke(1.dp, Color(0xFF334155))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(localizedMonthName, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color.White)
                                    if (item.transactionCount > 0) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = SlateGrey800
                                        ) {
                                            Text(
                                                text = pluralStringResource(R.plurals.count_entries, item.transactionCount, item.transactionCount),
                                                fontSize = 10.sp,
                                                color = SlateGrey300,
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    stringResource(
                                        R.string.budget_hist_limit_val,
                                        CurrencyService.formatDisplayAmount(item.limit, baseCurrency, withSuffixSlashEquals = true)
                                    ),
                                    color = Color(0xFFCBD5E1),
                                    fontSize = 12.sp
                                )
                            }

                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    stringResource(
                                        R.string.budget_hist_spent_val,
                                        CurrencyService.formatDisplayAmount(item.spent, baseCurrency, withSuffixSlashEquals = true)
                                    ),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = if (item.isWithinBudget) MintAccent else ExpenseRed
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Surface(
                                    color = if (item.isWithinBudget) Color(0xFF064E3B) else ExpenseRed.copy(alpha = 0.2f),
                                    shape = RoundedCornerShape(4.dp)
                                ) {
                                    Text(
                                        text = if (item.isWithinBudget) stringResource(R.string.budget_hist_within_pct, item.utilizationPercent)
                                        else stringResource(R.string.budget_hist_exceeded_pct, item.utilizationPercent),
                                        color = if (item.isWithinBudget) MintAccent else ExpenseRed,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Transaction Detail Dialog when tapping a drill-down row
    selectedTxForDetail?.let { tx ->
        val txDateFormatted = LanguageService.formatLocalizedDate(tx.dateMillis, "dd MMM yyyy, hh:mm a", currentLanguage)
        AlertDialog(
            onDismissRequest = { selectedTxForDetail = null },
            title = {
                Text(
                    text = tx.title.ifBlank { tx.category },
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "-${CurrencyService.format(tx.amount, tx.currency)}",
                        fontWeight = FontWeight.Bold,
                        color = ExpenseRed,
                        fontSize = 16.sp
                    )
                    HorizontalDivider()
                    Text(
                        stringResource(
                            R.string.acc_detail_category_val,
                            "${tx.category}${if (tx.subcategory.isNotBlank()) " • ${tx.subcategory}" else ""}"
                        ),
                        fontSize = 13.sp
                    )
                    Text(stringResource(R.string.acc_detail_date_val, txDateFormatted), fontSize = 13.sp)
                    if (tx.notes.isNotBlank()) {
                        Text(
                            stringResource(R.string.acc_detail_notes_val, tx.notes),
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedTxForDetail = null }) {
                    Text(stringResource(R.string.action_close))
                }
            }
        )
    }

    // Edit Budget Limit Dialog
    if (showEditLimitDialog) {
        var newLimitStr by remember {
            mutableStateOf(
                if (currentLimit % 1.0 == 0.0) {
                    String.format(Locale.US, "%.0f", currentLimit)
                } else {
                    String.format(Locale.US, "%.2f", currentLimit).trimEnd('0').trimEnd('.')
                }
            )
        }
        var newThreshold by remember { mutableIntStateOf(currentBudget.alertThresholdPercent) }
        val budgetTargetLabel = "${currentBudget.category}${if (currentBudget.subcategory.isNotBlank()) " • ${currentBudget.subcategory}" else ""}"

        AlertDialog(
            onDismissRequest = { showEditLimitDialog = false },
            title = {
                Text(
                    text = stringResource(R.string.budget_hist_adjust_cap),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.budget_hist_modify_desc, budgetTargetLabel),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = newLimitStr,
                        onValueChange = { raw ->
                            val filtered = raw.filter { ch -> ch.isDigit() || ch == '.' }
                            val dotIdx = filtered.indexOf('.')
                            newLimitStr = if (dotIdx >= 0) {
                                filtered.substring(0, dotIdx + 1) + filtered.substring(dotIdx + 1).replace(".", "")
                            } else filtered
                        },
                        label = { Text(stringResource(R.string.budget_hist_limit_input, baseCurrency)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(stringResource(R.string.budget_hist_warning_threshold_val, newThreshold), style = MaterialTheme.typography.labelSmall)
                    Slider(
                        value = newThreshold.toFloat(),
                        onValueChange = { newThreshold = it.toInt() },
                        valueRange = 50f..95f,
                        steps = 8
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val newLimit = newLimitStr.toDoubleOrNull() ?: currentLimit
                        if (newLimit > 0) {
                            viewModel.updateBudget(
                                currentBudget.copy(
                                    monthlyLimit = newLimit,
                                    alertThresholdPercent = newThreshold
                                )
                            )
                        }
                        showEditLimitDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreenPrimary,
                        contentColor = PureWhite
                    )
                ) {
                    Text(stringResource(R.string.action_save_changes))
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditLimitDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
fun ProperBudgetBarChart(
    history: List<BudgetHistoryItem>,
    currencySymbol: String,
    onSelectMonth: (String) -> Unit,
    selectedMonthKey: String?,
    modifier: Modifier = Modifier,
    currentLanguage: AppLanguage = AppLanguage.ENGLISH
) {
    if (history.isEmpty()) return

    val density = LocalDensity.current
    val animationsEnabled = LocalAnimationsEnabled.current
    var hasEntered by remember(history.size) { mutableStateOf(!animationsEnabled) }
    LaunchedEffect(history) {
        hasEntered = true
    }
    val barGrowth by animateFloatAsState(
        targetValue = if (hasEntered) 1f else 0f,
        animationSpec = if (animationsEnabled) tween(durationMillis = 550) else snap(),
        label = "budgetBarChartGrowth"
    )

    val latestHistory by rememberUpdatedState(history)
    val latestOnSelectMonth by rememberUpdatedState(onSelectMonth)

    val isDenseMode = history.size > 6
    val labelPaint = remember(density) {
        android.graphics.Paint().apply {
            color = android.graphics.Color.parseColor("#94A3B8")
            textSize = with(density) { 8.5.sp.toPx() }
            textAlign = android.graphics.Paint.Align.RIGHT
            isAntiAlias = true
        }
    }
    val valuePaint = remember(density, isDenseMode) {
        android.graphics.Paint().apply {
            color = android.graphics.Color.WHITE
            textSize = with(density) { (if (isDenseMode) 7.5.sp else 9.sp).toPx() }
            textAlign = android.graphics.Paint.Align.CENTER
            isFakeBoldText = true
            isAntiAlias = true
        }
    }
    val monthLabelPaint = remember(density, isDenseMode) {
        android.graphics.Paint().apply {
            color = android.graphics.Color.parseColor("#CBD5E1")
            textSize = with(density) { (if (isDenseMode) 8.sp else 10.sp).toPx() }
            textAlign = android.graphics.Paint.Align.CENTER
            isAntiAlias = true
        }
    }

    fun formatCompactAmount(value: Double): String {
        val absVal = kotlin.math.abs(value)
        return when {
            absVal >= 1_000_000.0 -> String.format(Locale.US, "%.1fM", value / 1_000_000.0)
            absVal >= 1_000.0 -> {
                val k = value / 1_000.0
                if (absVal >= 10_000.0 || k % 1.0 == 0.0) "${k.toInt()}k"
                else String.format(Locale.US, "%.1fk", k)
            }
            else -> "${value.toInt()}"
        }
    }

    Canvas(
        modifier = modifier.pointerInput(history.size) {
            detectTapGestures { offset ->
                val list = latestHistory
                if (list.isEmpty()) return@detectTapGestures
                val paddingLeftPx = 40.dp.toPx()
                val paddingRightPx = 12.dp.toPx()
                val chartWidth = (size.width - paddingLeftPx - paddingRightPx).coerceAtLeast(1f)
                val slotWidth = chartWidth / list.size
                val relativeX = offset.x - paddingLeftPx
                if (relativeX >= 0f && relativeX <= chartWidth) {
                    val tappedIndex = (relativeX / slotWidth).toInt().coerceIn(0, list.lastIndex)
                    latestOnSelectMonth(list[tappedIndex].monthKey)
                }
            }
        }
    ) {
        val maxVal = history.maxOfOrNull { maxOf(it.limit, it.spent) }?.coerceAtLeast(100.0) ?: 100.0
        val ceilVal = (maxVal * 1.15).coerceAtLeast(100.0)

        val paddingLeft = 40.dp.toPx()
        val paddingRight = 12.dp.toPx()
        val paddingTop = 20.dp.toPx()
        val paddingBottom = 32.dp.toPx()

        val chartWidth = size.width - paddingLeft - paddingRight
        val chartHeight = size.height - paddingTop - paddingBottom

        val count = history.size
        val slotWidth = chartWidth / count
        val barWidth = (slotWidth * 0.48f).coerceIn(8.dp.toPx(), 28.dp.toPx())

        // Grid lines (0%, 50%, 100% of max)
        val gridLevels = listOf(0f, 0.5f, 1.0f)

        gridLevels.forEach { ratio ->
            val y = paddingTop + chartHeight * (1f - ratio)
            drawLine(
                color = Color(0xFF334155).copy(alpha = 0.5f),
                start = Offset(paddingLeft, y),
                end = Offset(size.width - paddingRight, y),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
            )

            val amountLabel = formatCompactAmount(ceilVal * ratio)
            drawContext.canvas.nativeCanvas.drawText(
                amountLabel,
                paddingLeft - 4.dp.toPx(),
                y + 3.dp.toPx(),
                labelPaint
            )
        }

        history.forEachIndexed { idx, item ->
            val slotCenter = paddingLeft + idx * slotWidth + slotWidth / 2f
            val isSelected = selectedMonthKey == item.monthKey

            // Spent bar with animated growth
            val spentRatio = (item.spent / ceilVal).toFloat().coerceIn(0.02f, 1f)
            val spentHeight = (chartHeight * spentRatio * barGrowth).coerceAtLeast(2.dp.toPx())
            val barTop = paddingTop + chartHeight - spentHeight

            val barColor = when {
                !item.isWithinBudget -> Color(0xFFEF4444)
                item.utilizationPercent >= 80 -> Color(0xFFF59E0B)
                else -> Color(0xFF10B981)
            }

            // Highlight background if selected
            if (isSelected) {
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.1f),
                    topLeft = Offset(slotCenter - slotWidth / 2f + 2.dp.toPx(), paddingTop),
                    size = Size(slotWidth - 4.dp.toPx(), chartHeight + 24.dp.toPx()),
                    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                )
            }

            // Spent bar drawing with rounded corners
            drawRoundRect(
                color = barColor,
                topLeft = Offset(slotCenter - barWidth / 2f, barTop),
                size = Size(barWidth, spentHeight),
                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
            )

            // Limit line marker across this slot
            val limitRatio = (item.limit / ceilVal).toFloat().coerceIn(0f, 1f)
            val limitY = paddingTop + chartHeight * (1f - limitRatio)

            drawLine(
                color = Color(0xFFF8FAFC),
                start = Offset(slotCenter - barWidth * 0.85f, limitY),
                end = Offset(slotCenter + barWidth * 0.85f, limitY),
                strokeWidth = 2.5.dp.toPx(),
                cap = androidx.compose.ui.graphics.StrokeCap.Round
            )

            // Abbreviated spent value text above bar (never collides in 1Y mode)
            if (!isDenseMode || isSelected || item.spent > 0.0) {
                val spentText = formatCompactAmount(item.spent)
                if (!isDenseMode || isSelected || idx % 2 == 0) {
                    drawContext.canvas.nativeCanvas.drawText(
                        spentText,
                        slotCenter,
                        (barTop - 4.dp.toPx()).coerceAtLeast(paddingTop + 10.dp.toPx()),
                        valuePaint
                    )
                }
            }

            // Month Label at bottom
            val rawMonth = formatLocalizedMonthKey(item.monthKey, "MMM", currentLanguage, item.monthName.substringBefore(" "))
            val shortMonth = if (isDenseMode) rawMonth.take(1) else rawMonth.take(3)
            drawContext.canvas.nativeCanvas.drawText(
                shortMonth,
                slotCenter,
                size.height - 8.dp.toPx(),
                monthLabelPaint
            )
        }
    }
}
