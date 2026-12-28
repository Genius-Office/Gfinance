package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.CurrencyService
import com.example.domain.EvaluatedGroupData
import com.example.domain.ExpenseGroup
import com.example.domain.GroupExpenseItem
import com.example.ui.FinanceViewModel
import com.example.ui.components.EvaluatorGroupSettingsDialog
import com.example.ui.components.parseHexColor
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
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
    val transactions = customTransactions ?: allTransactions
    val baseCurrency by viewModel.baseCurrency.collectAsState()

    // View toggle: Income on left, Expense in center, Visual Evaluator denoted by an icon on the side of expenses
    var selectedViewType by remember(initialViewType) { mutableStateOf(initialViewType ?: BreakdownViewType.EXPENSES) }

    val expenseGroups by viewModel.expenseGroups.collectAsState()
    val categoryGroupMap by viewModel.expenseCategoryGroupMap.collectAsState()
    var selectedEvaluatorGroup by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    var showGroupSettingsDialog by remember { mutableStateOf(false) }

    // Period state: default to current calendar month ("This Month")
    var selectedCalendar by remember { mutableStateOf(Calendar.getInstance()) }
    var periodDropdownExpanded by remember { mutableStateOf(false) }
    var selectedPeriodType by remember {
        mutableStateOf("This Month")
    }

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

    // Currently exploding/selected category slice
    var selectedCategory by remember { mutableStateOf<String?>(null) }

    // Floating draggable popup offset (starts at top-left corner 0, 0)
    var popupOffsetX by remember { mutableFloatStateOf(0f) }
    var popupOffsetY by remember { mutableFloatStateOf(0f) }

    // Formatters
    val monthlyFormat = remember { SimpleDateFormat("MMMM yyyy", Locale.US) }
    val shortMonthFormat = remember { SimpleDateFormat("MMM yyyy", Locale.US) }
    val annualFormat = remember { SimpleDateFormat("yyyy", Locale.US) }
    val customRangeFormat = remember { SimpleDateFormat("d MMM yyyy", Locale.US) }

    // Header date display string based on period - defaults to "This Month"
    val periodDisplayString = remember(selectedCalendar, selectedPeriodType, customStartDateMillis, customEndDateMillis) {
        when (selectedPeriodType) {
            "Filtered Records" -> "Filtered Records"
            "This Month" -> {
                val now = Calendar.getInstance()
                val isCurrentMonth = now.get(Calendar.YEAR) == selectedCalendar.get(Calendar.YEAR) &&
                        now.get(Calendar.MONTH) == selectedCalendar.get(Calendar.MONTH)
                if (isCurrentMonth) "This Month" else monthlyFormat.format(selectedCalendar.time)
            }
            "Last 3 Month" -> {
                val startCal = (selectedCalendar.clone() as Calendar).apply {
                    add(Calendar.MONTH, -2)
                }
                "${shortMonthFormat.format(startCal.time)} - ${monthlyFormat.format(selectedCalendar.time)}"
            }
            "This Year" -> annualFormat.format(selectedCalendar.time)
            "Custom" -> {
                val s = customRangeFormat.format(Date(minOf(customStartDateMillis, customEndDateMillis)))
                val e = customRangeFormat.format(Date(maxOf(customStartDateMillis, customEndDateMillis)))
                "$s - $e"
            }
            else -> "This Month"
        }
    }

    // Filter transactions according to selected period
    val periodTransactions = remember(transactions, allTransactions, selectedPeriodType, selectedCalendar, customStartDateMillis, customEndDateMillis) {
        val targetCal = selectedCalendar
        val targetYear = targetCal.get(Calendar.YEAR)
        val targetMonth = targetCal.get(Calendar.MONTH)

        when (selectedPeriodType) {
            "Filtered Records" -> transactions
            "This Month" -> {
                val pool = if (customTransactions != null) {
                    val inMonth = customTransactions.filter { tx ->
                        val txCal = Calendar.getInstance().apply { timeInMillis = tx.dateMillis }
                        txCal.get(Calendar.YEAR) == targetYear && txCal.get(Calendar.MONTH) == targetMonth
                    }
                    if (inMonth.isNotEmpty()) inMonth else allTransactions.filter { tx ->
                        val txCal = Calendar.getInstance().apply { timeInMillis = tx.dateMillis }
                        txCal.get(Calendar.YEAR) == targetYear && txCal.get(Calendar.MONTH) == targetMonth
                    }
                } else {
                    allTransactions.filter { tx ->
                        val txCal = Calendar.getInstance().apply { timeInMillis = tx.dateMillis }
                        txCal.get(Calendar.YEAR) == targetYear && txCal.get(Calendar.MONTH) == targetMonth
                    }
                }
                pool
            }
            "Last 3 Month" -> {
                val startCal = (selectedCalendar.clone() as Calendar).apply {
                    add(Calendar.MONTH, -2)
                    set(Calendar.DAY_OF_MONTH, 1)
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                val endCal = (selectedCalendar.clone() as Calendar).apply {
                    set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
                    set(Calendar.HOUR_OF_DAY, 23)
                    set(Calendar.MINUTE, 59)
                    set(Calendar.SECOND, 59)
                    set(Calendar.MILLISECOND, 999)
                }
                transactions.filter { it.dateMillis in startCal.timeInMillis..endCal.timeInMillis }
            }
            "This Year" -> {
                transactions.filter { tx ->
                    val txCal = Calendar.getInstance().apply { timeInMillis = tx.dateMillis }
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
                    val txCal = Calendar.getInstance().apply { timeInMillis = tx.dateMillis }
                    txCal.get(Calendar.YEAR) == targetYear && txCal.get(Calendar.MONTH) == targetMonth
                }
            }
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
            val expenseItems = groupTxs.groupBy { it.category.ifBlank { "Other Expense" } }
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
                // Slices represent the Expense Groups ranked by percentage
                val nonZeroGroups = evaluatedGroups.filter { it.totalAmount > 0 }
                val groupsToShow = if (nonZeroGroups.isNotEmpty()) nonZeroGroups else evaluatedGroups
                val sortedGroups = groupsToShow.sortedByDescending { it.percentageOfTotalExpenses }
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
            val sortedList = filtered.groupBy { it.category.ifBlank { "Other" } }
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
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        IconButton(onClick = {
                            if (selectedPeriodType == "Custom") {
                                showCustomDateDialog = true
                            } else {
                                val c = selectedCalendar.clone() as Calendar
                                when (selectedPeriodType) {
                                    "This Year" -> c.add(Calendar.YEAR, -1)
                                    "Last 3 Month" -> c.add(Calendar.MONTH, -3)
                                    else -> c.add(Calendar.MONTH, -1)
                                }
                                selectedCalendar = c
                                selectedCategory = null
                            }
                        }) {
                            Icon(Icons.Default.ChevronLeft, contentDescription = "Previous Period", tint = Color.White)
                        }

                        Box {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xFF2A2A35),
                                border = BorderStroke(1.dp, ForestGreenPrimary.copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .clickable { periodDropdownExpanded = true }
                                    .testTag("breakdown_period_dropdown_button")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Icon(
                                        Icons.Default.CalendarToday,
                                        contentDescription = null,
                                        tint = ForestGreenPrimary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = periodDisplayString,
                                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 13.5.sp),
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(
                                        Icons.Default.ArrowDropDown,
                                        contentDescription = "Period Options Dropdown",
                                        tint = ForestGreenPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            DropdownMenu(
                                expanded = periodDropdownExpanded,
                                onDismissRequest = { periodDropdownExpanded = false }
                            ) {
                                val periodOptions = remember(customTransactions, selectedCalendar) {
                                    val list = mutableListOf(
                                        "This Month" to "This Month",
                                        "Last 3 Month" to "Last 3 Months",
                                        "This Year" to "This Year (${annualFormat.format(selectedCalendar.time)})",
                                        "Custom" to "Custom Date Range..."
                                    )
                                    if (customTransactions != null) {
                                        list.add("Filtered Records" to "Filtered Records")
                                    }
                                    list
                                }
                                periodOptions.forEach { (periodKey, periodLabel) ->
                                    val isSelected = periodKey == selectedPeriodType
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = periodLabel,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                color = if (isSelected) ForestGreenPrimary else Color.Unspecified
                                            )
                                        },
                                        leadingIcon = {
                                            if (isSelected) {
                                                Icon(Icons.Default.Check, contentDescription = null, tint = ForestGreenPrimary, modifier = Modifier.size(16.dp))
                                            } else {
                                                Spacer(modifier = Modifier.size(16.dp))
                                            }
                                        },
                                        onClick = {
                                            selectedPeriodType = periodKey
                                            periodDropdownExpanded = false
                                            selectedCategory = null
                                            if (periodKey == "This Month") {
                                                selectedCalendar = Calendar.getInstance()
                                            } else if (periodKey == "Custom") {
                                                showCustomDateDialog = true
                                            }
                                        },
                                        modifier = Modifier.testTag("breakdown_period_${periodKey.lowercase().replace(" ", "_")}")
                                    )
                                }
                            }
                        }

                        IconButton(onClick = {
                            if (selectedPeriodType == "Custom") {
                                showCustomDateDialog = true
                            } else {
                                val c = selectedCalendar.clone() as Calendar
                                when (selectedPeriodType) {
                                    "This Year" -> c.add(Calendar.YEAR, 1)
                                    "Last 3 Month" -> c.add(Calendar.MONTH, 3)
                                    else -> c.add(Calendar.MONTH, 1)
                                }
                                selectedCalendar = c
                                selectedCategory = null
                            }
                        }) {
                            Icon(Icons.Default.ChevronRight, contentDescription = "Next Period", tint = Color.White)
                        }
                    }

                    // Entries Count Badge on right
                    Surface(
                        color = ForestGreenPrimary.copy(alpha = 0.2f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "${periodTransactions.size} Entries",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = ForestGreenLight,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                        )
                    }
                }
            },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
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
            // Interactive Custom Date Range Bar (When Custom is selected)
            if (selectedPeriodType == "Custom") {
                item {
                    val dateFormat = remember { SimpleDateFormat("d MMM yyyy", Locale.US) }
                    val startStr = dateFormat.format(Date(customStartDateMillis))
                    val endStr = dateFormat.format(Date(customEndDateMillis))

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFF2A2A35),
                        border = BorderStroke(1.dp, ForestGreenPrimary.copy(alpha = 0.5f)),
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
                                    text = "CUSTOM EVALUATION RANGE",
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
                                    Text("Pick Range", color = MintAccent, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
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
                                        .testTag("breakdown_pick_first_date_button")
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

                                Icon(Icons.Default.ArrowForward, contentDescription = null, tint = Color(0xFF64748B), modifier = Modifier.size(16.dp))

                                // End date picker trigger
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color(0xFF1E1E24),
                                    border = BorderStroke(1.dp, Color(0xFF3F3F4E)),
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
                                        .testTag("breakdown_pick_end_date_button")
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
                                Icons.Default.TrendingUp,
                                contentDescription = null,
                                tint = if (selectedViewType == BreakdownViewType.INCOME) Color(0xFFA7F3D0) else Color.LightGray,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Income",
                                color = if (selectedViewType == BreakdownViewType.INCOME) Color.White else Color.LightGray,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp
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
                                Icons.Default.TrendingDown,
                                contentDescription = null,
                                tint = if (selectedViewType == BreakdownViewType.EXPENSES) Color(0xFFFF8A80) else Color.LightGray,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Expense",
                                color = if (selectedViewType == BreakdownViewType.EXPENSES) Color.White else Color.LightGray,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp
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
                                contentDescription = "Visual Evaluator",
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
                                            text = "Visual Evaluator",
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.5.sp
                                        )
                                        Text(
                                            text = "Necessity • Essentials • Investments",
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
                                        contentDescription = "Group Settings",
                                        tint = Color(0xFFDDD6FE),
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            if (com.example.domain.LocalAppMode.current == com.example.domain.AppMode.LEARNER) {
                                Text(
                                    text = "Evaluates spending by core necessity, daily operational essentials, and investments. Select any group below to see the percentage spent on each expense.",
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
                                    Text("Total Evaluated Expenses", style = MaterialTheme.typography.labelSmall, color = Color.LightGray, fontSize = 10.sp)
                                    Text(
                                        text = CurrencyService.formatDisplayAmount(totalExpenses, baseCurrency, withSuffixSlashEquals = true),
                                        color = Color(0xFFFF8A80),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.5.sp
                                    )
                                }

                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = if (selectedEvaluatorGroup != null) "Focus Group" else "Status",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.LightGray,
                                        fontSize = 10.sp
                                    )
                                    Text(
                                        text = if (selectedEvaluatorGroup != null) selectedEvaluatorGroup!! else "${evaluatedGroups.count { it.totalAmount > 0 }} active groups",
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
                                text = "All Groups",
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
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF262630))
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Left: Income
                        Column(horizontalAlignment = Alignment.Start) {
                            Text(
                                text = "Total Income",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.LightGray,
                                fontSize = 10.5.sp
                            )
                            Text(
                                text = CurrencyService.formatDisplayAmount(
                                    totalIncome,
                                    baseCurrency,
                                    withSuffixSlashEquals = true
                                ),
                                color = Color(0xFFA7F3D0),
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp
                            )
                        }

                        // Center: Net Balance
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "Net Balance",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.Gray,
                                fontSize = 10.sp
                            )
                            Text(
                                text = (if (netBalance >= 0) "+" else "") + CurrencyService.formatDisplayAmount(netBalance, baseCurrency, withSuffixSlashEquals = true),
                                color = if (netBalance >= 0) Color(0xFF66BB6A) else Color(0xFFEF5350),
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.5.sp
                            )
                        }

                        // Right: Expenses
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "Total Expenses",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.LightGray,
                                fontSize = 10.5.sp
                            )
                            Text(
                                text = CurrencyService.formatDisplayAmount(
                                    totalExpenses,
                                    baseCurrency,
                                    withSuffixSlashEquals = true
                                ),
                                color = Color(0xFFFF8A80),
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp
                            )
                        }
                    }
                }
            }

            // High-Fidelity Pie Chart with Interactive Slice Explosion and In-Chart Popup
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(320.dp)
                        .padding(4.dp),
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
                                tint = Color.Gray,
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = when (selectedViewType) {
                                    BreakdownViewType.VISUAL_EVALUATOR -> "No expenses to evaluate for $periodDisplayString"
                                    BreakdownViewType.EXPENSES -> "No expenses logged for $periodDisplayString"
                                    BreakdownViewType.INCOME -> "No income logged for $periodDisplayString"
                                },
                                color = Color.LightGray,
                                fontSize = 13.sp
                            )
                        }
                    } else {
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
                            modifier = Modifier.fillMaxSize()
                        )

                        // Floating Draggable Top-Left Popup (Curved / filleted corner rectangle with readable font size as requested in PDF Page 3)
                        val activeSlice = categoryTotals.find { it.category == selectedCategory }
                        if (activeSlice != null) {
                            Surface(
                                color = Color(0xFF1B1B22).copy(alpha = 0.96f),
                                shape = RoundedCornerShape(12.dp),
                                shadowElevation = 8.dp,
                                border = androidx.compose.foundation.BorderStroke(1.5.dp, activeSlice.color),
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(start = 6.dp, top = 6.dp)
                                    .offset { IntOffset(popupOffsetX.roundToInt(), popupOffsetY.roundToInt()) }
                                    .pointerInput(selectedCategory) {
                                        detectDragGestures { change, dragAmount ->
                                            change.consume()
                                            popupOffsetX = (popupOffsetX + dragAmount.x).coerceIn(-10f, 210f)
                                            popupOffsetY = (popupOffsetY + dragAmount.y).coerceIn(-10f, 220f)
                                        }
                                    }
                                    .widthIn(min = 120.dp, max = 155.dp)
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
                                                contentDescription = "Drag to float",
                                                tint = Color.LightGray.copy(alpha = 0.8f),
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
                                            modifier = Modifier.size(18.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Close,
                                                contentDescription = "Close",
                                                tint = Color.LightGray,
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
                                        color = activeSlice.color,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )

                                    Spacer(modifier = Modifier.height(6.dp))

                                    Button(
                                        onClick = { onSelectCategory(activeSlice.category) },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = activeSlice.color),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(26.dp)
                                    ) {
                                        Text("Details", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Icon(
                                            Icons.AutoMirrored.Filled.ArrowForward,
                                            contentDescription = null,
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
                    items(sortedGroups) { grpData ->
                        val grpRankIdx = sortedGroups.indexOfFirst { it.group.name.equals(grpData.group.name, ignoreCase = true) }
                        val grpColor = if (grpRankIdx >= 0) ChartColorPalettes.getRankedExpenseColor(grpRankIdx) else parseHexColor(grpData.group.colorHex)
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
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(modifier = Modifier.size(10.dp).background(grpColor, CircleShape))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = grpData.group.name,
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.5.sp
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
                                                color = Color.White,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                }

                                if (grpData.group.description.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = grpData.group.description,
                                        color = Color.LightGray,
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
                                            "Expenses: " + grpData.expenses.take(3).joinToString(", ") { "${it.category} (${it.percentageOfGroup.roundToInt()}%)" } +
                                                    if (grpData.expenses.size > 3) " +${grpData.expenses.size - 3} more" else ""
                                        } else {
                                            "No expenses logged in this group"
                                        },
                                        color = Color.Gray,
                                        fontSize = 10.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )

                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("View breakdown", color = grpColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = grpColor, modifier = Modifier.size(16.dp))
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

                    item {
                        Surface(
                            color = Color(0xFF23232E),
                            shape = RoundedCornerShape(10.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, grpColor.copy(alpha = 0.5f)),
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
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(modifier = Modifier.size(9.dp).background(grpColor, CircleShape))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "${activeGrp?.group?.name} Expenses Breakdown",
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.5.sp
                                        )
                                    }
                                    Text(
                                        text = "Total: ${CurrencyService.formatDisplayAmount(activeGrp?.totalAmount ?: 0.0, baseCurrency, withSuffixSlashEquals = true)} (${activeGrp?.percentageOfTotalExpenses?.roundToInt() ?: 0}% of all spending)",
                                        color = Color.LightGray,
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
                                    Icon(Icons.Default.ArrowBack, contentDescription = null, tint = grpColor, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("All Groups", color = grpColor, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    val expenseItems = activeGrp?.expenses ?: emptyList()
                    if (expenseItems.isEmpty()) {
                        item {
                            Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                                Text("No expenses logged in ${activeGrp?.group?.name} for $periodDisplayString", color = Color.Gray, fontSize = 12.sp)
                            }
                        }
                    } else {
                        items(expenseItems) { item ->
                            val isSelected = item.category == selectedCategory
                            val itemColor = categoryTotals.find { it.category.equals(item.category, ignoreCase = true) }?.color
                                ?: run {
                                    val rankIdx = expenseItems.indexOfFirst { it.category.equals(item.category, ignoreCase = true) }
                                    if (rankIdx >= 0) ChartColorPalettes.getRankedExpenseColor(rankIdx) else ChartColorPalettes.getRankedExpenseColor(0)
                                }

                            Surface(
                                color = if (isSelected) Color(0xFF323240) else Color(0xFF272730),
                                shape = RoundedCornerShape(10.dp),
                                border = if (isSelected) androidx.compose.foundation.BorderStroke(1.5.dp, itemColor) else null,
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
                                                    color = Color.White,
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
                                                    text = "${item.transactionCount} entries  •  ${String.format(Locale.US, "%.1f", item.percentageOfTotalExpenses)}% of overall expenses",
                                                    color = Color.Gray,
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
                                                modifier = Modifier.size(24.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.ChevronRight,
                                                    contentDescription = "Inspect ${item.category}",
                                                    tint = itemColor,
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
                                        color = itemColor,
                                        trackColor = Color(0xFF383848)
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                // Categories List (Income or Expenses)
                items(categoryTotals) { slice ->
                    val isSelected = slice.category == selectedCategory
                    Surface(
                        color = if (isSelected) Color(0xFF323240) else Color(0xFF272730),
                        shape = RoundedCornerShape(10.dp),
                        border = if (isSelected) androidx.compose.foundation.BorderStroke(1.5.dp, slice.color) else null,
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
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Left: Percentage badge + Category name
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    color = slice.color,
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier.defaultMinSize(minWidth = 38.dp)
                                ) {
                                    Text(
                                        text = "${slice.percentage.toInt()}%",
                                        color = Color.White,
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
                                    fontSize = 13.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                )
                            }

                            // Right: Amount with /= and arrow button to navigate
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = CurrencyService.formatDisplayAmount(slice.amount, baseCurrency, withSuffixSlashEquals = true),
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                IconButton(
                                    onClick = { onSelectCategory(slice.category) },
                                    modifier = Modifier.size(24.dp)
                                ) {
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

        // Group Settings Portal Dialog
        if (showGroupSettingsDialog) {
            EvaluatorGroupSettingsDialog(
                viewModel = viewModel,
                onDismiss = { showGroupSettingsDialog = false }
            )
        }

        // Custom Date Range Picker Dialog
        if (showCustomDateDialog) {
            val dateFormat = remember { SimpleDateFormat("EEEE, d MMMM yyyy", Locale.US) }
            var tempStartMillis by remember { mutableLongStateOf(customStartDateMillis) }
            var tempEndMillis by remember { mutableLongStateOf(customEndDateMillis) }

            AlertDialog(
                onDismissRequest = { showCustomDateDialog = false },
                containerColor = Color(0xFF2A2A35),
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
                            selectedPeriodType = "Custom"
                            showCustomDateDialog = false
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary),
                        modifier = Modifier.testTag("breakdown_confirm_custom_dates_button")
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
}

@Composable
fun InteractiveLeaderPieChart(
    slices: List<CategorySlice>,
    selectedCategory: String?,
    onSelectSlice: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier.pointerInput(slices) {
            detectTapGestures { tapOffset ->
                val center = Offset(size.width / 2f, size.height / 2f)
                val diameter = minOf(size.width, size.height) * 0.52f
                val radius = diameter / 2f

                val dx = tapOffset.x - center.x
                val dy = tapOffset.y - center.y
                val dist = hypot(dx, dy)

                // Check if tap falls within pie chart bounds (with tolerance for explosion)
                if (dist <= radius * 1.35f) {
                    val angleFromTop = (Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat() + 450f) % 360f

                    var currentStartAngle = 0f
                    for (slice in slices) {
                        val sweep = (slice.percentage / 100f) * 360f
                        if (angleFromTop >= currentStartAngle && angleFromTop < currentStartAngle + sweep) {
                            onSelectSlice(slice.category)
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
        val center = Offset(size.width / 2f, size.height / 2f)

        var startAngle = -90f

        // Draw Slices with Explosion effect when selected
        slices.forEach { slice ->
            val sweepAngle = (slice.percentage / 100f) * 360f
            val isSelected = slice.category == selectedCategory

            if (sweepAngle > 0.5f) {
                val midAngleRad = Math.toRadians((startAngle + sweepAngle / 2f).toDouble())

                // Explosion offset
                val explosionDist = if (isSelected) 14.dp.toPx() else 0f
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

                // Draw Leader Lines and Labels for significant slices when not selected
                if (slice.percentage >= 1.5f && !isSelected) {
                    val innerPoint = Offset(
                        (center.x + radius * 0.85f * cos(midAngleRad)).toFloat(),
                        (center.y + radius * 0.85f * sin(midAngleRad)).toFloat()
                    )
                    val outerPoint = Offset(
                        (center.x + (radius + 22.dp.toPx()) * cos(midAngleRad)).toFloat(),
                        (center.y + (radius + 22.dp.toPx()) * sin(midAngleRad)).toFloat()
                    )

                    // Line from slice to outer point
                    drawLine(
                        color = slice.color,
                        start = innerPoint,
                        end = outerPoint,
                        strokeWidth = 1.4f,
                        cap = StrokeCap.Round
                    )

                    // Horizontal stub
                    val isRightSide = outerPoint.x >= center.x
                    val endStub = Offset(
                        if (isRightSide) outerPoint.x + 16.dp.toPx() else outerPoint.x - 16.dp.toPx(),
                        outerPoint.y
                    )
                    drawLine(
                        color = slice.color,
                        start = outerPoint,
                        end = endStub,
                        strokeWidth = 1.4f,
                        cap = StrokeCap.Round
                    )

                    // Text drawing via Android native Canvas
                    val paint = android.graphics.Paint().apply {
                        color = android.graphics.Color.WHITE
                        textSize = 10.sp.toPx()
                        isAntiAlias = true
                        textAlign = if (isRightSide) android.graphics.Paint.Align.LEFT else android.graphics.Paint.Align.RIGHT
                    }

                    val catLabel = if (slice.category.length > 10) slice.category.take(9) + "…" else slice.category
                    val labelText = "$catLabel ${String.format(Locale.US, "%.0f", slice.percentage)}%"

                    drawContext.canvas.nativeCanvas.drawText(
                        labelText,
                        if (isRightSide) endStub.x + 3.dp.toPx() else endStub.x - 3.dp.toPx(),
                        endStub.y + 3.dp.toPx(),
                        paint
                    )
                }
            }
            startAngle += sweepAngle
        }
    }
}
