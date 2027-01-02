package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.GoalSubTaskEntity
import com.example.data.local.GoalTrendEntity
import com.example.domain.CurrencyService
import com.example.domain.DateCountdownUtil
import com.example.domain.LanguageService
import com.example.ui.FinanceViewModel
import com.example.ui.components.CelebrationOverlay
import com.example.ui.components.ChangeGoalDeadlineDialog
import com.example.ui.theme.*
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs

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
    val currentLanguage by viewModel.currentLanguage.collectAsState()
    val currencySymbol = CurrencyService.getSymbol(baseCurrency)
    val context = LocalContext.current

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
                Text(stringResource(R.string.tracker_not_found), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = onBack,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreenPrimary,
                        contentColor = PureWhite
                    )
                ) {
                    Text(stringResource(R.string.tracker_return_goals))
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

    val now = System.currentTimeMillis()
    val daysSinceEstablished = TimeUnit.MILLISECONDS.toDays(now - goal.createdAtMillis).coerceAtLeast(0)
    val daysRemaining = TimeUnit.MILLISECONDS.toDays(goal.targetDateMillis - now)
    val targetDaysLeft = DateCountdownUtil.calculateDaysRemaining(goal.targetDateMillis)
    val targetCountdownText = when {
        targetDaysLeft == null -> stringResource(R.string.next_exp_not_set)
        targetDaysLeft > 1 -> stringResource(R.string.next_exp_days_remaining_full, targetDaysLeft)
        targetDaysLeft == 1 -> stringResource(R.string.next_exp_tomorrow_full)
        targetDaysLeft == 0 -> stringResource(R.string.goal_card_due_today)
        else -> stringResource(R.string.next_exp_overdue_days, abs(targetDaysLeft))
    }
    val localizedGoalType = when (goal.type.uppercase(Locale.US)) {
        "SAVINGS" -> stringResource(R.string.entry_group_savings)
        "INVESTMENT" -> stringResource(R.string.entry_group_investments)
        "LIFE_GOAL" -> stringResource(R.string.nav_milestones)
        else -> goal.type.replace('_', ' ')
    }
    val localizedGoalPeriod = when (goal.period.uppercase(Locale.US)) {
        "MONTHLY" -> stringResource(R.string.label_monthly)
        "YEARLY" -> stringResource(R.string.label_year)
        else -> goal.period.replace('_', ' ')
    }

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
                            text = stringResource(R.string.tracker_title),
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
                            contentDescription = stringResource(R.string.tracker_back_cd),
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
                                contentDescription = stringResource(R.string.tracker_sync_cd),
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
                            contentDescription = stringResource(R.string.tracker_edit_cd),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Box {
                        IconButton(onClick = { showMenu = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.goal_card_more_cd), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        DropdownMenu(
                            expanded = showMenu,
                            onDismissRequest = { showMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        stringResource(
                                            if (goal.isAchieved) R.string.goal_card_mark_in_progress
                                            else R.string.goal_card_mark_achieved
                                        )
                                    )
                                },
                                leadingIcon = { Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                onClick = {
                                    showMenu = false
                                    viewModel.updateGoal(goal.copy(isAchieved = !goal.isAchieved))
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.goal_card_change_deadline)) },
                                leadingIcon = { Icon(Icons.Default.EditCalendar, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                onClick = {
                                    showMenu = false
                                    showChangeDeadlineDialog = true
                                }
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.goal_card_delete), color = financeColors.expense) },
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
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${localizedGoalType.uppercase()} • ${localizedGoalPeriod.uppercase()}",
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
                                        goal.isAchieved || pct >= 100 -> stringResource(R.string.tracker_achieved_badge)
                                        daysRemaining < 0 -> stringResource(R.string.tracker_overdue_badge)
                                        else -> stringResource(R.string.lang_active_badge)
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
                                    text = stringResource(R.string.tracker_date_established),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = LanguageService.formatLocalizedDate(goal.createdAtMillis, "MMMM d, yyyy", currentLanguage),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (daysSinceEstablished == 0L) stringResource(R.string.tracker_established_today) else stringResource(R.string.tracker_days_active, daysSinceEstablished.toInt()),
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
                                        contentDescription = stringResource(R.string.goal_card_change_deadline),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = stringResource(R.string.tracker_target_deadline),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = LanguageService.formatLocalizedDate(goal.targetDateMillis, "MMM dd, yyyy", currentLanguage),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = targetCountdownText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if ((targetDaysLeft ?: 0) >= 0) MaterialTheme.colorScheme.onSurfaceVariant else financeColors.expense,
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
                                                        text = stringResource(R.string.tracker_linked_badge),
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        color = financeColors.positive,
                                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                    )
                                                }
                                            }
                                            Text(
                                                text = stringResource(
                                                    R.string.tracker_current_bal_val,
                                                    CurrencyService.formatDisplayAmount(linkedAccount.currentBalance, linkedAccount.currency)
                                                ),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    TextButton(
                                        onClick = { showEditGoalDialog = true },
                                        contentPadding = PaddingValues(horizontal = 8.dp)
                                    ) {
                                        Text(stringResource(R.string.tracker_change), fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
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
                                                text = stringResource(R.string.tracker_link_auto_title),
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer
                                            )
                                            Text(
                                                text = stringResource(R.string.tracker_link_auto_sub),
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
                                        Text(stringResource(R.string.tracker_link_now), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }

                        if (goal.notes.isNotBlank()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = stringResource(R.string.tracker_strategy_notes_val, goal.notes),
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
                                text = stringResource(R.string.tracker_progress_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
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
                                    text = stringResource(R.string.tracker_current_acc_upper),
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
                                    text = stringResource(R.string.tracker_target_amt_upper),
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
                                        text = if (pct >= 100) {
                                            stringResource(R.string.tracker_fully_achieved)
                                        } else {
                                            stringResource(
                                                R.string.tracker_remaining_save,
                                                "$currencySymbol${String.format(Locale.US, "%,.2f", remaining)}"
                                            )
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (pct >= 100) financeColors.positive else MaterialTheme.colorScheme.onSurface
                                    )
                                    if (pct < 100 && daysRemaining > 0) {
                                        val monthsRemaining = (daysRemaining / 30.0).coerceAtLeast(1.0)
                                        val monthlyTarget = remaining / monthsRemaining
                                        Text(
                                            text = stringResource(
                                                R.string.tracker_suggested_pace,
                                                "$currencySymbol${String.format(Locale.US, "%,.0f", monthlyTarget)}"
                                            ),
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
                                Text(stringResource(R.string.goal_card_add_funds), fontWeight = FontWeight.Bold)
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
                                Text(stringResource(R.string.tracker_withdraw), fontWeight = FontWeight.SemiBold)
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
                                        text = stringResource(R.string.tracker_subtasks_title),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (subtasks.isNotEmpty()) {
                                        val completedCount = subtasks.count { it.isCompleted }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Surface(
                                            color = if (completedCount == subtasks.size) financeColors.positiveContainer else MaterialTheme.colorScheme.surfaceVariant,
                                            shape = RoundedCornerShape(6.dp)
                                        ) {
                                            Text(
                                                text = stringResource(R.string.tracker_subtasks_done, completedCount, subtasks.size),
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
                                    text = stringResource(R.string.tracker_subtasks_sub),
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
                                Text(stringResource(R.string.tracker_add_task), fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
                                        text = stringResource(R.string.tracker_no_subtasks),
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = stringResource(R.string.tracker_no_subtasks_sub),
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
                                                            text = stringResource(
                                                                R.string.tracker_milestone_val,
                                                                "$currencySymbol${String.format(Locale.US, "%,.2f", subtask.targetAmount)}"
                                                            ),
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
                                                    contentDescription = stringResource(R.string.tracker_delete_subtask_cd),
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

            // ================= 4. TREND & ACTIVITY LOG CARD (HEADER + CHART) =================
            item(key = "goal_trend_header") {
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
                                    text = stringResource(R.string.tracker_trend_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.tracker_trend_sub),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.tracker_events_count, trends.size),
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
                        } else {
                            Text(
                                text = stringResource(R.string.tracker_no_trends),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Lazy-rendered trend history items (avoids composing unbounded forEach inside a single item)
            if (trends.isNotEmpty()) {
                items(trends.asReversed(), key = { it.id }) { trend ->
                    val isPositive = trend.amountChange >= 0
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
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
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = LanguageService.formatLocalizedDate(trend.timestampMillis, "MMM d, yyyy • h:mm a", currentLanguage),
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
                                    text = stringResource(
                                        R.string.tracker_bal_short,
                                        "$currencySymbol${String.format(Locale.US, "%,.0f", trend.resultingAmount)}"
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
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
            title = { Text(stringResource(R.string.tracker_delete_goal_title), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface) },
            text = {
                Text(
                    stringResource(R.string.tracker_delete_goal_body, goal.title),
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
                    Text(stringResource(R.string.action_delete), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteGoalConfirm = false }) {
                    Text(stringResource(R.string.action_cancel), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    // ================= DELETE SUB-TASK CONFIRMATION =================
    subtaskToDelete?.let { targetSub ->
        AlertDialog(
            onDismissRequest = { subtaskToDelete = null },
            title = { Text(stringResource(R.string.tracker_delete_subtask_title), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface) },
            text = {
                Text(
                    stringResource(R.string.planner_delete_confirm_body, targetSub.title),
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
                    Text(stringResource(R.string.action_delete), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { subtaskToDelete = null }) {
                    Text(stringResource(R.string.action_cancel), color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                Text(stringResource(R.string.tracker_add_subtask_title), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        stringResource(R.string.tracker_add_subtask_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = subTaskTitle,
                        onValueChange = { subTaskTitle = it },
                        label = { Text(stringResource(R.string.tracker_task_desc_label)) },
                        placeholder = { Text(stringResource(R.string.tracker_task_desc_hint)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("subtask_title_input")
                    )
                    OutlinedTextField(
                        value = milestoneAmountText,
                        onValueChange = { milestoneAmountText = it },
                        label = { Text(stringResource(R.string.tracker_milestone_amt_opt, currencySymbol)) },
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
                    Text(stringResource(R.string.tracker_add_task), color = PureWhite, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddSubTaskDialog = false }) {
                    Text(stringResource(R.string.action_cancel), color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                Text(stringResource(R.string.tracker_add_funds_title), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        stringResource(R.string.tracker_add_funds_desc, goal.title),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = contributeAmountText,
                        onValueChange = { contributeAmountText = it },
                        label = { Text(stringResource(R.string.records_amount_currency, currencySymbol)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("contribute_amount_input")
                    )
                    OutlinedTextField(
                        value = contributeNote,
                        onValueChange = { contributeNote = it },
                        label = { Text(stringResource(R.string.tracker_note_desc_label)) },
                        placeholder = { Text(stringResource(R.string.tracker_deposit_hint)) },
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
                                stringResource(R.string.tracker_also_credit, linkedAccount.name),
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
                                note = contributeNote.ifBlank {
                                    LanguageService.getLocalizedString(context, R.string.tracker_contribution_added)
                                },
                                syncWithAccount = syncAccount
                            )
                            if (wasUnderTarget && willReachTarget) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                celebrationMessage = LanguageService.getLocalizedString(
                                    context,
                                    R.string.tracker_achieved_toast,
                                    goal.title
                                )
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
                    Text(stringResource(R.string.goal_card_add_funds), color = PureWhite, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showContributeDialog = false }) {
                    Text(stringResource(R.string.action_cancel), color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                Text(stringResource(R.string.tracker_withdraw_title), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        stringResource(R.string.tracker_withdraw_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = withdrawAmountText,
                        onValueChange = { withdrawAmountText = it },
                        label = { Text(stringResource(R.string.records_amount_currency, currencySymbol)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("withdraw_amount_input")
                    )
                    OutlinedTextField(
                        value = withdrawNote,
                        onValueChange = { withdrawNote = it },
                        label = { Text(stringResource(R.string.tracker_reason_label)) },
                        placeholder = { Text(stringResource(R.string.tracker_reason_hint)) },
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
                                "${stringResource(R.string.tracker_withdraw)}: ${linkedAccount.name}",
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
                                note = withdrawNote.ifBlank {
                                    LanguageService.getLocalizedString(context, R.string.tracker_withdraw)
                                },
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
                    Text(stringResource(R.string.tracker_confirm_withdraw), color = PureWhite, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showWithdrawDialog = false }) {
                    Text(stringResource(R.string.action_cancel), color = MaterialTheme.colorScheme.onSurfaceVariant)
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

        val editDaysLeft = DateCountdownUtil.calculateDaysRemaining(targetDeadlineMillis)
        val editCountdownText = when {
            editDaysLeft == null -> stringResource(R.string.next_exp_not_set)
            editDaysLeft > 1 -> stringResource(R.string.next_exp_days_remaining_full, editDaysLeft)
            editDaysLeft == 1 -> stringResource(R.string.next_exp_tomorrow_full)
            editDaysLeft == 0 -> stringResource(R.string.goal_card_due_today)
            else -> stringResource(R.string.next_exp_overdue_days, abs(editDaysLeft))
        }

        AlertDialog(
            onDismissRequest = { showEditGoalDialog = false },
            title = {
                Text(stringResource(R.string.tracker_edit_dialog_title), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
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
                            label = { Text(stringResource(R.string.tracker_goal_title_label)) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    item {
                        OutlinedTextField(
                            value = targetAmountStr,
                            onValueChange = { targetAmountStr = it },
                            label = { Text("${stringResource(R.string.goals_target_amount)} ($currencySymbol)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    item {
                        OutlinedTextField(
                            value = currentAmountStr,
                            onValueChange = { currentAmountStr = it },
                            label = { Text("${stringResource(R.string.goals_current_accumulated)} ($currencySymbol)") },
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
                                    Text(stringResource(R.string.tracker_deadline_tap), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        LanguageService.formatLocalizedDate(targetDeadlineMillis, "MMM dd, yyyy", currentLanguage),
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontSize = 13.sp
                                    )
                                    Text(
                                        editCountdownText,
                                        fontSize = 10.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(Icons.Default.EditCalendar, contentDescription = stringResource(R.string.goal_card_change_deadline), tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }

                    item {
                        Text(stringResource(R.string.tracker_cat_type_label), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                        ) {
                            listOf("SAVINGS", "INVESTMENT", "LIFE_GOAL").forEach { t ->
                                val chipLabel = when (t) {
                                    "SAVINGS" -> stringResource(R.string.entry_group_savings)
                                    "INVESTMENT" -> stringResource(R.string.entry_group_investments)
                                    "LIFE_GOAL" -> stringResource(R.string.nav_milestones)
                                    else -> t.replace("_", " ")
                                }
                                FilterChip(
                                    selected = type == t,
                                    onClick = { type = t },
                                    label = { Text(chipLabel, fontSize = 11.sp) },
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
                            stringResource(R.string.tracker_link_vault_label),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            stringResource(R.string.tracker_link_vault_hint),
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
                                Text(stringResource(R.string.tracker_no_linked_manual), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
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
                            label = { Text(stringResource(R.string.tracker_strategy_opt)) },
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
                    Text(stringResource(R.string.action_save_changes), color = PureWhite, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditGoalDialog = false }) {
                    Text(stringResource(R.string.action_cancel), color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                Text(stringResource(R.string.tracker_acc_trend_header), fontSize = 9.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    stringResource(R.string.tracker_target_val, "$currencySymbol${String.format(Locale.US, "%,.0f", targetAmount)}"),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = chartLineColor
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Canvas(modifier = Modifier.fillMaxSize()) {
                val width = size.width
                val height = size.height
                val paddingBottom = 16f
                val chartHeight = height - paddingBottom

                if (values.size < 2) {
                    // Draw single point or flat line (clamped safely within chart bounds)
                    val y = (chartHeight - ((values.firstOrNull() ?: 0f) / maxVal) * chartHeight).coerceIn(0f, chartHeight)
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
