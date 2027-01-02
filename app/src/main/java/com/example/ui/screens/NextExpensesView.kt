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
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.NextExpenseEntity
import com.example.domain.AppLanguage
import com.example.domain.CategoryRegistry
import com.example.domain.CurrencyService
import com.example.domain.DateCountdownUtil
import com.example.domain.LanguageService
import com.example.ui.FinanceViewModel
import com.example.ui.NextExpenseSortOption
import com.example.ui.theme.*
import java.text.NumberFormat
import java.util.Calendar
import java.util.Locale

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
    val currentLanguage by viewModel.currentLanguage.collectAsState()
    val currencySymbol = CurrencyService.getSymbol(baseCurrency)
    val sortOption by viewModel.nextExpenseSortOption.collectAsState()
    val financeColors = LocalFinanceColors.current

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
    var expenseDetailId by remember { mutableStateOf<Long?>(null) }
    var expenseToEdit by remember { mutableStateOf<NextExpenseEntity?>(null) }
    var expenseToDelete by remember { mutableStateOf<NextExpenseEntity?>(null) }
    var selectedDayFilter by remember { mutableStateOf<Int?>(null) } // null = all days in month
    var pendingAutoReminderMatch by remember { mutableStateOf<Triple<String, Double, Long>?>(null) }

    // Safely link a newly created NextExpense to Reminders once persisted in Room (avoids duplicate unlinked reminders)
    LaunchedEffect(nextExpenses, pendingAutoReminderMatch) {
        val pending = pendingAutoReminderMatch ?: return@LaunchedEffect
        val matched = nextExpenses.lastOrNull {
            !it.isAddedToReminders &&
                it.title == pending.first &&
                it.amount == pending.second &&
                it.nextDueDateMillis == pending.third
        }
        if (matched != null) {
            pendingAutoReminderMatch = null
            viewModel.toggleNextExpenseReminder(matched)
        }
    }

    val expenseToDetail = remember(nextExpenses, expenseDetailId) {
        expenseDetailId?.let { id -> nextExpenses.find { it.id == id } }
    }

    val currentMonthName = remember(selectedCal.timeInMillis, currentLanguage) {
        LanguageService.formatLocalizedDate(selectedCal.timeInMillis, "MMMM", currentLanguage)
    }
    val currentYearName = remember(selectedCal.timeInMillis, currentLanguage) {
        LanguageService.formatLocalizedDate(selectedCal.timeInMillis, "yyyy", currentLanguage)
    }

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
        val monthStart = Calendar.getInstance().apply {
            set(selectedYearInt, selectedMonthInt, 1, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val monthEnd = Calendar.getInstance().apply {
            set(selectedYearInt, selectedMonthInt, 1, 23, 59, 59)
            set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis

        nextExpenses.filter { item ->
            when (item.recurrenceType) {
                "MONTHLY" -> true
                "NO_MONTHS" -> {
                    val itemCal = Calendar.getInstance().apply { timeInMillis = item.nextDueDateMillis }
                    itemCal.get(Calendar.MONTH) == selectedMonthInt && itemCal.get(Calendar.YEAR) == selectedYearInt
                }
                "CUSTOMIZABLE" -> {
                    val intervalMs = item.customIntervalDays.coerceAtLeast(1).toLong() * 86_400_000L
                    val due = item.nextDueDateMillis
                    when {
                        due in monthStart..monthEnd -> true
                        due < monthStart -> {
                            val steps = (monthStart - due + intervalMs - 1L) / intervalMs
                            val occurrence = due + steps * intervalMs
                            occurrence in monthStart..monthEnd
                        }
                        else -> false
                    }
                }
                else -> true
            }
        }
    }

    // Days in current selected month that have planned expenses
    val daysWithExpenses = remember(monthExpenses, selectedMonthInt, selectedYearInt) {
        val monthStart = Calendar.getInstance().apply {
            set(selectedYearInt, selectedMonthInt, 1, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val monthEnd = Calendar.getInstance().apply {
            set(selectedYearInt, selectedMonthInt, 1, 23, 59, 59)
            set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis

        val daysMap = mutableMapOf<Int, MutableList<NextExpenseEntity>>()
        monthExpenses.forEach { exp ->
            val expCal = Calendar.getInstance().apply { timeInMillis = exp.nextDueDateMillis }
            when (exp.recurrenceType) {
                "MONTHLY" -> {
                    val day = expCal.get(Calendar.DAY_OF_MONTH)
                    daysMap.getOrPut(day) { mutableListOf() }.add(exp)
                }
                "CUSTOMIZABLE" -> {
                    val intervalMs = exp.customIntervalDays.coerceAtLeast(1).toLong() * 86_400_000L
                    var occ = exp.nextDueDateMillis
                    if (occ < monthStart) {
                        val steps = (monthStart - occ + intervalMs - 1L) / intervalMs
                        occ += steps * intervalMs
                    }
                    while (occ in monthStart..monthEnd) {
                        val occCal = Calendar.getInstance().apply { timeInMillis = occ }
                        daysMap.getOrPut(occCal.get(Calendar.DAY_OF_MONTH)) { mutableListOf() }.add(exp)
                        occ += intervalMs
                    }
                }
                else -> {
                    if (expCal.get(Calendar.MONTH) == selectedMonthInt && expCal.get(Calendar.YEAR) == selectedYearInt) {
                        daysMap.getOrPut(expCal.get(Calendar.DAY_OF_MONTH)) { mutableListOf() }.add(exp)
                    }
                }
            }
        }
        daysMap
    }

    // Further filter by selected specific day if user tapped on calendar day
    val dayFilteredExpenses = remember(monthExpenses, daysWithExpenses, selectedDayFilter) {
        if (selectedDayFilter == null) {
            monthExpenses
        } else {
            daysWithExpenses[selectedDayFilter].orEmpty().distinctBy { it.id }
        }
    }

    // Sort upcoming expenses according to customization sort option
    val sortedExpenses = remember(dayFilteredExpenses, sortOption) {
        when (sortOption) {
            NextExpenseSortOption.DEFAULT -> dayFilteredExpenses.sortedBy { it.nextDueDateMillis }
            NextExpenseSortOption.AMOUNT_DESC -> dayFilteredExpenses.sortedByDescending { it.amount }
            NextExpenseSortOption.AMOUNT_ASC -> dayFilteredExpenses.sortedBy { it.amount }
            NextExpenseSortOption.DAYS_LEFT_ASC -> dayFilteredExpenses.sortedWith(compareBy(nullsLast()) { it.nextDueDateMillis })
            NextExpenseSortOption.DAYS_LEFT_DESC -> dayFilteredExpenses.sortedWith(compareByDescending(nullsLast()) { it.nextDueDateMillis })
            NextExpenseSortOption.TITLE_AZ -> dayFilteredExpenses.sortedBy { it.title.lowercase(Locale.ROOT) }
            NextExpenseSortOption.RECURRENCE -> dayFilteredExpenses.sortedBy { it.recurrenceType }
        }
    }

    // Total calculated planned amount for this month
    val totalPlannedAmount = remember(monthExpenses) {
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
                // Month Navigation: September 2026
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f)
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
                            contentDescription = stringResource(R.string.home_prev_month),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Text(
                        text = "$currentMonthName $currentYearName",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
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
                            contentDescription = stringResource(R.string.home_next_month),
                            tint = MaterialTheme.colorScheme.onSurface,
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
                                if (isCalendarExpanded) NavyPrimary else MaterialTheme.colorScheme.secondaryContainer,
                                CircleShape
                            )
                            .testTag("next_expense_calendar_toggle_icon")
                    ) {
                        Icon(
                            imageVector = Icons.Default.CalendarMonth,
                            contentDescription = stringResource(R.string.label_calendar),
                            tint = if (isCalendarExpanded) PureWhite else MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    // Customization Icon (Sort & Preferences)
                    IconButton(
                        onClick = { showSortDialog = true },
                        modifier = Modifier
                            .size(38.dp)
                            .background(
                                if (sortOption != NextExpenseSortOption.DEFAULT) ForestGreenPrimary else MaterialTheme.colorScheme.surfaceVariant,
                                CircleShape
                            )
                            .testTag("next_expense_customization_icon")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = stringResource(R.string.cd_sort_customize),
                            tint = if (sortOption != NextExpenseSortOption.DEFAULT) PureWhite else MaterialTheme.colorScheme.onSurfaceVariant,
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
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 84.dp),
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
                                    text = stringResource(R.string.next_exp_title),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFF94A3B8),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            // Large Prominent Amount Right-Aligned: 865,000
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
                                        text = stringResource(R.string.next_exp_scheduled_count, monthExpenses.size),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFFA7F3D0),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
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
                                        text = stringResource(R.string.next_exp_outflow),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFFFECACA),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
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
                                        text = stringResource(R.string.next_exp_in_reminders, remindersCount),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = PureWhite,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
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
                        onClearDayFilter = { selectedDayFilter = null },
                        currentLanguage = currentLanguage
                    )
                }
            }

            // Active Day Filter Banner (if filtered by day from calendar)
            if (selectedDayFilter != null) {
                item {
                    val selectedDayLabel = "$currentMonthName $selectedDayFilter, $currentYearName"
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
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
                                text = stringResource(R.string.next_exp_showing_day, selectedDayLabel),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = stringResource(R.string.next_exp_show_all_month),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.secondary,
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
            // UPCOMING EXPENSES LIST
            // =========================================================================
            if (sortedExpenses.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, financeColors.cardBorder),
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
                                imageVector = Icons.AutoMirrored.Filled.EventNote,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(40.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = stringResource(R.string.next_exp_empty_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.next_exp_empty_sub),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                items(sortedExpenses, key = { it.id }) { item ->
                    NextExpenseItemRow(
                        item = item,
                        numberFormatter = numberFormatter,
                        currencySymbol = currencySymbol,
                        currentLanguage = currentLanguage,
                        onToggleReminder = {
                            viewModel.toggleNextExpenseReminder(item)
                        },
                        onClick = {
                            expenseDetailId = item.id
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
                        text = stringResource(R.string.next_exp_add_btn),
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    // Detail Dialog when pressing the expense
    expenseToDetail?.let { detailTarget ->
        NextExpenseDetailDialog(
            expense = detailTarget,
            currencySymbol = currencySymbol,
            numberFormatter = numberFormatter,
            currentLanguage = currentLanguage,
            onDismiss = { expenseDetailId = null },
            onToggleReminder = {
                viewModel.toggleNextExpenseReminder(detailTarget)
            },
            onMarkPaid = {
                viewModel.markNextExpensePaid(detailTarget)
                expenseDetailId = null
            },
            onEdit = {
                expenseToEdit = detailTarget
                expenseDetailId = null
            },
            onDelete = {
                expenseToDelete = detailTarget
                expenseDetailId = null
            }
        )
    }

    // Delete Confirmation Dialog
    expenseToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { expenseToDelete = null },
            title = {
                Text(
                    stringResource(R.string.next_exp_delete_title),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Text(
                    stringResource(
                        R.string.planner_delete_confirm_body,
                        "${target.title} (${numberFormatter.format(target.amount)} $currencySymbol)"
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteNextExpense(target)
                        expenseToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ExpenseRed,
                        contentColor = PureWhite
                    )
                ) {
                    Text(stringResource(R.string.action_delete), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { expenseToDelete = null }) {
                    Text(stringResource(R.string.action_cancel), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    // Add Plan Dialog (Option 2 from Planner Portal)
    if (showAddDialog) {
        AddNextExpenseDialog(
            initialDueDateMillis = selectedCal.timeInMillis,
            baseCurrency = baseCurrency,
            currentLanguage = currentLanguage,
            onDismiss = { showAddDialog = false },
            onSave = { title, amount, category, subcategory, recurrenceType, customInterval, dueDateMillis, notes, addToReminders ->
                if (addToReminders) {
                    pendingAutoReminderMatch = Triple(title, amount, dueDateMillis)
                }
                viewModel.addNextExpense(
                    title = title,
                    amount = amount,
                    currency = baseCurrency,
                    category = category,
                    subcategory = subcategory,
                    recurrenceType = recurrenceType,
                    customIntervalDays = customInterval,
                    nextDueDateMillis = dueDateMillis,
                    notes = notes
                )
                showAddDialog = false
            }
        )
    }

    // Edit Plan Dialog
    expenseToEdit?.let { editingTarget ->
        AddNextExpenseDialog(
            initialExpense = editingTarget,
            initialDueDateMillis = editingTarget.nextDueDateMillis,
            baseCurrency = editingTarget.currency,
            currentLanguage = currentLanguage,
            onDismiss = { expenseToEdit = null },
            onSave = { title, amount, category, subcategory, recurrenceType, customInterval, dueDateMillis, notes, addToReminders ->
                val updatedExpense = editingTarget.copy(
                    title = title,
                    amount = amount,
                    category = category,
                    subcategory = subcategory,
                    recurrenceType = recurrenceType,
                    customIntervalDays = customInterval,
                    nextDueDateMillis = dueDateMillis,
                    notes = notes
                )
                if (addToReminders != editingTarget.isAddedToReminders) {
                    // toggleNextExpenseReminder updates both fields and reminder state atomically
                    viewModel.toggleNextExpenseReminder(updatedExpense)
                } else {
                    viewModel.updateNextExpense(updatedExpense)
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
    onClick: () -> Unit,
    currentLanguage: AppLanguage = AppLanguage.ENGLISH
) {
    val financeColors = LocalFinanceColors.current
    // Unique color guided by deterministic palette
    val categoryColor = ChartColorPalettes.getColorForCategory(item.category, false)
    val daysRemaining = DateCountdownUtil.calculateDaysRemaining(item.nextDueDateMillis)
    val isDueOrOverdue = daysRemaining != null && daysRemaining <= 0

    val dueDateStr = LanguageService.formatLocalizedDate(item.nextDueDateMillis, "MMM dd", currentLanguage)

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (isDueOrOverdue) financeColors.expense.copy(alpha = 0.5f) else financeColors.cardBorder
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
            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = dueDateStr,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (isDueOrOverdue) financeColors.expense else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "•",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = when (item.recurrenceType) {
                            "MONTHLY" -> stringResource(R.string.label_monthly)
                            "NO_MONTHS" -> stringResource(R.string.next_exp_one_off)
                            "CUSTOMIZABLE" -> stringResource(R.string.next_exp_days_cycle, item.customIntervalDays)
                            else -> stringResource(R.string.label_monthly)
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Normal,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (daysRemaining != null) {
                        Text(
                            text = "•",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = when {
                                daysRemaining > 1 -> stringResource(R.string.next_exp_days_left, daysRemaining)
                                daysRemaining == 1 -> stringResource(R.string.next_exp_tomorrow)
                                daysRemaining == 0 -> stringResource(R.string.label_today)
                                else -> stringResource(R.string.home_due_badge)
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isDueOrOverdue) financeColors.expense else financeColors.positive
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Bell toggle for reminders (raised alpha to 0.75f for clear visibility)
            IconButton(
                onClick = onToggleReminder,
                modifier = Modifier
                    .size(36.dp)
                    .testTag("bell_icon_toggle_${item.id}")
            ) {
                if (item.isAddedToReminders) {
                    Icon(
                        imageVector = Icons.Default.NotificationsActive,
                        contentDescription = stringResource(R.string.next_exp_added_reminders),
                        tint = financeColors.warning,
                        modifier = Modifier.size(20.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Notifications,
                        contentDescription = stringResource(R.string.next_exp_add_reminders),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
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
                color = financeColors.expense,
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
    onClearDayFilter: () -> Unit,
    currentLanguage: AppLanguage = AppLanguage.ENGLISH
) {
    val financeColors = LocalFinanceColors.current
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
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, financeColors.cardBorder),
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
            // Days of week header (localized for Swahili)
            val daysOfWeek = if (currentLanguage == AppLanguage.SWAHILI) {
                listOf("Jp", "Jt", "Jn", "Jt", "Al", "Ij", "Jm")
            } else {
                listOf("S", "M", "T", "W", "T", "F", "S")
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceAround
            ) {
                daysOfWeek.forEach { dayName ->
                    Text(
                        text = dayName,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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

                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        when {
                                            isSelected -> NavyPrimary
                                            hasExpenses -> MaterialTheme.colorScheme.secondaryContainer
                                            else -> Color.Transparent
                                        }
                                    )
                                    .border(
                                        width = if (isSelected) 1.5.dp else if (hasExpenses) 1.dp else 0.dp,
                                        color = if (isSelected) NavyPrimary else if (hasExpenses) MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f) else Color.Transparent,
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
                                            hasExpenses -> MaterialTheme.colorScheme.onSecondaryContainer
                                            else -> MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                    if (hasExpenses) {
                                        Box(
                                            modifier = Modifier
                                                .size(4.dp)
                                                .background(
                                                    if (isSelected) MintAccent else financeColors.expense,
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
    onDelete: () -> Unit,
    currentLanguage: AppLanguage = AppLanguage.ENGLISH
) {
    val financeColors = LocalFinanceColors.current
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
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
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = stringResource(R.string.next_exp_edit_plan),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = stringResource(R.string.next_exp_delete_plan),
                            tint = financeColors.expense,
                            modifier = Modifier.size(20.dp)
                        )
                    }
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
                                text = stringResource(R.string.next_exp_planned_badge),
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
                                    "MONTHLY" -> stringResource(R.string.entry_repeats_monthly)
                                    "NO_MONTHS" -> stringResource(R.string.next_exp_one_off_full)
                                    "CUSTOMIZABLE" -> stringResource(R.string.next_exp_every_n_days, expense.customIntervalDays)
                                    else -> stringResource(R.string.label_monthly)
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
                        text = stringResource(R.string.next_exp_next_payment_date),
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp
                    )
                    Text(
                        text = LanguageService.formatLocalizedDate(expense.nextDueDateMillis, "MMMM dd, yyyy", currentLanguage),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 13.sp
                    )
                }

                // 2. Days Left
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.next_exp_time_remaining),
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp
                    )
                    Text(
                        text = when {
                            daysRemaining == null -> stringResource(R.string.next_exp_not_set)
                            daysRemaining > 1 -> stringResource(R.string.next_exp_days_remaining_full, daysRemaining)
                            daysRemaining == 1 -> stringResource(R.string.next_exp_tomorrow_full)
                            daysRemaining == 0 -> stringResource(R.string.next_exp_due_today)
                            else -> stringResource(R.string.next_exp_overdue_days, -daysRemaining)
                        },
                        fontWeight = FontWeight.Bold,
                        color = if (isDueOrOverdue) financeColors.expense else financeColors.positive,
                        fontSize = 13.sp
                    )
                }

                // 3. Last Payment
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.next_exp_last_payment),
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp
                    )
                    Text(
                        text = if (expense.lastPaymentDateMillis != null) {
                            "${LanguageService.formatLocalizedDate(expense.lastPaymentDateMillis, "MMMM dd, yyyy", currentLanguage)} (${numberFormatter.format(expense.lastPaymentAmount ?: expense.amount)} $currencySymbol)"
                        } else {
                            stringResource(R.string.next_exp_no_last_payment)
                        },
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 12.sp,
                        textAlign = TextAlign.End,
                        modifier = Modifier.widthIn(max = 180.dp)
                    )
                }

                // 4. Category & Subcategory
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${stringResource(R.string.label_category)}:",
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp
                    )
                    Text(
                        text = if (expense.subcategory.isNotBlank()) "${expense.category} • ${expense.subcategory}" else expense.category,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 13.sp
                    )
                }

                // 5. Any Note Available About It
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.next_exp_note_instructions),
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (expense.notes.isNotBlank()) expense.notes else stringResource(R.string.next_exp_no_notes),
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                // 6. Reminder Bell Status
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (expense.isAddedToReminders) financeColors.positiveContainer else MaterialTheme.colorScheme.surfaceVariant,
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
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = if (expense.isAddedToReminders) Icons.Default.NotificationsActive else Icons.Outlined.Notifications,
                                contentDescription = null,
                                tint = if (expense.isAddedToReminders) financeColors.positive else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (expense.isAddedToReminders) stringResource(R.string.next_exp_included_reminders) else stringResource(R.string.next_exp_not_in_reminders),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (expense.isAddedToReminders) financeColors.positive else MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = if (expense.isAddedToReminders) stringResource(R.string.next_exp_remove) else stringResource(R.string.action_add),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (expense.isAddedToReminders) financeColors.expense else MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onMarkPaid,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ForestGreenPrimary,
                    contentColor = PureWhite
                )
            ) {
                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(R.string.next_exp_mark_paid))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        }
    )
}

/**
 * Add / Edit Upcoming Expense Dialog:
 * Supports Option 2 (adding from Planner Portal)
 */
@Composable
fun AddNextExpenseDialog(
    initialExpense: NextExpenseEntity? = null,
    initialDueDateMillis: Long = System.currentTimeMillis(),
    baseCurrency: String,
    onDismiss: () -> Unit,
    onSave: (
        title: String,
        amount: Double,
        category: String,
        subcategory: String,
        recurrenceType: String,
        customInterval: Int,
        dueDateMillis: Long,
        notes: String,
        addToReminders: Boolean
    ) -> Unit,
    currentLanguage: AppLanguage = AppLanguage.ENGLISH
) {
    val context = LocalContext.current
    var title by remember { mutableStateOf(initialExpense?.title ?: "") }
    var amountStr by remember { mutableStateOf(initialExpense?.amount?.let { if (it % 1 == 0.0) it.toLong().toString() else it.toString() } ?: "") }
    var selectedCategory by remember { mutableStateOf(initialExpense?.category ?: "Home Utilities") }
    var selectedSubcategory by remember { mutableStateOf(initialExpense?.subcategory ?: "Rent & Housing") }
    var recurrenceType by remember { mutableStateOf(initialExpense?.recurrenceType ?: "MONTHLY") }
    var customIntervalDays by remember { mutableIntStateOf(initialExpense?.customIntervalDays ?: 30) }
    var customIntervalStr by remember { mutableStateOf(initialExpense?.customIntervalDays?.toString() ?: "30") }
    var selectedDueDateMillis by remember { mutableLongStateOf(initialExpense?.nextDueDateMillis ?: initialDueDateMillis) }
    var notes by remember { mutableStateOf(initialExpense?.notes ?: "") }
    var addToReminders by remember { mutableStateOf(initialExpense?.isAddedToReminders ?: false) }

    var categoryExpanded by remember { mutableStateOf(false) }

    val expenseCategories = remember { CategoryRegistry.expenseCategories }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (initialExpense != null) stringResource(R.string.next_exp_edit_dialog_title) else stringResource(R.string.next_exp_add_dialog_title),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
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
                    label = { Text(stringResource(R.string.next_exp_title_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // Amount
                OutlinedTextField(
                    value = amountStr,
                    onValueChange = { amountStr = it.filter { ch -> ch.isDigit() || ch == '.' } },
                    label = { Text(stringResource(R.string.next_exp_amount_label, baseCurrency)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // Category Selector (clickable overlay works reliably over readOnly OutlinedTextField)
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = selectedCategory,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(stringResource(R.string.label_category)) },
                        trailingIcon = {
                            Icon(Icons.Default.ArrowDropDown, contentDescription = stringResource(R.string.action_select))
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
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
                    Text(
                        stringResource(
                            R.string.next_exp_due_date_val,
                            LanguageService.formatLocalizedDate(selectedDueDateMillis, "MMM dd, yyyy", currentLanguage)
                        )
                    )
                }

                // Recurrence Options
                Text(
                    text = stringResource(R.string.next_exp_recurrence_option),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
                        Text(stringResource(R.string.next_exp_repeats_monthly_full), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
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
                        Text(stringResource(R.string.next_exp_one_off_option), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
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
                        Text(stringResource(R.string.next_exp_custom_interval_option), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
                    }

                    if (recurrenceType == "CUSTOMIZABLE") {
                        OutlinedTextField(
                            value = customIntervalStr,
                            onValueChange = {
                                customIntervalStr = it.filter { ch -> ch.isDigit() }
                                customIntervalDays = customIntervalStr.toIntOrNull() ?: 30
                            },
                            label = { Text(stringResource(R.string.next_exp_interval_hint)) },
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
                    label = { Text(stringResource(R.string.next_exp_notes_hint)) },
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
                    Text(stringResource(R.string.next_exp_add_reminders_now), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val amount = amountStr.toDoubleOrNull() ?: 0.0
                    if (title.isNotBlank() && amount > 0) {
                        onSave(
                            title,
                            amount,
                            selectedCategory,
                            selectedSubcategory,
                            recurrenceType,
                            customIntervalDays,
                            selectedDueDateMillis,
                            notes,
                            addToReminders
                        )
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = DarkNavyBackground,
                    contentColor = PureWhite
                )
            ) {
                Text(stringResource(R.string.next_exp_save_plan), color = PureWhite, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

/**
 * Customization & Sort Options Dialog for Next Expenses:
 * Sort according to amount, time left, title, or recurrence
 */
@Composable
fun NextExpenseSortCustomizationDialog(
    currentSort: NextExpenseSortOption,
    onSelectSort: (NextExpenseSortOption) -> Unit,
    onDismiss: () -> Unit
) {
    val financeColors = LocalFinanceColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Tune,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.next_exp_sort_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.next_exp_sort_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(4.dp))

                NextExpenseSortOption.values().forEach { option ->
                    val isSelected = currentSort == option
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) MaterialTheme.colorScheme.secondary else financeColors.cardBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectSort(option) }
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
                                fontSize = 14.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface
                            )
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        }
    )
}
