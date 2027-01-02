package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.TransactionEntity
import com.example.domain.AnalyticsPeriodKind
import com.example.domain.AppLanguage
import com.example.domain.CurrencyService
import com.example.domain.LanguageService
import com.example.ui.FinanceViewModel
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class AnalyticsTrendPoint(
    val index: Int,
    val monthLabel: String,
    val monthFullName: String,
    val monthIndex: Int,
    val year: Int,
    val amount: Double,
    val count: Int,
    val isCurrentSelectedMonth: Boolean
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryAnalyticsScreen(
    categoryName: String,
    viewModel: FinanceViewModel,
    isIncome: Boolean? = null,
    initialMonthCal: Calendar? = null,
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
    val accounts by viewModel.accounts.collectAsState()
    val baseCurrency by viewModel.baseCurrency.collectAsState()
    val analyticsPeriod by viewModel.analyticsPeriodState.collectAsState()
    val currentLanguage by viewModel.currentLanguage.collectAsState()

    // Respect the shared evaluator period (Day, Week, Month, Last 3 months, Year, Custom) AND account/type filters!
    var periodDropdownExpanded by remember { mutableStateOf(false) }
    val selectedMonthYear = remember(analyticsPeriod.anchorMillis) {
        Calendar.getInstance().apply { timeInMillis = analyticsPeriod.anchorMillis }
    }
    val dateLocale = remember(currentLanguage) {
        if (currentLanguage == AppLanguage.SWAHILI) Locale.forLanguageTag("sw-TZ") else Locale.US
    }
    val fullMonthYearFormat = remember(dateLocale) { SimpleDateFormat("MMMM yyyy", dateLocale) }
    val shortMonthFormat = remember(dateLocale) { SimpleDateFormat("MMM", dateLocale) }
    val dateGroupFormat = remember(dateLocale) { SimpleDateFormat("dd EEE MM.yyyy", dateLocale) }
    val detailDateFormat = remember(dateLocale) { SimpleDateFormat("dd MMM yyyy, hh:mm a", dateLocale) }
    var selectedTxForDetail by remember { mutableStateOf<TransactionEntity?>(null) }

    val (periodStartMillis, periodEndMillis) = remember(analyticsPeriod) { analyticsPeriod.resolveBounds() }
    val periodCompactText = remember(analyticsPeriod, currentLanguage) {
        when (analyticsPeriod.kind) {
            AnalyticsPeriodKind.DAY -> LanguageService.formatLocalizedDate(periodStartMillis, "d MMM yyyy", currentLanguage)
            AnalyticsPeriodKind.WEEK, AnalyticsPeriodKind.LAST_3_MONTHS, AnalyticsPeriodKind.CUSTOM ->
                "${LanguageService.formatLocalizedDate(periodStartMillis, "d MMM yyyy", currentLanguage)} – ${LanguageService.formatLocalizedDate(periodEndMillis, "d MMM yyyy", currentLanguage)}"
            AnalyticsPeriodKind.MONTH -> LanguageService.formatLocalizedDate(periodStartMillis, "MMMM yyyy", currentLanguage)
            AnalyticsPeriodKind.YEAR -> LanguageService.formatLocalizedDate(periodStartMillis, "yyyy", currentLanguage)
        }
    }
    val periodBannerText = run {
        val startStr = LanguageService.formatLocalizedDate(periodStartMillis, "d MMM yyyy", currentLanguage)
        val endStr = LanguageService.formatLocalizedDate(periodEndMillis, "d MMM yyyy", currentLanguage)
        when (analyticsPeriod.kind) {
            AnalyticsPeriodKind.DAY -> "${stringResource(R.string.label_daily)}: $startStr"
            AnalyticsPeriodKind.WEEK -> "${stringResource(R.string.label_weekly)}: $startStr – $endStr"
            AnalyticsPeriodKind.MONTH -> "${LanguageService.formatLocalizedDate(periodStartMillis, "MMMM yyyy", currentLanguage)}: $startStr – $endStr"
            AnalyticsPeriodKind.LAST_3_MONTHS -> "3M: $startStr – $endStr"
            AnalyticsPeriodKind.YEAR -> "${stringResource(R.string.label_year)} ${LanguageService.formatLocalizedDate(periodStartMillis, "yyyy", currentLanguage)}: $startStr – $endStr"
            AnalyticsPeriodKind.CUSTOM -> "${stringResource(R.string.label_custom)}: $startStr – $endStr"
        }
    }

    val curYear = selectedMonthYear.get(Calendar.YEAR)
    val curMonth = selectedMonthYear.get(Calendar.MONTH)

    val isIncomeCategory = remember(transactions, categoryName, isIncome, analyticsPeriod.typeFilter) {
        when {
            isIncome != null -> isIncome
            analyticsPeriod.typeFilter.equals("INCOME", ignoreCase = true) -> true
            analyticsPeriod.typeFilter.equals("EXPENSE", ignoreCase = true) -> false
            else -> {
                val allCatTx = transactions.filter { it.category.equals(categoryName, ignoreCase = true) }
                val inc = allCatTx.count { it.type.equals("INCOME", ignoreCase = true) }
                val exp = allCatTx.count { !it.type.equals("INCOME", ignoreCase = true) }
                inc > exp
            }
        }
    }

    // Filter transactions strictly by shared analyticsPeriod (exact bounds + active account filter + type)
    // NEVER switches to another period when empty!
    val periodAllTransactions = remember(transactions, analyticsPeriod) {
        analyticsPeriod.filterTransactions(transactions, overrideTypeFilter = null)
    }

    val categoryMonthTransactions = remember(periodAllTransactions, categoryName, isIncomeCategory) {
        periodAllTransactions.filter { tx ->
            val matchesCat = tx.category.equals(categoryName, ignoreCase = true)
            val matchesType = if (isIncomeCategory) tx.type.equals("INCOME", ignoreCase = true)
            else !tx.type.equals("INCOME", ignoreCase = true) && !tx.type.equals("TRANSFER", ignoreCase = true)
            matchesCat && matchesType
        }
    }

    val totalCategoryExpense = remember(categoryMonthTransactions, baseCurrency) {
        categoryMonthTransactions.sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
    }

    val totalMonthVolume = remember(periodAllTransactions, isIncomeCategory, baseCurrency) {
        if (isIncomeCategory) {
            periodAllTransactions.filter { it.type.equals("INCOME", ignoreCase = true) }
                .sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
        } else {
            periodAllTransactions.filter {
                !it.type.equals("INCOME", ignoreCase = true) && !it.type.equals("TRANSFER", ignoreCase = true)
            }.sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
        }
    }

    val categoryContributionPct = remember(totalCategoryExpense, totalMonthVolume) {
        if (totalMonthVolume > 0) {
            (totalCategoryExpense / totalMonthVolume) * 100.0
        } else 0.0
    }

    val catColor = remember(transactions, curYear, curMonth, categoryName, isIncomeCategory, baseCurrency) {
        if (isIncomeCategory) {
            ChartColorPalettes.getColorForCategory(categoryName, isIncome = true)
        } else {
            val cal = Calendar.getInstance()
            val monthExpenses = transactions.filter { tx ->
                cal.timeInMillis = tx.dateMillis
                cal.get(Calendar.YEAR) == curYear && cal.get(Calendar.MONTH) == curMonth &&
                        !tx.type.equals("INCOME", ignoreCase = true) && !tx.type.equals("TRANSFER", ignoreCase = true)
            }
            val ranked = monthExpenses.groupBy { it.category.ifBlank { "Other" } }
                .mapValues { entry -> entry.value.sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) } }
                .toList()
                .sortedByDescending { it.second }
                .map { it.first }
            val rankIdx = ranked.indexOfFirst { it.equals(categoryName, ignoreCase = true) }
            if (rankIdx != -1) {
                ChartColorPalettes.getRankedExpenseColor(rankIdx)
            } else {
                ChartColorPalettes.getRankedExpenseColor(0)
            }
        }
    }

    // Subcategories breakdown
    val subcategoryTotals = remember(categoryMonthTransactions, baseCurrency, totalCategoryExpense, isIncomeCategory) {
        val grouped = categoryMonthTransactions.filter {
            if (isIncomeCategory) it.type.equals("INCOME", ignoreCase = true)
            else !it.type.equals("INCOME", ignoreCase = true)
        }.groupBy { if (it.subcategory.isBlank()) "General" else it.subcategory }
            .mapValues { entry ->
                entry.value.sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
            }
            .toList()
            .sortedByDescending { it.second }

        val effTotal = if (totalCategoryExpense > 0) totalCategoryExpense else 1.0
        grouped.map { pair ->
            Triple(pair.first, ((pair.second / effTotal) * 100).toInt(), pair.second)
        }
    }

    // Active subcategory filter (null = "All")
    var selectedSubcategoryFilter by remember { mutableStateOf<String?>(null) }

    val isAnimationsEnabled by viewModel.isAnimationsEnabled.collectAsState()

    // Multi-month trend across backward months, current month, and front months (18 months total)
    // Keyed independently of selectedMonthYear so selecting points never re-generates or shifts the points!
    val baseAnchorCal = remember { Calendar.getInstance() }
    val anchorYear = baseAnchorCal.get(Calendar.YEAR)
    val anchorMonth = baseAnchorCal.get(Calendar.MONTH)

    val monthlyHistory = remember(
        transactions, categoryName, selectedSubcategoryFilter, baseCurrency, isIncomeCategory,
        shortMonthFormat, fullMonthYearFormat
    ) {
        val list = mutableListOf<AnalyticsTrendPoint>()
        val startOffset = -12 // 12 backward months
        val endOffset = 5    // 5 front months
        val txCal = Calendar.getInstance()

        for (i in startOffset..endOffset) {
            val mCal = (baseAnchorCal.clone() as Calendar).apply {
                add(Calendar.MONTH, i)
            }
            val mIdx = mCal.get(Calendar.MONTH)
            val yIdx = mCal.get(Calendar.YEAR)
            val mLabel = shortMonthFormat.format(mCal.time)
            val mFullName = fullMonthYearFormat.format(mCal.time)

            val matchingTx = transactions.filter { tx ->
                txCal.timeInMillis = tx.dateMillis
                val matchMonth = txCal.get(Calendar.MONTH) == mIdx && txCal.get(Calendar.YEAR) == yIdx
                val matchCat = tx.category.equals(categoryName, ignoreCase = true)
                val matchSub = selectedSubcategoryFilter == null ||
                        tx.subcategory.equals(selectedSubcategoryFilter, ignoreCase = true) ||
                        (selectedSubcategoryFilter == "General" && tx.subcategory.isBlank())
                val matchType = if (isIncomeCategory) tx.type.equals("INCOME", ignoreCase = true) else !tx.type.equals("INCOME", ignoreCase = true)
                matchMonth && matchCat && matchSub && matchType
            }
            val sum = matchingTx.sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
            val isCurrent = (mIdx == anchorMonth && yIdx == anchorYear)
            list.add(
                AnalyticsTrendPoint(
                    index = i - startOffset,
                    monthLabel = mLabel,
                    monthFullName = mFullName,
                    monthIndex = mIdx,
                    year = yIdx,
                    amount = sum,
                    count = matchingTx.size,
                    isCurrentSelectedMonth = isCurrent
                )
            )
        }
        list
    }

    val currentMonthIdx = remember(monthlyHistory) {
        val idx = monthlyHistory.indexOfFirst { it.isCurrentSelectedMonth }
        if (idx != -1) idx else 12.coerceAtMost(monthlyHistory.lastIndex)
    }

    // Interactive point selection & floating draggable pop-up state (synced with selectedMonthYear)
    var selectedPointIndex by remember { mutableStateOf<Int?>(currentMonthIdx) }
    var chartPopupOffsetX by remember { mutableFloatStateOf(0f) }
    var chartPopupOffsetY by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(curYear, curMonth, monthlyHistory) {
        val matchingIdx = monthlyHistory.indexOfFirst { it.year == curYear && it.monthIndex == curMonth }
        if (matchingIdx != -1) {
            selectedPointIndex = matchingIdx
        }
    }

    // Filtered entries for bottom list
    val entriesToDisplay = remember(categoryMonthTransactions, selectedSubcategoryFilter) {
        categoryMonthTransactions.filter { tx ->
            if (selectedSubcategoryFilter == null) true
            else if (selectedSubcategoryFilter == "General") tx.subcategory.isBlank()
            else tx.subcategory.equals(selectedSubcategoryFilter, ignoreCase = true)
        }.sortedByDescending { it.dateMillis }
    }

    // Group entries by date
    val groupedEntries = remember(entriesToDisplay, dateGroupFormat) {
        val cal = Calendar.getInstance()
        entriesToDisplay.groupBy { tx ->
            cal.timeInMillis = tx.dateMillis
            dateGroupFormat.format(cal.time)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0.dp),
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = categoryName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(end = 6.dp)
                        )

                        // Shared Period switcher: updates viewModel.analyticsPeriodState so going back reflects the new period!
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    viewModel.stepAnalyticsPeriod(-1)
                                    chartPopupOffsetX = 0f
                                    chartPopupOffsetY = 0f
                                },
                                modifier = Modifier.size(34.dp).testTag("category_period_prev")
                            ) {
                                Icon(Icons.Default.ChevronLeft, contentDescription = stringResource(R.string.action_previous), tint = Color.LightGray)
                            }
                            Box {
                                val currentPeriodKindLabel = when (analyticsPeriod.kind) {
                                    AnalyticsPeriodKind.DAY -> stringResource(R.string.label_daily)
                                    AnalyticsPeriodKind.WEEK -> stringResource(R.string.label_weekly)
                                    AnalyticsPeriodKind.MONTH -> stringResource(R.string.label_month)
                                    AnalyticsPeriodKind.LAST_3_MONTHS -> "3M"
                                    AnalyticsPeriodKind.YEAR -> stringResource(R.string.label_year)
                                    AnalyticsPeriodKind.CUSTOM -> stringResource(R.string.label_custom)
                                }
                                Text(
                                    text = currentPeriodKindLabel,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MintAccent,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier
                                        .clickable { periodDropdownExpanded = true }
                                        .padding(horizontal = 4.dp, vertical = 4.dp)
                                        .testTag("category_period_dropdown")
                                )
                                DropdownMenu(
                                    expanded = periodDropdownExpanded,
                                    onDismissRequest = { periodDropdownExpanded = false }
                                ) {
                                    AnalyticsPeriodKind.entries.filter { it != AnalyticsPeriodKind.CUSTOM }.forEach { kind ->
                                        val kindLabel = when (kind) {
                                            AnalyticsPeriodKind.DAY -> stringResource(R.string.label_daily)
                                            AnalyticsPeriodKind.WEEK -> stringResource(R.string.label_weekly)
                                            AnalyticsPeriodKind.MONTH -> stringResource(R.string.label_month)
                                            AnalyticsPeriodKind.LAST_3_MONTHS -> "3M"
                                            AnalyticsPeriodKind.YEAR -> stringResource(R.string.label_year)
                                            AnalyticsPeriodKind.CUSTOM -> stringResource(R.string.label_custom)
                                        }
                                        DropdownMenuItem(
                                            text = { Text(kindLabel, fontWeight = if (analyticsPeriod.kind == kind) FontWeight.Bold else FontWeight.Normal) },
                                            onClick = {
                                                viewModel.setAnalyticsPeriodKind(kind)
                                                periodDropdownExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                            IconButton(
                                onClick = {
                                    viewModel.stepAnalyticsPeriod(1)
                                    chartPopupOffsetX = 0f
                                    chartPopupOffsetY = 0f
                                },
                                modifier = Modifier.size(34.dp).testTag("category_period_next")
                            ) {
                                Icon(Icons.Default.ChevronRight, contentDescription = stringResource(R.string.action_next), tint = Color.LightGray)
                            }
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
                ),
                windowInsets = WindowInsets(0.dp)
            )
        },
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(Color(0xFF1E1E24))
                .testTag("category_analytics_screen"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Active Period & Filter Banner at the top of Category Detail screen
            item(key = "category_active_period_banner") {
                val filteredAccountName = analyticsPeriod.accountFilterId?.let { id -> accounts.find { it.id == id }?.name }
                Surface(
                    color = Color(0xFF1F2A38),
                    border = BorderStroke(1.dp, MintAccent.copy(alpha = 0.45f)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().testTag("category_period_banner")
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = periodBannerText,
                            color = MintAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (filteredAccountName != null || selectedSubcategoryFilter != null) {
                            val typeLabel = stringResource(if (isIncomeCategory) R.string.cat_analytics_type_income else R.string.cat_analytics_type_expense)
                            val accPart = filteredAccountName?.let { stringResource(R.string.cat_analytics_account_val, it) }
                            val subPart = selectedSubcategoryFilter?.let {
                                val subDisp = if (it == "General") stringResource(R.string.label_general) else it
                                stringResource(R.string.cat_analytics_sub_val, subDisp)
                            }
                            Text(
                                text = listOfNotNull(typeLabel, accPart, subPart).joinToString(" · "),
                                color = Color(0xFFCBD5E1),
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }

            // Category Summary Header Card
            item {
                Surface(
                    color = Color(0xFF272730),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            ) {
                                Box(modifier = Modifier.size(10.dp).background(catColor, CircleShape))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = categoryName,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 17.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = periodCompactText,
                                color = Color(0xFF94A3B8),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Column {
                                Text(
                                    text = stringResource(if (isIncomeCategory) R.string.home_total_income else R.string.label_total),
                                    color = Color(0xFF94A3B8),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = CurrencyService.formatDisplayAmount(totalCategoryExpense, baseCurrency, withSuffixSlashEquals = true),
                                    color = Color.White,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            // Percentage contribution pill badge
                            Surface(
                                color = if (isIncomeCategory) Color(0xFF10B981).copy(alpha = 0.2f) else Color(0xFFEF5350).copy(alpha = 0.2f),
                                border = BorderStroke(1.dp, if (isIncomeCategory) Color(0xFF10B981) else Color(0xFFEF5350)),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${String.format(Locale.US, "%.1f", categoryContributionPct)}%",
                                        color = if (isIncomeCategory) Color(0xFFA7F3D0) else Color(0xFFFF8A80),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = stringResource(R.string.cat_analytics_contribution),
                                        color = Color(0xFFCBD5E1),
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Subcategories Breakdown Rows (Acts as interactive filters for the chart)
            item {
                Surface(
                    color = Color(0xFF272730),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(8.dp)) {
                        // Subcategories Table Header
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.label_subcategory),
                                color = Color(0xFF94A3B8),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "%",
                                    color = Color(0xFF94A3B8),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(end = 24.dp)
                                )
                                Text(
                                    text = stringResource(R.string.label_amount),
                                    color = Color(0xFF94A3B8),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        HorizontalDivider(color = Color(0xFF383842), thickness = 0.5.dp, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))

                        // "All" filter row
                        val isAllSelected = selectedSubcategoryFilter == null
                        val allRowBg = if (isAllSelected) {
                            if (!isIncomeCategory) Color(0xFF6B2626) else Color(0xFF1E4636)
                        } else {
                            Color.Transparent
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(allRowBg)
                                .clickable { selectedSubcategoryFilter = null }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .background(catColor, CircleShape)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.type_all), color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("100%", color = SlateGrey400, fontSize = 12.sp, modifier = Modifier.padding(end = 16.dp))
                                Text(
                                    CurrencyService.formatDisplayAmount(totalCategoryExpense, baseCurrency, withSuffixSlashEquals = true),
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                        }

                        HorizontalDivider(color = Color(0xFF383842), thickness = 0.5.dp, modifier = Modifier.padding(vertical = 4.dp))

                        // Individual subcategories
                        subcategoryTotals.forEach { (subName, pct, amt) ->
                            val isSelected = selectedSubcategoryFilter == subName
                            val subDisplayName = if (subName == "General") stringResource(R.string.label_general) else subName
                            val subColor = remember(categoryName, subName, isIncomeCategory) {
                                ChartColorPalettes.getColorForSubcategory(categoryName, subName, isIncomeCategory).ensureDarkSurfaceReadable()
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (isSelected) Color(0xFF3B3B48) else Color.Transparent)
                                    .clickable {
                                        selectedSubcategoryFilter = if (isSelected) null else subName
                                    }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .background(subColor, CircleShape)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(subDisplayName, color = Color.White, fontSize = 13.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("$pct%", color = SlateGrey400, fontSize = 12.sp, modifier = Modifier.padding(end = 16.dp))
                                    Text(
                                        CurrencyService.formatDisplayAmount(amt, baseCurrency, withSuffixSlashEquals = true),
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Multi-Month Trend Line Chart with Interactive Points & Floating Draggable Pop-up
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF272730), RoundedCornerShape(10.dp))
                        .padding(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(if (isIncomeCategory) R.string.cat_analytics_income_tracker else R.string.cat_analytics_expense_tracker),
                            color = Color.LightGray,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            modifier = Modifier.weight(1f).padding(end = 6.dp)
                        )
                        Text(
                            text = stringResource(R.string.cat_analytics_tap_points),
                            color = Color(0xFF90CAF9),
                            fontSize = 10.5.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    MultiMonthTrendLineChart(
                        data = monthlyHistory,
                        selectedPointIndex = selectedPointIndex,
                        categoryName = categoryName,
                        selectedSubcategory = selectedSubcategoryFilter,
                        baseCurrency = baseCurrency,
                        isIncome = isIncomeCategory,
                        categoryColor = catColor,
                        isAnimationsEnabled = isAnimationsEnabled,
                        popupOffsetX = chartPopupOffsetX,
                        popupOffsetY = chartPopupOffsetY,
                        onDragPopup = { dx, dy ->
                            chartPopupOffsetX += dx
                            chartPopupOffsetY += dy
                        },
                        onSetPopupOffset = { x, y ->
                            chartPopupOffsetX = x
                            chartPopupOffsetY = y
                        },
                        onSelectPoint = { pt ->
                            selectedPointIndex = pt.index
                            // Selecting the point shows details without moving or recomputing the point position!
                        },
                        onDismissPopup = {
                            selectedPointIndex = null
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(235.dp)
                    )
                }
            }

            // Entries List Grouped by Date
            if (groupedEntries.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            stringResource(R.string.cat_analytics_no_entries, periodBannerText),
                            color = SlateGrey400,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                groupedEntries.forEach { (dateStr, entries) ->
                    item(key = "cat_date_hdr_$dateStr") {
                        // Date Header bar: Day | Date | Total Income / Expense (converted to baseCurrency)
                        val dayIncome = entries.filter { it.type == "INCOME" }
                            .sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
                        val dayExpense = entries.filter { it.type != "INCOME" && it.type != "TRANSFER" }
                            .sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
                        val useSlash = CurrencyService.isTshCurrency(baseCurrency)

                        Surface(
                            color = Color(0xFF2D2D36),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = dateStr,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(
                                        CurrencyService.formatDisplayAmount(dayIncome, baseCurrency, withSuffixSlashEquals = useSlash),
                                        color = Color(0xFF90CAF9),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    Text(
                                        CurrencyService.formatDisplayAmount(dayExpense, baseCurrency, withSuffixSlashEquals = useSlash),
                                        color = Color(0xFFEF9A9A),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }

                    items(entries, key = { it.id }) { tx ->
                        val accountId = if (tx.type.equals("INCOME", ignoreCase = true)) {
                            tx.toAccountId ?: tx.fromAccountId
                        } else {
                            tx.fromAccountId ?: tx.toAccountId
                        }
                        val acc = accounts.find { it.id == accountId }
                        Surface(
                            color = Color(0xFF22222A),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp)
                                .clickable { selectedTxForDetail = tx }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(0.30f)) {
                                    Text(
                                        text = tx.category,
                                        color = Color(0xFF94A3B8),
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (tx.subcategory.isNotBlank()) tx.subcategory else stringResource(R.string.label_general),
                                        color = Color(0xFFCBD5E1),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Column(modifier = Modifier.weight(0.42f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        val rowDisplayTitle = if (
                                            tx.type.equals("TRANSFER", ignoreCase = true) &&
                                            (tx.title.startsWith("Transfer:", ignoreCase = true) || tx.title.startsWith("Hamisha", ignoreCase = true))
                                        ) {
                                            val fromA = tx.fromAccountId?.let { id -> accounts.find { it.id == id } }
                                            val toA = tx.toAccountId?.let { id -> accounts.find { it.id == id } }
                                            if (fromA != null && toA != null) stringResource(R.string.label_transfer_title, fromA.name, toA.name)
                                            else tx.title
                                        } else {
                                            tx.title
                                        }
                                        Text(
                                            text = rowDisplayTitle,
                                            color = Color.White,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 12.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (tx.notes.isNotBlank()) {
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = tx.notes,
                                                color = Color(0xFF94A3B8),
                                                fontSize = 10.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    Text(
                                        text = acc?.name ?: stringResource(R.string.label_unassigned),
                                        color = SlateGrey400,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = CurrencyService.formatDisplayAmount(tx.amount, tx.currency, withSuffixSlashEquals = CurrencyService.isTshCurrency(tx.currency)),
                                    color = if (tx.type == "INCOME") Color(0xFF60A5FA) else Color(0xFFF87171),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.5.sp,
                                    textAlign = TextAlign.End,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(0.28f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Transaction Detail Dialog when tapping a row
    selectedTxForDetail?.let { tx ->
        val accId = if (tx.type.equals("INCOME", ignoreCase = true)) {
            tx.toAccountId ?: tx.fromAccountId
        } else {
            tx.fromAccountId ?: tx.toAccountId
        }
        val accName = accounts.find { it.id == accId }?.name ?: stringResource(R.string.label_unassigned)
        val detailDisplayTitle = if (
            tx.type.equals("TRANSFER", ignoreCase = true) &&
            (tx.title.startsWith("Transfer:", ignoreCase = true) || tx.title.startsWith("Hamisha", ignoreCase = true))
        ) {
            val fromA = tx.fromAccountId?.let { id -> accounts.find { it.id == id } }
            val toA = tx.toAccountId?.let { id -> accounts.find { it.id == id } }
            if (fromA != null && toA != null) stringResource(R.string.label_transfer_title, fromA.name, toA.name)
            else tx.title.ifBlank { tx.category }
        } else {
            tx.title.ifBlank { tx.category }
        }
        val txTypeLabel = when {
            tx.type.equals("INCOME", ignoreCase = true) -> stringResource(R.string.type_income)
            tx.type.equals("TRANSFER", ignoreCase = true) -> stringResource(R.string.type_transfer)
            else -> stringResource(R.string.type_expense)
        }
        AlertDialog(
            onDismissRequest = { selectedTxForDetail = null },
            title = {
                Text(
                    text = detailDisplayTitle,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "$txTypeLabel • ${CurrencyService.format(tx.amount, tx.currency)}",
                        fontWeight = FontWeight.Bold,
                        color = if (tx.type.equals("INCOME", ignoreCase = true)) ForestGreenPrimary else ExpenseRed,
                        fontSize = 15.sp
                    )
                    HorizontalDivider()
                    Text(
                        stringResource(
                            R.string.acc_detail_category_val,
                            if (tx.subcategory.isNotBlank()) "${tx.category} • ${tx.subcategory}" else tx.category
                        ),
                        fontSize = 13.sp
                    )
                    Text(stringResource(R.string.cat_analytics_account_val, accName), fontSize = 13.sp)
                    Text(stringResource(R.string.acc_detail_date_val, detailDateFormat.format(Date(tx.dateMillis))), fontSize = 13.sp)
                    if (tx.notes.isNotBlank()) {
                        Text(stringResource(R.string.acc_detail_notes_val, tx.notes), fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
}

@Composable
fun MultiMonthTrendLineChart(
    data: List<AnalyticsTrendPoint>,
    selectedPointIndex: Int?,
    categoryName: String,
    selectedSubcategory: String?,
    baseCurrency: String,
    isIncome: Boolean = false,
    categoryColor: Color? = null,
    isAnimationsEnabled: Boolean = true,
    popupOffsetX: Float,
    popupOffsetY: Float,
    onDragPopup: (Float, Float) -> Unit,
    onSetPopupOffset: (Float, Float) -> Unit,
    onSelectPoint: (AnalyticsTrendPoint) -> Unit,
    onDismissPopup: () -> Unit,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val density = LocalDensity.current
    val pxPerMonth = with(density) { 68.dp.toPx() }
    val leadOffsetPx = with(density) { 90.dp.toPx() }
    val stepScrollPx = with(density) { 220.dp.toPx() }
    var chartContainerSize by remember { mutableStateOf(IntSize.Zero) }

    val latestData by rememberUpdatedState(data)
    val latestOnSelectPoint by rememberUpdatedState(onSelectPoint)
    val latestPopupOffsetX by rememberUpdatedState(popupOffsetX)
    val latestPopupOffsetY by rememberUpdatedState(popupOffsetY)
    val latestOnSetPopupOffset by rememberUpdatedState(onSetPopupOffset)

    // Hoisted native Paints
    val yAxisPaint = remember(density) {
        android.graphics.Paint().apply {
            color = android.graphics.Color.parseColor("#94A3B8")
            textSize = with(density) { 8.5.sp.toPx() }
            textAlign = android.graphics.Paint.Align.RIGHT
            isAntiAlias = true
        }
    }
    val xPaint = remember(density) {
        android.graphics.Paint().apply {
            color = android.graphics.Color.LTGRAY
            textSize = with(density) { 9.sp.toPx() }
            textAlign = android.graphics.Paint.Align.CENTER
            isAntiAlias = true
        }
    }
    val activeXPaint = remember(density) {
        android.graphics.Paint().apply {
            color = android.graphics.Color.WHITE
            textSize = with(density) { 9.5.sp.toPx() }
            textAlign = android.graphics.Paint.Align.CENTER
            isFakeBoldText = true
            isAntiAlias = true
        }
    }

    val chartAccent = remember(categoryName, selectedSubcategory, isIncome, categoryColor) {
        val raw = if (!selectedSubcategory.isNullOrBlank()) {
            ChartColorPalettes.getColorForSubcategory(categoryName, selectedSubcategory, isIncome)
        } else if (categoryColor != null) {
            categoryColor
        } else {
            ChartColorPalettes.getColorForCategory(categoryName, isIncome)
        }
        raw.ensureDarkSurfaceReadable()
    }

    // Auto-scroll to center the selected/current month using real pixel conversion
    val currentMonthIndex = remember(data) {
        val idx = data.indexOfFirst { it.isCurrentSelectedMonth }
        if (idx != -1) idx else data.size / 2
    }
    LaunchedEffect(data, selectedPointIndex) {
        if (data.isNotEmpty()) {
            val focusIdx = selectedPointIndex ?: currentMonthIndex
            val targetPx = (focusIdx * pxPerMonth - leadOffsetPx).roundToInt().coerceAtLeast(0)
            scrollState.animateScrollTo(targetPx)
        }
    }

    val maxAmount = remember(data) {
        (data.maxOfOrNull { it.amount } ?: 1000.0).coerceAtLeast(1000.0)
    }

    val animProgress = remember { Animatable(if (isAnimationsEnabled) 0f else 1f) }
    LaunchedEffect(data, isAnimationsEnabled) {
        if (isAnimationsEnabled) {
            animProgress.snapTo(0f)
            animProgress.animateTo(1f, tween(600, easing = FastOutSlowInEasing))
        } else {
            animProgress.snapTo(1f)
        }
    }

    Column(modifier = modifier) {
        // X-Axis Navigation & Time Controls Bar (compact for 360dp screens)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = Color(0xFF1E2430),
                modifier = Modifier
                    .clickable {
                        coroutineScope.launch {
                            scrollState.animateScrollBy(-stepScrollPx)
                        }
                    }
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.ChevronLeft,
                        contentDescription = stringResource(R.string.acc_stats_scroll_back),
                        tint = Color.LightGray,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(stringResource(R.string.action_back), fontSize = 10.5.sp, color = Color.LightGray, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                }
            }

            Surface(
                shape = RoundedCornerShape(6.dp),
                color = if (data.getOrNull(selectedPointIndex ?: -1)?.isCurrentSelectedMonth == true)
                    MintAccent.copy(alpha = 0.22f) else Color(0xFF1E2430),
                border = BorderStroke(0.8.dp, if (data.getOrNull(selectedPointIndex ?: -1)?.isCurrentSelectedMonth == true) MintAccent else Color.Transparent),
                modifier = Modifier
                    .clickable {
                        coroutineScope.launch {
                            val targetPx = (currentMonthIndex * pxPerMonth - leadOffsetPx).roundToInt().coerceAtLeast(0)
                            scrollState.animateScrollTo(targetPx)
                        }
                        data.getOrNull(currentMonthIndex)?.let { onSelectPoint(it) }
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(stringResource(R.string.label_today), fontSize = 10.5.sp, color = PureWhite, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            }

            Surface(
                shape = RoundedCornerShape(6.dp),
                color = Color(0xFF1E2430),
                modifier = Modifier
                    .clickable {
                        coroutineScope.launch {
                            scrollState.animateScrollBy(stepScrollPx)
                        }
                    }
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.action_next), fontSize = 10.5.sp, color = Color.LightGray, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = stringResource(R.string.acc_stats_scroll_forward),
                        tint = Color.LightGray,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            Text(
                text = stringResource(R.string.acc_stats_swipe),
                fontSize = 10.sp,
                color = SlateGrey400,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false
            )
        }

        // Main Chart Area: Left Fixed Y-Axis + Right Horizontally Scrollable Trend Canvas
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .onSizeChanged { chartContainerSize = it }
        ) {
            Row(modifier = Modifier.fillMaxSize()) {
                // Fixed Sticky Y-Axis Column (Doesn't scroll away!)
                Box(
                    modifier = Modifier
                        .width(42.dp)
                        .fillMaxHeight()
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val paddingTop = 14.dp.toPx()
                        val paddingBottom = 26.dp.toPx()
                        val chartHeight = size.height - paddingTop - paddingBottom
                        val ySteps = listOf(0.0, maxAmount / 2.0, maxAmount)
                        ySteps.forEach { stepVal ->
                            val ratio = (stepVal / maxAmount).toFloat()
                            val yPos = paddingTop + chartHeight * (1f - ratio)
                            val label = when {
                                stepVal >= 1_000_000 -> "${(stepVal / 1_000_000).toInt()}M"
                                stepVal >= 1_000 -> "${(stepVal / 1_000).toInt()}k"
                                else -> "${stepVal.toInt()}"
                            }
                            drawContext.canvas.nativeCanvas.drawText(
                                label,
                                size.width - 4.dp.toPx(),
                                yPos + 3.dp.toPx(),
                                yAxisPaint
                            )
                        }
                    }
                }

                // Scrollable X-Axis Canvas
                val totalCanvasWidth = (data.size * 68).dp.coerceAtLeast(360.dp)

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .horizontalScroll(scrollState)
                ) {
                    Canvas(
                        modifier = Modifier
                            .width(totalCanvasWidth)
                            .fillMaxHeight()
                            .pointerInput(Unit) {
                                detectTapGestures { tapOffset ->
                                    val currentData = latestData
                                    val paddingLeft = 24.dp.toPx()
                                    val paddingRight = 24.dp.toPx()
                                    val chartWidth = size.width - paddingLeft - paddingRight
                                    if (currentData.isNotEmpty()) {
                                        val xSpacing = chartWidth / (currentData.size - 1).coerceAtLeast(1)
                                        val tapped = currentData.minByOrNull { pt ->
                                            val ptX = paddingLeft + pt.index * xSpacing
                                            abs(tapOffset.x - ptX)
                                        }
                                        if (tapped != null) {
                                            val ptX = paddingLeft + tapped.index * xSpacing
                                            if (abs(tapOffset.x - ptX) <= xSpacing * 0.65f) {
                                                latestOnSelectPoint(tapped)
                                            }
                                        }
                                    }
                                }
                            }
                    ) {
                        val paddingLeft = 24.dp.toPx()
                        val paddingRight = 24.dp.toPx()
                        val paddingBottom = 26.dp.toPx()
                        val paddingTop = 14.dp.toPx()

                        val chartWidth = size.width - paddingLeft - paddingRight
                        val chartHeight = size.height - paddingTop - paddingBottom

                        // Horizontal background grid lines
                        val ySteps = listOf(0.0, maxAmount / 2.0, maxAmount)
                        ySteps.forEach { stepVal ->
                            val ratio = (stepVal / maxAmount).toFloat()
                            val yPos = paddingTop + chartHeight * (1f - ratio)
                            drawLine(
                                color = Color.White.copy(alpha = 0.07f),
                                start = Offset(0f, yPos),
                                end = Offset(size.width, yPos),
                                strokeWidth = 1f
                            )
                        }

                        if (data.isEmpty()) return@Canvas

                        val xSpacing = chartWidth / (data.size - 1).coerceAtLeast(1)
                        val points = data.map { pt ->
                            val x = paddingLeft + pt.index * xSpacing
                            val ratio = (pt.amount / maxAmount).toFloat().coerceIn(0f, 1f)
                            val y = paddingTop + chartHeight * (1f - ratio)
                            Offset(x, y)
                        }

                        val progress = animProgress.value
                        val baselineY = paddingTop + chartHeight

                        // Smooth left-to-right clip reveal of full curve + gradient area fill
                        if (points.size >= 2) {
                            val linePath = Path().apply {
                                moveTo(points.first().x, points.first().y)
                                for (i in 1 until points.size) {
                                    val prev = points[i - 1]
                                    val curr = points[i]
                                    val midX = (prev.x + curr.x) / 2f
                                    cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
                                }
                            }
                            val areaPath = Path().apply {
                                addPath(linePath)
                                lineTo(points.last().x, baselineY)
                                lineTo(points.first().x, baselineY)
                                close()
                            }
                            val revealRight = paddingLeft + chartWidth * progress
                            clipRect(right = revealRight) {
                                drawPath(
                                    path = areaPath,
                                    brush = Brush.verticalGradient(
                                        colors = listOf(
                                            chartAccent.copy(alpha = 0.22f),
                                            Color.Transparent
                                        ),
                                        startY = paddingTop,
                                        endY = baselineY
                                    )
                                )
                                drawPath(
                                    path = linePath,
                                    color = chartAccent,
                                    style = Stroke(
                                        width = 2.5.dp.toPx(),
                                        cap = StrokeCap.Round,
                                        join = StrokeJoin.Round
                                    )
                                )
                            }
                        }

                        // Draw vertical guide line for selected point
                        selectedPointIndex?.let { selIdx ->
                            if (selIdx in points.indices) {
                                val selPt = points[selIdx]
                                drawLine(
                                    color = chartAccent.copy(alpha = 0.6f),
                                    start = Offset(selPt.x, paddingTop),
                                    end = Offset(selPt.x, size.height - paddingBottom),
                                    strokeWidth = 1.5.dp.toPx(),
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
                                )
                            }
                        }

                        points.forEachIndexed { idx, pt ->
                            val isSelected = idx == selectedPointIndex
                            val isCurrent = data[idx].isCurrentSelectedMonth

                            if (isSelected || isCurrent) {
                                drawCircle(
                                    color = chartAccent.copy(alpha = 0.35f),
                                    radius = 8.5.dp.toPx(),
                                    center = pt
                                )
                                drawCircle(
                                    color = Color.White,
                                    radius = 4.5.dp.toPx(),
                                    center = pt
                                )
                                drawCircle(
                                    color = chartAccent,
                                    radius = 3.dp.toPx(),
                                    center = pt
                                )
                            } else {
                                drawCircle(
                                    color = Color.White,
                                    radius = 3.dp.toPx(),
                                    center = pt
                                )
                                drawCircle(
                                    color = chartAccent,
                                    radius = 1.8.dp.toPx(),
                                    center = pt
                                )
                            }

                            // Month Label below
                            drawContext.canvas.nativeCanvas.drawText(
                                data[idx].monthLabel,
                                pt.x,
                                size.height - 6.dp.toPx(),
                                if (isSelected || isCurrent) activeXPaint else xPaint
                            )
                        }
                    }
                }
            }

            // Compact Information Pop-up Card with smooth AnimatedVisibility
            val currentActivePoint = selectedPointIndex?.let { data.getOrNull(it) }
            var cachedActivePoint by remember { mutableStateOf(currentActivePoint) }
            LaunchedEffect(currentActivePoint) {
                if (currentActivePoint != null) cachedActivePoint = currentActivePoint
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = currentActivePoint != null,
                enter = if (isAnimationsEnabled) fadeIn() + scaleIn(initialScale = 0.88f) else fadeIn(tween(0)),
                exit = if (isAnimationsEnabled) fadeOut() + scaleOut(targetScale = 0.88f) else fadeOut(tween(0)),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .offset { IntOffset(popupOffsetX.roundToInt(), popupOffsetY.roundToInt()) }
            ) {
                val activePoint = cachedActivePoint ?: return@AnimatedVisibility
                Surface(
                    color = SlateGrey900.copy(alpha = 0.96f),
                    shape = RoundedCornerShape(8.dp),
                    shadowElevation = 6.dp,
                    border = BorderStroke(1.dp, chartAccent.copy(alpha = 0.75f)),
                    modifier = Modifier
                        .pointerInput(chartContainerSize) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                val maxLeft = -(chartContainerSize.width - 140.dp.toPx()).coerceAtLeast(0f)
                                val maxDown = (chartContainerSize.height - 68.dp.toPx()).coerceAtLeast(0f)
                                val nextX = (latestPopupOffsetX + dragAmount.x).coerceIn(maxLeft, 0f)
                                val nextY = (latestPopupOffsetY + dragAmount.y).coerceIn(0f, maxDown)
                                latestOnSetPopupOffset(nextX, nextY)
                            }
                        }
                        .wrapContentSize()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.widthIn(min = 90.dp)
                        ) {
                            Text(
                                text = activePoint.monthFullName,
                                color = SlateGrey300,
                                fontWeight = FontWeight.Medium,
                                fontSize = 11.sp
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            IconButton(
                                onClick = onDismissPopup,
                                modifier = Modifier.size(20.dp)
                            ) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = stringResource(R.string.action_close),
                                    tint = SlateGrey400,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = CurrencyService.formatDisplayAmount(activePoint.amount, baseCurrency, withSuffixSlashEquals = true),
                            color = PureWhite,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 14.5.sp
                        )
                    }
                }
            }
        }
    }
}
