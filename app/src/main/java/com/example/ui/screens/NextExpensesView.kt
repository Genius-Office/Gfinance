package com.example.ui.screens

import android.app.DatePickerDialog
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.NextExpenseEntity
import com.example.domain.CategoryRegistry
import com.example.domain.CurrencyService
import com.example.domain.DateCountdownUtil
import com.example.domain.NextExpenseOrganizer
import com.example.ui.FinanceViewModel
import com.example.ui.NextExpenseSortOption
import com.example.ui.theme.*
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

internal data class ExpenseGroupVisual(
    val accentColor: Color,
    val containerColor: Color,
    val icon: ImageVector
)

internal fun expenseGroupVisual(group: String): ExpenseGroupVisual {
    return when (NextExpenseOrganizer.normalizeGroup(group).lowercase(Locale.ROOT)) {
        "family" -> ExpenseGroupVisual(ForestGreenPrimary, PaleGreenContainer, Icons.Default.Home)
        "career" -> ExpenseGroupVisual(NavyPrimary, NavyLightContainer, Icons.Default.Work)
        "social life" -> ExpenseGroupVisual(GracedGold, Color(0xFFFEF3C7), Icons.Default.Groups)
        "health" -> ExpenseGroupVisual(ExpenseRed, Color(0xFFFEE2E2), Icons.Default.Favorite)
        "home & bills" -> ExpenseGroupVisual(Color(0xFF0F766E), Color(0xFFCCFBF1), Icons.Default.ReceiptLong)
        "personal" -> ExpenseGroupVisual(Color(0xFF4338CA), Color(0xFFE0E7FF), Icons.Default.Person)
        else -> ExpenseGroupVisual(SlateGrey700, SlateGrey100, Icons.Default.Label)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NextExpensesView(
    viewModel: FinanceViewModel,
    modifier: Modifier = Modifier,
    onOpenAddPlan: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val nextExpenses by viewModel.nextExpenses.collectAsState()
    val baseCurrency by viewModel.baseCurrency.collectAsState()
    val currencySymbol = CurrencyService.getSymbol(baseCurrency)
    val sortOption by viewModel.nextExpenseSortOption.collectAsState()
    val selectedGroupFilter by viewModel.selectedNextExpenseGroupFilter.collectAsState()

    // Month Navigation State (Default to current month/year, e.g. September 2026)
    var selectedCal by remember {
        mutableStateOf(Calendar.getInstance().apply {
            // Set to 1st of month for clean date math
            set(Calendar.DAY_OF_MONTH, 1)
        })
    }

    var isCalendarExpanded by remember { mutableStateOf(false) }
    var showSortDialog by remember { mutableStateOf(false) }
    var showAddDialog by remember { mutableStateOf(false) }
    var expenseToDetail by remember { mutableStateOf<NextExpenseEntity?>(null) }
    var expenseToEdit by remember { mutableStateOf<NextExpenseEntity?>(null) }
    var selectedDayFilter by remember { mutableStateOf<Int?>(null) } // null = all days in month

    val monthFormat = remember { SimpleDateFormat("MMMM", Locale.US) }
    val yearFormat = remember { SimpleDateFormat("yyyy", Locale.US) }
    val currentMonthName = remember(selectedCal.timeInMillis) { monthFormat.format(selectedCal.time) }
    val currentYearName = remember(selectedCal.timeInMillis) { yearFormat.format(selectedCal.time) }

    val selectedMonthInt = selectedCal.get(Calendar.MONTH)
    val selectedYearInt = selectedCal.get(Calendar.YEAR)

    // Number formatter for clear integer amounts like 865,000 / 50,000
    val numberFormatter = remember {
        NumberFormat.getNumberInstance(Locale.US).apply {
            maximumFractionDigits = 0
            minimumFractionDigits = 0
        }
    }

    // Filter next expenses for the selected month
    val monthExpenses = remember(nextExpenses, selectedMonthInt, selectedYearInt) {
        nextExpenses.filter { item ->
            when (item.recurrenceType) {
                "MONTHLY" -> {
                    // Monthly expenses recur every month
                    true
                }
                "NO_MONTHS" -> {
                    val itemCal = Calendar.getInstance().apply { timeInMillis = item.nextDueDateMillis }
                    itemCal.get(Calendar.MONTH) == selectedMonthInt && itemCal.get(Calendar.YEAR) == selectedYearInt
                }
                "CUSTOMIZABLE" -> {
                    // Customizable interval - check if next due date falls in or repeats into this month
                    val itemCal = Calendar.getInstance().apply { timeInMillis = item.nextDueDateMillis }
                    val isSameMonth = itemCal.get(Calendar.MONTH) == selectedMonthInt && itemCal.get(Calendar.YEAR) == selectedYearInt
                    isSameMonth || item.recurrenceType == "CUSTOMIZABLE"
                }
                else -> true
            }
        }
    }

    // Days in current selected month that have planned expenses
    val daysWithExpenses = remember(monthExpenses, selectedMonthInt, selectedYearInt) {
        val daysMap = mutableMapOf<Int, MutableList<NextExpenseEntity>>()
        monthExpenses.forEach { exp ->
            val expCal = Calendar.getInstance().apply { timeInMillis = exp.nextDueDateMillis }
            val day = when (exp.recurrenceType) {
                "MONTHLY" -> expCal.get(Calendar.DAY_OF_MONTH)
                else -> {
                    if (expCal.get(Calendar.MONTH) == selectedMonthInt && expCal.get(Calendar.YEAR) == selectedYearInt) {
                        expCal.get(Calendar.DAY_OF_MONTH)
                    } else null
                }
            }
            if (day != null) {
                daysMap.getOrPut(day) { mutableListOf() }.add(exp)
            }
        }
        daysMap
    }

    // Further filter by selected specific day if user tapped on calendar day
    val dayFilteredExpenses = remember(monthExpenses, selectedDayFilter) {
        if (selectedDayFilter == null) {
            monthExpenses
        } else {
            monthExpenses.filter { exp ->
                val expCal = Calendar.getInstance().apply { timeInMillis = exp.nextDueDateMillis }
                val day = expCal.get(Calendar.DAY_OF_MONTH)
                day == selectedDayFilter
            }
        }
    }

    // Available expense groups across planned items & core presets
    val availableGroupFilters = remember(nextExpenses) {
        NextExpenseOrganizer.availableFilterGroups(nextExpenses)
    }

    // Filter by selected expense group ("ALL" or single group like "Family", "Career", "Social Life", "Health", ...)
    val groupFilteredExpenses = remember(dayFilteredExpenses, selectedGroupFilter) {
        NextExpenseOrganizer.filterByGroup(dayFilteredExpenses, selectedGroupFilter)
    }

    // Sort upcoming expenses according to Up Next / Amount / Letter / Entry / Related
    val sortedExpenses = remember(groupFilteredExpenses, sortOption) {
        NextExpenseOrganizer.sortExpenses(groupFilteredExpenses, sortOption)
    }

    val isSingleGroupFiltered = !selectedGroupFilter.equals(NextExpenseOrganizer.FILTER_ALL, ignoreCase = true)

    // Total calculated planned amount for active filter (or entire month)
    val totalPlannedAmount = remember(groupFilteredExpenses) {
        groupFilteredExpenses.sumOf { it.amount }
    }
    val monthTotalPlannedAmount = remember(monthExpenses) {
        monthExpenses.sumOf { it.amount }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("next_expenses_page")
    ) {
        // =========================================================================
        // TOP CONTROLS & MONTH ARRANGEMENT:
        // < September >   "calendar icon"   "customization icon"
        // =========================================================================
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            shadowElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Month Navigation: < September >
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = {
                            selectedDayFilter = null
                            val newCal = Calendar.getInstance().apply {
                                timeInMillis = selectedCal.timeInMillis
                                add(Calendar.MONTH, -1)
                            }
                            selectedCal = newCal
                        },
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("prev_month_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Previous Month",
                            tint = DarkNavyBackground,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Text(
                        text = "< $currentMonthName >",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = DarkNavyBackground,
                        fontSize = 17.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable {
                                // Reset to current today's month
                                val newCal = Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1) }
                                selectedCal = newCal
                                selectedDayFilter = null
                            }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                            .testTag("current_month_label")
                    )

                    IconButton(
                        onClick = {
                            selectedDayFilter = null
                            val newCal = Calendar.getInstance().apply {
                                timeInMillis = selectedCal.timeInMillis
                                add(Calendar.MONTH, 1)
                            }
                            selectedCal = newCal
                        },
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("next_month_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = "Next Month",
                            tint = DarkNavyBackground,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Top Icons: "calendar icon" + "customization icon"
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Calendar Icon
                    IconButton(
                        onClick = { isCalendarExpanded = !isCalendarExpanded },
                        modifier = Modifier
                            .size(38.dp)
                            .background(
                                if (isCalendarExpanded) NavyPrimary else NavyLightContainer,
                                CircleShape
                            )
                            .testTag("next_expense_calendar_toggle_icon")
                    ) {
                        Icon(
                            imageVector = Icons.Default.CalendarMonth,
                            contentDescription = "Calendar view",
                            tint = if (isCalendarExpanded) PureWhite else NavyPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    // Customization Icon (Sort & Preferences)
                    IconButton(
                        onClick = { showSortDialog = true },
                        modifier = Modifier
                            .size(38.dp)
                            .background(
                                if (sortOption != NextExpenseSortOption.UP_NEXT) ForestGreenPrimary else SlateGrey100,
                                CircleShape
                            )
                            .testTag("next_expense_customization_icon")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = "Customization and Sort",
                            tint = if (sortOption != NextExpenseSortOption.UP_NEXT) PureWhite else SlateGrey700,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // =========================================================================
            // NAVY, GREEN & RED COLOR ARRANGEMENT BEGINNING FROM TOP
            // Prominent Month Total: 865,000
            // =========================================================================
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = DarkNavyBackground),
                    border = BorderStroke(1.2.dp, DarkNavySurface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("next_expense_total_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .background(MintAccent, CircleShape)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isSingleGroupFiltered) "Planned • $selectedGroupFilter" else "Planned Next Expenses",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFF94A3B8)
                                )
                            }

                            // Large Prominent Amount Right-Aligned
                            Column(horizontalAlignment = Alignment.End) {
                                Row(
                                    verticalAlignment = Alignment.Bottom,
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    Text(
                                        text = numberFormatter.format(totalPlannedAmount),
                                        fontSize = 26.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = PureWhite,
                                        letterSpacing = 0.5.sp,
                                        modifier = Modifier.testTag("next_expense_grand_total_text")
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = currencySymbol,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF93C5FD),
                                        modifier = Modifier.padding(bottom = 3.dp)
                                    )
                                }
                                if (isSingleGroupFiltered) {
                                    Text(
                                        text = "of ${numberFormatter.format(monthTotalPlannedAmount)} $currencySymbol total",
                                        fontSize = 11.sp,
                                        color = Color(0xFF94A3B8)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Green, Red and Navy Status Indicators Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Green Tag: Active Scheduled Plans
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xFF064E3B), // Deep Forest Green
                                border = BorderStroke(0.8.dp, MintAccent.copy(alpha = 0.5f)),
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.EventAvailable,
                                        contentDescription = null,
                                        tint = MintAccent,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (isSingleGroupFiltered) "${groupFilteredExpenses.size} in Group" else "${monthExpenses.size} Scheduled",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFFA7F3D0)
                                    )
                                }
                            }

                            // Red Tag: Upcoming Outflow
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xFF450A0A), // Deep Crimson Wine
                                border = BorderStroke(0.8.dp, ExpenseRed.copy(alpha = 0.5f)),
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ArrowDownward,
                                        contentDescription = null,
                                        tint = ExpenseRed,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Outflow",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFFFECACA)
                                    )
                                }
                            }

                            // Reminders Linked Pill
                            val remindersCount = monthExpenses.count { it.isAddedToReminders }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xFF1E293B),
                                border = BorderStroke(0.8.dp, Color(0xFF475569)),
                                modifier = Modifier.weight(1.2f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.NotificationsActive,
                                        contentDescription = null,
                                        tint = if (remindersCount > 0) WarningAmber else Color(0xFF94A3B8),
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "$remindersCount in Reminders",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = PureWhite
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // =========================================================================
            // INTERACTIVE CALENDAR VIEW (When Calendar Icon is Toggled)
            // Displays calendar and expenses planned according to the days
            // =========================================================================
            item {
                AnimatedVisibility(
                    visible = isCalendarExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    NextExpenseCalendarGrid(
                        selectedYear = selectedYearInt,
                        selectedMonth = selectedMonthInt,
                        daysWithExpenses = daysWithExpenses,
                        selectedDay = selectedDayFilter,
                        onSelectDay = { day ->
                            selectedDayFilter = if (selectedDayFilter == day) null else day
                        },
                        onClearDayFilter = { selectedDayFilter = null }
                    )
                }
            }

            // Active Day Filter Banner (if filtered by day from calendar)
            if (selectedDayFilter != null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = NavyLightContainer,
                        border = BorderStroke(1.dp, NavyPrimary.copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Showing plans for ${currentMonthName} $selectedDayFilter, $currentYearName",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = NavyPrimary
                            )
                            Text(
                                text = "Show All Month",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = NavyAccent,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .clickable { selectedDayFilter = null }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            // =========================================================================
            // GROUP FILTER BAR & ACTIVE SORT INDICATOR
            // Filter expenses from a single group (All, Family, Career, Social Life, Health, etc.)
            // and quick access to Sort (Amount, Letter, Entry, Up Next, Related)
            // =========================================================================
            item {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .testTag("next_expense_group_filter_row"),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        availableGroupFilters.forEach { group ->
                            val isAll = group.equals(NextExpenseOrganizer.FILTER_ALL, ignoreCase = true)
                            val isSelected = selectedGroupFilter.equals(group, ignoreCase = true)
                            val groupCount = if (isAll) {
                                dayFilteredExpenses.size
                            } else {
                                dayFilteredExpenses.count {
                                    NextExpenseOrganizer.normalizeGroup(it.expenseGroup).equals(group, ignoreCase = true)
                                }
                            }
                            val visual = if (isAll) null else expenseGroupVisual(group)

                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    viewModel.setSelectedNextExpenseGroupFilter(
                                        if (isSelected && !isAll) NextExpenseOrganizer.FILTER_ALL else group
                                    )
                                },
                                leadingIcon = if (isAll) {
                                    {
                                        Icon(
                                            imageVector = Icons.Default.Apps,
                                            contentDescription = null,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                } else if (visual != null) {
                                    {
                                        Icon(
                                            imageVector = visual.icon,
                                            contentDescription = null,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                } else null,
                                label = {
                                    val labelText = if (isAll) "All ($groupCount)" else if (groupCount > 0) "$group ($groupCount)" else group
                                    Text(
                                        text = labelText,
                                        fontSize = 12.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = if (isAll) DarkNavyBackground else (visual?.accentColor ?: NavyPrimary),
                                    selectedLabelColor = PureWhite,
                                    selectedLeadingIconColor = PureWhite,
                                    containerColor = PureWhite,
                                    labelColor = SlateGrey700,
                                    iconColor = visual?.accentColor ?: SlateGrey600
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = isSelected,
                                    borderColor = SlateGrey300,
                                    selectedBorderColor = Color.Transparent
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("group_filter_chip_${group.lowercase(Locale.ROOT).replace(" ", "_").replace("&", "and")}")
                            )
                        }
                    }

                    // Active Sort & Filter Summary Strip
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isSingleGroupFiltered) {
                                "Group: $selectedGroupFilter • ${sortedExpenses.size} plan(s)"
                            } else {
                                "All Groups • ${sortedExpenses.size} plan(s)"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = SlateGrey600
                        )

                        Surface(
                            onClick = { showSortDialog = true },
                            shape = RoundedCornerShape(8.dp),
                            color = SlateGrey100,
                            border = BorderStroke(1.dp, SlateGrey300),
                            modifier = Modifier
                                .heightIn(min = 36.dp)
                                .testTag("active_sort_pill")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Sort,
                                    contentDescription = "Change sort order",
                                    tint = NavyPrimary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = sortOption.displayName,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = NavyPrimary
                                )
                            }
                        }
                    }
                }
            }

            // =========================================================================
            // UPCOMING EXPENSES LIST
            // =========================================================================
            if (sortedExpenses.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = SlateGrey50),
                        border = BorderStroke(1.dp, SlateGrey200),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Default.EventNote,
                                contentDescription = null,
                                tint = SlateGrey400,
                                modifier = Modifier.size(40.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = if (isSingleGroupFiltered) {
                                    "No planned expenses in \"$selectedGroupFilter\""
                                } else {
                                    "No planned expenses for this timeframe"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = SlateGrey700,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (isSingleGroupFiltered) {
                                    "Add a plan under $selectedGroupFilter or switch back to All groups."
                                } else {
                                    "Tap '+ Add Upcoming Expense Plan' below to add one"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = SlateGrey600,
                                textAlign = TextAlign.Center
                            )
                            if (isSingleGroupFiltered) {
                                Spacer(modifier = Modifier.height(12.dp))
                                OutlinedButton(
                                    onClick = {
                                        viewModel.setSelectedNextExpenseGroupFilter(NextExpenseOrganizer.FILTER_ALL)
                                    },
                                    modifier = Modifier.testTag("clear_group_filter_button")
                                ) {
                                    Text("Show All Groups")
                                }
                            }
                        }
                    }
                }
            } else {
                items(sortedExpenses, key = { it.id }) { item ->
                    NextExpenseItemRow(
                        item = item,
                        numberFormatter = numberFormatter,
                        currencySymbol = currencySymbol,
                        onToggleReminder = {
                            viewModel.toggleNextExpenseReminder(item)
                        },
                        onClick = {
                            expenseToDetail = item
                        }
                    )
                }
            }

            // Option 2 Button inside Planner Portal
            item {
                Spacer(modifier = Modifier.height(6.dp))
                Button(
                    onClick = { showAddDialog = true },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = DarkNavyBackground,
                        contentColor = PureWhite
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .testTag("add_upcoming_expense_portal_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.AddCircleOutline,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MintAccent
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "+ Add Upcoming Expense Plan",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    // Detail Dialog when pressing the expense
    if (expenseToDetail != null) {
        NextExpenseDetailDialog(
            expense = expenseToDetail!!,
            currencySymbol = currencySymbol,
            numberFormatter = numberFormatter,
            onDismiss = { expenseToDetail = null },
            onToggleReminder = {
                viewModel.toggleNextExpenseReminder(expenseToDetail!!)
                expenseToDetail = expenseToDetail!!.copy(isAddedToReminders = !expenseToDetail!!.isAddedToReminders)
            },
            onMarkPaid = {
                viewModel.markNextExpensePaid(expenseToDetail!!)
                expenseToDetail = null
            },
            onEdit = {
                expenseToEdit = expenseToDetail
                expenseToDetail = null
            },
            onDelete = {
                viewModel.deleteNextExpense(expenseToDetail!!)
                expenseToDetail = null
            }
        )
    }

    // Add Plan Dialog (Option 2 from Planner Portal)
    if (showAddDialog) {
        val defaultGroupForNew = if (isSingleGroupFiltered) selectedGroupFilter else NextExpenseOrganizer.DEFAULT_GROUP
        AddNextExpenseDialog(
            initialDueDateMillis = selectedCal.timeInMillis,
            baseCurrency = baseCurrency,
            defaultGroup = defaultGroupForNew,
            onDismiss = { showAddDialog = false },
            onSave = { title, amount, category, subcategory, expenseGroup, recurrenceType, customInterval, dueDateMillis, notes, addToReminders ->
                viewModel.addNextExpense(
                    title = title,
                    amount = amount,
                    currency = baseCurrency,
                    category = category,
                    subcategory = subcategory,
                    expenseGroup = expenseGroup,
                    recurrenceType = recurrenceType,
                    customIntervalDays = customInterval,
                    nextDueDateMillis = dueDateMillis,
                    notes = notes,
                    addToReminders = addToReminders
                )
                showAddDialog = false
            }
        )
    }

    // Edit Plan Dialog
    if (expenseToEdit != null) {
        AddNextExpenseDialog(
            initialExpense = expenseToEdit,
            initialDueDateMillis = expenseToEdit!!.nextDueDateMillis,
            baseCurrency = expenseToEdit!!.currency,
            onDismiss = { expenseToEdit = null },
            onSave = { title, amount, category, subcategory, expenseGroup, recurrenceType, customInterval, dueDateMillis, notes, addToReminders ->
                val target = expenseToEdit!!
                val updated = target.copy(
                    title = title,
                    amount = amount,
                    category = category,
                    subcategory = subcategory,
                    expenseGroup = expenseGroup,
                    recurrenceType = recurrenceType,
                    customIntervalDays = customInterval,
                    nextDueDateMillis = dueDateMillis,
                    notes = notes
                )
                viewModel.updateNextExpense(updated)
                if (addToReminders != target.isAddedToReminders) {
                    viewModel.toggleNextExpenseReminder(updated)
                }
                expenseToEdit = null
            }
        )
    }

    // Customization & Sort Dialog
    if (showSortDialog) {
        NextExpenseSortCustomizationDialog(
            currentSort = sortOption,
            onSelectSort = {
                viewModel.setNextExpenseSortOption(it)
                showSortDialog = false
            },
            onDismiss = { showSortDialog = false }
        )
    }
}

/**
 * Individual row for an upcoming expense matching the exact arrangement:
 * Title   “bell icon faint”   Amount
 */
@Composable
fun NextExpenseItemRow(
    item: NextExpenseEntity,
    numberFormatter: NumberFormat,
    currencySymbol: String,
    onToggleReminder: () -> Unit,
    onClick: () -> Unit
) {
    // Unique color guided by deterministic palette
    val categoryColor = ChartColorPalettes.getColorForCategory(item.category, false)
    val daysRemaining = DateCountdownUtil.calculateDaysRemaining(item.nextDueDateMillis)
    val isDueOrOverdue = daysRemaining != null && daysRemaining <= 0

    val dueFormat = remember { SimpleDateFormat("MMM dd", Locale.US) }
    val dueDateStr = dueFormat.format(Date(item.nextDueDateMillis))

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = PureWhite,
        border = BorderStroke(
            1.dp,
            if (isDueOrOverdue) ExpenseRed.copy(alpha = 0.4f) else SlateGrey200
        ),
        shadowElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("next_expense_item_${item.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Category Color Accent Dot
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .background(categoryColor, CircleShape)
            )

            Spacer(modifier = Modifier.width(12.dp))

            // Title and Details Column
            val normalizedGroup = NextExpenseOrganizer.normalizeGroup(item.expenseGroup)
            val groupVisual = expenseGroupVisual(normalizedGroup)
            Column(
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = SlateGrey900,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = groupVisual.containerColor,
                        border = BorderStroke(0.6.dp, groupVisual.accentColor.copy(alpha = 0.35f)),
                        modifier = Modifier.testTag("expense_group_badge_${item.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = groupVisual.icon,
                                contentDescription = null,
                                tint = groupVisual.accentColor,
                                modifier = Modifier.size(10.dp)
                            )
                            Text(
                                text = normalizedGroup,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = groupVisual.accentColor,
                                maxLines = 1
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = dueDateStr,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (isDueOrOverdue) ExpenseRed else SlateGrey600
                    )
                    Text(
                        text = "•",
                        fontSize = 11.sp,
                        color = SlateGrey400
                    )
                    Text(
                        text = when (item.recurrenceType) {
                            "MONTHLY" -> "Monthly"
                            "NO_MONTHS" -> "One-off"
                            "CUSTOMIZABLE" -> "${item.customIntervalDays}d cycle"
                            else -> "Monthly"
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Normal,
                        color = SlateGrey600
                    )
                    if (daysRemaining != null) {
                        Text(
                            text = "•",
                            fontSize = 11.sp,
                            color = SlateGrey400
                        )
                        Text(
                            text = when {
                                daysRemaining > 1 -> "${daysRemaining}d left"
                                daysRemaining == 1 -> "Tomorrow"
                                daysRemaining == 0 -> "Today"
                                else -> "Due"
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isDueOrOverdue) ExpenseRed else ForestGreenPrimary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Faint symbol of bell:
            // When toggled allows to add the upcoming expense to the reminders list
            IconButton(
                onClick = onToggleReminder,
                modifier = Modifier
                    .size(36.dp)
                    .testTag("bell_icon_toggle_${item.id}")
            ) {
                if (item.isAddedToReminders) {
                    Icon(
                        imageVector = Icons.Default.NotificationsActive,
                        contentDescription = "Added to Reminders (Tap to remove)",
                        tint = WarningAmber,
                        modifier = Modifier.size(20.dp)
                    )
                } else {
                    // Faint bell symbol
                    Icon(
                        imageVector = Icons.Outlined.Notifications,
                        contentDescription = "Add to Reminders",
                        tint = SlateGrey400.copy(alpha = 0.45f), // Faint symbol of bell
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Amount Column (Aligned right, e.g. 50,000 / 800,000 / 15,000)
            Text(
                text = numberFormatter.format(item.amount),
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
                color = ExpenseRed,
                textAlign = TextAlign.End,
                modifier = Modifier.testTag("expense_amount_${item.id}")
            )
        }
    }
}

/**
 * Calendar Grid Display:
 * Displays days of selected month and marks planned expenses on each day
 */
@Composable
fun NextExpenseCalendarGrid(
    selectedYear: Int,
    selectedMonth: Int,
    daysWithExpenses: Map<Int, List<NextExpenseEntity>>,
    selectedDay: Int?,
    onSelectDay: (Int) -> Unit,
    onClearDayFilter: () -> Unit
) {
    val cal = remember(selectedYear, selectedMonth) {
        Calendar.getInstance().apply {
            set(Calendar.YEAR, selectedYear)
            set(Calendar.MONTH, selectedMonth)
            set(Calendar.DAY_OF_MONTH, 1)
        }
    }

    val maxDays = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
    val firstDayOfWeek = cal.get(Calendar.DAY_OF_WEEK) // 1 = Sunday, 2 = Monday, etc.
    val offset = firstDayOfWeek - 1

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = PureWhite),
        border = BorderStroke(1.dp, SlateGrey200),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("next_expense_calendar_grid")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            // Days of week header
            val daysOfWeek = listOf("S", "M", "T", "W", "T", "F", "S")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceAround
            ) {
                daysOfWeek.forEach { dayName ->
                    Text(
                        text = dayName,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = SlateGrey600,
                        modifier = Modifier.width(34.dp),
                        textAlign = TextAlign.Center
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Grid of days
            val totalCells = offset + maxDays
            val rows = (totalCells + 6) / 7

            for (rowIndex in 0 until rows) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceAround
                ) {
                    for (colIndex in 0 until 7) {
                        val cellIndex = rowIndex * 7 + colIndex
                        val dayNumber = cellIndex - offset + 1

                        if (dayNumber in 1..maxDays) {
                            val hasExpenses = daysWithExpenses.containsKey(dayNumber)
                            val isSelected = selectedDay == dayNumber
                            val count = daysWithExpenses[dayNumber]?.size ?: 0

                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        when {
                                            isSelected -> NavyPrimary
                                            hasExpenses -> NavyLightContainer
                                            else -> Color.Transparent
                                        }
                                    )
                                    .border(
                                        width = if (isSelected) 1.5.dp else if (hasExpenses) 1.dp else 0.dp,
                                        color = if (isSelected) NavyPrimary else if (hasExpenses) NavyAccent.copy(alpha = 0.5f) else Color.Transparent,
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                    .clickable { onSelectDay(dayNumber) },
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = "$dayNumber",
                                        fontSize = 12.sp,
                                        fontWeight = if (hasExpenses || isSelected) FontWeight.Bold else FontWeight.Normal,
                                        color = when {
                                            isSelected -> PureWhite
                                            hasExpenses -> DarkNavyBackground
                                            else -> SlateGrey700
                                        }
                                    )
                                    if (hasExpenses) {
                                        Box(
                                            modifier = Modifier
                                                .size(4.dp)
                                                .background(
                                                    if (isSelected) MintAccent else ExpenseRed,
                                                    CircleShape
                                                )
                                        )
                                    }
                                }
                            }
                        } else {
                            Spacer(modifier = Modifier.size(36.dp))
                        }
                    }
                }
            }
        }
    }
}

/**
 * Detail dialog when pressing on an upcoming expense:
 * Shows: last payment, next payment/purchase date, days left, any note available about it
 */
@Composable
fun NextExpenseDetailDialog(
    expense: NextExpenseEntity,
    currencySymbol: String,
    numberFormatter: NumberFormat,
    onDismiss: () -> Unit,
    onToggleReminder: () -> Unit,
    onMarkPaid: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val dateFormat = remember { SimpleDateFormat("MMMM dd, yyyy", Locale.US) }
    val daysRemaining = DateCountdownUtil.calculateDaysRemaining(expense.nextDueDateMillis)
    val isDueOrOverdue = daysRemaining != null && daysRemaining <= 0
    val categoryColor = ChartColorPalettes.getColorForCategory(expense.category, false)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .background(categoryColor, CircleShape)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = expense.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = SlateGrey900
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Planned Amount & Recurrence Badge
                Surface(
                    color = DarkNavyBackground,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Planned Expense",
                                fontSize = 11.sp,
                                color = Color(0xFF94A3B8)
                            )
                            Text(
                                text = "${numberFormatter.format(expense.amount)} $currencySymbol",
                                fontSize = 20.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = PureWhite
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color(0xFF1E3A8A)
                        ) {
                            Text(
                                text = when (expense.recurrenceType) {
                                    "MONTHLY" -> "Repeats Monthly"
                                    "NO_MONTHS" -> "No Months (One-Off)"
                                    "CUSTOMIZABLE" -> "Every ${expense.customIntervalDays} Days"
                                    else -> "Monthly"
                                },
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF93C5FD),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                // 1. Next Payment / Purchase Date
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Next Payment Date:",
                        fontWeight = FontWeight.Medium,
                        color = SlateGrey600,
                        fontSize = 13.sp
                    )
                    Text(
                        text = dateFormat.format(Date(expense.nextDueDateMillis)),
                        fontWeight = FontWeight.Bold,
                        color = SlateGrey900,
                        fontSize = 13.sp
                    )
                }

                // 2. Days Left
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Time Remaining:",
                        fontWeight = FontWeight.Medium,
                        color = SlateGrey600,
                        fontSize = 13.sp
                    )
                    Text(
                        text = when {
                            daysRemaining == null -> "Not set"
                            daysRemaining > 1 -> "$daysRemaining days left"
                            daysRemaining == 1 -> "Tomorrow (1 day left)"
                            daysRemaining == 0 -> "Due Today"
                            else -> "Overdue by ${-daysRemaining} days"
                        },
                        fontWeight = FontWeight.Bold,
                        color = if (isDueOrOverdue) ExpenseRed else ForestGreenPrimary,
                        fontSize = 13.sp
                    )
                }

                // 3. Last Payment
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Last Payment:",
                        fontWeight = FontWeight.Medium,
                        color = SlateGrey600,
                        fontSize = 13.sp
                    )
                    Text(
                        text = if (expense.lastPaymentDateMillis != null) {
                            "${dateFormat.format(Date(expense.lastPaymentDateMillis))} (${numberFormatter.format(expense.lastPaymentAmount ?: expense.amount)} $currencySymbol)"
                        } else {
                            "No previous payment recorded"
                        },
                        fontWeight = FontWeight.Medium,
                        color = SlateGrey800,
                        fontSize = 12.sp,
                        textAlign = TextAlign.End,
                        modifier = Modifier.widthIn(max = 180.dp)
                    )
                }

                // 4. Expense Group
                val normalizedDetailGroup = NextExpenseOrganizer.normalizeGroup(expense.expenseGroup)
                val detailGroupVisual = expenseGroupVisual(normalizedDetailGroup)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Group:",
                        fontWeight = FontWeight.Medium,
                        color = SlateGrey600,
                        fontSize = 13.sp
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = detailGroupVisual.containerColor,
                        border = BorderStroke(0.8.dp, detailGroupVisual.accentColor.copy(alpha = 0.4f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = detailGroupVisual.icon,
                                contentDescription = null,
                                tint = detailGroupVisual.accentColor,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = normalizedDetailGroup,
                                fontWeight = FontWeight.Bold,
                                color = detailGroupVisual.accentColor,
                                fontSize = 12.sp
                            )
                        }
                    }
                }

                // 5. Category & Subcategory
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Category:",
                        fontWeight = FontWeight.Medium,
                        color = SlateGrey600,
                        fontSize = 13.sp
                    )
                    Text(
                        text = if (expense.subcategory.isNotBlank()) "${expense.category} • ${expense.subcategory}" else expense.category,
                        fontWeight = FontWeight.SemiBold,
                        color = SlateGrey900,
                        fontSize = 13.sp
                    )
                }

                // 5. Any Note Available About It
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Note / Instructions:",
                        fontWeight = FontWeight.Medium,
                        color = SlateGrey600,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = SlateGrey100,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (expense.notes.isNotBlank()) expense.notes else "No notes added for this upcoming expense.",
                            fontSize = 12.5.sp,
                            color = SlateGrey800,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                // 6. Reminder Bell Status
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (expense.isAddedToReminders) PaleGreenContainer else SlateGrey100,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleReminder() }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (expense.isAddedToReminders) Icons.Default.NotificationsActive else Icons.Outlined.Notifications,
                                contentDescription = null,
                                tint = if (expense.isAddedToReminders) DarkGreenContainer else SlateGrey500,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (expense.isAddedToReminders) "Included in Reminders List" else "Not in Reminders (Tap to add)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (expense.isAddedToReminders) DarkGreenContainer else SlateGrey700
                            )
                        }
                        Text(
                            text = if (expense.isAddedToReminders) "Remove" else "Add",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (expense.isAddedToReminders) ExpenseRed else ForestGreenPrimary
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onMarkPaid,
                colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary)
            ) {
                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Mark as Paid")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onDelete) {
                    Text("Delete", color = ExpenseRed)
                }
                TextButton(onClick = onEdit) {
                    Text("Edit")
                }
                TextButton(onClick = onDismiss) {
                    Text("Close")
                }
            }
        }
    )
}

/**
 * Add / Edit Upcoming Expense Dialog:
 * Includes Expense Group categorization (Family, Career, Social Life, Health, Related / Custom)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddNextExpenseDialog(
    initialExpense: NextExpenseEntity? = null,
    initialDueDateMillis: Long = System.currentTimeMillis(),
    baseCurrency: String,
    defaultGroup: String = NextExpenseOrganizer.DEFAULT_GROUP,
    onDismiss: () -> Unit,
    onSave: (
        title: String,
        amount: Double,
        category: String,
        subcategory: String,
        expenseGroup: String,
        recurrenceType: String,
        customInterval: Int,
        dueDateMillis: Long,
        notes: String,
        addToReminders: Boolean
    ) -> Unit
) {
    val context = LocalContext.current
    val initialGroupValue = NextExpenseOrganizer.normalizeGroup(initialExpense?.expenseGroup ?: defaultGroup)
    val startsAsCustomGroup = initialExpense != null &&
        NextExpenseOrganizer.PRESET_GROUPS.none { it.equals(initialGroupValue, ignoreCase = true) }

    var title by remember { mutableStateOf(initialExpense?.title ?: "") }
    var amountStr by remember { mutableStateOf(initialExpense?.amount?.let { if (it % 1 == 0.0) it.toLong().toString() else it.toString() } ?: "") }
    var selectedCategory by remember { mutableStateOf(initialExpense?.category ?: "Home Utilities") }
    var selectedSubcategory by remember { mutableStateOf(initialExpense?.subcategory ?: "Rent & Housing") }
    var selectedGroup by remember {
        mutableStateOf(
            if (startsAsCustomGroup) initialGroupValue
            else NextExpenseOrganizer.PRESET_GROUPS.firstOrNull { it.equals(initialGroupValue, ignoreCase = true) } ?: initialGroupValue
        )
    }
    var isCustomGroupMode by remember { mutableStateOf(startsAsCustomGroup) }
    var customGroupText by remember { mutableStateOf(if (startsAsCustomGroup) initialGroupValue else "") }
    var recurrenceType by remember { mutableStateOf(initialExpense?.recurrenceType ?: "MONTHLY") }
    var customIntervalDays by remember { mutableIntStateOf(initialExpense?.customIntervalDays ?: 30) }
    var customIntervalStr by remember { mutableStateOf(initialExpense?.customIntervalDays?.toString() ?: "30") }
    var selectedDueDateMillis by remember { mutableLongStateOf(initialExpense?.nextDueDateMillis ?: initialDueDateMillis) }
    var notes by remember { mutableStateOf(initialExpense?.notes ?: "") }
    var addToReminders by remember { mutableStateOf(initialExpense?.isAddedToReminders ?: false) }

    val dateFormat = remember { SimpleDateFormat("MMM dd, yyyy", Locale.US) }
    var categoryExpanded by remember { mutableStateOf(false) }

    val expenseCategories = remember { CategoryRegistry.expenseCategories }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (initialExpense != null) "Edit Upcoming Expense Plan" else "Add Upcoming Expense Plan",
                fontWeight = FontWeight.Bold,
                color = SlateGrey900
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Title
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Expense Title (e.g. Internet Payment, Rent)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("next_expense_title_input")
                )

                // Amount
                OutlinedTextField(
                    value = amountStr,
                    onValueChange = { amountStr = it.filter { ch -> ch.isDigit() || ch == '.' } },
                    label = { Text("Planned Amount ($baseCurrency)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("next_expense_amount_input")
                )

                // Group Segment (Family, Career, Social Life, Health, Personal, Home & Bills, Related / Custom)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SlateGrey50, RoundedCornerShape(10.dp))
                        .border(1.dp, SlateGrey200, RoundedCornerShape(10.dp))
                        .padding(10.dp)
                        .testTag("next_expense_group_segment"),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Expense Group",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = SlateGrey900
                    )
                    Text(
                        text = "Categorize this upcoming expense under a life or related group:",
                        fontSize = 11.5.sp,
                        color = SlateGrey600
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        NextExpenseOrganizer.PRESET_GROUPS.forEach { groupName ->
                            val isSelected = !isCustomGroupMode && selectedGroup.equals(groupName, ignoreCase = true)
                            val visual = expenseGroupVisual(groupName)
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    isCustomGroupMode = false
                                    selectedGroup = groupName
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = visual.icon,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp)
                                    )
                                },
                                label = {
                                    Text(
                                        text = groupName,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = visual.accentColor,
                                    selectedLabelColor = PureWhite,
                                    selectedLeadingIconColor = PureWhite,
                                    containerColor = PureWhite,
                                    labelColor = SlateGrey700,
                                    iconColor = visual.accentColor
                                ),
                                modifier = Modifier.testTag(
                                    "group_option_${groupName.lowercase(Locale.ROOT).replace(" ", "_").replace("&", "and")}"
                                )
                            )
                        }

                        // Custom Group Chip
                        FilterChip(
                            selected = isCustomGroupMode,
                            onClick = { isCustomGroupMode = true },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = "Custom",
                                    fontSize = 11.5.sp,
                                    fontWeight = if (isCustomGroupMode) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = DarkNavyBackground,
                                selectedLabelColor = PureWhite,
                                selectedLeadingIconColor = PureWhite,
                                containerColor = PureWhite,
                                labelColor = SlateGrey700
                            ),
                            modifier = Modifier.testTag("group_option_custom")
                        )
                    }

                    if (isCustomGroupMode) {
                        OutlinedTextField(
                            value = customGroupText,
                            onValueChange = { customGroupText = it },
                            label = { Text("Custom Group Name (e.g. Travel, Business)") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("custom_group_input")
                        )
                    }
                }

                // Category Selector
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = selectedCategory,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Category") },
                        trailingIcon = {
                            IconButton(onClick = { categoryExpanded = true }) {
                                Icon(Icons.Default.ArrowDropDown, contentDescription = "Select category")
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { categoryExpanded = true }
                    )
                    DropdownMenu(
                        expanded = categoryExpanded,
                        onDismissRequest = { categoryExpanded = false }
                    ) {
                        expenseCategories.keys.forEach { cat ->
                            DropdownMenuItem(
                                text = { Text(cat) },
                                onClick = {
                                    selectedCategory = cat
                                    selectedSubcategory = CategoryRegistry.getDefaultSubcategories(cat).firstOrNull() ?: ""
                                    categoryExpanded = false
                                }
                            )
                        }
                    }
                }

                // Due Date Picker Button
                OutlinedButton(
                    onClick = {
                        val cal = Calendar.getInstance().apply { timeInMillis = selectedDueDateMillis }
                        DatePickerDialog(
                            context,
                            { _, year, month, day ->
                                val newCal = Calendar.getInstance().apply {
                                    set(year, month, day, 10, 0, 0)
                                }
                                selectedDueDateMillis = newCal.timeInMillis
                            },
                            cal.get(Calendar.YEAR),
                            cal.get(Calendar.MONTH),
                            cal.get(Calendar.DAY_OF_MONTH)
                        ).show()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Due Date: ${dateFormat.format(Date(selectedDueDateMillis))}")
                }

                // Recurrence Options
                Text(
                    text = "Recurrence Option:",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = SlateGrey700
                )

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { recurrenceType = "MONTHLY" }
                    ) {
                        RadioButton(
                            selected = recurrenceType == "MONTHLY",
                            onClick = { recurrenceType = "MONTHLY" }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Repeats Monthly (Same day each month)", fontSize = 13.sp)
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { recurrenceType = "NO_MONTHS" }
                    ) {
                        RadioButton(
                            selected = recurrenceType == "NO_MONTHS",
                            onClick = { recurrenceType = "NO_MONTHS" }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("No Months (One-Off Scheduled Expense)", fontSize = 13.sp)
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { recurrenceType = "CUSTOMIZABLE" }
                    ) {
                        RadioButton(
                            selected = recurrenceType == "CUSTOMIZABLE",
                            onClick = { recurrenceType = "CUSTOMIZABLE" }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Customizable Interval (Every X days)", fontSize = 13.sp)
                    }

                    if (recurrenceType == "CUSTOMIZABLE") {
                        OutlinedTextField(
                            value = customIntervalStr,
                            onValueChange = {
                                customIntervalStr = it.filter { ch -> ch.isDigit() }
                                customIntervalDays = customIntervalStr.toIntOrNull() ?: 30
                            },
                            label = { Text("Repeat Interval in Days (e.g. 14, 30, 60)") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 32.dp)
                        )
                    }
                }

                // Notes
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes / Account payment info") },
                    modifier = Modifier.fillMaxWidth()
                )

                // Add to Reminders Immediately Checkbox
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { addToReminders = !addToReminders }
                        .padding(vertical = 4.dp)
                ) {
                    Checkbox(
                        checked = addToReminders,
                        onCheckedChange = { addToReminders = it }
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add to Reminders list immediately", fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val amount = amountStr.toDoubleOrNull() ?: 0.0
                    val effectiveGroup = if (isCustomGroupMode) {
                        NextExpenseOrganizer.normalizeGroup(customGroupText)
                    } else {
                        selectedGroup
                    }
                    if (title.isNotBlank() && amount > 0) {
                        onSave(
                            title,
                            amount,
                            selectedCategory,
                            selectedSubcategory,
                            effectiveGroup,
                            recurrenceType,
                            customIntervalDays,
                            selectedDueDateMillis,
                            notes,
                            addToReminders
                        )
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = DarkNavyBackground),
                modifier = Modifier.testTag("save_next_expense_plan_button")
            ) {
                Text("Save Plan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

/**
 * Customization & Sort Options Dialog for Next Expenses:
 * Organized clearly by Up Next, Amount, Letter, Entry, and Related
 */
@Composable
fun NextExpenseSortCustomizationDialog(
    currentSort: NextExpenseSortOption,
    onSelectSort: (NextExpenseSortOption) -> Unit,
    onDismiss: () -> Unit
) {
    val groupedOptions = remember {
        NextExpenseSortOption.entries.groupBy { it.category }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Tune,
                    contentDescription = null,
                    tint = ForestGreenPrimary,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Sort Upcoming Expenses",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = SlateGrey900
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Sort by Up Next, Amount, Letter, Entry, or Related:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SlateGrey700
                )

                groupedOptions.forEach { (sectionTitle, options) ->
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = sectionTitle.uppercase(Locale.ROOT),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = ForestGreenPrimary,
                            letterSpacing = 0.8.sp
                        )
                        options.forEach { option ->
                            val isSelected = currentSort == option
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (isSelected) NavyLightContainer else PureWhite,
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) NavyPrimary else SlateGrey200
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable { onSelectSort(option) }
                                    .testTag("sort_option_${option.name.lowercase(Locale.ROOT)}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = option.displayName,
                                        fontSize = 13.5.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isSelected) NavyPrimary else SlateGrey900
                                    )
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "Selected",
                                            tint = NavyPrimary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}
