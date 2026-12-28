package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.EditCalendar
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.GoalEntity
import com.example.domain.DateCountdownUtil
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@Composable
fun ChangeGoalDeadlineDialog(
    goal: GoalEntity,
    onDismiss: () -> Unit,
    onConfirmNewDeadline: (Long) -> Unit
) {
    val tz = remember { TimeZone.getDefault() }
    val displayFormat = remember {
        SimpleDateFormat("EEE, dd MMM yyyy", Locale.US).apply {
            timeZone = tz
        }
    }

    var selectedDeadlineMillis by remember { mutableLongStateOf(goal.targetDateMillis) }

    // Quick presets
    val presets = remember {
        val now = System.currentTimeMillis()
        listOf(
            "1 Month" to 30L * 24 * 60 * 60 * 1000,
            "3 Months" to 90L * 24 * 60 * 60 * 1000,
            "6 Months" to 180L * 24 * 60 * 60 * 1000,
            "1 Year" to 365L * 24 * 60 * 60 * 1000,
            "2 Years" to 730L * 24 * 60 * 60 * 1000
        )
    }

    val daysRemaining = remember(selectedDeadlineMillis) {
        DateCountdownUtil.calculateDaysRemaining(selectedDeadlineMillis)
    }
    val countdownLabel = remember(selectedDeadlineMillis) {
        DateCountdownUtil.formatCountdownLabel(selectedDeadlineMillis)
    }

    // Date manipulation state
    val cal = remember(selectedDeadlineMillis) {
        Calendar.getInstance(tz).apply { timeInMillis = selectedDeadlineMillis }
    }
    val currentYear = cal.get(Calendar.YEAR)
    val currentMonth = cal.get(Calendar.MONTH) // 0-based
    val currentDay = cal.get(Calendar.DAY_OF_MONTH)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = ForestGreenPrimary.copy(alpha = 0.15f),
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.EditCalendar,
                            contentDescription = null,
                            tint = ForestGreenPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Change Milestone Deadline",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = SlateGrey900
                    )
                    Text(
                        text = goal.title,
                        style = MaterialTheme.typography.bodySmall,
                        color = SlateGrey600,
                        maxLines = 1
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("change_deadline_dialog_content"),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Active Target Preview Card
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFFF1F5F9),
                    border = BorderStroke(1.2.dp, ForestGreenPrimary.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "SELECTED TARGET DATE",
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = SlateGrey500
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
                                color = ForestGreenPrimary
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.Schedule,
                                contentDescription = null,
                                tint = if (daysRemaining != null && daysRemaining >= 0) ForestGreenPrimary else ExpenseRed,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = countdownLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (daysRemaining != null && daysRemaining >= 0) SlateGrey700 else ExpenseRed
                            )
                        }
                    }
                }

                // Quick Presets from Today
                Text(
                    text = "Extend / Set from Today:",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = SlateGrey700
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(presets) { (label, offset) ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = SlateGrey100,
                            border = BorderStroke(1.dp, SlateGrey300),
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
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "+$label",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = SlateGrey800
                            )
                        }
                    }
                }

                HorizontalDivider(color = SlateGrey200, thickness = 0.8.dp)

                // Date Adjuster Controls (Month, Year, Day)
                Text(
                    text = "Adjust Date (Phone Timezone: ${tz.id}):",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = SlateGrey700
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Month Stepper
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color.White,
                        border = BorderStroke(1.dp, SlateGrey300),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("Month", fontSize = 10.sp, color = SlateGrey500)
                            Text(
                                text = SimpleDateFormat("MMM", Locale.US).apply { timeZone = tz }.format(Date(selectedDeadlineMillis)),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = SlateGrey900
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(
                                    onClick = {
                                        val c = Calendar.getInstance(tz).apply {
                                            timeInMillis = selectedDeadlineMillis
                                            add(Calendar.MONTH, -1)
                                        }
                                        selectedDeadlineMillis = c.timeInMillis
                                    },
                                    contentPadding = PaddingValues(0.dp),
                                    modifier = Modifier.size(24.dp)
                                ) { Text("-", fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                                TextButton(
                                    onClick = {
                                        val c = Calendar.getInstance(tz).apply {
                                            timeInMillis = selectedDeadlineMillis
                                            add(Calendar.MONTH, 1)
                                        }
                                        selectedDeadlineMillis = c.timeInMillis
                                    },
                                    contentPadding = PaddingValues(0.dp),
                                    modifier = Modifier.size(24.dp)
                                ) { Text("+", fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    // Day Stepper
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color.White,
                        border = BorderStroke(1.dp, SlateGrey300),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("Day", fontSize = 10.sp, color = SlateGrey500)
                            Text(
                                text = "$currentDay",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = SlateGrey900
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(
                                    onClick = {
                                        val c = Calendar.getInstance(tz).apply {
                                            timeInMillis = selectedDeadlineMillis
                                            add(Calendar.DAY_OF_MONTH, -1)
                                        }
                                        selectedDeadlineMillis = c.timeInMillis
                                    },
                                    contentPadding = PaddingValues(0.dp),
                                    modifier = Modifier.size(24.dp)
                                ) { Text("-", fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                                TextButton(
                                    onClick = {
                                        val c = Calendar.getInstance(tz).apply {
                                            timeInMillis = selectedDeadlineMillis
                                            add(Calendar.DAY_OF_MONTH, 1)
                                        }
                                        selectedDeadlineMillis = c.timeInMillis
                                    },
                                    contentPadding = PaddingValues(0.dp),
                                    modifier = Modifier.size(24.dp)
                                ) { Text("+", fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    // Year Stepper
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color.White,
                        border = BorderStroke(1.dp, SlateGrey300),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("Year", fontSize = 10.sp, color = SlateGrey500)
                            Text(
                                text = "$currentYear",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = SlateGrey900
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(
                                    onClick = {
                                        val c = Calendar.getInstance(tz).apply {
                                            timeInMillis = selectedDeadlineMillis
                                            add(Calendar.YEAR, -1)
                                        }
                                        selectedDeadlineMillis = c.timeInMillis
                                    },
                                    contentPadding = PaddingValues(0.dp),
                                    modifier = Modifier.size(24.dp)
                                ) { Text("-", fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                                TextButton(
                                    onClick = {
                                        val c = Calendar.getInstance(tz).apply {
                                            timeInMillis = selectedDeadlineMillis
                                            add(Calendar.YEAR, 1)
                                        }
                                        selectedDeadlineMillis = c.timeInMillis
                                    },
                                    contentPadding = PaddingValues(0.dp),
                                    modifier = Modifier.size(24.dp)
                                ) { Text("+", fontSize = 14.sp, fontWeight = FontWeight.Bold) }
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
                colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary),
                modifier = Modifier.testTag("confirm_new_deadline_button")
            ) {
                Text("Update Deadline", color = PureWhite, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_deadline_dialog_button")
            ) {
                Text("Cancel", color = SlateGrey700)
            }
        }
    )
}
