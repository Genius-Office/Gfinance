package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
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
import com.example.ui.components.CelebrationOverlay
import com.example.ui.components.ChangeGoalDeadlineDialog
import com.example.ui.components.GracedFooter
import com.example.ui.components.MilestoneGoalCard
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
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
    val financeColors = LocalFinanceColors.current
    val animationsEnabled = LocalAnimationsEnabled.current
    val todayDateFormat = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US) }
    val todayStr = todayDateFormat.format(Date())

    var selectedGoalIdForTracker by remember { mutableStateOf<Long?>(null) }
    var selectedHabitIdForDetail by remember { mutableStateOf<Long?>(null) }
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab) }
    val tabHistory = remember { mutableStateListOf<Int>() }

    // Keep navToken handling ABOVE early detail-screen returns so bottom-bar nav resets detail views
    var lastNavToken by remember { mutableLongStateOf(navToken) }
    LaunchedEffect(navToken) {
        if (navToken != 0L && navToken != lastNavToken) {
            lastNavToken = navToken
            selectedGoalIdForTracker = null
            selectedHabitIdForDetail = null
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

    val selectedHabitForDetail = remember(selectedHabitIdForDetail, habits) {
        selectedHabitIdForDetail?.let { id -> habits.find { it.id == id } }
    }
    LaunchedEffect(selectedHabitIdForDetail, selectedHabitForDetail) {
        if (selectedHabitIdForDetail != null && selectedHabitForDetail == null) {
            selectedHabitIdForDetail = null
        }
    }

    selectedGoalIdForTracker?.let { trackerGoalId ->
        GoalTrackerScreen(
            goalId = trackerGoalId,
            onBack = { selectedGoalIdForTracker = null },
            viewModel = viewModel,
            modifier = modifier
        )
        return
    }

    selectedHabitForDetail?.let { selectedHabit ->
        com.example.ui.screens.habits.HabitDetailScreen(
            habit = selectedHabit,
            onBack = { selectedHabitIdForDetail = null },
            viewModel = viewModel,
            modifier = modifier
        )
        return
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
    var goalToDelete by remember { mutableStateOf<GoalEntity?>(null) }
    var goalContextMenuTarget by remember { mutableStateOf<GoalEntity?>(null) }

    var habitContextMenuTarget by remember { mutableStateOf<HabitEntity?>(null) }
    var habitToDelete by remember { mutableStateOf<HabitEntity?>(null) }

    val haptic = LocalHapticFeedback.current
    var showCelebration by remember { mutableStateOf(false) }
    var celebrationMessage by remember { mutableStateOf("") }

    Box(modifier = modifier.fillMaxSize()) {
    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.primary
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
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        softWrap = false,
                        color = if (selectedTab == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                icon = {
                    Icon(
                        Icons.Default.Flag,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = if (selectedTab == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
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
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        softWrap = false,
                        color = if (selectedTab == 1) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                icon = {
                    Icon(
                        Icons.Default.SelfImprovement,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = if (selectedTab == 1) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            )
        }

        AnimatedContent(
            targetState = selectedTab,
            transitionSpec = {
                if (animationsEnabled) {
                    fadeIn(tween(220)) togetherWith fadeOut(tween(180))
                } else {
                    fadeIn(snap()) togetherWith fadeOut(snap())
                }
            },
            label = "goalsHabitsTabSwitch",
            modifier = Modifier.weight(1f)
        ) { currentTab ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("goals_habits_scroll"),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (currentTab == 0) {
                    // ================= TAB 0: FINANCIAL & LIFE GOALS =================
                    if (goals.isEmpty()) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, financeColors.cardBorder),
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
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(36.dp)
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text(
                                            text = "No milestones registered yet. Tap '+' to create your first goal!",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                                    goalToDelete = goal
                                }
                            )
                        }
                    }
                } else {
                    // ================= TAB 1: HABITS & LIFESTYLE TRACKER =================
                    if (habits.isEmpty()) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, financeColors.cardBorder),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(28.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        Icons.Default.SelfImprovement,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(38.dp)
                                    )
                                    Text(
                                        text = "No habits tracked yet",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Build daily financial, health, or lifestyle streaks and track your monthly consistency.",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    Button(
                                        onClick = { showAddHabitDialog = true },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = ForestGreenPrimary,
                                            contentColor = PureWhite
                                        ),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.testTag("empty_state_add_habit_button")
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Create First Habit", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    } else {
                    items(habits, key = { it.id }) { habit ->
                        val habitThemeColor = remember(habit.colorHex) {
                            try {
                                Color(android.graphics.Color.parseColor(habit.colorHex))
                            } catch (_: Exception) {
                                Color(0xFF1E78FF)
                            }
                        }
                        val readableHabitColor = if (financeColors.isDark) habitThemeColor.ensureDarkSurfaceReadable() else habitThemeColor
                        val isDoneToday = habit.historyDates.split(",").contains(todayStr)
                        var bounceTriggered by remember(habit.id) { mutableStateOf(false) }
                        val checkScale by animateFloatAsState(
                            targetValue = if (bounceTriggered) 1.28f else 1f,
                            animationSpec = if (animationsEnabled) {
                                spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessMedium
                                )
                            } else {
                                snap()
                            },
                            finishedListener = {
                                if (bounceTriggered) bounceTriggered = false
                            },
                            label = "habitCheckBounce_${habit.id}"
                        )
                        val cardContainer = if (isDoneToday) {
                            if (financeColors.isDark) MaterialTheme.colorScheme.surfaceContainerHigh else habitThemeColor.copy(alpha = 0.12f)
                        } else {
                            MaterialTheme.colorScheme.surface
                        }

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { selectedHabitIdForDetail = habit.id }
                                .testTag("habit_card_${habit.id}"),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = cardContainer),
                            border = BorderStroke(
                                width = if (isDoneToday) 2.dp else 1.2.dp,
                                color = if (isDoneToday) readableHabitColor else readableHabitColor.copy(alpha = 0.45f)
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
                                    // Checkbox toggle with spring bounce + haptic + milestone celebration
                                    IconButton(
                                        onClick = {
                                            if (!isDoneToday) {
                                                val freshTodayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                bounceTriggered = true
                                                val updatedDates = habit.historyDates
                                                    .split(",")
                                                    .filter { it.isNotBlank() }
                                                    .toMutableSet()
                                                    .apply { add(freshTodayStr) }
                                                val cal = Calendar.getInstance()
                                                val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                                                var newStreak = 0
                                                while (updatedDates.contains(sdf.format(cal.time))) {
                                                    newStreak++
                                                    cal.add(Calendar.DAY_OF_YEAR, -1)
                                                }
                                                val isMilestone = newStreak in setOf(3, 7, 14, 21, 30, 50, 100) ||
                                                    (newStreak > habit.bestStreak && newStreak >= 3)
                                                if (isMilestone) {
                                                    celebrationMessage = "🔥 $newStreak-Day Streak! ${habit.title}"
                                                    showCelebration = true
                                                }
                                            }
                                            viewModel.toggleHabitToday(habit)
                                        },
                                        modifier = Modifier
                                            .size(38.dp)
                                            .testTag("habit_check_toggle_${habit.id}")
                                    ) {
                                        Icon(
                                            imageVector = if (isDoneToday) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                            contentDescription = "Toggle Habit",
                                            tint = if (isDoneToday) readableHabitColor else readableHabitColor.copy(alpha = 0.7f),
                                            modifier = Modifier
                                                .size(30.dp)
                                                .scale(checkScale)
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
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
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
                                                        color = habitThemeColor.contrastingInk(),
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            } else {
                                                Surface(
                                                    color = readableHabitColor.copy(alpha = 0.16f),
                                                    border = BorderStroke(1.dp, readableHabitColor.copy(alpha = 0.4f)),
                                                    shape = RoundedCornerShape(6.dp)
                                                ) {
                                                    Text(
                                                        text = "TO DO",
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = readableHabitColor,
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
                                                color = readableHabitColor.copy(alpha = 0.18f),
                                                shape = RoundedCornerShape(4.dp)
                                            ) {
                                                Text(
                                                    text = habit.category,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = readableHabitColor,
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                                )
                                            }
                                            Text(
                                                text = "${habit.targetDaysPerWeek} days/wk • ${habit.frequency}",
                                                style = MaterialTheme.typography.bodySmall,
                                                fontSize = 11.5.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    Column(horizontalAlignment = Alignment.End) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = "${habit.currentStreak}",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = if (habit.currentStreak > 0) readableHabitColor else MaterialTheme.colorScheme.onSurfaceVariant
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
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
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
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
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
                                                text = { Text("Delete Habit", color = financeColors.expense) },
                                                leadingIcon = { Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = financeColors.expense) },
                                                onClick = {
                                                    habitContextMenuTarget = null
                                                    habitToDelete = habit
                                                }
                                            )
                                        }
                                    }
                                }

                                // Footer hint to tap for trend and description
                                Spacer(modifier = Modifier.height(8.dp))
                                HorizontalDivider(color = if (isDoneToday) readableHabitColor.copy(alpha = 0.25f) else MaterialTheme.colorScheme.outlineVariant)
                                Spacer(modifier = Modifier.height(6.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (habit.description.isNotBlank()) habit.description else "Tap for description, monthly trend & day ticking",
                                        fontSize = 11.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                                            color = readableHabitColor
                                        )
                                        Icon(
                                            imageVector = Icons.Default.ChevronRight,
                                            contentDescription = null,
                                            tint = readableHabitColor,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    }
                }

                // Sample Goals, Milestones & Habits (isolated, convertible via "Use this")
                item(key = "starter_sample_goals_habits") {
                    val starterSampleState by viewModel.starterSampleState.collectAsState()
                    val currentLanguage by viewModel.currentLanguage.collectAsState()
                    if (starterSampleState.visibleGoals().isNotEmpty() ||
                        starterSampleState.visibleMilestones().isNotEmpty() ||
                        starterSampleState.visibleHabits().isNotEmpty()
                    ) {
                        com.example.ui.components.SampleGoalsHabitsSection(
                            sampleState = starterSampleState,
                            language = currentLanguage,
                            onUseSampleGoal = { g, target -> viewModel.useSampleGoal(g, target) },
                            onUseSampleMilestone = { m, target -> viewModel.useSampleMilestone(m, target) },
                            onUseSampleHabit = { h -> viewModel.useSampleHabit(h) },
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

    CelebrationOverlay(
        visible = showCelebration,
        message = celebrationMessage,
        onFinished = { showCelebration = false }
    )
    }

    // ================= GOAL DELETE CONFIRMATION DIALOG =================
    goalToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { goalToDelete = null },
            title = { Text("Delete Milestone?", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface) },
            text = {
                Text(
                    text = "Are you sure you want to delete '${target.title}' along with its sub-tasks and trend history?",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteGoal(target)
                        goalToDelete = null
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
                TextButton(onClick = { goalToDelete = null }) {
                    Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    // ================= HABIT DELETE CONFIRMATION DIALOG =================
    habitToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { habitToDelete = null },
            title = { Text("Delete Habit?", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface) },
            text = {
                Text(
                    text = "Are you sure you want to delete '${target.title}'? All streak history will be permanently removed.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteHabit(target)
                        habitToDelete = null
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
                TextButton(onClick = { habitToDelete = null }) {
                    Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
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
                    color = MaterialTheme.colorScheme.onSurface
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
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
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
                                Text("New Milestone", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface)
                                Text("Life milestone, career target, or major achievement", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    // Option 2: New Goal
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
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
                                Text("New Goal", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface)
                                Text("Savings target, emergency fund, or investment fund", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    // Option 3: New Habit (when on Habits tab or as option)
                    if (selectedTab == 1) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)),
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
                                    Text("New Habit", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface)
                                    Text("Daily or weekly positive lifestyle habit", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { viewModel.dismissAddMilestoneOrGoal() }) {
                    Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    color = MaterialTheme.colorScheme.onSurface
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
                        Text("Goal Type", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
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
                        Text("Horizon Period", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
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
                            Text("Link to Account (Optional)", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                            Text("Account additions & withdrawals will record trends in goal tracker", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                                    colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.primary)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("None (Standalone Goal)", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                                    colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.primary)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        acc.name,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "${acc.group} • ${CurrencyService.formatDisplayAmount(acc.currentBalance, acc.currency)}",
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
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
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreenPrimary,
                        contentColor = PureWhite
                    )
                ) {
                    Text("Register Milestone", color = PureWhite, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddGoalDialog = false }) { Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        )
    }

    // ================= EDIT / UPDATE GOAL DETAILS DIALOG =================
    goalToEdit?.let { targetGoal ->
        var editTitle by remember(targetGoal.id) { mutableStateOf(targetGoal.title) }
        var editTargetStr by remember(targetGoal.id) { mutableStateOf(String.format(Locale.US, "%.2f", targetGoal.targetAmount)) }
        var editCurrentStr by remember(targetGoal.id) { mutableStateOf(String.format(Locale.US, "%.2f", targetGoal.currentAmount)) }
        var editType by remember(targetGoal.id) { mutableStateOf(targetGoal.type) }
        var editPeriod by remember(targetGoal.id) { mutableStateOf(targetGoal.period) }
        var editNotes by remember(targetGoal.id) { mutableStateOf(targetGoal.notes) }
        var editAccountId by remember(targetGoal.id) { mutableStateOf(targetGoal.linkedAccountId) }

        AlertDialog(
            onDismissRequest = { goalToEdit = null },
            title = { Text("Edit & Update Milestone Data", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface) },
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
                        Text("Milestone Type", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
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
                        Text("Time Horizon", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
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
                            Text("Linked Account:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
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
                                    colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.primary)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("None (Standalone Goal)", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                                    colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.primary)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        acc.name,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "${acc.group} • ${CurrencyService.formatDisplayAmount(acc.currentBalance, acc.currency)}",
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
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
                            viewModel.linkGoalToAccount(updated, editAccountId)
                        }
                        goalToEdit = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreenPrimary,
                        contentColor = PureWhite
                    )
                ) {
                    Text("Save Changes", color = PureWhite, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { goalToEdit = null }) { Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        )
    }

    // ================= CONTRIBUTE FUNDS DIALOG =================
    goalToContribute?.let { targetGoal ->
        var contribStr by remember(targetGoal.id) { mutableStateOf("50000") }

        AlertDialog(
            onDismissRequest = { goalToContribute = null },
            title = { Text("Contribute to '${targetGoal.title}'", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Enter amount to deposit into this milestone's accumulated balance:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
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
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreenPrimary,
                        contentColor = PureWhite
                    )
                ) {
                    Text("Deposit Funds", color = PureWhite, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { goalToContribute = null }) { Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant) }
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
            title = { Text("Track New Habit & Lifestyle", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface) },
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

                    Text("Category", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

                    Text("Habit Theme Color", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        palette.forEach { cHex ->
                            val swatchColor = Color(android.graphics.Color.parseColor(cHex))
                            val isSel = cHex.equals(selectedColorHex, ignoreCase = true)
                            Surface(
                                shape = CircleShape,
                                color = swatchColor,
                                border = if (isSel) BorderStroke(2.5.dp, MaterialTheme.colorScheme.onSurface) else null,
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .clickable { selectedColorHex = cHex }
                            ) {
                                if (isSel) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.Check, contentDescription = null, tint = swatchColor.contrastingInk(), modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                        }
                    }

                    Text("Target Frequency: $targetDays days per week", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NavyPrimary,
                        contentColor = PureWhite
                    )
                ) {
                    Text("Start Habit Streak", color = PureWhite, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddHabitDialog = false }) { Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        )
    }

    goalToChangeDeadline?.let { targetGoal ->
        ChangeGoalDeadlineDialog(
            goal = targetGoal,
            onDismiss = { goalToChangeDeadline = null },
            onConfirmNewDeadline = { newDeadline ->
                viewModel.updateGoalDeadline(targetGoal.id, newDeadline)
                goalToChangeDeadline = null
            }
        )
    }
}
