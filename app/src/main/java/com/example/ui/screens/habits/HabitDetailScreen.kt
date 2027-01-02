package com.example.ui.screens.habits

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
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
import com.example.data.local.HabitEntity
import com.example.domain.LanguageService
import com.example.ui.FinanceViewModel
import com.example.ui.theme.LocalAnimationsEnabled
import com.example.ui.theme.PureWhite
import com.example.ui.theme.contrastingInk
import com.example.ui.theme.ensureDarkSurfaceReadable
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Habit Detail & Lifestyle Screen.
 * Provides rich habit information, description, visual trend calendar,
 * and immediate interactive ticking of any day with color change animations.
 * Visuals match reference mockup with dark theme, 3 metric cards, and connected streak calendar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HabitDetailScreen(
    habit: HabitEntity,
    onBack: () -> Unit,
    viewModel: FinanceViewModel,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }
    val context = LocalContext.current
    val currentLanguage by viewModel.currentLanguage.collectAsState()
    val dateLocale = remember(currentLanguage) { LanguageService.localeFor(currentLanguage) }

    DisposableEffect(Unit) {
        viewModel.setDetailedFinancialPageActive(true)
        onDispose {
            viewModel.setDetailedFinancialPageActive(false)
        }
    }

    var showEditDialog by remember { mutableStateOf(false) }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }

    // Parse base habit color
    val habitThemeColor = remember(habit.colorHex) {
        try {
            Color(android.graphics.Color.parseColor(habit.colorHex))
        } catch (_: Exception) {
            Color(0xFF1E78FF)
        }
    }
    val readableHabitColor = remember(habitThemeColor) { habitThemeColor.ensureDarkSurfaceReadable() }
    val habitOnColor = remember(habitThemeColor) { habitThemeColor.contrastingInk() }
    val animationsEnabled = LocalAnimationsEnabled.current

    val isoDateFormat = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US) }
    val monthYearFormat = remember(dateLocale) { SimpleDateFormat("MMMM yyyy", dateLocale) }
    val monthPrefixFormat = remember { SimpleDateFormat("yyyy-MM", Locale.US) }
    val weekdayLabels = remember(dateLocale) {
        val fmt = SimpleDateFormat("EEE", dateLocale)
        val cal = Calendar.getInstance()
        (Calendar.SUNDAY..Calendar.SATURDAY).map { dow ->
            cal.set(Calendar.DAY_OF_WEEK, dow)
            fmt.format(cal.time).uppercase(dateLocale)
        }
    }

    val todayStr = remember { isoDateFormat.format(Date()) }
    val completedDatesSet = remember(habit.historyDates) {
        habit.historyDates.split(",").filter { it.isNotBlank() }.toSet()
    }
    val isDoneToday = completedDatesSet.contains(todayStr)

    // Animated color transition for checked vs unchecked visual state
    val animatedStatusColor by animateColorAsState(
        targetValue = if (isDoneToday) habitThemeColor else Color(0xFF333B4F),
        animationSpec = if (animationsEnabled) tween(durationMillis = 350) else snap(),
        label = "statusColor"
    )

    // Current month view state (Defaults to current calendar month, e.g. September 2026)
    var displayedCalendar by remember {
        mutableStateOf(Calendar.getInstance())
    }

    val currentMonthYearLabel = remember(displayedCalendar, monthYearFormat) {
        monthYearFormat.format(displayedCalendar.time)
    }

    // Metric Calculations
    val totalFinishedCount = completedDatesSet.size
    val thisWeekCount = remember(completedDatesSet) {
        val weekCal = Calendar.getInstance()
        weekCal.set(Calendar.DAY_OF_WEEK, weekCal.firstDayOfWeek)
        var count = 0
        for (i in 0 until 7) {
            val dStr = isoDateFormat.format(weekCal.time)
            if (completedDatesSet.contains(dStr)) count++
            weekCal.add(Calendar.DAY_OF_YEAR, 1)
        }
        count
    }

    // Completion rate for month or target
    val completionRatePct = remember(completedDatesSet, displayedCalendar) {
        val tempCal = displayedCalendar.clone() as Calendar
        val maxDays = tempCal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val monthPrefix = monthPrefixFormat.format(tempCal.time)
        val completedThisMonth = completedDatesSet.count { it.startsWith(monthPrefix) }
        val rate = if (maxDays > 0) ((completedThisMonth.toDouble() / maxDays.toDouble()) * 100).toInt() else 0
        Pair(rate, "$completedThisMonth/$maxDays")
    }

    // Dark sleek background matching user screenshot
    val darkCanvasBg = Color(0xFF121620)
    val darkCardBg = Color(0xFF1C2230)
    val darkCardBorder = Color(0xFF283145)

    Scaffold(
        modifier = modifier,
        containerColor = darkCanvasBg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                title = {
                    Text(
                        text = habit.title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp,
                        color = PureWhite,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("habit_detail_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            tint = PureWhite
                        )
                    }
                },
                actions = {
                    // Edit habit
                    IconButton(
                        onClick = { showEditDialog = true },
                        modifier = Modifier.testTag("habit_detail_edit_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = stringResource(R.string.habit_edit_cd),
                            tint = PureWhite
                        )
                    }

                    // Share habit
                    IconButton(
                        onClick = {
                            val shareText = LanguageService.getLocalizedString(
                                context,
                                R.string.habit_share_text,
                                habit.title,
                                habit.currentStreak,
                                habit.bestStreak,
                                completedDatesSet.size
                            )
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, shareText)
                            }
                            context.startActivity(
                                Intent.createChooser(
                                    shareIntent,
                                    LanguageService.getLocalizedString(context, R.string.habit_share_progress)
                                )
                            )
                        },
                        modifier = Modifier.testTag("habit_detail_share_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = stringResource(R.string.habit_share_cd),
                            tint = PureWhite
                        )
                    }

                    // More menu (Delete, Reset)
                    Box {
                        IconButton(
                            onClick = { showMenu = true },
                            modifier = Modifier.testTag("habit_detail_more_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = stringResource(R.string.goal_card_more_cd),
                                tint = PureWhite
                            )
                        }
                        DropdownMenu(
                            expanded = showMenu,
                            onDismissRequest = { showMenu = false },
                            modifier = Modifier.background(darkCardBg)
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.habit_edit_details), color = PureWhite) },
                                leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null, tint = PureWhite) },
                                onClick = {
                                    showMenu = false
                                    showEditDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.goals_delete_habit), color = Color(0xFFEF4444)) },
                                leadingIcon = { Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = Color(0xFFEF4444)) },
                                onClick = {
                                    showMenu = false
                                    showDeleteConfirmDialog = true
                                }
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = darkCanvasBg
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("habit_detail_scroll_container"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Badges row under title: ANYTIME, EVERYDAY, 2 REPS, CATEGORY
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HabitPillBadge(text = habit.timeOfDay.ifBlank { stringResource(R.string.habit_anytime) })
                    HabitPillBadge(text = habit.frequency.ifBlank { "EVERYDAY" })
                    HabitPillBadge(text = habit.repsLabel.ifBlank { "1 REP" })
                    HabitPillBadge(text = habit.category, color = readableHabitColor.copy(alpha = 0.22f), textColor = readableHabitColor)
                }
            }

            // Interactive Color-Change Today Status Banner
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (isDoneToday) animatedStatusColor.copy(alpha = 0.25f) else darkCardBg,
                    border = BorderStroke(
                        width = if (isDoneToday) 2.dp else 1.2.dp,
                        color = if (isDoneToday) animatedStatusColor else darkCardBorder
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.toggleHabitToday(habit) }
                        .testTag("habit_detail_toggle_today")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (isDoneToday) animatedStatusColor else Color(0xFF262E40),
                                modifier = Modifier.size(46.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isDoneToday) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                        contentDescription = null,
                                        tint = if (isDoneToday) habitOnColor else Color(0xFF8E99AF),
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                            Column {
                                Text(
                                    text = stringResource(
                                        if (isDoneToday) R.string.habit_completed_today
                                        else R.string.habit_not_checked_today
                                    ),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.8.sp,
                                    color = if (isDoneToday) readableHabitColor else Color(0xFF94A3B8),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (isDoneToday) {
                                        stringResource(R.string.habit_streak_active, habit.currentStreak)
                                    } else {
                                        stringResource(R.string.habit_tap_tick)
                                    },
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PureWhite,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        // Button pill
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isDoneToday) habitThemeColor else Color(0xFF2A3447),
                            modifier = Modifier.clip(RoundedCornerShape(10.dp))
                        ) {
                            Text(
                                text = stringResource(
                                    if (isDoneToday) R.string.habit_done_btn
                                    else R.string.habit_tick_done_btn
                                ),
                                color = if (isDoneToday) habitOnColor else PureWhite,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }

            // Row of 3 Vivid Stat Cards matching image.png:
            // Card 1: Electric Blue (#1E78FF) - CURRENT STREAK
            // Card 2: Crimson Red (#E53935) - HABIT FINISHED
            // Card 3: Deep Amber (#B45309) - COMPLETION RATE (WCAG-AA >= 5.0:1 with PureWhite)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Card 1: CURRENT STREAK (Blue)
                    StatCard(
                        modifier = Modifier.weight(1f),
                        backgroundColor = Color(0xFF1E78FF),
                        title = stringResource(R.string.habit_current_streak),
                        value = "${habit.currentStreak}",
                        subtext = stringResource(R.string.habit_best_streak, habit.bestStreak),
                        testTag = "habit_stat_streak"
                    )

                    // Card 2: HABIT FINISHED (Red)
                    StatCard(
                        modifier = Modifier.weight(1f),
                        backgroundColor = Color(0xFFE53935),
                        title = stringResource(R.string.habit_finished),
                        value = "$totalFinishedCount",
                        subtext = stringResource(R.string.habit_this_week, thisWeekCount),
                        testTag = "habit_stat_finished"
                    )

                    // Card 3: COMPLETION RATE (Deep Amber for >= 5:1 contrast with white)
                    StatCard(
                        modifier = Modifier.weight(1f),
                        backgroundColor = Color(0xFFB45309),
                        title = stringResource(R.string.habit_completion_rate),
                        value = "${completionRatePct.first}%",
                        subtext = completionRatePct.second,
                        testTag = "habit_stat_completion_rate"
                    )
                }
            }

            // Habit Description & Information Section
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = darkCardBg),
                    border = BorderStroke(1.dp, darkCardBorder)
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Info,
                                    contentDescription = null,
                                    tint = readableHabitColor,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = stringResource(R.string.habit_purpose_title),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = PureWhite,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            TextButton(
                                onClick = { showEditDialog = true },
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Text(stringResource(R.string.action_edit), color = readableHabitColor, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (habit.description.isNotBlank()) habit.description else stringResource(R.string.habit_no_desc),
                            fontSize = 13.5.sp,
                            color = if (habit.description.isNotBlank()) Color(0xFFCFD6E6) else Color(0xFF8E99AF),
                            lineHeight = 20.sp
                        )

                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(color = darkCardBorder)
                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(stringResource(R.string.habit_target_commitment), fontSize = 10.sp, color = Color(0xFF8E99AF), fontWeight = FontWeight.Bold)
                                Text(stringResource(R.string.habit_days_per_week, habit.targetDaysPerWeek), fontSize = 13.sp, color = PureWhite, fontWeight = FontWeight.SemiBold)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(stringResource(R.string.habit_preferred_time), fontSize = 10.sp, color = Color(0xFF8E99AF), fontWeight = FontWeight.Bold)
                                Text(habit.timeOfDay.ifBlank { stringResource(R.string.habit_anytime) }, fontSize = 13.sp, color = PureWhite, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            // Monthly Trend / Calendar Card (Matches September 2026 calendar in image.png)
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("habit_trend_calendar_card"),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = darkCardBg),
                    border = BorderStroke(1.dp, darkCardBorder)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Month Header with navigation: < September 2026 >
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = {
                                    val newCal = displayedCalendar.clone() as Calendar
                                    newCal.add(Calendar.MONTH, -1)
                                    displayedCalendar = newCal
                                },
                                modifier = Modifier.testTag("calendar_prev_month")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ChevronLeft,
                                    contentDescription = stringResource(R.string.home_prev_month),
                                    tint = Color(0xFF8E99AF),
                                    modifier = Modifier.size(24.dp)
                                )
                            }

                            Text(
                                text = currentMonthYearLabel,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = PureWhite,
                                modifier = Modifier.testTag("calendar_month_title")
                            )

                            IconButton(
                                onClick = {
                                    val newCal = displayedCalendar.clone() as Calendar
                                    newCal.add(Calendar.MONTH, 1)
                                    displayedCalendar = newCal
                                },
                                modifier = Modifier.testTag("calendar_next_month")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ChevronRight,
                                    contentDescription = stringResource(R.string.home_next_month),
                                    tint = Color(0xFF8E99AF),
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Weekday labels localized for active language
                        Row(
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            weekdayLabels.forEach { dayLabel ->
                                Text(
                                    text = dayLabel,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF94A3B8),
                                    modifier = Modifier.weight(1f),
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Interactive Days Grid
                        HabitCalendarGrid(
                            calendar = displayedCalendar,
                            completedDatesSet = completedDatesSet,
                            activeColor = habitThemeColor,
                            todayStr = todayStr,
                            onToggleDate = { dateStr ->
                                viewModel.toggleHabitDate(habit, dateStr)
                            }
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        // Calendar Legend & Tap Instruction
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.habit_tap_day_hint),
                                fontSize = 11.5.sp,
                                color = Color(0xFF8E99AF),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = habitThemeColor,
                                    modifier = Modifier.size(10.dp)
                                ) {}
                                Text(
                                    text = stringResource(R.string.habit_done_count, completedDatesSet.size),
                                    fontSize = 11.5.sp,
                                    color = PureWhite,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    // Edit Habit Dialog
    if (showEditDialog) {
        EditHabitDialog(
            habit = habit,
            onDismiss = { showEditDialog = false },
            onSave = { updated ->
                viewModel.updateHabit(updated)
                showEditDialog = false
            }
        )
    }

    // Delete confirmation dialog
    if (showDeleteConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmDialog = false },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteHabit(habit)
                        showDeleteConfirmDialog = false
                        onBack()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444))
                ) {
                    Text(stringResource(R.string.action_delete), color = PureWhite, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmDialog = false }) {
                    Text(stringResource(R.string.action_cancel), color = PureWhite)
                }
            },
            title = { Text(stringResource(R.string.goals_delete_habit_title), fontWeight = FontWeight.Bold) },
            text = { Text(stringResource(R.string.goals_delete_habit_body, habit.title)) },
            containerColor = darkCardBg,
            titleContentColor = PureWhite,
            textContentColor = Color(0xFFCFD6E6)
        )
    }
}

/**
 * Top pill badge for habit parameters (ANYTIME, EVERYDAY, 2 REPS)
 */
@Composable
private fun HabitPillBadge(
    text: String,
    color: Color = Color(0xFF22293A),
    textColor: Color = Color(0xFFCFD6E6)
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = color
    ) {
        Text(
            text = text.uppercase(),
            fontSize = 10.5.sp,
            fontWeight = FontWeight.ExtraBold,
            color = textColor,
            letterSpacing = 0.5.sp,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

/**
 * Vivid Stat Card matching the reference image.png
 */
@Composable
private fun StatCard(
    modifier: Modifier = Modifier,
    backgroundColor: Color,
    title: String,
    value: String,
    subtext: String,
    testTag: String
) {
    Surface(
        modifier = modifier
            .heightIn(min = 132.dp)
            .testTag(testTag),
        shape = RoundedCornerShape(16.dp),
        color = backgroundColor
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = PureWhite.copy(alpha = 0.9f),
                lineHeight = 13.sp,
                letterSpacing = 0.5.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = value,
                fontSize = 36.sp,
                fontWeight = FontWeight.ExtraBold,
                color = PureWhite
            )

            Text(
                text = subtext,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                color = PureWhite.copy(alpha = 0.85f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Interactive Monthly Trend Calendar Grid.
 * Renders connected streak bars behind consecutive days, circular completion badges,
 * and enables direct tapping to tick/untick any day.
 */
@Composable
private fun HabitCalendarGrid(
    calendar: Calendar,
    completedDatesSet: Set<String>,
    activeColor: Color,
    todayStr: String,
    onToggleDate: (String) -> Unit
) {
    val sdf = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US) }
    val animationsEnabled = LocalAnimationsEnabled.current
    val readableActiveColor = remember(activeColor) { activeColor.ensureDarkSurfaceReadable() }
    val onActiveColor = remember(activeColor) { activeColor.contrastingInk() }

    val tempCal = calendar.clone() as Calendar
    tempCal.set(Calendar.DAY_OF_MONTH, 1)
    val firstDayOfWeek = tempCal.get(Calendar.DAY_OF_WEEK) - 1 // 0 = Sunday
    val maxDays = tempCal.getActualMaximum(Calendar.DAY_OF_MONTH)

    // Build list of cells (null for leading blanks, then 1..maxDays)
    val totalCells = firstDayOfWeek + maxDays
    val totalRows = (totalCells + 6) / 7

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        for (rowIndex in 0 until totalRows) {
            // Determine completed state for days in this week row to draw connected streak bar
            val weekDays = (0 until 7).map { colIndex ->
                val dayNumber = (rowIndex * 7 + colIndex) - firstDayOfWeek + 1
                if (dayNumber in 1..maxDays) {
                    tempCal.set(Calendar.DAY_OF_MONTH, dayNumber)
                    val dateString = sdf.format(tempCal.time)
                    val isDone = completedDatesSet.contains(dateString)
                    Triple(dayNumber, dateString, isDone)
                } else null
            }

            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                // Connected streak background bar behind consecutive completed days (weight(1f) avoids gaps)
                Row(modifier = Modifier.fillMaxWidth()) {
                    for (colIndex in 0 until 7) {
                        val current = weekDays[colIndex]
                        val isDone = current?.third == true
                        val hasPrev = colIndex > 0 && weekDays[colIndex - 1]?.third == true
                        val hasNext = colIndex < 6 && weekDays[colIndex + 1]?.third == true

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isDone && (hasPrev || hasNext)) {
                                val barColor = activeColor.copy(alpha = 0.5f)
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(28.dp)
                                        .padding(
                                            start = if (hasPrev) 0.dp else 18.dp,
                                            end = if (hasNext) 0.dp else 18.dp
                                        )
                                        .background(
                                            color = barColor,
                                            shape = RoundedCornerShape(
                                                topStart = if (!hasPrev) 14.dp else 0.dp,
                                                bottomStart = if (!hasPrev) 14.dp else 0.dp,
                                                topEnd = if (!hasNext) 14.dp else 0.dp,
                                                bottomEnd = if (!hasNext) 14.dp else 0.dp
                                            )
                                        )
                                )
                            }
                        }
                    }
                }

                // Foreground interactive day bubbles aligned on matching weight(1f) slots
                Row(modifier = Modifier.fillMaxWidth()) {
                    for (colIndex in 0 until 7) {
                        val current = weekDays[colIndex]
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (current != null) {
                                val (dayNum, dateStr, isDone) = current
                                val isToday = dateStr == todayStr
                                val bounceScale = remember(dateStr) { Animatable(1f) }
                                var initialized by remember(dateStr) { mutableStateOf(false) }

                                LaunchedEffect(dateStr, isDone) {
                                    if (!initialized) {
                                        initialized = true
                                    } else if (animationsEnabled) {
                                        bounceScale.snapTo(if (isDone) 0.82f else 0.92f)
                                        bounceScale.animateTo(
                                            targetValue = 1f,
                                            animationSpec = spring(
                                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                                stiffness = Spring.StiffnessMedium
                                            )
                                        )
                                    }
                                }

                                Surface(
                                    shape = CircleShape,
                                    color = if (isDone) activeColor else if (isToday) Color(0xFF2A3447) else Color.Transparent,
                                    border = if (isToday && !isDone) BorderStroke(1.5.dp, readableActiveColor) else null,
                                    modifier = Modifier
                                        .size(38.dp)
                                        .scale(bounceScale.value)
                                        .clip(CircleShape)
                                        .clickable { onToggleDate(dateStr) }
                                        .testTag("calendar_day_$dayNum")
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        Text(
                                            text = "$dayNum",
                                            fontSize = 13.5.sp,
                                            fontWeight = if (isDone || isToday) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isDone) onActiveColor else if (isToday) readableActiveColor else Color(0xFFCFD6E6)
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
}

/**
 * Edit Habit Dialog allowing updating title, description, category, target days, color, frequency, and reps.
 */
@Composable
private fun EditHabitDialog(
    habit: HabitEntity,
    onDismiss: () -> Unit,
    onSave: (HabitEntity) -> Unit
) {
    var title by remember { mutableStateOf(habit.title) }
    var description by remember { mutableStateOf(habit.description) }
    var category by remember { mutableStateOf(habit.category) }
    var targetDays by remember { mutableIntStateOf(habit.targetDaysPerWeek) }
    var frequency by remember { mutableStateOf(habit.frequency) }
    var timeOfDay by remember { mutableStateOf(habit.timeOfDay) }
    var repsLabel by remember { mutableStateOf(habit.repsLabel) }
    var selectedColorHex by remember { mutableStateOf(habit.colorHex) }

    val availableColors = listOf(
        "#1E78FF", // Electric Blue
        "#E53935", // Crimson Red
        "#10B981", // Emerald Green
        "#F59E0B", // Amber Gold
        "#8B5CF6", // Royal Purple
        "#06B6D4", // Cyan
        "#EC4899", // Rose Pink
        "#F97316"  // Coral Orange
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Button(
                onClick = {
                    if (title.isNotBlank()) {
                        val updated = habit.copy(
                            title = title.trim(),
                            description = description.trim(),
                            category = category.trim(),
                            targetDaysPerWeek = targetDays,
                            frequency = frequency.trim(),
                            timeOfDay = timeOfDay.trim(),
                            repsLabel = repsLabel.trim(),
                            colorHex = selectedColorHex
                        )
                        onSave(updated)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E78FF)),
                modifier = Modifier.testTag("edit_habit_save_button")
            ) {
                Text(stringResource(R.string.action_save_changes), color = PureWhite, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel), color = PureWhite)
            }
        },
        title = { Text(stringResource(R.string.habit_edit_details), fontWeight = FontWeight.Bold) },
        containerColor = Color(0xFF1C2230),
        titleContentColor = PureWhite,
        textContentColor = Color(0xFFCFD6E6),
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.habit_edit_title_label), color = Color(0xFF8E99AF)) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = PureWhite,
                        unfocusedTextColor = PureWhite,
                        focusedBorderColor = Color(0xFF1E78FF),
                        unfocusedBorderColor = Color(0xFF283145)
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("edit_habit_title_input")
                )

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(stringResource(R.string.habit_edit_purpose_label), color = Color(0xFF8E99AF)) },
                    maxLines = 4,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = PureWhite,
                        unfocusedTextColor = PureWhite,
                        focusedBorderColor = Color(0xFF1E78FF),
                        unfocusedBorderColor = Color(0xFF283145)
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("edit_habit_desc_input")
                )

                // Category selector chips
                Text(stringResource(R.string.label_category), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PureWhite)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("FINANCIAL", "LIFESTYLE", "PRODUCTIVITY", "SPIRITUAL", "HEALTH").forEach { cat ->
                        val isSelected = category.equals(cat, ignoreCase = true)
                        FilterChip(
                            selected = isSelected,
                            onClick = { category = cat },
                            label = {
                                Text(
                                    text = cat.lowercase().replaceFirstChar { it.uppercase() },
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Color(0xFF1E78FF),
                                selectedLabelColor = PureWhite,
                                containerColor = Color(0xFF262E40),
                                labelColor = Color(0xFFCFD6E6)
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isSelected,
                                borderColor = Color(0xFF334155),
                                selectedBorderColor = Color(0xFF1E78FF)
                            ),
                            modifier = Modifier.testTag("edit_habit_category_$cat")
                        )
                    }
                }

                // Target Days Per Week quick chips (1..7)
                Text(
                    text = stringResource(R.string.habit_target_days_of_7, targetDays),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = PureWhite
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    (1..7).forEach { dayCount ->
                        val isSelected = targetDays == dayCount
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSelected) Color(0xFF1E78FF) else Color(0xFF262E40),
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (isSelected) Color(0xFF60A5FA) else Color(0xFF334155)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { targetDays = dayCount }
                                .testTag("edit_habit_target_days_$dayCount")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "$dayCount",
                                    fontSize = 12.5.sp,
                                    fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium,
                                    color = if (isSelected) PureWhite else Color(0xFFCFD6E6)
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = frequency,
                        onValueChange = { frequency = it },
                        label = { Text(stringResource(R.string.goals_habit_freq_label), color = Color(0xFF8E99AF)) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = PureWhite,
                            unfocusedTextColor = PureWhite,
                            focusedBorderColor = Color(0xFF1E78FF),
                            unfocusedBorderColor = Color(0xFF283145)
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = repsLabel,
                        onValueChange = { repsLabel = it },
                        label = { Text(stringResource(R.string.goals_habit_reps_label), color = Color(0xFF8E99AF)) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = PureWhite,
                            unfocusedTextColor = PureWhite,
                            focusedBorderColor = Color(0xFF1E78FF),
                            unfocusedBorderColor = Color(0xFF283145)
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = timeOfDay,
                    onValueChange = { timeOfDay = it },
                    label = { Text(stringResource(R.string.habit_preferred_time_label), color = Color(0xFF8E99AF)) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = PureWhite,
                        unfocusedTextColor = PureWhite,
                        focusedBorderColor = Color(0xFF1E78FF),
                        unfocusedBorderColor = Color(0xFF283145)
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Text(stringResource(R.string.goals_habit_color_label), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PureWhite)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    availableColors.forEach { cHex ->
                        val swatchColor = Color(android.graphics.Color.parseColor(cHex))
                        val isSelected = cHex.equals(selectedColorHex, ignoreCase = true)
                        Surface(
                            shape = CircleShape,
                            color = swatchColor,
                            border = if (isSelected) BorderStroke(2.5.dp, PureWhite) else null,
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .clickable { selectedColorHex = cHex }
                        ) {
                            if (isSelected) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = swatchColor.contrastingInk(), modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    )
}
