package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.AccountEntity
import com.example.data.local.GoalEntity
import com.example.domain.DateCountdownUtil
import com.example.domain.LanguageService
import com.example.ui.theme.*
import java.util.Locale

// Visual palette matching the guide image
private val GoalDarkCardBg = Color(0xFF07121B)
private val GoalDarkBorder = Color(0xFF132B40)
private val GoalMintAccent = Color(0xFF00E599)
private val GoalDarkMintContainer = Color(0xFF042F28)
private val GoalSlateMuted = Color(0xFF88A2B8)
private val GoalSlateDivider = Color(0xFF1B384F)
private val GoalTrackBg = Color(0xFF162D42)

@Composable
fun MilestoneGoalCard(
    goal: GoalEntity,
    accounts: List<AccountEntity>,
    currencySymbol: String = "$",
    onCardClick: () -> Unit,
    onAddFunds: () -> Unit,
    onMoreOptions: (() -> Unit)? = null,
    onEditGoal: (() -> Unit)? = null,
    onChangeDeadline: (() -> Unit)? = null,
    onToggleAchieved: (() -> Unit)? = null,
    onShareGoal: (() -> Unit)? = null,
    onDeleteGoal: (() -> Unit)? = null,
    onLinkAccount: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var showDropdownMenu by remember { mutableStateOf(false) }
    val animationsEnabled = LocalAnimationsEnabled.current
    val currentLanguage by LanguageService.currentLanguage.collectAsState()

    val rawProgressFraction = if (goal.targetAmount > 0) {
        (goal.currentAmount / goal.targetAmount).toFloat().coerceIn(0f, 1f)
    } else 0f

    val animatedProgressFraction by animateFloatAsState(
        targetValue = rawProgressFraction,
        animationSpec = if (animationsEnabled) tween(durationMillis = 600, easing = FastOutSlowInEasing) else tween(0),
        label = "goal_progress_${goal.id}"
    )

    val pct = if (goal.targetAmount > 0) {
        ((goal.currentAmount / goal.targetAmount) * 100).toInt().coerceIn(0, 999)
    } else 0

    val remainingAmount = (goal.targetAmount - goal.currentAmount).coerceAtLeast(0.0)

    val linkedAccount = remember(accounts, goal.linkedAccountId) {
        accounts.find { it.id == goal.linkedAccountId }
    }

    val dateFormattedStr = remember(goal.targetDateMillis, currentLanguage) {
        LanguageService.formatLocalizedDate(goal.targetDateMillis, "MMM dd, yyyy", currentLanguage)
    }

    val daysRemaining = DateCountdownUtil.calculateDaysRemaining(goal.targetDateMillis) ?: 0
    val timeRemainingText = when {
        daysRemaining < 0 -> stringResource(R.string.goal_card_overdue)
        daysRemaining == 0 -> stringResource(R.string.goal_card_due_today)
        daysRemaining < 30 -> stringResource(R.string.goal_card_days_left, daysRemaining)
        else -> stringResource(R.string.goal_card_months_left, daysRemaining / 30)
    }

    val (statusText, statusColor) = when {
        goal.isAchieved || goal.currentAmount >= goal.targetAmount -> stringResource(R.string.tracker_achieved_badge) to GoalMintAccent
        daysRemaining < 0 -> stringResource(R.string.goal_card_behind) to ExpenseRedDarkSurface
        daysRemaining in 0..14 && pct < 80 -> stringResource(R.string.goal_card_attention) to WarningAmberLightText
        else -> stringResource(R.string.budget_status_on_track) to GoalMintAccent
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

    val targetFormatted = "$currencySymbol${String.format(Locale.US, "%,.2f", goal.targetAmount)}"
    val currentFormatted = "$currencySymbol${String.format(Locale.US, "%,.2f", goal.currentAmount)}"
    val remainingFormatted = "$currencySymbol${String.format(Locale.US, "%,.2f", remainingAmount)}"

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onCardClick() }
            .testTag("milestone_goal_card_${goal.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = GoalDarkCardBg),
        border = BorderStroke(1.dp, GoalDarkBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // ================= 1. TOP HEADER SECTION =================
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                // Left: Compact Icon (44dp) + Title + Metadata + Linked Account
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = GoalDarkMintContainer,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = when (goal.type.uppercase()) {
                                    "INVESTMENT" -> Icons.AutoMirrored.Filled.TrendingUp
                                    "LIFE_GOAL" -> Icons.Default.Flag
                                    "EMERGENCY" -> Icons.Default.Shield
                                    "EDUCATION" -> Icons.Default.School
                                    "TRAVEL" -> Icons.Default.Flight
                                    "HOME" -> Icons.Default.Home
                                    "VEHICLE" -> Icons.Default.DirectionsCar
                                    else -> Icons.Default.Savings
                                },
                                contentDescription = null,
                                tint = GoalMintAccent,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = goal.title,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        Spacer(modifier = Modifier.height(3.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "${localizedGoalType.uppercase()} • ${localizedGoalPeriod.uppercase()}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = GoalSlateMuted,
                                letterSpacing = 0.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )

                            if (linkedAccount != null) {
                                Text(
                                    text = "•",
                                    fontSize = 11.sp,
                                    color = GoalSlateMuted
                                )

                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = GoalDarkMintContainer,
                                    border = BorderStroke(0.6.dp, GoalMintAccent.copy(alpha = 0.4f)),
                                    modifier = Modifier.clickable { onLinkAccount?.invoke() }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Link,
                                            contentDescription = null,
                                            tint = GoalMintAccent,
                                            modifier = Modifier.size(11.dp)
                                        )
                                        Text(
                                            text = linkedAccount.name,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = GoalMintAccent,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.width(10.dp))

                // Right: Deadline & Overflow Menu + Percentage
                Column(horizontalAlignment = Alignment.End) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.clickable { onChangeDeadline?.invoke() }
                        ) {
                            Icon(
                                imageVector = Icons.Default.CalendarToday,
                                contentDescription = null,
                                tint = GoalSlateMuted,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = dateFormattedStr,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = GoalSlateMuted
                            )
                        }

                        // 3-dot overflow menu
                        Box {
                            IconButton(
                                onClick = {
                                    if (onMoreOptions != null) {
                                        onMoreOptions()
                                    } else {
                                        showDropdownMenu = true
                                    }
                                },
                                modifier = Modifier
                                    .size(40.dp)
                                    .testTag("goal_more_options_${goal.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.MoreVert,
                                    contentDescription = stringResource(R.string.goal_card_more_cd),
                                    tint = GoalSlateMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            DropdownMenu(
                                expanded = showDropdownMenu,
                                onDismissRequest = { showDropdownMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.goal_card_open_tracker), fontWeight = FontWeight.Bold) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Default.TrackChanges,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    },
                                    onClick = {
                                        showDropdownMenu = false
                                        onCardClick()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.goal_card_update_progress)) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.AutoMirrored.Filled.TrendingUp,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    },
                                    onClick = {
                                        showDropdownMenu = false
                                        onAddFunds()
                                    }
                                )
                                if (onEditGoal != null) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.goal_card_edit_details)) },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Default.Edit,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.secondary
                                            )
                                        },
                                        onClick = {
                                            showDropdownMenu = false
                                            onEditGoal()
                                        }
                                    )
                                }
                                if (onChangeDeadline != null) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.goal_card_change_deadline), fontWeight = FontWeight.Bold) },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Default.EditCalendar,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        },
                                        onClick = {
                                            showDropdownMenu = false
                                            onChangeDeadline()
                                        }
                                    )
                                }
                                if (onLinkAccount != null) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                stringResource(
                                                    if (linkedAccount != null) R.string.goal_card_change_account
                                                    else R.string.goal_card_link_account
                                                )
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Default.Link,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        },
                                        onClick = {
                                            showDropdownMenu = false
                                            onLinkAccount()
                                        }
                                    )
                                }
                                if (onToggleAchieved != null) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                stringResource(
                                                    if (goal.isAchieved) R.string.goal_card_mark_in_progress
                                                    else R.string.goal_card_mark_achieved
                                                )
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Default.CheckCircle,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        },
                                        onClick = {
                                            showDropdownMenu = false
                                            onToggleAchieved()
                                        }
                                    )
                                }
                                if (onShareGoal != null) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.goal_card_share_progress)) },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Default.Share,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        },
                                        onClick = {
                                            showDropdownMenu = false
                                            onShareGoal()
                                        }
                                    )
                                }
                                if (onDeleteGoal != null) {
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.goal_card_delete), color = MaterialTheme.colorScheme.error) },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Default.DeleteOutline,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        },
                                        onClick = {
                                            showDropdownMenu = false
                                            onDeleteGoal()
                                        }
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "$pct%",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = GoalMintAccent
                        )
                        if (daysRemaining >= 0) {
                            Text(
                                text = "($timeRemainingText)",
                                fontSize = 10.5.sp,
                                color = GoalSlateMuted
                            )
                        }
                    }
                }
            }

            // Divider between header and metrics
            HorizontalDivider(color = GoalSlateDivider, thickness = 0.8.dp)

            // ================= 2. FINANCIAL METRICS (TARGET vs SAVED) =================
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left: TARGET
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.TrackChanges,
                            contentDescription = null,
                            tint = GoalSlateMuted,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = stringResource(R.string.goal_card_target),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = GoalSlateMuted,
                            letterSpacing = 0.5.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = targetFormatted,
                        fontSize = 17.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Vertical Divider
                Box(
                    modifier = Modifier
                        .height(28.dp)
                        .width(1.dp)
                        .background(GoalSlateDivider)
                )

                // Right: SAVED (Current Progress)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Savings,
                            contentDescription = null,
                            tint = GoalMintAccent,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = stringResource(R.string.goal_card_saved),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = GoalSlateMuted,
                            letterSpacing = 0.5.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = currentFormatted,
                        fontSize = 17.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = GoalMintAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // ================= 3. REMAINING & STATUS ROW =================
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.goal_card_remaining_val, remainingFormatted),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = GoalSlateMuted
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .background(statusColor, CircleShape)
                    )
                    Text(
                        text = statusText,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = statusColor
                    )
                }
            }

            // ================= 4. SLIM PROGRESS BAR =================
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(GoalTrackBg)
            ) {
                if (animatedProgressFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(animatedProgressFraction.coerceAtLeast(0.01f))
                            .clip(RoundedCornerShape(3.dp))
                            .background(GoalMintAccent)
                    )
                }
            }

            // ================= 5. BOTTOM ROW: NOTE & "+ ADD FUNDS" =================
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = null,
                        tint = GoalSlateMuted,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = goal.notes.ifBlank { stringResource(R.string.goal_card_vault_sub) },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Normal,
                        color = GoalSlateMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = GoalDarkMintContainer,
                    border = BorderStroke(1.dp, GoalMintAccent.copy(alpha = 0.8f)),
                    modifier = Modifier
                        .clickable { onAddFunds() }
                        .testTag("goal_add_funds_btn_${goal.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            tint = GoalMintAccent,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = stringResource(R.string.goal_card_add_funds),
                            color = GoalMintAccent,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
    }
}
