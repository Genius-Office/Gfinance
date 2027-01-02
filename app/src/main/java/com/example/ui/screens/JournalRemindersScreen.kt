package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.JournalNoteEntity
import com.example.domain.CurrencyService
import com.example.domain.DateCountdownUtil
import com.example.domain.LanguageService
import com.example.ui.FinanceViewModel
import com.example.ui.JournalSortOption
import com.example.ui.components.GracedFooter
import com.example.ui.components.JournalSortCustomizationDialog
import com.example.ui.theme.*
import java.text.NumberFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JournalRemindersScreen(
    viewModel: FinanceViewModel,
    initialTagFilter: String = "ALL",
    isActive: Boolean = true,
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val notes by viewModel.notes.collectAsState()
    val goals by viewModel.goals.collectAsState()
    val accounts by viewModel.accounts.collectAsState()
    val nextExpenses by viewModel.nextExpenses.collectAsState()
    val baseCurrency by viewModel.baseCurrency.collectAsState()
    val currentLanguage by viewModel.currentLanguage.collectAsState()
    val context = LocalContext.current
    val currencySymbol = CurrencyService.getSymbol(baseCurrency)
    val financeColors = LocalFinanceColors.current
    val animationsEnabled = LocalAnimationsEnabled.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    // Live spotlight metrics for current month's Next Expenses
    val currentMonthUpper = remember(currentLanguage) {
        LanguageService.formatLocalizedDate(System.currentTimeMillis(), "MMMM", currentLanguage)
            .uppercase(LanguageService.localeFor(currentLanguage))
    }
    val spotlightNumberFormatter = remember {
        NumberFormat.getNumberInstance(Locale.US).apply {
            maximumFractionDigits = 0
            minimumFractionDigits = 0
        }
    }
    val currentMonthNextExpenses = remember(nextExpenses) {
        val calNow = Calendar.getInstance()
        val year = calNow.get(Calendar.YEAR)
        val month = calNow.get(Calendar.MONTH)
        val monthStart = Calendar.getInstance().apply {
            set(year, month, 1, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val monthEnd = Calendar.getInstance().apply {
            set(year, month, 1, 23, 59, 59)
            set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis
        nextExpenses.filter { item ->
            when (item.recurrenceType) {
                "MONTHLY" -> true
                "NO_MONTHS" -> item.nextDueDateMillis in monthStart..monthEnd
                "CUSTOMIZABLE" -> {
                    val intervalMs = item.customIntervalDays.coerceAtLeast(1).toLong() * 86_400_000L
                    val due = item.nextDueDateMillis
                    when {
                        due in monthStart..monthEnd -> true
                        due < monthStart -> {
                            val steps = (monthStart - due + intervalMs - 1L) / intervalMs
                            (due + steps * intervalMs) in monthStart..monthEnd
                        }
                        else -> false
                    }
                }
                else -> true
            }
        }
    }
    val liveNextExpensesTotal = remember(currentMonthNextExpenses) {
        currentMonthNextExpenses.sumOf { it.amount }
    }
    val liveNextExpensesPreview = if (currentMonthNextExpenses.isEmpty()) {
        stringResource(R.string.planner_no_upcoming_month)
    } else {
        val preview = currentMonthNextExpenses.take(3).joinToString(" • ") { it.title }
        if (currentMonthNextExpenses.size > 3) {
            "$preview ${stringResource(R.string.visual_more_items, currentMonthNextExpenses.size - 3)}"
        } else {
            preview
        }
    }

    // Tag filter: ALL, NEXT_EXPENSE, REMINDER, NOTE, RULE, then COMPLETED placed after RULE
    var selectedTagFilter by remember(initialTagFilter) {
        val initial = if (initialTagFilter == "BOOKMARK") "NEXT_EXPENSE" else initialTagFilter
        mutableStateOf(initial)
    }
    BackHandler(enabled = isActive) {
        if (selectedTagFilter == "NEXT_EXPENSE") {
            selectedTagFilter = "ALL"
        } else {
            onBack()
        }
    }
    val tags = listOf("ALL", "NEXT_EXPENSE", "REMINDER", "NOTE", "RULE", "COMPLETED")

    // Dialog states
    var showAddDialog by remember { mutableStateOf(false) }
    var showAddNextExpenseModal by remember { mutableStateOf(false) }
    var noteToComplete by remember { mutableStateOf<JournalNoteEntity?>(null) }
    var noteToDetail by remember { mutableStateOf<JournalNoteEntity?>(null) }
    var noteToContextMenu by remember { mutableStateOf<JournalNoteEntity?>(null) }
    var noteToEdit by remember { mutableStateOf<JournalNoteEntity?>(null) }
    var noteToDelete by remember { mutableStateOf<JournalNoteEntity?>(null) }
    var showSortDialog by remember { mutableStateOf(false) }
    var ruleToConfirmPin by remember { mutableStateOf<JournalNoteEntity?>(null) }

    val pinnedRuleId by viewModel.pinnedRuleId.collectAsState()
    val pinnedRule = remember(notes, pinnedRuleId) {
        if (pinnedRuleId != null) notes.find { it.id == pinnedRuleId } else null
    }

    // Filter notes based on active filter
    val filteredNotes = notes.filter { note ->
        when (selectedTagFilter) {
            "ALL" -> !note.isCompleted // Active/pending items
            "COMPLETED" -> note.isCompleted
            "REMINDER" -> note.tag == "REMINDER" && !note.isCompleted
            else -> note.tag == selectedTagFilter && !note.isCompleted
        }
    }

    val sortOption by viewModel.journalSortOption.collectAsState()
    val sortedNotes = remember(filteredNotes, sortOption) {
        when (sortOption) {
            JournalSortOption.DEFAULT -> filteredNotes
            JournalSortOption.TYPE -> filteredNotes.sortedBy { it.tag }
            JournalSortOption.DATE_DESC -> filteredNotes.sortedByDescending { it.timestampMillis }
            JournalSortOption.DATE_ASC -> filteredNotes.sortedBy { it.timestampMillis }
            JournalSortOption.DAYS_LEFT_ASC -> filteredNotes.sortedWith(compareBy(nullsLast()) { it.dueDateMillis })
            JournalSortOption.DAYS_LEFT_DESC -> filteredNotes.sortedWith(compareByDescending(nullsLast()) { it.dueDateMillis })
            JournalSortOption.AMOUNT_DESC -> filteredNotes.sortedByDescending { it.reminderAmount ?: 0.0 }
            JournalSortOption.AMOUNT_ASC -> filteredNotes.sortedBy { it.reminderAmount ?: 0.0 }
            JournalSortOption.TITLE_AZ -> filteredNotes.sortedBy { it.title.lowercase(Locale.ROOT) }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    if (selectedTagFilter == "NEXT_EXPENSE") {
                        showAddNextExpenseModal = true
                    } else {
                        showAddDialog = true
                    }
                },
                containerColor = ForestGreenPrimary,
                contentColor = PureWhite,
                icon = { Icon(Icons.Default.Add, contentDescription = stringResource(R.string.planner_add_plan)) },
                text = { Text(stringResource(R.string.planner_add_plan), fontWeight = FontWeight.SemiBold) },
                modifier = Modifier.testTag("add_journal_note_fab")
            )
        },
        modifier = modifier.fillMaxSize()
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            // Pinned Rule Header Area (subtle financial principle quote directly below GFinance title)
            AnimatedVisibility(
                visible = pinnedRule != null,
                enter = fadeIn(animationSpec = tween(280)) + expandVertically(animationSpec = tween(280)),
                exit = fadeOut(animationSpec = tween(280)) + shrinkVertically(animationSpec = tween(280))
            ) {
                if (pinnedRule != null) {
                    val displayTitle = remember(pinnedRule.title) {
                        val trimmed = pinnedRule.title.trim()
                        if (trimmed.length > 58) {
                            trimmed.take(55).trimEnd() + "…"
                        } else {
                            trimmed
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                noteToEdit = pinnedRule
                            }
                            .padding(horizontal = 24.dp, vertical = 9.dp)
                            .testTag("pinned_rule_header_quote"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "“$displayTitle”",
                            fontStyle = FontStyle.Italic,
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.Normal,
                            fontSize = 14.5.sp,
                            lineHeight = 20.sp,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // FIXED MOST TOP ROW: All Active, Reminders, Notes, Bookmarks, Rules & Customization Sort Button
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("fixed_top_journal_filter_bar"),
                tonalElevation = 2.dp,
                shadowElevation = 2.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Scrollable Filter Chips row
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        tags.forEach { tag ->
                            val isSelected = selectedTagFilter == tag
                            val labelText = when (tag) {
                                "ALL" -> stringResource(R.string.planner_tab_all_active)
                                "NEXT_EXPENSE" -> stringResource(R.string.planner_tab_next_expenses)
                                "REMINDER" -> stringResource(R.string.planner_tab_reminders)
                                "NOTE" -> stringResource(R.string.planner_tab_notes)
                                "RULE" -> stringResource(R.string.planner_tab_rules)
                                "COMPLETED" -> stringResource(R.string.planner_tab_completed)
                                else -> tag
                            }

                            FilterChip(
                                selected = isSelected,
                                onClick = { selectedTagFilter = tag },
                                label = {
                                    Text(
                                        text = labelText,
                                        fontSize = 12.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSelected) PureWhite else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = when (tag) {
                                        "NEXT_EXPENSE" -> DarkNavyBackground
                                        "COMPLETED" -> DarkGreenContainer
                                        else -> ForestGreenPrimary
                                    },
                                    selectedLabelColor = PureWhite,
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                leadingIcon = {
                                    when (tag) {
                                        "NEXT_EXPENSE" -> {
                                            Icon(
                                                Icons.Default.DateRange,
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp),
                                                tint = if (isSelected) PureWhite else MaterialTheme.colorScheme.secondary
                                            )
                                        }
                                        "COMPLETED" -> {
                                            Icon(
                                                Icons.Default.CheckCircle,
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp),
                                                tint = if (isSelected) PureWhite else MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                },
                                modifier = Modifier.testTag("filter_tag_$tag")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    // Customization & Sort Button giving options for (type, date, days left or other)
                    IconButton(
                        onClick = { showSortDialog = true },
                        modifier = Modifier
                            .size(38.dp)
                            .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                            .testTag("journal_customization_sort_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = stringResource(R.string.cd_sort_customize),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 1.dp)

            // Animated transition between Next Expenses portal and Notes/Reminders list
            AnimatedContent(
                targetState = selectedTagFilter == "NEXT_EXPENSE",
                transitionSpec = {
                    if (animationsEnabled) {
                        fadeIn(tween(220)) togetherWith fadeOut(tween(180))
                    } else {
                        fadeIn(snap()) togetherWith fadeOut(snap())
                    }
                },
                label = "journalNextExpensesSwitch",
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f)
            ) { isNextExpensesView ->
                if (isNextExpensesView) {
                    NextExpensesView(
                        viewModel = viewModel,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("journal_notes_list"),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // Top Spotlight on Upcoming Next Expenses in Planner (Live Data)
                        if (selectedTagFilter == "ALL") {
                            item {
                                Card(
                                    shape = RoundedCornerShape(14.dp),
                                    colors = CardDefaults.cardColors(containerColor = financeColors.heroCardContainer),
                                    border = BorderStroke(1.2.dp, financeColors.heroCardBorder),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { selectedTagFilter = "NEXT_EXPENSE" }
                                        .testTag("planner_next_expenses_spotlight_card")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(8.dp)
                                                        .background(MintAccent, CircleShape)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = stringResource(R.string.planner_next_exp_banner, currentMonthUpper),
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color(0xFF93C5FD)
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = liveNextExpensesPreview,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = PureWhite,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (com.example.domain.LocalAppMode.current == com.example.domain.AppMode.LEARNER) {
                                                Text(
                                                    text = stringResource(R.string.planner_tap_calendar),
                                                    fontSize = 11.sp,
                                                    color = Color(0xFF94A3B8)
                                                )
                                            }
                                        }

                                        Spacer(modifier = Modifier.width(10.dp))

                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = "${spotlightNumberFormatter.format(liveNextExpensesTotal)} $currencySymbol",
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = PureWhite
                                            )
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = Color(0xFF1E3A8A)
                                            ) {
                                                Text(
                                                    text = if (currentMonthNextExpenses.isEmpty()) {
                                                        stringResource(R.string.planner_add_plan_arrow)
                                                    } else {
                                                        stringResource(R.string.planner_view_plans_arrow)
                                                    },
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color(0xFF93C5FD),
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Empty state
                        if (filteredNotes.isEmpty()) {
                            item {
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    border = BorderStroke(1.dp, financeColors.cardBorder),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(36.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Icon(
                                                imageVector = if (selectedTagFilter == "COMPLETED") Icons.Default.TaskAlt else Icons.AutoMirrored.Filled.EventNote,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(36.dp)
                                            )
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Text(
                                                text = if (selectedTagFilter == "COMPLETED") {
                                                    stringResource(R.string.planner_no_completed)
                                                } else {
                                                    stringResource(R.string.planner_no_entries_cat)
                                                },
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            items(sortedNotes, key = { it.id }) { item ->
                                val isReminder = item.tag == "REMINDER"
                                val useDarkReminderSurface = isReminder && !item.isCompleted
                                val linkedGoal = goals.find { it.id == item.linkedGoalId }

                                // Countdown calculations: days remaining based on phone local time zone
                                val daysRemaining = DateCountdownUtil.calculateDaysRemaining(item.dueDateMillis)
                                val isDueOrOverdue = daysRemaining != null && daysRemaining <= 0

                                val dismissState = rememberSwipeToDismissBoxState(
                                    confirmValueChange = { dismissValue ->
                                        if (dismissValue == SwipeToDismissBoxValue.EndToStart) {
                                            val deletedNote = item
                                            viewModel.deleteNote(deletedNote)
                                            coroutineScope.launch {
                                                snackbarHostState.currentSnackbarData?.dismiss()
                                                val result = snackbarHostState.showSnackbar(
                                                    message = LanguageService.getLocalizedString(
                                                        context,
                                                        R.string.records_deleted_toast,
                                                        deletedNote.title
                                                    ),
                                                    actionLabel = LanguageService.getLocalizedString(
                                                        context,
                                                        R.string.action_undo
                                                    ),
                                                    duration = SnackbarDuration.Short
                                                )
                                                if (result == SnackbarResult.ActionPerformed) {
                                                    viewModel.restoreDeletedNote(deletedNote)
                                                }
                                            }
                                            true
                                        } else {
                                            false
                                        }
                                    }
                                )

                                SwipeToDismissBox(
                                    state = dismissState,
                                    enableDismissFromStartToEnd = false,
                                    enableDismissFromEndToStart = true,
                                    backgroundContent = {
                                        val bgColor = if (dismissState.targetValue == SwipeToDismissBoxValue.EndToStart) {
                                            ExpenseRed
                                        } else {
                                            ExpenseRed.copy(alpha = 0.75f)
                                        }
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(bgColor)
                                                .padding(horizontal = 20.dp),
                                            contentAlignment = Alignment.CenterEnd
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.action_delete),
                                                    color = PureWhite,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.sp
                                                )
                                                Icon(
                                                    imageVector = Icons.Default.DeleteOutline,
                                                    contentDescription = stringResource(R.string.action_delete),
                                                    tint = PureWhite
                                                )
                                            }
                                        }
                                    },
                                    content = {
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { noteToEdit = item }
                                        .testTag("note_item_${item.id}"),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = CardDefaults.cardColors(
                                        containerColor = when {
                                            item.isCompleted -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                            useDarkReminderSurface -> Color(0xFF1E293B)
                                            isDueOrOverdue -> financeColors.expenseContainer
                                            else -> MaterialTheme.colorScheme.surface
                                        }
                                    ),
                                    border = BorderStroke(
                                        width = 1.dp,
                                        color = when {
                                            item.isCompleted -> MintAccent
                                            useDarkReminderSurface -> Color(0xFF334155)
                                            isDueOrOverdue -> financeColors.expense.copy(alpha = 0.5f)
                                            else -> financeColors.cardBorder
                                        }
                                    )
                                ) {
                                    Column(modifier = Modifier.padding(16.dp)) {
                                        // Top Row: Tag Icon + Title + (Countdown / Status Badge)
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                // Category Tag Icon
                                                Box(
                                                    modifier = Modifier
                                                        .size(36.dp)
                                                        .background(
                                                            when {
                                                                item.isCompleted -> MaterialTheme.colorScheme.primaryContainer
                                                                useDarkReminderSurface -> Color(0xFF334155)
                                                                item.tag == "BOOKMARK" -> MaterialTheme.colorScheme.secondaryContainer
                                                                item.tag == "RULE" -> MaterialTheme.colorScheme.primaryContainer
                                                                else -> MaterialTheme.colorScheme.surfaceVariant
                                                            },
                                                            CircleShape
                                                        ),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        imageVector = when {
                                                            item.isCompleted -> Icons.Default.CheckCircle
                                                            item.tag == "REMINDER" -> Icons.Default.NotificationsActive
                                                            item.tag == "BOOKMARK" -> Icons.Default.Bookmark
                                                            item.tag == "RULE" -> Icons.Default.Gavel
                                                            else -> Icons.Default.EditNote
                                                        },
                                                        contentDescription = null,
                                                        tint = when {
                                                            item.isCompleted -> MaterialTheme.colorScheme.onPrimaryContainer
                                                            item.tag == "REMINDER" -> if (isDueOrOverdue) ExpenseRed else WarningAmber
                                                            item.tag == "BOOKMARK" -> MaterialTheme.colorScheme.onSecondaryContainer
                                                            item.tag == "RULE" -> MaterialTheme.colorScheme.onPrimaryContainer
                                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                                        },
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }

                                                Spacer(modifier = Modifier.width(10.dp))

                                                Column {
                                                    Text(
                                                        text = item.title,
                                                        style = MaterialTheme.typography.titleMedium,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (useDarkReminderSurface) Color.White else MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        val displayTag = when (item.tag) {
                                                            "REMINDER" -> stringResource(R.string.planner_type_reminder)
                                                            "NOTE" -> stringResource(R.string.planner_type_note)
                                                            "RULE" -> stringResource(R.string.planner_type_rule)
                                                            "NEXT_EXPENSE" -> stringResource(R.string.planner_type_next_expense)
                                                            else -> item.tag
                                                        }
                                                        val formattedDate = LanguageService.formatLocalizedDate(
                                                            item.timestampMillis,
                                                            "MMM dd, yyyy",
                                                            currentLanguage
                                                        )
                                                        Text(
                                                            text = "$displayTag • $formattedDate",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = if (useDarkReminderSurface) SlateGrey300 else MaterialTheme.colorScheme.onSurfaceVariant,
                                                            fontWeight = if (useDarkReminderSurface) FontWeight.SemiBold else FontWeight.Normal
                                                        )
                                                        if (item.tag == "RULE" && pinnedRuleId == item.id) {
                                                            Spacer(modifier = Modifier.width(6.dp))
                                                            Surface(
                                                                shape = RoundedCornerShape(4.dp),
                                                                color = MaterialTheme.colorScheme.primaryContainer
                                                            ) {
                                                                Text(
                                                                    text = stringResource(R.string.planner_pinned_badge),
                                                                    fontSize = 10.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }

                                            // Countdown Circled Number of Days (White background, Black when good, Red when due)
                                            if (isReminder && !item.isCompleted && daysRemaining != null) {
                                                Surface(
                                                    shape = CircleShape,
                                                    color = PureWhite,
                                                    border = BorderStroke(
                                                        width = 1.5.dp,
                                                        color = if (isDueOrOverdue) ExpenseRed else MintAccent
                                                    ),
                                                    shadowElevation = 2.dp,
                                                    modifier = Modifier
                                                        .size(44.dp)
                                                        .testTag("countdown_circle_${item.id}")
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Column(
                                                            horizontalAlignment = Alignment.CenterHorizontally,
                                                            verticalArrangement = Arrangement.Center
                                                        ) {
                                                            Text(
                                                                text = stringResource(R.string.home_days_short, daysRemaining),
                                                                color = if (isDueOrOverdue) ExpenseRed else Color.Black,
                                                                fontWeight = FontWeight.ExtraBold,
                                                                fontSize = 12.sp,
                                                                lineHeight = 13.sp
                                                            )
                                                            Text(
                                                                text = if (isDueOrOverdue) {
                                                                    stringResource(R.string.home_due_badge)
                                                                } else {
                                                                    stringResource(R.string.home_left_badge)
                                                                },
                                                                color = if (isDueOrOverdue) ExpenseRed else Color.Black,
                                                                fontWeight = FontWeight.Bold,
                                                                fontSize = 7.5.sp,
                                                                lineHeight = 8.sp
                                                            )
                                                        }
                                                    }
                                                }
                                            } else if (item.isCompleted) {
                                                Surface(
                                                    color = DarkGreenContainer,
                                                    shape = RoundedCornerShape(6.dp)
                                                ) {
                                                    Text(
                                                        text = stringResource(R.string.planner_tab_completed)
                                                            .uppercase(LanguageService.localeFor(currentLanguage)),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = PureWhite,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                    )
                                                }
                                            }
                                        }

                                        // Always show the user's actual note content
                                        if (item.content.isNotBlank()) {
                                            Spacer(modifier = Modifier.height(10.dp))
                                            Text(
                                                text = item.content,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = if (useDarkReminderSurface) Color(0xFFCBD5E1) else MaterialTheme.colorScheme.onSurface
                                            )
                                        }

                                        // Linked Milestone/Goal Badge if any
                                        if (linkedGoal != null) {
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = if (useDarkReminderSurface) Color(0xFF334155) else MaterialTheme.colorScheme.secondaryContainer,
                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
                                                modifier = Modifier.clickable { noteToDetail = item }
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Icon(
                                                        Icons.Default.Flag,
                                                        contentDescription = null,
                                                        tint = if (useDarkReminderSurface) Color(0xFF38BDF8) else MaterialTheme.colorScheme.onSecondaryContainer,
                                                        modifier = Modifier.size(12.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text(
                                                        text = stringResource(R.string.planner_linked_goal_tap, linkedGoal.title),
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (useDarkReminderSurface) Color.White else MaterialTheme.colorScheme.onSecondaryContainer
                                                    )
                                                }
                                            }
                                        }

                                        // Bottom actions row for Reminders
                                        Spacer(modifier = Modifier.height(12.dp))
                                        HorizontalDivider(color = if (useDarkReminderSurface) Color(0xFF334155) else MaterialTheme.colorScheme.outlineVariant)
                                        Spacer(modifier = Modifier.height(8.dp))

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            // Details / Due date / Amount
                                            Column(modifier = Modifier.weight(1f)) {
                                                if (item.reminderAmount != null && item.reminderAmount > 0) {
                                                    val localizedType = if (item.activityType == "INCOME") {
                                                        stringResource(R.string.type_income)
                                                    } else {
                                                        stringResource(R.string.type_expense)
                                                    }
                                                    Text(
                                                        text = stringResource(
                                                            R.string.planner_amount_type,
                                                            "$currencySymbol${String.format(Locale.US, "%,.2f", item.reminderAmount)}",
                                                            localizedType
                                                        ),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (item.activityType == "INCOME") {
                                                            if (useDarkReminderSurface) MintAccent else financeColors.positive
                                                        } else {
                                                            if (useDarkReminderSurface) ExpenseRedDarkSurface else financeColors.expense
                                                        }
                                                    )
                                                }
                                                if (item.dueDateMillis != null) {
                                                    val formattedDeadline = LanguageService.formatLocalizedDate(
                                                        item.dueDateMillis,
                                                        "MMM dd, yyyy",
                                                        currentLanguage
                                                    )
                                                    val countdownLabel = when {
                                                        daysRemaining == null -> ""
                                                        daysRemaining > 1 -> stringResource(R.string.next_exp_days_remaining_full, daysRemaining)
                                                        daysRemaining == 1 -> stringResource(R.string.next_exp_tomorrow_full)
                                                        daysRemaining == 0 -> stringResource(R.string.next_exp_due_today)
                                                        else -> stringResource(R.string.next_exp_overdue_days, abs(daysRemaining))
                                                    }
                                                    Text(
                                                        text = stringResource(
                                                            R.string.home_deadline_label,
                                                            formattedDeadline,
                                                            countdownLabel
                                                        ),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (useDarkReminderSurface) Color.White else if (isDueOrOverdue && !item.isCompleted) financeColors.expense else MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }

                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                // Complete Action Button (for uncompleted reminders)
                                                if (isReminder && !item.isCompleted) {
                                                    Button(
                                                        onClick = { noteToComplete = item },
                                                        colors = ButtonDefaults.buttonColors(
                                                            containerColor = ForestGreenPrimary,
                                                            contentColor = PureWhite
                                                        ),
                                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                                        modifier = Modifier
                                                            .height(32.dp)
                                                            .testTag("complete_reminder_button_${item.id}")
                                                    ) {
                                                        Icon(
                                                            Icons.Default.Check,
                                                            contentDescription = null,
                                                            modifier = Modifier.size(14.dp),
                                                            tint = PureWhite
                                                        )
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                        Text(
                                                            stringResource(R.string.planner_complete_btn),
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = PureWhite
                                                        )
                                                    }
                                                }

                                                // Context menu dropdown trigger
                                                Box {
                                                    IconButton(
                                                        onClick = { noteToContextMenu = item },
                                                        modifier = Modifier.size(32.dp)
                                                    ) {
                                                        Icon(
                                                            Icons.Default.MoreVert,
                                                            contentDescription = stringResource(R.string.action_options),
                                                            tint = if (useDarkReminderSurface) SlateGrey300 else MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }

                                                    DropdownMenu(
                                                        expanded = noteToContextMenu == item,
                                                        onDismissRequest = { noteToContextMenu = null }
                                                    ) {
                                                        DropdownMenuItem(
                                                            text = {
                                                                Text(
                                                                    if (item.tag == "RULE") {
                                                                        stringResource(R.string.planner_edit_rule)
                                                                    } else {
                                                                        stringResource(R.string.planner_edit_entry)
                                                                    }
                                                                )
                                                            },
                                                            leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                                            onClick = {
                                                                val target = item
                                                                noteToContextMenu = null
                                                                noteToEdit = target
                                                            },
                                                            modifier = Modifier.testTag("edit_entry_menu_item_${item.id}")
                                                        )

                                                        if (item.tag == "RULE") {
                                                            val isPinned = pinnedRuleId == item.id
                                                            DropdownMenuItem(
                                                                text = {
                                                                    Text(
                                                                        if (isPinned) {
                                                                            stringResource(R.string.planner_unpin_rule)
                                                                        } else {
                                                                            stringResource(R.string.planner_pin_rule)
                                                                        }
                                                                    )
                                                                },
                                                                leadingIcon = {
                                                                    Icon(
                                                                        imageVector = if (isPinned) Icons.Default.PushPin else Icons.Outlined.PushPin,
                                                                        contentDescription = null,
                                                                        tint = if (isPinned) MintAccent else MaterialTheme.colorScheme.primary
                                                                    )
                                                                },
                                                                onClick = {
                                                                    val target = item
                                                                    noteToContextMenu = null
                                                                    if (isPinned) {
                                                                        viewModel.unpinRule(target.id)
                                                                    } else {
                                                                        if (pinnedRuleId != null && pinnedRuleId != target.id) {
                                                                            ruleToConfirmPin = target
                                                                        } else {
                                                                            viewModel.pinRule(target.id)
                                                                        }
                                                                    }
                                                                },
                                                                modifier = Modifier.testTag("pin_rule_menu_item_${item.id}")
                                                            )

                                                            DropdownMenuItem(
                                                                text = { Text(stringResource(R.string.planner_duplicate)) },
                                                                leadingIcon = {
                                                                    Icon(Icons.Default.ContentCopy, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                                                },
                                                                onClick = {
                                                                    val target = item
                                                                    noteToContextMenu = null
                                                                    viewModel.duplicateNote(target)
                                                                },
                                                                modifier = Modifier.testTag("duplicate_note_menu_item_${item.id}")
                                                            )
                                                        }

                                                        if (linkedGoal != null) {
                                                            DropdownMenuItem(
                                                                text = { Text(stringResource(R.string.planner_update_goal_progress)) },
                                                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.TrendingUp, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                                                onClick = {
                                                                    noteToContextMenu = null
                                                                    noteToDetail = item
                                                                }
                                                            )
                                                        }

                                                        if (!item.isCompleted && isReminder) {
                                                            DropdownMenuItem(
                                                                text = { Text(stringResource(R.string.planner_mark_complete)) },
                                                                leadingIcon = { Icon(Icons.Default.TaskAlt, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                                                onClick = {
                                                                    noteToContextMenu = null
                                                                    noteToComplete = item
                                                                }
                                                            )
                                                        } else if (item.isCompleted) {
                                                            DropdownMenuItem(
                                                                text = { Text(stringResource(R.string.planner_reopen_pending)) },
                                                                leadingIcon = { Icon(Icons.Default.Replay, contentDescription = null, tint = financeColors.warning) },
                                                                onClick = {
                                                                    noteToContextMenu = null
                                                                    viewModel.toggleReminderCompleted(item)
                                                                }
                                                            )
                                                        }

                                                        DropdownMenuItem(
                                                            text = {
                                                                Text(
                                                                    if (item.tag == "RULE") {
                                                                        stringResource(R.string.planner_delete_rule)
                                                                    } else {
                                                                        stringResource(R.string.planner_delete_entry)
                                                                    },
                                                                    color = financeColors.expense
                                                                )
                                                            },
                                                            leadingIcon = { Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = financeColors.expense) },
                                                            onClick = {
                                                                noteToContextMenu = null
                                                                noteToDelete = item
                                                            }
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                    }
                                )
                            }
                        }

                        // Sample Reminders & Bills (isolated, sends zero notifications until "Use this")
                        item(key = "starter_sample_reminders") {
                            val starterSampleState by viewModel.starterSampleState.collectAsState()
                            if (starterSampleState.visibleReminders().isNotEmpty()) {
                                com.example.ui.components.SampleRemindersSection(
                                    sampleState = starterSampleState,
                                    language = currentLanguage,
                                    onUseSampleReminder = { rem, amt -> viewModel.useSampleReminder(rem, amt) },
                                    onRemoveAllSamples = { viewModel.removeAllStarterSamples() },
                                    modifier = Modifier.padding(top = 8.dp)
                                )
                            }
                        }

                        // #GRACED footer
                        item {
                            GracedFooter()
                        }
                    }
                }
            }
        }
    }

    // ================= DELETE NOTE CONFIRMATION DIALOG =================
    if (noteToDelete != null) {
        val target = noteToDelete!!
        AlertDialog(
            onDismissRequest = { noteToDelete = null },
            title = {
                Text(
                    text = if (target.tag == "RULE") {
                        stringResource(R.string.planner_delete_rule_title)
                    } else {
                        stringResource(R.string.planner_delete_entry_title)
                    },
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.planner_delete_confirm_body, target.title),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteNote(target)
                        noteToDelete = null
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
                TextButton(onClick = { noteToDelete = null }) {
                    Text(stringResource(R.string.action_cancel), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    // ================= COMPLETE REMINDER DIALOG =================
    // Marks activity as done and brings dropdown asking if to be added as Expense or Income
    if (noteToComplete != null) {
        val targetNote = noteToComplete!!
        var recordAsFinance by remember { mutableStateOf(true) }
        var transactionType by remember { mutableStateOf(targetNote.activityType.ifBlank { "EXPENSE" }) }
        var amountText by remember {
            mutableStateOf(targetNote.reminderAmount?.let { String.format(Locale.US, "%.2f", it) } ?: "")
        }
        var selectedAccountId by remember { mutableStateOf(accounts.firstOrNull()?.id) }

        AlertDialog(
            onDismissRequest = { noteToComplete = null },
            title = {
                Text(
                    text = stringResource(R.string.planner_complete_dialog_title, targetNote.title),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.planner_complete_dialog_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Text(
                        text = stringResource(R.string.planner_record_as_tx),
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = recordAsFinance && transactionType == "EXPENSE",
                            onClick = {
                                recordAsFinance = true
                                transactionType = "EXPENSE"
                            },
                            label = { Text(stringResource(R.string.planner_opt_expense), fontWeight = FontWeight.Bold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = financeColors.expenseContainer,
                                selectedLabelColor = financeColors.expense
                            )
                        )
                        FilterChip(
                            selected = recordAsFinance && transactionType == "INCOME",
                            onClick = {
                                recordAsFinance = true
                                transactionType = "INCOME"
                            },
                            label = { Text(stringResource(R.string.planner_opt_income), fontWeight = FontWeight.Bold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = financeColors.incomeContainer,
                                selectedLabelColor = financeColors.income
                            )
                        )
                    }

                    FilterChip(
                        selected = !recordAsFinance,
                        onClick = { recordAsFinance = false },
                        label = { Text(stringResource(R.string.planner_opt_just_complete)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                            selectedLabelColor = MaterialTheme.colorScheme.onSurface
                        )
                    )

                    if (recordAsFinance) {
                        OutlinedTextField(
                            value = amountText,
                            onValueChange = { amountText = it },
                            label = { Text(stringResource(R.string.label_amount)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (accounts.isNotEmpty()) {
                            Text(
                                stringResource(R.string.planner_associated_account),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                accounts.forEach { acc ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { selectedAccountId = acc.id }
                                    ) {
                                        RadioButton(
                                            selected = selectedAccountId == acc.id,
                                            onClick = { selectedAccountId = acc.id }
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("${acc.name} (${acc.group})", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val amt = amountText.toDoubleOrNull() ?: targetNote.reminderAmount ?: 0.0
                        viewModel.completeReminderWithTransaction(
                            note = targetNote,
                            recordAsTransaction = recordAsFinance,
                            transactionType = transactionType,
                            amount = if (recordAsFinance) amt else null,
                            accountId = selectedAccountId
                        )
                        // If linked to goal, contribute amount to goal as well
                        if (recordAsFinance && amt > 0 && targetNote.linkedGoalId != null) {
                            val goal = goals.find { it.id == targetNote.linkedGoalId }
                            if (goal != null) {
                                viewModel.contributeToGoal(goal, amt)
                            }
                        }
                        // Immediately shift view to COMPLETED tab as requested
                        selectedTagFilter = "COMPLETED"
                        noteToComplete = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreenPrimary,
                        contentColor = PureWhite
                    )
                ) {
                    Text(stringResource(R.string.planner_confirm_complete), color = PureWhite, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { noteToComplete = null }) {
                    Text(stringResource(R.string.action_cancel), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    // ================= UPDATE GOAL PROGRESS FROM REMINDER DIALOG =================
    if (noteToDetail != null) {
        val targetNote = noteToDetail!!
        val linkedGoal = goals.find { it.id == targetNote.linkedGoalId }
        var progressContributionText by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { noteToDetail = null },
            title = {
                Text(
                    text = stringResource(R.string.planner_update_goal_progress),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.planner_reminder_val, targetNote.title),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (linkedGoal != null) {
                        Text(
                            text = stringResource(R.string.planner_linked_goal_val, linkedGoal.title),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(
                                R.string.planner_goal_status_val,
                                "$currencySymbol${String.format(Locale.US, "%,.2f", linkedGoal.currentAmount)}",
                                "$currencySymbol${String.format(Locale.US, "%,.2f", linkedGoal.targetAmount)}"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        OutlinedTextField(
                            value = progressContributionText,
                            onValueChange = { progressContributionText = it },
                            label = { Text(stringResource(R.string.planner_contribute_goal)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.planner_not_linked_goal),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                if (linkedGoal != null) {
                    Button(
                        onClick = {
                            val addAmt = progressContributionText.toDoubleOrNull() ?: 0.0
                            if (addAmt > 0) {
                                viewModel.contributeToGoal(linkedGoal, addAmt)
                            }
                            noteToDetail = null
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ForestGreenPrimary,
                            contentColor = PureWhite
                        )
                    ) {
                        Text(stringResource(R.string.planner_add_progress), color = PureWhite)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { noteToDetail = null }) {
                    Text(stringResource(R.string.action_close), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    // ================= ADD NOTE / REMINDER WITH DEADLINE DIALOG =================
    if (showAddDialog) {
        var title by remember { mutableStateOf("") }
        var content by remember { mutableStateOf("") }
        var selectedTag by remember { mutableStateOf("REMINDER") }
        var amountStr by remember { mutableStateOf("") }
        var activityType by remember { mutableStateOf("EXPENSE") }
        var deadlineDays by remember { mutableStateOf(7) }
        var customDaysStr by remember { mutableStateOf("7") }
        var selectedGoalId by remember { mutableStateOf<Long?>(null) }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = {
                Text(
                    text = when (selectedTag) {
                        "REMINDER" -> stringResource(R.string.planner_add_reminder)
                        "NOTE" -> stringResource(R.string.planner_add_note)
                        "NEXT_EXPENSE" -> stringResource(R.string.planner_add_next_expense)
                        "RULE" -> stringResource(R.string.planner_add_rule)
                        else -> stringResource(R.string.planner_add_journal_item)
                    },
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
                    // Tag selector
                    Text(
                        stringResource(R.string.planner_type_classification),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("REMINDER", "NOTE", "NEXT_EXPENSE", "RULE").forEach { t ->
                            FilterChip(
                                selected = selectedTag == t,
                                onClick = { selectedTag = t },
                                label = {
                                    Text(
                                        when (t) {
                                            "NEXT_EXPENSE" -> stringResource(R.string.planner_type_next_expense)
                                            "REMINDER" -> stringResource(R.string.planner_type_reminder)
                                            "NOTE" -> stringResource(R.string.planner_type_note)
                                            "RULE" -> stringResource(R.string.planner_type_rule)
                                            else -> t
                                        },
                                        fontSize = 11.sp,
                                        fontWeight = if (selectedTag == t) FontWeight.Bold else FontWeight.Medium
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = if (t == "NEXT_EXPENSE") DarkNavyBackground else ForestGreenPrimary,
                                    selectedLabelColor = PureWhite,
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                    }

                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text(stringResource(R.string.planner_title_hint)) },
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = content,
                        onValueChange = { content = it },
                        label = { Text(stringResource(R.string.planner_notes_desc_label)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(80.dp)
                    )

                    if (selectedTag == "NEXT_EXPENSE") {
                        OutlinedTextField(
                            value = amountStr,
                            onValueChange = { amountStr = it },
                            label = { Text(stringResource(R.string.next_exp_amount_label, baseCurrency)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (selectedTag == "REMINDER") {
                        // Activity classification: Expense vs Income
                        Text(
                            stringResource(R.string.planner_cat_for_reminder),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = activityType == "EXPENSE",
                                onClick = { activityType = "EXPENSE" },
                                label = { Text(stringResource(R.string.planner_opt_expense), fontWeight = FontWeight.Bold) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = financeColors.expenseContainer,
                                    selectedLabelColor = financeColors.expense
                                )
                            )
                            FilterChip(
                                selected = activityType == "INCOME",
                                onClick = { activityType = "INCOME" },
                                label = { Text(stringResource(R.string.planner_opt_income), fontWeight = FontWeight.Bold) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = financeColors.incomeContainer,
                                    selectedLabelColor = financeColors.income
                                )
                            )
                        }

                        OutlinedTextField(
                            value = amountStr,
                            onValueChange = { amountStr = it },
                            label = { Text(stringResource(R.string.planner_est_amount_opt)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth()
                        )

                        // Deadline selection
                        Text(
                            stringResource(R.string.planner_deadline_countdown),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(1, 3, 7, 14, 30).forEach { days ->
                                FilterChip(
                                    selected = deadlineDays == days,
                                    onClick = {
                                        deadlineDays = days
                                        customDaysStr = days.toString()
                                    },
                                    label = { Text(stringResource(R.string.home_days_short, days)) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = DarkGreenContainer,
                                        selectedLabelColor = PureWhite
                                    )
                                )
                            }
                        }

                        OutlinedTextField(
                            value = customDaysStr,
                            onValueChange = {
                                customDaysStr = it
                                it.toIntOrNull()?.let { d -> deadlineDays = d }
                            },
                            label = { Text(stringResource(R.string.planner_custom_deadline_days)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth()
                        )

                        // Optional Goal linking
                        if (goals.isNotEmpty()) {
                            Text(
                                stringResource(R.string.planner_link_goal_opt),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                goals.forEach { g ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                selectedGoalId = if (selectedGoalId == g.id) null else g.id
                                            }
                                    ) {
                                        RadioButton(
                                            selected = selectedGoalId == g.id,
                                            onClick = {
                                                selectedGoalId = if (selectedGoalId == g.id) null else g.id
                                            }
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(g.title, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (title.isNotBlank()) {
                            val parsedAmt = amountStr.toDoubleOrNull()
                            if (selectedTag == "NEXT_EXPENSE") {
                                viewModel.addNextExpense(
                                    title = title,
                                    amount = parsedAmt ?: 0.0,
                                    currency = baseCurrency,
                                    recurrenceType = "MONTHLY",
                                    notes = content
                                )
                            } else {
                                val computedDueDate = if (selectedTag == "REMINDER") {
                                    System.currentTimeMillis() + (deadlineDays.toLong() * 86400000L)
                                } else null

                                viewModel.addNoteOrReminder(
                                    title = title,
                                    content = content,
                                    tag = selectedTag,
                                    dueDateMillis = computedDueDate,
                                    reminderAmount = parsedAmt,
                                    activityType = activityType,
                                    linkedGoalId = selectedGoalId
                                )
                            }
                            showAddDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (selectedTag == "NEXT_EXPENSE") DarkNavyBackground else ForestGreenPrimary,
                        contentColor = PureWhite
                    )
                ) {
                    Text(stringResource(R.string.qe_save_entry), color = PureWhite, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) {
                    Text(stringResource(R.string.action_cancel), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    // Add Next Expense Plan Dialog (Direct from Planner Portal FAB or view)
    if (showAddNextExpenseModal) {
        AddNextExpenseDialog(
            baseCurrency = baseCurrency,
            onDismiss = { showAddNextExpenseModal = false },
            onSave = { title, amount, category, subcategory, recurrenceType, customInterval, dueDateMillis, notes, addToReminders ->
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
                if (addToReminders) {
                    viewModel.addNoteOrReminder(
                        title = "Upcoming: $title",
                        content = notes.ifBlank {
                            "Planned upcoming expense of ${CurrencyService.formatDisplayAmount(amount, baseCurrency)}"
                        },
                        tag = "REMINDER",
                        dueDateMillis = dueDateMillis,
                        reminderAmount = amount
                    )
                }
                showAddNextExpenseModal = false
            }
        )
    }

    // Customization & Sort Dialog (Options for type, date, days left, or other)
    if (showSortDialog) {
        JournalSortCustomizationDialog(
            viewModel = viewModel,
            onDismiss = { showSortDialog = false }
        )
    }

    // ================= EDIT NOTE / REMINDER / BOOKMARK / RULE DIALOG =================
    if (noteToEdit != null) {
        val target = noteToEdit!!
        var editTitle by remember(target) { mutableStateOf(target.title) }
        var editContent by remember(target) { mutableStateOf(target.content) }
        var editTag by remember(target) { mutableStateOf(target.tag) }
        var editActivityType by remember(target) { mutableStateOf(target.activityType) }
        var editAmountStr by remember(target) {
            mutableStateOf(target.reminderAmount?.let { String.format(Locale.US, "%.2f", it) } ?: "")
        }
        val initialDaysRemaining = remember(target) {
            if (target.dueDateMillis != null) {
                val diff = target.dueDateMillis - System.currentTimeMillis()
                ceil(diff.toDouble() / (1000 * 60 * 60 * 24)).toInt().coerceAtLeast(1)
            } else 7
        }
        var editDeadlineDays by remember(target) { mutableStateOf(initialDaysRemaining) }
        var editCustomDaysStr by remember(target) { mutableStateOf(initialDaysRemaining.toString()) }
        var dueDateModified by remember(target) { mutableStateOf(false) }
        var editSelectedGoalId by remember(target) { mutableStateOf(target.linkedGoalId) }

        AlertDialog(
            onDismissRequest = { noteToEdit = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Default.Edit,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    val editTagLabel = when (editTag) {
                        "REMINDER" -> stringResource(R.string.planner_type_reminder)
                        "NOTE" -> stringResource(R.string.planner_type_note)
                        "RULE" -> stringResource(R.string.planner_type_rule)
                        "NEXT_EXPENSE" -> stringResource(R.string.planner_type_next_expense)
                        else -> editTag
                    }
                    Text(
                        text = stringResource(R.string.planner_edit_item_title, editTagLabel),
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
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Type selector
                    Text(
                        stringResource(R.string.planner_type_classification),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("REMINDER", "NOTE", "RULE").forEach { t ->
                            FilterChip(
                                selected = editTag == t,
                                onClick = { editTag = t },
                                label = {
                                    Text(
                                        text = when (t) {
                                            "REMINDER" -> stringResource(R.string.planner_type_reminder)
                                            "NOTE" -> stringResource(R.string.planner_type_note)
                                            "RULE" -> stringResource(R.string.planner_type_rule)
                                            else -> t
                                        },
                                        fontWeight = if (editTag == t) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ForestGreenPrimary,
                                    selectedLabelColor = PureWhite
                                )
                            )
                        }
                    }

                    OutlinedTextField(
                        value = editTitle,
                        onValueChange = { editTitle = it },
                        label = { Text(stringResource(R.string.planner_title_req)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("edit_note_title_input")
                    )

                    OutlinedTextField(
                        value = editContent,
                        onValueChange = { editContent = it },
                        label = { Text(stringResource(R.string.planner_content_details)) },
                        minLines = 3,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("edit_note_content_input")
                    )

                    if (editTag == "RULE") {
                        val isTargetPinned = pinnedRuleId == target.id
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isTargetPinned) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f) else MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (isTargetPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (isTargetPinned) {
                                        viewModel.unpinRule(target.id)
                                    } else {
                                        if (pinnedRuleId != null && pinnedRuleId != target.id) {
                                            ruleToConfirmPin = target
                                        } else {
                                            viewModel.pinRule(target.id)
                                        }
                                    }
                                }
                                .testTag("rule_detail_pin_toggle")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = if (isTargetPinned) Icons.Default.PushPin else Icons.Outlined.PushPin,
                                        contentDescription = null,
                                        tint = if (isTargetPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(
                                            text = if (isTargetPinned) {
                                                stringResource(R.string.planner_pinned_header)
                                            } else {
                                                stringResource(R.string.planner_pin_header)
                                            },
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isTargetPinned) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = if (isTargetPinned) {
                                                stringResource(R.string.planner_pinned_desc)
                                            } else {
                                                stringResource(R.string.planner_pin_tap_desc)
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Text(
                                    text = if (isTargetPinned) {
                                        stringResource(R.string.planner_unpin_rule)
                                    } else {
                                        stringResource(R.string.planner_pin_rule)
                                    },
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = if (isTargetPinned) financeColors.expense else MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    if (editTag == "REMINDER") {
                        // Expense vs Income
                        Text(
                            stringResource(R.string.planner_cat_for_reminder),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = editActivityType == "EXPENSE",
                                onClick = { editActivityType = "EXPENSE" },
                                label = { Text(stringResource(R.string.planner_opt_expense), fontWeight = FontWeight.Bold) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = financeColors.expenseContainer,
                                    selectedLabelColor = financeColors.expense
                                )
                            )
                            FilterChip(
                                selected = editActivityType == "INCOME",
                                onClick = { editActivityType = "INCOME" },
                                label = { Text(stringResource(R.string.planner_opt_income), fontWeight = FontWeight.Bold) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = financeColors.incomeContainer,
                                    selectedLabelColor = financeColors.income
                                )
                            )
                        }

                        OutlinedTextField(
                            value = editAmountStr,
                            onValueChange = { editAmountStr = it },
                            label = { Text(stringResource(R.string.planner_est_amount_opt)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("edit_note_amount_input")
                        )

                        // Deadline selection
                        Text(
                            stringResource(R.string.planner_deadline_countdown),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(1, 3, 7, 14, 30).forEach { days ->
                                FilterChip(
                                    selected = editDeadlineDays == days,
                                    onClick = {
                                        editDeadlineDays = days
                                        editCustomDaysStr = days.toString()
                                        dueDateModified = true
                                    },
                                    label = { Text(stringResource(R.string.home_days_short, days)) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = DarkGreenContainer,
                                        selectedLabelColor = PureWhite
                                    )
                                )
                            }
                        }

                        OutlinedTextField(
                            value = editCustomDaysStr,
                            onValueChange = {
                                editCustomDaysStr = it
                                it.toIntOrNull()?.let { d ->
                                    editDeadlineDays = d
                                    dueDateModified = true
                                }
                            },
                            label = { Text(stringResource(R.string.planner_custom_deadline_days)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth()
                        )

                        // Optional Goal linking
                        if (goals.isNotEmpty()) {
                            Text(
                                stringResource(R.string.planner_link_goal_opt),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                goals.forEach { g ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                editSelectedGoalId = if (editSelectedGoalId == g.id) null else g.id
                                            }
                                    ) {
                                        RadioButton(
                                            selected = editSelectedGoalId == g.id,
                                            onClick = {
                                                editSelectedGoalId = if (editSelectedGoalId == g.id) null else g.id
                                            }
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(g.title, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (editTitle.isNotBlank()) {
                            val parsedAmt = editAmountStr.replace(",", "").toDoubleOrNull()
                            val computedDueDate = if (editTag == "REMINDER") {
                                if (dueDateModified || target.dueDateMillis == null) {
                                    System.currentTimeMillis() + (editDeadlineDays.toLong() * 86400000L)
                                } else {
                                    target.dueDateMillis
                                }
                            } else null

                            val updated = target.copy(
                                title = editTitle.trim(),
                                content = editContent.trim(),
                                tag = editTag,
                                dueDateMillis = computedDueDate,
                                reminderAmount = parsedAmt,
                                activityType = editActivityType,
                                linkedGoalId = if (editTag == "REMINDER") editSelectedGoalId else null
                            )
                            viewModel.updateNote(updated)
                            noteToEdit = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreenPrimary,
                        contentColor = PureWhite
                    ),
                    modifier = Modifier.testTag("save_edit_note_button")
                ) {
                    Text(stringResource(R.string.action_save_changes), color = PureWhite, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { noteToEdit = null }) {
                    Text(stringResource(R.string.action_cancel), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    // Confirmation dialog when replacing an already pinned rule
    if (ruleToConfirmPin != null) {
        val targetToPin = ruleToConfirmPin!!
        val currentPinned = notes.find { it.id == pinnedRuleId }
        val currentTitle = currentPinned?.title ?: stringResource(R.string.planner_type_rule)

        AlertDialog(
            onDismissRequest = { ruleToConfirmPin = null },
            title = {
                Text(
                    text = stringResource(R.string.planner_replace_pin_title),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.planner_replace_pin_body, currentTitle, targetToPin.title),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.pinRule(targetToPin.id)
                        ruleToConfirmPin = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreenPrimary,
                        contentColor = PureWhite
                    )
                ) {
                    Text(stringResource(R.string.planner_pin_this_rule), color = PureWhite, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { ruleToConfirmPin = null }) {
                    Text(stringResource(R.string.action_cancel), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }
}
