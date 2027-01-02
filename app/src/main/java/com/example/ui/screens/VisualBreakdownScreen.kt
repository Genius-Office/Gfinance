package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.CurrencyService
import com.example.domain.EvaluatedGroupData
import com.example.domain.GroupExpenseItem
import com.example.domain.LanguageService
import com.example.ui.FinanceViewModel
import com.example.ui.components.EvaluatorGroupSettingsDialog
import com.example.ui.components.parseHexColor
import com.example.ui.theme.*
import java.util.Calendar
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

enum class BreakdownViewType {
    INCOME,
    EXPENSES,
    VISUAL_EVALUATOR
}

data class CategorySlice(
    val category: String,
    val amount: Double,
    val percentage: Float,
    val color: Color
)

// ================= INCOME COLOR PALLETS (PDF Page 1) =================
// 1. Underwater Dream
val UNDERWATER_DREAM_PALETTE = listOf(
    Color(0xFF4C6B7B),
    Color(0xFF9FC6D2),
    Color(0xFFD4E7ED),
    Color(0xFF2563EB),
    Color(0xFF0E7490)
)
// 2. Blue Horizon
val BLUE_HORIZON_PALETTE = listOf(
    Color(0xFFAECBFA),
    Color(0xFF0F172A),
    Color(0xFF1D4ED8),
    Color(0xFF0284C7),
    Color(0xFF1E3A8A)
)
// 3. Royal Symphony
val ROYAL_SYMPHONY_PALETTE = listOf(
    Color(0xFF1D4ED8),
    Color(0xFF3B82F6),
    Color(0xFF93C5FD),
    Color(0xFFE2E8F0),
    Color(0xFFF97316)
)
// Combined curated Income Palette from PDF Page 1
val INCOME_PALETTE = listOf(
    Color(0xFF2563EB), // Underwater Dream Cobalt
    Color(0xFF0E7490), // Underwater Dream Teal
    Color(0xFF0284C7), // Blue Horizon Cerulean
    Color(0xFF3B82F6), // Royal Symphony Azure
    Color(0xFF4C6B7B), // Underwater Dream Slate
    Color(0xFF1D4ED8), // Royal Symphony Deep Cobalt
    Color(0xFFAECBFA), // Blue Horizon Soft Periwinkle
    Color(0xFFF97316), // Royal Symphony Vivid Amber
    Color(0xFF9FC6D2), // Underwater Dream Light Blue
    Color(0xFF1E3A8A), // Blue Horizon Deep Ocean
    Color(0xFF93C5FD)  // Royal Symphony Sky Blue
)

// ================= EXPENSES COLOR PALLETS (PDF Page 2) =================
// 1. Vintage Hues
val VINTAGE_HUES_PALETTE = listOf(
    Color(0xFF2E7287),
    Color(0xFF4592AF),
    Color(0xFFF6F49D),
    Color(0xFFE48244),
    Color(0xFFC0392B)
)
// 2. Crimson Hues
val CRIMSON_HUES_PALETTE = listOf(
    Color(0xFF3B0910),
    Color(0xFF67141E),
    Color(0xFF941B26),
    Color(0xFFC72635)
)
// 3. Autumn Glow
val AUTUMN_GLOW_PALETTE = listOf(
    Color(0xFF780A1F),
    Color(0xFFEBB134),
    Color(0xFFD97324),
    Color(0xFFC63D2B)
)
// Combined curated Expense Palette from PDF Page 2
val EXPENSE_PALETTE = listOf(
    Color(0xFFC0392B), // Vintage Hues Brick Red
    Color(0xFF941B26), // Crimson Hues Red
    Color(0xFFE48244), // Vintage Hues Terracotta
    Color(0xFF2E7287), // Vintage Hues Teal
    Color(0xFFEBB134), // Autumn Glow Amber Gold
    Color(0xFF67141E), // Crimson Hues Maroon
    Color(0xFF4592AF), // Vintage Hues Ocean Blue
    Color(0xFFD97324), // Autumn Glow Warm Orange
    Color(0xFFC63D2B), // Autumn Glow Burnt Red
    Color(0xFFC72635), // Crimson Hues Ruby
    Color(0xFF780A1F), // Autumn Glow Garnet
    Color(0xFFF6F49D)  // Vintage Hues Cream Light
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VisualBreakdownScreen(
    viewModel: FinanceViewModel,
    onBack: () -> Unit,
    onSelectCategory: (String) -> Unit,
    modifier: Modifier = Modifier,
    customTransactions: List<com.example.data.local.TransactionEntity>? = null,
    initialViewType: BreakdownViewType? = null
) {
    BackHandler { onBack() }

    DisposableEffect(Unit) {
        viewModel.setDetailedFinancialPageActive(true)
        onDispose {
            viewModel.setDetailedFinancialPageActive(false)
        }
    }

    val allTransactions by viewModel.transactions.collectAsState()
    val allAccounts by viewModel.accounts.collectAsState()
    val analyticsPeriod by viewModel.analyticsPeriodState.collectAsState()
    val transactions = customTransactions ?: allTransactions
    val baseCurrency by viewModel.baseCurrency.collectAsState()
    val currentLanguage by viewModel.currentLanguage.collectAsState()

    // View toggle: Income on left, Expense in center, Visual Evaluator denoted by an icon on the side of expenses
    var selectedViewType by remember(initialViewType) { mutableStateOf(initialViewType ?: BreakdownViewType.EXPENSES) }

    // Keep analyticsPeriod.typeFilter in sync with Income / Expense view toggle
    LaunchedEffect(selectedViewType) {
        val targetType = when (selectedViewType) {
            BreakdownViewType.INCOME -> "INCOME"
            BreakdownViewType.EXPENSES, BreakdownViewType.VISUAL_EVALUATOR -> "EXPENSE"
        }
        if (analyticsPeriod.typeFilter != targetType) {
            viewModel.updateAnalyticsPeriodState { copy(typeFilter = targetType) }
        }
    }

    val expenseGroups by viewModel.expenseGroups.collectAsState()
    val categoryGroupMap by viewModel.expenseCategoryGroupMap.collectAsState()
    var selectedEvaluatorGroup by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    var showGroupSettingsDialog by remember { mutableStateOf(false) }

    // Clear selectedEvaluatorGroup if that group was deleted or renamed in Group Settings
    LaunchedEffect(expenseGroups, selectedEvaluatorGroup) {
        if (selectedEvaluatorGroup != null &&
            expenseGroups.none { it.name.equals(selectedEvaluatorGroup, ignoreCase = true) }
        ) {
            selectedEvaluatorGroup = null
        }
    }

    // Shared Period state from FinanceViewModel (stays active when opening Category, Sub-category, or Account details!)
    var periodDropdownExpanded by remember { mutableStateOf(false) }
    var useFilteredRecordsOverride by remember { mutableStateOf(false) }
    var showCustomDateDialog by remember { mutableStateOf(false) }

    // Currently exploding/selected category slice
    var selectedCategory by remember { mutableStateOf<String?>(null) }

    // Floating draggable popup offset (starts at top-left corner 0, 0)
    var popupOffsetX by remember { mutableFloatStateOf(0f) }
    var popupOffsetY by remember { mutableFloatStateOf(0f) }

    val filteredRecordsLabel = stringResource(R.string.nav_records)
    val periodDayLabel = stringResource(R.string.label_daily)
    val periodWeekLabel = stringResource(R.string.label_weekly)
    val period3MLabel = stringResource(R.string.deadline_preset_3m)
    val periodYearLabel = stringResource(R.string.label_year)
    val periodCustomLabel = stringResource(R.string.label_custom)
    val otherExpenseLabel = stringResource(R.string.home_other_expense)

    // Header date display string derived directly from shared analyticsPeriod (localized dates)
    val periodDisplayString = remember(analyticsPeriod, useFilteredRecordsOverride, currentLanguage, filteredRecordsLabel) {
        if (useFilteredRecordsOverride) {
            filteredRecordsLabel
        } else {
            val (start, end) = analyticsPeriod.resolveBounds()
            when (analyticsPeriod.kind) {
                com.example.domain.AnalyticsPeriodKind.DAY ->
                    LanguageService.formatLocalizedDate(start, "d MMM yyyy", currentLanguage)
                com.example.domain.AnalyticsPeriodKind.WEEK ->
                    "${LanguageService.formatLocalizedDate(start, "d MMM yyyy", currentLanguage)} – ${LanguageService.formatLocalizedDate(end, "d MMM yyyy", currentLanguage)}"
                com.example.domain.AnalyticsPeriodKind.MONTH ->
                    LanguageService.formatLocalizedDate(start, "MMMM yyyy", currentLanguage)
                com.example.domain.AnalyticsPeriodKind.LAST_3_MONTHS ->
                    "${LanguageService.formatLocalizedDate(start, "d MMM yyyy", currentLanguage)} – ${LanguageService.formatLocalizedDate(end, "d MMM yyyy", currentLanguage)}"
                com.example.domain.AnalyticsPeriodKind.YEAR ->
                    LanguageService.formatLocalizedDate(start, "yyyy", currentLanguage)
                com.example.domain.AnalyticsPeriodKind.CUSTOM ->
                    "${LanguageService.formatLocalizedDate(start, "d MMM yyyy", currentLanguage)} – ${LanguageService.formatLocalizedDate(end, "d MMM yyyy", currentLanguage)}"
            }
        }
    }

    val periodBannerString = remember(
        analyticsPeriod,
        useFilteredRecordsOverride,
        currentLanguage,
        filteredRecordsLabel,
        periodDayLabel,
        periodWeekLabel,
        period3MLabel,
        periodYearLabel,
        periodCustomLabel
    ) {
        if (useFilteredRecordsOverride) {
            filteredRecordsLabel
        } else {
            val (start, end) = analyticsPeriod.resolveBounds()
            val startDmy = LanguageService.formatLocalizedDate(start, "d MMM yyyy", currentLanguage)
            val endDmy = LanguageService.formatLocalizedDate(end, "d MMM yyyy", currentLanguage)
            when (analyticsPeriod.kind) {
                com.example.domain.AnalyticsPeriodKind.DAY -> "$periodDayLabel: $startDmy"
                com.example.domain.AnalyticsPeriodKind.WEEK -> "$periodWeekLabel: $startDmy – $endDmy"
                com.example.domain.AnalyticsPeriodKind.MONTH -> "${LanguageService.formatLocalizedDate(start, "MMMM yyyy", currentLanguage)}: $startDmy – $endDmy"
                com.example.domain.AnalyticsPeriodKind.LAST_3_MONTHS -> "$period3MLabel: $startDmy – $endDmy"
                com.example.domain.AnalyticsPeriodKind.YEAR -> "$periodYearLabel ${LanguageService.formatLocalizedDate(start, "yyyy", currentLanguage)}: $startDmy – $endDmy"
                com.example.domain.AnalyticsPeriodKind.CUSTOM -> "$periodCustomLabel: $startDmy – $endDmy"
            }
        }
    }

    // Filter transactions strictly according to shared analyticsPeriod (exact bounds + active account filter)
    val periodTransactions = remember(customTransactions, allTransactions, analyticsPeriod, useFilteredRecordsOverride) {
        if (useFilteredRecordsOverride && customTransactions != null) {
            customTransactions
        } else {
            analyticsPeriod.filterTransactions(allTransactions, overrideTypeFilter = null)
        }
    }

    // Totals for the active period
    val totalIncome = remember(periodTransactions, baseCurrency) {
        periodTransactions.filter { it.type.equals("INCOME", ignoreCase = true) }
            .sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
    }

    val totalExpenses = remember(periodTransactions, baseCurrency) {
        periodTransactions.filter {
            it.type.equals("EXPENSE", ignoreCase = true) ||
                    (!it.type.equals("INCOME", ignoreCase = true) && !it.type.equals("TRANSFER", ignoreCase = true))
        }.sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
    }

    val netBalance = totalIncome - totalExpenses

    // Group evaluation for Visual Evaluator based on real entries filled
    val evaluatedGroups = remember(periodTransactions, baseCurrency, expenseGroups, categoryGroupMap) {
        val expenseTx = periodTransactions.filter {
            it.type.equals("EXPENSE", ignoreCase = true) ||
                    (!it.type.equals("INCOME", ignoreCase = true) && !it.type.equals("TRANSFER", ignoreCase = true))
        }
        val totalExp = expenseTx.sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
        val effTotalExp = if (totalExp > 0) totalExp else 1.0

        val groupedTx = expenseTx.groupBy { tx ->
            val cat = tx.category.trim()
            val sub = tx.subcategory.trim()
            categoryGroupMap[cat]
                ?: categoryGroupMap[sub]
                ?: "Essentials"
        }

        expenseGroups.map { group ->
            val groupTxs = groupedTx[group.name] ?: emptyList()
            val groupAmount = groupTxs.sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
            val percentageOfTotal = ((groupAmount / effTotalExp) * 100).toFloat()

            val effGroupAmount = if (groupAmount > 0) groupAmount else 1.0
            val expenseItems = groupTxs.groupBy { it.category.ifBlank { otherExpenseLabel } }
                .map { (cat, txList) ->
                    val catAmount = txList.sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
                    GroupExpenseItem(
                        category = cat,
                        amount = catAmount,
                        percentageOfGroup = ((catAmount / effGroupAmount) * 100).toFloat(),
                        percentageOfTotalExpenses = ((catAmount / effTotalExp) * 100).toFloat(),
                        transactionCount = txList.size
                    )
                }
                .sortedByDescending { it.amount }

            EvaluatedGroupData(
                group = group,
                totalAmount = groupAmount,
                percentageOfTotalExpenses = percentageOfTotal,
                expenses = expenseItems
            )
        }
    }

    // Slices for the active view type (Income, Expenses or Visual Evaluator) evaluated from entries made
    val categoryTotals = remember(
        periodTransactions,
        baseCurrency,
        selectedViewType,
        totalExpenses,
        totalIncome,
        evaluatedGroups,
        selectedEvaluatorGroup
    ) {
        if (selectedViewType == BreakdownViewType.VISUAL_EVALUATOR) {
            if (selectedEvaluatorGroup == null) {
                // Only emit non-zero groups so zero-expense periods cleanly display the empty state (no hollow ring!)
                val nonZeroGroups = evaluatedGroups.filter { it.totalAmount > 0 }
                val sortedGroups = nonZeroGroups.sortedByDescending { it.percentageOfTotalExpenses }
                sortedGroups.mapIndexed { idx, evGroup ->
                    CategorySlice(
                        category = evGroup.group.name,
                        amount = evGroup.totalAmount,
                        percentage = evGroup.percentageOfTotalExpenses,
                        color = ChartColorPalettes.getRankedExpenseColor(idx)
                    )
                }
            } else {
                // Slices represent each individual expense inside the selected group ranked by percentage
                val activeGrp = evaluatedGroups.find { it.group.name.equals(selectedEvaluatorGroup, ignoreCase = true) }
                val sortedExpenses = (activeGrp?.expenses ?: emptyList()).sortedByDescending { it.percentageOfGroup }
                sortedExpenses.mapIndexed { idx, item ->
                    CategorySlice(
                        category = item.category,
                        amount = item.amount,
                        percentage = item.percentageOfGroup,
                        color = ChartColorPalettes.getRankedExpenseColor(idx)
                    )
                }
            }
        } else {
            val totalAmount = when (selectedViewType) {
                BreakdownViewType.EXPENSES -> totalExpenses
                BreakdownViewType.INCOME -> totalIncome
                else -> totalExpenses
            }
            val effTotal = if (totalAmount > 0) totalAmount else 1.0

            val filtered = if (selectedViewType == BreakdownViewType.EXPENSES) {
                periodTransactions.filter {
                    it.type.equals("EXPENSE", ignoreCase = true) ||
                            (!it.type.equals("INCOME", ignoreCase = true) && !it.type.equals("TRANSFER", ignoreCase = true))
                }
            } else {
                periodTransactions.filter { it.type.equals("INCOME", ignoreCase = true) }
            }

            val isIncome = selectedViewType == BreakdownViewType.INCOME
            val sortedList = filtered.groupBy { it.category.ifBlank { otherExpenseLabel } }
                .mapValues { entry ->
                    entry.value.sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
                }
                .toList()
                .sortedByDescending { it.second }

            sortedList.mapIndexed { idx, pair ->
                CategorySlice(
                    category = pair.first,
                    amount = pair.second,
                    percentage = ((pair.second / effTotal) * 100).toFloat(),
                    color = if (isIncome) {
                        ChartColorPalettes.getColorForCategory(
                            name = pair.first,
                            isIncome = true
                        )
                    } else {
                        ChartColorPalettes.getRankedExpenseColor(idx)
                    }
                )
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF1E1E24))
    ) {
        TopAppBar(
            windowInsets = WindowInsets(0.dp),
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Month/Date Navigator with dropdown directly on the month: < [ Month ▾ ] >
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.weight(1f).padding(end = 6.dp)
                    ) {
                        IconButton(
                            onClick = {
                                useFilteredRecordsOverride = false
                                viewModel.stepAnalyticsPeriod(-1)
                                selectedCategory = null
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.ChevronLeft, contentDescription = stringResource(R.string.acc_detail_prev_period), tint = Color.White, modifier = Modifier.size(20.dp))
                        }

                        Box(modifier = Modifier.weight(1f, fill = false)) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xFF2A2A35),
                                border = BorderStroke(1.dp, MintAccent.copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .clickable { periodDropdownExpanded = true }
                                    .testTag("breakdown_period_dropdown_button")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                ) {
                                    Icon(
                                        Icons.Default.CalendarToday,
                                        contentDescription = null,
                                        tint = MintAccent,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = periodDisplayString,
                                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 12.5.sp),
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Spacer(modifier = Modifier.width(2.dp))
                                    Icon(
                                        Icons.Default.ArrowDropDown,
                                        contentDescription = stringResource(R.string.budget_period_options_cd),
                                        tint = MintAccent,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }

                            DropdownMenu(
                                expanded = periodDropdownExpanded,
                                onDismissRequest = { periodDropdownExpanded = false }
                            ) {
                                com.example.domain.AnalyticsPeriodKind.entries.forEach { kind ->
                                    val isSelected = !useFilteredRecordsOverride && analyticsPeriod.kind == kind
                                    val kindLabel = when (kind) {
                                        com.example.domain.AnalyticsPeriodKind.DAY -> stringResource(R.string.label_daily)
                                        com.example.domain.AnalyticsPeriodKind.WEEK -> stringResource(R.string.label_weekly)
                                        com.example.domain.AnalyticsPeriodKind.MONTH -> stringResource(R.string.label_month)
                                        com.example.domain.AnalyticsPeriodKind.LAST_3_MONTHS -> stringResource(R.string.deadline_preset_3m)
                                        com.example.domain.AnalyticsPeriodKind.YEAR -> stringResource(R.string.label_year)
                                        com.example.domain.AnalyticsPeriodKind.CUSTOM -> stringResource(R.string.budget_custom_date_range)
                                    }
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = kindLabel,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Unspecified
                                            )
                                        },
                                        leadingIcon = {
                                            if (isSelected) {
                                                Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                            } else {
                                                Spacer(modifier = Modifier.size(16.dp))
                                            }
                                        },
                                        onClick = {
                                            useFilteredRecordsOverride = false
                                            periodDropdownExpanded = false
                                            selectedCategory = null
                                            if (kind == com.example.domain.AnalyticsPeriodKind.CUSTOM) {
                                                viewModel.updateAnalyticsPeriodState { copy(kind = com.example.domain.AnalyticsPeriodKind.CUSTOM) }
                                                showCustomDateDialog = true
                                            } else {
                                                viewModel.setAnalyticsPeriodKind(kind)
                                            }
                                        },
                                        modifier = Modifier.testTag("breakdown_period_${kind.name.lowercase(Locale.ROOT)}")
                                    )
                                }
                                if (customTransactions != null) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = filteredRecordsLabel,
                                                fontWeight = if (useFilteredRecordsOverride) FontWeight.Bold else FontWeight.Normal,
                                                color = if (useFilteredRecordsOverride) MaterialTheme.colorScheme.primary else Color.Unspecified
                                            )
                                        },
                                        onClick = {
                                            useFilteredRecordsOverride = true
                                            periodDropdownExpanded = false
                                            selectedCategory = null
                                        }
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = {
                                useFilteredRecordsOverride = false
                                viewModel.stepAnalyticsPeriod(1)
                                selectedCategory = null
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.ChevronRight, contentDescription = stringResource(R.string.acc_detail_next_period), tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                    }

                    // Entries Count Badge on right
                    Surface(
                        color = MintAccent.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "${periodTransactions.size}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MintAccent,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                        )
                    }
                }
            },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back), tint = Color.White)
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = Color(0xFF1E1E24)
            )
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF1E1E24)) // Dark sleek background
                .testTag("visual_breakdown_screen"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Active Period & Account Filter Banner (stays consistent into every detail screen!)
            item(key = "breakdown_period_and_account_banner") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        color = Color(0xFF252836),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MintAccent.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth().testTag("breakdown_active_period_banner")
                    ) {
                        Text(
                            text = periodBannerString,
                            color = MintAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                    if (allAccounts.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = analyticsPeriod.accountFilterId == null,
                                onClick = { viewModel.updateAnalyticsPeriodState { copy(accountFilterId = null) } },
                                label = { Text(stringResource(R.string.visual_all_accounts), fontSize = 11.sp, maxLines = 1) }
                            )
                            allAccounts.filter { !it.isHidden }.forEach { acc ->
                                FilterChip(
                                    selected = analyticsPeriod.accountFilterId == acc.id,
                                    onClick = {
                                        viewModel.updateAnalyticsPeriodState {
                                            copy(accountFilterId = if (accountFilterId == acc.id) null else acc.id)
                                        }
                                    },
                                    label = { Text(acc.name, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                )
                            }
                        }
                    }
                }
            }

            // Interactive Custom Date Range Bar (When Custom is selected)
            if (!useFilteredRecordsOverride && analyticsPeriod.kind == com.example.domain.AnalyticsPeriodKind.CUSTOM) {
                item {
                    val startStr = LanguageService.formatLocalizedDate(analyticsPeriod.customStartMillis, "d MMM yyyy", currentLanguage)
                    val endStr = LanguageService.formatLocalizedDate(analyticsPeriod.customEndMillis, "d MMM yyyy", currentLanguage)

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFF2A2A35),
                        border = BorderStroke(1.dp, MintAccent.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("breakdown_custom_date_range_bar")
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.budget_custom_eval_range),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MintAccent,
                                    letterSpacing = 0.5.sp
                                )
                                TextButton(
                                    onClick = { showCustomDateDialog = true },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.height(28.dp).testTag("breakdown_change_custom_dates_button")
                                ) {
                                    Icon(Icons.Default.EditCalendar, contentDescription = null, tint = MintAccent, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(stringResource(R.string.budget_pick_range), color = MintAccent, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // First date picker trigger
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color(0xFF1E1E24),
                                    border = BorderStroke(1.dp, Color(0xFF3F3F4E)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable {
                                            val c = Calendar.getInstance().apply { timeInMillis = analyticsPeriod.customStartMillis }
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
                                                    viewModel.setAnalyticsCustomRange(newC.timeInMillis, analyticsPeriod.customEndMillis)
                                                },
                                                c.get(Calendar.YEAR),
                                                c.get(Calendar.MONTH),
                                                c.get(Calendar.DAY_OF_MONTH)
                                            ).show()
                                        }
                                        .testTag("breakdown_pick_first_date_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(Icons.Default.CalendarToday, contentDescription = null, tint = MintAccent, modifier = Modifier.size(14.dp))
                                        Column {
                                            Text(stringResource(R.string.budget_first_date), fontSize = 8.5.sp, color = SlateGrey400, fontWeight = FontWeight.Bold)
                                            Text(startStr, fontSize = 11.5.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }

                                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = SlateGrey400, modifier = Modifier.size(16.dp))

                                // End date picker trigger
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color(0xFF1E1E24),
                                    border = BorderStroke(1.dp, Color(0xFF3F3F4E)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable {
                                            val c = Calendar.getInstance().apply { timeInMillis = analyticsPeriod.customEndMillis }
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
                                                    viewModel.setAnalyticsCustomRange(analyticsPeriod.customStartMillis, newC.timeInMillis)
                                                },
                                                c.get(Calendar.YEAR),
                                                c.get(Calendar.MONTH),
                                                c.get(Calendar.DAY_OF_MONTH)
                                            ).show()
                                        }
                                        .testTag("breakdown_pick_end_date_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(Icons.Default.Event, contentDescription = null, tint = MintAccent, modifier = Modifier.size(14.dp))
                                        Column {
                                            Text(stringResource(R.string.budget_end_date), fontSize = 8.5.sp, color = SlateGrey400, fontWeight = FontWeight.Bold)
                                            Text(endStr, fontSize = 11.5.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            // View Switcher: [ Income ]  [ Expenses ]  [ "visual icon" ]
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF2A2A35))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // 1. Income Tab
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(9.dp))
                            .clickable {
                                selectedViewType = BreakdownViewType.INCOME
                                selectedCategory = null
                                selectedEvaluatorGroup = null
                                popupOffsetX = 0f
                                popupOffsetY = 0f
                            }
                            .testTag("income_segment_tab"),
                        color = if (selectedViewType == BreakdownViewType.INCOME) Color(0xFF10B981).copy(alpha = 0.25f) else Color.Transparent,
                        border = if (selectedViewType == BreakdownViewType.INCOME) androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF10B981)) else null,
                        shape = RoundedCornerShape(9.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.TrendingUp,
                                contentDescription = null,
                                tint = if (selectedViewType == BreakdownViewType.INCOME) Color(0xFFA7F3D0) else Color.LightGray,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.type_income),
                                color = if (selectedViewType == BreakdownViewType.INCOME) Color.White else Color.LightGray,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // 2. Expenses Tab
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(9.dp))
                            .clickable {
                                selectedViewType = BreakdownViewType.EXPENSES
                                selectedCategory = null
                                selectedEvaluatorGroup = null
                                popupOffsetX = 0f
                                popupOffsetY = 0f
                            }
                            .testTag("expenses_segment_tab"),
                        color = if (selectedViewType == BreakdownViewType.EXPENSES) Color(0xFFEF5350).copy(alpha = 0.25f) else Color.Transparent,
                        border = if (selectedViewType == BreakdownViewType.EXPENSES) androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFEF5350)) else null,
                        shape = RoundedCornerShape(9.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.TrendingDown,
                                contentDescription = null,
                                tint = if (selectedViewType == BreakdownViewType.EXPENSES) Color(0xFFFF8A80) else Color.LightGray,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.type_expense),
                                color = if (selectedViewType == BreakdownViewType.EXPENSES) Color.White else Color.LightGray,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // 3. Visual Evaluator denoted by an icon on the side of expenses
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .clickable {
                                selectedViewType = BreakdownViewType.VISUAL_EVALUATOR
                                selectedCategory = null
                                selectedEvaluatorGroup = null
                                popupOffsetX = 0f
                                popupOffsetY = 0f
                            }
                            .testTag("visual_evaluator_icon_tab"),
                        color = if (selectedViewType == BreakdownViewType.VISUAL_EVALUATOR) Color(0xFF8B5CF6).copy(alpha = 0.35f) else Color.Transparent,
                        border = if (selectedViewType == BreakdownViewType.VISUAL_EVALUATOR) androidx.compose.foundation.BorderStroke(1.2.dp, Color(0xFFA78BFA)) else null,
                        shape = RoundedCornerShape(9.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.Insights,
                                contentDescription = stringResource(R.string.visual_title),
                                tint = if (selectedViewType == BreakdownViewType.VISUAL_EVALUATOR) Color(0xFFDDD6FE) else Color.LightGray,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }

            // Summary Financial Metrics Strip or Visual Evaluator Header Strip
            if (selectedViewType == BreakdownViewType.VISUAL_EVALUATOR) {
                // Visual Evaluator Portal Description Card & Metrics
                item {
                    Surface(
                        color = Color(0xFF262632),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("visual_evaluator_portal_card")
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Surface(
                                        color = Color(0xFF8B5CF6).copy(alpha = 0.25f),
                                        shape = CircleShape,
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                Icons.Default.Insights,
                                                contentDescription = null,
                                                tint = Color(0xFFC4B5FD),
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text(
                                            text = stringResource(R.string.visual_title),
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.5.sp
                                        )
                                        Text(
                                            text = stringResource(R.string.visual_subtitle),
                                            color = Color(0xFFA78BFA),
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 10.5.sp
                                        )
                                    }
                                }

                                // Small icon for group settings as requested
                                IconButton(
                                    onClick = { showGroupSettingsDialog = true },
                                    modifier = Modifier
                                        .background(Color(0xFF323242), CircleShape)
                                        .size(32.dp)
                                        .testTag("evaluator_group_settings_button")
                                ) {
                                    Icon(
                                        Icons.Default.Tune,
                                        contentDescription = stringResource(R.string.eval_groups_title),
                                        tint = Color(0xFFDDD6FE),
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            if (com.example.domain.LocalAppMode.current == com.example.domain.AppMode.LEARNER) {
                                Text(
                                    text = stringResource(R.string.eval_groups_manage_hint),
                                    color = Color.LightGray,
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(stringResource(R.string.visual_total_evaluated), style = MaterialTheme.typography.labelSmall, color = Color.LightGray, fontSize = 10.sp)
                                    Text(
                                        text = CurrencyService.formatDisplayAmount(totalExpenses, baseCurrency, withSuffixSlashEquals = true),
                                        color = Color(0xFFFF8A80),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.5.sp
                                    )
                                }

                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = if (selectedEvaluatorGroup != null) stringResource(R.string.visual_focus_group) else stringResource(R.string.visual_status),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.LightGray,
                                        fontSize = 10.sp
                                    )
                                    Text(
                                        text = if (selectedEvaluatorGroup != null) selectedEvaluatorGroup!! else stringResource(R.string.visual_active_groups, evaluatedGroups.count { it.totalAmount > 0 }),
                                        color = Color(0xFFC4B5FD),
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.5.sp
                                    )
                                }
                            }
                        }
                    }
                }

                // Group selector horizontal pills
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (selectedEvaluatorGroup == null) Color(0xFF8B5CF6).copy(alpha = 0.35f) else Color(0xFF262632),
                            border = if (selectedEvaluatorGroup == null) androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFA78BFA)) else null,
                            modifier = Modifier
                                .clickable {
                                    selectedEvaluatorGroup = null
                                    selectedCategory = null
                                }
                                .testTag("evaluator_chip_all_groups")
                        ) {
                            Text(
                                text = stringResource(R.string.visual_all_groups),
                                color = Color.White,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }

                        val sortedGroupsForChips = evaluatedGroups.sortedByDescending { it.percentageOfTotalExpenses }
                        sortedGroupsForChips.forEachIndexed { rankIdx, grpData ->
                            val isSelected = grpData.group.name.equals(selectedEvaluatorGroup, ignoreCase = true)
                            val grpColor = ChartColorPalettes.getRankedExpenseColor(rankIdx)
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (isSelected) grpColor.copy(alpha = 0.3f) else Color(0xFF262632),
                                border = if (isSelected) androidx.compose.foundation.BorderStroke(1.dp, grpColor) else null,
                                modifier = Modifier
                                    .clickable {
                                        selectedEvaluatorGroup = if (isSelected) null else grpData.group.name
                                        selectedCategory = null
                                    }
                                    .testTag("evaluator_chip_${grpData.group.name}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(modifier = Modifier.size(7.dp).background(grpColor, CircleShape))
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = "${grpData.group.name} (${grpData.percentageOfTotalExpenses.roundToInt()}%)",
                                        color = Color.White,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                // Summary Financial Metrics Strip: Income on left, Net Balance in center, Expenses on right
                item {
                    val useSlash = CurrencyService.isTshCurrency(baseCurrency)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF262630))
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Left: Income
                        Column(
                            horizontalAlignment = Alignment.Start,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = stringResource(R.string.home_total_income),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.LightGray,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = CurrencyService.formatDisplayAmount(
                                    totalIncome,
                                    baseCurrency,
                                    withSuffixSlashEquals = useSlash
                                ),
                                color = Color(0xFFA7F3D0),
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Center: Net Balance
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = stringResource(R.string.visual_net_balance),
                                style = MaterialTheme.typography.labelSmall,
                                color = SlateGrey400,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = (if (netBalance >= 0) "+" else "") + CurrencyService.formatDisplayAmount(netBalance, baseCurrency, withSuffixSlashEquals = useSlash),
                                color = if (netBalance >= 0) MintAccent else ExpenseRedDarkSurface,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Right: Expenses
                        Column(
                            horizontalAlignment = Alignment.End,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = stringResource(R.string.visual_total_expenses),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.LightGray,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = CurrencyService.formatDisplayAmount(
                                    totalExpenses,
                                    baseCurrency,
                                    withSuffixSlashEquals = useSlash
                                ),
                                color = Color(0xFFFF8A80),
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // High-Fidelity Pie Chart with Interactive Slice Explosion and In-Chart Popup
            item {
                var pieBoxSize by remember { mutableStateOf(IntSize.Zero) }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(320.dp)
                        .padding(4.dp)
                        .onSizeChanged { pieBoxSize = it },
                    contentAlignment = Alignment.Center
                ) {
                    if (categoryTotals.isEmpty()) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                Icons.Default.PieChartOutline,
                                contentDescription = null,
                                tint = SlateGrey400,
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = when (selectedViewType) {
                                    BreakdownViewType.VISUAL_EVALUATOR -> stringResource(R.string.visual_no_expenses_eval, periodDisplayString)
                                    BreakdownViewType.EXPENSES -> stringResource(R.string.visual_no_expenses_logged, periodDisplayString)
                                    BreakdownViewType.INCOME -> stringResource(R.string.visual_no_income_logged, periodDisplayString)
                                },
                                color = Color.LightGray,
                                fontSize = 13.sp
                            )
                        }
                    } else {
                        val activeChartTotal = when (selectedViewType) {
                            BreakdownViewType.INCOME -> totalIncome
                            BreakdownViewType.EXPENSES -> totalExpenses
                            BreakdownViewType.VISUAL_EVALUATOR -> {
                                if (selectedEvaluatorGroup != null) {
                                    evaluatedGroups.find {
                                        it.group.name.equals(selectedEvaluatorGroup, ignoreCase = true)
                                    }?.totalAmount ?: 0.0
                                } else {
                                    totalExpenses
                                }
                            }
                        }
                        val donutTotalLabel = CurrencyService.formatDisplayAmount(
                            activeChartTotal,
                            baseCurrency,
                            withSuffixSlashEquals = false
                        )
                        val donutPeriodLabel = if (selectedViewType == BreakdownViewType.VISUAL_EVALUATOR && selectedEvaluatorGroup != null) {
                            selectedEvaluatorGroup!!
                        } else {
                            periodDisplayString
                        }
                        InteractiveLeaderPieChart(
                            slices = categoryTotals,
                            selectedCategory = selectedCategory,
                            onSelectSlice = { cat ->
                                if (selectedViewType == BreakdownViewType.VISUAL_EVALUATOR) {
                                    if (selectedEvaluatorGroup == null) {
                                        selectedEvaluatorGroup = cat
                                        selectedCategory = null
                                    } else {
                                        if (selectedCategory != cat) {
                                            selectedCategory = cat
                                            popupOffsetX = 0f
                                            popupOffsetY = 0f
                                        } else {
                                            selectedCategory = null
                                        }
                                    }
                                } else {
                                    if (selectedCategory != cat) {
                                        selectedCategory = cat
                                        popupOffsetX = 0f
                                        popupOffsetY = 0f
                                    } else {
                                        selectedCategory = null
                                    }
                                }
                            },
                            centerTotalLabel = donutTotalLabel,
                            centerPeriodLabel = donutPeriodLabel,
                            modifier = Modifier.fillMaxSize()
                        )

                        // Floating Draggable Top-Left Popup with smooth AnimatedVisibility & readable contrast
                        val currentActiveSlice = categoryTotals.find { it.category == selectedCategory }
                        var cachedPopupSlice by remember { mutableStateOf(currentActiveSlice) }
                        LaunchedEffect(currentActiveSlice) {
                            if (currentActiveSlice != null) cachedPopupSlice = currentActiveSlice
                        }
                        val animationsEnabled = LocalAnimationsEnabled.current
                        androidx.compose.animation.AnimatedVisibility(
                            visible = currentActiveSlice != null,
                            enter = if (animationsEnabled) fadeIn() + scaleIn(initialScale = 0.88f) else fadeIn(tween(0)),
                            exit = if (animationsEnabled) fadeOut() + scaleOut(targetScale = 0.88f) else fadeOut(tween(0)),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(start = 6.dp, top = 6.dp)
                                .offset { IntOffset(popupOffsetX.roundToInt(), popupOffsetY.roundToInt()) }
                        ) {
                            val activeSlice = cachedPopupSlice ?: return@AnimatedVisibility
                            val readableSliceAccent = activeSlice.color.ensureDarkSurfaceReadable()
                            val detailsButtonInk = activeSlice.color.contrastingInk()
                            Surface(
                                color = Color(0xFF1B1B22).copy(alpha = 0.96f),
                                shape = RoundedCornerShape(12.dp),
                                shadowElevation = 8.dp,
                                border = androidx.compose.foundation.BorderStroke(1.5.dp, readableSliceAccent),
                                modifier = Modifier
                                    .pointerInput(selectedCategory, pieBoxSize) {
                                        detectDragGestures { change, dragAmount ->
                                            change.consume()
                                            val maxX = (pieBoxSize.width - 160.dp.toPx()).coerceAtLeast(0f)
                                            val maxY = (pieBoxSize.height - 110.dp.toPx()).coerceAtLeast(0f)
                                            popupOffsetX = (popupOffsetX + dragAmount.x).coerceIn(0f, maxX)
                                            popupOffsetY = (popupOffsetY + dragAmount.y).coerceIn(0f, maxY)
                                        }
                                    }
                                    .widthIn(min = 125.dp, max = 160.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    // Header with drag indicator and close action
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
                                                Icons.Default.DragIndicator,
                                                contentDescription = stringResource(R.string.visual_drag_float),
                                                tint = SlateGrey400,
                                                modifier = Modifier.size(12.dp)
                                            )
                                            Spacer(modifier = Modifier.width(3.dp))
                                            Box(modifier = Modifier.size(6.dp).background(activeSlice.color, CircleShape))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = activeSlice.category,
                                                color = Color.White,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 11.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(
                                            onClick = { selectedCategory = null },
                                            modifier = Modifier.size(22.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Close,
                                                contentDescription = stringResource(R.string.action_close),
                                                tint = SlateGrey300,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(4.dp))

                                    Text(
                                        text = CurrencyService.formatDisplayAmount(activeSlice.amount, baseCurrency, withSuffixSlashEquals = true),
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )

                                    Text(
                                        text = "${String.format(Locale.US, "%.1f", activeSlice.percentage)}%",
                                        color = readableSliceAccent,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )

                                    Spacer(modifier = Modifier.height(6.dp))

                                    Button(
                                        onClick = { onSelectCategory(activeSlice.category) },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = activeSlice.color,
                                            contentColor = detailsButtonInk
                                        ),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(28.dp)
                                    ) {
                                        Text(stringResource(R.string.visual_details), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = detailsButtonInk)
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Icon(
                                            Icons.AutoMirrored.Filled.ArrowForward,
                                            contentDescription = null,
                                            tint = detailsButtonInk,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Categories / Visual Evaluator Groups & Sub-breakdown List
            if (selectedViewType == BreakdownViewType.VISUAL_EVALUATOR) {
                if (selectedEvaluatorGroup == null) {
                    // All Groups Overview Cards
                    val sortedGroups = evaluatedGroups.sortedByDescending { it.percentageOfTotalExpenses }
                    items(sortedGroups, key = { it.group.name }) { grpData ->
                        val grpRankIdx = sortedGroups.indexOfFirst { it.group.name.equals(grpData.group.name, ignoreCase = true) }
                        val grpColor = if (grpRankIdx >= 0) ChartColorPalettes.getRankedExpenseColor(grpRankIdx) else parseHexColor(grpData.group.colorHex)
                        val readableGrpColor = grpColor.ensureDarkSurfaceReadable()
                        Surface(
                            color = Color(0xFF272732),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedEvaluatorGroup = grpData.group.name
                                    selectedCategory = null
                                }
                                .testTag("group_overview_card_${grpData.group.name}")
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                                    ) {
                                        Box(modifier = Modifier.size(10.dp).background(grpColor, CircleShape))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = grpData.group.name,
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = CurrencyService.formatDisplayAmount(grpData.totalAmount, baseCurrency, withSuffixSlashEquals = true),
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Surface(
                                            color = grpColor,
                                            shape = RoundedCornerShape(4.dp)
                                        ) {
                                            Text(
                                                text = "${grpData.percentageOfTotalExpenses.roundToInt()}%",
                                                color = grpColor.contrastingInk(),
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp)
                                            )
                                        }
                                    }
                                }

                                if (grpData.group.description.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = grpData.group.description,
                                        color = SlateGrey300,
                                        fontSize = 11.sp
                                    )
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (grpData.expenses.isNotEmpty()) {
                                            "${stringResource(R.string.type_expenses)}: " + grpData.expenses.take(3).joinToString(", ") { "${it.category} (${it.percentageOfGroup.roundToInt()}%)" } +
                                                    if (grpData.expenses.size > 3) " ${stringResource(R.string.visual_more_items, grpData.expenses.size - 3)}" else ""
                                        } else {
                                            stringResource(R.string.visual_no_group_expenses)
                                        },
                                        color = SlateGrey400,
                                        fontSize = 10.5.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )

                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(stringResource(R.string.visual_view_breakdown), color = readableGrpColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = readableGrpColor, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // A specific group is selected! Show the percentage spent on each expense in this group!
                    val activeGrp = evaluatedGroups.find { it.group.name.equals(selectedEvaluatorGroup, ignoreCase = true) }
                    val grpRankIdx = evaluatedGroups.sortedByDescending { it.percentageOfTotalExpenses }
                        .indexOfFirst { it.group.name.equals(activeGrp?.group?.name, ignoreCase = true) }
                    val grpColor = if (grpRankIdx >= 0) ChartColorPalettes.getRankedExpenseColor(grpRankIdx) else parseHexColor(activeGrp?.group?.colorHex ?: "#FB8C00")
                    val readableGrpColor = grpColor.ensureDarkSurfaceReadable()

                    item {
                        Surface(
                            color = Color(0xFF23232E),
                            shape = RoundedCornerShape(10.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, readableGrpColor.copy(alpha = 0.55f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    val groupDisplayName = activeGrp?.group?.name ?: selectedEvaluatorGroup ?: stringResource(R.string.label_group)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(modifier = Modifier.size(9.dp).background(grpColor, CircleShape))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = stringResource(R.string.visual_group_breakdown_title, groupDisplayName),
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.5.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = stringResource(
                                            R.string.visual_total_pct_spending,
                                            CurrencyService.formatDisplayAmount(activeGrp?.totalAmount ?: 0.0, baseCurrency, withSuffixSlashEquals = true),
                                            activeGrp?.percentageOfTotalExpenses?.roundToInt() ?: 0
                                        ),
                                        color = SlateGrey300,
                                        fontSize = 11.sp
                                    )
                                }

                                TextButton(
                                    onClick = {
                                        selectedEvaluatorGroup = null
                                        selectedCategory = null
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = readableGrpColor, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(stringResource(R.string.visual_all_groups), color = readableGrpColor, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    val expenseItems = activeGrp?.expenses ?: emptyList()
                    if (expenseItems.isEmpty()) {
                        item {
                            val groupDisplayName = activeGrp?.group?.name ?: selectedEvaluatorGroup ?: stringResource(R.string.label_group)
                            Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    stringResource(R.string.visual_no_group_period, groupDisplayName, periodDisplayString),
                                    color = SlateGrey400,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    } else {
                        items(expenseItems, key = { it.category }) { item ->
                            val isSelected = item.category == selectedCategory
                            val itemColor = categoryTotals.find { it.category.equals(item.category, ignoreCase = true) }?.color
                                ?: run {
                                    val rankIdx = expenseItems.indexOfFirst { it.category.equals(item.category, ignoreCase = true) }
                                    if (rankIdx >= 0) ChartColorPalettes.getRankedExpenseColor(rankIdx) else ChartColorPalettes.getRankedExpenseColor(0)
                                }
                            val readableItemColor = itemColor.ensureDarkSurfaceReadable()

                            Surface(
                                color = if (isSelected) Color(0xFF323240) else Color(0xFF272730),
                                shape = RoundedCornerShape(10.dp),
                                border = if (isSelected) androidx.compose.foundation.BorderStroke(1.5.dp, readableItemColor) else null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onSelectCategory(item.category)
                                    }
                                    .testTag("group_expense_item_${item.category}")
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                            // Badge with percentage spent on each expense within this group!
                                            Surface(
                                                color = itemColor,
                                                shape = RoundedCornerShape(6.dp),
                                                modifier = Modifier.defaultMinSize(minWidth = 42.dp)
                                            ) {
                                                Text(
                                                    text = "${item.percentageOfGroup.roundToInt()}%",
                                                    color = itemColor.contrastingInk(),
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    textAlign = TextAlign.Center,
                                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                                )
                                            }

                                            Spacer(modifier = Modifier.width(10.dp))

                                            Column {
                                                Text(
                                                    text = item.category,
                                                    color = Color.White,
                                                    fontSize = 13.sp,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                                )
                                                Text(
                                                    text = stringResource(
                                                        R.string.visual_entries_pct_overall,
                                                        pluralStringResource(R.plurals.count_entries, item.transactionCount, item.transactionCount),
                                                        String.format(Locale.US, "%.1f", item.percentageOfTotalExpenses)
                                                    ),
                                                    color = SlateGrey400,
                                                    fontSize = 10.sp
                                                )
                                            }
                                        }

                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = CurrencyService.formatDisplayAmount(item.amount, baseCurrency, withSuffixSlashEquals = true),
                                                color = Color.White,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            IconButton(
                                                onClick = { onSelectCategory(item.category) },
                                                modifier = Modifier.size(36.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.ChevronRight,
                                                    contentDescription = stringResource(R.string.budget_inspect_cd, item.category),
                                                    tint = readableItemColor,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }

                                    // Progress bar for the expense's percentage share of this group
                                    Spacer(modifier = Modifier.height(6.dp))
                                    LinearProgressIndicator(
                                        progress = { (item.percentageOfGroup / 100f).coerceIn(0f, 1f) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(2.dp)),
                                        color = readableItemColor,
                                        trackColor = Color(0xFF383848)
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                // Categories List (Income or Expenses)
                items(categoryTotals, key = { it.category }) { slice ->
                    val isSelected = slice.category == selectedCategory
                    val readableSliceColor = slice.color.ensureDarkSurfaceReadable()
                    Surface(
                        color = if (isSelected) Color(0xFF323240) else Color(0xFF272730),
                        shape = RoundedCornerShape(10.dp),
                        border = if (isSelected) androidx.compose.foundation.BorderStroke(1.5.dp, readableSliceColor) else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSelectCategory(slice.category)
                            }
                            .testTag("category_breakdown_item_${slice.category}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Left: Percentage badge + Category name
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            ) {
                                Surface(
                                    color = slice.color,
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier.defaultMinSize(minWidth = 38.dp)
                                ) {
                                    Text(
                                        text = "${slice.percentage.toInt()}%",
                                        color = slice.color.contrastingInk(),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                    )
                                }

                                Spacer(modifier = Modifier.width(10.dp))

                                Text(
                                    text = slice.category,
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            // Right: Amount and arrow button to navigate
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = CurrencyService.formatDisplayAmount(slice.amount, baseCurrency, withSuffixSlashEquals = CurrencyService.isTshCurrency(baseCurrency)),
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                IconButton(
                                    onClick = { onSelectCategory(slice.category) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        Icons.Default.ChevronRight,
                                        contentDescription = stringResource(R.string.budget_inspect_cd, slice.category),
                                        tint = readableSliceColor,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Group Settings Portal Dialog
        if (showGroupSettingsDialog) {
            EvaluatorGroupSettingsDialog(
                viewModel = viewModel,
                onDismiss = { showGroupSettingsDialog = false }
            )
        }

        // Custom Date Range Picker Dialog
        if (showCustomDateDialog) {
            var tempStartMillis by remember { mutableLongStateOf(analyticsPeriod.customStartMillis) }
            var tempEndMillis by remember { mutableLongStateOf(analyticsPeriod.customEndMillis) }

            AlertDialog(
                onDismissRequest = { showCustomDateDialog = false },
                containerColor = Color(0xFF2A2A35),
                titleContentColor = Color.White,
                textContentColor = Color(0xFFCBD5E1),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.DateRange, contentDescription = null, tint = MintAccent)
                        Text(stringResource(R.string.records_custom_range_title), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    }
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text(
                            text = stringResource(R.string.budget_pick_range_desc),
                            fontSize = 13.sp,
                            color = Color(0xFF94A3B8)
                        )

                        // First Date selector card
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFF1E1E24),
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
                                .testTag("breakdown_dialog_pick_first_date")
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(stringResource(R.string.budget_first_date_start), fontSize = 10.sp, color = MintAccent, fontWeight = FontWeight.Bold)
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        LanguageService.formatLocalizedDate(tempStartMillis, "EEEE, d MMMM yyyy", currentLanguage),
                                        fontSize = 14.sp,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Icon(Icons.Default.CalendarToday, contentDescription = null, tint = MintAccent)
                            }
                        }

                        // End Date selector card
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFF1E1E24),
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
                                .testTag("breakdown_dialog_pick_end_date")
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(stringResource(R.string.budget_end_date_finish), fontSize = 10.sp, color = MintAccent, fontWeight = FontWeight.Bold)
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        LanguageService.formatLocalizedDate(tempEndMillis, "EEEE, d MMMM yyyy", currentLanguage),
                                        fontSize = 14.sp,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Icon(Icons.Default.Event, contentDescription = null, tint = MintAccent)
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            useFilteredRecordsOverride = false
                            viewModel.setAnalyticsCustomRange(tempStartMillis, tempEndMillis)
                            showCustomDateDialog = false
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ForestGreenPrimary,
                            contentColor = PureWhite
                        ),
                        modifier = Modifier.testTag("breakdown_confirm_custom_dates_button")
                    ) {
                        Text(stringResource(R.string.records_apply_range), color = PureWhite, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showCustomDateDialog = false }) {
                        Text(stringResource(R.string.action_cancel), color = Color.White)
                    }
                }
            )
        }
    }
}

private data class LeaderLabelCandidate(
    val slice: CategorySlice,
    val leaderColor: Color,
    val innerPoint: Offset,
    val elbowX: Float,
    val desiredY: Float,
    val isRightSide: Boolean
)

private fun resolveVerticalLabelCollisions(
    items: List<LeaderLabelCandidate>,
    minY: Float,
    maxY: Float,
    minSpacingPx: Float
): List<Pair<LeaderLabelCandidate, Float>> {
    if (items.isEmpty()) return emptyList()
    val sorted = items.sortedBy { it.desiredY }
    val ys = FloatArray(sorted.size) { idx -> sorted[idx].desiredY.coerceIn(minY, maxY) }

    // Pass 1: Top-down push to enforce minimum vertical spacing
    for (i in 1 until ys.size) {
        if (ys[i] < ys[i - 1] + minSpacingPx) {
            ys[i] = ys[i - 1] + minSpacingPx
        }
    }

    // Pass 2: Bottom-up clamp so bottom labels stay inside canvas bounds
    if (ys.last() > maxY) {
        ys[ys.lastIndex] = maxY
        for (i in ys.lastIndex - 1 downTo 0) {
            if (ys[i] > ys[i + 1] - minSpacingPx) {
                ys[i] = ys[i + 1] - minSpacingPx
            }
        }
    }

    // Final top clamp if densely packed
    if (ys.first() < minY) {
        ys[0] = minY
        for (i in 1 until ys.size) {
            ys[i] = maxOf(ys[i], ys[i - 1] + minSpacingPx).coerceAtMost(maxY)
        }
    }

    return sorted.mapIndexed { idx, candidate -> candidate to ys[idx] }
}

@Composable
fun InteractiveLeaderPieChart(
    slices: List<CategorySlice>,
    selectedCategory: String?,
    onSelectSlice: (String) -> Unit,
    modifier: Modifier = Modifier,
    centerTotalLabel: String = "",
    centerPeriodLabel: String = ""
) {
    val density = LocalDensity.current
    val animationsEnabled = LocalAnimationsEnabled.current
    var playSweep by remember(slices.size) { mutableStateOf(!animationsEnabled) }
    LaunchedEffect(slices) {
        playSweep = true
    }
    val sweepProgress by animateFloatAsState(
        targetValue = if (playSweep) 1f else 0f,
        animationSpec = if (animationsEnabled) tween(durationMillis = 650, easing = FastOutSlowInEasing) else tween(0),
        label = "leader_pie_sweep"
    )
    val animatedExplosionDp by animateDpAsState(
        targetValue = if (selectedCategory != null) 14.dp else 0.dp,
        animationSpec = if (animationsEnabled) {
            spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)
        } else {
            tween(0)
        },
        label = "slice_pullout_dp"
    )

    val latestSlices by rememberUpdatedState(slices)
    val latestOnSelectSlice by rememberUpdatedState(onSelectSlice)

    // Hoisted native Paints to avoid per-frame allocations in Canvas
    val totalPaint = remember(density) {
        android.graphics.Paint().apply {
            color = android.graphics.Color.WHITE
            isAntiAlias = true
            isFakeBoldText = true
            textAlign = android.graphics.Paint.Align.CENTER
            textSize = with(density) { 12.sp.toPx() }
        }
    }
    val periodPaint = remember(density) {
        android.graphics.Paint().apply {
            color = android.graphics.Color.parseColor("#94A3B8")
            isAntiAlias = true
            textAlign = android.graphics.Paint.Align.CENTER
            textSize = with(density) { 8.5.sp.toPx() }
        }
    }
    val leaderRightPaint = remember(density) {
        android.graphics.Paint().apply {
            color = android.graphics.Color.WHITE
            textSize = with(density) { 10.sp.toPx() }
            isAntiAlias = true
            textAlign = android.graphics.Paint.Align.LEFT
        }
    }
    val leaderLeftPaint = remember(density) {
        android.graphics.Paint().apply {
            color = android.graphics.Color.WHITE
            textSize = with(density) { 10.sp.toPx() }
            isAntiAlias = true
            textAlign = android.graphics.Paint.Align.RIGHT
        }
    }

    Canvas(
        modifier = modifier.pointerInput(Unit) {
            detectTapGestures { tapOffset ->
                val currentSlices = latestSlices
                val center = Offset(size.width / 2f, size.height / 2f)
                val diameter = minOf(size.width, size.height) * 0.52f
                val radius = diameter / 2f
                val innerRadius = radius * 0.48f

                val dx = tapOffset.x - center.x
                val dy = tapOffset.y - center.y
                val dist = hypot(dx, dy)

                // Check if tap falls within donut ring bounds (with tolerance for explosion)
                if (dist >= innerRadius * 0.95f && dist <= radius * 1.35f) {
                    val angleFromTop = (Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat() + 450f) % 360f

                    var currentStartAngle = 0f
                    for (slice in currentSlices) {
                        val sweep = (slice.percentage / 100f) * 360f
                        if (angleFromTop >= currentStartAngle && angleFromTop < currentStartAngle + sweep) {
                            latestOnSelectSlice(slice.category)
                            return@detectTapGestures
                        }
                        currentStartAngle += sweep
                    }
                }
            }
        }
    ) {
        val diameter = size.minDimension * 0.52f
        val radius = diameter / 2f
        val innerRadius = radius * 0.48f
        val center = Offset(size.width / 2f, size.height / 2f)

        var startAngle = -90f
        val leftCandidates = mutableListOf<LeaderLabelCandidate>()
        val rightCandidates = mutableListOf<LeaderLabelCandidate>()

        // Pass 1: Draw Slices with smooth spring Explosion & entry sweep animation
        slices.forEach { slice ->
            val rawSweep = (slice.percentage / 100f) * 360f
            val sweepAngle = rawSweep * sweepProgress
            val isSelected = slice.category == selectedCategory

            if (sweepAngle > 0.5f) {
                val midAngleRad = Math.toRadians((startAngle + sweepAngle / 2f).toDouble())

                // Animated explosion offset
                val explosionDist = if (isSelected) animatedExplosionDp.toPx() else 0f
                val offsetX = (explosionDist * cos(midAngleRad)).toFloat()
                val offsetY = (explosionDist * sin(midAngleRad)).toFloat()
                val sliceCenter = Offset(center.x + offsetX, center.y + offsetY)

                // Draw the pie slice arc
                drawArc(
                    color = slice.color,
                    startAngle = startAngle,
                    sweepAngle = sweepAngle,
                    useCenter = true,
                    topLeft = Offset(sliceCenter.x - radius, sliceCenter.y - radius),
                    size = Size(diameter, diameter)
                )

                // Crisp 1.5dp separator stroke between slices
                if (slices.size > 1 && !isSelected) {
                    drawArc(
                        color = Color(0xFF1E1E24),
                        startAngle = startAngle,
                        sweepAngle = sweepAngle,
                        useCenter = true,
                        topLeft = Offset(sliceCenter.x - radius, sliceCenter.y - radius),
                        size = Size(diameter, diameter),
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                }

                // If exploded, draw an outer accent highlight border
                if (isSelected) {
                    drawArc(
                        color = Color.White,
                        startAngle = startAngle,
                        sweepAngle = sweepAngle,
                        useCenter = true,
                        topLeft = Offset(sliceCenter.x - radius, sliceCenter.y - radius),
                        size = Size(diameter, diameter),
                        style = Stroke(width = 2.5.dp.toPx())
                    )
                }

                // Collect Leader Line candidates for collision-avoidance layout
                if (sweepProgress > 0.85f && slice.percentage >= 1.5f && !isSelected) {
                    val leaderColor = slice.color.ensureDarkSurfaceReadable()
                    val innerPoint = Offset(
                        (center.x + radius * 0.90f * cos(midAngleRad)).toFloat(),
                        (center.y + radius * 0.90f * sin(midAngleRad)).toFloat()
                    )
                    val outerPoint = Offset(
                        (center.x + (radius + 20.dp.toPx()) * cos(midAngleRad)).toFloat(),
                        (center.y + (radius + 20.dp.toPx()) * sin(midAngleRad)).toFloat()
                    )
                    val isRightSide = outerPoint.x >= center.x
                    val candidate = LeaderLabelCandidate(
                        slice = slice,
                        leaderColor = leaderColor,
                        innerPoint = innerPoint,
                        elbowX = outerPoint.x,
                        desiredY = outerPoint.y,
                        isRightSide = isRightSide
                    )
                    if (isRightSide) rightCandidates.add(candidate) else leftCandidates.add(candidate)
                }
            }
            startAngle += sweepAngle
        }

        // Pass 2: Inner Donut Cutout with Total Amount & Period centered cleanly
        drawCircle(
            color = Color(0xFF1E1E24),
            radius = innerRadius,
            center = center
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.14f),
            radius = innerRadius,
            center = center,
            style = Stroke(width = 1.5.dp.toPx())
        )

        if (centerTotalLabel.isNotBlank() || centerPeriodLabel.isNotBlank()) {
            val maxInnerTextWidth = innerRadius * 1.72f
            totalPaint.textSize = 12.sp.toPx()
            // Dynamically shrink total font size if needed so it always fits inside the donut
            while (totalPaint.measureText(centerTotalLabel) > maxInnerTextWidth && totalPaint.textSize > 7.5.sp.toPx()) {
                totalPaint.textSize -= 0.75.sp.toPx()
            }

            var fittedPeriod = centerPeriodLabel
            if (fittedPeriod.isNotBlank() && periodPaint.measureText(fittedPeriod) > maxInnerTextWidth) {
                while (fittedPeriod.length > 3 && periodPaint.measureText("$fittedPeriod…") > maxInnerTextWidth) {
                    fittedPeriod = fittedPeriod.dropLast(1)
                }
                fittedPeriod = "$fittedPeriod…"
            }

            if (centerTotalLabel.isNotBlank() && fittedPeriod.isNotBlank()) {
                drawContext.canvas.nativeCanvas.drawText(
                    centerTotalLabel,
                    center.x,
                    center.y + 1.dp.toPx(),
                    totalPaint
                )
                drawContext.canvas.nativeCanvas.drawText(
                    fittedPeriod,
                    center.x,
                    center.y + 13.dp.toPx(),
                    periodPaint
                )
            } else if (centerTotalLabel.isNotBlank()) {
                drawContext.canvas.nativeCanvas.drawText(
                    centerTotalLabel,
                    center.x,
                    center.y + 4.dp.toPx(),
                    totalPaint
                )
            }
        }

        // Pass 3: Render Leader Lines & Labels with two-pass vertical collision avoidance
        val minSpacingPx = 30.dp.toPx()
        val minY = 16.dp.toPx()
        val maxY = (size.height - 16.dp.toPx()).coerceAtLeast(minY)
        val resolvedLabels = resolveVerticalLabelCollisions(leftCandidates, minY, maxY, minSpacingPx) +
                resolveVerticalLabelCollisions(rightCandidates, minY, maxY, minSpacingPx)

        val stubLen = 14.dp.toPx()
        val textGap = 3.dp.toPx()
        val textVerticalOffset = 3.dp.toPx()
        val leftClampX = 4.dp.toPx()
        val rightClampX = size.width - 4.dp.toPx()

        resolvedLabels.forEach { (item, adjustedY) ->
            val elbowPoint = Offset(item.elbowX, adjustedY)
            val rawEndX = if (item.isRightSide) item.elbowX + stubLen else item.elbowX - stubLen
            val endStubX = rawEndX.coerceIn(leftClampX + 24.dp.toPx(), rightClampX - 24.dp.toPx())
            val endStub = Offset(endStubX, adjustedY)

            drawLine(
                color = item.leaderColor,
                start = item.innerPoint,
                end = elbowPoint,
                strokeWidth = 1.6f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = item.leaderColor,
                start = elbowPoint,
                end = endStub,
                strokeWidth = 1.6f,
                cap = StrokeCap.Round
            )

            val catLabel = if (item.slice.category.length > 10) item.slice.category.take(9) + "…" else item.slice.category
            val labelText = "$catLabel ${String.format(Locale.US, "%.0f", item.slice.percentage)}%"

            drawContext.canvas.nativeCanvas.drawText(
                labelText,
                if (item.isRightSide) endStub.x + textGap else endStub.x - textGap,
                adjustedY + textVerticalOffset,
                if (item.isRightSide) leaderRightPaint else leaderLeftPaint
            )
        }
    }
}
