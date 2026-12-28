package com.example.ui.screens.settings

import android.app.TimePickerDialog
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.EntryReminderConfig
import com.example.domain.EntryReminderPreferences
import com.example.domain.ReminderFrequency
import com.example.ui.theme.*

@Composable
fun EntryRemindersDetailView(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val reminderPrefs = remember { EntryReminderPreferences(context) }
    var config by remember { mutableStateOf(reminderPrefs.loadConfig()) }

    // Android 13+ Notification permission launcher
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            val updated = config.copy(isEnabled = true)
            config = updated
            reminderPrefs.saveConfig(updated)
            Toast.makeText(context, "Entry reminders enabled!", Toast.LENGTH_SHORT).show()
        } else {
            val updated = config.copy(isEnabled = false)
            config = updated
            reminderPrefs.saveConfig(updated)
            Toast.makeText(context, "Notification permission is needed for reminders", Toast.LENGTH_LONG).show()
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(SlateGrey50)
            .testTag("entry_reminders_detail_view"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Master Toggle Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = PureWhite),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                modifier = Modifier.fillMaxWidth().testTag("reminder_master_toggle_card")
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (config.isEnabled) ForestGreenPrimary.copy(alpha = 0.15f) else SlateGrey200,
                                modifier = Modifier.size(46.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.NotificationsActive,
                                        contentDescription = null,
                                        tint = if (config.isEnabled) ForestGreenPrimary else SlateGrey500,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column {
                                Text(
                                    text = "Entry Logging Reminders",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = SlateGrey900
                                )
                                Text(
                                    text = if (config.isEnabled) "Active at ${config.formattedTime}" else "Disabled",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (config.isEnabled) ForestGreenPrimary else SlateGrey500,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        Switch(
                            checked = config.isEnabled,
                            onCheckedChange = { isChecked ->
                                if (isChecked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    val updated = config.copy(isEnabled = isChecked)
                                    config = updated
                                    reminderPrefs.saveConfig(updated)
                                    val msg = if (isChecked) "Entry reminders activated for ${updated.formattedTime}" else "Reminders turned off"
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = PureWhite,
                                checkedTrackColor = ForestGreenPrimary
                            ),
                            modifier = Modifier.testTag("entry_reminder_master_switch")
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Receive scheduled notifications to remember to record today's cash, bank, and mobile money expenses and income before you forget.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SlateGrey600,
                        lineHeight = 18.sp
                    )
                }
            }
        }

        // Configuration Section (Visible when enabled)
        if (config.isEnabled) {
            // 1. Time Selector Card
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = PureWhite),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                    modifier = Modifier.fillMaxWidth().testTag("reminder_time_card")
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.AccessTime, contentDescription = null, tint = ForestGreenPrimary, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Reminder Time",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = SlateGrey900
                            )
                        }

                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    TimePickerDialog(
                                        context,
                                        { _, selectedHour, selectedMinute ->
                                            val updated = config.copy(hour = selectedHour, minute = selectedMinute)
                                            config = updated
                                            reminderPrefs.saveConfig(updated)
                                            Toast.makeText(context, "Reminder time set to ${updated.formattedTime}", Toast.LENGTH_SHORT).show()
                                        },
                                        config.hour,
                                        config.minute,
                                        false
                                    ).show()
                                }
                                .testTag("select_reminder_time_button"),
                            shape = RoundedCornerShape(12.dp),
                            color = PaleGreenContainer.copy(alpha = 0.5f),
                            border = BorderStroke(1.5.dp, ForestGreenPrimary.copy(alpha = 0.5f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = config.formattedTime,
                                        fontSize = 22.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = DarkGreenContainer
                                    )
                                    Text(
                                        text = "Tap to change reminder time",
                                        fontSize = 11.5.sp,
                                        color = ForestGreenPrimary
                                    )
                                }

                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = ForestGreenPrimary,
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.Edit, contentDescription = "Edit Time", tint = PureWhite, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }

                        // Preset Quick Times
                        Text(
                            text = "Or choose a preset time:",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = SlateGrey700
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                Triple("Lunch (1:00 PM)", 13, 0),
                                Triple("Evening (8:00 PM)", 20, 0),
                                Triple("Night (9:30 PM)", 21, 30)
                            ).forEach { (label, h, m) ->
                                val isSelected = config.hour == h && config.minute == m
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (isSelected) ForestGreenPrimary else SlateGrey100,
                                    border = BorderStroke(1.dp, if (isSelected) ForestGreenPrimary else SlateGrey300),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable {
                                            val updated = config.copy(hour = h, minute = m)
                                            config = updated
                                            reminderPrefs.saveConfig(updated)
                                        }
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp)
                                    ) {
                                        Text(
                                            text = label,
                                            fontSize = 11.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                            color = if (isSelected) PureWhite else SlateGrey800
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2. Frequency Card
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = PureWhite),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                    modifier = Modifier.fillMaxWidth().testTag("reminder_frequency_card")
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Repeat, contentDescription = null, tint = ForestGreenPrimary, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Reminder Frequency",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = SlateGrey900
                            )
                        }

                        ReminderFrequency.values().forEach { freq ->
                            val isSelected = config.frequency == freq
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        val updated = config.copy(frequency = freq)
                                        config = updated
                                        reminderPrefs.saveConfig(updated)
                                    }
                                    .testTag("freq_${freq.name.lowercase()}"),
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSelected) PaleGreenContainer.copy(alpha = 0.5f) else SlateGrey50,
                                border = BorderStroke(1.dp, if (isSelected) ForestGreenPrimary else SlateGrey200)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RadioButton(
                                        selected = isSelected,
                                        onClick = {
                                            val updated = config.copy(frequency = freq)
                                            config = updated
                                            reminderPrefs.saveConfig(updated)
                                        },
                                        colors = RadioButtonDefaults.colors(selectedColor = ForestGreenPrimary)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text(
                                            text = freq.displayName,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.5.sp,
                                            color = if (isSelected) DarkGreenContainer else SlateGrey900
                                        )
                                        Text(
                                            text = freq.subtitle,
                                            fontSize = 11.5.sp,
                                            color = SlateGrey600
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. Smart Filter & Sound Options Card
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = PureWhite),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text(
                            text = "Smart Options & Preferences",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = SlateGrey900
                        )

                        // Smart check: Only if no entries logged
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Quiet if already recorded today",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    color = SlateGrey900
                                )
                                Text(
                                    text = "Skips the reminder if you have already recorded any transaction today",
                                    fontSize = 11.5.sp,
                                    color = SlateGrey600
                                )
                            }
                            Switch(
                                checked = config.remindOnlyIfNoEntriesToday,
                                onCheckedChange = {
                                    val updated = config.copy(remindOnlyIfNoEntriesToday = it)
                                    config = updated
                                    reminderPrefs.saveConfig(updated)
                                },
                                colors = SwitchDefaults.colors(checkedThumbColor = PureWhite, checkedTrackColor = ForestGreenPrimary),
                                modifier = Modifier.testTag("smart_quiet_switch")
                            )
                        }

                        HorizontalDivider(color = SlateGrey100)

                        // Sound & Vibrate
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Sound & Vibration",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    color = SlateGrey900
                                )
                                Text(
                                    text = "Play audible notification alert when reminder triggers",
                                    fontSize = 11.5.sp,
                                    color = SlateGrey600
                                )
                            }
                            Switch(
                                checked = config.playSoundAndVibrate,
                                onCheckedChange = {
                                    val updated = config.copy(playSoundAndVibrate = it)
                                    config = updated
                                    reminderPrefs.saveConfig(updated)
                                },
                                colors = SwitchDefaults.colors(checkedThumbColor = PureWhite, checkedTrackColor = ForestGreenPrimary)
                            )
                        }

                        HorizontalDivider(color = SlateGrey100)

                        // Custom message editor
                        OutlinedTextField(
                            value = config.customMessage,
                            onValueChange = {
                                val updated = config.copy(customMessage = it)
                                config = updated
                                reminderPrefs.saveConfig(updated)
                            },
                            label = { Text("Reminder Notification Message") },
                            placeholder = { Text("Don't forget to log your daily entries!") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("reminder_custom_message_input"),
                            shape = RoundedCornerShape(10.dp)
                        )
                    }
                }
            }

            // 4. Test Notification Button Card
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = PaleGreenContainer,
                    border = BorderStroke(1.dp, ForestGreenPrimary.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.TouchApp, contentDescription = null, tint = ForestGreenPrimary, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Preview & Test Reminder",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp,
                                color = DarkGreenContainer
                            )
                        }

                        Text(
                            text = "Send an immediate test alert to your phone to preview how the reminder appears and functions.",
                            fontSize = 12.sp,
                            color = SlateGrey700
                        )

                        Button(
                            onClick = {
                                reminderPrefs.sendInstantTestReminder()
                                Toast.makeText(context, "Test reminder notification sent!", Toast.LENGTH_SHORT).show()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().testTag("test_reminder_button")
                        ) {
                            Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Send Test Reminder Notification", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
