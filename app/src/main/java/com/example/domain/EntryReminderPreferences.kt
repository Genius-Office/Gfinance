package com.example.domain

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import com.example.data.local.AppDatabase
import com.example.receiver.EntryReminderReceiver
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.runBlocking
import java.util.Calendar

data class EntryReminderConfig(
    val isEnabled: Boolean = false,
    val hour: Int = 20, // 8:00 PM default
    val minute: Int = 0,
    val frequency: ReminderFrequency = ReminderFrequency.DAILY,
    val remindOnlyIfNoEntriesToday: Boolean = false,
    val customMessage: String = "Don't forget to log your daily financial transactions!",
    val playSoundAndVibrate: Boolean = true,
    val enableWeekendReminders: Boolean = true
) {
    val formattedTime: String
        get() {
            val h = if (hour == 0) 12 else if (hour > 12) hour - 12 else hour
            val amPm = if (hour >= 12) "PM" else "AM"
            return String.format("%d:%02d %s", h, minute, amPm)
        }
}

enum class ReminderFrequency(val displayName: String, val subtitle: String) {
    DAILY("Every Day", "Reminds you every evening to record daily transactions"),
    WEEKDAYS("Weekdays Only", "Monday to Friday at your chosen time"),
    TWICE_DAILY("Twice a Day", "Mid-day (1:00 PM) & Evening (8:00 PM) check-ins"),
    WEEKLY("Weekly Review", "Every Sunday evening to wrap up your weekly ledger")
}

class EntryReminderPreferences(private val context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("entry_reminder_settings_prefs", Context.MODE_PRIVATE)

    fun loadConfig(): EntryReminderConfig {
        val isEnabled = prefs.getBoolean("reminder_enabled", false)
        val hour = prefs.getInt("reminder_hour", 20)
        val minute = prefs.getInt("reminder_minute", 0)
        val freqStr = prefs.getString("reminder_freq", ReminderFrequency.DAILY.name) ?: ReminderFrequency.DAILY.name
        val freq = try { ReminderFrequency.valueOf(freqStr) } catch (_: Exception) { ReminderFrequency.DAILY }
        val onlyIfNoEntries = prefs.getBoolean("reminder_only_if_no_entries", false)
        val msg = prefs.getString("reminder_custom_message", "Don't forget to log your daily financial transactions!") ?: ""
        val sound = prefs.getBoolean("reminder_sound_vibrate", true)
        val weekends = prefs.getBoolean("reminder_weekends", true)

        return EntryReminderConfig(
            isEnabled = isEnabled,
            hour = hour,
            minute = minute,
            frequency = freq,
            remindOnlyIfNoEntriesToday = onlyIfNoEntries,
            customMessage = msg,
            playSoundAndVibrate = sound,
            enableWeekendReminders = weekends
        )
    }

    fun saveConfig(config: EntryReminderConfig) {
        prefs.edit()
            .putBoolean("reminder_enabled", config.isEnabled)
            .putInt("reminder_hour", config.hour)
            .putInt("reminder_minute", config.minute)
            .putString("reminder_freq", config.frequency.name)
            .putBoolean("reminder_only_if_no_entries", config.remindOnlyIfNoEntriesToday)
            .putString("reminder_custom_message", config.customMessage)
            .putBoolean("reminder_sound_vibrate", config.playSoundAndVibrate)
            .putBoolean("reminder_weekends", config.enableWeekendReminders)
            .apply()

        if (config.isEnabled) {
            scheduleReminder()
        } else {
            cancelReminder()
        }
    }

    fun scheduleReminder() {
        val config = loadConfig()
        if (!config.isEnabled) {
            cancelReminder()
            return
        }

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, EntryReminderReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            1001,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val calendar = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, config.hour)
            set(Calendar.MINUTE, config.minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)

            // If time has already passed today, set for tomorrow
            if (timeInMillis <= System.currentTimeMillis()) {
                add(Calendar.DAY_OF_YEAR, 1)
            }

            // If weekdays only and landed on weekend, roll to Monday
            if (config.frequency == ReminderFrequency.WEEKDAYS) {
                while (get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY || get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY) {
                    add(Calendar.DAY_OF_YEAR, 1)
                }
            } else if (config.frequency == ReminderFrequency.WEEKLY) {
                while (get(Calendar.DAY_OF_WEEK) != Calendar.SUNDAY) {
                    add(Calendar.DAY_OF_YEAR, 1)
                }
            }
        }

        try {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                calendar.timeInMillis,
                pendingIntent
            )
        } catch (e: Exception) {
            try {
                alarmManager.set(
                    AlarmManager.RTC_WAKEUP,
                    calendar.timeInMillis,
                    pendingIntent
                )
            } catch (_: Exception) {}
        }
    }

    fun cancelReminder() {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, EntryReminderReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            1001,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.cancel(pendingIntent)
    }

    /**
     * Checks if any financial transactions were recorded today.
     */
    fun hasEntriesLoggedToday(): Boolean {
        return try {
            val db = AppDatabase.getDatabase(context)
            val cal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val startOfDay = cal.timeInMillis

            runBlocking {
                val txs = db.transactionDao().getAllTransactions().firstOrNull() ?: emptyList()
                txs.any { it.dateMillis >= startOfDay }
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Trigger an instant test notification so the user can verify their reminder setup.
     */
    fun sendInstantTestReminder() {
        val intent = Intent(context, EntryReminderReceiver::class.java)
        context.sendBroadcast(intent)
    }
}
