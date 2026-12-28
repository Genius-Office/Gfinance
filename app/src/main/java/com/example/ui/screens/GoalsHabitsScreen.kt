package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.GoalEntity
import com.example.data.local.HabitEntity
import com.example.domain.CurrencyService
import com.example.domain.DateCountdownUtil
import com.example.ui.FinanceViewModel
import com.example.ui.components.ChangeGoalDeadlineDialog
import com.example.ui.components.GracedFooter
import com.example.ui.components.MilestoneGoalCard
import com.example.ui.theme.*
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoalsHabitsScreen(
    viewModel: FinanceViewModel,
    initialTab: Int = 0,
    navToken: Long = 0L,
    isActive: Boolean = true,
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val goals by viewModel.goals.collectAsState()
    val habits by viewModel.habits.collectAsState()
    val accounts by viewModel.accounts.collectAsState()
    val baseCurrency by viewModel.baseCurrency.collectAsState()
    val currencySymbol = CurrencyService.getSymbol(baseCurrency)

    var selectedGoalIdForTracker by remember { mutableStateOf<Long?>(null) }
    var selectedHabitIdForDetail by remember { mutableStateOf<Long?>(null) }

    if (selectedGoalIdForTracker != null) {
        GoalTrackerScreen(
            goalId = selectedGoalIdForTracker!!,
            onBack = { selectedGoalIdForTracker = null },
            viewModel = viewModel,
            modifier = modifier
        )
        return
    }

    if (selectedHabitIdForDetail != null) {
        val selectedHabit = habits.find { it.id == selectedHabitIdForDetail }
        if (selectedHabit != null) {
            com.example.ui.screens.habits.HabitDetailScreen(
                habit = selectedHabit,
                onBack = { selectedHabitIdForDetail = null },
                viewModel = viewModel,
                modifier = modifier
            )
            return
        } else {
            selectedHabitIdForDetail = null
        }
    }

    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab) }
    val tabHistory = remember { mutableStateListOf<Int>() }

    var lastNavToken by remember { mutableLongStateOf(navToken) }
    LaunchedEffect(navToken) {
        if (navToken != 0L && navToken != lastNavToken) {
            lastNavToken = navToken
            selectedTab = initialTab
            tabHistory.clear()
        }
    }

    LaunchedEffect(initialTab) {
        if (selectedTab != initialTab) {
            selectedTab = initialTab
            tabHistory.clear()
        }
    }

    BackHandler(enabled = isActive) {
        if (tabHistory.isNotEmpty()) {
            selectedTab = tabHistory.removeAt(tabHistory.size - 1)
        } else {
            onBack()
        }
    }
    var showAddGoalDialog by remember { mutableStateOf(false) }
    var showAddHabitDialog by remember { mutableStateOf(false) }
    var defaultGoalTypeForAdd by remember { mutableStateOf("SAVINGS") }

    val showAddMilestoneOrGoalTrigger by viewModel.showAddMilestoneOrGoalDialog.collectAsState()

    var goalToContribute by remember { mutableStateOf<GoalEntity?>(null) }
    var goalToEdit by remember { mutableStateOf<GoalEntity?>(null) }
    var goalToChangeDeadline by remember { mutableStateOf<GoalEntity?>(null) }
    var goalContextMenuTarget by remember { mutableStateOf<GoalEntity?>(null) }

    var habitContextMenuTarget by remember { mutableStateOf<HabitEntity?>(null) }

    Column(modifier = modifier.fillMaxSize()) {
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = PureWhite,
            contentColor = ForestGreenPrimary
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = {
                    if (selectedTab != 0) {
                        tabHistory.add(selectedTab)
                        selectedTab = 0
                    }
                },
                text = {
                    Text(
                        "Milestones & Goals",
                        fontWeight = if (selectedTab == 0) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 13.sp,
                        color = if (selectedTab == 0) ForestGreenPrimary else SlateGrey600
                    )
                },
                icon = {
                    Icon(
                        Icons.Default.Flag,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = if (selectedTab == 0) ForestGreenPrimary else SlateGrey600
                    )
                }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = {
                    if (selectedTab != 1) {
                        tabHistory.add(selectedTab)
                        selectedTab = 1
                    }
                },
                text = {
                    Text(
                        "Habits & Lifestyle",
                        fontWeight = if (selectedTab == 1) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 13.sp,
                        color = if (selectedTab == 1) ForestGreenPrimary else SlateGrey600
                    )
                },
                icon = {
                    Icon(
                        Icons.Default.SelfImprovement,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = if (selectedTab == 1) ForestGreenPrimary else SlateGrey600
                    )
                }
            )
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("goals_habits_scroll"),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (selectedTab == 0) {
                // ================= TAB 0: FINANCIAL & LIFE GOALS =================
                if (goals.isEmpty()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = SlateGrey50),
                            border = BorderStroke(1.dp, SlateGrey200),
                            shape = RoundedCornerShape(14.dp),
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
                                        Icons.Default.Flag,
                                        contentDescription = null,
                                        tint = SlateGrey400,
                                        modifier = Modifier.size(36.dp)
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = "No milestones registered yet. Tap '+' to create your first goal!",
                                        color = SlateGrey600,
                                        fontWeight = FontWeight.Medium,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            }
                        }
                    }
                } else {
                    items(goals, key = { it.id }) { goal ->
                        val pct = if (goal.targetAmount > 0) ((goal.currentAmount / goal.targetAmount) * 100).toInt() else 0
                        MilestoneGoalCard(
                            goal = goal,
                            accounts = accounts,
                            currencySymbol = currencySymbol,
                            onCardClick = { selectedGoalIdForTracker = goal.id },
                            onAddFunds = { goalToContribute = goal },
                            onEditGoal = { goalToEdit = goal },
                            onChangeDeadline = { goalToChangeDeadline = goal },
                            onToggleAchieved = {
                                viewModel.updateGoal(goal.copy(isAchieved = !goal.isAchieved))
                            },
                            onLinkAccount = {
                                goalToEdit = goal
                            },
                            onShareGoal = {
                                val shareText = """
                                    GFINANCE - MILESTONE PROGRESS
                                    Goal: ${goal.title}
                                    Status: $currencySymbol${String.format(Locale.US, "%,.2f", goal.currentAmount)} / $currencySymbol${String.format(Locale.US, "%,.2f", goal.targetAmount)} ($pct%)
                                    Type: ${goal.type}
                                    
                                    Financial freedom tracked with GFinance!
                                """.trimIndent()
                                val shareIntent = Intent().apply {
                                    action = Intent.ACTION_SEND
                                    putExtra(Intent.EXTRA_TEXT, shareText)
                                    type = "text/plain"
                                }
                                context.startActivity(Intent.createChooser(shareIntent, "Share Milestone"))
                            },
                            onDeleteGoal = {
                                viewModel.deleteGoal(goal)
                            }
                        )
                    }
                }
            } else {
                // ================= TAB 1: HABITS & LIFESTYLE TRACKER =================
                items(habits, key = { it.id }) { habit ->
                    val habitThemeColor = remember(habit.colorHex) {
                        try {
                            Color(android.graphics.Color.parseColor(habit.colorHex))
                        } catch (_: Exception) {
                            Color(0xFF1E78FF)
                        }
                    }
                    val todayStr = remember { java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date()) }
                    val isDoneToday = habit.historyDates.split(",").contains(todayStr)

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { selectedHabitIdForDetail = habit.id }
                            .testTag("habit_card_${habit.id}"),
                        shape = RoundedCornerShape(14.dp),
                        // Different colors before being checked and once checked
                        colors = CardDefaults.cardColors(
                            containerColor = if (isDoneToday) habitThemeColor.copy(alpha = 0.12f) else Color(0xFFF9FAFB)
                        ),
                        border = BorderStroke(
                            width = if (isDoneToday) 2.dp else 1.2.dp,
                            color = if (isDoneToday) habitThemeColor else habitThemeColor.copy(alpha = 0.45f)
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Checkbox toggle with color transformation
                                IconButton(
                                    onClick = { viewModel.toggleHabitToday(habit) },
                                    modifier = Modifier
                                        .size(38.dp)
                                        .testTag("habit_check_toggle_${habit.id}")
                                ) {
                                    Icon(
                                        imageVector = if (isDoneToday) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                        contentDescription = "Toggle Habit",
                                        tint = if (isDoneToday) habitThemeColor else habitThemeColor.copy(alpha = 0.6f),
                                        modifier = Modifier.size(30.dp)
                                    )
                                }

                                Spacer(modifier = Modifier.width(10.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = habit.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = SlateGrey900,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )

                                        // Status pill changing color before vs once checked
                                        if (isDoneToday) {
                                            Surface(
                                                color = habitThemeColor,
                                                shape = RoundedCornerShape(6.dp)
                                            ) {
                                                Text(
                                                    text = "DONE TODAY 🔥",
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = PureWhite,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        } else {
                                            Surface(
                                                color = habitThemeColor.copy(alpha = 0.15f),
                                                border = BorderStroke(1.dp, habitThemeColor.copy(alpha = 0.35f)),
                                                shape = RoundedCornerShape(6.dp)
                                            ) {
                                                Text(
                                                    text = "TO DO",
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = habitThemeColor,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(3.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Surface(
                                            color = habitThemeColor.copy(alpha = 0.18f),
                                            shape = RoundedCornerShape(4.dp)
                                        ) {
                                            Text(
                                                text = habit.category,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = habitThemeColor,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                            )
                                        }
                                        Text(
                                            text = "${habit.targetDaysPerWeek} days/wk • ${habit.frequency}",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontSize = 11.5.sp,
                                            color = SlateGrey600
                                        )
                                    }
                                }

                                Column(horizontalAlignment = Alignment.End) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "${habit.currentStreak}",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = if (habit.currentStreak > 0) habitThemeColor else SlateGrey600
                                        )
                                        Text(
                                            text = " 🔥",
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }
                                    Text(
                                        text = "Best: ${habit.bestStreak}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontSize = 10.5.sp,
                                        color = SlateGrey600
                                    )
                                }

                                Box {
                                    IconButton(
                                        onClick = { habitContextMenuTarget = habit },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.MoreVert,
                                            contentDescription = "Options",
                                            tint = SlateGrey600,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }

                                    DropdownMenu(
                                        expanded = habitContextMenuTarget == habit,
                                        onDismissRequest = { habitContextMenuTarget = null }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("View Trend & Calendar") },
                                            leadingIcon = { Icon(Icons.Default.CalendarMonth, contentDescription = null) },
                                            onClick = {
                                                habitContextMenuTarget = null
                                                selectedHabitIdForDetail = habit.id
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Delete Habit", color = ExpenseRed) },
                                            leadingIcon = { Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = ExpenseRed) },
                                            onClick = {
                                                habitContextMenuTarget = null
                                                viewModel.deleteHabit(habit)
                                            }
                                        )
                                    }
                                }
                            }

                            // Footer hint to tap for trend and description
                            Spacer(modifier = Modifier.height(8.dp))
                            HorizontalDivider(color = if (isDoneToday) habitThemeColor.copy(alpha = 0.2f) else SlateGrey200)
                            Spacer(modifier = Modifier.height(6.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (habit.description.isNotBlank()) habit.description else "Tap for description, monthly trend & day ticking",
                                    fontSize = 11.5.sp,
                                    color = SlateGrey600,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = "Trend",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = habitThemeColor
                                    )
                                    Icon(
                                        imageVector = Icons.Default.ChevronRight,
                                        contentDescription = null,
                                        tint = habitThemeColor,
                                        modifier = Modifier.size(16.dp)
                                    )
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

    // ================= FAB CREATION CHOICE MODAL =================
    if (showAddMilestoneOrGoalTrigger) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissAddMilestoneOrGoal() },
            title = {
                Text(
                    text = "Create New Item",
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = SlateGrey900
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Option 1: New Milestone
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFFF1F5F9),
                        border = BorderStroke(1.dp, ForestGreenPrimary.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                defaultGoalTypeForAdd = "LIFE_GOAL"
                                viewModel.dismissAddMilestoneOrGoal()
                                showAddGoalDialog = true
                            }
                            .testTag("choice_new_milestone")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .background(ForestGreenPrimary, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Flag, contentDescription = null, tint = PureWhite, modifier = Modifier.size(20.dp))
                            }
                            Column {
                                Text("New Milestone", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = SlateGrey900)
                                Text("Life milestone, career target, or major achievement", fontSize = 11.sp, color = SlateGrey600)
                            }
                        }
                    }

                    // Option 2: New Goal
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFFF1F5F9),
                        border = BorderStroke(1.dp, Color(0xFF0284C7).copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                defaultGoalTypeForAdd = "SAVINGS"
                                viewModel.dismissAddMilestoneOrGoal()
                                showAddGoalDialog = true
                            }
                            .testTag("choice_new_goal")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .background(Color(0xFF0284C7), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Savings, contentDescription = null, tint = PureWhite, modifier = Modifier.size(20.dp))
                            }
                            Column {
                                Text("New Goal", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = SlateGrey900)
                                Text("Savings target, emergency fund, or investment fund", fontSize = 11.sp, color = SlateGrey600)
                            }
                        }
                    }

                    // Option 3: New Habit (when on Habits tab or as option)
                    if (selectedTab == 1) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0xFFF1F5F9),
                            border = BorderStroke(1.dp, NavyPrimary.copy(alpha = 0.4f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.dismissAddMilestoneOrGoal()
                                    showAddHabitDialog = true
                                }
                                .testTag("choice_new_habit")
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .background(NavyPrimary, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.SelfImprovement, contentDescription = null, tint = PureWhite, modifier = Modifier.size(20.dp))
                                }
                                Column {
                                    Text("New Habit", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = SlateGrey900)
                                    Text("Daily or weekly positive lifestyle habit", fontSize = 11.sp, color = SlateGrey600)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { viewModel.dismissAddMilestoneOrGoal() }) {
                    Text("Cancel", color = SlateGrey700)
                }
            }
        )
    }

    // ================= ADD NEW GOAL DIALOG =================
    if (showAddGoalDialog) {
        var goalTitle by remember { mutableStateOf("") }
        var targetStr by remember { mutableStateOf("1000000") }
        var initialStr by remember { mutableStateOf("0") }
        var goalType by remember { mutableStateOf(defaultGoalTypeForAdd) }
        var goalPeriod by remember { mutableStateOf("YEARLY") }
        var notes by remember { mutableStateOf("") }
        var selectedAccountId by remember { mutableStateOf<Long?>(null) }

        AlertDialog(
            onDismissRequest = { showAddGoalDialog = false },
            title = {
                Text(
                    text = if (defaultGoalTypeForAdd == "LIFE_GOAL") "Set Life Milestone" else "Set Financial Goal",
                    fontWeight = FontWeight.Bold,
                    color = SlateGrey900
                )
            },
            text = {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        OutlinedTextField(
                            value = goalTitle,
                            onValueChange = { goalTitle = it },
                            label = { Text("Milestone / Goal Title") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    item {
                        OutlinedTextField(
                            value = targetStr,
                            onValueChange = { targetStr = it },
                            label = { Text("Target Amount") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    item {
                        OutlinedTextField(
                            value = initialStr,
                            onValueChange = { initialStr = it },
                            label = { Text("Initial Deposit Amount (optional)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    item {
                        Text("Goal Type", style = MaterialTheme.typography.labelSmall, color = SlateGrey700)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("SAVINGS", "INVESTMENT", "LIFE_GOAL").forEach { t ->
                                FilterChip(
                                    selected = goalType == t,
                                    onClick = { goalType = t },
                                    label = { Text(t.replace("_", " ").lowercase().replaceFirstChar { it.uppercase() }, fontSize = 11.sp) }
                                )
                            }
                        }
                    }

                    item {
                        Text("Horizon Period", style = MaterialTheme.typography.labelSmall, color = SlateGrey700)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("MONTHLY", "YEARLY", "LONG_TERM").forEach { p ->
                                FilterChip(
                                    selected = goalPeriod == p,
                                    onClick = { goalPeriod = p },
                                    label = { Text(p.lowercase().replaceFirstChar { it.uppercase() }, fontSize = 11.sp) }
                                )
                            }
                        }
                    }

                    if (accounts.isNotEmpty()) {
                        item {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text("Link to Account (Optional)", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = SlateGrey800)
                            Text("Account additions & withdrawals will record trends in goal tracker", fontSize = 10.sp, color = SlateGrey600)
                        }
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedAccountId = null }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = selectedAccountId == null,
                                    onClick = { selectedAccountId = null },
                                    colors = RadioButtonDefaults.colors(selectedColor = ForestGreenPrimary)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("None (Standalone Goal)", fontSize = 11.sp, color = SlateGrey700)
                            }
                        }
                        items(accounts, key = { it.id }) { acc ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedAccountId = acc.id }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = selectedAccountId == acc.id,
                                    onClick = { selectedAccountId = acc.id },
                                    colors = RadioButtonDefaults.colors(selectedColor = ForestGreenPrimary)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Column {
                                    Text(acc.name, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = SlateGrey900)
                                    Text("${acc.group} • ${CurrencyService.formatDisplayAmount(acc.currentBalance, acc.currency)}", fontSize = 10.sp, color = SlateGrey600)
                                }
                            }
                        }
                    }

                    item {
                        OutlinedTextField(
                            value = notes,
                            onValueChange = { notes = it },
                            label = { Text("Strategy / Vault Notes") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val target = targetStr.toDoubleOrNull() ?: 0.0
                        val initial = initialStr.toDoubleOrNull() ?: 0.0
                        if (goalTitle.isNotBlank() && target > 0) {
                            viewModel.addGoal(
                                title = goalTitle,
                                targetAmount = target,
                                currentAmount = initial,
                                type = goalType,
                                period = goalPeriod,
                                notes = notes,
                                linkedAccountId = selectedAccountId
                            )
                            showAddGoalDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary)
                ) {
                    Text("Register Milestone", color = PureWhite, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddGoalDialog = false }) { Text("Cancel", color = SlateGrey700) }
            }
        )
    }

    // ================= EDIT / UPDATE GOAL DETAILS DIALOG =================
    if (goalToEdit != null) {
        val targetGoal = goalToEdit!!
        var editTitle by remember { mutableStateOf(targetGoal.title) }
        var editTargetStr by remember { mutableStateOf(String.format(Locale.US, "%.2f", targetGoal.targetAmount)) }
        var editCurrentStr by remember { mutableStateOf(String.format(Locale.US, "%.2f", targetGoal.currentAmount)) }
        var editType by remember { mutableStateOf(targetGoal.type) }
        var editPeriod by remember { mutableStateOf(targetGoal.period) }
        var editNotes by remember { mutableStateOf(targetGoal.notes) }
        var editAccountId by remember { mutableStateOf(targetGoal.linkedAccountId) }

        AlertDialog(
            onDismissRequest = { goalToEdit = null },
            title = { Text("Edit & Update Milestone Data", fontWeight = FontWeight.Bold, color = SlateGrey900) },
            text = {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        OutlinedTextField(
                            value = editTitle,
                            onValueChange = { editTitle = it },
                            label = { Text("Milestone Title") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    item {
                        OutlinedTextField(
                            value = editTargetStr,
                            onValueChange = { editTargetStr = it },
                            label = { Text("Target Goal Amount") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    item {
                        OutlinedTextField(
                            value = editCurrentStr,
                            onValueChange = { editCurrentStr = it },
                            label = { Text("Current Accumulated Amount") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    item {
                        Text("Milestone Type", style = MaterialTheme.typography.labelSmall, color = SlateGrey700)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("SAVINGS", "INVESTMENT", "LIFE_GOAL").forEach { t ->
                                FilterChip(
                                    selected = editType == t,
                                    onClick = { editType = t },
                                    label = { Text(t.replace("_", " ").lowercase().replaceFirstChar { it.uppercase() }, fontSize = 11.sp) }
                                )
                            }
                        }
                    }

                    item {
                        Text("Time Horizon", style = MaterialTheme.typography.labelSmall, color = SlateGrey700)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("MONTHLY", "YEARLY", "LONG_TERM").forEach { p ->
                                FilterChip(
                                    selected = editPeriod == p,
                                    onClick = { editPeriod = p },
                                    label = { Text(p.lowercase().replaceFirstChar { it.uppercase() }, fontSize = 11.sp) }
                                )
                            }
                        }
                    }

                    if (accounts.isNotEmpty()) {
                        item {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text("Linked Account:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = SlateGrey800)
                        }
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { editAccountId = null }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = editAccountId == null,
                                    onClick = { editAccountId = null },
                                    colors = RadioButtonDefaults.colors(selectedColor = ForestGreenPrimary)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("None (Standalone Goal)", fontSize = 11.sp, color = SlateGrey700)
                            }
                        }
                        items(accounts, key = { it.id }) { acc ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { editAccountId = acc.id }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = editAccountId == acc.id,
                                    onClick = { editAccountId = acc.id },
                                    colors = RadioButtonDefaults.colors(selectedColor = ForestGreenPrimary)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Column {
                                    Text(acc.name, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = SlateGrey900)
                                    Text("${acc.group} • ${CurrencyService.formatDisplayAmount(acc.currentBalance, acc.currency)}", fontSize = 10.sp, color = SlateGrey600)
                                }
                            }
                        }
                    }

                    item {
                        OutlinedTextField(
                            value = editNotes,
                            onValueChange = { editNotes = it },
                            label = { Text("Notes & Execution Plan") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val newTarget = editTargetStr.toDoubleOrNull() ?: targetGoal.targetAmount
                        val newCurrent = editCurrentStr.toDoubleOrNull() ?: targetGoal.currentAmount
                        val updated = targetGoal.copy(
                            title = editTitle.ifBlank { targetGoal.title },
                            targetAmount = newTarget,
                            currentAmount = newCurrent,
                            type = editType,
                            period = editPeriod,
                            notes = editNotes,
                            linkedAccountId = editAccountId,
                            isAchieved = newCurrent >= newTarget
                        )
                        viewModel.updateGoal(updated)
                        if (editAccountId != targetGoal.linkedAccountId) {
                            viewModel.linkGoalToAccount(targetGoal, editAccountId)
                        }
                        goalToEdit = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary)
                ) {
                    Text("Save Changes", color = PureWhite, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { goalToEdit = null }) { Text("Cancel", color = SlateGrey700) }
            }
        )
    }

    // ================= CONTRIBUTE FUNDS DIALOG =================
    if (goalToContribute != null) {
        val targetGoal = goalToContribute!!
        var contribStr by remember { mutableStateOf("50000") }

        AlertDialog(
            onDismissRequest = { goalToContribute = null },
            title = { Text("Contribute to '${targetGoal.title}'", fontWeight = FontWeight.Bold, color = SlateGrey900) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Enter amount to deposit into this milestone's accumulated balance:",
                        style = MaterialTheme.typography.bodySmall,
                        color = SlateGrey600
                    )
                    OutlinedTextField(
                        value = contribStr,
                        onValueChange = { contribStr = it },
                        label = { Text("Deposit Amount") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        contribStr.toDoubleOrNull()?.let { amt ->
                            viewModel.contributeToGoal(targetGoal, amt)
                        }
                        goalToContribute = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary)
                ) {
                    Text("Deposit Funds", color = PureWhite, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { goalToContribute = null }) { Text("Cancel", color = SlateGrey700) }
            }
        )
    }

    // ================= ADD HABIT DIALOG =================
    if (showAddHabitDialog) {
        var habitTitle by remember { mutableStateOf("") }
        var habitDescription by remember { mutableStateOf("") }
        var habitCat by remember { mutableStateOf("LIFESTYLE") }
        var targetDays by remember { mutableIntStateOf(7) }
        var frequency by remember { mutableStateOf("EVERYDAY") }
        var timeOfDay by remember { mutableStateOf("ANYTIME") }
        var repsLabel by remember { mutableStateOf("1 REP") }
        var selectedColorHex by remember { mutableStateOf("#1E78FF") }

        val palette = listOf("#1E78FF", "#E53935", "#10B981", "#F59E0B", "#8B5CF6", "#06B6D4", "#EC4899", "#F97316")

        AlertDialog(
            onDismissRequest = { showAddHabitDialog = false },
            title = { Text("Track New Habit & Lifestyle", fontWeight = FontWeight.Bold, color = SlateGrey900) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = habitTitle,
                        onValueChange = { habitTitle = it },
                        label = { Text("Habit Title (e.g. Bible Study, Exercise)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = habitDescription,
                        onValueChange = { habitDescription = it },
                        label = { Text("Description & Motivation") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text("Category", style = MaterialTheme.typography.labelSmall, color = SlateGrey700)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("LIFESTYLE", "SPIRITUAL", "FINANCIAL", "HEALTH", "PRODUCTIVITY").forEach { cat ->
                            FilterChip(
                                selected = habitCat == cat,
                                onClick = { habitCat = cat },
                                label = { Text(cat.lowercase().replaceFirstChar { it.uppercase() }, fontSize = 11.sp) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = frequency,
                            onValueChange = { frequency = it },
                            label = { Text("Frequency") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = repsLabel,
                            onValueChange = { repsLabel = it },
                            label = { Text("Reps / Target") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    OutlinedTextField(
                        value = timeOfDay,
                        onValueChange = { timeOfDay = it },
                        label = { Text("Time of Day (e.g. ANYTIME, MORNING)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text("Habit Theme Color", style = MaterialTheme.typography.labelSmall, color = SlateGrey700)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        palette.forEach { cHex ->
                            val isSel = cHex.equals(selectedColorHex, ignoreCase = true)
                            Surface(
                                shape = CircleShape,
                                color = Color(android.graphics.Color.parseColor(cHex)),
                                border = if (isSel) BorderStroke(2.5.dp, SlateGrey900) else null,
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .clickable { selectedColorHex = cHex }
                            ) {
                                if (isSel) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.Check, contentDescription = null, tint = PureWhite, modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                        }
                    }

                    Text("Target Frequency: $targetDays days per week", style = MaterialTheme.typography.labelSmall, color = SlateGrey700)
                    Slider(
                        value = targetDays.toFloat(),
                        onValueChange = { targetDays = it.toInt() },
                        valueRange = 1f..7f,
                        steps = 5
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (habitTitle.isNotBlank()) {
                            viewModel.addHabit(
                                title = habitTitle.trim(),
                                category = habitCat.trim(),
                                targetDays = targetDays,
                                description = habitDescription.trim(),
                                colorHex = selectedColorHex,
                                timeOfDay = timeOfDay.trim(),
                                frequency = frequency.trim(),
                                repsLabel = repsLabel.trim()
                            )
                            showAddHabitDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary)
                ) {
                    Text("Start Habit Streak", color = PureWhite, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddHabitDialog = false }) { Text("Cancel", color = SlateGrey700) }
            }
        )
    }

    if (goalToChangeDeadline != null) {
        ChangeGoalDeadlineDialog(
            goal = goalToChangeDeadline!!,
            onDismiss = { goalToChangeDeadline = null },
            onConfirmNewDeadline = { newDeadline ->
                viewModel.updateGoalDeadline(goalToChangeDeadline!!.id, newDeadline)
                goalToChangeDeadline = null
            }
        )
    }
}
