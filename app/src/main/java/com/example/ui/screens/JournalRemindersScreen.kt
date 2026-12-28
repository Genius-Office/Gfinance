package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.AccountEntity
import com.example.data.local.GoalEntity
import com.example.data.local.JournalNoteEntity
import com.example.domain.CurrencyService
import com.example.domain.DateCountdownUtil
import com.example.ui.FinanceViewModel
import com.example.ui.JournalSortOption
import com.example.ui.components.GracedFooter
import com.example.ui.components.JournalSortCustomizationDialog
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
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
    BackHandler(enabled = isActive) {
        onBack()
    }
    val notes by viewModel.notes.collectAsState()
    val goals by viewModel.goals.collectAsState()
    val accounts by viewModel.accounts.collectAsState()
    val baseCurrency by viewModel.baseCurrency.collectAsState()
    val currencySymbol = CurrencyService.getSymbol(baseCurrency)

    // Tag filter: ALL, NEXT_EXPENSE, REMINDER, NOTE, RULE, then COMPLETED placed after RULE
    var selectedTagFilter by remember(initialTagFilter) {
        val initial = if (initialTagFilter == "BOOKMARK") "NEXT_EXPENSE" else initialTagFilter
        mutableStateOf(initial)
    }
    val tags = listOf("ALL", "NEXT_EXPENSE", "REMINDER", "NOTE", "RULE", "COMPLETED")

    // Dialog states
    var showAddDialog by remember { mutableStateOf(false) }
    var showAddNextExpenseModal by remember { mutableStateOf(false) }
    var noteToComplete by remember { mutableStateOf<JournalNoteEntity?>(null) }
    var noteToDetail by remember { mutableStateOf<JournalNoteEntity?>(null) }
    var noteToContextMenu by remember { mutableStateOf<JournalNoteEntity?>(null) }
    var noteToEdit by remember { mutableStateOf<JournalNoteEntity?>(null) }
    var showSortDialog by remember { mutableStateOf(false) }
    var ruleToConfirmPin by remember { mutableStateOf<JournalNoteEntity?>(null) }

    val pinnedRuleId by viewModel.pinnedRuleId.collectAsState()
    val pinnedRule = remember(notes, pinnedRuleId) {
        if (pinnedRuleId != null) notes.find { it.id == pinnedRuleId } else null
    }

    val dateFormat = remember { SimpleDateFormat("MMM dd, yyyy", Locale.US) }
    val now = System.currentTimeMillis()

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
            com.example.ui.JournalSortOption.DEFAULT -> filteredNotes
            com.example.ui.JournalSortOption.TYPE -> filteredNotes.sortedBy { it.tag }
            com.example.ui.JournalSortOption.DATE_DESC -> filteredNotes.sortedByDescending { it.timestampMillis }
            com.example.ui.JournalSortOption.DATE_ASC -> filteredNotes.sortedBy { it.timestampMillis }
            com.example.ui.JournalSortOption.DAYS_LEFT_ASC -> filteredNotes.sortedWith(compareBy(nullsLast()) { it.dueDateMillis })
            com.example.ui.JournalSortOption.DAYS_LEFT_DESC -> filteredNotes.sortedWith(compareByDescending(nullsLast()) { it.dueDateMillis })
            com.example.ui.JournalSortOption.AMOUNT_DESC -> filteredNotes.sortedByDescending { it.reminderAmount ?: 0.0 }
            com.example.ui.JournalSortOption.AMOUNT_ASC -> filteredNotes.sortedBy { it.reminderAmount ?: 0.0 }
            com.example.ui.JournalSortOption.TITLE_AZ -> filteredNotes.sortedBy { it.title.lowercase(Locale.ROOT) }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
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
                icon = { Icon(Icons.Default.Add, contentDescription = "Add Plan") },
                text = { Text("Add Plan", fontWeight = FontWeight.SemiBold) },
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
                            color = SlateGrey200,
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
                                "ALL" -> "All Active"
                                "NEXT_EXPENSE" -> "Next Expenses"
                                "REMINDER" -> "Reminders"
                                "NOTE" -> "Notes"
                                "RULE" -> "Rules"
                                "COMPLETED" -> "Completed"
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
                                        color = if (isSelected) PureWhite else SlateGrey700
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = when (tag) {
                                        "NEXT_EXPENSE" -> DarkNavyBackground
                                        "COMPLETED" -> DarkGreenContainer
                                        else -> ForestGreenPrimary
                                    },
                                    selectedLabelColor = PureWhite,
                                    containerColor = SlateGrey100,
                                    labelColor = SlateGrey700
                                ),
                                leadingIcon = {
                                    when (tag) {
                                        "NEXT_EXPENSE" -> {
                                            Icon(
                                                Icons.Default.DateRange,
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp),
                                                tint = if (isSelected) PureWhite else NavyPrimary
                                            )
                                        }
                                        "COMPLETED" -> {
                                            Icon(
                                                Icons.Default.CheckCircle,
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp),
                                                tint = if (isSelected) PureWhite else ForestGreenPrimary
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
                            .background(ForestGreenPrimary.copy(alpha = 0.12f), CircleShape)
                            .testTag("journal_customization_sort_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = "Customization & Sort Options",
                            tint = ForestGreenPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            HorizontalDivider(color = SlateGrey200, thickness = 1.dp)

            // Switch to dedicated Next Expenses portal view when Next Expenses is selected
            if (selectedTagFilter == "NEXT_EXPENSE") {
                NextExpensesView(
                    viewModel = viewModel,
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f)
                        .testTag("journal_notes_list"),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Top Spotlight on Upcoming Next Expenses in Planner (Navy, Green & Red Arrangement)
                    if (selectedTagFilter == "ALL") {
                        item {
                            Card(
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = DarkNavyBackground),
                                border = BorderStroke(1.2.dp, DarkNavySurface),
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
                                                text = "NEXT EXPENSES • SEPTEMBER",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFF93C5FD)
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "Internet Payment • Rent • Water Bill",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = PureWhite
                                        )
                                        if (com.example.domain.LocalAppMode.current == com.example.domain.AppMode.LEARNER) {
                                            Text(
                                                text = "Tap to view calendar and upcoming expenses",
                                                fontSize = 11.sp,
                                                color = Color(0xFF94A3B8)
                                            )
                                        }
                                    }

                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = "865,000 $currencySymbol",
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
                                                text = "View Plans →",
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
                        colors = CardDefaults.cardColors(containerColor = SlateGrey50),
                        border = BorderStroke(1.dp, SlateGrey200),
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
                                    imageVector = if (selectedTagFilter == "COMPLETED") Icons.Default.TaskAlt else Icons.Default.EventNote,
                                    contentDescription = null,
                                    tint = SlateGrey400,
                                    modifier = Modifier.size(36.dp)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = if (selectedTagFilter == "COMPLETED") "No completed activities yet" else "No entries in this category",
                                    color = SlateGrey600,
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
                    val linkedGoal = goals.find { it.id == item.linkedGoalId }

                    // Countdown calculations: days remaining based on phone local time zone
                    val daysRemaining = DateCountdownUtil.calculateDaysRemaining(item.dueDateMillis)
                    val isDueOrOverdue = daysRemaining != null && daysRemaining <= 0

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { noteToEdit = item }
                            .testTag("note_item_${item.id}"),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = when {
                                item.isCompleted -> PaleGreenContainer.copy(alpha = 0.45f)
                                isReminder -> Color(0xFF1E293B)
                                isDueOrOverdue -> ClassificationExpenseBg
                                else -> PureWhite
                            }
                        ),
                        border = BorderStroke(
                            width = 1.dp,
                            color = when {
                                item.isCompleted -> MintAccent
                                isReminder -> Color(0xFF334155)
                                isDueOrOverdue -> ExpenseRed.copy(alpha = 0.5f)
                                else -> SlateGrey200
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
                                                    item.isCompleted -> PaleGreenContainer
                                                    isReminder -> Color(0xFF334155)
                                                    item.tag == "BOOKMARK" -> NavyLightContainer
                                                    item.tag == "RULE" -> PaleGreenContainer
                                                    else -> SlateGrey100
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
                                                item.isCompleted -> DarkGreenContainer
                                                item.tag == "REMINDER" -> if (isDueOrOverdue) ExpenseRed else WarningAmber
                                                item.tag == "BOOKMARK" -> NavyPrimary
                                                item.tag == "RULE" -> ForestGreenPrimary
                                                else -> SlateGrey700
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
                                            color = if (isReminder) Color.White else SlateGrey900,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = "${item.tag} • ${dateFormat.format(Date(item.timestampMillis))}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (isReminder) Color.White else SlateGrey600,
                                                fontWeight = if (isReminder) FontWeight.SemiBold else FontWeight.Normal
                                            )
                                            if (item.tag == "RULE" && pinnedRuleId == item.id) {
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Surface(
                                                    shape = RoundedCornerShape(4.dp),
                                                    color = ForestGreenPrimary.copy(alpha = 0.15f)
                                                ) {
                                                    Text(
                                                        text = "📌 Pinned",
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = ForestGreenPrimary,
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
                                                    text = when {
                                                        daysRemaining > 0 -> "${daysRemaining}d"
                                                        daysRemaining == 0 -> "0d"
                                                        else -> "${daysRemaining}d"
                                                    },
                                                    color = if (isDueOrOverdue) ExpenseRed else Color.Black,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    fontSize = 12.sp,
                                                    lineHeight = 13.sp
                                                )
                                                Text(
                                                    text = if (isDueOrOverdue) "DUE" else "LEFT",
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
                                            text = "COMPLETED",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = PureWhite,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }

                            // Content body (factoring in dynamic days left for auto-pay bills)
                            val displayContent = remember(item, daysRemaining) {
                                if (item.title.contains("Electric", ignoreCase = true) && daysRemaining != null) {
                                    val daysStr = if (daysRemaining > 0) "$daysRemaining days left" else "Due today"
                                    "Autopay scheduled on 28th ($daysStr). Verify kilowatt consumption drop to ensure billing accuracy."
                                } else {
                                    item.content
                                }
                            }

                            if (displayContent.isNotBlank()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = displayContent,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (isReminder) Color(0xFFCBD5E1) else SlateGrey800
                                )
                            }

                            // Linked Milestone/Goal Badge if any
                            if (linkedGoal != null) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (isReminder) Color(0xFF334155) else NavyLightContainer,
                                    border = BorderStroke(1.dp, NavyAccent.copy(alpha = 0.3f)),
                                    modifier = Modifier.clickable { noteToDetail = item }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Default.Flag,
                                            contentDescription = null,
                                            tint = if (isReminder) Color(0xFF38BDF8) else NavyPrimary,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "Linked Goal: ${linkedGoal.title} (Tap to update progress)",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isReminder) Color.White else NavyPrimary
                                        )
                                    }
                                }
                            }

                            // Bottom actions row for Reminders
                            Spacer(modifier = Modifier.height(12.dp))
                            HorizontalDivider(color = if (isReminder) Color(0xFF334155) else SlateGrey200)
                            Spacer(modifier = Modifier.height(8.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Details / Due date / Amount
                                Column {
                                    if (item.reminderAmount != null && item.reminderAmount > 0) {
                                        Text(
                                            text = "Amount: $currencySymbol${String.format(Locale.US, "%,.2f", item.reminderAmount)} (${item.activityType})",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (item.activityType == "INCOME") MintAccent else ExpenseRed
                                        )
                                    }
                                    if (item.dueDateMillis != null) {
                                        Text(
                                            text = "Deadline: ${DateCountdownUtil.formatDeadline(item.dueDateMillis)} (${DateCountdownUtil.formatCountdownLabel(item.dueDateMillis)})",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isReminder) Color.White else if (isDueOrOverdue && !item.isCompleted) ExpenseRed else SlateGrey600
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
                                            colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary),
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
                                            Text("Complete", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PureWhite)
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
                                                contentDescription = "Options",
                                                tint = SlateGrey600,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }

                                        DropdownMenu(
                                            expanded = noteToContextMenu == item,
                                            onDismissRequest = { noteToContextMenu = null }
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text(if (item.tag == "RULE") "Edit Rule" else "Edit Entry") },
                                                leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null, tint = ForestGreenPrimary) },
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
                                                    text = { Text(if (isPinned) "Unpin Rule" else "Pin Rule") },
                                                    leadingIcon = {
                                                        Icon(
                                                            imageVector = if (isPinned) Icons.Default.PushPin else Icons.Outlined.PushPin,
                                                            contentDescription = null,
                                                            tint = if (isPinned) MintAccent else ForestGreenPrimary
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
                                                    text = { Text("Duplicate") },
                                                    leadingIcon = {
                                                        Icon(Icons.Default.ContentCopy, contentDescription = null, tint = ForestGreenPrimary)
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
                                                    text = { Text("Update Goal Progress") },
                                                    leadingIcon = { Icon(Icons.Default.TrendingUp, contentDescription = null, tint = ForestGreenPrimary) },
                                                    onClick = {
                                                        noteToContextMenu = null
                                                        noteToDetail = item
                                                    }
                                                )
                                            }

                                            if (!item.isCompleted && isReminder) {
                                                DropdownMenuItem(
                                                    text = { Text("Mark as Complete") },
                                                    leadingIcon = { Icon(Icons.Default.TaskAlt, contentDescription = null, tint = ForestGreenPrimary) },
                                                    onClick = {
                                                        noteToContextMenu = null
                                                        noteToComplete = item
                                                    }
                                                )
                                            } else if (item.isCompleted) {
                                                DropdownMenuItem(
                                                    text = { Text("Reopen / Mark Pending") },
                                                    leadingIcon = { Icon(Icons.Default.Replay, contentDescription = null, tint = WarningAmber) },
                                                    onClick = {
                                                        noteToContextMenu = null
                                                        viewModel.toggleReminderCompleted(item)
                                                    }
                                                )
                                            }

                                            DropdownMenuItem(
                                                text = { Text(if (item.tag == "RULE") "Delete Rule" else "Delete Entry", color = ExpenseRed) },
                                                leadingIcon = { Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = ExpenseRed) },
                                                onClick = {
                                                    noteToContextMenu = null
                                                    viewModel.deleteNote(item)
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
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
                    text = "Complete Activity: ${targetNote.title}",
                    fontWeight = FontWeight.Bold,
                    color = SlateGrey900
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Great job! This activity will shift immediately to the 'Completed' tab.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SlateGrey600
                    )

                    HorizontalDivider(color = SlateGrey200)

                    Text(
                        text = "Record as Financial Transaction?",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelMedium,
                        color = SlateGrey900
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = recordAsFinance && transactionType == "EXPENSE",
                            onClick = {
                                recordAsFinance = true
                                transactionType = "EXPENSE"
                            },
                            label = { Text("Expense (Red)", fontWeight = FontWeight.Bold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ClassificationExpenseBg,
                                selectedLabelColor = ClassificationExpenseRed
                            )
                        )
                        FilterChip(
                            selected = recordAsFinance && transactionType == "INCOME",
                            onClick = {
                                recordAsFinance = true
                                transactionType = "INCOME"
                            },
                            label = { Text("Income (Blue)", fontWeight = FontWeight.Bold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ClassificationIncomeBg,
                                selectedLabelColor = ClassificationIncomeBlue
                            )
                        )
                    }

                    FilterChip(
                        selected = !recordAsFinance,
                        onClick = { recordAsFinance = false },
                        label = { Text("Just Complete (No Financial Entry)") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SlateGrey100,
                            selectedLabelColor = SlateGrey800
                        )
                    )

                    if (recordAsFinance) {
                        OutlinedTextField(
                            value = amountText,
                            onValueChange = { amountText = it },
                            label = { Text("Amount") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (accounts.isNotEmpty()) {
                            Text("Associated Account:", style = MaterialTheme.typography.labelSmall, color = SlateGrey600)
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
                                        Text("${acc.name} (${acc.group})", fontSize = 13.sp, color = SlateGrey800)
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
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary)
                ) {
                    Text("Confirm Complete", color = PureWhite, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { noteToComplete = null }) {
                    Text("Cancel", color = SlateGrey700)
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
                    text = "Update Goal Progress",
                    fontWeight = FontWeight.Bold,
                    color = SlateGrey900
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Reminder: ${targetNote.title}",
                        fontWeight = FontWeight.Bold,
                        color = SlateGrey800
                    )
                    if (linkedGoal != null) {
                        Text(
                            text = "Linked Goal: ${linkedGoal.title}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ForestGreenPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Current Status: $currencySymbol${String.format(Locale.US, "%,.2f", linkedGoal.currentAmount)} / $currencySymbol${String.format(Locale.US, "%,.2f", linkedGoal.targetAmount)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = SlateGrey600
                        )

                        OutlinedTextField(
                            value = progressContributionText,
                            onValueChange = { progressContributionText = it },
                            label = { Text("Contribute to Goal") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Text(
                            text = "This reminder is not yet linked to a specific goal.",
                            style = MaterialTheme.typography.bodySmall,
                            color = SlateGrey600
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
                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary)
                    ) {
                        Text("Add Progress", color = PureWhite)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { noteToDetail = null }) {
                    Text("Close", color = SlateGrey700)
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
        var nextExpenseGroup by remember { mutableStateOf(com.example.domain.NextExpenseOrganizer.DEFAULT_GROUP) }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = {
                Text(
                    text = when (selectedTag) {
                        "REMINDER" -> "Add Reminder"
                        "NOTE" -> "Add Note"
                        "NEXT_EXPENSE" -> "Add Next Expense Plan"
                        "RULE" -> "Add Financial Rule"
                        else -> "Add Journal Item"
                    },
                    fontWeight = FontWeight.Bold,
                    color = SlateGrey900
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Tag selector
                    Text("Type / Classification", style = MaterialTheme.typography.labelSmall, color = SlateGrey700)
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
                                        if (t == "NEXT_EXPENSE") "Next Expense" else t.lowercase().replaceFirstChar { it.uppercase() },
                                        fontSize = 11.sp,
                                        fontWeight = if (selectedTag == t) FontWeight.Bold else FontWeight.Medium
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = if (t == "NEXT_EXPENSE") DarkNavyBackground else ForestGreenPrimary,
                                    selectedLabelColor = PureWhite,
                                    containerColor = SlateGrey100,
                                    labelColor = SlateGrey700
                                )
                            )
                        }
                    }

                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Title (e.g. Electricity Bill, Investment Rule)") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = content,
                        onValueChange = { content = it },
                        label = { Text("Notes / Description") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(80.dp)
                    )

                    if (selectedTag == "REMINDER") {
                        // Activity classification: Expense vs Income
                        Text("Financial Category for Reminder:", style = MaterialTheme.typography.labelSmall, color = SlateGrey700)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = activityType == "EXPENSE",
                                onClick = { activityType = "EXPENSE" },
                                label = { Text("Expense (Red)", fontWeight = FontWeight.Bold) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ClassificationExpenseBg,
                                    selectedLabelColor = ClassificationExpenseRed
                                )
                            )
                            FilterChip(
                                selected = activityType == "INCOME",
                                onClick = { activityType = "INCOME" },
                                label = { Text("Income (Blue)", fontWeight = FontWeight.Bold) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ClassificationIncomeBg,
                                    selectedLabelColor = ClassificationIncomeBlue
                                )
                            )
                        }

                        OutlinedTextField(
                            value = amountStr,
                            onValueChange = { amountStr = it },
                            label = { Text("Estimated Amount (optional)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth()
                        )

                        // Deadline selection
                        Text("Deadline Countdown (Circled Days):", style = MaterialTheme.typography.labelSmall, color = SlateGrey700)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(1, 3, 7, 14, 30).forEach { days ->
                                FilterChip(
                                    selected = deadlineDays == days,
                                    onClick = {
                                        deadlineDays = days
                                        customDaysStr = days.toString()
                                    },
                                    label = { Text("${days}d") },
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
                            label = { Text("Custom Deadline in Days") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth()
                        )

                        // Optional Goal linking
                        if (goals.isNotEmpty()) {
                            Text("Link to Milestone / Goal (Optional):", style = MaterialTheme.typography.labelSmall, color = SlateGrey700)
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
                                        Text(g.title, fontSize = 12.sp, color = SlateGrey800)
                                    }
                                }
                            }
                        }
                    } else if (selectedTag == "NEXT_EXPENSE") {
                        OutlinedTextField(
                            value = amountStr,
                            onValueChange = { amountStr = it.filter { ch -> ch.isDigit() || ch == '.' } },
                            label = { Text("Planned Amount ($baseCurrency)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text("Expense Group", style = MaterialTheme.typography.labelSmall, color = SlateGrey700)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            com.example.domain.NextExpenseOrganizer.PRESET_GROUPS.forEach { groupName ->
                                val isSelected = nextExpenseGroup.equals(groupName, ignoreCase = true)
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { nextExpenseGroup = groupName },
                                    label = {
                                        Text(
                                            text = groupName,
                                            fontSize = 11.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = DarkNavyBackground,
                                        selectedLabelColor = PureWhite,
                                        containerColor = SlateGrey100,
                                        labelColor = SlateGrey700
                                    )
                                )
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
                                    expenseGroup = nextExpenseGroup,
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
                                    reminderAmount = parsedAmt
                                )
                            }
                            showAddDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = if (selectedTag == "NEXT_EXPENSE") DarkNavyBackground else ForestGreenPrimary)
                ) {
                    Text("Save Entry", color = PureWhite, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) {
                    Text("Cancel", color = SlateGrey700)
                }
            }
        )
    }

    // Add Next Expense Plan Dialog (Direct from Planner Portal FAB or view)
    if (showAddNextExpenseModal) {
        AddNextExpenseDialog(
            baseCurrency = baseCurrency,
            onDismiss = { showAddNextExpenseModal = false },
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
        var editSelectedGoalId by remember(target) { mutableStateOf(target.linkedGoalId) }

        AlertDialog(
            onDismissRequest = { noteToEdit = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = CircleShape,
                        color = ForestGreenPrimary.copy(alpha = 0.12f),
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Default.Edit,
                                contentDescription = null,
                                tint = ForestGreenPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Edit ${editTag.lowercase().replaceFirstChar { it.uppercase() }}",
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
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Type selector
                    Text("Type / Classification:", style = MaterialTheme.typography.labelSmall, color = SlateGrey700)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("REMINDER", "NOTE", "NEXT_EXPENSE", "RULE").forEach { t ->
                            FilterChip(
                                selected = editTag == t,
                                onClick = { editTag = t },
                                label = {
                                    Text(
                                        text = when (t) {
                                            "REMINDER" -> "Reminder"
                                            "NOTE" -> "Note"
                                            "NEXT_EXPENSE" -> "Next Expense"
                                            "RULE" -> "Rule"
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
                        label = { Text("Title *") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("edit_note_title_input")
                    )

                    OutlinedTextField(
                        value = editContent,
                        onValueChange = { editContent = it },
                        label = { Text("Content / Notes / Rule details") },
                        minLines = 3,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("edit_note_content_input")
                    )

                    if (editTag == "RULE") {
                        val isTargetPinned = pinnedRuleId == target.id
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isTargetPinned) PaleGreenContainer.copy(alpha = 0.6f) else SlateGrey100,
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (isTargetPinned) ForestGreenPrimary else SlateGrey300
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
                                        tint = if (isTargetPinned) ForestGreenPrimary else SlateGrey600,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(
                                            text = if (isTargetPinned) "📌 Pinned to Planner" else "Pin to Planner Header",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isTargetPinned) DarkGreenContainer else SlateGrey900
                                        )
                                        Text(
                                            text = if (isTargetPinned)
                                                "Displays as guiding quote below GFinance title"
                                            else
                                                "Tap to display this rule as your header principle",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (isTargetPinned) ForestGreenPrimary else SlateGrey600
                                        )
                                    }
                                }
                                Text(
                                    text = if (isTargetPinned) "Unpin Rule" else "Pin Rule",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = if (isTargetPinned) ExpenseRed else ForestGreenPrimary
                                )
                            }
                        }
                    }

                    if (editTag == "REMINDER") {
                        // Expense vs Income
                        Text("Financial Category for Reminder:", style = MaterialTheme.typography.labelSmall, color = SlateGrey700)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = editActivityType == "EXPENSE",
                                onClick = { editActivityType = "EXPENSE" },
                                label = { Text("Expense (Red)", fontWeight = FontWeight.Bold) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ClassificationExpenseBg,
                                    selectedLabelColor = ClassificationExpenseRed
                                )
                            )
                            FilterChip(
                                selected = editActivityType == "INCOME",
                                onClick = { editActivityType = "INCOME" },
                                label = { Text("Income (Blue)", fontWeight = FontWeight.Bold) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ClassificationIncomeBg,
                                    selectedLabelColor = ClassificationIncomeBlue
                                )
                            )
                        }

                        OutlinedTextField(
                            value = editAmountStr,
                            onValueChange = { editAmountStr = it },
                            label = { Text("Estimated Amount (optional)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("edit_note_amount_input")
                        )

                        // Deadline selection
                        Text("Deadline Countdown (Circled Days):", style = MaterialTheme.typography.labelSmall, color = SlateGrey700)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(1, 3, 7, 14, 30).forEach { days ->
                                FilterChip(
                                    selected = editDeadlineDays == days,
                                    onClick = {
                                        editDeadlineDays = days
                                        editCustomDaysStr = days.toString()
                                    },
                                    label = { Text("${days}d") },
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
                                it.toIntOrNull()?.let { d -> editDeadlineDays = d }
                            },
                            label = { Text("Custom Deadline in Days") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth()
                        )

                        // Optional Goal linking
                        if (goals.isNotEmpty()) {
                            Text("Link to Milestone / Goal (Optional):", style = MaterialTheme.typography.labelSmall, color = SlateGrey700)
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
                                        Text(g.title, fontSize = 12.sp, color = SlateGrey800)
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
                            val parsedAmt = editAmountStr.toDoubleOrNull()
                            val computedDueDate = if (editTag == "REMINDER") {
                                System.currentTimeMillis() + (editDeadlineDays.toLong() * 86400000L)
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
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary),
                    modifier = Modifier.testTag("save_edit_note_button")
                ) {
                    Text("Save Changes", color = PureWhite, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { noteToEdit = null }) {
                    Text("Cancel", color = SlateGrey700)
                }
            }
        )
    }

    // Confirmation dialog when replacing an already pinned rule
    if (ruleToConfirmPin != null) {
        val targetToPin = ruleToConfirmPin!!
        val currentPinned = notes.find { it.id == pinnedRuleId }
        val currentTitle = currentPinned?.title ?: "another rule"

        AlertDialog(
            onDismissRequest = { ruleToConfirmPin = null },
            title = {
                Text(
                    text = "Replace pinned rule?",
                    fontWeight = FontWeight.Bold,
                    color = SlateGrey900
                )
            },
            text = {
                Text(
                    text = "The currently pinned rule (“$currentTitle”) will be replaced with “${targetToPin.title}” on the Planner header.",
                    color = SlateGrey700,
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.pinRule(targetToPin.id)
                        ruleToConfirmPin = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary)
                ) {
                    Text("Pin This Rule", color = PureWhite, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { ruleToConfirmPin = null }) {
                    Text("Cancel", color = SlateGrey600)
                }
            }
        )
    }
}
