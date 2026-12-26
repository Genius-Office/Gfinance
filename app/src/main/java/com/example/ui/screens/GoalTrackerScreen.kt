package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.AccountEntity
import com.example.data.local.GoalEntity
import com.example.data.local.GoalSubTaskEntity
import com.example.data.local.GoalTrendEntity
import com.example.domain.CurrencyService
import com.example.domain.DateCountdownUtil
import com.example.ui.FinanceViewModel
import com.example.ui.components.CelebrationOverlay
import com.example.ui.components.ChangeGoalDeadlineDialog
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoalTrackerScreen(
    goalId: Long,
    onBack: () -> Unit,
    viewModel: FinanceViewModel,
    modifier: Modifier = Modifier
) {
    // Intercept back button to return to goals list
    BackHandler { onBack() }

    DisposableEffect(Unit) {
        viewModel.setDetailedFinancialPageActive(true)
        onDispose {
            viewModel.setDetailedFinancialPageActive(false)
        }
    }

    val allGoals by viewModel.goals.collectAsState()
    val goal = allGoals.find { it.id == goalId }
    val accounts by viewModel.accounts.collectAsState()
    val baseCurrency by viewModel.baseCurrency.collectAsState()
    val currencySymbol = CurrencyService.getSymbol(baseCurrency)

    val subtasksFlow = remember(goalId) { viewModel.getSubTasksForGoal(goalId) }
    val trendsFlow = remember(goalId) { viewModel.getTrendsForGoal(goalId) }
    val subtasks by subtasksFlow.collectAsState(initial = emptyList())
    val trends by trendsFlow.collectAsState(initial = emptyList())

    val financeColors = LocalFinanceColors.current
    val animationsEnabled = LocalAnimationsEnabled.current

    // Dialog states
    var showAddSubTaskDialog by remember { mutableStateOf(false) }
    var showContributeDialog by remember { mutableStateOf(false) }
    var showWithdrawDialog by remember { mutableStateOf(false) }
    var showEditGoalDialog by remember { mutableStateOf(false) }
    var showChangeDeadlineDialog by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showDeleteGoalConfirm by remember { mutableStateOf(false) }
    var subtaskToDelete by remember { mutableStateOf<GoalSubTaskEntity?>(null) }

    val haptic = LocalHapticFeedback.current
    var showCelebration by remember { mutableStateOf(false) }
    var celebrationMessage by remember { mutableStateOf("") }

    if (goal == null) {
        // Goal was deleted or invalid
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Goal not found or was removed", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = onBack,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreenPrimary,
                        contentColor = PureWhite
                    )
                ) {
                    Text("Return to Goals")
                }
            }
        }
        return
    }

    val linkedAccount = accounts.find { it.id == goal.linkedAccountId }
    val pct = if (goal.targetAmount > 0) ((goal.currentAmount / goal.targetAmount) * 100).toInt() else 0
    val animatedGoalProgress by animateFloatAsState(
        targetValue = (pct / 100f).coerceIn(0f, 1f),
        animationSpec = if (animationsEnabled) tween(550) else snap(),
        label = "goalTrackerProgress"
    )
    val remaining = (goal.targetAmount - goal.currentAmount).coerceAtLeast(0.0)

    val dateFormat = remember { SimpleDateFormat("MMMM d, yyyy", Locale.US) }
    val timeFormat = remember { SimpleDateFormat("MMM d, yyyy • h:mm a", Locale.US) }

    val now = System.currentTimeMillis()
    val daysSinceEstablished = TimeUnit.MILLISECONDS.toDays(now - goal.createdAtMillis).coerceAtLeast(0)
    val daysRemaining = TimeUnit.MILLISECONDS.toDays(goal.targetDateMillis - now)

    Box(modifier = modifier.fillMaxSize()) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                title = {
                    Column {
                        Text(
                            text = "Goal Tracker",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = goal.title,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("goal_tracker_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to Milestones",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                },
                actions = {
                    if (linkedAccount != null) {
                        IconButton(
                            onClick = { viewModel.syncGoalWithAccount(goal) },
                            modifier = Modifier.testTag("goal_tracker_sync_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Sync,
                                contentDescription = "Sync with linked account balance",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    IconButton(
                        onClick = { showEditGoalDialog = true },
                        modifier = Modifier.testTag("goal_tracker_edit_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Edit Goal",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Box {
                        IconButton(onClick = { showMenu = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "More Options", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        DropdownMenu(
                            expanded = showMenu,
                            onDismissRequest = { showMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(if (goal.isAchieved) "Mark as In Progress" else "Mark as Achieved 🏆") },
                                leadingIcon = { Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                onClick = {
                                    showMenu = false
                                    viewModel.updateGoal(goal.copy(isAchieved = !goal.isAchieved))
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Change Deadline") },
                                leadingIcon = { Icon(Icons.Default.EditCalendar, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                onClick = {
                                    showMenu = false
                                    showChangeDeadlineDialog = true
                                }
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Delete Goal", color = financeColors.expense) },
                                leadingIcon = { Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = financeColors.expense) },
                                onClick = {
                                    showMenu = false
                                    showDeleteGoalConfirm = true
                                }
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        },
        modifier = Modifier.fillMaxSize()
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .background(MaterialTheme.colorScheme.background)
                .testTag("goal_tracker_content"),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // ================= 1. ESTABLISHMENT & ACCOUNT LINK CARD =================
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("goal_establishment_card"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, financeColors.cardBorder)
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Box(
                                    modifier = Modifier
                                        .size(46.dp)
                                        .background(
                                            when (goal.type) {
                                                "SAVINGS" -> MaterialTheme.colorScheme.primaryContainer
                                                "INVESTMENT" -> MaterialTheme.colorScheme.secondaryContainer
                                                else -> MaterialTheme.colorScheme.surfaceVariant
                                            },
                                            CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = when (goal.type) {
                                            "SAVINGS" -> Icons.Default.Savings
                                            "INVESTMENT" -> Icons.AutoMirrored.Filled.ShowChart
                                            else -> Icons.Default.MilitaryTech
                                        },
                                        contentDescription = null,
                                        tint = when (goal.type) {
                                            "SAVINGS" -> MaterialTheme.colorScheme.onPrimaryContainer
                                            "INVESTMENT" -> MaterialTheme.colorScheme.onSecondaryContainer
                                            else -> GracedGold
                                        },
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = goal.title,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "${goal.type} • ${goal.period} PLAN",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            // Status badge
                            Surface(
                                color = when {
                                    goal.isAchieved || pct >= 100 -> financeColors.positiveContainer
                                    daysRemaining < 0 -> financeColors.expenseContainer
                                    else -> MaterialTheme.colorScheme.secondaryContainer
                                },
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = when {
                                        goal.isAchieved || pct >= 100 -> "ACHIEVED 🏆"
                                        daysRemaining < 0 -> "OVERDUE ⚠️"
                                        else -> "ACTIVE"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = when {
                                        goal.isAchieved || pct >= 100 -> financeColors.positive
                                        daysRemaining < 0 -> financeColors.expense
                                        else -> MaterialTheme.colorScheme.onSecondaryContainer
                                    },
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(modifier = Modifier.height(14.dp))

                        // Details grid: Date Established & Target Deadline
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "DATE ESTABLISHED",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = dateFormat.format(Date(goal.createdAtMillis)),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (daysSinceEstablished == 0L) "Established today" else "$daysSinceEstablished days active",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = financeColors.positive,
                                    fontWeight = FontWeight.Medium
                                )
                            }

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { showChangeDeadlineDialog = true }
                                    .padding(4.dp)
                                    .testTag("change_goal_deadline_target_button"),
                                horizontalAlignment = Alignment.End
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Default.EditCalendar,
                                        contentDescription = "Change Deadline",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = "TARGET DEADLINE",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = DateCountdownUtil.formatDeadline(goal.targetDateMillis),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = DateCountdownUtil.formatCountdownLabel(goal.targetDateMillis),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if ((DateCountdownUtil.calculateDaysRemaining(goal.targetDateMillis) ?: 0) >= 0) MaterialTheme.colorScheme.onSurfaceVariant else financeColors.expense,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // Linked Account Section
                        if (linkedAccount != null) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                border = BorderStroke(1.dp, financeColors.cardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .background(ForestGreenPrimary, CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Link,
                                                contentDescription = null,
                                                tint = PureWhite,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = linkedAccount.name,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Surface(
                                                    color = financeColors.positiveContainer,
                                                    shape = RoundedCornerShape(4.dp)
                                                ) {
                                                    Text(
                                                        text = "LINKED",
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        color = financeColors.positive,
                                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                    )
                                                }
                                            }
                                            Text(
                                                text = "Current balance: ${CurrencyService.formatDisplayAmount(linkedAccount.currentBalance, linkedAccount.currency)}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    TextButton(
                                        onClick = { showEditGoalDialog = true },
                                        contentPadding = PaddingValues(horizontal = 8.dp)
                                    ) {
                                        Text("Change", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        } else {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.3f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                        Icon(
                                            Icons.Default.AccountBalance,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.size(24.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column {
                                            Text(
                                                text = "Link Account for Auto-Trends",
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer
                                            )
                                            Text(
                                                text = "Connect a savings account to auto-record deposit trends",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    OutlinedButton(
                                        onClick = { showEditGoalDialog = true },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.height(32.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.secondary)
                                    ) {
                                        Text("Link Now", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }

                        if (goal.notes.isNotBlank()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "Strategy Notes: ${goal.notes}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // ================= 2. PROGRESS TOWARDS GOAL CARD =================
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("goal_progress_card"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, financeColors.cardBorder)
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Progress Towards Milestone",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )

                            Surface(
                                color = if (pct >= 100) financeColors.positiveContainer else MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = "$pct%",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = financeColors.positive,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Large Progress bar with milestone stops
                        LinearProgressIndicator(
                            progress = { animatedGoalProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(12.dp)
                                .clip(RoundedCornerShape(6.dp)),
                            color = if (pct >= 100) IncomeGreen else MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.outlineVariant
                        )

                        // Milestone stop labels
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("0%", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("25%", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("50%", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("75%", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("100% 🎯", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // Progress Figures Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = "CURRENT ACCUMULATED",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "$currencySymbol${String.format(Locale.US, "%,.2f", goal.currentAmount)}",
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = financeColors.positive
                                )
                            }

                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "TARGET AMOUNT",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "$currencySymbol${String.format(Locale.US, "%,.2f", goal.targetAmount)}",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Remaining & Projected Monthly Savings Pace
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(10.dp),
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
                                    Text(
                                        text = if (pct >= 100) "Goal fully achieved! 🏆" else "Remaining to save: $currencySymbol${String.format(Locale.US, "%,.2f", remaining)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (pct >= 100) financeColors.positive else MaterialTheme.colorScheme.onSurface
                                    )
                                    if (pct < 100 && daysRemaining > 0) {
                                        val monthsRemaining = (daysRemaining / 30.0).coerceAtLeast(1.0)
                                        val monthlyTarget = remaining / monthsRemaining
                                        Text(
                                            text = "Suggested pace: ~$currencySymbol${String.format(Locale.US, "%,.0f", monthlyTarget)}/month to hit target",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                if (pct >= 100) {
                                    Icon(
                                        Icons.Default.Verified,
                                        contentDescription = null,
                                        tint = financeColors.positive,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Quick Action Buttons: Add Funds / Withdraw
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = { showContributeDialog = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .testTag("goal_tracker_add_funds_button"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ForestGreenPrimary,
                                    contentColor = PureWhite
                                ),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Add Funds", fontWeight = FontWeight.Bold)
                            }

                            OutlinedButton(
                                onClick = { showWithdrawDialog = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .testTag("goal_tracker_withdraw_button"),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.Remove, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Withdraw", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            // ================= 3. SUB-TASKS & ACTIONABLE STEPS =================
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("goal_subtasks_card"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, financeColors.cardBorder)
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "Sub-Tasks & Milestones",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (subtasks.isNotEmpty()) {
                                        val completedCount = subtasks.count { it.isCompleted }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Surface(
                                            color = if (completedCount == subtasks.size) financeColors.positiveContainer else MaterialTheme.colorScheme.surfaceVariant,
                                            shape = RoundedCornerShape(6.dp)
                                        ) {
                                            Text(
                                                text = "$completedCount/${subtasks.size} DONE",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (completedCount == subtasks.size) financeColors.positive else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "Break down this goal into actionable mini-tasks",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            FilledTonalButton(
                                onClick = { showAddSubTaskDialog = true },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .height(34.dp)
                                    .testTag("add_subtask_button")
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Add Task", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        if (subtasks.isEmpty()) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, financeColors.cardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        Icons.Default.Checklist,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(32.dp)
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = "No sub-tasks added yet",
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "Add steps like 'Open account', 'First 50k deposit', or 'Monthly review'",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                subtasks.forEach { subtask ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (subtask.isCompleted) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f) else MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, financeColors.cardBorder),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { viewModel.toggleSubTask(subtask) }
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Checkbox(
                                                    checked = subtask.isCompleted,
                                                    onCheckedChange = { viewModel.toggleSubTask(subtask) },
                                                    colors = CheckboxDefaults.colors(
                                                        checkedColor = MaterialTheme.colorScheme.primary,
                                                        uncheckedColor = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Column {
                                                    Text(
                                                        text = subtask.title,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = if (subtask.isCompleted) FontWeight.Normal else FontWeight.SemiBold,
                                                        color = if (subtask.isCompleted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                                        textDecoration = if (subtask.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                                                    )
                                                    if (subtask.targetAmount > 0) {
                                                        Text(
                                                            text = "Milestone: $currencySymbol${String.format(Locale.US, "%,.2f", subtask.targetAmount)}",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = financeColors.positive,
                                                            fontWeight = FontWeight.Medium
                                                        )
                                                    }
                                                }
                                            }

                                            IconButton(
                                                onClick = { subtaskToDelete = subtask },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.DeleteOutline,
                                                    contentDescription = "Delete Sub-task",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // ================= 4. TREND & ACTIVITY LOG CARD =================
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("goal_trend_card"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, financeColors.cardBorder)
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Goal Trend & History",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Tracks deposits, withdrawals & account movements",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = "${trends.size} EVENTS",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Visual Trend progression chart
                        if (trends.isNotEmpty()) {
                            GoalTrendChart(
                                trends = trends,
                                targetAmount = goal.targetAmount,
                                currencySymbol = currencySymbol,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(130.dp)
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                        }

                        // Event history list
                        if (trends.isEmpty()) {
                            Text(
                                text = "No trend events recorded yet. Any deposit or withdrawal in the linked account will automatically be logged here.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                trends.reversed().forEach { trend ->
                                    val isPositive = trend.amountChange >= 0
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        border = BorderStroke(1.dp, financeColors.cardBorder),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(32.dp)
                                                        .background(
                                                            if (isPositive) financeColors.positiveContainer else financeColors.expenseContainer,
                                                            CircleShape
                                                        ),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        imageVector = if (isPositive) Icons.AutoMirrored.Filled.TrendingUp else Icons.AutoMirrored.Filled.TrendingDown,
                                                        contentDescription = null,
                                                        tint = if (isPositive) financeColors.positive else financeColors.expense,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                                Spacer(modifier = Modifier.width(10.dp))
                                                Column {
                                                    Text(
                                                        text = trend.note,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = timeFormat.format(Date(trend.timestampMillis)),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }

                                            Column(horizontalAlignment = Alignment.End) {
                                                Text(
                                                    text = "${if (isPositive) "+" else ""}$currencySymbol${String.format(Locale.US, "%,.2f", trend.amountChange)}",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isPositive) financeColors.positive else financeColors.expense
                                                )
                                                Text(
                                                    text = "Bal: $currencySymbol${String.format(Locale.US, "%,.0f", trend.resultingAmount)}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontSize = 10.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    // ================= DELETE GOAL CONFIRMATION =================
    if (showDeleteGoalConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteGoalConfirm = false },
            title = { Text("Delete Goal?", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface) },
            text = {
                Text(
                    "Are you sure you want to delete '${goal.title}' and all of its sub-tasks and trend history?",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteGoal(goal)
                        showDeleteGoalConfirm = false
                        onBack()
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
                TextButton(onClick = { showDeleteGoalConfirm = false }) {
                    Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    // ================= DELETE SUB-TASK CONFIRMATION =================
    if (subtaskToDelete != null) {
        val targetSub = subtaskToDelete!!
        AlertDialog(
            onDismissRequest = { subtaskToDelete = null },
            title = { Text("Delete Sub-Task?", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface) },
            text = {
                Text(
                    "Remove '${targetSub.title}' from this goal's sub-tasks?",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteSubTask(targetSub)
                        subtaskToDelete = null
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
                TextButton(onClick = { subtaskToDelete = null }) {
                    Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    // ================= DIALOG: ADD SUB-TASK =================
    if (showAddSubTaskDialog) {
        var subTaskTitle by remember { mutableStateOf("") }
        var milestoneAmountText by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showAddSubTaskDialog = false },
            title = {
                Text("Add Sub-Task to Milestone", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Define a concrete task or target to accomplish this goal.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = subTaskTitle,
                        onValueChange = { subTaskTitle = it },
                        label = { Text("Task Description") },
                        placeholder = { Text("e.g. Save first 50,000 TZS") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("subtask_title_input")
                    )
                    OutlinedTextField(
                        value = milestoneAmountText,
                        onValueChange = { milestoneAmountText = it },
                        label = { Text("Milestone Amount ($currencySymbol - Optional)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (subTaskTitle.isNotBlank()) {
                            val amount = milestoneAmountText.toDoubleOrNull() ?: 0.0
                            viewModel.addSubTask(goalId, subTaskTitle, amount)
                            showAddSubTaskDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreenPrimary,
                        contentColor = PureWhite
                    ),
                    modifier = Modifier.testTag("save_subtask_button")
                ) {
                    Text("Add Task", color = PureWhite, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddSubTaskDialog = false }) {
                    Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    // ================= DIALOG: ADD / CONTRIBUTE FUNDS =================
    if (showContributeDialog) {
        var contributeAmountText by remember { mutableStateOf("") }
        var contributeNote by remember { mutableStateOf("") }
        var syncAccount by remember { mutableStateOf(linkedAccount != null) }

        AlertDialog(
            onDismissRequest = { showContributeDialog = false },
            title = {
                Text("Add Funds to Goal", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Record a contribution towards '${goal.title}'.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = contributeAmountText,
                        onValueChange = { contributeAmountText = it },
                        label = { Text("Amount ($currencySymbol)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("contribute_amount_input")
                    )
                    OutlinedTextField(
                        value = contributeNote,
                        onValueChange = { contributeNote = it },
                        label = { Text("Note / Description") },
                        placeholder = { Text("e.g. Monthly salary savings deposit") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (linkedAccount != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { syncAccount = !syncAccount }
                                .padding(vertical = 4.dp)
                        ) {
                            Checkbox(
                                checked = syncAccount,
                                onCheckedChange = { syncAccount = it },
                                colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.primary)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                "Also credit to linked account (${linkedAccount.name})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val amount = contributeAmountText.toDoubleOrNull() ?: 0.0
                        if (amount > 0) {
                            val wasUnderTarget = goal.targetAmount > 0 && goal.currentAmount < goal.targetAmount
                            val willReachTarget = (goal.currentAmount + amount) >= goal.targetAmount
                            viewModel.contributeToGoal(
                                goal = goal,
                                amount = amount,
                                note = contributeNote.ifBlank { "Contribution added" },
                                syncWithAccount = syncAccount
                            )
                            if (wasUnderTarget && willReachTarget) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                celebrationMessage = "🏆 100% Milestone Achieved: ${goal.title}!"
                                showCelebration = true
                            }
                            showContributeDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreenPrimary,
                        contentColor = PureWhite
                    ),
                    modifier = Modifier.testTag("confirm_contribute_button")
                ) {
                    Text("Add Funds", color = PureWhite, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showContributeDialog = false }) {
                    Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    // ================= DIALOG: RECORD WITHDRAWAL =================
    if (showWithdrawDialog) {
        var withdrawAmountText by remember { mutableStateOf("") }
        var withdrawNote by remember { mutableStateOf("") }
        var syncAccountWithdraw by remember { mutableStateOf(linkedAccount != null) }

        AlertDialog(
            onDismissRequest = { showWithdrawDialog = false },
            title = {
                Text("Record Goal Withdrawal", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Deduct funds if you used part of this savings goal.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = withdrawAmountText,
                        onValueChange = { withdrawAmountText = it },
                        label = { Text("Amount ($currencySymbol)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("withdraw_amount_input")
                    )
                    OutlinedTextField(
                        value = withdrawNote,
                        onValueChange = { withdrawNote = it },
                        label = { Text("Reason / Note") },
                        placeholder = { Text("e.g. Emergency home repair") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (linkedAccount != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { syncAccountWithdraw = !syncAccountWithdraw }
                                .padding(vertical = 4.dp)
                        ) {
                            Checkbox(
                                checked = syncAccountWithdraw,
                                onCheckedChange = { syncAccountWithdraw = it },
                                colors = CheckboxDefaults.colors(checkedColor = financeColors.expense)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                "Also debit from linked account (${linkedAccount.name})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val amount = withdrawAmountText.toDoubleOrNull() ?: 0.0
                        if (amount > 0) {
                            viewModel.withdrawFromGoal(
                                goal = goal,
                                amount = amount,
                                note = withdrawNote.ifBlank { "Withdrawal" },
                                syncWithAccount = syncAccountWithdraw
                            )
                            showWithdrawDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ExpenseRed,
                        contentColor = PureWhite
                    ),
                    modifier = Modifier.testTag("confirm_withdraw_button")
                ) {
                    Text("Confirm Withdrawal", color = PureWhite, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showWithdrawDialog = false }) {
                    Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    // ================= DIALOG: EDIT GOAL & LINK ACCOUNT =================
    if (showEditGoalDialog) {
        var title by remember { mutableStateOf(goal.title) }
        var targetAmountStr by remember { mutableStateOf(goal.targetAmount.toString()) }
        var currentAmountStr by remember { mutableStateOf(goal.currentAmount.toString()) }
        var targetDeadlineMillis by remember { mutableLongStateOf(goal.targetDateMillis) }
        var type by remember { mutableStateOf(goal.type) }
        var period by remember { mutableStateOf(goal.period) }
        var notes by remember { mutableStateOf(goal.notes) }
        var selectedAccountId by remember { mutableStateOf(goal.linkedAccountId) }
        var showDatePickerInEdit by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showEditGoalDialog = false },
            title = {
                Text("Edit Milestone & Account Link", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            },
            text = {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        OutlinedTextField(
                            value = title,
                            onValueChange = { title = it },
                            label = { Text("Goal Title") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    item {
                        OutlinedTextField(
                            value = targetAmountStr,
                            onValueChange = { targetAmountStr = it },
                            label = { Text("Target Amount ($currencySymbol)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    item {
                        OutlinedTextField(
                            value = currentAmountStr,
                            onValueChange = { currentAmountStr = it },
                            label = { Text("Current Accumulated Amount ($currencySymbol)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    item {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showDatePickerInEdit = true }
                                .padding(vertical = 2.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text("Target Deadline (Tap to change)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        DateCountdownUtil.formatDeadline(targetDeadlineMillis),
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontSize = 13.sp
                                    )
                                    Text(
                                        DateCountdownUtil.formatCountdownLabel(targetDeadlineMillis),
                                        fontSize = 10.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(Icons.Default.EditCalendar, contentDescription = "Change Deadline", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }

                    item {
                        Text("Category / Type:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                        ) {
                            listOf("SAVINGS", "INVESTMENT", "LIFE_GOAL").forEach { t ->
                                FilterChip(
                                    selected = type == t,
                                    onClick = { type = t },
                                    label = { Text(t.replace("_", " "), fontSize = 11.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = ForestGreenPrimary,
                                        selectedLabelColor = PureWhite
                                    )
                                )
                            }
                        }
                    }

                    // Account Linking selection
                    item {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "Link to Account (e.g. Savings Vault):",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "Whenever money is deposited or withdrawn in this account, the trend is recorded.",
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    item {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (selectedAccountId == null) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedAccountId = null }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = selectedAccountId == null,
                                    onClick = { selectedAccountId = null },
                                    colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.primary)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("No linked account (Manual tracking)", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }

                    items(accounts, key = { it.id }) { acc ->
                        val isSelected = selectedAccountId == acc.id
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedAccountId = acc.id }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    RadioButton(
                                        selected = isSelected,
                                        onClick = { selectedAccountId = acc.id },
                                        colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.primary)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Column {
                                        Text(acc.name, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                                        Text("${acc.group} • ${acc.type}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }

                                Text(
                                    CurrencyService.formatDisplayAmount(acc.currentBalance, acc.currency),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = financeColors.positive
                                )
                            }
                        }
                    }

                    item {
                        OutlinedTextField(
                            value = notes,
                            onValueChange = { notes = it },
                            label = { Text("Strategy Notes (Optional)") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val target = targetAmountStr.toDoubleOrNull() ?: goal.targetAmount
                        val current = currentAmountStr.toDoubleOrNull() ?: goal.currentAmount
                        val updated = goal.copy(
                            title = title.ifBlank { goal.title },
                            targetAmount = target,
                            currentAmount = current,
                            targetDateMillis = targetDeadlineMillis,
                            type = type,
                            period = period,
                            notes = notes,
                            linkedAccountId = selectedAccountId,
                            isAchieved = current >= target
                        )
                        viewModel.updateGoal(updated)
                        if (selectedAccountId != goal.linkedAccountId) {
                            viewModel.linkGoalToAccount(updated, selectedAccountId)
                        }
                        showEditGoalDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreenPrimary,
                        contentColor = PureWhite
                    ),
                    modifier = Modifier.testTag("save_edited_goal_button")
                ) {
                    Text("Save Changes", color = PureWhite, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditGoalDialog = false }) {
                    Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )

        if (showDatePickerInEdit) {
            ChangeGoalDeadlineDialog(
                goal = goal.copy(targetDateMillis = targetDeadlineMillis),
                onDismiss = { showDatePickerInEdit = false },
                onConfirmNewDeadline = { newDeadline ->
                    targetDeadlineMillis = newDeadline
                }
            )
        }
    }

    if (showChangeDeadlineDialog) {
        ChangeGoalDeadlineDialog(
            goal = goal,
            onDismiss = { showChangeDeadlineDialog = false },
            onConfirmNewDeadline = { newDeadline ->
                viewModel.updateGoalDeadline(goal.id, newDeadline)
            }
        )
    }

    CelebrationOverlay(
        visible = showCelebration,
        message = celebrationMessage,
        onFinished = { showCelebration = false }
    )
    }
}

/**
 * Visual Canvas Trend Chart showing savings balance accumulation over time
 */
@Composable
private fun GoalTrendChart(
    trends: List<GoalTrendEntity>,
    targetAmount: Double,
    currencySymbol: String,
    modifier: Modifier = Modifier
) {
    if (trends.isEmpty()) return

    val values = trends.map { it.resultingAmount.toFloat() }
    val maxVal = (values.maxOrNull() ?: 1f).coerceAtLeast(targetAmount.toFloat()).coerceAtLeast(1f)
    val minVal = 0f
    val chartLineColor = MaterialTheme.colorScheme.primary

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("ACCUMULATION TREND", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Target: $currencySymbol${String.format(Locale.US, "%,.0f", targetAmount)}", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = chartLineColor)
            }

            Spacer(modifier = Modifier.height(4.dp))

            Canvas(modifier = Modifier.fillMaxSize()) {
                val width = size.width
                val height = size.height
                val paddingBottom = 16f
                val chartHeight = height - paddingBottom

                if (values.size < 2) {
                    // Draw single point or flat line
                    val y = chartHeight - ((values.firstOrNull() ?: 0f) / maxVal) * chartHeight
                    drawLine(
                        color = chartLineColor,
                        start = Offset(0f, y),
                        end = Offset(width, y),
                        strokeWidth = 4f,
                        cap = StrokeCap.Round
                    )
                    drawCircle(
                        color = chartLineColor,
                        radius = 6f,
                        center = Offset(width / 2f, y)
                    )
                    return@Canvas
                }

                val stepX = width / (values.size - 1)
                val points = values.mapIndexed { index, value ->
                    val x = index * stepX
                    val y = chartHeight - ((value - minVal) / (maxVal - minVal)) * chartHeight
                    Offset(x, y.coerceIn(0f, chartHeight))
                }

                // Fill gradient area below the line
                val fillPath = Path().apply {
                    moveTo(points.first().x, chartHeight)
                    points.forEach { lineTo(it.x, it.y) }
                    lineTo(points.last().x, chartHeight)
                    close()
                }

                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            chartLineColor.copy(alpha = 0.25f),
                            chartLineColor.copy(alpha = 0.02f)
                        )
                    )
                )

                // Line path
                val strokePath = Path().apply {
                    moveTo(points.first().x, points.first().y)
                    for (i in 1 until points.size) {
                        lineTo(points[i].x, points[i].y)
                    }
                }

                drawPath(
                    path = strokePath,
                    color = chartLineColor,
                    style = Stroke(width = 3.5f, cap = StrokeCap.Round)
                )

                // Data points
                points.forEach { pt ->
                    drawCircle(
                        color = PureWhite,
                        radius = 5f,
                        center = pt
                    )
                    drawCircle(
                        color = chartLineColor,
                        radius = 3.5f,
                        center = pt
                    )
                }
            }
        }
    }
}
