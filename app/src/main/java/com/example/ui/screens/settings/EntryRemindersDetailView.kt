package com.example.ui.screens.settings

import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.EntryReminderPreferences
import com.example.domain.ReminderFrequency
import com.example.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryRemindersDetailView(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val reminderPrefs = remember { EntryReminderPreferences(context) }
    var config by remember { mutableStateOf(reminderPrefs.loadConfig()) }
    var showTimePickerDialog by remember { mutableStateOf(false) }
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current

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
            .background(colorScheme.background)
            .testTag("entry_reminders_detail_view"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Master Toggle Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, financeColors.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("reminder_master_toggle_card")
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
                                color = if (config.isEnabled) colorScheme.primary.copy(alpha = 0.15f) else colorScheme.surfaceVariant,
                                modifier = Modifier.size(46.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.NotificationsActive,
                                        contentDescription = null,
                                        tint = if (config.isEnabled) colorScheme.primary else colorScheme.onSurfaceVariant,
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
                                    color = colorScheme.onSurface
                                )
                                Text(
                                    text = if (config.isEnabled) "Active at ${config.formattedTime}" else "Disabled",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (config.isEnabled) colorScheme.primary else colorScheme.onSurfaceVariant,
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
                        color = colorScheme.onSurfaceVariant,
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
                    colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, financeColors.cardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reminder_time_card")
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.AccessTime, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Reminder Time",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSurface
                            )
                        }

                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { showTimePickerDialog = true }
                                .testTag("select_reminder_time_button"),
                            shape = RoundedCornerShape(12.dp),
                            color = colorScheme.primaryContainer,
                            border = BorderStroke(1.5.dp, colorScheme.primary.copy(alpha = 0.5f))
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
                                        color = colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        text = "Tap to change reminder time",
                                        fontSize = 11.5.sp,
                                        color = colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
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
                            color = colorScheme.onSurfaceVariant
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
                                    color = if (isSelected) ForestGreenPrimary else colorScheme.surfaceVariant,
                                    border = BorderStroke(1.dp, if (isSelected) ForestGreenPrimary else financeColors.cardBorder),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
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
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isSelected) PureWhite else colorScheme.onSurface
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
                    colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, financeColors.cardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reminder_frequency_card")
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Repeat, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Reminder Frequency",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSurface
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
                                color = if (isSelected) colorScheme.primaryContainer else colorScheme.surfaceVariant,
                                border = BorderStroke(1.dp, if (isSelected) colorScheme.primary else financeColors.cardBorder)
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
                                        colors = RadioButtonDefaults.colors(selectedColor = colorScheme.primary)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text(
                                            text = freq.displayName,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.5.sp,
                                            color = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.onSurface
                                        )
                                        Text(
                                            text = freq.subtitle,
                                            fontSize = 11.5.sp,
                                            color = if (isSelected) colorScheme.onPrimaryContainer.copy(alpha = 0.85f) else colorScheme.onSurfaceVariant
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
                    colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, financeColors.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text(
                            text = "Smart Options & Preferences",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface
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
                                    color = colorScheme.onSurface
                                )
                                Text(
                                    text = "Skips the reminder if you have already recorded any transaction today",
                                    fontSize = 11.5.sp,
                                    color = colorScheme.onSurfaceVariant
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

                        HorizontalDivider(color = financeColors.cardBorder)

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
                                    color = colorScheme.onSurface
                                )
                                Text(
                                    text = "Play audible notification alert when reminder triggers",
                                    fontSize = 11.5.sp,
                                    color = colorScheme.onSurfaceVariant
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

                        HorizontalDivider(color = financeColors.cardBorder)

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
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("reminder_custom_message_input"),
                            shape = RoundedCornerShape(10.dp)
                        )
                    }
                }
            }

            // 4. Test Notification Button Card
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colorScheme.primaryContainer,
                    border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.TouchApp, contentDescription = null, tint = colorScheme.onPrimaryContainer, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Preview & Test Reminder",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp,
                                color = colorScheme.onPrimaryContainer
                            )
                        }

                        Text(
                            text = "Send an immediate test alert to your phone to preview how the reminder appears and functions.",
                            fontSize = 12.sp,
                            color = colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        )

                        Button(
                            onClick = {
                                reminderPrefs.sendInstantTestReminder()
                                Toast.makeText(context, "Test reminder notification sent!", Toast.LENGTH_SHORT).show()
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ForestGreenPrimary,
                                contentColor = PureWhite
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("test_reminder_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Send Test Reminder Notification", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    if (showTimePickerDialog) {
        val timePickerState = rememberTimePickerState(
            initialHour = config.hour,
            initialMinute = config.minute
        )
        AlertDialog(
            onDismissRequest = { showTimePickerDialog = false },
            title = {
                Text(
                    text = "Select Reminder Time",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    contentAlignment = Alignment.Center
                ) {
                    TimePicker(state = timePickerState)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val updated = config.copy(
                            hour = timePickerState.hour,
                            minute = timePickerState.minute
                        )
                        config = updated
                        reminderPrefs.saveConfig(updated)
                        Toast.makeText(
                            context,
                            "Reminder time set to ${updated.formattedTime}",
                            Toast.LENGTH_SHORT
                        ).show()
                        showTimePickerDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreenPrimary,
                        contentColor = PureWhite
                    )
                ) {
                    Text("Set Time", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showTimePickerDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
