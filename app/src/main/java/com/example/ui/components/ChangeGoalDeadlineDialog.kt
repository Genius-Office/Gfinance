package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EditCalendar
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.GoalEntity
import com.example.domain.DateCountdownUtil
import com.example.domain.LanguageService
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.TimeZone
import kotlin.math.abs

@Composable
fun ChangeGoalDeadlineDialog(
    goal: GoalEntity,
    onDismiss: () -> Unit,
    onConfirmNewDeadline: (Long) -> Unit
) {
    val financeColors = LocalFinanceColors.current
    val currentLanguage by LanguageService.currentLanguage.collectAsState()
    val dateLocale = remember(currentLanguage) { LanguageService.localeFor(currentLanguage) }
    val tz = remember { TimeZone.getDefault() }
    val displayFormat = remember(tz, dateLocale) {
        SimpleDateFormat("EEE, dd MMM yyyy", dateLocale).apply {
            timeZone = tz
        }
    }
    val monthShortFormat = remember(tz, dateLocale) {
        SimpleDateFormat("MMM", dateLocale).apply {
            timeZone = tz
        }
    }

    var selectedDeadlineMillis by remember { mutableLongStateOf(goal.targetDateMillis) }

    // Quick presets
    val presets = remember {
        listOf(
            R.string.deadline_preset_1m to 30L * 24 * 60 * 60 * 1000,
            R.string.deadline_preset_3m to 90L * 24 * 60 * 60 * 1000,
            R.string.deadline_preset_6m to 180L * 24 * 60 * 60 * 1000,
            R.string.deadline_preset_1y to 365L * 24 * 60 * 60 * 1000,
            R.string.deadline_preset_2y to 730L * 24 * 60 * 60 * 1000
        )
    }

    val daysRemaining = remember(selectedDeadlineMillis) {
        DateCountdownUtil.calculateDaysRemaining(selectedDeadlineMillis)
    }
    val countdownLabel = when {
        daysRemaining == null -> stringResource(R.string.next_exp_not_set)
        daysRemaining > 1 -> stringResource(R.string.next_exp_days_remaining_full, daysRemaining)
        daysRemaining == 1 -> stringResource(R.string.next_exp_tomorrow_full)
        daysRemaining == 0 -> stringResource(R.string.goal_card_due_today)
        else -> stringResource(R.string.next_exp_overdue_days, abs(daysRemaining))
    }

    // Date manipulation state
    val cal = remember(selectedDeadlineMillis) {
        Calendar.getInstance(tz).apply { timeInMillis = selectedDeadlineMillis }
    }
    val currentYear = cal.get(Calendar.YEAR)
    val currentDay = cal.get(Calendar.DAY_OF_MONTH)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.EditCalendar,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = stringResource(R.string.deadline_dialog_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = goal.title,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .testTag("change_deadline_dialog_content"),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Active Target Preview Card
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = stringResource(R.string.deadline_selected_date),
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = displayFormat.format(Date(selectedDeadlineMillis)),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.Schedule,
                                contentDescription = null,
                                tint = if (daysRemaining != null && daysRemaining >= 0) financeColors.positive else financeColors.expense,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = countdownLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (daysRemaining != null && daysRemaining >= 0) MaterialTheme.colorScheme.onSurface else financeColors.expense
                            )
                        }
                    }
                }

                // Quick Presets from Today
                Text(
                    text = "${stringResource(R.string.label_today)} (+):",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(presets, key = { it.first }) { (labelRes, offset) ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .clickable {
                                    val newCal = Calendar.getInstance(tz).apply {
                                        timeInMillis = System.currentTimeMillis() + offset
                                        set(Calendar.HOUR_OF_DAY, 23)
                                        set(Calendar.MINUTE, 59)
                                        set(Calendar.SECOND, 59)
                                    }
                                    selectedDeadlineMillis = newCal.timeInMillis
                                }
                        ) {
                            Text(
                                text = "+${stringResource(labelRes)}",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.8.dp)

                // Date Adjuster Controls (Month, Year, Day)
                Text(
                    text = stringResource(R.string.deadline_adjust_tz, tz.id),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Month Stepper
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(stringResource(R.string.label_month), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = monthShortFormat.format(Date(selectedDeadlineMillis)),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                TextButton(
                                    onClick = {
                                        val c = Calendar.getInstance(tz).apply {
                                            timeInMillis = selectedDeadlineMillis
                                            add(Calendar.MONTH, -1)
                                        }
                                        selectedDeadlineMillis = c.timeInMillis
                                    },
                                    contentPadding = PaddingValues(0.dp),
                                    modifier = Modifier.size(34.dp)
                                ) { Text("-", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) }
                                TextButton(
                                    onClick = {
                                        val c = Calendar.getInstance(tz).apply {
                                            timeInMillis = selectedDeadlineMillis
                                            add(Calendar.MONTH, 1)
                                        }
                                        selectedDeadlineMillis = c.timeInMillis
                                    },
                                    contentPadding = PaddingValues(0.dp),
                                    modifier = Modifier.size(34.dp)
                                ) { Text("+", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    // Day Stepper
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(stringResource(R.string.label_date), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = "$currentDay",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                TextButton(
                                    onClick = {
                                        val c = Calendar.getInstance(tz).apply {
                                            timeInMillis = selectedDeadlineMillis
                                            add(Calendar.DAY_OF_MONTH, -1)
                                        }
                                        selectedDeadlineMillis = c.timeInMillis
                                    },
                                    contentPadding = PaddingValues(0.dp),
                                    modifier = Modifier.size(34.dp)
                                ) { Text("-", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) }
                                TextButton(
                                    onClick = {
                                        val c = Calendar.getInstance(tz).apply {
                                            timeInMillis = selectedDeadlineMillis
                                            add(Calendar.DAY_OF_MONTH, 1)
                                        }
                                        selectedDeadlineMillis = c.timeInMillis
                                    },
                                    contentPadding = PaddingValues(0.dp),
                                    modifier = Modifier.size(34.dp)
                                ) { Text("+", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    // Year Stepper
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(stringResource(R.string.label_year), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = "$currentYear",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                TextButton(
                                    onClick = {
                                        val c = Calendar.getInstance(tz).apply {
                                            timeInMillis = selectedDeadlineMillis
                                            add(Calendar.YEAR, -1)
                                        }
                                        selectedDeadlineMillis = c.timeInMillis
                                    },
                                    contentPadding = PaddingValues(0.dp),
                                    modifier = Modifier.size(34.dp)
                                ) { Text("-", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) }
                                TextButton(
                                    onClick = {
                                        val c = Calendar.getInstance(tz).apply {
                                            timeInMillis = selectedDeadlineMillis
                                            add(Calendar.YEAR, 1)
                                        }
                                        selectedDeadlineMillis = c.timeInMillis
                                    },
                                    contentPadding = PaddingValues(0.dp),
                                    modifier = Modifier.size(34.dp)
                                ) { Text("+", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirmNewDeadline(selectedDeadlineMillis)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = ForestGreenPrimary,
                    contentColor = PureWhite
                ),
                modifier = Modifier.testTag("confirm_new_deadline_button")
            ) {
                Text(stringResource(R.string.deadline_update_btn), color = PureWhite, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_deadline_dialog_button")
            ) {
                Text(stringResource(R.string.action_cancel), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    )
}
