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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.NextExpenseEntity
import com.example.domain.CategoryRegistry
import com.example.domain.CurrencyService
import com.example.domain.DateCountdownUtil
import com.example.ui.FinanceViewModel
import com.example.ui.NextExpenseSortOption
import com.example.ui.theme.*
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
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
                            contentDescription = "Previous Month",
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
                            contentDescription = "Next Month",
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
                            contentDescription = "Calendar view",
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
                            contentDescription = "Customization and Sort",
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
                                    text = "Planned Next Expenses",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFF94A3B8)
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
                                        text = "${monthExpenses.size} Scheduled",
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
                                text = "Showing plans for $currentMonthName $selectedDayFilter, $currentYearName",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "Show All Month",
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
                                text = "No planned expenses for this timeframe",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Tap '+ Add Plan' below to add an upcoming expense",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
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
    expenseToDetail?.let { detailTarget ->
        NextExpenseDetailDialog(
            expense = detailTarget,
            currencySymbol = currencySymbol,
            numberFormatter = numberFormatter,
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
                    "Delete Upcoming Expense?",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Text(
                    "Are you sure you want to remove '${target.title}' (${numberFormatter.format(target.amount)} $currencySymbol) from your planned expenses?",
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
                    Text("Delete", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { expenseToDelete = null }) {
                    Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    // Add Plan Dialog (Option 2 from Planner Portal)
    if (showAddDialog) {
        AddNextExpenseDialog(
            initialDueDateMillis = selectedCal.timeInMillis,
            baseCurrency = baseCurrency,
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
    onClick: () -> Unit
) {
    val financeColors = LocalFinanceColors.current
    // Unique color guided by deterministic palette
    val categoryColor = ChartColorPalettes.getColorForCategory(item.category, false)
    val daysRemaining = DateCountdownUtil.calculateDaysRemaining(item.nextDueDateMillis)
    val isDueOrOverdue = daysRemaining != null && daysRemaining <= 0

    val dueFormat = remember { SimpleDateFormat("MMM dd", Locale.US) }
    val dueDateStr = dueFormat.format(Date(item.nextDueDateMillis))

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
                            "MONTHLY" -> "Monthly"
                            "NO_MONTHS" -> "One-off"
                            "CUSTOMIZABLE" -> "${item.customIntervalDays}d cycle"
                            else -> "Monthly"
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
                                daysRemaining > 1 -> "${daysRemaining}d left"
                                daysRemaining == 1 -> "Tomorrow"
                                daysRemaining == 0 -> "Today"
                                else -> "Due"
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
                        contentDescription = "Added to Reminders (Tap to remove)",
                        tint = financeColors.warning,
                        modifier = Modifier.size(20.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Notifications,
                        contentDescription = "Add to Reminders",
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
    onClearDayFilter: () -> Unit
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
    onDelete: () -> Unit
) {
    val financeColors = LocalFinanceColors.current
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
                            contentDescription = "Edit Plan",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "Delete Plan",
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
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp
                    )
                    Text(
                        text = dateFormat.format(Date(expense.nextDueDateMillis)),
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
                        text = "Time Remaining:",
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                        text = "Last Payment:",
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp
                    )
                    Text(
                        text = if (expense.lastPaymentDateMillis != null) {
                            "${dateFormat.format(Date(expense.lastPaymentDateMillis))} (${numberFormatter.format(expense.lastPaymentAmount ?: expense.amount)} $currencySymbol)"
                        } else {
                            "No previous payment recorded"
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
                        text = "Category:",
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
                        text = "Note / Instructions:",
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
                            text = if (expense.notes.isNotBlank()) expense.notes else "No notes added for this upcoming expense.",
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
                                text = if (expense.isAddedToReminders) "Included in Reminders List" else "Not in Reminders (Tap to add)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (expense.isAddedToReminders) financeColors.positive else MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = if (expense.isAddedToReminders) "Remove" else "Add",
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
                Text("Mark as Paid")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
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
    ) -> Unit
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

    val dateFormat = remember { SimpleDateFormat("MMM dd, yyyy", Locale.US) }
    var categoryExpanded by remember { mutableStateOf(false) }

    val expenseCategories = remember { CategoryRegistry.expenseCategories }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (initialExpense != null) "Edit Upcoming Expense Plan" else "Add Upcoming Expense Plan",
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
                    label = { Text("Expense Title (e.g. Internet Payment, Rent)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // Amount
                OutlinedTextField(
                    value = amountStr,
                    onValueChange = { amountStr = it.filter { ch -> ch.isDigit() || ch == '.' } },
                    label = { Text("Planned Amount ($baseCurrency)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // Category Selector (clickable overlay works reliably over readOnly OutlinedTextField)
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = selectedCategory,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Category") },
                        trailingIcon = {
                            Icon(Icons.Default.ArrowDropDown, contentDescription = "Select category")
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
                    Text("Due Date: ${dateFormat.format(Date(selectedDueDateMillis))}")
                }

                // Recurrence Options
                Text(
                    text = "Recurrence Option:",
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
                        Text("Repeats Monthly (Same day each month)", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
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
                        Text("No Months (One-Off Scheduled Expense)", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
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
                        Text("Customizable Interval (Every X days)", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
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
                    Text("Add to Reminders list immediately", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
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
                Text("Save Plan", color = PureWhite, fontWeight = FontWeight.Bold)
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
                    text = "Sort Upcoming Expenses",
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
                    text = "Choose how upcoming expenses are sorted in the list:",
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
                Text("Close")
            }
        }
    )
}
