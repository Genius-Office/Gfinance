package com.example.domain

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import com.example.data.local.AppDatabase
import com.example.receiver.EntryReminderReceiver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.util.Calendar
import java.util.Locale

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
            return String.format(Locale.US, "%d:%02d %s", h, minute, amPm)
        }
}

enum class ReminderFrequency(val displayName: String, val subtitle: String) {
    DAILY("Every Day", "Reminds you every evening to record daily transactions"),
    WEEKDAYS("Weekdays Only", "Monday to Friday at your chosen time"),
    TWICE_DAILY("Twice a Day", "Every 12 hours from your chosen time"),
    WEEKLY("Weekly Review", "Every Sunday evening to wrap up your weekly ledger")
}

class EntryReminderPreferences(context: Context) {

    companion object {
        const val EXTRA_IS_TEST_REMINDER = "IS_TEST_REMINDER"
        private const val REQUEST_CODE_REMINDER = 1001
        private const val TWELVE_HOURS_MILLIS = 12L * 60L * 60L * 1000L
    }

    private val appContext: Context = context.applicationContext ?: context

    private val prefs: SharedPreferences =
        appContext.getSharedPreferences("entry_reminder_settings_prefs", Context.MODE_PRIVATE)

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

    /**
     * Computes the next valid alarm trigger timestamp (in epoch millis) honoring:
     * - TWICE_DAILY (12-hour interval slots)
     * - WEEKDAYS or disabled weekend reminders (rolls Saturday/Sunday to Monday)
     * - WEEKLY (rolls to Sunday)
     */
    fun computeNextTriggerMillis(
        config: EntryReminderConfig = loadConfig(),
        nowMillis: Long = System.currentTimeMillis()
    ): Long {
        val skipWeekends = config.frequency == ReminderFrequency.WEEKDAYS ||
                (!config.enableWeekendReminders && config.frequency != ReminderFrequency.WEEKLY)

        val candidate = if (config.frequency == ReminderFrequency.TWICE_DAILY) {
            val primarySlot = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                set(Calendar.HOUR_OF_DAY, config.hour)
                set(Calendar.MINUTE, config.minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val secondarySlot = Calendar.getInstance().apply {
                timeInMillis = primarySlot.timeInMillis - TWELVE_HOURS_MILLIS
            }
            val nextPrimary = Calendar.getInstance().apply {
                timeInMillis = primarySlot.timeInMillis + TWELVE_HOURS_MILLIS
            }
            val tomorrowPrimary = Calendar.getInstance().apply {
                timeInMillis = primarySlot.timeInMillis
                add(Calendar.DAY_OF_YEAR, 1)
            }

            // Pick the earliest 12-hour slot strictly in the future
            listOf(secondarySlot, primarySlot, nextPrimary, tomorrowPrimary)
                .filter { it.timeInMillis > nowMillis }
                .minByOrNull { it.timeInMillis }
                ?: nextPrimary
        } else {
            Calendar.getInstance().apply {
                timeInMillis = nowMillis
                set(Calendar.HOUR_OF_DAY, config.hour)
                set(Calendar.MINUTE, config.minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)

                if (timeInMillis <= nowMillis) {
                    add(Calendar.DAY_OF_YEAR, 1)
                }
            }
        }

        if (config.frequency == ReminderFrequency.WEEKLY) {
            while (candidate.get(Calendar.DAY_OF_WEEK) != Calendar.SUNDAY) {
                candidate.add(Calendar.DAY_OF_YEAR, 1)
            }
        } else if (skipWeekends) {
            val rolledFromWeekend = candidate.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY ||
                    candidate.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY
            while (candidate.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY ||
                candidate.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY
            ) {
                candidate.add(Calendar.DAY_OF_YEAR, 1)
            }
            // If TWICE_DAILY rolled across the weekend to Monday, land on the earlier of the two Monday slots
            if (rolledFromWeekend && config.frequency == ReminderFrequency.TWICE_DAILY) {
                val earlierHour = minOf(config.hour, (config.hour + 12) % 24)
                candidate.set(Calendar.HOUR_OF_DAY, earlierHour)
                candidate.set(Calendar.MINUTE, config.minute)
                candidate.set(Calendar.SECOND, 0)
                candidate.set(Calendar.MILLISECOND, 0)
            }
        }

        return candidate.timeInMillis
    }

    fun scheduleReminder() {
        val config = loadConfig()
        if (!config.isEnabled) {
            cancelReminder()
            return
        }

        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(appContext, EntryReminderReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            appContext,
            REQUEST_CODE_REMINDER,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val triggerAtMillis = computeNextTriggerMillis(config)

        try {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pendingIntent
            )
        } catch (_: Exception) {
            try {
                alarmManager.set(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
            } catch (_: Exception) {}
        }
    }

    fun cancelReminder() {
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(appContext, EntryReminderReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            appContext,
            REQUEST_CODE_REMINDER,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        try {
            alarmManager.cancel(pendingIntent)
        } catch (_: Exception) {}
    }

    /**
     * Checks asynchronously whether any financial transactions were recorded today.
     */
    suspend fun hasEntriesLoggedTodayAsync(): Boolean {
        return try {
            val db = AppDatabase.getDatabase(appContext)
            val startOfToday = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            db.transactionDao().hasTransactionSince(startOfToday)
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Legacy synchronous wrapper retained for backward compatibility with callers outside BroadcastReceiver.
     */
    fun hasEntriesLoggedToday(): Boolean {
        return try {
            val db = AppDatabase.getDatabase(appContext)
            val cal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val startOfDay = cal.timeInMillis

            runBlocking(Dispatchers.IO) {
                db.transactionDao().hasTransactionSince(startOfDay)
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Trigger an instant test notification so the user can verify their reminder setup.
     */
    fun sendInstantTestReminder() {
        val intent = Intent(appContext, EntryReminderReceiver::class.java).apply {
            putExtra(EXTRA_IS_TEST_REMINDER, true)
        }
        appContext.sendBroadcast(intent)
    }
}
